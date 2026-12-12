package com.picoapp.santagachadesk.contract

/**
 * Pure-JVM V3 data contract for Santa Gacha Desk (《圣诞盲盒扭蛋机 MR》).
 * Zero Android or PICO SDK imports so core logic, persistence, and reducers run cleanly on JVM.
 */

enum class Rarity(
    val code: String,
    val cnLabel: String,
    val baseWeight: Double,
) {
    R(code = "R", cnLabel = "经典 · R", baseWeight = 0.62),
    SR(code = "SR", cnLabel = "星耀 · SR", baseWeight = 0.28),
    SSR(code = "SSR", cnLabel = "极光典藏 · SSR", baseWeight = 0.10),
}

enum class FigureId(
    val id: String,
    val cnName: String,
    val enName: String,
    val rarity: Rarity,
    val modelAsset: String,
    val cabinetSlotIndex: Int,
    val tagline: String,
) {
    AURORA_TREE(
        id = "aurora_tree",
        cnName = "极光水晶松",
        enName = "Aurora Crystal Pine",
        rarity = Rarity.SSR,
        modelAsset = AssetManifest.Models.FIG_AURORA_TREE,
        cabinetSlotIndex = 0,
        tagline = "六层拟真雪松与北极光结晶，点亮整间屋子的奇迹",
    ),
    GOLDEN_SLEIGH(
        id = "golden_sleigh",
        cnName = "鎏金圣诞雪橇",
        enName = "Golden Santa Sleigh",
        rarity = Rarity.SSR,
        modelAsset = AssetManifest.Models.FIG_GOLDEN_SLEIGH,
        cabinetSlotIndex = 1,
        tagline = "满载惊喜礼盒的限定座驾，欧皇认证！",
    ),
    NUTCRACKER(
        id = "nutcracker",
        cnName = "皇家胡桃夹子",
        enName = "Royal Nutcracker",
        rarity = Rarity.SR,
        modelAsset = AssetManifest.Models.FIG_NUTCRACKER,
        cabinetSlotIndex = 2,
        tagline = "鎏金肩章骑士，坐镇珍宝阁守护平安夜",
    ),
    REINDEER(
        id = "reindeer",
        cnName = "红鼻鲁道夫",
        enName = "Rudolph Reindeer",
        rarity = Rarity.SR,
        modelAsset = AssetManifest.Models.FIG_REINDEER,
        cabinetSlotIndex = 3,
        tagline = "发光红鼻子照亮你的每一个灵感夜晚",
    ),
    MINI_CABIN(
        id = "mini_cabin",
        cnName = "雪顶暖木屋",
        enName = "Alpine Snow Cabin",
        rarity = Rarity.SR,
        modelAsset = AssetManifest.Models.FIG_MINI_CABIN,
        cabinetSlotIndex = 4,
        tagline = "壁炉暖光已点亮，欢迎回到圣诞秘密基地",
    ),
    GINGERBREAD(
        id = "gingerbread",
        cnName = "姜饼人曲奇",
        enName = "Gingerbread Cookie",
        rarity = Rarity.R,
        modelAsset = AssetManifest.Models.FIG_GINGERBREAD,
        cabinetSlotIndex = 5,
        tagline = "刚出炉的肉桂香气，咬一口好运翻倍",
    ),
    SNOWMAN(
        id = "snowman",
        cnName = "礼帽小雪人",
        enName = "Top-Hat Snowman",
        rarity = Rarity.R,
        modelAsset = AssetManifest.Models.FIG_SNOWMAN,
        cabinetSlotIndex = 6,
        tagline = "围上针织红围巾，替你守住整冬温柔",
    ),
    CANDY_BELL(
        id = "candy_bell",
        cnName = "拐杖糖金铃",
        enName = "Candy Jingle Bell",
        rarity = Rarity.R,
        modelAsset = AssetManifest.Models.FIG_CANDY_BELL,
        cabinetSlotIndex = 7,
        tagline = "雕花金铃一响，烦恼统统融化在糖霜里",
    );

    companion object {
        fun fromId(raw: String): FigureId? = entries.firstOrNull { it.id == raw }
    }
}

enum class SpaceMode {
    TABLETOP,
    ROOM_SCALE,
}

enum class MachinePhase {
    IDLE,
    CRANKING,
    CAPSULE_READY,
    UNBOXING,
}

data class Vec3(
    val x: Float = 0f,
    val y: Float = 0f,
    val z: Float = 0f,
)

data class Quat4(
    val x: Float = 0f,
    val y: Float = 0f,
    val z: Float = 0f,
    val w: Float = 1f,
) {
    companion object {
        val IDENTITY = Quat4(0f, 0f, 0f, 1f)
    }
}

