package com.evertrail.mindy.core.neuro

import kotlin.math.roundToInt
import kotlin.math.sqrt

object TelemetryCalculator {

    /**
     * Computes median reaction time (ms) among correct Go trials, ignoring non-positive values.
     */
    fun medianReactionTimeMs(trials: List<TrialEvent>): Long {
        val valid = trials
            .filter { it.isCorrect && !it.isStopTrial && it.reactionTimeMs > 0L }
            .map { it.reactionTimeMs }
            .sorted()
        if (valid.isEmpty()) return 0L
        val mid = valid.size / 2
        return if (valid.size % 2 == 1) valid[mid] else (valid[mid - 1] + valid[mid]) / 2L
    }

    /**
     * Focus Stability (0..100) from Intra-Individual Variability (IIV = stdDev / mean RT).
     * Lower coefficient of variation => steadier executive attention => higher score.
     */
    fun computeFocusStability(trials: List<TrialEvent>): Int? {
        val rts = trials
            .filter { it.isCorrect && !it.isStopTrial && it.reactionTimeMs in 80L..5000L }
            .map { it.reactionTimeMs.toDouble() }
        if (rts.size < 4) return null

        val mean = rts.average()
        if (mean <= 0.0) return null
        val variance = rts.sumOf { (it - mean) * (it - mean) } / rts.size
        val cv = sqrt(variance) / mean
        // Typical human CV ranges ~0.12 (very steady) to ~0.55 (lapsing attention).
        val normalized = 1.0 - ((cv - 0.10) / 0.50).coerceIn(0.0, 1.0)
        return (normalized * 100.0).roundToInt().coerceIn(0, 100)
    }

    /**
     * Switch Cost (ms): mean correct switch-trial RT minus mean correct repeat-trial RT.
     */
    fun computeSwitchCostMs(trials: List<TrialEvent>): Int? {
        val switchRts = trials.filter { it.isCorrect && it.isSwitchTrial && it.reactionTimeMs > 0L }
            .map { it.reactionTimeMs.toDouble() }
        val repeatRts = trials.filter { it.isCorrect && !it.isSwitchTrial && !it.isStopTrial && it.reactionTimeMs > 0L }
            .map { it.reactionTimeMs.toDouble() }
        if (switchRts.size < 2 || repeatRts.size < 2) return null
        return (switchRts.average() - repeatRts.average()).roundToInt().coerceAtLeast(0)
    }

    /**
     * Estimated Stop-Signal Reaction Time (SSRT, ms) via the integration approximation:
     * mean Go RT - mean Stop-Signal Delay (SSD).
     */
    fun computeSsrtMs(trials: List<TrialEvent>): Int? {
        val goRts = trials.filter { !it.isStopTrial && it.isCorrect && it.reactionTimeMs in 80L..3000L }
            .map { it.reactionTimeMs.toDouble() }
        val ssds = trials.filter { it.isStopTrial && it.stopSignalDelayMs != null && it.stopSignalDelayMs > 0L }
            .mapNotNull { it.stopSignalDelayMs?.toDouble() }
        if (goRts.size < 4 || ssds.size < 2) return null
        val ssrt = goRts.average() - ssds.average()
        return ssrt.roundToInt().coerceIn(80, 900)
    }

    /**
     * Aggregates all 5 real cognitive biomarkers across persisted game sessions.
     */
    fun computeSnapshot(
        sessionsByGame: List<Pair<GameId, List<TrialEvent>>>,
        memorySpanBest: Float? = null,
        biasResistanceOverride: Int? = null,
    ): BiomarkerSnapshot {
        val allTrials = sessionsByGame.flatMap { it.second }
        val switchGames = setOf(
            GameId.RULE_SWITCH,
            GameId.CONTEXT_SWITCH,
            GameId.VELOCITY_GRID,
            GameId.PHASE_SHIFT,
            GameId.COLOR_INTERFERENCE,
            GameId.NOISE_FILTER,
            GameId.CROSS_WIRE,
            GameId.MENTAL_SPRINT,
            GameId.RAPID_LEXICON,
            GameId.SHAPE_SORT,
        )
        val stopGames = setOf(
            GameId.INHIBIT_GATE,
            GameId.COLOR_INTERFERENCE,
        )
        val biasGames = setOf(
            GameId.BIAS_MIRROR,
            GameId.PRIOR_SHIFT,
            GameId.PERCEPTION_GAP,
            GameId.SPLIT_SELF,
            GameId.BIG_BET,
            GameId.REALITY_DRIFT,
            GameId.LOGIC_THREAD,
        )

        val switchTrials = sessionsByGame
            .filter { it.first in switchGames }
            .flatMap { it.second }
        val stopTrials = sessionsByGame
            .filter { it.first in stopGames }
            .flatMap { it.second }
        val biasTrials = sessionsByGame
            .filter { it.first in biasGames }
            .flatMap { it.second }
        val memoryTrials = sessionsByGame
            .filter { GameCatalog.get(it.first).category == CognitiveCategory.MEMORY }
            .flatMap { it.second }

        val computedSpan = memorySpanBest ?: if (memoryTrials.isNotEmpty()) {
            memoryTrials.filter { it.isCorrect }.maxOfOrNull { it.difficultyTier }?.toFloat()
        } else {
            null
        }

        val computedBias = biasResistanceOverride ?: if (biasTrials.size >= 3) {
            ((biasTrials.count { it.isCorrect }.toFloat() / biasTrials.size) * 100f).roundToInt()
        } else {
            null
        }

        return BiomarkerSnapshot(
            focusStabilityScore = computeFocusStability(allTrials),
            switchAgilityMs = computeSwitchCostMs(switchTrials),
            impulseBrakeMs = computeSsrtMs(stopTrials),
            workingSpanLevel = computedSpan,
            biasResistanceScore = computedBias,
            totalSessionsAnalyzed = sessionsByGame.size,
        )
    }
}
