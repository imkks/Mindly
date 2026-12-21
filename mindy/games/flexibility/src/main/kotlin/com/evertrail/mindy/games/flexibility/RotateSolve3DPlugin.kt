package com.evertrail.mindy.games.flexibility

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.StrokeCap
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
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import javax.inject.Inject
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

private data class Vec3(val x: Float, val y: Float, val z: Float)

private data class RotateUiState(
    val baseArm: List<Vec3> = emptyList(),
    val optionAArm: List<Vec3> = emptyList(),
    val optionBArm: List<Vec3> = emptyList(),
    val optionAYawDeg: Float = 90f,
    val optionBYawDeg: Float = 90f,
    val optionAPitchDeg: Float = 22f,
    val optionBPitchDeg: Float = 22f,
    val answerIsA: Boolean = true,
    val lastFeedback: String = "",
    val lastCorrect: Boolean? = null,
)

private class RotateSolve3DController(
    private val staircase: AdaptiveStaircase,
    private val sensory: SensoryBridge,
    private val baselineLatencyMs: Long,
) : GameController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val fallbackArms = listOf(
        listOf(Vec3(-1f, -1f, 0f), Vec3(0f, -1f, 0f), Vec3(0f, 1f, 0f), Vec3(1f, 1f, 0f), Vec3(1f, 1f, 1.3f)),
        listOf(Vec3(-1f, 0f, -1f), Vec3(0f, 0f, -1f), Vec3(0f, 0f, 1f), Vec3(0f, 1.2f, 1f), Vec3(1.1f, 1.2f, 1f)),
        listOf(Vec3(0f, -1.2f, 0f), Vec3(0f, 0.2f, 0f), Vec3(1.2f, 0.2f, 0f), Vec3(1.2f, 0.2f, 1.2f), Vec3(1.2f, 1.1f, 1.2f)),
    )
    private val totalTrials = 8
    private var currentTrial = 0
    private var startMs = 0L
    private var pauseStartMs = 0L
    private var pausedAccumMs = 0L
    private var isPaused = false
    private var finished = false
    private val trials = mutableListOf<TrialEvent>()

    private val _hudState = MutableStateFlow(GameHudState(currentTier = staircase.currentTier, currentSkillLevel = staircase.skillLevel))
    override val hudState: StateFlow<GameHudState> = _hudState.asStateFlow()

    private val _summary = MutableStateFlow<GameSummary?>(null)
    override val summary: StateFlow<GameSummary?> = _summary.asStateFlow()

    val uiState = MutableStateFlow(RotateUiState())

    override fun start() {
        currentTrial = 0
        isPaused = false
        finished = false
        pauseStartMs = 0L
        pausedAccumMs = 0L
        trials.clear()
        nextPuzzle()
    }

    override fun pause() {
        if (isPaused || finished) return
        isPaused = true
        pauseStartMs = System.currentTimeMillis()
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
        scope.cancel()
    }

    private fun mirrorX(arm: List<Vec3>): List<Vec3> = arm.map { Vec3(-it.x, it.y, it.z) }

    private fun isChiral(pts: List<Vec3>): Boolean {
        val dirs = mutableListOf<Triple<Int, Int, Int>>()
        for (i in 0 until pts.size - 1) {
            val dx = (pts[i + 1].x - pts[i].x).roundToInt()
            val dy = (pts[i + 1].y - pts[i].y).roundToInt()
            val dz = (pts[i + 1].z - pts[i].z).roundToInt()
            val d = Triple(dx, dy, dz)
            if (dirs.isEmpty() || dirs.last() != d) dirs.add(d)
        }
        // Scan consecutive 3-direction triples for nonzero scalar triple product (true handedness!)
        for (i in 0 until dirs.size - 2) {
            val a = dirs[i]; val b = dirs[i + 1]; val c = dirs[i + 2]
            val cx = b.second * c.third - b.third * c.second
            val cy = b.third * c.first - b.first * c.third
            val cz = b.first * c.second - b.second * c.first
            val det = a.first * cx + a.second * cy + a.third * cz
            if (abs(det) > 0) return true
        }
        return false
    }

    private fun generateChiralArm(nodeCount: Int): List<Vec3> {
        val steps = listOf(
            Triple(1, 0, 0), Triple(-1, 0, 0),
            Triple(0, 1, 0), Triple(0, -1, 0),
            Triple(0, 0, 1), Triple(0, 0, -1),
        )
        repeat(80) {
            val visited = linkedSetOf(Triple(0, 0, 0))
            var cur = Triple(0, 0, 0)
            var lastAxis = -1
            while (visited.size < nodeCount) {
                val options = steps.filterIndexed { idx, s ->
                    val axis = idx / 2
                    val next = Triple(cur.first + s.first, cur.second + s.second, cur.third + s.third)
                    axis != lastAxis && next !in visited
                }
                if (options.isEmpty()) break
                val chosen = options.random()
                lastAxis = steps.indexOf(chosen) / 2
                cur = Triple(cur.first + chosen.first, cur.second + chosen.second, cur.third + chosen.third)
                visited.add(cur)
            }
            if (visited.size == nodeCount) {
                val xs = visited.map { it.first }
                val ys = visited.map { it.second }
                val zs = visited.map { it.third }
                val cx = (xs.min() + xs.max()) / 2f
                val cy = (ys.min() + ys.max()) / 2f
                val cz = (zs.min() + zs.max()) / 2f
                val centered = visited.map { Vec3((it.first - cx) * 0.9f, (it.second - cy) * 0.9f, (it.third - cz) * 0.9f) }
                if (xs.distinct().size >= 2 && ys.distinct().size >= 2 && zs.distinct().size >= 2 && isChiral(visited.map { Vec3(it.first.toFloat(), it.second.toFloat(), it.third.toFloat()) })) {
                    return centered
                }
            }
        }
        return fallbackArms.random()
    }

    private fun nextPuzzle() {
        if (finished) return
        if (currentTrial >= totalTrials) {
            finishSession()
            return
        }
        currentTrial++
        val skill = staircase.effectiveSkillLevel
        val nodes = when {
            skill < 4.5f -> 5
            skill < 8.0f -> 6
            else -> 7
        }
        val base = generateChiralArm(nodes)
        val mirror = mirrorX(base)
        // Applied relative to the reference yaw (22°) so small angles are genuinely close and high angles disorient!
        val anglePool = when {
            skill < 2.2f -> listOf(40f, 55f, 65f)
            skill < 5.0f -> listOf(75f, 105f, 125f)
            skill < 8.0f -> listOf(120f, 150f, 195f)
            else -> listOf(145f, 175f, 210f, 235f)
        }
        val sign = if (Random.nextBoolean()) 1f else -1f
        val rotYaw = 22f + anglePool.random() * sign
        val decYaw = if (skill >= 5.5f) (rotYaw + listOf(-25f, 25f).random()) else rotYaw
        val basePitch = if (skill >= 6.0f) listOf(12f, 24f, 34f, -14f).random() else 22f
        val decPitch = if (skill >= 6.0f) (basePitch + listOf(-10f, 10f).random()).coerceIn(-22f, 40f) else basePitch
        val answerIsA = Random.nextBoolean()
        pausedAccumMs = 0L
        startMs = System.currentTimeMillis()
        uiState.value = RotateUiState(
            baseArm = base,
            optionAArm = if (answerIsA) base else mirror,
            optionBArm = if (answerIsA) mirror else base,
            optionAYawDeg = if (answerIsA) rotYaw else decYaw,
            optionBYawDeg = if (answerIsA) decYaw else rotYaw,
            optionAPitchDeg = if (answerIsA) basePitch else decPitch,
            optionBPitchDeg = if (answerIsA) decPitch else basePitch,
            answerIsA = answerIsA,
            lastFeedback = uiState.value.lastFeedback,
            lastCorrect = uiState.value.lastCorrect,
        )
        _hudState.value = GameHudState(
            progressLabel = "Model $currentTrial / $totalTrials",
            progressFraction = (currentTrial - 1).coerceAtLeast(0).toFloat() / totalTrials.toFloat(),
            currentTier = staircase.currentTier,
            currentSkillLevel = staircase.skillLevel,
            accuracyPercent = staircase.displayAccuracyPercent,
            statusHint = "Which sculpture is the TRUE rotated copy (not mirrored)?",
        )
    }

    fun pick(isOptionA: Boolean) {
        if (isPaused || finished) return
        val state = uiState.value
        val rawRt = (System.currentTimeMillis() - startMs - pausedAccumMs).coerceAtLeast(150L)
        val rt = sensory.calibrator.normalizeReactionTime(rawRt, baselineLatencyMs)
        val correct = isOptionA == state.answerIsA
        if (correct) sensory.onHit() else sensory.onError()
        val preTier = staircase.currentTier
        val targetRt = DifficultyCurves.asymptoticDecayMs(staircase.effectiveSkillLevel, startMs = 7000L, floorMs = 2000L, halfLifeLevels = 5.5f)
        staircase.recordTrial(correct, reactionTimeMs = rt, targetRtMs = targetRt, weight = 1.7f)
        trials.add(TrialEvent(isCorrect = correct, reactionTimeMs = rt, difficultyTier = preTier))
        uiState.value = state.copy(
            lastCorrect = correct,
            lastFeedback = if (correct) "Exact 3D match!" else "That was the mirror enantiomorph!",
        )
        nextPuzzle()
    }

    private fun finishSession() {
        finished = true
        _summary.value = GameSummary(
            gameId = GameId.ROTATE_SOLVE_3D,
            modeLabel = "Mental Rotation",
            accuracy = staircase.overallAccuracy,
            medianRtMs = TelemetryCalculator.medianReactionTimeMs(trials),
            endTier = staircase.currentTier,
            endSkillLevel = staircase.skillLevel,
            trials = trials.toList(),
            customMetricLabel = "True Rotations Caught",
            customMetricValue = "${trials.count { it.isCorrect }} / $totalTrials",
        )
    }
}

