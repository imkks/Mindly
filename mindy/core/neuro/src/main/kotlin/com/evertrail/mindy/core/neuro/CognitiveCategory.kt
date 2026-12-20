package com.evertrail.mindy.core.neuro

enum class CognitiveCategory(
    val displayName: String,
    val tagline: String,
    val totalPlannedGames: Int,
) {
    SPEED(
        displayName = "Speed",
        tagline = "Visual processing velocity & peripheral encoding",
        totalPlannedGames = 6,
    ),
    FOCUS(
        displayName = "Focus",
        tagline = "Attention control, inhibition & anti-mind-wandering",
        totalPlannedGames = 13,
    ),
    MEMORY(
        displayName = "Memory",
        tagline = "Working memory manipulation, mapping & consolidation",
        totalPlannedGames = 11,
    ),
    FLEXIBILITY(
        displayName = "Flexibility",
        tagline = "Rule shifting, mental agility & perspective override",
        totalPlannedGames = 10,
    ),
    LOGIC(
        displayName = "Logic",
        tagline = "Bayesian reasoning, risk calibration & metacognition",
        totalPlannedGames = 11,
    ),
}
