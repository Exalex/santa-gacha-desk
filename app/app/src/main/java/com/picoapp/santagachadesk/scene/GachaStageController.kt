package com.picoapp.santagachadesk.scene

import android.util.Log
import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.Component
import com.pico.spatial.core.ecs.DirectionalLightComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EntityQueryCondition
import com.pico.spatial.core.ecs.ImageBasedLightComponent
import com.pico.spatial.core.ecs.ImageBasedLightSource
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.PointLightComponent
import com.pico.spatial.core.ecs.SceneUpdateContext
import com.pico.spatial.core.ecs.SpotLightComponent
import com.pico.spatial.core.ecs.System
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.event.SceneEvents
import com.pico.spatial.core.ecs.resource.ImageBasedLightingGenerationOption
import com.pico.spatial.core.ecs.resource.ImageBasedLightingSampleQuality
import com.pico.spatial.core.ecs.resource.TextureEncoding
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.lifecycle.Cancellable
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.picoapp.santagachadesk.contract.AssetManifest
import com.picoapp.santagachadesk.contract.FigureId
import com.picoapp.santagachadesk.contract.GachaAction
import com.picoapp.santagachadesk.contract.GachaConstants
import com.picoapp.santagachadesk.contract.GachaState
import com.picoapp.santagachadesk.contract.MachinePhase
import com.picoapp.santagachadesk.contract.Quat4
import com.picoapp.santagachadesk.contract.Rarity
import com.picoapp.santagachadesk.contract.Vec3
import com.picoapp.santagachadesk.scene.ProceduralGachaMeshes.toContract
import com.picoapp.santagachadesk.scene.ProceduralGachaMeshes.toSdk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlin.math.sin

class StageLerpComponent : Component() {
    var currentScale: Float = GachaConstants.TABLETOP_SCALE
    var targetScale: Float = GachaConstants.TABLETOP_SCALE
    var currentPos: Vec3 = GachaConstants.TABLETOP_ANCHOR
    var targetPos: Vec3 = GachaConstants.TABLETOP_ANCHOR
    var currentYawDeg: Float = 0f
    var targetYawDeg: Float = 0f

    fun snapTo(pose: StagePose) {
        currentScale = pose.scale
        targetScale = pose.scale
        currentPos = pose.position
        targetPos = pose.position
        currentYawDeg = pose.yawDeg
        targetYawDeg = pose.yawDeg
    }

    fun applyTarget(pose: StagePose) {
        targetScale = pose.scale
        targetPos = pose.position
        targetYawDeg = pose.yawDeg
    }

    override fun clone(): Component = StageLerpComponent().also {
        it.currentScale = currentScale
        it.targetScale = targetScale
        it.currentPos = currentPos
        it.targetPos = targetPos
        it.currentYawDeg = currentYawDeg
        it.targetYawDeg = targetYawDeg
    }
}

class FigureDanceComponent : Component() {
    var baseWorldPos: Vec3 = Vec3()
    var baseYawDeg: Float = 0f
    var baseScale: Float = GachaConstants.DEFAULT_ROOM_FIGURE_SCALE
    var danceElapsedSec: Float = 99f
    var idlePhaseOffset: Float = 0f
    var idleTimeSec: Float = 0f
    var isDragging: Boolean = false

    fun triggerDance() {
        danceElapsedSec = 0f
    }

    override fun clone(): Component = FigureDanceComponent().also {
        it.baseWorldPos = baseWorldPos
        it.baseYawDeg = baseYawDeg
        it.baseScale = baseScale
        it.danceElapsedSec = danceElapsedSec
        it.idlePhaseOffset = idlePhaseOffset
        it.idleTimeSec = idleTimeSec
        it.isDragging = isDragging
    }
}

class CabinetTurntableComponent : Component() {
    var yawDeg: Float = 0f
    var speedDegPerSec: Float = 32f

    override fun clone(): Component = CabinetTurntableComponent().also {
        it.yawDeg = yawDeg
        it.speedDegPerSec = speedDegPerSec
    }
}

/**
 * Per-frame ECS [System] running at headset refresh rate:
 * 1. Smoothly interpolates `machineStageRoot` between Tabletop and Room-Scale.
 * 2. Animates every room-placed figure's dance hop + festive breathing sway (in world space!).
 * 3. Slowly spins unlocked 3D collectible models inside the 3D Museum Display Cabinet!
 */
class GachaAnimationSystem : System() {
    override fun update(context: SceneUpdateContext) {
        val dt = context.deltaTime.coerceIn(0f, 0.1f)
        if (dt <= 0f) return

        // 1. Machine diorama scale/pose transition (never affects worldPlacedRoot!)
        val stageEntities = context.scene.queryEntity(
            EntityQueryCondition.hasComponent(StageLerpComponent::class.java),
        )
        for (entity in stageEntities) {
            val lerpComp = entity.components.get<StageLerpComponent>() ?: continue
            val next = GachaSceneMath.stepStagePose(
                current = StagePose(lerpComp.currentScale, lerpComp.currentPos, lerpComp.currentYawDeg),
                target = StagePose(lerpComp.targetScale, lerpComp.targetPos, lerpComp.targetYawDeg),
                dtSec = dt,
            )
            lerpComp.currentScale = next.scale
            lerpComp.currentPos = next.position
            lerpComp.currentYawDeg = next.yawDeg

            entity.components.get<TransformComponent>()?.apply {
                position = next.position.toSdk()
                scaleVector = Vector3(next.scale, next.scale, next.scale)
                eulerAngles = EulerAngles(0f, next.yawDeg, 0f)
            }
        }

        // 2. Independent world-space placed collectible figures
        val figureEntities = context.scene.queryEntity(
            EntityQueryCondition.hasComponent(FigureDanceComponent::class.java),
        )
        for (entity in figureEntities) {
            val comp = entity.components.get<FigureDanceComponent>() ?: continue
            if (comp.isDragging) continue
            comp.idleTimeSec += dt
            if (comp.danceElapsedSec < 1.0f) {
                comp.danceElapsedSec += dt
            }
            val (hopY, extraYaw) = GachaSceneMath.evaluateFigureDance(comp.danceElapsedSec)
            val gentleSway = sin(comp.idleTimeSec * 2.0f + comp.idlePhaseOffset) * 2.5f
            entity.components.get<TransformComponent>()?.apply {
                position = Vector3(comp.baseWorldPos.x, comp.baseWorldPos.y + hopY, comp.baseWorldPos.z)
                eulerAngles = EulerAngles(0f, comp.baseYawDeg + extraYaw, gentleSway)
                scaleVector = Vector3(comp.baseScale, comp.baseScale, comp.baseScale)
            }
        }

        // 3. 3D Museum Display Cabinet shelf turntables
        val cabinetSpinners = context.scene.queryEntity(
            EntityQueryCondition.hasComponent(CabinetTurntableComponent::class.java),
        )
        for (entity in cabinetSpinners) {
            val spin = entity.components.get<CabinetTurntableComponent>() ?: continue
            spin.yawDeg = (spin.yawDeg + spin.speedDegPerSec * dt) % 360f
            entity.components.get<TransformComponent>()?.eulerAngles = EulerAngles(0f, spin.yawDeg, 0f)
        }
    }
}

