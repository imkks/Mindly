package com.evertrail.mindy.games.logic

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.mindy.core.designsystem.LocalMindyPalette
import com.evertrail.mindy.core.designsystem.MindyBodyFont
import com.evertrail.mindy.core.designsystem.MindyColors
import com.evertrail.mindy.core.designsystem.MindyDisplayFont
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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private data class SequenceItem(
    val value: Int,
    val angleDeg: Float,
)

private data class SequencePuzzle(
    val shown: List<SequenceItem>,
    val answer: SequenceItem,
    val choices: List<SequenceItem>,
    val ruleLabel: String,
    val showNeedle: Boolean,
)

private data class SequenceBuilderState(
    val puzzle: SequencePuzzle? = null,
    val puzzleIndex: Int = 1,
    val totalPuzzles: Int = 10,
    val selectedChoiceIdx: Int? = null,
    val lastCorrect: Boolean? = null,
)

private class SequenceBuilderController(
    private val modeId: String,
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val totalPuzzles = 10
    private val trials = mutableListOf<TrialEvent>()
    private var paused = false
    private var finished = false
    private var puzzleStartMs = 0L

    private val _state = MutableStateFlow(SequenceBuilderState(totalPuzzles = totalPuzzles))
    val state: StateFlow<SequenceBuilderState> = _state.asStateFlow()

    private val _hudState = MutableStateFlow(GameHudState(progressLabel = "Puzzle 1 / $totalPuzzles", currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    override fun start() {
        paused = false
        finished = false
        nextPuzzle(1)
    }

    override fun pause() {
        paused = true
    }

    override fun resume() {
        if (finished) return
        paused = false
        puzzleStartMs = System.currentTimeMillis()
    }

    override fun stop() {
        finished = true
        scope.cancel()
    }

    private fun nextPuzzle(idx: Int) {
        val skill = staircase.effectiveSkillLevel
        val allowDual = modeId != "numeric"
        val family = when {
            skill < 2.2f -> 0
            skill < 4.5f -> Random.nextInt(2)
            skill < 7.0f -> listOf(0, 1, 2, 1, 2).random()
            else -> listOf(1, 2, 3, 2, 3, 0).random()
        }

        val items = mutableListOf<SequenceItem>()
        val ruleLabel: String
        val showNeedle = allowDual

        when (family) {
            0 -> {
                // Arithmetic + optional steady rotation
                val start = Random.nextInt(2, 14)
                val step = Random.nextInt(3, 8 + skill.roundToInt())
                val rotStep = if (showNeedle) listOf(45f, 90f).random() else 0f
                val baseAngle = if (showNeedle) listOf(0f, 45f, 90f).random() else 0f
                for (i in 0 until 5) {
                    items.add(SequenceItem(start + step * i, (baseAngle + rotStep * i) % 360f))
                }
                ruleLabel = if (showNeedle) "Arithmetic + ${rotStep.roundToInt()}° Turn" else "Arithmetic Progression"
            }
            1 -> {
                // Geometric doubling / growth
                val start = Random.nextInt(2, 6)
                val ratio = if (skill >= 5.0f && Random.nextBoolean()) 3 else 2
                val rotStep = if (showNeedle) 45f else 0f
                for (i in 0 until 5) {
                    val v = (0 until i).fold(start) { acc, _ -> acc * ratio }
                    items.add(SequenceItem(v, (rotStep * i) % 360f))
                }
                ruleLabel = if (showNeedle) "Dual-Rule · Rotation + Geometric" else "Geometric Progression"
            }
            2 -> {
                // Incremental delta (+2, +4, +6, +8)
                val start = Random.nextInt(1, 9)
                val d0 = Random.nextInt(2, 5)
                val dd = Random.nextInt(2, 4)
                var cur = start
                for (i in 0 until 5) {
                    items.add(SequenceItem(cur, (i * 90f) % 360f))
                    cur += d0 + i * dd
                }
                ruleLabel = if (showNeedle) "Accelerating Step + 90° Turn" else "Accelerating Step"
            }
            else -> {
                // Fibonacci-like running sum
                var a = Random.nextInt(2, 6)
                var b = Random.nextInt(a + 1, a + 6)
                val seq = mutableListOf(a, b)
                repeat(3) {
                    val next = a + b
                    seq.add(next)
                    a = b
                    b = next
                }
                seq.forEachIndexed { i, v ->
                    items.add(SequenceItem(v, (i * 45f) % 360f))
                }
                ruleLabel = if (showNeedle) "Recursive Sum + Rotation" else "Recursive Sum"
            }
        }

        val shown = items.take(4)
        val answer = items[4]
        val delta = (answer.value - shown.last().value).coerceAtLeast(3)
        val distractorValues = mutableSetOf<Int>()
        val candidates = listOf(
            answer.value - delta / 2,
            answer.value + delta / 2,
            answer.value + (if (delta > 6) 6 else 3),
            answer.value - (if (delta > 6) 6 else 2),
            answer.value + 12,
        )
        candidates.forEach { if (it > 0 && it != answer.value && distractorValues.size < 3) distractorValues.add(it) }
        while (distractorValues.size < 3) {
            distractorValues.add(answer.value + distractorValues.size + 4)
        }
        val dList = distractorValues.toList()
        val choices = if (showNeedle) {
            listOf(
                answer,
                // Correct number with wrong angle catches players who ignore the needle rule!
                SequenceItem(answer.value, (answer.angleDeg + 90f) % 360f),
                SequenceItem(dList[0], answer.angleDeg),
                SequenceItem(dList[1], (answer.angleDeg + 180f) % 360f),
            ).shuffled()
        } else {
            (listOf(answer) + dList.map { SequenceItem(it, answer.angleDeg) }).shuffled()
        }

        puzzleStartMs = System.currentTimeMillis()
        _state.value = SequenceBuilderState(
            puzzle = SequencePuzzle(shown, answer, choices, ruleLabel, showNeedle),
            puzzleIndex = idx,
            totalPuzzles = totalPuzzles,
        )
        pushHud(idx)
    }

    fun onChoiceSelected(choiceIdx: Int) {
        if (paused || finished) return
        val cur = _state.value
        val puzzle = cur.puzzle ?: return
        if (cur.selectedChoiceIdx != null) return
        val picked = puzzle.choices.getOrNull(choiceIdx) ?: return
        val correct = picked.value == puzzle.answer.value &&
            (!puzzle.showNeedle || picked.angleDeg == puzzle.answer.angleDeg)
        val now = System.currentTimeMillis()
        val rt = sensory.calibrator.normalizeReactionTime(now - puzzleStartMs, baselineLatencyMs)

        if (correct) sensory.onHit() else sensory.onError()
        val tierBefore = staircase.currentTier
        val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 7800L, floorMs = 2300L, halfLifeLevels = 5.5f)
        staircase.recordTrial(correct, reactionTimeMs = rt, targetRtMs = targetRt)
        trials.add(
            TrialEvent(
                isCorrect = correct,
                reactionTimeMs = rt,
                difficultyTier = tierBefore,
                timestampMs = now,
            ),
        )
        _state.value = cur.copy(selectedChoiceIdx = choiceIdx, lastCorrect = correct)
        pushHud(cur.puzzleIndex)

        scope.launch {
            delay(760L)
            if (finished) return@launch
            if (cur.puzzleIndex >= totalPuzzles) {
                finishSession()
            } else {
                nextPuzzle(cur.puzzleIndex + 1)
            }
        }
    }

    private fun pushHud(idx: Int) {
        _hudState.value = GameHudState(
            progressLabel = "Puzzle $idx / $totalPuzzles",
            progressFraction = ((idx - 1).toFloat() / totalPuzzles).coerceIn(0f, 1f),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
        )
    }

    private fun finishSession() {
        finished = true
        val median = TelemetryCalculator.medianReactionTimeMs(trials)
        val acc = staircase.overallAccuracy
        _hudState.value = GameHudState(
            progressLabel = "Complete",
            progressFraction = 1f,
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = (acc * 100f).roundToInt(),
            isFinished = true,
        )
        _summary.value = GameSummary(
            gameId = GameId.SEQUENCE_BUILDER,
            modeLabel = if (modeId == "numeric") "Numeric Series" else "Dual-Rule Progression",
            accuracy = acc,
            medianRtMs = median,
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = trials.toList(),
            customMetricLabel = "MEDIAN SOLVE RT",
            customMetricValue = "${median} ms",
        )
    }
}

class SequenceBuilderPlugin @Inject constructor() : BrainGamePlugin {
    override val id: GameId = GameId.SEQUENCE_BUILDER
    override val title: String = "Sequence Builder"
    override val category: CognitiveCategory = CognitiveCategory.LOGIC
    override val accentColor: Color = MindyColors.LogicRose
    override val instructionSummary: String =
        "Deduce the hidden numeric and rotational rule governing the 4-tile sequence, then select the exact tile that completes the missing fifth slot."
    override val modes: List<GameModeOption> = listOf(
        GameModeOption("standard", "Dual-Rule Progression", "Simultaneous numeric growth + vector rotation cues."),
        GameModeOption("numeric", "Numeric Series", "Pure arithmetic, geometric, and recursive sequences."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val ruleFamilies = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(2.2f, 4.5f, 7.0f), intArrayOf(1, 2, 3, 4))
        val paceSec = DifficultyCurves.asymptoticDecayMs(skillLevel, 7800L, 2300L, 5.5f) / 1000f
        return listOf(
            ParameterStat("Rule depth", "$ruleFamilies / 4"),
            ParameterStat("Target pace", String.format(Locale.US, "%.1fs", paceSec)),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val y = size.height / 2f
            val r = size.minDimension * 0.12f
            listOf(0.22f, 0.5f, 0.78f).forEachIndexed { idx, xFrac ->
                drawCircle(
                    color = if (idx == 2) accentColor else accentColor.copy(alpha = 0.55f),
                    radius = r,
                    center = Offset(size.width * xFrac, y),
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
    ): GameController = SequenceBuilderController(modeId, staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as SequenceBuilderController
        val state by ctrl.state.collectAsState()
        val palette = LocalMindyPalette.current
        val puzzle = state.puzzle ?: return

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Spacer(Modifier.height(4.dp))

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                Text(
                    text = "Deduce the rule and complete the missing slot",
                    fontFamily = MindyBodyFont,
                    fontSize = 14.sp,
                    color = palette.textSecondary,
                )

                // Horizontal 5-Tile Sequence Strip Card
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = palette.surfaceCard,
                    border = BorderStroke(1.dp, palette.hairline),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        puzzle.shown.forEach { item ->
                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(74.dp),
                                shape = RoundedCornerShape(14.dp),
                                color = palette.canvas,
                                border = BorderStroke(1.dp, palette.hairline),
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    if (puzzle.showNeedle) {
                                        NeedleGlyph(
                                            angleDeg = item.angleDeg,
                                            accentColor = palette.logicRose,
                                            stemColor = palette.textPrimary,
                                            modifier = Modifier.size(22.dp),
                                        )
                                        Spacer(Modifier.height(6.dp))
                                    }
                                    Text(
                                        text = item.value.toString(),
                                        fontFamily = MindyDisplayFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 15.sp,
                                        color = palette.textPrimary,
                                    )
                                }
                            }
                        }

                        // Missing '?' Slot
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(74.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                drawRoundRect(
                                    color = palette.logicRose.copy(alpha = 0.08f),
                                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(14.dp.toPx()),
                                )
                                drawRoundRect(
                                    color = palette.logicRose,
                                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(14.dp.toPx()),
                                    style = Stroke(
                                        width = 1.5.dp.toPx(),
                                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
                                    ),
                                )
                            }
                            Text(
                                text = "?",
                                fontFamily = MindyDisplayFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 22.sp,
                                color = palette.logicRose,
                            )
                        }
                    }
                }
            }

            // 2x2 Ergonomic Answer Cards
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                for (row in 0..1) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        for (col in 0..1) {
                            val choiceIdx = row * 2 + col
                            val item = puzzle.choices[choiceIdx]
                            val isSelected = state.selectedChoiceIdx == choiceIdx
                            val isCorrectChoice = item.value == puzzle.answer.value &&
                                (!puzzle.showNeedle || item.angleDeg == puzzle.answer.angleDeg)
                            val showFeedback = state.selectedChoiceIdx != null

                            val bg = when {
                                showFeedback && isSelected && isCorrectChoice -> palette.flexEmerald.copy(alpha = 0.16f)
                                showFeedback && isSelected && !isCorrectChoice -> palette.signalCoral.copy(alpha = 0.16f)
                                showFeedback && isCorrectChoice -> palette.flexEmerald.copy(alpha = 0.10f)
                                else -> palette.surfaceCard
                            }
                            val border = when {
                                showFeedback && isSelected && isCorrectChoice -> palette.flexEmerald
                                showFeedback && isSelected && !isCorrectChoice -> palette.signalCoral
                                showFeedback && isCorrectChoice -> palette.flexEmerald.copy(alpha = 0.6f)
                                else -> palette.hairline
                            }

                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(98.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                    ) { ctrl.onChoiceSelected(choiceIdx) },
                                shape = RoundedCornerShape(18.dp),
                                color = bg,
                                border = BorderStroke(if (showFeedback && (isSelected || isCorrectChoice)) 1.5.dp else 1.dp, border),
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.Center,
                                ) {
                                    if (puzzle.showNeedle) {
                                        NeedleGlyph(
                                            angleDeg = item.angleDeg,
                                            accentColor = palette.logicRose,
                                            stemColor = palette.textPrimary,
                                            modifier = Modifier.size(22.dp),
                                        )
                                        Spacer(Modifier.height(8.dp))
                                    }
                                    Text(
                                        text = item.value.toString(),
                                        fontFamily = MindyDisplayFont,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 22.sp,
                                        color = palette.textPrimary,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Minimal Footer — reveal hidden rule only after answering
            Text(
                text = if (state.selectedChoiceIdx != null) puzzle.ruleLabel else "Deduce the pattern",
                fontFamily = MindyDisplayFont,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                color = palette.textMuted,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
    }
}

@Composable
private fun NeedleGlyph(
    angleDeg: Float,
    accentColor: Color,
    stemColor: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension * 0.44f
        val rad = (angleDeg - 90f) * PI / 180.0
        val tip = Offset(c.x + (r * cos(rad)).toFloat(), c.y + (r * sin(rad)).toFloat())
        val base = Offset(c.x - (r * 0.72f * cos(rad)).toFloat(), c.y - (r * 0.72f * sin(rad)).toFloat())
        drawLine(color = stemColor, start = base, end = tip, strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
        drawCircle(color = accentColor, radius = 3.dp.toPx(), center = tip)
    }
}
