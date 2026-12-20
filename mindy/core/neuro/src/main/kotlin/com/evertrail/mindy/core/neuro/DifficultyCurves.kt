package com.evertrail.mindy.core.neuro

import java.util.Locale
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Shared monotonic parameter curves mapping continuous [skillLevel] (1.0f .. ∞)
 * to safe, human-playable difficulty parameters:
 * - Level 1.0: gentle onboarding baseline
 * - Levels 2.0..10.0: core Zone-of-Proximal-Development progression
 * - Levels 10.0+: asymptotic endless Mastery tightening (never hits 0 or impossible bounds)
 */
object DifficultyCurves {

    private const val DAY_MS = 86_400_000L
    private const val INACTIVITY_GRACE_DAYS = 7f
    private const val DECAY_PER_DAY = 0.08f
    private const val MAX_DECAY = 1.5f

    /** Normalized linear progress in [0f, 1f] across Tiers 1..10. */
    fun normalizedTier(skillLevel: Float): Float =
        ((skillLevel - 1f) / 9f).coerceIn(0f, 1f)

    /** Smoothly interpolates between [atL1] and [atL10] across Tiers 1..10. */
    fun lerp(skillLevel: Float, atL1: Float, atL10: Float): Float {
        val t = normalizedTier(skillLevel)
        return atL1 + (atL10 - atL1) * t
    }

    /** Smoothly interpolates Long values between [atL1] and [atL10] across Tiers 1..10. */
    fun lerpLong(skillLevel: Float, atL1: Long, atL10: Long): Long {
        val t = normalizedTier(skillLevel)
        return (atL1 + (atL10 - atL1) * t).roundToLong()
    }

    /** Smoothly interpolates Int values between [atL1] and [atL10] across Tiers 1..10. */
    fun lerpInt(skillLevel: Float, atL1: Int, atL10: Int): Int {
        val t = normalizedTier(skillLevel)
        return (atL1 + (atL10 - atL1) * t).roundToInt()
    }

    /**
     * Exponentially shrinks a duration (e.g. exposure time, response deadline, study window)
     * from [startMs] at Level 1.0 toward [floorMs] asymptotically so Level 10+ continues
     * tightening safely without ever reaching 0 or unplayable speeds.
     */
    fun asymptoticDecayMs(
        skillLevel: Float,
        startMs: Long,
        floorMs: Long,
        halfLifeLevels: Float = 5.5f,
    ): Long {
        val delta = (skillLevel - 1f).coerceAtLeast(0f)
        val factor = 0.5.pow((delta / halfLifeLevels.coerceAtLeast(0.5f)).toDouble())
        val raw = floorMs + ((startMs - floorMs) * factor).roundToLong()
        val low = minOf(startMs, floorMs)
        val high = maxOf(startMs, floorMs)
        return raw.coerceIn(low, high)
    }

    /**
     * Exponentially approaches [ceiling] from [start] at Level 1.0, allowing endless
     * refinement above Level 10 without ever exceeding [ceiling].
     */
    fun asymptoticApproach(
        skillLevel: Float,
        start: Float,
        ceiling: Float,
        halfLifeLevels: Float = 6.0f,
    ): Float {
        val delta = (skillLevel - 1f).coerceAtLeast(0f)
        val factor = 0.5.pow((delta / halfLifeLevels.coerceAtLeast(0.5f)).toDouble()).toFloat()
        val raw = ceiling - (ceiling - start) * factor
        val low = minOf(start, ceiling)
        val high = maxOf(start, ceiling)
        return raw.coerceIn(low, high)
    }

    /**
     * Maps continuous [skillLevel] to discrete structural bands (e.g. grid size, N-Back level).
     * [values] must have size `thresholds.size + 1`.
     */
    fun bandedInt(skillLevel: Float, thresholds: FloatArray, values: IntArray): Int {
        require(values.size == thresholds.size + 1) {
            "values size (${values.size}) must equal thresholds size + 1 (${thresholds.size + 1})"
        }
        for (i in thresholds.indices) {
            if (skillLevel < thresholds[i]) return values[i]
        }
        return values.last()
    }

    /**
     * Gently eases a returning player's starting skill after 7+ inactive days so coming back
     * feels comfortable rather than punishing. Never decays below 1.0f.
     */
    fun computeInactivityDecay(
        savedSkill: Float,
        lastUpdatedMs: Long,
        nowMs: Long = System.currentTimeMillis(),
    ): Float {
        val clamped = savedSkill.coerceAtLeast(1.0f)
        if (lastUpdatedMs <= 0L || clamped <= 1.0f) return clamped
        val elapsedDays = ((nowMs - lastUpdatedMs).coerceAtLeast(0L)).toFloat() / DAY_MS.toFloat()
        if (elapsedDays <= INACTIVITY_GRACE_DAYS) return clamped
        val decay = ((elapsedDays - INACTIVITY_GRACE_DAYS) * DECAY_PER_DAY).coerceAtMost(MAX_DECAY)
        return (clamped - decay).coerceAtLeast(1.0f)
    }

    /** Integer tier from continuous skill (1..∞). */
    fun tierFor(skillLevel: Float): Int = floor(skillLevel.coerceAtLeast(1.0f)).toInt().coerceAtLeast(1)

    /** Compact tier badge: "T1".."T10", then "M11", "M12", ... for Mastery beyond Tier 10. */
    fun formatTierBadge(tier: Int): String =
        if (tier <= 10) "T${tier.coerceAtLeast(1)}" else "M$tier"

    /** Compact tier badge from continuous skillLevel. */
    fun formatTierBadge(skillLevel: Float): String = formatTierBadge(tierFor(skillLevel))

    /** Human-readable long tier label: "Tier 3" or "Mastery 12". */
    fun formatTierLong(tier: Int): String =
        if (tier <= 10) "Tier ${tier.coerceAtLeast(1)}" else "Mastery $tier"

    /** Formats fractional skill level like "3.4". */
    fun formatSkill(skillLevel: Float): String =
        String.format(Locale.US, "%.1f", skillLevel.coerceAtLeast(1.0f))
}
