package com.evertrail.mindy.core.neuro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DifficultyCurvesTest {

    @Test
    fun asymptoticDecayNeverDropsBelowFloorEvenAtExtremeMastery() {
        val atL1 = DifficultyCurves.asymptoticDecayMs(1.0f, startMs = 420L, floorMs = 45L)
        val atL5 = DifficultyCurves.asymptoticDecayMs(5.0f, startMs = 420L, floorMs = 45L)
        val atL10 = DifficultyCurves.asymptoticDecayMs(10.0f, startMs = 420L, floorMs = 45L)
        val atL50 = DifficultyCurves.asymptoticDecayMs(50.0f, startMs = 420L, floorMs = 45L)

        assertEquals(420L, atL1)
        assertTrue(atL5 < atL1)
        assertTrue(atL10 < atL5)
        assertTrue(atL50 <= atL10)
        assertTrue("Must never fall below floor", atL50 >= 45L)
    }

    @Test
    fun asymptoticApproachIncreasesMonotonicallyWithoutExceedingCeiling() {
        val atL1 = DifficultyCurves.asymptoticApproach(1.0f, start = 0.20f, ceiling = 0.90f)
        val atL6 = DifficultyCurves.asymptoticApproach(6.0f, start = 0.20f, ceiling = 0.90f)
        val atL20 = DifficultyCurves.asymptoticApproach(20.0f, start = 0.20f, ceiling = 0.90f)

        assertEquals(0.20f, atL1, 0.001f)
        assertTrue(atL6 > atL1)
        assertTrue(atL20 > atL6)
        assertTrue(atL20 <= 0.90f)
    }

    @Test
    fun inactivityDecayRespectsGracePeriodAndCap() {
        val dayMs = 86_400_000L
        val now = 100L * dayMs
        // Within 7-day grace period -> no decay
        assertEquals(6.0f, DifficultyCurves.computeInactivityDecay(6.0f, now - 5L * dayMs, now), 0.001f)
        // 17 days inactive -> 10 days past grace * 0.08 = 0.80 decay -> 5.2
        assertEquals(5.2f, DifficultyCurves.computeInactivityDecay(6.0f, now - 17L * dayMs, now), 0.01f)
        // 60 days inactive -> capped at -1.5 decay -> 4.5
        assertEquals(4.5f, DifficultyCurves.computeInactivityDecay(6.0f, now - 60L * dayMs, now), 0.01f)
        // Floor at 1.0
        assertEquals(1.0f, DifficultyCurves.computeInactivityDecay(1.4f, now - 60L * dayMs, now), 0.001f)
    }

    @Test
    fun bandedIntAndTierFormattingHandleMasteryLevels() {
        val gridThresholds = floatArrayOf(2.5f, 5.5f, 9.0f)
        val gridValues = intArrayOf(3, 4, 5, 6)
        assertEquals(3, DifficultyCurves.bandedInt(1.0f, gridThresholds, gridValues))
        assertEquals(4, DifficultyCurves.bandedInt(3.0f, gridThresholds, gridValues))
        assertEquals(5, DifficultyCurves.bandedInt(7.0f, gridThresholds, gridValues))
        assertEquals(6, DifficultyCurves.bandedInt(14.0f, gridThresholds, gridValues))

        assertEquals("T1", DifficultyCurves.formatTierBadge(1.2f))
        assertEquals("T10", DifficultyCurves.formatTierBadge(10.8f))
        assertEquals("M11", DifficultyCurves.formatTierBadge(11.0f))
        assertEquals("Mastery 12", DifficultyCurves.formatTierLong(12))
    }
}
