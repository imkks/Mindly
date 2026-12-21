package com.evertrail.mindy.games.memory

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.text.font.FontWeight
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

private enum class GhostPhase { SHOWING, ROTATING, TRACE, FEEDBACK }

private data class GhostPathUiState(
    val phase: GhostPhase = GhostPhase.SHOWING,
    val path: List<Int> = emptyList(),
    val userPath: List<Int> = emptyList(),
    val shownStepCount: Int = 0,
    val rotationDeg: Float = 0f,
    val lastCorrect: Boolean? = null,
)

private class GhostPathController(
    private val modeId: String,
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val useRotation = modeId != "fixed"
    private val totalRounds = 6
    private var currentRound = 0
    private var isPaused = false
    private var finished = false
    private var pauseStartMs = 0L
    private var pausedAccumMs = 0L
    private var job: Job? = null
    private var traceStartMs = 0L
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(GhostPathUiState())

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
            GhostPhase.TRACE -> pausedAccumMs += delta
            GhostPhase.FEEDBACK -> nextRound()
            GhostPhase.SHOWING, GhostPhase.ROTATING -> {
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

    private fun generatePath(length: Int): List<Int> {
        val dirs = listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)
        repeat(60) {
            val path = mutableListOf<Int>()
            var c = Random.nextInt(4)
            var r = Random.nextInt(4)
            path.add(r * 4 + c)
            while (path.size < length) {
                val neighbors = dirs.mapNotNull { (dc, dr) ->
                    val nc = c + dc
                    val nr = r + dr
                    val idx = nr * 4 + nc
                    if (nc in 0..3 && nr in 0..3 && idx !in path) idx else null
                }
                if (neighbors.isEmpty()) break
                val next = neighbors.random()
                path.add(next)
                c = next % 4
                r = next / 4
            }
            if (path.size == length) return path
        }
        val snake = listOf(0, 1, 2, 3, 7, 6, 5, 4, 8, 9, 10, 11, 15, 14, 13, 12)
        return snake.take(length.coerceIn(1, snake.size))
    }

    private fun nextRound() {
        if (isPaused || finished) return
        if (currentRound >= totalRounds) {
            finishSession()
            return
        }
        currentRound++
        val skill = staircase.effectiveSkillLevel
        val len = DifficultyCurves.bandedInt(skill, floatArrayOf(2.2f, 4.0f, 5.8f, 7.6f, 9.4f, 11.2f), intArrayOf(3, 4, 5, 6, 7, 8, 9))
        val stepMs = DifficultyCurves.asymptoticDecayMs(skill, startMs = 480L, floorMs = 170L, halfLifeLevels = 5.5f)
        val path = generatePath(len)
        val doRotate = useRotation && skill >= 1.8f
        val rot = when {
            !doRotate -> 0f
            skill < 4.5f -> 90f
            skill < 7.5f -> listOf(90f, 180f).random()
            else -> listOf(90f, 180f, 270f).random()
        }
        pausedAccumMs = 0L

        uiState.value = GhostPathUiState(phase = GhostPhase.SHOWING, path = path, rotationDeg = 0f)
        updateHud("Memorize the $len-step glowing route")

        job?.cancel()
        job = scope.launch {
            for (step in 1..path.size) {
                if (isPaused || finished) return@launch
                uiState.value = uiState.value.copy(shownStepCount = step)
                sensory.onTone(step % 10)
                delay(stepMs)
            }
            delay(550L)
            if (isPaused || finished) return@launch
            if (doRotate) {
                sensory.onRuleShift()
                uiState.value = uiState.value.copy(phase = GhostPhase.ROTATING, shownStepCount = 0, rotationDeg = rot)
                updateHud("Rotating grid ${rot.toInt()}°…")
                delay(950L)
                if (isPaused || finished) return@launch
            } else {
                uiState.value = uiState.value.copy(shownStepCount = 0)
            }
            traceStartMs = System.currentTimeMillis()
            pausedAccumMs = 0L
            uiState.value = uiState.value.copy(phase = GhostPhase.TRACE)
            updateHud("Tap the $len tiles in order from START")
        }
    }

    fun tapCell(index: Int) {
        val state = uiState.value
        if (state.phase != GhostPhase.TRACE || isPaused || finished || index in state.userPath) return
        val nextUser = state.userPath + index
        uiState.value = state.copy(userPath = nextUser)

        val expectedAtStep = state.path.getOrNull(nextUser.lastIndex)
        if (expectedAtStep != index || nextUser.size == state.path.size) {
            val correct = nextUser == state.path
            val rawRt = (System.currentTimeMillis() - traceStartMs - pausedAccumMs).coerceAtLeast(100L)
            val rt = sensory.calibrator.normalizeReactionTime(rawRt, baselineLatencyMs)
            if (correct) sensory.onHit() else sensory.onError()
            val preTier = staircase.currentTier
            staircase.recordTrial(correct, weight = 1.4f)
            trials.add(TrialEvent(isCorrect = correct, reactionTimeMs = rt, difficultyTier = preTier))
            uiState.value = uiState.value.copy(phase = GhostPhase.FEEDBACK, userPath = nextUser, lastCorrect = correct)
            updateHud(if (correct) "Exact route recalled!" else "Path diverged")
            job?.cancel()
            job = scope.launch {
                delay(950L)
                if (isPaused || finished) return@launch
                nextRound()
            }
        } else {
            sensory.onTone(nextUser.size % 10)
        }
    }

    private fun updateHud(hint: String) {
        _hudState.value = GameHudState(
            progressLabel = "Route $currentRound / $totalRounds",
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
            gameId = GameId.GHOST_PATH,
            modeLabel = if (useRotation) "Rotated Viewpoint" else "Fixed Grid",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = trials.toList(),
            customMetricLabel = "Routes Mastered",
            customMetricValue = "${trials.count { it.isCorrect }} / $totalRounds",
        )
    }
}

class GhostPathPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.GHOST_PATH
    override val defaultWarmupTrials: Int get() = 1
    override val title = "Ghost Path"
    override val category = CognitiveCategory.MEMORY
    override val accentColor = MindyColors.MemoryAmber
    override val instructionSummary =
        "Watch the luminous path unfold across the 4×4 grid. In Rotated Viewpoint mode, the grid turns 90°–270° before you retrace the route from memory!"
    override val modes = listOf(
        GameModeOption("rotated", "Rotated Viewpoint", "Forces true allocentric spatial mapping."),
        GameModeOption("fixed", "Fixed Grid", "Classic spatial pathway recall without rotation."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val len = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(2.2f, 4.0f, 5.8f, 7.6f, 9.4f, 11.2f), intArrayOf(3, 4, 5, 6, 7, 8, 9))
        val stepMs = DifficultyCurves.asymptoticDecayMs(skillLevel, 480L, 170L, 5.5f)
        val rotLabel = when {
            modeId == "fixed" || skillLevel < 1.8f -> "0°"
            skillLevel < 4.5f -> "90°"
            skillLevel < 7.5f -> "90–180°"
            else -> "90–270°"
        }
        return listOf(
            ParameterStat("Path length", "$len steps"),
            ParameterStat("Trace pace", "$stepMs ms"),
            ParameterStat("Rotation", rotLabel),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val pts = listOf(
                Offset(size.width * 0.2f, size.height * 0.8f),
                Offset(size.width * 0.2f, size.height * 0.35f),
                Offset(size.width * 0.72f, size.height * 0.35f),
                Offset(size.width * 0.72f, size.height * 0.16f),
            )
            for (i in 0 until pts.size - 1) {
                drawLine(MindyColors.MemoryAmber, pts[i], pts[i + 1], 3.dp.toPx(), cap = StrokeCap.Round)
            }
            drawCircle(MindyColors.LogicEmerald, 4.dp.toPx(), pts.first())
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = GhostPathController(modeId, staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as GhostPathController
        val state by ctrl.uiState.collectAsState()
        val animatedRot by animateFloatAsState(
            targetValue = state.rotationDeg,
            animationSpec = if (state.phase == GhostPhase.ROTATING) spring(dampingRatio = 0.82f, stiffness = 90f) else snap(),
            label = "ghostRot",
        )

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
                    .aspectRatio(1f)
                    .graphicsLayer { rotationZ = animatedRot },
                cornerRadius = 22.dp,
                borderColor = MindyColors.MetallicSilver.copy(alpha = 0.35f),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // North-edge orientation landmark so players can track 90°/180°/270° turns
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(MindyColors.SpeedCyan.copy(alpha = 0.82f)),
                    )
                    for (r in 0..3) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            for (c in 0..3) {
                                val idx = r * 4 + c
                                val pathPos = state.path.indexOf(idx)
                                val userPos = state.userPath.indexOf(idx)
                                val showPath = state.phase == GhostPhase.SHOWING && pathPos in 0 until state.shownStepCount
                                val isLit = showPath || (state.phase == GhostPhase.TRACE && userPos >= 0) || (state.phase == GhostPhase.FEEDBACK && pathPos >= 0)
                                val cellShape = RoundedCornerShape(12.dp)
                                val bgBrush = when {
                                    state.phase == GhostPhase.FEEDBACK && pathPos >= 0 -> Brush.verticalGradient(
                                        listOf(
                                            MindyColors.LogicEmerald.copy(alpha = 0.48f),
                                            MindyColors.LogicEmerald.copy(alpha = 0.24f),
                                        ),
                                    )
                                    state.phase == GhostPhase.TRACE && userPos >= 0 -> Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0.0f to MindyColors.HyperGold,
                                            0.52f to MindyColors.HyperAmber,
                                            1.0f to MindyColors.HyperOrange,
                                        ),
                                    )
                                    showPath && pathPos == 0 -> Brush.verticalGradient(
                                        listOf(
                                            lerp(MindyColors.SpeedCyan, Color.White, 0.25f),
                                            MindyColors.SpeedCyan,
                                        ),
                                    )
                                    showPath -> Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0.0f to MindyColors.HyperGold,
                                            0.52f to MindyColors.HyperAmber,
                                            1.0f to MindyColors.HyperOrange,
                                        ),
                                    )
                                    else -> Brush.verticalGradient(
                                        listOf(MindyColors.AbyssalDeep, MindyColors.AbyssalDeep),
                                    )
                                }
                                val glowColor = when {
                                    state.phase == GhostPhase.FEEDBACK && pathPos >= 0 -> MindyColors.LogicEmerald
                                    pathPos == 0 && showPath -> MindyColors.SpeedCyan
                                    else -> MindyColors.HyperAmber
                                }
                                val borderColor = when {
                                    pathPos == 0 && (showPath || state.phase == GhostPhase.FEEDBACK) -> MindyColors.SpeedCyan
                                    showPath || userPos >= 0 -> Color.White.copy(alpha = 0.55f)
                                    state.phase == GhostPhase.FEEDBACK && pathPos >= 0 -> MindyColors.LogicEmerald.copy(alpha = 0.7f)
                                    else -> MindyColors.Hairline
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxSize()
                                        .then(
                                            if (isLit) {
                                                Modifier.shadow(
                                                    elevation = 10.dp,
                                                    shape = cellShape,
                                                    ambientColor = glowColor,
                                                    spotColor = glowColor,
                                                )
                                            } else {
                                                Modifier
                                            },
                                        )
                                        .clip(cellShape)
                                        .background(bgBrush)
                                        .border(1.dp, borderColor, cellShape)
                                        .clickable(enabled = state.phase == GhostPhase.TRACE) { ctrl.tapCell(idx) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (showPath && pathPos >= 0) {
                                        Text(
                                            "${pathPos + 1}",
                                            fontWeight = FontWeight.Bold,
                                            color = MindyColors.Obsidian,
                                            modifier = Modifier.graphicsLayer { rotationZ = -animatedRot },
                                        )
                                    } else if (userPos >= 0) {
                                        Text(
                                            "${userPos + 1}",
                                            fontWeight = FontWeight.Bold,
                                            color = MindyColors.Obsidian,
                                            modifier = Modifier.graphicsLayer { rotationZ = -animatedRot },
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
        }
    }
}
