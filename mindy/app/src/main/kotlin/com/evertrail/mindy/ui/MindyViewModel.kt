package com.evertrail.mindy.ui

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.evertrail.mindy.core.data.GameTierEntity
import com.evertrail.mindy.core.data.MemoryThreadEntity
import com.evertrail.mindy.core.data.MindyRepository
import com.evertrail.mindy.core.data.SessionEntity
import com.evertrail.mindy.core.data.UserPreferences
import com.evertrail.mindy.core.data.UserPreferencesRepository
import com.evertrail.mindy.core.designsystem.MindyThemeMode
import com.evertrail.mindy.core.neuro.AchievementSpec
import com.evertrail.mindy.core.neuro.AchievementsEngine
import com.evertrail.mindy.core.neuro.BiomarkerSnapshot
import com.evertrail.mindy.core.neuro.CognitiveProfileSummary
import com.evertrail.mindy.core.neuro.DailyRitualEngine
import com.evertrail.mindy.core.neuro.DomainProfileCalculator
import com.evertrail.mindy.core.neuro.GameId
import com.evertrail.mindy.core.neuro.MemoryThreadEngine
import com.evertrail.mindy.core.neuro.SessionRecord
import com.evertrail.mindy.core.sensory.SensoryBridge
import com.evertrail.mindy.engine.gamehost.BrainGamePlugin
import com.evertrail.mindy.engine.gamehost.GameSummary
import com.evertrail.mindy.notifications.DailyReminderScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

data class DailyRitualUiState(
    val dateKey: String = "",
    val gameIds: List<GameId> = DailyRitualEngine.defaultDayOneRitual,
    val completedIds: Set<GameId> = emptySet(),
)

