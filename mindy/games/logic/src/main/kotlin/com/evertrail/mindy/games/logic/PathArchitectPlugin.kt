package com.evertrail.mindy.games.logic

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.evertrail.mindy.core.designsystem.EllipticalContactShadow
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
import kotlin.math.abs
import kotlin.math.roundToInt

private data class PathUiState(
    val gridSize: Int = 5,
    val start: Pair<Int, Int> = 0 to 0,
    val exit: Pair<Int, Int> = 4 to 4,
    val blocked: Set<Pair<Int, Int>> = emptySet(),
    val path: List<Pair<Int, Int>> = listOf(0 to 0),
    val optimalSteps: Int = 8,
    val feedbackNote: String = "",
)

private class PathArchitectController(
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val totalBoards = 6
    private var currentBoard = 0
    private var boardStartMs = 0L
    private var pauseStartMs = 0L
    private var pausedAccumMs = 0L
    private var isPaused = false
    private var finished = false
    private var job: Job? = null
    private var locked = false
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(PathUiState())

    override fun start() {
        currentBoard = 0
        isPaused = false
        finished = false
        pauseStartMs = 0L
        pausedAccumMs = 0L
        trials.clear()
        nextBoard()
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
        if (locked) {
            nextBoard()
        } else {
            pausedAccumMs += delta
        }
    }

    override fun stop() {
        finished = true
        job?.cancel()
        scope.cancel()
    }

    private fun shortestPathBfs(size: Int, start: Pair<Int, Int>, exit: Pair<Int, Int>, blocked: Set<Pair<Int, Int>>): Int? {
        val queue = ArrayDeque<Pair<Pair<Int, Int>, Int>>()
        val visited = mutableSetOf(start)
        queue.addLast(start to 0)
        val dirs = listOf(1 to 0, -1 to 0, 0 to 1, 0 to -1)
        while (queue.isNotEmpty()) {
            val (cur, dist) = queue.removeFirst()
            if (cur == exit) return dist
            for ((dx, dy) in dirs) {
                val nx = cur.first + dx
                val ny = cur.second + dy
                val next = nx to ny
                if (nx in 0 until size && ny in 0 until size && next !in blocked && visited.add(next)) {
                    queue.addLast(next to (dist + 1))
                }
            }
        }
        return null
    }

    private fun nextBoard() {
        if (isPaused || finished) return
        if (currentBoard >= totalBoards) {
            finishSession()
            return
        }
        currentBoard++
        locked = false
        val skill = staircase.effectiveSkillLevel
        val size = DifficultyCurves.bandedInt(skill, floatArrayOf(2.5f, 5.5f, 8.8f), intArrayOf(4, 5, 6, 7))
        val start = 0 to 0
        val exit = (size - 1) to (size - 1)
        val targetObstacles = DifficultyCurves.lerpInt(skill, atL1 = 2, atL10 = 14).coerceIn(2, (size * size) / 3)
        // Grid-graph paths preserve parity with optimalSteps, so slack steps must be even (4, 2, 0).
        val moveSlack = DifficultyCurves.bandedInt(skill, floatArrayOf(3.0f, 6.5f), intArrayOf(4, 2, 0))
        val minDetour = if (skill >= 4.0f) (size - 1) * 2 + 2 else (size - 1) * 2

        var blocked: Set<Pair<Int, Int>> = emptySet()
        var optimal: Int? = null
        var fallbackBlocked: Set<Pair<Int, Int>>? = null
        var fallbackOptimal: Int? = null
        var attempts = 0
        while (optimal == null && attempts < 80) {
            attempts++
            val candidate = buildList {
                for (r in 0 until size) for (c in 0 until size) {
                    val p = c to r
                    if (p != start && p != exit) add(p)
                }
            }.shuffled().take(targetObstacles).toSet()
            val dist = shortestPathBfs(size, start, exit, candidate)
            if (dist != null) {
                if (fallbackOptimal == null) {
                    fallbackBlocked = candidate
                    fallbackOptimal = dist
                }
                if (dist >= minDetour) {
                    blocked = candidate
                    optimal = dist
                }
            }
        }
        if (optimal == null && fallbackBlocked != null && fallbackOptimal != null) {
            blocked = fallbackBlocked
            optimal = fallbackOptimal
        }
        val opt = optimal ?: (size - 1) * 2
        pausedAccumMs = 0L
        boardStartMs = System.currentTimeMillis()
        uiState.value = PathUiState(
            gridSize = size,
            start = start,
            exit = exit,
            blocked = blocked,
            path = listOf(start),
            optimalSteps = opt,
        )
        updateHud(
            if (moveSlack == 0) "Reach EXIT in exact optimal $opt moves"
            else "Reach EXIT in ≤ ${opt + moveSlack} moves (optimal: $opt)"
        )
    }

    fun tapTile(col: Int, row: Int) {
        if (locked || isPaused || finished) return
        val state = uiState.value
        val tapped = col to row
        if (tapped in state.blocked) return

        val last = state.path.last()
        // Allow stepping back to undo
        if (state.path.size >= 2 && tapped == state.path[state.path.size - 2]) {
            sensory.haptics.rhythmPulse()
            uiState.value = state.copy(path = state.path.dropLast(1))
            updateHud("Moves: ${state.path.size - 2} / optimal ${state.optimalSteps}")
            return
        }

        val manhattan = abs(tapped.first - last.first) + abs(tapped.second - last.second)
        if (manhattan != 1 || tapped in state.path) return

        val nextPath = state.path + tapped
        sensory.haptics.hit()
        uiState.value = state.copy(path = nextPath)

        val steps = nextPath.size - 1
        if (tapped == state.exit) {
            locked = true
            val rawRt = (System.currentTimeMillis() - boardStartMs - pausedAccumMs).coerceAtLeast(150L)
            val rt = sensory.calibrator.normalizeReactionTime(rawRt, baselineLatencyMs)
            val skill = staircase.effectiveSkillLevel
            val preTier = staircase.currentTier
            val moveSlack = DifficultyCurves.bandedInt(skill, floatArrayOf(3.0f, 6.5f), intArrayOf(4, 2, 0))
            val isOptimalOrNear = steps <= state.optimalSteps + moveSlack
            if (isOptimalOrNear) sensory.onHit() else sensory.onError()
            val targetRt = DifficultyCurves.asymptoticDecayMs(skill, startMs = 11000L, floorMs = 3800L, halfLifeLevels = 5.5f)
            staircase.recordTrial(isOptimalOrNear, reactionTimeMs = rt, targetRtMs = targetRt, weight = 1.7f)
            trials.add(TrialEvent(isCorrect = isOptimalOrNear, reactionTimeMs = rt, difficultyTier = preTier))
            uiState.value = uiState.value.copy(
                feedbackNote = if (steps == state.optimalSteps) "Optimal path ($steps moves)!" else "Finished in $steps (optimal: ${state.optimalSteps})"
            )
            updateHud(uiState.value.feedbackNote)
            job?.cancel()
            job = scope.launch {
                delay(1000L)
                if (isPaused || finished) return@launch
                nextBoard()
            }
        } else {
            updateHud("Moves: $steps / optimal ${state.optimalSteps}")
        }
    }

    fun resetPath() {
        if (locked || isPaused || finished) return
        sensory.haptics.rhythmPulse()
        uiState.value = uiState.value.copy(path = listOf(uiState.value.start))
        updateHud("Path reset • optimal: ${uiState.value.optimalSteps}")
    }

    private fun updateHud(hint: String) {
        _hudState.value = GameHudState(
            progressLabel = "Grid $currentBoard / $totalBoards",
            progressFraction = (currentBoard - 1).coerceAtLeast(0).toFloat() / totalBoards.toFloat(),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
            statusHint = hint,
        )
    }

    private fun finishSession() {
        finished = true
        _summary.value = GameSummary(
            gameId = GameId.PATH_ARCHITECT,
            modeLabel = "Optimal Route",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = trials.toList(),
            customMetricLabel = "Optimal Routes",
            customMetricValue = "${trials.count { it.isCorrect }} / $totalBoards",
        )
    }
}

class PathArchitectPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.PATH_ARCHITECT
    override val title = "Path Architect"
    override val category = CognitiveCategory.LOGIC
    override val accentColor = MindyColors.LogicEmerald
    override val instructionSummary =
        "Plan the shortest route from START (top-left) to EXIT (bottom-right) around blocked nodes. Every grid is BFS-verified solvable!"
    override val modes = listOf(
        GameModeOption("optimal", "Optimal Route", "Compare your path against the exact shortest move count."),
    )

    override val defaultWarmupTrials: Int get() = 1

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val size = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(2.5f, 5.5f, 8.8f), intArrayOf(4, 5, 6, 7))
        val obstacles = DifficultyCurves.lerpInt(skillLevel, 2, 14).coerceIn(2, (size * size) / 3)
        val slack = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(3.0f, 6.5f), intArrayOf(4, 2, 0))
        return listOf(
            ParameterStat("Grid", "${size}×$size"),
            ParameterStat("Obstacles", "$obstacles"),
            ParameterStat("Move slack", if (slack == 0) "Exact" else "+$slack"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val pts = listOf(
                Offset(size.width * 0.16f, size.height * 0.2f),
                Offset(size.width * 0.55f, size.height * 0.2f),
                Offset(size.width * 0.55f, size.height * 0.78f),
                Offset(size.width * 0.84f, size.height * 0.78f),
            )
            for (i in 0 until pts.size - 1) {
                drawLine(MindyColors.LogicEmerald, pts[i], pts[i + 1], 3.dp.toPx(), cap = StrokeCap.Round)
            }
            drawCircle(MindyColors.TextPrimary, 4.dp.toPx(), pts.first())
            drawCircle(MindyColors.LogicEmerald, 4.5.dp.toPx(), pts.last())
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = PathArchitectController(staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as PathArchitectController
        val state by ctrl.uiState.collectAsState()

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                ObsidianCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 22.dp,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (r in 0 until state.gridSize) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                for (c in 0 until state.gridSize) {
                                    val tile = c to r
                                    val isStart = tile == state.start
                                    val isExit = tile == state.exit
                                    val isBlocked = tile in state.blocked
                                    val inPath = tile in state.path
                                    val bg = when {
                                        isBlocked -> MindyColors.SignalCoral.copy(alpha = 0.22f)
                                        isExit -> MindyColors.LogicEmerald
                                        isStart -> MindyColors.SpeedCyan
                                        inPath -> MindyColors.LogicEmerald.copy(alpha = 0.36f)
                                        else -> MindyColors.AbyssalDeep.copy(alpha = 0.85f)
                                    }
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxSize()
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable(enabled = !isBlocked) { ctrl.tapTile(c, r) },
                                        shape = RoundedCornerShape(10.dp),
                                        color = bg,
                                        border = BorderStroke(
                                            width = 1.dp,
                                            color = when {
                                                isBlocked -> MindyColors.SignalCoral.copy(alpha = 0.55f)
                                                inPath -> MindyColors.LogicEmerald
                                                else -> MindyColors.MetallicSilver.copy(alpha = 0.18f)
                                            },
                                        ),
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            if (isStart) Text("S", fontWeight = FontWeight.Bold, color = MindyColors.Obsidian)
                                            else if (isExit) Text("E", fontWeight = FontWeight.Bold, color = MindyColors.Obsidian)
                                            else if (isBlocked) Text("×", color = MindyColors.SignalCoral, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                EllipticalContactShadow(width = 240.dp, height = 22.dp)
            }

            MindyGlassButton(
                text = "Reset Path",
                height = 50.dp,
                onClick = { ctrl.resetPath() },
            )
        }
    }
}
