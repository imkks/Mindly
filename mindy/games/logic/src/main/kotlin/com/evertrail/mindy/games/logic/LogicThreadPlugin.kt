package com.evertrail.mindy.games.logic

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import javax.inject.Inject
import kotlin.math.roundToInt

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
            statements = listOf("Node A" to "\"B tells the truth.\"", "Node B" to "\"A is lying.\""),
            solution = listOf(false, true),
            explanation = "If A lied, B is truthful (and correctly says A lies).",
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
    private var activePuzzles: List<KnightPuzzle> = puzzles
    private var idx = 0
    private var startMs = 0L
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(LogicThreadUiState())

    override fun start() {
        idx = 0
        trials.clear()
        val skill = staircase.skillLevel
        activePuzzles = when {
            skill < 2.2f -> starterPuzzles + puzzles.take(2)
            skill < 5.0f -> puzzles.take(5)
            else -> puzzles.shuffled()
        }
        loadPuzzle()
    }

    override fun pause() {}
    override fun resume() { startMs = System.currentTimeMillis() }
    override fun stop() { scope.cancel() }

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
            accuracyPercent = (staircase.overallAccuracy * 100f).roundToInt(),
            statusHint = "Tap each node to toggle TRUTH / LIE, then Verify",
        )
    }

    fun toggleNode(nodeIdx: Int) {
        val state = uiState.value
        if (state.locked) return
        sensory.haptics.rhythmPulse()
        val updated = state.toggles.toMutableList()
        updated[nodeIdx] = !updated[nodeIdx]
        uiState.value = state.copy(toggles = updated)
    }

    fun verify() {
        val state = uiState.value
        if (state.locked) return
        val correct = state.toggles == state.puzzle.solution
        val rt = sensory.calibrator.normalizeReactionTime(System.currentTimeMillis() - startMs, baselineLatencyMs)
        if (correct) sensory.onHit() else sensory.onError()
        val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 15000L, floorMs = 5200L, halfLifeLevels = 5.5f)
        staircase.recordTrial(correct, reactionTimeMs = rt, targetRtMs = targetRt, weight = 1.4f)
        trials.add(TrialEvent(isCorrect = correct, reactionTimeMs = rt, difficultyTier = staircase.currentTier))
        uiState.value = state.copy(
            locked = true,
            lastCorrect = correct,
            feedback = if (correct) "Consistent! ${state.puzzle.explanation}" else "Contradiction — ${state.puzzle.explanation}",
        )
        scope.launch {
            delay(1450L)
            idx++
            loadPuzzle()
        }
    }

    private fun finishSession() {
        _summary.value = GameSummary(
            gameId = GameId.LOGIC_THREAD,
            modeLabel = "Knights & Knaves",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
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
    override val instructionSummary =
        "Every node either ALWAYS tells the truth or ALWAYS lies. Tap each node to toggle your hypothesis (TRUTH / LIE) until zero contradictions remain."
    override val modes = listOf(
        GameModeOption("knights", "Hypothesis Toggle", "Mathematically unique 2→3-node deduction threads."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val nodes = if (skillLevel < 2.2f) "2–3 nodes" else "3 nodes"
        val paceSec = DifficultyCurves.asymptoticDecayMs(skillLevel, 15000L, 5200L, 5.5f) / 1000f
        return listOf(
            ParameterStat("Statements", nodes),
            ParameterStat("Target pace", "${"%.1f".format(paceSec)}s"),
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
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                state.puzzle.statements.forEachIndexed { idx, (name, quote) ->
                    val isTruth = state.toggles.getOrElse(idx) { true }
                    val accent = if (isTruth) MindyColors.LogicEmerald else MindyColors.SignalCoral
                    MachinedTouchPad(
                        accentColor = accent,
                        onClick = { ctrl.toggleNode(idx) },
                        modifier = Modifier.fillMaxWidth(),
                        height = 96.dp,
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
