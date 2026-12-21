package com.evertrail.mindy.games.speed

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.mindy.core.designsystem.EllipticalContactShadow
import com.evertrail.mindy.core.designsystem.GlossyIconTile
import com.evertrail.mindy.core.designsystem.MachinedTouchPad
import com.evertrail.mindy.core.designsystem.MindyColors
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
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private enum class CenterGlyph { RING, DIAMOND }
private enum class UfovPhase { FIXATE, FLASH, MASK, ANSWER_CENTER, ANSWER_SECTOR, FEEDBACK }

private data class UfovUiState(
    val phase: UfovPhase = UfovPhase.FIXATE,
    val centerGlyph: CenterGlyph = CenterGlyph.RING,
    val targetSector: Int = 0,
    val distractorSectors: Set<Int> = emptySet(),
    val coralDecoySector: Int? = null,
    val selectedGlyph: CenterGlyph? = null,
    val selectedSector: Int? = null,
    val lastCorrect: Boolean? = null,
    val exposureMs: Long = 240L,
)

private class PeripheralPulseController(
    private val modeId: String,
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val totalTrials = 12
    private var currentTrial = 0
    private var isPaused = false
    private var finished = false
    private var trialJob: Job? = null
    private var questionStartMs = 0L
    private val recordedTrials = mutableListOf<TrialEvent>()
    private var minExposureMs: Long? = null

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(UfovUiState())

    override fun start() {
        currentTrial = 0
        isPaused = false
        finished = false
        minExposureMs = null
        recordedTrials.clear()
        nextTrial()
    }

    override fun pause() {
        isPaused = true
        trialJob?.cancel()
    }

    override fun resume() {
        if (!isPaused || finished) return
        isPaused = false
        when (uiState.value.phase) {
            UfovPhase.FIXATE, UfovPhase.FLASH, UfovPhase.MASK -> {
                // Replay the interrupted trial without skipping it
                if (currentTrial > 0) currentTrial--
                nextTrial()
            }
            UfovPhase.FEEDBACK -> nextTrial()
            UfovPhase.ANSWER_CENTER, UfovPhase.ANSWER_SECTOR -> questionStartMs = System.currentTimeMillis()
        }
    }

    override fun stop() {
        finished = true
        trialJob?.cancel()
        scope.cancel()
    }

    private fun currentExposureMs(): Long =
        DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 420L, floorMs = 45L, halfLifeLevels = 4.8f)

    private fun nextTrial() {
        if (isPaused || finished) return
        if (currentTrial >= totalTrials) {
            finishSession()
            return
        }
        currentTrial++
        val skill = staircase.effectiveSkillLevel
        val exposure = currentExposureMs()
        val glyph = if (Random.nextBoolean()) CenterGlyph.RING else CenterGlyph.DIAMOND
        val target = Random.nextInt(8)
        val distractorCount = DifficultyCurves.bandedInt(
            skill,
            floatArrayOf(1.8f, 3.2f, 4.8f, 6.5f, 8.5f, 10.5f),
            intArrayOf(0, 1, 2, 3, 4, 5, 6),
        )
        val distractors = (0 until 8).filter { it != target }.shuffled().take(distractorCount).toSet()
        val decoyChance = DifficultyCurves.asymptoticApproach(skill, start = 0.25f, ceiling = 0.85f, halfLifeLevels = 5.5f)
        val decoy = if (modeId == "coral_decoy" && Random.nextFloat() < decoyChance) {
            (0 until 8).filter { it != target && it !in distractors }.randomOrNull()
        } else null

        updateHud("Fixate on the center reticle")
        uiState.value = UfovUiState(
            phase = UfovPhase.FIXATE,
            centerGlyph = glyph,
            targetSector = target,
            distractorSectors = distractors,
            coralDecoySector = decoy,
            exposureMs = exposure,
        )

        trialJob?.cancel()
        trialJob = scope.launch {
            delay(550L)
            if (isPaused || finished) return@launch
            uiState.value = uiState.value.copy(phase = UfovPhase.FLASH)
            delay(exposure)
            if (isPaused || finished) return@launch
            uiState.value = uiState.value.copy(phase = UfovPhase.MASK)
            delay(180L)
            if (isPaused || finished) return@launch
            questionStartMs = System.currentTimeMillis()
            updateHud("1/2  Which center glyph flashed?")
            uiState.value = uiState.value.copy(phase = UfovPhase.ANSWER_CENTER)
        }
    }

    fun selectCenterGlyph(glyph: CenterGlyph) {
        if (isPaused || finished || uiState.value.phase != UfovPhase.ANSWER_CENTER) return
        sensory.haptics.rhythmPulse()
        uiState.value = uiState.value.copy(selectedGlyph = glyph, phase = UfovPhase.ANSWER_SECTOR)
        updateHud("2/2  Tap the outer cyan sector")
    }

    fun selectSector(sector: Int) {
        if (isPaused || finished) return
        val state = uiState.value
        if (state.phase != UfovPhase.ANSWER_SECTOR) return

        val rtRaw = System.currentTimeMillis() - questionStartMs
        val rt = sensory.calibrator.normalizeReactionTime(rtRaw, baselineLatencyMs)
        val centerOk = state.selectedGlyph == state.centerGlyph
        val sectorOk = sector == state.targetSector
        val correct = centerOk && sectorOk

        if (correct) {
            sensory.onHit()
            val prevBest = minExposureMs
            if (prevBest == null || state.exposureMs < prevBest) minExposureMs = state.exposureMs
        } else {
            sensory.onError()
        }

        val tierBefore = staircase.currentTier
        val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 2600L, floorMs = 900L, halfLifeLevels = 6.0f)
        staircase.recordTrial(correct, reactionTimeMs = rt, targetRtMs = targetRt, weight = 1.2f)
        recordedTrials.add(
            TrialEvent(
                isCorrect = correct,
                reactionTimeMs = rt,
                difficultyTier = tierBefore,
            )
        )

        uiState.value = state.copy(
            phase = UfovPhase.FEEDBACK,
            selectedSector = sector,
            lastCorrect = correct,
        )
        val hint = when {
            correct -> "Locked — ${state.exposureMs} ms exposure"
            !centerOk && sectorOk -> "Center glyph was ${state.centerGlyph.name}"
            else -> "Missed — keep gaze centered"
        }
        updateHud(hint)

        trialJob?.cancel()
        trialJob = scope.launch {
            delay(750L)
            if (isPaused || finished) return@launch
            nextTrial()
        }
    }

    private fun updateHud(hint: String) {
        _hudState.value = GameHudState(
            progressLabel = "Trial $currentTrial / $totalTrials",
            progressFraction = (currentTrial - 1).coerceAtLeast(0).toFloat() / totalTrials.toFloat(),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
            statusHint = hint,
        )
    }

    private fun finishSession() {
        finished = true
        val acc = staircase.overallAccuracy
        _summary.value = GameSummary(
            gameId = GameId.PERIPHERAL_PULSE,
            modeLabel = if (modeId == "coral_decoy") "Coral Decoy" else "Clinical UFOV",
            accuracy = acc,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(recordedTrials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = recordedTrials.toList(),
            customMetricLabel = "Best Exposure Threshold",
            customMetricValue = minExposureMs?.let { "$it ms" } ?: "—",
        )
    }
}

class PeripheralPulsePlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.PERIPHERAL_PULSE
    override val title = "Peripheral Pulse"
    override val category = CognitiveCategory.SPEED
    override val accentColor = MindyColors.SpeedCyan
    override val instructionSummary =
        "Keep your eyes locked on the center reticle. For a split second, a center glyph AND an outer cyan pulse flash simultaneously. Identify both!"
    override val modes = listOf(
        GameModeOption("standard", "Clinical UFOV", "Simultaneous center glyph + outer cyan target among distractors."),
        GameModeOption("coral_decoy", "Coral Decoy", "Adds distracting coral pulses at the edge that you must ignore."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val exposure = DifficultyCurves.asymptoticDecayMs(skillLevel, 420L, 45L, 4.8f)
        val distractors = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(1.8f, 3.2f, 4.8f, 6.5f, 8.5f, 10.5f), intArrayOf(0, 1, 2, 3, 4, 5, 6))
        val decoyPct = if (modeId == "coral_decoy") {
            "${(DifficultyCurves.asymptoticApproach(skillLevel, 0.25f, 0.85f, 5.5f) * 100f).roundToInt()}%"
        } else {
            "Off"
        }
        return listOf(
            ParameterStat("Exposure", "$exposure ms"),
            ParameterStat("Distractors", "$distractors"),
            ParameterStat("Coral decoys", decoyPct),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val c = Offset(size.width / 2f, size.height / 2f)
            val r = size.minDimension * 0.42f
            drawCircle(color = MindyColors.SpeedCyan.copy(alpha = 0.25f), radius = r, center = c, style = Stroke(2.dp.toPx()))
            drawCircle(color = MindyColors.SpeedCyan, radius = r * 0.22f, center = c, style = Stroke(2.5.dp.toPx()))
            val angle = -PI / 4.0
            val p = Offset(c.x + (r * cos(angle)).toFloat(), c.y + (r * sin(angle)).toFloat())
            drawCircle(color = MindyColors.SpeedCyan, radius = 5.dp.toPx(), center = p)
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = PeripheralPulseController(modeId, staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as PeripheralPulseController
        val state by ctrl.uiState.collectAsState()
        val textMeasurer = rememberTextMeasurer()
        val compassLabels = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")

        Column(
            modifier = modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(ctrl, state.phase) {
                            if (state.phase != UfovPhase.ANSWER_SECTOR) return@pointerInput
                            detectTapGestures { tap ->
                                val center = Offset(size.width / 2f, size.height / 2f)
                                val outerRadius = size.width.coerceAtMost(size.height) * 0.40f
                                val hitRadius = size.width.coerceAtMost(size.height) * 0.14f
                                var bestSector: Int? = null
                                var bestDist = hitRadius
                                for (sector in 0 until 8) {
                                    val angle = (sector * 45.0 - 90.0) * PI / 180.0
                                    val pos = Offset(
                                        center.x + (outerRadius * cos(angle)).toFloat(),
                                        center.y + (outerRadius * sin(angle)).toFloat(),
                                    )
                                    val dist = kotlin.math.hypot(tap.x - pos.x, tap.y - pos.y)
                                    if (dist < bestDist) {
                                        bestDist = dist
                                        bestSector = sector
                                    }
                                }
                                bestSector?.let { ctrl.selectSector(it) }
                            }
                        },
                ) {
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val discRadius = size.minDimension * 0.48f
                    val outerRadius = size.minDimension * 0.40f
                    val hubRadius = 36.dp.toPx()

                    // Lit 3D machined navy circular plinth disc
                    drawCircle(
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.0f to MindyColors.SurfaceGlassTop,
                                0.65f to MindyColors.SurfaceCard,
                                1.0f to MindyColors.AbyssalDeep,
                            ),
                            center = Offset(center.x - discRadius * 0.16f, center.y - discRadius * 0.22f),
                            radius = discRadius * 1.25f,
                        ),
                        radius = discRadius,
                        center = center,
                    )
                    // Metallic silver bevel rim
                    drawCircle(
                        brush = Brush.verticalGradient(
                            listOf(
                                MindyColors.MetallicSilver.copy(alpha = 0.48f),
                                MindyColors.Hairline,
                            ),
                        ),
                        radius = discRadius,
                        center = center,
                        style = Stroke(width = 2.dp.toPx()),
                    )
                    // Outer precision orbital ring
                    drawCircle(
                        color = MindyColors.SpeedCyan.copy(alpha = 0.20f),
                        radius = outerRadius,
                        center = center,
                        style = Stroke(width = 1.2.dp.toPx()),
                    )

                    // Draw 8 peripheral machined sockets (and interactive targets during ANSWER_SECTOR)
                    for (sector in 0 until 8) {
                        val angle = (sector * 45.0 - 90.0) * PI / 180.0
                        val pos = Offset(
                            center.x + (outerRadius * cos(angle)).toFloat(),
                            center.y + (outerRadius * sin(angle)).toFloat(),
                        )
                        // Recessed machined socket base
                        drawCircle(MindyColors.AbyssalDeep, 16.dp.toPx(), pos)
                        drawCircle(
                            brush = Brush.verticalGradient(
                                listOf(MindyColors.Hairline, MindyColors.MetallicSilver.copy(alpha = 0.22f)),
                            ),
                            radius = 16.dp.toPx(),
                            center = pos,
                            style = Stroke(width = 1.2.dp.toPx()),
                        )

                        when (state.phase) {
                            UfovPhase.FLASH -> {
                                when {
                                    sector == state.targetSector -> {
                                        drawCircle(MindyColors.SpeedCyan.copy(alpha = 0.22f), 28.dp.toPx(), pos)
                                        drawCircle(MindyColors.SpeedCyan.copy(alpha = 0.65f), 21.dp.toPx(), pos, style = Stroke(1.5.dp.toPx()))
                                        drawCircle(
                                            brush = Brush.radialGradient(
                                                listOf(MindyColors.HyperGold, MindyColors.SpeedCyan),
                                                center = pos,
                                                radius = 13.dp.toPx(),
                                            ),
                                            radius = 13.dp.toPx(),
                                            center = pos,
                                        )
                                    }
                                    sector == state.coralDecoySector -> {
                                        drawCircle(MindyColors.SignalCoral.copy(alpha = 0.26f), 22.dp.toPx(), pos)
                                        drawCircle(MindyColors.SignalCoral, 10.dp.toPx(), pos)
                                    }
                                    sector in state.distractorSectors -> {
                                        drawCircle(MindyColors.TextMuted.copy(alpha = 0.55f), 8.dp.toPx(), pos, style = Stroke(2.dp.toPx()))
                                    }
                                }
                            }
                            UfovPhase.MASK -> {
                                drawRect(
                                    color = MindyColors.TextMuted.copy(alpha = 0.42f),
                                    topLeft = Offset(pos.x - 10.dp.toPx(), pos.y - 10.dp.toPx()),
                                    size = Size(20.dp.toPx(), 20.dp.toPx()),
                                )
                            }
                            UfovPhase.ANSWER_SECTOR -> {
                                drawCircle(MindyColors.SpeedCyan.copy(alpha = 0.20f), 23.dp.toPx(), pos)
                                drawCircle(MindyColors.SpeedCyan.copy(alpha = 0.80f), 23.dp.toPx(), pos, style = Stroke(1.5.dp.toPx()))
                                val layout = textMeasurer.measure(
                                    text = compassLabels[sector],
                                    style = TextStyle(
                                        color = MindyColors.SpeedCyan,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold,
                                    ),
                                )
                                drawText(
                                    textLayoutResult = layout,
                                    topLeft = Offset(pos.x - layout.size.width / 2f, pos.y - layout.size.height / 2f),
                                )
                            }
                            UfovPhase.FEEDBACK -> {
                                if (sector == state.targetSector) {
                                    drawCircle(MindyColors.LogicEmerald.copy(alpha = 0.30f), 22.dp.toPx(), pos)
                                    drawCircle(MindyColors.LogicEmerald, 13.dp.toPx(), pos)
                                } else if (sector == state.selectedSector && state.selectedSector != state.targetSector) {
                                    drawCircle(MindyColors.SignalCoral.copy(alpha = 0.28f), 20.dp.toPx(), pos)
                                    drawCircle(MindyColors.SignalCoral, 12.dp.toPx(), pos)
                                }
                            }
                            else -> {
                                drawCircle(MindyColors.SurfaceElevated.copy(alpha = 0.5f), 8.dp.toPx(), pos)
                            }
                        }
                    }

                    // Elevated glossy central fixation sphere
                    drawCircle(
                        brush = Brush.radialGradient(
                            colorStops = arrayOf(
                                0.0f to Color.White.copy(alpha = 0.22f),
                                0.35f to MindyColors.SurfaceGlassTop,
                                0.78f to MindyColors.SurfaceCard,
                                1.0f to MindyColors.AbyssalDeep,
                            ),
                            center = Offset(center.x - hubRadius * 0.28f, center.y - hubRadius * 0.32f),
                            radius = hubRadius * 1.45f,
                        ),
                        radius = hubRadius,
                        center = center,
                    )
                    drawCircle(
                        color = MindyColors.SpeedCyan.copy(alpha = 0.45f),
                        radius = hubRadius,
                        center = center,
                        style = Stroke(width = 1.5.dp.toPx()),
                    )

                    // Draw center glyph during flash
                    if (state.phase == UfovPhase.FLASH) {
                        val r = 15.dp.toPx()
                        if (state.centerGlyph == CenterGlyph.RING) {
                            drawCircle(MindyColors.TextPrimary, r, center, style = Stroke(4.dp.toPx()))
                        } else {
                            val path = Path().apply {
                                moveTo(center.x, center.y - r)
                                lineTo(center.x + r, center.y)
                                lineTo(center.x, center.y + r)
                                lineTo(center.x - r, center.y)
                                close()
                            }
                            drawPath(path, MindyColors.TextPrimary, style = Stroke(4.dp.toPx()))
                        }
                    } else if (state.phase == UfovPhase.FIXATE) {
                        drawLine(MindyColors.SpeedCyan, Offset(center.x - 8.dp.toPx(), center.y), Offset(center.x + 8.dp.toPx(), center.y), 2.dp.toPx())
                        drawLine(MindyColors.SpeedCyan, Offset(center.x, center.y - 8.dp.toPx()), Offset(center.x, center.y + 8.dp.toPx()), 2.dp.toPx())
                    }
                }
            }

            EllipticalContactShadow(width = 210.dp, height = 24.dp)
            Spacer(Modifier.height(18.dp))

            if (state.phase == UfovPhase.ANSWER_CENTER) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    GlyphChoiceButton("RING", CenterGlyph.RING, Modifier.weight(1f)) {
                        ctrl.selectCenterGlyph(CenterGlyph.RING)
                    }
                    GlyphChoiceButton("DIAMOND", CenterGlyph.DIAMOND, Modifier.weight(1f)) {
                        ctrl.selectCenterGlyph(CenterGlyph.DIAMOND)
                    }
                }
            } else {
                Spacer(Modifier.height(96.dp))
            }
        }
    }
}

