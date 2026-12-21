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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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

private data class DrmCluster(val words: List<String>, val lures: List<String>, val foils: List<String>)
private data class DrmProbe(val word: String, val actuallySeen: Boolean, val isLure: Boolean)

private enum class GapPhase { STUDY, TEST }

private data class PerceptionGapUiState(
    val phase: GapPhase = GapPhase.STUDY,
    val studyWords: List<String> = emptyList(),
    val currentProbe: DrmProbe = DrmProbe("", false, false),
    val lastFeedback: String = "",
    val lastCorrect: Boolean? = null,
    val isLocked: Boolean = false,
)

private class PerceptionGapController(
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val clusterBank = listOf(
        DrmCluster(listOf("Bed", "Rest", "Awake", "Tired", "Dream", "Blanket", "Pillow", "Snore"), listOf("Sleep", "Nap"), listOf("Hammer", "Quartz")),
        DrmCluster(listOf("Nurse", "Sick", "Medicine", "Clinic", "Patient", "Ward", "Stethoscope", "Bandage"), listOf("Doctor", "Hospital"), listOf("Volcano", "Violin")),
        DrmCluster(listOf("Note", "Sound", "Piano", "Sing", "Melody", "Concert", "Chorus", "Rhythm"), listOf("Music", "Song"), listOf("Kettle", "Compass")),
        DrmCluster(listOf("Sugar", "Bitter", "Candy", "Honey", "Tart", "Chocolate", "Pie", "Taste"), listOf("Sweet", "Dessert"), listOf("Anchor", "Stapler")),
        DrmCluster(listOf("Table", "Sit", "Legs", "Seat", "Couch", "Desk", "Wood", "Cushion"), listOf("Chair", "Stool"), listOf("Glacier", "Telescope")),
        DrmCluster(listOf("Frost", "Chilly", "Ice", "Winter", "Snow", "Freeze", "Shiver", "Arctic"), listOf("Cold", "Glove"), listOf("Cactus", "Flute")),
        DrmCluster(listOf("Sour", "Citrus", "Zest", "Juice", "Peel", "Tart", "Lime", "Yellow"), listOf("Lemon", "Orange"), listOf("Wrench", "Velvet")),
        DrmCluster(listOf("Door", "Glass", "Pane", "Shade", "Ledge", "Sill", "Frame", "Curtain"), listOf("Window", "Blinds"), listOf("Trombone", "Marble")),
        DrmCluster(listOf("Thread", "Pin", "Eye", "Sewing", "Sharp", "Point", "Thimble", "Cloth"), listOf("Needle", "Stitch"), listOf("Comet", "Paddle")),
        DrmCluster(listOf("Hill", "Valley", "Climb", "Summit", "Peak", "Ridge", "Slope", "Alpine"), listOf("Mountain", "Cliff"), listOf("Toaster", "Ribbons")),
        DrmCluster(listOf("Stream", "Brook", "Current", "Bridge", "Bank", "Flow", "Tide", "Kayak"), listOf("River", "Water"), listOf("Lantern", "Crayon")),
        DrmCluster(listOf("Crust", "Slice", "Toast", "Flour", "Bake", "Loaf", "Butter", "Yeast"), listOf("Bread", "Oven"), listOf("Helmet", "Prism")),
        DrmCluster(listOf("Trunk", "Branch", "Leaf", "Bark", "Root", "Acorn", "Forest", "Shade"), listOf("Tree", "Oak"), listOf("Zipper", "Magnet")),
        DrmCluster(listOf("Engine", "Wheel", "Road", "Brake", "Tire", "Gear", "Sedan", "Highway"), listOf("Car", "Drive"), listOf("Orchid", "Feather")),
        DrmCluster(listOf("Page", "Chapter", "Plot", "Author", "Library", "Novel", "Cover", "Shelf"), listOf("Book", "Read"), listOf("Pebble", "Whistle")),
        DrmCluster(listOf("Bark", "Leash", "Paw", "Fetch", "Tail", "Puppy", "Kennel", "Collar"), listOf("Dog", "Hound"), listOf("Marble", "Sponge")),
        DrmCluster(listOf("Cloud", "Thunder", "Storm", "Puddle", "Umbrella", "Drizzle", "Splash", "Fog"), listOf("Rain", "Wet"), listOf("Button", "Chalk")),
        DrmCluster(listOf("Ticket", "Runway", "Wing", "Pilot", "Cabin", "Luggage", "Takeoff", "Jet"), listOf("Plane", "Airport"), listOf("Turnip", "Locket")),
    )
    private var activeClusters = emptyList<DrmCluster>()
    private var clusterIdx = 0
    private var probeQueue = ArrayDeque<DrmProbe>()
    private var probeStartMs = 0L
    private var pauseStartMs = 0L
    private var pausedAccumMs = 0L
    private var isPaused = false
    private var finished = false
    private var lureHits = 0
    private var lureTotal = 0
    private var job: Job? = null
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(PerceptionGapUiState())

    override fun start() {
        activeClusters = clusterBank.shuffled().take(3)
        clusterIdx = 0
        lureHits = 0
        lureTotal = 0
        isPaused = false
        finished = false
        pauseStartMs = 0L
        pausedAccumMs = 0L
        trials.clear()
        startCluster()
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
            uiState.value.phase == GapPhase.STUDY -> startCluster()
            uiState.value.isLocked -> nextProbe()
            else -> pausedAccumMs += delta
        }
    }

    override fun stop() {
        finished = true
        job?.cancel()
        scope.cancel()
    }

    private fun startCluster() {
        if (isPaused || finished) return
        if (clusterIdx >= activeClusters.size) {
            finishSession()
            return
        }
        val skill = staircase.effectiveSkillLevel
        val wordCount = DifficultyCurves.bandedInt(skill, floatArrayOf(2.5f, 5.0f, 7.5f), intArrayOf(5, 6, 7, 8))
        val studyMs = DifficultyCurves.asymptoticDecayMs(skill, startMs = 5800L, floorMs = 2100L, halfLifeLevels = 5.5f)
        val cluster = activeClusters[clusterIdx]
        val activeWords = cluster.words.take(wordCount)
        val seenSamples = activeWords.shuffled().take(2).map { DrmProbe(it, actuallySeen = true, isLure = false) }
        val lureCount = if (skill < 2.2f) 1 else cluster.lures.size
        val lureSamples = cluster.lures.take(lureCount).map { DrmProbe(it, actuallySeen = false, isLure = true) }
        val foilSamples = cluster.foils.map { DrmProbe(it, actuallySeen = false, isLure = false) }
        probeQueue.clear()
        (seenSamples + lureSamples + foilSamples).shuffled().forEach { probeQueue.addLast(it) }

        uiState.value = PerceptionGapUiState(phase = GapPhase.STUDY, studyWords = activeWords)
        updateHud("Study cluster ${clusterIdx + 1}/${activeClusters.size} carefully…")

        job?.cancel()
        job = scope.launch {
            delay(studyMs)
            if (isPaused || finished) return@launch
            nextProbe()
        }
    }

    private fun nextProbe() {
        if (isPaused || finished) return
        if (probeQueue.isEmpty()) {
            clusterIdx++
            startCluster()
            return
        }
        val probe = probeQueue.removeFirst()
        pausedAccumMs = 0L
        probeStartMs = System.currentTimeMillis()
        uiState.value = uiState.value.copy(phase = GapPhase.TEST, currentProbe = probe, isLocked = false, lastFeedback = "", lastCorrect = null)
        updateHud("Was this EXACT word in the list?")
    }

    fun respond(userSaysSeen: Boolean) {
        val state = uiState.value
        if (state.phase != GapPhase.TEST || state.isLocked || isPaused || finished) return
        val probe = state.currentProbe
        val rawRt = (System.currentTimeMillis() - probeStartMs - pausedAccumMs).coerceAtLeast(100L)
        val rt = sensory.calibrator.normalizeReactionTime(rawRt, baselineLatencyMs)
        val correct = userSaysSeen == probe.actuallySeen

        if (probe.isLure) {
            lureTotal++
            if (correct) lureHits++
        }
        if (correct) sensory.onHit() else sensory.onError()
        val preTier = staircase.currentTier
        val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 3600L, floorMs = 1100L, halfLifeLevels = 6.0f)
        staircase.recordTrial(correct, reactionTimeMs = rt, targetRtMs = targetRt)
        trials.add(TrialEvent(isCorrect = correct, reactionTimeMs = rt, isLureTrial = probe.isLure, difficultyTier = preTier))

        val msg = when {
            correct && probe.isLure -> "Caught mirage lure '${probe.word}'!"
            !correct && probe.isLure -> "False memory! '${probe.word}' was absent"
            correct -> "Accurate source check"
            else -> "Recall mismatch"
        }
        uiState.value = state.copy(lastFeedback = msg, lastCorrect = correct, isLocked = true)
        updateHud(msg)
        job?.cancel()
        job = scope.launch {
            delay(450L)
            if (isPaused || finished) return@launch
            nextProbe()
        }
    }

    private fun updateHud(hint: String) {
        val total = activeClusters.size.coerceAtLeast(1)
        _hudState.value = GameHudState(
            progressLabel = "Cluster ${(clusterIdx + 1).coerceAtMost(total)} / $total",
            progressFraction = clusterIdx.toFloat() / total.toFloat(),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
            statusHint = hint,
        )
    }

    private fun finishSession() {
        finished = true
        val lurePct = if (lureTotal == 0) 0 else ((lureHits.toFloat() / lureTotal) * 100f).roundToInt()
        _summary.value = GameSummary(
            gameId = GameId.PERCEPTION_GAP,
            modeLabel = "DRM False-Memory Defense",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = trials.toList(),
            customMetricLabel = "Lure Rejection Rate",
            customMetricValue = "$lurePct% ($lureHits/$lureTotal)",
        )
    }
}

class PerceptionGapPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.PERCEPTION_GAP
    override val title = "Perception Gap"
    override val category = CognitiveCategory.MEMORY
    override val accentColor = MindyColors.MemoryAmber
    override val instructionSummary =
        "Study the related word cluster closely. Then separate words ACTUALLY present from clever schema-baiting mirages your brain automatically invents!"
    override val modes = listOf(
        GameModeOption("drm", "DRM False-Memory Defense", "Trains prefrontal reality & source monitoring."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val words = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(2.5f, 5.0f, 7.5f), intArrayOf(5, 6, 7, 8))
        val studySec = DifficultyCurves.asymptoticDecayMs(skillLevel, 5800L, 2100L, 5.5f) / 1000f
        return listOf(
            ParameterStat("Word cluster", "$words words"),
            ParameterStat("Study window", "${String.format(Locale.US, "%.1f", studySec)}s"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val c = Offset(size.width / 2f, size.height / 2f)
            drawCircle(MindyColors.MemoryAmber, size.minDimension * 0.34f, c, style = Stroke(2.dp.toPx()))
            drawCircle(MindyColors.SignalCoral.copy(alpha = 0.7f), size.minDimension * 0.18f, Offset(c.x + 6.dp.toPx(), c.y), style = Stroke(1.5.dp.toPx()))
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = PerceptionGapController(staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as PerceptionGapController
        val state by ctrl.uiState.collectAsState()

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            if (state.phase == GapPhase.STUDY) {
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
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            GlowPill("STUDY EXACT WORDS", MindyColors.HyperAmber, selected = true)
                            state.studyWords.chunked(2).forEach { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceEvenly,
                                ) {
                                    pair.forEach { word ->
                                        Text(word, style = MaterialTheme.typography.titleLarge, color = MindyColors.TextPrimary)
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    EllipticalContactShadow(width = 240.dp, height = 22.dp)
                }
                Spacer(Modifier.height(12.dp))
            } else {
                Spacer(Modifier.height(8.dp))
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    ObsidianCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp),
                        cornerRadius = 22.dp,
                        borderColor = when (state.lastCorrect) {
                            true -> MindyColors.LogicEmerald.copy(alpha = 0.65f)
                            false -> MindyColors.SignalCoral.copy(alpha = 0.7f)
                            null -> MindyColors.Hairline
                        },
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Text(
                                text = state.currentProbe.word.uppercase(),
                                fontSize = 40.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = MindyColors.TextPrimary,
                            )
                            if (state.lastFeedback.isNotBlank()) {
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = state.lastFeedback,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (state.lastCorrect == true) MindyColors.LogicEmerald else MindyColors.SignalCoral,
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    EllipticalContactShadow(width = 240.dp, height = 22.dp)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    MachinedTouchPad(
                        accentColor = MindyColors.SignalCoral,
                        onClick = { ctrl.respond(userSaysSeen = false) },
                        modifier = Modifier.weight(1f),
                        height = 72.dp,
                        enabled = !state.isLocked,
                        cornerRadius = 20.dp,
                    ) {
                        Text("MIRAGE (ABSENT)", fontWeight = FontWeight.Bold, color = MindyColors.SignalCoral)
                    }
                    MachinedTouchPad(
                        accentColor = MindyColors.HyperAmber,
                        onClick = { ctrl.respond(userSaysSeen = true) },
                        modifier = Modifier.weight(1f),
                        height = 72.dp,
                        enabled = !state.isLocked,
                        cornerRadius = 20.dp,
                    ) {
                        Text("ACTUALLY SEEN", fontWeight = FontWeight.Bold, color = MindyColors.HyperGold)
                    }
                }
            }
        }
    }
}
