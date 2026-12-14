package com.picoapp.santagachadesk.core

import com.picoapp.santagachadesk.contract.EditionTier
import com.picoapp.santagachadesk.contract.FigureId
import com.picoapp.santagachadesk.contract.GachaConstants
import com.picoapp.santagachadesk.contract.GachaPullResult
import com.picoapp.santagachadesk.contract.PityCounters
import com.picoapp.santagachadesk.contract.PlacedFigure
import com.picoapp.santagachadesk.contract.Rarity
import com.picoapp.santagachadesk.contract.RoomResonance
import com.picoapp.santagachadesk.contract.Vec3
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Pure-JVM Gacha probability, smart pity, Hidden Starlight Edition (SP / SSR+) pacing,
 * Room Resonance proximity detector, and Grand Christmas Finale unlock engine.
 *
 * Rules:
 * - Standard base rates: R = 62%, SR = 28%, SSR = 10%.
 * - Hard SR+ pity at every 3rd draw (`SR_HARD_PITY = 3`), hard SSR pity at every 5th draw (`SSR_HARD_PITY = 5`).
 * - Hidden Edition (`SP` / `SSR+`) base chance = 6%, soft pity ramping after pull 14,
 *   guaranteed hard pity at every 20th pull (`HIDDEN_HARD_PITY = 20`) with unowned Hidden Editions prioritized.
 * - Grand Christmas Finale unlocks on 8/8 standard collection OR any `SSR+` Hidden Edition.
 */
