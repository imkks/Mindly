package com.evertrail.mindy.engine.gamehost

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.mindy.core.designsystem.CategoryBadge
import com.evertrail.mindy.core.designsystem.CircularGlassIconButton
import com.evertrail.mindy.core.designsystem.GlowPill
import com.evertrail.mindy.core.designsystem.LocalMindyPalette
import com.evertrail.mindy.core.designsystem.MindyBodyFont
import com.evertrail.mindy.core.designsystem.MindyDisplayFont
import com.evertrail.mindy.core.designsystem.MindyGlassButton
import com.evertrail.mindy.core.designsystem.MindyMonoFont
import com.evertrail.mindy.core.designsystem.MindyMotion
import com.evertrail.mindy.core.designsystem.MindyPrimaryButton
import com.evertrail.mindy.core.designsystem.SessionStaircaseTraceChart
import com.evertrail.mindy.core.designsystem.VerticalStatDivider
import com.evertrail.mindy.core.designsystem.ZpdEquilibriumGauge
import com.evertrail.mindy.core.designsystem.accentColor
import com.evertrail.mindy.core.neuro.AdaptiveStaircase
import com.evertrail.mindy.core.neuro.DifficultyCurves
import com.evertrail.mindy.core.neuro.GameCatalog
import com.evertrail.mindy.core.neuro.StrategyCardCatalog
import com.evertrail.mindy.core.neuro.TelemetryCalculator
import com.evertrail.mindy.core.sensory.SensoryBridge
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private enum class HostPhase { BRIEFING, COUNTDOWN, PLAYING, PAUSED, SUMMARY }

