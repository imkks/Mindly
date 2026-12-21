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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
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
import kotlin.random.Random

private data class SceneItem(val zone: String, val colorName: String, val color: Color, val shapeName: String, val shapeIdx: Int, val count: Int)
private data class SceneQuestion(val prompt: String, val options: List<String>, val answer: String)

private data class SceneUiState(
    val isStudying: Boolean = true,
    val sceneItems: List<SceneItem> = emptyList(),
    val question: SceneQuestion = SceneQuestion("", emptyList(), ""),
    val lastFeedback: String = "",
    val lastCorrect: Boolean? = null,
)

private class SceneRecallController(
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val totalScenes = 3
    private var sceneIdx = 0
    private var questionQueue = ArrayDeque<SceneQuestion>()
    private var startMs = 0L
    private var isPaused = false
    private var finished = false
    private var answeringLocked = false
    private var job: Job? = null
    private val trials = mutableListOf<TrialEvent>()
    private val palette = listOf("Cyan" to MindyColors.SpeedCyan, "Amber" to MindyColors.MemoryAmber, "Violet" to MindyColors.FocusViolet)
    private val shapes = listOf("Orbs", "Triangles", "Diamonds")
    private val zones = listOf("LEFT", "CENTER", "RIGHT")

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(SceneUiState())

    override fun start() {
        sceneIdx = 0
        isPaused = false
        finished = false
        answeringLocked = false
        trials.clear()
        startNextScene()
    }

    override fun pause() {
        isPaused = true
        job?.cancel()
    }

    override fun resume() {
        if (!isPaused || finished) return
        isPaused = false
        if (uiState.value.isStudying) {
            val studyMs = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 6000L, floorMs = 2000L, halfLifeLevels = 5.5f)
            job?.cancel()
            job = scope.launch {
                delay(studyMs)
                if (isPaused || finished) return@launch
                nextQuestion()
            }
        } else if (answeringLocked) {
            answeringLocked = false
            nextQuestion()
        } else {
            startMs = System.currentTimeMillis()
        }
    }

    override fun stop() {
        finished = true
        job?.cancel()
        scope.cancel()
    }

    private fun startNextScene() {
        if (sceneIdx >= totalScenes) {
            finishSession()
            return
        }
        sceneIdx++
        val skill = staircase.effectiveSkillLevel
        val maxCount = DifficultyCurves.bandedInt(skill, floatArrayOf(3.5f, 7.5f), intArrayOf(3, 4, 5))
        val studyMs = DifficultyCurves.asymptoticDecayMs(skill, startMs = 6000L, floorMs = 2000L, halfLifeLevels = 5.5f)
        val items = zones.map { zone ->
            val (cName, cVal) = palette.random()
            val sIdx = Random.nextInt(shapes.size)
            SceneItem(zone, cName, cVal, shapes[sIdx], sIdx, Random.nextInt(1, maxCount + 1))
        }

        // Build non-leaking questions with randomized zone-to-attribute assignment
        val attrs = listOf("color", "count", "shape")
        val allPairs = (0 until 3).flatMap { zIdx -> attrs.map { attr -> zIdx to attr } }.shuffled()
        val zOrder = listOf(0, 1, 2).shuffled()
        val usedPairs = mutableSetOf(
            zOrder[0] to "color",
            zOrder[1] to "count",
            zOrder[2] to "shape",
        )
        val selectedPairs = usedPairs.toMutableList()
        if (skill >= 4.0f) {
            val extra = allPairs.firstOrNull { it !in usedPairs }
            if (extra != null) selectedPairs.add(extra)
        }

        fun buildQuestion(zIdx: Int, attr: String): SceneQuestion {
            val item = items[zIdx]
            return when (attr) {
                "color" -> SceneQuestion(
                    "What COLOR appeared in the ${item.zone} zone?",
                    palette.map { it.first },
                    item.colorName,
                )
                "count" -> {
                    val distractors = (1..maxCount).filter { it != item.count }.shuffled().take(3)
                    val opts = (distractors + item.count).sorted().map { it.toString() }
                    SceneQuestion(
                        "How many objects were in the ${item.zone} zone?",
                        opts,
                        item.count.toString(),
                    )
                }
                else -> SceneQuestion(
                    "What SHAPE appeared in the ${item.zone} zone?",
                    shapes,
                    item.shapeName,
                )
            }
        }

        val qs = selectedPairs.map { (zIdx, attr) -> buildQuestion(zIdx, attr) }
        questionQueue.clear()
        qs.shuffled().forEach { questionQueue.addLast(it) }
        answeringLocked = false
        uiState.value = SceneUiState(isStudying = true, sceneItems = items)
        updateHud("Study scene $sceneIdx/$totalScenes (Left → Center → Right)")

        job?.cancel()
        job = scope.launch {
            delay(studyMs)
            if (isPaused || finished) return@launch
            nextQuestion()
        }
    }

    private fun nextQuestion() {
        if (questionQueue.isEmpty()) {
            startNextScene()
            return
        }
        val q = questionQueue.removeFirst()
        startMs = System.currentTimeMillis()
        answeringLocked = false
        uiState.value = uiState.value.copy(isStudying = false, question = q, lastFeedback = "", lastCorrect = null)
        updateHud("Episodic recall question")
    }

    fun answer(choice: String) {
        if (isPaused || finished || answeringLocked || uiState.value.isStudying) return
        answeringLocked = true
        val state = uiState.value
        val rt = sensory.calibrator.normalizeReactionTime(System.currentTimeMillis() - startMs, baselineLatencyMs)
        val correct = choice == state.question.answer
        if (correct) sensory.onHit() else sensory.onError()
        val tierBefore = staircase.currentTier
        val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 4500L, floorMs = 1500L, halfLifeLevels = 6.0f)
        staircase.recordTrial(correct, reactionTimeMs = rt, targetRtMs = targetRt)
        trials.add(TrialEvent(isCorrect = correct, reactionTimeMs = rt, difficultyTier = tierBefore))
        uiState.value = state.copy(
            lastCorrect = correct,
            lastFeedback = if (correct) "Exact recall!" else "It was ${state.question.answer}",
        )
        updateHud(if (correct) "Exact recall!" else "It was ${state.question.answer}")
        job?.cancel()
        job = scope.launch {
            delay(480L)
            if (isPaused || finished) return@launch
            nextQuestion()
        }
    }

    private fun updateHud(hint: String) {
        _hudState.value = GameHudState(
            progressLabel = "Scene $sceneIdx / $totalScenes",
            progressFraction = ((sceneIdx - 1).toFloat() / totalScenes.toFloat()).coerceIn(0f, 1f),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
            statusHint = hint,
        )
    }

    private fun finishSession() {
        finished = true
        _summary.value = GameSummary(
            gameId = GameId.SCENE_RECALL,
            modeLabel = "3-Zone Micro-Scenes",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = trials.toList(),
            customMetricLabel = "Details Recalled",
            customMetricValue = "${trials.count { it.isCorrect }} / ${trials.size}",
        )
    }
}

class SceneRecallPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.SCENE_RECALL
    override val title = "Scene Recall"
    override val category = CognitiveCategory.MEMORY
    override val accentColor = MindyColors.MemoryAmber
    override val instructionSummary =
        "Study the 3-zone minimalist scene (color, shape, count) briefly — then answer rapid episodic recall questions from memory."
    override val modes = listOf(
        GameModeOption("episodic", "3-Zone Micro-Scenes", "Randomized colors, counts, and placements every run."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val studySec = DifficultyCurves.asymptoticDecayMs(skillLevel, 6000L, 2000L, 5.5f) / 1000f
        val qCount = if (skillLevel >= 4.0f) 4 else 3
        val maxObjs = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(3.5f, 7.5f), intArrayOf(3, 4, 5))
        return listOf(
            ParameterStat("Study window", String.format(Locale.US, "%.1fs", studySec)),
            ParameterStat("Queries/scene", "$qCount"),
            ParameterStat("Max objects", "$maxObjs"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            drawCircle(MindyColors.SpeedCyan, 5.dp.toPx(), Offset(size.width * 0.2f, size.height * 0.5f))
            drawCircle(MindyColors.MemoryAmber, 7.dp.toPx(), Offset(size.width * 0.5f, size.height * 0.5f))
            drawCircle(MindyColors.FocusViolet, 5.dp.toPx(), Offset(size.width * 0.8f, size.height * 0.5f))
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = SceneRecallController(staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as SceneRecallController
        val state by ctrl.uiState.collectAsState()

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            if (state.isStudying) {
                GlowPill("MEMORIZE LEFT • CENTER • RIGHT", MindyColors.HyperAmber, selected = true)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        state.sceneItems.forEach { item ->
                            ObsidianCard(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(220.dp),
                                cornerRadius = 22.dp,
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize().padding(12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text(item.zone, style = MaterialTheme.typography.labelSmall, color = MindyColors.TextMuted)
                                    val shapeH = if (item.count >= 5) 22.dp else 28.dp
                                    val shapeGap = if (item.count >= 5) 6.dp else 10.dp
                                    Column(verticalArrangement = Arrangement.spacedBy(shapeGap), horizontalAlignment = Alignment.CenterHorizontally) {
                                        repeat(item.count) {
                                            Canvas(modifier = Modifier.height(shapeH).fillMaxWidth(0.55f)) {
                                                val w = size.width; val h = size.height
                                                when (item.shapeIdx) {
                                                    0 -> drawCircle(item.color, size.minDimension * 0.45f)
                                                    1 -> {
                                                        val p = Path().apply {
                                                            moveTo(w / 2f, 0f); lineTo(w * 0.9f, h); lineTo(w * 0.1f, h); close()
                                                        }
                                                        drawPath(p, item.color)
                                                    }
                                                    else -> {
                                                        val p = Path().apply {
                                                            moveTo(w / 2f, 0f); lineTo(w * 0.9f, h / 2f); lineTo(w / 2f, h); lineTo(w * 0.1f, h / 2f); close()
                                                        }
                                                        drawPath(p, item.color)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    Spacer(Modifier.height(4.dp))
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    EllipticalContactShadow(width = 240.dp, height = 22.dp)
                }
                Spacer(Modifier.height(8.dp))
            } else {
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
                                .padding(horizontal = 20.dp, vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = state.question.prompt,
                                style = MaterialTheme.typography.headlineMedium,
                                color = MindyColors.TextPrimary,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    EllipticalContactShadow(width = 220.dp, height = 20.dp)
                }
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    state.question.options.forEach { opt ->
                        MachinedTouchPad(
                            accentColor = MindyColors.HyperAmber,
                            onClick = { ctrl.answer(opt) },
                            modifier = Modifier.fillMaxWidth(),
                            height = 64.dp,
                            cornerRadius = 20.dp,
                        ) {
                            Text(opt, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MindyColors.TextPrimary)
                        }
                    }
                }
                Text(
                    state.lastFeedback,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (state.lastCorrect == true) MindyColors.LogicEmerald else MindyColors.SignalCoral,
                )
            }
        }
    }
}
