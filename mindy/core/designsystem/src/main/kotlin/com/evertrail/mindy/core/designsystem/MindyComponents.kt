package com.evertrail.mindy.core.designsystem

import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt

@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }
}

@Composable
fun ObsidianCard(
    modifier: Modifier = Modifier,
    borderColor: Color = MindyColors.Hairline,
    backgroundColor: Color = MindyColors.SurfaceCard,
    cornerRadius: Dp = 16.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalMindyPalette.current
    val shape = RoundedCornerShape(cornerRadius)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && onClick != null) 0.98f else 1f,
        animationSpec = tween(MindyMotion.DurationFast, easing = MindyMotion.Easing),
        label = "cardScale",
    )

    val resolvedBg = if (backgroundColor == MindyColors.SurfaceCard) palette.surfaceCard else backgroundColor
    val resolvedBorder = if (borderColor == MindyColors.Hairline) palette.hairline else borderColor

    Surface(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            ),
        shape = shape,
        color = resolvedBg,
        border = BorderStroke(1.dp, resolvedBorder),
    ) {
        Column(content = content)
    }
}

@Composable
fun AmbientNeuralBackdrop(
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMindyPalette.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.canvas),
    )
}

@Composable
fun GlossyIconTile(
    accentColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    cornerRadius: Dp = 8.dp,
    amberStyle: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val palette = LocalMindyPalette.current
    val shape = RoundedCornerShape(cornerRadius)
    Surface(
        modifier = modifier.size(size),
        shape = shape,
        color = palette.surfaceElevated,
        border = BorderStroke(1.dp, palette.hairline),
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
            content = content,
        )
    }
}

@Composable
fun SegmentedEnergyBar(
    fraction: Float,
    accentColor: Color,
    modifier: Modifier = Modifier,
    segments: Int = 10,
    height: Dp = 8.dp,
) {
    val palette = LocalMindyPalette.current
    val clamped = fraction.coerceIn(0f, 1f)
    val filledCount = (clamped * segments).roundToInt()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(height),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        repeat(segments) { index ->
            val filled = index < filledCount
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(4.dp))
                    .background(if (filled) accentColor else palette.surfaceElevated),
            )
        }
    }
}

@Composable
fun EllipticalContactShadow(
    modifier: Modifier = Modifier,
    width: Dp = 140.dp,
    height: Dp = 8.dp,
) {
    Spacer(modifier = modifier.width(width).height(height.coerceAtMost(8.dp)))
}

@Composable
fun MachinedTouchPad(
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 104.dp,
    active: Boolean = false,
    enabled: Boolean = true,
    cornerRadius: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalMindyPalette.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.97f else 1f,
        animationSpec = tween(MindyMotion.DurationFast, easing = MindyMotion.Easing),
        label = "padScale",
    )
    val shape = RoundedCornerShape(cornerRadius)
    val bg by animateColorAsState(
        targetValue = when {
            active || pressed -> accentColor.copy(alpha = 0.14f)
            else -> palette.surfaceCard
        },
        animationSpec = tween(MindyMotion.DurationFast, easing = MindyMotion.Easing),
        label = "padBg",
    )
    val border by animateColorAsState(
        targetValue = when {
            active || pressed -> accentColor
            else -> palette.hairline
        },
        animationSpec = tween(MindyMotion.DurationFast, easing = MindyMotion.Easing),
        label = "padBorder",
    )

    Surface(
        modifier = modifier
            .height(height)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.45f
            }
            .clip(shape)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        shape = shape,
        color = bg,
        border = BorderStroke(if (active) 1.5.dp else 1.dp, border),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            content = content,
        )
    }
}

@Composable
fun AnimatedAccuracyRing(
    accuracy: Float,
    accentColor: Color,
    modifier: Modifier = Modifier,
    strokeWidth: Dp = 8.dp,
    secondaryColor: Color = MindyColors.LogicEmerald,
    numberColor: Color = MindyColors.TextPrimary,
) {
    val palette = LocalMindyPalette.current
    var target by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(accuracy) { target = accuracy.coerceIn(0f, 1f) }
    val sweep by animateFloatAsState(
        targetValue = target * 360f,
        animationSpec = tween(MindyMotion.DurationSlow, easing = MindyMotion.Easing),
        label = "ringSweep",
    )
    val resolvedNumberColor = if (numberColor == MindyColors.TextPrimary) palette.textPrimary else numberColor

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = strokeWidth.toPx()
            drawArc(
                color = palette.surfaceElevated,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = stroke, cap = StrokeCap.Butt),
            )
            drawArc(
                color = accentColor,
                startAngle = -90f,
                sweepAngle = sweep,
                useCenter = false,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "${(accuracy * 100f).roundToInt()}%",
                style = TextStyle(
                    fontFamily = MindyMonoFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 24.sp,
                    lineHeight = 28.sp,
                    fontFeatureSettings = "tnum",
                    color = resolvedNumberColor,
                ),
            )
            Text(
                text = "Accuracy",
                style = TextStyle(
                    fontFamily = MindyMonoFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    letterSpacing = 0.sp,
                    fontFeatureSettings = "tnum",
                    color = palette.textMuted,
                ),
            )
        }
    }
}

