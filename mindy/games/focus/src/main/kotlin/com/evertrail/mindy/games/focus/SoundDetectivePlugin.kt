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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import com.evertrail.mindy.core.designsystem.GlowPill
import com.evertrail.mindy.core.designsystem.MachinedTouchPad
import com.evertrail.mindy.core.designsystem.MindyColors
import com.evertrail.mindy.core.designsystem.MindyPrimaryButton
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

private data class PitchContour(val notes: List<Int>, val label: String)

private data class SoundUiState(
    val target: PitchContour = PitchContour(listOf(1, 5, 8), "Low → Mid → High"),
    val options: List<PitchContour> = emptyList(),
    val isPlaying: Boolean = false,
    val lastFeedback: String = "",
    val lastCorrect: Boolean? = null,
)

private class SoundDetectiveController(
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val palette = listOf(
        PitchContour(listOf(1, 4, 8), "Rising"),
        PitchContour(listOf(8, 4, 1), "Falling"),
        PitchContour(listOf(1, 8, 2), "Peak"),
        PitchContour(listOf(8, 1, 7), "Valley"),
        PitchContour(listOf(4, 4, 8), "Step Up"),
        PitchContour(listOf(5, 5, 1), "Step Down"),
    )
    private val totalTrials = 10
    private var currentTrial = 0
    private var startMs = 0L
    private var playJob: Job? = null
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(SoundUiState())

    override fun start() {
        currentTrial = 0
        trials.clear()
        nextTrial()
    }

    override fun pause() { playJob?.cancel() }
    override fun resume() { startMs = System.currentTimeMillis() }
    override fun stop() { playJob?.cancel(); scope.cancel() }

    private fun nextTrial() {
        if (currentTrial >= totalTrials) {
            finishSession()
            return
        }
        currentTrial++
        val skill = staircase.effectiveSkillLevel
        val optionCount = DifficultyCurves.bandedInt(skill, floatArrayOf(2.5f, 6.0f), intArrayOf(3, 4, 5)).coerceAtMost(palette.size)
        val target = palette.random()
        val opts = (listOf(target) + palette.filter { it != target }.shuffled().take(optionCount - 1)).shuffled()
        startMs = System.currentTimeMillis()
        uiState.value = uiState.value.copy(target = target, options = opts)
        updateHud("Listen to the 3-note contour amid background ticks")
        replayAudio()
    }

    fun replayAudio() {
        val target = uiState.value.target
        val skill = staircase.effectiveSkillLevel
        val noteGapMs = DifficultyCurves.asymptoticDecayMs(skill, startMs = 260L, floorMs = 95L, halfLifeLevels = 5.5f)
        val distractorHits = DifficultyCurves.bandedInt(skill, floatArrayOf(2.0f, 4.5f, 7.5f), intArrayOf(0, 1, 2, 3))
        playJob?.cancel()
        playJob = scope.launch {
            uiState.value = uiState.value.copy(isPlaying = true)
            for (note in target.notes) {
                sensory.audio.playTone(note)
                delay(noteGapMs)
                repeat(distractorHits) {
                    sensory.audio.playHit()
                    delay((noteGapMs / (distractorHits + 1)).coerceAtLeast(45L))
                }
                delay(noteGapMs)
            }
            uiState.value = uiState.value.copy(isPlaying = false)
        }
    }

    fun choose(contour: PitchContour) {
        val state = uiState.value
        val rt = sensory.calibrator.normalizeReactionTime(System.currentTimeMillis() - startMs, baselineLatencyMs)
        val correct = contour == state.target
        if (correct) sensory.onHit() else sensory.onError()
        val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 4200L, floorMs = 1600L, halfLifeLevels = 6.0f)
        staircase.recordTrial(correct, reactionTimeMs = rt, targetRtMs = targetRt)
        trials.add(TrialEvent(isCorrect = correct, reactionTimeMs = rt, difficultyTier = staircase.currentTier))
        uiState.value = state.copy(
            lastCorrect = correct,
            lastFeedback = if (correct) "Matched ${state.target.label}!" else "That was ${state.target.label}",
        )
        nextTrial()
    }

    private fun updateHud(hint: String) {
        _hudState.value = GameHudState(
            progressLabel = "Clip $currentTrial / $totalTrials",
            progressFraction = (currentTrial - 1).coerceAtLeast(0).toFloat() / totalTrials.toFloat(),
            currentTier = staircase.currentTier,
            accuracyPercent = (staircase.overallAccuracy * 100f).roundToInt(),
            statusHint = hint,
        )
    }

    private fun finishSession() {
        _summary.value = GameSummary(
            gameId = GameId.SOUND_DETECTIVE,
            modeLabel = "Auditory Contour",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            trials = trials.toList(),
            customMetricLabel = "Acoustic Matches",
            customMetricValue = "${trials.count { it.isCorrect }} / $totalTrials",
        )
    }
}

class SoundDetectivePlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.SOUND_DETECTIVE
    override val title = "Sound Detective"
    override val category = CognitiveCategory.FOCUS
    override val accentColor = MindyColors.FocusViolet
    override val instructionSummary =
        "Listen carefully to the 3-note melodic contour (sound on!) amid competing distractor ticks, then select the matching visual pitch pattern."
    override val modes = listOf(
        GameModeOption("contour", "Cocktail-Party Contour", "Pentatonic tones layered over distractor clicks."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val gap = DifficultyCurves.asymptoticDecayMs(skillLevel, 260L, 95L, 5.5f)
        val noise = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(2.0f, 4.5f, 7.5f), intArrayOf(0, 1, 2, 3))
        val choices = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(2.5f, 6.0f), intArrayOf(3, 4, 5))
        return listOf(
            ParameterStat("Note pace", "$gap ms"),
            ParameterStat("Noise clicks", "$noise/note"),
            ParameterStat("Choices", "$choices"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            listOf(0.35f, 0.72f, 0.5f, 0.85f).forEachIndexed { i, h ->
                val x = size.width * (0.18f + i * 0.22f)
                drawLine(MindyColors.FocusViolet, Offset(x, size.height * (1f - h) * 0.5f + 4f), Offset(x, size.height * (0.5f + h * 0.42f)), 3.dp.toPx(), cap = StrokeCap.Round)
            }
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = SoundDetectiveController(staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as SoundDetectiveController
        val state by ctrl.uiState.collectAsState()

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                GlowPill(if (state.isPlaying) "PLAYING AUDIO…" else "TAP REPLAY TO LISTEN", MindyColors.FocusViolet, selected = state.isPlaying)
                MindyPrimaryButton(
                    text = "Replay Sound Motif",
                    accentColor = MindyColors.FocusViolet,
                    useHyperAmberGradient = true,
                    height = 50.dp,
                    onClick = { ctrl.replayAudio() },
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                state.options.chunked(2).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        pair.forEach { contour ->
                            MachinedTouchPad(
                                accentColor = MindyColors.FocusViolet,
                                onClick = { ctrl.choose(contour) },
                                modifier = Modifier.weight(1f),
                                height = 112.dp,
                                cornerRadius = 16.dp,
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxSize().padding(14.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Canvas(modifier = Modifier.fillMaxWidth().height(52.dp)) {
                                        val pts = contour.notes.mapIndexed { i, note ->
                                            Offset(size.width * (0.14f + i * 0.36f), size.height * (1f - (note / 9f)))
                                        }
                                        for (i in 0 until pts.size - 1) {
                                            drawLine(MindyColors.FocusViolet, pts[i], pts[i + 1], 3.dp.toPx(), cap = StrokeCap.Round)
                                        }
                                        pts.forEach { drawCircle(MindyColors.TextPrimary, 5.dp.toPx(), it) }
                                    }
                                    Text(contour.label, style = MaterialTheme.typography.labelMedium, color = MindyColors.TextSecondary)
                                }
                            }
                        }
                    }
                }
            }

            Text(
                text = state.lastFeedback,
                style = MaterialTheme.typography.bodyMedium,
                color = if (state.lastCorrect == true) MindyColors.LogicEmerald else MindyColors.SignalCoral,
            )
            Spacer(Modifier.height(2.dp))
        }
    }
}