@Composable
fun GameHostScreen(
    plugin: BrainGamePlugin,
    initialTier: Int,
    sensory: SensoryBridge,
    baselineLatencyMs: Long,
    onSessionFinished: (GameSummary, String) -> Unit,
    onBack: () -> Unit,
    ritualStepLabel: String? = null,
    onNextInRitual: (() -> Unit)? = null,
    initialSkillLevel: Float = initialTier.toFloat(),
    savedSkillBeforeDecay: Float = initialSkillLevel,
    sessionsPlayed: Int = 0,
    initialCustomStateFloat: Float? = null,
) {
    val palette = LocalMindyPalette.current
    val domainAccent = plugin.category.accentColor(palette)

    var selectedModeId by remember(plugin.id) {
        mutableStateOf(plugin.modes.firstOrNull()?.id ?: "standard")
    }
    var runKey by remember(plugin.id) { mutableIntStateOf(0) }
    var currentStartTier by remember(plugin.id) { mutableIntStateOf(initialTier) }
    var currentStartSkill by remember(plugin.id) { mutableFloatStateOf(initialSkillLevel.coerceAtLeast(1.0f)) }
    var currentSessionsPlayed by remember(plugin.id) { mutableIntStateOf(sessionsPlayed) }
    var currentCustomState by remember(plugin.id) { mutableStateOf(initialCustomStateFloat) }
    var phase by remember(plugin.id) { mutableStateOf(HostPhase.BRIEFING) }
    var countdown by remember(plugin.id, runKey) { mutableIntStateOf(3) }
    var savedSummary by remember(plugin.id, runKey) { mutableStateOf<GameSummary?>(null) }
    var didPersist by remember(plugin.id, runKey) { mutableStateOf(false) }
    var soundMuted by remember { mutableStateOf(sensory.audio.isMuted) }
    var hapticsOn by remember { mutableStateOf(sensory.haptics.isEnabled) }

    val sessionBundle = remember(plugin.id, selectedModeId, runKey) {
        val staircase = AdaptiveStaircase.continuous(
            initialSkill = currentStartSkill,
            sessionsPlayed = currentSessionsPlayed,
            warmupTrials = plugin.defaultWarmupTrials,
            customStateFloat = currentCustomState,
        )
        val ctrl = plugin.createController(
            modeId = selectedModeId,
            initialTier = staircase.currentTier,
            staircase = staircase,
            sensory = sensory,
            baselineLatencyMs = baselineLatencyMs,
        )
        staircase to ctrl
    }
    val staircase = sessionBundle.first
    val controller = sessionBundle.second

    val hudState by controller.hudState.collectAsState()
    val summary by controller.summary.collectAsState()
    var lastObservedTier by remember(plugin.id, runKey) { mutableIntStateOf(currentStartTier) }
    var tierDelta by remember(plugin.id, runKey) { mutableIntStateOf(0) }

    LaunchedEffect(hudState.currentTier, phase) {
        if (phase == HostPhase.PLAYING && hudState.currentTier != lastObservedTier) {
            tierDelta = hudState.currentTier - lastObservedTier
            lastObservedTier = hudState.currentTier
        } else if (phase != HostPhase.PLAYING) {
            if (phase == HostPhase.BRIEFING) {
                lastObservedTier = hudState.currentTier
            }
            tierDelta = 0
        }
    }

    LaunchedEffect(tierDelta) {
        if (tierDelta != 0) {
            delay(1400L)
            tierDelta = 0
        }
    }

    DisposableEffect(controller) {
        onDispose { controller.stop() }
    }

    LaunchedEffect(phase, runKey) {
        if (phase == HostPhase.COUNTDOWN) {
            countdown = 3
            while (countdown > 0) {
                sensory.haptics.rhythmPulse()
                delay(520L)
                countdown--
            }
            sensory.haptics.rhythmPulse()
            delay(340L)
            phase = HostPhase.PLAYING
            controller.start()
        }
    }

    LaunchedEffect(summary) {
        val result = summary
        if (result != null && !didPersist) {
            didPersist = true
            val enriched = result.copy(
                endTier = staircase.currentTier,
                endSkillLevel = staircase.skillLevel,
                customStateFloat = result.customStateFloat ?: staircase.customStateFloat,
            )
            savedSummary = enriched
            val strategy = StrategyCardCatalog.cardFor(enriched.gameId, enriched.accuracy)
            onSessionFinished(enriched, strategy)
            phase = HostPhase.SUMMARY
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.canvas),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            val contentPhase = if (phase == HostPhase.PAUSED) HostPhase.PLAYING else phase
            AnimatedContent(
                targetState = contentPhase,
                transitionSpec = {
                    (fadeIn(tween(MindyMotion.DurationMedium, easing = MindyMotion.Easing)) +
                        slideInVertically(tween(MindyMotion.DurationMedium, easing = MindyMotion.Easing)) { it / 32 })
                        .togetherWith(fadeOut(tween(MindyMotion.DurationFast, easing = MindyMotion.Easing)))
                },
                label = "hostPhase",
            ) { target ->
                when (target) {
                    HostPhase.BRIEFING -> {
                        BriefingView(
                            plugin = plugin,
                            domainAccent = domainAccent,
                            selectedModeId = selectedModeId,
                            initialTier = currentStartTier,
                            initialSkillLevel = currentStartSkill,
                            savedSkillBeforeDecay = if (runKey == 0) savedSkillBeforeDecay else currentStartSkill,
                            onModeSelected = { selectedModeId = it },
                            onStart = { phase = HostPhase.COUNTDOWN },
                            onBack = onBack,
                        )
                    }

                    HostPhase.COUNTDOWN -> {
                        CountdownView(
                            plugin = plugin,
                            domainAccent = domainAccent,
                            countdown = countdown,
                        )
                    }

                    HostPhase.PLAYING, HostPhase.PAUSED -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(palette.canvas),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    CircularGlassIconButton(
                                        size = 40.dp,
                                        onClick = {
                                            if (phase == HostPhase.PLAYING) {
                                                controller.pause()
                                                phase = HostPhase.PAUSED
                                            } else {
                                                controller.resume()
                                                phase = HostPhase.PLAYING
                                            }
                                        },
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Pause,
                                            contentDescription = "Pause",
                                            tint = palette.textPrimary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }

                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center,
                                    ) {
                                        Text(
                                            text = plugin.title,
                                            style = TextStyle(
                                                fontFamily = MindyDisplayFont,
                                                fontWeight = FontWeight.Medium,
                                                fontSize = 14.sp,
                                                lineHeight = 20.sp,
                                                color = palette.textPrimary,
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        Spacer(Modifier.size(8.dp))
                                        Text(
                                            text = DifficultyCurves.formatTierBadge(hudState.currentTier),
                                            style = TextStyle(
                                                fontFamily = MindyMonoFont,
                                                fontWeight = FontWeight.Normal,
                                                fontSize = 12.sp,
                                                lineHeight = 16.sp,
                                                fontFeatureSettings = "tnum",
                                                color = palette.textMuted,
                                            ),
                                            maxLines = 1,
                                        )
                                        AnimatedVisibility(
                                            visible = tierDelta != 0,
                                            enter = fadeIn(tween(MindyMotion.DurationFast, easing = MindyMotion.Easing)),
                                            exit = fadeOut(tween(MindyMotion.DurationFast, easing = MindyMotion.Easing)),
                                        ) {
                                            Text(
                                                text = if (tierDelta > 0) " ↑" else " ↓",
                                                style = TextStyle(
                                                    fontFamily = MindyMonoFont,
                                                    fontWeight = FontWeight.Medium,
                                                    fontSize = 12.sp,
                                                    lineHeight = 16.sp,
                                                    color = if (tierDelta > 0) palette.positive else palette.accent,
                                                ),
                                                maxLines = 1,
                                            )
                                        }
                                    }

                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = hudState.progressLabel.ifBlank { "Live" },
                                            style = TextStyle(
                                                fontFamily = MindyMonoFont,
                                                fontWeight = FontWeight.Medium,
                                                fontSize = 12.sp,
                                                lineHeight = 16.sp,
                                                fontFeatureSettings = "tnum",
                                                color = palette.textPrimary,
                                            ),
                                            maxLines = 1,
                                        )
                                        Text(
                                            text = "${hudState.accuracyPercent}%",
                                            style = TextStyle(
                                                fontFamily = MindyMonoFont,
                                                fontWeight = FontWeight.Medium,
                                                fontSize = 12.sp,
                                                lineHeight = 16.sp,
                                                fontFeatureSettings = "tnum",
                                                color = domainAccent,
                                            ),
                                            maxLines = 1,
                                        )
                                    }
                                }

                                val animatedProgress by animateFloatAsState(
                                    targetValue = hudState.progressFraction.coerceIn(0f, 1f),
                                    animationSpec = tween(MindyMotion.DurationMedium, easing = MindyMotion.Easing),
                                    label = "hudProgress",
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(2.dp)
                                        .background(palette.hairline),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(animatedProgress)
                                            .height(2.dp)
                                            .background(domainAccent),
                                    )
                                }
                            }

                            if (hudState.statusHint.isNotBlank()) {
                                Text(
                                    text = hudState.statusHint,
                                    style = TextStyle(
                                        fontFamily = MindyBodyFont,
                                        fontWeight = FontWeight.Normal,
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                        color = palette.textSecondary,
                                    ),
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 12.dp, start = 20.dp, end = 20.dp),
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                            ) {
                                plugin.GameViewport(
                                    controller = controller,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }

                    HostPhase.SUMMARY -> {
                        savedSummary?.let { result ->
                            SummaryView(
                                plugin = plugin,
                                domainAccent = domainAccent,
                                selectedModeId = selectedModeId,
                                startTier = currentStartTier,
                                startSkillLevel = currentStartSkill,
                                summary = result,
                                strategyCard = StrategyCardCatalog.cardFor(result.gameId, result.accuracy),
                                isAudioMuted = soundMuted,
                                onToggleAudio = {
                                    soundMuted = !soundMuted
                                    sensory.audio.isMuted = soundMuted
                                },
                                onPlayAgain = {
                                    currentStartTier = result.endTier
                                    currentStartSkill = result.endSkillLevel
                                    currentSessionsPlayed++
                                    currentCustomState = result.customStateFloat
                                    runKey++
                                    phase = HostPhase.COUNTDOWN
                                },
                                onBack = onBack,
                                ritualStepLabel = ritualStepLabel,
                                onNextInRitual = onNextInRitual,
                            )
                        }
                    }
                }
            }

            // Pause Overlay
            AnimatedVisibility(
                visible = phase == HostPhase.PAUSED,
                enter = fadeIn(tween(MindyMotion.DurationFast, easing = MindyMotion.Easing)),
                exit = fadeOut(tween(MindyMotion.DurationFast, easing = MindyMotion.Easing)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(palette.canvas.copy(alpha = 0.90f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp),
                        shape = RoundedCornerShape(16.dp),
                        color = palette.surfaceCard,
                        border = BorderStroke(1.dp, palette.hairlineStrong),
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "Paused",
                                    style = TextStyle(
                                        fontFamily = MindyDisplayFont,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 22.sp,
                                        lineHeight = 28.sp,
                                        color = palette.textPrimary,
                                    ),
                                )
                                Text(
                                    text = "Take a moment before continuing",
                                    style = TextStyle(
                                        fontFamily = MindyBodyFont,
                                        fontWeight = FontWeight.Normal,
                                        fontSize = 14.sp,
                                        lineHeight = 20.sp,
                                        color = palette.textSecondary,
                                    ),
                                    textAlign = TextAlign.Center,
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                GlowPill(
                                    text = if (soundMuted) "Sound off" else "Sound on",
                                    accentColor = palette.accent,
                                    selected = !soundMuted,
                                    onClick = {
                                        soundMuted = !soundMuted
                                        sensory.audio.isMuted = soundMuted
                                    },
                                )
                                GlowPill(
                                    text = if (hapticsOn) "Haptics on" else "Haptics off",
                                    accentColor = palette.accent,
                                    selected = hapticsOn,
                                    onClick = {
                                        hapticsOn = !hapticsOn
                                        sensory.haptics.isEnabled = hapticsOn
                                    },
                                )
                            }
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                MindyPrimaryButton(
                                    text = "Resume",
                                    accentColor = palette.accent,
                                    icon = Icons.Rounded.PlayArrow,
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = {
                                        controller.resume()
                                        phase = HostPhase.PLAYING
                                    },
                                )
                                MindyGlassButton(
                                    text = "Exit exercise",
                                    textColor = palette.textSecondary,
                                    modifier = Modifier.fillMaxWidth(),
                                    onClick = {
                                        controller.stop()
                                        onBack()
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CountdownView(
    plugin: BrainGamePlugin,
    domainAccent: Color,
    countdown: Int,
) {
    val palette = LocalMindyPalette.current
    val ringFraction by animateFloatAsState(
        targetValue = countdown.coerceIn(0, 3) / 3f,
        animationSpec = tween(MindyMotion.DurationSlow, easing = MindyMotion.Easing),
        label = "countdownRing",
    )
    val dialScale by animateFloatAsState(
        targetValue = if (countdown > 0) 1f else 1.02f,
        animationSpec = tween(MindyMotion.DurationSlow, easing = MindyMotion.Easing),
        label = "countdownScale",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CategoryBadge(
            label = plugin.category.displayName,
            accentColor = plugin.category.accentColor(palette),
        )
        Spacer(Modifier.height(24.dp))
        Box(
            modifier = Modifier
                .size(168.dp)
                .graphicsLayer {
                    scaleX = dialScale
                    scaleY = dialScale
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = 3.dp.toPx()
                val c = Offset(size.width / 2f, size.height / 2f)
                val r = size.minDimension * 0.44f
                drawCircle(
                    color = palette.surfaceCard,
                    radius = r,
                    center = c,
                )
                drawCircle(
                    color = palette.hairline,
                    radius = r,
                    center = c,
                    style = Stroke(stroke),
                )
                // 12 calibration scale ticks
                for (i in 0 until 12) {
                    val ang = i * (PI / 6.0)
                    val p0 = Offset(
                        c.x + (r * 0.86f * cos(ang)).toFloat(),
                        c.y + (r * 0.86f * sin(ang)).toFloat(),
                    )
                    val p1 = Offset(
                        c.x + (r * 0.94f * cos(ang)).toFloat(),
                        c.y + (r * 0.94f * sin(ang)).toFloat(),
                    )
                    drawLine(
                        color = if (i % 3 == 0) domainAccent.copy(alpha = 0.55f) else palette.hairlineStrong,
                        start = p0,
                        end = p1,
                        strokeWidth = 1.dp.toPx(),
                        cap = StrokeCap.Butt,
                    )
                }
                drawArc(
                    color = domainAccent,
                    startAngle = -90f,
                    sweepAngle = ringFraction * 360f,
                    useCenter = false,
                    style = Stroke(stroke, cap = StrokeCap.Butt),
                )
                // Foveal fixation crosshair on GO to anchor gaze before trial 1
                if (countdown == 0) {
                    val arm = 28.dp.toPx()
                    val gap = 22.dp.toPx()
                    val fxColor = domainAccent.copy(alpha = 0.55f)
                    drawLine(fxColor, Offset(c.x - arm - gap, c.y), Offset(c.x - gap, c.y), 1.5.dp.toPx())
                    drawLine(fxColor, Offset(c.x + gap, c.y), Offset(c.x + arm + gap, c.y), 1.5.dp.toPx())
                    drawLine(fxColor, Offset(c.x, c.y - arm - gap), Offset(c.x, c.y - gap), 1.5.dp.toPx())
                    drawLine(fxColor, Offset(c.x, c.y + gap), Offset(c.x, c.y + arm + gap), 1.5.dp.toPx())
                }
            }
            Text(
                text = if (countdown > 0) countdown.toString() else "GO",
                style = TextStyle(
                    fontFamily = MindyMonoFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = if (countdown > 0) 48.sp else 36.sp,
                    fontFeatureSettings = "tnum",
                    color = domainAccent,
                ),
            )
        }
        Spacer(Modifier.height(24.dp))
        Text(
            text = plugin.title,
            style = TextStyle(
                fontFamily = MindyDisplayFont,
                fontWeight = FontWeight.Medium,
                fontSize = 18.sp,
                lineHeight = 24.sp,
                color = palette.textPrimary,
            ),
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun BriefingView(
    plugin: BrainGamePlugin,
    domainAccent: Color,
    selectedModeId: String,
    initialTier: Int,
    initialSkillLevel: Float,
    savedSkillBeforeDecay: Float,
    onModeSelected: (String) -> Unit,
    onStart: () -> Unit,
    onBack: () -> Unit,
) {
    val palette = LocalMindyPalette.current
    val spec = remember(plugin.id) { GameCatalog.get(plugin.id) }
    val liveParams = remember(plugin.id, selectedModeId, initialSkillLevel) {
        plugin.describeParameters(initialSkillLevel, selectedModeId)
    }
    val wasEased = savedSkillBeforeDecay > initialSkillLevel + 0.05f

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        // Minimal Top Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            CircularGlassIconButton(onClick = onBack, size = 40.dp) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = palette.textPrimary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text = DifficultyCurves.formatTierLong(initialTier),
                style = TextStyle(
                    fontFamily = MindyMonoFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 13.sp,
                    lineHeight = 16.sp,
                    fontFeatureSettings = "tnum",
                    color = palette.textSecondary,
                ),
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Spacer(Modifier.height(8.dp))

            // Psychophysical Specimen Frame with bespoke CardPreviewGlyph
            Surface(
                modifier = Modifier.size(72.dp),
                shape = RoundedCornerShape(16.dp),
                color = if (palette.isDark) domainAccent.copy(alpha = 0.12f) else palette.surfaceElevated,
                border = BorderStroke(1.dp, domainAccent.copy(alpha = 0.28f)),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val b = 7.dp.toPx()
                        val pad = 6.dp.toPx()
                        val bracket = domainAccent.copy(alpha = 0.45f)
                        val sw = 1.dp.toPx()
                        // Top-left
                        drawLine(bracket, Offset(pad, pad), Offset(pad + b, pad), sw)
                        drawLine(bracket, Offset(pad, pad), Offset(pad, pad + b), sw)
                        // Top-right
                        drawLine(bracket, Offset(size.width - pad, pad), Offset(size.width - pad - b, pad), sw)
                        drawLine(bracket, Offset(size.width - pad, pad), Offset(size.width - pad, pad + b), sw)
                        // Bottom-left
                        drawLine(bracket, Offset(pad, size.height - pad), Offset(pad + b, size.height - pad), sw)
                        drawLine(bracket, Offset(pad, size.height - pad), Offset(pad, size.height - pad - b), sw)
                        // Bottom-right
                        drawLine(bracket, Offset(size.width - pad, size.height - pad), Offset(size.width - pad - b, size.height - pad), sw)
                        drawLine(bracket, Offset(size.width - pad, size.height - pad), Offset(size.width - pad, size.height - pad - b), sw)
                    }
                    plugin.CardPreviewGlyph(modifier = Modifier.size(44.dp))
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CategoryBadge(label = plugin.category.displayName, accentColor = domainAccent)
                Text(
                    text = plugin.title,
                    style = TextStyle(
                        fontFamily = MindyDisplayFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 28.sp,
                        lineHeight = 32.sp,
                        color = palette.textPrimary,
                    ),
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = spec.paradigm,
                    style = TextStyle(
                        fontFamily = MindyBodyFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = palette.textSecondary,
                    ),
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(4.dp))
                // Continuous tier & mastery scale
                val isMastery = initialTier > 10
                val filledCount = initialTier.coerceAtMost(10)
                val tierFrac = (initialSkillLevel - kotlin.math.floor(initialSkillLevel)).coerceIn(0f, 1f)
                Row(
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    repeat(10) { idx ->
                        val isCurrentPartial = !isMastery && idx == filledCount - 1 && tierFrac > 0.05f
                        if (isCurrentPartial) {
                            Box(
                                modifier = Modifier
                                    .size(width = 12.dp, height = 4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(palette.surfaceElevated),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(tierFrac.coerceIn(0.15f, 1f))
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(domainAccent),
                                )
                            }
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(width = 12.dp, height = 4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(
                                        when {
                                            idx < filledCount - 1 || isMastery -> domainAccent
                                            idx == filledCount - 1 -> domainAccent.copy(alpha = 0.7f)
                                            else -> palette.surfaceElevated
                                        },
                                    ),
                            )
                        }
                    }
                }
                Text(
                    text = if (isMastery) {
                        "Mastery $initialTier · Lvl ${DifficultyCurves.formatSkill(initialSkillLevel)} (Endless)"
                    } else {
                        "Tier $initialTier / 10 · Lvl ${DifficultyCurves.formatSkill(initialSkillLevel)}"
                    },
                    style = TextStyle(
                        fontFamily = MindyMonoFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        fontFeatureSettings = "tnum",
                        color = if (isMastery) domainAccent else palette.textMuted,
                    ),
                )
                if (wasEased) {
                    Text(
                        text = "Welcome back · warmed down ${DifficultyCurves.formatSkill(savedSkillBeforeDecay)} → ${DifficultyCurves.formatSkill(initialSkillLevel)}",
                        style = TextStyle(
                            fontFamily = MindyBodyFont,
                            fontWeight = FontWeight.Normal,
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            color = palette.textSecondary,
                        ),
                    )
                }
            }

            // Live Adaptive Parameters Card
            if (liveParams.isNotEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = palette.surfaceCard,
                    border = BorderStroke(1.dp, palette.hairline),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Active challenge parameters",
                            style = TextStyle(
                                fontFamily = MindyBodyFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                color = palette.textMuted,
                            ),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            liveParams.take(3).forEach { param ->
                                Surface(
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    color = palette.surfaceElevated,
                                    border = BorderStroke(1.dp, palette.hairline),
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp),
                                    ) {
                                        Text(
                                            text = param.value,
                                            style = TextStyle(
                                                fontFamily = MindyMonoFont,
                                                fontWeight = FontWeight.Medium,
                                                fontSize = 13.sp,
                                                lineHeight = 16.sp,
                                                fontFeatureSettings = "tnum",
                                                color = domainAccent,
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = param.label,
                                            style = TextStyle(
                                                fontFamily = MindyBodyFont,
                                                fontWeight = FontWeight.Normal,
                                                fontSize = 11.sp,
                                                lineHeight = 14.sp,
                                                color = palette.textSecondary,
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // How to play + Real-world transfer Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = palette.surfaceCard,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "How to play",
                        style = TextStyle(
                            fontFamily = MindyBodyFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = palette.textMuted,
                        ),
                    )
                    Text(
                        text = plugin.instructionSummary,
                        style = TextStyle(
                            fontFamily = MindyBodyFont,
                            fontWeight = FontWeight.Normal,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            color = palette.textPrimary,
                        ),
                    )
                    if (spec.realWorldApplication.isNotBlank()) {
                        HorizontalDivider(
                            color = palette.hairline,
                            thickness = 1.dp,
                            modifier = Modifier.padding(vertical = 4.dp),
                        )
                        Text(
                            text = "Real-world transfer",
                            style = TextStyle(
                                fontFamily = MindyBodyFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                color = palette.textMuted,
                            ),
                        )
                        Text(
                            text = spec.realWorldApplication,
                            style = TextStyle(
                                fontFamily = MindyBodyFont,
                                fontWeight = FontWeight.Normal,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                color = palette.textSecondary,
                            ),
                        )
                    }
                }
            }

            // Mode Selection
            if (plugin.modes.size > 1) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Mode",
                        style = TextStyle(
                            fontFamily = MindyBodyFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = palette.textMuted,
                        ),
                        modifier = Modifier.padding(start = 4.dp),
                    )
                    plugin.modes.forEach { mode ->
                        val selected = mode.id == selectedModeId
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onModeSelected(mode.id) },
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) palette.surfaceElevated else palette.surfaceCard,
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (selected) domainAccent else palette.hairline,
                            ),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Text(
                                        text = mode.label,
                                        style = TextStyle(
                                            fontFamily = MindyBodyFont,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 15.sp,
                                            lineHeight = 20.sp,
                                            color = if (selected) palette.textPrimary else palette.textSecondary,
                                        ),
                                    )
                                    Text(
                                        text = mode.description,
                                        style = TextStyle(
                                            fontFamily = MindyBodyFont,
                                            fontWeight = FontWeight.Normal,
                                            fontSize = 13.sp,
                                            lineHeight = 18.sp,
                                            color = palette.textSecondary,
                                        ),
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .border(
                                            width = if (selected) 6.dp else 1.5.dp,
                                            color = if (selected) domainAccent else palette.hairlineStrong,
                                            shape = CircleShape,
                                        ),
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }

        Spacer(Modifier.height(12.dp))
        MindyPrimaryButton(
            text = "Start session",
            accentColor = domainAccent,
            useHyperAmberGradient = false,
            icon = Icons.Rounded.PlayArrow,
            modifier = Modifier.fillMaxWidth(),
            onClick = onStart,
        )
    }
}

@Composable
private fun SummaryView(
    plugin: BrainGamePlugin,
    domainAccent: Color,
    selectedModeId: String,
    startTier: Int,
    startSkillLevel: Float,
    summary: GameSummary,
    strategyCard: String,
    isAudioMuted: Boolean,
    onToggleAudio: () -> Unit,
    onPlayAgain: () -> Unit,
    onBack: () -> Unit,
    ritualStepLabel: String? = null,
    onNextInRitual: (() -> Unit)? = null,
) {
    val palette = LocalMindyPalette.current
    val leveledUp = summary.endTier > startTier
    val skillDelta = summary.endSkillLevel - startSkillLevel
    val startParams = remember(plugin.id, selectedModeId, startSkillLevel) {
        plugin.describeParameters(startSkillLevel, selectedModeId)
    }
    val endParams = remember(plugin.id, selectedModeId, summary.endSkillLevel) {
        plugin.describeParameters(summary.endSkillLevel, selectedModeId)
    }
    val accPct = (summary.accuracy * 100f).roundToInt()
    val outcomeLabel = when {
        accPct in 76..86 -> "Inside target learning zone (76–86%)"
        accPct > 86 && skillDelta > 0.02f -> "Above target zone — level climbing"
        accPct > 86 -> "High accuracy — pick up pace to climb faster"
        else -> "Challenge calibrated — continue building rhythm"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        // Minimal Top Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularGlassIconButton(onClick = onBack, size = 40.dp) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Done",
                    tint = palette.textPrimary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text = "Session summary",
                style = TextStyle(
                    fontFamily = MindyDisplayFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    color = palette.textPrimary,
                ),
            )
            CircularGlassIconButton(
                onClick = onToggleAudio,
                active = !isAudioMuted,
                size = 40.dp,
            ) {
                Icon(
                    imageVector = if (isAudioMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = "Toggle audio",
                    tint = if (isAudioMuted) palette.textMuted else palette.textSecondary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(top = 20.dp, bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Surface(
                modifier = Modifier.size(48.dp),
                shape = RoundedCornerShape(12.dp),
                color = if (palette.isDark) domainAccent.copy(alpha = 0.14f) else palette.surfaceElevated,
                border = BorderStroke(1.dp, domainAccent.copy(alpha = 0.25f)),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    plugin.CardPreviewGlyph(modifier = Modifier.size(28.dp))
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CategoryBadge(label = plugin.category.displayName, accentColor = domainAccent)
                    if (leveledUp) {
                        Text(
                            text = "Tier up · ${DifficultyCurves.formatTierBadge(startTier)} → ${DifficultyCurves.formatTierBadge(summary.endTier)}",
                            style = TextStyle(
                                fontFamily = MindyMonoFont,
                                fontWeight = FontWeight.Normal,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                fontFeatureSettings = "tnum",
                                color = palette.positive,
                            ),
                        )
                    } else if (kotlin.math.abs(skillDelta) >= 0.05f) {
                        val deltaStr = String.format(java.util.Locale.US, "%+.1f", skillDelta)
                        Text(
                            text = "Lvl ${DifficultyCurves.formatSkill(startSkillLevel)} → ${DifficultyCurves.formatSkill(summary.endSkillLevel)} ($deltaStr)",
                            style = TextStyle(
                                fontFamily = MindyMonoFont,
                                fontWeight = FontWeight.Normal,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                fontFeatureSettings = "tnum",
                                color = if (skillDelta > 0f) palette.positive else palette.textSecondary,
                            ),
                        )
                    }
                }
                Text(
                    text = plugin.title,
                    style = TextStyle(
                        fontFamily = MindyDisplayFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 22.sp,
                        lineHeight = 28.sp,
                        color = palette.textPrimary,
                    ),
                    textAlign = TextAlign.Center,
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "$accPct%",
                    style = TextStyle(
                        fontFamily = MindyMonoFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 44.sp,
                        lineHeight = 48.sp,
                        fontFeatureSettings = "tnum",
                        color = if (accPct >= 78) palette.positive else domainAccent,
                    ),
                )
                Text(
                    text = outcomeLabel,
                    style = TextStyle(
                        fontFamily = MindyBodyFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = palette.textSecondary,
                    ),
                    textAlign = TextAlign.Center,
                )
            }

            // ZPD Equilibrium Gauge Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = palette.surfaceCard,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                ZpdEquilibriumGauge(
                    accuracyPercent = accPct,
                    accentColor = domainAccent,
                    modifier = Modifier.padding(16.dp),
                )
            }

            // 3-Column Metrics Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = palette.surfaceCard,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 16.dp, horizontal = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        MetricCol(
                            label = "Median RT",
                            value = if (summary.medianRtMs > 0L) "${summary.medianRtMs} ms" else "—",
                            color = palette.textPrimary,
                        )
                    }
                    VerticalStatDivider()
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        MetricCol(
                            label = "Trials",
                            value = "${summary.trials.size}",
                            color = palette.textPrimary,
                        )
                    }
                    VerticalStatDivider()
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        MetricCol(
                            label = "End level",
                            value = "${DifficultyCurves.formatTierBadge(summary.endTier)} · ${DifficultyCurves.formatSkill(summary.endSkillLevel)}",
                            color = domainAccent,
                        )
                    }
                }
            }

            if (summary.trials.size >= 3) {
                val stability = remember(summary.trials) {
                    TelemetryCalculator.computeFocusStability(summary.trials)
                }
                val driftMs = remember(summary.trials) {
                    val validRts = summary.trials
                        .filter { it.isCorrect && !it.isStopTrial && it.reactionTimeMs > 0L }
                        .map { it.reactionTimeMs }
                    if (validRts.size < 6) {
                        null
                    } else {
                        val half = validRts.size / 2
                        val first = validRts.subList(0, half).sorted()
                        val second = validRts.subList(half, validRts.size).sorted()
                        val firstMed = first[first.size / 2]
                        val secondMed = second[second.size / 2]
                        (secondMed - firstMed).toInt()
                    }
                }
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = palette.surfaceCard,
                    border = BorderStroke(1.dp, palette.hairline),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Session staircase & RT",
                                style = TextStyle(
                                    fontFamily = MindyBodyFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    color = palette.textMuted,
                                ),
                            )
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (stability != null) {
                                    Text(
                                        text = "IIV $stability",
                                        style = TextStyle(
                                            fontFamily = MindyMonoFont,
                                            fontWeight = FontWeight.Normal,
                                            fontSize = 11.sp,
                                            lineHeight = 14.sp,
                                            fontFeatureSettings = "tnum",
                                            color = palette.textSecondary,
                                        ),
                                    )
                                }
                                if (driftMs != null) {
                                    val prefix = if (driftMs > 0) "+" else ""
                                    val driftColor = when {
                                        driftMs <= 0 -> palette.positive
                                        driftMs > 25 -> palette.accent
                                        else -> palette.textSecondary
                                    }
                                    Text(
                                        text = "$prefix$driftMs ms drift",
                                        style = TextStyle(
                                            fontFamily = MindyMonoFont,
                                            fontWeight = FontWeight.Normal,
                                            fontSize = 11.sp,
                                            lineHeight = 14.sp,
                                            fontFeatureSettings = "tnum",
                                            color = driftColor,
                                        ),
                                    )
                                }
                            }
                        }
                        SessionStaircaseTraceChart(
                            trials = summary.trials,
                            accentColor = domainAccent,
                        )
                    }
                }
            }

            if (endParams.isNotEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = palette.surfaceCard,
                    border = BorderStroke(1.dp, palette.hairline),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Parameters adapted for next session",
                            style = TextStyle(
                                fontFamily = MindyBodyFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                color = palette.textMuted,
                            ),
                        )
                        endParams.forEachIndexed { idx, endP ->
                            val startVal = startParams.getOrNull(idx)?.value
                            val changed = startVal != null && startVal != endP.value
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = endP.label,
                                    style = TextStyle(
                                        fontFamily = MindyBodyFont,
                                        fontWeight = FontWeight.Normal,
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp,
                                        color = palette.textSecondary,
                                    ),
                                )
                                Text(
                                    text = if (changed) "$startVal → ${endP.value}" else endP.value,
                                    style = TextStyle(
                                        fontFamily = MindyMonoFont,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp,
                                        fontFeatureSettings = "tnum",
                                        color = when {
                                            changed && skillDelta > 0f -> palette.positive
                                            changed && skillDelta < 0f -> palette.accent
                                            else -> palette.textPrimary
                                        },
                                    ),
                                )
                            }
                            if (idx < endParams.lastIndex) {
                                HorizontalDivider(color = palette.hairline)
                            }
                        }
                    }
                }
            }

            if (summary.customMetricLabel != null && summary.customMetricValue != null) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = palette.surfaceCard,
                    border = BorderStroke(1.dp, palette.hairline),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = summary.customMetricLabel,
                            style = TextStyle(
                                fontFamily = MindyBodyFont,
                                fontWeight = FontWeight.Normal,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                color = palette.textSecondary,
                            ),
                        )
                        Text(
                            text = summary.customMetricValue,
                            style = TextStyle(
                                fontFamily = MindyMonoFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.sp,
                                lineHeight = 18.sp,
                                fontFeatureSettings = "tnum",
                                color = palette.textPrimary,
                            ),
                        )
                    }
                }
            }

            if (summary.biasInsights.isNotEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = palette.surfaceCard,
                    border = BorderStroke(1.dp, palette.hairline),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "Bias report",
                            style = TextStyle(
                                fontFamily = MindyBodyFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                color = palette.textMuted,
                            ),
                        )
                        summary.biasInsights.forEachIndexed { idx, insight ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = insight.title,
                                        style = TextStyle(
                                            fontFamily = MindyBodyFont,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 14.sp,
                                            lineHeight = 20.sp,
                                            color = palette.textPrimary,
                                        ),
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = "${insight.severityPercent}%",
                                        style = TextStyle(
                                            fontFamily = MindyMonoFont,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 13.sp,
                                            lineHeight = 18.sp,
                                            fontFeatureSettings = "tnum",
                                            color = palette.accent,
                                        ),
                                    )
                                }
                                Text(
                                    text = insight.detail,
                                    style = TextStyle(
                                        fontFamily = MindyBodyFont,
                                        fontWeight = FontWeight.Normal,
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp,
                                        color = palette.textSecondary,
                                    ),
                                )
                            }
                            if (idx < summary.biasInsights.lastIndex) {
                                HorizontalDivider(color = palette.hairline)
                            }
                        }
                    }
                }
            }

            // Takeaway Strategy Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = palette.surfaceCard,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Takeaway strategy",
                        style = TextStyle(
                            fontFamily = MindyBodyFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = palette.textMuted,
                        ),
                    )
                    Text(
                        text = strategyCard,
                        style = TextStyle(
                            fontFamily = MindyBodyFont,
                            fontWeight = FontWeight.Normal,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = palette.textPrimary,
                        ),
                    )
                }
            }
        }

        // Bottom Action Area
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (onNextInRitual != null) {
                MindyPrimaryButton(
                    text = ritualStepLabel ?: "Next exercise",
                    accentColor = domainAccent,
                    useHyperAmberGradient = false,
                    icon = Icons.Rounded.PlayArrow,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onNextInRitual,
                )
                MindyGlassButton(
                    text = "Replay exercise",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onPlayAgain,
                )
            } else {
                MindyPrimaryButton(
                    text = "Play again",
                    accentColor = domainAccent,
                    useHyperAmberGradient = false,
                    icon = Icons.Rounded.Refresh,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onPlayAgain,
                )
                MindyGlassButton(
                    text = "Done",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onBack,
                )
            }
        }
    }
}

@Composable
private fun MetricCol(label: String, value: String, color: Color) {
    val palette = LocalMindyPalette.current
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = value,
            style = TextStyle(
                fontFamily = MindyMonoFont,
                fontWeight = FontWeight.Medium,
                fontSize = 20.sp,
                lineHeight = 24.sp,
                fontFeatureSettings = "tnum",
                color = color,
            ),
        )
        Text(
            text = label,
            style = TextStyle(
                fontFamily = MindyBodyFont,
                fontWeight = FontWeight.Normal,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                color = palette.textMuted,
            ),
        )
    }
}
