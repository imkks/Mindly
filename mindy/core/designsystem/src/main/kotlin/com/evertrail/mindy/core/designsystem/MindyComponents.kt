package com.evertrail.mindy.core.designsystem

import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Psychology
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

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
    cornerRadius: Dp = 20.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalMindyPalette.current
    val shape = RoundedCornerShape(cornerRadius)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && onClick != null) 0.985f else 1f,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMedium),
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
    ) {
        if (palette.isDark) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(accentColor.copy(alpha = 0.045f), Color.Transparent),
                        center = Offset(size.width * 0.5f, size.height * 0.08f),
                        radius = size.width * 0.85f,
                    ),
                    radius = size.width * 0.85f,
                    center = Offset(size.width * 0.5f, size.height * 0.08f),
                )
            }
        }
    }
}

@Composable
fun GlossyIconTile(
    accentColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp,
    cornerRadius: Dp = 14.dp,
    amberStyle: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val tint = if (amberStyle) accentColor else accentColor
    val shape = RoundedCornerShape(cornerRadius)
    Surface(
        modifier = modifier.size(size),
        shape = shape,
        color = tint.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, tint.copy(alpha = 0.24f)),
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
    height: Dp = 10.dp,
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
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (filled) accentColor else palette.surfaceElevated),
            )
        }
    }
}

@Composable
fun EllipticalContactShadow(
    modifier: Modifier = Modifier,
    width: Dp = 140.dp,
    height: Dp = 12.dp,
) {
    // Intentionally minimal spacer in the flat matte Neuro-Minimalist aesthetic.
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
    cornerRadius: Dp = 18.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    val palette = LocalMindyPalette.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.96f else 1f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMedium),
        label = "padScale",
    )
    val shape = RoundedCornerShape(cornerRadius)
    val bg by animateColorAsState(
        targetValue = when {
            active || pressed -> accentColor.copy(alpha = 0.16f)
            else -> palette.surfaceCard
        },
        animationSpec = tween(140),
        label = "padBg",
    )
    val border by animateColorAsState(
        targetValue = when {
            active || pressed -> accentColor
            else -> palette.hairline
        },
        animationSpec = tween(140),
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
    strokeWidth: Dp = 10.dp,
    secondaryColor: Color = MindyColors.LogicEmerald,
    numberColor: Color = MindyColors.TextPrimary,
) {
    val palette = LocalMindyPalette.current
    var target by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(accuracy) { target = accuracy.coerceIn(0f, 1f) }
    val sweep by animateFloatAsState(
        targetValue = target * 360f,
        animationSpec = tween(750, easing = FastOutSlowInEasing),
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
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
            drawArc(
                brush = Brush.sweepGradient(listOf(accentColor, secondaryColor, accentColor)),
                startAngle = -90f,
                sweepAngle = sweep,
                useCenter = false,
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "${(accuracy * 100f).roundToInt()}%",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                color = resolvedNumberColor,
            )
            Text(
                text = "ACCURACY",
                style = MaterialTheme.typography.labelSmall,
                color = palette.textMuted,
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
    val shape = RoundedCornerShape(999.dp)
    val bg = when {
        selected && solidAmberWhenSelected -> palette.textPrimary
        selected -> accentColor.copy(alpha = 0.16f)
        neutralWhenUnselected -> palette.surfaceCard
        else -> palette.surfaceElevated
    }
    val border = when {
        selected && solidAmberWhenSelected -> palette.textPrimary
        selected -> accentColor.copy(alpha = 0.65f)
        neutralWhenUnselected -> palette.hairline
        else -> accentColor.copy(alpha = 0.25f)
    }
    val fg = when {
        selected && solidAmberWhenSelected -> palette.canvas
        selected -> accentColor
        neutralWhenUnselected -> palette.textSecondary
        else -> accentColor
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
            fontFamily = MindyBodyFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp),
        )
    }
}

@Composable
fun CategoryBadge(
    label: String,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(999.dp),
        color = accentColor.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.28f)),
    ) {
        Text(
            text = label.uppercase(),
            fontFamily = MindyBodyFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 10.sp,
            letterSpacing = 0.7.sp,
            color = accentColor,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
        )
    }
}

