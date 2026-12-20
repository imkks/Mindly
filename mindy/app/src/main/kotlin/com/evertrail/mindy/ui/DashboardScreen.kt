package com.evertrail.mindy.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.mindy.core.data.MemoryThreadEntity
import com.evertrail.mindy.core.neuro.DifficultyCurves
import com.evertrail.mindy.core.designsystem.CircularGlassIconButton
import com.evertrail.mindy.core.designsystem.GameIconCatalog
import com.evertrail.mindy.core.designsystem.HabitCalendarStrip
import com.evertrail.mindy.core.designsystem.HabitDayUi
import com.evertrail.mindy.core.designsystem.LocalMindyPalette
import com.evertrail.mindy.core.designsystem.MindyBodyFont
import com.evertrail.mindy.core.designsystem.MindyDisplayFont
import com.evertrail.mindy.core.designsystem.MindyMonoFont
import com.evertrail.mindy.core.designsystem.MindyPrimaryButton
import com.evertrail.mindy.core.designsystem.WeeklyBarUi
import com.evertrail.mindy.core.designsystem.WeeklyProgressBarChart
import com.evertrail.mindy.core.designsystem.accentColor
import com.evertrail.mindy.core.neuro.CognitiveCategory
import com.evertrail.mindy.core.neuro.CognitiveProfileSummary
import com.evertrail.mindy.core.neuro.DailyRitualEngine
import com.evertrail.mindy.core.neuro.DomainMetrics
import com.evertrail.mindy.core.neuro.GameCatalog
import com.evertrail.mindy.core.neuro.GameId
import com.evertrail.mindy.engine.gamehost.BrainGamePlugin
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun DashboardScreen(
    displayName: String,
    profile: CognitiveProfileSummary,
    ritualGameIds: List<GameId>,
    ritualCompletedIds: Set<GameId>,
    activeMemoryThread: MemoryThreadEntity?,
    pluginsById: Map<GameId, BrainGamePlugin>,
    isAudioMuted: Boolean,
    baselineLatencyMs: Long,
    onOpenCalibration: () -> Unit,
    onToggleAudio: () -> Unit,
    onLaunchGame: (GameId) -> Unit,
    onStartProtocol: (List<GameId>, String) -> Unit,
    onOpenTrainCategory: (CognitiveCategory) -> Unit,
    onOpenProgress: () -> Unit,
    onCompleteMemoryThread: (MemoryThreadEntity, List<String>) -> Float,
) {
    val palette = LocalMindyPalette.current
    var showRecallSheet by remember { mutableStateOf(false) }

    val todayLabel = remember {
        LocalDate.now().format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH))
    }

    val doneCount = ritualGameIds.count { it in ritualCompletedIds }
    val nextRitualGame = ritualGameIds.firstOrNull { it !in ritualCompletedIds }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.canvas),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp),
    ) {
        // 1. Context Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = todayLabel,
                        style = TextStyle(
                            fontFamily = MindyDisplayFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 24.sp,
                            lineHeight = 28.sp,
                            fontFeatureSettings = "tnum",
                            color = palette.textPrimary,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = displayName,
                            style = TextStyle(
                                fontFamily = MindyMonoFont,
                                fontWeight = FontWeight.Normal,
                                fontSize = 13.sp,
                                lineHeight = 16.sp,
                                fontFeatureSettings = "tnum",
                                color = palette.textSecondary,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "·",
                            style = TextStyle(
                                fontFamily = MindyMonoFont,
                                fontSize = 13.sp,
                                color = palette.textMuted,
                            ),
                        )
                        Icon(
                            imageVector = Icons.Rounded.LocalFireDepartment,
                            contentDescription = null,
                            tint = palette.accent,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = "${profile.currentStreakDays}d",
                            style = TextStyle(
                                fontFamily = MindyMonoFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.sp,
                                lineHeight = 16.sp,
                                fontFeatureSettings = "tnum",
                                color = palette.accent,
                            ),
                            maxLines = 1,
                        )
                    }
                }
                Spacer(Modifier.width(12.dp))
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

        // 2. Daily Circuit Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = palette.surfaceCard,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    // Multi-segment domain color bar encoding today's circuit mix
                    if (ritualGameIds.isNotEmpty()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp),
                        ) {
                            ritualGameIds.forEach { gid ->
                                val segAccent = GameCatalog.get(gid).category.accentColor(palette)
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .background(segAccent),
                                )
                            }
                        }
                    }

                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Daily circuit",
                                style = TextStyle(
                                    fontFamily = MindyDisplayFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 18.sp,
                                    lineHeight = 24.sp,
                                    color = palette.textPrimary,
                                ),
                            )
                            Text(
                                text = "$doneCount/${ritualGameIds.size}",
                                style = TextStyle(
                                    fontFamily = MindyMonoFont,
                                    fontWeight = FontWeight.Normal,
                                    fontSize = 13.sp,
                                    lineHeight = 16.sp,
                                    fontFeatureSettings = "tnum",
                                    color = palette.textMuted,
                                ),
                            )
                        }

                        Column {
                            ritualGameIds.forEachIndexed { idx, gid ->
                                val spec = GameCatalog.get(gid)
                                val domainAccent = spec.category.accentColor(palette)
                                val done = gid in ritualCompletedIds
                                val isNext = gid == nextRitualGame
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(52.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .clickable { onLaunchGame(gid) },
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    val plugin = pluginsById[gid]
                                    Box(
                                        modifier = Modifier
                                            .size(32.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .background(
                                                when {
                                                    done -> palette.positive.copy(alpha = 0.14f)
                                                    palette.isDark -> domainAccent.copy(alpha = 0.14f)
                                                    else -> palette.surfaceElevated
                                                },
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        when {
                                            done -> Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = "Completed",
                                                tint = palette.positive,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            plugin != null -> plugin.CardPreviewGlyph(modifier = Modifier.size(20.dp))
                                            else -> Icon(
                                                imageVector = GameIconCatalog.iconFor(gid),
                                                contentDescription = null,
                                                tint = domainAccent,
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = spec.title,
                                            style = TextStyle(
                                                fontFamily = MindyBodyFont,
                                                fontWeight = FontWeight.Medium,
                                                fontSize = 14.sp,
                                                lineHeight = 18.sp,
                                                color = if (done) palette.textSecondary else palette.textPrimary,
                                            ),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = spec.category.displayName,
                                            style = TextStyle(
                                                fontFamily = MindyBodyFont,
                                                fontWeight = FontWeight.Normal,
                                                fontSize = 12.sp,
                                                lineHeight = 16.sp,
                                                color = palette.textMuted,
                                            ),
                                            maxLines = 1,
                                        )
                                    }
                                    if (isNext) {
                                        Text(
                                            text = "Next",
                                            style = TextStyle(
                                                fontFamily = MindyMonoFont,
                                                fontWeight = FontWeight.Medium,
                                                fontSize = 12.sp,
                                                lineHeight = 16.sp,
                                                color = domainAccent,
                                            ),
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Rounded.ChevronRight,
                                            contentDescription = null,
                                            tint = palette.textMuted,
                                            modifier = Modifier.size(16.dp),
                                        )
                                    }
                                }
                                if (idx < ritualGameIds.lastIndex) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .width(32.dp)
                                                .height(12.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .width(1.5.dp)
                                                    .height(12.dp)
                                                    .background(
                                                        when {
                                                            done -> palette.positive
                                                            isNext -> domainAccent.copy(alpha = 0.55f)
                                                            else -> palette.hairlineStrong
                                                        },
                                                    ),
                                            )
                                        }
                                        HorizontalDivider(
                                            thickness = 1.dp,
                                            color = palette.hairline,
                                            modifier = Modifier
                                                .weight(1f)
                                                .padding(start = 12.dp),
                                        )
                                    }
                                }
                            }
                        }

                        // Segmented calibration tick progress bar
                        val allDone = ritualGameIds.isNotEmpty() && doneCount == ritualGameIds.size
                        val tickColor = if (allDone) palette.positive else palette.accent
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp),
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            val segmentCount = ritualGameIds.size.coerceAtLeast(1)
                            repeat(segmentCount) { i ->
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(if (i < doneCount) tickColor else palette.surfaceElevated),
                                )
                            }
                        }

                        val ctaText = when {
                            nextRitualGame == null -> "Replay circuit"
                            doneCount == 0 -> "Start circuit"
                            else -> "Continue circuit"
                        }
                        MindyPrimaryButton(
                            text = ctaText,
                            accentColor = palette.accent,
                            useHyperAmberGradient = false,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                val queue = if (nextRitualGame != null) {
                                    ritualGameIds.filter { it !in ritualCompletedIds }
                                } else {
                                    ritualGameIds
                                }
                                onStartProtocol(queue, "Daily circuit")
                            },
                        )
                    }
                }
            }
        }

        // 3. Contextual Delayed Memory Thread Strip (only when incubating)
        if (activeMemoryThread != null) {
            item {
                val minsAgo = ((System.currentTimeMillis() - activeMemoryThread.createdAtMs) / 60_000L).coerceAtLeast(1L)
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showRecallSheet = true },
                    shape = RoundedCornerShape(12.dp),
                    color = palette.surfaceCard,
                    border = BorderStroke(1.dp, palette.hairline),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(6.dp)
                                .clip(CircleShape)
                                .background(palette.accent),
                        )
                        Text(
                            text = activeMemoryThread.label,
                            style = TextStyle(
                                fontFamily = MindyBodyFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                color = palette.textPrimary,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "${minsAgo}m",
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
                            text = "Recall",
                            style = TextStyle(
                                fontFamily = MindyBodyFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.sp,
                                lineHeight = 16.sp,
                                color = palette.accent,
                            ),
                        )
                    }
                }
            }
        }

        // 3b. Uncalibrated Device Touch Latency Prompt
        if (baselineLatencyMs == 0L) {
            item {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onOpenCalibration),
                    shape = RoundedCornerShape(12.dp),
                    color = palette.surfaceCard,
                    border = BorderStroke(1.dp, palette.hairline),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(palette.accent.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.TouchApp,
                                contentDescription = null,
                                tint = palette.accent,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Touch latency uncalibrated",
                                style = TextStyle(
                                    fontFamily = MindyBodyFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 13.sp,
                                    lineHeight = 18.sp,
                                    color = palette.textPrimary,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "Subtract screen lag for accurate RT",
                                style = TextStyle(
                                    fontFamily = MindyBodyFont,
                                    fontWeight = FontWeight.Normal,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    color = palette.textMuted,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "10s lab",
                                style = TextStyle(
                                    fontFamily = MindyMonoFont,
                                    fontWeight = FontWeight.Normal,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    color = palette.accent,
                                ),
                            )
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = palette.textMuted,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }
        }

        // 4. 7-Day Habit Strip
        item {
            HabitCalendarStrip(
                days = profile.weekDays.map {
                    HabitDayUi(
                        dayLetter = it.dayLetter,
                        dayOfMonth = it.dayOfMonth,
                        sessionsCount = it.sessionsCount,
                        isToday = it.isToday,
                    )
                },
            )
        }

        // 5. Domains Index
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Domains",
                        style = TextStyle(
                            fontFamily = MindyDisplayFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 16.sp,
                            lineHeight = 22.sp,
                            color = palette.textPrimary,
                        ),
                    )
                    Text(
                        text = "5 calibrated areas",
                        style = TextStyle(
                            fontFamily = MindyBodyFont,
                            fontWeight = FontWeight.Normal,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = palette.textMuted,
                        ),
                    )
                }

                val orderedCategories = listOf(
                    CognitiveCategory.FOCUS,
                    CognitiveCategory.MEMORY,
                    CognitiveCategory.SPEED,
                    CognitiveCategory.LOGIC,
                    CognitiveCategory.FLEXIBILITY,
                )
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = palette.surfaceCard,
                    border = BorderStroke(1.dp, palette.hairline),
                ) {
                    Column {
                        orderedCategories.forEachIndexed { idx, cat ->
                            DomainIndexRow(
                                metrics = profile.domainFor(cat),
                                onClick = { onOpenTrainCategory(cat) },
                            )
                            if (idx < orderedCategories.lastIndex) {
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

        // 6. Quick Protocols
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Quick protocols",
                    style = TextStyle(
                        fontFamily = MindyDisplayFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 16.sp,
                        lineHeight = 22.sp,
                        color = palette.textPrimary,
                    ),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Max),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    QuickProtocolCard(
                        title = DailyRitualEngine.quickWakeup.title,
                        subtitle = DailyRitualEngine.quickWakeup.subtitle,
                        icon = Icons.Rounded.Bolt,
                        accent = palette.speedCyan,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        onClick = { onStartProtocol(DailyRitualEngine.quickWakeup.gameIds, "Quick Wakeup") },
                    )
                    QuickProtocolCard(
                        title = DailyRitualEngine.deepFocus.title,
                        subtitle = DailyRitualEngine.deepFocus.subtitle,
                        icon = Icons.Rounded.CenterFocusStrong,
                        accent = palette.focusSky,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight(),
                        onClick = { onStartProtocol(DailyRitualEngine.deepFocus.gameIds, "Deep Focus") },
                    )
                }
            }
        }

        // 7. Weekly Cadence Bar Chart
        item {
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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Weekly cadence",
                            style = TextStyle(
                                fontFamily = MindyDisplayFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 16.sp,
                                lineHeight = 22.sp,
                                color = palette.textPrimary,
                            ),
                        )
                        Text(
                            text = "Last 7 days",
                            style = TextStyle(
                                fontFamily = MindyBodyFont,
                                fontWeight = FontWeight.Normal,
                                fontSize = 12.sp,
                                lineHeight = 16.sp,
                                color = palette.textMuted,
                            ),
                        )
                    }
                    WeeklyProgressBarChart(
                        days = profile.weekDays.map {
                            WeeklyBarUi(
                                dayShort = it.dayShort,
                                sessionsCount = it.sessionsCount,
                                isToday = it.isToday,
                            )
                        },
                    )
                }
            }
        }

        // 8. Performance Interpretation Card
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onOpenProgress),
                shape = RoundedCornerShape(16.dp),
                color = palette.surfaceCard,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = profile.snapshot.performanceInterpretationText,
                        style = TextStyle(
                            fontFamily = MindyBodyFont,
                            fontWeight = FontWeight.Normal,
                            fontSize = 14.sp,
                            lineHeight = 20.sp,
                            color = palette.textSecondary,
                        ),
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Open cognitive profile",
                            style = TextStyle(
                                fontFamily = MindyBodyFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                color = palette.textPrimary,
                            ),
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = null,
                            tint = palette.textSecondary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }

    if (showRecallSheet && activeMemoryThread != null) {
        MemoryThreadRecallSheet(
            thread = activeMemoryThread,
            onDismiss = { showRecallSheet = false },
            onSubmit = { recalled ->
                onCompleteMemoryThread(activeMemoryThread, recalled)
            },
        )
    }
}

