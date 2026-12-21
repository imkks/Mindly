package com.evertrail.mindy.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.mindy.core.data.SessionEntity
import com.evertrail.mindy.core.designsystem.BiomarkerBulletBar
import com.evertrail.mindy.core.designsystem.DualModeRadarChart
import com.evertrail.mindy.core.designsystem.LocalMindyPalette
import com.evertrail.mindy.core.designsystem.MindyBodyFont
import com.evertrail.mindy.core.designsystem.MindyDisplayFont
import com.evertrail.mindy.core.designsystem.MindyMonoFont
import com.evertrail.mindy.core.designsystem.RadarAxisUi
import com.evertrail.mindy.core.designsystem.SegmentedPillToggle
import com.evertrail.mindy.core.designsystem.SmoothAreaTrendChart
import com.evertrail.mindy.core.designsystem.TrendPointUi
import com.evertrail.mindy.core.neuro.DifficultyCurves
import com.evertrail.mindy.core.designsystem.accentColor
import com.evertrail.mindy.core.neuro.BiomarkerSnapshot
import com.evertrail.mindy.core.neuro.CognitiveCategory
import com.evertrail.mindy.core.neuro.CognitiveProfileSummary
import com.evertrail.mindy.core.neuro.GameCatalog
import com.evertrail.mindy.core.neuro.GameId
import kotlin.math.roundToInt

