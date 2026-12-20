package com.evertrail.mindy.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SwapHoriz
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.mindy.core.data.MemoryThreadEntity
import com.evertrail.mindy.core.designsystem.CircularGlassIconButton
import com.evertrail.mindy.core.designsystem.HabitCalendarStrip
import com.evertrail.mindy.core.designsystem.HabitDayUi
import com.evertrail.mindy.core.designsystem.LocalMindyPalette
import com.evertrail.mindy.core.designsystem.MindyBodyFont
import com.evertrail.mindy.core.designsystem.MindyDisplayFont
import com.evertrail.mindy.core.designsystem.WeeklyBarUi
import com.evertrail.mindy.core.designsystem.WeeklyProgressBarChart
import com.evertrail.mindy.core.designsystem.accentColor
import com.evertrail.mindy.core.neuro.CognitiveCategory
import com.evertrail.mindy.core.neuro.CognitiveProfileSummary
import com.evertrail.mindy.core.neuro.DailyRitualEngine
import com.evertrail.mindy.core.neuro.DomainMetrics
import com.evertrail.mindy.core.neuro.GameCatalog
import com.evertrail.mindy.core.neuro.GameId
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardScreen(
    displayName: String,
    profile: CognitiveProfileSummary,
    ritualGameIds: List<GameId>,
    ritualCompletedIds: Set<GameId>,
    activeMemoryThread: MemoryThreadEntity?,
    isAudioMuted: Boolean,
    onToggleAudio: () -> Unit,
    onLaunchGame: (GameId) -> Unit,
    onStartProtocol: (List<GameId>, String) -> Unit,
    onOpenTrainCategory: (CognitiveCategory) -> Unit,
    onOpenProgress: () -> Unit,
    onCompleteMemoryThread: (MemoryThreadEntity, List<String>) -> Float,
) {
    val palette = LocalMindyPalette.current
    var showRecallSheet by remember { mutableStateOf(false) }

    val greeting = remember {
        when (LocalTime.now().hour) {
            in 4..11 -> "Good morning"
            in 12..16 -> "Good afternoon"
            else -> "Good evening"
        }
    }
    val todayLabel = remember {
        LocalDate.now().format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.ENGLISH))
    }
    val initials = remember(displayName) {
        displayName.trim()
            .split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercaseChar().toString() }
            .ifBlank { "M" }
    }

    val doneCount = ritualGameIds.count { it in ritualCompletedIds }
    val nextRitualGame = ritualGameIds.firstOrNull { it !in ritualCompletedIds }
    val ritualFraction = if (ritualGameIds.isEmpty()) 0f else doneCount.toFloat() / ritualGameIds.size

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.canvas),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // 1. Minimal Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Surface(
                        modifier = Modifier.size(42.dp),
                        shape = CircleShape,
                        color = palette.activityOrange.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, palette.activityOrange.copy(alpha = 0.28f)),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = initials,
                                fontFamily = MindyDisplayFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp,
                                color = palette.activityOrange,
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "$greeting, $displayName",
                            fontFamily = MindyDisplayFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 19.sp,
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = todayLabel,
                            fontFamily = MindyBodyFont,
                            fontSize = 12.sp,
                            color = palette.textSecondary,
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = palette.surfaceCard,
                        border = BorderStroke(1.dp, palette.hairline),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LocalFireDepartment,
                                contentDescription = null,
                                tint = palette.activityOrange,
                                modifier = Modifier.size(15.dp),
                            )
                            Text(
                                text = "${profile.currentStreakDays}d",
                                fontFamily = MindyDisplayFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = palette.textPrimary,
                            )
                        }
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
                            modifier = Modifier.size(17.dp),
                        )
                    }
                }
            }
        }

        // 2. Hero Card — Today's Cognitive Ritual
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = palette.surfaceHero,
                border = BorderStroke(1.dp, palette.ritualViolet.copy(alpha = 0.32f)),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(999.dp),
                        color = palette.ritualViolet.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, palette.ritualViolet.copy(alpha = 0.30f)),
                    ) {
                        Text(
                            text = "DAILY CIRCUIT · ${ritualGameIds.size} EXERCISES",
                            fontFamily = MindyBodyFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 10.sp,
                            letterSpacing = 0.8.sp,
                            color = palette.ritualVioletSoft,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }

                    Text(
                        text = "Today's Cognitive Ritual",
                        fontFamily = MindyDisplayFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 22.sp,
                        color = palette.textPrimary,
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ritualGameIds.forEach { gid ->
                            val spec = GameCatalog.get(gid)
                            val done = gid in ritualCompletedIds
                            val isNext = gid == nextRitualGame
                            Surface(
                                shape = RoundedCornerShape(999.dp),
                                color = when {
                                    done -> palette.flexEmerald.copy(alpha = 0.12f)
                                    isNext -> palette.ritualViolet.copy(alpha = 0.18f)
                                    else -> palette.surfaceCard
                                },
                                border = BorderStroke(
                                    1.dp,
                                    when {
                                        done -> palette.flexEmerald.copy(alpha = 0.45f)
                                        isNext -> palette.ritualViolet.copy(alpha = 0.55f)
                                        else -> palette.hairline
                                    },
                                ),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(999.dp))
                                    .clickable { onLaunchGame(gid) },
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    if (done) {
                                        Icon(
                                            imageVector = Icons.Rounded.Check,
                                            contentDescription = null,
                                            tint = palette.flexEmerald,
                                            modifier = Modifier.size(13.dp),
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(6.dp)
                                                .clip(CircleShape)
                                                .background(if (isNext) palette.ritualVioletSoft else palette.textMuted),
                                        )
                                    }
                                    Text(
                                        text = spec.title,
                                        fontFamily = MindyBodyFont,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 12.sp,
                                        color = if (done) palette.flexEmerald else palette.textPrimary,
                                    )
                                }
                            }
                        }
                    }

                    // Smooth thin progress bar
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(palette.surfaceElevated),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(ritualFraction)
                                .height(5.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(if (doneCount == ritualGameIds.size && ritualGameIds.isNotEmpty()) palette.flexEmerald else palette.ritualViolet),
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "$doneCount of ${ritualGameIds.size} completed",
                            fontFamily = MindyBodyFont,
                            fontSize = 12.sp,
                            color = palette.textSecondary,
                        )
                        val ctaText = when {
                            nextRitualGame == null -> "Replay Ritual"
                            doneCount == 0 -> "Start Ritual"
                            else -> "Continue Ritual"
                        }
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(999.dp))
                                .clickable {
                                    val queue = if (nextRitualGame != null) {
                                        ritualGameIds.filter { it !in ritualCompletedIds }
                                    } else {
                                        ritualGameIds
                                    }
                                    onStartProtocol(queue, "Daily Ritual")
                                },
                            shape = RoundedCornerShape(999.dp),
                            color = palette.ritualViolet,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Text(
                                    text = ctaText,
                                    fontFamily = MindyDisplayFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    color = Color.White,
                                )
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(14.dp),
                                )
                            }
                        }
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
                        .clip(RoundedCornerShape(16.dp))
                        .clickable { showRecallSheet = true },
                    shape = RoundedCornerShape(16.dp),
                    color = palette.surfaceCard,
                    border = BorderStroke(1.dp, palette.activityOrange.copy(alpha = 0.35f)),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Schedule,
                            contentDescription = null,
                            tint = palette.activityOrange,
                            modifier = Modifier.size(18.dp),
                        )
                        Text(
                            text = "${activeMemoryThread.label} · Ready (${minsAgo}m)",
                            fontFamily = MindyBodyFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.sp,
                            color = palette.textPrimary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = palette.activityOrange.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, palette.activityOrange.copy(alpha = 0.42f)),
                        ) {
                            Text(
                                text = "Recall",
                                fontFamily = MindyDisplayFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 12.sp,
                                color = palette.activityOrange,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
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

        // 5. Your Plan — 5 Cognitive Domains (2x2 + full-width Flexibility)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Your Plan",
                        fontFamily = MindyDisplayFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = palette.textPrimary,
                    )
                    Text(
                        text = "5 cognitive domains",
                        fontFamily = MindyBodyFont,
                        fontSize = 12.sp,
                        color = palette.textMuted,
                    )
                }

                val focus = profile.domainFor(CognitiveCategory.FOCUS)
                val memory = profile.domainFor(CognitiveCategory.MEMORY)
                val speed = profile.domainFor(CognitiveCategory.SPEED)
                val logic = profile.domainFor(CognitiveCategory.LOGIC)
                val flex = profile.domainFor(CognitiveCategory.FLEXIBILITY)

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DomainBentoCard(focus, Modifier.weight(1f)) { onOpenTrainCategory(CognitiveCategory.FOCUS) }
                    DomainBentoCard(memory, Modifier.weight(1f)) { onOpenTrainCategory(CognitiveCategory.MEMORY) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    DomainBentoCard(speed, Modifier.weight(1f)) { onOpenTrainCategory(CognitiveCategory.SPEED) }
                    DomainBentoCard(logic, Modifier.weight(1f)) { onOpenTrainCategory(CognitiveCategory.LOGIC) }
                }
                DomainHorizontalCard(flex) { onOpenTrainCategory(CognitiveCategory.FLEXIBILITY) }
            }
        }

        // 6. Quick Protocols Row
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(androidx.compose.foundation.layout.IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                QuickProtocolCard(
                    title = DailyRitualEngine.quickWakeup.title,
                    subtitle = DailyRitualEngine.quickWakeup.subtitle,
                    accent = palette.speedCyan,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    onClick = { onStartProtocol(DailyRitualEngine.quickWakeup.gameIds, "Quick Wakeup") },
                )
                QuickProtocolCard(
                    title = DailyRitualEngine.deepFocus.title,
                    subtitle = DailyRitualEngine.deepFocus.subtitle,
                    accent = palette.focusSky,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    onClick = { onStartProtocol(DailyRitualEngine.deepFocus.gameIds, "Deep Focus") },
                )
            }
        }

        // 7. Weekly Progress Bar Chart
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = palette.surfaceCard,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Weekly Progress",
                            fontFamily = MindyDisplayFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            color = palette.textPrimary,
                        )
                        Text(
                            text = "Last 7 Days",
                            fontFamily = MindyBodyFont,
                            fontSize = 12.sp,
                            color = palette.textMuted,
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
                    .clip(RoundedCornerShape(20.dp))
                    .clickable(onClick = onOpenProgress),
                shape = RoundedCornerShape(20.dp),
                color = palette.surfaceCard,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = profile.snapshot.performanceInterpretationText,
                        fontFamily = MindyBodyFont,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = palette.textSecondary,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = "Open Cognitive Profile",
                            fontFamily = MindyDisplayFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = palette.ritualVioletSoft,
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = null,
                            tint = palette.ritualVioletSoft,
                            modifier = Modifier.size(14.dp),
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
private fun DomainBentoCard(
    metrics: DomainMetrics,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = LocalMindyPalette.current
    val accent = metrics.category.accentColor(palette)
    val icon = domainIcon(metrics.category)

    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = palette.surfaceCard,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.24f)),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(15.dp),
                )
                Text(
                    text = metrics.category.displayName,
                    fontFamily = MindyBodyFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = accent,
                    maxLines = 1,
                )
            }
            Text(
                text = metrics.score0To100?.toString() ?: "—",
                fontFamily = MindyDisplayFont,
                fontWeight = FontWeight.Bold,
                fontSize = 26.sp,
                color = palette.textPrimary,
            )
            Text(
                text = if (metrics.isCalibrated) {
                    "Tier ${metrics.currentTier} · Active"
                } else {
                    "Calibrating ${metrics.calibrationProgress}/5"
                },
                fontFamily = MindyBodyFont,
                fontSize = 11.sp,
                color = palette.textSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    text = "Train",
                    fontFamily = MindyBodyFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = accent,
                )
                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@Composable
