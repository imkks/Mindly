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
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.evertrail.mindy.core.designsystem.EllipticalContactShadow
import com.evertrail.mindy.core.designsystem.GlowPill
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
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlin.random.Random

private data class OpGlyph(val rotDeg: Int, val filled: Boolean, val isCyan: Boolean)

private data class SymbolShiftUiState(
    val examples: List<Pair<OpGlyph, OpGlyph>> = emptyList(),
    val queryInput: OpGlyph = OpGlyph(0, false, true),
    val answer: OpGlyph = OpGlyph(90, true, true),
    val options: List<OpGlyph> = emptyList(),
    val lastFeedback: String = "",
    val lastCorrect: Boolean? = null,
)

private class SymbolShiftController(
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

    val uiState = MutableStateFlow(SymbolShiftUiState())

    override fun start() {
        current = 0
        trials.clear()
        nextPuzzle()
    }

    override fun pause() {}
    override fun resume() { startMs = System.currentTimeMillis() }
    override fun stop() { scope.cancel() }

    private fun nextPuzzle() {
        if (current >= totalPuzzles) {
            finishSession()
            return
        }
        current++
        val skill = staircase.effectiveSkillLevel
        val opCount = DifficultyCurves.bandedInt(skill, floatArrayOf(2.6f, 5.5f), intArrayOf(1, 2, 3))
        val activeOps = listOf(0, 1, 2).shuffled().take(opCount).toSet()
        val rotDelta = if (0 in activeOps) listOf(90, 180, 270).random() else 0
        val flipFill = 1 in activeOps
        val flipColor = 2 in activeOps

        fun apply(g: OpGlyph) = OpGlyph(
            rotDeg = (g.rotDeg + rotDelta) % 360,
            filled = if (flipFill) !g.filled else g.filled,
            isCyan = if (flipColor) !g.isCyan else g.isCyan,
        )

        val ex1 = OpGlyph(listOf(0, 90, 180).random(), Random.nextBoolean(), Random.nextBoolean())
        val ex2 = OpGlyph((ex1.rotDeg + 90) % 360, !ex1.filled, !ex1.isCyan)
        val qIn = OpGlyph(listOf(0, 90, 180, 270).random(), Random.nextBoolean(), Random.nextBoolean())
        val ans = apply(qIn)

        val opts = mutableSetOf(ans)
        // Closer near-miss distractors at higher skill (differ by only 1 attribute)
        if (skill >= 4.5f) {
            opts.add(ans.copy(rotDeg = (ans.rotDeg + 90) % 360))
            opts.add(ans.copy(filled = !ans.filled))
            opts.add(ans.copy(isCyan = !ans.isCyan))
        }
        while (opts.size < 4) {
            opts.add(
                OpGlyph(
                    rotDeg = listOf(0, 90, 180, 270).random(),
                    filled = Random.nextBoolean(),
                    isCyan = Random.nextBoolean(),
                )
            )
        }
        startMs = System.currentTimeMillis()
        uiState.value = SymbolShiftUiState(
            examples = listOf(ex1 to apply(ex1), ex2 to apply(ex2)),
            queryInput = qIn,
            answer = ans,
            options = opts.shuffled(),
            lastFeedback = uiState.value.lastFeedback,
            lastCorrect = uiState.value.lastCorrect,
        )
        _hudState.value = GameHudState(
            progressLabel = "Operator $current / $totalPuzzles",
            progressFraction = (current - 1).coerceAtLeast(0).toFloat() / totalPuzzles.toFloat(),
            currentTier = staircase.currentTier,
            accuracyPercent = (staircase.overallAccuracy * 100f).roundToInt(),
            statusHint = "Decode the hidden operator [X] and predict the output",
        )
    }

    fun choose(option: OpGlyph) {
        val state = uiState.value
        val rt = sensory.calibrator.normalizeReactionTime(System.currentTimeMillis() - startMs, baselineLatencyMs)
        val correct = option == state.answer
        if (correct) sensory.onHit() else sensory.onError()
        val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 7500L, floorMs = 2400L, halfLifeLevels = 5.5f)
        staircase.recordTrial(correct, reactionTimeMs = rt, targetRtMs = targetRt)
        trials.add(TrialEvent(isCorrect = correct, reactionTimeMs = rt, difficultyTier = staircase.currentTier))
        uiState.value = state.copy(
            lastCorrect = correct,
            lastFeedback = if (correct) "Operator decoded!" else "Missed transformation rule",
        )
        nextPuzzle()
    }

    private fun finishSession() {
        _summary.value = GameSummary(
            gameId = GameId.SYMBOL_SHIFT,
            modeLabel = "Black-Box Operator",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            trials = trials.toList(),
            customMetricLabel = "Operators Decoded",
            customMetricValue = "${trials.count { it.isCorrect }} / $totalPuzzles",
        )
    }
}

class SymbolShiftPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.SYMBOL_SHIFT
    override val title = "Symbol Shift"
    override val category = CognitiveCategory.LOGIC
    override val accentColor = MindyColors.LogicEmerald
    override val instructionSummary =
        "Observe two example input → [X] → output pipes (rotation, fill toggle, color flip), then select the exact output for the third input."
    override val modes = listOf(
        GameModeOption("operator", "Black-Box Mapping", "Fluid relational transformation induction."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val ops = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(2.6f, 5.5f), intArrayOf(1, 2, 3))
        val paceSec = DifficultyCurves.asymptoticDecayMs(skillLevel, 7500L, 2400L, 5.5f) / 1000f
        return listOf(
            ParameterStat("Active ops", "$ops / 3"),
            ParameterStat("Target pace", "${"%.1f".format(paceSec)}s"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            drawCircle(MindyColors.SpeedCyan, 5.dp.toPx(), Offset(size.width * 0.2f, size.height * 0.5f))
            drawLine(MindyColors.TextMuted, Offset(size.width * 0.34f, size.height * 0.5f), Offset(size.width * 0.66f, size.height * 0.5f), 2.dp.toPx(), cap = StrokeCap.Round)
            drawCircle(MindyColors.LogicEmerald, 5.dp.toPx(), Offset(size.width * 0.8f, size.height * 0.5f))
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = SymbolShiftController(staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as SymbolShiftController
        val state by ctrl.uiState.collectAsState()

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ObsidianCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("EXAMPLES", style = MaterialTheme.typography.labelSmall, color = MindyColors.TextMuted)
                    state.examples.forEach { (inp, out) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GlyphBadge(inp)
                            GlowPill("[ X ]", MindyColors.MetallicSilver, neutralWhenUnselected = true)
                            Text("→", color = MindyColors.TextMuted)
                            GlyphBadge(out)
                        }
                    }
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                ObsidianCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 22.dp,
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 20.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlyphBadge(state.queryInput)
                        GlowPill("[ X ]", MindyColors.HyperGold, selected = true)
                        Text("→", color = MindyColors.HyperGold)
                        Text("?", style = MaterialTheme.typography.displaySmall, color = MindyColors.HyperGold)
                    }
                }
                Spacer(Modifier.height(6.dp))
                EllipticalContactShadow(width = 230.dp, height = 20.dp)
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                state.options.chunked(2).forEach { pair ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        pair.forEach { opt ->
                            MachinedTouchPad(
                                accentColor = MindyColors.HyperGold,
                                onClick = { ctrl.choose(opt) },
                                modifier = Modifier.weight(1f),
                                height = 82.dp,
                                cornerRadius = 16.dp,
                            ) {
                                GlyphBadge(opt)
                            }
                        }
                    }
                }
            }

            Text(
                state.lastFeedback,
                style = MaterialTheme.typography.bodyMedium,
                color = if (state.lastCorrect == true) MindyColors.LogicEmerald else MindyColors.SignalCoral,
            )
            Spacer(Modifier.height(2.dp))
        }
    }
}

@Composable
private fun GlyphBadge(glyph: OpGlyph) {
    val col = if (glyph.isCyan) MindyColors.SpeedCyan else MindyColors.LogicEmerald
    Canvas(modifier = Modifier.size(42.dp)) {
        rotate(glyph.rotDeg.toFloat()) {
            val w = size.width; val h = size.height
            val p = Path().apply {
                moveTo(w / 2f, h * 0.08f)
                lineTo(w * 0.88f, h * 0.82f)
                lineTo(w * 0.12f, h * 0.82f)
                close()
            }
            drawPath(p, col, style = if (glyph.filled) Fill else Stroke(3.dp.toPx()))
        }
    }
}