@Composable
private fun DomainIndexRow(
    metrics: DomainMetrics,
    onClick: () -> Unit,
) {
    val palette = LocalMindyPalette.current
    val accent = metrics.category.accentColor(palette)
    val progressFrac = if (metrics.isCalibrated) {
        ((metrics.score0To100 ?: 0) / 100f).coerceIn(0f, 1f)
    } else {
        (metrics.calibrationProgress / 5f).coerceIn(0f, 1f)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = domainIcon(metrics.category),
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                text = metrics.category.displayName,
                style = TextStyle(
                    fontFamily = MindyBodyFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    color = palette.textPrimary,
                ),
                maxLines = 1,
            )
            Text(
                text = if (metrics.isCalibrated) {
                    "${DifficultyCurves.formatTierLong(metrics.currentTier)} · Calibrated"
                } else {
                    "Calibrating ${metrics.calibrationProgress}/5"
                },
                style = TextStyle(
                    fontFamily = MindyMonoFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    fontFeatureSettings = "tnum",
                    color = palette.textMuted,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                horizontalAlignment = Alignment.End,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = metrics.score0To100?.toString() ?: "—",
                    style = TextStyle(
                        fontFamily = MindyMonoFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 18.sp,
                        lineHeight = 20.sp,
                        fontFeatureSettings = "tnum",
                        color = if (metrics.isCalibrated) accent else palette.textPrimary,
                    ),
                )
                if (metrics.isCalibrated) {
                    Box(
                        modifier = Modifier
                            .width(52.dp)
                            .height(6.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(palette.surfaceElevated),
                        ) {
                            if (progressFrac > 0f) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(progressFrac)
                                        .fillMaxHeight()
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(accent),
                                )
                            }
                        }
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Box(modifier = Modifier.weight(0.8f))
                            Box(
                                modifier = Modifier
                                    .width(1.dp)
                                    .height(6.dp)
                                    .background(palette.hairlineStrong),
                            )
                            Box(modifier = Modifier.weight(0.2f))
                        }
                    }
                } else {
                    // Subitizable 5-pip calibration meter
                    Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        repeat(5) { pipIdx ->
                            Box(
                                modifier = Modifier
                                    .size(width = 8.dp, height = 4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(
                                        if (pipIdx < metrics.calibrationProgress) accent else palette.surfaceElevated,
                                    ),
                            )
                        }
                    }
                }
            }
            Icon(
                imageVector = Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun QuickProtocolCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = LocalMindyPalette.current
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = palette.surfaceCard,
        border = BorderStroke(1.dp, palette.hairline),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(accent.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(16.dp),
                )
            }
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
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
                Text(
                    text = subtitle,
                    style = TextStyle(
                        fontFamily = MindyBodyFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = palette.textSecondary,
                    ),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

internal fun domainIcon(category: CognitiveCategory): ImageVector = when (category) {
    CognitiveCategory.SPEED -> Icons.Rounded.Bolt
    CognitiveCategory.FOCUS -> Icons.Rounded.CenterFocusStrong
    CognitiveCategory.MEMORY -> Icons.Rounded.Psychology
    CognitiveCategory.LOGIC -> Icons.Rounded.Extension
    CognitiveCategory.FLEXIBILITY -> Icons.Rounded.SwapHoriz
}
