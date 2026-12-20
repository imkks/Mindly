package com.evertrail.mindy.core.neuro

import kotlin.random.Random

data class MemoryThreadCue(
    val id: String,
    val label: String,
    val tokens: List<String>,
    val sourceGameId: GameId,
    val createdAtMs: Long,
    val unlockAfterGames: Int = 1,
)

object MemoryThreadEngine {
    private val symbolPools = listOf(
        listOf("Amber Key", "Cyan Compass", "Violet Lens", "Mint Prism", "Coral Seal"),
        listOf("7", "3", "9", "4", "8", "2", "6"),
        listOf("North Gate", "East Pier", "West Arch", "South Vault"),
    )

    fun generateCue(
        sourceGameId: GameId,
        tokenCount: Int = 3,
        random: Random = Random.Default,
    ): MemoryThreadCue {
        val pool = symbolPools.random(random)
        val tokens = pool.shuffled(random).take(tokenCount.coerceIn(2, pool.size))
        return MemoryThreadCue(
            id = "thread_${System.currentTimeMillis()}_${random.nextInt(1000)}",
            label = if (sourceGameId == GameId.MARKET_RUN) "Delayed List Thread" else "Cipher Thread Anchor",
            tokens = tokens,
            sourceGameId = sourceGameId,
            createdAtMs = System.currentTimeMillis(),
        )
    }

    /** Returns recall accuracy in [0f, 1f], case-insensitive, order-independent. */
    fun evaluateRecall(expected: List<String>, recalled: List<String>): Float {
        if (expected.isEmpty()) return 1f
        val expSet = expected.map { it.trim().lowercase() }.toSet()
        val hitCount = recalled.map { it.trim().lowercase() }.toSet().count { it in expSet }
        return hitCount.toFloat() / expSet.size.toFloat()
    }
}
