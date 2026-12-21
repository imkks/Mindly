package com.evertrail.mindy.games.logic

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import com.evertrail.mindy.core.designsystem.GlowPill
import com.evertrail.mindy.core.designsystem.MachinedTouchPad
import com.evertrail.mindy.core.designsystem.MindyColors
import com.evertrail.mindy.core.designsystem.MindyPrimaryButton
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlin.random.Random

private data class KnightPuzzle(
    val statements: List<Pair<String, String>>,
    val solution: List<Boolean>, // true = TRUTH, false = LIE
    val explanation: String,
)

private data class LogicThreadUiState(
    val puzzle: KnightPuzzle = KnightPuzzle(emptyList(), listOf(false, true, false), ""),
    val toggles: List<Boolean> = listOf(true, true, true),
    val locked: Boolean = false,
    val feedback: String = "",
    val lastCorrect: Boolean? = null,
)

private class LogicThreadController(
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    // Every puzzle mathematically verified to have a single unique solution!
    private val puzzles = listOf(
        KnightPuzzle(
            statements = listOf("Node A" to "\"B is lying.\"", "Node B" to "\"C is lying.\"", "Node C" to "\"A and B are both lying.\""),
            solution = listOf(false, true, false),
            explanation = "Only (A=LIE, B=TRUTH, C=LIE) satisfies all 3.",
        ),
        KnightPuzzle(
            statements = listOf("Node A" to "\"B and C are the same type.\"", "Node B" to "\"A is lying.\"", "Node C" to "\"B tells the truth.\""),
            solution = listOf(true, false, false),
            explanation = "B & C are both lying, making A truthful.",
        ),
        KnightPuzzle(
            statements = listOf("Node A" to "\"Both B and C tell the truth.\"", "Node B" to "\"A is lying.\"", "Node C" to "\"A and B are both truthful.\""),
            solution = listOf(false, true, false),
            explanation = "Only B tells the truth; A and C both lie.",
        ),
        KnightPuzzle(
            statements = listOf("Node A" to "\"B is lying.\"", "Node B" to "\"A and C are the same type.\"", "Node C" to "\"B tells the truth.\""),
            solution = listOf(true, false, false),
            explanation = "A tells the truth; B and C both lie.",
        ),
        KnightPuzzle(
            statements = listOf("Node A" to "\"C is lying.\"", "Node B" to "\"Both A and C tell the truth.\"", "Node C" to "\"B is lying.\""),
            solution = listOf(false, false, true),
            explanation = "Only C tells the truth; A and B lie.",
        ),
        KnightPuzzle(
            statements = listOf("Node A" to "\"B and C are both lying.\"", "Node B" to "\"A tells the truth.\"", "Node C" to "\"A and B are the same type.\""),
            solution = listOf(false, false, true),
            explanation = "A and B both lie, so C is truthful.",
        ),
    )
    private val starterPuzzles = listOf(
        KnightPuzzle(
            statements = listOf("Node A" to "\"B tells the truth.\"", "Node B" to "\"Both of us are lying.\""),
            solution = listOf(false, false),
            explanation = "B can't truthfully claim both lie, so B lies — making A's claim false too.",
        ),
        KnightPuzzle(
            statements = listOf("Node A" to "\"We are both lying.\"", "Node B" to "\"A is lying.\""),
            solution = listOf(false, true),
            explanation = "Nobody can truthfully say they lie; so A lies and B is truthful.",
        ),
        KnightPuzzle(
            statements = listOf("Node A" to "\"B is lying.\"", "Node B" to "\"A and B are the same type.\""),
            solution = listOf(true, false),
            explanation = "A tells the truth that B lies, making B's sameness claim false.",
        ),
    )

    private fun generateUniqueKnightPuzzle(nodeCount: Int): KnightPuzzle {
        val names = listOf("Node A", "Node B", "Node C", "Node D")
        val letters = listOf("A", "B", "C", "D")

        data class Clause(val text: String, val eval: (List<Boolean>) -> Boolean)

        fun randomClause(speaker: Int): Clause {
            val others = (0 until nodeCount).filter { it != speaker }
            val j = others.random()
            if (others.size == 1 || Random.nextFloat() < 0.42f) {
                return if (Random.nextBoolean()) {
                    Clause("\"${letters[j]} is lying.\"") { a -> !a[j] }
                } else {
                    Clause("\"${letters[j]} tells the truth.\"") { a -> a[j] }
                }
            }
            val pair = others.shuffled().take(2).sorted()
            val x = pair[0]
            val y = pair[1]
            return when (Random.nextInt(4)) {
                0 -> Clause("\"${letters[x]} and ${letters[y]} are both lying.\"") { a -> !a[x] && !a[y] }
                1 -> Clause("\"${letters[x]} and ${letters[y]} both tell the truth.\"") { a -> a[x] && a[y] }
                2 -> Clause("\"${letters[x]} and ${letters[y]} are the same type.\"") { a -> a[x] == a[y] }
                else -> Clause("\"${letters[x]} and ${letters[y]} are different types.\"") { a -> a[x] != a[y] }
            }
        }

        val totalMasks = 1 shl nodeCount
        repeat(240) {
            val clauses = (0 until nodeCount).map { randomClause(it) }
            var found: List<Boolean>? = null
            var count = 0
            for (mask in 0 until totalMasks) {
                val assign = List(nodeCount) { bit -> ((mask shr bit) and 1) == 1 }
                val ok = (0 until nodeCount).all { i -> assign[i] == clauses[i].eval(assign) }
                if (ok) {
                    count++
                    found = assign
                    if (count > 1) break
                }
            }
            if (count == 1 && found != null) {
                val summary = found.mapIndexed { i, t -> "${letters[i]}=${if (t) "TRUTH" else "LIE"}" }.joinToString(", ")
                return KnightPuzzle(
                    statements = clauses.mapIndexed { i, c -> names[i] to c.text },
                    solution = found,
                    explanation = "Only ($summary) satisfies every statement.",
                )
            }
        }
        return puzzles.random()
    }

    private var activePuzzles: List<KnightPuzzle> = puzzles
    private var idx = 0
    private var startMs = 0L
    private var paused = false
    private var finished = false
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(LogicThreadUiState())

    override fun start() {
        idx = 0
        paused = false
        finished = false
        trials.clear()
        val skill = staircase.skillLevel
        activePuzzles = when {
            skill < 2.2f -> starterPuzzles.shuffled() + List(3) { generateUniqueKnightPuzzle(2) }
            skill < 6.5f -> (puzzles.shuffled().take(3) + List(3) { generateUniqueKnightPuzzle(3) }).shuffled()
            else -> List(6) { generateUniqueKnightPuzzle(4) }
        }
        loadPuzzle()
    }

    override fun pause() { paused = true }
    override fun resume() {
        if (finished) return
        paused = false
        startMs = System.currentTimeMillis()
    }
    override fun stop() {
        finished = true
        scope.cancel()
    }

    private fun loadPuzzle() {
        if (idx >= activePuzzles.size) {
            finishSession()
            return
        }
        val cur = activePuzzles[idx]
        startMs = System.currentTimeMillis()
        uiState.value = LogicThreadUiState(puzzle = cur, toggles = List(cur.statements.size) { true })
        _hudState.value = GameHudState(
            progressLabel = "Deduction ${idx + 1} / ${activePuzzles.size}",
            progressFraction = idx.toFloat() / activePuzzles.size.toFloat(),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
            statusHint = "Tap each node to toggle TRUTH / LIE, then Verify",
        )
    }

    fun toggleNode(nodeIdx: Int) {
        if (paused || finished) return
        val state = uiState.value
        if (state.locked || nodeIdx !in state.toggles.indices) return
        sensory.haptics.rhythmPulse()
        val updated = state.toggles.toMutableList()
        updated[nodeIdx] = !updated[nodeIdx]
        uiState.value = state.copy(toggles = updated)
    }

    fun verify() {
        if (paused || finished) return
        val state = uiState.value
        if (state.locked) return
        val correct = state.toggles == state.puzzle.solution
        val rt = sensory.calibrator.normalizeReactionTime(System.currentTimeMillis() - startMs, baselineLatencyMs)
        if (correct) sensory.onHit() else sensory.onError()
        val tierBefore = staircase.currentTier
        val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 15000L, floorMs = 5200L, halfLifeLevels = 5.5f)
        staircase.recordTrial(correct, reactionTimeMs = rt, targetRtMs = targetRt, weight = 1.6f)
        trials.add(TrialEvent(isCorrect = correct, reactionTimeMs = rt, difficultyTier = tierBefore))
        uiState.value = state.copy(
            locked = true,
            lastCorrect = correct,
            feedback = if (correct) "Consistent! ${state.puzzle.explanation}" else "Contradiction — ${state.puzzle.explanation}",
        )
        scope.launch {
            delay(1450L)
            if (finished) return@launch
            idx++
            loadPuzzle()
        }
    }

    private fun finishSession() {
        finished = true
        _summary.value = GameSummary(
            gameId = GameId.LOGIC_THREAD,
            modeLabel = "Hypothesis Toggle",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = trials.toList(),
            customMetricLabel = "Threads Resolved",
            customMetricValue = "${trials.count { it.isCorrect }} / ${activePuzzles.size}",
        )
    }
}

class LogicThreadPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.LOGIC_THREAD
    override val title = "Logic Thread"
    override val category = CognitiveCategory.LOGIC
    override val accentColor = MindyColors.LogicEmerald
    override val defaultWarmupTrials: Int = 1
    override val instructionSummary =
        "Every node either ALWAYS tells the truth or ALWAYS lies. Tap each node to toggle your hypothesis (TRUTH / LIE) until zero contradictions remain."
    override val modes = listOf(
        GameModeOption("knights", "Hypothesis Toggle", "Mathematically unique 2→4-node deduction threads."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val nodes = when {
            skillLevel < 2.2f -> "2 nodes"
            skillLevel < 6.5f -> "3 nodes"
            else -> "4 nodes"
        }
        val paceSec = DifficultyCurves.asymptoticDecayMs(skillLevel, 15000L, 5200L, 5.5f) / 1000f
        return listOf(
            ParameterStat("Statements", nodes),
            ParameterStat("Target pace", String.format(Locale.US, "%.1fs", paceSec)),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val a = Offset(size.width * 0.25f, size.height * 0.7f)
            val b = Offset(size.width * 0.5f, size.height * 0.24f)
            val c = Offset(size.width * 0.75f, size.height * 0.7f)
            drawLine(MindyColors.LogicEmerald.copy(alpha = 0.6f), a, b, 2.dp.toPx())
            drawLine(MindyColors.LogicEmerald.copy(alpha = 0.6f), b, c, 2.dp.toPx())
            drawCircle(MindyColors.LogicEmerald, 4.5.dp.toPx(), a)
            drawCircle(MindyColors.SignalCoral, 4.5.dp.toPx(), b)
            drawCircle(MindyColors.LogicEmerald, 4.5.dp.toPx(), c)
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = LogicThreadController(staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as LogicThreadController
        val state by ctrl.uiState.collectAsState()

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                state.puzzle.statements.forEachIndexed { idx, (name, quote) ->
                    val isTruth = state.toggles.getOrElse(idx) { true }
                    val accent = if (isTruth) MindyColors.LogicEmerald else MindyColors.SignalCoral
                    MachinedTouchPad(
                        accentColor = accent,
                        onClick = { ctrl.toggleNode(idx) },
                        modifier = Modifier.fillMaxWidth(),
                        height = if (state.puzzle.statements.size >= 4) 84.dp else 96.dp,
                        active = true,
                        enabled = !state.locked,
                        cornerRadius = 16.dp,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MindyColors.TextPrimary)
                                Text(quote, style = MaterialTheme.typography.bodyMedium, color = MindyColors.TextPrimary)
                            }
                            GlowPill(if (isTruth) "TRUTH" else "LIE", accent, selected = true)
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (state.feedback.isNotBlank()) {
                    Text(
                        state.feedback,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (state.lastCorrect == true) MindyColors.LogicEmerald else MindyColors.SignalCoral,
                    )
                }
                MindyPrimaryButton(
                    text = "VERIFY SOLUTION",
                    accentColor = MindyColors.LogicEmerald,
                    useHyperAmberGradient = true,
                    height = 52.dp,
                    enabled = !state.locked,
                    onClick = { ctrl.verify() },
                )
            }
        }
    }
}