data class CabinetSlotSpec(
    val slotIndex: Int,
    val figure: FigureId,
    val localPos: Vec3,
    val figureScale: Float = 1.42f,
)

data class CabinetSummary(
    val uniqueUnlocked: Int,
    val totalCatalog: Int,
    val totalOwnedCount: Int,
    val ssrUnlocked: Int,
    val ssrTotal: Int,
    val srUnlocked: Int,
    val srTotal: Int,
    val rUnlocked: Int,
    val rTotal: Int,
)

data class GachaPullResult(
    val pullIndex: Int,
    val figure: FigureId,
    val rarity: Rarity,
    val fortuneTag: String,
    val isNewDiscovery: Boolean,
    val triggeredPity: String? = null,
)

/**
 * A collectible 3D figure placed freely anywhere in the user's real room.
 * Stored in persistent Stage world coordinates (independent of machine scale/rotation)
 * with optional PICO Spatial Anchor UUID for multi-session 6DoF room lock.
 */
data class PlacedFigure(
    val instanceId: String,
    val figure: FigureId,
    val worldPos: Vec3,
    val worldQuat: Quat4 = Quat4.IDENTITY,
    val scale: Float = GachaConstants.DEFAULT_ROOM_FIGURE_SCALE,
    val anchorUuid: String? = null,
    val dancePulseSeq: Long = 0L,
)

data class AudioCue(
    val sequenceId: Long,
    val assetPath: String,
    val worldPosition: Vec3? = null,
)

data class PityCounters(
    val pullsSinceSrOrHigher: Int = 0,
    val pullsSinceSsr: Int = 0,
)

data class GachaState(
    val phase: MachinePhase = MachinePhase.IDLE,
    val spaceMode: SpaceMode = SpaceMode.TABLETOP,
    val stageYawDeg: Float = 0f,
    val totalPulls: Int = 0,
    val pity: PityCounters = PityCounters(),
    val activeCapsule: GachaPullResult? = null,
    val pendingQueue: List<GachaPullResult> = emptyList(),
    val lastReveal: GachaPullResult? = null,
    val collectionCounts: Map<FigureId, Int> = emptyMap(),
    val placedFigures: List<PlacedFigure> = emptyList(),
    val celebrationUnlocked: Boolean = false,
    val celebrationActive: Boolean = false,
    val cleanRecordMode: Boolean = false,
    val bgmEnabled: Boolean = true,
    val sfxEnabled: Boolean = true,
    val knobCrankSeq: Long = 0L,
    val unboxBurstSeq: Long = 0L,
    val unboxBurstRarity: Rarity = Rarity.R,
    val lastAudioCue: AudioCue? = null,
) {
    val uniqueCollectedCount: Int
        get() = collectionCounts.count { (_, count) -> count > 0 }

    val totalOwnedCount: Int
        get() = collectionCounts.values.sum()

    val hasAnySsr: Boolean
        get() = collectionCounts.any { (fig, count) -> fig.rarity == Rarity.SSR && count > 0 }

    val totalCatalogSize: Int
        get() = FigureId.entries.size

    val remainingCapsulesInBatch: Int
        get() = pendingQueue.size + if (activeCapsule != null) 1 else 0

    fun cabinetSummary(): CabinetSummary {
        fun tierCounts(r: Rarity): Pair<Int, Int> {
            val all = FigureId.entries.filter { it.rarity == r }
            val got = all.count { (collectionCounts[it] ?: 0) > 0 }
            return got to all.size
        }
        val (ssrU, ssrT) = tierCounts(Rarity.SSR)
        val (srU, srT) = tierCounts(Rarity.SR)
        val (rU, rT) = tierCounts(Rarity.R)
        return CabinetSummary(
            uniqueUnlocked = uniqueCollectedCount,
            totalCatalog = totalCatalogSize,
            totalOwnedCount = totalOwnedCount,
            ssrUnlocked = ssrU,
            ssrTotal = ssrT,
            srUnlocked = srU,
            srTotal = srT,
            rUnlocked = rU,
            rTotal = rT,
        )
    }
}

