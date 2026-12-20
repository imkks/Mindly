package com.evertrail.mindy.core.neuro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptiveStaircaseTest {

    @Test
    fun stepsUpAfterThreeConsecutiveCorrect() {
        val staircase = AdaptiveStaircase(initialTier = 2, minTier = 1, maxTier = 5, upThreshold = 3, downThreshold = 1)
        assertFalse(staircase.recordTrial(true))
        assertFalse(staircase.recordTrial(true))
        assertTrue(staircase.recordTrial(true))
        assertEquals(3, staircase.currentTier)
    }

    @Test
    fun stepsDownImmediatelyOnIncorrect() {
        val staircase = AdaptiveStaircase(initialTier = 4, minTier = 1, maxTier = 5, upThreshold = 3, downThreshold = 1)
        assertTrue(staircase.recordTrial(false))
        assertEquals(3, staircase.currentTier)
    }

    @Test
    fun respectsMinAndMaxBounds() {
        val staircase = AdaptiveStaircase(initialTier = 1, minTier = 1, maxTier = 2, upThreshold = 2, downThreshold = 1)
        assertFalse(staircase.recordTrial(false))
        assertEquals(1, staircase.currentTier)

        staircase.recordTrial(true)
        assertTrue(staircase.recordTrial(true))
        assertEquals(2, staircase.currentTier)

        staircase.recordTrial(true)
        assertFalse(staircase.recordTrial(true))
        assertEquals(2, staircase.currentTier)
        assertEquals(1f, staircase.difficultyFactor, 0.001f)
    }

    @Test
    fun tracksRollingAndOverallAccuracy() {
        val staircase = AdaptiveStaircase(initialTier = 1, rollingWindowSize = 4)
        staircase.recordTrial(true)
        staircase.recordTrial(false)
        staircase.recordTrial(true)
        staircase.recordTrial(true)
        assertEquals(0.75f, staircase.rollingAccuracy, 0.001f)
        assertEquals(0.75f, staircase.overallAccuracy, 0.001f)
    }

    @Test
    fun catalogContainsAllFiftyOneGames() {
        assertEquals(51, GameCatalog.allGames.size)
        assertEquals(6, GameCatalog.byCategory(CognitiveCategory.SPEED).size)
        assertEquals(13, GameCatalog.byCategory(CognitiveCategory.FOCUS).size)
        assertEquals(11, GameCatalog.byCategory(CognitiveCategory.MEMORY).size)
        assertEquals(10, GameCatalog.byCategory(CognitiveCategory.FLEXIBILITY).size)
        assertEquals(11, GameCatalog.byCategory(CognitiveCategory.LOGIC).size)
        assertEquals(15, GameCatalog.waveOneGames().size)
        assertEquals(5, GameCatalog.coreStarterGames().size)
    }
}
