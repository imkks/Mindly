package com.evertrail.mindy.games.memory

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
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject
import kotlin.math.roundToInt

private data class PairTile(val id: Int, val symbol: String, val isMatched: Boolean = false)

private data class FragmentUiState(
    val tiles: List<PairTile> = emptyList(),
    val flippedIndices: List<Int> = emptyList(),
    val pairsFound: Int = 0,
    val totalPairs: Int = 6,
    val moves: Int = 0,
    val swappedNote: String = "",
)

private class FragmentLinkController(
    private val modeId: String,
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val isInterference = modeId == "interference"
    private val symbols = listOf("◆", "▲", "●", "✦", "■", "⬡", "◈", "✚")
    private var didSwap = false
    private var locked = false
    private var startMs = 0L
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(FragmentUiState())

    override fun start() {
        didSwap = false
        locked = false
        trials.clear()
        val pairCount = 6 // 4x3 clean layout
        val deck = (symbols.take(pairCount) + symbols.take(pairCount))
            .shuffled()
            .mapIndexed { idx, sym -> PairTile(idx, sym) }
        startMs = System.currentTimeMillis()
        uiState.value = FragmentUiState(tiles = deck, totalPairs = pairCount)
        updateHud("Match all $pairCount symbol pairs!")
    }

    override fun pause() {}
    override fun resume() { startMs = System.currentTimeMillis() }
    override fun stop() { scope.cancel() }

    fun flipTile(index: Int) {
        val state = uiState.value
        if (locked || index in state.flippedIndices || state.tiles[index].isMatched) return
        sensory.haptics.rhythmPulse()
        val nextFlipped = state.flippedIndices + index
        uiState.value = state.copy(flippedIndices = nextFlipped)

        if (nextFlipped.size == 2) {
            locked = true
            val i1 = nextFlipped[0]
            val i2 = nextFlipped[1]
            val isMatch = state.tiles[i1].symbol == state.tiles[i2].symbol
            val rt = sensory.calibrator.normalizeReactionTime(System.currentTimeMillis() - startMs, baselineLatencyMs)
            startMs = System.currentTimeMillis()
            val moves = state.moves + 1

            staircase.recordTrial(isMatch)
            trials.add(TrialEvent(isCorrect = isMatch, reactionTimeMs = rt, difficultyTier = staircase.currentTier))

            scope.launch {
                if (isMatch) {
                    sensory.onHit()
                    val updated = state.tiles.mapIndexed { idx, tile ->
                        if (idx == i1 || idx == i2) tile.copy(isMatched = true) else tile
                    }.toMutableList()
                    val pairs = state.pairsFound + 1
                    var swapNote = ""
                    if (isInterference && !didSwap && pairs == 3) {
                        val unmatched = updated.indices.filter { !updated[it].isMatched }.shuffled()
                        if (unmatched.size >= 2) {
                            val a = unmatched[0]; val b = unmatched[1]
                            val tmp = updated[a]
                            updated[a] = updated[b]
                            updated[b] = tmp
                            didSwap = true
                            swapNote = "Interference pulse: 2 unmatched tiles swapped!"
                            sensory.onRuleShift()
                        }
                    }
                    uiState.value = state.copy(
                        tiles = updated,
                        flippedIndices = emptyList(),
                        pairsFound = pairs,
                        moves = moves,
                        swappedNote = swapNote,
                    )
                    locked = false
                    updateHud(swapNote.ifEmpty { "$pairs / ${state.totalPairs} pairs found" })
                    if (pairs >= state.totalPairs) finishSession(moves, state.totalPairs)
                } else {
                    sensory.onError()
                    delay(560L)
                    uiState.value = uiState.value.copy(flippedIndices = emptyList(), moves = moves)
                    locked = false
                    updateHud("Keep scanning — $moves moves")
                }
            }
        }
    }

    private fun updateHud(hint: String) {
        val state = uiState.value
        _hudState.value = GameHudState(
            progressLabel = "${state.pairsFound} / ${state.totalPairs} pairs",
            progressFraction = state.pairsFound.toFloat() / state.totalPairs.toFloat().coerceAtLeast(1f),
            currentTier = staircase.currentTier,
            accuracyPercent = (staircase.overallAccuracy * 100f).roundToInt(),
            statusHint = hint,
        )
    }

    private fun finishSession(moves: Int, pairs: Int) {
        val eff = ((pairs.toFloat() / moves.coerceAtLeast(pairs).toFloat()) * 100f).roundToInt().coerceIn(0, 100)
        _summary.value = GameSummary(
            gameId = GameId.FRAGMENT_LINK,
            modeLabel = if (isInterference) "Interference Pairs" else "Classic Pairs",
            accuracy = eff / 100f,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            trials = trials.toList(),
            customMetricLabel = "Scan Efficiency",
            customMetricValue = "$eff% ($moves moves)",
        )
    }
}

class FragmentLinkPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.FRAGMENT_LINK
    override val title = "Fragment Link"
    override val category = CognitiveCategory.MEMORY
    override val accentColor = MindyColors.MemoryAmber
    override val instructionSummary =
        "Flip dark-glass tiles to pair identical glowing symbols. Interference mode swaps two unmatched tiles halfway through to test active updating!"
    override val modes = listOf(
        GameModeOption("interference", "Interference Pairs", "Classic matching plus a mid-board location swap."),
        GameModeOption("classic", "Classic Concentration", "Standard object-location pair binding."),
    )

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            drawCircle(MindyColors.MemoryAmber, 6.dp.toPx(), Offset(size.width * 0.28f, size.height * 0.5f))
            drawCircle(MindyColors.MemoryAmber, 6.dp.toPx(), Offset(size.width * 0.72f, size.height * 0.5f), style = Stroke(2.dp.toPx()))
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = FragmentLinkController(modeId, staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as FragmentLinkController
        val state by ctrl.uiState.collectAsState()

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            ObsidianCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 22.dp,
                borderColor = MindyColors.MetallicSilver.copy(alpha = 0.35f),
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    for (r in 0..3) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            for (c in 0..2) {
                                val idx = r * 3 + c
                                val tile = state.tiles.getOrNull(idx) ?: continue
                                val revealed = tile.isMatched || idx in state.flippedIndices
                                val tileAccent = when {
                                    tile.isMatched -> MindyColors.LogicEmerald
                                    revealed -> MindyColors.HyperAmber
                                    else -> MindyColors.MetallicSilver.copy(alpha = 0.45f)
                                }
                                MachinedTouchPad(
                                    accentColor = tileAccent,
                                    onClick = { ctrl.flipTile(idx) },
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1.05f),
                                    height = 84.dp,
                                    active = revealed,
                                    cornerRadius = 16.dp,
                                ) {
                                    Text(
                                        text = if (revealed) tile.symbol else "·",
                                        fontSize = 30.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = when {
                                            tile.isMatched -> MindyColors.LogicEmerald
                                            revealed -> MindyColors.HyperGold
                                            else -> MindyColors.TextMuted
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            EllipticalContactShadow(width = 250.dp, height = 24.dp)
        }
    }
}
