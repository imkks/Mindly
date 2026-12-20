package com.evertrail.mindy.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CheckCircle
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.evertrail.mindy.core.designsystem.LocalMindyPalette
import com.evertrail.mindy.core.designsystem.MindyBodyFont
import com.evertrail.mindy.core.designsystem.MindyDisplayFont
import com.evertrail.mindy.core.designsystem.MindyMonoFont
import com.evertrail.mindy.core.designsystem.accentColor
import com.evertrail.mindy.core.neuro.AchievementSpec
import com.evertrail.mindy.core.neuro.CognitiveCategory
import com.evertrail.mindy.core.neuro.CognitiveProfileSummary
import com.evertrail.mindy.core.neuro.DifficultyCurves
import com.evertrail.mindy.core.neuro.GameCatalog
import com.evertrail.mindy.core.neuro.GameId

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
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // 1. Identity Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Surface(
                    modifier = Modifier.size(64.dp),
                    shape = CircleShape,
                    color = palette.accent.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, palette.hairline),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = initials,
                            style = TextStyle(
                                fontFamily = MindyDisplayFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 20.sp,
                                lineHeight = 24.sp,
                                color = palette.accent,
                            ),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = displayName,
                        style = TextStyle(
                            fontFamily = MindyDisplayFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 22.sp,
                            lineHeight = 26.sp,
                            color = palette.textPrimary,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = profile.snapshot.rankTitle,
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
                Surface(
                    modifier = Modifier
                        .height(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { showRenameDialog = true },
                    shape = RoundedCornerShape(8.dp),
                    color = palette.surfaceElevated,
                    border = BorderStroke(1.dp, palette.hairline),
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Edit",
                            style = TextStyle(
                                fontFamily = MindyBodyFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.sp,
                                lineHeight = 16.sp,
                                color = palette.textPrimary,
                            ),
                        )
                    }
                }
            }
        }

        // 2. 3-Stat Strip
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SummaryStatCard("${profile.totalSessions}", "Sessions", Modifier.weight(1f))
                SummaryStatCard("${profile.currentStreakDays}d", "Streak", Modifier.weight(1f), valueColor = palette.accent)
                SummaryStatCard("${profile.exploredGamesCount}/51", "Explored", Modifier.weight(1f))
            }
        }

        // 3. Training Snapshot Card
        item {
            val nextSpec = GameCatalog.get(profile.snapshot.recommendedNextGameId)
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = palette.surfaceCard,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(
                        text = "Training snapshot",
                        style = TextStyle(
                            fontFamily = MindyDisplayFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 16.sp,
                            lineHeight = 22.sp,
                            color = palette.textPrimary,
                        ),
                    )
                    SnapshotRow(Icons.Rounded.Bolt, "Strongest domain", profile.snapshot.strongestSummary)
                    SnapshotRow(Icons.AutoMirrored.Rounded.TrendingUp, "Recent trend", profile.snapshot.recentTrendText)
                    SnapshotRow(Icons.Rounded.Schedule, "Needs baseline", profile.snapshot.needsBaselineText)

                    HorizontalDivider(color = palette.hairline, thickness = 1.dp)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onLaunchGame(nextSpec.id) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Recommended next · ${nextSpec.title}",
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
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = null,
                            tint = palette.textSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }

        // 4. Records Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = palette.surfaceCard,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(
                        text = "Records",
                        style = TextStyle(
                            fontFamily = MindyDisplayFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 16.sp,
                            lineHeight = 22.sp,
                            color = palette.textPrimary,
                        ),
                        modifier = Modifier.padding(bottom = 8.dp),
                    )
                    RecordRow(
                        label = "Fastest calibrated reaction",
                        value = profile.records.fastestCalibratedRtMs?.let { "$it ms" } ?: "—",
                        valueColor = palette.accent,
                    )
                    HorizontalDivider(color = palette.hairline, thickness = 1.dp)
                    RecordRow(
                        label = "Best session accuracy",
                        value = profile.records.bestAccuracyPercent?.let { "$it%" } ?: "—",
                        valueColor = palette.textPrimary,
                    )
                    HorizontalDivider(color = palette.hairline, thickness = 1.dp)
                    RecordRow(
                        label = "Peak adaptive tier",
                        value = DifficultyCurves.formatTierBadge(profile.records.peakAdaptiveTier),
                        valueColor = palette.textPrimary,
                    )
                    HorizontalDivider(color = palette.hairline, thickness = 1.dp)
                    RecordRow(
                        label = "Longest ritual streak",
                        value = "${profile.records.longestStreakDays}d",
                        valueColor = palette.textPrimary,
                    )
                }
            }
        }

        // 5. Domain Performance
        item {
            Text(
                text = "Domain performance",
                style = TextStyle(
                    fontFamily = MindyDisplayFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 16.sp,
                    lineHeight = 22.sp,
                    color = palette.textPrimary,
                ),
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
                shape = RoundedCornerShape(12.dp),
                color = palette.surfaceCard,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(28.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(accent.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = domainIcon(cat),
                                    contentDescription = null,
                                    tint = accent,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                            Text(
                                text = cat.displayName,
                                style = TextStyle(
                                    fontFamily = MindyBodyFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 15.sp,
                                    lineHeight = 20.sp,
                                    color = palette.textPrimary,
                                ),
                            )
                        }
                        Text(
                            text = if (m.isCalibrated) "${DifficultyCurves.formatTierBadge(m.currentTier)} · Calibrated" else "${DifficultyCurves.formatTierBadge(m.currentTier)} · ${m.calibrationProgress}/5",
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

                    val accText = m.avgAccuracyPercent?.let { "$it% acc" } ?: "— acc"
                    val rtText = m.avgRtMs?.let { "$it ms" } ?: "— ms"
                    Text(
                        text = "${m.sessionsCount} sessions · $accText · $rtText",
                        style = TextStyle(
                            fontFamily = MindyMonoFont,
                            fontWeight = FontWeight.Normal,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            fontFeatureSettings = "tnum",
                            color = palette.textSecondary,
                        ),
                    )

                    if (m.isCalibrated) {
                        val scoreFrac = ((m.score0To100 ?: 0) / 100f).coerceIn(0f, 1f)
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
                                if (scoreFrac > 0f) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth(scoreFrac)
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
                                        .height(8.dp)
                                        .background(palette.hairlineStrong),
                                )
                                Box(modifier = Modifier.weight(0.2f))
                            }
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            repeat(5) { pipIdx ->
                                Box(
                                    modifier = Modifier
                                        .size(width = 14.dp, height = 4.dp)
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(
                                            if (pipIdx < m.calibrationProgress) accent else palette.surfaceElevated,
                                        ),
                                )
                            }
                        }
                    }

                    Text(
                        text = m.realWorldBenefit,
                        style = TextStyle(
                            fontFamily = MindyBodyFont,
                            fontWeight = FontWeight.Normal,
                            fontSize = 13.sp,
                            lineHeight = 20.sp,
                            color = palette.textSecondary,
                        ),
                    )

                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { onLaunchGame(recSpec.id) }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = "Train ${recSpec.title}",
                            style = TextStyle(
                                fontFamily = MindyBodyFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 13.sp,
                                lineHeight = 18.sp,
                                color = accent,
                            ),
                        )
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(16.dp),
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
                        style = TextStyle(
                            fontFamily = MindyDisplayFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 16.sp,
                            lineHeight = 22.sp,
                            color = palette.textPrimary,
                        ),
                    )
                    Text(
                        text = "View all",
                        style = TextStyle(
                            fontFamily = MindyBodyFont,
                            fontWeight = FontWeight.Normal,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            color = palette.textSecondary,
                        ),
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
                        val badgeColor = achievementColor(badge.id, palette)
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.width(64.dp),
                        ) {
                            Surface(
                                modifier = Modifier.size(48.dp),
                                shape = CircleShape,
                                color = if (badge.unlocked) badgeColor.copy(alpha = 0.14f) else palette.surfaceCard,
                                border = BorderStroke(
                                    1.dp,
                                    if (badge.unlocked) badgeColor.copy(alpha = 0.45f) else palette.hairline,
                                ),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = achievementIcon(badge.id),
                                        contentDescription = badge.title,
                                        tint = if (badge.unlocked) badgeColor else palette.textMuted,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            Text(
                                text = badge.title,
                                style = TextStyle(
                                    fontFamily = MindyBodyFont,
                                    fontWeight = FontWeight.Normal,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    color = if (badge.unlocked) palette.textPrimary else palette.textMuted,
                                ),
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
                    style = TextStyle(
                        fontFamily = MindyDisplayFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 18.sp,
                        fontFeatureSettings = "tnum",
                        color = palette.textPrimary,
                    ),
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    achievements.forEach { badge ->
                        val badgeColor = achievementColor(badge.id, palette)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = if (badge.unlocked) Icons.Rounded.CheckCircle else achievementIcon(badge.id),
                                contentDescription = null,
                                tint = if (badge.unlocked) badgeColor else palette.textMuted,
                                modifier = Modifier.size(18.dp),
                            )
                            Column {
                                Text(
                                    text = badge.title,
                                    style = TextStyle(
                                        fontFamily = MindyBodyFont,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 14.sp,
                                        lineHeight = 18.sp,
                                        color = if (badge.unlocked) palette.textPrimary else palette.textSecondary,
                                    ),
                                )
                                Text(
                                    text = badge.description,
                                    style = TextStyle(
                                        fontFamily = MindyBodyFont,
                                        fontWeight = FontWeight.Normal,
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                        color = palette.textMuted,
                                    ),
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAllAchievements = false }) {
                    Text("Close", color = palette.accent, fontWeight = FontWeight.Medium)
                }
            },
        )
    }
}

