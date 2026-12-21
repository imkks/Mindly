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

    @Test
    fun continuousStaircaseClimbsSmoothlyAndAppliesWarmup() {
        val staircase = AdaptiveStaircase.continuous(initialSkill = 4.0f, sessionsPlayed = 3, warmupTrials = 2)
        // Trial 0 warmup is -0.50 -> 3.5f
        assertEquals(3.5f, staircase.effectiveSkillLevel, 0.01f)
        staircase.recordTrial(true)
        // Trial 1 warmup is -0.25 -> (4.06 - 0.25) = 3.81f
        assertTrue(staircase.effectiveSkillLevel < staircase.skillLevel)
        staircase.recordTrial(true)
        // Trial 2+ warmup is complete
        assertEquals(staircase.skillLevel, staircase.effectiveSkillLevel, 0.001f)
    }

    @Test
    fun continuousStaircaseHoldsEquilibriumNear80PercentAccuracy() {
        val staircase = AdaptiveStaircase.continuous(initialSkill = 5.0f, sessionsPlayed = 5)
        // 4 correct + 1 incorrect repeated 4 times = 80% accuracy
        repeat(4) {
            repeat(4) { staircase.recordTrial(true) }
            staircase.recordTrial(false)
        }
        assertTrue(
            "Expected skillLevel near 5.0 at 80% accuracy, was ${staircase.skillLevel}",
            staircase.skillLevel in 4.5f..5.5f,
        )
    }

    @Test
    fun continuousStaircaseGatesSlowResponsesAndSupportsMasteryPastTen() {
        val fast = AdaptiveStaircase.continuous(initialSkill = 10.5f, sessionsPlayed = 10)
        val slow = AdaptiveStaircase.continuous(initialSkill = 10.5f, sessionsPlayed = 10)
        repeat(9) {
            fast.recordTrial(isCorrect = true, reactionTimeMs = 400L, targetRtMs = 700L)
            slow.recordTrial(isCorrect = true, reactionTimeMs = 1800L, targetRtMs = 700L)
        }
        assertTrue("Fast responses should climb further than slow ones", fast.skillLevel > slow.skillLevel)
        assertTrue("Should advance into Mastery 11+", fast.currentTier >= 11)
        assertTrue("Mastery level should be >= 1", fast.masteryLevel >= 1)
    }

    @Test
    fun displayAccuracyPercentReturns100BeforeFirstTrial() {
        val staircase = AdaptiveStaircase.continuous(initialSkill = 2.0f)
        assertEquals(0f, staircase.overallAccuracy, 0.001f)
        assertEquals(100, staircase.displayAccuracyPercent)
        staircase.recordTrial(false)
        assertEquals(0, staircase.displayAccuracyPercent)
        staircase.recordTrial(true)
        assertEquals(50, staircase.displayAccuracyPercent)
    }

    @Test
    fun continuousStaircaseCapsDownwardDropPerSession() {
        val staircase = AdaptiveStaircase.continuous(initialSkill = 6.0f, sessionsPlayed = 5)
        repeat(24) { staircase.recordTrial(false) }
        assertEquals(4.4f, staircase.skillLevel, 0.01f)
        assertEquals(4, staircase.currentTier)
    }

    @Test
    fun recordSessionResultHandlesSingleBoardAndCustomEquilibrium() {
        val biasUp = AdaptiveStaircase.continuous(initialSkill = 2.0f, sessionsPlayed = 5)
        biasUp.recordSessionResult(scoreRatio = 0.68f, targetEquilibrium = 0.52f, maxGain = 1.15f, maxLoss = 0.70f)
        assertTrue("68% evasion should climb above 2.0, was ${biasUp.skillLevel}", biasUp.skillLevel > 2.2f)

        val biasDown = AdaptiveStaircase.continuous(initialSkill = 4.0f, sessionsPlayed = 5)
        biasDown.recordSessionResult(scoreRatio = 0.35f, targetEquilibrium = 0.52f, maxGain = 1.15f, maxLoss = 0.70f)
        assertTrue("35% evasion should drop below 4.0, was ${biasDown.skillLevel}", biasDown.skillLevel < 3.8f)

        val singleBoardWin = AdaptiveStaircase.continuous(initialSkill = 5.0f, sessionsPlayed = 5)
        singleBoardWin.recordSessionResult(
            scoreRatio = 1.0f,
            targetEquilibrium = 0.86f,
            reactionTimeMs = 450L,
            targetRtMs = 500L,
            maxGain = 1.05f,
            maxLoss = 0.65f,
        )
        assertTrue("Perfect 1-board run should climb meaningfully, was ${singleBoardWin.skillLevel}", singleBoardWin.skillLevel >= 5.9f)
    }
}
