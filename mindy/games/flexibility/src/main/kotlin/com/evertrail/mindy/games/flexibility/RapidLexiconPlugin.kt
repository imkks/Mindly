package com.evertrail.mindy.games.flexibility

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.mindy.core.designsystem.EllipticalContactShadow
import com.evertrail.mindy.core.designsystem.GlowPill
import com.evertrail.mindy.core.designsystem.MachinedTouchPad
import com.evertrail.mindy.core.designsystem.MindyColors
import com.evertrail.mindy.core.designsystem.ObsidianCard
import com.evertrail.mindy.core.neuro.AdaptiveStaircase
import com.evertrail.mindy.core.neuro.CognitiveCategory
import com.evertrail.mindy.core.neuro.DifficultyCurves
import com.evertrail.mindy.core.neuro.GameId
import com.evertrail.mindy.core.neuro.TelemetryCalculator
import com.evertrail.mindy.core.neuro.TrialEvent
import com.evertrail.mindy.core.sensory.SensoryBridge
import com.evertrail.mindy.engine.gamehost.BrainGamePlugin
import com.evertrail.mindy.engine.gamehost.GameController
import com.evertrail.mindy.engine.gamehost.GameHudState
import com.evertrail.mindy.engine.gamehost.GameModeOption
import com.evertrail.mindy.engine.gamehost.GameSummary
import com.evertrail.mindy.engine.gamehost.ParameterStat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlin.random.Random

private enum class LexRule(val label: String, val leftLabel: String, val rightLabel: String) {
    LIVING("SEMANTIC: LIVING?", "LIVING", "NON-LIVING"),
    VOWEL("PHONETIC: STARTS WITH VOWEL?", "VOWEL", "CONSONANT"),
    ABSTRACT("CONCEPT: CONCRETE?", "CONCRETE", "ABSTRACT"),
}

private data class LexWord(val text: String, val isLiving: Boolean, val isConcrete: Boolean) {
    val startsWithVowel: Boolean get() = text.first().lowercaseChar() in listOf('a', 'e', 'i', 'o', 'u')
}

private data class LexUiState(
    val rule: LexRule = LexRule.LIVING,
    val word: String = "Owl",
    val isSwitchTrial: Boolean = false,
)

private class RapidLexiconController(
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val bank = listOf(
        LexWord("Owl", true, true), LexWord("Oak", true, true), LexWord("Eagle", true, true),
        LexWord("Otter", true, true), LexWord("Tiger", true, true), LexWord("Ant", true, true),
        LexWord("Maple", true, true), LexWord("Whale", true, true), LexWord("Orchid", true, true),
        LexWord("Hammer", false, true), LexWord("Apple", false, true), LexWord("Anchor", false, true),
        LexWord("Bridge", false, true), LexWord("Lantern", false, true), LexWord("Iceberg", false, true),
        LexWord("Pencil", false, true), LexWord("Oven", false, true), LexWord("Guitar", false, true),
        LexWord("Honor", false, false), LexWord("Envy", false, false), LexWord("Trust", false, false),
        LexWord("Idea", false, false), LexWord("Justice", false, false), LexWord("Awe", false, false),
        LexWord("Freedom", false, false), LexWord("Effort", false, false), LexWord("Logic", false, false),
    )
    private val totalTrials = 24
    private var currentTrial = 0
    private var currentWord = bank.first()
    private var trialStartMs = 0L
    private var lastRule: LexRule? = null
    private var trialsOnRule = 0
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(LexUiState())

    override fun start() {
        currentTrial = 0
        lastRule = null
        trialsOnRule = 0
        trials.clear()
        nextTrial()
    }

    override fun pause() {}
    override fun resume() { trialStartMs = System.currentTimeMillis() }
    override fun stop() { scope.cancel() }

    private fun nextTrial() {
        if (currentTrial >= totalTrials) {
            finishSession()
            return
        }
        val skill = staircase.effectiveSkillLevel
        val pool = if (skill < 2.8f) listOf(LexRule.LIVING, LexRule.VOWEL) else LexRule.entries
        val switchProb = DifficultyCurves.asymptoticApproach(skill, start = 0.20f, ceiling = 0.65f, halfLifeLevels = 5.5f)
        val minStay = DifficultyCurves.bandedInt(skill, floatArrayOf(3.0f, 6.0f), intArrayOf(4, 2, 1))
        val rule = if (lastRule == null || lastRule !in pool) {
            pool.first()
        } else if (trialsOnRule >= minStay && Random.nextFloat() < switchProb) {
            pool.filter { it != lastRule }.random()
        } else {
            lastRule!!
        }
        val isSwitch = lastRule != null && rule != lastRule
        if (isSwitch) {
            sensory.onRuleShift()
            trialsOnRule = 0
        }
        lastRule = rule
        trialsOnRule++
        currentTrial++
        currentWord = bank.random()
        trialStartMs = System.currentTimeMillis()
        uiState.value = LexUiState(rule = rule, word = currentWord.text, isSwitchTrial = isSwitch)
        _hudState.value = GameHudState(
            progressLabel = "Word $currentTrial / $totalTrials",
            progressFraction = (currentTrial - 1).coerceAtLeast(0).toFloat() / totalTrials.toFloat(),
            currentTier = staircase.currentTier,
            accuracyPercent = (staircase.overallAccuracy * 100f).roundToInt(),
            statusHint = if (isSwitch) "RULE SHIFT → ${rule.label}" else rule.label,
        )
    }

    fun respond(answerLeft: Boolean) {
        val state = uiState.value
        val rt = sensory.calibrator.normalizeReactionTime(System.currentTimeMillis() - trialStartMs, baselineLatencyMs)
        val expectedLeft = when (state.rule) {
            LexRule.LIVING -> currentWord.isLiving
            LexRule.VOWEL -> currentWord.startsWithVowel
            LexRule.ABSTRACT -> currentWord.isConcrete
        }
        val correct = answerLeft == expectedLeft
        if (correct) sensory.onHit() else sensory.onError()
        val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 2100L, floorMs = 640L, halfLifeLevels = 5.5f)
        staircase.recordTrial(correct, reactionTimeMs = rt, targetRtMs = targetRt)
        trials.add(TrialEvent(isCorrect = correct, reactionTimeMs = rt, isSwitchTrial = state.isSwitchTrial, difficultyTier = staircase.currentTier))
        nextTrial()
    }

    private fun finishSession() {
        val cost = TelemetryCalculator.computeSwitchCostMs(trials)
        _summary.value = GameSummary(
            gameId = GameId.RAPID_LEXICON,
            modeLabel = "Semantic Switching",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            trials = trials.toList(),
            customMetricLabel = "Lexical Switch Cost",
            customMetricValue = cost?.let { "$it ms" } ?: "—",
        )
    }
}

class RapidLexiconPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.RAPID_LEXICON
    override val title = "Rapid Lexicon"
    override val category = CognitiveCategory.FLEXIBILITY
    override val accentColor = MindyColors.FlexMagenta
    override val instructionSummary =
        "Classify each word as the active rule shifts every 6 trials between Semantic (Living), Phonetic (Vowel start), and Abstractness (Concrete)."
    override val modes = listOf(
        GameModeOption("switching", "Lexical Rule Switch", "Verbal fluency & semantic flexibility."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val rules = if (skillLevel < 2.8f) 2 else 3
        val switchPct = (DifficultyCurves.asymptoticApproach(skillLevel, 0.20f, 0.65f, 5.5f) * 100f).roundToInt()
        val pace = DifficultyCurves.asymptoticDecayMs(skillLevel, 2100L, 640L, 5.5f)
        return listOf(
            ParameterStat("Active rules", "$rules"),
            ParameterStat("Switch rate", "$switchPct%"),
            ParameterStat("Target pace", "$pace ms"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            drawLine(MindyColors.FlexMagenta, Offset(size.width * 0.16f, size.height * 0.36f), Offset(size.width * 0.84f, size.height * 0.36f), 2.5.dp.toPx())
            drawLine(MindyColors.TextMuted, Offset(size.width * 0.16f, size.height * 0.64f), Offset(size.width * 0.62f, size.height * 0.64f), 2.5.dp.toPx())
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = RapidLexiconController(staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as RapidLexiconController
        val state by ctrl.uiState.collectAsState()

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            GlowPill(state.rule.label, MindyColors.FlexMagenta, selected = true)

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ObsidianCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp),
                    cornerRadius = 24.dp,
                    borderColor = MindyColors.FlexMagenta.copy(alpha = 0.55f),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(MindyColors.FlexMagenta.copy(alpha = 0.16f), Color.Transparent),
                                ),
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(state.word, fontSize = 48.sp, fontWeight = FontWeight.Bold, color = MindyColors.TextPrimary)
                    }
                }
                EllipticalContactShadow(width = 200.dp, height = 22.dp)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                listOf(state.rule.leftLabel to true, state.rule.rightLabel to false).forEach { (lbl, isLeft) ->
                    MachinedTouchPad(
                        accentColor = MindyColors.FlexMagenta,
                        onClick = { ctrl.respond(isLeft) },
                        modifier = Modifier.weight(1f),
                        height = 74.dp,
                        cornerRadius = 20.dp,
                    ) {
                        Text(lbl, fontWeight = FontWeight.Bold, color = MindyColors.TextPrimary)
                    }
                }
            }
        }
    }
}
