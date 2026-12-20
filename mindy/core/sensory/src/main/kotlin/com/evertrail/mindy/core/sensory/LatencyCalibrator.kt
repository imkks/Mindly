package com.evertrail.mindy.core.sensory

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.calibrationDataStore: DataStore<Preferences> by preferencesDataStore(name = "mindy_sensory_prefs")

@Singleton
class LatencyCalibrator @Inject constructor(
    @ApplicationContext private val context: Context,
) {
    private val keyBaselineMs = longPreferencesKey("baseline_tap_latency_ms")

    val baselineLatencyMs: Flow<Long> = context.calibrationDataStore.data.map { prefs ->
        prefs[keyBaselineMs] ?: 0L
    }

    suspend fun saveBaselineLatency(medianTapMs: Long) {
        val clamped = medianTapMs.coerceIn(0L, 450L)
        context.calibrationDataStore.edit { prefs ->
            prefs[keyBaselineMs] = clamped
        }
    }

    suspend fun getBaselineLatency(): Long = baselineLatencyMs.first()

    /**
     * Subtracts device + baseline floor so cross-device cognitive RT stays comparable.
     */
    fun normalizeReactionTime(rawMs: Long, baselineMs: Long): Long {
        if (rawMs <= 0L) return 0L
        return (rawMs - baselineMs.coerceAtMost(rawMs / 2)).coerceAtLeast(1L)
    }
}
