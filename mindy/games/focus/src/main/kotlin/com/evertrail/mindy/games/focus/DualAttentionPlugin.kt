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
import java.util.Locale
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
    private var finished = false
    private var pauseStartMs = 0L
    private var pausedAccumMs = 0L
    private var roundJob: Job? = null
    private var selectStartMs = 0L
    private val trials = mutableListOf<TrialEvent>()
    private var canvasW = 1f
    private var canvasH = 1f
    private var maxTrackedTargets = 0

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(MotUiState())

    override fun start() {
        currentRound = 0
        isPaused = false
        finished = false
        pauseStartMs = 0L
        pausedAccumMs = 0L
        maxTrackedTargets = 0
        trials.clear()
        startRound()
    }

    override fun pause() {
        if (isPaused || finished) return
        isPaused = true
        pauseStartMs = System.currentTimeMillis()
        roundJob?.cancel()
    }

    override fun resume() {
        if (!isPaused || finished) return
        isPaused = false
        val delta = if (pauseStartMs > 0L) (System.currentTimeMillis() - pauseStartMs).coerceAtLeast(0L) else 0L
        pauseStartMs = 0L
        when (uiState.value.phase) {
            MotPhase.SELECT -> pausedAccumMs += delta
            MotPhase.FEEDBACK -> startRound()
            MotPhase.HIGHLIGHT, MotPhase.TRACK -> {
                currentRound = (currentRound - 1).coerceAtLeast(0)
                startRound()
            }
        }
    }

    override fun stop() {
        finished = true
        roundJob?.cancel()
        scope.cancel()
    }

    fun updateCanvasSize(w: Float, h: Float) {
        canvasW = w.coerceAtLeast(1f)
        canvasH = h.coerceAtLeast(1f)
    }

    private fun startRound() {
        if (isPaused || finished) return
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
            } while (tries < 35 && positions.any { hypot(it.first - x, it.second - y) < 0.16f })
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

        val eclipses = if (modeId == "eclipse") {
            val radius = DifficultyCurves.asymptoticApproach(skill, start = 0.10f, ceiling = 0.20f, halfLifeLevels = 6.0f)
            listOf(EclipseZone(x = 0.50f, y = 0.50f, radius = radius))
        } else {
            emptyList()
        }

        pausedAccumMs = 0L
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
            if (isPaused || finished) return@launch
            uiState.value = uiState.value.copy(phase = MotPhase.TRACK)
            updateHud(if (eclipses.isNotEmpty()) "Track through the Eclipse Zone" else "Track the target orbs")
            val trackMs = DifficultyCurves.lerpLong(skill, atL1 = 3800L, atL10 = 6800L)
            delay(trackMs)
            if (isPaused || finished) return@launch
            selectStartMs = System.currentTimeMillis()
            pausedAccumMs = 0L
            uiState.value = uiState.value.copy(phase = MotPhase.SELECT)
            updateHud("Tap all $targetCount original targets")
        }
    }

    fun stepFrame(dtSec: Float) {
        if (isPaused || finished) return
        val state = uiState.value
        if (state.phase != MotPhase.TRACK) return
        val dt = dtSec.coerceIn(0f, 0.05f)
        val minDim = canvasW.coerceAtMost(canvasH).coerceAtLeast(1f)
        val w = canvasW.coerceAtLeast(1f)
        val h = canvasH.coerceAtLeast(1f)

        // Move in isotropic pixel-scaled velocity so vertical/horizontal speeds match
        val xs = FloatArray(state.orbs.size)
        val ys = FloatArray(state.orbs.size)
        val vxs = FloatArray(state.orbs.size)
        val vys = FloatArray(state.orbs.size)
        for (i in state.orbs.indices) {
            val orb = state.orbs[i]
            var px = orb.x * w + orb.vx * minDim * dt
            var py = orb.y * h + orb.vy * minDim * dt
            var vx = orb.vx
            var vy = orb.vy
            val padX = w * 0.08f
            val padY = h * 0.08f
            if (px < padX || px > w - padX) {
                vx = -vx
                px = px.coerceIn(padX, w - padX)
            }
            if (py < padY || py > h - padY) {
                vy = -vy
                py = py.coerceIn(padY, h - padY)
            }
            xs[i] = px; ys[i] = py; vxs[i] = vx; vys[i] = vy
        }

        // Elastic orb-orb repulsion so targets never silently pass through each other
        val minSep = minDim * 0.095f
        for (i in 0 until state.orbs.size) {
            for (j in i + 1 until state.orbs.size) {
                val dx = xs[j] - xs[i]
                val dy = ys[j] - ys[i]
                val dist = hypot(dx, dy)
                if (dist > 0.001f && dist < minSep) {
                    val nx = dx / dist
                    val ny = dy / dist
                    val overlap = (minSep - dist) * 0.5f
                    xs[i] -= nx * overlap
                    ys[i] -= ny * overlap
                    xs[j] += nx * overlap
                    ys[j] += ny * overlap
                    val dvx = vxs[i] - vxs[j]
                    val dvy = vys[i] - vys[j]
                    val vn = dvx * nx + dvy * ny
                    if (vn > 0f) {
                        vxs[i] -= vn * nx
                        vys[i] -= vn * ny
                        vxs[j] += vn * nx
                        vys[j] += vn * ny
                    }
                }
            }
        }

        val moved = state.orbs.mapIndexed { i, orb ->
            orb.copy(
                x = (xs[i] / w).coerceIn(0.08f, 0.92f),
                y = (ys[i] / h).coerceIn(0.08f, 0.92f),
                vx = vxs[i],
                vy = vys[i],
            )
        }
        uiState.value = state.copy(orbs = moved)
    }

    fun handleTap(offset: Offset) {
        val state = uiState.value
        if (state.phase != MotPhase.SELECT || isPaused || finished) return
        val hitRadius = canvasW.coerceAtMost(canvasH) * 0.095f
        val tapped = state.orbs
            .map { orb -> orb to hypot(orb.x * canvasW - offset.x, orb.y * canvasH - offset.y) }
            .filter { it.second <= hitRadius }
            .minByOrNull { it.second }
            ?.first ?: return

        val nextSel = if (tapped.id in state.selectedIds) {
            state.selectedIds - tapped.id
        } else {
            state.selectedIds + tapped.id
        }
        if (nextSel.size == state.targetCount) {
            val targetIds = state.orbs.filter { it.isTarget }.map { it.id }.toSet()
            val hits = nextSel.count { it in targetIds }
            val perfect = hits == state.targetCount
            val rawRt = (System.currentTimeMillis() - selectStartMs - pausedAccumMs).coerceAtLeast(150L)
            val rt = sensory.calibrator.normalizeReactionTime(rawRt, baselineLatencyMs)
            if (perfect) {
                sensory.onHit()
                if (state.targetCount > maxTrackedTargets) maxTrackedTargets = state.targetCount
            } else {
                sensory.onError()
            }
            val preTier = staircase.currentTier
            staircase.recordTrial(perfect, weight = 1.4f)
            trials.add(
                TrialEvent(
                    isCorrect = perfect,
                    reactionTimeMs = rt,
                    difficultyTier = preTier,
                )
            )
            uiState.value = state.copy(phase = MotPhase.FEEDBACK, selectedIds = nextSel)
            updateHud(if (perfect) "Perfect lock ($hits/${state.targetCount})" else "Got $hits of ${state.targetCount}")
            roundJob?.cancel()
            roundJob = scope.launch {
                delay(1200L)
                if (isPaused || finished) return@launch
                startRound()
            }
        } else {
            sensory.haptics.rhythmPulse()
            uiState.value = state.copy(selectedIds = nextSel)
        }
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
            gameId = GameId.DUAL_ATTENTION,
            modeLabel = if (modeId == "eclipse") "Eclipse MOT" else "Classic MOT",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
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

    override val defaultWarmupTrials: Int get() = 1

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val targets = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(3.0f, 6.0f, 9.0f), intArrayOf(2, 3, 4, 5))
        val distractors = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(2.0f, 4.0f, 6.0f, 8.0f, 10.5f), intArrayOf(3, 4, 5, 6, 7, 8))
        val speed = DifficultyCurves.asymptoticApproach(skillLevel, 0.09f, 0.36f, 5.5f)
        return listOf(
            ParameterStat("Targets", "$targets / ${(targets + distractors).coerceIn(5, 13)}"),
            ParameterStat("Orb speed", "${String.format(Locale.US, "%.2f", speed)}×"),
            ParameterStat("Eclipse", if (modeId == "eclipse") "Active" else "Off"),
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
                            hypot((orb.x - z.x) * size.width, (orb.y - z.y) * size.height) < z.radius * size.minDimension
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
