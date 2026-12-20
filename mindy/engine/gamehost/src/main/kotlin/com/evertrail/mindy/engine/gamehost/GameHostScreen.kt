package com.evertrail.mindy.engine.gamehost

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Psychology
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.mindy.core.designsystem.CategoryBadge
import com.evertrail.mindy.core.designsystem.CircularGlassIconButton
import com.evertrail.mindy.core.designsystem.GameIconCatalog
import com.evertrail.mindy.core.designsystem.GlowPill
import com.evertrail.mindy.core.designsystem.LocalMindyPalette
import com.evertrail.mindy.core.designsystem.MindyBodyFont
import com.evertrail.mindy.core.designsystem.MindyDisplayFont
import com.evertrail.mindy.core.designsystem.MindyGlassButton
import com.evertrail.mindy.core.designsystem.MindyPrimaryButton
import com.evertrail.mindy.core.designsystem.VerticalStatDivider
import com.evertrail.mindy.core.designsystem.accentColor
import com.evertrail.mindy.core.neuro.AdaptiveStaircase
import com.evertrail.mindy.core.neuro.GameCatalog
import com.evertrail.mindy.core.neuro.StrategyCardCatalog
import com.evertrail.mindy.core.sensory.SensoryBridge
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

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
) {
    val palette = LocalMindyPalette.current
    val domainAccent = plugin.category.accentColor(palette)

    var selectedModeId by remember(plugin.id) {
        mutableStateOf(plugin.modes.firstOrNull()?.id ?: "standard")
    }
    var runKey by remember(plugin.id) { mutableIntStateOf(0) }
    var currentStartTier by remember(plugin.id) { mutableIntStateOf(initialTier) }
    var phase by remember(plugin.id) { mutableStateOf(HostPhase.BRIEFING) }
    var countdown by remember(plugin.id, runKey) { mutableIntStateOf(3) }
    var savedSummary by remember(plugin.id, runKey) { mutableStateOf<GameSummary?>(null) }
    var didPersist by remember(plugin.id, runKey) { mutableStateOf(false) }
    var soundMuted by remember { mutableStateOf(sensory.audio.isMuted) }
    var hapticsOn by remember { mutableStateOf(sensory.haptics.isEnabled) }

    val controller = remember(plugin.id, selectedModeId, runKey) {
        val staircase = AdaptiveStaircase(initialTier = currentStartTier)
        plugin.createController(
            modeId = selectedModeId,
            initialTier = currentStartTier,
            staircase = staircase,
            sensory = sensory,
            baselineLatencyMs = baselineLatencyMs,
        )
    }

    val hudState by controller.hudState.collectAsState()
    val summary by controller.summary.collectAsState()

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
            phase = HostPhase.PLAYING
            controller.start()
        }
    }

    LaunchedEffect(summary) {
        val result = summary
        if (result != null && !didPersist) {
            didPersist = true
            savedSummary = result
            val strategy = StrategyCardCatalog.cardFor(result.gameId, result.accuracy)
            onSessionFinished(result, strategy)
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
                    (fadeIn(tween(220)) + slideInVertically(tween(220)) { it / 32 })
                        .togetherWith(fadeOut(tween(150)))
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
                            // Full-Match Matte Gameplay Header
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
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    CircularGlassIconButton(
                                        size = 38.dp,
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
                                            text = plugin.title.uppercase(),
                                            fontFamily = MindyDisplayFont,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.sp,
                                            letterSpacing = 0.9.sp,
                                            color = palette.textPrimary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        Spacer(Modifier.size(8.dp))
                                        Surface(
                                            shape = RoundedCornerShape(999.dp),
                                            color = domainAccent.copy(alpha = 0.14f),
                                            border = BorderStroke(1.dp, domainAccent.copy(alpha = 0.4f)),
                                        ) {
                                            Text(
                                                text = "T${hudState.currentTier}",
                                                fontFamily = MindyBodyFont,
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 11.sp,
                                                color = domainAccent,
                                                maxLines = 1,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                            )
                                        }
                                    }

                                    Column(horizontalAlignment = Alignment.End) {
                                        Text(
                                            text = hudState.progressLabel.ifBlank { "Live" },
                                            fontFamily = MindyDisplayFont,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 12.sp,
                                            color = palette.textPrimary,
                                            maxLines = 1,
                                        )
                                        Text(
                                            text = "${hudState.accuracyPercent}%",
                                            fontFamily = MindyBodyFont,
                                            fontWeight = FontWeight.Medium,
                                            fontSize = 11.sp,
                                            color = domainAccent,
                                            maxLines = 1,
                                        )
                                    }
                                }

                                val animatedProgress by animateFloatAsState(
                                    targetValue = hudState.progressFraction.coerceIn(0f, 1f),
                                    animationSpec = tween(220, easing = FastOutSlowInEasing),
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
                                    fontFamily = MindyBodyFont,
                                    fontSize = 12.sp,
                                    color = palette.textSecondary,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 10.dp, start = 20.dp, end = 20.dp),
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
                                startTier = currentStartTier,
                                summary = result,
                                strategyCard = StrategyCardCatalog.cardFor(result.gameId, result.accuracy),
                                isAudioMuted = soundMuted,
                                onToggleAudio = {
                                    soundMuted = !soundMuted
                                    sensory.audio.isMuted = soundMuted
                                },
                                onPlayAgain = {
                                    currentStartTier = result.endTier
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

            // Clean Matte Pause Overlay
            AnimatedVisibility(
                visible = phase == HostPhase.PAUSED,
                enter = fadeIn(tween(180)),
                exit = fadeOut(tween(150)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(palette.canvas.copy(alpha = 0.88f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp),
                        shape = RoundedCornerShape(24.dp),
                        color = palette.surfaceCard,
                        border = BorderStroke(1.dp, palette.hairlineStrong),
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Text(
                                text = "Paused",
                                fontFamily = MindyDisplayFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 24.sp,
                                color = palette.textPrimary,
                            )
                            Text(
                                text = "Take a moment before continuing.",
                                fontFamily = MindyBodyFont,
                                fontSize = 14.sp,
                                color = palette.textSecondary,
                                textAlign = TextAlign.Center,
                            )
                            Row(
                                modifier = Modifier.padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                GlowPill(
                                    text = if (soundMuted) "Sound Off" else "Sound On",
                                    accentColor = if (soundMuted) palette.textMuted else palette.speedCyan,
                                    selected = !soundMuted,
                                    onClick = {
                                        soundMuted = !soundMuted
                                        sensory.audio.isMuted = soundMuted
                                    },
                                )
                                GlowPill(
                                    text = if (hapticsOn) "Haptics On" else "Haptics Off",
                                    accentColor = if (hapticsOn) palette.ritualVioletSoft else palette.textMuted,
                                    selected = hapticsOn,
                                    onClick = {
                                        hapticsOn = !hapticsOn
                                        sensory.haptics.isEnabled = hapticsOn
                                    },
                                )
                            }
                            MindyPrimaryButton(
                                text = "Resume",
                                accentColor = palette.ritualViolet,
                                icon = Icons.Rounded.PlayArrow,
                                height = 50.dp,
                                modifier = Modifier.fillMaxWidth(),
                                onClick = {
                                    controller.resume()
                                    phase = HostPhase.PLAYING
                                },
                            )
                            MindyGlassButton(
                                text = "Exit Exercise",
                                textColor = palette.textSecondary,
                                height = 48.dp,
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

@Composable
private fun CountdownView(
    plugin: BrainGamePlugin,
    domainAccent: Color,
    countdown: Int,
) {
    val palette = LocalMindyPalette.current
    val ringFraction by animateFloatAsState(
        targetValue = (countdown.coerceIn(0, 3) / 3f),
        animationSpec = tween(durationMillis = 440, easing = FastOutSlowInEasing),
        label = "countdownRing",
    )
    val pulseScale by animateFloatAsState(
        targetValue = if (countdown > 0) 1f else 1.08f,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "countdownScale",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CategoryBadge(label = plugin.category.displayName, accentColor = domainAccent)
        Spacer(Modifier.height(28.dp))
        Box(
            modifier = Modifier
                .size(168.dp)
                .graphicsLayer {
                    scaleX = pulseScale
                    scaleY = pulseScale
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = 4.dp.toPx()
                drawCircle(
                    color = palette.surfaceCard,
                    radius = size.minDimension * 0.44f,
                )
                drawCircle(
                    color = palette.hairline,
                    radius = size.minDimension * 0.44f,
                    style = Stroke(stroke),
                )
                drawArc(
                    color = domainAccent,
                    startAngle = -90f,
                    sweepAngle = ringFraction * 360f,
                    useCenter = false,
                    style = Stroke(stroke, cap = StrokeCap.Round),
                )
            }
            Text(
                text = if (countdown > 0) countdown.toString() else "GO",
                fontFamily = MindyDisplayFont,
                fontSize = if (countdown > 0) 56.sp else 42.sp,
                fontWeight = FontWeight.Bold,
                color = domainAccent,
            )
        }
        Spacer(Modifier.height(24.dp))
        Text(
            text = plugin.title,
            fontFamily = MindyDisplayFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 20.sp,
            color = palette.textPrimary,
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
    onModeSelected: (String) -> Unit,
    onStart: () -> Unit,
    onBack: () -> Unit,
) {
    val palette = LocalMindyPalette.current
    val spec = remember(plugin.id) { GameCatalog.get(plugin.id) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        // Minimal Top Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            CircularGlassIconButton(onClick = onBack, size = 38.dp) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = palette.textPrimary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = domainAccent.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, domainAccent.copy(alpha = 0.35f)),
            ) {
                Text(
                    text = "Tier $initialTier",
                    fontFamily = MindyBodyFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = domainAccent,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            Spacer(Modifier.height(10.dp))

            // Flat Matte Icon Badge
            Surface(
                modifier = Modifier.size(80.dp),
                shape = RoundedCornerShape(22.dp),
                color = domainAccent.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, domainAccent.copy(alpha = 0.30f)),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = GameIconCatalog.iconFor(plugin.id),
                        contentDescription = plugin.title,
                        tint = domainAccent,
                        modifier = Modifier.size(36.dp),
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                CategoryBadge(label = plugin.category.displayName, accentColor = domainAccent)
                Text(
                    text = plugin.title,
                    fontFamily = MindyDisplayFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 28.sp,
                    color = palette.textPrimary,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = spec.paradigm,
                    fontFamily = MindyBodyFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                    color = domainAccent,
                    textAlign = TextAlign.Center,
                )
            }

            // How to Play Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = palette.surfaceCard,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "HOW TO PLAY",
                        fontFamily = MindyBodyFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.sp,
                        letterSpacing = 0.9.sp,
                        color = palette.textMuted,
                    )
                    Text(
                        text = plugin.instructionSummary,
                        fontFamily = MindyBodyFont,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = palette.textPrimary,
                    )
                }
            }

            // Mode Selection
            if (plugin.modes.size > 1) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "MODE",
                        fontFamily = MindyBodyFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 10.sp,
                        letterSpacing = 0.9.sp,
                        color = palette.textMuted,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                    plugin.modes.forEach { mode ->
                        val selected = mode.id == selectedModeId
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .clickable { onModeSelected(mode.id) },
                            shape = RoundedCornerShape(16.dp),
                            color = if (selected) domainAccent.copy(alpha = 0.08f) else palette.surfaceCard,
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) domainAccent.copy(alpha = 0.65f) else palette.hairline,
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
                                    verticalArrangement = Arrangement.spacedBy(3.dp),
                                ) {
                                    Text(
                                        text = mode.label,
                                        fontFamily = MindyDisplayFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 15.sp,
                                        color = if (selected) palette.textPrimary else palette.textSecondary,
                                    )
                                    Text(
                                        text = mode.description,
                                        fontFamily = MindyBodyFont,
                                        fontSize = 13.sp,
                                        lineHeight = 18.sp,
                                        color = palette.textSecondary,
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

        Spacer(Modifier.height(10.dp))
        MindyPrimaryButton(
            text = "Start Session",
            accentColor = palette.ritualViolet,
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
    startTier: Int,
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
    val accPct = (summary.accuracy * 100f).roundToInt()
    val outcomeLabel = when {
        accPct in 78..88 -> "Inside target learning zone (78–82%)"
        accPct > 88 -> "Strong precision — staircase adjusting up"
        else -> "Challenge calibrated — keep building rhythm"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        // Minimal Top Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircularGlassIconButton(onClick = onBack, size = 38.dp) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Done",
                    tint = palette.textPrimary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Text(
                text = "Session Summary",
                fontFamily = MindyDisplayFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = palette.textPrimary,
            )
            CircularGlassIconButton(
                onClick = onToggleAudio,
                active = !isAudioMuted,
                accentColor = palette.speedCyan,
                size = 38.dp,
            ) {
                Icon(
                    imageVector = if (isAudioMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                    contentDescription = "Toggle audio",
                    tint = if (isAudioMuted) palette.textMuted else palette.textPrimary,
                    modifier = Modifier.size(17.dp),
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(top = 18.dp, bottom = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Surface(
                modifier = Modifier.size(56.dp),
                shape = RoundedCornerShape(16.dp),
                color = domainAccent.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, domainAccent.copy(alpha = 0.30f)),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = GameIconCatalog.iconFor(plugin.id),
                        contentDescription = null,
                        tint = domainAccent,
                        modifier = Modifier.size(26.dp),
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CategoryBadge(label = plugin.category.displayName, accentColor = domainAccent)
                    if (leveledUp) {
                        CategoryBadge(
                            label = "Tier Up T$startTier → T${summary.endTier}",
                            accentColor = palette.flexEmerald,
                        )
                    }
                }
                Text(
                    text = plugin.title,
                    fontFamily = MindyDisplayFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp,
                    color = palette.textPrimary,
                    textAlign = TextAlign.Center,
                )
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "$accPct%",
                    fontFamily = MindyDisplayFont,
                    fontSize = 48.sp,
                    fontWeight = FontWeight.Bold,
                    color = domainAccent,
                )
                Text(
                    text = outcomeLabel,
                    fontFamily = MindyBodyFont,
                    fontSize = 13.sp,
                    color = palette.textSecondary,
                    textAlign = TextAlign.Center,
                )
            }

            // 3-Column Metrics Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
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
                            label = "MEDIAN RT",
                            value = if (summary.medianRtMs > 0L) "${summary.medianRtMs} ms" else "—",
                            color = palette.textPrimary,
                        )
                    }
                    VerticalStatDivider()
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        MetricCol(
                            label = "TRIALS",
                            value = "${summary.trials.size}",
                            color = palette.textPrimary,
                        )
                    }
                    VerticalStatDivider()
                    Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        MetricCol(
                            label = "END TIER",
                            value = "T${summary.endTier}",
                            color = domainAccent,
                        )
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
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = summary.customMetricLabel.uppercase(),
                            fontFamily = MindyBodyFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            letterSpacing = 0.8.sp,
                            color = palette.textMuted,
                        )
                        Text(
                            text = summary.customMetricValue,
                            fontFamily = MindyDisplayFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = domainAccent,
                        )
                    }
                }
            }

            if (summary.biasInsights.isNotEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = palette.surfaceCard,
                    border = BorderStroke(1.dp, palette.activityOrange.copy(alpha = 0.35f)),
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
                            CategoryBadge(label = "Bias Report", accentColor = palette.activityOrange)
                            Icon(
                                imageVector = Icons.Rounded.Psychology,
                                contentDescription = null,
                                tint = palette.activityOrange,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        summary.biasInsights.forEachIndexed { idx, insight ->
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = insight.title,
                                        fontFamily = MindyDisplayFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 14.sp,
                                        color = palette.textPrimary,
                                        modifier = Modifier.weight(1f),
                                    )
                                    Text(
                                        text = "${insight.severityPercent}%",
                                        fontFamily = MindyDisplayFont,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        color = palette.activityOrange,
                                    )
                                }
                                Text(
                                    text = insight.detail,
                                    fontFamily = MindyBodyFont,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                    color = palette.textSecondary,
                                )
                            }
                            if (idx < summary.biasInsights.lastIndex) {
                                HorizontalDivider(color = palette.hairline)
                            }
                        }
                    }
                }
            }

            // Real-World Strategy Card
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = palette.surfaceCard,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CategoryBadge(label = "Takeaway Strategy", accentColor = palette.ritualVioletSoft)
                        Icon(
                            imageVector = Icons.Rounded.Lightbulb,
                            contentDescription = null,
                            tint = palette.ritualVioletSoft,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                    Text(
                        text = strategyCard,
                        fontFamily = MindyBodyFont,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = palette.textPrimary,
                    )
                }
            }
        }

        // Fixed Bottom Action Area
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (onNextInRitual != null) {
                MindyPrimaryButton(
                    text = ritualStepLabel ?: "Next Exercise",
                    accentColor = palette.ritualViolet,
                    icon = Icons.Rounded.PlayArrow,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onNextInRitual,
                )
                MindyGlassButton(
                    text = "Replay Exercise",
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onPlayAgain,
                )
            } else {
                MindyPrimaryButton(
                    text = "Play Again",
                    accentColor = palette.ritualViolet,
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
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = value,
            fontFamily = MindyDisplayFont,
            fontWeight = FontWeight.Bold,
            fontSize = 20.sp,
            color = color,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            fontFamily = MindyBodyFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 10.sp,
            letterSpacing = 0.7.sp,
            color = palette.textMuted,
        )
    }
}
