package com.picoapp.santagachadesk.scene

import com.picoapp.santagachadesk.contract.GachaConstants
import com.picoapp.santagachadesk.contract.Quat4
import com.picoapp.santagachadesk.contract.SpaceMode
import com.picoapp.santagachadesk.contract.Vec3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

data class StagePose(
    val scale: Float,
    val position: Vec3,
    val yawDeg: Float,
)

/**
 * Pure-JVM spatial math & animation curves for Santa Gacha Desk V3.
 */
object GachaSceneMath {
    const val DEFAULT_TRANSITION_SPEED: Float = 6.5f
    const val KNOB_CRANK_DURATION_SEC: Float = 0.72f
    const val UNBOX_CINEMATIC_DURATION_SEC: Float = 1.45f

    // Generous full-room world bounds (meters, Stage y=0 is floor)
    const val ROOM_BOUNDS_X: Float = 3.20f
    const val ROOM_BOUNDS_MIN_Y: Float = 0.05f
    const val ROOM_BOUNDS_MAX_Y: Float = 2.40f
    const val ROOM_BOUNDS_MIN_Z: Float = -3.40f
    const val ROOM_BOUNDS_MAX_Z: Float = 1.80f

    fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t.coerceIn(0f, 1f)

    fun expSmoothingAlpha(dtSec: Float, speed: Float): Float {
        if (dtSec <= 0f || speed <= 0f) return 0f
        return (1.0 - exp((-speed * dtSec).toDouble())).toFloat().coerceIn(0f, 1f)
    }

    fun normalizeYawDeg(yawDeg: Float): Float {
        var y = yawDeg % 360f
        if (y > 180f) y -= 360f
        if (y < -180f) y += 360f
        return y
    }

    fun yawDegToQuat(yawDeg: Float): Quat4 {
        val half = yawDeg * (PI.toFloat() / 360f)
        return Quat4(0f, sin(half), 0f, cos(half))
    }

    fun quatToYawDeg(q: Quat4): Float {
        val sinyCosp = 2.0 * (q.w * q.y + q.x * q.z)
        val cosyCosp = 1.0 - 2.0 * (q.y * q.y + q.z * q.z)
        return normalizeYawDeg((atan2(sinyCosp, cosyCosp) * 180.0 / PI).toFloat())
    }

    fun stageLocalToWorld(local: Vec3, anchor: Vec3, scale: Float): Vec3 = Vec3(
        x = anchor.x + local.x * scale,
        y = anchor.y + local.y * scale,
        z = anchor.z + local.z * scale,
    )

    fun targetStagePose(mode: SpaceMode, yawDeg: Float): StagePose = when (mode) {
        SpaceMode.TABLETOP -> StagePose(
            scale = GachaConstants.TABLETOP_SCALE,
            position = GachaConstants.TABLETOP_ANCHOR,
            yawDeg = normalizeYawDeg(yawDeg),
        )
        SpaceMode.ROOM_SCALE -> StagePose(
            scale = GachaConstants.ROOM_SCALE,
            position = GachaConstants.ROOM_ANCHOR,
            yawDeg = normalizeYawDeg(yawDeg),
        )
    }

    fun stepStagePose(
        current: StagePose,
        target: StagePose,
        dtSec: Float,
        speed: Float = DEFAULT_TRANSITION_SPEED,
    ): StagePose {
        val alpha = expSmoothingAlpha(dtSec, speed)
        val deltaYaw = normalizeYawDeg(target.yawDeg - current.yawDeg)
        return StagePose(
            scale = lerp(current.scale, target.scale, alpha),
            position = Vec3(
                x = lerp(current.position.x, target.position.x, alpha),
                y = lerp(current.position.y, target.position.y, alpha),
                z = lerp(current.position.z, target.position.z, alpha),
            ),
            yawDeg = normalizeYawDeg(current.yawDeg + deltaYaw * alpha),
        )
    }

    /**
     * Smooth ease-in-out crank rotation from 0° to -360° (clockwise facing user).
     */
    fun evaluateKnobAngleDeg(progress01: Float): Float {
        val t = progress01.coerceIn(0f, 1f)
        val eased = t * t * (3f - 2f * t)
        return -360f * eased
    }