@Composable
private fun SummaryStatCard(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    valueColor: Color = LocalMindyPalette.current.textPrimary,
) {
    val palette = LocalMindyPalette.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = palette.surfaceCard,
        border = BorderStroke(1.dp, palette.hairline),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.Start,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = value,
                style = TextStyle(
                    fontFamily = MindyMonoFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 24.sp,
                    lineHeight = 28.sp,
                    fontFeatureSettings = "tnum",
                    color = valueColor,
                ),
                maxLines = 1,
            )
            Text(
                text = label,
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
    }
}

@Composable
private fun SnapshotRow(icon: ImageVector, label: String, value: String) {
    val palette = LocalMindyPalette.current
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .width(24.dp)
                .padding(top = 2.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = label,
                style = TextStyle(
                    fontFamily = MindyBodyFont,
                    fontWeight = FontWeight.Normal,
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                    color = palette.textMuted,
                ),
            )
            Text(
                text = value,
                style = TextStyle(
                    fontFamily = MindyBodyFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontFeatureSettings = "tnum",
                    color = palette.textPrimary,
                ),
            )
        }
    }
}

@Composable
private fun RecordRow(label: String, value: String, valueColor: Color) {
    val palette = LocalMindyPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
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
        Text(
            text = value,
            style = TextStyle(
                fontFamily = MindyMonoFont,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontFeatureSettings = "tnum",
                color = valueColor,
            ),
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
                text = "Edit profile name",
                style = TextStyle(
                    fontFamily = MindyDisplayFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 18.sp,
                    color = palette.textPrimary,
                ),
            )
        },
        text = {
            OutlinedTextField(
                value = draft,
                onValueChange = { if (it.length <= 24) draft = it },
                singleLine = true,
                label = { Text("Display name") },
            )
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = palette.textSecondary)
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(draft) }) {
                Text("Save", color = palette.accent, fontWeight = FontWeight.Medium)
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
    "seven_day_ritual" -> palette.accent
    "baseline_set" -> palette.speedCyan
    "impulse_brake" -> palette.logicRose
    "switch_agile" -> palette.flexEmerald
    "memory_thread_keeper" -> palette.memoryViolet
    else -> palette.accent
}
