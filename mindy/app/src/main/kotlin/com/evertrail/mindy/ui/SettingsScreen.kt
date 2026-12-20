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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.evertrail.mindy.core.designsystem.LocalMindyPalette
import com.evertrail.mindy.core.designsystem.MindyBodyFont
import com.evertrail.mindy.core.designsystem.MindyDisplayFont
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
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 108.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        // Header
        item {
            Text(
                text = "Settings",
                fontFamily = MindyDisplayFont,
                fontWeight = FontWeight.Bold,
                fontSize = 26.sp,
                color = palette.textPrimary,
            )
        }

        // Local Profile Card
        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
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
                            modifier = Modifier.size(46.dp),
                            shape = CircleShape,
                            color = palette.ritualViolet.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, palette.ritualViolet.copy(alpha = 0.3f)),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = initials,
                                    fontFamily = MindyDisplayFont,
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 15.sp,
                                    color = palette.ritualVioletSoft,
                                )
                            }
                        }
                        Column {
                            Text(
                                text = displayName,
                                fontFamily = MindyDisplayFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 16.sp,
                                color = palette.textPrimary,
                            )
                            Text(
                                text = "Local on-device profile",
                                fontFamily = MindyBodyFont,
                                fontSize = 12.sp,
                                color = palette.textSecondary,
                            )
                        }
                    }
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .clickable { showRenameDialog = true },
                        shape = RoundedCornerShape(999.dp),
                        color = palette.surfaceElevated,
                        border = BorderStroke(1.dp, palette.hairline),
                    ) {
                        Text(
                            text = "Edit",
                            fontFamily = MindyBodyFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = palette.textPrimary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        )
                    }
                }
            }
        }

        // APPEARANCE
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionEyebrow("APPEARANCE")
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = palette.surfaceCard,
                    border = BorderStroke(1.dp, palette.hairline),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Theme",
                            fontFamily = MindyDisplayFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 15.sp,
                            color = palette.textPrimary,
                        )
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = palette.surfaceElevated,
                            border = BorderStroke(1.dp, palette.hairline),
                        ) {
                            Row(
                                modifier = Modifier.padding(3.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                ThemeIconChip(Icons.Rounded.LightMode, themeMode == MindyThemeMode.LIGHT) {
                                    onSelectTheme(MindyThemeMode.LIGHT)
                                }
                                ThemeIconChip(Icons.Rounded.AutoMode, themeMode == MindyThemeMode.SYSTEM) {
                                    onSelectTheme(MindyThemeMode.SYSTEM)
                                }
                                ThemeIconChip(Icons.Rounded.DarkMode, themeMode == MindyThemeMode.DARK) {
                                    onSelectTheme(MindyThemeMode.DARK)
                                }
                            }
                        }
                    }
                }
            }
        }

        // SENSORY & CALIBRATION
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionEyebrow("SENSORY & CALIBRATION")
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = palette.surfaceCard,
                    border = BorderStroke(1.dp, palette.hairline),
                ) {
                    Column {
                        ToggleSettingsRow(
                            icon = Icons.AutoMirrored.Rounded.VolumeUp,
                            title = "Audio Feedback",
                            subtitle = "Low-latency pentatonic cues",
                            checked = !isAudioMuted,
                            onCheckedChange = { onToggleAudio() },
                        )
                        HorizontalDivider(color = palette.hairline, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                        ToggleSettingsRow(
                            icon = Icons.Rounded.Vibration,
                            title = "Haptic Feedback",
                            subtitle = "Precision tactile ticks",
                            checked = isHapticsEnabled,
                            onCheckedChange = { onToggleHaptics() },
                        )
                        HorizontalDivider(color = palette.hairline, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(onClick = onOpenCalibration)
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.TouchApp,
                                contentDescription = null,
                                tint = palette.textSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Touch Latency Calibration",
                                    fontFamily = MindyDisplayFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 14.sp,
                                    color = palette.textPrimary,
                                )
                                Text(
                                    text = if (baselineLatencyMs > 0L) {
                                        "Baseline offset: $baselineLatencyMs ms subtracted"
                                    } else {
                                        "Not calibrated yet (10s lab)"
                                    },
                                    fontFamily = MindyBodyFont,
                                    fontSize = 12.sp,
                                    color = palette.textSecondary,
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = "Recalibrate",
                                    fontFamily = MindyBodyFont,
                                    fontWeight = FontWeight.SemiBold,
                                    fontSize = 12.sp,
                                    color = palette.speedCyan,
                                )
                                Icon(
                                    imageVector = Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    tint = palette.speedCyan,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        // DAILY RITUAL REMINDER
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionEyebrow("DAILY REMINDER")
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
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
                            Icon(
                                imageVector = Icons.Rounded.NotificationsNone,
                                contentDescription = null,
                                tint = palette.textSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Daily Reminder",
                                    fontFamily = MindyDisplayFont,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 14.sp,
                                    color = palette.textPrimary,
                                )
                                Text(
                                    text = "Local notification for your daily ritual",
                                    fontFamily = MindyBodyFont,
                                    fontSize = 12.sp,
                                    color = palette.textSecondary,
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
                                    checkedThumbColor = Color.White,
                                    checkedTrackColor = palette.ritualViolet,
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
                                text = "Reminder Time",
                                fontFamily = MindyDisplayFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.sp,
                                color = palette.textPrimary,
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Surface(
                                    shape = RoundedCornerShape(999.dp),
                                    color = palette.surfaceElevated,
                                    border = BorderStroke(1.dp, palette.hairline),
                                ) {
                                    Text(
                                        text = formattedTime,
                                        fontFamily = MindyBodyFont,
                                        fontWeight = FontWeight.SemiBold,
                                        fontSize = 12.sp,
                                        color = if (reminderEnabled) palette.textPrimary else palette.textMuted,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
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
                    }
                }
            }
        }

        // DATA & PRIVACY
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionEyebrow("DATA & PRIVACY")
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = palette.surfaceCard,
                    border = BorderStroke(1.dp, palette.hairline),
                ) {
                    Column {
                        ActionSettingsRow(
                            icon = Icons.Rounded.Download,
                            iconTint = palette.textSecondary,
                            title = "Export My Data",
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
                            iconTint = palette.signalCoral,
                            title = "Reset Local Progress",
                            subtitle = "Clear sessions, tiers & baselines",
                            titleColor = palette.signalCoral,
                            onClick = { showResetConfirm = true },
                        )
                    }
                }
            }
        }

        // ABOUT MINDY
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionEyebrow("ABOUT MINDY")
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = palette.surfaceCard,
                    border = BorderStroke(1.dp, palette.hairline),
                ) {
                    Column {
                        SimpleLinkRow("Scientific Paradigms & Credits", null) { showScienceDialog = true }
                        HorizontalDivider(color = palette.hairline, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                        SimpleLinkRow("On-Device Privacy", "100% local · Zero tracking") { showPrivacyDialog = true }
                        HorizontalDivider(color = palette.hairline, thickness = 1.dp, modifier = Modifier.padding(horizontal = 16.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Version",
                                fontFamily = MindyDisplayFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.sp,
                                color = palette.textPrimary,
                            )
                            Text(
                                text = "2.0.0",
                                fontFamily = MindyBodyFont,
                                fontSize = 13.sp,
                                color = palette.textMuted,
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
            title = { Text("Reset Local Progress?", fontFamily = MindyDisplayFont, fontWeight = FontWeight.Bold, color = palette.textPrimary) },
            text = {
                Text(
                    "All recorded sessions, adaptive tiers, clinical biomarkers, and rituals will be permanently deleted from this device.",
                    fontFamily = MindyBodyFont,
                    color = palette.textSecondary,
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
                    Text("Reset", color = palette.signalCoral, fontWeight = FontWeight.SemiBold)
                }
            },
        )
    }

    if (showScienceDialog) {
        AlertDialog(
            onDismissRequest = { showScienceDialog = false },
            containerColor = palette.surfaceCard,
            title = { Text("Scientific Paradigms", fontFamily = MindyDisplayFont, fontWeight = FontWeight.Bold, color = palette.textPrimary) },
            text = {
                Text(
                    "Mindy pairs 51 unlocked cognitive exercises with adaptive 3-up/1-down staircases targeting 78–82% accuracy (Zone of Proximal Development).\n\nMeasured biomarkers include Intra-Individual Variability (IIV), cued Task-Switch Cost (ms), Stop-Signal Reaction Time (SSRT), Working Memory Span, and Metacognitive Bias Resistance.",
                    fontFamily = MindyBodyFont,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = palette.textSecondary,
                )
            },
            confirmButton = {
                TextButton(onClick = { showScienceDialog = false }) { Text("Done", color = palette.ritualVioletSoft) }
            },
        )
    }

    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            containerColor = palette.surfaceCard,
            title = { Text("On-Device Privacy", fontFamily = MindyDisplayFont, fontWeight = FontWeight.Bold, color = palette.textPrimary) },
            text = {
                Text(
                    "Every session, trial latency, calibration offset, and preference is stored strictly inside local Room & DataStore storage on your device. Zero accounts, zero analytics SDKs, zero cloud sync.",
                    fontFamily = MindyBodyFont,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = palette.textSecondary,
                )
            },
            confirmButton = {
                TextButton(onClick = { showPrivacyDialog = false }) { Text("Got it", color = palette.ritualVioletSoft) }
            },
        )
    }
}

