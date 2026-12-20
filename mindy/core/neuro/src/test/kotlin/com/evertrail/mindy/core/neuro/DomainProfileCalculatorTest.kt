package com.evertrail.mindy.core.neuro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class DomainProfileCalculatorTest {

    private val zone = ZoneId.of("UTC")

    private fun epochFor(year: Int, month: Int, day: Int, hour: Int = 10): Long =
        LocalDate.of(year, month, day).atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    @Test
    fun `empty sessions reports pending baseline across all 5 domains`() {
        val summary = DomainProfileCalculator.compute(
            sessions = emptyList(),
            savedTiers = emptyMap(),
            nowMs = epochFor(2026, 12, 19),
            zoneId = zone,
        )
        assertEquals(0, summary.totalSessions)
        assertEquals(0, summary.currentStreakDays)
        assertEquals(0, summary.exploredGamesCount)
        assertEquals(5, summary.domains.size)
        summary.domains.forEach { d ->
            assertNull(d.score0To100)
            assertFalse(d.isCalibrated)
            assertEquals(0, d.calibrationProgress)
        }
        assertEquals(51, GameCatalog.allGames.size)
        assertEquals(5, GameCatalog.coreStarterGames().size)
    }

    @Test
    fun `calibrating threshold locks at 5 sessions and streaks count consecutive days`() {
        val sessions = listOf(
            // 3 Speed sessions across consecutive days (calibrating 3/5)
            SessionRecord(GameId.SIGNAL_SWEEP, 0.82f, 340L, 2, epochFor(2026, 12, 17)),
            SessionRecord(GameId.SIGNAL_SWEEP, 0.85f, 320L, 3, epochFor(2026, 12, 18)),
            SessionRecord(GameId.PERIPHERAL_PULSE, 0.80f, 310L, 3, epochFor(2026, 12, 19)),
            // 5 Focus sessions (calibrated)
            SessionRecord(GameId.FOCUS_GRID, 0.88f, 410L, 2, epochFor(2026, 12, 19, 9)),
            SessionRecord(GameId.FOCUS_GRID, 0.84f, 390L, 3, epochFor(2026, 12, 19, 10)),
            SessionRecord(GameId.INHIBIT_GATE, 0.80f, 370L, 3, epochFor(2026, 12, 19, 11)),
            SessionRecord(GameId.DUAL_ATTENTION, 0.82f, 360L, 3, epochFor(2026, 12, 19, 12)),
            SessionRecord(GameId.FOCUS_GRID, 0.86f, 350L, 4, epochFor(2026, 12, 19, 13)),
        )
        val summary = DomainProfileCalculator.compute(
            sessions = sessions,
            savedTiers = mapOf(GameId.FOCUS_GRID to 4),
            nowMs = epochFor(2026, 12, 19, 15),
            zoneId = zone,
        )
        val speed = summary.domainFor(CognitiveCategory.SPEED)
        val focus = summary.domainFor(CognitiveCategory.FOCUS)
        assertFalse(speed.isCalibrated)
        assertEquals(3, speed.calibrationProgress)
        assertNotNull(speed.score0To100)

        assertTrue(focus.isCalibrated)
        assertEquals(5, focus.calibrationProgress)
        assertEquals(4, focus.currentTier)

        assertEquals(3, summary.currentStreakDays)
        assertEquals(3, summary.longestStreakDays)
        assertEquals(8, summary.totalSessions)
        assertEquals(5, summary.exploredGamesCount)
        assertEquals(310L, summary.records.fastestCalibratedRtMs)
        assertEquals(88, summary.records.bestAccuracyPercent)
        assertEquals(7, summary.weekDays.size)
        assertEquals(6, summary.weekDays.first { it.isToday }.sessionsCount)
        assertEquals(7, summary.rtTrendLast7.size)
        assertTrue(summary.rtTrendLast7.first().label == "S1")
    }
}
