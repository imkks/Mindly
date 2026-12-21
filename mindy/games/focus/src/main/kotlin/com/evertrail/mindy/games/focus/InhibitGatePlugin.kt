package com.evertrail.mindy.games.focus

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.evertrail.mindy.core.designsystem.EllipticalContactShadow
import com.evertrail.mindy.core.designsystem.MindyColors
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

private enum class GateSignal { IDLE, GO, STOP, HIT, MISS }

private data class GateUiState(
    val signal: GateSignal = GateSignal.IDLE,
    val isSartMode: Boolean = false,
    val feedbackText: String = "",
)

private class InhibitGateController(
    private val modeId: String,
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val isSart = modeId == "sart"
    private val totalTrials = if (isSart) 24 else 20
    private var currentTrial = 0
    private var isPaused = false
    private var finished = false
    private var job: Job? = null
    private var trialStartMs = 0L
    private var responded = false
    private var isStopTrial = false
    private var stopTrialsSoFar = 0
    private var scheduledStopIndices: Set<Int> = emptySet()
    private var currentSsdMs = (staircase.customStateFloat?.toLong() ?: 160L).coerceIn(100L, 460L)
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(GateUiState(isSartMode = isSart))

    override fun start() {
        currentTrial = 0
        stopTrialsSoFar = 0
        isPaused = false
        finished = false
        trials.clear()
        val skill = staircase.effectiveSkillLevel
        val minStops = if (isSart) 3 else 4
        val eligibleStart = if (isSart) 4 else 3
        val targetStops = ((totalTrials - eligibleStart + 1) * DifficultyCurves.asymptoticApproach(
            skill,
            start = if (isSart) 0.14f else 0.22f,
            ceiling = if (isSart) 0.24f else 0.34f,
            halfLifeLevels = 6.0f,
        )).roundToInt().coerceIn(minStops, totalTrials / 2)
        scheduledStopIndices = (eligibleStart..totalTrials).shuffled().take(targetStops).toSet()
        currentSsdMs = (staircase.customStateFloat?.toLong() ?: DifficultyCurves.lerpLong(skill, 160L, 340L)).coerceIn(100L, 460L)
        nextTrial()
    }

    override fun pause() {
        isPaused = true
        job?.cancel()
    }

    override fun resume() {
        if (!isPaused || finished) return
        isPaused = false
        // Replay the interrupted trial instead of skipping it
        if (currentTrial > 0) currentTrial--
        nextTrial()
    }

    override fun stop() {
        finished = true
        job?.cancel()
        scope.cancel()
    }

    private fun nextTrial() {
        if (isPaused || finished) return
        if (currentTrial >= totalTrials) {
            finishSession()
            return
        }
        currentTrial++
        responded = false
        val skill = staircase.effectiveSkillLevel
        isStopTrial = currentTrial in scheduledStopIndices
        if (isStopTrial) stopTrialsSoFar++

        uiState.value = GateUiState(signal = GateSignal.IDLE, isSartMode = isSart)
        updateHud(if (isSart) "Tap steady violet rings • HOLD on broken rings" else "Tap GO • FREEZE on Signal Coral")

        val goWindowMs = DifficultyCurves.asymptoticDecayMs(skill, startMs = 1150L, floorMs = 520L, halfLifeLevels = 5.5f)
        val sartWindowMs = DifficultyCurves.asymptoticDecayMs(skill, startMs = 1250L, floorMs = 680L, halfLifeLevels = 6.0f)
        job?.cancel()
        job = scope.launch {
            val isi = if (isSart) {
                DifficultyCurves.asymptoticDecayMs(skill, startMs = 720L, floorMs = 420L, halfLifeLevels = 6.0f)
            } else {
                380L + Random.nextLong(260L)
            }
            delay(isi)
            if (isPaused || finished) return@launch
            trialStartMs = System.currentTimeMillis()
            if (isSart) {
                uiState.value = GateUiState(
                    signal = if (isStopTrial) GateSignal.STOP else GateSignal.GO,
                    isSartMode = true,
                )
                delay(sartWindowMs)
            } else {
                uiState.value = GateUiState(signal = GateSignal.GO, isSartMode = false)
                if (isStopTrial) {
                    delay(currentSsdMs)
                    if (!responded && !isPaused && !finished) {
                        uiState.value = uiState.value.copy(signal = GateSignal.STOP)
                        sensory.audio.playBrake()
                    }
                    delay((goWindowMs - currentSsdMs).coerceAtLeast(450L))
                } else {
                    delay(goWindowMs)
                }
            }

            if (!responded && !isPaused && !finished) {
                if (isStopTrial) {
                    // Successful inhibition! Log pre-update SSD and keep SART isolated from SST SSD.
                    val trialSsd = currentSsdMs
                    sensory.haptics.brakeSuccess()
                    if (!isSart) {
                        currentSsdMs = (currentSsdMs + 25L).coerceAtMost(460L)
                        staircase.customStateFloat = currentSsdMs.toFloat()
                    }
                    uiState.value = uiState.value.copy(signal = GateSignal.HIT, feedbackText = "Clean brake")
                    record(correct = true, rt = 0L, stop = true, usedSsdMs = trialSsd)
                } else {
                    // Missed a GO prompt
                    sensory.onError()
                    uiState.value = uiState.value.copy(signal = GateSignal.MISS, feedbackText = "Too slow")
                    record(correct = false, rt = 0L, stop = false, usedSsdMs = null)
                }
                delay(320L)
            }
            nextTrial()
        }
    }

    fun onTap() {
        if (isPaused || finished || responded) return
        val sig = uiState.value.signal
        if (sig != GateSignal.GO && sig != GateSignal.STOP) return

        responded = true
        job?.cancel()
        val rt = sensory.calibrator.normalizeReactionTime(
            System.currentTimeMillis() - trialStartMs,
            baselineLatencyMs,
        )

        if (isStopTrial) {
            // Failed to brake on Stop signal — log pre-update SSD and don't corrupt SST SSD from SART
            val trialSsd = currentSsdMs
            sensory.onError()
            if (!isSart) {
                currentSsdMs = (currentSsdMs - 30L).coerceAtLeast(100L)
                staircase.customStateFloat = currentSsdMs.toFloat()
            }
            uiState.value = uiState.value.copy(signal = GateSignal.MISS, feedbackText = "Impulsive tap")
            record(correct = false, rt = rt, stop = true, usedSsdMs = trialSsd)
        } else {
            sensory.onHit()
            uiState.value = uiState.value.copy(signal = GateSignal.HIT, feedbackText = "$rt ms")
            record(correct = true, rt = rt, stop = false, usedSsdMs = null)
        }

        job = scope.launch {
            delay(320L)
            if (isPaused || finished) return@launch
            nextTrial()
        }
    }

    private fun record(correct: Boolean, rt: Long, stop: Boolean, usedSsdMs: Long?) {
        val tierBefore = staircase.currentTier
        val targetGoRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 700L, floorMs = 310L, halfLifeLevels = 6.0f)
        staircase.recordTrial(correct, reactionTimeMs = if (stop) null else rt, targetRtMs = targetGoRt)
        trials.add(
            TrialEvent(
                isCorrect = correct,
                reactionTimeMs = rt,
                isStopTrial = stop,
                stopSignalDelayMs = if (stop && !isSart) usedSsdMs else null,
                difficultyTier = tierBefore,
            )
        )
        updateHud(uiState.value.feedbackText)
    }

    private fun updateHud(hint: String) {
        _hudState.value = GameHudState(
            progressLabel = "Pulse $currentTrial / $totalTrials",
            progressFraction = (currentTrial - 1).coerceAtLeast(0).toFloat() / totalTrials.toFloat(),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
            statusHint = hint,
        )
    }

    private fun finishSession() {
        finished = true
        val ssrt = TelemetryCalculator.computeSsrtMs(trials)
        _summary.value = GameSummary(
            gameId = GameId.INHIBIT_GATE,
            modeLabel = if (isSart) "Stillwater (SART)" else "Rapid Brake (SST)",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = trials.toList(),
            customMetricLabel = if (isSart) "Vigilance Stability" else "Estimated SSRT",
            customMetricValue = if (isSart) {
                TelemetryCalculator.computeFocusStability(trials)?.let { "$it / 100" } ?: "—"
            } else {
                ssrt?.let { "$it ms" } ?: "—"
            },
        )
    }
}

class InhibitGatePlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.INHIBIT_GATE
    override val title = "Inhibit Gate"
    override val category = CognitiveCategory.FOCUS
    override val accentColor = MindyColors.FocusViolet
    override val instructionSummary =
        "Tap anywhere on the ring for every GO pulse — but freeze your thumb instantly when Signal Coral (or a broken ring in Stillwater mode) appears."
    override val modes = listOf(
        GameModeOption("sst", "Rapid Brake (SST)", "Fast pulses with sudden Signal Coral stop cues measuring SSRT."),
        GameModeOption("sart", "Stillwater (SART)", "Calm, slow rhythm with rare broken rings to beat mind-wandering."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val isSart = modeId == "sart"
        val windowMs = if (isSart) {
            DifficultyCurves.asymptoticDecayMs(skillLevel, 1250L, 680L, 6.0f)
        } else {
            DifficultyCurves.asymptoticDecayMs(skillLevel, 1150L, 520L, 5.5f)
        }
        val stopPct = (DifficultyCurves.asymptoticApproach(skillLevel, if (isSart) 0.14f else 0.20f, if (isSart) 0.24f else 0.34f, 6.0f) * 100f).roundToInt()
        return listOf(
            ParameterStat("Go window", "$windowMs ms"),
            ParameterStat("Stop rate", "$stopPct%"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val c = Offset(size.width / 2f, size.height / 2f)
            drawCircle(MindyColors.FocusViolet.copy(alpha = 0.25f), size.minDimension * 0.4f, c, style = Stroke(2.dp.toPx()))
            drawCircle(MindyColors.SignalCoral, size.minDimension * 0.16f, c)
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = InhibitGateController(modeId, staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as InhibitGateController
        val state by ctrl.uiState.collectAsState()

        Column(
            modifier = modifier
                .fillMaxSize()
                .pointerInput(ctrl) { detectTapGestures { ctrl.onTap() } }
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Canvas(modifier = Modifier.size(250.dp)) {
                val c = Offset(size.width / 2f, size.height / 2f)
                val r = size.minDimension * 0.44f
                val specCenter = Offset(c.x - r * 0.28f, c.y - r * 0.44f)

                val haloColor = when (state.signal) {
                    GateSignal.STOP, GateSignal.MISS -> MindyColors.SignalCoral
                    GateSignal.HIT -> MindyColors.LogicEmerald
                    GateSignal.GO -> MindyColors.FocusViolet
                    GateSignal.IDLE -> MindyColors.MetallicSilver
                }
                // Ambient energy halo behind sphere
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(haloColor.copy(alpha = 0.26f), Color.Transparent),
                        center = c,
                        radius = size.minDimension * 0.5f,
                    ),
                    radius = size.minDimension * 0.5f,
                    center = c,
                )
                // 3D machined glass-and-navy chamber orb
                drawCircle(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to Color.White.copy(alpha = 0.22f),
                            0.32f to MindyColors.SurfaceGlassTop,
                            0.72f to MindyColors.SurfaceCard,
                            1.0f to MindyColors.AbyssalDeep,
                        ),
                        center = specCenter,
                        radius = r * 1.4f,
                    ),
                    radius = r,
                    center = c,
                )
                // Brushed metallic silver outer rim bevel
                drawCircle(
                    brush = Brush.verticalGradient(
                        listOf(
                            MindyColors.MetallicSilver.copy(alpha = 0.55f),
                            MindyColors.Hairline,
                        ),
                    ),
                    radius = r,
                    center = c,
                    style = Stroke(width = 2.dp.toPx()),
                )

                when (state.signal) {
                    GateSignal.IDLE -> {
                        drawCircle(MindyColors.Hairline, r * 0.58f, c, style = Stroke(2.dp.toPx()))
                    }
                    GateSignal.GO -> {
                        drawCircle(MindyColors.FocusViolet.copy(alpha = 0.20f), r * 0.86f, c)
                        drawCircle(MindyColors.FocusViolet, r * 0.66f, c, style = Stroke(6.dp.toPx()))
                    }
                    GateSignal.STOP -> {
                        if (state.isSartMode) {
                            // Subtle broken ring anomaly aligned inside the orb for SART vigilance
                            val ringR = r * 0.66f
                            drawArc(
                                color = MindyColors.SignalCoral,
                                startAngle = 25f,
                                sweepAngle = 310f,
                                useCenter = false,
                                topLeft = Offset(c.x - ringR, c.y - ringR),
                                size = Size(ringR * 2f, ringR * 2f),
                                style = Stroke(7.dp.toPx()),
                            )
                        } else {
                            drawCircle(MindyColors.SignalCoral.copy(alpha = 0.24f), r * 0.90f, c)
                            drawCircle(MindyColors.SignalCoral, r * 0.72f, c, style = Stroke(6.dp.toPx()))
                        }
                    }
                    GateSignal.HIT -> {
                        drawCircle(MindyColors.LogicEmerald.copy(alpha = 0.20f), r * 0.86f, c)
                        drawCircle(MindyColors.LogicEmerald, r * 0.66f, c, style = Stroke(5.dp.toPx()))
                    }
                    GateSignal.MISS -> {
                        drawCircle(MindyColors.SignalCoral.copy(alpha = 0.22f), r * 0.86f, c)
                        drawCircle(MindyColors.SignalCoral, r * 0.66f, c, style = Stroke(5.dp.toPx()))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            EllipticalContactShadow(width = 180.dp, height = 24.dp)
            Spacer(Modifier.height(20.dp))
            if (state.signal == GateSignal.STOP) {
                Box(
                    modifier = Modifier
                        .shadow(
                            elevation = 14.dp,
                            shape = RoundedCornerShape(50),
                            ambientColor = MindyColors.SignalCoral,
                            spotColor = MindyColors.SignalCoral,
                        )
                        .clip(RoundedCornerShape(50))
                        .background(MindyColors.SignalCoral)
                        .padding(horizontal = 28.dp, vertical = 10.dp),
                ) {
                    Text(
                        text = "HOLD!",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MindyColors.Obsidian,
                    )
                }
            } else {
                Text(
                    text = when (state.signal) {
                        GateSignal.GO -> "TAP"
                        GateSignal.HIT, GateSignal.MISS -> state.feedbackText
                        GateSignal.IDLE -> "…"
                        GateSignal.STOP -> "HOLD!"
                    },
                    style = MaterialTheme.typography.headlineMedium,
                    color = when (state.signal) {
                        GateSignal.MISS -> MindyColors.SignalCoral
                        GateSignal.HIT -> MindyColors.LogicEmerald
                        else -> MindyColors.FocusViolet
                    },
                )
            }
        }
    }
}
