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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.evertrail.mindy.core.designsystem.EllipticalContactShadow
import com.evertrail.mindy.core.designsystem.MachinedTouchPad
import com.evertrail.mindy.core.designsystem.MindyColors
import com.evertrail.mindy.core.designsystem.MindyGlassButton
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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt
import kotlin.random.Random

private data class ChangeUiState(
    val itemACents: Int = 635,
    val itemBCents: Int = 0,
    val priceCents: Int = 635,
    val paidCents: Int = 1000,
    val selectedCents: Int = 0,
    val lastFeedback: String = "",
    val lastCorrect: Boolean? = null,
)

private class ChangeRightController(
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val totalTx = 8
    private var txIdx = 0
    private var startMs = 0L
    private var pauseStartMs = 0L
    private var pausedAccumMs = 0L
    private var isPaused = false
    private var finished = false
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(ChangeUiState())

    override fun start() {
        txIdx = 0
        isPaused = false
        finished = false
        pauseStartMs = 0L
        pausedAccumMs = 0L
        trials.clear()
        nextTx()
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

    private fun nextTx() {
        if (finished) return
        if (txIdx >= totalTx) {
            finishSession()
            return
        }
        txIdx++
        val skill = staircase.effectiveSkillLevel
        val paidDollars = when {
            skill < 2.4f -> listOf(5, 10).random()
            skill < 5.5f -> listOf(10, 20).random()
            skill < 7.0f -> listOf(20, 50).random()
            else -> listOf(50, 100).random()
        }
        val centsPool = when {
            skill < 2.2f -> listOf(0, 25, 50, 75)
            skill < 4.8f -> listOf(0, 10, 20, 25, 40, 50, 60, 75, 80, 90)
            else -> listOf(5, 15, 20, 35, 45, 55, 65, 70, 85, 95)
        }
        val cents = centsPool.random()
        val maxDollars = (paidDollars - 1).coerceAtLeast(1)
        val dollars = Random.nextInt(1, maxDollars + 1).let {
            if (it == paidDollars) it - 1 else it
        }
        val total = (dollars * 100 + cents).coerceAtMost(paidDollars * 100 - 5)
        val twoItems = skill >= 7.0f
        val itemA: Int
        val itemB: Int
        if (twoItems && total >= 400) {
            val splitDollars = Random.nextInt(1, (total / 100).coerceAtLeast(2))
            val splitCents = listOf(0, 25, 50, 75, 10, 20, 35, 45, 60, 85).random()
            val candA = (splitDollars * 100 + splitCents).coerceIn(100, total - 100)
            itemA = candA
            itemB = total - candA
        } else {
            itemA = total
            itemB = 0
        }
        pausedAccumMs = 0L
        startMs = System.currentTimeMillis()
        uiState.value = uiState.value.copy(
            itemACents = itemA,
            itemBCents = itemB,
            priceCents = total,
            paidCents = paidDollars * 100,
            selectedCents = 0,
        )
        _hudState.value = GameHudState(
            progressLabel = "Checkout $txIdx / $totalTx",
            progressFraction = (txIdx - 1).coerceAtLeast(0).toFloat() / totalTx.toFloat(),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
            statusHint = "Build the EXACT change due using currency pills",
        )
    }

    fun addDenom(cents: Int) {
        if (isPaused || finished) return
        sensory.haptics.rhythmPulse()
        uiState.value = uiState.value.copy(selectedCents = uiState.value.selectedCents + cents)
    }

    fun clear() {
        if (isPaused || finished) return
        sensory.haptics.rhythmPulse()
        uiState.value = uiState.value.copy(selectedCents = 0)
    }

    fun submit() {
        if (isPaused || finished) return
        val state = uiState.value
        val due = state.paidCents - state.priceCents
        val correct = state.selectedCents == due
        val rawRt = (System.currentTimeMillis() - startMs - pausedAccumMs).coerceAtLeast(150L)
        val rt = sensory.calibrator.normalizeReactionTime(rawRt, baselineLatencyMs)
        if (correct) sensory.onHit() else sensory.onError()
        val preTier = staircase.currentTier
        val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 9500L, floorMs = 3000L, halfLifeLevels = 5.5f)
        staircase.recordTrial(correct, reactionTimeMs = rt, targetRtMs = targetRt, weight = 1.5f)
        trials.add(TrialEvent(isCorrect = correct, reactionTimeMs = rt, difficultyTier = preTier))
        uiState.value = state.copy(
            lastCorrect = correct,
            lastFeedback = if (correct) "Exact change (${fmt(due)})!" else "Due was ${fmt(due)}",
        )
        nextTx()
    }

    private fun fmt(cents: Int): String = "$${cents / 100}.${(cents % 100).toString().padStart(2, '0')}"

    private fun finishSession() {
        finished = true
        _summary.value = GameSummary(
            gameId = GameId.CHANGE_RIGHT,
            modeLabel = "Exact Change",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = trials.toList(),
            customMetricLabel = "Exact Checkouts",
            customMetricValue = "${trials.count { it.isCorrect }} / $totalTx",
        )
    }
}

class ChangeRightPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.CHANGE_RIGHT
    override val title = "Change Right"
    override val category = CognitiveCategory.LOGIC
    override val accentColor = MindyColors.LogicEmerald
    override val instructionSummary =
        "Count up from Item Total to Amount Paid using currency pills ($20, $10, $5, $1, 25¢, 10¢, 5¢) and submit exact change."
    override val modes = listOf(
        GameModeOption("currency", "Exact Change", "Mental arithmetic & numerical working memory."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val bills = when {
            skillLevel < 2.4f -> "$5–$10"
            skillLevel < 5.5f -> "$10–$20"
            skillLevel < 7.0f -> "$20–$50"
            else -> "$50–$100"
        }
        val coins = when {
            skillLevel < 2.2f -> "Quarters"
            skillLevel < 4.8f -> "Dimes+"
            else -> "Nickels+"
        }
        val paceSec = DifficultyCurves.asymptoticDecayMs(skillLevel, 9500L, 3000L, 5.5f) / 1000f
        return listOf(
            ParameterStat("Bill range", bills),
            ParameterStat("Precision", coins),
            ParameterStat("Target pace", "${String.format(Locale.US, "%.1f", paceSec)}s"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            drawCircle(MindyColors.LogicEmerald.copy(alpha = 0.35f), 8.dp.toPx(), Offset(size.width * 0.36f, size.height * 0.5f))
            drawCircle(MindyColors.LogicEmerald, 8.dp.toPx(), Offset(size.width * 0.64f, size.height * 0.5f))
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = ChangeRightController(staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as ChangeRightController
        val state by ctrl.uiState.collectAsState()
        fun fmt(c: Int) = "$${c / 100}.${(c % 100).toString().padStart(2, '0')}"

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                ObsidianCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 22.dp,
                ) {
                    Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (state.itemBCents > 0) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("ITEM A + B", style = MaterialTheme.typography.labelSmall, color = MindyColors.TextMuted)
                                Text("${fmt(state.itemACents)} + ${fmt(state.itemBCents)}", fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.titleLarge)
                            }
                        } else {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("ITEM TOTAL", style = MaterialTheme.typography.labelSmall, color = MindyColors.TextMuted)
                                Text(fmt(state.priceCents), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.titleLarge)
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("CUSTOMER PAID", style = MaterialTheme.typography.labelSmall, color = MindyColors.TextMuted)
                            Text(fmt(state.paidCents), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.titleLarge, color = MindyColors.LogicEmerald)
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("YOUR CHANGE", style = MaterialTheme.typography.labelSmall, color = MindyColors.TextMuted)
                            Text(fmt(state.selectedCents), fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.displaySmall, color = MindyColors.HyperGold)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                EllipticalContactShadow(width = 230.dp, height = 20.dp)
            }

            if (state.lastFeedback.isNotBlank()) {
                Text(
                    state.lastFeedback,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (state.lastCorrect == true) MindyColors.LogicEmerald else MindyColors.SignalCoral,
                )
            }

            val billRow = listOf("$20" to 2000, "$10" to 1000, "$5" to 500, "$1" to 100)
            val coinRow = listOf("25¢" to 25, "10¢" to 10, "5¢" to 5)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(billRow, coinRow).forEach { row ->
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        row.forEach { (lbl, cents) ->
                            MachinedTouchPad(
                                accentColor = MindyColors.HyperGold,
                                onClick = { ctrl.addDenom(cents) },
                                modifier = Modifier.weight(1f),
                                height = 60.dp,
                                cornerRadius = 16.dp,
                            ) {
                                Text(lbl, fontWeight = FontWeight.Bold, color = MindyColors.TextPrimary)
                            }
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MindyGlassButton(
                        text = "Clear",
                        height = 52.dp,
                        onClick = { ctrl.clear() },
                        modifier = Modifier.weight(1f),
                    )
                    MindyPrimaryButton(
                        text = "GIVE CHANGE",
                        accentColor = MindyColors.LogicEmerald,
                        useHyperAmberGradient = true,
                        height = 52.dp,
                        onClick = { ctrl.submit() },
                        modifier = Modifier.weight(2f),
                    )
                }
            }
        }
    }
}
