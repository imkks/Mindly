package com.evertrail.mindy.core.designsystem

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.mindy.core.neuro.TrialEvent
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

@Immutable
data class HabitDayUi(
    val dayLetter: String,
    val dayOfMonth: Int,
    val sessionsCount: Int,
    val isToday: Boolean,
)

@Immutable
data class WeeklyBarUi(
    val dayShort: String,
    val sessionsCount: Int,
    val isToday: Boolean,
)

@Immutable
data class RadarAxisUi(
    val label: String,
    val fraction: Float,
    val dotColor: Color,
)

@Immutable
data class TrendPointUi(
    val label: String,
    val value: Float,
)

@Composable
fun SegmentedPillToggle(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    activeColor: Color = LocalMindyPalette.current.surfaceCard,
) {
    val palette = LocalMindyPalette.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = palette.surfaceElevated,
        border = BorderStroke(1.dp, palette.hairline),
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            options.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                val bg by animateColorAsState(
                    targetValue = if (selected) palette.surfaceCard else Color.Transparent,
                    animationSpec = tween(MindyMotion.DurationFast, easing = MindyMotion.Easing),
                    label = "segBg",
                )
                val borderColor by animateColorAsState(
                    targetValue = if (selected) palette.hairlineStrong else Color.Transparent,
                    animationSpec = tween(MindyMotion.DurationFast, easing = MindyMotion.Easing),
                    label = "segBorder",
                )
                val fg by animateColorAsState(
                    targetValue = if (selected) palette.textPrimary else palette.textMuted,
                    animationSpec = tween(MindyMotion.DurationFast, easing = MindyMotion.Easing),
                    label = "segFg",
                )
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = bg,
                    border = BorderStroke(1.dp, borderColor),
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable { onSelect(index) },
                ) {
                    Text(
                        text = label,
                        style = TextStyle(
                            fontFamily = MindyBodyFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = fg,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun HabitCalendarStrip(
    days: List<HabitDayUi>,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMindyPalette.current
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        days.forEach { day ->
            val borderColor = if (day.isToday) palette.accent else palette.hairline
            val bgColor = if (day.isToday) palette.surfaceElevated else palette.surfaceCard
            Surface(
                modifier = Modifier.weight(1f),
                shape = RoundedCornerShape(10.dp),
                color = bgColor,
                border = BorderStroke(1.dp, borderColor),
            ) {
                Column(
                    modifier = Modifier.padding(vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = day.dayLetter,
                        style = TextStyle(
                            fontFamily = MindyMonoFont,
                            fontWeight = FontWeight.Normal,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            fontFeatureSettings = "tnum",
                            color = if (day.isToday) palette.accent else palette.textMuted,
                        ),
                    )
                    Text(
                        text = day.dayOfMonth.toString(),
                        style = TextStyle(
                            fontFamily = MindyMonoFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 14.sp,
                            lineHeight = 18.sp,
                            fontFeatureSettings = "tnum",
                            color = if (day.isToday || day.sessionsCount > 0) palette.textPrimary else palette.textSecondary,
                        ),
                    )
                    Box(
                        modifier = Modifier
                            .size(4.dp)
                            .clip(CircleShape)
                            .background(if (day.sessionsCount > 0) palette.accent else Color.Transparent),
                    )
                }
            }
        }
    }
}

@Composable
fun WeeklyProgressBarChart(
    days: List<WeeklyBarUi>,
    modifier: Modifier = Modifier,
    barHeight: Dp = 104.dp,
) {
    val palette = LocalMindyPalette.current
    val initialSelected = remember(days) {
        days.indexOfFirst { it.isToday }.takeIf { it >= 0 }
            ?: days.indexOfLast { it.sessionsCount > 0 }.coerceAtLeast(0)
    }
    var selectedIdx by remember(days) { mutableIntStateOf(initialSelected) }
    val maxCount = (days.maxOfOrNull { it.sessionsCount } ?: 0).coerceAtLeast(2)

    Column(modifier = modifier.fillMaxWidth()) {
        val selectedDay = days.getOrNull(selectedIdx)
        if (selectedDay != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val label = if (selectedDay.sessionsCount == 1) "1 session" else "${selectedDay.sessionsCount} sessions"
                Text(
                    text = "Max $maxCount",
                    style = TextStyle(
                        fontFamily = MindyMonoFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        fontFeatureSettings = "tnum",
                        color = palette.textMuted,
                    ),
                )
                Text(
                    text = "${selectedDay.dayShort} · $label",
                    style = TextStyle(
                        fontFamily = MindyMonoFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        fontFeatureSettings = "tnum",
                        color = palette.textSecondary,
                    ),
                )
            }
        }

        Box(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(barHeight),
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(palette.hairline),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(palette.hairline),
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(palette.hairlineStrong),
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                days.forEachIndexed { idx, day ->
                    val targetFill = (day.sessionsCount.toFloat() / maxCount.toFloat()).coerceIn(0f, 1f)
                    var played by remember { mutableFloatStateOf(0f) }
                    LaunchedEffect(targetFill) { played = targetFill }
                    val animatedFill by animateFloatAsState(
                        targetValue = played,
                        animationSpec = tween(MindyMotion.DurationSlow, easing = MindyMotion.Easing),
                        label = "weeklyBar_$idx",
                    )
                    val isSelected = idx == selectedIdx
                    val isHighlighted = isSelected || day.isToday
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                            ) { selectedIdx = idx },
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(20.dp)
                                .height(barHeight),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            if (animatedFill > 0.01f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .fillMaxHeight(animatedFill.coerceAtLeast(0.08f))
                                        .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                        .background(
                                            if (isHighlighted) {
                                                palette.accent
                                            } else {
                                                palette.accent.copy(alpha = if (palette.isDark) 0.38f else 0.32f)
                                            },
                                        ),
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(2.dp)
                                        .background(
                                            if (isHighlighted) palette.accent else palette.hairlineStrong,
                                        ),
                                )
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = day.dayShort,
                            style = TextStyle(
                                fontFamily = MindyMonoFont,
                                fontWeight = if (isHighlighted) FontWeight.Medium else FontWeight.Normal,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                fontFeatureSettings = "tnum",
                                color = if (isHighlighted) palette.textPrimary else palette.textMuted,
                            ),
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun DualModeRadarChart(
    axes: List<RadarAxisUi>,
    modifier: Modifier = Modifier,
    fillColor: Color = LocalMindyPalette.current.accent,
    secondaryColor: Color = LocalMindyPalette.current.accent,
) {
    val palette = LocalMindyPalette.current
    val textMeasurer = rememberTextMeasurer()
    var targetScale by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(axes) { targetScale = 1f }
    val animProgress by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = tween(MindyMotion.DurationSlow, easing = MindyMotion.Easing),
        label = "dualRadarAnim",
    )

    Canvas(modifier = modifier) {
        if (axes.size < 3) return@Canvas
        val n = axes.size
        val cx = size.width / 2f
        val cy = size.height / 2f + 4.dp.toPx()
        val radius = minOf(size.width, size.height) * 0.32f
        val angleStep = (2.0 * PI) / n
        val startAngle = -PI / 2.0

        // Concentric pentagonal grid rings
        val levels = 4
        for (level in 1..levels) {
            val r = radius * (level.toFloat() / levels)
            val ringPath = Path()
            for (i in 0 until n) {
                val angle = startAngle + i * angleStep
                val px = cx + (r * cos(angle)).toFloat()
                val py = cy + (r * sin(angle)).toFloat()
                if (i == 0) ringPath.moveTo(px, py) else ringPath.lineTo(px, py)
            }
            ringPath.close()
            drawPath(
                path = ringPath,
                color = palette.hairline,
                style = Stroke(width = 1.dp.toPx()),
            )
        }

        // Faint dashed 80% equilibrium pentagon benchmark
        val eqRadius = radius * 0.80f
        val eqPath = Path()
        for (i in 0 until n) {
            val angle = startAngle + i * angleStep
            val px = cx + (eqRadius * cos(angle)).toFloat()
            val py = cy + (eqRadius * sin(angle)).toFloat()
            if (i == 0) eqPath.moveTo(px, py) else eqPath.lineTo(px, py)
        }
        eqPath.close()
        drawPath(
            path = eqPath,
            color = palette.positive.copy(alpha = 0.35f),
            style = Stroke(
                width = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f),
            ),
        )

        // Spokes
        for (i in 0 until n) {
            val angle = startAngle + i * angleStep
            drawLine(
                color = palette.hairline,
                start = Offset(cx, cy),
                end = Offset(
                    cx + (radius * cos(angle)).toFloat(),
                    cy + (radius * sin(angle)).toFloat(),
                ),
                strokeWidth = 1.dp.toPx(),
            )
        }

        // Calibration scale tick labels along top spoke (50, 100)
        listOf(0.5f to "50", 1.0f to "100").forEach { (frac, label) ->
            val measuredTick = textMeasurer.measure(
                text = label,
                style = TextStyle(
                    fontFamily = MindyMonoFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 11.sp,
                    fontFeatureSettings = "tnum",
                    color = palette.textMuted,
                ),
            )
            drawText(
                textLayoutResult = measuredTick,
                topLeft = Offset(
                    cx + 6.dp.toPx(),
                    cy - radius * frac - measuredTick.size.height / 2f,
                ),
            )
        }

        // Data polygon (single-accent matte fill & stroke)
        val polyPath = Path()
        val points = mutableListOf<Offset>()
        for (i in 0 until n) {
            val v = (axes[i].fraction.coerceIn(0f, 1f) * animProgress).coerceAtLeast(0.06f)
            val angle = startAngle + i * angleStep
            val pt = Offset(
                cx + (radius * v * cos(angle)).toFloat(),
                cy + (radius * v * sin(angle)).toFloat(),
            )
            points.add(pt)
            if (i == 0) polyPath.moveTo(pt.x, pt.y) else polyPath.lineTo(pt.x, pt.y)
        }
        polyPath.close()

        drawPath(
            path = polyPath,
            color = fillColor.copy(alpha = 0.18f),
        )
        drawPath(
            path = polyPath,
            color = fillColor,
            style = Stroke(width = 2.dp.toPx(), join = StrokeJoin.Round),
        )

        // Vertex dots with subtle matte domain-colored outer ring
        points.forEachIndexed { idx, pt ->
            drawCircle(color = axes[idx].dotColor.copy(alpha = 0.20f), radius = 7.dp.toPx(), center = pt)
            drawCircle(color = palette.surfaceCard, radius = 4.5.dp.toPx(), center = pt)
            drawCircle(color = axes[idx].dotColor, radius = 3.5.dp.toPx(), center = pt)
        }

        // Labels
        val labelRadius = radius + 24.dp.toPx()
        for (i in 0 until n) {
            val angle = startAngle + i * angleStep
            val lx = cx + (labelRadius * cos(angle)).toFloat()
            val ly = cy + (labelRadius * sin(angle)).toFloat()
            val measured = textMeasurer.measure(
                text = axes[i].label,
                style = TextStyle(
                    fontFamily = MindyBodyFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                ),
            )
            drawText(
                textLayoutResult = measured,
                topLeft = Offset(
                    (lx - measured.size.width / 2f).coerceIn(4.dp.toPx(), size.width - measured.size.width - 4.dp.toPx()),
                    (ly - measured.size.height / 2f).coerceIn(2.dp.toPx(), size.height - measured.size.height - 2.dp.toPx()),
                ),
            )
        }
    }
}

@Composable
fun SmoothAreaTrendChart(
    points: List<TrendPointUi>,
    lineColor: Color,
    yRange: ClosedFloatingPointRange<Float>,
    yFormatter: (Float) -> String,
    modifier: Modifier = Modifier,
    targetBand: ClosedFloatingPointRange<Float>? = null,
    targetBandLabel: String? = null,
    targetBandColor: Color = lineColor,
    onSelectedIndexChange: ((Int?) -> Unit)? = null,
) {
    val palette = LocalMindyPalette.current
    val textMeasurer = rememberTextMeasurer()
    var targetAnim by remember { mutableFloatStateOf(0f) }
    var selectedIdx by remember(points) { mutableStateOf<Int?>(null) }
    LaunchedEffect(points) {
        targetAnim = 1f
        onSelectedIndexChange?.invoke(null)
    }
    val progress by animateFloatAsState(
        targetValue = targetAnim,
        animationSpec = tween(MindyMotion.DurationSlow, easing = MindyMotion.Easing),
        label = "areaTrendAnim",
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(points) {
                if (points.isEmpty()) return@pointerInput
                val leftPadPx = 56.dp.toPx()
                val rightPadPx = 12.dp.toPx()
                fun resolveIdx(touchX: Float): Int {
                    val chartW = (size.width - leftPadPx - rightPadPx).coerceAtLeast(1f)
                    if (points.size == 1) return 0
                    val frac = ((touchX - leftPadPx) / chartW).coerceIn(0f, 1f)
                    return (frac * points.lastIndex).roundToInt().coerceIn(0, points.lastIndex)
                }
                detectTapGestures { offset ->
                    val idx = resolveIdx(offset.x)
                    val next = if (selectedIdx == idx) null else idx
                    selectedIdx = next
                    onSelectedIndexChange?.invoke(next)
                }
            }
            .pointerInput(points) {
                if (points.size < 2) return@pointerInput
                val leftPadPx = 56.dp.toPx()
                val rightPadPx = 12.dp.toPx()
                fun resolveIdx(touchX: Float): Int {
                    val chartW = (size.width - leftPadPx - rightPadPx).coerceAtLeast(1f)
                    val frac = ((touchX - leftPadPx) / chartW).coerceIn(0f, 1f)
                    return (frac * points.lastIndex).roundToInt().coerceIn(0, points.lastIndex)
                }
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val idx = resolveIdx(offset.x)
                        selectedIdx = idx
                        onSelectedIndexChange?.invoke(idx)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val idx = resolveIdx(change.position.x)
                        if (selectedIdx != idx) {
                            selectedIdx = idx
                            onSelectedIndexChange?.invoke(idx)
                        }
                    },
                )
            },
    ) {
        val leftPad = 56.dp.toPx()
        val rightPad = 12.dp.toPx()
        val topPad = 20.dp.toPx()
        val bottomPad = 24.dp.toPx()
        val chartW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
        val chartH = (size.height - topPad - bottomPad).coerceAtLeast(1f)

        val minY = yRange.start
        val maxY = yRange.endInclusive
        val spanY = (maxY - minY).coerceAtLeast(1f)

        fun mapY(v: Float): Float {
            val frac = ((v - minY) / spanY).coerceIn(0f, 1f)
            return topPad + chartH * (1f - frac)
        }

        // Horizontal dashed gridlines & mono Y labels
        val gridSteps = 3
        val dash = PathEffect.dashPathEffect(floatArrayOf(6f, 6f), 0f)
        for (i in 0..gridSteps) {
            val v = minY + spanY * (i.toFloat() / gridSteps)
            val y = mapY(v)
            drawLine(
                color = palette.hairline,
                start = Offset(leftPad, y),
                end = Offset(leftPad + chartW, y),
                strokeWidth = 1.dp.toPx(),
                pathEffect = dash,
            )
            val measured = textMeasurer.measure(
                text = yFormatter(v),
                style = TextStyle(
                    fontFamily = MindyMonoFont,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Normal,
                    color = palette.textMuted,
                    fontFeatureSettings = "tnum",
                ),
            )
            drawText(
                textLayoutResult = measured,
                topLeft = Offset(
                    (leftPad - measured.size.width - 8.dp.toPx()).coerceAtLeast(0f),
                    y - measured.size.height / 2f,
                ),
            )
        }

        // Optional Target ZPD band (e.g., 78-82% for Accuracy)
        if (targetBand != null) {
            val topBandY = mapY(targetBand.endInclusive)
            val botBandY = mapY(targetBand.start)
            val bandH = (botBandY - topBandY).coerceAtLeast(8.dp.toPx())
            val centeredTop = ((topBandY + botBandY) / 2f) - bandH / 2f
            val centeredBot = centeredTop + bandH
            drawRoundRect(
                color = targetBandColor.copy(alpha = 0.12f),
                topLeft = Offset(leftPad, centeredTop),
                size = Size(chartW, bandH),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
            )
            drawLine(
                color = targetBandColor.copy(alpha = 0.55f),
                start = Offset(leftPad, centeredTop),
                end = Offset(leftPad + chartW, centeredTop),
                strokeWidth = 1.dp.toPx(),
                pathEffect = dash,
            )
            drawLine(
                color = targetBandColor.copy(alpha = 0.55f),
                start = Offset(leftPad, centeredBot),
                end = Offset(leftPad + chartW, centeredBot),
                strokeWidth = 1.dp.toPx(),
                pathEffect = dash,
            )
            if (!targetBandLabel.isNullOrBlank()) {
                val labelResult = textMeasurer.measure(
                    text = targetBandLabel,
                    style = TextStyle(
                        fontFamily = MindyMonoFont,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Normal,
                        fontFeatureSettings = "tnum",
                        color = targetBandColor,
                    ),
                )
                drawText(
                    textLayoutResult = labelResult,
                    topLeft = Offset(
                        leftPad + chartW - labelResult.size.width - 4.dp.toPx(),
                        (centeredTop - labelResult.size.height - 4.dp.toPx()).coerceAtLeast(0f),
                    ),
                )
            }
        }

        if (points.isEmpty()) {
            val emptyResult = textMeasurer.measure(
                text = "Complete a session to plot trend",
                style = TextStyle(
                    fontFamily = MindyBodyFont,
                    fontSize = 12.sp,
                    color = palette.textMuted,
                ),
            )
            drawText(
                textLayoutResult = emptyResult,
                topLeft = Offset(
                    leftPad + (chartW - emptyResult.size.width) / 2f,
                    topPad + (chartH - emptyResult.size.height) / 2f,
                ),
            )
            return@Canvas
        }

        val coords = points.mapIndexed { idx, pt ->
            val x = if (points.size == 1) {
                leftPad + chartW / 2f
            } else {
                leftPad + chartW * (idx.toFloat() / (points.size - 1))
            }
            val baseY = topPad + chartH
            val targetY = mapY(pt.value)
            val animY = baseY + (targetY - baseY) * progress
            Offset(x, animY)
        }

        val linePath = Path().apply {
            moveTo(coords.first().x, coords.first().y)
            for (i in 0 until coords.lastIndex) {
                val p0 = coords[i]
                val p1 = coords[i + 1]
                val cx = (p0.x + p1.x) / 2f
                cubicTo(cx, p0.y, cx, p1.y, p1.x, p1.y)
            }
        }
        val areaPath = Path().apply {
            addPath(linePath)
            lineTo(coords.last().x, topPad + chartH)
            lineTo(coords.first().x, topPad + chartH)
            close()
        }

        drawPath(
            path = areaPath,
            brush = Brush.verticalGradient(
                colors = listOf(
                    lineColor.copy(alpha = 0.18f),
                    lineColor.copy(alpha = 0.0f),
                ),
                startY = topPad,
                endY = topPad + chartH,
            ),
        )
        drawPath(
            path = linePath,
            color = lineColor,
            style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )

        // Vertical hairline cursor when scrubbing
        val activeIdx = selectedIdx?.coerceIn(0, coords.lastIndex)
        if (activeIdx != null) {
            val activePt = coords[activeIdx]
            drawLine(
                color = palette.hairlineStrong,
                start = Offset(activePt.x, topPad),
                end = Offset(activePt.x, topPad + chartH),
                strokeWidth = 1.dp.toPx(),
            )
        }

        coords.forEachIndexed { idx, pt ->
            val isLast = idx == coords.lastIndex
            val isActive = idx == activeIdx
            if (isActive) {
                drawCircle(
                    color = lineColor.copy(alpha = 0.24f),
                    radius = 8.dp.toPx(),
                    center = pt,
                )
            }
            drawCircle(
                color = palette.surfaceCard,
                radius = when {
                    isActive -> 5.5.dp.toPx()
                    isLast -> 5.dp.toPx()
                    else -> 3.dp.toPx()
                },
                center = pt,
            )
            drawCircle(
                color = lineColor,
                radius = when {
                    isActive -> 4.dp.toPx()
                    isLast -> 3.5.dp.toPx()
                    else -> 2.dp.toPx()
                },
                center = pt,
            )
        }

        // Compact floating readout above selected point
        if (activeIdx != null) {
            val pt = points[activeIdx]
            val coord = coords[activeIdx]
            val readout = textMeasurer.measure(
                text = "${pt.label} · ${yFormatter(pt.value)}",
                style = TextStyle(
                    fontFamily = MindyMonoFont,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    fontFeatureSettings = "tnum",
                    color = palette.textPrimary,
                ),
            )
            val rx = (coord.x - readout.size.width / 2f).coerceIn(leftPad, (size.width - readout.size.width).coerceAtLeast(leftPad))
            val ry = (coord.y - readout.size.height - 10.dp.toPx()).coerceAtLeast(0f)
            drawRoundRect(
                color = palette.surfaceElevated,
                topLeft = Offset((rx - 6.dp.toPx()).coerceAtLeast(leftPad - 4.dp.toPx()), (ry - 2.dp.toPx()).coerceAtLeast(0f)),
                size = Size(readout.size.width + 12.dp.toPx(), readout.size.height + 4.dp.toPx()),
                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
            )
            drawText(
                textLayoutResult = readout,
                topLeft = Offset(rx, ry),
            )
        }

        val stride = if (points.size > 8) (points.size / 5).coerceAtLeast(1) else 1
        points.forEachIndexed { idx, pt ->
            if (idx % stride == 0 || idx == points.lastIndex) {
                val m = textMeasurer.measure(
                    text = pt.label,
                    style = TextStyle(
                        fontFamily = MindyMonoFont,
                        fontSize = 11.sp,
                        fontWeight = if (idx == activeIdx) FontWeight.Medium else FontWeight.Normal,
                        fontFeatureSettings = "tnum",
                        color = if (idx == activeIdx) palette.textPrimary else palette.textMuted,
                    ),
                )
                drawText(
                    textLayoutResult = m,
                    topLeft = Offset(
                        (coords[idx].x - m.size.width / 2f).coerceIn(leftPad, size.width - m.size.width),
                        topPad + chartH + 8.dp.toPx(),
                    ),
                )
            }
        }
    }
}

