package com.evertrail.mindy.games.focus

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

private data class FocusGridState(
    val gridDim: Int = 5,
    val numbers: List<Int> = emptyList(),
    val nextTarget: Int = 1,
    val totalTargets: Int = 25,
    val boardIndex: Int = 1,
    val totalBoards: Int = 2,
    val errorNumber: Int? = null,
    val elapsedMs: Long = 0L,
    val liveIivScore: Int? = null,
)

private class FocusGridController(
    private val modeId: String,
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val trials = mutableListOf<TrialEvent>()
    private var paused = false
    private var finished = false
    private var lastTapMs = 0L
    private var startMs = 0L
    private var boardStartMs = 0L
    private var boardErrors = 0
    private var timerJob: Job? = null

    private fun currentGridDim(): Int = DifficultyCurves.bandedInt(
        staircase.effectiveSkillLevel,
        floatArrayOf(2.5f, 5.5f, 9.0f),
        intArrayOf(3, 4, 5, 6),
    )

    private var gridDim: Int = currentGridDim()
    private val totalBoards: Int = if (gridDim >= 5) 1 else 2

    private val _state = MutableStateFlow(FocusGridState(gridDim = gridDim, totalTargets = gridDim * gridDim, totalBoards = totalBoards))
    val state: StateFlow<FocusGridState> = _state.asStateFlow()

    private val _hudState = MutableStateFlow(GameHudState(progressLabel = "0.0 s", currentTier = staircase.currentTier))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    override fun start() {
        paused = false
        finished = false
        startMs = System.currentTimeMillis()
        lastTapMs = startMs
        generateBoard(1)
        timerJob?.cancel()
        timerJob = scope.launch {
            while (!finished) {
                delay(100L)
                if (!paused) {
                    val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
                    _state.value = _state.value.copy(elapsedMs = elapsed)
                    val cur = _state.value
                    val doneCount = (cur.boardIndex - 1) * cur.totalTargets + (cur.nextTarget - 1)
                    val maxCount = totalBoards * cur.totalTargets
                    val acc = if (trials.isEmpty()) 100 else ((trials.count { it.isCorrect }.toFloat() / trials.size) * 100f).roundToInt()
                    _hudState.value = GameHudState(
                        progressLabel = "%.1f s".format(elapsed / 1000f),
                        progressFraction = (doneCount.toFloat() / maxCount).coerceIn(0f, 1f),
                        currentTier = staircase.currentTier,
                        currentSkillLevel = staircase.skillLevel,
                        accuracyPercent = acc,
                    )
                }
            }
        }
    }

    override fun pause() {
        paused = true
    }

    override fun resume() {
        if (finished) return
        paused = false
        lastTapMs = System.currentTimeMillis()
    }

    override fun stop() {
        finished = true
        timerJob?.cancel()
        scope.cancel()
    }

    private fun generateBoard(boardNum: Int) {
        gridDim = currentGridDim()
        boardErrors = 0
        boardStartMs = System.currentTimeMillis()
        val total = gridDim * gridDim
        val nums = (1..total).shuffled()
        _state.value = _state.value.copy(
            gridDim = gridDim,
            numbers = nums,
            nextTarget = 1,
            totalTargets = total,
            boardIndex = boardNum,
            errorNumber = null,
        )
    }

    fun onCellTap(num: Int) {
        if (paused || finished) return
        val cur = _state.value
        if (num < cur.nextTarget) return
        val now = System.currentTimeMillis()
        val rt = (now - lastTapMs - baselineLatencyMs).coerceAtLeast(90L)

        if (num == cur.nextTarget) {
            lastTapMs = now
            sensory.onHit()
            trials.add(
                TrialEvent(
                    isCorrect = true,
                    reactionTimeMs = rt,
                    difficultyTier = staircase.currentTier,
                    timestampMs = now,
                ),
            )
            val iiv = TelemetryCalculator.computeFocusStability(trials)
            if (num >= cur.totalTargets) {
                val avgCellRt = ((now - boardStartMs).coerceAtLeast(300L) / cur.totalTargets.coerceAtLeast(1))
                val targetCellRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 1350L, floorMs = 420L, halfLifeLevels = 5.5f)
                val cleanBoard = boardErrors <= 1
                // Score once per completed board (with appropriate weight) so a single board doesn't inflate tiers
                repeat(if (cleanBoard) 2 else 1) {
                    staircase.recordTrial(
                        isCorrect = cleanBoard,
                        reactionTimeMs = avgCellRt,
                        targetRtMs = targetCellRt,
                        weight = if (totalBoards == 1) 1.8f else 1.3f,
                    )
                }
                if (cur.boardIndex >= totalBoards) {
                    _state.value = cur.copy(nextTarget = num + 1, liveIivScore = iiv)
                    finishSession()
                } else {
                    _state.value = cur.copy(liveIivScore = iiv)
                    generateBoard(cur.boardIndex + 1)
                }
            } else {
                _state.value = cur.copy(nextTarget = num + 1, liveIivScore = iiv)
            }
        } else {
            boardErrors++
            sensory.onError()
            trials.add(
                TrialEvent(
                    isCorrect = false,
                    reactionTimeMs = rt,
                    isLureTrial = modeId == "distractor",
                    difficultyTier = staircase.currentTier,
                    timestampMs = now,
                ),
            )
            _state.value = cur.copy(errorNumber = num)
            scope.launch {
                delay(240L)
                if (_state.value.errorNumber == num) {
                    _state.value = _state.value.copy(errorNumber = null)
                }
            }
        }
    }

    private fun finishSession() {
        finished = true
        timerJob?.cancel()
        val elapsed = (System.currentTimeMillis() - startMs).coerceAtLeast(0L)
        val median = TelemetryCalculator.medianReactionTimeMs(trials)
        val acc = if (trials.isEmpty()) 0f else trials.count { it.isCorrect }.toFloat() / trials.size.toFloat()
        _hudState.value = GameHudState(
            progressLabel = "%.1f s".format(elapsed / 1000f),
            progressFraction = 1f,
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = (acc * 100f).roundToInt(),
            isFinished = true,
        )
        _summary.value = GameSummary(
            gameId = GameId.FOCUS_GRID,
            modeLabel = if (modeId == "distractor") "Contrast Filter" else "Schulte Scan",
            accuracy = acc,
            medianRtMs = median,
            endTier = staircase.currentTier,
            trials = trials.toList(),
            customMetricLabel = "TOTAL SCAN TIME",
            customMetricValue = "%.1f s".format(elapsed / 1000f),
        )
    }
}

