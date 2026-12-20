package com.evertrail.mindy.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.mindy.core.designsystem.CircularGlassIconButton
import com.evertrail.mindy.core.designsystem.LocalMindyPalette
import com.evertrail.mindy.core.designsystem.MindyBodyFont
import com.evertrail.mindy.core.designsystem.MindyDisplayFont
import com.evertrail.mindy.core.designsystem.MindyGlassButton
import com.evertrail.mindy.core.designsystem.MindyMonoFont
import com.evertrail.mindy.core.designsystem.MindyMotion
import com.evertrail.mindy.core.sensory.SensoryBridge
import kotlinx.coroutines.delay
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

@Composable
fun LatencyCalibrationScreen(
    sensory: SensoryBridge,
    onCalibrated: (Long) -> Unit,
    onCancel: () -> Unit,
) {
    val palette = LocalMindyPalette.current
    val totalTaps = 6
    var tapCount by remember { mutableIntStateOf(0) }
    var isLit by remember { mutableStateOf(false) }
    var litAtMs by remember { mutableLongStateOf(0L) }
    val samples = remember { mutableStateListOf<Long>() }

    LaunchedEffect(tapCount) {
        if (tapCount >= totalTaps) {
            val sorted = samples.sorted()
            val median = if (sorted.isEmpty()) 0L else sorted[sorted.size / 2]
            onCalibrated((median * 0.45f).toLong().coerceIn(20L, 180L))
            return@LaunchedEffect
        }
        isLit = false
        delay(700L + Random.nextLong(650L))
        litAtMs = System.currentTimeMillis()
        isLit = true
    }

    val ringColor by animateColorAsState(
        targetValue = if (isLit) palette.accent else palette.hairlineStrong,
        animationSpec = tween(MindyMotion.DurationFast, easing = MindyMotion.Easing),
        label = "calibRingColor",
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.canvas)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        // Minimal Top Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Latency lab",
                style = TextStyle(
                    fontFamily = MindyDisplayFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 18.sp,
                    lineHeight = 24.sp,
                    color = palette.textPrimary,
                ),
            )
            CircularGlassIconButton(onClick = onCancel, size = 40.dp) {
                Icon(
                    imageVector = Icons.Rounded.Close,
                    contentDescription = "Close calibration",
                    tint = palette.textPrimary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }

        // Heading & Calibration Ticks
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(top = 12.dp),
        ) {
            Text(
                text = "Touch calibration",
                style = TextStyle(
                    fontFamily = MindyDisplayFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 24.sp,
                    lineHeight = 28.sp,
                    color = palette.textPrimary,
                ),
                textAlign = TextAlign.Center,
            )
            Text(
                text = "Tap the center target the instant it lights up",
                style = TextStyle(
                    fontFamily = MindyBodyFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = palette.textSecondary,
                ),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                repeat(totalTaps) { index ->
                    val filled = index < tapCount
                    Box(
                        modifier = Modifier
                            .size(width = 24.dp, height = 4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (filled) palette.accent else palette.surfaceElevated),
                    )
                }
            }
            Text(
                text = "$tapCount of $totalTaps recorded",
                style = TextStyle(
                    fontFamily = MindyMonoFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontFeatureSettings = "tnum",
                    color = palette.textMuted,
                ),
            )
        }

        // Instrument Reticle
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .pointerInput(isLit) {
                    detectTapGestures {
                        if (isLit) {
                            val elapsed = (System.currentTimeMillis() - litAtMs).coerceAtLeast(1L)
                            samples.add(elapsed)
                            sensory.onHit()
                            tapCount++
                        }
                    }
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Canvas(modifier = Modifier.size(240.dp)) {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val outerR = size.minDimension * 0.46f
                    val midR = size.minDimension * 0.34f
                    val coreR = size.minDimension * 0.21f

                    drawCircle(
                        color = palette.surfaceCard,
                        radius = outerR,
                        center = c,
                    )
                    drawCircle(
                        color = ringColor,
                        radius = outerR,
                        center = c,
                        style = Stroke(width = if (isLit) 2.dp.toPx() else 1.dp.toPx()),
                    )

                    // 24 precision calibration ticks around perimeter (major tick every 3rd)
                    for (i in 0 until 24) {
                        val isMajor = i % 3 == 0
                        val ang = i * (PI / 12.0)
                        val innerFactor = if (isMajor) 0.85f else 0.90f
                        val p0 = Offset(
                            c.x + (outerR * innerFactor * cos(ang)).toFloat(),
                            c.y + (outerR * innerFactor * sin(ang)).toFloat(),
                        )
                        val p1 = Offset(
                            c.x + (outerR * 0.95f * cos(ang)).toFloat(),
                            c.y + (outerR * 0.95f * sin(ang)).toFloat(),
                        )
                        drawLine(
                            color = when {
                                isLit && isMajor -> palette.accent.copy(alpha = 0.8f)
                                isMajor -> palette.hairlineStrong
                                else -> palette.hairline
                            },
                            start = p0,
                            end = p1,
                            strokeWidth = if (isMajor) 1.5.dp.toPx() else 1.dp.toPx(),
                            cap = StrokeCap.Butt,
                        )
                    }

                    // Dashed inner threshold ring
                    drawCircle(
                        color = if (isLit) palette.accent.copy(alpha = 0.55f) else palette.hairline,
                        radius = midR,
                        center = c,
                        style = Stroke(
                            width = 1.dp.toPx(),
                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f),
                        ),
                    )

                    // Matte center tap target
                    drawCircle(
                        color = if (isLit) palette.accent else palette.surfaceElevated,
                        radius = coreR,
                        center = c,
                    )
                    if (!isLit) {
                        drawCircle(
                            color = palette.hairlineStrong,
                            radius = coreR,
                            center = c,
                            style = Stroke(width = 1.dp.toPx()),
                        )
                    }
                }
                Text(
                    text = if (isLit) "TAP" else "WAIT",
                    style = TextStyle(
                        fontFamily = MindyMonoFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp,
                        lineHeight = 18.sp,
                        color = if (isLit) palette.accentOnFill else palette.textMuted,
                    ),
                )
            }

            Spacer(Modifier.height(24.dp))

            val lastSampleText = if (samples.isNotEmpty()) {
                "Last tap · ${samples.last()} ms"
            } else {
                "Waiting for signal"
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(if (samples.isNotEmpty()) palette.accent else palette.textMuted),
                )
                Text(
                    text = lastSampleText,
                    style = TextStyle(
                        fontFamily = MindyMonoFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        fontFeatureSettings = "tnum",
                        color = palette.textSecondary,
                    ),
                )
            }
        }

        // Bottom Info & Cancel
        Column(
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = "Subtracts device touch and display lag across all 51 exercises",
                style = TextStyle(
                    fontFamily = MindyBodyFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = palette.textMuted,
                ),
                textAlign = TextAlign.Center,
            )
            MindyGlassButton(
                text = "Cancel calibration",
                onClick = onCancel,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
