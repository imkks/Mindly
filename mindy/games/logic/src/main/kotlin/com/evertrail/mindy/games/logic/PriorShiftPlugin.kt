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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.evertrail.mindy.core.designsystem.BiomarkerSparkBar
import com.evertrail.mindy.core.designsystem.MachinedTouchPad
import com.evertrail.mindy.core.designsystem.MindyColors
import com.evertrail.mindy.core.designsystem.MindyPrimaryButton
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
import kotlin.random.Random

private data class ClueCard(val text: String, val likelihoods: List<Float>)

private data class PriorShiftUiState(
    val probabilities: List<Float> = listOf(0.25f, 0.25f, 0.25f, 0.25f),
    val revealedClues: List<String> = emptyList(),
    val cluesRemaining: Int = 4,
    val selectedNode: Int? = null,
    val revealedAnswer: Int? = null,
    val feedbackText: String = "",
)

private class PriorShiftController(
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val labels = listOf("ALPHA", "BETA", "GAMMA", "DELTA")
    private val totalCases = 6
    private var currentCase = 0
    private var trueNode = 0
    private var caseStartMs = 0L
    private var pendingClues = ArrayDeque<ClueCard>()
    private var probs = DoubleArray(4) { 0.25 }
    private val trials = mutableListOf<TrialEvent>()
    private var lockedOut = false

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(PriorShiftUiState())

    override fun start() {
        currentCase = 0
        trials.clear()
        nextCase()
    }

    override fun pause() {}
    override fun resume() { caseStartMs = System.currentTimeMillis() }
    override fun stop() { scope.cancel() }

    private fun nextCase() {
        if (currentCase >= totalCases) {
            finishSession()
            return
        }
        currentCase++
        lockedOut = false
        trueNode = Random.nextInt(4)
        probs = DoubleArray(4) { 0.25 }
        pendingClues.clear()

        // Generate 4 realistic Bayesian clues (some noisy 75-80%, some strong)
        val others = (0..3).filter { it != trueNode }.shuffled()
        val p1 = others[0]
        val p2 = others[1]
        val pairIncludesTrue = listOf(trueNode, others[2]).shuffled()

        val generated = listOf(
            ClueCard(
                text = "Sensor [78% accurate]: Signal ruled out ${labels[p1]}",
                likelihoods = List(4) { i -> if (i == p1) 0.22f else 0.78f },
            ),
            ClueCard(
                text = "Log [82% accurate]: Origin is likely ${labels[pairIncludesTrue[0]]} or ${labels[pairIncludesTrue[1]]}",
                likelihoods = List(4) { i -> if (i in pairIncludesTrue) 0.82f else 0.18f },
            ),
            ClueCard(
                text = "Audit [85% accurate]: ${labels[p2]} shows normal baseline",
                likelihoods = List(4) { i -> if (i == p2) 0.15f else 0.85f },
            ),
            ClueCard(
                text = "Trace [80% accurate]: Elevated spike detected near ${labels[trueNode]}",
                likelihoods = List(4) { i -> if (i == trueNode) 0.80f else 0.28f },
            ),
        ).shuffled()

        generated.forEach { pendingClues.addLast(it) }
        caseStartMs = System.currentTimeMillis()
        uiState.value = PriorShiftUiState(
            probabilities = probs.map { it.toFloat() },
            revealedClues = emptyList(),
            cluesRemaining = pendingClues.size,
        )
        updateHud("Draw clues to shift probabilities, then lock in!")
    }

    fun drawClue() {
        if (lockedOut || pendingClues.isEmpty()) return
        val clue = pendingClues.removeFirst()
        sensory.haptics.rhythmPulse()
        for (i in 0..3) {
            probs[i] *= clue.likelihoods[i].toDouble()
        }
        val sum = probs.sum().coerceAtLeast(1e-9)
        for (i in 0..3) probs[i] /= sum

        uiState.value = uiState.value.copy(
            probabilities = probs.map { it.toFloat() },
            revealedClues = uiState.value.revealedClues + clue.text,
            cluesRemaining = pendingClues.size,
        )
        updateHud("Odds updated — draw another clue or tap a node")
    }

    fun lockGuess(nodeIndex: Int) {
        if (lockedOut) return
        lockedOut = true
        val rt = sensory.calibrator.normalizeReactionTime(System.currentTimeMillis() - caseStartMs, baselineLatencyMs)
        val correct = nodeIndex == trueNode
        if (correct) sensory.onHit() else sensory.onError()

        staircase.recordTrial(correct)
        trials.add(TrialEvent(isCorrect = correct, reactionTimeMs = rt, difficultyTier = staircase.currentTier))

        uiState.value = uiState.value.copy(
            selectedNode = nodeIndex,
            revealedAnswer = trueNode,
            feedbackText = if (correct) "Verified: ${labels[trueNode]}" else "Actual origin: ${labels[trueNode]}",
        )
        updateHud(uiState.value.feedbackText)

        scope.launch {
            delay(1150L)
            nextCase()
        }
    }

    private fun updateHud(hint: String) {
        _hudState.value = GameHudState(
            progressLabel = "Case $currentCase / $totalCases",
            progressFraction = (currentCase - 1).coerceAtLeast(0).toFloat() / totalCases.toFloat(),
            currentTier = staircase.currentTier,
            accuracyPercent = (staircase.overallAccuracy * 100f).roundToInt(),
            statusHint = hint,
        )
    }

    private fun finishSession() {
        _summary.value = GameSummary(
            gameId = GameId.PRIOR_SHIFT,
            modeLabel = "Bayesian Cases",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            trials = trials.toList(),
            customMetricLabel = "Cases Solved",
            customMetricValue = "${trials.count { it.isCorrect }} / $totalCases",
        )
    }
}

class PriorShiftPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.PRIOR_SHIFT
    override val title = "Prior Shift"
    override val category = CognitiveCategory.LOGIC
    override val accentColor = MindyColors.LogicEmerald
    override val instructionSummary =
        "Each suspect starts at 25%. Draw noisy Bayesian clues to watch probabilities update live — then tap the origin node once confident."
    override val modes = listOf(
        GameModeOption("bayesian", "Bayesian Deduction", "Live probability bars with noisy witness/sensor signals."),
    )

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val heights = listOf(0.28f, 0.78f, 0.42f, 0.56f)
            val barW = size.width / 6f
            heights.forEachIndexed { idx, h ->
                val left = barW * 0.5f + idx * (barW * 1.35f)
                val barH = size.height * h
                drawRect(
                    color = if (idx == 1) MindyColors.LogicEmerald else MindyColors.LogicEmerald.copy(alpha = 0.35f),
                    topLeft = Offset(left, size.height - barH),
                    size = Size(barW, barH),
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
    ): GameController = PriorShiftController(staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as PriorShiftController
        val state by ctrl.uiState.collectAsState()
        val labels = listOf("ALPHA", "BETA", "GAMMA", "DELTA")

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 4 Probability Candidate Cards
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                labels.forEachIndexed { idx, name ->
                    val prob = state.probabilities.getOrElse(idx) { 0.25f }
                    val isAnswer = state.revealedAnswer == idx
                    val isWrongPick = state.selectedNode == idx && state.revealedAnswer != null && state.revealedAnswer != idx
                    val padAccent = when {
                        isAnswer -> MindyColors.LogicEmerald
                        isWrongPick -> MindyColors.SignalCoral
                        else -> MindyColors.MetallicSilver
                    }
                    MachinedTouchPad(
                        accentColor = padAccent,
                        onClick = { if (state.revealedAnswer == null) ctrl.lockGuess(idx) },
                        modifier = Modifier.fillMaxWidth(),
                        height = 68.dp,
                        active = isAnswer || isWrongPick,
                        enabled = state.revealedAnswer == null || isAnswer || isWrongPick,
                        cornerRadius = 16.dp,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(name, fontWeight = FontWeight.Bold, color = MindyColors.TextPrimary)
                                Text(
                                    "${(prob * 100f).roundToInt()}%",
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isAnswer) MindyColors.LogicEmerald else MindyColors.TextSecondary,
                                )
                            }
                            BiomarkerSparkBar(
                                fraction = prob,
                                accentColor = if (isWrongPick) MindyColors.SignalCoral else MindyColors.LogicEmerald,
                                height = 8.dp,
                            )
                        }
                    }
                }
            }

            // Evidence Feed
            ObsidianCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                cornerRadius = 22.dp,
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text("EVIDENCE LOG", style = MaterialTheme.typography.labelSmall, color = MindyColors.TextMuted)
                    if (state.revealedClues.isEmpty()) {
                        Text(
                            "No clues drawn yet. Tap below to inspect incoming signals.",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    } else {
                        state.revealedClues.forEach { clue ->
                            Text("• $clue", style = MaterialTheme.typography.bodyMedium, color = MindyColors.TextPrimary)
                        }
                    }
                }
            }

            MindyPrimaryButton(
                text = if (state.cluesRemaining > 0) "Draw Clue (${state.cluesRemaining} left)" else "All Clues Revealed — Pick a Node",
                accentColor = MindyColors.LogicEmerald,
                useHyperAmberGradient = true,
                height = 52.dp,
                enabled = state.cluesRemaining > 0 && state.revealedAnswer == null,
                onClick = { ctrl.drawClue() },
            )
            Spacer(Modifier.height(2.dp))
        }
    }
}
