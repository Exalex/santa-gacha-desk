package com.picoapp.santagachadesk.core

import com.picoapp.santagachadesk.contract.AssetManifest
import com.picoapp.santagachadesk.contract.AudioCue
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
 * Unidirectional MVI state store for Santa Gacha Desk V3.
 * Supports durable 6DoF world-coordinate persistence, 3D Display Cabinet shelf spawning,
 * and zero-scatter room decoration.
 */
class GachaStore(
    private val engine: GachaEngine = GachaEngine(Random.Default),
    private val persistence: GachaPersistence? = null,
    initialState: GachaState? = null,
) {
    private val audioSeq = AtomicLong(0L)
    private val figureSeq = AtomicLong(0L)

    private val _state: MutableStateFlow<GachaState>
    val state: StateFlow<GachaState>

    init {
        val restored = if (initialState != null) {
            initialState
        } else {
            val snap = persistence?.load()
            if (snap != null) {
                figureSeq.set(snap.placedFigures.size.toLong())
                GachaState(
                    totalPulls = snap.totalPulls,
                    pity = snap.pity,
                    collectionCounts = snap.collectionCounts,
                    placedFigures = snap.placedFigures,
                    celebrationUnlocked = snap.celebrationUnlocked,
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
        GachaAction.CrackActiveCapsule,
        is GachaAction.SpawnFromCabinet,
        is GachaAction.MovePlacedFigure,
        is GachaAction.BindAnchorUuid,
        GachaAction.ArrangeFiguresOnDesk,
        GachaAction.ClearDeskFigures,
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
        is GachaAction.BindAnchorUuid -> handleBindAnchor(state, action.instanceId, action.anchorUuid)
        is GachaAction.TapPlacedFigure -> handleTapFigure(state, action.instanceId)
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
        is GachaAction.SetCleanRecordMode -> state.copy(
            cleanRecordMode = action.enabled,
            lastAudioCue = nextCue(AssetManifest.Audio.SFX_UI_CLICK),
        )
        is GachaAction.SetBgmEnabled -> state.copy(bgmEnabled = action.enabled)
        is GachaAction.SetSfxEnabled -> state.copy(sfxEnabled = action.enabled)
        GachaAction.DismissRevealBanner -> state.copy(lastReveal = null)
        GachaAction.ResetSession -> GachaState(
            bgmEnabled = state.bgmEnabled,
            sfxEnabled = state.sfxEnabled,
            lastAudioCue = nextCue(AssetManifest.Audio.SFX_UI_CLICK),
        )
    }

    private fun handleDrawRequest(state: GachaState, count: Int): GachaState {
        val effectiveCollection = state.collectionCounts.toMutableMap()
        state.activeCapsule?.let { cap ->
            effectiveCollection[cap.figure] = (effectiveCollection[cap.figure] ?: 0) + 1
        }
        state.pendingQueue.forEach { cap ->
            effectiveCollection[cap.figure] = (effectiveCollection[cap.figure] ?: 0) + 1
        }

        val startingPullIndex = state.totalPulls + state.remainingCapsulesInBatch + 1
        val (rolled, nextPity) = engine.rollBatch(
            count = count,
            startingPullIndex = startingPullIndex,
            initialPity = state.pity,
            initialCollection = effectiveCollection,
        )

        val knobWorld = GachaSceneMath.stageLocalToWorld(
            GachaConstants.KNOB_LOCAL_POS,
            GachaConstants.TABLETOP_ANCHOR,
            GachaConstants.TABLETOP_SCALE,
        )

        if (state.phase == MachinePhase.IDLE && state.activeCapsule == null) {
            return state.copy(
                phase = MachinePhase.CRANKING,
                pity = nextPity,
                activeCapsule = rolled.first(),
                pendingQueue = state.pendingQueue + rolled.drop(1),
                knobCrankSeq = state.knobCrankSeq + 1L,
                lastAudioCue = nextCue(AssetManifest.Audio.SFX_KNOB_CRANK, knobWorld),
            )
        }

        return state.copy(
            pity = nextPity,
            pendingQueue = state.pendingQueue + rolled,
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

        val wasCelebrationUnlocked = state.celebrationUnlocked
        val nowCelebrationUnlocked = wasCelebrationUnlocked || engine.shouldUnlockCelebration(updatedCollection)
        val autoTriggerCelebration =
            (nowCelebrationUnlocked && !wasCelebrationUnlocked) || capsule.rarity == Rarity.SSR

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
        )

        val updatedPlaced = if (state.placedFigures.size >= GachaConstants.MAX_DESK_FIGURES) {
            state.placedFigures.drop(1) + newPlaced
        } else {
            state.placedFigures + newPlaced
        }

        val reveal = capsule.copy(isNewDiscovery = prevCount == 0)
        val openAudio = AssetManifest.Audio.openSfxForRarity(capsule.rarity)

        return state.copy(
            phase = MachinePhase.UNBOXING,
            totalPulls = state.totalPulls + 1,
            activeCapsule = null,
            lastReveal = reveal,
            collectionCounts = updatedCollection,
            placedFigures = updatedPlaced,
            celebrationUnlocked = nowCelebrationUnlocked,
            celebrationActive = state.celebrationActive || autoTriggerCelebration,
            unboxBurstSeq = state.unboxBurstSeq + 1L,
            unboxBurstRarity = capsule.rarity,
            lastAudioCue = nextCue(openAudio, spawnWorldPos),
        )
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
        val newPlaced = PlacedFigure(
            instanceId = "cab_${figureSeq.incrementAndGet()}_${figure.id}",
            figure = figure,
            worldPos = worldPos,
            worldQuat = GachaSceneMath.yawDegToQuat(yaw),
            scale = GachaConstants.DEFAULT_ROOM_FIGURE_SCALE,
            anchorUuid = null,
            dancePulseSeq = 1L,
        )
        val updated = if (state.placedFigures.size >= GachaConstants.MAX_DESK_FIGURES) {
            state.placedFigures.drop(1) + newPlaced
        } else {
            state.placedFigures + newPlaced
        }
        return state.copy(
            placedFigures = updated,
            lastAudioCue = nextCue(AssetManifest.Audio.SFX_PLACE_FIGURE, worldPos),
        )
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
        return state.copy(
            placedFigures = updated,
            lastAudioCue = nextCue(AssetManifest.Audio.SFX_PLACE_FIGURE, clamped),
        )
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
        var tappedPos: Vec3? = null
        val updated = state.placedFigures.map { fig ->
            if (fig.instanceId == instanceId) {
                tappedPos = fig.worldPos
                fig.copy(dancePulseSeq = fig.dancePulseSeq + 1L)
            } else {
                fig
            }
        }
        val pos = tappedPos ?: return state
        return state.copy(
            placedFigures = updated,
            lastAudioCue = nextCue(AssetManifest.Audio.SFX_PLACE_FIGURE, pos),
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
        return state.copy(
            placedFigures = arranged,
            lastAudioCue = nextCue(AssetManifest.Audio.SFX_UI_CLICK),
        )
    }
}
