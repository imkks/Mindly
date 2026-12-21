package com.evertrail.mindy.games.memory

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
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
import com.evertrail.mindy.engine.gamehost.IsometricProjection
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
import kotlin.math.PI
import kotlin.math.roundToInt

private enum class RoomPhase { STUDY, ROTATE, RECALL, FEEDBACK }

private data class RoomUiState(
    val phase: RoomPhase = RoomPhase.STUDY,
    val gridSize: Int = 3,
    val targetTiles: Set<Pair<Int, Int>> = emptySet(),
    val selectedTiles: Set<Pair<Int, Int>> = emptySet(),
    val targetYawDeg: Float = 38f,
    val rotationDeltaDeg: Int = 90,
)

private class RoomRecall3DController(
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
    private var job: Job? = null
    private var recallStartMs = 0L
    private val trials = mutableListOf<TrialEvent>()
    private var lastScale = 64f
    private var lastOrigin = Offset.Zero
    private var currentYawRad = 0f

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(RoomUiState())

    override fun start() {
        currentRound = 0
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
            RoomPhase.RECALL -> pausedAccumMs += delta
            RoomPhase.FEEDBACK -> nextRound()
            RoomPhase.STUDY, RoomPhase.ROTATE -> {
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

    fun updateTransform(scale: Float, origin: Offset, yawRad: Float) {
        lastScale = scale
        lastOrigin = origin
        currentYawRad = yawRad
    }

    private fun nextRound() {
        if (isPaused || finished) return
        if (currentRound >= totalRounds) {
            finishSession()
            return
        }
        currentRound++
        val skill = staircase.effectiveSkillLevel
        val size = DifficultyCurves.bandedInt(skill, floatArrayOf(4.0f, 8.2f), intArrayOf(3, 4, 5))
        val count = DifficultyCurves.bandedInt(skill, floatArrayOf(2.2f, 4.5f, 6.8f, 9.2f, 11.5f), intArrayOf(2, 3, 4, 5, 6, 7))
        val studyMs = DifficultyCurves.asymptoticDecayMs(skill, startMs = 4800L, floorMs = 1900L, halfLifeLevels = 5.5f)
        val allTiles = buildList {
            for (r in 0 until size) for (c in 0 until size) add(c to r)
        }
        val targets = allTiles.shuffled().take(count).toSet()
        val deltaDeg = when {
            skill < 2.2f -> 90
            skill < 5.0f -> if (currentRound % 2 == 0) 180 else 90
            else -> listOf(90, 180, 270).random()
        }
        val startYaw = 38f
        pausedAccumMs = 0L

        uiState.value = RoomUiState(
            phase = RoomPhase.STUDY,
            gridSize = size,
            targetTiles = targets,
            selectedTiles = emptySet(),
            targetYawDeg = startYaw,
            rotationDeltaDeg = deltaDeg,
        )
        updateHud("Memorize $count glowing amber landmarks")

        job?.cancel()
        job = scope.launch {
            delay(studyMs)
            if (isPaused || finished) return@launch
            sensory.onRuleShift()
            uiState.value = uiState.value.copy(
                phase = RoomPhase.ROTATE,
                targetYawDeg = startYaw + deltaDeg,
            )
            updateHud("Rotating chamber ${deltaDeg}°…")
            delay(1150L)
            if (isPaused || finished) return@launch
            recallStartMs = System.currentTimeMillis()
            pausedAccumMs = 0L
            uiState.value = uiState.value.copy(phase = RoomPhase.RECALL)
            updateHud("Tap the $count landmark floor tiles from this new angle")
        }
    }

    fun handleTap(tap: Offset) {
        val state = uiState.value
        if (state.phase != RoomPhase.RECALL || isPaused || finished) return
        val tile = IsometricProjection.pickFloorTile(tap, state.gridSize, currentYawRad, lastScale, lastOrigin) ?: return
        val nextSel = if (tile in state.selectedTiles) state.selectedTiles - tile else state.selectedTiles + tile
        uiState.value = state.copy(selectedTiles = nextSel)

        if (nextSel.size == state.targetTiles.size) {
            val hits = nextSel.count { it in state.targetTiles }
            val perfect = hits == state.targetTiles.size
            val rawRt = (System.currentTimeMillis() - recallStartMs - pausedAccumMs).coerceAtLeast(150L)
            val rt = sensory.calibrator.normalizeReactionTime(rawRt, baselineLatencyMs)
            if (perfect) sensory.onHit() else sensory.onError()
            val preTier = staircase.currentTier
            staircase.recordTrial(perfect, weight = 1.4f)
            trials.add(TrialEvent(isCorrect = perfect, reactionTimeMs = rt, difficultyTier = preTier))
            uiState.value = uiState.value.copy(phase = RoomPhase.FEEDBACK, selectedTiles = nextSel)
            updateHud(if (perfect) "Allocentric lock!" else "Got $hits / ${state.targetTiles.size} after ${state.rotationDeltaDeg}° turn")
            job?.cancel()
            job = scope.launch {
                delay(1200L)
                if (isPaused || finished) return@launch
                nextRound()
            }
        } else {
            sensory.haptics.rhythmPulse()
        }
    }

    private fun updateHud(hint: String) {
        _hudState.value = GameHudState(
            progressLabel = "Chamber $currentRound / $totalRounds",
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
            gameId = GameId.ROOM_RECALL_3D,
            modeLabel = "Allocentric 2.5D",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = trials.toList(),
            customMetricLabel = "Allocentric Accuracy",
            customMetricValue = "${(staircase.overallAccuracy * 100f).roundToInt()}%",
        )
    }
}

class RoomRecall3DPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.ROOM_RECALL_3D
    override val title = "Room Recall 3D"
    override val category = CognitiveCategory.MEMORY
    override val accentColor = MindyColors.MemoryAmber
    override val defaultWarmupTrials: Int get() = 1
    override val instructionSummary =
        "Study the amber landmarks inside the 2.5D isometric blueprint room. Then the chamber rotates 90°–270° — tap where each landmark sits from the new viewpoint!"
    override val modes = listOf(
        GameModeOption("isometric", "Allocentric 2.5D", "Rotating wireframe chamber built natively on Compose Canvas."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val size = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(4.0f, 8.2f), intArrayOf(3, 4, 5))
        val count = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(2.2f, 4.5f, 6.8f, 9.2f, 11.5f), intArrayOf(2, 3, 4, 5, 6, 7))
        val studySec = DifficultyCurves.asymptoticDecayMs(skillLevel, 4800L, 1900L, 5.5f) / 1000f
        return listOf(
            ParameterStat("Room", "${size}×$size"),
            ParameterStat("Landmarks", "$count"),
            ParameterStat("Study time", "${String.format(Locale.US, "%.1f", studySec)}s"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val scale = size.minDimension * 0.28f
            val origin = Offset(size.width / 2f, size.height * 0.62f)
            val yaw = 0.65f
            val corners = listOf(-1f to -1f, 1f to -1f, 1f to 1f, -1f to 1f).map { (x, z) ->
                IsometricProjection.project(x, 0f, z, yaw, scale, origin)
            }
            val path = Path().apply {
                moveTo(corners[0].x, corners[0].y)
                corners.drop(1).forEach { lineTo(it.x, it.y) }
                close()
            }
            drawPath(path, MindyColors.MemoryAmber, style = Stroke(2.dp.toPx()))
            drawCircle(MindyColors.MemoryAmber, 4.dp.toPx(), IsometricProjection.project(0f, 0.35f, 0f, yaw, scale, origin))
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = RoomRecall3DController(staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as RoomRecall3DController
        val state by ctrl.uiState.collectAsState()
        val animatedYawDeg by animateFloatAsState(
            targetValue = state.targetYawDeg,
            animationSpec = if (state.phase == RoomPhase.ROTATE) spring(dampingRatio = 0.82f, stiffness = 95f) else snap(),
            label = "roomYaw",
        )
        val yawRad = (animatedYawDeg * PI / 180.0).toFloat()

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            ObsidianCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                cornerRadius = 22.dp,
                borderColor = MindyColors.MetallicSilver.copy(alpha = 0.35f),
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(8.dp)
                        .pointerInput(ctrl) { detectTapGestures { ctrl.handleTap(it) } },
                ) {
                    val scale = size.minDimension / (state.gridSize * 1.48f)
                    val origin = Offset(size.width / 2f, size.height * 0.56f)
                    ctrl.updateTransform(scale, origin, yawRad)

                    // Draw isometric floor tiles
                    for (r in 0 until state.gridSize) {
                        for (c in 0 until state.gridSize) {
                            val tile = c to r
                            val isTarget = tile in state.targetTiles
                            val isSel = tile in state.selectedTiles
                            val poly = IsometricProjection.floorTilePolygon(c, r, state.gridSize, yawRad, scale, origin)
                            val path = Path().apply {
                                moveTo(poly[0].x, poly[0].y)
                                poly.drop(1).forEach { lineTo(it.x, it.y) }
                                close()
                            }
                            val fill = when (state.phase) {
                                RoomPhase.STUDY -> if (isTarget) MindyColors.HyperAmber.copy(alpha = 0.28f) else MindyColors.AbyssalDeep
                                RoomPhase.ROTATE -> MindyColors.AbyssalDeep
                                RoomPhase.RECALL -> if (isSel) MindyColors.HyperAmber.copy(alpha = 0.38f) else MindyColors.AbyssalDeep
                                RoomPhase.FEEDBACK -> when {
                                    isTarget && isSel -> MindyColors.LogicEmerald.copy(alpha = 0.42f)
                                    isTarget -> MindyColors.HyperAmber.copy(alpha = 0.34f)
                                    isSel -> MindyColors.SignalCoral.copy(alpha = 0.4f)
                                    else -> MindyColors.AbyssalDeep
                                }
                            }
                            val stroke = when {
                                state.phase == RoomPhase.STUDY && isTarget -> MindyColors.HyperGold
                                state.phase == RoomPhase.RECALL && isSel -> MindyColors.HyperGold
                                state.phase == RoomPhase.FEEDBACK && isTarget -> MindyColors.LogicEmerald
                                else -> MindyColors.MetallicSilver.copy(alpha = 0.25f)
                            }
                            drawPath(path, fill)
                            drawPath(path, stroke, style = Stroke(1.6.dp.toPx()))

                            // Floating 2.5D landmark beacon during STUDY / FEEDBACK
                            if ((state.phase == RoomPhase.STUDY || state.phase == RoomPhase.FEEDBACK) && isTarget) {
                                val base = IsometricProjection.floorTileCenter(c, r, state.gridSize, yawRad, scale, origin, y = 0.05f)
                                val top = IsometricProjection.floorTileCenter(c, r, state.gridSize, yawRad, scale, origin, y = 0.52f)
                                val pinColor = if (state.phase == RoomPhase.FEEDBACK && isSel) MindyColors.LogicEmerald else MindyColors.HyperGold
                                drawLine(pinColor.copy(alpha = 0.72f), base, top, 2.5.dp.toPx())
                                drawCircle(pinColor.copy(alpha = 0.26f), 14.dp.toPx(), top)
                                drawCircle(pinColor, 7.dp.toPx(), top)
                            }
                        }
                    }

                    // Draw front/north wall orientation landmark so player can track rotation!
                    val half = state.gridSize / 2f
                    val nw = IsometricProjection.project(-half, 0f, -half, yawRad, scale, origin)
                    val ne = IsometricProjection.project(half, 0f, -half, yawRad, scale, origin)
                    val nwTop = IsometricProjection.project(-half, 0.7f, -half, yawRad, scale, origin)
                    val neTop = IsometricProjection.project(half, 0.7f, -half, yawRad, scale, origin)
                    val wallPath = Path().apply {
                        moveTo(nw.x, nw.y)
                        lineTo(nwTop.x, nwTop.y)
                        lineTo(neTop.x, neTop.y)
                        lineTo(ne.x, ne.y)
                    }
                    drawPath(wallPath, MindyColors.SpeedCyan.copy(alpha = 0.72f), style = Stroke(2.dp.toPx()))
                }
            }
            Spacer(Modifier.height(10.dp))
            EllipticalContactShadow(width = 250.dp, height = 24.dp)
        }
    }
}
