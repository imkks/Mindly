package com.evertrail.mindy.games.focus

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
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
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private enum class MotPhase { HIGHLIGHT, TRACK, SELECT, FEEDBACK }

private data class MotOrb(
    val id: Int,
    val isTarget: Boolean,
    val x: Float,
    val y: Float,
    val vx: Float,
    val vy: Float,
)

private data class EclipseZone(val x: Float, val y: Float, val radius: Float)

private data class MotUiState(
    val phase: MotPhase = MotPhase.HIGHLIGHT,
    val orbs: List<MotOrb> = emptyList(),
    val eclipseZones: List<EclipseZone> = emptyList(),
    val selectedIds: Set<Int> = emptySet(),
    val targetCount: Int = 3,
)

private class DualAttentionController(
    private val modeId: String,
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val totalRounds = 6
    private var currentRound = 0
    private var isPaused = false
    private var roundJob: Job? = null
    private var selectStartMs = 0L
    private val trials = mutableListOf<TrialEvent>()
    private var canvasW = 1f
    private var canvasH = 1f
    private var maxTrackedTargets = 0

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(MotUiState())

    override fun start() {
        currentRound = 0
        trials.clear()
        startRound()
    }

    override fun pause() {
        isPaused = true
        roundJob?.cancel()
    }

    override fun resume() {
        if (!isPaused) return
        isPaused = false
        if (uiState.value.phase != MotPhase.SELECT) {
            startRound()
        }
    }

    override fun stop() {
        roundJob?.cancel()
        scope.cancel()
    }

    fun updateCanvasSize(w: Float, h: Float) {
        canvasW = w.coerceAtLeast(1f)
        canvasH = h.coerceAtLeast(1f)
    }

    private fun startRound() {
        if (isPaused) return
        if (currentRound >= totalRounds) {
            finishSession()
            return
        }
        currentRound++

        val skill = staircase.effectiveSkillLevel
        val targetCount = DifficultyCurves.bandedInt(skill, floatArrayOf(3.0f, 6.0f, 9.0f), intArrayOf(2, 3, 4, 5))
        val distractors = DifficultyCurves.bandedInt(skill, floatArrayOf(2.0f, 4.0f, 6.0f, 8.0f, 10.5f), intArrayOf(3, 4, 5, 6, 7, 8))
        val totalOrbs = (targetCount + distractors).coerceIn(5, 13)
        val speed = DifficultyCurves.asymptoticApproach(skill, start = 0.09f, ceiling = 0.36f, halfLifeLevels = 5.5f)

        val positions = mutableListOf<Pair<Float, Float>>()
        val orbs = (0 until totalOrbs).map { id ->
            var x: Float
            var y: Float
            var tries = 0
            do {
                x = 0.14f + Random.nextFloat() * 0.72f
                y = 0.14f + Random.nextFloat() * 0.72f
                tries++
            } while (tries < 25 && positions.any { hypot(it.first - x, it.second - y) < 0.16f })
            positions.add(x to y)
            val ang = Random.nextDouble() * Math.PI * 2.0
            MotOrb(
                id = id,
                isTarget = id < targetCount,
                x = x,
                y = y,
                vx = (cos(ang) * speed).toFloat(),
                vy = (sin(ang) * speed).toFloat(),
            )
        }

        val eclipses = if (modeId == "eclipse" && skill >= 2.5f) {
            val radius = DifficultyCurves.asymptoticApproach(skill, start = 0.10f, ceiling = 0.20f, halfLifeLevels = 6.0f)
            listOf(EclipseZone(x = 0.50f, y = 0.50f, radius = radius))
        } else {
            emptyList()
        }

        uiState.value = MotUiState(
            phase = MotPhase.HIGHLIGHT,
            orbs = orbs,
            eclipseZones = eclipses,
            selectedIds = emptySet(),
            targetCount = targetCount,
        )
        updateHud("Memorize the $targetCount glowing violet orbs")

        roundJob?.cancel()
        roundJob = scope.launch {
            delay(2000L)
            uiState.value = uiState.value.copy(phase = MotPhase.TRACK)
            updateHud(if (eclipses.isNotEmpty()) "Track through the Eclipse Zone" else "Track the target orbs")
            val trackMs = DifficultyCurves.lerpLong(skill, atL1 = 3800L, atL10 = 6800L)
            delay(trackMs)
            selectStartMs = System.currentTimeMillis()
            uiState.value = uiState.value.copy(phase = MotPhase.SELECT)
            updateHud("Tap all $targetCount original targets")
        }
    }

    fun stepFrame(dtSec: Float) {
        if (isPaused) return
        val state = uiState.value
        if (state.phase != MotPhase.TRACK) return
        val dt = dtSec.coerceIn(0f, 0.05f)
        val moved = state.orbs.map { orb ->
            var nx = orb.x + orb.vx * dt
            var ny = orb.y + orb.vy * dt
            var nvx = orb.vx
            var nvy = orb.vy
            if (nx < 0.08f || nx > 0.92f) {
                nvx = -nvx
                nx = nx.coerceIn(0.08f, 0.92f)
            }
            if (ny < 0.08f || ny > 0.92f) {
                nvy = -nvy
                ny = ny.coerceIn(0.08f, 0.92f)
            }
            orb.copy(x = nx, y = ny, vx = nvx, vy = nvy)
        }
        uiState.value = state.copy(orbs = moved)
    }

    fun handleTap(offset: Offset) {
        val state = uiState.value
        if (state.phase != MotPhase.SELECT || isPaused) return
        val hitRadius = canvasW.coerceAtMost(canvasH) * 0.095f
        val tapped = state.orbs.firstOrNull { orb ->
            hypot(orb.x * canvasW - offset.x, orb.y * canvasH - offset.y) <= hitRadius
        } ?: return

        val nextSel = if (tapped.id in state.selectedIds) {
            state.selectedIds - tapped.id
        } else {
            state.selectedIds + tapped.id
        }
        sensory.haptics.rhythmPulse()
        uiState.value = state.copy(selectedIds = nextSel)

        if (nextSel.size == state.targetCount) {
            val targetIds = state.orbs.filter { it.isTarget }.map { it.id }.toSet()
            val hits = nextSel.count { it in targetIds }
            val perfect = hits == state.targetCount
            val rt = sensory.calibrator.normalizeReactionTime(
                System.currentTimeMillis() - selectStartMs,
                baselineLatencyMs,
            )
            if (perfect) {
                sensory.onHit()
                if (state.targetCount > maxTrackedTargets) maxTrackedTargets = state.targetCount
            } else {
                sensory.onError()
            }
            staircase.recordTrial(perfect, weight = 1.4f)
            trials.add(
                TrialEvent(
                    isCorrect = perfect,
                    reactionTimeMs = rt,
                    difficultyTier = staircase.currentTier,
                )
            )
            uiState.value = state.copy(phase = MotPhase.FEEDBACK, selectedIds = nextSel)
            updateHud(if (perfect) "Perfect lock ($hits/${state.targetCount})" else "Got $hits of ${state.targetCount}")
            roundJob?.cancel()
            roundJob = scope.launch {
                delay(1200L)
                startRound()
            }
        }
    }

    private fun updateHud(hint: String) {
        _hudState.value = GameHudState(
            progressLabel = "Round $currentRound / $totalRounds",
            progressFraction = (currentRound - 1).coerceAtLeast(0).toFloat() / totalRounds.toFloat(),
            currentTier = staircase.currentTier,
            accuracyPercent = (staircase.overallAccuracy * 100f).roundToInt(),
            statusHint = hint,
        )
    }

    private fun finishSession() {
        _summary.value = GameSummary(
            gameId = GameId.DUAL_ATTENTION,
            modeLabel = if (modeId == "eclipse") "Eclipse MOT" else "Classic MOT",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            trials = trials.toList(),
            customMetricLabel = "Max Tracked Orbs",
            customMetricValue = if (maxTrackedTargets > 0) "$maxTrackedTargets orbs" else "—",
        )
    }
}

class DualAttentionPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.DUAL_ATTENTION
    override val title = "Dual Attention"
    override val category = CognitiveCategory.FOCUS
    override val accentColor = MindyColors.FocusViolet
    override val instructionSummary =
        "Memorize the highlighted violet orbs, track them smoothly as they weave (even behind the dark Eclipse Zone), then tap them when motion stops."
    override val modes = listOf(
        GameModeOption("eclipse", "Eclipse MOT", "Orbs vanish briefly inside the central Eclipse Zone."),
        GameModeOption("classic", "Classic MOT", "Unoccluded Multiple Object Tracking."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val targets = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(3.0f, 6.0f, 9.0f), intArrayOf(2, 3, 4, 5))
        val distractors = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(2.0f, 4.0f, 6.0f, 8.0f, 10.5f), intArrayOf(3, 4, 5, 6, 7, 8))
        val speed = DifficultyCurves.asymptoticApproach(skillLevel, 0.09f, 0.36f, 5.5f)
        return listOf(
            ParameterStat("Targets", "$targets / ${(targets + distractors).coerceIn(5, 13)}"),
            ParameterStat("Orb speed", "${"%.2f".format(speed)}×"),
            ParameterStat("Eclipse", if (modeId == "eclipse" && skillLevel >= 2.5f) "Active" else "Off"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val c = Offset(size.width / 2f, size.height / 2f)
            drawCircle(MindyColors.Hairline, size.minDimension * 0.24f, c, style = Stroke(1.5.dp.toPx()))
            drawCircle(MindyColors.FocusViolet, 6.dp.toPx(), Offset(size.width * 0.24f, size.height * 0.3f))
            drawCircle(MindyColors.FocusViolet, 6.dp.toPx(), Offset(size.width * 0.76f, size.height * 0.68f))
            drawCircle(MindyColors.TextMuted.copy(alpha = 0.5f), 5.dp.toPx(), Offset(size.width * 0.72f, size.height * 0.28f))
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = DualAttentionController(modeId, staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as DualAttentionController
        val state by ctrl.uiState.collectAsState()

        LaunchedEffect(ctrl) {
            var last = 0L
            while (true) {
                withFrameNanos { nanos ->
                    if (last != 0L) ctrl.stepFrame((nanos - last) / 1_000_000_000f)
                    last = nanos
                }
            }
        }

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ObsidianCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                cornerRadius = 22.dp,
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(ctrl) { detectTapGestures { ctrl.handleTap(it) } },
                ) {
                    ctrl.updateCanvasSize(size.width, size.height)
                    val orbR = size.minDimension * 0.044f

                    // Draw orbs first so Eclipse Zones occlude them during TRACK
                    state.orbs.forEach { orb ->
                        val center = Offset(orb.x * size.width, orb.y * size.height)
                        val isHiddenInEclipse = state.phase == MotPhase.TRACK && state.eclipseZones.any { z ->
                            hypot(orb.x - z.x, orb.y - z.y) < z.radius
                        }
                        if (isHiddenInEclipse) return@forEach

                        val isSelected = orb.id in state.selectedIds
                        val color = when (state.phase) {
                            MotPhase.HIGHLIGHT -> if (orb.isTarget) MindyColors.FocusViolet else MindyColors.SurfaceElevated
                            MotPhase.TRACK -> MindyColors.TextSecondary.copy(alpha = 0.72f)
                            MotPhase.SELECT -> if (isSelected) MindyColors.FocusViolet else MindyColors.SurfaceElevated
                            MotPhase.FEEDBACK -> when {
                                orb.isTarget && isSelected -> MindyColors.LogicEmerald
                                orb.isTarget -> MindyColors.MemoryAmber
                                isSelected -> MindyColors.SignalCoral
                                else -> MindyColors.SurfaceElevated.copy(alpha = 0.45f)
                            }
                        }
                        if (state.phase == MotPhase.HIGHLIGHT && orb.isTarget) {
                            drawCircle(MindyColors.FocusViolet.copy(alpha = 0.28f), orbR * 1.8f, center)
                        }
                        drawCircle(color, orbR, center)
                        drawCircle(
                            color = if (isSelected || (state.phase == MotPhase.HIGHLIGHT && orb.isTarget)) MindyColors.TextPrimary else MindyColors.Hairline,
                            radius = orbR,
                            center = center,
                            style = Stroke(1.8.dp.toPx()),
                        )
                    }

                    // Draw Eclipse Zones on top
                    state.eclipseZones.forEach { zone ->
                        val c = Offset(zone.x * size.width, zone.y * size.height)
                        val r = zone.radius * size.minDimension
                        drawCircle(MindyColors.Obsidian, r, c)
                        drawCircle(MindyColors.FocusViolet.copy(alpha = 0.35f), r, c, style = Stroke(2.dp.toPx()))
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            EllipticalContactShadow(width = 220.dp, height = 24.dp)
        }
    }
}