class RotateSolve3DPlugin @Inject constructor() : BrainGamePlugin {
    override val id = GameId.ROTATE_SOLVE_3D
    override val title = "Rotate & Solve 3D"
    override val category = CognitiveCategory.FLEXIBILITY
    override val accentColor = MindyColors.FlexMagenta
    override val instructionSummary =
        "Compare the glowing 3D arm sculpture on top with the two candidates below. One is a true 3D rotation; the other is an impossible mirror decoy!"
    override val modes = listOf(
        GameModeOption("mental", "Mental Rotation", "Shepard–Metzler 3D wireframe enantiomorph test."),
    )

    override val defaultWarmupTrials: Int get() = 1

    override fun describeParameters(skillLevel: Float, modeId: String): List<ParameterStat> {
        val nodes = when {
            skillLevel < 4.5f -> 5
            skillLevel < 8.0f -> 6
            else -> 7
        }
        val rotRange = when {
            skillLevel < 2.2f -> "40°–65°"
            skillLevel < 5.0f -> "75°–125°"
            skillLevel < 8.0f -> "120°–195°"
            else -> "145°–235°"
        }
        val paceSec = DifficultyCurves.asymptoticDecayMs(skillLevel, 7000L, 2000L, 5.5f) / 1000f
        return listOf(
            ParameterStat("Joints", "$nodes nodes"),
            ParameterStat("Rotation", rotRange),
            ParameterStat("Target pace", "${String.format(Locale.US, "%.1f", paceSec)}s"),
        )
    }

