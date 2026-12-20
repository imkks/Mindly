package com.evertrail.mindy.games.memory

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.evertrail.mindy.core.designsystem.EllipticalContactShadow
import com.evertrail.mindy.core.designsystem.MachinedTouchPad
import com.evertrail.mindy.core.designsystem.MindyColors
import com.evertrail.mindy.core.designsystem.ObsidianCard
import com.evertrail.mindy.core.designsystem.rememberReducedMotion
import com.evertrail.mindy.core.neuro.AdaptiveStaircase
import com.evertrail.mindy.core.neuro.CognitiveCategory
import com.evertrail.mindy.core.neuro.GameId
import com.evertrail.mindy.core.neuro.TelemetryCalculator
import com.evertrail.mindy.core.neuro.TrialEvent
import com.evertrail.mindy.core.sensory.SensoryBridge
import com.evertrail.mindy.engine.gamehost.BrainGamePlugin
import com.evertrail.mindy.engine.gamehost.GameController
import com.evertrail.mindy.engine.gamehost.GameHudState
import com.evertrail.mindy.engine.gamehost.GameModeOption
import com.evertrail.mindy.engine.gamehost.GameSummary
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

private data class NBackStep(val position: Int, val symbolIndex: Int)

private data class EchoGridUiState(
    val activePosition: Int? = null,
    val activeSymbolLabel: String = "",
    val nLevel: Int = 2,
    val isDualMode: Boolean = true,
    val pressedPos: Boolean = false,
    val pressedAudio: Boolean = false,
    val lastPosCorrect: Boolean? = null,
    val lastAudioCorrect: Boolean? = null,
    val stepIndex: Int = 0,
    val totalSteps: Int = 18,
    val isStimulusVisible: Boolean = false,
)