    /**
     * Parabolic bounce trajectory of split-half capsule dropping from chute onto tray.
     */
    fun evaluateCapsuleDropPos(progress01: Float): Vec3 {
        val t = progress01.coerceIn(0f, 1f)
        val start = GachaConstants.CHUTE_START_POS
        val end = GachaConstants.CAPSULE_TRAY_POS
        val x = lerp(start.x, end.x, t)
        val z = lerp(start.z, end.z, t)
        val baseY = lerp(start.y, end.y + GachaConstants.CAPSULE_SPLIT_RADIUS, t * t)
        val bounce = if (t > 0.65f) {
            val bt = (t - 0.65f) / 0.35f
            sin(bt * PI.toFloat()) * 0.015f
        } else {
            0f
        }
        return Vec3(x, baseY + bounce, z)
    }

    /**
     * Evaluates physical gift lid pop-off animation (`progress01` in 0..1):
     * returns Triple(localPosOffset, pitchDeg, yawDeg).
     */
    fun evaluateGiftLidPop(progress01: Float): Triple<Vec3, Float, Float> {
        val t = progress01.coerceIn(0f, 1f)
        val easeOut = 1f - (1f - t) * (1f - t)
        val liftY = GachaConstants.UNBOX_GIFT_LID_SEAT_OFFSET.y + easeOut * 0.145f
        val driftZ = -easeOut * 0.055f
        val driftX = sin(t * PI.toFloat()) * 0.025f
        val pitchDeg = -easeOut * 72f
        val yawDeg = easeOut * 210f
        return Triple(Vec3(driftX, liftY, driftZ), pitchDeg, yawDeg)
    }

    /**
     * Cheerful hop + spin animation when a figure is unboxed or tapped in the room.
     */
    fun evaluateFigureDance(elapsedSec: Float, durationSec: Float = 0.85f): Pair<Float, Float> {
        if (elapsedSec <= 0f || elapsedSec >= durationSec) return 0f to 0f
        val t = (elapsedSec / durationSec).coerceIn(0f, 1f)
        val hop = abs(sin(t * 2f * PI.toFloat())) * (1f - t * 0.45f) * 0.065f
        val spin = sin(t * PI.toFloat()) * 360f
        return hop to spin
    }

    /**
     * Curated world-space gallery arc in front of & flanking the diorama/cabinet so newly unboxed
     * figures land cleanly at eye-to-table height (`y ~ 0.90m`) without ever colliding with the
     * gacha machine or cabinet!
     */
    fun defaultRoomSlotWorldPosition(slotIndex: Int): Vec3 {
        val curated = arrayOf(
            Vec3(-0.44f, 0.90f, -0.82f),
            Vec3(0.28f, 0.90f, -0.80f),
            Vec3(-0.18f, 0.90f, -0.76f),
            Vec3(0.06f, 0.90f, -0.74f),
            Vec3(-0.62f, 0.90f, -0.86f),
            Vec3(0.46f, 0.90f, -0.86f),
            Vec3(-0.32f, 0.90f, -0.68f),
            Vec3(0.20f, 0.90f, -0.68f),
        )
        if (slotIndex in curated.indices) {
            return clampRoomWorldPosition(curated[slotIndex])
        }
        val extra = slotIndex - curated.size
        val row = extra / 6
        val col = extra % 6
        val x = -0.55f + col * 0.22f
        val z = -0.62f + row * 0.18f
        return clampRoomWorldPosition(Vec3(x, 0.90f, z))
    }

    fun defaultRoomSlotYawDeg(slotIndex: Int): Float {
        val pos = defaultRoomSlotWorldPosition(slotIndex)
        return (-pos.x * 28f).coerceIn(-35f, 35f)
    }

    fun clampRoomWorldPosition(pos: Vec3): Vec3 = Vec3(
        x = pos.x.coerceIn(-ROOM_BOUNDS_X, ROOM_BOUNDS_X),
        y = pos.y.coerceIn(ROOM_BOUNDS_MIN_Y, ROOM_BOUNDS_MAX_Y),
        z = pos.z.coerceIn(ROOM_BOUNDS_MIN_Z, ROOM_BOUNDS_MAX_Z),
    )
}
