package com.evertrail.mindy.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Psychology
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
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.mindy.core.data.SessionEntity
import com.evertrail.mindy.core.designsystem.DualModeRadarChart
import com.evertrail.mindy.core.designsystem.LocalMindyPalette
import com.evertrail.mindy.core.designsystem.MindyBodyFont
import com.evertrail.mindy.core.designsystem.MindyDisplayFont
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

@OptIn(ExperimentalLayoutApi::class)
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
    var trendRange by remember { mutableIntStateOf(0) } // 0 = 7 Sessions, 1 = 30 Days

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
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Header
        item {
            Column {
                Text(
                    text = "Cognitive Profile",
                    fontFamily = MindyDisplayFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 26.sp,
                    color = palette.textPrimary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Calibrated performance & clinical biomarkers",
                    fontFamily = MindyBodyFont,
                    fontSize = 13.sp,
                    color = palette.textSecondary,
                )
            }
        }

        // Collapsible "Understanding Your 5 Dimensions"
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable { infoExpanded = !infoExpanded },
                shape = RoundedCornerShape(18.dp),
                color = palette.surfaceCard,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Psychology,
                                contentDescription = null,
                                tint = palette.ritualVioletSoft,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "Understanding Your 5 Dimensions",
                                fontFamily = MindyDisplayFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp,
                                color = palette.textPrimary,
                            )
                        }
                        Icon(
                            imageVector = if (infoExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = palette.textSecondary,
                        )
                    }
                    AnimatedVisibility(visible = infoExpanded) {
                        Column(
                            modifier = Modifier.padding(top = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "Scores reflect adaptive staircase equilibrium (78–82% ZPD) rather than arbitrary point totals. Baselines lock after 5 calibrated sessions per domain.",
                                fontFamily = MindyBodyFont,
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                color = palette.textSecondary,
                            )
                            listOf(
                                "Focus" to "Attention stability, visual scanning, and impulse braking.",
                                "Memory" to "Working memory span, updating, and delayed recall.",
                                "Speed" to "Visual processing velocity and peripheral encoding.",
                                "Logic" to "Inductive pattern completion and Bayesian updating.",
                                "Flexibility" to "Cued task-switching cost and mental adaptation.",
                            ).forEach { (name, desc) ->
                                Text(
                                    text = "• $name: $desc",
                                    fontFamily = MindyBodyFont,
                                    fontSize = 12.sp,
                                    color = palette.textMuted,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Hero Dual-Mode Radar Card + 5 Clinical Biomarker Pills
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = palette.surfaceCard,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    SegmentedPillToggle(
                        options = listOf("5 Domains", "Biomarkers"),
                        selectedIndex = radarMode,
                        onSelect = { radarMode = it },
                    )

                    DualModeRadarChart(
                        axes = radarAxes,
                        fillColor = if (radarMode == 0) palette.speedCyan else palette.ritualVioletSoft,
                        secondaryColor = if (radarMode == 0) palette.activityOrange else palette.flexEmerald,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(228.dp),
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        BiomarkerChip("Stability (IIV)", biomarkers.focusStabilityScore?.let { "$it/100" } ?: "—", palette.focusSky)
                        BiomarkerChip("Switch Agility", biomarkers.switchAgilityMs?.let { "$it ms" } ?: "—", palette.flexEmerald)
                        BiomarkerChip("Brake (SSRT)", biomarkers.impulseBrakeMs?.let { "$it ms" } ?: "—", palette.signalCoral)
                        BiomarkerChip("Working Span", biomarkers.workingSpanLevel?.let { "T${it.roundToInt()}" } ?: "—", palette.memoryViolet)
                        BiomarkerChip("Bias Resistance", biomarkers.biasResistanceScore?.let { "$it%" } ?: "—", palette.speedCyan)
                    }
                }
            }
        }

        // Domain Breakdown Section
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Domain Breakdown",
                    fontFamily = MindyDisplayFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = palette.textPrimary,
                )
                Text(
                    text = "Baseline requires 5 sessions",
                    fontFamily = MindyBodyFont,
                    fontSize = 11.sp,
                    color = palette.textMuted,
                )
            }
        }

        items(
            items = listOf(
                CognitiveCategory.SPEED,
                CognitiveCategory.MEMORY,
                CognitiveCategory.FOCUS,
                CognitiveCategory.FLEXIBILITY,
                CognitiveCategory.LOGIC,
            ),
            key = { it.name },
        ) { cat ->
            val m = profile.domainFor(cat)
            val accent = cat.accentColor(palette)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = palette.surfaceCard,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min),
                ) {
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .fillMaxHeight()
                            .background(accent),
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = cat.displayName,
                                fontFamily = MindyDisplayFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                color = palette.textPrimary,
                            )
                            val status = when {
                                m.isCalibrated -> "${m.score0To100}/100 · T${m.currentTier} · Calibrated"
                                m.sessionsCount > 0 -> "${m.score0To100}/100 · T${m.currentTier} · Calibrating ${m.calibrationProgress}/5"
                                else -> "— · Baseline Pending 0/5"
                            }
                            Text(
                                text = status,
                                fontFamily = MindyBodyFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 11.sp,
                                color = palette.textSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(palette.surfaceElevated),
                        ) {
                            val frac = ((m.score0To100 ?: 0) / 100f).coerceIn(0f, 1f)
                            if (frac > 0f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(frac)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(accent),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Performance Trends Header + Segmented Pill
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Performance Trends",
                    fontFamily = MindyDisplayFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = palette.textPrimary,
                )
                SegmentedPillToggle(
                    options = listOf("7 Runs", "30 Days"),
                    selectedIndex = trendRange,
                    onSelect = { trendRange = it },
                )
            }
        }

        // Reaction Time Area Line Chart
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = palette.surfaceCard,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Reaction Time (ms)",
                                fontFamily = MindyDisplayFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                color = palette.textPrimary,
                            )
                            Text(
                                text = "Lower is faster",
                                fontFamily = MindyBodyFont,
                                fontSize = 11.sp,
                                color = palette.textMuted,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = palette.activityOrange.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, palette.activityOrange.copy(alpha = 0.35f)),
                        ) {
                            Text(
                                text = if (baselineLatencyMs > 0L) "Calibrated · -${baselineLatencyMs}ms" else "Uncalibrated",
                                fontFamily = MindyBodyFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.sp,
                                color = palette.activityOrange,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            )
                        }
                    }
                    SmoothAreaTrendChart(
                        points = rtPoints.map { TrendPointUi(it.label, it.value) },
                        lineColor = palette.activityOrange,
                        yRange = rtRange,
                        yFormatter = { "${it.roundToInt()}ms" },
                        modifier = Modifier.height(168.dp),
                    )
                }
            }
        }

        // Accuracy Area Line Chart with 78-82% Optimal ZPD Band
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = palette.surfaceCard,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Accuracy (%)",
                                fontFamily = MindyDisplayFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                color = palette.textPrimary,
                            )
                            Text(
                                text = "Adaptive staircase keeps you challenged",
                                fontFamily = MindyBodyFont,
                                fontSize = 11.sp,
                                color = palette.textMuted,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = palette.speedCyan.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, palette.speedCyan.copy(alpha = 0.35f)),
                        ) {
                            Text(
                                text = "ZPD: 78–82%",
                                fontFamily = MindyBodyFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.sp,
                                color = palette.speedCyan,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            )
                        }
                    }
                    SmoothAreaTrendChart(
                        points = accPoints.map { TrendPointUi(it.label, it.value) },
                        lineColor = palette.speedCyan,
                        yRange = 25f..100f,
                        yFormatter = { "${it.roundToInt()}%" },
                        targetBand = 78f..82f,
                        targetBandLabel = "Target ZPD",
                        modifier = Modifier.height(168.dp),
                    )
                }
            }
        }

        // Recent Sessions & Earned Strategy Cards
        item {
            Text(
                text = "Recent Sessions",
                fontFamily = MindyDisplayFont,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = palette.textPrimary,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        if (recentSessions.isEmpty()) {
            item {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = palette.surfaceCard,
                    border = BorderStroke(1.dp, palette.hairline),
                ) {
                    Text(
                        text = "No completed sessions yet. Launch Today's Cognitive Ritual from the Dashboard to earn your first strategy card.",
                        fontFamily = MindyBodyFont,
                        fontSize = 13.sp,
                        color = palette.textSecondary,
                        modifier = Modifier.padding(18.dp),
                    )
                }
            }
        } else {
            items(items = recentSessions.take(8), key = { it.id }) { session ->
                val spec = runCatching { GameCatalog.get(GameId.valueOf(session.gameId)) }.getOrNull()
                val accent = spec?.category?.accentColor(palette) ?: palette.ritualVioletSoft
                val rtLabel = if (session.medianRtMs > 0L) "${session.medianRtMs} ms" else "—"
                val accPct = (session.accuracy * 100f).roundToInt()

                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { spec?.let { onLaunchGame(it.id) } },
                    shape = RoundedCornerShape(16.dp),
                    color = palette.surfaceCard,
                    border = BorderStroke(1.dp, palette.hairline),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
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
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(accent),
                                )
                                Text(
                                    text = "${spec?.title ?: session.gameId} · $accPct% · $rtLabel",
                                    fontFamily = MindyDisplayFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    color = palette.textPrimary,
                                )
                            }
                            Text(
                                text = "T${session.endTier}",
                                fontFamily = MindyBodyFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp,
                                color = accent,
                            )
                        }
                        if (session.strategyCard.isNotBlank()) {
                            Text(
                                text = "“${session.strategyCard}”",
                                fontFamily = MindyBodyFont,
                                fontStyle = FontStyle.Italic,
                                fontSize = 12.sp,
                                lineHeight = 17.sp,
                                color = palette.textSecondary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BiomarkerChip(
    label: String,
    value: String,
    dotColor: Color,
) {
    val palette = LocalMindyPalette.current
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = palette.surfaceElevated,
        border = BorderStroke(1.dp, palette.hairline),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Text(
                text = "$label · $value",
                fontFamily = MindyBodyFont,
                fontWeight = FontWeight.Medium,
                fontSize = 11.sp,
                color = palette.textPrimary,
            )
        }
    }
}
