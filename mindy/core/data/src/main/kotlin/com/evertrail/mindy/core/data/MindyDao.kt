package com.evertrail.mindy.core.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface MindyDao {
    @Insert
    suspend fun insertSession(session: SessionEntity): Long

    @Insert
    suspend fun insertTrials(trials: List<TrialMetricEntity>)

    @Query("SELECT * FROM sessions ORDER BY playedAtMs DESC LIMIT 50")
    fun observeRecentSessions(): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions ORDER BY playedAtMs DESC")
    fun observeAllSessions(): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions ORDER BY playedAtMs DESC")
    suspend fun getAllSessionsOnce(): List<SessionEntity>

    @Query("SELECT * FROM game_tiers")
    suspend fun getAllTiersOnce(): List<GameTierEntity>

    @Query("SELECT * FROM trial_metrics ORDER BY timestampMs DESC LIMIT 600")
    fun observeRecentTrials(): Flow<List<TrialMetricEntity>>

    @Query("SELECT * FROM game_tiers")
    fun observeGameTiers(): Flow<List<GameTierEntity>>

    @Query("SELECT currentTier FROM game_tiers WHERE gameId = :gameId")
    suspend fun getTier(gameId: String): Int?

    @Query("SELECT * FROM game_tiers WHERE gameId = :gameId LIMIT 1")
    suspend fun getTierEntity(gameId: String): GameTierEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertTier(tier: GameTierEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMemoryThread(thread: MemoryThreadEntity)

    @Query("SELECT * FROM memory_threads WHERE isCompleted = 0 ORDER BY createdAtMs DESC LIMIT 1")
    fun observeActiveMemoryThread(): Flow<MemoryThreadEntity?>

    @Query("SELECT COUNT(*) FROM memory_threads WHERE isCompleted = 1")
    fun observeCompletedMemoryThreadCount(): Flow<Int>

    @Query("UPDATE memory_threads SET isCompleted = 1 WHERE id = :id")
    suspend fun completeMemoryThread(id: String)

    @Query("SELECT * FROM daily_rituals WHERE dateKey = :dateKey LIMIT 1")
    fun observeDailyRitual(dateKey: String): Flow<DailyRitualEntity?>

    @Query("SELECT * FROM daily_rituals WHERE dateKey = :dateKey LIMIT 1")
    suspend fun getDailyRitualOnce(dateKey: String): DailyRitualEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertDailyRitual(ritual: DailyRitualEntity)

    @Query("DELETE FROM trial_metrics")
    suspend fun clearAllTrials()

    @Query("DELETE FROM sessions")
    suspend fun clearAllSessions()

    @Query("DELETE FROM game_tiers")
    suspend fun clearAllTiers()

    @Query("DELETE FROM memory_threads")
    suspend fun clearAllMemoryThreads()

    @Query("DELETE FROM daily_rituals")
    suspend fun clearAllRituals()
}