sealed interface GachaAction {
    data object RequestSingleDraw : GachaAction
    data object RequestTenPull : GachaAction
    data object CrankAnimationFinished : GachaAction
    data object CrackActiveCapsule : GachaAction
    data object FinishUnboxTransition : GachaAction
    data class SpawnFromCabinet(val figure: FigureId) : GachaAction
    data class MovePlacedFigure(
        val instanceId: String,
        val newWorldPos: Vec3,
        val newWorldQuat: Quat4? = null,
    ) : GachaAction
    data class BindAnchorUuid(val instanceId: String, val anchorUuid: String?) : GachaAction
    data class TapPlacedFigure(val instanceId: String) : GachaAction
    data object ArrangeFiguresOnDesk : GachaAction
    data object ClearDeskFigures : GachaAction
    data class SetSpaceMode(val mode: SpaceMode) : GachaAction
    data class RotateStage(val deltaYawDeg: Float) : GachaAction
    data class SetCelebrationActive(val active: Boolean) : GachaAction
    data class SetCleanRecordMode(val enabled: Boolean) : GachaAction
    data class SetBgmEnabled(val enabled: Boolean) : GachaAction
    data class SetSfxEnabled(val enabled: Boolean) : GachaAction
    data object DismissRevealBanner : GachaAction
    data object ResetSession : GachaAction
}

object AssetManifest {
    const val ASSET_URI_PREFIX = "asset://"
    const val STUDIO_HDR_ENVMAP = "envmaps/holiday_studio.hdr"

    fun toAssetUri(relativePath: String): String =
        if (relativePath.startsWith(ASSET_URI_PREFIX)) relativePath else "$ASSET_URI_PREFIX$relativePath"

    object Models {
        const val ECO_DIORAMA_BASE = "models/eco_diorama_base.glb"
        const val GACHA_MACHINE = "models/gacha_machine.glb"
        const val GACHA_KNOB = "models/gacha_knob.glb"
        const val DISPLAY_CABINET = "models/display_cabinet.glb"
        const val DISPLAY_PEDESTAL = "models/display_pedestal.glb"

        const val CAPSULE_BOTTOM = "models/capsule_bottom.glb"
        const val CAPSULE_TOP_R = "models/capsule_top_r.glb"
        const val CAPSULE_TOP_SR = "models/capsule_top_sr.glb"
        const val CAPSULE_TOP_SSR = "models/capsule_top_ssr.glb"

        const val CAPSULE_R = "models/capsule_r.glb"
        const val CAPSULE_SR = "models/capsule_sr.glb"
        const val CAPSULE_SSR = "models/capsule_ssr.glb"

        const val UNBOX_GIFT_BASE_R = "models/unbox_gift_base_r.glb"
        const val UNBOX_GIFT_BASE_SR = "models/unbox_gift_base_sr.glb"
        const val UNBOX_GIFT_BASE_SSR = "models/unbox_gift_base_ssr.glb"
        const val UNBOX_GIFT_LID_R = "models/unbox_gift_lid_r.glb"
        const val UNBOX_GIFT_LID_SR = "models/unbox_gift_lid_sr.glb"
        const val UNBOX_GIFT_LID_SSR = "models/unbox_gift_lid_ssr.glb"

        const val FIG_GINGERBREAD = "models/fig_gingerbread.glb"
        const val FIG_SNOWMAN = "models/fig_snowman.glb"
        const val FIG_CANDY_BELL = "models/fig_candy_bell.glb"
        const val FIG_NUTCRACKER = "models/fig_nutcracker.glb"
        const val FIG_REINDEER = "models/fig_reindeer.glb"
        const val FIG_MINI_CABIN = "models/fig_mini_cabin.glb"
        const val FIG_AURORA_TREE = "models/fig_aurora_tree.glb"
        const val FIG_GOLDEN_SLEIGH = "models/fig_golden_sleigh.glb"

        fun capsuleForRarity(rarity: Rarity): String = when (rarity) {
            Rarity.R -> CAPSULE_R
            Rarity.SR -> CAPSULE_SR
            Rarity.SSR -> CAPSULE_SSR
        }

        fun capsuleTopForRarity(rarity: Rarity): String = when (rarity) {
            Rarity.R -> CAPSULE_TOP_R
            Rarity.SR -> CAPSULE_TOP_SR
            Rarity.SSR -> CAPSULE_TOP_SSR
        }

        fun giftBaseForRarity(rarity: Rarity): String = when (rarity) {
            Rarity.R -> UNBOX_GIFT_BASE_R
            Rarity.SR -> UNBOX_GIFT_BASE_SR
            Rarity.SSR -> UNBOX_GIFT_BASE_SSR
        }

        fun giftLidForRarity(rarity: Rarity): String = when (rarity) {
            Rarity.R -> UNBOX_GIFT_LID_R
            Rarity.SR -> UNBOX_GIFT_LID_SR
            Rarity.SSR -> UNBOX_GIFT_LID_SSR
        }
    }

