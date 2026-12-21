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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import kotlin.random.Random

private data class ClueCard(val text: String, val likelihoods: List<Float>)

private data class PriorShiftUiState(
    val probabilities: List<Float> = listOf(0.25f, 0.25f, 0.25f, 0.25f),
    val hidePosteriors: Boolean = false,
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
    private var pauseStartMs = 0L
    private var pausedAccumMs = 0L
    private var isPaused = false
    private var finished = false
    private var job: Job? = null
    private var pendingClues = ArrayDeque<ClueCard>()
    private var probs = DoubleArray(4) { 0.25 }
    private val trials = mutableListOf<TrialEvent>()
    private var lockedOut = false

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(PriorShiftUiState())

    override fun start() {
        currentCase = 0
        isPaused = false
        finished = false
        pauseStartMs = 0L
        pausedAccumMs = 0L
        trials.clear()
        nextCase()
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
        if (lockedOut) {
            nextCase()
        } else {
            pausedAccumMs += delta
        }
    }

    override fun stop() {
        finished = true
        job?.cancel()
        scope.cancel()
    }

    private fun nextCase() {
        if (isPaused || finished) return
        if (currentCase >= totalCases) {
            finishSession()
            return
        }
        currentCase++
        lockedOut = false
        trueNode = Random.nextInt(4)
        probs = DoubleArray(4) { 0.25 }
        pendingClues.clear()

        val skill = staircase.effectiveSkillLevel
        val rel = DifficultyCurves.asymptoticApproach(skill, start = 0.90f, ceiling = 0.66f, halfLifeLevels = 5.5f)
        val hidePosteriors = skill >= 3.5f
        val relPct = (rel * 100f).roundToInt()
        val inv = (1f - rel).coerceAtLeast(0.08f)
        val others = (0..3).filter { it != trueNode }.shuffled()
        val p1 = others[0]
        val p2 = others[1]
        val pairIncludesTrue = listOf(trueNode, others[2]).shuffled()

        val generated = buildList {
            add(
                ClueCard(
                    text = "Sensor [$relPct% accurate]: Signal ruled out ${labels[p1]}",
                    likelihoods = List(4) { i -> if (i == p1) inv else rel },
                ),
            )
            add(
                ClueCard(
                    text = "Log [${(relPct + 2).coerceAtMost(95)}% accurate]: Origin is likely ${labels[pairIncludesTrue[0]]} or ${labels[pairIncludesTrue[1]]}",
                    likelihoods = List(4) { i -> if (i in pairIncludesTrue) (rel + 0.02f).coerceAtMost(0.95f) else (inv - 0.02f).coerceAtLeast(0.05f) },
                ),
            )
            add(
                ClueCard(
                    text = "Audit [${(relPct + 4).coerceAtMost(96)}% accurate]: ${labels[p2]} shows normal baseline",
                    likelihoods = List(4) { i -> if (i == p2) (inv - 0.04f).coerceAtLeast(0.05f) else (rel + 0.04f).coerceAtMost(0.96f) },
                ),
            )
            add(
                ClueCard(
                    text = "Trace [$relPct% accurate]: Elevated spike detected near ${labels[trueNode]}",
                    likelihoods = List(4) { i -> if (i == trueNode) rel else (inv + 0.08f).coerceAtMost(0.45f) },
                ),
            )
            if (skill >= 4.5f) {
                // Inject a genuinely noisy false-lead sensor to test Bayesian weighting
                val decoy = others[2]
                add(
                    ClueCard(
                        text = "Noisy Relay [58% accurate]: Faint ping near ${labels[decoy]}",
                        likelihoods = List(4) { i -> if (i == decoy) 0.58f else 0.42f },
                    ),
                )
            }
        }.shuffled()

        generated.forEach { pendingClues.addLast(it) }
        pausedAccumMs = 0L
        caseStartMs = System.currentTimeMillis()
        uiState.value = PriorShiftUiState(
            probabilities = probs.map { it.toFloat() },
            hidePosteriors = hidePosteriors,
            revealedClues = emptyList(),
            cluesRemaining = pendingClues.size,
        )
        updateHud(if (hidePosteriors) "Estimate posteriors mentally from clues!" else "Draw clues to shift probabilities, then lock in!")
    }

    fun drawClue() {
        if (lockedOut || isPaused || finished || pendingClues.isEmpty()) return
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
        updateHud("Signal received — draw another clue or tap a node")
    }

    fun lockGuess(nodeIndex: Int) {
        if (lockedOut || isPaused || finished) return
        lockedOut = true
        val rawRt = (System.currentTimeMillis() - caseStartMs - pausedAccumMs).coerceAtLeast(150L)
        val rt = sensory.calibrator.normalizeReactionTime(rawRt, baselineLatencyMs)
        val correct = nodeIndex == trueNode
        if (correct) sensory.onHit() else sensory.onError()

        val preTier = staircase.currentTier
        val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 11000L, floorMs = 3600L, halfLifeLevels = 5.5f)
        staircase.recordTrial(correct, reactionTimeMs = rt, targetRtMs = targetRt, weight = 1.7f)
        trials.add(TrialEvent(isCorrect = correct, reactionTimeMs = rt, difficultyTier = preTier))

        uiState.value = uiState.value.copy(
            selectedNode = nodeIndex,
            revealedAnswer = trueNode,
            feedbackText = if (correct) "Verified: ${labels[trueNode]}" else "Actual origin: ${labels[trueNode]}",
        )
        updateHud(uiState.value.feedbackText)

        job?.cancel()
        job = scope.launch {
            delay(1150L)
            if (isPaused || finished) return@launch
            nextCase()
        }
    }

    private fun updateHud(hint: String) {
        _hudState.value = GameHudState(
            progressLabel = "Case $currentCase / $totalCases",
            progressFraction = (currentCase - 1).coerceAtLeast(0).toFloat() / totalCases.toFloat(),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
            statusHint = hint,
        )
    }

    private fun finishSession() {
        finished = true
        _summary.value = GameSummary(
            gameId = GameId.PRIOR_SHIFT,
            modeLabel = "Bayesian Deduction",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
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

    override val defaultWarmupTrials: Int get() = 1

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val relPct = (DifficultyCurves.asymptoticApproach(skillLevel, 0.90f, 0.66f, 5.5f) * 100f).roundToInt()
        val decoys = if (skillLevel >= 4.5f) "1 false lead" else "None"
        val bars = if (skillLevel >= 3.5f) "Hidden" else "Live"
        return listOf(
            ParameterStat("Signal clarity", "$relPct%"),
            ParameterStat("Noisy relays", decoys),
            ParameterStat("Odds meter", bars),
        )
    }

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
                            val showBar = !state.hidePosteriors || state.revealedAnswer != null
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(name, fontWeight = FontWeight.Bold, color = MindyColors.TextPrimary)
                                Text(
                                    if (showBar) "${(prob * 100f).roundToInt()}%" else "—%",
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isAnswer) MindyColors.LogicEmerald else MindyColors.TextSecondary,
                                )
                            }
                            BiomarkerSparkBar(
                                fraction = if (showBar) prob else 0.25f,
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
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(14.dp),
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