class GachaEngine(
    private val rng: Random = Random.Default,
) {
    data class RollOutcome(
        val result: GachaPullResult,
        val nextPity: PityCounters,
    )

    fun hiddenChanceForPull(pullsSinceHiddenAfterIncrement: Int): Double = when {
        pullsSinceHiddenAfterIncrement >= GachaConstants.HIDDEN_HARD_PITY -> 1.0
        pullsSinceHiddenAfterIncrement > GachaConstants.HIDDEN_SOFT_PITY_START -> {
            val steps = pullsSinceHiddenAfterIncrement - GachaConstants.HIDDEN_SOFT_PITY_START
            (GachaConstants.HIDDEN_BASE_RATE + steps * 0.15).coerceAtMost(0.95)
        }
        else -> GachaConstants.HIDDEN_BASE_RATE
    }

    fun rollSingle(
        nextPullIndex: Int,
        pity: PityCounters,
        collectionCounts: Map<FigureId, Int>,
        hiddenCollectionCounts: Map<FigureId, Int> = emptyMap(),
    ): RollOutcome {
        val nextSinceSr = pity.pullsSinceSrOrHigher + 1
        val nextSinceSsr = pity.pullsSinceSsr + 1
        val nextSinceHidden = pity.pullsSinceHidden + 1

        var triggeredPity: String? = null
        val rarity: Rarity = when {
            nextSinceSsr >= GachaConstants.SSR_HARD_PITY -> {
                triggeredPity = "SSR_PITY"
                Rarity.SSR
            }
            nextSinceSr >= GachaConstants.SR_HARD_PITY -> {
                val r = rng.nextDouble()
                if (r < 0.22) {
                    Rarity.SSR
                } else {
                    triggeredPity = "SR_PITY"
                    Rarity.SR
                }
            }
            else -> rollRarityByWeight(rng.nextDouble())
        }

        val hitHiddenHardPity = nextSinceHidden >= GachaConstants.HIDDEN_HARD_PITY
        val isHidden = hitHiddenHardPity || rng.nextDouble() < hiddenChanceForPull(nextSinceHidden)
        if (hitHiddenHardPity && triggeredPity == null) {
            triggeredPity = "HIDDEN_SP_PITY"
        }

        val figure = if (isHidden) {
            pickHiddenFigureInTier(rarity, hiddenCollectionCounts, collectionCounts)
        } else {
            pickFigureInTier(rarity, collectionCounts)
        }
        val isNew = if (isHidden) {
            (hiddenCollectionCounts[figure] ?: 0) == 0
        } else {
            (collectionCounts[figure] ?: 0) == 0
        }
        val editionTier = when {
            !isHidden -> EditionTier.STANDARD
            rarity == Rarity.SSR -> EditionTier.ULTIMATE_SSR_PLUS
            else -> EditionTier.HIDDEN_SP
        }
        val fortune = pickFortuneTag(rarity, editionTier, nextPullIndex)

        val nextHiddenCounter = if (isHidden) 0 else nextSinceHidden
        val updatedPity = when (rarity) {
            Rarity.SSR -> PityCounters(
                pullsSinceSrOrHigher = 0,
                pullsSinceSsr = 0,
                pullsSinceHidden = nextHiddenCounter,
            )
            Rarity.SR -> PityCounters(
                pullsSinceSrOrHigher = 0,
                pullsSinceSsr = nextSinceSsr,
                pullsSinceHidden = nextHiddenCounter,
            )
            Rarity.R -> PityCounters(
                pullsSinceSrOrHigher = nextSinceSr,
                pullsSinceSsr = nextSinceSsr,
                pullsSinceHidden = nextHiddenCounter,
            )
        }

        return RollOutcome(
            result = GachaPullResult(
                pullIndex = nextPullIndex,
                figure = figure,
                rarity = rarity,
                fortuneTag = fortune,
                isNewDiscovery = isNew,
                triggeredPity = triggeredPity,
                isHiddenEdition = isHidden,
            ),
            nextPity = updatedPity,
        )
    }

    fun rollBatch(
        count: Int,
        startingPullIndex: Int,
        initialPity: PityCounters,
        initialCollection: Map<FigureId, Int>,
        initialHiddenCollection: Map<FigureId, Int> = emptyMap(),
    ): Pair<List<GachaPullResult>, PityCounters> {
        require(count > 0) { "Batch count must be positive" }
        val results = ArrayList<GachaPullResult>(count)
        val workingCollection = initialCollection.toMutableMap()
        val workingHidden = initialHiddenCollection.toMutableMap()
        var currentPity = initialPity

        for (i in 0 until count) {
            val outcome = rollSingle(
                nextPullIndex = startingPullIndex + i,
                pity = currentPity,
                collectionCounts = workingCollection,
                hiddenCollectionCounts = workingHidden,
            )
            results += outcome.result
            currentPity = outcome.nextPity
            workingCollection[outcome.result.figure] = (workingCollection[outcome.result.figure] ?: 0) + 1
            if (outcome.result.isHiddenEdition) {
                workingHidden[outcome.result.figure] = (workingHidden[outcome.result.figure] ?: 0) + 1
            }
        }
        return results to currentPity
    }

    fun rollRarityByWeight(unitRoll: Double): Rarity {
        val clamped = unitRoll.coerceIn(0.0, 0.9999999)
        return when {
            clamped < Rarity.SSR.baseWeight -> Rarity.SSR
            clamped < Rarity.SSR.baseWeight + Rarity.SR.baseWeight -> Rarity.SR
            else -> Rarity.R
        }
    }

    fun shouldUnlockCelebration(collectionCounts: Map<FigureId, Int>): Boolean {
        val unique = collectionCounts.count { (_, c) -> c > 0 }
        val hasSsr = collectionCounts.any { (fig, c) -> fig.rarity == Rarity.SSR && c > 0 }
        return unique >= GachaConstants.CELEBRATION_UNIQUE_THRESHOLD || hasSsr
    }

    fun shouldUnlockGrandFinale(
        collectionCounts: Map<FigureId, Int>,
        hiddenCollectionCounts: Map<FigureId, Int>,
    ): Boolean {
        val allStandardCollected = collectionCounts.count { (_, c) -> c > 0 } >= FigureId.entries.size
        val hasUltimateHidden = hiddenCollectionCounts.any { (fig, c) -> fig.rarity == Rarity.SSR && c > 0 }
        return allStandardCollected || hasUltimateHidden
    }

    /**
     * Scans all room-placed figures for paired collectibles within [radiusMeters] (`<= 0.42m`),
     * returning each triggered [RoomResonance] mapped to the world-space midpoint of the pair.
     */
    fun detectActiveResonances(
        placedFigures: List<PlacedFigure>,
        radiusMeters: Float = GachaConstants.RESONANCE_RADIUS_METERS,
    ): Map<RoomResonance, Vec3> {
        if (placedFigures.size < 2) return emptyMap()
        val found = LinkedHashMap<RoomResonance, Vec3>()
        for (combo in RoomResonance.entries) {
            val groupA = placedFigures.filter { it.figure == combo.pairA }
            val groupB = placedFigures.filter { it.figure == combo.pairB }
            if (groupA.isEmpty() || groupB.isEmpty()) continue

            var matchedMidpoint: Vec3? = null
            outer@ for (a in groupA) {
                for (b in groupB) {
                    val dx = a.worldPos.x - b.worldPos.x
                    val dy = a.worldPos.y - b.worldPos.y
                    val dz = a.worldPos.z - b.worldPos.z
                    val dist = sqrt((dx * dx + dy * dy + dz * dz).toDouble()).toFloat()
                    if (dist <= radiusMeters) {
                        matchedMidpoint = Vec3(
                            x = (a.worldPos.x + b.worldPos.x) * 0.5f,
                            y = (a.worldPos.y + b.worldPos.y) * 0.5f + 0.08f,
                            z = (a.worldPos.z + b.worldPos.z) * 0.5f,
                        )
                        break@outer
                    }
                }
            }
            if (matchedMidpoint != null) {
                found[combo] = matchedMidpoint
            }
        }
        return found
    }

    private fun pickFigureInTier(rarity: Rarity, collectionCounts: Map<FigureId, Int>): FigureId {
        val tierFigures = FigureId.entries.filter { it.rarity == rarity }
        val uncollected = tierFigures.filter { (collectionCounts[it] ?: 0) == 0 }
        val pool = if (uncollected.isNotEmpty()) uncollected else tierFigures
        return pool[rng.nextInt(pool.size)]
    }

    private fun pickHiddenFigureInTier(
        rarity: Rarity,
        hiddenCounts: Map<FigureId, Int>,
        standardCounts: Map<FigureId, Int>,
    ): FigureId {
        val tierFigures = FigureId.entries.filter { it.rarity == rarity }
        val unownedHidden = tierFigures.filter { (hiddenCounts[it] ?: 0) == 0 }
        if (unownedHidden.isNotEmpty()) return unownedHidden[rng.nextInt(unownedHidden.size)]
        val unownedStd = tierFigures.filter { (standardCounts[it] ?: 0) == 0 }
        val pool = if (unownedStd.isNotEmpty()) unownedStd else tierFigures
        return pool[rng.nextInt(pool.size)]
    }

    private fun pickFortuneTag(rarity: Rarity, tier: EditionTier, pullIndex: Int): String {
        val tags = when (tier) {
            EditionTier.ULTIMATE_SSR_PLUS -> SSR_PLUS_FORTUNES
            EditionTier.HIDDEN_SP -> SP_FORTUNES
            EditionTier.STANDARD -> when (rarity) {
                Rarity.R -> R_FORTUNES
                Rarity.SR -> SR_FORTUNES
                Rarity.SSR -> SSR_FORTUNES
            }
        }
        val idx = (rng.nextInt(tags.size) + pullIndex) % tags.size
        return tags[idx]
    }

    companion object {
        val R_FORTUNES = listOf(
            "🎄 暖冬小确幸：今天会有意想不到的甜头！",
            "🔔 叮当好运签：摸鱼灵感一秒上线",
            "🍪 姜饼能量满格：年底冲刺稳稳拿捏",
            "❄️ 雪夜治愈签：烦恼清零，快乐加倍",
        )

        val SR_FORTUNES = listOf(
            "✨ 闪耀暴击签：今日宜拆箱、宜许愿、宜爆单！",
            "🦌 鲁道夫领航：贵人与好消息正在派送中",
            "🏰 圣诞好运屋：你的书桌已被节日魔法接管",
            "🎁 锦鲤预备役：下一发说不定就是 SSR！",
        )

        val SSR_FORTUNES = listOf(
            "👑 今日圣诞欧皇附体！全屋极光为你点亮！",
            "🌌 传说级双倍欧气：2026 心想事成一路开挂！",
            "🛷 圣诞老人特派头奖：好运直接空投到书桌！",
        )

        val SP_FORTUNES = listOf(
            "✦ 星光隐藏款降临！黄金光环已为你点亮珍宝柜！",
            "🌟 罕见 SP 闪耀版：摸一摸立刻收获 +8 星尘币！",
            "✨ 圣诞奇迹光环加持：全屋藏品格调瞬间拉满！",
        )

        val SSR_PLUS_FORTUNES = listOf(
            "★ 特级隐藏 SSR+ 降临！满屋大雪与圣诞老人为你环飞！",
            "👑 终极传说星辉版：圣诞颂歌响起，奇迹降临客厅！",
        )
    }
}
