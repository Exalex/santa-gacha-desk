package com.picoapp.santagachadesk.core

import com.picoapp.santagachadesk.contract.EditionTier
import com.picoapp.santagachadesk.contract.FigureId
import com.picoapp.santagachadesk.contract.GachaConstants
import com.picoapp.santagachadesk.contract.PityCounters
import com.picoapp.santagachadesk.contract.PlacedFigure
import com.picoapp.santagachadesk.contract.Rarity
import com.picoapp.santagachadesk.contract.RoomResonance
import com.picoapp.santagachadesk.contract.Vec3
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

    @Test
    fun hiddenEditionHardPityTriggersWithinTwentyDrawsAndSoftPityRamps() {
        val worstCaseRng = object : Random() {
            override fun nextBits(bitCount: Int): Int = 0
            override fun nextDouble(): Double = 0.99
            override fun nextInt(until: Int): Int = 0
        }
        val engine = GachaEngine(worstCaseRng)

        // Base rate up to pull 14, ramps linearly after pull 14, guaranteed at pull 20
        assertEquals(GachaConstants.HIDDEN_BASE_RATE, engine.hiddenChanceForPull(14), 1e-6)
        assertTrue(engine.hiddenChanceForPull(15) > GachaConstants.HIDDEN_BASE_RATE)
        assertTrue(engine.hiddenChanceForPull(18) > engine.hiddenChanceForPull(15))
        assertEquals(1.0, engine.hiddenChanceForPull(GachaConstants.HIDDEN_HARD_PITY), 1e-6)

        val (batch, finalPity) = engine.rollBatch(
            count = GachaConstants.HIDDEN_HARD_PITY,
            startingPullIndex = 1,
            initialPity = PityCounters(),
            initialCollection = emptyMap(),
        )

        assertEquals(20, batch.size)
        assertFalse(batch.take(19).any { it.isHiddenEdition })
        assertTrue("20th pull must trigger guaranteed Hidden Edition", batch[19].isHiddenEdition)
        // 20th pull is also a multiple of 5 (SSR hard pity), so it produces ULTIMATE_SSR_PLUS!
        assertEquals(Rarity.SSR, batch[19].rarity)
        assertEquals(EditionTier.ULTIMATE_SSR_PLUS, batch[19].editionTier)
        assertEquals(0, finalPity.pullsSinceHidden)
    }

    @Test
    fun grandFinaleUnlocksOnAllEightStandardOrAnyUltimateSsrPlus() {
        val engine = GachaEngine(Random(11))

        // 7/8 standard + non-SSR Hidden SP does NOT unlock Grand Finale yet
        val sevenStandard = FigureId.entries.take(7).associateWith { 1 }
        assertFalse(engine.shouldUnlockGrandFinale(sevenStandard, mapOf(FigureId.SNOWMAN to 1)))

        // 8/8 standard immediately unlocks Grand Finale
        val allEightStandard = FigureId.entries.associateWith { 1 }
        assertTrue(engine.shouldUnlockGrandFinale(allEightStandard, emptyMap()))

        // Even 1 figure if it is an SSR+ Ultimate Hidden unlocks Grand Finale immediately!
        assertTrue(
            engine.shouldUnlockGrandFinale(
                collectionCounts = mapOf(FigureId.AURORA_TREE to 1),
                hiddenCollectionCounts = mapOf(FigureId.AURORA_TREE to 1),
            ),
        )
    }

    @Test
    fun roomResonanceDetectsPairsWithinFortyTwoCentimeters() {
        val engine = GachaEngine(Random(13))

        // Too far apart (0.60m > 0.42m) -> no resonance
        val farPlaced = listOf(
            PlacedFigure("a", FigureId.AURORA_TREE, Vec3(0.0f, 0.90f, -1.0f)),
            PlacedFigure("b", FigureId.GOLDEN_SLEIGH, Vec3(0.60f, 0.90f, -1.0f)),
        )
        assertTrue(engine.detectActiveResonances(farPlaced).isEmpty())

        // Within 0.42m (0.30m apart) -> AURORA_ROYALTY resonance triggers with midpoint!
        val closePlaced = listOf(
            PlacedFigure("a", FigureId.AURORA_TREE, Vec3(0.0f, 0.90f, -1.0f)),
            PlacedFigure("b", FigureId.GOLDEN_SLEIGH, Vec3(0.30f, 0.90f, -1.0f)),
            PlacedFigure("c", FigureId.MINI_CABIN, Vec3(-0.50f, 0.90f, -1.0f)),
            PlacedFigure("d", FigureId.SNOWMAN, Vec3(-0.35f, 0.90f, -0.80f)),
        )
        val active = engine.detectActiveResonances(closePlaced)
        assertTrue(RoomResonance.AURORA_ROYALTY in active)
        assertTrue(RoomResonance.WINTER_HEARTH in active)
        assertFalse(RoomResonance.SWEET_GUARD in active)
        assertEquals(0.15f, active[RoomResonance.AURORA_ROYALTY]!!.x, 1e-4f)
    }
}
