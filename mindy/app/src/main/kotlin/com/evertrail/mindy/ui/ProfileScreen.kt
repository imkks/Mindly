package com.evertrail.mindy.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.PanTool
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.mindy.core.designsystem.LocalMindyPalette
import com.evertrail.mindy.core.designsystem.MindyBodyFont
import com.evertrail.mindy.core.designsystem.MindyDisplayFont
import com.evertrail.mindy.core.designsystem.accentColor
import com.evertrail.mindy.core.neuro.AchievementSpec
import com.evertrail.mindy.core.neuro.CognitiveCategory
import com.evertrail.mindy.core.neuro.CognitiveProfileSummary
import com.evertrail.mindy.core.neuro.GameCatalog
import com.evertrail.mindy.core.neuro.GameId

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(
    displayName: String,
    profile: CognitiveProfileSummary,
    achievements: List<AchievementSpec>,
    onRename: (String) -> Unit,
    onLaunchGame: (GameId) -> Unit,
) {
    val palette = LocalMindyPalette.current
    var showRenameDialog by remember { mutableStateOf(false) }
    var showAllAchievements by remember { mutableStateOf(false) }

    val initials = remember(displayName) {
        displayName.trim()
            .split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercaseChar().toString() }
            .ifBlank { "M" }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.canvas),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // 1. Centered Minimal Identity Block
        item {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .clickable { showRenameDialog = true },
                ) {
                    Surface(
                        modifier = Modifier.size(76.dp),
                        shape = CircleShape,
                        color = palette.surfaceCard,
                        border = BorderStroke(1.dp, palette.hairlineStrong),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text = initials,
                                fontFamily = MindyDisplayFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 26.sp,
                                color = palette.textPrimary,
                            )
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .size(26.dp)
                            .align(Alignment.BottomEnd),
                        shape = CircleShape,
                        color = palette.surfaceElevated,
                        border = BorderStroke(1.dp, palette.hairlineStrong),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "Edit name",
                                tint = palette.textPrimary,
                                modifier = Modifier.size(13.dp),
                            )
                        }
                    }
                }
                Text(
                    text = displayName,
                    fontFamily = MindyDisplayFont,
                    fontWeight = FontWeight.Bold,
                    fontSize = 24.sp,
                    color = palette.textPrimary,
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = palette.surfaceCard,
                    border = BorderStroke(1.dp, palette.hairline),
                ) {
                    Text(
                        text = profile.snapshot.rankTitle,
                        fontFamily = MindyBodyFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 12.sp,
                        color = palette.textSecondary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
                    )
                }
            }
        }

        // 2. 3-Card Metric Strip
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SummaryStatCard("${profile.totalSessions}", "Sessions", Modifier.weight(1f))
                SummaryStatCard("${profile.currentStreakDays}d", "Streak", Modifier.weight(1f))
                SummaryStatCard("${profile.exploredGamesCount}/51", "Explored", Modifier.weight(1f))
            }
        }

        // 3. Your Training Snapshot Card
        item {
            val nextSpec = GameCatalog.get(profile.snapshot.recommendedNextGameId)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = palette.surfaceCard,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Text(
                        text = "Your Training Snapshot",
                        fontFamily = MindyDisplayFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = palette.textPrimary,
                    )
                    SnapshotRow(Icons.Rounded.Bolt, palette.speedCyan, "Strongest Domain", profile.snapshot.strongestSummary)
                    SnapshotRow(Icons.AutoMirrored.Rounded.TrendingUp, palette.ritualVioletSoft, "Recent Trend", profile.snapshot.recentTrendText)
                    SnapshotRow(Icons.Rounded.Schedule, palette.activityOrange, "Needs Baseline", profile.snapshot.needsBaselineText)

                    HorizontalDivider(color = palette.hairline, thickness = 1.dp)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onLaunchGame(nextSpec.id) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Recommended Next · ${nextSpec.title}",
                            fontFamily = MindyDisplayFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = palette.textPrimary,
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = null,
                            tint = palette.textPrimary,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }

        // 4. Your Records Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = palette.surfaceCard,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Text(
                        text = "Your Records",
                        fontFamily = MindyDisplayFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        color = palette.textPrimary,
                        modifier = Modifier.padding(bottom = 12.dp),
                    )
                    RecordRow(
                        label = "Fastest Calibrated Reaction",
                        value = profile.records.fastestCalibratedRtMs?.let { "$it ms" } ?: "—",
                        valueColor = palette.speedCyan,
                    )
                    HorizontalDivider(color = palette.hairline, thickness = 1.dp, modifier = Modifier.padding(vertical = 10.dp))
                    RecordRow(
                        label = "Best Session Accuracy",
                        value = profile.records.bestAccuracyPercent?.let { "$it%" } ?: "—",
                        valueColor = palette.textPrimary,
                    )
                    HorizontalDivider(color = palette.hairline, thickness = 1.dp, modifier = Modifier.padding(vertical = 10.dp))
                    RecordRow(
                        label = "Peak Adaptive Tier",
                        value = "Tier ${profile.records.peakAdaptiveTier}",
                        valueColor = palette.textPrimary,
                    )
                    HorizontalDivider(color = palette.hairline, thickness = 1.dp, modifier = Modifier.padding(vertical = 10.dp))
                    RecordRow(
                        label = "Longest Ritual Streak",
                        value = "${profile.records.longestStreakDays} days",
                        valueColor = palette.textPrimary,
                    )
                }
            }
        }

        // 5. Domain Performance Deep-Dive Cards
        item {
            Text(
                text = "Domain Performance",
                fontFamily = MindyDisplayFont,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp,
                color = palette.textPrimary,
            )
        }

        items(
            items = listOf(
                CognitiveCategory.MEMORY,
                CognitiveCategory.SPEED,
                CognitiveCategory.FOCUS,
                CognitiveCategory.FLEXIBILITY,
                CognitiveCategory.LOGIC,
            ),
            key = { it.name },
        ) { cat ->
            val m = profile.domainFor(cat)
            val accent = cat.accentColor(palette)
            val recSpec = GameCatalog.get(m.recommendedGameId)

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = palette.surfaceCard,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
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
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(accent),
                            )
                            Text(
                                text = cat.displayName,
                                fontFamily = MindyDisplayFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = palette.textPrimary,
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = palette.surfaceElevated,
                            border = BorderStroke(1.dp, palette.hairline),
                        ) {
                            Text(
                                text = if (m.isCalibrated) "Tier ${m.currentTier} · Calibrated" else "Tier ${m.currentTier} · Calibrating ${m.calibrationProgress}/5",
                                fontFamily = MindyBodyFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 10.sp,
                                color = palette.textSecondary,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                            )
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        StatMiniPill("${m.sessionsCount} sessions")
                        StatMiniPill(m.avgAccuracyPercent?.let { "$it% avg acc" } ?: "Acc: —")
                        StatMiniPill(m.avgRtMs?.let { "$it ms avg RT" } ?: "RT: —")
                    }

                    Text(
                        text = m.realWorldBenefit,
                        fontFamily = MindyBodyFont,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = palette.textSecondary,
                    )

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onLaunchGame(recSpec.id) }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = "Train ${recSpec.title}",
                            fontFamily = MindyDisplayFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = accent,
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }

        // 6. Achievements Horizontal Strip
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Achievements",
                        fontFamily = MindyDisplayFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = palette.textPrimary,
                    )
                    Text(
                        text = "View all",
                        fontFamily = MindyBodyFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 13.sp,
                        color = palette.textSecondary,
                        modifier = Modifier.clickable { showAllAchievements = true },
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    achievements.take(5).forEach { badge ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.width(68.dp),
                        ) {
                            val badgeColor = achievementColor(badge.id, palette)
                            Surface(
                                modifier = Modifier.size(56.dp),
                                shape = CircleShape,
                                color = if (badge.unlocked) badgeColor.copy(alpha = 0.14f) else palette.surfaceCard,
                                border = BorderStroke(
                                    1.dp,
                                    if (badge.unlocked) badgeColor.copy(alpha = 0.5f) else palette.hairline,
                                ),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = achievementIcon(badge.id),
                                        contentDescription = badge.title,
                                        tint = if (badge.unlocked) badgeColor else palette.textMuted,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }
                            Text(
                                text = badge.title,
                                fontFamily = MindyBodyFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 10.sp,
                                color = if (badge.unlocked) palette.textPrimary else palette.textMuted,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showRenameDialog) {
        RenameProfileDialog(
            currentName = displayName,
            onDismiss = { showRenameDialog = false },
            onSave = {
                onRename(it)
                showRenameDialog = false
            },
        )
    }

    if (showAllAchievements) {
        AlertDialog(
            onDismissRequest = { showAllAchievements = false },
            containerColor = palette.surfaceCard,
            title = {
                Text(
                    "Achievements (${achievements.count { it.unlocked }}/${achievements.size})",
                    fontFamily = MindyDisplayFont,
                    fontWeight = FontWeight.Bold,
                    color = palette.textPrimary,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    achievements.forEach { badge ->
                        val color = achievementColor(badge.id, palette)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Icon(
                                imageVector = if (badge.unlocked) Icons.Rounded.CheckCircle else achievementIcon(badge.id),
                                contentDescription = null,
                                tint = if (badge.unlocked) color else palette.textMuted,
                                modifier = Modifier.size(20.dp),
                            )
                            Column {
                                Text(
                                    text = badge.title,
                                    fontFamily = MindyDisplayFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 13.sp,
                                    color = if (badge.unlocked) palette.textPrimary else palette.textSecondary,
                                )
                                Text(
                                    text = badge.description,
                                    fontFamily = MindyBodyFont,
                                    fontSize = 11.sp,
                                    color = palette.textMuted,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAllAchievements = false }) {
                    Text("Close", color = palette.ritualVioletSoft)
                }
            },
        )
    }
}

@Composable
private fun SummaryStatCard(value: String, label: String, modifier: Modifier = Modifier) {
    val palette = LocalMindyPalette.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = palette.surfaceCard,
        border = BorderStroke(1.dp, palette.hairline),
    ) {
        Column(
            modifier = Modifier.padding(vertical = 14.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = value,
                fontFamily = MindyDisplayFont,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = palette.textPrimary,
            )
            Text(
                text = label,
                fontFamily = MindyBodyFont,
                fontSize = 11.sp,
                color = palette.textMuted,
            )
        }
    }
}

@Composable
private fun SnapshotRow(icon: ImageVector, tint: Color, label: String, value: String) {
    val palette = LocalMindyPalette.current
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .padding(top = 2.dp)
                .size(16.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = label,
                fontFamily = MindyBodyFont,
                fontSize = 11.sp,
                color = palette.textMuted,
            )
            Text(
                text = value,
                fontFamily = MindyBodyFont,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                color = palette.textPrimary,
            )
        }
    }
}

