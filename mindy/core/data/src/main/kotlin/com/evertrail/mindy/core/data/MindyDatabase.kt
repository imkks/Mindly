package com.evertrail.mindy.core.data

import androidx.room.Database
import androidx.room.RoomDatabase

@Database(
    entities = [
        SessionEntity::class,
        TrialMetricEntity::class,
        GameTierEntity::class,
        MemoryThreadEntity::class,
        DailyRitualEntity::class,
    ],
    version = 2,
    exportSchema = false,
)
abstract class MindyDatabase : RoomDatabase() {
    abstract fun mindyDao(): MindyDao
}
