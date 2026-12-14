package com.picoapp.santagachadesk.scene

import com.picoapp.santagachadesk.contract.GachaConstants
import com.picoapp.santagachadesk.contract.SpaceMode
import com.picoapp.santagachadesk.contract.Vec3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GachaSceneMathTest {

    @Test
    fun knobRotationCompletesFullTurnSmoothly() {
        assertEquals(0f, GachaSceneMath.evaluateKnobAngleDeg(0f), 1e-4f)
        assertEquals(-180f, GachaSceneMath.evaluateKnobAngleDeg(0.5f), 1e-3f)
        assertEquals(-360f, GachaSceneMath.evaluateKnobAngleDeg(1f), 1e-4f)
    }

    @Test
    fun capsuleDropStartsAtChuteAndLandsOnTray() {
        val start = GachaSceneMath.evaluateCapsuleDropPos(0f)
        val end = GachaSceneMath.evaluateCapsuleDropPos(1f)
        assertEquals(GachaConstants.CHUTE_START_POS.x, start.x, 1e-4f)
        assertEquals(GachaConstants.CHUTE_START_POS.y, start.y, 1e-4f)
        assertEquals(GachaConstants.CAPSULE_TRAY_POS.x, end.x, 1e-4f)
        assertEquals(
            GachaConstants.CAPSULE_TRAY_POS.y + GachaConstants.CAPSULE_SPLIT_RADIUS,
            end.y,
            1e-4f,
        )
        assertEquals(GachaConstants.CAPSULE_TRAY_POS.z, end.z, 1e-4f)
    }

    @Test
    fun giftLidPopLiftsUpwardAndPitchesBackCleanly() {
        val (startPos, startPitch, _) = GachaSceneMath.evaluateGiftLidPop(0f)
        val (endPos, endPitch, endYaw) = GachaSceneMath.evaluateGiftLidPop(1f)
        assertEquals(GachaConstants.UNBOX_GIFT_LID_SEAT_OFFSET.y, startPos.y, 1e-4f)
        assertEquals(0f, startPitch, 1e-4f)
        assertTrue(endPos.y > startPos.y + 0.10f)
        assertTrue(endPitch < -50f)
        assertTrue(endYaw > 180f)
    }

    @Test
    fun roomClampRespectsFullRoomBoundsAndQuatYawRoundtrips() {
        val clamped = GachaSceneMath.clampRoomWorldPosition(Vec3(9f, -3f, 9f))
        assertEquals(GachaSceneMath.ROOM_BOUNDS_X, clamped.x, 1e-4f)
        assertEquals(GachaSceneMath.ROOM_BOUNDS_MIN_Y, clamped.y, 1e-4f)
        assertEquals(GachaSceneMath.ROOM_BOUNDS_MAX_Z, clamped.z, 1e-4f)

        val q = GachaSceneMath.yawDegToQuat(65f)
        assertEquals(65f, GachaSceneMath.quatToYawDeg(q), 0.1f)
    }

    @Test
    fun stagePoseLerpsTowardRoomScale() {
        val start = GachaSceneMath.targetStagePose(SpaceMode.TABLETOP, 0f)
        val target = GachaSceneMath.targetStagePose(SpaceMode.ROOM_SCALE, 90f)
        assertTrue("Tabletop anchor must be elevated to eye/chest level", start.position.y >= 0.80f)
        assertTrue("Tabletop hero scale must be >= 1.8x", start.scale >= 1.8f)
        assertTrue("Room scale must exceed tabletop scale", target.scale > start.scale)
        val mid = GachaSceneMath.stepStagePose(start, target, dtSec = 0.25f)
        assertTrue(mid.scale > start.scale && mid.scale < target.scale)
        assertTrue(mid.yawDeg > 0f && mid.yawDeg < 90f)
    }
}