/**
 * V3 Root 3D MR Stage Controller for 《圣诞盲盒扭蛋机 MR》(Santa Gacha Desk).
 *
 * Strictly separates 3 sibling roots under `SpatialViewContent`:
 * 1. `machineStageRoot`: Winter Eco-Diorama + Luxury Brass/Crystal Gacha Machine + Knob + Physical Unboxing Stage
 * 2. `cabinetRoot`: True 3-Tier 3D Museum Display Cabinet with 8 live spinning collectible shelves
 * 3. `worldPlacedRoot`: Stage-origin (0,0,0) unscaled world container for persistent 6DoF placed room figures!
 */
class GachaStageController(
    private val dispatch: (GachaAction) -> Unit,
) {
    val machineStageRoot: Entity = Entity().apply { setName(STAGE_ROOT_NAME) }
    val cabinetRoot: Entity = Entity().apply { setName(CABINET_ROOT_NAME) }
    val worldPlacedRoot: Entity = Entity().apply { setName(WORLD_PLACED_ROOT_NAME) }

    private var iblTexture: TextureResource? = null
    private var iblEntity: Entity? = null
    private var studioLightsRoot: Entity? = null
    private var auroraSpotLight: Entity? = null

    private var stageLerp: StageLerpComponent? = null
    private var machineSubRoot: Entity? = null
    private var knobEntity: Entity? = null

    // Multi-part physical unboxing prototypes & live animated entities
    private var capsuleBottomProto: Entity? = null
    private val capsuleTopProtos = mutableMapOf<Rarity, Entity>()
    private val giftBaseProtos = mutableMapOf<Rarity, Entity>()
    private val giftLidProtos = mutableMapOf<Rarity, Entity>()
    private val figurePrototypes = mutableMapOf<FigureId, Entity>()

    private var activeCapsuleRoot: Entity? = null
    private var activeCapsuleTop: Entity? = null
    private var activeCapsuleBottom: Entity? = null
    private var activeGiftRoot: Entity? = null
    private var activeGiftLid: Entity? = null
    private var activeLightPillar: Entity? = null
    private var activeRisingFigure: Entity? = null

    // 3D Museum Cabinet 8-slot live displays
    private val cabinetSlotHolders = mutableMapOf<FigureId, Entity>()
    private val cabinetSlotUnlockedState = mutableMapOf<FigureId, Boolean>()

    // Independent world-space placed room figures
    private val placedEntities = LinkedHashMap<String, Entity>()
    private val lastDanceSeq = HashMap<String, Long>()

    private val particleEffects = GachaParticleEffects()
    private val anchorManager = RoomAnchorManager(
        onAnchorBound = { id, uuid -> dispatch(GachaAction.BindAnchorUuid(id, uuid)) },
        onAnchorTransformUpdated = { uuid, pos ->
            latestState.placedFigures.firstOrNull { it.anchorUuid == uuid }?.let { item ->
                dispatch(GachaAction.MovePlacedFigure(item.instanceId, pos))
            }
        },
    )

    private var updateSubscription: Cancellable? = null
    private var initialized: Boolean = false
    private var disposed: Boolean = false
    private var registeredSystemLocally: Boolean = false
    private var latestState: GachaState = GachaState()

    private var crankAnimTimerSec: Float = -1f
    private var unboxAnimTimerSec: Float = -1f
    private var capsuleHoverTimeSec: Float = 0f
    private var lastKnobSeq: Long = 0L
    private var lastUnboxBurstSeq: Long = 0L

    private var activeDragFigureId: String? = null
    private var activeDragPos: Vec3? = null
    private var activeRotateFigureId: String? = null
    private var activeRotateYawDeg: Float? = null

    suspend fun initialize(content: SpatialViewContent, initialState: GachaState) {
        if (initialized || disposed) return
        latestState = initialState
        registerSystem()
        registeredSystemLocally = true

        // 1. Load HDR IBL + ALL 26 high-poly PBR .glb models in PARALLEL off main thread (~4x faster startup!)
        val loadedAssets = coroutineScope {
            val iblDeferred = async(Dispatchers.IO) {
                runCatching {
                    TextureResource.load(
                        path = AssetManifest.STUDIO_HDR_ENVMAP,
                        loadType = LoadType.FROM_ASSETS,
                        option = ImageBasedLightingGenerationOption().apply {
                            desiredCubemapFaceSize = 128L
                            sampleQuality = ImageBasedLightingSampleQuality.NORMAL
                            textureEncoding = TextureEncoding.LINEAR
                        },
                    ).also { it.toGlobal() }
                }.onFailure { err ->
                    Log.w(TAG, "Local HDR IBL fallback: ${err.message}")
                }.getOrNull()
            }

            val dioramaDef = async(Dispatchers.IO) {
                ProceduralGachaMeshes.loadModelOrFallback(AssetManifest.Models.ECO_DIORAMA_BASE) {
                    ProceduralGachaMeshes.createDioramaFallback()
                }
            }
            val machineDef = async(Dispatchers.IO) {
                ProceduralGachaMeshes.loadModelOrFallback(AssetManifest.Models.GACHA_MACHINE) {
                    ProceduralGachaMeshes.createMachineFallback()
                }
            }
            val knobDef = async(Dispatchers.IO) {
                ProceduralGachaMeshes.loadModelOrFallback(AssetManifest.Models.GACHA_KNOB) {
                    ProceduralGachaMeshes.createKnobFallback()
                }
            }
            val cabinetDef = async(Dispatchers.IO) {
                ProceduralGachaMeshes.loadModelOrFallback(AssetManifest.Models.DISPLAY_CABINET) {
                    ProceduralGachaMeshes.createCabinetFallback()
                }
            }
            val capBottomDef = async(Dispatchers.IO) {
                ProceduralGachaMeshes.loadModelOrFallback(AssetManifest.Models.CAPSULE_BOTTOM) {
                    ProceduralGachaMeshes.createCapsuleFallback(Rarity.R)
                }
            }
            val capTopDefs = Rarity.entries.associateWith { r ->
                async(Dispatchers.IO) {
                    ProceduralGachaMeshes.loadModelOrFallback(AssetManifest.Models.capsuleTopForRarity(r)) {
                        ProceduralGachaMeshes.createCapsuleFallback(r)
                    }
                }
            }
            val giftBaseDefs = Rarity.entries.associateWith { r ->
                async(Dispatchers.IO) {
                    ProceduralGachaMeshes.loadModelOrFallback(AssetManifest.Models.giftBaseForRarity(r)) {
                        ProceduralGachaMeshes.createGiftBoxFallback(r, isLid = false)
                    }
                }
            }
            val giftLidDefs = Rarity.entries.associateWith { r ->
                async(Dispatchers.IO) {
                    ProceduralGachaMeshes.loadModelOrFallback(AssetManifest.Models.giftLidForRarity(r)) {
                        ProceduralGachaMeshes.createGiftBoxFallback(r, isLid = true)
                    }
                }
            }
            val figDefs = FigureId.entries.associateWith { fig ->
                async(Dispatchers.IO) {
                    ProceduralGachaMeshes.loadModelOrFallback(fig.modelAsset) {
                        ProceduralGachaMeshes.createFigureFallback(fig)
                    }
                }
            }

            // Await all parallel I/O tasks cleanly before mutating ECS on Main thread
            val ibl = iblDeferred.await()
            val diorama = dioramaDef.await()
            val machine = machineDef.await()
            val knob = knobDef.await()
            val cabinet = cabinetDef.await()
            val capBot = capBottomDef.await()
            val capTops = capTopDefs.mapValues { it.value.await() }
            val giftBases = giftBaseDefs.mapValues { it.value.await() }
            val giftLids = giftLidDefs.mapValues { it.value.await() }
            val figs = figDefs.mapValues { it.value.await() }

            LoadedV3Bundle(
                iblTex = ibl,
                dioramaModel = diorama,
                machineModel = machine,
                knobModel = knob,
                cabinetModel = cabinet,
                capBottom = capBot,
                capTops = capTops,
                giftBases = giftBases,
                giftLids = giftLids,
                figures = figs,
            )
        }

        iblTexture = loadedAssets.iblTex
        if (loadedAssets.iblTex != null) {
            val iblEnt = Entity().apply {
                setName("gacha_local_ibl")
                components.set(
                    ImageBasedLightComponent(
                        source = ImageBasedLightSource.Single(loadedAssets.iblTex),
                        intensityExponent = 6.5f,
                    ),
                )
            }
            content.addEntity(iblEnt)
            iblEntity = iblEnt
        }

        // 2. Mount the 3 strictly isolated top-level roots
        val initialPose = GachaSceneMath.targetStagePose(latestState.spaceMode, latestState.stageYawDeg)
        val lerpComp = StageLerpComponent().apply { snapTo(initialPose) }
        machineStageRoot.components.set(lerpComp)
        machineStageRoot.components.get<TransformComponent>()?.apply {
            position = initialPose.position.toSdk()
            scaleVector = Vector3(initialPose.scale, initialPose.scale, initialPose.scale)
            eulerAngles = EulerAngles(0f, initialPose.yawDeg, 0f)
        }
        stageLerp = lerpComp
        content.addEntity(machineStageRoot)

        cabinetRoot.components.get<TransformComponent>()?.apply {
            position = GachaConstants.CABINET_WORLD_POS.toSdk()
            eulerAngles = EulerAngles(0f, GachaConstants.CABINET_WORLD_YAW_DEG, 0f)
            scaleVector = Vector3(
                GachaConstants.CABINET_WORLD_SCALE,
                GachaConstants.CABINET_WORLD_SCALE,
                GachaConstants.CABINET_WORLD_SCALE,
            )
        }
        content.addEntity(cabinetRoot)

        // Independent Stage-origin world root for room-placed figures (NEVER scales/moves with machine!)
        worldPlacedRoot.components.get<TransformComponent>()?.apply {
            position = Vector3.ZERO
            scaleVector = Vector3(1f, 1f, 1f)
            eulerAngles = EulerAngles(0f, 0f, 0f)
        }
        content.addEntity(worldPlacedRoot)

        // 3. Layered AAA Studio + Holiday Lighting (Directional Key + Lantern Point + Spot)
        mountStudioLights(content)

        // 4. Mount Living Winter Eco-Diorama + Brass/Glass Gacha Machine + Knob
        val dioramaModel = loadedAssets.dioramaModel
        ProceduralGachaMeshes.attachIblReceiver(dioramaModel, iblEntity, 0.35f)
        machineStageRoot.addChild(dioramaModel)

        val lanternLight = Entity().apply {
            setName("diorama_lantern_point_light")
            components.get<TransformComponent>()?.position = GachaConstants.DIORAMA_LANTERN_BULB_LOCAL.toSdk()
            components.set(
                PointLightComponent(
                    color = Color4(1.0f, 0.78f, 0.42f, 1.0f),
                    intensity = 2600f,
                    attenuationRadius = 2.6f,
                ),
            )
        }
        machineStageRoot.addChild(lanternLight)

        val machineMount = Entity().apply {
            setName("gacha_machine_mount")
            components.get<TransformComponent>()?.position =
                Vector3(0f, GachaConstants.MACHINE_MOUNT_ON_DIORAMA_Y, 0f)
        }
        machineStageRoot.addChild(machineMount)
        machineSubRoot = machineMount

        val machineModel = loadedAssets.machineModel
        ProceduralGachaMeshes.attachIblReceiver(machineModel, iblEntity, 0.42f)
        val machineHolder = Entity().apply { setName(MACHINE_NAME) }
        machineHolder.addChild(machineModel)
        ProceduralGachaMeshes.attachBoxInteraction(machineHolder, Vector3(0.24f, 0.42f, 0.24f))
        machineMount.addChild(machineHolder)

        val knobModel = loadedAssets.knobModel
        ProceduralGachaMeshes.attachIblReceiver(knobModel, iblEntity, 0.45f)
        val knobHolder = Entity().apply {
            setName(KNOB_NAME)
            components.get<TransformComponent>()?.position = GachaConstants.KNOB_LOCAL_POS.toSdk()
        }
        knobHolder.addChild(knobModel)
        ProceduralGachaMeshes.attachSphereInteraction(knobHolder, radiusMeters = 0.048f)
        machineMount.addChild(knobHolder)
        knobEntity = knobHolder

        // 5. Mount 3D Museum Display Cabinet (`display_cabinet.glb`) + warm gallery lights
        val cabinetModel = loadedAssets.cabinetModel
        ProceduralGachaMeshes.attachIblReceiver(cabinetModel, iblEntity, 0.42f)
        cabinetRoot.addChild(cabinetModel)

        val cabinetLight = Entity().apply {
            setName("cabinet_gallery_light")
            components.get<TransformComponent>()?.position = Vector3(0f, 0.85f, 0.28f)
            components.set(
                PointLightComponent(
                    color = Color4(1.0f, 0.90f, 0.68f, 1.0f),
                    intensity = 2200f,
                    attenuationRadius = 2.4f,
                ),
            )
        }
        cabinetRoot.addChild(cabinetLight)

        // 6. Store preloaded prototypes
        capsuleBottomProto = loadedAssets.capBottom
        capsuleTopProtos.putAll(loadedAssets.capTops)
        giftBaseProtos.putAll(loadedAssets.giftBases)
        giftLidProtos.putAll(loadedAssets.giftLids)
        figurePrototypes.putAll(loadedAssets.figures)

        // 7. Build all 8 interactive shelves inside the 3D Museum Display Cabinet
        initializeCabinetShelves()

        // 8. GPU Particles mounted on machineStageRoot
        particleEffects.initialize(machineStageRoot)

        // 9. Subscribe per-frame animation timer
        updateSubscription?.cancel()
        updateSubscription = content.subscribe(SceneEvents.Update::class.java) { event ->
            if (!disposed) {
                tickAnimations(event.deltaTime.coerceIn(0f, 0.1f))
            }
        }

        initialized = true
        syncState(latestState)

        // 10. Start hardware WorldAnchor updates & attempt hardware anchor re-binding for restored items
        anchorManager.startTrackingUpdates()
        if (latestState.placedFigures.isNotEmpty()) {
            Log.i(TAG, "Restored ${latestState.placedFigures.size} persisted room figures at exact 6DoF poses")
            anchorManager.restoreAnchors(latestState.placedFigures) { id -> placedEntities[id] }
        }
    }

    fun syncState(state: GachaState) {
        val prevPlacedAnchors = latestState.placedFigures
            .mapNotNull { it.anchorUuid }
            .toSet()
        latestState = state
        if (!initialized || disposed) return

        // 1. Machine diorama Tabletop <-> Room-Scale lerp (cabinet & placed room figures stay rock-solid!)
        stageLerp?.applyTarget(GachaSceneMath.targetStagePose(state.spaceMode, state.stageYawDeg))

        // 2. Knob crank trigger -> spawn split capsule on chute
        if (state.knobCrankSeq > lastKnobSeq) {
            lastKnobSeq = state.knobCrankSeq
            crankAnimTimerSec = 0f
            state.activeCapsule?.let { spawnReadyCapsuleAndGift(it.rarity) }
        }

        // 3. Ensure active capsule + physical gift box exist in CAPSULE_READY
        if (state.phase == MachinePhase.CAPSULE_READY && activeGiftRoot == null && state.activeCapsule != null) {
            spawnReadyCapsuleAndGift(state.activeCapsule.rarity)
        } else if (state.activeCapsule == null && state.phase == MachinePhase.IDLE && unboxAnimTimerSec < 0f) {
            clearUnboxingStage()
        }

        // 4. Multi-stage physical unboxing trigger (lid pops, light pillar beams, 3D figure rises!)
        if (state.unboxBurstSeq > lastUnboxBurstSeq) {
            lastUnboxBurstSeq = state.unboxBurstSeq
            startPhysicalUnboxingReveal(
                rarity = state.unboxBurstRarity,
                figure = state.lastReveal?.figure,
            )
            particleEffects.triggerUnboxBurst(state.unboxBurstRarity)
        }

        // 5. Update Aurora spotlight & snowfall celebration
        updateCelebrationLighting(state.celebrationActive)
        particleEffects.syncEnvironment(state.spaceMode, state.celebrationActive)

        // 6. Sync 8 live 3D shelves inside the Museum Display Cabinet
        syncCabinetShelves(state)

        // 7. Sync independent world-space placed figures under worldPlacedRoot
        syncPlacedFigures(state, prevPlacedAnchors)
    }

    fun handleTap(hitEntity: Entity): Boolean {
        if (!initialized || disposed) return false

        // Tap active capsule OR physical gift box -> unwrap gift!
        if (findNamedAncestor(hitEntity, ACTIVE_CAPSULE_NAME) != null ||
            findNamedAncestor(hitEntity, ACTIVE_GIFT_NAME) != null
        ) {
            dispatch(GachaAction.CrackActiveCapsule)
            return true
        }

        // Tap brass knob -> crank or crack
        if (findNamedAncestor(hitEntity, KNOB_NAME) != null) {
            if (latestState.phase == MachinePhase.CAPSULE_READY) {
                dispatch(GachaAction.CrackActiveCapsule)
            } else {
                dispatch(GachaAction.RequestSingleDraw)
            }
            return true
        }

        // Tap an unlocked 3D shelf figure inside the Museum Display Cabinet -> summon copy into room!
        val cabSlot = findAncestorWithPrefix(hitEntity, CABINET_SLOT_PREFIX)
        if (cabSlot != null) {
            val figIdRaw = cabSlot.getName().removePrefix(CABINET_SLOT_PREFIX)
            val fig = FigureId.fromId(figIdRaw)
            if (fig != null && (latestState.collectionCounts[fig] ?: 0) > 0) {
                dispatch(GachaAction.SpawnFromCabinet(fig))
                return true
            }
        }

        // Tap any room-placed figure -> joyful dance hop + chime!
        val placedAncestor = findAncestorWithPrefix(hitEntity, PLACED_FIGURE_PREFIX)
        if (placedAncestor != null) {
            val instanceId = placedAncestor.getName().removePrefix(PLACED_FIGURE_PREFIX)
            dispatch(GachaAction.TapPlacedFigure(instanceId))
            return true
        }

        // Tap machine glass dome when idle -> crank draw
        if (findNamedAncestor(hitEntity, MACHINE_NAME) != null && latestState.phase == MachinePhase.IDLE) {
            dispatch(GachaAction.RequestSingleDraw)
            return true
        }
        return false
    }

    /**
     * Full-room 3D drag directly in Stage world coordinates (`worldPlacedRoot` has scale 1.0, yaw 0).
     */
    fun handleDragDelta(
        targetEntity: Entity?,
        deltaMetersX: Float,
        deltaMetersY: Float,
        deltaMetersZ: Float,
    ) {
        if (!initialized || disposed || targetEntity == null) return

        if (findNamedAncestor(targetEntity, KNOB_NAME) != null) {
            if (latestState.phase == MachinePhase.IDLE) {
                dispatch(GachaAction.RequestSingleDraw)
            }
            return
        }

        val figureEntity = findAncestorWithPrefix(targetEntity, PLACED_FIGURE_PREFIX) ?: return
        val instanceId = figureEntity.getName().removePrefix(PLACED_FIGURE_PREFIX)
        val dance = figureEntity.components.get<FigureDanceComponent>() ?: return

        dance.isDragging = true
        val cur = figureEntity.components.get<TransformComponent>()?.position?.toContract() ?: dance.baseWorldPos
        val next = GachaSceneMath.clampRoomWorldPosition(
            Vec3(cur.x + deltaMetersX, cur.y + deltaMetersY, cur.z + deltaMetersZ),
        )
        dance.baseWorldPos = next
        figureEntity.components.get<TransformComponent>()?.position = next.toSdk()
        activeDragFigureId = instanceId
        activeDragPos = next
    }

    fun handleDragEnd() {
        val figId = activeDragFigureId ?: return
        val finalPos = activeDragPos
        val entity = placedEntities[figId]
        val dance = entity?.components?.get<FigureDanceComponent>()
        dance?.isDragging = false
        activeDragFigureId = null
        activeDragPos = null

        if (finalPos != null) {
            val yaw = dance?.baseYawDeg ?: 0f
            val quat = GachaSceneMath.yawDegToQuat(yaw)
            val prevUuid = latestState.placedFigures.firstOrNull { it.instanceId == figId }?.anchorUuid
            dispatch(GachaAction.MovePlacedFigure(figId, finalPos, quat))
            anchorManager.persistAnchorForEntity(
                instanceId = figId,
                previousAnchorUuid = prevUuid,
                worldPos = finalPos,
                worldQuat = quat,
                entityProvider = { placedEntities[figId] },
            )
        }
    }

    /**
     * Two-handed spatial rotation for room-placed figures (`detectSpatialRotateGesture`).
     */
    fun handleRotateDelta(targetEntity: Entity?, deltaYawDeg: Float) {
        if (!initialized || disposed || targetEntity == null) return
        val figureEntity = findAncestorWithPrefix(targetEntity, PLACED_FIGURE_PREFIX) ?: return
        val instanceId = figureEntity.getName().removePrefix(PLACED_FIGURE_PREFIX)
        val dance = figureEntity.components.get<FigureDanceComponent>() ?: return

        dance.isDragging = true
        dance.baseYawDeg = GachaSceneMath.normalizeYawDeg(dance.baseYawDeg + deltaYawDeg)
        figureEntity.components.get<TransformComponent>()?.eulerAngles = EulerAngles(0f, dance.baseYawDeg, 0f)
        activeRotateFigureId = instanceId
        activeRotateYawDeg = dance.baseYawDeg
    }

    fun handleRotateEnd() {
        val figId = activeRotateFigureId ?: return
        val finalYaw = activeRotateYawDeg ?: return
        val entity = placedEntities[figId]
        val dance = entity?.components?.get<FigureDanceComponent>()
        dance?.isDragging = false
        activeRotateFigureId = null
        activeRotateYawDeg = null

        val pos = dance?.baseWorldPos
            ?: latestState.placedFigures.firstOrNull { it.instanceId == figId }?.worldPos
            ?: return
        val quat = GachaSceneMath.yawDegToQuat(finalYaw)
        val prevUuid = latestState.placedFigures.firstOrNull { it.instanceId == figId }?.anchorUuid
        dispatch(GachaAction.MovePlacedFigure(figId, pos, quat))
        anchorManager.persistAnchorForEntity(
            instanceId = figId,
            previousAnchorUuid = prevUuid,
            worldPos = pos,
            worldQuat = quat,
            entityProvider = { placedEntities[figId] },
        )
    }

    fun dispose() {
        if (disposed) return
        disposed = true
        initialized = false
        updateSubscription?.cancel()
        updateSubscription = null
        anchorManager.dispose()
        particleEffects.dispose()
        clearUnboxingStage()
        placedEntities.values.forEach { runCatching { it.destroy(recursively = true) } }
        placedEntities.clear()
        cabinetSlotHolders.clear()
        cabinetSlotUnlockedState.clear()
        capsuleBottomProto?.let { runCatching { it.destroy(recursively = true) } }
        capsuleTopProtos.values.forEach { runCatching { it.destroy(recursively = true) } }
        giftBaseProtos.values.forEach { runCatching { it.destroy(recursively = true) } }
        giftLidProtos.values.forEach { runCatching { it.destroy(recursively = true) } }
        figurePrototypes.values.forEach { runCatching { it.destroy(recursively = true) } }
        studioLightsRoot?.let { runCatching { it.destroy(recursively = true) } }
        iblEntity?.let { runCatching { it.destroy(recursively = true) } }
        iblTexture?.let { runCatching { it.close() } }
        runCatching { machineStageRoot.destroy(recursively = true) }
        runCatching { cabinetRoot.destroy(recursively = true) }
        runCatching { worldPlacedRoot.destroy(recursively = true) }
        if (registeredSystemLocally) {
            unregisterSystem()
            registeredSystemLocally = false
        }
    }

    private fun tickAnimations(dt: Float) {
        particleEffects.tick(dt)

        // 1. Crank dial + split capsule chute roll
        if (crankAnimTimerSec >= 0f) {
            crankAnimTimerSec += dt
            val progress = (crankAnimTimerSec / GachaSceneMath.KNOB_CRANK_DURATION_SEC).coerceIn(0f, 1f)
            val rollDeg = GachaSceneMath.evaluateKnobAngleDeg(progress)
            knobEntity?.components?.get<TransformComponent>()?.eulerAngles = EulerAngles(0f, 0f, rollDeg)

            val dropProgress = ((progress - 0.30f) / 0.70f).coerceIn(0f, 1f)
            activeCapsuleRoot?.let { cap ->
                cap.enabled = progress >= 0.30f
                if (cap.selfEnabled) {
                    val pos = GachaSceneMath.evaluateCapsuleDropPos(dropProgress)
                    cap.components.get<TransformComponent>()?.apply {
                        position = pos.toSdk()
                        eulerAngles = EulerAngles(dropProgress * 220f, dropProgress * 120f, 0f)
                    }
                }
            }
            activeGiftRoot?.let { gift ->
                val showGift = progress >= 0.85f
                gift.enabled = showGift
                if (showGift) {
                    val s = ((progress - 0.85f) / 0.15f).coerceIn(0.05f, 1f)
                    gift.components.get<TransformComponent>()?.scaleVector = Vector3(s, s, s)
                }
            }

            if (progress >= 1f) {
                crankAnimTimerSec = -1f
                knobEntity?.components?.get<TransformComponent>()?.eulerAngles = EulerAngles(0f, 0f, 0f)
                dispatch(GachaAction.CrankAnimationFinished)
            }
        }

        // 2. Waiting gift box & split capsule inviting pulse
        if (latestState.phase == MachinePhase.CAPSULE_READY) {
            capsuleHoverTimeSec += dt
            val bob = sin(capsuleHoverTimeSec * 3.8f) * 0.005f
            activeCapsuleRoot?.components?.get<TransformComponent>()?.apply {
                position = Vector3(
                    GachaConstants.CAPSULE_TRAY_POS.x,
                    GachaConstants.CAPSULE_TRAY_POS.y + GachaConstants.CAPSULE_SPLIT_RADIUS + 0.004f + bob,
                    GachaConstants.CAPSULE_TRAY_POS.z,
                )
                eulerAngles = EulerAngles(0f, (capsuleHoverTimeSec * 60f) % 360f, 0f)
            }
            activeGiftRoot?.let { gift ->
                gift.enabled = true
                val pulse = 1.0f + sin(capsuleHoverTimeSec * 4.5f) * 0.045f
                gift.components.get<TransformComponent>()?.apply {
                    position = Vector3(
                        GachaConstants.UNBOX_GIFT_LOCAL_POS.x,
                        GachaConstants.UNBOX_GIFT_LOCAL_POS.y + 0.006f + bob,
                        GachaConstants.UNBOX_GIFT_LOCAL_POS.z,
                    )
                    scaleVector = Vector3(pulse, pulse, pulse)
                    eulerAngles = EulerAngles(0f, sin(capsuleHoverTimeSec * 1.8f) * 14f, 0f)
                }
            }
        }

        // 3. Cinematic multi-stage physical gift unboxing animation!
        if (unboxAnimTimerSec >= 0f) {
            unboxAnimTimerSec += dt
            val t = (unboxAnimTimerSec / GachaSceneMath.UNBOX_CINEMATIC_DURATION_SEC).coerceIn(0f, 1f)

            // Stage A (0..0.48): Split capsule halves separate + silk gift lid lifts & flips open!
            val lidT = (t / 0.48f).coerceIn(0f, 1f)
            val (lidOffset, lidPitch, lidYaw) = GachaSceneMath.evaluateGiftLidPop(lidT)
            activeGiftLid?.components?.get<TransformComponent>()?.apply {
                position = lidOffset.toSdk()
                eulerAngles = EulerAngles(lidPitch, lidYaw, lidPitch * 0.35f)
            }
            activeCapsuleTop?.components?.get<TransformComponent>()?.apply {
                position = Vector3(0f, lidT * 0.045f, 0f)
                eulerAngles = EulerAngles(-lidT * 55f, lidT * 140f, 0f)
            }
            activeCapsuleBottom?.components?.get<TransformComponent>()?.apply {
                position = Vector3(0f, -lidT * 0.012f, 0f)
            }

            // Stage B (0.20..0.88): Rising glowing figure emerges from inside the hollow gift box!
            val figT = ((t - 0.18f) / 0.65f).coerceIn(0f, 1f)
            val easedFig = 1f - (1f - figT) * (1f - figT)
            activeRisingFigure?.let { rising ->
                rising.enabled = figT > 0.02f
                val s = 0.25f + easedFig * 0.90f
                rising.components.get<TransformComponent>()?.apply {
                    position = Vector3(0f, 0.025f + easedFig * 0.115f, 0f)
                    scaleVector = Vector3(s, s, s)
                    eulerAngles = EulerAngles(0f, easedFig * 360f, 0f)
                }
            }

            // Light pillar pulses brightly during reveal and fades out smoothly
            activeLightPillar?.let { pillar ->
                val pScale = if (t < 0.75f) (t / 0.25f).coerceIn(0.1f, 1.1f) else ((1f - t) / 0.25f).coerceIn(0.01f, 1f)
                pillar.components.get<TransformComponent>()?.scaleVector = Vector3(pScale, 1f, pScale)
            }

            if (t >= 1f) {
                unboxAnimTimerSec = -1f
                clearUnboxingStage()
                dispatch(GachaAction.FinishUnboxTransition)
            }
        }
    }

    private fun spawnReadyCapsuleAndGift(rarity: Rarity) {
        clearUnboxingStage()
        val mount = machineSubRoot ?: return

        // 1. Split-half capsule on chute/tray
        val capRoot = Entity().apply {
            setName(ACTIVE_CAPSULE_NAME)
            components.get<TransformComponent>()?.position = GachaConstants.CHUTE_START_POS.toSdk()
        }
        val capBot = cloneOrFallback(capsuleBottomProto) { ProceduralGachaMeshes.createCapsuleFallback(rarity) }
        val capTop = cloneOrFallback(capsuleTopProtos[rarity]) { ProceduralGachaMeshes.createCapsuleFallback(rarity) }
        ProceduralGachaMeshes.attachIblReceiver(capBot, iblEntity, 0.42f)
        ProceduralGachaMeshes.attachIblReceiver(capTop, iblEntity, 0.42f)
        capRoot.addChild(capBot)
        capRoot.addChild(capTop)
        ProceduralGachaMeshes.attachSphereInteraction(capRoot, radiusMeters = 0.048f)
        mount.addChild(capRoot)
        activeCapsuleRoot = capRoot
        activeCapsuleBottom = capBot
        activeCapsuleTop = capTop

        // 2. Multi-part physical textured gift box (base + separate silk-bow lid) in front of diorama
        val giftRoot = Entity().apply {
            setName(ACTIVE_GIFT_NAME)
            components.get<TransformComponent>()?.position = GachaConstants.UNBOX_GIFT_LOCAL_POS.toSdk()
            enabled = false
        }
        val baseModel = cloneOrFallback(giftBaseProtos[rarity]) { ProceduralGachaMeshes.createGiftBoxFallback(rarity, false) }
        val lidModel = cloneOrFallback(giftLidProtos[rarity]) { ProceduralGachaMeshes.createGiftBoxFallback(rarity, true) }.apply {
            components.get<TransformComponent>()?.position = GachaConstants.UNBOX_GIFT_LID_SEAT_OFFSET.toSdk()
        }
        ProceduralGachaMeshes.attachIblReceiver(baseModel, iblEntity, 0.42f)
        ProceduralGachaMeshes.attachIblReceiver(lidModel, iblEntity, 0.42f)
        giftRoot.addChild(baseModel)
        giftRoot.addChild(lidModel)
        ProceduralGachaMeshes.attachBoxInteraction(giftRoot, Vector3(0.11f, 0.12f, 0.11f))
        machineStageRoot.addChild(giftRoot)
        activeGiftRoot = giftRoot
        activeGiftLid = lidModel
        capsuleHoverTimeSec = 0f
    }

    private fun startPhysicalUnboxingReveal(rarity: Rarity, figure: FigureId?) {
        if (activeGiftRoot == null) {
            spawnReadyCapsuleAndGift(rarity)
        }
        val giftRoot = activeGiftRoot ?: return
        giftRoot.enabled = true
        unboxAnimTimerSec = 0f

        // Spawn glowing vertical rarity light pillar inside the open gift box
        activeLightPillar?.let { runCatching { it.destroy(recursively = true) } }
        val pillar = ProceduralGachaMeshes.createUnboxingLightPillar(rarity)
        giftRoot.addChild(pillar)
        activeLightPillar = pillar

        // Spawn rising hero collectible preview inside the gift box
        activeRisingFigure?.let { runCatching { it.destroy(recursively = true) } }
        if (figure != null) {
            val rising = cloneOrFallback(figurePrototypes[figure]) { ProceduralGachaMeshes.createFigureFallback(figure) }.apply {
                enabled = false
                components.get<TransformComponent>()?.position = Vector3(0f, 0.02f, 0f)
            }
            ProceduralGachaMeshes.attachIblReceiver(rising, iblEntity, 0.42f)
            giftRoot.addChild(rising)
            activeRisingFigure = rising
        }
    }

    private fun clearUnboxingStage() {
        activeCapsuleRoot?.let { runCatching { it.destroy(recursively = true) } }
        activeCapsuleRoot = null
        activeCapsuleTop = null
        activeCapsuleBottom = null
        activeGiftRoot?.let { runCatching { it.destroy(recursively = true) } }
        activeGiftRoot = null
        activeGiftLid = null
        activeLightPillar = null
        activeRisingFigure = null
    }

    private fun initializeCabinetShelves() {
        for (slot in GachaConstants.CABINET_SLOTS) {
            val holder = Entity().apply {
                setName("$CABINET_SLOT_PREFIX${slot.figure.id}")
                components.get<TransformComponent>()?.position = slot.localPos.toSdk()
            }
            ProceduralGachaMeshes.attachBoxInteraction(holder, Vector3(0.16f, 0.19f, 0.16f))
            cabinetRoot.addChild(holder)
            cabinetSlotHolders[slot.figure] = holder
            cabinetSlotUnlockedState[slot.figure] = false
            populateCabinetSlotVisual(slot, unlocked = false)
        }
    }

    private fun syncCabinetShelves(state: GachaState) {
        for (slot in GachaConstants.CABINET_SLOTS) {
            val unlocked = (state.collectionCounts[slot.figure] ?: 0) > 0
            if (cabinetSlotUnlockedState[slot.figure] != unlocked) {
                cabinetSlotUnlockedState[slot.figure] = unlocked
                populateCabinetSlotVisual(slot, unlocked)
            }
        }
    }

    private fun populateCabinetSlotVisual(slot: com.picoapp.santagachadesk.contract.CabinetSlotSpec, unlocked: Boolean) {
        val holder = cabinetSlotHolders[slot.figure] ?: return
        // Replace existing visual child cleanly
        holder.findEntity("slot_visual")?.let { old ->
            runCatching { old.destroy(recursively = true) }
        }
        val visualRoot = Entity().apply { setName("slot_visual") }
        if (unlocked) {
            val figModel = cloneOrFallback(figurePrototypes[slot.figure]) {
                ProceduralGachaMeshes.createFigureFallback(slot.figure)
            }
            ProceduralGachaMeshes.attachIblReceiver(figModel, iblEntity, 0.42f)
            visualRoot.addChild(figModel)
            visualRoot.components.get<TransformComponent>()?.scaleVector =
                Vector3(slot.figureScale, slot.figureScale, slot.figureScale)
            visualRoot.components.set(
                CabinetTurntableComponent().apply {
                    speedDegPerSec = if (slot.figure.rarity == Rarity.SSR) 40f else 26f
                },
            )
        } else {
            val holo = ProceduralGachaMeshes.createLockedCabinetHologram(slot.figure.rarity)
            visualRoot.addChild(holo)
            visualRoot.components.set(CabinetTurntableComponent().apply { speedDegPerSec = 18f })
        }
        holder.addChild(visualRoot)
    }

    private fun syncPlacedFigures(state: GachaState, prevAnchorUuids: Set<String>) {
        val desiredIds = state.placedFigures.mapTo(HashSet()) { it.instanceId }
        val toRemove = placedEntities.keys.filter { it !in desiredIds }
        for (id in toRemove) {
            placedEntities.remove(id)?.let { runCatching { it.destroy(recursively = true) } }
            lastDanceSeq.remove(id)
        }

        // Remove orphaned hardware WorldAnchors if user cleared desk
        val currentUuids = state.placedFigures.mapNotNull { it.anchorUuid }.toSet()
        val removedUuids = prevAnchorUuids.filter { it !in currentUuids }
        if (removedUuids.isNotEmpty()) {
            anchorManager.removeAnchors(removedUuids)
        }

        state.placedFigures.forEachIndexed { idx, placed ->
            var entity = placedEntities[placed.instanceId]
            val yawDeg = GachaSceneMath.quatToYawDeg(placed.worldQuat)
            if (entity == null) {
                val model = cloneOrFallback(figurePrototypes[placed.figure]) {
                    ProceduralGachaMeshes.createFigureFallback(placed.figure)
                }
                ProceduralGachaMeshes.attachIblReceiver(model, iblEntity, 0.42f)
                val holder = Entity().apply {
                    setName("$PLACED_FIGURE_PREFIX${placed.instanceId}")
                    components.get<TransformComponent>()?.apply {
                        position = placed.worldPos.toSdk()
                        eulerAngles = EulerAngles(0f, yawDeg, 0f)
                        scaleVector = Vector3(placed.scale, placed.scale, placed.scale)
                    }
                }
                holder.addChild(model)
                ProceduralGachaMeshes.attachSphereInteraction(holder, radiusMeters = 0.055f)
                val dance = FigureDanceComponent().apply {
                    baseWorldPos = placed.worldPos
                    baseYawDeg = yawDeg
                    baseScale = placed.scale
                    idlePhaseOffset = idx * 0.9f
                    triggerDance()
                }
                holder.components.set(dance)
                worldPlacedRoot.addChild(holder)
                placedEntities[placed.instanceId] = holder
                lastDanceSeq[placed.instanceId] = placed.dancePulseSeq
                entity = holder
            } else {
                val dance = entity.components.get<FigureDanceComponent>()
                if (dance != null && !dance.isDragging) {
                    dance.baseWorldPos = placed.worldPos
                    dance.baseYawDeg = yawDeg
                    dance.baseScale = placed.scale
                    if (placed.dancePulseSeq > (lastDanceSeq[placed.instanceId] ?: 0L)) {
                        lastDanceSeq[placed.instanceId] = placed.dancePulseSeq
                        dance.triggerDance()
                    }
                }
            }
        }
    }

    private fun mountStudioLights(content: SpatialViewContent) {
        val lightsRoot = Entity().apply { setName("gacha_studio_lights") }

        val dirKey = Entity().apply {
            setName("gacha_warm_directional_key")
            components.get<TransformComponent>()?.eulerAngles = EulerAngles(-42f, 32f, 0f)
            components.set(
                DirectionalLightComponent(
                    color = Color4(1.0f, 0.93f, 0.80f, 1.0f),
                    intensity = 18000f,
                    castsShadowEnabled = true,
                ),
            )
        }
        lightsRoot.addChild(dirKey)

        val spot = Entity().apply {
            setName("gacha_aurora_hero_spot")
            components.get<TransformComponent>()?.apply {
                position = Vector3(-0.30f, 2.35f, -0.45f)
                eulerAngles = EulerAngles(-52f, 10f, 0f)
            }
            components.set(
                SpotLightComponent(
                    color = Color4(0.32f, 0.94f, 1.0f, 1.0f),
                    intensity = 12000f,
                    attenuationRadius = 5.0f,
                    innerAngle = 25f,
                    outerAngle = 48f,
                    castsShadowEnabled = true,
                ),
            )
        }
        lightsRoot.addChild(spot)
        auroraSpotLight = spot

        content.addEntity(lightsRoot)
        studioLightsRoot = lightsRoot
    }

    private fun updateCelebrationLighting(celebrating: Boolean) {
        auroraSpotLight?.components?.set(
            SpotLightComponent(
                color = if (celebrating) Color4(0.18f, 0.98f, 0.90f, 1.0f) else Color4(0.86f, 0.92f, 1.0f, 1.0f),
                intensity = if (celebrating) 22000f else 11000f,
                attenuationRadius = if (celebrating) 6.5f else 5.0f,
                innerAngle = 25f,
                outerAngle = 50f,
                castsShadowEnabled = true,
            ),
        )
    }

    private fun cloneOrFallback(proto: Entity?, fallback: () -> Entity): Entity {
        if (proto == null) return fallback()
        return runCatching {
            proto.clone(Entity.CloneOptions(recursive = true, shouldShareMaterialInstance = true))
        }.getOrNull() ?: fallback()
    }

    private data class LoadedV3Bundle(
        val iblTex: TextureResource?,
        val dioramaModel: Entity,
        val machineModel: Entity,
        val knobModel: Entity,
        val cabinetModel: Entity,
        val capBottom: Entity,
        val capTops: Map<Rarity, Entity>,
        val giftBases: Map<Rarity, Entity>,
        val giftLids: Map<Rarity, Entity>,
        val figures: Map<FigureId, Entity>,
    )

    companion object {
        private const val TAG = "GachaStageV3"
        const val STAGE_ROOT_NAME = "santa_gacha_machine_root"
        const val CABINET_ROOT_NAME = "santa_gacha_cabinet_root"
        const val WORLD_PLACED_ROOT_NAME = "santa_gacha_world_placed_root"
        const val MACHINE_NAME = "gacha_machine_body"
        const val KNOB_NAME = "gacha_turn_knob"
        const val ACTIVE_CAPSULE_NAME = "gacha_active_capsule"
        const val ACTIVE_GIFT_NAME = "gacha_active_gift_box"
        const val CABINET_SLOT_PREFIX = "gacha_cabinet_slot_"
        const val PLACED_FIGURE_PREFIX = "gacha_placed_"

        private var activeSystemRefs: Int = 0

        @Synchronized
        fun registerSystem() {
            if (activeSystemRefs == 0) {
                System.register(GachaAnimationSystem::class.java)
            }
            activeSystemRefs++
        }

        @Synchronized
        fun unregisterSystem() {
            if (activeSystemRefs <= 0) return
            activeSystemRefs--
            if (activeSystemRefs == 0) {
                System.unregister(GachaAnimationSystem::class.java)
            }
        }

        fun findNamedAncestor(entity: Entity, targetName: String): Entity? {
            var cur: Entity? = entity
            var depth = 0
            while (cur != null && depth <= 12) {
                if (cur.getName() == targetName) return cur
                cur = cur.getParent()
                depth++
            }
            return null
        }

        fun findAncestorWithPrefix(entity: Entity, prefix: String): Entity? {
            var cur: Entity? = entity
            var depth = 0
            while (cur != null && depth <= 12) {
                if (cur.getName().startsWith(prefix)) return cur
                cur = cur.getParent()
                depth++
            }
            return null
        }
    }
}