@Composable
fun NeuralRadarChart(
    axes: List<Pair<String, Float>>,
    modifier: Modifier = Modifier,
    primaryColor: Color = MindyColors.SpeedCyan,
    secondaryColor: Color = MindyColors.ActivityOrange,
) {
    val palette = LocalMindyPalette.current
    DualModeRadarChart(
        axes = axes.map { (label, frac) ->
            RadarAxisUi(
                label = label,
                fraction = frac,
                dotColor = primaryColor.takeIf { frac > 0f } ?: palette.textMuted,
            )
        },
        modifier = modifier,
        fillColor = primaryColor,
        secondaryColor = secondaryColor,
    )
}

@Composable
fun GlowPill(
    text: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    neutralWhenUnselected: Boolean = false,
    solidAmberWhenSelected: Boolean = false,
    onClick: (() -> Unit)? = null,
) {
    val palette = LocalMindyPalette.current
    val shape = RoundedCornerShape(8.dp)
    val bg = when {
        selected && solidAmberWhenSelected -> palette.textPrimary
        selected -> palette.surfaceElevated
        neutralWhenUnselected -> palette.surfaceCard
        else -> palette.surfaceCard
    }
    val border = when {
        selected && solidAmberWhenSelected -> palette.textPrimary
        selected -> palette.hairlineStrong
        else -> palette.hairline
    }
    val fg = when {
        selected && solidAmberWhenSelected -> palette.canvas
        selected -> palette.textPrimary
        neutralWhenUnselected -> palette.textSecondary
        else -> palette.textSecondary
    }

    Surface(
        modifier = modifier
            .clip(shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        shape = shape,
        color = bg,
        border = BorderStroke(1.dp, border),
    ) {
        Text(
            text = text,
            style = TextStyle(
                fontFamily = MindyBodyFont,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                fontFeatureSettings = "tnum",
                color = fg,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
    }
}

@Composable
fun CategoryBadge(
    label: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMindyPalette.current
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(accentColor),
        )
        Text(
            text = label,
            style = TextStyle(
                fontFamily = MindyBodyFont,
                fontWeight = FontWeight.Medium,
                fontSize = 12.sp,
                lineHeight = 16.sp,
                letterSpacing = 0.sp,
                color = palette.textSecondary,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun BiomarkerSparkBar(
    fraction: Float,
    accentColor: Color,
    modifier: Modifier = Modifier,
    height: Dp = 4.dp,
    secondaryColor: Color = accentColor,
) {
    val palette = LocalMindyPalette.current
    val clamped = fraction.coerceIn(0f, 1f)
    val animated by animateFloatAsState(
        targetValue = clamped,
        animationSpec = tween(MindyMotion.DurationSlow, easing = MindyMotion.Easing),
        label = "sparkBar",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(4.dp))
            .background(palette.surfaceElevated),
    ) {
        if (animated > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animated)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(4.dp))
                    .background(accentColor),
            )
        }
    }
}

@Composable
fun MindyStickyTopBar(
    modifier: Modifier = Modifier,
    title: String = "Mindy",
    subtitle: String? = null,
    centeredWordmark: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
) {
    val palette = LocalMindyPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        if (centeredWordmark) {
            Spacer(Modifier.size(40.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = palette.textPrimary,
            )
            Row(content = actions)
        } else {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = palette.textPrimary,
                )
                if (!subtitle.isNullOrBlank()) {
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = palette.textSecondary,
                    )
                }
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                content = actions,
            )
        }
    }
}

@Composable
fun HexagonalCrestBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMindyPalette.current
    Surface(
        modifier = modifier.size(64.dp),
        shape = RoundedCornerShape(16.dp),
        color = palette.surfaceCard,
        border = BorderStroke(1.dp, palette.hairline),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = palette.textPrimary,
                modifier = Modifier.size(28.dp),
            )
        }
    }
}

data class DockItemSpec(
    val label: String,
    val icon: ImageVector,
    val selected: Boolean,
    val onClick: () -> Unit,
)