class FocusGridPlugin @Inject constructor() : BrainGamePlugin {
    override val id: GameId = GameId.FOCUS_GRID
    override val title: String = "Focus Grid"
    override val category: CognitiveCategory = CognitiveCategory.FOCUS
    override val accentColor: Color = MindyColors.FocusSky
    override val instructionSummary: String =
        "Hold a soft gaze near the center fixation ring and tap the numbers strictly in ascending order (1 → 2 → 3 → …) using peripheral vision."
    override val modes: List<GameModeOption> = listOf(
        GameModeOption("standard", "Schulte Scan", "Clean ascending grid scaled from 3×3 to 6×6."),
        GameModeOption("distractor", "Parity Filter", "Subtle parity tinting challenges selective focus."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val dim = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(2.5f, 5.5f, 9.0f), intArrayOf(3, 4, 5, 6))
        val pace = DifficultyCurves.asymptoticDecayMs(skillLevel, 1350L, 420L, 5.5f)
        return listOf(
            ParameterStat("Grid", "${dim}×$dim"),
            ParameterStat("Target pace", "$pace ms/cell"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val r = size.minDimension * 0.34f
            drawCircle(color = accentColor, radius = r, center = c, style = Stroke(2.dp.toPx()))
            drawCircle(color = accentColor, radius = r * 0.3f, center = c)
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = FocusGridController(modeId, staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as FocusGridController
        val state by ctrl.state.collectAsState()
        val palette = LocalMindyPalette.current
        val centerIndex = (state.gridDim * state.gridDim) / 2

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Spacer(Modifier.height(6.dp))

            // Target Cue Pill
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = palette.surfaceCard,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "NEXT TARGET",
                        fontFamily = MindyBodyFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        letterSpacing = 0.8.sp,
                        color = palette.textSecondary,
                    )
                    Text(
                        text = state.nextTarget.coerceAtMost(state.totalTargets).toString(),
                        fontFamily = MindyDisplayFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = palette.focusSky,
                    )
                    Text(
                        text = "${(state.nextTarget - 1).coerceAtLeast(0)} / ${state.totalTargets}",
                        fontFamily = MindyBodyFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        color = palette.textMuted,
                    )
                }
            }

            // Schulte Grid
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (r in 0 until state.gridDim) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (c in 0 until state.gridDim) {
                            val idx = r * state.gridDim + c
                            val num = state.numbers.getOrNull(idx) ?: 0
                            val isCleared = num < state.nextTarget
                            val isError = state.errorNumber == num
                            val isCenter = idx == centerIndex && state.gridDim % 2 == 1

                            Surface(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                    ) { ctrl.onCellTap(num) },
                                shape = RoundedCornerShape(14.dp),
                                color = when {
                                    isError -> palette.signalCoral.copy(alpha = 0.16f)
                                    isCleared -> palette.canvasDeep
                                    else -> palette.surfaceCard
                                },
                                border = BorderStroke(
                                    width = if (isError) 1.5.dp else 1.dp,
                                    color = if (isError) palette.signalCoral else palette.hairline,
                                ),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (isCenter && !isCleared) {
                                        Canvas(modifier = Modifier.size(28.dp)) {
                                            drawCircle(
                                                color = palette.focusSky.copy(alpha = 0.30f),
                                                style = Stroke(width = 1.5.dp.toPx()),
                                            )
                                        }
                                    }
                                    Text(
                                        text = if (num > 0) num.toString() else "",
                                        fontFamily = MindyDisplayFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = if (state.gridDim == 5) 18.sp else 22.sp,
                                        color = when {
                                            isError -> palette.signalCoral
                                            isCleared -> palette.textMuted.copy(alpha = 0.38f)
                                            else -> palette.textPrimary
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Bottom Minimal Footer
            val iivLabel = state.liveIivScore?.let { "$it/100" } ?: "—"
            Text(
                text = "Fixate near center · Scan peripherally · IIV $iivLabel",
                fontFamily = MindyDisplayFont,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                color = palette.textMuted,
                modifier = Modifier.padding(bottom = 8.dp),
            )
        }
    }
}