@Composable
fun ProgressScreen(
    profile: CognitiveProfileSummary,
    biomarkers: BiomarkerSnapshot,
    recentSessions: List<SessionEntity>,
    baselineLatencyMs: Long,
    onLaunchGame: (GameId) -> Unit,
) {
    val palette = LocalMindyPalette.current
    var infoExpanded by remember { mutableStateOf(false) }
    var radarMode by remember { mutableIntStateOf(0) } // 0 = Domains, 1 = Biomarkers
    var trendRange by remember { mutableIntStateOf(0) } // 0 = 7 runs, 1 = 30 days
    var trendMetric by remember { mutableIntStateOf(0) } // 0 = Reaction time, 1 = Accuracy
    var scrubbedIndex by remember(trendRange, trendMetric) { mutableStateOf<Int?>(null) }

    val radarAxes = remember(radarMode, profile, biomarkers, palette) {
        if (radarMode == 0) {
            listOf(
                CognitiveCategory.FOCUS,
                CognitiveCategory.MEMORY,
                CognitiveCategory.SPEED,
                CognitiveCategory.LOGIC,
                CognitiveCategory.FLEXIBILITY,
            ).map { cat ->
                val score = profile.domainFor(cat).score0To100 ?: 0
                RadarAxisUi(
                    label = cat.displayName,
                    fraction = (score / 100f).coerceIn(0f, 1f),
                    dotColor = cat.accentColor(palette),
                )
            }
        } else {
            val stabilityFrac = (biomarkers.focusStabilityScore ?: 0) / 100f
            val switchFrac = biomarkers.switchAgilityMs?.let { ((350f - it) / 300f).coerceIn(0.08f, 1f) } ?: 0f
            val brakeFrac = biomarkers.impulseBrakeMs?.let { ((450f - it) / 320f).coerceIn(0.08f, 1f) } ?: 0f
            val spanFrac = biomarkers.workingSpanLevel?.let { (it / 8f).coerceIn(0.08f, 1f) } ?: 0f
            val biasFrac = (biomarkers.biasResistanceScore ?: 0) / 100f
            listOf(
                RadarAxisUi("Stability", stabilityFrac, palette.focusSky),
                RadarAxisUi("Agility", switchFrac, palette.flexEmerald),
                RadarAxisUi("Brake", brakeFrac, palette.signalCoral),
                RadarAxisUi("Span", spanFrac, palette.memoryViolet),
                RadarAxisUi("Bias", biasFrac, palette.speedCyan),
            )
        }
    }

    val rtPoints = if (trendRange == 0) profile.rtTrendLast7 else profile.rtTrendLast30
    val accPoints = if (trendRange == 0) profile.accTrendLast7 else profile.accTrendLast30
    val rtRange = remember(rtPoints) {
        if (rtPoints.isEmpty()) 250f..650f
        else {
            val minV = rtPoints.minOf { it.value }
            val maxV = rtPoints.maxOf { it.value }
            val pad = ((maxV - minV) * 0.25f).coerceAtLeast(40f)
            (minV - pad).coerceAtLeast(80f)..(maxV + pad)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.canvas),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // Header
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Cognitive profile",
                    style = TextStyle(
                        fontFamily = MindyDisplayFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 24.sp,
                        lineHeight = 28.sp,
                        color = palette.textPrimary,
                    ),
                )
                Text(
                    text = "Calibrated scores & biomarkers",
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

        // Collapsible scoring explanation
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { infoExpanded = !infoExpanded },
                shape = RoundedCornerShape(12.dp),
                color = palette.surfaceCard,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "How scoring works",
                            style = TextStyle(
                                fontFamily = MindyBodyFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                color = palette.textPrimary,
                            ),
                        )
                        Icon(
                            imageVector = if (infoExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = palette.textMuted,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                    AnimatedVisibility(visible = infoExpanded) {
                        Column(
                            modifier = Modifier.padding(top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = "Scores reflect adaptive staircase equilibrium (78–82% ZPD) rather than point totals. Baselines lock after 5 sessions per domain.",
                                style = TextStyle(
                                    fontFamily = MindyBodyFont,
                                    fontWeight = FontWeight.Normal,
                                    fontSize = 13.sp,
                                    lineHeight = 19.sp,
                                    color = palette.textSecondary,
                                ),
                            )
                            listOf(
                                "Focus" to "Attention stability, visual scanning, and impulse braking.",
                                "Memory" to "Working memory span, updating, and delayed recall.",
                                "Speed" to "Visual processing velocity and peripheral encoding.",
                                "Logic" to "Inductive pattern completion and Bayesian updating.",
                                "Flexibility" to "Cued task-switching cost and mental adaptation.",
                            ).forEach { (name, desc) ->
                                Text(
                                    text = "$name — $desc",
                                    style = TextStyle(
                                        fontFamily = MindyBodyFont,
                                        fontWeight = FontWeight.Normal,
                                        fontSize = 12.sp,
                                        lineHeight = 18.sp,
                                        color = palette.textMuted,
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Hero Radar + Biomarker Table
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = palette.surfaceCard,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    SegmentedPillToggle(
                        options = listOf("5 domains", "Biomarkers"),
                        selectedIndex = radarMode,
                        onSelect = { radarMode = it },
                    )

                    DualModeRadarChart(
                        axes = radarAxes,
                        fillColor = if (radarMode == 0) palette.speedCyan else palette.accent,
                        secondaryColor = if (radarMode == 0) palette.speedCyan else palette.accent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(240.dp),
                    )

                    HorizontalDivider(thickness = 1.dp, color = palette.hairline)

                    Column(modifier = Modifier.fillMaxWidth()) {
                        data class BiomarkerRowSpec(
                            val label: String,
                            val value: String,
                            val status: String,
                            val isOptimal: Boolean,
                            val fraction: Float?,
                            val optimalRange: ClosedFloatingPointRange<Float>,
                            val dotColor: Color,
                        )
                        val rows = listOf(
                            BiomarkerRowSpec(
                                label = "Stability (IIV)",
                                value = biomarkers.focusStabilityScore?.let { "$it/100" } ?: "—",
                                status = when (val s = biomarkers.focusStabilityScore) {
                                    null -> "Pending"
                                    in 75..100 -> "Sharp"
                                    in 55..74 -> "Steady"
                                    else -> "Building"
                                },
                                isOptimal = (biomarkers.focusStabilityScore ?: 0) >= 75,
                                fraction = biomarkers.focusStabilityScore?.let { (it / 100f).coerceIn(0f, 1f) },
                                optimalRange = 0.70f..1.0f,
                                dotColor = palette.focusSky,
                            ),
                            BiomarkerRowSpec(
                                label = "Switch agility",
                                value = biomarkers.switchAgilityMs?.let { "$it ms" } ?: "—",
                                status = when (val ms = biomarkers.switchAgilityMs) {
                                    null -> "Pending"
                                    else -> if (ms <= 140) "Sharp" else if (ms <= 220) "Steady" else "Building"
                                },
                                isOptimal = (biomarkers.switchAgilityMs ?: Int.MAX_VALUE) <= 140,
                                fraction = biomarkers.switchAgilityMs?.let { ((350f - it) / 300f).coerceIn(0f, 1f) },
                                optimalRange = 0.60f..1.0f,
                                dotColor = palette.flexEmerald,
                            ),
                            BiomarkerRowSpec(
                                label = "Brake (SSRT)",
                                value = biomarkers.impulseBrakeMs?.let { "$it ms" } ?: "—",
                                status = when (val ms = biomarkers.impulseBrakeMs) {
                                    null -> "Pending"
                                    else -> if (ms <= 240) "Sharp" else if (ms <= 310) "Steady" else "Building"
                                },
                                isOptimal = (biomarkers.impulseBrakeMs ?: Int.MAX_VALUE) <= 240,
                                fraction = biomarkers.impulseBrakeMs?.let { ((450f - it) / 320f).coerceIn(0f, 1f) },
                                optimalRange = 0.60f..1.0f,
                                dotColor = palette.signalCoral,
                            ),
                            BiomarkerRowSpec(
                                label = "Working span",
                                value = biomarkers.workingSpanLevel?.let { DifficultyCurves.formatTierBadge(it.roundToInt()) } ?: "—",
                                status = when (val lvl = biomarkers.workingSpanLevel) {
                                    null -> "Pending"
                                    else -> if (lvl >= 4f) "Sharp" else if (lvl >= 2f) "Steady" else "Building"
                                },
                                isOptimal = (biomarkers.workingSpanLevel ?: 0f) >= 4f,
                                fraction = biomarkers.workingSpanLevel?.let { (it / 8f).coerceIn(0f, 1f) },
                                optimalRange = 0.50f..1.0f,
                                dotColor = palette.memoryViolet,
                            ),
                            BiomarkerRowSpec(
                                label = "Bias resistance",
                                value = biomarkers.biasResistanceScore?.let { "$it%" } ?: "—",
                                status = when (val s = biomarkers.biasResistanceScore) {
                                    null -> "Pending"
                                    in 75..100 -> "Sharp"
                                    in 55..74 -> "Steady"
                                    else -> "Building"
                                },
                                isOptimal = (biomarkers.biasResistanceScore ?: 0) >= 75,
                                fraction = biomarkers.biasResistanceScore?.let { (it / 100f).coerceIn(0f, 1f) },
                                optimalRange = 0.70f..1.0f,
                                dotColor = palette.speedCyan,
                            ),
                        )
                        rows.forEachIndexed { idx, spec ->
                            BiomarkerRow(
                                label = spec.label,
                                value = spec.value,
                                status = spec.status,
                                isOptimal = spec.isOptimal,
                                fraction = spec.fraction,
                                optimalRange = spec.optimalRange,
                                dotColor = spec.dotColor,
                            )
                            if (idx < rows.lastIndex) {
                                HorizontalDivider(thickness = 1.dp, color = palette.hairline)
                            }
                        }
                    }
                }
            }
        }

        // Domain Breakdown
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Domain breakdown",
                        style = TextStyle(
                            fontFamily = MindyDisplayFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 16.sp,
                            lineHeight = 22.sp,
                            color = palette.textPrimary,
                        ),
                    )
                    Text(
                        text = "5 sessions per baseline",
                        style = TextStyle(
                            fontFamily = MindyBodyFont,
                            fontWeight = FontWeight.Normal,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = palette.textMuted,
                        ),
                    )
                }

                val order = listOf(
                    CognitiveCategory.SPEED,
                    CognitiveCategory.MEMORY,
                    CognitiveCategory.FOCUS,
                    CognitiveCategory.FLEXIBILITY,
                    CognitiveCategory.LOGIC,
                )
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = palette.surfaceCard,
                    border = BorderStroke(1.dp, palette.hairline),
                ) {
                    Column {
                        order.forEachIndexed { idx, cat ->
                            val m = profile.domainFor(cat)
                            val accent = cat.accentColor(palette)
                            val frac = ((m.score0To100 ?: 0) / 100f).coerceIn(0f, 1f)
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(accent),
                                        )
                                        Text(
                                            text = cat.displayName,
                                            style = TextStyle(
                                                fontFamily = MindyBodyFont,
                                                fontWeight = FontWeight.Medium,
                                                fontSize = 14.sp,
                                                lineHeight = 20.sp,
                                                color = palette.textPrimary,
                                            ),
                                        )
                                    }
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        if (m.score0To100 != null) {
                                            Text(
                                                text = "${m.score0To100}",
                                                style = TextStyle(
                                                    fontFamily = MindyMonoFont,
                                                    fontWeight = FontWeight.Medium,
                                                    fontSize = 12.sp,
                                                    lineHeight = 16.sp,
                                                    fontFeatureSettings = "tnum",
                                                    color = if (m.isCalibrated) accent else palette.textPrimary,
                                                ),
                                                maxLines = 1,
                                            )
                                            Text(
                                                text = if (m.isCalibrated) "/100 · ${DifficultyCurves.formatTierBadge(m.currentTier)}" else "/100 · ${m.calibrationProgress}/5",
                                                style = TextStyle(
                                                    fontFamily = MindyMonoFont,
                                                    fontWeight = FontWeight.Normal,
                                                    fontSize = 12.sp,
                                                    lineHeight = 16.sp,
                                                    fontFeatureSettings = "tnum",
                                                    color = palette.textSecondary,
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        } else {
                                            Text(
                                                text = "0/5",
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
                                        }
                                    }
                                }

                                // Bar with subtle 80% ZPD benchmark tick
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(8.dp),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(4.dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(palette.surfaceElevated),
                                    ) {
                                        if (frac > 0f) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth(frac)
                                                    .fillMaxHeight()
                                                    .clip(RoundedCornerShape(2.dp))
                                                    .background(if (m.isCalibrated) accent else accent.copy(alpha = 0.55f)),
                                            )
                                        }
                                    }
                                    Row(modifier = Modifier.fillMaxWidth()) {
                                        Box(modifier = Modifier.weight(0.8f))
                                        Box(
                                            modifier = Modifier
                                                .width(1.dp)
                                                .height(8.dp)
                                                .background(palette.hairlineStrong),
                                        )
                                        Box(modifier = Modifier.weight(0.2f))
                                    }
                                }
                            }
                            if (idx < order.lastIndex) {
                                HorizontalDivider(
                                    thickness = 1.dp,
                                    color = palette.hairline,
                                    modifier = Modifier.padding(horizontal = 16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Single Dominant Switchable Performance Trend Card
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Performance trend",
                        style = TextStyle(
                            fontFamily = MindyDisplayFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 16.sp,
                            lineHeight = 22.sp,
                            color = palette.textPrimary,
                        ),
                    )
                    SegmentedPillToggle(
                        options = listOf("7 runs", "30 days"),
                        selectedIndex = trendRange,
                        onSelect = { trendRange = it },
                    )
                }

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = palette.surfaceCard,
                    border = BorderStroke(1.dp, palette.hairline),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        SegmentedPillToggle(
                            options = listOf("Reaction time", "Accuracy"),
                            selectedIndex = trendMetric,
                            onSelect = { trendMetric = it },
                        )

                        val activePoints = if (trendMetric == 0) rtPoints else accPoints
                        val scrubbedPoint = scrubbedIndex?.let { activePoints.getOrNull(it) }
                        val deltaPair = remember(trendMetric, activePoints) {
                            if (activePoints.size < 2) {
                                null
                            } else {
                                val delta = (activePoints.last().value - activePoints.first().value).roundToInt()
                                val prefix = if (delta > 0) "+" else ""
                                if (trendMetric == 0) {
                                    "$prefix$delta ms vs ${activePoints.first().label}" to delta
                                } else {
                                    "$prefix$delta% vs ${activePoints.first().label}" to delta
                                }
                            }
                        }
                        val metaText = if (scrubbedPoint != null) {
                            val formatted = if (trendMetric == 0) "${scrubbedPoint.value.roundToInt()} ms" else "${scrubbedPoint.value.roundToInt()}%"
                            "${scrubbedPoint.label} · $formatted"
                        } else if (trendMetric == 0) {
                            val calib = if (baselineLatencyMs > 0L) "Calibrated (-${baselineLatencyMs} ms)" else "Uncalibrated"
                            "Lower is faster · $calib"
                        } else {
                            "Adaptive staircase · Target 78–82% ZPD"
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = metaText,
                                style = TextStyle(
                                    fontFamily = MindyMonoFont,
                                    fontWeight = if (scrubbedPoint != null) FontWeight.Medium else FontWeight.Normal,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    fontFeatureSettings = "tnum",
                                    color = if (scrubbedPoint != null) palette.textPrimary else palette.textMuted,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (deltaPair != null) {
                                val (deltaLabel, deltaVal) = deltaPair
                                val deltaColor = if (trendMetric == 0) {
                                    when {
                                        deltaVal <= -5 -> palette.positive
                                        deltaVal >= 15 -> palette.accent
                                        else -> palette.textSecondary
                                    }
                                } else {
                                    if (deltaVal >= 3) palette.positive else palette.textSecondary
                                }
                                Text(
                                    text = deltaLabel,
                                    style = TextStyle(
                                        fontFamily = MindyMonoFont,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 11.sp,
                                        lineHeight = 14.sp,
                                        fontFeatureSettings = "tnum",
                                        color = deltaColor,
                                    ),
                                    maxLines = 1,
                                )
                            }
                        }

                        if (trendMetric == 0) {
                            SmoothAreaTrendChart(
                                points = rtPoints.map { TrendPointUi(it.label, it.value) },
                                lineColor = palette.accent,
                                yRange = rtRange,
                                yFormatter = { "${it.roundToInt()} ms" },
                                onSelectedIndexChange = { scrubbedIndex = it },
                                modifier = Modifier.height(220.dp),
                            )
                        } else {
                            SmoothAreaTrendChart(
                                points = accPoints.map { TrendPointUi(it.label, it.value) },
                                lineColor = palette.speedCyan,
                                yRange = 25f..100f,
                                yFormatter = { "${it.roundToInt()}%" },
                                targetBand = 78f..82f,
                                targetBandLabel = "78–82% ZPD",
                                targetBandColor = palette.positive,
                                onSelectedIndexChange = { scrubbedIndex = it },
                                modifier = Modifier.height(220.dp),
                            )
                        }
                        if (activePoints.size >= 2 && scrubbedPoint == null) {
                            Text(
                                text = "Drag chart to inspect",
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
                }
            }
        }

        // Recent Sessions
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Recent sessions",
                    style = TextStyle(
                        fontFamily = MindyDisplayFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 16.sp,
                        lineHeight = 22.sp,
                        color = palette.textPrimary,
                    ),
                )

                if (recentSessions.isEmpty()) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = palette.surfaceCard,
                        border = BorderStroke(1.dp, palette.hairline),
                    ) {
                        Text(
                            text = "No completed sessions yet. Launch the daily circuit from Dashboard to record your first run.",
                            style = TextStyle(
                                fontFamily = MindyBodyFont,
                                fontWeight = FontWeight.Normal,
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = palette.textSecondary,
                            ),
                            modifier = Modifier.padding(16.dp),
                        )
                    }
                } else {
                    val shown = recentSessions.take(8)
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        color = palette.surfaceCard,
                        border = BorderStroke(1.dp, palette.hairline),
                    ) {
                        Column {
                            shown.forEachIndexed { idx, session ->
                                val spec = runCatching { GameCatalog.get(GameId.valueOf(session.gameId)) }.getOrNull()
                                val accent = spec?.category?.accentColor(palette) ?: palette.textMuted
                                val rtLabel = if (session.medianRtMs > 0L) "${session.medianRtMs} ms" else "—"
                                val accPct = (session.accuracy * 100f).roundToInt()

                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { spec?.let { onLaunchGame(it.id) } }
                                        .padding(16.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.weight(1f),
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(6.dp)
                                                    .clip(CircleShape)
                                                    .background(accent),
                                            )
                                            Text(
                                                text = spec?.title ?: session.gameId,
                                                style = TextStyle(
                                                    fontFamily = MindyBodyFont,
                                                    fontWeight = FontWeight.Medium,
                                                    fontSize = 14.sp,
                                                    lineHeight = 20.sp,
                                                    color = palette.textPrimary,
                                                ),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        Text(
                                            text = "$accPct% · $rtLabel · ${DifficultyCurves.formatTierBadge(session.endTier)}",
                                            style = TextStyle(
                                                fontFamily = MindyMonoFont,
                                                fontWeight = FontWeight.Normal,
                                                fontSize = 12.sp,
                                                lineHeight = 16.sp,
                                                fontFeatureSettings = "tnum",
                                                color = palette.textSecondary,
                                            ),
                                            maxLines = 1,
                                        )
                                    }
                                    if (session.strategyCard.isNotBlank()) {
                                        Text(
                                            text = session.strategyCard,
                                            style = TextStyle(
                                                fontFamily = MindyBodyFont,
                                                fontWeight = FontWeight.Normal,
                                                fontSize = 13.sp,
                                                lineHeight = 18.sp,
                                                color = palette.textSecondary,
                                            ),
                                            modifier = Modifier.padding(start = 14.dp),
                                        )
                                    }
                                }
                                if (idx < shown.lastIndex) {
                                    HorizontalDivider(
                                        thickness = 1.dp,
                                        color = palette.hairline,
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BiomarkerRow(
    label: String,
    value: String,
    status: String,
    isOptimal: Boolean,
    fraction: Float?,
    optimalRange: ClosedFloatingPointRange<Float>,
    dotColor: Color,
) {
    val palette = LocalMindyPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.weight(1f),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Column(verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Text(
                    text = label,
                    style = TextStyle(
                        fontFamily = MindyBodyFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = 13.sp,
                        lineHeight = 16.sp,
                        color = palette.textSecondary,
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = status,
                    style = TextStyle(
                        fontFamily = MindyMonoFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = 11.sp,
                        lineHeight = 13.sp,
                        color = if (isOptimal) palette.positive else palette.textMuted,
                    ),
                    maxLines = 1,
                )
            }
        }
        BiomarkerBulletBar(
            fraction = fraction,
            optimalRange = optimalRange,
            accentColor = dotColor,
        )
        Text(
            text = value,
            style = TextStyle(
                fontFamily = MindyMonoFont,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontFeatureSettings = "tnum",
                color = palette.textPrimary,
            ),
            textAlign = TextAlign.End,
            maxLines = 1,
            modifier = Modifier.width(58.dp),
        )
    }
}