@Composable
fun MindyFloatingDock(
    items: List<DockItemSpec>,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMindyPalette.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        color = palette.surfaceDock,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
        ) {
            HorizontalDivider(thickness = 1.dp, color = palette.hairline)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(60.dp)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                items.forEach { item ->
                    val bg by animateColorAsState(
                        targetValue = if (item.selected) palette.surfaceElevated else Color.Transparent,
                        animationSpec = tween(MindyMotion.DurationFast, easing = MindyMotion.Easing),
                        label = "dockBg",
                    )
                    val iconTint by animateColorAsState(
                        targetValue = if (item.selected) palette.accent else palette.textMuted,
                        animationSpec = tween(MindyMotion.DurationFast, easing = MindyMotion.Easing),
                        label = "dockIconTint",
                    )
                    val fg by animateColorAsState(
                        targetValue = if (item.selected) palette.textPrimary else palette.textMuted,
                        animationSpec = tween(MindyMotion.DurationFast, easing = MindyMotion.Easing),
                        label = "dockFg",
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(8.dp))
                            .background(bg)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = item.onClick,
                            ),
                    ) {
                        if (item.selected) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .width(16.dp)
                                    .height(2.dp)
                                    .background(palette.accent),
                            )
                        }
                        Column(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Icon(
                                imageVector = item.icon,
                                contentDescription = item.label,
                                tint = iconTint,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = item.label,
                                style = TextStyle(
                                    fontFamily = MindyBodyFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    color = fg,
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

@Composable
fun VerticalStatDivider(
    modifier: Modifier = Modifier,
    height: Dp = 32.dp,
) {
    val palette = LocalMindyPalette.current
    Box(
        modifier = modifier
            .width(1.dp)
            .height(height)
            .background(palette.hairline),
    )
}

@Composable
fun MindyPrimaryButton(
    text: String,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    height: Dp = 48.dp,
    useHyperAmberGradient: Boolean = true,
) {
    val palette = LocalMindyPalette.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.98f else 1f,
        animationSpec = tween(MindyMotion.DurationFast, easing = MindyMotion.Easing),
        label = "btnScale",
    )
    val fillColor = if (useHyperAmberGradient) palette.textPrimary else accentColor
    val contentColor = if (useHyperAmberGradient) {
        palette.canvas
    } else {
        if (fillColor.luminance() > 0.35f) Color(0xFF141415) else Color.White
    }

    Surface(
        modifier = modifier
            .height(height)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.45f
            }
            .clip(RoundedCornerShape(10.dp))
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        shape = RoundedCornerShape(10.dp),
        color = fillColor,
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text = text,
                style = TextStyle(
                    fontFamily = MindyBodyFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    color = contentColor,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun MindyGlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    borderColor: Color = MindyColors.Hairline,
    textColor: Color = MindyColors.TextPrimary,
    height: Dp = 48.dp,
) {
    val palette = LocalMindyPalette.current
    val resolvedBorder = if (borderColor == MindyColors.Hairline || borderColor == MindyColors.MetallicSilver.copy(alpha = 0.42f)) {
        palette.hairline
    } else {
        borderColor
    }
    val resolvedText = if (textColor == MindyColors.TextPrimary) palette.textPrimary else textColor
    Surface(
        modifier = modifier
            .height(height)
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(10.dp),
        color = palette.surfaceElevated,
        border = BorderStroke(1.dp, resolvedBorder),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                style = TextStyle(
                    fontFamily = MindyBodyFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = resolvedText,
                ),
                maxLines = 1,
            )
        }
    }
}

@Composable
fun CircularGlassIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    accentColor: Color = MindyColors.SpeedCyan,
    size: Dp = 40.dp,
    content: @Composable () -> Unit,
) {
    val palette = LocalMindyPalette.current
    val shape = RoundedCornerShape(10.dp)
    Surface(
        modifier = modifier
            .size(size)
            .clip(shape)
            .clickable(onClick = onClick),
        shape = shape,
        color = if (active) palette.surfaceElevated else palette.surfaceCard,
        border = BorderStroke(
            width = 1.dp,
            color = if (active) palette.hairlineStrong else palette.hairline,
        ),
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}

@Composable
fun MindyTopBrandBar(
    isAudioMuted: Boolean,
    onToggleAudio: () -> Unit,
    centeredWordmark: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMindyPalette.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = "Mindy",
            style = TextStyle(
                fontFamily = MindyDisplayFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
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
                contentDescription = if (isAudioMuted) "Unmute audio" else "Mute audio",
                tint = if (isAudioMuted) palette.textMuted else palette.textSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
