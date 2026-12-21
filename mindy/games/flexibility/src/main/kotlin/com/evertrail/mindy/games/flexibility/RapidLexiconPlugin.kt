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
    val lastCorrect: Boolean? = null,
)

private class RapidLexiconController(
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val bank = listOf(
        // Living & Concrete (20: 10 vowel-start, 10 consonant-start)
        LexWord("Owl", true, true), LexWord("Oak", true, true), LexWord("Eagle", true, true),
        LexWord("Otter", true, true), LexWord("Ant", true, true), LexWord("Orchid", true, true),
        LexWord("Iris", true, true), LexWord("Elm", true, true), LexWord("Iguana", true, true),
        LexWord("Algae", true, true),
        LexWord("Tiger", true, true), LexWord("Maple", true, true), LexWord("Whale", true, true),
        LexWord("Falcon", true, true), LexWord("Badger", true, true), LexWord("Cedar", true, true),
        LexWord("Lotus", true, true), LexWord("Gecko", true, true), LexWord("Fern", true, true),
        LexWord("Shark", true, true),
        // Non-Living & Concrete (20: 10 vowel-start, 10 consonant-start)
        LexWord("Anvil", false, true), LexWord("Anchor", false, true), LexWord("Iceberg", false, true),
        LexWord("Oven", false, true), LexWord("Arrow", false, true), LexWord("Easel", false, true),
        LexWord("Oar", false, true), LexWord("Igloo", false, true), LexWord("Urn", false, true),
        LexWord("Axle", false, true),
        LexWord("Hammer", false, true), LexWord("Bridge", false, true), LexWord("Lantern", false, true),
        LexWord("Pencil", false, true), LexWord("Guitar", false, true), LexWord("Compass", false, true),
        LexWord("Kettle", false, true), LexWord("Helmet", false, true), LexWord("Marble", false, true),
        LexWord("Brick", false, true),
        // Non-Living & Abstract (20: 10 vowel-start, 10 consonant-start)
        LexWord("Anger", false, false), LexWord("Envy", false, false), LexWord("Idea", false, false),
        LexWord("Awe", false, false), LexWord("Effort", false, false), LexWord("Equity", false, false),
        LexWord("Empathy", false, false), LexWord("Omen", false, false), LexWord("Irony", false, false),
        LexWord("Urgency", false, false),
        LexWord("Trust", false, false), LexWord("Justice", false, false), LexWord("Freedom", false, false),
        LexWord("Logic", false, false), LexWord("Grief", false, false), LexWord("Mercy", false, false),
        LexWord("Pride", false, false), LexWord("Courage", false, false), LexWord("Doubt", false, false),
        LexWord("Virtue", false, false),
    )
    private val wordBag = ArrayDeque<LexWord>()
    private val totalTrials = 24
    private var currentTrial = 0
    private var currentWord = bank.first()
    private var trialStartMs = 0L
    private var pauseStartMs = 0L
    private var pausedAccumMs = 0L
    private var isPaused = false
    private var finished = false
    private var lastRule: LexRule? = null
    private var trialsOnRule = 0
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(LexUiState())

    override fun start() {
        currentTrial = 0
        lastRule = null
        trialsOnRule = 0
        isPaused = false
        finished = false
        pauseStartMs = 0L
        pausedAccumMs = 0L
        wordBag.clear()
        trials.clear()
        nextTrial()
    }

    override fun pause() {
        if (isPaused || finished) return
        isPaused = true
        pauseStartMs = System.currentTimeMillis()
    }

    override fun resume() {
        if (!isPaused || finished) return
        isPaused = false
        if (pauseStartMs > 0L) {
            pausedAccumMs += (System.currentTimeMillis() - pauseStartMs).coerceAtLeast(0L)
            pauseStartMs = 0L
        }
    }

    override fun stop() {
        finished = true
        scope.cancel()
    }

    private fun drawWord(): LexWord {
        if (wordBag.isEmpty()) {
            bank.shuffled().forEach { wordBag.addLast(it) }
        }
        return wordBag.removeFirst()
    }

    private fun nextTrial() {
        if (finished) return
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
        currentWord = drawWord()
        pausedAccumMs = 0L
        trialStartMs = System.currentTimeMillis()
        uiState.value = LexUiState(
            rule = rule,
            word = currentWord.text,
            isSwitchTrial = isSwitch,
            lastCorrect = uiState.value.lastCorrect,
        )
        _hudState.value = GameHudState(
            progressLabel = "Word $currentTrial / $totalTrials",
            progressFraction = (currentTrial - 1).coerceAtLeast(0).toFloat() / totalTrials.toFloat(),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
            statusHint = if (isSwitch) "RULE SHIFT → ${rule.label}" else rule.label,
        )
    }

    fun respond(answerLeft: Boolean) {
        if (isPaused || finished) return
        val state = uiState.value
        val rawRt = (System.currentTimeMillis() - trialStartMs - pausedAccumMs).coerceAtLeast(80L)
        val rt = sensory.calibrator.normalizeReactionTime(rawRt, baselineLatencyMs)
        val expectedLeft = when (state.rule) {
            LexRule.LIVING -> currentWord.isLiving
            LexRule.VOWEL -> currentWord.startsWithVowel
            LexRule.ABSTRACT -> currentWord.isConcrete
        }
        val correct = answerLeft == expectedLeft
        if (correct) sensory.onHit() else sensory.onError()
        val preTier = staircase.currentTier
        val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 2100L, floorMs = 640L, halfLifeLevels = 5.5f)
        staircase.recordTrial(correct, reactionTimeMs = rt, targetRtMs = targetRt)
        trials.add(TrialEvent(isCorrect = correct, reactionTimeMs = rt, isSwitchTrial = state.isSwitchTrial, difficultyTier = preTier))
        uiState.value = state.copy(lastCorrect = correct)
        nextTrial()
    }

    private fun finishSession() {
        finished = true
        val cost = TelemetryCalculator.computeSwitchCostMs(trials)
        _summary.value = GameSummary(
            gameId = GameId.RAPID_LEXICON,
            modeLabel = "Lexical Rule Switch",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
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
        "Classify each word as the active rule shifts adaptively between Semantic (Living), Phonetic (Vowel start), and Abstractness (Concrete)."
    override val modes = listOf(
        GameModeOption("switching", "Lexical Rule Switch", "Verbal fluency & semantic flexibility."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val rules = if (skillLevel < 2.8f) 2 else 3
        val minStay = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(3.0f, 6.0f), intArrayOf(4, 2, 1))
        val pace = DifficultyCurves.asymptoticDecayMs(skillLevel, 2100L, 640L, 5.5f)
        return listOf(
            ParameterStat("Active rules", "$rules"),
            ParameterStat("Min rule hold", "$minStay trial${if (minStay == 1) "" else "s"}"),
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
                    borderColor = when (state.lastCorrect) {
                        true -> MindyColors.LogicEmerald.copy(alpha = 0.6f)
                        false -> MindyColors.SignalCoral.copy(alpha = 0.72f)
                        null -> MindyColors.FlexMagenta.copy(alpha = 0.55f)
                    },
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
