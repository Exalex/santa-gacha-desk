package com.picoapp.santagachadesk.core

import com.picoapp.santagachadesk.contract.FigureId
import com.picoapp.santagachadesk.contract.GachaAction
import com.picoapp.santagachadesk.contract.Quat4
import com.picoapp.santagachadesk.contract.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

class GachaPersistenceTest {

    @Test
    fun atomicSaveAndReloadRestoresExact6DoFPoseAnchorUuidAndCabinetCounts() {
        val tmpDir = createTempDir(prefix = "santa_gacha_v3_test_")
        try {
            val saveFile = File(tmpDir, FileGachaPersistence.DEFAULT_FILE_NAME)
            val persistence = FileGachaPersistence(saveFile)

            // Session 1: Pull 3 figures, move 2 to custom 6DoF room spots, bind a hardware anchor UUID
            val session1 = GachaStore(GachaEngine(Random(2026)), persistence = persistence)
            repeat(3) {
                session1.dispatch(GachaAction.RequestSingleDraw)
                session1.dispatch(GachaAction.CrankAnimationFinished)
                session1.dispatch(GachaAction.CrackActiveCapsule)
                session1.dispatch(GachaAction.FinishUnboxTransition)
            }

            val firstId = session1.state.value.placedFigures[0].instanceId
            val secondId = session1.state.value.placedFigures[1].instanceId
            val spotA = Vec3(-1.125f, 0.945f, -1.620f)
            val spotB = Vec3(1.340f, 1.280f, -0.920f)
            val quatB = Quat4(0f, 0.70711f, 0f, 0.70711f)
            val sampleUuid = "550e8400-e29b-41d4-a716-446655440000"

            session1.dispatch(GachaAction.MovePlacedFigure(firstId, spotA))
            session1.dispatch(GachaAction.MovePlacedFigure(secondId, spotB, quatB))
            session1.dispatch(GachaAction.BindAnchorUuid(firstId, sampleUuid))

            assertTrue("Persisted JSON file must exist on disk", saveFile.exists() && saveFile.length() > 0)

            // Session 2: Simulate full app force-stop & cold relaunch from the same file!
            val session2 = GachaStore(GachaEngine(Random(9999)), persistence = FileGachaPersistence(saveFile))
            val restored = session2.state.value

            assertEquals(3, restored.totalPulls)
            assertEquals(session1.state.value.collectionCounts, restored.collectionCounts)
            assertEquals(3, restored.placedFigures.size)

            val restoredFirst = restored.placedFigures.firstOrNull { it.instanceId == firstId }
            val restoredSecond = restored.placedFigures.firstOrNull { it.instanceId == secondId }
            assertNotNull(restoredFirst)
            assertNotNull(restoredSecond)

            assertEquals(spotA.x, restoredFirst!!.worldPos.x, 1e-4f)
            assertEquals(spotA.y, restoredFirst.worldPos.y, 1e-4f)
            assertEquals(spotA.z, restoredFirst.worldPos.z, 1e-4f)
            assertEquals(sampleUuid, restoredFirst.anchorUuid)

            assertEquals(spotB.x, restoredSecond!!.worldPos.x, 1e-4f)
            assertEquals(spotB.y, restoredSecond.worldPos.y, 1e-4f)
            assertEquals(spotB.z, restoredSecond.worldPos.z, 1e-4f)
            assertEquals(quatB.y, restoredSecond.worldQuat.y, 1e-4f)
            assertEquals(quatB.w, restoredSecond.worldQuat.w, 1e-4f)
            assertEquals(session1.state.value.celebrationUnlocked, restored.celebrationUnlocked)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun cabinetSlotSpecificationsCoverAllEightUniqueFigures() {
        val slots = com.picoapp.santagachadesk.contract.GachaConstants.CABINET_SLOTS
        assertEquals(8, slots.size)
        assertEquals(FigureId.entries.toSet(), slots.map { it.figure }.toSet())
    }
}
