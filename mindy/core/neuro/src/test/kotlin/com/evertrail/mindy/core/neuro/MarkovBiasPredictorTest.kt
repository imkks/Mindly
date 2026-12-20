package com.evertrail.mindy.core.neuro

import org.junit.Assert.assertTrue
import org.junit.Test

class MarkovBiasPredictorTest {

    @Test
    fun exploitsStrictAlternatingPattern() {
        val predictor = MarkovBiasPredictor()
        // Feed strict 0, 1, 0, 1 alternating player behavior
        for (i in 0 until 20) {
            val (pred, _) = predictor.predictNextWithConfidence()
            val choice = i % 2
            predictor.recordRound(playerChoice = choice, aiPrediction = pred)
        }
        assertTrue(
            "AI should catch alternating player > 65% of the time, got ${predictor.aiCatchRate}",
            predictor.aiCatchRate > 0.65f
        )
        val report = predictor.generateBiasReport()
        assertTrue(
            "Expected Over-Alternation insight in $report",
            report.any { it.title.contains("Alternation", ignoreCase = true) }
        )
    }

    @Test
    fun detectsLeftSideSkew() {
        val predictor = MarkovBiasPredictor()
        for (i in 0 until 12) {
            val (pred, _) = predictor.predictNextWithConfidence()
            val choice = if (i % 5 == 0) 1 else 0 // 80%+ Left
            predictor.recordRound(playerChoice = choice, aiPrediction = pred)
        }
        val report = predictor.generateBiasReport()
        assertTrue(
            "Expected Left-Side Skew insight in $report",
            report.any { it.title.contains("Left-Side", ignoreCase = true) }
        )
    }
}
