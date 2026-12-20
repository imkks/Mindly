package com.evertrail.mindy.core.neuro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyRitualEngineTest {

    @Test
    fun `fresh user gets default starter triad`() {
        val ritual = DailyRitualEngine.generateRitual("2026-12-19", emptyList(), totalSessions = 0)
        assertEquals(DailyRitualEngine.defaultDayOneRitual, ritual)
        assertEquals(3, ritual.size)
        val categories = ritual.map { GameCatalog.get(it).category }.toSet()
        assertEquals(3, categories.size)
    }

    @Test
    fun `generated ritual is deterministic per day and spans 3 distinct domains`() {
        val profile = DomainProfileCalculator.compute(
            sessions = listOf(
                SessionRecord(GameId.SIGNAL_SWEEP, 0.8f, 340L, 2, 1_700_000_000_000L),
            ),
            savedTiers = emptyMap(),
            nowMs = 1_700_000_000_000L,
        )
        val r1 = DailyRitualEngine.generateRitual("2026-12-19", profile.domains, totalSessions = 1)
        val r2 = DailyRitualEngine.generateRitual("2026-12-19", profile.domains, totalSessions = 1)
        assertEquals(r1, r2)
        assertEquals(3, r1.size)
        val cats = r1.map { GameCatalog.get(it).category }.toSet()
        assertEquals(3, cats.size)
        assertTrue(r1.all { GameCatalog.allGames.any { spec -> spec.id == it } })
    }
}
