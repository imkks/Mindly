package com.evertrail.mindy.core.neuro

import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Psychophysical adaptive staircase targeting ~78–82% accuracy (Zone of Proximal Development).
 *
 * Supports two modes:
 * 1. Continuous skill mode ([AdaptiveStaircase.continuous]): smooth floating-point [skillLevel]
 *    starting at 1.0f with no hard upper cap (Mastery 11+), speed-accuracy gating, gentle
 *    session warmup on the first 2 trials, and smooth fractional up/down steps.
 * 2. Classic discrete N-up / 1-down mode (default constructor): backwards-compatible integer
 *    tier stepping for existing tests and bounded callers.
 */
class AdaptiveStaircase(
    initialTier: Int = 1,
    val minTier: Int = 1,
    val maxTier: Int = 10,
    private val upThreshold: Int = 3,
    private val downThreshold: Int = 1,
    private val rollingWindowSize: Int = 12,
    initialSkill: Float = initialTier.toFloat(),
    val isContinuous: Boolean = false,
    private val sessionsPlayed: Int = 0,
    private val warmupTrials: Int = 2,
    var customStateFloat: Float? = null,
) {
    val startSkillLevel: Float = if (isContinuous) {
        initialSkill.coerceAtLeast(minTier.toFloat())
    } else {
        initialTier.coerceIn(minTier, maxTier).toFloat()
    }

    /** Continuous floating-point skill rating (1.0f .. ∞ in continuous mode). */
    var skillLevel: Float = startSkillLevel
        private set

    /** Integer tier floor of [skillLevel]. */
    var currentTier: Int = if (isContinuous) {
        floor(skillLevel).toInt().coerceAtLeast(minTier)
    } else {
        initialTier.coerceIn(minTier, maxTier)
    }
        private set

    /** Fractional progress within the current integer tier, in [0f, 1f). */
    val tierProgress: Float
        get() = (skillLevel - floor(skillLevel)).coerceIn(0f, 0.999f)

    /** Mastery tiers earned beyond Tier 10 (0 while in Tiers 1..10). */
    val masteryLevel: Int
        get() = (currentTier - 10).coerceAtLeast(0)

    /**
     * Skill level used for generating the NEXT trial's stimulus.
     * In continuous mode, applies a brief gentle warm-up offset on the first 2 trials of a
     * session (-0.50 on trial 1, -0.25 on trial 2) so players settle into rhythm before
     * hitting their frontier.
     */
    val effectiveSkillLevel: Float
        get() {
            if (!isContinuous || warmupTrials <= 0 || totalTrials >= warmupTrials) {
                return skillLevel
            }
            val remainingFrac = (warmupTrials - totalTrials).toFloat() / warmupTrials.toFloat()
            val warmupOffset = 0.50f * remainingFrac
            return (skillLevel - warmupOffset).coerceAtLeast(minTier.toFloat())
        }

    private var consecutiveCorrect = 0
    private var consecutiveIncorrect = 0
    private val recentResults = ArrayDeque<Boolean>(rollingWindowSize)

    var totalCorrect: Int = 0
        private set

    var totalTrials: Int = 0
        private set

    /** Normalized difficulty factor in [0f, 1f] across Tiers 1..10 (uses [effectiveSkillLevel]). */
    val difficultyFactor: Float
        get() = if (isContinuous) {
            DifficultyCurves.normalizedTier(effectiveSkillLevel)
        } else if (maxTier == minTier) {
            0f
        } else {
            ((currentTier - minTier).toFloat() / (maxTier - minTier).toFloat()).coerceIn(0f, 1f)
        }

    val rollingAccuracy: Float
        get() = if (recentResults.isEmpty()) 0f
        else recentResults.count { it }.toFloat() / recentResults.size.toFloat()

    val overallAccuracy: Float
        get() = if (totalTrials == 0) 0f else totalCorrect.toFloat() / totalTrials.toFloat()

    /** Display-safe accuracy percent that shows 100% before the first scored trial. */
    val displayAccuracyPercent: Int
        get() = if (totalTrials == 0) 100 else (overallAccuracy * 100f).roundToInt()

    /**
     * Records a single trial outcome (discrete or continuous) and updates [skillLevel] / [currentTier].
     * Returns true if the integer [currentTier] changed.
     */
    fun recordTrial(isCorrect: Boolean): Boolean =
        recordTrial(isCorrect = isCorrect, reactionTimeMs = null, targetRtMs = null, weight = 1.0f)

    /**
     * Records a trial with optional reaction-time gating and round weighting.
     *
     * @param isCorrect Whether the trial or round was answered accurately.
     * @param reactionTimeMs Normalized response time in ms, if measured.
     * @param targetRtMs Expected fluent response time in ms; slow-but-correct responses
     *   (`reactionTimeMs > targetRtMs * 1.35`) still preserve accuracy streak but climb more gently.
     * @param weight Multiplier for multi-step round games (e.g. 1.4f for 6-round games, 2.0f for 2-board games).
     * @return true if the integer [currentTier] changed.
     */
    fun recordTrial(
        isCorrect: Boolean,
        reactionTimeMs: Long? = null,
        targetRtMs: Long? = null,
        weight: Float = 1.0f,
    ): Boolean {
        totalTrials++
        if (isCorrect) totalCorrect++

        if (recentResults.size >= rollingWindowSize) {
            recentResults.removeFirst()
        }
        recentResults.addLast(isCorrect)

        return if (isContinuous) {
            recordContinuous(isCorrect, reactionTimeMs, targetRtMs, weight.coerceIn(0.25f, 3.0f))
        } else {
            recordDiscrete(isCorrect)
        }
    }

    private fun recordDiscrete(isCorrect: Boolean): Boolean {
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
        skillLevel = currentTier.toFloat()
        return currentTier != previousTier
    }

    private fun recordContinuous(
        isCorrect: Boolean,
        reactionTimeMs: Long?,
        targetRtMs: Long?,
        weight: Float,
    ): Boolean {
        val previousTier = currentTier
        val maxGainThisSession = 2.6f
        val maxDropThisSession = 1.6f
        val maxSkillCap = if (maxTier == Int.MAX_VALUE) {
            startSkillLevel + maxGainThisSession
        } else {
            minOf(maxTier.toFloat() + 0.99f, startSkillLevel + maxGainThisSession)
        }
        val minSkillFloor = maxOf(minTier.toFloat(), startSkillLevel - maxDropThisSession)

        val masteryDamping = if (skillLevel > 10f) {
            1f / (1f + 0.14f * (skillLevel - 10f))
        } else {
            1f
        }

        if (isCorrect) {
            consecutiveCorrect++
            consecutiveIncorrect = 0

            val isSlow = reactionTimeMs != null && targetRtMs != null &&
                reactionTimeMs > 0L && targetRtMs > 0L &&
                reactionTimeMs > (targetRtMs * 1.35f).toLong()

            val isFast = reactionTimeMs != null && targetRtMs != null &&
                reactionTimeMs in 1L..(targetRtMs * 0.85f).toLong()

            var delta = if (isSlow) 0.025f else 0.06f
            if (!isSlow && consecutiveCorrect % upThreshold == 0) {
                delta += 0.06f
            }
            if (isFast) {
                delta *= 1.15f
            }

            // Cold-start calibration boost: helps experienced players move cleanly out of Level 1–2
            // during their first 2 sessions if they ace 3+ trials in a row without hesitation.
            if (!isSlow && sessionsPlayed < 2 && skillLevel < 3.0f && consecutiveCorrect >= 3) {
                delta *= 1.35f
            }

            // Stabilize slightly when rolling accuracy is already right inside the 75–85% sweet spot
            if (recentResults.size >= 6 && rollingAccuracy in 0.75f..0.85f && consecutiveCorrect < upThreshold) {
                delta *= 0.80f
            }

            skillLevel = (skillLevel + delta * weight * masteryDamping)
                .coerceIn(minTier.toFloat(), maxSkillCap)
        } else {
            consecutiveIncorrect++
            consecutiveCorrect = 0

            // Equilibrium at ~80% accuracy: 4 correct (+0.30) balanced by 1 miss (-0.30).
            var downStep = 0.30f
            // Faster relief if the player is visibly struggling (< 60% rolling accuracy)
            if (recentResults.size >= 4 && rollingAccuracy < 0.60f) {
                downStep = 0.38f
            }
            if (consecutiveIncorrect >= 2) {
                downStep += 0.06f
            }
            // Gently protect Mastery players from sharp drops on a single slip
            if (skillLevel > 10f) {
                downStep *= 0.85f
            }

            skillLevel = (skillLevel - downStep * weight)
                .coerceAtLeast(minSkillFloor)
        }

        currentTier = floor(skillLevel).toInt().coerceAtLeast(minTier)
        return currentTier != previousTier
    }

    /**
     * Records a holistic session or board outcome for 1–2 board games or probabilistic games
     * (e.g. Velocity Grid, Focus Grid, Bias Mirror) where trial-by-trial 3-up/1-down stepping
     * either under-climbs or has the wrong equilibrium.
     */
    fun recordSessionResult(
        scoreRatio: Float,
        targetEquilibrium: Float = 0.80f,
        reactionTimeMs: Long? = null,
        targetRtMs: Long? = null,
        maxGain: Float = 1.10f,
        maxLoss: Float = 0.70f,
    ): Boolean {
        val previousTier = currentTier
        val clampedScore = scoreRatio.coerceIn(0f, 1f)
        val clampedTarget = targetEquilibrium.coerceIn(0.1f, 0.95f)
        val diff = clampedScore - clampedTarget

        val maxGainThisSession = 2.6f
        val maxDropThisSession = 1.6f
        val maxSkillCap = if (maxTier == Int.MAX_VALUE) {
            startSkillLevel + maxGainThisSession
        } else {
            minOf(maxTier.toFloat() + 0.99f, startSkillLevel + maxGainThisSession)
        }
        val minSkillFloor = maxOf(minTier.toFloat(), startSkillLevel - maxDropThisSession)

        val masteryDamping = if (skillLevel > 10f) {
            1f / (1f + 0.14f * (skillLevel - 10f))
        } else {
            1f
        }

        val isSlow = reactionTimeMs != null && targetRtMs != null &&
            reactionTimeMs > 0L && targetRtMs > 0L &&
            reactionTimeMs > (targetRtMs * 1.35f).toLong()
        val isFast = reactionTimeMs != null && targetRtMs != null &&
            reactionTimeMs in 1L..(targetRtMs * 0.85f).toLong()

        val delta = if (diff >= 0f) {
            val frac = (diff / (1f - clampedTarget)).coerceIn(0f, 1f)
            var gain = frac * maxGain
            if (isSlow) {
                gain *= 0.45f
            } else if (isFast) {
                gain *= 1.15f
            }
            if (!isSlow && sessionsPlayed < 2 && skillLevel < 3.0f) {
                gain *= 1.25f
            }
            gain * masteryDamping
        } else {
            val frac = (-diff / clampedTarget).coerceIn(0f, 1f)
            var loss = frac * maxLoss
            if (skillLevel > 10f) {
                loss *= 0.85f
            }
            -loss
        }

        skillLevel = (skillLevel + delta).coerceIn(minSkillFloor, maxSkillCap)
        currentTier = floor(skillLevel).toInt().coerceAtLeast(minTier)
        return currentTier != previousTier
    }

    companion object {
        /**
         * Creates the standard continuous uncapped staircase used during gameplay sessions.
         */
        fun continuous(
            initialSkill: Float = 1.0f,
            sessionsPlayed: Int = 0,
            warmupTrials: Int = 2,
            customStateFloat: Float? = null,
        ): AdaptiveStaircase = AdaptiveStaircase(
            initialTier = floor(initialSkill.coerceAtLeast(1.0f)).toInt().coerceAtLeast(1),
            minTier = 1,
            maxTier = Int.MAX_VALUE,
            upThreshold = 3,
            downThreshold = 1,
            rollingWindowSize = 12,
            initialSkill = initialSkill.coerceAtLeast(1.0f),
            isContinuous = true,
            sessionsPlayed = sessionsPlayed,
            warmupTrials = warmupTrials,
            customStateFloat = customStateFloat,
        )
    }
}
