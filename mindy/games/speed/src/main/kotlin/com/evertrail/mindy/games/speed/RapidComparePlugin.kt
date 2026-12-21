package com.evertrail.mindy.games.speed

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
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
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlin.random.Random

private data class ConstellationGlyph(val dots: Set<Int>, val edges: Set<Pair<Int, Int>>)

private data class RapidCompareUiState(
    val left: ConstellationGlyph = ConstellationGlyph(emptySet(), emptySet()),
    val right: ConstellationGlyph = ConstellationGlyph(emptySet(), emptySet()),
    val lastCorrect: Boolean? = null,
)

private class RapidCompareController(
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val totalTrials = 20
    private val collinearEdges = setOf(0 to 2, 3 to 5, 6 to 8, 0 to 6, 1 to 7, 2 to 8, 0 to 8, 2 to 6)
    private var currentTrial = 0
    private var areSame = true
    private var trialStartMs = 0L
    private var pauseStartMs = 0L
    private var pausedAccumMs = 0L
    private var isPaused = false
    private var finished = false
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(RapidCompareUiState())

    override fun start() {
        currentTrial = 0
        isPaused = false
        finished = false
        pauseStartMs = 0L
        pausedAccumMs = 0L
        trials.clear()
        nextTrial()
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

    private fun generateGlyph(segmentCount: Int): ConstellationGlyph {
        val edges = mutableSetOf<Pair<Int, Int>>()
        val dots = mutableSetOf<Int>()
        var attempts = 0
        while (edges.size < segmentCount && attempts < 80) {
            attempts++
            val a = Random.nextInt(9)
            val b = Random.nextInt(9)
            if (a == b) continue
            val pair = if (a < b) a to b else b to a
            if (pair in collinearEdges) continue
            if (edges.add(pair)) {
                dots.add(a)
                dots.add(b)
            }
        }
        return ConstellationGlyph(dots, edges)
    }

    private fun mutateGlyph(base: ConstellationGlyph): ConstellationGlyph {
        val changeCount = (if (staircase.effectiveSkillLevel >= 2.8f) 1 else 2).coerceAtMost(base.edges.size)
        val dropped = base.edges.shuffled().take(changeCount).toSet()
        val newEdges = (base.edges - dropped).toMutableSet()
        val candidates = mutableListOf<Pair<Int, Int>>()
        for (a in 0 until 9) {
            for (b in a + 1 until 9) {
                val pair = a to b
                if (pair !in collinearEdges && pair !in base.edges) {
                    candidates.add(pair)
                }
            }
        }
        candidates.shuffled().take(changeCount).forEach { newEdges.add(it) }
        val newDots = newEdges.flatMap { listOf(it.first, it.second) }.toSet()
        return ConstellationGlyph(newDots, newEdges)
    }

    private fun nextTrial() {
        if (finished) return
        if (currentTrial >= totalTrials) {
            finishSession()
            return
        }
        currentTrial++
        val segs = DifficultyCurves.bandedInt(staircase.effectiveSkillLevel, floatArrayOf(2.0f, 3.8f, 5.5f, 7.5f, 9.5f, 11.5f), intArrayOf(2, 3, 4, 5, 6, 7, 8))
        val left = generateGlyph(segs)
        areSame = Random.nextBoolean()
        val right = if (areSame) left else mutateGlyph(left)
        pausedAccumMs = 0L
        trialStartMs = System.currentTimeMillis()
        uiState.value = RapidCompareUiState(left = left, right = right, lastCorrect = uiState.value.lastCorrect)
        _hudState.value = GameHudState(
            progressLabel = "Pair $currentTrial / $totalTrials",
            progressFraction = (currentTrial - 1).coerceAtLeast(0).toFloat() / totalTrials.toFloat(),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
            statusHint = "Are both constellations identical?",
        )
    }

    fun respond(userSaysSame: Boolean) {
        if (isPaused || finished) return
        val rawRt = (System.currentTimeMillis() - trialStartMs - pausedAccumMs).coerceAtLeast(80L)
        val rt = sensory.calibrator.normalizeReactionTime(rawRt, baselineLatencyMs)
        val correct = userSaysSame == areSame
        if (correct) sensory.onHit() else sensory.onError()
        val skill = staircase.effectiveSkillLevel
        val segs = uiState.value.left.edges.size.coerceAtLeast(2)
        val preTier = staircase.currentTier
        val targetRt = segs * DifficultyCurves.asymptoticDecayMs(skill, startMs = 380L, floorMs = 150L, halfLifeLevels = 5.5f) + 450L
        staircase.recordTrial(correct, reactionTimeMs = rt, targetRtMs = targetRt)
        trials.add(TrialEvent(isCorrect = correct, reactionTimeMs = rt, difficultyTier = preTier))
        uiState.value = uiState.value.copy(lastCorrect = correct)
        nextTrial()
    }

    private fun finishSession() {
        finished = true
        val acc = staircase.overallAccuracy
        val medRt = TelemetryCalculator.medianReactionTimeMs(trials)
        val calibration = when {
            acc < 0.72f && medRt < 850L -> "Impulsive"
            acc >= 0.9f && medRt > 1500L -> "Cautious"
            else -> "Balanced"
        }
        _summary.value = GameSummary(
            gameId = GameId.RAPID_COMPARE,
            modeLabel = "Constellation Check",
            accuracy = acc,
            medianRtMs = medRt,
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = trials.toList(),
            customMetricLabel = "Speed–Accuracy Style",
            customMetricValue = calibration,
        )
    }
}

class RapidComparePlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.RAPID_COMPARE
    override val title = "Rapid Compare"
    override val category = CognitiveCategory.SPEED
    override val accentColor = MindyColors.SpeedCyan
    override val instructionSummary =
        "Compare the two minimalist constellations side-by-side and decide SAME or DIFFERENT as fast as accurately possible."
    override val modes = listOf(
        GameModeOption("standard", "Constellation Check", "Single-segment micro-differences at higher tiers."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val segs = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(2.0f, 3.8f, 5.5f, 7.5f, 9.5f, 11.5f), intArrayOf(2, 3, 4, 5, 6, 7, 8))
        val diff = if (skillLevel >= 2.8f) "1 edge" else "2 edges"
        val pace = segs * DifficultyCurves.asymptoticDecayMs(skillLevel, 380L, 150L, 5.5f) + 450L
        return listOf(
            ParameterStat("Segments", "$segs"),
            ParameterStat("Mutation", diff),
            ParameterStat("Target pace", "$pace ms"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val l1 = Offset(size.width * 0.16f, size.height * 0.3f)
            val l2 = Offset(size.width * 0.36f, size.height * 0.7f)
            val r1 = Offset(size.width * 0.64f, size.height * 0.3f)
            val r2 = Offset(size.width * 0.84f, size.height * 0.7f)
            drawLine(MindyColors.SpeedCyan, l1, l2, 2.5.dp.toPx(), cap = StrokeCap.Round)
            drawLine(MindyColors.SpeedCyan, r1, r2, 2.5.dp.toPx(), cap = StrokeCap.Round)
            listOf(l1, l2, r1, r2).forEach { drawCircle(MindyColors.TextPrimary, 3.5.dp.toPx(), it) }
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = RapidCompareController(staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as RapidCompareController
        val state by ctrl.uiState.collectAsState()
        val borderColor = when (state.lastCorrect) {
            true -> MindyColors.LogicEmerald.copy(alpha = 0.55f)
            false -> MindyColors.SignalCoral.copy(alpha = 0.6f)
            null -> MindyColors.Hairline
        }

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(8.dp))

            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    ConstellationCard(state.left, borderColor, Modifier.weight(1f))
                    ConstellationCard(state.right, borderColor, Modifier.weight(1f))
                }
                Spacer(Modifier.height(14.dp))
                EllipticalContactShadow(width = 260.dp, height = 22.dp)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                MachinedTouchPad(
                    accentColor = MindyColors.SignalCoral,
                    onClick = { ctrl.respond(userSaysSame = false) },
                    modifier = Modifier.weight(1f),
                    height = 68.dp,
                    cornerRadius = 20.dp,
                ) {
                    Text(
                        text = "DIFFERENT",
                        fontWeight = FontWeight.Bold,
                        color = MindyColors.SignalCoral,
                        letterSpacing = 1.sp,
                    )
                }
                MachinedTouchPad(
                    accentColor = MindyColors.SpeedCyan,
                    onClick = { ctrl.respond(userSaysSame = true) },
                    modifier = Modifier.weight(1f),
                    height = 68.dp,
                    cornerRadius = 20.dp,
                ) {
                    Text(
                        text = "SAME",
                        fontWeight = FontWeight.Bold,
                        color = MindyColors.SpeedCyan,
                        letterSpacing = 1.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun ConstellationCard(
    glyph: ConstellationGlyph,
    borderColor: Color,
    modifier: Modifier = Modifier,
) {
    ObsidianCard(
        modifier = modifier.aspectRatio(1f),
        cornerRadius = 22.dp,
        borderColor = borderColor,
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .padding(22.dp),
        ) {
            fun pos(idx: Int): Offset {
                val c = idx % 3
                val r = idx / 3
                return Offset(size.width * (c / 2f), size.height * (r / 2f))
            }
            for (i in 0 until 9) {
                val p = pos(i)
                drawCircle(MindyColors.AbyssalDeep, 7.dp.toPx(), p)
                drawCircle(
                    brush = Brush.verticalGradient(
                        listOf(MindyColors.Hairline, MindyColors.MetallicSilver.copy(alpha = 0.24f)),
                    ),
                    radius = 7.dp.toPx(),
                    center = p,
                    style = Stroke(width = 1.dp.toPx()),
                )
            }
            glyph.edges.forEach { (a, b) ->
                drawLine(MindyColors.SpeedCyan.copy(alpha = 0.24f), pos(a), pos(b), 7.dp.toPx(), cap = StrokeCap.Round)
                drawLine(MindyColors.SpeedCyan, pos(a), pos(b), 2.8.dp.toPx(), cap = StrokeCap.Round)
            }
            glyph.dots.forEach { d ->
                val p = pos(d)
                drawCircle(MindyColors.SpeedCyan.copy(alpha = 0.30f), 9.dp.toPx(), p)
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(MindyColors.TextPrimary, MindyColors.MetallicSilver),
                        center = Offset(p.x - 1.5.dp.toPx(), p.y - 1.5.dp.toPx()),
                        radius = 6.dp.toPx(),
                    ),
                    radius = 5.dp.toPx(),
                    center = p,
                )
            }
        }
    }
}
