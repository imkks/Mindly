package com.evertrail.mindy.games.logic

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.evertrail.mindy.core.designsystem.EllipticalContactShadow
import com.evertrail.mindy.core.designsystem.MachinedTouchPad
import com.evertrail.mindy.core.designsystem.MindyColors
import com.evertrail.mindy.core.designsystem.MindyGlassButton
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
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt

private data class PackPiece(
    val id: Int,
    val color: Color,
    val baseCells: List<Pair<Int, Int>>, // relative (col, row)
    val rotationSteps: Int = 0,
    val placedAt: Pair<Int, Int>? = null,
) {
    fun currentCells(): List<Pair<Int, Int>> {
        var pts = baseCells
        repeat(rotationSteps % 4) {
            pts = pts.map { (c, r) -> -r to c }
        }
        val minC = pts.minOf { it.first }
        val minR = pts.minOf { it.second }
        return pts.map { (c, r) -> (c - minC) to (r - minR) }
    }
}

private data class PackUiState(
    val pieces: List<PackPiece> = emptyList(),
    val selectedPieceId: Int = 0,
    val board: List<Int> = List(16) { -1 }, // -1 empty, else pieceId
    val note: String = "",
)

private class PackIt3DController(
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val palette = listOf(MindyColors.LogicEmerald, MindyColors.SpeedCyan, MindyColors.MemoryAmber, MindyColors.FlexMagenta)
    // Mathematically guaranteed exact 4x4 partitions into 4 connected 4-cell blocks!
    private val guaranteedPartitions = listOf(
        // Exact 4x4 connected tetromino tilings
        listOf(
            listOf(0 to 0, 1 to 0, 2 to 0, 3 to 0), // Row 0
            listOf(0 to 1, 0 to 2, 1 to 1, 1 to 2), // O left
            listOf(2 to 1, 3 to 1, 2 to 2, 3 to 2), // O right
            listOf(0 to 3, 1 to 3, 2 to 3, 3 to 3), // Row 3
        ),
        listOf(
            listOf(0 to 0, 1 to 0, 2 to 0, 0 to 1), // L
            listOf(3 to 0, 3 to 1, 3 to 2, 2 to 1), // T
            listOf(1 to 1, 1 to 2, 0 to 2, 0 to 3), // S/Z
            listOf(2 to 2, 1 to 3, 2 to 3, 3 to 3), // T bottom
        ),
    )
    private val cleanPartitions = listOf(
        guaranteedPartitions[0],
        guaranteedPartitions[1],
        listOf(
            listOf(0 to 0, 0 to 1, 1 to 1, 1 to 2), // S-tetromino
            listOf(1 to 0, 2 to 0, 3 to 0, 3 to 1), // L-tetromino
            listOf(2 to 1, 2 to 2, 3 to 2, 3 to 3), // Z-tetromino
            listOf(0 to 2, 0 to 3, 1 to 3, 2 to 3), // L bottom
        ),
        listOf(
            listOf(0 to 0, 1 to 0, 1 to 1, 2 to 1), // Z top
            listOf(2 to 0, 3 to 0, 3 to 1, 3 to 2), // L right
            listOf(0 to 1, 0 to 2, 0 to 3, 1 to 2), // T left
            listOf(2 to 2, 1 to 3, 2 to 3, 3 to 3), // T bottom
        ),
        listOf(
            listOf(0 to 0, 0 to 1, 0 to 2, 1 to 0), // L left
            listOf(1 to 1, 2 to 0, 2 to 1, 3 to 0), // S top
            listOf(3 to 1, 3 to 2, 3 to 3, 2 to 2), // T right
            listOf(0 to 3, 1 to 2, 1 to 3, 2 to 3), // T bottom
        ),
        listOf(
            listOf(0 to 0, 1 to 0, 0 to 1, 1 to 1), // O top-left
            listOf(2 to 0, 3 to 0, 2 to 1, 2 to 2), // L top-right
            listOf(3 to 1, 3 to 2, 3 to 3, 2 to 3), // L bottom-right
            listOf(0 to 2, 1 to 2, 0 to 3, 1 to 3), // O bottom-left
        ),
        listOf(
            listOf(0 to 0, 0 to 1, 1 to 0, 2 to 0), // L top
            listOf(3 to 0, 3 to 1, 2 to 1, 1 to 1), // L upper-mid
            listOf(0 to 2, 1 to 2, 2 to 2, 0 to 3), // L lower-mid
            listOf(3 to 2, 1 to 3, 2 to 3, 3 to 3), // L bottom
        ),
        listOf(
            listOf(0 to 0, 1 to 0, 2 to 0, 2 to 1), // L top
            listOf(3 to 0, 3 to 1, 3 to 2, 3 to 3), // I right
            listOf(0 to 1, 0 to 2, 1 to 1, 1 to 2), // O mid-left
            listOf(0 to 3, 1 to 3, 2 to 3, 2 to 2), // L bottom
        ),
    )
    private var activePartitions: List<List<List<Pair<Int, Int>>>> = cleanPartitions
    private var boardErrors = 0
    private var idx = 0
    private var startMs = 0L
    private var locked = false
    private var paused = false
    private var finished = false
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(PackUiState())

    override fun start() {
        idx = 0
        locked = false
        paused = false
        finished = false
        trials.clear()
        val skill = staircase.skillLevel
        val easyPool = listOf(cleanPartitions[0], cleanPartitions[5], cleanPartitions[7], cleanPartitions[1], cleanPartitions[2])
        val hardPool = listOf(cleanPartitions[1], cleanPartitions[2], cleanPartitions[3], cleanPartitions[4], cleanPartitions[6])
        activePartitions = if (skill < 4.5f) {
            easyPool.shuffled()
        } else {
            hardPool.shuffled()
        }
        loadBoard()
    }

    override fun pause() { paused = true }
    override fun resume() {
        if (finished) return
        paused = false
        startMs = System.currentTimeMillis()
    }
    override fun stop() {
        finished = true
        scope.cancel()
    }

    private fun loadBoard() {
        if (idx >= activePartitions.size) {
            finishSession()
            return
        }
        val skill = staircase.effectiveSkillLevel
        val partition = activePartitions[idx]
        boardErrors = 0
        locked = false
        val pieces = partition.mapIndexed { id, cells ->
            val minC = cells.minOf { it.first }
            val minR = cells.minOf { it.second }
            val initRot = when {
                skill < 2.2f -> 0
                skill < 5.0f -> id % 2
                else -> (1..3).random()
            }
            PackPiece(
                id = id,
                color = palette[id % palette.size],
                baseCells = cells.map { (c, r) -> (c - minC) to (r - minR) },
                rotationSteps = initRot,
            )
        }
        startMs = System.currentTimeMillis()
        uiState.value = PackUiState(pieces = pieces, selectedPieceId = 0, board = List(16) { -1 })
        updateHud("Select a block, rotate if needed, and tap the 4×4 container")
    }

    fun selectPiece(id: Int) {
        if (paused || finished || locked) return
        sensory.haptics.rhythmPulse()
        uiState.value = uiState.value.copy(selectedPieceId = id)
    }

    fun rotateSelected() {
        if (paused || finished || locked) return
        val state = uiState.value
        sensory.haptics.hit()
        val updated = state.pieces.map { p ->
            if (p.id == state.selectedPieceId && p.placedAt == null) p.copy(rotationSteps = (p.rotationSteps + 1) % 4) else p
        }
        uiState.value = state.copy(pieces = updated)
    }

    fun tapBoard(col: Int, row: Int) {
        if (paused || finished || locked) return
        val state = uiState.value
        val existing = state.board[row * 4 + col]
        if (existing != -1) {
            // Pick piece back up!
            val clearedBoard = state.board.map { if (it == existing) -1 else it }
            val updatedPieces = state.pieces.map { if (it.id == existing) it.copy(placedAt = null) else it }
            sensory.haptics.rhythmPulse()
            uiState.value = state.copy(pieces = updatedPieces, board = clearedBoard, selectedPieceId = existing, note = "Piece lifted")
            return
        }

        val piece = state.pieces.firstOrNull { it.id == state.selectedPieceId } ?: return
        if (piece.placedAt != null) return
        val relCells = piece.currentCells()
        val maxC = relCells.maxOf { it.first }
        val maxR = relCells.maxOf { it.second }
        val anchorCol = col.coerceIn(0, (3 - maxC).coerceAtLeast(0))
        val anchorRow = row.coerceIn(0, (3 - maxR).coerceAtLeast(0))
        val targets = relCells.map { (dc, dr) -> (anchorCol + dc) to (anchorRow + dr) }
        val fits = targets.all { (tc, tr) -> tc in 0..3 && tr in 0..3 && state.board[tr * 4 + tc] == -1 }
        if (!fits) {
            boardErrors++
            sensory.onError()
            uiState.value = state.copy(note = "Doesn't fit there — try rotating!")
            return
        }

        sensory.onHit()
        val nextBoard = state.board.toMutableList()
        targets.forEach { (tc, tr) -> nextBoard[tr * 4 + tc] = piece.id }
        val updatedPieces = state.pieces.map { if (it.id == piece.id) it.copy(placedAt = anchorCol to anchorRow) else it }
        val nextUnplaced = updatedPieces.firstOrNull { it.placedAt == null }?.id ?: piece.id
        uiState.value = state.copy(pieces = updatedPieces, board = nextBoard, selectedPieceId = nextUnplaced, note = "Snapped!")

        if (nextBoard.none { it == -1 }) {
            locked = true
            val rt = sensory.calibrator.normalizeReactionTime(System.currentTimeMillis() - startMs, baselineLatencyMs)
            val tierBefore = staircase.currentTier
            val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 24000L, floorMs = 7500L, halfLifeLevels = 5.5f)
            val clean = boardErrors <= 2
            staircase.recordTrial(clean, reactionTimeMs = rt, targetRtMs = targetRt, weight = 1.6f)
            trials.add(TrialEvent(isCorrect = clean, reactionTimeMs = rt, difficultyTier = tierBefore))
            updateHud(if (clean) "Container packed cleanly!" else "Packed ($boardErrors slips)")
            scope.launch {
                delay(900L)
                if (finished) return@launch
                idx++
                loadBoard()
            }
        }
    }

    private fun updateHud(hint: String) {
        _hudState.value = GameHudState(
            progressLabel = "Crate ${(idx + 1).coerceAtMost(activePartitions.size)} / ${activePartitions.size}",
            progressFraction = idx.toFloat() / activePartitions.size.toFloat().coerceAtLeast(1f),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
            statusHint = hint,
        )
    }

    private fun finishSession() {
        finished = true
        _summary.value = GameSummary(
            gameId = GameId.PACK_IT_3D,
            modeLabel = "Guaranteed Tilings",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = trials.toList(),
            customMetricLabel = "Clean Crates",
            customMetricValue = "${trials.count { it.isCorrect }} / ${activePartitions.size}",
        )
    }
}