@Composable
private fun GlyphChoiceButton(
    label: String,
    glyph: CenterGlyph,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val glyphColor = if (glyph == CenterGlyph.RING) MindyColors.SpeedCyan else MindyColors.HyperGold
    MachinedTouchPad(
        accentColor = glyphColor,
        onClick = onClick,
        modifier = modifier,
        height = 96.dp,
    ) {
        GlossyIconTile(
            accentColor = glyphColor,
            size = 40.dp,
            cornerRadius = 11.dp,
            amberStyle = glyph == CenterGlyph.DIAMOND,
        ) {
            Canvas(modifier = Modifier.size(20.dp)) {
                val c = Offset(size.width / 2f, size.height / 2f)
                val r = 7.dp.toPx()
                if (glyph == CenterGlyph.RING) {
                    drawCircle(glyphColor, r, c, style = Stroke(2.5.dp.toPx()))
                } else {
                    val p = Path().apply {
                        moveTo(c.x, c.y - r)
                        lineTo(c.x + r, c.y)
                        lineTo(c.x, c.y + r)
                        lineTo(c.x - r, c.y)
                        close()
                    }
                    drawPath(p, glyphColor, style = Stroke(2.5.dp.toPx()))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = MindyColors.TextPrimary,
            letterSpacing = 1.sp,
        )
    }
}
