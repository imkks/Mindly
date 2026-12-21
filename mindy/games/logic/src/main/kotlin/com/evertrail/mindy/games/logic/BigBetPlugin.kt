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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.mindy.core.designsystem.BiomarkerSparkBar
import com.evertrail.mindy.core.designsystem.EllipticalContactShadow
import com.evertrail.mindy.core.designsystem.GlowPill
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
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlin.random.Random

private data class EvScenario(
    val safeAmount: Int,
    val riskyWin: Int,
    val riskyProbPct: Int,
) {
    val riskyEv: Float get() = riskyWin * (riskyProbPct / 100f)
    val riskyIsBetter: Boolean get() = riskyEv > safeAmount
}

private data class BigBetUiState(
    val isIgtMode: Boolean = true,
    val bankroll: Int = 1000,
    val lastDeltaLabel: String = "",
    val lastDeltaPositive: Boolean? = null,
    val deckLabels: List<String> = listOf("I", "II", "III", "IV"),
    val evScenario: EvScenario = EvScenario(45, 100, 60),
    val revealEv: Boolean = false,
)

private class BigBetController(
    private val modeId: String,
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val isIgt = modeId != "ev"
    private val totalPicks = if (isIgt) 24 else 14
    private var pickCount = 0
    private var bankroll = 1000
    private var goodDeckSet: Set<Int> = setOf(2, 3)
    private var hasShift = false
    private var postShiftPickCount = 0
    private var paused = false
    private var finished = false
    private var trialStartMs = 0L
    private var locked = false
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(BigBetUiState(isIgtMode = isIgt))

    override fun start() {
        pickCount = 0
        postShiftPickCount = 0
        bankroll = 1000
        locked = false
        paused = false
        finished = false
        hasShift = staircase.startSkillLevel >= 4.5f
        trials.clear()
        goodDeckSet = (0..3).shuffled().take(2).toSet()
        if (!isIgt) generateEvScenario()
        trialStartMs = System.currentTimeMillis()
        updateHud(if (isIgt) "Two monoliths grow steadily. Two hide heavy traps." else "Pick the higher Expected Value option!")
    }

    override fun pause() { paused = true }
    override fun resume() {
        if (finished) return
        paused = false
        trialStartMs = System.currentTimeMillis()
    }
    override fun stop() {
        finished = true
        scope.cancel()
    }

    private fun generateEvScenario() {
        val skill = staircase.effectiveSkillLevel
        val probPool = when {
            skill < 3.0f -> listOf(25, 50, 75)
            skill < 6.5f -> listOf(20, 30, 40, 60, 70, 80)
            else -> listOf(18, 22, 35, 45, 55, 65, 78, 85)
        }
        val winPool = if (skill < 6.5f) listOf(100, 120, 150, 200) else listOf(120, 150, 180, 200, 240, 250)
        val margin = DifficultyCurves.asymptoticApproach(skill, start = 22f, ceiling = 3f, halfLifeLevels = 5.0f).roundToInt().coerceAtLeast(3)

        var safe = 0
        var riskyWin = 100
        var prob = 50
        repeat(20) {
            val candProb = probPool.random()
            val candWin = winPool.random()
            val candEv = candWin * (candProb / 100f)
            if (candEv >= margin + 18f) {
                val delta = if (Random.nextBoolean()) margin else -margin
                val candSafe = (candEv + delta).roundToInt().coerceAtLeast(15)
                if (kotlin.math.abs(candEv - candSafe) >= 1.5f) {
                    prob = candProb
                    riskyWin = candWin
                    safe = candSafe
                    return@repeat
                }
            }
        }
        if (safe == 0) {
            riskyWin = 150
            prob = 50
            val ev = 75f
            val delta = if (Random.nextBoolean()) margin else -margin
            safe = (ev + delta).roundToInt().coerceAtLeast(15)
        }
        uiState.value = uiState.value.copy(
            evScenario = EvScenario(safe, riskyWin, prob),
            revealEv = false,
        )
    }

    fun pickDeck(index: Int) {
        if (!isIgt || paused || finished || pickCount >= totalPicks) return
        val rt = sensory.calibrator.normalizeReactionTime(System.currentTimeMillis() - trialStartMs, baselineLatencyMs)
        pickCount++
        val skill = staircase.effectiveSkillLevel
        val tierBefore = staircase.currentTier
        // Mid-session reversal shift unlocks at startSkill >= 4.5 to match Briefing
        if (hasShift && pickCount == 13) {
            val oldGood = goodDeckSet.shuffled().first()
            val oldBad = (0..3).filter { it !in goodDeckSet }.random()
            goodDeckSet = (goodDeckSet - oldGood) + oldBad
            postShiftPickCount = 0
            sensory.onRuleShift()
        } else if (hasShift && pickCount > 13) {
            postShiftPickCount++
        }
        val isAdvantageous = index in goodDeckSet
        val gain: Int
        val penalty: Int
        // Keep trap EV strictly net-negative even at infinite Mastery (100 - 0.44 * 260 = -14.4 EV)
        val trapProb = DifficultyCurves.asymptoticApproach(skill, start = 0.55f, ceiling = 0.44f, halfLifeLevels = 6.0f)
        val trapPenalty = -260
        if (isAdvantageous) {
            // Steady vmPFC-favorable deck: +50 win, rare -50 penalty (EV = +36)
            gain = 50
            penalty = if (Random.nextFloat() < 0.28f) -50 else 0
        } else {
            // Flashy trap deck: +100 win, severe penalty (always net negative EV!)
            gain = 100
            penalty = if (Random.nextFloat() < trapProb) trapPenalty else 0
        }
        val net = gain + penalty
        bankroll += net
        if (net >= 0 && isAdvantageous) sensory.onHit() else if (penalty < 0) sensory.onError() else sensory.haptics.hit()

        // Exempt mandatory blind exploration picks (first 4) and 2 post-shift rediscovery picks
        val isDiscoveryProbe = pickCount <= 4 || (hasShift && pickCount > 13 && postShiftPickCount <= 2)
        if (!isDiscoveryProbe || isAdvantageous) {
            staircase.recordTrial(isAdvantageous)
        }
        trials.add(TrialEvent(isCorrect = isAdvantageous, reactionTimeMs = rt, difficultyTier = tierBefore))
        trialStartMs = System.currentTimeMillis()

        val label = if (penalty < 0) "+$gain  $penalty  (Net $net)" else "+$gain"
        uiState.value = uiState.value.copy(
            bankroll = bankroll,
            lastDeltaLabel = label,
            lastDeltaPositive = net >= 0,
        )
        updateHud("Deck ${uiState.value.deckLabels[index]}: $label")
        if (pickCount >= totalPicks) finishSession()
    }

    fun pickEv(chooseRisky: Boolean) {
        if (isIgt || paused || finished || locked || pickCount >= totalPicks) return
        locked = true
        val sc = uiState.value.evScenario
        val rt = sensory.calibrator.normalizeReactionTime(System.currentTimeMillis() - trialStartMs, baselineLatencyMs)
        pickCount++
        val correct = chooseRisky == sc.riskyIsBetter
        if (correct) sensory.onHit() else sensory.onError()
        val tierBefore = staircase.currentTier
        val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 7000L, floorMs = 2200L, halfLifeLevels = 5.5f)
        staircase.recordTrial(correct, reactionTimeMs = rt, targetRtMs = targetRt)
        trials.add(TrialEvent(isCorrect = correct, reactionTimeMs = rt, difficultyTier = tierBefore))

        uiState.value = uiState.value.copy(
            revealEv = true,
            lastDeltaLabel = "Safe EV = ${sc.safeAmount}  vs  Risky EV = ${sc.riskyEv.roundToInt()}",
            lastDeltaPositive = correct,
        )
        updateHud(if (correct) "Optimal EV choice!" else "Suboptimal expected value")
        scope.launch {
            delay(1050L)
            if (finished) return@launch
            if (pickCount >= totalPicks) {
                finishSession()
            } else {
                locked = false
                generateEvScenario()
                trialStartMs = System.currentTimeMillis()
            }
        }
    }

    private fun updateHud(hint: String) {
        _hudState.value = GameHudState(
            progressLabel = if (isIgt) "Pick $pickCount/$totalPicks • $$bankroll" else "Choice $pickCount / $totalPicks",
            progressFraction = pickCount.toFloat() / totalPicks.toFloat(),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
            statusHint = hint,
        )
    }

    private fun finishSession() {
        finished = true
        _summary.value = GameSummary(
            gameId = GameId.BIG_BET,
            modeLabel = if (isIgt) "Hidden Monoliths (IGT)" else "Calibrated Odds (EV)",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = trials.toList(),
            customMetricLabel = if (isIgt) "Final Bankroll" else "Optimal EV Picks",
            customMetricValue = if (isIgt) "$$bankroll" else "${trials.count { it.isCorrect }} / $totalPicks",
        )
    }
}

class BigBetPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.BIG_BET
    override val title = "Big Bet"
    override val category = CognitiveCategory.LOGIC
    override val accentColor = MindyColors.LogicEmerald
    override val instructionSummary =
        "Calibrate risk vs. reward: uncover which hidden monolith decks are net-positive (Iowa Gambling Task) or pick the mathematically better Expected Value."
    override val modes = listOf(
        GameModeOption("igt", "Hidden Monoliths (IGT)", "24 ambiguous picks across 4 decks — spot hidden trap penalties."),
        GameModeOption("ev", "Calibrated Odds (EV)", "Explicit safe vs. risky probabilities with instant EV math reveal."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        return if (modeId == "ev") {
            val margin = DifficultyCurves.asymptoticApproach(skillLevel, 22f, 3f, 5.0f).roundToInt().coerceAtLeast(3)
            val paceSec = DifficultyCurves.asymptoticDecayMs(skillLevel, 7000L, 2200L, 5.5f) / 1000f
            listOf(
                ParameterStat("EV margin", "±$margin"),
                ParameterStat("Target pace", String.format(Locale.US, "%.1fs", paceSec)),
            )
        } else {
            val shifts = if (skillLevel >= 4.5f) "Mid-run shift" else "Stable decks"
            val trapPct = (DifficultyCurves.asymptoticApproach(skillLevel, 0.55f, 0.44f, 6.0f) * 100f).roundToInt()
            listOf(
                ParameterStat("Deck shift", shifts),
                ParameterStat("Trap signal", "$trapPct%"),
            )
        }
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val w = size.width / 6f
            listOf(0.5f, 0.85f, 0.42f, 0.65f).forEachIndexed { idx, h ->
                drawRect(
                    color = if (idx == 1) MindyColors.SignalCoral else MindyColors.LogicEmerald,
                    topLeft = Offset(w * 0.5f + idx * (w * 1.3f), size.height * (1f - h)),
                    size = Size(w, size.height * h),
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
    ): GameController = BigBetController(modeId, staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as BigBetController
        val state by ctrl.uiState.collectAsState()

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            if (state.isIgtMode) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    ObsidianCard(
                        modifier = Modifier.fillMaxWidth(),
                        cornerRadius = 22.dp,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(18.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text("BANKROLL", style = MaterialTheme.typography.labelSmall, color = MindyColors.TextMuted)
                            Text(
                                "$${state.bankroll}",
                                style = MaterialTheme.typography.displaySmall,
                                color = MindyColors.HyperGold,
                            )
                            if (state.lastDeltaLabel.isNotBlank()) {
                                Text(
                                    state.lastDeltaLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (state.lastDeltaPositive == true) MindyColors.LogicEmerald else MindyColors.SignalCoral,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    EllipticalContactShadow(width = 220.dp, height = 20.dp)
                }

                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        state.deckLabels.forEachIndexed { idx, lbl ->
                            MachinedTouchPad(
                                accentColor = MindyColors.HyperGold,
                                onClick = { ctrl.pickDeck(idx) },
                                modifier = Modifier.weight(1f),
                                height = 168.dp,
                                cornerRadius = 16.dp,
                            ) {
                                Text(
                                    "DECK",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MindyColors.MetallicSilver.copy(alpha = 0.72f),
                                )
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    lbl,
                                    fontSize = 26.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = MindyColors.TextPrimary,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    EllipticalContactShadow(width = 260.dp, height = 20.dp)
                }
                Spacer(Modifier.height(8.dp))
            } else {
                val sc = state.evScenario
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    ObsidianCard(
                        modifier = Modifier.fillMaxWidth(),
                        borderColor = if (state.revealEv && !sc.riskyIsBetter) MindyColors.LogicEmerald else MindyColors.Hairline,
                        cornerRadius = 22.dp,
                        onClick = { ctrl.pickEv(chooseRisky = false) },
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            GlowPill("GUARANTEED SAFE", MindyColors.LogicEmerald, selected = true)
                            Text("+$${sc.safeAmount}", style = MaterialTheme.typography.displaySmall)
                            if (state.revealEv) {
                                BiomarkerSparkBar((sc.safeAmount / 150f).coerceIn(0.05f, 1f), MindyColors.LogicEmerald)
                            }
                        }
                    }

                    ObsidianCard(
                        modifier = Modifier.fillMaxWidth(),
                        borderColor = if (state.revealEv && sc.riskyIsBetter) MindyColors.HyperGold else MindyColors.Hairline,
                        cornerRadius = 22.dp,
                        onClick = { ctrl.pickEv(chooseRisky = true) },
                    ) {
                        Column(
                            modifier = Modifier.padding(20.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            GlowPill("${sc.riskyProbPct}% CHANCE", MindyColors.HyperAmber, selected = true)
                            Text("+$${sc.riskyWin}  (or $0)", style = MaterialTheme.typography.displaySmall)
                            if (state.revealEv) {
                                Text(
                                    "Expected Value: $${sc.riskyEv.roundToInt()}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MindyColors.HyperGold,
                                )
                                BiomarkerSparkBar((sc.riskyEv / 150f).coerceIn(0.05f, 1f), MindyColors.HyperAmber)
                            }
                        }
                    }
                }
                Text(
                    text = state.lastDeltaLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (state.lastDeltaPositive == true) MindyColors.LogicEmerald else MindyColors.SignalCoral,
                )
            }
        }
    }
}
