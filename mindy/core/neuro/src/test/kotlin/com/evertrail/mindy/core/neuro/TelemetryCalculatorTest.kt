package com.evertrail.mindy.core.neuro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TelemetryCalculatorTest {

    @Test
    fun consistentReactionTimesYieldHighFocusStability() {
        val steady = List(10) { TrialEvent(isCorrect = true, reactionTimeMs = 400L + (it % 2) * 10L) }
        val erratic = listOf(220L, 950L, 250L, 1200L, 300L, 1100L, 280L, 900L).map {
            TrialEvent(isCorrect = true, reactionTimeMs = it)
        }
        val steadyScore = TelemetryCalculator.computeFocusStability(steady)
        val erraticScore = TelemetryCalculator.computeFocusStability(erratic)
        assertNotNull(steadyScore)
        assertNotNull(erraticScore)
        assertTrue("Expected steady ($steadyScore) > erratic ($erraticScore)", steadyScore!! > erraticScore!!)
    }

    @Test
    fun computesSwitchCostProperly() {
        val trials = listOf(
            TrialEvent(isCorrect = true, reactionTimeMs = 500L, isSwitchTrial = false),
            TrialEvent(isCorrect = true, reactionTimeMs = 520L, isSwitchTrial = false),
            TrialEvent(isCorrect = true, reactionTimeMs = 700L, isSwitchTrial = true),
            TrialEvent(isCorrect = true, reactionTimeMs = 720L, isSwitchTrial = true),
        )
        assertEquals(200, TelemetryCalculator.computeSwitchCostMs(trials))
    }

    @Test
    fun computesSsrtEstimate() {
        val trials = listOf(
            TrialEvent(isCorrect = true, reactionTimeMs = 500L, isStopTrial = false),
            TrialEvent(isCorrect = true, reactionTimeMs = 520L, isStopTrial = false),
            TrialEvent(isCorrect = true, reactionTimeMs = 480L, isStopTrial = false),
            TrialEvent(isCorrect = true, reactionTimeMs = 500L, isStopTrial = false),
            TrialEvent(isCorrect = true, reactionTimeMs = 0L, isStopTrial = true, stopSignalDelayMs = 240L),
            TrialEvent(isCorrect = false, reactionTimeMs = 420L, isStopTrial = true, stopSignalDelayMs = 260L),
        )
        assertEquals(250, TelemetryCalculator.computeSsrtMs(trials))
    }

    @Test
    fun returnsNullWithInsufficientTrials() {
        assertNull(TelemetryCalculator.computeFocusStability(listOf(TrialEvent(true, 400L))))
        assertNull(TelemetryCalculator.computeSwitchCostMs(listOf(TrialEvent(true, 400L, isSwitchTrial = true))))
        assertNull(TelemetryCalculator.computeSsrtMs(emptyList()))
    }

    @Test
    fun computeSnapshotCoversWaveTwoThroughFourGames() {
        val sessions = listOf(
            GameId.COLOR_INTERFERENCE to listOf(
                TrialEvent(isCorrect = true, reactionTimeMs = 450L, isSwitchTrial = false),
                TrialEvent(isCorrect = true, reactionTimeMs = 470L, isSwitchTrial = false),
                TrialEvent(isCorrect = true, reactionTimeMs = 640L, isSwitchTrial = true),
                TrialEvent(isCorrect = true, reactionTimeMs = 660L, isSwitchTrial = true),
            ),
            GameId.BIG_BET to listOf(
                TrialEvent(isCorrect = true, reactionTimeMs = 700L),
                TrialEvent(isCorrect = true, reactionTimeMs = 680L),
                TrialEvent(isCorrect = false, reactionTimeMs = 600L),
            ),
            GameId.ROOM_RECALL_3D to listOf(
                TrialEvent(isCorrect = true, reactionTimeMs = 900L, difficultyTier = 4),
            ),
        )
        val snapshot = TelemetryCalculator.computeSnapshot(sessions)
        assertEquals(190, snapshot.switchAgilityMs)
        assertEquals(4f, snapshot.workingSpanLevel)
        assertEquals(67, snapshot.biasResistanceScore)
        assertNotNull(snapshot.focusStabilityScore)
    }
}