class PackIt3DPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.PACK_IT_3D
    override val title = "Pack It 3D"
    override val category = CognitiveCategory.LOGIC
    override val accentColor = MindyColors.LogicEmerald
    override val defaultWarmupTrials: Int = 0
    override val instructionSummary =
        "Select each polycube block below, tap ROTATE 90°, and snap it into the 4×4 container until every cell is filled cleanly. Tap any placed piece to lift it back up."
    override val modes = listOf(
        GameModeOption("pack", "Guaranteed Tilings", "Exact zero-waste spatial assembly puzzles."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val rotLabel = when {
            skillLevel < 2.2f -> "Pre-aligned"
            skillLevel < 5.0f -> "Partial spin"
            else -> "Full spin"
        }
        val paceSec = DifficultyCurves.asymptoticDecayMs(skillLevel, 24000L, 7500L, 5.5f) / 1000f
        return listOf(
            ParameterStat("Piece spin", rotLabel),
            ParameterStat("Target pace", String.format(Locale.US, "%.0fs", paceSec)),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val s = size.minDimension * 0.4f
            val g = size.minDimension * 0.08f
            drawRoundRect(MindyColors.LogicEmerald, Offset(0f, 0f), Size(s, s), CornerRadius(3.dp.toPx()))
            drawRoundRect(MindyColors.SpeedCyan, Offset(s + g, 0f), Size(s, s), CornerRadius(3.dp.toPx()))
            drawRoundRect(MindyColors.MemoryAmber, Offset(0f, s + g), Size(s * 2 + g, s), CornerRadius(3.dp.toPx()))
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = PackIt3DController(staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as PackIt3DController
        val state by ctrl.uiState.collectAsState()

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // 4x4 Container Grid inside silver-beveled stage plinth
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                ObsidianCard(
                    modifier = Modifier.fillMaxWidth(0.90f),
                    cornerRadius = 22.dp,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(1f)
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (r in 0..3) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                for (c in 0..3) {
                                    val owner = state.board[r * 4 + c]
                                    val col = if (owner >= 0) state.pieces.firstOrNull { it.id == owner }?.color ?: MindyColors.LogicEmerald else MindyColors.AbyssalDeep
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxSize()
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable { ctrl.tapBoard(c, r) },
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (owner >= 0) col.copy(alpha = 0.88f) else MindyColors.AbyssalDeep.copy(alpha = 0.88f),
                                        border = BorderStroke(
                                            width = if (owner >= 0) 1.5.dp else 1.dp,
                                            color = if (owner >= 0) MindyColors.TextPrimary.copy(alpha = 0.45f) else MindyColors.MetallicSilver.copy(alpha = 0.18f),
                                        ),
                                    ) {}
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                EllipticalContactShadow(width = 230.dp, height = 22.dp)
            }

            // Piece Tray + Rotate button
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (state.note.isNotBlank()) {
                    Text(
                        text = state.note,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (state.note.startsWith("Doesn't")) MindyColors.SignalCoral else MindyColors.TextSecondary,
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    state.pieces.forEach { piece ->
                        val isSel = piece.id == state.selectedPieceId
                        val placed = piece.placedAt != null
                        MachinedTouchPad(
                            accentColor = if (isSel) piece.color else MindyColors.MetallicSilver,
                            onClick = { ctrl.selectPiece(piece.id) },
                            modifier = Modifier.weight(1f),
                            height = 76.dp,
                            active = isSel && !placed,
                            enabled = !placed,
                            cornerRadius = 16.dp,
                        ) {
                            Canvas(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(12.dp),
                            ) {
                                val cells = piece.currentCells()
                                val cellSize = size.minDimension / 4f
                                cells.forEach { (cc, rr) ->
                                    drawRoundRect(
                                        color = if (placed) piece.color.copy(alpha = 0.25f) else piece.color,
                                        topLeft = Offset(cc * cellSize, rr * cellSize),
                                        size = Size(cellSize * 0.86f, cellSize * 0.86f),
                                        cornerRadius = CornerRadius(2.dp.toPx()),
                                    )
                                }
                            }
                        }
                    }
                }
                MindyGlassButton(
                    text = "ROTATE SELECTED 90°",
                    borderColor = MindyColors.HyperGold.copy(alpha = 0.48f),
                    textColor = MindyColors.HyperGold,
                    height = 50.dp,
                    onClick = { ctrl.rotateSelected() },
                )
            }
        }
    }
}
