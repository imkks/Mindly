package com.evertrail.mindy.games.speed

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private enum class SweepGlyph { CHEVRON_UP, CHEVRON_DOWN, CHEVRON_LEFT, CHEVRON_RIGHT, TRIANGLE_UP, TRIANGLE_DOWN, RING }

private data class SweepTile(
    val id: Int,
    val glyph: SweepGlyph,
    val isCyan: Boolean,
    val isTarget: Boolean,
    val isSwept: Boolean = false,
    val isErrorFlash: Boolean = false,
)

private data class SignalSweepState(
    val tiles: List<SweepTile> = emptyList(),
    val targetGlyph: SweepGlyph = SweepGlyph.CHEVRON_UP,
    val targetTotal: Int = 3,
    val targetFound: Int = 0,
    val round: Int = 1,
    val totalRounds: Int = 8,
    val elapsedMs: Long = 0L,
    val medianRtMs: Long = 0L,
    val modeLabel: String = "Conjunction Sweep",
)

private class SignalSweepController(
    private val modeId: String,
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val gridSize = 20 // 4x5
    private val totalRounds = 8
    private val trials = mutableListOf<TrialEvent>()
    private var paused = false
    private var finished = false
    private var isTransitioning = false
    private var pauseStartMs = 0L
    private var roundPausedAccumMs = 0L
    private var sessionPausedAccumMs = 0L
    private var roundStartMs = 0L
    private var lastTapMs = 0L
    private var sessionStartMs = 0L
    private var roundErrors = 0
    private var timerJob: Job? = null

    private val _state = MutableStateFlow(
        SignalSweepState(
            totalRounds = totalRounds,
            modeLabel = if (modeId == "popout") "Feature Pop-Out" else "Conjunction Sweep",
        ),
    )
    val state: StateFlow<SignalSweepState> = _state.asStateFlow()

    private val _hudState = MutableStateFlow(GameHudState(progressLabel = "Round 1/$totalRounds", currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    override fun start() {
        paused = false
        finished = false
        isTransitioning = false
        pauseStartMs = 0L
        roundPausedAccumMs = 0L
        sessionPausedAccumMs = 0L
        trials.clear()
        sessionStartMs = System.currentTimeMillis()
        generateRound(1)
        startTimer()
    }

    override fun pause() {
        if (paused || finished) return
        paused = true
        pauseStartMs = System.currentTimeMillis()
    }

    override fun resume() {
        if (!paused || finished) return
        paused = false
        val delta = if (pauseStartMs > 0L) (System.currentTimeMillis() - pauseStartMs).coerceAtLeast(0L) else 0L
        pauseStartMs = 0L
        roundPausedAccumMs += delta
        sessionPausedAccumMs += delta
        lastTapMs = System.currentTimeMillis()
    }

    override fun stop() {
        finished = true
        timerJob?.cancel()
        scope.cancel()
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerJob = scope.launch {
            while (!finished) {
                delay(200L)
                if (!paused) {
                    val elapsed = (System.currentTimeMillis() - sessionStartMs - sessionPausedAccumMs).coerceAtLeast(0L)
                    _state.value = _state.value.copy(elapsedMs = elapsed)
                }
            }
        }
    }

    private fun generateRound(roundNum: Int) {
        val skill = staircase.effectiveSkillLevel
        val targetCount = DifficultyCurves.bandedInt(
            skill,
            floatArrayOf(2.5f, 5.0f, 7.5f, 10.0f),
            intArrayOf(2, 3, 4, 5, 6),
        )
        val sameColorProb = if (modeId == "popout") {
            if (skill < 3.5f) 0f
            else DifficultyCurves.asymptoticApproach(skill - 2.5f, start = 0.15f, ceiling = 0.55f, halfLifeLevels = 5.0f)
        } else {
            DifficultyCurves.asymptoticApproach(skill, start = 0.25f, ceiling = 0.88f, halfLifeLevels = 5.5f)
        }
        val conjunction = sameColorProb > 0f
        val targetGlyph = SweepGlyph.CHEVRON_UP
        val targetIndices = (0 until gridSize).shuffled().take(targetCount).toSet()
        val distractorGlyphs = SweepGlyph.entries.filter { it != targetGlyph }

        val tiles = (0 until gridSize).map { idx ->
            if (idx in targetIndices) {
                SweepTile(
                    id = idx,
                    glyph = targetGlyph,
                    isCyan = true,
                    isTarget = true,
                )
            } else {
                val glyph = distractorGlyphs.random()
                val sameColorDistractor = conjunction && Random.nextFloat() < sameColorProb
                SweepTile(
                    id = idx,
                    glyph = glyph,
                    isCyan = sameColorDistractor,
                    isTarget = false,
                )
            }
        }

        roundErrors = 0
        isTransitioning = false
        roundPausedAccumMs = 0L
        roundStartMs = System.currentTimeMillis()
        lastTapMs = roundStartMs
        _state.value = _state.value.copy(
            tiles = tiles,
            targetGlyph = targetGlyph,
            targetTotal = targetCount,
            targetFound = 0,
            round = roundNum,
        )
        pushHud(roundNum)
    }

    fun onTileTap(tileId: Int) {
        if (paused || finished || isTransitioning) return
        val cur = _state.value
        val tile = cur.tiles.getOrNull(tileId) ?: return
        if (tile.isSwept) return

        val now = System.currentTimeMillis()
        val rt = sensory.calibrator.normalizeReactionTime((now - lastTapMs).coerceAtLeast(80L), baselineLatencyMs)
        lastTapMs = now
        val preTier = staircase.currentTier

        if (tile.isTarget) {
            sensory.onHit()
            trials.add(
                TrialEvent(
                    isCorrect = true,
                    reactionTimeMs = rt,
                    difficultyTier = preTier,
                    timestampMs = now,
                ),
            )
            val updated = cur.tiles.map { if (it.id == tileId) it.copy(isSwept = true) else it }
            val newFound = cur.targetFound + 1
            val median = TelemetryCalculator.medianReactionTimeMs(trials)
            _state.value = cur.copy(tiles = updated, targetFound = newFound, medianRtMs = median)

            if (newFound >= cur.targetTotal) {
                isTransitioning = true
                val roundElapsed = (now - roundStartMs - roundPausedAccumMs).coerceAtLeast(150L)
                val avgRtPerTarget = sensory.calibrator.normalizeReactionTime(
                    roundElapsed / cur.targetTotal.coerceAtLeast(1),
                    0L,
                )
                val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 1200L, floorMs = 360L, halfLifeLevels = 5.5f)
                val roundSuccess = if (cur.targetTotal >= 5) roundErrors <= 1 else roundErrors == 0
                staircase.recordTrial(
                    isCorrect = roundSuccess,
                    reactionTimeMs = avgRtPerTarget,
                    targetRtMs = targetRt,
                    weight = 1.25f,
                )
                pushHud(cur.round)
                scope.launch {
                    delay(260L)
                    if (finished) return@launch
                    while (paused && !finished) delay(100L)
                    if (finished) return@launch
                    if (cur.round >= totalRounds) {
                        finishSession()
                    } else {
                        generateRound(cur.round + 1)
                    }
                }
            } else {
                pushHud(cur.round)
            }
        } else {
            roundErrors++
            sensory.onError()
            trials.add(
                TrialEvent(
                    isCorrect = false,
                    reactionTimeMs = rt,
                    isLureTrial = tile.isCyan,
                    difficultyTier = preTier,
                    timestampMs = now,
                ),
            )
            val flashed = cur.tiles.map { if (it.id == tileId) it.copy(isErrorFlash = true) else it }
            _state.value = cur.copy(tiles = flashed)
            pushHud(cur.round)
            scope.launch {
                delay(240L)
                if (finished) return@launch
                _state.value = _state.value.copy(
                    tiles = _state.value.tiles.map { if (it.id == tileId) it.copy(isErrorFlash = false) else it },
                )
            }
        }
    }

    private fun pushHud(roundNum: Int) {
        val acc = if (trials.isEmpty()) 100 else ((trials.count { it.isCorrect }.toFloat() / trials.size) * 100f).roundToInt()
        _hudState.value = GameHudState(
            progressLabel = "Round $roundNum / $totalRounds",
            progressFraction = ((roundNum - 1).toFloat() / totalRounds).coerceIn(0f, 1f),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = acc,
        )
    }

    private fun finishSession() {
        finished = true
        timerJob?.cancel()
        val median = TelemetryCalculator.medianReactionTimeMs(trials)
        val acc = if (trials.isEmpty()) 0f else trials.count { it.isCorrect }.toFloat() / trials.size.toFloat()
        _hudState.value = GameHudState(
            progressLabel = "Complete",
            progressFraction = 1f,
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = (acc * 100f).roundToInt(),
            isFinished = true,
        )
        _summary.value = GameSummary(
            gameId = GameId.SIGNAL_SWEEP,
            modeLabel = if (modeId == "popout") "Feature Pop-Out" else "Conjunction Sweep",
            accuracy = acc,
            medianRtMs = median,
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = trials.toList(),
            customMetricLabel = "MEDIAN SWEEP RT",
            customMetricValue = "${median} ms",
        )
    }
}

class SignalSweepPlugin @Inject constructor() : BrainGamePlugin {
    override val id: GameId = GameId.SIGNAL_SWEEP
    override val title: String = "Signal Sweep"
    override val category: CognitiveCategory = CognitiveCategory.SPEED
    override val accentColor: Color = MindyColors.SpeedCyan
    override val instructionSummary: String =
        "Scan the 4×5 grid and tap every cyan upward chevron-ring target as rapidly as possible while ignoring rotated and color-matched distractors."
    override val modes: List<GameModeOption> = listOf(
        GameModeOption("standard", "Conjunction Sweep", "Color + orientation distractors scale adaptively."),
        GameModeOption("popout", "Feature Pop-Out", "High-contrast speed warmup before conjunction rounds."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val targets = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(2.5f, 5.0f, 7.5f, 10.0f), intArrayOf(2, 3, 4, 5, 6))
        val lurePct = if (modeId == "popout") {
            if (skillLevel < 3.5f) 0
            else (DifficultyCurves.asymptoticApproach(skillLevel - 2.5f, 0.15f, 0.55f, 5.0f) * 100f).roundToInt()
        } else {
            (DifficultyCurves.asymptoticApproach(skillLevel, 0.25f, 0.88f, 5.5f) * 100f).roundToInt()
        }
        val paceMs = DifficultyCurves.asymptoticDecayMs(skillLevel, 1200L, 360L, 5.5f)
        return listOf(
            ParameterStat("Targets", "$targets"),
            ParameterStat("Color lures", if (lurePct == 0) "Off" else "$lurePct%"),
            ParameterStat("Target pace", "$paceMs ms"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val r = size.minDimension * 0.36f
            drawCircle(color = accentColor, radius = r, center = c, style = Stroke(width = 2.dp.toPx()))
            val path = Path().apply {
                moveTo(c.x - r * 0.42f, c.y + r * 0.14f)
                lineTo(c.x, c.y - r * 0.32f)
                lineTo(c.x + r * 0.42f, c.y + r * 0.14f)
            }
            drawPath(path, color = accentColor, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = SignalSweepController(modeId, staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as SignalSweepController
        val state by ctrl.state.collectAsState()
        val palette = LocalMindyPalette.current
        val remaining = (state.targetTotal - state.targetFound).coerceAtLeast(0)

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Spacer(Modifier.height(6.dp))

            // Target Reference Pill
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = palette.surfaceCard,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "FIND TARGET",
                        fontFamily = MindyBodyFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        letterSpacing = 0.8.sp,
                        color = palette.textSecondary,
                    )
                    SweepGlyphIcon(
                        glyph = state.targetGlyph,
                        color = palette.speedCyan,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = "$remaining / ${state.targetTotal} remaining",
                        fontFamily = MindyBodyFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        color = palette.textPrimary,
                    )
                }
            }

            // 4x5 Grid
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                for (row in 0 until 5) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        for (col in 0 until 4) {
                            val tile = state.tiles.getOrNull(row * 4 + col)
                            if (tile != null) {
                                val tileBg = when {
                                    tile.isSwept -> palette.speedCyan.copy(alpha = 0.14f)
                                    tile.isErrorFlash -> palette.signalCoral.copy(alpha = 0.18f)
                                    else -> palette.surfaceCard
                                }
                                val tileBorder = when {
                                    tile.isSwept -> palette.speedCyan.copy(alpha = 0.65f)
                                    tile.isErrorFlash -> palette.signalCoral
                                    else -> palette.hairline
                                }
                                val glyphColor = when {
                                    tile.isSwept -> palette.speedCyan.copy(alpha = 0.72f)
                                    tile.isCyan -> palette.speedCyan
                                    else -> palette.textMuted.copy(alpha = 0.82f)
                                }
                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                        ) { ctrl.onTileTap(tile.id) },
                                    shape = RoundedCornerShape(16.dp),
                                    color = tileBg,
                                    border = BorderStroke(if (tile.isSwept || tile.isErrorFlash) 1.5.dp else 1.dp, tileBorder),
                                ) {
                                    Box(modifier = Modifier.fillMaxSize()) {
                                        SweepGlyphIcon(
                                            glyph = tile.glyph,
                                            color = glyphColor,
                                            modifier = Modifier
                                                .size(28.dp)
                                                .align(Alignment.Center),
                                        )
                                        if (tile.isSwept) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.TopEnd)
                                                    .padding(6.dp)
                                                    .size(16.dp)
                                                    .clip(CircleShape)
                                                    .background(palette.speedCyan),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Check,
                                                    contentDescription = null,
                                                    tint = palette.canvas,
                                                    modifier = Modifier.size(11.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            } else {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            // Bottom Minimal Telemetry Footer
            val rtLabel = if (state.medianRtMs > 0L) "${state.medianRtMs} ms" else "—"
            Text(
                text = "Median RT · $rtLabel   ·   ${state.modeLabel}",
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
private fun SweepGlyphIcon(
    glyph: SweepGlyph,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension * 0.42f
        val stroke = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        when (glyph) {
            SweepGlyph.RING -> {
                drawCircle(color = color, radius = r, center = c, style = stroke)
            }
            SweepGlyph.TRIANGLE_UP -> {
                val p = Path().apply {
                    moveTo(c.x, c.y - r)
                    lineTo(c.x + r * 0.92f, c.y + r * 0.8f)
                    lineTo(c.x - r * 0.92f, c.y + r * 0.8f)
                    close()
                }
                drawPath(p, color = color, style = stroke)
            }
            SweepGlyph.TRIANGLE_DOWN -> {
                val p = Path().apply {
                    moveTo(c.x, c.y + r)
                    lineTo(c.x + r * 0.92f, c.y - r * 0.8f)
                    lineTo(c.x - r * 0.92f, c.y - r * 0.8f)
                    close()
                }
                drawPath(p, color = color, style = stroke)
            }
            SweepGlyph.CHEVRON_UP,
            SweepGlyph.CHEVRON_DOWN,
            SweepGlyph.CHEVRON_LEFT,
            SweepGlyph.CHEVRON_RIGHT,
            -> {
                drawCircle(color = color, radius = r, center = c, style = stroke)
                val angleDeg = when (glyph) {
                    SweepGlyph.CHEVRON_UP -> -90.0
                    SweepGlyph.CHEVRON_RIGHT -> 0.0
                    SweepGlyph.CHEVRON_DOWN -> 90.0
                    else -> 180.0
                }
                val rad = angleDeg * PI / 180.0
                val leftRad = (angleDeg + 135.0) * PI / 180.0
                val rightRad = (angleDeg - 135.0) * PI / 180.0
                val tip = Offset(c.x + (r * 0.44f * cos(rad)).toFloat(), c.y + (r * 0.44f * sin(rad)).toFloat())
                val arm1 = Offset(c.x + (r * 0.46f * cos(leftRad)).toFloat(), c.y + (r * 0.46f * sin(leftRad)).toFloat())
                val arm2 = Offset(c.x + (r * 0.46f * cos(rightRad)).toFloat(), c.y + (r * 0.46f * sin(rightRad)).toFloat())
                val p = Path().apply {
                    moveTo(arm1.x, arm1.y)
                    lineTo(tip.x, tip.y)
                    lineTo(arm2.x, arm2.y)
                }
                drawPath(p, color = color, style = stroke)
            }
        }
    }
}
