package com.evertrail.mindy.games.memory

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.evertrail.mindy.core.designsystem.EllipticalContactShadow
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

private enum class StackPhase { PLAYING_CUE, INPUT, FEEDBACK }

private data class EchoStackUiState(
    val phase: StackPhase = StackPhase.PLAYING_CUE,
    val litPad: Int? = null,
    val stackLength: Int = 3,
    val userIndex: Int = 0,
    val strikes: Int = 0,
    val lastError: Boolean = false,
)

private class EchoStackController(
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val padTones = intArrayOf(0, 2, 4, 7)
    private val sequence = mutableListOf<Int>()
    private val trials = mutableListOf<TrialEvent>()
    private var maxLength = 10
    private var peakStack = 0
    private var strikes = 0
    private var inputPos = 0
    private var inputStartMs = 0L
    private var pauseStartMs = 0L
    private var pausedAccumMs = 0L
    private var isPaused = false
    private var finished = false
    private var job: Job? = null
    private var litJob: Job? = null

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(EchoStackUiState())

    override fun start() {
        sequence.clear()
        trials.clear()
        strikes = 0
        peakStack = 0
        isPaused = false
        finished = false
        pauseStartMs = 0L
        pausedAccumMs = 0L
        val skill = staircase.skillLevel
        val startLen = DifficultyCurves.bandedInt(skill, floatArrayOf(2.5f, 5.5f, 8.5f), intArrayOf(2, 3, 4, 5))
        maxLength = DifficultyCurves.bandedInt(skill, floatArrayOf(3.0f, 6.0f, 9.0f), intArrayOf(8, 10, 12, 16))
        repeat(startLen) { sequence.add(Random.nextInt(4)) }
        playSequence()
    }

    override fun pause() {
        if (isPaused || finished) return
        isPaused = true
        pauseStartMs = System.currentTimeMillis()
        job?.cancel()
        litJob?.cancel()
        uiState.value = uiState.value.copy(litPad = null)
    }

    override fun resume() {
        if (!isPaused || finished) return
        isPaused = false
        val delta = if (pauseStartMs > 0L) (System.currentTimeMillis() - pauseStartMs).coerceAtLeast(0L) else 0L
        pauseStartMs = 0L
        if (uiState.value.phase == StackPhase.INPUT) {
            pausedAccumMs += delta
        } else {
            playSequence()
        }
    }

    override fun stop() {
        finished = true
        job?.cancel()
        litJob?.cancel()
        scope.cancel()
    }

    private fun playSequence() {
        if (isPaused || finished) return
        inputPos = 0
        pausedAccumMs = 0L
        uiState.value = EchoStackUiState(
            phase = StackPhase.PLAYING_CUE,
            stackLength = sequence.size,
            strikes = strikes,
        )
        updateHud("Listen & watch stack length ${sequence.size}…")

        job?.cancel()
        val toneMs = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 520L, floorMs = 175L, halfLifeLevels = 5.5f)
        val gapMs = (toneMs * 0.42f).toLong().coerceAtLeast(75L)
        job = scope.launch {
            delay(450L)
            for (pad in sequence) {
                if (isPaused || finished) return@launch
                sensory.onTone(padTones[pad])
                uiState.value = uiState.value.copy(litPad = pad)
                delay(toneMs)
                if (isPaused || finished) return@launch
                uiState.value = uiState.value.copy(litPad = null)
                delay(gapMs)
            }
            if (isPaused || finished) return@launch
            inputStartMs = System.currentTimeMillis()
            pausedAccumMs = 0L
            uiState.value = uiState.value.copy(phase = StackPhase.INPUT)
            updateHud("Repeat all ${sequence.size} tones in exact order")
        }
    }

    fun tapPad(padIndex: Int) {
        val state = uiState.value
        if (state.phase != StackPhase.INPUT || isPaused || finished) return
        sensory.onTone(padTones[padIndex])
        uiState.value = state.copy(litPad = padIndex)
        litJob?.cancel()
        litJob = scope.launch {
            delay(140L)
            if (uiState.value.litPad == padIndex) uiState.value = uiState.value.copy(litPad = null)
        }

        if (sequence[inputPos] == padIndex) {
            inputPos++
            uiState.value = uiState.value.copy(userIndex = inputPos, lastError = false)
            if (inputPos >= sequence.size) {
                val rawRt = (System.currentTimeMillis() - inputStartMs - pausedAccumMs).coerceAtLeast(100L)
                val rt = sensory.calibrator.normalizeReactionTime(rawRt, baselineLatencyMs)
                peakStack = sequence.size
                val preTier = staircase.currentTier
                staircase.recordTrial(true, weight = 1.25f)
                trials.add(TrialEvent(isCorrect = true, reactionTimeMs = rt, difficultyTier = preTier))
                if (sequence.size >= maxLength) {
                    finishSession()
                } else {
                    sequence.add(Random.nextInt(4))
                    job?.cancel()
                    job = scope.launch {
                        uiState.value = uiState.value.copy(phase = StackPhase.FEEDBACK)
                        updateHud("Stack extended to ${sequence.size}!")
                        delay(700L)
                        if (isPaused || finished) return@launch
                        playSequence()
                    }
                }
            }
        } else {
            strikes++
            sensory.onError()
            val preTier = staircase.currentTier
            staircase.recordTrial(false, weight = 1.25f)
            trials.add(TrialEvent(isCorrect = false, reactionTimeMs = 0L, difficultyTier = preTier))
            uiState.value = uiState.value.copy(phase = StackPhase.FEEDBACK, strikes = strikes, lastError = true)
            if (strikes >= 2) {
                finishSession()
            } else {
                updateHud("Strike $strikes/2 — replaying stack!")
                job?.cancel()
                job = scope.launch {
                    delay(850L)
                    if (isPaused || finished) return@launch
                    playSequence()
                }
            }
        }
    }

    private fun updateHud(hint: String) {
        _hudState.value = GameHudState(
            progressLabel = "Stack ${sequence.size}  •  Strikes $strikes/2",
            progressFraction = (sequence.size.toFloat() / maxLength.toFloat()).coerceIn(0f, 1f),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
            statusHint = hint,
        )
    }

    private fun finishSession() {
        finished = true
        litJob?.cancel()
        _summary.value = GameSummary(
            gameId = GameId.ECHO_STACK,
            modeLabel = "Cumulative Stack",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = trials.toList(),
            customMetricLabel = "Peak Stack Length",
            customMetricValue = "$peakStack steps",
        )
    }
}

class EchoStackPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.ECHO_STACK
    override val title = "Echo Stack"
    override val category = CognitiveCategory.MEMORY
    override val accentColor = MindyColors.MemoryAmber
    override val instructionSummary =
        "Watch and listen as the harmonic sequence grows by one step each round. Reproduce the full cross-modal stack accurately."
    override val modes = listOf(
        GameModeOption("simon", "Cumulative Stack", "Adaptive starting length and playback tempo."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val startLen = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(2.5f, 5.5f, 8.5f), intArrayOf(2, 3, 4, 5))
        val toneMs = DifficultyCurves.asymptoticDecayMs(skillLevel, 520L, 175L, 5.5f)
        val maxLen = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(3.0f, 6.0f, 9.0f), intArrayOf(8, 10, 12, 16))
        return listOf(
            ParameterStat("Start stack", "$startLen steps"),
            ParameterStat("Tone pace", "$toneMs ms"),
            ParameterStat("Target cap", "$maxLen steps"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val s = size.minDimension * 0.42f
            val g = size.minDimension * 0.14f
            val colors = listOf(MindyColors.MemoryAmber, MindyColors.SpeedCyan, MindyColors.FocusViolet, MindyColors.LogicEmerald)
            colors.forEachIndexed { idx, col ->
                val r = idx / 2
                val c = idx % 2
                drawRoundRect(
                    color = col.copy(alpha = if (idx == 0) 1f else 0.4f),
                    topLeft = Offset(c * (s + g), r * (s + g)),
                    size = Size(s, s),
                    cornerRadius = CornerRadius(5.dp.toPx()),
                )
            }
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = EchoStackController(staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as EchoStackController
        val state by ctrl.uiState.collectAsState()
        val colors = listOf(MindyColors.MemoryAmber, MindyColors.SpeedCyan, MindyColors.FocusViolet, MindyColors.LogicEmerald)

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            ObsidianCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
                cornerRadius = 22.dp,
                borderColor = MindyColors.MetallicSilver.copy(alpha = 0.35f),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    for (row in 0..1) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            for (col in 0..1) {
                                val idx = row * 2 + col
                                val lit = state.litPad == idx
                                val colAccent = colors[idx]
                                val padShape = RoundedCornerShape(20.dp)
                                val bgBrush = if (lit) {
                                    Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0.0f to lerp(colAccent, Color.White, 0.35f),
                                            0.52f to colAccent,
                                            1.0f to lerp(colAccent, MindyColors.Obsidian, 0.25f),
                                        ),
                                    )
                                } else {
                                    Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0.0f to colAccent.copy(alpha = 0.20f),
                                            0.55f to MindyColors.SurfaceCard,
                                            1.0f to MindyColors.AbyssalDeep,
                                        ),
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxSize()
                                        .then(
                                            if (lit) {
                                                Modifier.shadow(
                                                    elevation = 16.dp,
                                                    shape = padShape,
                                                    ambientColor = colAccent,
                                                    spotColor = colAccent,
                                                )
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .clip(padShape)
                                        .background(bgBrush)
                                        .border(
                                            width = if (lit) 1.5.dp else 1.dp,
                                            color = if (lit) Color.White.copy(alpha = 0.65f) else colAccent.copy(alpha = 0.35f),
                                            shape = padShape,
                                        )
                                        .clickable(enabled = state.phase == StackPhase.INPUT) { ctrl.tapPad(idx) },
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            EllipticalContactShadow(width = 240.dp, height = 24.dp)
        }
    }
}
