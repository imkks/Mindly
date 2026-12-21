package com.evertrail.mindy.core.neuro

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.roundToInt

data class SessionRecord(
    val gameId: GameId,
    val accuracy: Float,
    val medianRtMs: Long,
    val endTier: Int,
    val playedAtMs: Long,
)

data class DayActivity(
    val dateKey: String,
    val dayLetter: String,
    val dayShort: String,
    val dayOfMonth: Int,
    val sessionsCount: Int,
    val isToday: Boolean,
)

data class TrendPoint(
    val label: String,
    val value: Float,
    val playedAtMs: Long,
)

data class DomainMetrics(
    val category: CognitiveCategory,
    val sessionsCount: Int,
    val score0To100: Int?,
    val currentTier: Int,
    val avgAccuracyPercent: Int?,
    val avgRtMs: Long?,
    val isCalibrated: Boolean,
    val calibrationProgress: Int,
    val recommendedGameId: GameId,
    val realWorldBenefit: String,
)

data class PersonalRecords(
    val fastestCalibratedRtMs: Long?,
    val bestAccuracyPercent: Int?,
    val peakAdaptiveTier: Int,
    val longestStreakDays: Int,
)

data class TrainingSnapshot(
    val strongestDomain: CognitiveCategory?,
    val strongestSummary: String,
    val recentTrendText: String,
    val needsBaselineText: String,
    val recommendedNextGameId: GameId,
    val performanceInterpretationText: String,
    val rankTitle: String,
    val rankTier: Int,
)

data class CognitiveProfileSummary(
    val domains: List<DomainMetrics>,
    val currentStreakDays: Int,
    val longestStreakDays: Int,
    val totalSessions: Int,
    val exploredGamesCount: Int,
    val playedTodayGameIds: Set<GameId>,
    val weekDays: List<DayActivity>,
    val rtTrendLast7: List<TrendPoint>,
    val rtTrendLast30: List<TrendPoint>,
    val accTrendLast7: List<TrendPoint>,
    val accTrendLast30: List<TrendPoint>,
    val records: PersonalRecords,
    val snapshot: TrainingSnapshot,
) {
    fun domainFor(category: CognitiveCategory): DomainMetrics =
        domains.first { it.category == category }
}

object DomainProfileCalculator {
    const val BASELINE_SESSIONS_REQUIRED = 5

    private val defaultGameByDomain = mapOf(
        CognitiveCategory.SPEED to GameId.SIGNAL_SWEEP,
        CognitiveCategory.FOCUS to GameId.FOCUS_GRID,
        CognitiveCategory.MEMORY to GameId.MEMORY_MATRIX,
        CognitiveCategory.FLEXIBILITY to GameId.RULE_SWITCH,
        CognitiveCategory.LOGIC to GameId.SEQUENCE_BUILDER,
    )

    private val benefitByDomain = mapOf(
        CognitiveCategory.SPEED to
            "Faster visual processing sharpens rapid scanning, reading fluency, and split-second hazard response.",
        CognitiveCategory.FOCUS to
            "Better attention control helps you sustain deep work, resist impulses, and filter out noisy distractions.",
        CognitiveCategory.MEMORY to
            "Stronger working memory supports complex reasoning and holding multi-step context in mind.",
        CognitiveCategory.FLEXIBILITY to
            "Sharper cognitive flexibility lets you switch tasks cleanly and adapt immediately when rules change.",
        CognitiveCategory.LOGIC to
            "Calibrated reasoning helps you spot hidden patterns, weigh uncertainty, and avoid snap-judgment traps.",
    )

    fun dateKeyFor(epochMs: Long, zoneId: ZoneId = ZoneId.systemDefault()): String =
        Instant.ofEpochMilli(epochMs).atZone(zoneId).toLocalDate().toString()

    fun compute(
        sessions: List<SessionRecord>,
        savedTiers: Map<GameId, Int>,
        nowMs: Long = System.currentTimeMillis(),
        zoneId: ZoneId = ZoneId.systemDefault(),
    ): CognitiveProfileSummary {
        val sortedDesc = sessions.sortedByDescending { it.playedAtMs }
        val sortedAsc = sessions.sortedBy { it.playedAtMs }
        val today = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate()

        val sessionsByDate = sortedDesc.groupBy {
            Instant.ofEpochMilli(it.playedAtMs).atZone(zoneId).toLocalDate()
        }
        val activeDates = sessionsByDate.keys.sorted()

        val currentStreak = computeCurrentStreak(activeDates.toSet(), today)
        val longestStreak = computeLongestStreak(activeDates)

        val playedToday = sessionsByDate[today].orEmpty().map { it.gameId }.toSet()
        val exploredCount = sortedDesc.map { it.gameId }.toSet().size

        // Current week Mon..Sun
        val monday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
        val weekDays = (0L..6L).map { offset ->
            val d = monday.plusDays(offset)
            val shortName = d.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.ENGLISH).take(3)
            val letter = shortName.take(1).uppercase(Locale.ENGLISH)
            DayActivity(
                dateKey = d.toString(),
                dayLetter = letter,
                dayShort = shortName,
                dayOfMonth = d.dayOfMonth,
                sessionsCount = sessionsByDate[d]?.size ?: 0,
                isToday = d == today,
            )
        }