    object Audio {
        const val BGM_COZY = "audio/bgm_gacha_cozy.wav"
        const val SFX_KNOB_CRANK = "audio/sfx_knob_crank.wav"
        const val SFX_CAPSULE_DROP = "audio/sfx_capsule_drop.wav"
        const val SFX_OPEN_R = "audio/sfx_open_r.wav"
        const val SFX_OPEN_SR = "audio/sfx_open_sr.wav"
        const val SFX_OPEN_SSR = "audio/sfx_open_ssr.wav"
        const val SFX_PLACE_FIGURE = "audio/sfx_place_figure.wav"
        const val SFX_CELEBRATION = "audio/sfx_celebration.wav"
        const val SFX_UI_CLICK = "audio/sfx_ui_click.wav"

        val ALL: List<String> = listOf(
            BGM_COZY,
            SFX_KNOB_CRANK,
            SFX_CAPSULE_DROP,
            SFX_OPEN_R,
            SFX_OPEN_SR,
            SFX_OPEN_SSR,
            SFX_PLACE_FIGURE,
            SFX_CELEBRATION,
            SFX_UI_CLICK,
        )

        fun openSfxForRarity(rarity: Rarity): String = when (rarity) {
            Rarity.R -> SFX_OPEN_R
            Rarity.SR -> SFX_OPEN_SR
            Rarity.SSR -> SFX_OPEN_SSR
        }
    }
}

object GachaConstants {
    // Hard pity tuned so first 3–5 draws always deliver exciting SR + SSR moments for MR filming
    const val SR_HARD_PITY: Int = 3
    const val SSR_HARD_PITY: Int = 5
    const val CELEBRATION_UNIQUE_THRESHOLD: Int = 3
    const val MAX_DESK_FIGURES: Int = 24
    const val DEFAULT_ROOM_FIGURE_SCALE: Float = 2.0f

    // PICO OS 6 DefaultStage floor-origin (y=0 is ground, eye level ~1.35m..1.45m)
    const val TABLETOP_SCALE: Float = 2.15f
    const val ROOM_SCALE: Float = 3.15f
    val TABLETOP_ANCHOR = Vec3(-0.08f, 0.86f, -1.24f)
    val ROOM_ANCHOR = Vec3(-0.08f, 0.50f, -1.70f)

    // Independent world-space Museum Display Cabinet flanking right of the gacha diorama
    val CABINET_WORLD_POS = Vec3(0.76f, 0.86f, -1.18f)
    const val CABINET_WORLD_YAW_DEG: Float = -24f
    const val CABINET_WORLD_SCALE: Float = 0.96f

    // Exact alignment offsets from v3_asset_manifest.json
    const val MACHINE_MOUNT_ON_DIORAMA_Y: Float = 0.022f
    val DIORAMA_LANTERN_BULB_LOCAL = Vec3(-0.176f, 0.156f, 0.098f)
    val KNOB_LOCAL_POS = Vec3(0.0f, 0.112f, 0.088f)
    val CHUTE_START_POS = Vec3(0.0f, 0.068f, 0.072f)
    val CAPSULE_TRAY_POS = Vec3(0.0f, 0.040f, 0.104f)
    val UNBOX_GIFT_LOCAL_POS = Vec3(0.0f, 0.022f, 0.195f)
    val UNBOX_GIFT_LID_SEAT_OFFSET = Vec3(0.0f, 0.056f, 0.0f)
    const val CAPSULE_SPLIT_RADIUS: Float = 0.028f

    // Exact 8-slot local coordinates inside display_cabinet.glb
    val CABINET_SLOTS: List<CabinetSlotSpec> = listOf(
        CabinetSlotSpec(0, FigureId.AURORA_TREE, Vec3(-0.150f, 0.625f, 0.015f), 1.38f),
        CabinetSlotSpec(1, FigureId.GOLDEN_SLEIGH, Vec3(0.150f, 0.625f, 0.015f), 1.48f),
        CabinetSlotSpec(2, FigureId.NUTCRACKER, Vec3(-0.215f, 0.355f, 0.015f), 1.42f),
        CabinetSlotSpec(3, FigureId.REINDEER, Vec3(0.000f, 0.355f, 0.015f), 1.42f),
        CabinetSlotSpec(4, FigureId.MINI_CABIN, Vec3(0.215f, 0.355f, 0.015f), 1.45f),
        CabinetSlotSpec(5, FigureId.GINGERBREAD, Vec3(-0.215f, 0.095f, 0.015f), 1.42f),
        CabinetSlotSpec(6, FigureId.SNOWMAN, Vec3(0.000f, 0.095f, 0.015f), 1.42f),
        CabinetSlotSpec(7, FigureId.CANDY_BELL, Vec3(0.215f, 0.095f, 0.015f), 1.45f),
    )
}
