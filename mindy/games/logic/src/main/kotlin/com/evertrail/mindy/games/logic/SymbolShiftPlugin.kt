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
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlin.random.Random

private data class OpGlyph(
    val rotDeg: Int,
    val filled: Boolean,
    val isCyan: Boolean,
    val isDiamond: Boolean = false,
)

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
    private var pauseStartMs = 0L
    private var pausedAccumMs = 0L
    private var isPaused = false
    private var finished = false
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(SymbolShiftUiState())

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

    private fun nextPuzzle() {
        if (finished) return
        if (current >= totalPuzzles) {
            finishSession()
            return
        }
        current++
        val skill = staircase.effectiveSkillLevel
        val useShapeOp = skill >= 6.5f
        val opCount = if (useShapeOp) {
            DifficultyCurves.bandedInt(skill, floatArrayOf(7.8f, 9.8f), intArrayOf(2, 3, 4))
        } else {
            DifficultyCurves.bandedInt(skill, floatArrayOf(2.6f, 5.5f), intArrayOf(1, 2, 3))
        }
        val opPool = if (useShapeOp) listOf(0, 1, 2, 3) else listOf(0, 1, 2)
        val activeOps = opPool.shuffled().take(opCount).toSet()
        val rotDelta = if (0 in activeOps) listOf(90, 180, 270).random() else 0
        val flipFill = 1 in activeOps
        val flipColor = 2 in activeOps
        val flipShape = 3 in activeOps

        fun apply(g: OpGlyph) = OpGlyph(
            rotDeg = (g.rotDeg + rotDelta) % 360,
            filled = if (flipFill) !g.filled else g.filled,
            isCyan = if (flipColor) !g.isCyan else g.isCyan,
            isDiamond = if (flipShape) !g.isDiamond else g.isDiamond,
        )

        val ex1 = OpGlyph(listOf(0, 90, 180).random(), Random.nextBoolean(), Random.nextBoolean(), useShapeOp && Random.nextBoolean())
        val ex2 = OpGlyph((ex1.rotDeg + 90) % 360, !ex1.filled, !ex1.isCyan, if (useShapeOp) !ex1.isDiamond else false)
        var qIn = OpGlyph(listOf(0, 90, 180, 270).random(), Random.nextBoolean(), Random.nextBoolean(), useShapeOp && Random.nextBoolean())
        var tries = 0
        while ((qIn == ex1 || qIn == ex2) && tries < 20) {
            tries++
            qIn = OpGlyph(listOf(0, 90, 180, 270).random(), Random.nextBoolean(), Random.nextBoolean(), useShapeOp && Random.nextBoolean())
        }
        val ans = apply(qIn)

        val opts = mutableSetOf(ans)
        // Balanced distractors eliminate majority-vote attribute exploits at skill >= 4.5
        if (skill >= 4.5f) {
            val altRot = (ans.rotDeg + listOf(90, 180, 270).random()) % 360
            val d1 = ans.copy(rotDeg = altRot, filled = !ans.filled)
            val d2 = ans.copy(filled = !ans.filled, isCyan = !ans.isCyan)
            val d3 = if (useShapeOp) {
                ans.copy(rotDeg = altRot, isCyan = !ans.isCyan, isDiamond = !ans.isDiamond)
            } else {
                ans.copy(rotDeg = altRot, isCyan = !ans.isCyan)
            }
            opts.add(d1); opts.add(d2); opts.add(d3)
        }
        while (opts.size < 4) {
            opts.add(
                OpGlyph(
                    rotDeg = listOf(0, 90, 180, 270).random(),
                    filled = Random.nextBoolean(),
                    isCyan = Random.nextBoolean(),
                    isDiamond = useShapeOp && Random.nextBoolean(),
                )
            )
        }
        pausedAccumMs = 0L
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
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
            statusHint = "Decode the hidden operator [X] and predict the output",
        )
    }

    fun choose(option: OpGlyph) {
        if (isPaused || finished) return
        val state = uiState.value
        val rawRt = (System.currentTimeMillis() - startMs - pausedAccumMs).coerceAtLeast(100L)
        val rt = sensory.calibrator.normalizeReactionTime(rawRt, baselineLatencyMs)
        val correct = option == state.answer
        if (correct) sensory.onHit() else sensory.onError()
        val preTier = staircase.currentTier
        val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 7500L, floorMs = 2400L, halfLifeLevels = 5.5f)
        staircase.recordTrial(correct, reactionTimeMs = rt, targetRtMs = targetRt)
        trials.add(TrialEvent(isCorrect = correct, reactionTimeMs = rt, difficultyTier = preTier))
        uiState.value = state.copy(
            lastCorrect = correct,
            lastFeedback = if (correct) "Operator decoded!" else "Missed transformation rule",
        )
        nextPuzzle()
    }

    private fun finishSession() {
        finished = true
        _summary.value = GameSummary(
            gameId = GameId.SYMBOL_SHIFT,
            modeLabel = "Black-Box Mapping",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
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
        val useShapeOp = skillLevel >= 6.5f
        val ops = if (useShapeOp) {
            DifficultyCurves.bandedInt(skillLevel, floatArrayOf(7.8f, 9.8f), intArrayOf(2, 3, 4))
        } else {
            DifficultyCurves.bandedInt(skillLevel, floatArrayOf(2.6f, 5.5f), intArrayOf(1, 2, 3))
        }
        val maxOps = if (useShapeOp) 4 else 3
        val paceSec = DifficultyCurves.asymptoticDecayMs(skillLevel, 7500L, 2400L, 5.5f) / 1000f
        return listOf(
            ParameterStat("Active ops", "$ops / $maxOps"),
            ParameterStat("Target pace", "${String.format(Locale.US, "%.1f", paceSec)}s"),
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
                if (glyph.isDiamond) {
                    // Asymmetric kite so 90°/180°/270° rotations are always visually distinct
                    moveTo(w / 2f, h * 0.06f)
                    lineTo(w * 0.84f, h * 0.52f)
                    lineTo(w / 2f, h * 0.90f)
                    lineTo(w * 0.16f, h * 0.52f)
                    close()
                } else {
                    moveTo(w / 2f, h * 0.08f)
                    lineTo(w * 0.88f, h * 0.82f)
                    lineTo(w * 0.12f, h * 0.82f)
                    close()
                }
            }
            drawPath(p, col, style = if (glyph.filled) Fill else Stroke(3.dp.toPx()))
        }
    }
}
