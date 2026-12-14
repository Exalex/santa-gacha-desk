package com.picoapp.santagachadesk.scene

import android.util.Log
import com.pico.spatial.core.ecs.AnchorComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.anchor.AnchorTarget
import com.pico.spatial.core.lifecycle.Cancellable
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.sense.base.AnchorUpdate
import com.pico.spatial.sense.world.WorldTrackingManager
import com.pico.spatial.sense.world.WorldTrackingResult
import com.picoapp.santagachadesk.contract.PlacedFigure
import com.picoapp.santagachadesk.contract.Quat4
import com.picoapp.santagachadesk.contract.Vec3
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Dual-layer PICO OS 6 Spatial Anchor bridge for persistent 6DoF room coordinates.
 *
 * - Layer 1 (handled by `GachaStore` + `FileGachaPersistence`): Durable atomic JSON under
 *   `context.filesDir` immediately restores all placed figures at exact Stage `(pos, quat, scale)`.
 * - Layer 2 (handled here): On real PICO OS 6 headsets with `SPATIAL_DATA` permission, upgrades
 *   each placed figure with a hardware `WorldAnchor` + `AnchorComponent(CONTINUOUS)` so it stays
 *   locked to real physical furniture even across room walking & recentering. Gracefully degrades
 *   without throwing on Emulator or when spatial-data permission is ungranted.
 */
class RoomAnchorManager(
    private val onAnchorBound: (instanceId: String, anchorUuid: String?) -> Unit,
    private val onAnchorTransformUpdated: (anchorUuid: String, worldPos: Vec3) -> Unit,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var updateSubscription: Cancellable? = null

    fun startTrackingUpdates() {
        if (updateSubscription != null) return
        runCatching {
            updateSubscription = WorldTrackingManager.subscribeAnchorUpdate { update ->
                if (update.event == AnchorUpdate.Event.UPDATED) {
                    val pos = update.anchor.transform.position
                    onAnchorTransformUpdated(
                        update.anchor.anchorUUID.toString(),
                        Vec3(pos.x, pos.y, pos.z),
                    )
                }
            }
        }.onFailure { err ->
            Log.i(TAG, "WorldTrackingManager subscription unavailable (emulator/fallback): ${err.message}")
        }
    }

    /**
     * Attempts to load previously saved hardware WorldAnchors on startup and bind them to the
     * corresponding restored ECS entities on the main thread.
     */
    fun restoreAnchors(
        placedFigures: List<PlacedFigure>,
        entityLookup: (instanceId: String) -> Entity?,
    ) {
        val uuidToInstance = LinkedHashMap<UUID, String>()
        for (item in placedFigures) {
            val raw = item.anchorUuid ?: continue
            runCatching { UUID.fromString(raw) }.getOrNull()?.let { uuid ->
                uuidToInstance[uuid] = item.instanceId
            }
        }
        if (uuidToInstance.isEmpty()) return

        scope.launch {
            runCatching {
                when (val res = WorldTrackingManager.loadAnchor(uuidToInstance.keys.toTypedArray())) {
                    is WorldTrackingResult.Success -> {
                        val loaded = res.data ?: emptyArray()
                        Log.i(TAG, "Loaded ${loaded.size} hardware WorldAnchors on launch")
                        withContext(Dispatchers.Main) {
                            for (anchor in loaded) {
                                val instanceId = uuidToInstance[anchor.anchorUUID] ?: continue
                                val entity = entityLookup(instanceId) ?: continue
                                bindAnchorComponent(entity, anchor.anchorUUID)
                            }
                        }
                    }
                    is WorldTrackingResult.Error -> {
                        Log.i(TAG, "Hardware loadAnchor skipped (${res.errorMessage}); JSON pose remains authoritative")
                    }
                }
            }.onFailure { err ->
                Log.i(TAG, "Hardware loadAnchor unavailable: ${err.message}")
            }
        }
    }

    /**
     * Creates (or replaces) a hardware WorldAnchor at the figure's dropped 6DoF world pose.
     */
    fun persistAnchorForEntity(
        instanceId: String,
        previousAnchorUuid: String?,
        worldPos: Vec3,
        worldQuat: Quat4,
        entityProvider: () -> Entity?,
    ) {
        scope.launch {
            runCatching {
                if (!previousAnchorUuid.isNullOrBlank()) {
                    runCatching { UUID.fromString(previousAnchorUuid) }.getOrNull()?.let { oldUuid ->
                        WorldTrackingManager.removeAnchor(oldUuid)
                    }
                }
                val yawDeg = GachaSceneMath.quatToYawDeg(worldQuat)
                val result = WorldTrackingManager.createAnchor(
                    position = Vector3(worldPos.x, worldPos.y, worldPos.z),
                    rotation = EulerAngles(0f, yawDeg, 0f),
                    name = "santa_gacha_$instanceId",
                )
                when (result) {
                    is WorldTrackingResult.Success -> {
                        val created = result.data
                        if (created != null) {
                            val uuid = created.anchorUUID
                            Log.i(TAG, "Created WorldAnchor $uuid for $instanceId")
                            withContext(Dispatchers.Main) {
                                entityProvider()?.let { bindAnchorComponent(it, uuid) }
                            }
                            onAnchorBound(instanceId, uuid.toString())
                        }
                    }
                    is WorldTrackingResult.Error -> {
                        Log.i(TAG, "createAnchor fallback (${result.errorMessage}); using exact JSON Stage coords")
                        if (previousAnchorUuid != null) {
                            onAnchorBound(instanceId, null)
                        }
                    }
                }
            }.onFailure { err ->
                Log.i(TAG, "WorldTrackingManager unavailable: ${err.message}")
            }
        }
    }

    fun removeAnchors(uuids: List<String>) {
        if (uuids.isEmpty()) return
        scope.launch {
            for (raw in uuids) {
                runCatching {
                    WorldTrackingManager.removeAnchor(UUID.fromString(raw))
                }
            }
        }
    }

    fun dispose() {
        runCatching { updateSubscription?.cancel() }
        updateSubscription = null
        scope.cancel()
    }

    private fun bindAnchorComponent(entity: Entity, uuid: UUID) {
        runCatching {
            val comp = AnchorComponent(
                anchorTarget = AnchorTarget.createWorldAnchorTarget(uuid),
                trackingMode = AnchorComponent.TrackingMode.CONTINUOUS,
            ).apply {
                positionOffset = Vector3.ZERO
            }
            entity.components.set(comp)
        }.onFailure { err ->
            Log.w(TAG, "Failed to attach AnchorComponent for $uuid: ${err.message}")
        }
    }

    companion object {
        private const val TAG = "RoomAnchorManager"
    }
}