    @Composable
    override fun CardPreviewGlyph(modifier: Modifier) {
        Canvas(modifier = modifier) {
            val pts = listOf(
                Offset(size.width * 0.22f, size.height * 0.7f),
                Offset(size.width * 0.48f, size.height * 0.55f),
                Offset(size.width * 0.48f, size.height * 0.22f),
                Offset(size.width * 0.78f, size.height * 0.34f),
            )
            for (i in 0 until pts.size - 1) {
                drawLine(MindyColors.FlexMagenta, pts[i], pts[i + 1], 3.dp.toPx(), cap = StrokeCap.Round)
            }
            pts.forEach { drawCircle(MindyColors.TextPrimary, 3.5.dp.toPx(), it) }
        }
    }

    override fun createController(
        modeId: String,
        initialTier: Int,
        staircase: AdaptiveStaircase,
        sensory: SensoryBridge,
        baselineLatencyMs: Long,
    ): GameController = RotateSolve3DController(staircase, sensory, baselineLatencyMs)

    @Composable
    override fun GameViewport(controller: GameController, modifier: Modifier) {
        val ctrl = controller as RotateSolve3DController
        val state by ctrl.uiState.collectAsState()

        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            GlowPill("REFERENCE SCULPTURE", MindyColors.FlexMagenta, selected = true)

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                ObsidianCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(210.dp),
                    cornerRadius = 22.dp,
                    borderColor = MindyColors.FlexMagenta.copy(alpha = 0.55f),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.radialGradient(
                                    colors = listOf(MindyColors.FlexMagenta.copy(alpha = 0.14f), Color.Transparent),
                                ),
                            ),
                    ) {
                        WireframeArmCanvas(state.baseArm, yawDeg = 22f, pitchDeg = 18f, color = MindyColors.FlexMagenta)
                    }
                }
                EllipticalContactShadow(width = 210.dp, height = 20.dp)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                listOf(
                    Triple("A", state.optionAArm, state.optionAYawDeg) to (true to state.optionAPitchDeg),
                    Triple("B", state.optionBArm, state.optionBYawDeg) to (false to state.optionBPitchDeg),
                ).forEach { (info, meta) ->
                        val (isA, pitchDeg) = meta
                        MachinedTouchPad(
                            accentColor = MindyColors.SpeedCyan,
                            onClick = { ctrl.pick(isA) },
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(0.95f),
                            cornerRadius = 20.dp,
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(8.dp),
                            ) {
                                Text(info.first, style = MaterialTheme.typography.labelSmall, color = MindyColors.SpeedCyan)
                                WireframeArmCanvas(info.second, yawDeg = info.third, pitchDeg = pitchDeg, color = MindyColors.SpeedCyan)
                            }
                        }
                    }
            }

            Text(
                state.lastFeedback,
                style = MaterialTheme.typography.bodyMedium,
                color = if (state.lastCorrect == true) MindyColors.LogicEmerald else MindyColors.SignalCoral,
            )
            Spacer(Modifier.height(2.dp))
        }
    }
}

