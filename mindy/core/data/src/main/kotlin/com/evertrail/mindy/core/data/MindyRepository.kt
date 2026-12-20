package com.evertrail.mindy.core.data

import com.evertrail.mindy.core.neuro.BiomarkerSnapshot
import com.evertrail.mindy.core.neuro.GameId
import com.evertrail.mindy.core.neuro.TelemetryCalculator
import com.evertrail.mindy.core.neuro.TrialEvent
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class MindyRepository @Inject constructor(
    private val dao: MindyDao,
) {
    val recentSessions: Flow<List<SessionEntity>> = dao.observeRecentSessions()

    val allSessions: Flow<List<SessionEntity>> = dao.observeAllSessions()

    val savedTiers: Flow<Map<GameId, Int>> = dao.observeGameTiers().map { list ->
        list.mapNotNull { entity ->
            runCatching { GameId.valueOf(entity.gameId) to entity.currentTier }.getOrNull()
        }.toMap()
    }

    val savedProgress: Flow<Map<GameId, GameTierEntity>> = dao.observeGameTiers().map { list ->
        list.mapNotNull { entity ->
            runCatching { GameId.valueOf(entity.gameId) to entity }.getOrNull()
        }.toMap()
    }

    val activeMemoryThread: Flow<MemoryThreadEntity?> = dao.observeActiveMemoryThread()

    val hasCompletedMemoryThread: Flow<Boolean> = dao.observeCompletedMemoryThreadCount().map { it > 0 }

    val biomarkers: Flow<BiomarkerSnapshot> = combine(
        dao.observeRecentSessions(),
        dao.observeRecentTrials(),
    ) { sessions, trials ->
        val bySession = trials.groupBy { it.sessionId }
        val grouped = sessions.mapNotNull { s ->
            val gid = runCatching { GameId.valueOf(s.gameId) }.getOrNull() ?: return@mapNotNull null
            val events = bySession[s.id].orEmpty().map {
                TrialEvent(
                    isCorrect = it.isCorrect,
                    reactionTimeMs = it.reactionTimeMs,
                    isSwitchTrial = it.isSwitchTrial,
                    isStopTrial = it.isStopTrial,
                    stopSignalDelayMs = it.stopSignalDelayMs,
                    isLureTrial = it.isLureTrial,
                    difficultyTier = it.difficultyTier,
                    timestampMs = it.timestampMs,
                )
            }
            gid to events
        }
        TelemetryCalculator.computeSnapshot(grouped)
    }

    fun observeDailyRitual(dateKey: String): Flow<DailyRitualEntity?> =
        dao.observeDailyRitual(dateKey)

    suspend fun saveDailyRitual(dateKey: String, gameIds: List<GameId>, completedIds: Set<GameId>) {
        dao.upsertDailyRitual(
            DailyRitualEntity(
                dateKey = dateKey,
                gameIdsCsv = gameIds.joinToString(",") { it.name },
                completedIdsCsv = completedIds.joinToString(",") { it.name },
                updatedAtMs = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun markRitualGameCompleted(dateKey: String, gameId: GameId) {
        val existing = dao.getDailyRitualOnce(dateKey) ?: return
        val completed = existing.completedIdsCsv
            .split(",")
            .filter { it.isNotBlank() }
            .toMutableSet()
        completed.add(gameId.name)
        dao.upsertDailyRitual(
            existing.copy(
                completedIdsCsv = completed.joinToString(","),
                updatedAtMs = System.currentTimeMillis(),
            ),
        )
    }

    suspend fun getSavedTier(gameId: GameId): Int = dao.getTier(gameId.name) ?: 1

    suspend fun recordSession(
        gameId: GameId,
        modeName: String,
        accuracy: Float,
        medianRtMs: Long,
        endTier: Int,
        strategyCard: String,
        trials: List<TrialEvent>,
        endSkillLevel: Float = endTier.toFloat(),
        customStateFloat: Float? = null,
    ) {
        val now = System.currentTimeMillis()
        val sessionId = dao.insertSession(
            SessionEntity(
                gameId = gameId.name,
                modeName = modeName,
                accuracy = accuracy,
                medianRtMs = medianRtMs,
                endTier = endTier,
                trialsCount = trials.size,
                strategyCard = strategyCard,
                playedAtMs = now,
            ),
        )
        if (trials.isNotEmpty()) {
            dao.insertTrials(
                trials.map {
                    TrialMetricEntity(
                        sessionId = sessionId,
                        gameId = gameId.name,
                        isCorrect = it.isCorrect,
                        reactionTimeMs = it.reactionTimeMs,
                        isSwitchTrial = it.isSwitchTrial,
                        isStopTrial = it.isStopTrial,
                        stopSignalDelayMs = it.stopSignalDelayMs,
                        isLureTrial = it.isLureTrial,
                        difficultyTier = it.difficultyTier,
                        timestampMs = it.timestampMs,
                    )
                },
            )
        }
        val existing = dao.getTierEntity(gameId.name)
        val clampedSkill = endSkillLevel.coerceAtLeast(1.0f)
        val peakSkill = maxOf(existing?.peakSkillLevel ?: 1.0f, clampedSkill)
        val nextSessionsPlayed = (existing?.sessionsPlayed ?: 0) + 1
        val persistedCustom = customStateFloat ?: existing?.customStateFloat
        dao.upsertTier(
            GameTierEntity(
                gameId = gameId.name,
                currentTier = endTier.coerceAtLeast(1),
                skillLevel = clampedSkill,
                peakSkillLevel = peakSkill,
                sessionsPlayed = nextSessionsPlayed,
                customStateFloat = persistedCustom,
                updatedAtMs = now,
            ),
        )
    }

    suspend fun saveMemoryThread(thread: MemoryThreadEntity) {
        dao.upsertMemoryThread(thread)
    }

    suspend fun completeMemoryThread(id: String) {
        dao.completeMemoryThread(id)
    }

    suspend fun exportAllDataJson(displayName: String, baselineLatencyMs: Long): String {
        val sessions = dao.getAllSessionsOnce()
        val tiers = dao.getAllTiersOnce()
        val snap = biomarkers.first()
        return DataExportSerializer.toJson(
            displayName = displayName,
            sessions = sessions,
            tiers = tiers,
            biomarkers = snap,
            baselineLatencyMs = baselineLatencyMs,
        )
    }

    suspend fun resetAllProgress() {
        dao.clearAllTrials()
        dao.clearAllSessions()
        dao.clearAllTiers()
        dao.clearAllMemoryThreads()
        dao.clearAllRituals()
    }
}
