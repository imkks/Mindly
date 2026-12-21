package com.evertrail.mindy.games.memory

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.mindy.core.designsystem.EllipticalContactShadow
import com.evertrail.mindy.core.designsystem.MachinedTouchPad
import com.evertrail.mindy.core.designsystem.MindyColors
import com.evertrail.mindy.core.designsystem.MindyGlassButton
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlin.random.Random

private enum class EchoPhase { SHOWING, INPUT, FEEDBACK }

private data class NumberEchoUiState(
    val phase: EchoPhase = EchoPhase.SHOWING,
    val shownDigit: String = "",
    val typedDigits: String = "",
    val expectedLength: Int = 4,
    val lastCorrect: Boolean? = null,
    val expectedAnswer: String = "",
)

private class NumberEchoController(
    private val modeId: String,
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val totalRounds = 7
    private var currentRound = 0
    private var sequence = emptyList<Int>()
    private var expected = ""
    private var inputStartMs = 0L
    private var pauseStartMs = 0L
    private var pausedAccumMs = 0L
    private var isPaused = false
    private var finished = false
    private var job: Job? = null
    private val trials = mutableListOf<TrialEvent>()
    private var longestSpan = 0

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(NumberEchoUiState())

    override fun start() {
        currentRound = 0
        longestSpan = 0
        isPaused = false
        finished = false
        pauseStartMs = 0L
        pausedAccumMs = 0L
        trials.clear()
        nextRound()
    }

    override fun pause() {
        if (isPaused || finished) return
        isPaused = true
        pauseStartMs = System.currentTimeMillis()
        job?.cancel()
    }

    override fun resume() {
        if (!isPaused || finished) return
        isPaused = false
        val delta = if (pauseStartMs > 0L) (System.currentTimeMillis() - pauseStartMs).coerceAtLeast(0L) else 0L
        pauseStartMs = 0L
        when (uiState.value.phase) {
            EchoPhase.INPUT -> pausedAccumMs += delta
            EchoPhase.FEEDBACK -> nextRound()
            EchoPhase.SHOWING -> {
                currentRound = (currentRound - 1).coerceAtLeast(0)
                nextRound()
            }
        }
    }

    override fun stop() {
        finished = true
        job?.cancel()
        scope.cancel()
    }

    private fun rulePrompt(): String = when (modeId) {
        "backward" -> "Enter digits in REVERSE order"
        "sort" -> "Enter digits in ASCENDING order"
        else -> "Enter digits in FORWARD order"
    }

    private fun nextRound() {
        if (isPaused || finished) return
        if (currentRound >= totalRounds) {
            finishSession()
            return
        }
        currentRound++
        val skill = staircase.effectiveSkillLevel
        val lenSkill = if (modeId == "forward") skill else (skill - 1.0f).coerceAtLeast(1.0f)
        val length = DifficultyCurves.bandedInt(lenSkill, floatArrayOf(2.2f, 3.8f, 5.4f, 7.0f, 8.6f, 10.2f, 12.0f), intArrayOf(3, 4, 5, 6, 7, 8, 9, 10))
        val digitShowMs = DifficultyCurves.asymptoticDecayMs(skill, startMs = 760L, floorMs = 340L, halfLifeLevels = 5.5f)
        val digitGapMs = DifficultyCurves.asymptoticDecayMs(skill, startMs = 260L, floorMs = 110L, halfLifeLevels = 5.5f)
        val seq = mutableListOf<Int>()
        repeat(length) {
            val prev = seq.lastOrNull()
            val choices = (1..9).filter { it != prev }
            seq.add(choices.random())
        }
        sequence = seq
        expected = when (modeId) {
            "backward" -> sequence.reversed().joinToString("")
            "sort" -> sequence.sorted().joinToString("")
            else -> sequence.joinToString("")
        }
        pausedAccumMs = 0L

        uiState.value = NumberEchoUiState(
            phase = EchoPhase.SHOWING,
            shownDigit = "",
            typedDigits = "",
            expectedLength = length,
        )
        updateHud("Memorize $length digits…")

        job?.cancel()
        job = scope.launch {
            delay(450L)
            for (d in sequence) {
                if (isPaused || finished) return@launch
                sensory.onTone(d - 1)
                uiState.value = uiState.value.copy(shownDigit = d.toString())
                delay(digitShowMs)
                if (isPaused || finished) return@launch
                uiState.value = uiState.value.copy(shownDigit = "")
                delay(digitGapMs)
            }
            if (isPaused || finished) return@launch
            inputStartMs = System.currentTimeMillis()
            pausedAccumMs = 0L
            uiState.value = uiState.value.copy(phase = EchoPhase.INPUT)
            updateHud(rulePrompt())
        }
    }

    fun pressDigit(digit: Int) {
        val state = uiState.value
        if (state.phase != EchoPhase.INPUT || isPaused || finished) return
        sensory.onTone(digit - 1)
        val updated = state.typedDigits + digit.toString()
        uiState.value = state.copy(typedDigits = updated)

        if (updated.length >= expected.length) {
            val rawRt = (System.currentTimeMillis() - inputStartMs - pausedAccumMs).coerceAtLeast(100L)
            val rt = sensory.calibrator.normalizeReactionTime(rawRt, baselineLatencyMs)
            val correct = updated == expected
            if (correct) {
                sensory.onHit()
                if (expected.length > longestSpan) longestSpan = expected.length
            } else {
                sensory.onError()
            }
            val preTier = staircase.currentTier
            staircase.recordTrial(correct, weight = 1.3f)
            trials.add(TrialEvent(isCorrect = correct, reactionTimeMs = rt, difficultyTier = preTier))
            uiState.value = uiState.value.copy(
                phase = EchoPhase.FEEDBACK,
                lastCorrect = correct,
                expectedAnswer = expected,
            )
            updateHud(if (correct) "Exact match!" else "Expected: $expected")
            job?.cancel()
            job = scope.launch {
                delay(950L)
                if (isPaused || finished) return@launch
                nextRound()
            }
        }
    }

    fun backspace() {
        val state = uiState.value
        if (state.phase != EchoPhase.INPUT || isPaused || finished || state.typedDigits.isEmpty()) return
        sensory.haptics.rhythmPulse()
        uiState.value = state.copy(typedDigits = state.typedDigits.dropLast(1))
    }

    private fun updateHud(hint: String) {
        _hudState.value = GameHudState(
            progressLabel = "Round $currentRound / $totalRounds",
            progressFraction = (currentRound - 1).coerceAtLeast(0).toFloat() / totalRounds.toFloat(),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
            statusHint = hint,
        )
    }

    private fun finishSession() {
        finished = true
        _summary.value = GameSummary(
            gameId = GameId.NUMBER_ECHO,
            modeLabel = when (modeId) {
                "backward" -> "Backward Span"
                "sort" -> "Ascending Sort"
                else -> "Forward Span"
            },
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = trials.toList(),
            customMetricLabel = "Longest Span",
            customMetricValue = if (longestSpan > 0) "$longestSpan digits" else "—",
        )
    }
}

class NumberEchoPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.NUMBER_ECHO
    override val title = "Number Echo"
    override val category = CognitiveCategory.MEMORY
    override val accentColor = MindyColors.MemoryAmber
    override val instructionSummary =
        "Listen and watch the glowing digit stream. Choose Forward, Backward, or Ascending Sort to actively exercise prefrontal working memory."
    override val modes = listOf(
        GameModeOption("backward", "Backward Span", "Recall digits in reverse order (DLPFC manipulation)."),
        GameModeOption("sort", "Ascending Sort", "Mentally sort digits from lowest to highest."),
        GameModeOption("forward", "Forward Span", "Classic sequential auditory-visual recall."),
    )

    override val defaultWarmupTrials: Int get() = 1

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val lenSkill = if (modeId == "forward") skillLevel else (skillLevel - 1.0f).coerceAtLeast(1.0f)
        val len = DifficultyCurves.bandedInt(lenSkill, floatArrayOf(2.2f, 3.8f, 5.4f, 7.0f, 8.6f, 10.2f, 12.0f), intArrayOf(3, 4, 5, 6, 7, 8, 9, 10))
        val cadence = DifficultyCurves.asymptoticDecayMs(skillLevel, 760L, 340L, 5.5f) +
            DifficultyCurves.asymptoticDecayMs(skillLevel, 260L, 110L, 5.5f)
        val order = when (modeId) {
            "backward" -> "Reverse"
            "sort" -> "Ascending"
            else -> "Forward"
        }
        return listOf(
            ParameterStat("Order", order),
            ParameterStat("Digit span", "$len digits"),
            ParameterStat("Pace", "$cadence ms/digit"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val cy = size.height / 2f
            drawCircle(MindyColors.MemoryAmber.copy(alpha = 0.35f), 4.dp.toPx(), Offset(size.width * 0.22f, cy))
            drawCircle(MindyColors.MemoryAmber.copy(alpha = 0.7f), 6.dp.toPx(), Offset(size.width * 0.5f, cy))
            drawCircle(MindyColors.MemoryAmber, 8.dp.toPx(), Offset(size.width * 0.78f, cy))
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = NumberEchoController(modeId, staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as NumberEchoController
        val state by ctrl.uiState.collectAsState()

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                val stageBorder = when (state.phase) {
                    EchoPhase.FEEDBACK -> if (state.lastCorrect == true) MindyColors.LogicEmerald.copy(alpha = 0.65f) else MindyColors.SignalCoral.copy(alpha = 0.7f)
                    else -> MindyColors.Hairline
                }
                ObsidianCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp),
                    cornerRadius = 22.dp,
                    borderColor = stageBorder,
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        when (state.phase) {
                            EchoPhase.SHOWING -> {
                                Text(
                                    text = state.shownDigit.ifEmpty { "·" },
                                    fontSize = 84.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MindyColors.HyperGold,
                                )
                            }
                            EchoPhase.INPUT -> {
                                val inputFont = when {
                                    state.expectedLength >= 8 -> 24.sp
                                    state.expectedLength >= 6 -> 30.sp
                                    else -> 36.sp
                                }
                                Text(
                                    text = state.typedDigits.padEnd(state.expectedLength, '_').toCharArray().joinToString(" "),
                                    fontSize = inputFont,
                                    maxLines = 1,
                                    softWrap = false,
                                    fontWeight = FontWeight.Bold,
                                    color = MindyColors.TextPrimary,
                                )
                            }
                            EchoPhase.FEEDBACK -> {
                                val fbFont = when {
                                    state.expectedAnswer.length >= 8 -> 28.sp
                                    state.expectedAnswer.length >= 6 -> 34.sp
                                    else -> 40.sp
                                }
                                Text(
                                    text = if (state.lastCorrect == true) state.typedDigits else state.expectedAnswer,
                                    fontSize = fbFont,
                                    maxLines = 1,
                                    softWrap = false,
                                    fontWeight = FontWeight.Bold,
                                    color = if (state.lastCorrect == true) MindyColors.LogicEmerald else MindyColors.SignalCoral,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                EllipticalContactShadow(width = 220.dp, height = 22.dp)
            }

            // Clean 3x3 Machined Keypad
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (row in 0..2) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        for (col in 1..3) {
                            val digit = row * 3 + col
                            MachinedTouchPad(
                                accentColor = MindyColors.HyperAmber,
                                onClick = { ctrl.pressDigit(digit) },
                                modifier = Modifier.weight(1f),
                                height = 58.dp,
                                enabled = state.phase == EchoPhase.INPUT,
                                cornerRadius = 16.dp,
                            ) {
                                Text(
                                    text = digit.toString(),
                                    style = MaterialTheme.typography.titleLarge,
                                    color = if (state.phase == EchoPhase.INPUT) MindyColors.TextPrimary else MindyColors.TextMuted,
                                )
                            }
                        }
                    }
                }
                MindyGlassButton(
                    text = "DELETE",
                    height = 50.dp,
                    onClick = { ctrl.backspace() },
                )
            }
        }
    }
}