@Composable
fun ZpdEquilibriumGauge(
    accuracyPercent: Int,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMindyPalette.current
    val clamped = accuracyPercent.coerceIn(0, 100)
    var targetFrac by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(clamped) { targetFrac = clamped / 100f }
    val animFrac by animateFloatAsState(
        targetValue = targetFrac,
        animationSpec = tween(MindyMotion.DurationSlow, easing = MindyMotion.Easing),
        label = "zpdGaugePin",
    )

    val (zoneLabel, pinColor) = when {
        clamped in 76..86 -> "Optimal ZPD" to palette.positive
        clamped > 86 -> "Ready to climb" to accentColor
        else -> "High stretch" to palette.accent
    }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Equilibrium zone",
                style = TextStyle(
                    fontFamily = MindyBodyFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = palette.textMuted,
                ),
            )
            Text(
                text = zoneLabel,
                style = TextStyle(
                    fontFamily = MindyMonoFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontFeatureSettings = "tnum",
                    color = pinColor,
                ),
            )
        }

        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(20.dp),
        ) {
            val trackH = 6.dp.toPx()
            val trackTop = (size.height - trackH) / 2f

            // Base track
            drawRoundRect(
                color = palette.surfaceElevated,
                topLeft = Offset(0f, trackTop),
                size = Size(size.width, trackH),
                cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx()),
            )

            // Soft 74-86% halo band
            val haloStart = size.width * 0.74f
            val haloW = size.width * 0.12f
            drawRoundRect(
                color = palette.positive.copy(alpha = 0.22f),
                topLeft = Offset(haloStart, trackTop),
                size = Size(haloW, trackH),
                cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
            )

            // Crisp 78-82% core ZPD band
            val coreStart = size.width * 0.78f
            val coreW = size.width * 0.04f
            drawRect(
                color = palette.positive,
                topLeft = Offset(coreStart, trackTop),
                size = Size(coreW, trackH),
            )

            // Bracket ticks at 78% and 82%
            drawLine(
                color = palette.positive.copy(alpha = 0.85f),
                start = Offset(coreStart, trackTop - 3.dp.toPx()),
                end = Offset(coreStart, trackTop + trackH + 3.dp.toPx()),
                strokeWidth = 1.dp.toPx(),
            )
            drawLine(
                color = palette.positive.copy(alpha = 0.85f),
                start = Offset(coreStart + coreW, trackTop - 3.dp.toPx()),
                end = Offset(coreStart + coreW, trackTop + trackH + 3.dp.toPx()),
                strokeWidth = 1.dp.toPx(),
            )

            // Animated marker needle
            val pinX = (size.width * animFrac).coerceIn(3.dp.toPx(), size.width - 3.dp.toPx())
            drawLine(
                color = palette.surfaceCard,
                start = Offset(pinX, 3.dp.toPx()),
                end = Offset(pinX, size.height - 2.dp.toPx()),
                strokeWidth = 4.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawLine(
                color = pinColor,
                start = Offset(pinX, 4.dp.toPx()),
                end = Offset(pinX, size.height - 3.dp.toPx()),
                strokeWidth = 2.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawCircle(
                color = palette.surfaceCard,
                radius = 4.dp.toPx(),
                center = Offset(pinX, 4.dp.toPx()),
            )
            drawCircle(
                color = pinColor,
                radius = 3.dp.toPx(),
                center = Offset(pinX, 4.dp.toPx()),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            listOf("0%", "50%", "78–82% ZPD", "100%").forEachIndexed { idx, lbl ->
                Text(
                    text = lbl,
                    style = TextStyle(
                        fontFamily = MindyMonoFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        fontFeatureSettings = "tnum",
                        color = if (idx == 2) palette.positive else palette.textMuted,
                    ),
                )
            }
        }
    }
}