@Composable
private fun SectionEyebrow(text: String) {
    val palette = LocalMindyPalette.current
    Text(
        text = text,
        fontFamily = MindyBodyFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        letterSpacing = 0.9.sp,
        color = palette.textMuted,
        modifier = Modifier.padding(start = 4.dp),
    )
}

@Composable
private fun ThemeIconChip(
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val palette = LocalMindyPalette.current
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(if (selected) palette.surfaceCard else Color.Transparent)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) palette.textPrimary else palette.textMuted,
            modifier = Modifier.size(16.dp),
        )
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
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = palette.textSecondary,
            modifier = Modifier.size(20.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = MindyDisplayFont,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                color = palette.textPrimary,
            )
            Text(
                text = subtitle,
                fontFamily = MindyBodyFont,
                fontSize = 12.sp,
                color = palette.textSecondary,
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = palette.ritualViolet,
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
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(20.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = MindyDisplayFont,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                color = titleColor,
            )
            Text(
                text = subtitle,
                fontFamily = MindyBodyFont,
                fontSize = 12.sp,
                color = palette.textSecondary,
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
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = MindyDisplayFont,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                color = palette.textPrimary,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    fontFamily = MindyBodyFont,
                    fontSize = 12.sp,
                    color = palette.textSecondary,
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
        title = { Text("Choose Reminder Time", fontFamily = MindyDisplayFont, fontWeight = FontWeight.Bold, color = palette.textPrimary) },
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
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                selectedHour = h
                                selectedMinute = m
                            },
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) palette.ritualViolet.copy(alpha = 0.16f) else palette.surfaceElevated,
                        border = BorderStroke(1.dp, if (selected) palette.ritualViolet else palette.hairline),
                    ) {
                        Text(
                            text = label,
                            fontFamily = MindyDisplayFont,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 14.sp,
                            color = palette.textPrimary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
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
                Text("Save", color = palette.ritualVioletSoft, fontWeight = FontWeight.SemiBold)
            }
        },
    )
}
