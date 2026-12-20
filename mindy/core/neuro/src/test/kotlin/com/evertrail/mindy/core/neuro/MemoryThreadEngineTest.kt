package com.evertrail.mindy.core.neuro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MemoryThreadEngineTest {

    @Test
    fun generatesRequestedTokenCountWithDistinctValues() {
        val cue = MemoryThreadEngine.generateCue(GameId.MARKET_RUN, tokenCount = 3)
        assertEquals(3, cue.tokens.size)
        assertEquals(3, cue.tokens.toSet().size)
        assertEquals(GameId.MARKET_RUN, cue.sourceGameId)
    }

    @Test
    fun evaluatesRecallCaseInsensitivelyAndOrderIndependently() {
        val expected = listOf("Amber Key", "Cyan Compass", "Violet Lens")
        assertEquals(1f, MemoryThreadEngine.evaluateRecall(expected, listOf("violet lens", "amber key", "CYAN COMPASS")), 0.001f)
        assertEquals(2f / 3f, MemoryThreadEngine.evaluateRecall(expected, listOf("Amber Key", "Violet Lens", "Coral Seal")), 0.001f)
        assertEquals(0f, MemoryThreadEngine.evaluateRecall(expected, emptyList()), 0.001f)
    }

    @Test
    fun strategyCardsExistForAllFiftyOneGames() {
        assertEquals(51, GameCatalog.allGames.size)
        GameCatalog.allGames.forEach { spec ->
            val card = StrategyCardCatalog.cardFor(spec.id, 0.7f)
            assertTrue("Expected non-blank strategy card for ${spec.id}", card.isNotBlank())
        }
    }
}