@Composable
fun SessionStaircaseTraceChart(
    trials: List<TrialEvent>,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    if (trials.size < 3) return
    val palette = LocalMindyPalette.current
    val textMeasurer = rememberTextMeasurer()

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(116.dp),
        ) {
            val leftPad = 28.dp.toPx()
            val rightPad = 6.dp.toPx()
            val topPad = 8.dp.toPx()
            val chartW = (size.width - leftPad - rightPad).coerceAtLeast(1f)
            val upperH = (size.height - topPad) * 0.62f
            val dividerY = topPad + upperH + 4.dp.toPx()
            val lowerTop = dividerY + 4.dp.toPx()
            val lowerH = (size.height - lowerTop - 2.dp.toPx()).coerceAtLeast(12.dp.toPx())

            val rawMin = trials.minOf { it.difficultyTier }
            val rawMax = trials.maxOf { it.difficultyTier }
            val minT = (rawMin - 1).coerceAtLeast(1)
            val maxT = (rawMax + 1).coerceAtMost(10).coerceAtLeast(minT + 1)
            val spanT = (maxT - minT).coerceAtLeast(1)

            fun mapTierY(tier: Int): Float {
                val frac = ((tier - minT).toFloat() / spanT).coerceIn(0f, 1f)
                return topPad + upperH * (1f - frac)
            }

            // Tier gridlines & mono labels
            val dash = PathEffect.dashPathEffect(floatArrayOf(4f, 4f), 0f)
            listOf(maxT, minT).forEach { t ->
                val y = mapTierY(t)
                drawLine(
                    color = palette.hairline,
                    start = Offset(leftPad, y),
                    end = Offset(leftPad + chartW, y),
                    strokeWidth = 1.dp.toPx(),
                    pathEffect = dash,
                )
                val lbl = textMeasurer.measure(
                    text = if (t <= 10) "T$t" else "M$t",
                    style = TextStyle(
                        fontFamily = MindyMonoFont,
                        fontSize = 11.sp,
                        fontFeatureSettings = "tnum",
                        color = palette.textMuted,
                    ),
                )
                drawText(
                    textLayoutResult = lbl,
                    topLeft = Offset(0f, (y - lbl.size.height / 2f).coerceIn(0f, upperH)),
                )
            }

            // Step-function staircase path
            val slotW = chartW / trials.size.toFloat()
            val stepPath = Path()
            val fillPath = Path()
            trials.forEachIndexed { idx, trial ->
                val x0 = leftPad + idx * slotW
                val x1 = x0 + slotW
                val y = mapTierY(trial.difficultyTier)
                if (idx == 0) {
                    stepPath.moveTo(x0, y)
                    fillPath.moveTo(x0, topPad + upperH)
                    fillPath.lineTo(x0, y)
                } else {
                    stepPath.lineTo(x0, y)
                    fillPath.lineTo(x0, y)
                }
                stepPath.lineTo(x1, y)
                fillPath.lineTo(x1, y)
            }
            fillPath.lineTo(leftPad + chartW, topPad + upperH)
            fillPath.close()

            drawPath(path = fillPath, color = accentColor.copy(alpha = 0.10f))
            drawPath(
                path = stepPath,
                color = accentColor,
                style = Stroke(width = 1.8.dp.toPx(), join = StrokeJoin.Miter),
            )

            // Divider between staircase & RT strip
            drawLine(
                color = palette.hairline,
                start = Offset(leftPad, dividerY),
                end = Offset(leftPad + chartW, dividerY),
                strokeWidth = 1.dp.toPx(),
            )

            // Lower RT micro-bars per trial
            val validRts = trials.map { it.reactionTimeMs }.filter { it > 0L }
            val maxRt = (validRts.maxOrNull() ?: 600L).coerceAtLeast(100L)
            val rtLbl = textMeasurer.measure(
                text = "RT",
                style = TextStyle(
                    fontFamily = MindyMonoFont,
                    fontSize = 11.sp,
                    color = palette.textMuted,
                ),
            )
            drawText(
                textLayoutResult = rtLbl,
                topLeft = Offset(0f, lowerTop + (lowerH - rtLbl.size.height) / 2f),
            )

            val barW = (slotW * 0.62f).coerceIn(2.dp.toPx(), 10.dp.toPx())
            trials.forEachIndexed { idx, trial ->
                val cx = leftPad + idx * slotW + slotW / 2f
                val frac = if (trial.reactionTimeMs > 0L) {
                    (trial.reactionTimeMs.toFloat() / maxRt.toFloat()).coerceIn(0.18f, 1f)
                } else {
                    0.22f
                }
                val h = lowerH * frac
                val barColor = when {
                    !trial.isCorrect -> palette.negative
                    trial.isStopTrial || trial.isSwitchTrial -> palette.positive
                    else -> accentColor
                }
                drawRoundRect(
                    color = barColor,
                    topLeft = Offset(cx - barW / 2f, lowerTop + lowerH - h),
                    size = Size(barW, h),
                    cornerRadius = CornerRadius(1.5.dp.toPx(), 1.5.dp.toPx()),
                )
            }
        }

        // Clean compact legend
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LegendLine("Tier", accentColor)
            LegendDot("Hit", accentColor)
            LegendDot("Switch/Stop", palette.positive)
            LegendDot("Miss", palette.negative)
        }
    }
}

