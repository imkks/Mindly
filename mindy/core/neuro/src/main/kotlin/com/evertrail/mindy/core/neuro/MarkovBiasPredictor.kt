package com.evertrail.mindy.core.neuro

import kotlin.math.abs
import kotlin.math.roundToInt

data class BiasInsight(
    val title: String,
    val detail: String,
    val severityPercent: Int,
)

/**
 * 100% local, multi-order Markov chain (orders 1-3) + Win-Stay/Lose-Shift + anti-streak predictor
 * powering Mindy's signature Bias Mirror duel.
 *
 * Player choices are binary: 0 (Left) or 1 (Right).
 */
class MarkovBiasPredictor(
    private val maxOrder: Int = 3,
) {
    private val history = mutableListOf<Int>()
    private val wasCaughtHistory = mutableListOf<Boolean>()
    private val responseTimesMs = mutableListOf<Long>()

    // Transition counts keyed by context string (e.g. "01" -> [countLeft, countRight])
    private val markovTables = Array(maxOrder) { mutableMapOf<String, IntArray>() }

    private var leftTotal = 0
    private var rightTotal = 0

    // Win-Stay / Lose-Shift counters (from player's perspective: win = evaded AI)
    private var winStayCount = 0
    private var winOpportunityCount = 0
    private var loseShiftCount = 0
    private var loseOpportunityCount = 0

    // Anti-streak counters (after 2 identical choices in a row, how often did player switch?)
    private var switchAfterDoubleCount = 0
    private var doubleStreakOpportunities = 0

    // Alternation counters (did player switch from previous tap?)
    private var totalAlternations = 0

    var totalRounds: Int = 0
        private set

    var aiCorrectPredictions: Int = 0
        private set

    val aiCatchRate: Float
        get() = if (totalRounds == 0) 0f else aiCorrectPredictions.toFloat() / totalRounds.toFloat()

    val playerEvasionRate: Float
        get() = 1f - aiCatchRate

    /**
     * Predicts the player's next choice (0 or 1) using weighted higher-order Markov transitions,
     * falling back to Win-Stay/Lose-Shift and frequency imbalance.
     * Also returns a confidence score in [0.5f, 0.99f].
     */
    fun predictNextWithConfidence(orderOverride: Int = maxOrder): Pair<Int, Float> {
        if (history.size < 2) {
            return if (leftTotal > rightTotal) 0 to 0.52f else 1 to 0.52f
        }

        val activeOrder = orderOverride.coerceIn(1, maxOrder)
        var scoreRight = 0.0
        var totalWeight = 0.0

        // Multi-order Markov voting (higher order gets stronger weight when supported by data)
        for (order in 1..activeOrder) {
            if (history.size >= order) {
                val ctx = history.takeLast(order).joinToString("")
                val counts = markovTables[order - 1][ctx]
                if (counts != null) {
                    val sum = counts[0] + counts[1]
                    if (sum >= 1) {
                        val probRight = (counts[1] + 0.5) / (sum + 1.0)
                        val orderWeight = order * order * (sum.coerceAtMost(6).toDouble())
                        scoreRight += probRight * orderWeight
                        totalWeight += orderWeight
                    }
                }
            }
        }

        // Win-Stay / Lose-Shift meta-signal
        val lastChoice = history.last()
        val lastWasCaught = wasCaughtHistory.lastOrNull() ?: false
        if (!lastWasCaught && winOpportunityCount >= 3) {
            val stayProb = winStayCount.toDouble() / winOpportunityCount
            val predRight = if (lastChoice == 1) stayProb else 1.0 - stayProb
            val w = 2.2 * abs(stayProb - 0.5) * 2.0
            scoreRight += predRight * w
            totalWeight += w
        } else if (lastWasCaught && loseOpportunityCount >= 3) {
            val shiftProb = loseShiftCount.toDouble() / loseOpportunityCount
            val predRight = if (lastChoice == 1) 1.0 - shiftProb else shiftProb
            val w = 2.5 * abs(shiftProb - 0.5) * 2.0
            scoreRight += predRight * w
            totalWeight += w
        }

        if (totalWeight <= 0.0) {
            val probRight = (rightTotal + 0.5) / (leftTotal + rightTotal + 1.0)
            val pick = if (probRight >= 0.5) 1 else 0
            return pick to abs(probRight - 0.5).toFloat().plus(0.5f).coerceIn(0.5f, 0.99f)
        }

        val finalProbRight = (scoreRight / totalWeight).coerceIn(0.01, 0.99)
        val prediction = if (finalProbRight >= 0.5) 1 else 0
        val confidence = (0.5 + abs(finalProbRight - 0.5)).toFloat().coerceIn(0.5f, 0.99f)
        return prediction to confidence
    }

    /**
     * Records the actual player choice alongside the AI's prediction for that round.
     * Returns true if the player successfully EVADED the AI.
     */
    fun recordRound(playerChoice: Int, aiPrediction: Int, reactionTimeMs: Long = 0L): Boolean {
        val normalizedChoice = if (playerChoice == 0) 0 else 1
        val aiCaught = normalizedChoice == aiPrediction
        totalRounds++
        if (aiCaught) aiCorrectPredictions++

        // Update transition tables using context BEFORE adding current choice
        for (order in 1..maxOrder) {
            if (history.size >= order) {
                val ctx = history.takeLast(order).joinToString("")
                val counts = markovTables[order - 1].getOrPut(ctx) { IntArray(2) }
                counts[normalizedChoice]++
            }
        }

        // Update behavioral bias trackers
        if (history.isNotEmpty() && wasCaughtHistory.isNotEmpty()) {
            val prevChoice = history.last()
            val prevWasCaught = wasCaughtHistory.last()
            val switched = normalizedChoice != prevChoice
            if (switched) totalAlternations++

            if (prevWasCaught) {
                loseOpportunityCount++
                if (switched) loseShiftCount++
            } else {
                winOpportunityCount++
                if (!switched) winStayCount++
            }
        }

        if (history.size >= 2) {
            val prev1 = history[history.size - 1]
            val prev2 = history[history.size - 2]
            if (prev1 == prev2) {
                doubleStreakOpportunities++
                if (normalizedChoice != prev1) switchAfterDoubleCount++
            }
        }

        if (normalizedChoice == 0) leftTotal++ else rightTotal++
        history.add(normalizedChoice)
        wasCaughtHistory.add(aiCaught)
        if (reactionTimeMs > 0L) responseTimesMs.add(reactionTimeMs)

        return !aiCaught
    }

    fun generateBiasReport(): List<BiasInsight> {
        val insights = mutableListOf<BiasInsight>()

        if (loseOpportunityCount >= 3) {
            val shiftPct = ((loseShiftCount.toFloat() / loseOpportunityCount) * 100f).roundToInt()
            if (shiftPct >= 68) {
                insights.add(
                    BiasInsight(
                        title = "Lose-Shift Reflex",
                        detail = "You switched sides $shiftPct% of the time right after being caught.",
                        severityPercent = shiftPct,
                    )
                )
            }
        }

        if (winOpportunityCount >= 3) {
            val stayPct = ((winStayCount.toFloat() / winOpportunityCount) * 100f).roundToInt()
            if (stayPct >= 68) {
                insights.add(
                    BiasInsight(
                        title = "Win-Stay Habit",
                        detail = "You repeated the same side $stayPct% of the time after evading.",
                        severityPercent = stayPct,
                    )
                )
            }
        }

        if (doubleStreakOpportunities >= 3) {
            val antiStreakPct = ((switchAfterDoubleCount.toFloat() / doubleStreakOpportunities) * 100f).roundToInt()
            if (antiStreakPct >= 72) {
                insights.add(
                    BiasInsight(
                        title = "Anti-Streak Bias",
                        detail = "After two identical taps, you forced a switch $antiStreakPct% of the time.",
                        severityPercent = antiStreakPct,
                    )
                )
            }
        }

        if (totalRounds >= 6) {
            val altPct = ((totalAlternations.toFloat() / (totalRounds - 1)) * 100f).roundToInt()
            if (altPct >= 68) {
                insights.add(
                    BiasInsight(
                        title = "Over-Alternation",
                        detail = "You alternated Left/Right $altPct% of trials — humans assume randomness zig-zags.",
                        severityPercent = altPct,
                    )
                )
            } else if (altPct <= 32) {
                insights.add(
                    BiasInsight(
                        title = "Side Anchoring",
                        detail = "You repeated the same side ${100 - altPct}% of trials, making streaks easy to read.",
                        severityPercent = 100 - altPct,
                    )
                )
            }

            val leftPct = ((leftTotal.toFloat() / totalRounds) * 100f).roundToInt()
            if (leftPct >= 66 || leftPct <= 34) {
                val favored = if (leftPct >= 66) "Left" else "Right"
                val favoredPct = if (leftPct >= 66) leftPct else 100 - leftPct
                insights.add(
                    BiasInsight(
                        title = "$favored-Side Skew",
                        detail = "You tapped $favored $favoredPct% of the match.",
                        severityPercent = favoredPct,
                    )
                )
            }
        }

        if (insights.isEmpty()) {
            insights.add(
                BiasInsight(
                    title = "High Strategic Entropy",
                    detail = "No strong predictable pattern emerged — nice unpredictable play.",
                    severityPercent = ((playerEvasionRate) * 100f).roundToInt().coerceIn(0, 100),
                )
            )
        }
        return insights.take(3)
    }

    fun reset() {
        history.clear()
        wasCaughtHistory.clear()
        responseTimesMs.clear()
        markovTables.forEach { it.clear() }
        leftTotal = 0
        rightTotal = 0
        winStayCount = 0
        winOpportunityCount = 0
        loseShiftCount = 0
        loseOpportunityCount = 0
        switchAfterDoubleCount = 0
        doubleStreakOpportunities = 0
        totalAlternations = 0
        totalRounds = 0
        aiCorrectPredictions = 0
    }
}
