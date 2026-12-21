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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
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
    private var pauseStartMs = 0L
    private var pausedAccumMs = 0L
    private var isPaused = false
    private var finished = false
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(LogicChainsUiState())

    override fun start() {
        current = 0
        isPaused = false
        finished = false
        pauseStartMs = 0L
        pausedAccumMs = 0L
        trials.clear()
        nextPuzzle()
    }

    override fun pause() {
        if (isPaused || finished) return
        isPaused = true
        pauseStartMs = System.currentTimeMillis()
    }

    override fun resume() {
        if (!isPaused || finished) return
        isPaused = false
        if (pauseStartMs > 0L) {
            pausedAccumMs += (System.currentTimeMillis() - pauseStartMs).coerceAtLeast(0L)
            pauseStartMs = 0L
        }
    }

    override fun stop() {
        finished = true
        scope.cancel()
    }

    private fun pickFamily(skill: Float): Int {
        val maxFamily = DifficultyCurves.bandedInt(skill, floatArrayOf(2.0f, 4.0f, 6.2f), intArrayOf(1, 2, 3, 4))
        // Weight harder families higher as skill rises instead of uniformly sampling easy +step
        val weights = (0 until maxFamily).map { fam ->
            when {
                skill < 4.0f -> 1f
                fam == 0 -> 0.35f
                fam == maxFamily - 1 -> 2.0f
                else -> 1.2f
            }
        }
        var roll = Random.nextFloat() * weights.sum()
        for (i in weights.indices) {
            roll -= weights[i]
            if (roll <= 0f) return i
        }
        return maxFamily - 1
    }

    private fun generatePuzzle(): ChainPuzzle {
        val skill = staircase.effectiveSkillLevel
        val kind = pickFamily(skill)
        val terms: List<Int>
        val answer: Int
        val rule: String
        when (kind) {
            0 -> {
                // Steady arithmetic progression (+step)
                val start = Random.nextInt(2, 14)
                val step = Random.nextInt(2, (6 + skill.toInt()).coerceAtMost(18))
                val list = List(5) { i -> start + step * i }
                terms = list.take(4)
                answer = list.last()
                rule = "Add +$step each step"
            }
            1 -> {
                // Growing delta progression (+d, +d+step, ...)
                val start = Random.nextInt(2, 12)
                var d = Random.nextInt(2, 6)
                val step = Random.nextInt(1, if (skill >= 6.0f) 6 else 4)
                val list = mutableListOf(start)
                repeat(4) {
                    list.add(list.last() + d)
                    d += step
                }
                terms = list.take(4)
                answer = list.last()
                rule = "Difference increases by +$step each step"
            }
            2 -> {
                // Multiplicative + offset (avoid constant fixed points like [2, 2, 2, 2]!)
                val mult = if (skill >= 7.5f && Random.nextBoolean()) 3 else 2
                var start = Random.nextInt(2, 6)
                var offset = Random.nextInt(-2, 5)
                var tries = 0
                while ((start * mult + offset <= start || start * mult + offset <= 0) && tries < 20) {
                    tries++
                    start = Random.nextInt(2, 7)
                    offset = Random.nextInt(-2, 5)
                }
                if (start * mult + offset <= start) offset = 1
                val list = mutableListOf(start)
                repeat(4) { list.add(list.last() * mult + offset) }
                terms = list.take(4)
                answer = list.last()
                rule = if (offset >= 0) "×$mult + $offset" else "×$mult − ${-offset}"
            }
            else -> {
                // Dual-interleaved series with 6 shown terms so both alternating rules are unambiguous
                val a0 = Random.nextInt(2, 9); val da = Random.nextInt(3, 8)
                val b0 = Random.nextInt(18, 30); val db = Random.nextInt(-5, -1)
                terms = listOf(a0, b0, a0 + da, b0 + db, a0 + 2 * da, b0 + 2 * db)
                answer = a0 + 3 * da
                rule = "Alternating slots: +$da and $db"
            }
        }
        val opts = mutableSetOf(answer)
        val spread = if (skill >= 5.0f) listOf(-3, -2, -1, 1, 2, 3, 4) else listOf(-8, -5, -3, 3, 5, 8, 11)
        while (opts.size < 4) {
            val distractor = answer + spread.random()
            if (distractor > 0) opts.add(distractor)
        }
        return ChainPuzzle(terms, answer, opts.shuffled(), rule)
    }

    private fun nextPuzzle() {
        if (finished) return
        if (current >= totalPuzzles) {
            finishSession()
            return
        }
        current++
        pausedAccumMs = 0L
        startMs = System.currentTimeMillis()
        uiState.value = uiState.value.copy(puzzle = generatePuzzle())
        _hudState.value = GameHudState(
            progressLabel = "Chain $current / $totalPuzzles",
            progressFraction = (current - 1).coerceAtLeast(0).toFloat() / totalPuzzles.toFloat(),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
            statusHint = "Deduce the hidden rule for ?",
        )
    }

    fun choose(value: Int) {
        if (isPaused || finished) return
        val state = uiState.value
        val rawRt = (System.currentTimeMillis() - startMs - pausedAccumMs).coerceAtLeast(100L)
        val rt = sensory.calibrator.normalizeReactionTime(rawRt, baselineLatencyMs)
        val correct = value == state.puzzle.answer
        if (correct) sensory.onHit() else sensory.onError()
        val preTier = staircase.currentTier
        val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 8500L, floorMs = 2600L, halfLifeLevels = 5.5f)
        staircase.recordTrial(correct, reactionTimeMs = rt, targetRtMs = targetRt)
        trials.add(TrialEvent(isCorrect = correct, reactionTimeMs = rt, difficultyTier = preTier))
        uiState.value = state.copy(
            lastCorrect = correct,
            lastFeedback = if (correct) "Exact! (${state.puzzle.ruleLabel})" else "Rule: ${state.puzzle.ruleLabel} → ${state.puzzle.answer}",
        )
        nextPuzzle()
    }

    private fun finishSession() {
        finished = true
        _summary.value = GameSummary(
            gameId = GameId.LOGIC_CHAINS,
            modeLabel = "Series Induction",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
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

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val families = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(2.0f, 4.0f, 6.2f), intArrayOf(1, 2, 3, 4))
        val paceSec = DifficultyCurves.asymptoticDecayMs(skillLevel, 8500L, 2600L, 5.5f) / 1000f
        return listOf(
            ParameterStat("Rule families", "$families / 4"),
            ParameterStat("Target pace", "${String.format(Locale.US, "%.1f", paceSec)}s"),
        )
    }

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
                        val termSize = if (state.puzzle.terms.size >= 6) 22.sp else 28.sp
                        state.puzzle.terms.forEach { t ->
                            Text("$t", fontSize = termSize, maxLines = 1, softWrap = false, fontWeight = FontWeight.Bold, color = MindyColors.TextPrimary)
                        }
                        Text("?", fontSize = if (state.puzzle.terms.size >= 6) 26.sp else 32.sp, maxLines = 1, fontWeight = FontWeight.ExtraBold, color = MindyColors.HyperGold)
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
