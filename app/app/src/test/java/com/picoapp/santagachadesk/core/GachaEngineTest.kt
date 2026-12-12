package com.picoapp.santagachadesk.core

import com.picoapp.santagachadesk.contract.FigureId
import com.picoapp.santagachadesk.contract.GachaConstants
import com.picoapp.santagachadesk.contract.PityCounters
import com.picoapp.santagachadesk.contract.Rarity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GachaEngineTest {

    @Test
    fun baseWeightMappingMatchesConfiguredRates() {
        val engine = GachaEngine(Random(42))
        assertEquals(Rarity.SSR, engine.rollRarityByWeight(0.0))
        assertEquals(Rarity.SSR, engine.rollRarityByWeight(0.099))
        assertEquals(Rarity.SR, engine.rollRarityByWeight(0.10))
        assertEquals(Rarity.SR, engine.rollRarityByWeight(0.379))
        assertEquals(Rarity.R, engine.rollRarityByWeight(0.38))
        assertEquals(Rarity.R, engine.rollRarityByWeight(0.999))
    }

    @Test
    fun hardPityGuaranteesSrWithinThreeDrawsAndSsrWithinFiveDraws() {
        // Force worst-case RNG that always rolls high (would be R without pity)
        val worstCaseRng = object : Random() {
            override fun nextBits(bitCount: Int): Int = 0
            override fun nextDouble(): Double = 0.99
            override fun nextInt(until: Int): Int = 0
        }
        val engine = GachaEngine(worstCaseRng)

        val (batch, finalPity) = engine.rollBatch(
            count = 5,
            startingPullIndex = 1,
            initialPity = PityCounters(),
            initialCollection = emptyMap(),
        )

        assertEquals(5, batch.size)
        // First 3 pulls must contain at least one SR or higher (guaranteed on 3rd)
        assertTrue(batch.take(GachaConstants.SR_HARD_PITY).any { it.rarity == Rarity.SR || it.rarity == Rarity.SSR })
        assertEquals("SR_PITY", batch[2].triggeredPity)

        // First 5 pulls must contain an SSR (guaranteed on 5th)
        assertEquals(Rarity.SSR, batch[4].rarity)
        assertEquals("SSR_PITY", batch[4].triggeredPity)
        assertEquals(0, finalPity.pullsSinceSsr)
        assertEquals(0, finalPity.pullsSinceSrOrHigher)
    }

    @Test
    fun tenPullAlwaysGuaranteesAtLeastTwoSsrOrMultipleHighRarityAndUniqueDiscovery() {
        val engine = GachaEngine(Random(20251225))
        val (tenPull, _) = engine.rollBatch(
            count = 10,
            startingPullIndex = 1,
            initialPity = PityCounters(),
            initialCollection = emptyMap(),
        )

        assertEquals(10, tenPull.size)
        val ssrCount = tenPull.count { it.rarity == Rarity.SSR }
        assertTrue("Expected >= 2 SSR in 10 pulls with 5-pull hard pity, got $ssrCount", ssrCount >= 2)
        // Soft duplicate protection should uncover both distinct SSR figures when >= 2 SSRs drop!
        val distinctSsrs = tenPull.filter { it.rarity == Rarity.SSR }.map { it.figure }.toSet()
        assertEquals(2, distinctSsrs.size)
        // Every pull must carry a non-empty holiday fortune tag
        tenPull.forEach { pull ->
            assertNotNull(pull.fortuneTag)
            assertTrue(pull.fortuneTag.isNotBlank())
        }
    }

    @Test
    fun celebrationUnlocksOnThreeUniqueFiguresOrAnySsr() {
        val engine = GachaEngine(Random(7))

        assertFalse(engine.shouldUnlockCelebration(emptyMap()))
        assertFalse(
            engine.shouldUnlockCelebration(
                mapOf(FigureId.GINGERBREAD to 2, FigureId.SNOWMAN to 1),
            ),
        )
        // 3 unique R figures unlocks celebration
        assertTrue(
            engine.shouldUnlockCelebration(
                mapOf(
                    FigureId.GINGERBREAD to 1,
                    FigureId.SNOWMAN to 1,
                    FigureId.CANDY_BELL to 1,
                ),
            ),
        )
        // Single SSR figure immediately unlocks celebration
        assertTrue(
            engine.shouldUnlockCelebration(
                mapOf(FigureId.AURORA_TREE to 1),
            ),
        )
    }
}
