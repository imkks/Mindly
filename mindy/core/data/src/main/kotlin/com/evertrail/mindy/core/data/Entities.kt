package com.evertrail.mindy.core.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "sessions")
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val gameId: String,
    val modeName: String,
    val accuracy: Float,
    val medianRtMs: Long,
    val endTier: Int,
    val trialsCount: Int,
    val strategyCard: String,
    val playedAtMs: Long,
)

@Entity(
    tableName = "trial_metrics",
    foreignKeys = [
        ForeignKey(
            entity = SessionEntity::class,
            parentColumns = ["id"],
            childColumns = ["sessionId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("sessionId")],
)
data class TrialMetricEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val gameId: String,
    val isCorrect: Boolean,
    val reactionTimeMs: Long,
    val isSwitchTrial: Boolean,
    val isStopTrial: Boolean,
    val stopSignalDelayMs: Long?,
    val isLureTrial: Boolean,
    val difficultyTier: Int,
    val timestampMs: Long,
)

@Entity(tableName = "game_tiers")
data class GameTierEntity(
    @PrimaryKey val gameId: String,
    val currentTier: Int,
    val skillLevel: Float = currentTier.toFloat(),
    val peakSkillLevel: Float = currentTier.toFloat(),
    val sessionsPlayed: Int = 0,
    val customStateFloat: Float? = null,
    val updatedAtMs: Long,
)

@Entity(tableName = "memory_threads")
data class MemoryThreadEntity(
    @PrimaryKey val id: String,
    val label: String,
    val tokensCsv: String,
    val sourceGameId: String,
    val createdAtMs: Long,
    val isCompleted: Boolean = false,
)

@Entity(tableName = "daily_rituals")
data class DailyRitualEntity(
    @PrimaryKey val dateKey: String,
    val gameIdsCsv: String,
    val completedIdsCsv: String,
    val updatedAtMs: Long,
)
