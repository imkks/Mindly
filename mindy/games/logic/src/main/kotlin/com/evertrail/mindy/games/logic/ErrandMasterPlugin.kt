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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.evertrail.mindy.core.designsystem.GlowPill
import com.evertrail.mindy.core.designsystem.MachinedTouchPad
import com.evertrail.mindy.core.designsystem.MindyColors
import com.evertrail.mindy.core.designsystem.MindyGlassButton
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
import javax.inject.Inject
import kotlin.math.roundToInt

private data class ErrandStop(
    val id: String,
    val title: String,
    val ruleText: String,
    val requiresId: String? = null,
    val maxStep: Int = 4, // 1-based deadline
)

private data class ErrandUiState(
    val stops: List<ErrandStop> = emptyList(),
    val queue: List<String> = emptyList(),
    val statusNote: String = "",
    val locked: Boolean = false,
)

private class ErrandMasterController(
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val scenarios = listOf(
        listOf(
            ErrandStop("atm", "ATM", "No restriction"),
            ErrandStop("market", "Market", "Requires ATM first", requiresId = "atm"),
            ErrandStop("bakery", "Bakery", "Closes after Step 2", maxStep = 2),
            ErrandStop("locker", "Parcel Locker", "Requires Market first", requiresId = "market"),
        ),
        listOf(
            ErrandStop("bank", "Bank", "Closes after Step 2", maxStep = 2),
            ErrandStop("pharmacy", "Pharmacy", "Requires Clinic first", requiresId = "clinic"),
            ErrandStop("clinic", "Clinic", "Closes after Step 3", maxStep = 3),
            ErrandStop("post", "Post Office", "Requires Bank first", requiresId = "bank"),
        ),
        listOf(
            ErrandStop("fuel", "Fuel Station", "Closes after Step 2", maxStep = 2),
            ErrandStop("keys", "Hardware", "No restriction"),
            ErrandStop("office", "Print Shop", "Requires Hardware first", requiresId = "keys"),
            ErrandStop("courier", "Courier", "Requires Print Shop first", requiresId = "office"),
        ),
        listOf(
            ErrandStop("vet", "Vet Desk", "Closes after Step 1", maxStep = 1),
            ErrandStop("atm", "ATM", "Closes after Step 2", maxStep = 2),
            ErrandStop("grocery", "Grocery", "Requires ATM first", requiresId = "atm"),
            ErrandStop("cafe", "Roastery", "No restriction"),
        ),
        listOf(
            ErrandStop("id", "Badge Desk", "Closes after Step 1", maxStep = 1),
            ErrandStop("lab", "Lab Pickup", "Requires Badge Desk first", requiresId = "id"),
            ErrandStop("dry", "Dry Cleaner", "Closes after Step 3", maxStep = 3),
            ErrandStop("drop", "Drop Box", "Requires Lab Pickup first", requiresId = "lab"),
        ),
    )
    private val starterScenarios = listOf(
        listOf(
            ErrandStop("atm", "ATM", "No restriction"),
            ErrandStop("market", "Market", "Requires ATM first", requiresId = "atm"),
            ErrandStop("bakery", "Bakery", "Closes after Step 2", maxStep = 2),
        ),
        listOf(
            ErrandStop("bank", "Bank", "Closes after Step 1", maxStep = 1),
            ErrandStop("post", "Post Office", "Requires Bank first", requiresId = "bank"),
            ErrandStop("cafe", "Cafe", "No restriction"),
        ),
        listOf(
            ErrandStop("keys", "Hardware", "Closes after Step 2", maxStep = 2),
            ErrandStop("office", "Print Shop", "Requires Hardware first", requiresId = "keys"),
            ErrandStop("drop", "Drop Box", "No restriction"),
        ),
    )
    private val advancedScenarios = listOf(
        listOf(
            ErrandStop("id", "Badge Desk", "Closes after Step 1", maxStep = 1),
            ErrandStop("atm", "ATM", "Closes after Step 2", maxStep = 2),
            ErrandStop("lab", "Lab Pickup", "Requires Badge Desk first", requiresId = "id", maxStep = 3),
            ErrandStop("market", "Market", "Requires ATM first", requiresId = "atm", maxStep = 4),
            ErrandStop("locker", "Parcel Locker", "Requires Market first", requiresId = "market"),
        ),
        listOf(
            ErrandStop("clinic", "Clinic", "Closes after Step 2", maxStep = 2),
            ErrandStop("bank", "Bank", "Closes after Step 1", maxStep = 1),
            ErrandStop("pharmacy", "Pharmacy", "Requires Clinic first", requiresId = "clinic", maxStep = 4),
            ErrandStop("post", "Post Office", "Requires Bank first", requiresId = "bank", maxStep = 3),
            ErrandStop("courier", "Courier", "Requires Pharmacy first", requiresId = "pharmacy"),
        ),
    )
    private var activeScenarios: List<List<ErrandStop>> = scenarios
    private var idx = 0
    private var startMs = 0L
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(ErrandUiState())

    override fun start() {
        idx = 0
        trials.clear()
        val skill = staircase.skillLevel
        activeScenarios = when {
            skill < 2.4f -> starterScenarios + scenarios.take(2)
            skill < 6.0f -> scenarios.shuffled()
            else -> (advancedScenarios + scenarios.shuffled().take(3)).shuffled()
        }
        loadScenario()
    }

    override fun pause() {}
    override fun resume() { startMs = System.currentTimeMillis() }
    override fun stop() { scope.cancel() }

    private fun loadScenario() {
        if (idx >= activeScenarios.size) {
            finishSession()
            return
        }
        val stops = activeScenarios[idx]
        startMs = System.currentTimeMillis()
        uiState.value = ErrandUiState(
            stops = stops.shuffled(),
            queue = emptyList(),
            statusNote = "Tap stops in valid execution order (1 → ${stops.size})",
        )
        updateHud("Schedule ${idx + 1} / ${activeScenarios.size}")
    }

    fun selectStop(stop: ErrandStop) {
        val state = uiState.value
        if (state.locked || stop.id in state.queue) return
        val nextStep = state.queue.size + 1

        val nextQueue = state.queue + stop.id
        sensory.haptics.hit()
        uiState.value = state.copy(queue = nextQueue)

        if (nextQueue.size == state.stops.size) {
            // Validate all deadlines & prerequisites
            val byId = state.stops.associateBy { it.id }
            var violated: String? = null
            nextQueue.forEachIndexed { pos, id ->
                val s = byId.getValue(id)
                val step = pos + 1
                if (step > s.maxStep && violated == null) {
                    violated = "${s.title} missed its Step ${s.maxStep} deadline!"
                }
                if (s.requiresId != null && nextQueue.indexOf(s.requiresId) > pos && violated == null) {
                    violated = "${s.title} needed ${byId[s.requiresId]?.title} first!"
                }
            }
            val ok = violated == null
            val rt = sensory.calibrator.normalizeReactionTime(System.currentTimeMillis() - startMs, baselineLatencyMs)
            if (ok) sensory.onHit() else sensory.onError()
            val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 13000L, floorMs = 4200L, halfLifeLevels = 5.5f)
            staircase.recordTrial(ok, reactionTimeMs = rt, targetRtMs = targetRt, weight = 1.4f)
            trials.add(TrialEvent(isCorrect = ok, reactionTimeMs = rt, difficultyTier = staircase.currentTier))
            uiState.value = state.copy(
                queue = nextQueue,
                locked = true,
                statusNote = if (ok) "All constraints satisfied!" else violated ?: "Constraint conflict",
            )
            scope.launch {
                delay(1150L)
                idx++
                loadScenario()
            }
        } else {
            uiState.value = uiState.value.copy(statusNote = "Scheduled Step $nextStep: ${stop.title}")
        }
    }

    fun resetQueue() {
        if (uiState.value.locked) return
        sensory.haptics.rhythmPulse()
        uiState.value = uiState.value.copy(queue = emptyList(), statusNote = "Queue cleared — pick Step 1")
    }

    private fun updateHud(hint: String) {
        _hudState.value = GameHudState(
            progressLabel = "Plan ${idx + 1} / ${activeScenarios.size}",
            progressFraction = idx.toFloat() / activeScenarios.size.toFloat().coerceAtLeast(1f),
            currentTier = staircase.currentTier,
            accuracyPercent = (staircase.overallAccuracy * 100f).roundToInt(),
            statusHint = hint,
        )
    }

    private fun finishSession() {
        _summary.value = GameSummary(
            gameId = GameId.ERRAND_MASTER,
            modeLabel = "Constraint Scheduling",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            trials = trials.toList(),
            customMetricLabel = "Valid Schedules",
            customMetricValue = "${trials.count { it.isCorrect }} / ${activeScenarios.size}",
        )
    }
}

class ErrandMasterPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.ERRAND_MASTER
    override val title = "Errand Master"
    override val category = CognitiveCategory.LOGIC
    override val accentColor = MindyColors.LogicEmerald
    override val instructionSummary =
        "Queue all 4 errands in exact valid order respecting both closing deadlines and prerequisites (Multiple Errands Test)."
    override val modes = listOf(
        GameModeOption("met", "Multiple Errands", "Executive constraint-satisfaction scheduling."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val stops = when {
            skillLevel < 2.4f -> "3–4 stops"
            skillLevel < 6.0f -> "4 stops"
            else -> "4–5 stops"
        }
        val paceSec = DifficultyCurves.asymptoticDecayMs(skillLevel, 13000L, 4200L, 5.5f) / 1000f
        return listOf(
            ParameterStat("Errands", stops),
            ParameterStat("Target pace", "${"%.1f".format(paceSec)}s"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val pts = listOf(
                Offset(size.width * 0.2f, size.height * 0.25f),
                Offset(size.width * 0.78f, size.height * 0.35f),
                Offset(size.width * 0.38f, size.height * 0.76f),
            )
            drawLine(MindyColors.LogicEmerald.copy(alpha = 0.6f), pts[0], pts[1], 2.dp.toPx())
            drawLine(MindyColors.LogicEmerald.copy(alpha = 0.6f), pts[1], pts[2], 2.dp.toPx())
            pts.forEach { drawCircle(MindyColors.LogicEmerald, 4.5.dp.toPx(), it) }
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = ErrandMasterController(staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as ErrandMasterController
        val state by ctrl.uiState.collectAsState()

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                state.stops.forEach { stop ->
                    val orderIdx = state.queue.indexOf(stop.id)
                    val scheduled = orderIdx >= 0
                    MachinedTouchPad(
                        accentColor = if (scheduled) MindyColors.LogicEmerald else MindyColors.MetallicSilver,
                        onClick = { if (!scheduled) ctrl.selectStop(stop) },
                        modifier = Modifier.fillMaxWidth(),
                        height = 80.dp,
                        active = scheduled,
                        enabled = !state.locked,
                        cornerRadius = 16.dp,
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(stop.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = MindyColors.TextPrimary)
                                Text(
                                    stop.ruleText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (stop.maxStep < 4) MindyColors.HyperAmber else MindyColors.TextSecondary,
                                )
                            }
                            if (scheduled) {
                                GlowPill("STEP ${orderIdx + 1}", MindyColors.LogicEmerald, selected = true)
                            }
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = state.statusNote,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MindyColors.TextPrimary,
                )
                MindyGlassButton(
                    text = "Clear Order",
                    textColor = if (state.locked) MindyColors.TextMuted else MindyColors.TextPrimary,
                    height = 50.dp,
                    onClick = { if (!state.locked) ctrl.resetQueue() },
                )
                Spacer(Modifier.height(2.dp))
            }
        }
    }
}
