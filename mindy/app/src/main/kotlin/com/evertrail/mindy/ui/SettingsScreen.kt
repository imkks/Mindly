package com.evertrail.mindy.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.AutoMode
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.NotificationsNone
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.evertrail.mindy.core.designsystem.LocalMindyPalette
import com.evertrail.mindy.core.designsystem.MindyBodyFont
import com.evertrail.mindy.core.designsystem.MindyDisplayFont
import com.evertrail.mindy.core.designsystem.MindyMonoFont
import com.evertrail.mindy.core.designsystem.MindyThemeMode
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun SettingsScreen(
    displayName: String,
    themeMode: MindyThemeMode,
    isAudioMuted: Boolean,
    isHapticsEnabled: Boolean,
    baselineLatencyMs: Long,
    reminderEnabled: Boolean,
    reminderHour: Int,
    reminderMinute: Int,
    onRename: (String) -> Unit,
    onSelectTheme: (MindyThemeMode) -> Unit,
    onToggleAudio: () -> Unit,
    onToggleHaptics: () -> Unit,
    onOpenCalibration: () -> Unit,
    onSetReminder: (Boolean, Int, Int) -> Unit,
    onExportJson: suspend () -> String,
    onResetProgress: () -> Unit,
) {
    val palette = LocalMindyPalette.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var showRenameDialog by remember { mutableStateOf(false) }
    var showTimeDialog by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }
    var showScienceDialog by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }

    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) onSetReminder(true, reminderHour, reminderMinute)
    }

    val initials = remember(displayName) {
        displayName.trim()
            .split(" ")
            .filter { it.isNotBlank() }
            .take(2)
            .joinToString("") { it.first().uppercaseChar().toString() }
            .ifBlank { "M" }
    }

    val formattedTime = remember(reminderHour, reminderMinute) {
        val h12 = when {
            reminderHour == 0 -> 12
            reminderHour > 12 -> reminderHour - 12
            else -> reminderHour
        }
        val amPm = if (reminderHour < 12) "AM" else "PM"
        String.format(Locale.ENGLISH, "%d:%02d %s", h12, reminderMinute, amPm)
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
            Text(
                text = "Settings",
                style = TextStyle(
                    fontFamily = MindyDisplayFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 24.sp,
                    lineHeight = 28.sp,
                    color = palette.textPrimary,
                ),
            )
        }

        // Local Profile Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = palette.surfaceCard,
                border = BorderStroke(1.dp, palette.hairline),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Surface(
                            modifier = Modifier.size(44.dp),
                            shape = CircleShape,
                            color = palette.surfaceElevated,
                            border = BorderStroke(1.dp, palette.hairlineStrong),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = initials,
                                    style = TextStyle(
                                        fontFamily = MindyDisplayFont,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 15.sp,
                                        lineHeight = 18.sp,
                                        color = palette.textPrimary,
                                    ),
                                )
                            }
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = displayName,
                                style = TextStyle(
                                    fontFamily = MindyBodyFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 15.sp,
                                    lineHeight = 20.sp,
                                    color = palette.textPrimary,
                                ),
                            )
                            Text(
                                text = "Local on-device profile",
                                style = TextStyle(
                                    fontFamily = MindyBodyFont,
                                    fontWeight = FontWeight.Normal,
                                    fontSize = 12.sp,
                                    lineHeight = 16.sp,
                                    color = palette.textSecondary,
                                ),
                            )
                        }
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
        }

        // Appearance
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionEyebrow("Appearance")
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = palette.surfaceCard,
                    border = BorderStroke(1.dp, palette.hairline),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Theme",
                            style = TextStyle(
                                fontFamily = MindyBodyFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                color = palette.textPrimary,
                            ),
                        )
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = palette.surfaceElevated,
                            border = BorderStroke(1.dp, palette.hairline),
                        ) {
                            Row(
                                modifier = Modifier.padding(4.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                ThemeIconChip(Icons.Rounded.LightMode, "Light theme", themeMode == MindyThemeMode.LIGHT) {
                                    onSelectTheme(MindyThemeMode.LIGHT)
                                }
                                ThemeIconChip(Icons.Rounded.AutoMode, "System theme", themeMode == MindyThemeMode.SYSTEM) {
                                    onSelectTheme(MindyThemeMode.SYSTEM)
                                }
                                ThemeIconChip(Icons.Rounded.DarkMode, "Dark theme", themeMode == MindyThemeMode.DARK) {
                                    onSelectTheme(MindyThemeMode.DARK)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Sensory & calibration
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionEyebrow("Sensory & calibration")
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = palette.surfaceCard,
                    border = BorderStroke(1.dp, palette.hairline),
                ) {
                    Column {
                        ToggleSettingsRow(
                            icon = Icons.AutoMirrored.Rounded.VolumeUp,
                            title = "Audio feedback",
                            subtitle = "Low-latency pentatonic cues",
                            checked = !isAudioMuted,
                            onCheckedChange = { onToggleAudio() },
                        )
                        HorizontalDivider(color = palette.hairline, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                        ToggleSettingsRow(
                            icon = Icons.Rounded.Vibration,
                            title = "Haptic feedback",
                            subtitle = "Precision tactile ticks",
                            checked = isHapticsEnabled,
                            onCheckedChange = { onToggleHaptics() },
                        )
                        HorizontalDivider(color = palette.hairline, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenCalibration)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(modifier = Modifier.width(24.dp), contentAlignment = Alignment.CenterStart) {
                                Icon(
                                    imageVector = Icons.Rounded.TouchApp,
                                    contentDescription = null,
                                    tint = palette.textMuted,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Touch latency calibration",
                                    style = TextStyle(
                                        fontFamily = MindyBodyFont,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 14.sp,
                                        lineHeight = 20.sp,
                                        color = palette.textPrimary,
                                    ),
                                )
                                Text(
                                    text = if (baselineLatencyMs > 0L) {
                                        "Offset: $baselineLatencyMs ms subtracted"
                                    } else {
                                        "Not calibrated yet"
                                    },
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
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = "Recalibrate",
                                    style = TextStyle(
                                        fontFamily = MindyBodyFont,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 13.sp,
                                        lineHeight = 16.sp,
                                        color = palette.textPrimary,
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
        }

        // Daily reminder
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionEyebrow("Daily reminder")
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = palette.surfaceCard,
                    border = BorderStroke(1.dp, palette.hairline),
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Box(modifier = Modifier.width(24.dp), contentAlignment = Alignment.CenterStart) {
                                Icon(
                                    imageVector = Icons.Rounded.NotificationsNone,
                                    contentDescription = null,
                                    tint = palette.textMuted,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Text(
                                    text = "Daily reminder",
                                    style = TextStyle(
                                        fontFamily = MindyBodyFont,
                                        fontWeight = FontWeight.Medium,
                                        fontSize = 14.sp,
                                        lineHeight = 20.sp,
                                        color = palette.textPrimary,
                                    ),
                                )
                                Text(
                                    text = "Local notification for your circuit",
                                    style = TextStyle(
                                        fontFamily = MindyBodyFont,
                                        fontWeight = FontWeight.Normal,
                                        fontSize = 12.sp,
                                        lineHeight = 16.sp,
                                        color = palette.textSecondary,
                                    ),
                                )
                            }
                            Switch(
                                checked = reminderEnabled,
                                onCheckedChange = { enable ->
                                    if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                    ) {
                                        notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        onSetReminder(enable, reminderHour, reminderMinute)
                                    }
                                },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = palette.accentOnFill,
                                    checkedTrackColor = palette.accent,
                                    uncheckedBorderColor = palette.hairlineStrong,
                                ),
                            )
                        }
                        HorizontalDivider(color = palette.hairline, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showTimeDialog = true }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = "Reminder time",
                                style = TextStyle(
                                    fontFamily = MindyBodyFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    color = palette.textPrimary,
                                ),
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                Text(
                                    text = formattedTime,
                                    style = TextStyle(
                                        fontFamily = MindyMonoFont,
                                        fontWeight = FontWeight.Normal,
                                        fontSize = 13.sp,
                                        lineHeight = 16.sp,
                                        fontFeatureSettings = "tnum",
                                        color = if (reminderEnabled) palette.textPrimary else palette.textMuted,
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
        }

        // Data & privacy
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionEyebrow("Data & privacy")
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = palette.surfaceCard,
                    border = BorderStroke(1.dp, palette.hairline),
                ) {
                    Column {
                        ActionSettingsRow(
                            icon = Icons.Rounded.Download,
                            iconTint = palette.textMuted,
                            title = "Export my data",
                            subtitle = "Share structured JSON training archive",
                            onClick = {
                                scope.launch {
                                    val json = onExportJson()
                                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                        type = "application/json"
                                        putExtra(Intent.EXTRA_SUBJECT, "Mindy Training Export")
                                        putExtra(Intent.EXTRA_TEXT, json)
                                    }
                                    context.startActivity(Intent.createChooser(shareIntent, "Export Mindy Data"))
                                }
                            },
                        )
                        HorizontalDivider(color = palette.hairline, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                        ActionSettingsRow(
                            icon = Icons.Rounded.DeleteOutline,
                            iconTint = palette.negative,
                            title = "Reset local progress",
                            subtitle = "Clear sessions, tiers & baselines",
                            titleColor = palette.negative,
                            onClick = { showResetConfirm = true },
                        )
                    }
                }
            }
        }

        // About Mindy
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionEyebrow("About Mindy")
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    color = palette.surfaceCard,
                    border = BorderStroke(1.dp, palette.hairline),
                ) {
                    Column {
                        SimpleLinkRow("Scientific paradigms & credits", null) { showScienceDialog = true }
                        HorizontalDivider(color = palette.hairline, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                        SimpleLinkRow("On-device privacy", "Local storage only · Zero tracking") { showPrivacyDialog = true }
                        HorizontalDivider(color = palette.hairline, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Version",
                                style = TextStyle(
                                    fontFamily = MindyBodyFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 14.sp,
                                    lineHeight = 20.sp,
                                    color = palette.textPrimary,
                                ),
                            )
                            Text(
                                text = "2.0.0",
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

    if (showTimeDialog) {
        ReminderTimeDialog(
            initialHour = reminderHour,
            initialMinute = reminderMinute,
            onDismiss = { showTimeDialog = false },
            onConfirm = { h, m ->
                onSetReminder(reminderEnabled, h, m)
                showTimeDialog = false
            },
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            containerColor = palette.surfaceCard,
            title = {
                Text(
                    "Reset local progress?",
                    style = TextStyle(
                        fontFamily = MindyDisplayFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 18.sp,
                        color = palette.textPrimary,
                    ),
                )
            },
            text = {
                Text(
                    "All recorded sessions, adaptive tiers, clinical biomarkers, and circuits will be permanently deleted from this device.",
                    style = TextStyle(
                        fontFamily = MindyBodyFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = palette.textSecondary,
                    ),
                )
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) { Text("Cancel", color = palette.textSecondary) }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onResetProgress()
                        showResetConfirm = false
                    },
                ) {
                    Text("Reset", color = palette.negative, fontWeight = FontWeight.Medium)
                }
            },
        )
    }

    if (showScienceDialog) {
        AlertDialog(
            onDismissRequest = { showScienceDialog = false },
            containerColor = palette.surfaceCard,
            title = {
                Text(
                    "Scientific paradigms",
                    style = TextStyle(
                        fontFamily = MindyDisplayFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 18.sp,
                        color = palette.textPrimary,
                    ),
                )
            },
            text = {
                Text(
                    "Mindy pairs 51 cognitive exercises with adaptive 3-up/1-down staircases targeting 78–82% accuracy (Zone of Proximal Development).\n\nMeasured biomarkers include Intra-Individual Variability (IIV), cued Task-Switch Cost (ms), Stop-Signal Reaction Time (SSRT), Working Memory Span, and Metacognitive Bias Resistance.",
                    style = TextStyle(
                        fontFamily = MindyBodyFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = palette.textSecondary,
                    ),
                )
            },
            confirmButton = {
                TextButton(onClick = { showScienceDialog = false }) {
                    Text("Done", color = palette.accent, fontWeight = FontWeight.Medium)
                }
            },
        )
    }

    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            containerColor = palette.surfaceCard,
            title = {
                Text(
                    "On-device privacy",
                    style = TextStyle(
                        fontFamily = MindyDisplayFont,
                        fontWeight = FontWeight.Medium,
                        fontSize = 18.sp,
                        color = palette.textPrimary,
                    ),
                )
            },
            text = {
                Text(
                    "Every session, trial latency, calibration offset, and preference is stored strictly inside local Room & DataStore storage on your device. No accounts, no analytics SDKs, no cloud sync.",
                    style = TextStyle(
                        fontFamily = MindyBodyFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = palette.textSecondary,
                    ),
                )
            },
            confirmButton = {
                TextButton(onClick = { showPrivacyDialog = false }) {
                    Text("Done", color = palette.accent, fontWeight = FontWeight.Medium)
                }
            },
        )
    }
}

@Composable
private fun SectionEyebrow(text: String) {
    val palette = LocalMindyPalette.current
    Text(
        text = text,
        style = TextStyle(
            fontFamily = MindyBodyFont,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            letterSpacing = 0.sp,
            color = palette.textMuted,
        ),
        modifier = Modifier.padding(start = 4.dp),
    )
}

@Composable
private fun ThemeIconChip(
    icon: ImageVector,
    contentDescription: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalMindyPalette.current
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (selected) palette.surfaceCard else Color.Transparent,
        border = BorderStroke(1.dp, if (selected) palette.hairlineStrong else Color.Transparent),
        modifier = Modifier
            .size(32.dp)
            .clip(RoundedCornerShape(6.dp))
            .clickable(onClick = onClick),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (selected) palette.textPrimary else palette.textMuted,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun ToggleSettingsRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val palette = LocalMindyPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(modifier = Modifier.width(24.dp), contentAlignment = Alignment.CenterStart) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = palette.textMuted,
                modifier = Modifier.size(18.dp),
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = TextStyle(
                    fontFamily = MindyBodyFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = palette.textPrimary,
                ),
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
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = palette.accentOnFill,
                checkedTrackColor = palette.accent,
                uncheckedBorderColor = palette.hairlineStrong,
            ),
        )
    }
}