        // Per-domain metrics
        val displayOrder = listOf(
            CognitiveCategory.FOCUS,
            CognitiveCategory.MEMORY,
            CognitiveCategory.SPEED,
            CognitiveCategory.LOGIC,
            CognitiveCategory.FLEXIBILITY,
        )
        val domains = displayOrder.map { category ->
            val catSessions = sortedDesc.filter { GameCatalog.get(it.gameId).category == category }
            val count = catSessions.size
            val catGameIds = GameCatalog.byCategory(category).map { it.id }
            val peakTier = catGameIds.maxOfOrNull { savedTiers[it] ?: 1 } ?: 1
            val sessionPeakTier = catSessions.maxOfOrNull { it.endTier } ?: 1
            val activeTier = maxOf(peakTier, sessionPeakTier)
            val avgAcc = if (catSessions.isNotEmpty()) {
                (catSessions.map { it.accuracy }.average() * 100.0).roundToInt().coerceIn(0, 100)
            } else {
                null
            }
            val validRts = catSessions.map { it.medianRtMs }.filter { it > 0L }
            val avgRt = if (validRts.isNotEmpty()) validRts.average().toLong() else null

            val score = if (count == 0) {
                null
            } else {
                val baseTierComponent = ((activeTier - 1).coerceIn(0, 9) / 9f) * 54f
                val masteryBonus = ((activeTier - 10).coerceAtLeast(0).coerceAtMost(5) / 5f) * 6f
                val accComponent = ((avgAcc ?: 0) / 100f) * 28f
                val volumeComponent = (count.coerceAtMost(BASELINE_SESSIONS_REQUIRED) / BASELINE_SESSIONS_REQUIRED.toFloat()) * 12f
                (baseTierComponent + masteryBonus + accComponent + volumeComponent).roundToInt().coerceIn(10, 100)
            }

            val recommendedGame = if (catSessions.isEmpty()) {
                defaultGameByDomain.getValue(category)
            } else {
                val playedSet = catSessions.map { it.gameId }.toSet()
                GameCatalog.byCategory(category).firstOrNull { it.id !in playedSet }?.id
                    ?: defaultGameByDomain.getValue(category)
            }

            DomainMetrics(
                category = category,
                sessionsCount = count,
                score0To100 = score,
                currentTier = activeTier,
                avgAccuracyPercent = avgAcc,
                avgRtMs = avgRt,
                isCalibrated = count >= BASELINE_SESSIONS_REQUIRED,
                calibrationProgress = count.coerceAtMost(BASELINE_SESSIONS_REQUIRED),
                recommendedGameId = recommendedGame,
                realWorldBenefit = benefitByDomain.getValue(category),
            )
        }

        // Trends
        val rtValidAsc = sortedAsc.filter { it.medianRtMs > 0L }
        val rtLast7 = rtValidAsc.takeLast(7).mapIndexed { i, s ->
            TrendPoint("S${i + 1}", s.medianRtMs.toFloat(), s.playedAtMs)
        }
        val thirtyDaysCutoff = nowMs - (30L * 24L * 60L * 60L * 1000L)
        val rtLast30 = rtValidAsc.filter { it.playedAtMs >= thirtyDaysCutoff }.mapIndexed { i, s ->
            TrendPoint("S${i + 1}", s.medianRtMs.toFloat(), s.playedAtMs)
        }
        val accLast7 = sortedAsc.takeLast(7).mapIndexed { i, s ->
            TrendPoint("S${i + 1}", (s.accuracy * 100f).coerceIn(0f, 100f), s.playedAtMs)
        }
        val accLast30 = sortedAsc.filter { it.playedAtMs >= thirtyDaysCutoff }.mapIndexed { i, s ->
            TrendPoint("S${i + 1}", (s.accuracy * 100f).coerceIn(0f, 100f), s.playedAtMs)
        }

        // Records
        val fastestRt = rtValidAsc.minOfOrNull { it.medianRtMs }
        val bestAcc = sortedDesc.maxOfOrNull { (it.accuracy * 100f).roundToInt().coerceIn(0, 100) }
        val peakTierAll = maxOf(
            savedTiers.values.maxOrNull() ?: 1,
            sortedDesc.maxOfOrNull { it.endTier } ?: 1,
        )
        val records = PersonalRecords(
            fastestCalibratedRtMs = fastestRt,
            bestAccuracyPercent = bestAcc,
            peakAdaptiveTier = peakTierAll,
            longestStreakDays = longestStreak,
        )

