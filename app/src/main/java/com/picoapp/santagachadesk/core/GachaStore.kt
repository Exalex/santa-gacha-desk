package com.picoapp.santagachadesk.core

import com.picoapp.santagachadesk.contract.AssetManifest
import com.picoapp.santagachadesk.contract.AudioCue
import com.picoapp.santagachadesk.contract.BannerNotice
import com.picoapp.santagachadesk.contract.EditionTier
import com.picoapp.santagachadesk.contract.FigureId
import com.picoapp.santagachadesk.contract.GachaAction
import com.picoapp.santagachadesk.contract.GachaConstants
import com.picoapp.santagachadesk.contract.GachaState
import com.picoapp.santagachadesk.contract.MachinePhase
import com.picoapp.santagachadesk.contract.PlacedFigure
import com.picoapp.santagachadesk.contract.Quat4
import com.picoapp.santagachadesk.contract.Rarity
import com.picoapp.santagachadesk.contract.Vec3
import com.picoapp.santagachadesk.scene.GachaSceneMath
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random

/**
 * Unidirectional MVI state store for Santa Gacha Desk V7.
 * Supports Hidden Starlight Editions (SP / SSR+), Starlight Coins + Stocking Refill,
 * 3 Room Resonance Combos, Flying Santa tap rewards, Grand Christmas Finale,
 * and durable 6DoF JSON + Spatial Anchor persistence.
 */