@Composable
private fun LegendLine(label: String, color: Color) {
    val palette = LocalMindyPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .width(10.dp)
                .height(2.dp)
                .clip(RoundedCornerShape(1.dp))
                .background(color),
        )
        Text(
            text = label,
            style = TextStyle(
                fontFamily = MindyMonoFont,
                fontWeight = FontWeight.Normal,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                color = palette.textMuted,
            ),
        )
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    val palette = LocalMindyPalette.current
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color),
        )
        Text(
            text = label,
            style = TextStyle(
                fontFamily = MindyMonoFont,
                fontWeight = FontWeight.Normal,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                color = palette.textMuted,
            ),
        )
    }
}

@Composable
fun BiomarkerBulletBar(
    fraction: Float?,
    optimalRange: ClosedFloatingPointRange<Float>,
    accentColor: Color,
    modifier: Modifier = Modifier,
) {
    val palette = LocalMindyPalette.current
    Canvas(
        modifier = modifier
            .width(92.dp)
            .height(12.dp),
    ) {
        val trackH = 4.dp.toPx()
        val trackTop = (size.height - trackH) / 2f
        drawRoundRect(
            color = palette.surfaceElevated,
            topLeft = Offset(0f, trackTop),
            size = Size(size.width, trackH),
            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
        )

        val optStart = size.width * optimalRange.start.coerceIn(0f, 1f)
        val optEnd = size.width * optimalRange.endInclusive.coerceIn(0f, 1f)
        val optW = (optEnd - optStart).coerceAtLeast(2.dp.toPx())
        drawRoundRect(
            color = palette.positive.copy(alpha = 0.22f),
            topLeft = Offset(optStart, trackTop),
            size = Size(optW, trackH),
            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
        )
        drawLine(
            color = palette.positive.copy(alpha = 0.65f),
            start = Offset(optStart, trackTop - 2.dp.toPx()),
            end = Offset(optStart, trackTop + trackH + 2.dp.toPx()),
            strokeWidth = 1.dp.toPx(),
        )

        if (fraction != null) {
            val x = size.width * fraction.coerceIn(0.04f, 0.96f)
            drawLine(
                color = palette.surfaceCard,
                start = Offset(x, 0.dp.toPx()),
                end = Offset(x, size.height),
                strokeWidth = 5.dp.toPx(),
                cap = StrokeCap.Round,
            )
            drawLine(
                color = accentColor,
                start = Offset(x, 1.dp.toPx()),
                end = Offset(x, size.height - 1.dp.toPx()),
                strokeWidth = 3.dp.toPx(),
                cap = StrokeCap.Round,
            )
        }
    }
}
