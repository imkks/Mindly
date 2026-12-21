package com.evertrail.mindy.games.logic

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.mindy.core.designsystem.EllipticalContactShadow
import com.evertrail.mindy.core.designsystem.MachinedTouchPad
import com.evertrail.mindy.core.designsystem.MindyColors
import com.evertrail.mindy.core.designsystem.VerticalStatDivider
import com.evertrail.mindy.core.neuro.AdaptiveStaircase
import com.evertrail.mindy.core.neuro.CognitiveCategory
import com.evertrail.mindy.core.neuro.DifficultyCurves
import com.evertrail.mindy.core.neuro.GameId
import com.evertrail.mindy.core.neuro.MarkovBiasPredictor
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
import javax.inject.Inject
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private data class BiasMirrorUiState(
    val round: Int = 0,
    val totalRounds: Int = 25,
    val evadedCount: Int = 0,
    val caughtCount: Int = 0,
    val aiConfidence: Float = 0.52f,
    val lastEvaded: Boolean? = null,
    val lastOutcomeLabel: String = "Choose Left or Right to evade Mindy's AI",
)

private class BiasMirrorController(
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val predictor = MarkovBiasPredictor(maxOrder = 4)
    private val totalRounds = 25
    private var nextPrediction: Pair<Int, Float> = 0 to 0.52f
    private var roundStartMs = 0L
    private var paused = false
    private var finished = false
    private val trials = mutableListOf<TrialEvent>()

    private fun currentAiOrder(): Int =
        DifficultyCurves.bandedInt(staircase.effectiveSkillLevel, floatArrayOf(2.5f, 5.5f, 9.0f), intArrayOf(1, 2, 3, 4))

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(BiasMirrorUiState(totalRounds = totalRounds))

    override fun start() {
        paused = false
        finished = false
        predictor.reset()
        trials.clear()
        nextPrediction = predictor.predictNextWithConfidence(currentAiOrder())
        roundStartMs = System.currentTimeMillis()
        updateHud("Try to stay unpredictable!")
    }

    override fun pause() { paused = true }
    override fun resume() {
        if (finished) return
        paused = false
        roundStartMs = System.currentTimeMillis()
    }
    override fun stop() {
        finished = true
        scope.cancel()
    }

    fun choose(side: Int) { // 0 = Left, 1 = Right
        if (paused || finished || predictor.totalRounds >= totalRounds) return
        val rt = sensory.calibrator.normalizeReactionTime(System.currentTimeMillis() - roundStartMs, baselineLatencyMs)
        val (aiPred, _) = nextPrediction
        val tierBefore = staircase.currentTier
        val evaded = predictor.recordRound(playerChoice = side, aiPrediction = aiPred, reactionTimeMs = rt)

        if (evaded) sensory.onHit() else sensory.onError()
        trials.add(TrialEvent(isCorrect = evaded, reactionTimeMs = rt, difficultyTier = tierBefore))

        val upcoming = predictor.predictNextWithConfidence(currentAiOrder())
        nextPrediction = upcoming
        roundStartMs = System.currentTimeMillis()

        val outcome = if (evaded) {
            "Evaded! AI guessed ${if (aiPred == 0) "LEFT" else "RIGHT"}"
        } else {
            "Caught! AI predicted ${if (aiPred == 0) "LEFT" else "RIGHT"}"
        }

        uiState.value = BiasMirrorUiState(
            round = predictor.totalRounds,
            totalRounds = totalRounds,
            evadedCount = predictor.totalRounds - predictor.aiCorrectPredictions,
            caughtCount = predictor.aiCorrectPredictions,
            aiConfidence = upcoming.second,
            lastEvaded = evaded,
            lastOutcomeLabel = outcome,
        )
        updateHud(outcome)

        if (predictor.totalRounds >= totalRounds) {
            finishSession()
        }
    }

    private fun updateHud(hint: String) {
        _hudState.value = GameHudState(
            progressLabel = "Move ${predictor.totalRounds} / $totalRounds",
            progressFraction = predictor.totalRounds.toFloat() / totalRounds.toFloat(),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = (predictor.playerEvasionRate * 100f).roundToInt(),
            statusHint = hint,
        )
    }

    private fun finishSession() {
        finished = true
        val medRt = TelemetryCalculator.medianReactionTimeMs(trials)
        val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 2600L, floorMs = 820L, halfLifeLevels = 5.5f)
        // Binary random evasion equilibrates at ~50%, so grade against a 52% equilibrium
        // rather than the standard 80% staircase (which mathematically pinned players at L1).
        staircase.recordSessionResult(
            scoreRatio = predictor.playerEvasionRate,
            targetEquilibrium = 0.52f,
            reactionTimeMs = medRt,
            targetRtMs = targetRt,
            maxGain = 1.15f,
            maxLoss = 0.70f,
        )
        val evasionPct = (predictor.playerEvasionRate * 100f).roundToInt()
        _summary.value = GameSummary(
            gameId = GameId.BIAS_MIRROR,
            modeLabel = "Markov AI Duel",
            accuracy = predictor.playerEvasionRate,
            medianRtMs = medRt,
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = trials.toList(),
            customMetricLabel = "Evasion Rate (50% = Random)",
            customMetricValue = "$evasionPct%",
            biasInsights = predictor.generateBiasReport(),
        )
    }
}

class BiasMirrorPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.BIAS_MIRROR
    override val title = "Bias Mirror"
    override val category = CognitiveCategory.LOGIC
    override val accentColor = MindyColors.LogicEmerald
    override val instructionSummary =
        "Outsmart Mindy's on-device pattern-learning AI over 25 moves. Every tap trains the AI on your real-time habits — then unlocks your personal Brain Bias Report."
    override val modes = listOf(
        GameModeOption("markov", "Markov AI Duel", "Adaptive Order 1→4 sequence + Win-Stay / Lose-Shift predictor."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val order = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(2.5f, 5.5f, 9.0f), intArrayOf(1, 2, 3, 4))
        val pace = DifficultyCurves.asymptoticDecayMs(skillLevel, 2600L, 820L, 5.5f)
        return listOf(
            ParameterStat("AI depth", "Order-$order"),
            ParameterStat("Target pace", "$pace ms"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val midY = size.height / 2f
            val steps = 20
            for (i in 0 until steps) {
                val x1 = size.width * (i.toFloat() / steps)
                val x2 = size.width * ((i + 1).toFloat() / steps)
                val y1 = midY + sin(i * 0.7f) * size.height * 0.28f
                val y2 = midY + sin((i + 1) * 0.7f) * size.height * 0.28f
                drawLine(MindyColors.LogicEmerald, Offset(x1, y1), Offset(x2, y2), 2.5.dp.toPx(), cap = StrokeCap.Round)
            }
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = BiasMirrorController(staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as BiasMirrorController
        val state by ctrl.uiState.collectAsState()
        val pulse by rememberInfiniteTransition(label = "aiPulse").animateFloat(
            initialValue = 0f,
            targetValue = 6.283f,
            animationSpec = infiniteRepeatable(tween(2200), RepeatMode.Restart),
            label = "phase",
        )

        val aiColor = if (state.lastEvaded == false) MindyColors.SignalCoral else MindyColors.LogicEmerald

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Scoreboard strip with crisp vertical hairline dividers
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    Text("${state.evadedCount}", style = MaterialTheme.typography.displaySmall, color = MindyColors.LogicEmerald)
                    Text("EVADED", style = MaterialTheme.typography.labelSmall, color = MindyColors.LogicEmerald.copy(alpha = 0.8f))
                }
                VerticalStatDivider()
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    Text("${(state.aiConfidence * 100f).roundToInt()}%", style = MaterialTheme.typography.displaySmall, color = MindyColors.TextPrimary)
                    Text("AI READ", style = MaterialTheme.typography.labelSmall, color = MindyColors.TextMuted)
                }
                VerticalStatDivider()
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f)) {
                    Text("${state.caughtCount}", style = MaterialTheme.typography.displaySmall, color = MindyColors.SignalCoral)
                    Text("CAUGHT", style = MaterialTheme.typography.labelSmall, color = MindyColors.SignalCoral.copy(alpha = 0.8f))
                }
            }

            // Sentient Precision 3D Oscilloscope Sphere Instrument
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(contentAlignment = Alignment.Center) {
                    Canvas(modifier = Modifier.size(260.dp)) {
                        val c = Offset(size.width / 2f, size.height / 2f)
                        val outerR = size.minDimension * 0.45f
                        val midR = outerR * 0.80f
                        val innerR = outerR * 0.56f

                        // Ambient halo
                        drawCircle(
                            brush = Brush.radialGradient(
                                listOf(aiColor.copy(alpha = 0.24f), aiColor.copy(alpha = 0.06f), Color.Transparent),
                            ),
                            radius = size.minDimension * 0.5f,
                            center = c,
                        )
                        // 3D glass sphere body with top-left specular highlight
                        drawCircle(
                            brush = Brush.radialGradient(
                                colorStops = arrayOf(
                                    0.0f to Color.White.copy(alpha = 0.20f),
                                    0.32f to MindyColors.SurfaceGlassTop.copy(alpha = 0.90f),
                                    0.72f to MindyColors.SurfaceCard.copy(alpha = 0.96f),
                                    1.0f to MindyColors.AbyssalDeep,
                                ),
                                center = Offset(c.x - outerR * 0.24f, c.y - outerR * 0.40f),
                                radius = outerR * 1.35f,
                            ),
                            radius = outerR,
                            center = c,
                        )
                        // Brushed metallic silver outer bezel
                        drawCircle(
                            brush = Brush.verticalGradient(
                                listOf(MindyColors.MetallicSilver.copy(alpha = 0.55f), MindyColors.Hairline),
                            ),
                            radius = outerR,
                            center = c,
                            style = Stroke(2.2.dp.toPx()),
                        )
                        // Dashed precision ring
                        drawCircle(
                            color = aiColor.copy(alpha = 0.35f),
                            radius = midR,
                            center = c,
                            style = Stroke(
                                width = 1.2.dp.toPx(),
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), pulse * 10f),
                            ),
                        )
                        // Inner glass sphere ring
                        drawCircle(MindyColors.AbyssalDeep.copy(alpha = 0.55f), innerR, c)
                        drawCircle(aiColor.copy(alpha = 0.36f), innerR, c, style = Stroke(1.2.dp.toPx()))

                        // Subtle crosshairs
                        drawLine(aiColor.copy(alpha = 0.14f), Offset(c.x - outerR * 0.9f, c.y), Offset(c.x + outerR * 0.9f, c.y), 1.dp.toPx())
                        drawLine(aiColor.copy(alpha = 0.14f), Offset(c.x, c.y - outerR * 0.9f), Offset(c.x, c.y + outerR * 0.9f), 1.dp.toPx())

                        // 8 radial calibration ticks
                        for (i in 0 until 8) {
                            val ang = i * (PI / 4.0)
                            val p0 = Offset(c.x + (outerR * 0.89f * cos(ang)).toFloat(), c.y + (outerR * 0.89f * sin(ang)).toFloat())
                            val p1 = Offset(c.x + (outerR * 0.97f * cos(ang)).toFloat(), c.y + (outerR * 0.97f * sin(ang)).toFloat())
                            drawLine(aiColor.copy(alpha = 0.5f), p0, p1, 1.5.dp.toPx(), cap = StrokeCap.Round)
                        }

                        // Dual-pass glowing oscilloscope sine wave
                        val segments = 40
                        val amp = (24.dp.toPx() * (state.aiConfidence * 1.45f)).coerceAtLeast(10f)
                        for (i in 0 until segments) {
                            val t1 = i.toFloat() / segments
                            val t2 = (i + 1).toFloat() / segments
                            val x1 = c.x - outerR * 0.72f + t1 * outerR * 1.44f
                            val x2 = c.x - outerR * 0.72f + t2 * outerR * 1.44f
                            val y1 = c.y + sin(t1 * 12f + pulse * 2f) * amp * sin(t1 * PI).toFloat()
                            val y2 = c.y + sin(t2 * 12f + pulse * 2f) * amp * sin(t2 * PI).toFloat()
                            drawLine(aiColor.copy(alpha = 0.30f), Offset(x1, y1), Offset(x2, y2), 7.dp.toPx(), cap = StrokeCap.Round)
                            drawLine(aiColor, Offset(x1, y1), Offset(x2, y2), 2.5.dp.toPx(), cap = StrokeCap.Round)
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                EllipticalContactShadow(width = 190.dp, height = 24.dp)
            }

            // Ergonomic Dual 3D Gold-Beveled Touch Pads
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                listOf(Triple("LEFT", "‹", 0), Triple("RIGHT", "›", 1)).forEach { (label, chev, side) ->
                    MachinedTouchPad(
                        accentColor = MindyColors.HyperGold,
                        onClick = { ctrl.choose(side) },
                        modifier = Modifier.weight(1f),
                        height = 112.dp,
                    ) {
                        Text(
                            text = chev,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Medium,
                            color = MindyColors.HyperGold,
                        )
                        Text(
                            text = label,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                            color = MindyColors.TextPrimary,
                            letterSpacing = 1.sp,
                        )
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}
