package com.evertrail.mindy.games.focus

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlin.random.Random

private data class BlueprintCell(val shape: Int, val colorIdx: Int, val hollow: Boolean)

private data class SpotDiffUiState(
    val reference: List<BlueprintCell> = emptyList(),
    val test: List<BlueprintCell> = emptyList(),
    val diffIndices: Set<Int> = emptySet(),
    val foundIndices: Set<Int> = emptySet(),
    val wrongIndex: Int? = null,
)

private class SpotTheDifferenceController(
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val totalBoards = 6
    private var currentBoard = 0
    private var startMs = 0L
    private var mistakes = 0
    private var boardMistakes = 0
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(SpotDiffUiState())

    override fun start() {
        currentBoard = 0
        mistakes = 0
        trials.clear()
        nextBoard()
    }

    override fun pause() {}
    override fun resume() { startMs = System.currentTimeMillis() }
    override fun stop() { scope.cancel() }

    private fun nextBoard() {
        if (currentBoard >= totalBoards) {
            finishSession()
            return
        }
        currentBoard++
        val skill = staircase.effectiveSkillLevel
        val count = 12 // 4x3 blueprints
        val ref = List(count) { BlueprintCell(Random.nextInt(3), Random.nextInt(3), Random.nextBoolean()) }
        val diffCount = DifficultyCurves.bandedInt(skill, floatArrayOf(2.5f, 5.2f, 8.2f), intArrayOf(2, 3, 4, 5))
        val diffs = (0 until count).shuffled().take(diffCount).toSet()
        // At higher levels, prefer subtle single-attribute fill/shape mutations
        val test = ref.mapIndexed { idx, cell ->
            if (idx !in diffs) cell
            else when (if (skill >= 6.0f && Random.nextFloat() < 0.55f) 2 else Random.nextInt(3)) {
                0 -> cell.copy(shape = (cell.shape + 1) % 3)
                1 -> cell.copy(colorIdx = (cell.colorIdx + 1) % 3)
                else -> cell.copy(hollow = !cell.hollow)
            }
        }
        boardMistakes = 0
        startMs = System.currentTimeMillis()
        uiState.value = SpotDiffUiState(reference = ref, test = test, diffIndices = diffs)
        updateHud("Find all $diffCount differences on the bottom blueprint")
    }

    fun tapTestCell(index: Int) {
        val state = uiState.value
        if (index in state.foundIndices) return
        val rt = sensory.calibrator.normalizeReactionTime(System.currentTimeMillis() - startMs, baselineLatencyMs)

        if (index in state.diffIndices) {
            sensory.onHit()
            trials.add(TrialEvent(isCorrect = true, reactionTimeMs = rt, difficultyTier = staircase.currentTier))
            val nextFound = state.foundIndices + index
            uiState.value = state.copy(foundIndices = nextFound, wrongIndex = null)
            updateHud("Found ${nextFound.size} / ${state.diffIndices.size}")
            if (nextFound.size == state.diffIndices.size) {
                val targetBoardRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 11000L, floorMs = 3800L, halfLifeLevels = 5.5f)
                staircase.recordTrial(
                    isCorrect = boardMistakes == 0,
                    reactionTimeMs = rt,
                    targetRtMs = targetBoardRt,
                    weight = 1.4f,
                )
                scope.launch {
                    delay(650L)
                    nextBoard()
                }
            }
        } else {
            mistakes++
            boardMistakes++
            sensory.onError()
            trials.add(TrialEvent(isCorrect = false, reactionTimeMs = rt, difficultyTier = staircase.currentTier))
            uiState.value = state.copy(wrongIndex = index)
        }
    }

    private fun updateHud(hint: String) {
        val accPct = if (trials.isEmpty()) 100 else ((trials.count { it.isCorrect }.toFloat() / trials.size) * 100f).roundToInt()
        _hudState.value = GameHudState(
            progressLabel = "Blueprint $currentBoard / $totalBoards",
            progressFraction = (currentBoard - 1).coerceAtLeast(0).toFloat() / totalBoards.toFloat(),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = accPct,
            statusHint = hint,
        )
    }

    private fun finishSession() {
        val acc = if (trials.isEmpty()) 0f else trials.count { it.isCorrect }.toFloat() / trials.size.toFloat()
        _summary.value = GameSummary(
            gameId = GameId.SPOT_THE_DIFFERENCE,
            modeLabel = "Procedural Blueprints",
            accuracy = acc,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            trials = trials.toList(),
            customMetricLabel = "False Taps",
            customMetricValue = "$mistakes",
        )
    }
}

class SpotTheDifferencePlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.SPOT_THE_DIFFERENCE
    override val title = "Spot the Difference"
    override val category = CognitiveCategory.FOCUS
    override val accentColor = MindyColors.FocusViolet
    override val instructionSummary =
        "Compare the top Reference Blueprint against the bottom Test Blueprint and tap every differing node (shape, color, or fill)."
    override val modes = listOf(
        GameModeOption("blueprint", "Vector Blueprints", "Infinitely generated procedural change-detection boards."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val diffs = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(2.5f, 5.2f, 8.2f), intArrayOf(2, 3, 4, 5))
        val paceSec = DifficultyCurves.asymptoticDecayMs(skillLevel, 11000L, 3800L, 5.5f) / 1000f
        return listOf(
            ParameterStat("Differences", "$diffs"),
            ParameterStat("Target pace", "${"%.1f".format(paceSec)}s"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            drawCircle(MindyColors.FocusViolet, 6.dp.toPx(), Offset(size.width * 0.28f, size.height * 0.5f))
            drawCircle(MindyColors.SignalCoral, 6.dp.toPx(), Offset(size.width * 0.72f, size.height * 0.5f), style = Stroke(2.dp.toPx()))
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = SpotTheDifferenceController(staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as SpotTheDifferenceController
        val state by ctrl.uiState.collectAsState()

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("REFERENCE", style = MaterialTheme.typography.labelSmall, color = MindyColors.TextMuted)
            ObsidianCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
            ) {
                BlueprintGrid(state.reference, emptySet(), null, interactive = false, onTap = {})
            }
            Spacer(Modifier.height(4.dp))
            Text("TAP DIFFERENCES BELOW", style = MaterialTheme.typography.labelSmall, color = MindyColors.FocusViolet)
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ObsidianCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 22.dp,
                ) {
                    BlueprintGrid(state.test, state.foundIndices, state.wrongIndex, interactive = true, onTap = { ctrl.tapTestCell(it) })
                }
                Spacer(Modifier.height(8.dp))
                EllipticalContactShadow(width = 200.dp, height = 18.dp)
            }
        }
    }
}

@Composable
private fun BlueprintGrid(
    cells: List<BlueprintCell>,
    found: Set<Int>,
    wrongIdx: Int?,
    interactive: Boolean,
    onTap: (Int) -> Unit,
) {
    val palette = listOf(MindyColors.FocusViolet, MindyColors.SpeedCyan, MindyColors.MemoryAmber)
    Column(
        modifier = Modifier.padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (r in 0..2) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (c in 0..3) {
                    val idx = r * 4 + c
                    val cell = cells.getOrNull(idx) ?: continue
                    val isFound = idx in found
                    val isWrong = wrongIdx == idx
                    val glyph: @Composable () -> Unit = {
                        Canvas(modifier = Modifier.fillMaxSize().padding(12.dp)) {
                            val col = palette[cell.colorIdx]
                            val w = size.width; val h = size.height
                            val style = if (cell.hollow) Stroke(2.5.dp.toPx()) else androidx.compose.ui.graphics.drawscope.Fill
                            when (cell.shape) {
                                0 -> drawCircle(col, size.minDimension * 0.4f, style = style)
                                1 -> {
                                    val p = Path().apply {
                                        moveTo(w / 2f, h * 0.08f); lineTo(w * 0.92f, h * 0.9f); lineTo(w * 0.08f, h * 0.9f); close()
                                    }
                                    drawPath(p, col, style = style)
                                }
                                else -> {
                                    val p = Path().apply {
                                        moveTo(w / 2f, h * 0.08f); lineTo(w * 0.92f, h / 2f); lineTo(w / 2f, h * 0.92f); lineTo(w * 0.08f, h / 2f); close()
                                    }
                                    drawPath(p, col, style = style)
                                }
                            }
                        }
                    }
                    if (interactive) {
                        val cellAccent = when {
                            isFound -> MindyColors.LogicEmerald
                            isWrong -> MindyColors.SignalCoral
                            else -> MindyColors.MetallicSilver.copy(alpha = 0.45f)
                        }
                        MachinedTouchPad(
                            accentColor = cellAccent,
                            onClick = { onTap(idx) },
                            modifier = Modifier.weight(1f),
                            height = 64.dp,
                            active = isFound || isWrong,
                            cornerRadius = 16.dp,
                        ) {
                            glyph()
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1.15f)
                                .background(MindyColors.SurfaceElevated.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                                .border(1.dp, MindyColors.Hairline, RoundedCornerShape(12.dp)),
                        ) {
                            glyph()
                        }
                    }
                }
            }
        }
    }
}