@Composable
private fun ActionSettingsRow(
    icon: ImageVector,
    iconTint: Color,
    title: String,
    subtitle: String,
    titleColor: Color = LocalMindyPalette.current.textPrimary,
    onClick: () -> Unit,
) {
    val palette = LocalMindyPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(modifier = Modifier.width(24.dp), contentAlignment = Alignment.CenterStart) {
            Icon(imageVector = icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(18.dp))
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = TextStyle(
                    fontFamily = MindyBodyFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = titleColor,
                ),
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
            )
        }
        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = palette.textMuted,
            modifier = Modifier.size(18.dp),
        )
    }
}

@Composable
private fun SimpleLinkRow(
    title: String,
    subtitle: String?,
    onClick: () -> Unit,
) {
    val palette = LocalMindyPalette.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = TextStyle(
                    fontFamily = MindyBodyFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = palette.textPrimary,
                ),
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = TextStyle(
                        fontFamily = MindyBodyFont,
                        fontWeight = FontWeight.Normal,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = palette.textSecondary,
                    ),
                )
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

@Composable
private fun ReminderTimeDialog(
    initialHour: Int,
    initialMinute: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int, Int) -> Unit,
) {
    val palette = LocalMindyPalette.current
    val presets = listOf(7 to 30, 8 to 0, 9 to 0, 12 to 30, 18 to 0, 20 to 30, 21 to 30)
    var selectedHour by remember { mutableIntStateOf(initialHour) }
    var selectedMinute by remember { mutableIntStateOf(initialMinute) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surfaceCard,
        title = {
            Text(
                "Choose reminder time",
                style = TextStyle(
                    fontFamily = MindyDisplayFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 18.sp,
                    color = palette.textPrimary,
                ),
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                presets.forEach { (h, m) ->
                    val h12 = when {
                        h == 0 -> 12
                        h > 12 -> h - 12
                        else -> h
                    }
                    val amPm = if (h < 12) "AM" else "PM"
                    val label = String.format(Locale.ENGLISH, "%d:%02d %s", h12, m, amPm)
                    val selected = h == selectedHour && m == selectedMinute
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                selectedHour = h
                                selectedMinute = m
                            },
                        shape = RoundedCornerShape(10.dp),
                        color = if (selected) palette.surfaceElevated else palette.surfaceCard,
                        border = BorderStroke(1.dp, if (selected) palette.accent else palette.hairline),
                    ) {
                        Text(
                            text = label,
                            style = TextStyle(
                                fontFamily = MindyMonoFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.sp,
                                lineHeight = 20.sp,
                                fontFeatureSettings = "tnum",
                                color = palette.textPrimary,
                            ),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel", color = palette.textSecondary) }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(selectedHour, selectedMinute) }) {
                Text("Save", color = palette.accent, fontWeight = FontWeight.Medium)
            }
        },
    )
}
