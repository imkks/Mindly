package com.evertrail.mindy.core.neuro

import java.time.LocalDate
import kotlin.math.abs

data class QuickProtocolSpec(
    val id: String,
    val title: String,
    val subtitle: String,
    val gameIds: List<GameId>,
)

object DailyRitualEngine {
    val quickWakeup = QuickProtocolSpec(
        id = "quick_wakeup",
        title = "Quick Wakeup",
        subtitle = "2 min · Speed + Focus",
        gameIds = listOf(GameId.SIGNAL_SWEEP, GameId.FOCUS_GRID),
    )

    val deepFocus = QuickProtocolSpec(
        id = "deep_focus",
        title = "Deep Focus",
        subtitle = "3 games · Braking",
        gameIds = listOf(GameId.INHIBIT_GATE, GameId.DUAL_ATTENTION, GameId.FOCUS_GRID),
    )

    val defaultDayOneRitual: List<GameId> = listOf(
        GameId.SIGNAL_SWEEP,
        GameId.FOCUS_GRID,
        GameId.SEQUENCE_BUILDER,
    )

    /**
     * Generates a deterministic-per-day interleaved 3-game ritual across 3 distinct domains.
     * When the user has no sessions yet, starts with the clean Core Starter triad
     * (Signal Sweep, Focus Grid, Sequence Builder).
     */
    fun generateRitual(
        dateKey: String,
        domains: List<DomainMetrics> = emptyList(),
        totalSessions: Int = 0,
    ): List<GameId> {
        if (totalSessions == 0) {
            return defaultDayOneRitual
        }

        val daySeed = runCatching {
            LocalDate.parse(dateKey).toEpochDay().toInt()
        }.getOrElse { abs(dateKey.hashCode()) }

        // Prioritize under-calibrated domains, rotated gently by day so variety stays high.
        val prioritized = if (domains.size == 5) {
            domains.sortedWith(
                compareBy<DomainMetrics> { it.isCalibrated }
                    .thenBy { it.sessionsCount }
                    .thenBy { (it.category.ordinal + abs(daySeed)) % 5 },
            ).map { it.category }.take(3)
        } else {
            val all = CognitiveCategory.entries
            (0 until 3).map { all[(abs(daySeed) + it) % all.size] }
        }

        return prioritized.mapIndexed { idx, category ->
            val pool = GameCatalog.byCategory(category)
            val pickIndex = abs(daySeed * 7 + idx * 3 + category.ordinal) % pool.size
            pool[pickIndex].id
        }
    }
}
