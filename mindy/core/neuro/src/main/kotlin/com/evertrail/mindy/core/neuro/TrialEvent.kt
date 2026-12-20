package com.evertrail.mindy.core.neuro

data class TrialEvent(
    val isCorrect: Boolean,
    val reactionTimeMs: Long,
    val isSwitchTrial: Boolean = false,
    val isStopTrial: Boolean = false,
    val stopSignalDelayMs: Long? = null,
    val isLureTrial: Boolean = false,
    val difficultyTier: Int = 1,
    val timestampMs: Long = System.currentTimeMillis(),
)

data class BiomarkerSnapshot(
    /** 0..100 score derived from inverse Intra-Individual Variability (RT consistency). Null if insufficient data. */
    val focusStabilityScore: Int? = null,
    /** Switch-trial mean RT minus repeat-trial mean RT (lower is better). */
    val switchAgilityMs: Int? = null,
    /** Estimated Stop-Signal Reaction Time (mean Go RT minus mean SSD at ~50% stop accuracy). */
    val impulseBrakeMs: Int? = null,
    /** Active N-back / working memory manipulation span level. */
    val workingSpanLevel: Float? = null,
    /** 0..100 score derived from Markov evasion / false-memory rejection / Bayesian calibration. */
    val biasResistanceScore: Int? = null,
    val totalSessionsAnalyzed: Int = 0,
)
