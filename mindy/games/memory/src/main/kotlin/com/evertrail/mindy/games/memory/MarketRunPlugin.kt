package com.evertrail.mindy.games.memory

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.evertrail.mindy.core.designsystem.EllipticalContactShadow
import com.evertrail.mindy.core.designsystem.GlowPill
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
import java.util.Locale
import javax.inject.Inject
import kotlin.math.roundToInt

private enum class MarketPhase { STUDY, SHOPPING, FEEDBACK }

private data class MarketUiState(
    val phase: MarketPhase = MarketPhase.STUDY,
    val targetList: List<String> = emptyList(),
    val aisleItems: List<String> = emptyList(),
    val selectedItems: Set<String> = emptySet(),
    val isThreadMode: Boolean = false,
)

private class MarketRunController(
    private val modeId: String,
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val isThreadMode = modeId == "thread"
    private val itemPool = listOf(
        "Oats", "Almonds", "Matcha", "Olive Oil", "Lemons", "Blueberries",
        "Greek Yogurt", "Spinach", "Sourdough", "Walnuts", "Ginger", "Dark Cocoa",
        "Avocado", "Quinoa", "Chia Seeds", "Honey", "Cinnamon", "Peaches",
        "Basmati", "Lentils", "Turmeric", "Mint", "Cashews", "Tomatoes",
        "Garlic", "Basil", "Figs", "Pistachio", "Sea Salt", "Thyme",
        "Kale", "Carrots", "Apples", "Cardamom", "Tahini", "Rosemary",
    )
    private val totalRounds = if (isThreadMode) 1 else 4
    private var currentRound = 0
    private var job: Job? = null
    private var isPaused = false
    private var finished = false
    private var shopStartMs = 0L
    private val trials = mutableListOf<TrialEvent>()
    private var lastPlantedTokens: List<String> = emptyList()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(MarketUiState(isThreadMode = isThreadMode))

    override fun start() {
        currentRound = 0
        isPaused = false
        finished = false
        trials.clear()
        startRound()
    }

    override fun pause() {
        isPaused = true
        job?.cancel()
    }

    override fun resume() {
        if (!isPaused || finished) return
        isPaused = false
        when (uiState.value.phase) {
            MarketPhase.STUDY -> if (!isThreadMode) {
                val studyMs = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 6000L, floorMs = 2400L, halfLifeLevels = 5.5f)
                job?.cancel()
                job = scope.launch {
                    delay(studyMs)
                    if (isPaused || finished) return@launch
                    shopStartMs = System.currentTimeMillis()
                    uiState.value = uiState.value.copy(phase = MarketPhase.SHOPPING)
                    updateHud("Select all ${uiState.value.targetList.size} items from the aisle")
                }
            }
            MarketPhase.FEEDBACK -> startRound()
            MarketPhase.SHOPPING -> shopStartMs = System.currentTimeMillis()
        }
    }

    override fun stop() {
        finished = true
        job?.cancel()
        scope.cancel()
    }

    private fun startRound() {
        if (currentRound >= totalRounds) {
            finishSession()
            return
        }
        currentRound++
        val skill = staircase.effectiveSkillLevel
        val count = if (isThreadMode) {
            DifficultyCurves.bandedInt(skill, floatArrayOf(4.0f, 8.0f), intArrayOf(3, 4, 5))
        } else {
            DifficultyCurves.bandedInt(skill, floatArrayOf(2.5f, 4.8f, 7.2f, 9.5f), intArrayOf(3, 4, 5, 6, 7))
        }
        val studyMs = DifficultyCurves.asymptoticDecayMs(skill, startMs = 6000L, floorMs = 2400L, halfLifeLevels = 5.5f)
        val targets = itemPool.shuffled().take(count)
        lastPlantedTokens = targets
        val decoyCount = DifficultyCurves.bandedInt(skill, floatArrayOf(3.0f, 6.0f, 9.5f), intArrayOf(4, 6, 8, 9))
        val decoys = itemPool.filter { it !in targets }.shuffled().take(decoyCount)
        val aisle = (targets + decoys).shuffled()

        uiState.value = MarketUiState(
            phase = MarketPhase.STUDY,
            targetList = targets,
            aisleItems = aisle,
            selectedItems = emptySet(),
            isThreadMode = isThreadMode,
        )
        updateHud(
            if (isThreadMode) "Lock this $count-item list into your Delayed Memory Thread"
            else "Memorize your $count shopping items"
        )

        if (!isThreadMode) {
            job?.cancel()
            job = scope.launch {
                delay(studyMs)
                if (isPaused || finished) return@launch
                shopStartMs = System.currentTimeMillis()
                uiState.value = uiState.value.copy(phase = MarketPhase.SHOPPING)
                updateHud("Select all $count items from the aisle")
            }
        }
    }

    fun lockThreadNow() {
        if (!isThreadMode || isPaused || finished) return
        finished = true
        sensory.onRuleShift()
        // Planting a thread does not test recall yet, so do not inflate Market Run's skillLevel.
        _summary.value = GameSummary(
            gameId = GameId.MARKET_RUN,
            modeLabel = "Memory Thread (Delayed)",
            accuracy = 1f,
            medianRtMs = 0L,
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = emptyList(),
            customMetricLabel = "Thread Status",
            customMetricValue = "Incubating (${lastPlantedTokens.size} items)",
            plantedThreadTokens = lastPlantedTokens,
            plantedThreadLabel = "Market Run List",
        )
    }

    fun toggleAisleItem(item: String) {
        if (isPaused || finished) return
        val state = uiState.value
        if (state.phase != MarketPhase.SHOPPING) return
        val next = if (item in state.selectedItems) state.selectedItems - item else state.selectedItems + item
        sensory.haptics.rhythmPulse()
        uiState.value = state.copy(selectedItems = next)
    }

    fun submitBasket() {
        if (isPaused || finished) return
        val state = uiState.value
        if (state.phase != MarketPhase.SHOPPING) return
        val rt = sensory.calibrator.normalizeReactionTime(System.currentTimeMillis() - shopStartMs, baselineLatencyMs)
        val correct = state.selectedItems == state.targetList.toSet()
        if (correct) sensory.onHit() else sensory.onError()
        val tierBefore = staircase.currentTier
        staircase.recordTrial(correct, weight = 1.6f)
        trials.add(TrialEvent(isCorrect = correct, reactionTimeMs = rt, difficultyTier = tierBefore))
        uiState.value = state.copy(phase = MarketPhase.FEEDBACK)
        val hits = state.selectedItems.count { it in state.targetList }
        updateHud(if (correct) "Exact basket!" else "Got $hits/${state.targetList.size} — watch decoys")
        job?.cancel()
        job = scope.launch {
            delay(1300L)
            if (isPaused || finished) return@launch
            startRound()
        }
    }

    private fun updateHud(hint: String) {
        _hudState.value = GameHudState(
            progressLabel = if (isThreadMode) "Delayed Thread" else "Trip $currentRound / $totalRounds",
            progressFraction = (currentRound - 1).coerceAtLeast(0).toFloat() / totalRounds.toFloat(),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
            statusHint = hint,
        )
    }

    private fun finishSession() {
        finished = true
        _summary.value = GameSummary(
            gameId = GameId.MARKET_RUN,
            modeLabel = "Quick Market",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = trials.toList(),
            customMetricLabel = "List Chunking Trips",
            customMetricValue = "${trials.count { it.isCorrect }} / $totalRounds perfect",
        )
    }
}

class MarketRunPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.MARKET_RUN
    override val title = "Market Run"
    override val category = CognitiveCategory.MEMORY
    override val accentColor = MindyColors.MemoryAmber
    override val defaultWarmupTrials: Int = 0
    override val instructionSummary =
        "Memorize a compact errand list and pick ONLY those items among distractors — or plant it as a Cross-Game Memory Thread to recall after playing other games!"
    override val modes = listOf(
        GameModeOption("quick", "Quick Market", "4 rapid list-study and aisle retrieval trips."),
        GameModeOption("thread", "Memory Thread (Delayed)", "Plants a list to recall later from the Library."),
    )
    override val supportsMemoryThread = true

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        return if (modeId == "thread") {
            val items = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(4.0f, 8.0f), intArrayOf(3, 4, 5))
            listOf(
                ParameterStat("List size", "$items items"),
                ParameterStat("Recall delay", "Cross-game"),
            )
        } else {
            val items = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(2.5f, 4.8f, 7.2f, 9.5f), intArrayOf(3, 4, 5, 6, 7))
            val studySec = DifficultyCurves.asymptoticDecayMs(skillLevel, 6000L, 2400L, 5.5f) / 1000f
            listOf(
                ParameterStat("List size", "$items items"),
                ParameterStat("Study time", String.format(Locale.US, "%.1fs", studySec)),
            )
        }
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val left = size.width * 0.2f
            val right = size.width * 0.8f
            listOf(0.28f, 0.5f, 0.72f).forEach { yFrac ->
                drawLine(MindyColors.MemoryAmber, Offset(left, size.height * yFrac), Offset(right, size.height * yFrac), 2.5.dp.toPx())
            }
            drawCircle(MindyColors.MemoryAmber, 4.dp.toPx(), Offset(size.width * 0.82f, size.height * 0.28f), style = Stroke(1.5.dp.toPx()))
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = MarketRunController(modeId, staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as MarketRunController
        val state by ctrl.uiState.collectAsState()

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            when (state.phase) {
                MarketPhase.STUDY -> {
                    Spacer(Modifier.height(10.dp))
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        ObsidianCard(
                            modifier = Modifier.fillMaxWidth(),
                            cornerRadius = 22.dp,
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .verticalScroll(rememberScrollState())
                                    .padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                GlowPill(
                                    text = if (state.isThreadMode) "DELAYED MEMORY ANCHOR" else "MEMORIZE LIST",
                                    accentColor = MindyColors.HyperAmber,
                                    selected = true,
                                )
                                state.targetList.forEach { item ->
                                    Text(
                                        text = item,
                                        style = MaterialTheme.typography.headlineMedium,
                                        color = MindyColors.TextPrimary,
                                    )
                                }
                                if (state.isThreadMode) {
                                    Text(
                                        text = "Play 1-2 other games, then tap the amber Memory Thread banner in the Library to test delayed recall!",
                                        style = MaterialTheme.typography.bodyMedium,
                                        textAlign = TextAlign.Center,
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        EllipticalContactShadow(width = 240.dp, height = 22.dp)
                    }
                    if (state.isThreadMode) {
                        MindyPrimaryButton(
                            text = "Lock Into Memory Thread",
                            accentColor = MindyColors.HyperAmber,
                            useHyperAmberGradient = true,
                            height = 52.dp,
                            onClick = { ctrl.lockThreadNow() },
                        )
                    } else {
                        Spacer(Modifier.height(12.dp))
                    }
                }

                MarketPhase.SHOPPING, MarketPhase.FEEDBACK -> {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
                    ) {
                        state.aisleItems.chunked(2).forEach { rowItems ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                rowItems.forEach { item ->
                                    val selected = item in state.selectedItems
                                    val isTarget = item in state.targetList
                                    val padAccent = when {
                                        state.phase == MarketPhase.FEEDBACK && isTarget && selected -> MindyColors.LogicEmerald
                                        state.phase == MarketPhase.FEEDBACK && isTarget -> MindyColors.HyperAmber
                                        state.phase == MarketPhase.FEEDBACK && selected -> MindyColors.SignalCoral
                                        selected -> MindyColors.HyperAmber
                                        else -> MindyColors.MetallicSilver.copy(alpha = 0.45f)
                                    }
                                    val isActive = selected || (state.phase == MarketPhase.FEEDBACK && isTarget)
                                    MachinedTouchPad(
                                        accentColor = padAccent,
                                        onClick = { ctrl.toggleAisleItem(item) },
                                        modifier = Modifier.weight(1f),
                                        height = 54.dp,
                                        active = isActive,
                                        cornerRadius = 16.dp,
                                    ) {
                                        Text(
                                            text = item,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (isActive) MindyColors.TextPrimary else MindyColors.TextSecondary,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    MindyPrimaryButton(
                        text = "Checkout (${state.selectedItems.size}/${state.targetList.size})",
                        accentColor = MindyColors.HyperAmber,
                        useHyperAmberGradient = true,
                        height = 52.dp,
                        enabled = state.phase == MarketPhase.SHOPPING,
                        onClick = { ctrl.submitBasket() },
                    )
                }
            }
        }
    }
}