        // Snapshot & interpretation
        val calibratedDomains = domains.filter { it.isCalibrated }
        val strongest = calibratedDomains.maxByOrNull { it.score0To100 ?: 0 }
        val strongestSummary = when {
            strongest != null -> "${strongest.category.displayName} (${DifficultyCurves.formatTierLong(strongest.currentTier)} · Calibrated)"
            sortedDesc.isNotEmpty() -> {
                val lead = domains.maxByOrNull { it.sessionsCount }!!
                "Gathering baseline (${lead.sessionsCount}/$BASELINE_SESSIONS_REQUIRED in ${lead.category.displayName})"
            }
            else -> "Pending first session"
        }

        val recentTrendText = if (rtLast7.size >= 2) {
            val delta = (rtLast7.last().value - rtLast7.first().value).roundToInt()
            when {
                delta < -10 -> "${delta} ms vs first of ${rtLast7.size} runs"
                delta > 10 -> "+${delta} ms vs first of ${rtLast7.size} runs"
                else -> "Steady pace across last ${rtLast7.size} runs"
            }
        } else {
            "Complete 2+ timed runs to compute RT trend"
        }

        val uncalibrated = domains.filter { !it.isCalibrated }.sortedBy { it.sessionsCount }
        val needsBaselineText = if (uncalibrated.isEmpty()) {
            "All 5 domains calibrated"
        } else {
            val names = uncalibrated.take(2).joinToString(" & ") { it.category.displayName }
            "$names (<$BASELINE_SESSIONS_REQUIRED sessions)"
        }

        val recommendedDomain = uncalibrated.firstOrNull()
            ?: domains.minByOrNull { it.score0To100 ?: 0 }!!
        val recommendedNextGameId = recommendedDomain.recommendedGameId

        val interpretation = when {
            sortedDesc.isEmpty() ->
                "Complete your first daily circuit to establish initial latency and accuracy baselines across 5 domains."
            uncalibrated.isNotEmpty() -> {
                val next = uncalibrated.first()
                val remaining = BASELINE_SESSIONS_REQUIRED - next.sessionsCount
                val activeList = domains.filter { it.sessionsCount > 0 }.take(2).joinToString(" and ") { it.category.displayName }
                val prefix = if (activeList.isNotBlank()) "$activeList are active. " else ""
                "${prefix}Complete $remaining more ${next.category.displayName} ${if (remaining == 1) "session" else "sessions"} to lock a reliable baseline."
            }
            else ->
                "All 5 domains are calibrated. Stay inside the 78–82% adaptive zone to keep building neuroplastic range."
        }

        val rankTier = (1 + (sortedDesc.size / 6) + (calibratedDomains.size / 2)).coerceIn(1, 8)
        val rankTitle = when {
            rankTier >= 6 -> "Tier $rankTier · Precision Strategist"
            rankTier >= 4 -> "Tier $rankTier · Calibrated Thinker"
            rankTier >= 2 -> "Tier $rankTier · Consistent Practitioner"
            else -> "Tier 1 · Calibration Phase"
        }

        val snapshot = TrainingSnapshot(
            strongestDomain = strongest?.category,
            strongestSummary = strongestSummary,
            recentTrendText = recentTrendText,
            needsBaselineText = needsBaselineText,
            recommendedNextGameId = recommendedNextGameId,
            performanceInterpretationText = interpretation,
            rankTitle = rankTitle,
            rankTier = rankTier,
        )

        return CognitiveProfileSummary(
            domains = domains,
            currentStreakDays = currentStreak,
            longestStreakDays = longestStreak,
            totalSessions = sortedDesc.size,
            exploredGamesCount = exploredCount,
            playedTodayGameIds = playedToday,
            weekDays = weekDays,
            rtTrendLast7 = rtLast7,
            rtTrendLast30 = rtLast30,
            accTrendLast7 = accLast7,
            accTrendLast30 = accLast30,
            records = records,
            snapshot = snapshot,
        )
    }

    private fun computeCurrentStreak(activeDates: Set<LocalDate>, today: LocalDate): Int {
        var cursor = if (today in activeDates) today else today.minusDays(1)
        if (cursor !in activeDates) return 0
        var count = 0
        while (cursor in activeDates) {
            count++
            cursor = cursor.minusDays(1)
        }
        return count
    }

    private fun computeLongestStreak(sortedDates: List<LocalDate>): Int {
        if (sortedDates.isEmpty()) return 0
        var best = 1
        var current = 1
        for (i in 1 until sortedDates.size) {
            if (sortedDates[i] == sortedDates[i - 1].plusDays(1)) {
                current++
                if (current > best) best = current
            } else if (sortedDates[i] != sortedDates[i - 1]) {
                current = 1
            }
        }
        return best
    }
}
