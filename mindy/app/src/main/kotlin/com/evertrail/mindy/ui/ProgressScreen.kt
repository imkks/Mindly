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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.mindy.core.data.SessionEntity
import com.evertrail.mindy.core.designsystem.DualModeRadarChart
import com.evertrail.mindy.core.designsystem.LocalMindyPalette
import com.evertrail.mindy.core.designsystem.MindyBodyFont
import com.evertrail.mindy.core.designsystem.MindyDisplayFont
import com.evertrail.mindy.core.designsystem.MindyMonoFont
import com.evertrail.mindy.core.designsystem.RadarAxisUi
import com.evertrail.mindy.core.designsystem.SegmentedPillToggle
import com.evertrail.mindy.core.designsystem.SmoothAreaTrendChart
import com.evertrail.mindy.core.designsystem.TrendPointUi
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
                        fillColor = palette.accent,
                        secondaryColor = palette.accent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(240.dp),
                    )

                    HorizontalDivider(thickness = 1.dp, color = palette.hairline)

                    Column(modifier = Modifier.fillMaxWidth()) {
                        val rows = listOf(
                            Triple("Stability (IIV)", biomarkers.focusStabilityScore?.let { "$it/100" } ?: "—", palette.focusSky),
                            Triple("Switch agility", biomarkers.switchAgilityMs?.let { "$it ms" } ?: "—", palette.flexEmerald),
                            Triple("Brake (SSRT)", biomarkers.impulseBrakeMs?.let { "$it ms" } ?: "—", palette.signalCoral),
                            Triple("Working span", biomarkers.workingSpanLevel?.let { "T${it.roundToInt()}" } ?: "—", palette.memoryViolet),
                            Triple("Bias resistance", biomarkers.biasResistanceScore?.let { "$it%" } ?: "—", palette.speedCyan),
                        )
                        rows.forEachIndexed { idx, (label, value, dot) ->
                            BiomarkerRow(label = label, value = value, dotColor = dot)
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
                            val status = when {
                                m.isCalibrated -> "${m.score0To100}/100 · T${m.currentTier}"
                                m.sessionsCount > 0 -> "${m.score0To100}/100 · ${m.calibrationProgress}/5"
                                else -> "0/5"
                            }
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
                                    Text(
                                        text = status,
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
                                                    .background(if (m.isCalibrated) accent else palette.textMuted),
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

                        val metaText = if (trendMetric == 0) {
                            val calib = if (baselineLatencyMs > 0L) "Calibrated (-${baselineLatencyMs} ms)" else "Uncalibrated"
                            "Lower is faster · $calib"
                        } else {
                            "Adaptive staircase · Target 78–82% ZPD"
                        }
                        Text(
                            text = metaText,
                            style = TextStyle(
                                fontFamily = MindyMonoFont,
                                fontWeight = FontWeight.Normal,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                fontFeatureSettings = "tnum",
                                color = palette.textMuted,
                            ),
                        )

                        if (trendMetric == 0) {
                            SmoothAreaTrendChart(
                                points = rtPoints.map { TrendPointUi(it.label, it.value) },
                                lineColor = palette.accent,
                                yRange = rtRange,
                                yFormatter = { "${it.roundToInt()} ms" },
                                modifier = Modifier.height(220.dp),
                            )
                        } else {
                            SmoothAreaTrendChart(
                                points = accPoints.map { TrendPointUi(it.label, it.value) },
                                lineColor = palette.accent,
                                yRange = 25f..100f,
                                yFormatter = { "${it.roundToInt()}%" },
                                targetBand = 78f..82f,
                                targetBandLabel = "78–82% ZPD",
                                modifier = Modifier.height(220.dp),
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
                                            text = "$accPct% · $rtLabel · T${session.endTier}",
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
    dotColor: Color,
) {
    val palette = LocalMindyPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Text(
                text = label,
                style = TextStyle(
                    fontFamily = MindyBodyFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    color = palette.textSecondary,
                ),
            )
        }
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
        )
    }
}
