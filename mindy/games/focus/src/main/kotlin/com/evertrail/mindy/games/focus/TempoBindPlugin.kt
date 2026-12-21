package com.evertrail.mindy.games.focus

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.evertrail.mindy.core.designsystem.EllipticalContactShadow
import com.evertrail.mindy.core.designsystem.MindyColors
import com.evertrail.mindy.core.designsystem.ObsidianCard
import com.evertrail.mindy.core.neuro.AdaptiveStaircase
import com.evertrail.mindy.core.neuro.CognitiveCategory
import com.evertrail.mindy.core.neuro.DifficultyCurves
import com.evertrail.mindy.core.neuro.GameId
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
import javax.inject.Inject
import kotlin.math.abs
import kotlin.math.roundToInt

private data class TempoUiState(
    val beatPhase: Float = 0f, // 0..1 within current beat
    val isBlindPhase: Boolean = false,
    val beatIndex: Int = 0,
    val totalBeats: Int = 12,
    val bpm: Int = 96,
    val lastDriftLabel: String = "",
    val lastTapGood: Boolean? = null,
)

private class TempoBindController(
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var bpm = DifficultyCurves.asymptoticApproach(staircase.startSkillLevel, start = 80f, ceiling = 136f, halfLifeLevels = 6.0f).roundToInt()
    private var beatIntervalSec = 60.0 / bpm
    private val guideBeats = 5
    private var blindBeats = DifficultyCurves.bandedInt(staircase.startSkillLevel, floatArrayOf(2.5f, 5.0f, 7.5f, 10.0f), intArrayOf(5, 7, 9, 11, 13))
    private var totalBeats = guideBeats + blindBeats
    private fun currentToleranceMs(): Long =
        DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 180L, floorMs = 38L, halfLifeLevels = 5.5f)
    private fun beatWeight(): Float = (10f / blindBeats.toFloat().coerceAtLeast(1f)).coerceIn(0.8f, 1.8f)

    private var elapsedSec = 0.0
    private var lastCueBeat = -1
    private var isRunning = false
    private var isPaused = false
    private val blindDriftsMs = mutableListOf<Long>()
    private val scoredBeats = mutableSetOf<Int>()
    private val trials = mutableListOf<TrialEvent>()
    private var blindTaps = 0

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(TempoUiState(bpm = bpm, totalBeats = totalBeats))

    override fun start() {
        bpm = DifficultyCurves.asymptoticApproach(staircase.skillLevel, start = 80f, ceiling = 136f, halfLifeLevels = 6.0f).roundToInt()
        beatIntervalSec = 60.0 / bpm
        blindBeats = DifficultyCurves.bandedInt(staircase.skillLevel, floatArrayOf(2.5f, 5.0f, 7.5f, 10.0f), intArrayOf(5, 7, 9, 11, 13))
        totalBeats = guideBeats + blindBeats
        uiState.value = TempoUiState(bpm = bpm, totalBeats = totalBeats)
        elapsedSec = 0.0
        lastCueBeat = -1
        blindDriftsMs.clear()
        scoredBeats.clear()
        trials.clear()
        blindTaps = 0
        isRunning = true
        isPaused = false
        updateHud("Lock onto the $bpm BPM pulse…")
    }

    override fun pause() { isPaused = true }
    override fun resume() { isPaused = false }
    override fun stop() {
        isRunning = false
        scope.cancel()
    }

    fun stepFrame(dtSec: Float) {
        if (!isRunning || isPaused) return
        elapsedSec += dtSec.coerceIn(0f, 0.05f)
        val beatNumber = (elapsedSec / beatIntervalSec).toInt()
        val phase = ((elapsedSec % beatIntervalSec) / beatIntervalSec).toFloat()
        val isBlind = beatNumber >= guideBeats

        if (beatNumber != lastCueBeat && beatNumber < guideBeats) {
            lastCueBeat = beatNumber
            sensory.onTone(4)
        }

        // Penalize skipped blind beats once their tolerance window has passed
        val compensatedSec = (elapsedSec - (baselineLatencyMs.coerceIn(0L, 180L) / 1000.0)).coerceAtLeast(0.0)
        val tolSec = currentToleranceMs() / 1000.0
        val w = beatWeight()
        for (b in guideBeats until totalBeats) {
            if (b !in scoredBeats && compensatedSec > b * beatIntervalSec + tolSec + 0.04) {
                scoredBeats.add(b)
                val tierBefore = staircase.currentTier
                staircase.recordTrial(false, weight = w)
                trials.add(TrialEvent(isCorrect = false, reactionTimeMs = 0L, difficultyTier = tierBefore))
                uiState.value = uiState.value.copy(lastDriftLabel = "MISSED", lastTapGood = false)
            }
        }

        uiState.value = uiState.value.copy(
            beatPhase = phase,
            isBlindPhase = isBlind,
            beatIndex = beatNumber.coerceAtMost(totalBeats),
        )
        updateHud(
            if (!isBlind) "Feel the beat (${beatNumber + 1}/$guideBeats guide)"
            else "Visuals faded — hold the tempo!"
        )

        if (compensatedSec >= (totalBeats - 1) * beatIntervalSec + tolSec + 0.12) {
            finishSession()
        }
    }

    fun onTap() {
        if (!isRunning || isPaused) return
        // Compensate for device touch/display latency so Mastery ±38ms remains human-playable
        val compensatedSec = (elapsedSec - (baselineLatencyMs.coerceIn(0L, 180L) / 1000.0)).coerceAtLeast(0.0)
        val beatPos = compensatedSec / beatIntervalSec
        val nearestBeat = beatPos.roundToInt()
        val driftMs = ((beatPos - nearestBeat) * beatIntervalSec * 1000.0).roundToInt().toLong()
        val absDrift = abs(driftMs)
        val tolerance = currentToleranceMs()
        val good = absDrift <= tolerance

        if (nearestBeat in guideBeats until totalBeats) {
            // Deduplicate per beat index so rapid tap-spam cannot farm the staircase
            if (!scoredBeats.add(nearestBeat)) {
                sensory.haptics.rhythmPulse()
                return
            }
            blindTaps++
            blindDriftsMs.add(absDrift)
            val tierBefore = staircase.currentTier
            staircase.recordTrial(good, weight = beatWeight())
            trials.add(
                TrialEvent(
                    isCorrect = good,
                    reactionTimeMs = absDrift.coerceAtLeast(1L),
                    difficultyTier = tierBefore,
                )
            )
            sensory.haptics.rhythmPulse()
        } else {
            sensory.haptics.hit()
        }

        val dir = if (driftMs >= 0) "+$driftMs ms" else "$driftMs ms"
        uiState.value = uiState.value.copy(lastDriftLabel = dir, lastTapGood = good)
    }

    private fun updateHud(hint: String) {
        val state = uiState.value
        _hudState.value = GameHudState(
            progressLabel = if (state.isBlindPhase) "BLIND • $bpm BPM" else "SYNC • $bpm BPM",
            progressFraction = state.beatIndex.toFloat() / totalBeats.toFloat(),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
            statusHint = hint,
        )
    }

    private fun finishSession() {
        if (!isRunning) return
        isRunning = false
        val meanDrift = if (blindDriftsMs.isEmpty()) 0L else blindDriftsMs.average().roundToInt().toLong()
        val acc = if (trials.isEmpty()) 0f else staircase.overallAccuracy
        _summary.value = GameSummary(
            gameId = GameId.TEMPO_BIND,
            modeLabel = "Blind Continuation",
            accuracy = acc,
            medianRtMs = meanDrift,
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = trials.toList(),
            customMetricLabel = "Mean Blind Timing Drift",
            customMetricValue = if (blindDriftsMs.isEmpty()) "—" else "$meanDrift ms",
        )
    }
}

class TempoBindPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.TEMPO_BIND
    override val title = "Tempo Bind"
    override val category = CognitiveCategory.FOCUS
    override val accentColor = MindyColors.FocusViolet
    override val instructionSummary =
        "Tap in sync with the first 5 glowing beats. Then the visuals and chime fade completely black — keep tapping the exact internal cadence!"
    override val modes = listOf(
        GameModeOption("continuation", "Blind Continuation", "Haptic + visual sync followed by silent timing hold."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val bpm = DifficultyCurves.asymptoticApproach(skillLevel, 80f, 136f, 6.0f).roundToInt()
        val blind = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(2.5f, 5.0f, 7.5f, 10.0f), intArrayOf(5, 7, 9, 11, 13))
        val tol = DifficultyCurves.asymptoticDecayMs(skillLevel, 180L, 38L, 5.5f)
        return listOf(
            ParameterStat("Tempo", "$bpm BPM"),
            ParameterStat("Blind hold", "$blind beats"),
            ParameterStat("Tolerance", "±$tol ms"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val c = Offset(size.width / 2f, size.height / 2f)
            drawCircle(MindyColors.FocusViolet.copy(alpha = 0.25f), size.minDimension * 0.44f, c, style = Stroke(1.5.dp.toPx()))
            drawCircle(MindyColors.FocusViolet.copy(alpha = 0.55f), size.minDimension * 0.29f, c, style = Stroke(2.dp.toPx()))
            drawCircle(MindyColors.FocusViolet, size.minDimension * 0.14f, c)
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = TempoBindController(staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as TempoBindController
        val state by ctrl.uiState.collectAsState()

        LaunchedEffect(ctrl) {
            var last = 0L
            while (true) {
                withFrameNanos { nanos ->
                    if (last != 0L) ctrl.stepFrame((nanos - last) / 1_000_000_000f)
                    last = nanos
                }
            }
        }

        Column(
            modifier = modifier
                .fillMaxSize()
                .pointerInput(ctrl) { detectTapGestures { ctrl.onTap() } }
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            ObsidianCard(
                modifier = Modifier.size(272.dp),
                cornerRadius = 22.dp,
            ) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Canvas(modifier = Modifier.size(240.dp)) {
                        val c = Offset(size.width / 2f, size.height / 2f)
                        val maxR = size.minDimension * 0.45f
                        val targetR = maxR * 0.48f

                        if (!state.isBlindPhase) {
                            val contractR = maxR * (1f - state.beatPhase * 0.52f)
                            drawCircle(MindyColors.FocusViolet.copy(alpha = 0.22f), contractR, c, style = Stroke(3.dp.toPx()))
                            drawCircle(MindyColors.FocusViolet, targetR, c, style = Stroke(2.5.dp.toPx()))
                        } else {
                            // Minimal dark anchor while holding internal cadence
                            drawCircle(MindyColors.Hairline, targetR, c, style = Stroke(1.5.dp.toPx()))
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            EllipticalContactShadow(width = 180.dp, height = 24.dp)
            Spacer(Modifier.height(20.dp))
            Text(
                text = state.lastDriftLabel.ifEmpty { if (state.isBlindPhase) "TAP THE BEAT" else "SYNC" },
                style = MaterialTheme.typography.headlineMedium,
                color = when (state.lastTapGood) {
                    true -> MindyColors.LogicEmerald
                    false -> MindyColors.SignalCoral
                    null -> MindyColors.FocusViolet
                },
            )
        }
    }
}
