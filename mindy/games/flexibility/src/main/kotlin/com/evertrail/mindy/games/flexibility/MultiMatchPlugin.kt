package com.evertrail.mindy.games.flexibility

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import kotlinx.coroutines.Job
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
import kotlin.random.Random

private data class SetCard(val shape: Int, val color: Int, val count: Int) // each 0..2

private data class MultiMatchUiState(
    val cards: List<SetCard> = emptyList(),
    val selected: Set<Int> = emptySet(),
    val lastValid: Boolean? = null,
    val locked: Boolean = false,
)

private class MultiMatchController(
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val totalBoards = 6
    private var currentBoard = 0
    private var boardStartMs = 0L
    private var pauseStartMs = 0L
    private var pausedAccumMs = 0L
    private var isPaused = false
    private var finished = false
    private var job: Job? = null
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(MultiMatchUiState())

    override fun start() {
        currentBoard = 0
        isPaused = false
        finished = false
        pauseStartMs = 0L
        pausedAccumMs = 0L
        trials.clear()
        nextBoard()
    }

    override fun pause() {
        if (isPaused || finished) return
        isPaused = true
        pauseStartMs = System.currentTimeMillis()
        job?.cancel()
    }

    override fun resume() {
        if (!isPaused || finished) return
        isPaused = false
        val delta = if (pauseStartMs > 0L) (System.currentTimeMillis() - pauseStartMs).coerceAtLeast(0L) else 0L
        pauseStartMs = 0L
        when {
            uiState.value.lastValid == true -> nextBoard()
            uiState.value.lastValid == false -> {
                uiState.value = uiState.value.copy(selected = emptySet(), lastValid = null, locked = false)
                boardStartMs = System.currentTimeMillis()
                pausedAccumMs = 0L
            }
            else -> pausedAccumMs += delta
        }
    }

    override fun stop() {
        finished = true
        job?.cancel()
        scope.cancel()
    }

    private fun isValidAttribute(a: Int, b: Int, c: Int): Boolean =
        (a == b && b == c) || (a != b && b != c && a != c)

    private fun isValidSet(c1: SetCard, c2: SetCard, c3: SetCard): Boolean =
        isValidAttribute(c1.shape, c2.shape, c3.shape) &&
            isValidAttribute(c1.color, c2.color, c3.color) &&
            isValidAttribute(c1.count, c2.count, c3.count)

    private fun thirdFor(a: Int, b: Int): Int = if (a == b) a else 3 - a - b

    private fun generateBoard(): List<SetCard> {
        val skill = staircase.effectiveSkillLevel
        val cardCount = DifficultyCurves.bandedInt(skill, floatArrayOf(2.8f, 7.2f), intArrayOf(6, 9, 12))
        val twoAttrOnly = skill < 2.2f
        val deck = mutableSetOf<SetCard>()
        fun randomCard(): SetCard = SetCard(
            shape = Random.nextInt(3),
            color = Random.nextInt(3),
            count = if (twoAttrOnly) 0 else Random.nextInt(3),
        )
        // Deterministically plant at least 1 guaranteed valid triad!
        // At skill >= 5.0, prefer harder triads where 2 or 3 traits vary simultaneously.
        val c1 = randomCard()
        var c2 = randomCard()
        var pickTries = 0
        while (c2 == c1 || (!twoAttrOnly && skill >= 5.0f && pickTries < 20 &&
                ((if (c1.shape != c2.shape) 1 else 0) + (if (c1.color != c2.color) 1 else 0) + (if (c1.count != c2.count) 1 else 0)) < 2)
        ) {
            c2 = randomCard()
            pickTries++
        }
        val c3 = SetCard(
            shape = thirdFor(c1.shape, c2.shape),
            color = thirdFor(c1.color, c2.color),
            count = thirdFor(c1.count, c2.count),
        )
        deck.add(c1); deck.add(c2); deck.add(c3)
        var guard = 0
        while (deck.size < cardCount && guard < 120) {
            guard++
            deck.add(randomCard())
        }
        return deck.shuffled()
    }

    private fun nextBoard() {
        if (isPaused || finished) return
        if (currentBoard >= totalBoards) {
            finishSession()
            return
        }
        currentBoard++
        pausedAccumMs = 0L
        boardStartMs = System.currentTimeMillis()
        uiState.value = MultiMatchUiState(cards = generateBoard())
        updateHud("Pick 3 cards: each trait ALL SAME or ALL DIFFERENT")
    }

    fun toggleCard(index: Int) {
        val state = uiState.value
        if (state.locked || isPaused || finished) return
        val nextSel = if (index in state.selected) state.selected - index else state.selected + index
        uiState.value = state.copy(selected = nextSel)

        if (nextSel.size == 3) {
            val picked = nextSel.map { state.cards[it] }
            val valid = isValidSet(picked[0], picked[1], picked[2])
            val rawRt = (System.currentTimeMillis() - boardStartMs - pausedAccumMs).coerceAtLeast(150L)
            val rt = sensory.calibrator.normalizeReactionTime(rawRt, baselineLatencyMs)
            if (valid) sensory.onHit() else sensory.onError()
            val preTier = staircase.currentTier
            val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 11000L, floorMs = 3400L, halfLifeLevels = 5.5f)
            staircase.recordTrial(valid, reactionTimeMs = rt, targetRtMs = targetRt, weight = 1.8f)
            trials.add(TrialEvent(isCorrect = valid, reactionTimeMs = rt, difficultyTier = preTier))
            uiState.value = state.copy(selected = nextSel, lastValid = valid, locked = true)
            job?.cancel()
            if (valid) {
                updateHud("Valid triad found!")
                job = scope.launch {
                    delay(750L)
                    if (isPaused || finished) return@launch
                    nextBoard()
                }
            } else {
                updateHud("Not a valid triad — check shape, color & count")
                job = scope.launch {
                    delay(480L)
                    if (isPaused || finished) return@launch
                    boardStartMs = System.currentTimeMillis()
                    pausedAccumMs = 0L
                    uiState.value = uiState.value.copy(selected = emptySet(), lastValid = null, locked = false)
                }
            }
        } else {
            sensory.haptics.rhythmPulse()
        }
    }

    private fun updateHud(hint: String) {
        _hudState.value = GameHudState(
            progressLabel = "Board $currentBoard / $totalBoards",
            progressFraction = (currentBoard - 1).coerceAtLeast(0).toFloat() / totalBoards.toFloat(),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
            statusHint = hint,
        )
    }

    private fun finishSession() {
        finished = true
        _summary.value = GameSummary(
            gameId = GameId.MULTI_MATCH,
            modeLabel = "Multi-Attribute Triads",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = trials.toList(),
            customMetricLabel = "Triads Discovered",
            customMetricValue = "$totalBoards boards",
        )
    }
}

class MultiMatchPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.MULTI_MATCH
    override val title = "Multi Match"
    override val category = CognitiveCategory.FLEXIBILITY
    override val accentColor = MindyColors.FlexMagenta
    override val instructionSummary =
        "Select 3 cards forming a valid Triad: for SHAPE, COLOR, and COUNT independently, all 3 cards must be either IDENTICAL or ALL DIFFERENT."
    override val modes = listOf(
        GameModeOption("triad", "Multi-Attribute Triads", "Guaranteed solvable 6→12-card relational boards."),
    )

    override val defaultWarmupTrials: Int get() = 1

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val cards = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(2.8f, 7.2f), intArrayOf(6, 9, 12))
        val traits = if (skillLevel < 2.2f) "2 traits" else "3 traits"
        val paceSec = DifficultyCurves.asymptoticDecayMs(skillLevel, 11000L, 3400L, 5.5f) / 1000f
        return listOf(
            ParameterStat("Board", "$cards cards"),
            ParameterStat("Complexity", traits),
            ParameterStat("Target pace", "${String.format(Locale.US, "%.1f", paceSec)}s"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            drawCircle(MindyColors.SpeedCyan, 5.dp.toPx(), Offset(size.width * 0.22f, size.height * 0.5f))
            drawCircle(MindyColors.FlexMagenta, 5.dp.toPx(), Offset(size.width * 0.5f, size.height * 0.5f))
            drawCircle(MindyColors.MemoryAmber, 5.dp.toPx(), Offset(size.width * 0.78f, size.height * 0.5f))
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = MultiMatchController(staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as MultiMatchController
        val state by ctrl.uiState.collectAsState()
        val colors = listOf(MindyColors.SpeedCyan, MindyColors.FlexMagenta, MindyColors.MemoryAmber)

        Box(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 18.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ObsidianCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.92f),
                    cornerRadius = 22.dp,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val rows = ((state.cards.size + 2) / 3).coerceAtLeast(2)
                        for (r in 0 until rows) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                for (c in 0..2) {
                                    val idx = r * 3 + c
                                    val card = state.cards.getOrNull(idx) ?: continue
                                    val isSel = idx in state.selected
                                    val padAccent = when {
                                        isSel && state.lastValid == true -> MindyColors.LogicEmerald
                                        isSel && state.lastValid == false -> MindyColors.SignalCoral
                                        isSel -> MindyColors.FlexMagenta
                                        else -> MindyColors.MetallicSilver.copy(alpha = 0.45f)
                                    }
                                    MachinedTouchPad(
                                        accentColor = padAccent,
                                        onClick = { ctrl.toggleCard(idx) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxSize(),
                                        active = isSel,
                                        cornerRadius = 16.dp,
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxSize(),
                                            horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            val col = colors[card.color]
                                            repeat(card.count + 1) {
                                                Canvas(modifier = Modifier.size(20.dp)) {
                                                    val w = size.width
                                                    val h = size.height
                                                    when (card.shape) {
                                                        0 -> drawCircle(col, size.minDimension * 0.42f, style = Stroke(2.5.dp.toPx()))
                                                        1 -> {
                                                            val p = Path().apply {
                                                                moveTo(w / 2f, h * 0.08f)
                                                                lineTo(w * 0.92f, h * 0.88f)
                                                                lineTo(w * 0.08f, h * 0.88f)
                                                                close()
                                                            }
                                                            drawPath(p, col, style = Stroke(2.5.dp.toPx()))
                                                        }
                                                        else -> {
                                                            val p = Path().apply {
                                                                moveTo(w / 2f, h * 0.08f)
                                                                lineTo(w * 0.92f, h / 2f)
                                                                lineTo(w / 2f, h * 0.92f)
                                                                lineTo(w * 0.08f, h / 2f)
                                                                close()
                                                            }
                                                            drawPath(p, col, style = Stroke(2.5.dp.toPx()))
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                EllipticalContactShadow(width = 220.dp, height = 22.dp)
            }
        }
    }
}
