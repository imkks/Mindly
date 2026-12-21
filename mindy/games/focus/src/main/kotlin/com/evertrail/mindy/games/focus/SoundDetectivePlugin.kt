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
    private val basePalette = listOf(
        PitchContour(listOf(1, 4, 8), "Rising"),
        PitchContour(listOf(8, 4, 1), "Falling"),
        PitchContour(listOf(1, 8, 2), "Peak"),
        PitchContour(listOf(8, 1, 7), "Valley"),
        PitchContour(listOf(4, 4, 8), "Step Up"),
        PitchContour(listOf(5, 5, 1), "Step Down"),
        PitchContour(listOf(2, 6, 6), "Plateau"),
        PitchContour(listOf(7, 3, 3), "Drop Flat"),
    )
    private val extendedPalette = listOf(
        PitchContour(listOf(1, 5, 2, 8), "Zig Up"),
        PitchContour(listOf(8, 4, 7, 1), "Zig Down"),
        PitchContour(listOf(2, 7, 7, 2), "Arch"),
        PitchContour(listOf(7, 2, 2, 7), "Cradle"),
        PitchContour(listOf(1, 3, 6, 9), "Climb"),
        PitchContour(listOf(9, 6, 3, 1), "Cascade"),
    )
    private val totalTrials = 10
    private var currentTrial = 0
    private var startMs = 0L
    private var startStampedForTrial = false
    private var pauseStartMs = 0L
    private var pausedAccumMs = 0L
    private var isPaused = false
    private var finished = false
    private var playJob: Job? = null
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(SoundUiState())

    override fun start() {
        currentTrial = 0
        isPaused = false
        finished = false
        pauseStartMs = 0L
        pausedAccumMs = 0L
        startStampedForTrial = false
        trials.clear()
        nextTrial()
    }

    override fun pause() {
        if (isPaused || finished) return
        isPaused = true
        pauseStartMs = System.currentTimeMillis()
        playJob?.cancel()
        uiState.value = uiState.value.copy(isPlaying = false)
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
        playJob?.cancel()
        scope.cancel()
    }

    private fun nextTrial() {
        if (isPaused || finished) return
        if (currentTrial >= totalTrials) {
            finishSession()
            return
        }
        currentTrial++
        val skill = staircase.effectiveSkillLevel
        val pool = if (skill >= 5.0f) extendedPalette + basePalette.shuffled().take(4) else basePalette
        val optionCount = DifficultyCurves.bandedInt(skill, floatArrayOf(2.5f, 6.0f), intArrayOf(3, 4, 5)).coerceAtMost(pool.size)
        val target = pool.random()
        val opts = (listOf(target) + pool.filter { it != target }.shuffled().take(optionCount - 1)).shuffled()
        startMs = 0L
        startStampedForTrial = false
        pausedAccumMs = 0L
        uiState.value = uiState.value.copy(target = target, options = opts, isPlaying = false)
        updateHud("Listen to the ${target.notes.size}-note contour amid background ticks")
        replayAudio()
    }

    fun replayAudio() {
        if (isPaused || finished) return
        val target = uiState.value.target
        val skill = staircase.effectiveSkillLevel
        val noteGapMs = DifficultyCurves.asymptoticDecayMs(skill, startMs = 260L, floorMs = 95L, halfLifeLevels = 5.5f)
        val distractorHits = DifficultyCurves.bandedInt(skill, floatArrayOf(2.0f, 4.5f, 7.5f), intArrayOf(0, 1, 2, 3))
        playJob?.cancel()
        playJob = scope.launch {
            uiState.value = uiState.value.copy(isPlaying = true)
            for (note in target.notes) {
                if (isPaused || finished) break
                sensory.audio.playTone(note)
                delay(noteGapMs)
                repeat(distractorHits) {
                    if (isPaused || finished) return@repeat
                    sensory.audio.playHit()
                    delay((noteGapMs / (distractorHits + 1)).coerceAtLeast(45L))
                }
                delay(noteGapMs)
            }
            if (!startStampedForTrial && !finished) {
                startMs = System.currentTimeMillis()
                pausedAccumMs = 0L
                startStampedForTrial = true
            }
            uiState.value = uiState.value.copy(isPlaying = false)
        }
    }

    fun choose(contour: PitchContour) {
        if (isPaused || finished) return
        val state = uiState.value
        val rawRt = if (startStampedForTrial && startMs > 0L) {
            (System.currentTimeMillis() - startMs - pausedAccumMs).coerceAtLeast(100L)
        } else {
            100L
        }
        val rt = sensory.calibrator.normalizeReactionTime(rawRt, baselineLatencyMs)
        val correct = contour == state.target
        if (correct) sensory.onHit() else sensory.onError()
        val preTier = staircase.currentTier
        val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 4200L, floorMs = 1600L, halfLifeLevels = 6.0f)
        staircase.recordTrial(correct, reactionTimeMs = rt, targetRtMs = targetRt)
        trials.add(TrialEvent(isCorrect = correct, reactionTimeMs = rt, difficultyTier = preTier))
        playJob?.cancel()
        uiState.value = state.copy(
            isPlaying = false,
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
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
            statusHint = hint,
        )
    }

    private fun finishSession() {
        finished = true
        playJob?.cancel()
        _summary.value = GameSummary(
            gameId = GameId.SOUND_DETECTIVE,
            modeLabel = "Cocktail-Party Contour",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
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
        val notes = if (skillLevel >= 5.0f) "3–4 notes" else "3 notes"
        return listOf(
            ParameterStat("Motif", notes),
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
                                        val stepX = if (contour.notes.size > 1) 0.76f / (contour.notes.size - 1) else 0f
                                        val pts = contour.notes.mapIndexed { i, note ->
                                            Offset(size.width * (0.12f + i * stepX), size.height * (1f - (note / 10f)))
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