@Composable
fun BiomarkerSparkBar(
    fraction: Float,
    accentColor: Color,
    modifier: Modifier = Modifier,
    height: Dp = 6.dp,
    secondaryColor: Color = accentColor,
) {
    val palette = LocalMindyPalette.current
    val clamped = fraction.coerceIn(0f, 1f)
    val animated by animateFloatAsState(
        targetValue = clamped,
        animationSpec = tween(550, easing = FastOutSlowInEasing),
        label = "sparkBar",
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(999.dp))
            .background(palette.surfaceElevated),
    ) {
        if (animated > 0.005f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(animated)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(999.dp))
                    .background(Brush.horizontalGradient(listOf(accentColor, secondaryColor))),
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
            .padding(horizontal = 20.dp, vertical = 14.dp),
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
                    Spacer(Modifier.height(2.dp))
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
        shape = RoundedCornerShape(18.dp),
        color = palette.ritualViolet.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, palette.ritualViolet.copy(alpha = 0.35f)),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = palette.ritualVioletSoft,
                modifier = Modifier.size(30.dp),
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
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        shape = RoundedCornerShape(999.dp),
        color = palette.surfaceDock,
        border = BorderStroke(1.dp, palette.hairline),
        shadowElevation = if (palette.isDark) 0.dp else 6.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEach { item ->
                val bg by animateColorAsState(
                    targetValue = if (item.selected) palette.ritualViolet else Color.Transparent,
                    animationSpec = tween(180),
                    label = "dockBg",
                )
                val fg by animateColorAsState(
                    targetValue = if (item.selected) Color.White else palette.textSecondary,
                    animationSpec = tween(180),
                    label = "dockFg",
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(999.dp))
                        .background(bg)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = item.onClick,
                        )
                        .padding(vertical = 8.dp, horizontal = 2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Icon(
                        imageVector = item.icon,
                        contentDescription = item.label,
                        tint = fg,
                        modifier = Modifier.size(19.dp),
                    )
                    Text(
                        text = item.label,
                        fontFamily = MindyBodyFont,
                        fontWeight = if (item.selected) FontWeight.SemiBold else FontWeight.Medium,
                        fontSize = 10.sp,
                        color = fg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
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
    height: Dp = 52.dp,
    useHyperAmberGradient: Boolean = true,
) {
    val palette = LocalMindyPalette.current
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.98f else 1f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMedium),
        label = "btnScale",
    )
    val fillColor = if (useHyperAmberGradient) palette.ritualViolet else accentColor
    val contentColor = when {
        !palette.isDark -> Color.White
        fillColor == palette.ritualViolet || fillColor == palette.activityOrange -> Color.White
        else -> Color(0xFF0B0D14)
    }

    Surface(
        modifier = modifier
            .height(height)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.45f
            }
            .clip(RoundedCornerShape(999.dp))
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
        shape = RoundedCornerShape(999.dp),
        color = fillColor,
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp),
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
                fontFamily = MindyDisplayFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = contentColor,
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
    height: Dp = 50.dp,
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
            .clip(RoundedCornerShape(999.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(999.dp),
        color = palette.surfaceElevated,
        border = BorderStroke(1.dp, resolvedBorder),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = text,
                fontFamily = MindyDisplayFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 14.sp,
                color = resolvedText,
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
    Surface(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .clickable(onClick = onClick),
        shape = CircleShape,
        color = if (active) accentColor.copy(alpha = 0.14f) else palette.surfaceCard,
        border = BorderStroke(
            width = 1.dp,
            color = if (active) accentColor.copy(alpha = 0.45f) else palette.hairline,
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
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Surface(
                modifier = Modifier.size(32.dp),
                shape = CircleShape,
                color = palette.ritualViolet.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, palette.ritualViolet.copy(alpha = 0.28f)),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.Psychology,
                        contentDescription = null,
                        tint = palette.ritualVioletSoft,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Text(
                text = "Mindy",
                fontFamily = MindyDisplayFont,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = palette.textPrimary,
            )
        }
        CircularGlassIconButton(
            onClick = onToggleAudio,
            active = !isAudioMuted,
            accentColor = palette.speedCyan,
            size = 38.dp,
        ) {
            Icon(
                imageVector = if (isAudioMuted) Icons.AutoMirrored.Rounded.VolumeOff else Icons.AutoMirrored.Rounded.VolumeUp,
                contentDescription = if (isAudioMuted) "Unmute audio" else "Mute audio",
                tint = if (isAudioMuted) palette.textMuted else palette.textPrimary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}