private fun DomainHorizontalCard(
    metrics: DomainMetrics,
    onClick: () -> Unit,
) {
    val palette = LocalMindyPalette.current
    val accent = metrics.category.accentColor(palette)
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = palette.surfaceCard,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.24f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = domainIcon(metrics.category),
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(15.dp),
                    )
                    Text(
                        text = metrics.category.displayName,
                        fontFamily = MindyBodyFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = accent,
                    )
                }
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = metrics.score0To100?.toString() ?: "—",
                        fontFamily = MindyDisplayFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 24.sp,
                        color = palette.textPrimary,
                    )
                    Text(
                        text = if (metrics.isCalibrated) {
                            "Tier ${metrics.currentTier} · Active"
                        } else {
                            "Calibrating ${metrics.calibrationProgress}/5"
                        },
                        fontFamily = MindyBodyFont,
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                        modifier = Modifier.padding(bottom = 3.dp),
                    )
                }
            }
            Surface(
                shape = RoundedCornerShape(999.dp),
                color = accent.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Train",
                        fontFamily = MindyBodyFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = accent,
                    )
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickProtocolCard(
    title: String,
    subtitle: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val palette = LocalMindyPalette.current
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = palette.surfaceCard,
        border = BorderStroke(1.dp, palette.hairline),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(14.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = title,
                    fontFamily = MindyDisplayFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 14.sp,
                    color = palette.textPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    fontFamily = MindyBodyFont,
                    fontSize = 12.sp,
                    color = palette.textSecondary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .width(24.dp)
                    .height(2.5.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(accent.copy(alpha = 0.78f)),
            )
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