@Composable
private fun WireframeArmCanvas(arm: List<Vec3>, yawDeg: Float, pitchDeg: Float, color: Color) {
    Canvas(modifier = Modifier.fillMaxSize().padding(14.dp)) {
        if (arm.isEmpty()) return@Canvas
        val yaw = (yawDeg * PI / 180.0).toFloat()
        val pitch = (pitchDeg * PI / 180.0).toFloat()
        val scale = size.minDimension * 0.28f
        val origin = Offset(size.width / 2f, size.height / 2f)

        val projected = arm.map { v ->
            val rx = v.x * cos(yaw) - v.z * sin(yaw)
            val rz = v.x * sin(yaw) + v.z * cos(yaw)
            val ry = v.y * cos(pitch) - rz * sin(pitch)
            Offset(origin.x + rx * scale, origin.y - ry * scale)
        }
        for (i in 0 until projected.size - 1) {
            drawLine(color, projected[i], projected[i + 1], 7.dp.toPx(), cap = StrokeCap.Round)
            drawLine(MindyColors.TextPrimary.copy(alpha = 0.45f), projected[i], projected[i + 1], 2.dp.toPx(), cap = StrokeCap.Round)
        }
        projected.forEachIndexed { idx, pt ->
            drawCircle(if (idx == projected.lastIndex) MindyColors.MemoryAmber else MindyColors.TextPrimary, 5.dp.toPx(), pt)
        }
    }
}
