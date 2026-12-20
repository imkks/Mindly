package com.evertrail.mindy.core.neuro

/**
 * Psychophysical 2-up / 1-down (or N-up / 1-down) adaptive staircase targeting ~78-82% accuracy
 * to hold players in their Zone of Proximal Development.
 */
class AdaptiveStaircase(
    initialTier: Int = 1,
    val minTier: Int = 1,
    val maxTier: Int = 10,
    private val upThreshold: Int = 3,
    private val downThreshold: Int = 1,
    private val rollingWindowSize: Int = 12,
) {
    var currentTier: Int = initialTier.coerceIn(minTier, maxTier)
        private set

    private var consecutiveCorrect = 0
    private var consecutiveIncorrect = 0
    private val recentResults = ArrayDeque<Boolean>(rollingWindowSize)

    var totalCorrect: Int = 0
        private set

    var totalTrials: Int = 0
        private set

    /** Normalized difficulty factor in [0f, 1f] based on current tier. */
    val difficultyFactor: Float
        get() = if (maxTier == minTier) 0f
        else ((currentTier - minTier).toFloat() / (maxTier - minTier).toFloat()).coerceIn(0f, 1f)

    val rollingAccuracy: Float
        get() = if (recentResults.isEmpty()) 0f
        else recentResults.count { it }.toFloat() / recentResults.size.toFloat()

    val overallAccuracy: Float
        get() = if (totalTrials == 0) 0f else totalCorrect.toFloat() / totalTrials.toFloat()

    /**
     * Records a single trial outcome and adjusts [currentTier] if a staircase threshold is met.
     * Returns true if the tier changed.
     */
    fun recordTrial(isCorrect: Boolean): Boolean {
        totalTrials++
        if (isCorrect) totalCorrect++

        if (recentResults.size >= rollingWindowSize) {
            recentResults.removeFirst()
        }
        recentResults.addLast(isCorrect)

        val previousTier = currentTier
        if (isCorrect) {
            consecutiveCorrect++
            consecutiveIncorrect = 0
            if (consecutiveCorrect >= upThreshold) {
                if (currentTier < maxTier) currentTier++
                consecutiveCorrect = 0
            }
        } else {
            consecutiveIncorrect++
            consecutiveCorrect = 0
            if (consecutiveIncorrect >= downThreshold) {
                if (currentTier > minTier) currentTier--
                consecutiveIncorrect = 0
            }
        }
        return currentTier != previousTier
    }
}
