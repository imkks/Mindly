package com.evertrail.mindy.core.neuro

data class AchievementSpec(
    val id: String,
    val title: String,
    val description: String,
    val unlocked: Boolean,
    val progress: Float,
)

object AchievementsEngine {
    fun evaluate(
        profile: CognitiveProfileSummary,
        biomarkers: BiomarkerSnapshot,
        hasCompletedMemoryThread: Boolean = false,
    ): List<AchievementSpec> {
        val calibratedCount = profile.domains.count { it.isCalibrated }
        val activeDomains = profile.domains.count { it.sessionsCount > 0 }
        return listOf(
            AchievementSpec(
                id = "first_ritual",
                title = "First Session",
                description = "Complete your first calibrated exercise.",
                unlocked = profile.totalSessions >= 1,
                progress = (profile.totalSessions / 1f).coerceIn(0f, 1f),
            ),
            AchievementSpec(
                id = "seven_day_ritual",
                title = "7-Day Ritual",
                description = "Train consistently for 7 consecutive days.",
                unlocked = profile.longestStreakDays >= 7,
                progress = (profile.longestStreakDays / 7f).coerceIn(0f, 1f),
            ),
            AchievementSpec(
                id = "baseline_set",
                title = "Baseline Set",
                description = "Calibrate at least 1 domain (5+ sessions).",
                unlocked = calibratedCount >= 1,
                progress = (profile.domains.maxOfOrNull { it.sessionsCount } ?: 0)
                    .let { (it / 5f).coerceIn(0f, 1f) },
            ),
            AchievementSpec(
                id = "impulse_brake",
                title = "Impulse Brake",
                description = "Achieve SSRT <= 260 ms on stop-signal braking.",
                unlocked = (biomarkers.impulseBrakeMs ?: Int.MAX_VALUE) <= 260,
                progress = biomarkers.impulseBrakeMs?.let {
                    ((450 - it).toFloat() / (450 - 260)).coerceIn(0f, 1f)
                } ?: 0f,
            ),
            AchievementSpec(
                id = "switch_agile",
                title = "Switch Agile",
                description = "Record a rule-switch cost <= 150 ms.",
                unlocked = (biomarkers.switchAgilityMs ?: Int.MAX_VALUE) <= 150,
                progress = biomarkers.switchAgilityMs?.let {
                    ((360 - it).toFloat() / (360 - 150)).coerceIn(0f, 1f)
                } ?: 0f,
            ),
            AchievementSpec(
                id = "five_domain_explorer",
                title = "5-Domain Active",
                description = "Record at least 1 session in all 5 domains.",
                unlocked = activeDomains == 5,
                progress = activeDomains / 5f,
            ),
            AchievementSpec(
                id = "deep_practitioner",
                title = "25 Sessions",
                description = "Complete 25 calibrated training sessions.",
                unlocked = profile.totalSessions >= 25,
                progress = (profile.totalSessions / 25f).coerceIn(0f, 1f),
            ),
            AchievementSpec(
                id = "memory_thread_keeper",
                title = "Memory Keeper",
                description = "Complete a delayed cross-game Memory Thread recall.",
                unlocked = hasCompletedMemoryThread,
                progress = if (hasCompletedMemoryThread) 1f else 0f,
            ),
        )
    }
}
