package com.evertrail.mindy.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.PersonOutline
import androidx.compose.material.icons.rounded.Psychology
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import com.evertrail.mindy.core.designsystem.DockItemSpec
import com.evertrail.mindy.core.designsystem.LocalMindyPalette
import com.evertrail.mindy.core.designsystem.MindyFloatingDock
import com.evertrail.mindy.core.neuro.CognitiveCategory
import com.evertrail.mindy.core.neuro.GameId
import com.evertrail.mindy.engine.gamehost.GameHostScreen

private enum class BottomTab(val label: String, val icon: ImageVector) {
    DASHBOARD("Dashboard", Icons.Rounded.GridView),
    TRAIN("Train", Icons.Rounded.Psychology),
    PROGRESS("Progress", Icons.Rounded.AutoGraph),
    PROFILE("Profile", Icons.Rounded.PersonOutline),
    SETTINGS("Settings", Icons.Rounded.Settings),
}

@Composable
fun MindyRootScreen(
    viewModel: MindyViewModel = hiltViewModel(),
) {
    val palette = LocalMindyPalette.current
    var activeTab by remember { mutableStateOf(BottomTab.DASHBOARD) }
    var trainFilter by remember { mutableStateOf(TrainFilter.ALL) }
    var activeGameId by remember { mutableStateOf<GameId?>(null) }
    var activeQueue by remember { mutableStateOf<List<GameId>>(emptyList()) }
    var queueIndex by remember { mutableIntStateOf(0) }
    var queueName by remember { mutableStateOf("") }
    var showCalibration by remember { mutableStateOf(false) }

    val prefs by viewModel.preferences.collectAsState()
    val themeMode by viewModel.themeMode.collectAsState()
    val savedTiers by viewModel.savedTiers.collectAsState()
    val biomarkers by viewModel.biomarkers.collectAsState()
    val recentSessions by viewModel.recentSessions.collectAsState()
    val activeThread by viewModel.activeMemoryThread.collectAsState()
    val baselineLatency by viewModel.baselineLatencyMs.collectAsState()
    val profile by viewModel.cognitiveProfile.collectAsState()
    val dailyRitual by viewModel.dailyRitual.collectAsState()
    val achievements by viewModel.achievements.collectAsState()

    fun clearGameAndQueue() {
        viewModel.syncSensoryFlags()
        activeGameId = null
        activeQueue = emptyList()
        queueIndex = 0
        queueName = ""
    }

    val playingPlugin = activeGameId?.let { viewModel.pluginsById[it] }
    if (playingPlugin != null) {
        val hasNextInQueue = activeQueue.isNotEmpty() && queueIndex < activeQueue.lastIndex
        val stepLabel = if (hasNextInQueue) {
            "Next (${queueIndex + 2}/${activeQueue.size}) · $queueName →"
        } else {
            null
        }
        BackHandler { clearGameAndQueue() }
        GameHostScreen(
            plugin = playingPlugin,
            initialTier = savedTiers[playingPlugin.id] ?: 1,
            sensory = viewModel.sensory,
            baselineLatencyMs = baselineLatency,
            onSessionFinished = { summary, strategy ->
                viewModel.saveSession(summary, strategy)
            },
            onBack = { clearGameAndQueue() },
            ritualStepLabel = stepLabel,
            onNextInRitual = if (hasNextInQueue) {
                {
                    queueIndex++
                    activeGameId = activeQueue[queueIndex]
                }
            } else {
                null
            },
        )
        return
    }

    if (showCalibration) {
        BackHandler { showCalibration = false }
        LatencyCalibrationScreen(
            sensory = viewModel.sensory,
            onCalibrated = { medianMs ->
                viewModel.saveBaselineLatency(medianMs)
                showCalibration = false
            },
            onCancel = { showCalibration = false },
        )
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(palette.canvas),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            AnimatedContent(
                targetState = activeTab,
                transitionSpec = { fadeIn(tween(200)).togetherWith(fadeOut(tween(140))) },
                label = "bottomTabTransition",
            ) { tab ->
                when (tab) {
                    BottomTab.DASHBOARD -> {
                        DashboardScreen(
                            displayName = prefs.displayName,
                            profile = profile,
                            ritualGameIds = dailyRitual.gameIds,
                            ritualCompletedIds = dailyRitual.completedIds,
                            activeMemoryThread = activeThread,
                            isAudioMuted = prefs.audioMuted,
                            onToggleAudio = { viewModel.toggleAudioMute() },
                            onLaunchGame = { gid ->
                                activeQueue = emptyList()
                                queueIndex = 0
                                activeGameId = gid
                            },
                            onStartProtocol = { queue, label ->
                                if (queue.isNotEmpty()) {
                                    activeQueue = queue
                                    queueIndex = 0
                                    queueName = label
                                    activeGameId = queue.first()
                                }
                            },
                            onOpenTrainCategory = { category ->
                                trainFilter = when (category) {
                                    CognitiveCategory.SPEED -> TrainFilter.SPEED
                                    CognitiveCategory.FOCUS -> TrainFilter.FOCUS
                                    CognitiveCategory.MEMORY -> TrainFilter.MEMORY
                                    CognitiveCategory.FLEXIBILITY -> TrainFilter.FLEXIBILITY
                                    CognitiveCategory.LOGIC -> TrainFilter.LOGIC
                                }
                                activeTab = BottomTab.TRAIN
                            },
                            onOpenProgress = { activeTab = BottomTab.PROGRESS },
                            onCompleteMemoryThread = { thread, recalled ->
                                viewModel.completeMemoryThread(thread, recalled)
                            },
                        )
                    }

                    BottomTab.TRAIN -> {
                        TrainScreen(
                            selectedFilter = trainFilter,
                            onSelectFilter = { trainFilter = it },
                            savedTiers = savedTiers,
                            playedTodayIds = profile.playedTodayGameIds,
                            onLaunchGame = { gid ->
                                activeQueue = emptyList()
                                queueIndex = 0
                                activeGameId = gid
                            },
                        )
                    }

                    BottomTab.PROGRESS -> {
                        ProgressScreen(
                            profile = profile,
                            biomarkers = biomarkers,
                            recentSessions = recentSessions,
                            baselineLatencyMs = baselineLatency,
                            onLaunchGame = { gid ->
                                activeQueue = emptyList()
                                queueIndex = 0
                                activeGameId = gid
                            },
                        )
                    }

                    BottomTab.PROFILE -> {
                        ProfileScreen(
                            displayName = prefs.displayName,
                            profile = profile,
                            achievements = achievements,
                            onRename = { viewModel.setDisplayName(it) },
                            onLaunchGame = { gid ->
                                activeQueue = emptyList()
                                queueIndex = 0
                                activeGameId = gid
                            },
                        )
                    }

                    BottomTab.SETTINGS -> {
                        SettingsScreen(
                            displayName = prefs.displayName,
                            themeMode = themeMode,
                            isAudioMuted = prefs.audioMuted,
                            isHapticsEnabled = prefs.hapticsEnabled,
                            baselineLatencyMs = baselineLatency,
                            reminderEnabled = prefs.reminderEnabled,
                            reminderHour = prefs.reminderHour,
                            reminderMinute = prefs.reminderMinute,
                            onRename = { viewModel.setDisplayName(it) },
                            onSelectTheme = { viewModel.setThemeMode(it) },
                            onToggleAudio = { viewModel.toggleAudioMute() },
                            onToggleHaptics = { viewModel.toggleHaptics() },
                            onOpenCalibration = { showCalibration = true },
                            onSetReminder = { enabled, hour, minute ->
                                viewModel.setReminder(enabled, hour, minute)
                            },
                            onExportJson = { viewModel.exportAllDataJson() },
                            onResetProgress = { viewModel.resetAllProgress() },
                        )
                    }
                }
            }
        }

        // Subtle bottom fade behind the floating 5-tab pill dock
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(86.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            palette.canvasDeep.copy(alpha = if (palette.isDark) 0.94f else 0.85f),
                        ),
                    ),
                ),
        )

        MindyFloatingDock(
            items = BottomTab.entries.map { tab ->
                DockItemSpec(
                    label = tab.label,
                    icon = tab.icon,
                    selected = activeTab == tab,
                    onClick = { activeTab = tab },
                )
            },
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding(),
        )
    }
}
