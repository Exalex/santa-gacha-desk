package com.picoapp.santagachadesk.core

import com.picoapp.santagachadesk.contract.FigureId
import com.picoapp.santagachadesk.contract.GachaAction
import com.picoapp.santagachadesk.contract.GachaConstants
import com.picoapp.santagachadesk.contract.PityCounters
import com.picoapp.santagachadesk.contract.PlacedFigure
import com.picoapp.santagachadesk.contract.Quat4
import com.picoapp.santagachadesk.contract.RoomResonance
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

    @Test
    fun dioramaAndCabinetBasePosesPersistAcrossRestartAndRecallToDefault() {
        val tmpDir = createTempDir(prefix = "santa_gacha_v42_bases_")
        try {
            val saveFile = File(tmpDir, FileGachaPersistence.DEFAULT_FILE_NAME)
            val session1 = GachaStore(GachaEngine(Random(42)), persistence = FileGachaPersistence(saveFile))

            val customDioramaPos = Vec3(-0.75f, 0.82f, -1.10f)
            val customDioramaQuat = Quat4(0f, 0.25882f, 0f, 0.96593f) // +30 deg
            val customCabinetPos = Vec3(1.15f, 0.88f, -1.95f)
            val customCabinetQuat = Quat4(0f, -0.38268f, 0f, 0.92388f) // -45 deg

            session1.dispatch(GachaAction.MoveDioramaBase(customDioramaPos, customDioramaQuat))
            session1.dispatch(GachaAction.MoveCabinetBase(customCabinetPos, customCabinetQuat))
            session1.dispatch(GachaAction.BindBaseAnchorUuid(isCabinet = false, anchorUuid = "11111111-1111-1111-1111-111111111111"))
            session1.dispatch(GachaAction.BindBaseAnchorUuid(isCabinet = true, anchorUuid = "22222222-2222-2222-2222-222222222222"))

            // Simulate full app restart
            val session2 = GachaStore(GachaEngine(Random(42)), persistence = FileGachaPersistence(saveFile))
            val restored = session2.state.value

            assertEquals(customDioramaPos.x, restored.dioramaPose.worldPos.x, 1e-4f)
            assertEquals(customDioramaPos.y, restored.dioramaPose.worldPos.y, 1e-4f)
            assertEquals(customDioramaPos.z, restored.dioramaPose.worldPos.z, 1e-4f)
            assertEquals(customDioramaQuat.y, restored.dioramaPose.worldQuat.y, 1e-4f)
            assertEquals("11111111-1111-1111-1111-111111111111", restored.dioramaPose.anchorUuid)

            assertEquals(customCabinetPos.x, restored.cabinetPose.worldPos.x, 1e-4f)
            assertEquals(customCabinetPos.y, restored.cabinetPose.worldPos.y, 1e-4f)
            assertEquals(customCabinetPos.z, restored.cabinetPose.worldPos.z, 1e-4f)
            assertEquals(customCabinetQuat.y, restored.cabinetPose.worldQuat.y, 1e-4f)
            assertEquals("22222222-2222-2222-2222-222222222222", restored.cabinetPose.anchorUuid)

            // 1-tap 归位 snaps both bases back to default eye-level framing
            session2.dispatch(GachaAction.RecallBasesToDefault)
            val recalled = session2.state.value
            assertEquals(com.picoapp.santagachadesk.contract.GachaConstants.DEFAULT_DIORAMA_POSE, recalled.dioramaPose)
            assertEquals(com.picoapp.santagachadesk.contract.GachaConstants.DEFAULT_CABINET_POSE, recalled.cabinetPose)
        } finally {
            tmpDir.deleteRecursively()
        }
    }

    @Test
    fun v7CoinsHiddenEditionsResonancesAndGrandFinalePersistAcrossRestart() {
        val tmpDir = createTempDir(prefix = "santa_gacha_v7_test_")
        try {
            val saveFile = File(tmpDir, FileGachaPersistence.DEFAULT_FILE_NAME)
            val persistence = FileGachaPersistence(saveFile)

            // 1. Verify V7 snapshot roundtrip (coins, hidden editions, resonances, isHidden placed figure, grand finale)
            val snap = PersistedGachaSnapshot(
                totalPulls = 22,
                starlightCoins = 37,
                pity = PityCounters(pullsSinceSrOrHigher = 1, pullsSinceSsr = 2, pullsSinceHidden = 7),
                collectionCounts = FigureId.entries.associateWith { 2 },
                hiddenCollectionCounts = mapOf(FigureId.AURORA_TREE to 1, FigureId.SNOWMAN to 2),
                discoveredResonances = setOf(RoomResonance.AURORA_ROYALTY, RoomResonance.WINTER_HEARTH),
                placedFigures = listOf(
                    PlacedFigure(
                        instanceId = "sp_fig_1",
                        figure = FigureId.AURORA_TREE,
                        worldPos = Vec3(-0.30f, 0.92f, -0.95f),
                        isHiddenEdition = true,
                    ),
                ),
                celebrationUnlocked = true,
                grandFinaleUnlocked = true,
            )
            persistence.save(snap)

            var fakeNowMs = 10_000L
            val store = GachaStore(
                engine = GachaEngine(Random(77)),
                persistence = FileGachaPersistence(saveFile),
                clockMs = { fakeNowMs },
            )
            val restored = store.state.value
            assertEquals(37, restored.starlightCoins)
            assertEquals(7, restored.pity.pullsSinceHidden)
            assertEquals(2, restored.hiddenUniqueCount)
            assertEquals(setOf(RoomResonance.AURORA_ROYALTY, RoomResonance.WINTER_HEARTH), restored.discoveredResonances)
            assertTrue(restored.grandFinaleUnlocked)
            assertTrue(restored.grandFinaleActive)
            assertTrue(restored.placedFigures.first().isHiddenEdition)

            // 2. Petting a Hidden SP figure awards +8 coins (and respects 5s cooldown!)
            store.dispatch(GachaAction.TapPlacedFigure("sp_fig_1"))
            assertEquals(37 + GachaConstants.HIDDEN_PET_COIN_REWARD, store.state.value.starlightCoins)
            fakeNowMs += 2000L
            store.dispatch(GachaAction.TapPlacedFigure("sp_fig_1"))
            assertEquals(37 + GachaConstants.HIDDEN_PET_COIN_REWARD, store.state.value.starlightCoins)

            // 3. Tapping Flying Santa overhead awards +10 coins!
            store.dispatch(GachaAction.TapFlyingSanta)
            assertEquals(
                37 + GachaConstants.HIDDEN_PET_COIN_REWARD + GachaConstants.SANTA_TAP_BONUS_COINS,
                store.state.value.starlightCoins,
            )

            // 4. Verify backward compatibility with legacy V4 JSON (missing V7 fields -> gets 20 coins & derives finale!)
            val legacyV4Json = """
                {
                  "version": 4,
                  "totalPulls": 12,
                  "pullsSinceSr": 1,
                  "pullsSinceSsr": 2,
                  "celebrationUnlocked": true,
                  "collection": {
                    "aurora_tree": 2, "golden_sleigh": 1, "nutcracker": 1, "reindeer": 2,
                    "mini_cabin": 1, "gingerbread": 2, "snowman": 1, "candy_bell": 2
                  },
                  "placedFigures": []
                }
            """.trimIndent()
            val decodedLegacy = GachaJsonCodec.decode(legacyV4Json)
            assertEquals(GachaConstants.INITIAL_STARLIGHT_COINS, decodedLegacy.starlightCoins)
            assertTrue("Legacy 8/8 save must auto-unlock V7 Grand Finale", decodedLegacy.grandFinaleUnlocked)
        } finally {
            tmpDir.deleteRecursively()
        }
    }
}
