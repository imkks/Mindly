package com.evertrail.mindy.games.logic

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.unit.sp
import com.evertrail.mindy.core.designsystem.EllipticalContactShadow
import com.evertrail.mindy.core.designsystem.MachinedTouchPad
import com.evertrail.mindy.core.designsystem.MindyColors
import com.evertrail.mindy.core.designsystem.ObsidianCard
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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlin.random.Random

private data class ChainPuzzle(
    val terms: List<Int>,
    val answer: Int,
    val options: List<Int>,
    val ruleLabel: String,
)

private data class LogicChainsUiState(
    val puzzle: ChainPuzzle = ChainPuzzle(listOf(2, 4, 6, 8), 10, listOf(9, 10, 11, 12), ""),
    val lastFeedback: String = "",
    val lastCorrect: Boolean? = null,
)

private class LogicChainsController(
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val totalPuzzles = 10
    private var current = 0
    private var startMs = 0L
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(LogicChainsUiState())

    override fun start() {
        current = 0
        trials.clear()
        nextPuzzle()
    }

    override fun pause() {}
    override fun resume() { startMs = System.currentTimeMillis() }
    override fun stop() { scope.cancel() }

    private fun generatePuzzle(): ChainPuzzle {
        val kind = Random.nextInt(if (staircase.currentTier >= 2) 3 else 2)
        val terms: List<Int>
        val answer: Int
        val rule: String
        when (kind) {
            0 -> {
                // Growing delta progression (+d, +d+step, ...)
                val start = Random.nextInt(2, 12)
                var d = Random.nextInt(2, 6)
                val step = Random.nextInt(1, 4)
                val list = mutableListOf(start)
                repeat(4) {
                    list.add(list.last() + d)
                    d += step
                }
                terms = list.take(4)
                answer = list.last()
                rule = "Difference increases by +$step each step"
            }
            1 -> {
                // Multiplicative + offset (×2 + c)
                val start = Random.nextInt(2, 6)
                val mult = 2
                val offset = Random.nextInt(-1, 4)
                val list = mutableListOf(start)
                repeat(4) { list.add(list.last() * mult + offset) }
                terms = list.take(4)
                answer = list.last()
                rule = if (offset >= 0) "×$mult + $offset" else "×$mult − ${-offset}"
            }
            else -> {
                // Dual-interleaved series (even/odd slots follow separate arithmetic deltas)
                val a0 = Random.nextInt(2, 9); val da = Random.nextInt(3, 7)
                val b0 = Random.nextInt(10, 20); val db = Random.nextInt(-4, -1)
                terms = listOf(a0, b0, a0 + da, b0 + db)
                answer = a0 + 2 * da
                rule = "Alternating slots: +$da and $db"
            }
        }
        val opts = mutableSetOf(answer)
        while (opts.size < 4) {
            val distractor = answer + listOf(-6, -4, -2, -1, 1, 2, 3, 5, 7).random()
            if (distractor > 0) opts.add(distractor)
        }
        return ChainPuzzle(terms, answer, opts.shuffled(), rule)
    }

    private fun nextPuzzle() {
        if (current >= totalPuzzles) {
            finishSession()
            return
        }
        current++
        startMs = System.currentTimeMillis()
        uiState.value = uiState.value.copy(puzzle = generatePuzzle())
        _hudState.value = GameHudState(
            progressLabel = "Chain $current / $totalPuzzles",
            progressFraction = (current - 1).coerceAtLeast(0).toFloat() / totalPuzzles.toFloat(),
            currentTier = staircase.currentTier,
            accuracyPercent = (staircase.overallAccuracy * 100f).roundToInt(),
            statusHint = "Deduce the hidden rule for ?",
        )
    }

    fun choose(value: Int) {
        val state = uiState.value
        val rt = sensory.calibrator.normalizeReactionTime(System.currentTimeMillis() - startMs, baselineLatencyMs)
        val correct = value == state.puzzle.answer
        if (correct) sensory.onHit() else sensory.onError()
        staircase.recordTrial(correct)
        trials.add(TrialEvent(isCorrect = correct, reactionTimeMs = rt, difficultyTier = staircase.currentTier))
        uiState.value = state.copy(
            lastCorrect = correct,
            lastFeedback = if (correct) "Exact! (${state.puzzle.ruleLabel})" else "Rule: ${state.puzzle.ruleLabel} → ${state.puzzle.answer}",
        )
        nextPuzzle()
    }

    private fun finishSession() {
        _summary.value = GameSummary(
            gameId = GameId.LOGIC_CHAINS,
            modeLabel = "Inductive Sequences",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            trials = trials.toList(),
            customMetricLabel = "Patterns Solved",
            customMetricValue = "${trials.count { it.isCorrect }} / $totalPuzzles",
        )
    }
}

class LogicChainsPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.LOGIC_CHAINS
    override val title = "Logic Chains"
    override val category = CognitiveCategory.LOGIC
    override val accentColor = MindyColors.LogicEmerald
    override val instructionSummary =
        "Inspect each 4-term progression (growing deltas, multiply-offset, or interleaved series) and select the exact next value."
    override val modes = listOf(
        GameModeOption("inductive", "Series Induction", "Procedural non-repeating Raven-style chains."),
    )

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val y = size.height / 2f
            listOf(0.18f, 0.4f, 0.62f, 0.84f).forEachIndexed { idx, x ->
                drawCircle(
                    color = if (idx == 3) MindyColors.LogicEmerald else MindyColors.LogicEmerald.copy(alpha = 0.45f),
                    radius = (3 + idx * 1.3f).dp.toPx(),
                    center = Offset(size.width * x, y),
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
    ): GameController = LogicChainsController(staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as LogicChainsController
        val state by ctrl.uiState.collectAsState()

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Spacer(Modifier.height(10.dp))

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                ObsidianCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 22.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp, horizontal = 12.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        state.puzzle.terms.forEach { t ->
                            Text("$t", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = MindyColors.TextPrimary)
                        }
                        Text("?", fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, color = MindyColors.HyperGold)
                    }
                }
                Spacer(Modifier.height(6.dp))
                EllipticalContactShadow(width = 230.dp, height = 22.dp)
            }

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                state.puzzle.options.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        pair.forEach { value ->
                            MachinedTouchPad(
                                accentColor = MindyColors.HyperGold,
                                onClick = { ctrl.choose(value) },
                                modifier = Modifier.weight(1f),
                                height = 78.dp,
                                cornerRadius = 16.dp,
                            ) {
                                Text("$value", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = MindyColors.TextPrimary)
                            }
                        }
                    }
                }
            }

            Text(
                text = state.lastFeedback,
                style = MaterialTheme.typography.bodyMedium,
                color = if (state.lastCorrect == true) MindyColors.LogicEmerald else MindyColors.SignalCoral,
            )
        }
    }
}