private class EchoGridController(
    private val modeId: String,
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val isDual = modeId != "spatial_only"
    private val nLevel = if (staircase.currentTier >= 4) 3 else 2
    private val totalSteps = 16 + nLevel
    private val symbols = listOf("C", "D", "E", "G", "A", "H")
    private val sequence = mutableListOf<NBackStep>()
    private val trials = mutableListOf<TrialEvent>()
    private var stepIdx = -1
    private var stepStartMs = 0L
    private var isPaused = false
    private var job: Job? = null
    private var pressedPosThisStep = false
    private var pressedAudioThisStep = false
    private var posRt = 0L
    private var audioRt = 0L

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(EchoGridUiState(nLevel = nLevel, isDualMode = isDual, totalSteps = totalSteps))

    override fun start() {
        trials.clear()
        sequence.clear()
        stepIdx = -1
        generateSequence()
        runLoop()
    }

    override fun pause() {
        isPaused = true
        job?.cancel()
    }

    override fun resume() {
        if (!isPaused) return
        isPaused = false
        runLoop()
    }

    override fun stop() {
        job?.cancel()
        scope.cancel()
    }

    private fun generateSequence() {
        for (i in 0 until totalSteps) {
            val pos = if (i >= nLevel && Random.nextFloat() < 0.34f) {
                sequence[i - nLevel].position
            } else {
                Random.nextInt(9)
            }
            val sym = if (i >= nLevel && Random.nextFloat() < 0.34f) {
                sequence[i - nLevel].symbolIndex
            } else {
                Random.nextInt(symbols.size)
            }
            sequence.add(NBackStep(pos, sym))
        }
    }

    private fun runLoop() {
        job?.cancel()
        job = scope.launch {
            while (stepIdx + 1 < totalSteps && !isPaused) {
                stepIdx++
                pressedPosThisStep = false
                pressedAudioThisStep = false
                posRt = 0L
                audioRt = 0L
                val step = sequence[stepIdx]
                stepStartMs = System.currentTimeMillis()

                if (isDual) sensory.onTone(step.symbolIndex) else sensory.haptics.rhythmPulse()

                uiState.value = EchoGridUiState(
                    activePosition = step.position,
                    activeSymbolLabel = symbols[step.symbolIndex],
                    nLevel = nLevel,
                    isDualMode = isDual,
                    stepIndex = stepIdx + 1,
                    totalSteps = totalSteps,
                    isStimulusVisible = true,
                )
                updateHud(
                    if (stepIdx < nLevel) "Remember step ${stepIdx + 1} (warming up…)"
                    else "Match $nLevel steps back!"
                )

                delay(900L)
                uiState.value = uiState.value.copy(isStimulusVisible = false, activePosition = null)
                delay(1450L)

                if (stepIdx >= nLevel) {
                    evaluateStep(stepIdx)
                }
            }
            if (!isPaused && stepIdx + 1 >= totalSteps) {
                finishSession()
            }
        }
    }

    fun pressPositionMatch() {
        if (stepIdx < nLevel || pressedPosThisStep || isPaused) return
        pressedPosThisStep = true
        posRt = sensory.calibrator.normalizeReactionTime(System.currentTimeMillis() - stepStartMs, baselineLatencyMs)
        sensory.haptics.hit()
        uiState.value = uiState.value.copy(pressedPos = true)
    }

    fun pressAudioMatch() {
        if (!isDual || stepIdx < nLevel || pressedAudioThisStep || isPaused) return
        pressedAudioThisStep = true
        audioRt = sensory.calibrator.normalizeReactionTime(System.currentTimeMillis() - stepStartMs, baselineLatencyMs)
        sensory.haptics.hit()
        uiState.value = uiState.value.copy(pressedAudio = true)
    }

    private fun evaluateStep(idx: Int) {
        val current = sequence[idx]
        val anchor = sequence[idx - nLevel]
        val posMatch = current.position == anchor.position
        val audioMatch = current.symbolIndex == anchor.symbolIndex

        val posOk = pressedPosThisStep == posMatch
        val audioOk = if (isDual) pressedAudioThisStep == audioMatch else true

        val overall = posOk && audioOk
        val isLure = idx >= nLevel + 1 && (current.position == sequence[idx - nLevel - 1].position || current.position == sequence[idx - nLevel + 1].position)
        val rt = if (posRt > 0L) posRt else audioRt

        if (overall) sensory.onHit() else if (pressedPosThisStep || pressedAudioThisStep || posMatch || (isDual && audioMatch)) sensory.onError()

        staircase.recordTrial(overall)
        trials.add(
            TrialEvent(
                isCorrect = overall,
                reactionTimeMs = rt,
                isLureTrial = isLure,
                difficultyTier = staircase.currentTier,
            )
        )
        uiState.value = uiState.value.copy(
            lastPosCorrect = posOk,
            lastAudioCorrect = if (isDual) audioOk else null,
        )
    }

    private fun updateHud(hint: String) {
        _hudState.value = GameHudState(
            progressLabel = "${nLevel}-Back  •  ${stepIdx + 1} / $totalSteps",
            progressFraction = (stepIdx + 1).toFloat() / totalSteps.toFloat(),
            currentTier = staircase.currentTier,
            accuracyPercent = (staircase.overallAccuracy * 100f).roundToInt(),
            statusHint = hint,
        )
    }

    private fun finishSession() {
        _summary.value = GameSummary(
            gameId = GameId.ECHO_GRID,
            modeLabel = if (isDual) "Dual $nLevel-Back" else "Spatial $nLevel-Back",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            trials = trials.toList(),
            customMetricLabel = "Active N-Back Span",
            customMetricValue = "$nLevel-Back",
        )
    }
}

class EchoGridPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.ECHO_GRID
    override val title = "Echo Grid"
    override val category = CognitiveCategory.MEMORY
    override val accentColor = MindyColors.MemoryAmber
    override val instructionSummary =
        "Watch glowing tiles on the 3×3 grid and listen to each chime. Tap POSITION if the tile matches N steps ago, and SOUND if the chime/letter matches N steps ago."
    override val modes = listOf(
        GameModeOption("dual", "Dual N-Back", "Simultaneous tile position + pentatonic sound/letter stream."),
        GameModeOption("spatial_only", "Spatial N-Back", "Single-channel position recall (quiet environments)."),
    )

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val gap = 4.dp.toPx()
            val cell = (size.minDimension - gap * 2f) / 3f
            for (r in 0..2) {
                for (c in 0..2) {
                    val lit = (r == 0 && c == 2) || (r == 2 && c == 1)
                    drawRoundRect(
                        color = if (lit) MindyColors.MemoryAmber else MindyColors.SurfaceElevated,
                        topLeft = Offset(c * (cell + gap), r * (cell + gap)),
                        size = Size(cell, cell),
                        cornerRadius = CornerRadius(4.dp.toPx()),
                    )
                }
            }
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = EchoGridController(modeId, staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as EchoGridController
        val state by ctrl.uiState.collectAsState()
        val reducedMotion = rememberReducedMotion()

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            // Perspective-tilted 3x3 machined navy matrix plinth
            ObsidianCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .graphicsLayer {
                        if (!reducedMotion) {
                            rotationX = 10f
                            cameraDistance = 14f * density
                        }
                    },
                cornerRadius = 22.dp,
                borderColor = MindyColors.MetallicSilver.copy(alpha = 0.35f),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    for (row in 0..2) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            for (col in 0..2) {
                                val idx = row * 3 + col
                                val isLit = state.isStimulusVisible && state.activePosition == idx
                                val cellShape = RoundedCornerShape(16.dp)
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxSize()
                                        .then(
                                            if (isLit) {
                                                Modifier.shadow(
                                                    elevation = 14.dp,
                                                    shape = cellShape,
                                                    ambientColor = MindyColors.HyperOrange,
                                                    spotColor = MindyColors.HyperGold,
                                                )
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .clip(cellShape)
                                        .background(
                                            if (isLit) {
                                                Brush.verticalGradient(
                                                    colorStops = arrayOf(
                                                        0.0f to MindyColors.HyperGold,
                                                        0.52f to MindyColors.HyperAmber,
                                                        1.0f to MindyColors.HyperOrange,
                                                    ),
                                                )
                                            } else {
                                                Brush.verticalGradient(
                                                    listOf(MindyColors.AbyssalDeep, MindyColors.AbyssalDeep),
                                                )
                                            },
                                        )
                                        .border(
                                            width = 1.dp,
                                            color = if (isLit) Color.White.copy(alpha = 0.55f) else MindyColors.Hairline,
                                            shape = cellShape,
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (isLit && state.isDualMode) {
                                        Text(
                                            text = state.activeSymbolLabel,
                                            style = MaterialTheme.typography.headlineMedium,
                                            color = MindyColors.Obsidian,
                                            fontWeight = FontWeight.Bold,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            EllipticalContactShadow(width = 240.dp, height = 24.dp)
            Spacer(Modifier.height(22.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                NBackTriggerButton(
                    label = "POSITION",
                    active = state.pressedPos,
                    accentColor = MindyColors.MemoryAmber,
                    modifier = Modifier.weight(1f),
                    onClick = { ctrl.pressPositionMatch() },
                )
                if (state.isDualMode) {
                    NBackTriggerButton(
                        label = "SOUND",
                        active = state.pressedAudio,
                        accentColor = MindyColors.SpeedCyan,
                        modifier = Modifier.weight(1f),
                        onClick = { ctrl.pressAudioMatch() },
                    )
                }
            }
        }
    }
}

@Composable
private fun NBackTriggerButton(
    label: String,
    active: Boolean,
    accentColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    MachinedTouchPad(
        accentColor = accentColor,
        onClick = onClick,
        modifier = modifier,
        height = 76.dp,
        active = active,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = if (active) accentColor else MindyColors.TextPrimary,
        )
    }
}
