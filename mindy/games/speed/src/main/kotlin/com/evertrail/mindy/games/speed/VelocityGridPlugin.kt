package com.evertrail.mindy.games.speed

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.mindy.core.designsystem.EllipticalContactShadow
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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.random.Random

private data class DriftNode(
    val id: Int,
    val label: String,
    val x: Float, // normalized 0.12..0.88
    val y: Float, // normalized 0.12..0.88
    val vx: Float,
    val vy: Float,
    val isConnected: Boolean = false,
)

private data class VelocityGridUiState(
    val nodes: List<DriftNode> = emptyList(),
    val nextIndex: Int = 0,
    val connectedOrder: List<Int> = emptyList(),
    val wrongFlashId: Int? = null,
    val isPartB: Boolean = true,
)

private class VelocityGridController(
    private val modeId: String,
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var isRunning = false
    private var isPaused = false
    private var lastTapMs = 0L
    private var errors = 0
    private val trials = mutableListOf<TrialEvent>()
    private var canvasW = 1f
    private var canvasH = 1f

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(VelocityGridUiState())

    override fun start() {
        isRunning = true
        isPaused = false
        errors = 0
        trials.clear()
        buildNodes()
        lastTapMs = System.currentTimeMillis()
    }

    override fun pause() { isPaused = true }
    override fun resume() {
        isPaused = false
        lastTapMs = System.currentTimeMillis()
    }
    override fun stop() {
        isRunning = false
        scope.cancel()
    }

    fun updateCanvasSize(w: Float, h: Float) {
        canvasW = w.coerceAtLeast(1f)
        canvasH = h.coerceAtLeast(1f)
    }

    private fun buildNodes() {
        val skill = staircase.effectiveSkillLevel
        val isPartB = modeId == "tmt_b" || (modeId == "adaptive" && skill >= 3.0f)
        val count = DifficultyCurves.bandedInt(
            skill,
            floatArrayOf(2.0f, 3.5f, 5.0f, 6.5f, 8.0f, 9.5f, 11.5f),
            intArrayOf(8, 10, 12, 14, 16, 18, 20, 22),
        )
        val labels = if (isPartB) {
            buildList {
                var num = 1
                var ch = 'A'
                for (i in 0 until count) {
                    if (i % 2 == 0) add("${num++}") else add("${ch++}")
                }
            }
        } else {
            (1..count).map { "$it" }
        }

        val speed = if (modeId == "static_a") {
            0f
        } else {
            DifficultyCurves.asymptoticApproach(skill, start = 0.008f, ceiling = 0.075f, halfLifeLevels = 5.5f)
        }
        val positions = mutableListOf<Pair<Float, Float>>()
        val nodes = labels.mapIndexed { idx, lbl ->
            var x: Float
            var y: Float
            var attempts = 0
            do {
                x = 0.14f + Random.nextFloat() * 0.72f
                y = 0.14f + Random.nextFloat() * 0.72f
                attempts++
            } while (attempts < 30 && positions.any { hypot(it.first - x, it.second - y) < 0.17f })
            positions.add(x to y)
            val angle = Random.nextDouble() * Math.PI * 2.0
            DriftNode(
                id = idx,
                label = lbl,
                x = x,
                y = y,
                vx = (kotlin.math.cos(angle) * speed).toFloat(),
                vy = (kotlin.math.sin(angle) * speed).toFloat(),
            )
        }
        uiState.value = VelocityGridUiState(nodes = nodes, nextIndex = 0, isPartB = isPartB)
        updateHud()
    }

    fun stepFrame(dtSec: Float) {
        if (!isRunning || isPaused) return
        val dt = dtSec.coerceIn(0f, 0.05f)
        val current = uiState.value
        val updated = current.nodes.map { n ->
            if (n.isConnected || (n.vx == 0f && n.vy == 0f)) return@map n
            var nx = n.x + n.vx * dt
            var ny = n.y + n.vy * dt
            var nvx = n.vx
            var nvy = n.vy
            if (nx < 0.10f || nx > 0.90f) {
                nvx = -nvx
                nx = nx.coerceIn(0.10f, 0.90f)
            }
            if (ny < 0.10f || ny > 0.90f) {
                nvy = -nvy
                ny = ny.coerceIn(0.10f, 0.90f)
            }
            n.copy(x = nx, y = ny, vx = nvx, vy = nvy)
        }
        uiState.value = current.copy(nodes = updated)
    }

    fun handleTap(offset: Offset) {
        if (!isRunning || isPaused) return
        val current = uiState.value
        val hitRadiusPx = canvasW.coerceAtMost(canvasH) * 0.085f
        val tapped = current.nodes.firstOrNull { node ->
            !node.isConnected && hypot(node.x * canvasW - offset.x, node.y * canvasH - offset.y) <= hitRadiusPx
        } ?: return

        val now = System.currentTimeMillis()
        val rt = sensory.calibrator.normalizeReactionTime(now - lastTapMs, baselineLatencyMs)
        val isSwitch = current.isPartB && current.nextIndex > 0

        if (tapped.id == current.nextIndex) {
            sensory.onTone(current.nextIndex % 10)
            lastTapMs = now
            trials.add(
                TrialEvent(
                    isCorrect = true,
                    reactionTimeMs = rt,
                    isSwitchTrial = isSwitch,
                    difficultyTier = staircase.currentTier,
                )
            )
            val updatedNodes = current.nodes.map {
                if (it.id == tapped.id) it.copy(isConnected = true) else it
            }
            val nextIdx = current.nextIndex + 1
            uiState.value = current.copy(
                nodes = updatedNodes,
                nextIndex = nextIdx,
                connectedOrder = current.connectedOrder + tapped.id,
                wrongFlashId = null,
            )
            if (nextIdx >= updatedNodes.size) {
                finishSession()
            } else {
                updateHud()
            }
        } else {
            errors++
            sensory.onError()
            trials.add(
                TrialEvent(
                    isCorrect = false,
                    reactionTimeMs = rt,
                    isSwitchTrial = isSwitch,
                    difficultyTier = staircase.currentTier,
                )
            )
            uiState.value = current.copy(wrongFlashId = tapped.id)
            updateHud()
        }
    }

    private fun updateHud() {
        val state = uiState.value
        val total = state.nodes.size.coerceAtLeast(1)
        val nextLabel = state.nodes.getOrNull(state.nextIndex)?.label ?: "Done"
        val liveAcc = if (trials.isEmpty()) 100 else ((trials.count { it.isCorrect }.toFloat() / trials.size) * 100f).roundToInt()
        _hudState.value = GameHudState(
            progressLabel = "${state.nextIndex} / $total linked",
            progressFraction = state.nextIndex.toFloat() / total.toFloat(),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = liveAcc,
            statusHint = "Find next: $nextLabel",
        )
    }

    private fun finishSession() {
        isRunning = false
        val total = uiState.value.nodes.size
        val acc = (total.toFloat() / (total + errors).coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
        val medRt = TelemetryCalculator.medianReactionTimeMs(trials)
        val targetNodeRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 1500L, floorMs = 450L, halfLifeLevels = 5.5f)
        // Evaluate board completion once (rather than per tap) to prevent single-run tier inflation
        val cleanRun = errors <= 1
        repeat(if (cleanRun) 3 else 1) {
            staircase.recordTrial(
                isCorrect = cleanRun,
                reactionTimeMs = medRt,
                targetRtMs = targetNodeRt,
                weight = if (cleanRun) 1.5f else 1.2f,
            )
        }
        _summary.value = GameSummary(
            gameId = GameId.VELOCITY_GRID,
            modeLabel = if (uiState.value.isPartB) "Dynamic TMT-B" else "TMT-A Search",
            accuracy = acc,
            medianRtMs = medRt,
            endTier = staircase.currentTier,
            trials = trials.toList(),
            customMetricLabel = "Mistakes",
            customMetricValue = "$errors",
        )
    }
}

class VelocityGridPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.VELOCITY_GRID
    override val title = "Velocity Grid"
    override val category = CognitiveCategory.SPEED
    override val accentColor = MindyColors.SpeedCyan
    override val instructionSummary =
        "Connect floating nodes in exact sequence. Dynamic TMT-B alternates numbers and letters: 1 → A → 2 → B → 3 → C!"
    override val modes = listOf(
        GameModeOption("tmt_b", "Dynamic TMT-B", "Drifting alternating number-letter trail (1 → A → 2 → B)."),
        GameModeOption("static_a", "Classic TMT-A", "Static numeric grid search (1 → 2 → 3 → ...)."),
    )

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val count = DifficultyCurves.bandedInt(skillLevel, floatArrayOf(2.0f, 3.5f, 5.0f, 6.5f, 8.0f, 9.5f, 11.5f), intArrayOf(8, 10, 12, 14, 16, 18, 20, 22))
        val drift = if (modeId == "static_a") "Static" else "${(DifficultyCurves.asymptoticApproach(skillLevel, 0.008f, 0.075f, 5.5f) * 1000f).roundToInt()} u/s"
        val pace = DifficultyCurves.asymptoticDecayMs(skillLevel, 1500L, 450L, 5.5f)
        return listOf(
            ParameterStat("Nodes", "$count"),
            ParameterStat("Drift", drift),
            ParameterStat("Target pace", "$pace ms"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val pts = listOf(
                Offset(size.width * 0.2f, size.height * 0.72f),
                Offset(size.width * 0.45f, size.height * 0.26f),
                Offset(size.width * 0.78f, size.height * 0.56f),
            )
            for (i in 0 until pts.size - 1) {
                drawLine(MindyColors.SpeedCyan.copy(alpha = 0.7f), pts[i], pts[i + 1], 2.5.dp.toPx(), cap = StrokeCap.Round)
            }
            pts.forEachIndexed { idx, p ->
                drawCircle(if (idx == 2) MindyColors.SpeedCyan else MindyColors.TextPrimary, 5.dp.toPx(), p)
            }
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = VelocityGridController(modeId, staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as VelocityGridController
        val state by ctrl.uiState.collectAsState()
        val textMeasurer = rememberTextMeasurer()

        LaunchedEffect(ctrl) {
            var lastNanos = 0L
            while (true) {
                withFrameNanos { nanos ->
                    if (lastNanos != 0L) {
                        ctrl.stepFrame((nanos - lastNanos) / 1_000_000_000f)
                    }
                    lastNanos = nanos
                }
            }
        }

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ObsidianCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                cornerRadius = 22.dp,
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(ctrl) {
                            detectTapGestures { offset -> ctrl.handleTap(offset) }
                        },
                ) {
                    ctrl.updateCanvasSize(size.width, size.height)
                    val nodeRadius = size.minDimension * 0.064f

                    // Subtle studio radial sheen on the arena floor
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                MindyColors.SpeedCyan.copy(alpha = 0.06f),
                                Color.Transparent,
                            ),
                            center = Offset(size.width * 0.5f, size.height * 0.25f),
                            radius = size.maxDimension * 0.72f,
                        ),
                    )

                    // Draw connecting filaments with soft energy glow
                    val connected = state.connectedOrder.mapNotNull { id -> state.nodes.firstOrNull { it.id == id } }
                    for (i in 0 until connected.size - 1) {
                        val a = Offset(connected[i].x * size.width, connected[i].y * size.height)
                        val b = Offset(connected[i + 1].x * size.width, connected[i + 1].y * size.height)
                        drawLine(MindyColors.SpeedCyan.copy(alpha = 0.22f), a, b, 7.dp.toPx(), cap = StrokeCap.Round)
                        drawLine(MindyColors.SpeedCyan.copy(alpha = 0.85f), a, b, 2.8.dp.toPx(), cap = StrokeCap.Round)
                    }

                    // Draw 3D machined node pucks
                    state.nodes.forEach { node ->
                        val center = Offset(node.x * size.width, node.y * size.height)
                        val isWrong = state.wrongFlashId == node.id

                        // Grounded puck shadow
                        drawCircle(
                            color = Color(0xFF02060E).copy(alpha = 0.55f),
                            radius = nodeRadius * 1.04f,
                            center = Offset(center.x, center.y + 3.dp.toPx()),
                        )

                        // Active aura glow
                        if (node.isConnected || isWrong) {
                            val glow = if (isWrong) MindyColors.SignalCoral else MindyColors.SpeedCyan
                            drawCircle(glow.copy(alpha = 0.22f), nodeRadius * 1.28f, center)
                        }

                        val puckBrush = when {
                            node.isConnected -> Brush.radialGradient(
                                colorStops = arrayOf(
                                    0.0f to MindyColors.SpeedCyan.copy(alpha = 0.42f),
                                    0.65f to MindyColors.SurfaceCard,
                                    1.0f to MindyColors.AbyssalDeep,
                                ),
                                center = Offset(center.x - nodeRadius * 0.28f, center.y - nodeRadius * 0.30f),
                                radius = nodeRadius * 1.4f,
                            )
                            isWrong -> Brush.radialGradient(
                                colorStops = arrayOf(
                                    0.0f to MindyColors.SignalCoral.copy(alpha = 0.48f),
                                    0.65f to MindyColors.SurfaceCard,
                                    1.0f to MindyColors.AbyssalDeep,
                                ),
                                center = Offset(center.x - nodeRadius * 0.28f, center.y - nodeRadius * 0.30f),
                                radius = nodeRadius * 1.4f,
                            )
                            else -> Brush.radialGradient(
                                colorStops = arrayOf(
                                    0.0f to Color.White.copy(alpha = 0.14f),
                                    0.38f to MindyColors.SurfaceGlassTop,
                                    0.80f to MindyColors.SurfaceCard,
                                    1.0f to MindyColors.AbyssalDeep,
                                ),
                                center = Offset(center.x - nodeRadius * 0.28f, center.y - nodeRadius * 0.30f),
                                radius = nodeRadius * 1.45f,
                            )
                        }

                        val strokeBrush = when {
                            node.isConnected -> Brush.verticalGradient(
                                listOf(MindyColors.SpeedCyan, MindyColors.SpeedCyan.copy(alpha = 0.45f)),
                            )
                            isWrong -> Brush.verticalGradient(
                                listOf(MindyColors.SignalCoral, MindyColors.SignalCoral.copy(alpha = 0.45f)),
                            )
                            else -> Brush.verticalGradient(
                                listOf(MindyColors.MetallicSilver.copy(alpha = 0.48f), MindyColors.Hairline),
                            )
                        }

                        drawCircle(puckBrush, nodeRadius, center)
                        drawCircle(strokeBrush, nodeRadius, center, style = Stroke(1.8.dp.toPx()))

                        val textLayout = textMeasurer.measure(
                            text = node.label,
                            style = TextStyle(
                                color = when {
                                    node.isConnected -> MindyColors.SpeedCyan
                                    isWrong -> MindyColors.SignalCoral
                                    else -> MindyColors.TextPrimary
                                },
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                        )
                        drawText(
                            textLayoutResult = textLayout,
                            topLeft = Offset(
                                center.x - textLayout.size.width / 2f,
                                center.y - textLayout.size.height / 2f,
                            ),
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            EllipticalContactShadow(width = 240.dp, height = 20.dp)
        }
    }
}
