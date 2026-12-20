package com.evertrail.mindy.games.focus

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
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

private data class LedgerLine(val name: String, val qty: Int, val unitPrice: Int, val shownTotal: Int)

private data class ReceiptUiState(
    val lines: List<LedgerLine> = emptyList(),
    val shownGrandTotal: Int = 0,
    val errorLineIndex: Int? = null, // null = clean, 0..n-1 = item error, -2 = grand total error
    val locked: Boolean = false,
    val pickedIndex: Int? = null,
)

private class ReceiptDetectiveController(
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val itemNames = listOf("Coffee Beans", "USB-C Cable", "Notebook", "Green Tea", "Desk Lamp", "Almonds", "Water Bottle", "Markers")
    private val totalReceipts = 8
    private var currentReceipt = 0
    private var startMs = 0L
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(ReceiptUiState())

    override fun start() {
        currentReceipt = 0
        trials.clear()
        nextReceipt()
    }

    override fun pause() {}
    override fun resume() { startMs = System.currentTimeMillis() }
    override fun stop() { scope.cancel() }

    private fun nextReceipt() {
        if (currentReceipt >= totalReceipts) {
            finishSession()
            return
        }
        currentReceipt++
        val count = if (staircase.currentTier >= 4) 5 else 4
        val picked = itemNames.shuffled().take(count)
        val lines = picked.map { name ->
            val qty = Random.nextInt(1, 5)
            val price = Random.nextInt(3, 18)
            LedgerLine(name, qty, price, qty * price)
        }.toMutableList()

        val hasError = currentReceipt == 1 || Random.nextFloat() < 0.75f
        val trueTotal = lines.sumOf { it.shownTotal }
        var shownTotal = trueTotal
        var errIdx: Int? = null

        if (hasError) {
            if (Random.nextFloat() < 0.68f) {
                val idx = Random.nextInt(lines.size)
                val delta = listOf(-4, -3, -2, 2, 3, 5).random()
                val bad = (lines[idx].shownTotal + delta).coerceAtLeast(1)
                lines[idx] = lines[idx].copy(shownTotal = bad)
                shownTotal = lines.sumOf { it.shownTotal }
                errIdx = idx
            } else {
                val delta = listOf(-5, -3, -2, 2, 4, 6).random()
                shownTotal = (trueTotal + delta).coerceAtLeast(1)
                errIdx = -2
            }
        }

        startMs = System.currentTimeMillis()
        uiState.value = ReceiptUiState(lines = lines, shownGrandTotal = shownTotal, errorLineIndex = errIdx)
        updateHud("Audit every line & total — tap the error or ALL ACCURATE")
    }

    fun pickLine(index: Int?) { // null = clean, 0..n-1 = line error, -2 = total error
        val state = uiState.value
        if (state.locked) return
        val correct = index == state.errorLineIndex
        val rt = sensory.calibrator.normalizeReactionTime(System.currentTimeMillis() - startMs, baselineLatencyMs)
        if (correct) sensory.onHit() else sensory.onError()
        staircase.recordTrial(correct)
        trials.add(TrialEvent(isCorrect = correct, reactionTimeMs = rt, difficultyTier = staircase.currentTier))
        uiState.value = state.copy(locked = true, pickedIndex = index)
        updateHud(if (correct) "Verified accurately!" else "Missed billing discrepancy")
        scope.launch {
            delay(950L)
            nextReceipt()
        }
    }

    private fun updateHud(hint: String) {
        _hudState.value = GameHudState(
            progressLabel = "Receipt $currentReceipt / $totalReceipts",
            progressFraction = (currentReceipt - 1).coerceAtLeast(0).toFloat() / totalReceipts.toFloat(),
            currentTier = staircase.currentTier,
            accuracyPercent = (staircase.overallAccuracy * 100f).roundToInt(),
            statusHint = hint,
        )
    }

    private fun finishSession() {
        _summary.value = GameSummary(
            gameId = GameId.RECEIPT_DETECTIVE,
            modeLabel = "Ledger Audit",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            trials = trials.toList(),
            customMetricLabel = "Accurate Audits",
            customMetricValue = "${trials.count { it.isCorrect }} / $totalReceipts",
        )
    }
}

class ReceiptDetectivePlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.RECEIPT_DETECTIVE
    override val title = "Receipt Detective"
    override val category = CognitiveCategory.FOCUS
    override val accentColor = MindyColors.FocusViolet
    override val instructionSummary =
        "Audit each dark-mode receipt: check every Qty × Price and the Grand Total. Tap the erroneous line, or tap ALL ACCURATE if everything adds up."
    override val modes = listOf(
        GameModeOption("audit", "Ledger Audit", "Procedural arithmetic & grand-total verification."),
    )

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            listOf(0.24f, 0.48f, 0.72f).forEachIndexed { idx, y ->
                val c = if (idx == 1) MindyColors.SignalCoral else MindyColors.FocusViolet
                drawLine(c, Offset(size.width * 0.14f, size.height * y), Offset(size.width * 0.86f, size.height * y), 2.5.dp.toPx())
            }
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = ReceiptDetectiveController(staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as ReceiptDetectiveController
        val state by ctrl.uiState.collectAsState()

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                ObsidianCard(
                    modifier = Modifier.fillMaxWidth(),
                    cornerRadius = 22.dp,
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text("EVER-TRAIL MARKET • LEDGER", style = MaterialTheme.typography.labelSmall, color = MindyColors.FocusViolet)
                        HorizontalDivider(color = MindyColors.Hairline)

                        state.lines.forEachIndexed { idx, line ->
                            val isErr = state.locked && state.errorLineIndex == idx
                            val isBadPick = state.locked && state.pickedIndex == idx && state.errorLineIndex != idx
                            val lineAccent = when {
                                isErr -> MindyColors.LogicEmerald
                                isBadPick -> MindyColors.SignalCoral
                                else -> MindyColors.MetallicSilver.copy(alpha = 0.45f)
                            }
                            MachinedTouchPad(
                                accentColor = lineAccent,
                                onClick = { ctrl.pickLine(idx) },
                                modifier = Modifier.fillMaxWidth(),
                                height = 46.dp,
                                active = isErr || isBadPick,
                                cornerRadius = 16.dp,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text("${line.name}  (${line.qty}×$${line.unitPrice})", fontFamily = FontFamily.Monospace, color = MindyColors.TextPrimary)
                                    Text("$${line.shownTotal}", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = MindyColors.FocusViolet)
                                }
                            }
                        }

                        HorizontalDivider(color = MindyColors.Hairline)
                        val totalErr = state.locked && state.errorLineIndex == -2
                        MachinedTouchPad(
                            accentColor = if (totalErr) MindyColors.LogicEmerald else MindyColors.FocusViolet,
                            onClick = { ctrl.pickLine(-2) },
                            modifier = Modifier.fillMaxWidth(),
                            height = 50.dp,
                            active = totalErr,
                            cornerRadius = 16.dp,
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("GRAND TOTAL", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = MindyColors.TextPrimary)
                                Text("$${state.shownGrandTotal}", fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, color = MindyColors.TextPrimary)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                EllipticalContactShadow(width = 220.dp, height = 22.dp)
            }

            Spacer(Modifier.height(8.dp))
            MindyPrimaryButton(
                text = "ALL ACCURATE (NO ERROR)",
                accentColor = MindyColors.FocusViolet,
                useHyperAmberGradient = true,
                height = 52.dp,
                enabled = !state.locked,
                onClick = { ctrl.pickLine(null) },
            )
        }
    }
}