@Composable
private fun RecordRow(label: String, value: String, valueColor: Color) {
    val palette = LocalMindyPalette.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            fontFamily = MindyBodyFont,
            fontSize = 13.sp,
            color = palette.textSecondary,
        )
        Text(
            text = value,
            fontFamily = MindyDisplayFont,
            fontWeight = FontWeight.Bold,
            fontSize = 14.sp,
            color = valueColor,
        )
    }
}

@Composable
private fun StatMiniPill(text: String) {
    val palette = LocalMindyPalette.current
    Surface(
        shape = RoundedCornerShape(999.dp),
        color = palette.surfaceElevated,
        border = BorderStroke(1.dp, palette.hairline),
    ) {
        Text(
            text = text,
            fontFamily = MindyBodyFont,
            fontWeight = FontWeight.Medium,
            fontSize = 11.sp,
            color = palette.textPrimary,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

@Composable
internal fun RenameProfileDialog(
    currentName: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    val palette = LocalMindyPalette.current
    var draft by remember(currentName) { mutableStateOf(currentName) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceCard,
        title = {
            Text(
                text = "Edit Profile Name",
                fontFamily = MindyDisplayFont,
                fontWeight = FontWeight.Bold,
                color = palette.textPrimary,
            )
        },
        text = {
            OutlinedTextField(
                value = draft,
                onValueChange = { if (it.length <= 24) draft = it },
                singleLine = true,
                label = { Text("Display Name") },
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = palette.textSecondary)
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(draft) }) {
                Text("Save", color = palette.ritualVioletSoft, fontWeight = FontWeight.SemiBold)
            }
        },
    )
}

private fun achievementIcon(id: String): ImageVector = when (id) {
    "seven_day_ritual" -> Icons.Rounded.LocalFireDepartment
    "baseline_set" -> Icons.Rounded.Verified
    "impulse_brake" -> Icons.Rounded.PanTool
    "switch_agile" -> Icons.Rounded.SwapHoriz
    "memory_thread_keeper" -> Icons.Rounded.Psychology
    else -> Icons.Rounded.CheckCircle
}

private fun achievementColor(id: String, palette: com.evertrail.mindy.core.designsystem.MindyPalette): Color = when (id) {
    "seven_day_ritual" -> palette.activityOrange
    "baseline_set" -> palette.speedCyan
    "impulse_brake" -> palette.signalCoral
    "switch_agile" -> palette.flexEmerald
    "memory_thread_keeper" -> palette.memoryViolet
    else -> palette.ritualVioletSoft
}
