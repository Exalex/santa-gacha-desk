package com.picoapp.santagachadesk.core

import com.picoapp.santagachadesk.contract.FigureId
import com.picoapp.santagachadesk.contract.GachaConstants
import com.picoapp.santagachadesk.contract.GachaPullResult
import com.picoapp.santagachadesk.contract.PityCounters
import com.picoapp.santagachadesk.contract.Rarity
import kotlin.random.Random

/**
 * Pure-JVM Gacha probability, smart pity, soft duplicate protection, and holiday fortune engine.
 *
 * Rules:
 * - Base rates: R = 62%, SR = 28%, SSR = 10%.
 * - Hard SR+ pity at every 3rd draw without SR/SSR (`GachaConstants.SR_HARD_PITY = 3`).
 * - Hard SSR pity at every 5th draw without SSR (`GachaConstants.SSR_HARD_PITY = 5`).
 * - Soft duplicate protection: within the rolled rarity tier, uncollected figures are preferred
 *   so early pulls quickly populate the 8-figure desk lineup.
 */
class GachaEngine(
    private val rng: Random = Random.Default,
) {
    data class RollOutcome(
        val result: GachaPullResult,
        val nextPity: PityCounters,
    )

    fun rollSingle(
        nextPullIndex: Int,
        pity: PityCounters,
        collectionCounts: Map<FigureId, Int>,
    ): RollOutcome {
        val nextSinceSr = pity.pullsSinceSrOrHigher + 1
        val nextSinceSsr = pity.pullsSinceSsr + 1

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

        val figure = pickFigureInTier(rarity, collectionCounts)
        val isNew = (collectionCounts[figure] ?: 0) == 0
        val fortune = pickFortuneTag(rarity, nextPullIndex)

        val updatedPity = when (rarity) {
            Rarity.SSR -> PityCounters(pullsSinceSrOrHigher = 0, pullsSinceSsr = 0)
            Rarity.SR -> PityCounters(pullsSinceSrOrHigher = 0, pullsSinceSsr = nextSinceSsr)
            Rarity.R -> PityCounters(pullsSinceSrOrHigher = nextSinceSr, pullsSinceSsr = nextSinceSsr)
        }

        return RollOutcome(
            result = GachaPullResult(
                pullIndex = nextPullIndex,
                figure = figure,
                rarity = rarity,
                fortuneTag = fortune,
                isNewDiscovery = isNew,
                triggeredPity = triggeredPity,
            ),
            nextPity = updatedPity,
        )
    }

    fun rollBatch(
        count: Int,
        startingPullIndex: Int,
        initialPity: PityCounters,
        initialCollection: Map<FigureId, Int>,
    ): Pair<List<GachaPullResult>, PityCounters> {
        require(count > 0) { "Batch count must be positive" }
        val results = ArrayList<GachaPullResult>(count)
        val workingCollection = initialCollection.toMutableMap()
        var currentPity = initialPity

        for (i in 0 until count) {
            val outcome = rollSingle(
                nextPullIndex = startingPullIndex + i,
                pity = currentPity,
                collectionCounts = workingCollection,
            )
            results += outcome.result
            currentPity = outcome.nextPity
            workingCollection[outcome.result.figure] = (workingCollection[outcome.result.figure] ?: 0) + 1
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

    private fun pickFigureInTier(rarity: Rarity, collectionCounts: Map<FigureId, Int>): FigureId {
        val tierFigures = FigureId.entries.filter { it.rarity == rarity }
        val uncollected = tierFigures.filter { (collectionCounts[it] ?: 0) == 0 }
        val pool = if (uncollected.isNotEmpty()) uncollected else tierFigures
        return pool[rng.nextInt(pool.size)]
    }

    private fun pickFortuneTag(rarity: Rarity, pullIndex: Int): String {
        val tags = when (rarity) {
            Rarity.R -> R_FORTUNES
            Rarity.SR -> SR_FORTUNES
            Rarity.SSR -> SSR_FORTUNES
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
    }
}
