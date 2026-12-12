package com.picoapp.santagachadesk.core

import com.picoapp.santagachadesk.contract.AssetManifest
import com.picoapp.santagachadesk.contract.FigureId
import com.picoapp.santagachadesk.contract.GachaAction
import com.picoapp.santagachadesk.contract.MachinePhase
import com.picoapp.santagachadesk.contract.Quat4
import com.picoapp.santagachadesk.contract.SpaceMode
import com.picoapp.santagachadesk.contract.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GachaStoreTest {

    @Test
    fun completeSingleDrawCrankUnboxAndRoomDecoratingLoop() {
        val store = GachaStore(GachaEngine(Random(1234)))

        assertEquals(MachinePhase.IDLE, store.state.value.phase)
        assertEquals(0, store.state.value.totalPulls)

        store.dispatch(GachaAction.RequestSingleDraw)
        assertEquals(MachinePhase.CRANKING, store.state.value.phase)
        assertNotNull(store.state.value.activeCapsule)
        assertEquals(AssetManifest.Audio.SFX_KNOB_CRANK, store.state.value.lastAudioCue?.assetPath)

        store.dispatch(GachaAction.CrankAnimationFinished)
        assertEquals(MachinePhase.CAPSULE_READY, store.state.value.phase)
        assertEquals(AssetManifest.Audio.SFX_CAPSULE_DROP, store.state.value.lastAudioCue?.assetPath)

        store.dispatch(GachaAction.CrackActiveCapsule)
        val afterUnbox = store.state.value
        assertEquals(MachinePhase.UNBOXING, afterUnbox.phase)
        assertEquals(1, afterUnbox.totalPulls)
        assertEquals(1, afterUnbox.uniqueCollectedCount)
        assertEquals(1, afterUnbox.placedFigures.size)
        assertNotNull(afterUnbox.lastReveal)
        assertTrue(afterUnbox.lastReveal!!.isNewDiscovery)

        store.dispatch(GachaAction.FinishUnboxTransition)
        assertEquals(MachinePhase.IDLE, store.state.value.phase)

        // Drag figure to custom world coordinates & rotate, then tap to dance
        val placedId = store.state.value.placedFigures.first().instanceId
        val customPos = Vec3(0.42f, 1.12f, -1.35f)
        val customQuat = Quat4(0f, 0.38268f, 0f, 0.92388f)
        store.dispatch(GachaAction.MovePlacedFigure(placedId, customPos, customQuat))
        assertEquals(customPos, store.state.value.placedFigures.first().worldPos)
        assertEquals(customQuat, store.state.value.placedFigures.first().worldQuat)

        val prevPulse = store.state.value.placedFigures.first().dancePulseSeq
        store.dispatch(GachaAction.TapPlacedFigure(placedId))
        assertEquals(prevPulse + 1L, store.state.value.placedFigures.first().dancePulseSeq)
    }

    @Test
    fun tenPullAdvancesQueueUpdatesCabinetSummaryAndUnlocksCelebration() {
        val store = GachaStore(GachaEngine(Random(99)))

        store.dispatch(GachaAction.RequestTenPull)
        assertEquals(MachinePhase.CRANKING, store.state.value.phase)
        assertEquals(10, store.state.value.remainingCapsulesInBatch)

        repeat(10) {
            store.dispatch(GachaAction.CrankAnimationFinished)
            store.dispatch(GachaAction.CrackActiveCapsule)
            store.dispatch(GachaAction.FinishUnboxTransition)
        }

        val finalState = store.state.value
        assertEquals(MachinePhase.IDLE, finalState.phase)
        assertEquals(10, finalState.totalPulls)
        assertEquals(10, finalState.placedFigures.size)
        assertTrue(finalState.hasAnySsr)
        assertTrue(finalState.celebrationUnlocked)
        assertTrue(finalState.celebrationActive)

        val summary = finalState.cabinetSummary()
        assertEquals(10, summary.totalOwnedCount)
        assertEquals(8, summary.totalCatalog)
        assertTrue(summary.ssrUnlocked >= 1)
        assertEquals(2, summary.ssrTotal)
        assertEquals(3, summary.srTotal)
        assertEquals(3, summary.rTotal)
    }

    @Test
    fun spawnFromCabinetOnlyAllowsUnlockedFigures() {
        val store = GachaStore(GachaEngine(Random(17)))

        // Locked figure cannot be summoned
        store.dispatch(GachaAction.SpawnFromCabinet(FigureId.AURORA_TREE))
        assertTrue(store.state.value.placedFigures.isEmpty())

        // Pull and unbox 1 figure -> now unlocked figure can be summoned directly from cabinet!
        store.dispatch(GachaAction.RequestSingleDraw)
        store.dispatch(GachaAction.CrankAnimationFinished)
        store.dispatch(GachaAction.CrackActiveCapsule)
        store.dispatch(GachaAction.FinishUnboxTransition)

        val unlockedFig = store.state.value.lastReveal!!.figure
        store.dispatch(GachaAction.SpawnFromCabinet(unlockedFig))
        assertEquals(2, store.state.value.placedFigures.size)
        assertEquals(unlockedFig, store.state.value.placedFigures.last().figure)
    }

    @Test
    fun cleanRecordModeAndSpaceModeToggleDoNotScatterPlacedFigures() {
        val store = GachaStore(GachaEngine(Random(5)))
        store.dispatch(GachaAction.RequestSingleDraw)
        store.dispatch(GachaAction.CrankAnimationFinished)
        store.dispatch(GachaAction.CrackActiveCapsule)
        store.dispatch(GachaAction.FinishUnboxTransition)

        val figId = store.state.value.placedFigures.first().instanceId
        val pinnedWorldPos = Vec3(-1.25f, 1.05f, -1.80f)
        store.dispatch(GachaAction.MovePlacedFigure(figId, pinnedWorldPos))

        // Switch SpaceMode and rotate machine -> room-placed world coordinate stays 100% unchanged!
        store.dispatch(GachaAction.SetSpaceMode(SpaceMode.ROOM_SCALE))
        store.dispatch(GachaAction.RotateStage(45f))
        assertEquals(SpaceMode.ROOM_SCALE, store.state.value.spaceMode)
        assertEquals(pinnedWorldPos, store.state.value.placedFigures.first().worldPos)

        store.dispatch(GachaAction.SetCleanRecordMode(true))
        assertTrue(store.state.value.cleanRecordMode)

        store.dispatch(GachaAction.DismissRevealBanner)
        assertNull(store.state.value.lastReveal)
    }
}