@HiltViewModel
class MindyViewModel @Inject constructor(
    @ApplicationContext private val appContext: Context,
    plugins: Set<@JvmSuppressWildcards BrainGamePlugin>,
    private val repository: MindyRepository,
    private val prefsRepo: UserPreferencesRepository,
    val sensory: SensoryBridge,
) : ViewModel() {

    val pluginsById: Map<GameId, BrainGamePlugin> = plugins.associateBy { it.id }

    private val todayKey: String = DomainProfileCalculator.dateKeyFor(System.currentTimeMillis())

    val preferences: StateFlow<UserPreferences> = prefsRepo.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UserPreferences())

    val themeMode: StateFlow<MindyThemeMode> = preferences.map { p ->
        runCatching { MindyThemeMode.valueOf(p.themeModeKey) }.getOrDefault(MindyThemeMode.DARK)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MindyThemeMode.DARK)

    val savedTiers: StateFlow<Map<GameId, Int>> = repository.savedTiers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val savedProgress: StateFlow<Map<GameId, GameTierEntity>> = repository.savedProgress
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val biomarkers: StateFlow<BiomarkerSnapshot> = repository.biomarkers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), BiomarkerSnapshot())

    val recentSessions: StateFlow<List<SessionEntity>> = repository.recentSessions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val activeMemoryThread: StateFlow<MemoryThreadEntity?> = repository.activeMemoryThread
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val baselineLatencyMs: StateFlow<Long> = sensory.calibrator.baselineLatencyMs
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0L)

    val cognitiveProfile: StateFlow<CognitiveProfileSummary> = combine(
        repository.allSessions,
        repository.savedTiers,
    ) { allSessions, tiers ->
        val records = allSessions.mapNotNull { entity ->
            val gid = runCatching { GameId.valueOf(entity.gameId) }.getOrNull() ?: return@mapNotNull null
            SessionRecord(
                gameId = gid,
                accuracy = entity.accuracy,
                medianRtMs = entity.medianRtMs,
                endTier = entity.endTier,
                playedAtMs = entity.playedAtMs,
            )
        }
        DomainProfileCalculator.compute(records, tiers)
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000),
        DomainProfileCalculator.compute(emptyList(), emptyMap()),
    )

    val dailyRitual: StateFlow<DailyRitualUiState> = combine(
        repository.observeDailyRitual(todayKey),
        cognitiveProfile,
    ) { saved, profile ->
        if (saved != null) {
            val games = saved.gameIdsCsv.split(",").mapNotNull {
                runCatching { GameId.valueOf(it) }.getOrNull()
            }
            val done = saved.completedIdsCsv.split(",").mapNotNull {
                runCatching { GameId.valueOf(it) }.getOrNull()
            }.toSet() + profile.playedTodayGameIds
            DailyRitualUiState(
                dateKey = todayKey,
                gameIds = if (games.isNotEmpty()) games else DailyRitualEngine.defaultDayOneRitual,
                completedIds = done,
            )
        } else {
            val generated = DailyRitualEngine.generateRitual(
                dateKey = todayKey,
                domains = profile.domains,
                totalSessions = profile.totalSessions,
            )
            DailyRitualUiState(
                dateKey = todayKey,
                gameIds = generated,
                completedIds = profile.playedTodayGameIds,
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), DailyRitualUiState(dateKey = todayKey))

    val achievements: StateFlow<List<AchievementSpec>> = combine(
        cognitiveProfile,
        biomarkers,
        repository.hasCompletedMemoryThread,
    ) { profile, bio, hasThread ->
        AchievementsEngine.evaluate(profile, bio, hasThread)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            prefsRepo.preferences.collect { prefs ->
                sensory.audio.isMuted = prefs.audioMuted
                sensory.haptics.isEnabled = prefs.hapticsEnabled
            }
        }
    }

    fun toggleAudioMute() {
        val next = !sensory.audio.isMuted
        sensory.audio.isMuted = next
        viewModelScope.launch { prefsRepo.setAudioMuted(next) }
    }

    fun toggleHaptics() {
        val next = !sensory.haptics.isEnabled
        sensory.haptics.isEnabled = next
        if (next) sensory.haptics.rhythmPulse()
        viewModelScope.launch { prefsRepo.setHapticsEnabled(next) }
    }

    fun syncSensoryFlags() {
        val audioMuted = sensory.audio.isMuted
        val hapticsOn = sensory.haptics.isEnabled
        viewModelScope.launch {
            prefsRepo.setAudioMuted(audioMuted)
            prefsRepo.setHapticsEnabled(hapticsOn)
        }
    }

    fun setDisplayName(name: String) {
        viewModelScope.launch { prefsRepo.setDisplayName(name) }
    }

    fun setThemeMode(mode: MindyThemeMode) {
        viewModelScope.launch { prefsRepo.setThemeMode(mode.name) }
    }

    fun setReminder(enabled: Boolean, hour: Int, minute: Int) {
        viewModelScope.launch {
            prefsRepo.setReminder(enabled, hour, minute)
            if (enabled) {
                DailyReminderScheduler.schedule(appContext, hour, minute)
            } else {
                DailyReminderScheduler.cancel(appContext)
            }
        }
    }

    fun saveSession(summary: GameSummary, strategyCard: String) {
        viewModelScope.launch {
            repository.recordSession(
                gameId = summary.gameId,
                modeName = summary.modeLabel,
                accuracy = summary.accuracy,
                medianRtMs = summary.medianRtMs,
                endTier = summary.endTier,
                strategyCard = strategyCard,
                trials = summary.trials,
                endSkillLevel = summary.endSkillLevel,
                customStateFloat = summary.customStateFloat,
            )
            // Persist ritual completion if this game is in today's circuit
            val curRitual = dailyRitual.value
            if (summary.gameId in curRitual.gameIds) {
                repository.saveDailyRitual(
                    dateKey = todayKey,
                    gameIds = curRitual.gameIds,
                    completedIds = curRitual.completedIds + summary.gameId,
                )
            }

            val planted = summary.plantedThreadTokens
            if (!planted.isNullOrEmpty()) {
                repository.saveMemoryThread(
                    MemoryThreadEntity(
                        id = "thread_${System.currentTimeMillis()}",
                        label = summary.plantedThreadLabel ?: "Memory Thread",
                        tokensCsv = planted.joinToString("|"),
                        sourceGameId = summary.gameId.name,
                        createdAtMs = System.currentTimeMillis(),
                        isCompleted = false,
                    ),
                )
            }
        }
    }

    fun completeMemoryThread(thread: MemoryThreadEntity, recalledTokens: List<String>): Float {
        val expected = thread.tokensCsv.split("|").filter { it.isNotBlank() }
        val score = MemoryThreadEngine.evaluateRecall(expected, recalledTokens)
        viewModelScope.launch {
            repository.completeMemoryThread(thread.id)
        }
        return score
    }

    fun saveBaselineLatency(medianMs: Long) {
        viewModelScope.launch {
            sensory.calibrator.saveBaselineLatency(medianMs)
        }
    }

    suspend fun exportAllDataJson(): String =
        repository.exportAllDataJson(
            displayName = preferences.value.displayName,
            baselineLatencyMs = baselineLatencyMs.value,
        )

    fun resetAllProgress() {
        viewModelScope.launch {
            repository.resetAllProgress()
        }
    }
}
