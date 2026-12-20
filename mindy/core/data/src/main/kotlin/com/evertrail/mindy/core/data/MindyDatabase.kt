package com.evertrail.mindy.core.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        SessionEntity::class,
        TrialMetricEntity::class,
        GameTierEntity::class,
        MemoryThreadEntity::class,
        DailyRitualEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
abstract class MindyDatabase : RoomDatabase() {
    abstract fun mindyDao(): MindyDao

    companion object {
        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE game_tiers ADD COLUMN skillLevel REAL NOT NULL DEFAULT 1.0")
                db.execSQL("ALTER TABLE game_tiers ADD COLUMN peakSkillLevel REAL NOT NULL DEFAULT 1.0")
                db.execSQL("ALTER TABLE game_tiers ADD COLUMN sessionsPlayed INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE game_tiers ADD COLUMN customStateFloat REAL")
                db.execSQL("UPDATE game_tiers SET skillLevel = CAST(currentTier AS REAL), peakSkillLevel = CAST(currentTier AS REAL)")
            }
        }
    }
}
