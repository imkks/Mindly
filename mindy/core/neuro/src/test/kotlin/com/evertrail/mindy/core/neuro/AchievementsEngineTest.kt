package com.evertrail.mindy.core.neuro

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AchievementsEngineTest {

    @Test
    fun `unlocks milestones strictly at scientific thresholds`() {
        val emptyProfile = DomainProfileCalculator.compute(emptyList(), emptyMap())
        val emptyBadges = AchievementsEngine.evaluate(emptyProfile, BiomarkerSnapshot(), hasCompletedMemoryThread = false)
        assertTrue(emptyBadges.none { it.unlocked })

        val now = 1_797_689_700_000L
        val activeSessions = listOf(
            SessionRecord(GameId.SIGNAL_SWEEP, 0.85f, 300L, 2, now),
            SessionRecord(GameId.FOCUS_GRID, 0.85f, 310L, 2, now),
            SessionRecord(GameId.MEMORY_MATRIX, 0.85f, 320L, 2, now),
            SessionRecord(GameId.RULE_SWITCH, 0.85f, 330L, 2, now),
            SessionRecord(GameId.SEQUENCE_BUILDER, 0.85f, 340L, 2, now),
        )
        val activeProfile = DomainProfileCalculator.compute(activeSessions, emptyMap(), nowMs = now)
        val bio = BiomarkerSnapshot(impulseBrakeMs = 240, switchAgilityMs = 130)
        val badges = AchievementsEngine.evaluate(activeProfile, bio, hasCompletedMemoryThread = true)
        val byId = badges.associateBy { it.id }

        assertTrue(byId.getValue("first_ritual").unlocked)
        assertTrue(byId.getValue("five_domain_explorer").unlocked)
        assertTrue(byId.getValue("impulse_brake").unlocked)
        assertTrue(byId.getValue("switch_agile").unlocked)
        assertTrue(byId.getValue("memory_thread_keeper").unlocked)
        assertFalse(byId.getValue("baseline_set").unlocked)
        assertFalse(byId.getValue("seven_day_ritual").unlocked)
    }
}