class GachaStore(
    private val engine: GachaEngine = GachaEngine(Random.Default),
    private val persistence: GachaPersistence? = null,
    initialState: GachaState? = null,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    private val audioSeq = AtomicLong(0L)
    private val figureSeq = AtomicLong(0L)
    private val lastFigurePetTimeMs = HashMap<String, Long>()
    private var lastSantaTapTimeMs: Long? = null

    private val _state: MutableStateFlow<GachaState>
    val state: StateFlow<GachaState>

    init {
        val restored = if (initialState != null) {
            initialState
        } else {
            val snap = persistence?.load()
            if (snap != null) {
                figureSeq.set(snap.placedFigures.size.toLong())
                val finaleUnlocked = snap.grandFinaleUnlocked ||
                    engine.shouldUnlockGrandFinale(snap.collectionCounts, snap.hiddenCollectionCounts)
                GachaState(
                    totalPulls = snap.totalPulls,
                    starlightCoins = snap.starlightCoins,
                    pity = snap.pity,
                    collectionCounts = snap.collectionCounts,
                    hiddenCollectionCounts = snap.hiddenCollectionCounts,
                    discoveredResonances = snap.discoveredResonances,
                    placedFigures = snap.placedFigures,
                    celebrationUnlocked = snap.celebrationUnlocked || finaleUnlocked,
                    celebrationActive = finaleUnlocked,
                    grandFinaleUnlocked = finaleUnlocked,
                    grandFinaleActive = finaleUnlocked,
                    dioramaPose = snap.dioramaPose,
                    cabinetPose = snap.cabinetPose,
                    stageYawDeg = GachaSceneMath.quatToYawDeg(snap.dioramaPose.worldQuat),
                )
            } else {
                GachaState()
            }
        }
        _state = MutableStateFlow(restored)
        state = _state.asStateFlow()
    }

    fun dispatch(action: GachaAction) {
        var shouldPersist = false
        var snapshotToSave: PersistedGachaSnapshot? = null

        _state.update { current ->
            val next = reduce(current, action)
            if (isDurableChange(action) && next !== current) {
                shouldPersist = true
                snapshotToSave = FileGachaPersistence.fromState(next)
            }
            next
        }

        if (shouldPersist && snapshotToSave != null) {
            runCatching { persistence?.save(snapshotToSave!!) }
        }
    }

    private fun isDurableChange(action: GachaAction): Boolean = when (action) {
        GachaAction.RequestSingleDraw,
        GachaAction.RequestTenPull,
        GachaAction.CrackActiveCapsule,
        is GachaAction.SpawnFromCabinet,
        is GachaAction.MovePlacedFigure,
        is GachaAction.MoveDioramaBase,
        is GachaAction.MoveCabinetBase,
        is GachaAction.BindAnchorUuid,
        is GachaAction.BindBaseAnchorUuid,
        GachaAction.RecallBasesToDefault,
        is GachaAction.TapPlacedFigure,
        GachaAction.TapFlyingSanta,
        GachaAction.ArrangeFiguresOnDesk,
        GachaAction.ClearDeskFigures,
        is GachaAction.SetGrandFinaleActive,
        GachaAction.ResetSession -> true
        else -> false
    }

    private fun nextCue(assetPath: String, worldPos: Vec3? = null): AudioCue =
        AudioCue(
            sequenceId = audioSeq.incrementAndGet(),
            assetPath = assetPath,
            worldPosition = worldPos,
        )

    private fun reduce(state: GachaState, action: GachaAction): GachaState = when (action) {
        GachaAction.RequestSingleDraw -> handleDrawRequest(state, count = 1)
        GachaAction.RequestTenPull -> handleDrawRequest(state, count = 10)
        GachaAction.CrankAnimationFinished -> handleCrankFinished(state)
        GachaAction.CrackActiveCapsule -> handleCrackCapsule(state)
        GachaAction.FinishUnboxTransition -> handleFinishUnbox(state)
        is GachaAction.SpawnFromCabinet -> handleSpawnFromCabinet(state, action.figure)
        is GachaAction.MovePlacedFigure -> handleMoveFigure(state, action.instanceId, action.newWorldPos, action.newWorldQuat)
        is GachaAction.MoveDioramaBase -> {
            val clamped = GachaSceneMath.clampRoomWorldPosition(action.newWorldPos)
            val nextQuat = action.newWorldQuat ?: state.dioramaPose.worldQuat
            state.copy(
                dioramaPose = state.dioramaPose.copy(worldPos = clamped, worldQuat = nextQuat),
                stageYawDeg = GachaSceneMath.quatToYawDeg(nextQuat),
                lastAudioCue = nextCue(AssetManifest.Audio.SFX_PLACE_FIGURE, clamped),
            )
        }
        is GachaAction.MoveCabinetBase -> {
            val clamped = GachaSceneMath.clampRoomWorldPosition(action.newWorldPos)
            val nextQuat = action.newWorldQuat ?: state.cabinetPose.worldQuat
            state.copy(
                cabinetPose = state.cabinetPose.copy(worldPos = clamped, worldQuat = nextQuat),
                lastAudioCue = nextCue(AssetManifest.Audio.SFX_PLACE_FIGURE, clamped),
            )
        }
        is GachaAction.BindAnchorUuid -> handleBindAnchor(state, action.instanceId, action.anchorUuid)
        is GachaAction.BindBaseAnchorUuid -> if (action.isCabinet) {
            state.copy(cabinetPose = state.cabinetPose.copy(anchorUuid = action.anchorUuid))
        } else {
            state.copy(dioramaPose = state.dioramaPose.copy(anchorUuid = action.anchorUuid))
        }
        GachaAction.RecallBasesToDefault -> state.copy(
            dioramaPose = GachaConstants.DEFAULT_DIORAMA_POSE,
            cabinetPose = GachaConstants.DEFAULT_CABINET_POSE,
            stageYawDeg = 0f,
            spaceMode = com.picoapp.santagachadesk.contract.SpaceMode.TABLETOP,
            lastAudioCue = nextCue(AssetManifest.Audio.SFX_UI_CLICK),
        )
        is GachaAction.TapPlacedFigure -> handleTapFigure(state, action.instanceId)
        GachaAction.TapFlyingSanta -> handleTapFlyingSanta(state)
        GachaAction.ArrangeFiguresOnDesk -> handleArrangeRoom(state)
        GachaAction.ClearDeskFigures -> state.copy(
            placedFigures = emptyList(),
            lastAudioCue = nextCue(AssetManifest.Audio.SFX_UI_CLICK),
        )
        is GachaAction.SetSpaceMode -> state.copy(
            spaceMode = action.mode,
            lastAudioCue = nextCue(AssetManifest.Audio.SFX_UI_CLICK),
        )
        is GachaAction.RotateStage -> state.copy(
            stageYawDeg = GachaSceneMath.normalizeYawDeg(state.stageYawDeg + action.deltaYawDeg),
        )
        is GachaAction.SetCelebrationActive -> {
            val allow = action.active && state.celebrationUnlocked
            state.copy(
                celebrationActive = allow,
                lastAudioCue = if (allow) {
                    nextCue(AssetManifest.Audio.SFX_CELEBRATION)
                } else {
                    nextCue(AssetManifest.Audio.SFX_UI_CLICK)
                },
            )
        }
        is GachaAction.SetGrandFinaleActive -> {
            val allow = action.active && state.grandFinaleUnlocked
            state.copy(
                grandFinaleActive = allow,
                celebrationActive = if (allow) true else state.celebrationActive,
                lastAudioCue = if (allow) {
                    nextCue(AssetManifest.Audio.SFX_FINALE_FANFARE)
                } else {
                    nextCue(AssetManifest.Audio.SFX_UI_CLICK)
                },
            )
        }
        is GachaAction.SetCleanRecordMode -> state.copy(
            cleanRecordMode = action.enabled,
            lastAudioCue = nextCue(AssetManifest.Audio.SFX_UI_CLICK),
        )
        is GachaAction.SetBgmEnabled -> state.copy(bgmEnabled = action.enabled)
        is GachaAction.SetSfxEnabled -> state.copy(sfxEnabled = action.enabled)
        GachaAction.DismissRevealBanner -> state.copy(lastReveal = null, bannerNotice = null)
        GachaAction.ResetSession -> {
            lastFigurePetTimeMs.clear()
            lastSantaTapTimeMs = null
            GachaState(
                bgmEnabled = state.bgmEnabled,
                sfxEnabled = state.sfxEnabled,
                lastAudioCue = nextCue(AssetManifest.Audio.SFX_UI_CLICK),
            )
        }
    }

    private fun handleDrawRequest(state: GachaState, count: Int): GachaState {
        val cost = if (count >= 10) GachaConstants.TEN_PULL_COST else GachaConstants.SINGLE_PULL_COST
        var coins = state.starlightCoins
        var refillNotice: BannerNotice? = null
        // Cozy anti-softlock safety: if low on coins, grant a free "圣诞袜补给 (+10 币)" seamlessly!
        if (coins < cost) {
            coins += GachaConstants.STOCKING_REFILL_COINS
            refillNotice = BannerNotice(
                badge = "🧦 圣诞袜补给",
                title = "获赠 +${GachaConstants.STOCKING_REFILL_COINS} 星尘币！",
                subtitle = "摸一摸客厅摆件或头顶圣诞老人也能收获更多星尘币哦",
                highlightGold = true,
            )
        }
        val remainingCoins = (coins - cost).coerceAtLeast(0)

        val effectiveCollection = state.collectionCounts.toMutableMap()
        val effectiveHidden = state.hiddenCollectionCounts.toMutableMap()
        state.activeCapsule?.let { cap ->
            effectiveCollection[cap.figure] = (effectiveCollection[cap.figure] ?: 0) + 1
            if (cap.isHiddenEdition) {
                effectiveHidden[cap.figure] = (effectiveHidden[cap.figure] ?: 0) + 1
            }
        }
        state.pendingQueue.forEach { cap ->
            effectiveCollection[cap.figure] = (effectiveCollection[cap.figure] ?: 0) + 1
            if (cap.isHiddenEdition) {
                effectiveHidden[cap.figure] = (effectiveHidden[cap.figure] ?: 0) + 1
            }
        }

        val startingPullIndex = state.totalPulls + state.remainingCapsulesInBatch + 1
        val (rolled, nextPity) = engine.rollBatch(
            count = count,
            startingPullIndex = startingPullIndex,
            initialPity = state.pity,
            initialCollection = effectiveCollection,
            initialHiddenCollection = effectiveHidden,
        )

        val knobWorld = GachaSceneMath.stageLocalToWorld(
            GachaConstants.KNOB_LOCAL_POS,
            GachaConstants.TABLETOP_ANCHOR,
            GachaConstants.TABLETOP_SCALE,
        )

        if (state.phase == MachinePhase.IDLE && state.activeCapsule == null) {
            return state.copy(
                phase = MachinePhase.CRANKING,
                starlightCoins = remainingCoins,
                pity = nextPity,
                activeCapsule = rolled.first(),
                pendingQueue = state.pendingQueue + rolled.drop(1),
                bannerNotice = refillNotice ?: state.bannerNotice,
                knobCrankSeq = state.knobCrankSeq + 1L,
                lastAudioCue = nextCue(AssetManifest.Audio.SFX_KNOB_CRANK, knobWorld),
            )
        }

        return state.copy(
            starlightCoins = remainingCoins,
            pity = nextPity,
            pendingQueue = state.pendingQueue + rolled,
            bannerNotice = refillNotice ?: state.bannerNotice,
            lastAudioCue = nextCue(AssetManifest.Audio.SFX_UI_CLICK),
        )
    }

    private fun handleCrankFinished(state: GachaState): GachaState {
        if (state.phase != MachinePhase.CRANKING || state.activeCapsule == null) return state
        val trayWorld = GachaSceneMath.stageLocalToWorld(
            GachaConstants.CAPSULE_TRAY_POS,
            GachaConstants.TABLETOP_ANCHOR,
            GachaConstants.TABLETOP_SCALE,
        )
        return state.copy(
            phase = MachinePhase.CAPSULE_READY,
            lastAudioCue = nextCue(AssetManifest.Audio.SFX_CAPSULE_DROP, trayWorld),
        )
    }

    private fun handleCrackCapsule(state: GachaState): GachaState {
        val capsule = state.activeCapsule ?: return state
        if (state.phase != MachinePhase.CAPSULE_READY && state.phase != MachinePhase.CRANKING) {
            return state
        }

        val updatedCollection = state.collectionCounts.toMutableMap()
        val prevCount = updatedCollection[capsule.figure] ?: 0
        updatedCollection[capsule.figure] = prevCount + 1

        val updatedHidden = state.hiddenCollectionCounts.toMutableMap()
        val prevHiddenCount = updatedHidden[capsule.figure] ?: 0
        if (capsule.isHiddenEdition) {
            updatedHidden[capsule.figure] = prevHiddenCount + 1
        }

        val wasCelebrationUnlocked = state.celebrationUnlocked
        val nowCelebrationUnlocked = wasCelebrationUnlocked || engine.shouldUnlockCelebration(updatedCollection)
        val autoTriggerCelebration =
            (nowCelebrationUnlocked && !wasCelebrationUnlocked) || capsule.rarity == Rarity.SSR

        val wasGrandFinaleUnlocked = state.grandFinaleUnlocked
        val nowGrandFinaleUnlocked = wasGrandFinaleUnlocked ||
            engine.shouldUnlockGrandFinale(updatedCollection, updatedHidden)
        val autoTriggerFinale =
            (nowGrandFinaleUnlocked && !wasGrandFinaleUnlocked) ||
                capsule.editionTier == EditionTier.ULTIMATE_SSR_PLUS

        val placementSlot = state.placedFigures.size
        val spawnWorldPos = GachaSceneMath.defaultRoomSlotWorldPosition(placementSlot)
        val spawnYaw = GachaSceneMath.defaultRoomSlotYawDeg(placementSlot)
        val newPlaced = PlacedFigure(
            instanceId = "fig_${figureSeq.incrementAndGet()}_${capsule.figure.id}",
            figure = capsule.figure,
            worldPos = spawnWorldPos,
            worldQuat = GachaSceneMath.yawDegToQuat(spawnYaw),
            scale = GachaConstants.DEFAULT_ROOM_FIGURE_SCALE,
            anchorUuid = null,
            dancePulseSeq = 1L,
            isHiddenEdition = capsule.isHiddenEdition,
        )

        val updatedPlaced = if (state.placedFigures.size >= GachaConstants.MAX_DESK_FIGURES) {
            state.placedFigures.drop(1) + newPlaced
        } else {
            state.placedFigures + newPlaced
        }

        val reveal = capsule.copy(
            isNewDiscovery = if (capsule.isHiddenEdition) prevHiddenCount == 0 else prevCount == 0,
        )
        val openAudio = if (autoTriggerFinale) {
            AssetManifest.Audio.SFX_FINALE_FANFARE
        } else {
            AssetManifest.Audio.openSfxForRarity(capsule.rarity)
        }

        val unboxedState = state.copy(
            phase = MachinePhase.UNBOXING,
            totalPulls = state.totalPulls + 1,
            activeCapsule = null,
            lastReveal = reveal,
            bannerNotice = null,
            collectionCounts = updatedCollection,
            hiddenCollectionCounts = updatedHidden,
            placedFigures = updatedPlaced,
            celebrationUnlocked = nowCelebrationUnlocked || nowGrandFinaleUnlocked,
            celebrationActive = state.celebrationActive || autoTriggerCelebration || autoTriggerFinale,
            grandFinaleUnlocked = nowGrandFinaleUnlocked,
            grandFinaleActive = state.grandFinaleActive || autoTriggerFinale,
            unboxBurstSeq = state.unboxBurstSeq + 1L,
            unboxBurstRarity = capsule.rarity,
            lastAudioCue = nextCue(openAudio, spawnWorldPos),
        )
        return checkAndApplyResonances(unboxedState, overrideAudio = false, overrideBanner = false)
    }

    private fun handleFinishUnbox(state: GachaState): GachaState {
        if (state.phase != MachinePhase.UNBOXING) return state
        val nextInQueue = state.pendingQueue.firstOrNull()
        return if (nextInQueue != null) {
            state.copy(
                phase = MachinePhase.CRANKING,
                activeCapsule = nextInQueue,
                pendingQueue = state.pendingQueue.drop(1),
                knobCrankSeq = state.knobCrankSeq + 1L,
                lastAudioCue = nextCue(AssetManifest.Audio.SFX_KNOB_CRANK),
            )
        } else {
            state.copy(phase = MachinePhase.IDLE)
        }
    }

    private fun handleSpawnFromCabinet(state: GachaState, figure: FigureId): GachaState {
        if ((state.collectionCounts[figure] ?: 0) <= 0) return state
        val slot = state.placedFigures.size
        val worldPos = GachaSceneMath.defaultRoomSlotWorldPosition(slot)
        val yaw = GachaSceneMath.defaultRoomSlotYawDeg(slot)
        val hasHidden = (state.hiddenCollectionCounts[figure] ?: 0) > 0
        val newPlaced = PlacedFigure(
            instanceId = "cab_${figureSeq.incrementAndGet()}_${figure.id}",
            figure = figure,
            worldPos = worldPos,
            worldQuat = GachaSceneMath.yawDegToQuat(yaw),
            scale = GachaConstants.DEFAULT_ROOM_FIGURE_SCALE,
            anchorUuid = null,
            dancePulseSeq = 1L,
            isHiddenEdition = hasHidden,
        )
        val updated = if (state.placedFigures.size >= GachaConstants.MAX_DESK_FIGURES) {
            state.placedFigures.drop(1) + newPlaced
        } else {
            state.placedFigures + newPlaced
        }
        val next = state.copy(
            placedFigures = updated,
            lastAudioCue = nextCue(AssetManifest.Audio.SFX_PLACE_FIGURE, worldPos),
        )
        return checkAndApplyResonances(next, overrideAudio = true, overrideBanner = true)
    }

    private fun handleMoveFigure(
        state: GachaState,
        instanceId: String,
        newWorldPos: Vec3,
        newWorldQuat: Quat4?,
    ): GachaState {
        val clamped = GachaSceneMath.clampRoomWorldPosition(newWorldPos)
        var found = false
        val updated = state.placedFigures.map { fig ->
            if (fig.instanceId == instanceId) {
                found = true
                fig.copy(
                    worldPos = clamped,
                    worldQuat = newWorldQuat ?: fig.worldQuat,
                )
            } else {
                fig
            }
        }
        if (!found) return state
        val moved = state.copy(
            placedFigures = updated,
            lastAudioCue = nextCue(AssetManifest.Audio.SFX_PLACE_FIGURE, clamped),
        )
        return checkAndApplyResonances(moved, overrideAudio = true, overrideBanner = true)
    }

    private fun handleBindAnchor(state: GachaState, instanceId: String, anchorUuid: String?): GachaState {
        var changed = false
        val updated = state.placedFigures.map { fig ->
            if (fig.instanceId == instanceId && fig.anchorUuid != anchorUuid) {
                changed = true
                fig.copy(anchorUuid = anchorUuid)
            } else {
                fig
            }
        }
        return if (changed) state.copy(placedFigures = updated) else state
    }

    private fun handleTapFigure(state: GachaState, instanceId: String): GachaState {
        var tappedFig: PlacedFigure? = null
        val updated = state.placedFigures.map { fig ->
            if (fig.instanceId == instanceId) {
                tappedFig = fig
                fig.copy(dancePulseSeq = fig.dancePulseSeq + 1L)
            } else {
                fig
            }
        }
        val hit = tappedFig ?: return state

        val now = clockMs()
        val lastPet = lastFigurePetTimeMs[instanceId]
        val canReward = lastPet == null || (now - lastPet) >= GachaConstants.FIGURE_PET_COOLDOWN_MS
        val reward = if (canReward) {
            lastFigurePetTimeMs[instanceId] = now
            if (hit.isHiddenEdition) GachaConstants.HIDDEN_PET_COIN_REWARD else hit.figure.rarity.petCoinReward
        } else {
            0
        }

        val notice = if (reward > 0 && state.lastReveal == null) {
            BannerNotice(
                badge = if (hit.isHiddenEdition) "✦ 隐藏互动" else "✨ 摆件互动",
                title = "${hit.figure.cnName} 送你 +$reward 星尘币！",
                subtitle = "将契合摆件摆放在一起（42cm内）还能触发隐藏共鸣 +15 币",
                highlightGold = hit.isHiddenEdition || hit.figure.rarity == Rarity.SSR,
            )
        } else {
            state.bannerNotice
        }

        return state.copy(
            starlightCoins = state.starlightCoins + reward,
            placedFigures = updated,
            bannerNotice = notice,
            lastAudioCue = nextCue(AssetManifest.Audio.SFX_PLACE_FIGURE, hit.worldPos),
        )
    }

    private fun handleTapFlyingSanta(state: GachaState): GachaState {
        val now = clockMs()
        val prevTap = lastSantaTapTimeMs
        if (prevTap != null && (now - prevTap) < GachaConstants.SANTA_TAP_COOLDOWN_MS) {
            return state.copy(lastAudioCue = nextCue(AssetManifest.Audio.SFX_RESONANCE_CHIME))
        }
        lastSantaTapTimeMs = now
        return state.copy(
            starlightCoins = state.starlightCoins + GachaConstants.SANTA_TAP_BONUS_COINS,
            lastReveal = null,
            bannerNotice = BannerNotice(
                badge = "🎅 圣诞老人空投",
                title = "收获 +${GachaConstants.SANTA_TAP_BONUS_COINS} 星尘币！",
                subtitle = "圣诞老人驾驯鹿雪橇为你送上好运，祝下一发直出 SSR+！",
                highlightGold = true,
            ),
            lastAudioCue = nextCue(AssetManifest.Audio.SFX_RESONANCE_CHIME, GachaConstants.SANTA_ORBIT_CENTER),
        )
    }

    private fun handleArrangeRoom(state: GachaState): GachaState {
        val arranged = state.placedFigures.mapIndexed { idx, fig ->
            fig.copy(
                worldPos = GachaSceneMath.defaultRoomSlotWorldPosition(idx),
                worldQuat = GachaSceneMath.yawDegToQuat(GachaSceneMath.defaultRoomSlotYawDeg(idx)),
                dancePulseSeq = fig.dancePulseSeq + 1L,
            )
        }
        val next = state.copy(
            placedFigures = arranged,
            lastAudioCue = nextCue(AssetManifest.Audio.SFX_UI_CLICK),
        )
        return checkAndApplyResonances(next, overrideAudio = true, overrideBanner = true)
    }

    private fun checkAndApplyResonances(
        state: GachaState,
        overrideAudio: Boolean,
        overrideBanner: Boolean,
    ): GachaState {
        val activeMap = engine.detectActiveResonances(state.placedFigures)
        if (activeMap.isEmpty()) return state
        val newlyDiscovered = activeMap.keys.filter { it !in state.discoveredResonances }
        if (newlyDiscovered.isEmpty()) return state

        val totalBonus = newlyDiscovered.sumOf { it.bonusCoins }
        val headline = newlyDiscovered.first()
        val burstPos = activeMap[headline]
        val nextDiscovered = state.discoveredResonances + newlyDiscovered

        return state.copy(
            starlightCoins = state.starlightCoins + totalBonus,
            discoveredResonances = nextDiscovered,
            resonanceBurstSeq = state.resonanceBurstSeq + 1L,
            resonanceBurstPos = burstPos,
            lastReveal = if (overrideBanner) null else state.lastReveal,
            bannerNotice = if (overrideBanner) {
                BannerNotice(
                    badge = "✦ 摆件共鸣 ${nextDiscovered.size}/3",
                    title = "${headline.cnTitle} (+$totalBonus 币)",
                    subtitle = "空间陈列彩蛋解锁！试试凑齐全部 3 组圣诞共鸣组合",
                    highlightGold = true,
                )
            } else {
                state.bannerNotice
            },
            lastAudioCue = if (overrideAudio) {
                nextCue(AssetManifest.Audio.SFX_RESONANCE_CHIME, burstPos)
            } else {
                state.lastAudioCue
            },
        )
    }
}
