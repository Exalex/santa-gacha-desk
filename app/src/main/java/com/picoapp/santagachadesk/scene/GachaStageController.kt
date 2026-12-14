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
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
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
 * Drives living shimmer + energetic multi-axis counter-tumbling & spring jiggle on
 * `dome_capsules_a.glb` and `dome_capsules_b.glb` inside the crystal glass dome!
 */
class DomeTumbleComponent : Component() {
    var basePos: Vec3 = GachaConstants.DOME_CENTER_MACHINE_LOCAL
    var directionSign: Float = 1f
    var idleTimeSec: Float = 0f
    var turbulenceEnergy: Float = 0f // 0..1 decays smoothly after knob crank
    var pitchDeg: Float = 0f
    var yawDeg: Float = 0f
    var rollDeg: Float = 0f

    fun triggerTumbleImpulse(energy: Float = 1.0f) {
        turbulenceEnergy = energy.coerceIn(0f, 1.4f)
    }

    override fun clone(): Component = DomeTumbleComponent().also {
        it.basePos = basePos
        it.directionSign = directionSign
        it.idleTimeSec = idleTimeSec
        it.turbulenceEnergy = turbulenceEnergy
        it.pitchDeg = pitchDeg
        it.yawDeg = yawDeg
        it.rollDeg = rollDeg
    }
}

/**
 * Gently spins & shimmers every cloned `sp_golden_halo.glb` on Hidden SP / SSR+ collectibles.
 */
class HaloSpinComponent : Component() {
    var yawDeg: Float = 0f
    var phaseSec: Float = 0f

    override fun clone(): Component = HaloSpinComponent().also {
        it.yawDeg = yawDeg
        it.phaseSec = phaseSec
    }
}

/**
 * Drives the Grand Christmas Finale overhead flight of `flying_santa_sleigh.glb`
 * circling around the user's real living room ceiling with smooth sinusoidal glide,
 * tangential `+Z` heading alignment, climb pitch, and inward banking roll.
 */
class SantaFlightComponent : Component() {
    var active: Boolean = false
    // Start front-left (-117 deg) so Santa glides immediately across the upper-center hero view!
    var angleRad: Float = -2.05f

    override fun clone(): Component = SantaFlightComponent().also {
        it.active = active
        it.angleRad = angleRad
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

        // 4. Crystal glass dome counter-tumbling capsules (gentle shimmer in idle, turbulent swirl on crank!)
        val domeClusters = context.scene.queryEntity(
            EntityQueryCondition.hasComponent(DomeTumbleComponent::class.java),
        )
        for (entity in domeClusters) {
            val tumble = entity.components.get<DomeTumbleComponent>() ?: continue
            tumble.idleTimeSec += dt
            val e = tumble.turbulenceEnergy
            if (e > 0.001f) {
                tumble.turbulenceEnergy = (e - dt * 0.92f).coerceAtLeast(0f)
            }
            val dir = tumble.directionSign
            val yawSpeed = 10f * dir + 360f * dir * e
            val pitchSpeed = 240f * dir * e
            val rollSpeed = -185f * dir * e
            tumble.yawDeg = (tumble.yawDeg + yawSpeed * dt) % 360f
            tumble.pitchDeg = (tumble.pitchDeg + pitchSpeed * dt) % 360f
            tumble.rollDeg = (tumble.rollDeg + rollSpeed * dt) % 360f

            // Subtle idle hover + energetic spring jiggle during tumble (strictly inside glass dome!)
            val idleBob = sin(tumble.idleTimeSec * 2.2f + dir) * 0.0018f
            val jiggleY = sin(tumble.idleTimeSec * 28f * dir) * 0.0075f * e
            val jiggleX = sin(tumble.idleTimeSec * 23f + dir * 1.3f) * 0.0045f * e
            val pitchOut = if (e > 0.02f) tumble.pitchDeg else sin(tumble.idleTimeSec * 1.4f + dir) * 3.5f
            val rollOut = if (e > 0.02f) tumble.rollDeg else sin(tumble.idleTimeSec * 1.7f) * 3.0f

            entity.components.get<TransformComponent>()?.apply {
                position = Vector3(
                    tumble.basePos.x + jiggleX,
                    tumble.basePos.y + idleBob + jiggleY,
                    tumble.basePos.z,
                )
                eulerAngles = EulerAngles(pitchOut, tumble.yawDeg, rollOut)
            }
        }

        // 5. V7 Hidden SP / SSR+ Golden Halo Spin
        val haloEntities = context.scene.queryEntity(
            EntityQueryCondition.hasComponent(HaloSpinComponent::class.java),
        )
        for (entity in haloEntities) {
            val halo = entity.components.get<HaloSpinComponent>() ?: continue
            halo.phaseSec += dt
            halo.yawDeg = (halo.yawDeg + 48f * dt) % 360f
            val bob = sin(halo.phaseSec * 2.8f) * 0.003f
            entity.components.get<TransformComponent>()?.apply {
                position = Vector3(0f, bob, 0f)
                eulerAngles = EulerAngles(0f, halo.yawDeg, 0f)
            }
        }

        // 6. V7 Grand Finale Flying Santa & Reindeer Sleigh Overhead Flight
        val santaEntities = context.scene.queryEntity(
            EntityQueryCondition.hasComponent(SantaFlightComponent::class.java),
        )
        for (entity in santaEntities) {
            val flight = entity.components.get<SantaFlightComponent>() ?: continue
            if (!flight.active) continue
            val omega = GachaConstants.SANTA_ORBIT_ANGULAR_SPEED_RAD
            flight.angleRad = ((flight.angleRad + omega * dt) % (2.0 * PI).toFloat())
            val theta = flight.angleRad.toDouble()
            val c = GachaConstants.SANTA_ORBIT_CENTER
            val rx = GachaConstants.SANTA_ORBIT_RADIUS_X.toDouble()
            val rz = GachaConstants.SANTA_ORBIT_RADIUS_Z.toDouble()
            val ampY = GachaConstants.SANTA_ORBIT_AMP_Y.toDouble()

            val x = c.x + rx * cos(theta)
            val z = c.z + rz * sin(theta)
            val y = c.y + ampY * sin(2.0 * theta + 0.6)

            val vx = -rx * sin(theta) * omega
            val vz = rz * cos(theta) * omega
            val vy = 2.0 * ampY * cos(2.0 * theta + 0.6) * omega

            val yawDeg = (atan2(vx, vz) * 180.0 / PI).toFloat()
            val horizSpeed = hypot(vx, vz).coerceAtLeast(1e-4)
            val pitchDeg = (-atan2(vy, horizSpeed) * 180.0 / PI).toFloat().coerceIn(-16f, 16f)
            val bankRollDeg = -13f

            entity.components.get<TransformComponent>()?.apply {
                position = Vector3(x.toFloat(), y.toFloat(), z.toFloat())
                eulerAngles = EulerAngles(pitchDeg, yawDeg, bankRollDeg)
            }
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
    val holidayPadRoot: Entity = Entity().apply { setName(GRAB_PAD_NAME) }
    val cabinetPlaqueRoot: Entity = Entity().apply { setName(CABINET_PLAQUE_NAME) }
    val fortuneScrollRoot: Entity = Entity().apply { setName(FORTUNE_SCROLL_NAME) }
    val flyingSantaRoot: Entity = Entity().apply { setName(SANTA_SLEIGH_NAME) }

    private var holidayPadMeshHolder: Entity? = null
    private var holidayPadGrabCollider: Entity? = null
    private var fortuneScrollMeshHolder: Entity? = null
    private var santaMeshHolder: Entity? = null
    private var santaLanternLight: Entity? = null
    private var santaFlightComp: SantaFlightComponent? = null
    private var spGoldenHaloProto: Entity? = null

    private var iblTexture: TextureResource? = null
    private var iblEntity: Entity? = null
    private var studioLightsRoot: Entity? = null
    private var auroraSpotLight: Entity? = null
    private var starCrownLight: Entity? = null

    private var stageLerp: StageLerpComponent? = null
    private var machineSubRoot: Entity? = null
    private var knobEntity: Entity? = null
    private var domeTumbleA: DomeTumbleComponent? = null
    private var domeTumbleB: DomeTumbleComponent? = null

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
    private val cabinetSlotHiddenState = mutableMapOf<FigureId, Boolean>()

    // Independent world-space placed room figures
    private val placedEntities = LinkedHashMap<String, Entity>()
    private val lastDanceSeq = HashMap<String, Long>()
    private var lastResonanceBurstSeq: Long = 0L

    private val particleEffects = GachaParticleEffects()
    private val anchorManager = RoomAnchorManager(
        onAnchorBound = { id, uuid ->
            when (id) {
                "base_diorama" -> dispatch(GachaAction.BindBaseAnchorUuid(isCabinet = false, anchorUuid = uuid))
                "base_cabinet" -> dispatch(GachaAction.BindBaseAnchorUuid(isCabinet = true, anchorUuid = uuid))
                else -> dispatch(GachaAction.BindAnchorUuid(id, uuid))
            }
        },
        onAnchorTransformUpdated = { uuid, pos ->
            when {
                latestState.dioramaPose.anchorUuid == uuid -> dispatch(GachaAction.MoveDioramaBase(pos))
                latestState.cabinetPose.anchorUuid == uuid -> dispatch(GachaAction.MoveCabinetBase(pos))
                else -> latestState.placedFigures.firstOrNull { it.anchorUuid == uuid }?.let { item ->
                    dispatch(GachaAction.MovePlacedFigure(item.instanceId, pos))
                }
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
    private var activeDragBase: String? = null
    private var activeRotateFigureId: String? = null
    private var activeRotateYawDeg: Float? = null
    private var activeRotateBase: String? = null

    suspend fun initialize(content: SpatialViewContent, initialState: GachaState) {
        if (initialized || disposed) return
        latestState = initialState
        registerSystem()
        registeredSystemLocally = true

        // 1. Give Compose AttachmentPanels 250ms head-start so all 4 Android Surface textures
        //    upload cleanly to GPU BEFORE Vulkan/ANGLE GLB texture staging begins!
        delay(250L)

        // 2. Load HDR IBL + PBR .glb models off main thread, strictly throttled via Semaphore(4)
        //    so GPU staging buffers never starve:
        //    Stage A: 3 lightweight V6 diegetic 3D UI carriers first.
        //    Stage B: HDR IBL + remaining 28 scene/figure/capsule/gift .glb models (max 4 concurrent).
        val loadSemaphore = Semaphore(permits = 4)
        val loadedAssets = coroutineScope {
            fun loadThrottled(assetPath: String, fallback: () -> Entity) = async(Dispatchers.IO) {
                loadSemaphore.withPermit {
                    ProceduralGachaMeshes.loadModelOrFallback(assetPath, fallback)
                }
            }

            // Stage A: Prioritize the 3 lightweight V6 3D UI carriers
            val holidayPadDef = loadThrottled(AssetManifest.Models.HOLIDAY_CONTROL_PAD) {
                Entity().apply { setName("fallback_holiday_pad") }
            }
            val cabinetPlaqueDef = loadThrottled(AssetManifest.Models.CABINET_CREST_PLAQUE) {
                Entity().apply { setName("fallback_cabinet_plaque") }
            }
            val fortuneScrollDef = loadThrottled(AssetManifest.Models.FORTUNE_SCROLL_FRAME) {
                Entity().apply { setName("fallback_fortune_scroll") }
            }
            val holidayPad = holidayPadDef.await()
            val cabinetPlaque = cabinetPlaqueDef.await()
            val fortuneScroll = fortuneScrollDef.await()

            // Stage B: Remaining scene models + IBL throttled to 4 concurrent GPU uploads
            val iblDeferred = async(Dispatchers.IO) {
                loadSemaphore.withPermit {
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
            }

            val dioramaDef = loadThrottled(AssetManifest.Models.ECO_DIORAMA_BASE) {
                ProceduralGachaMeshes.createDioramaFallback()
            }
            val machineDef = loadThrottled(AssetManifest.Models.GACHA_MACHINE) {
                ProceduralGachaMeshes.createMachineFallback()
            }
            val knobDef = loadThrottled(AssetManifest.Models.GACHA_KNOB) {
                ProceduralGachaMeshes.createKnobFallback()
            }
            val domeCapsADef = loadThrottled(AssetManifest.Models.DOME_CAPSULES_A) {
                ProceduralGachaMeshes.createCapsuleFallback(Rarity.SR)
            }
            val domeCapsBDef = loadThrottled(AssetManifest.Models.DOME_CAPSULES_B) {
                ProceduralGachaMeshes.createCapsuleFallback(Rarity.SSR)
            }
            val cabinetDef = loadThrottled(AssetManifest.Models.DISPLAY_CABINET) {
                ProceduralGachaMeshes.createCabinetFallback()
            }
            val capBottomDef = loadThrottled(AssetManifest.Models.CAPSULE_BOTTOM) {
                ProceduralGachaMeshes.createCapsuleFallback(Rarity.R)
            }
            val capTopDefs = Rarity.entries.associateWith { r ->
                loadThrottled(AssetManifest.Models.capsuleTopForRarity(r)) {
                    ProceduralGachaMeshes.createCapsuleFallback(r)
                }
            }
            val giftBaseDefs = Rarity.entries.associateWith { r ->
                loadThrottled(AssetManifest.Models.giftBaseForRarity(r)) {
                    ProceduralGachaMeshes.createGiftBoxFallback(r, isLid = false)
                }
            }
            val giftLidDefs = Rarity.entries.associateWith { r ->
                loadThrottled(AssetManifest.Models.giftLidForRarity(r)) {
                    ProceduralGachaMeshes.createGiftBoxFallback(r, isLid = true)
                }
            }
            val figDefs = FigureId.entries.associateWith { fig ->
                loadThrottled(fig.modelAsset) {
                    ProceduralGachaMeshes.createFigureFallback(fig)
                }
            }
            val santaSleighDef = loadThrottled(AssetManifest.Models.FLYING_SANTA_SLEIGH) {
                Entity().apply { setName("fallback_santa_sleigh") }
            }
            val spHaloDef = loadThrottled(AssetManifest.Models.SP_GOLDEN_HALO) {
                Entity().apply { setName("fallback_sp_halo") }
            }

            // Await all Stage B I/O tasks cleanly before mutating ECS on Main thread
            val ibl = iblDeferred.await()
            val diorama = dioramaDef.await()
            val machine = machineDef.await()
            val knob = knobDef.await()
            val domeCapsA = domeCapsADef.await()
            val domeCapsB = domeCapsBDef.await()
            val cabinet = cabinetDef.await()
            val capBot = capBottomDef.await()
            val capTops = capTopDefs.mapValues { it.value.await() }
            val giftBases = giftBaseDefs.mapValues { it.value.await() }
            val giftLids = giftLidDefs.mapValues { it.value.await() }
            val figs = figDefs.mapValues { it.value.await() }
            val santaSleigh = santaSleighDef.await()
            val spHalo = spHaloDef.await()

            LoadedV3Bundle(
                iblTex = ibl,
                dioramaModel = diorama,
                machineModel = machine,
                knobModel = knob,
                domeCapsA = domeCapsA,
                domeCapsB = domeCapsB,
                cabinetModel = cabinet,
                holidayPadModel = holidayPad,
                cabinetPlaqueModel = cabinetPlaque,
                fortuneScrollModel = fortuneScroll,
                capBottom = capBot,
                capTops = capTops,
                giftBases = giftBases,
                giftLids = giftLids,
                figures = figs,
                santaSleighModel = santaSleigh,
                spGoldenHaloProto = spHalo,
            )
        }

        iblTexture = loadedAssets.iblTex
        if (loadedAssets.iblTex != null) {
            val iblEnt = Entity().apply {
                setName("gacha_local_ibl")
                components.set(
                    ImageBasedLightComponent(
                        source = ImageBasedLightSource.Single(loadedAssets.iblTex),
                        intensityExponent = 4.2f,
                    ),
                )
            }
            content.addEntity(iblEnt)
            iblEntity = iblEnt
        }

        // 2. Mount the 3 strictly isolated top-level roots using persisted 6DoF base poses!
        val initDioramaYaw = GachaSceneMath.quatToYawDeg(latestState.dioramaPose.worldQuat)
        val initialPose = StagePose(
            scale = if (latestState.spaceMode == com.picoapp.santagachadesk.contract.SpaceMode.ROOM_SCALE) {
                GachaConstants.ROOM_SCALE
            } else {
                latestState.dioramaPose.scale
            },
            position = latestState.dioramaPose.worldPos,
            yawDeg = initDioramaYaw,
        )
        val lerpComp = StageLerpComponent().apply { snapTo(initialPose) }
        machineStageRoot.components.set(lerpComp)
        machineStageRoot.components.get<TransformComponent>()?.apply {
            position = initialPose.position.toSdk()
            scaleVector = Vector3(initialPose.scale, initialPose.scale, initialPose.scale)
            eulerAngles = EulerAngles(0f, initialPose.yawDeg, 0f)
        }
        stageLerp = lerpComp
        content.addEntity(machineStageRoot)

        val initCabYaw = GachaSceneMath.quatToYawDeg(latestState.cabinetPose.worldQuat)
        cabinetRoot.components.get<TransformComponent>()?.apply {
            position = latestState.cabinetPose.worldPos.toSdk()
            eulerAngles = EulerAngles(0f, initCabYaw, 0f)
            scaleVector = Vector3(
                latestState.cabinetPose.scale,
                latestState.cabinetPose.scale,
                latestState.cabinetPose.scale,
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

        // 4. Mount Living Winter Eco-Diorama (0.28f envScale preserves sculpted glacier snow & baked AO!) + Grab Handle
        val dioramaModel = loadedAssets.dioramaModel
        ProceduralGachaMeshes.attachIblReceiver(dioramaModel, iblEntity, 0.28f)
        machineStageRoot.addChild(dioramaModel)

        val dioramaGrabBar = ProceduralGachaMeshes.createVisionGrabBar(
            name = GRAB_DIORAMA_NAME,
            widthMeters = 0.16f,
            colliderSize = Vector3(0.24f, 0.06f, 0.08f),
        ).apply {
            components.get<TransformComponent>()?.position = Vector3(0f, -0.022f, 0.25f)
        }
        machineStageRoot.addChild(dioramaGrabBar)

        // Cozy warm amber lantern glow tightly pooled right underneath the Victorian street lantern
        val lanternLight = Entity().apply {
            setName("diorama_lantern_point_light")
            components.get<TransformComponent>()?.position = GachaConstants.DIORAMA_LANTERN_BULB_LOCAL.toSdk()
            components.set(
                PointLightComponent(
                    color = Color4(1.0f, 0.72f, 0.30f, 1.0f),
                    intensity = 480f,
                    attenuationRadius = 0.65f,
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
        ProceduralGachaMeshes.attachIblReceiver(machineModel, iblEntity, 0.48f)
        val machineHolder = Entity().apply { setName(MACHINE_NAME) }
        machineHolder.addChild(machineModel)
        ProceduralGachaMeshes.attachBoxInteraction(machineHolder, Vector3(0.24f, 0.42f, 0.24f))
        machineMount.addChild(machineHolder)

        // Live counter-tumbling capsule clusters mounted cleanly at exact crystal glass-dome center!
        val capsAHolder = Entity().apply {
            setName("gacha_dome_capsules_a")
            components.get<TransformComponent>()?.position = GachaConstants.DOME_CENTER_MACHINE_LOCAL.toSdk()
        }
        ProceduralGachaMeshes.attachIblReceiver(loadedAssets.domeCapsA, iblEntity, 0.48f)
        capsAHolder.addChild(loadedAssets.domeCapsA)
        val tumbleCompA = DomeTumbleComponent().apply {
            basePos = GachaConstants.DOME_CENTER_MACHINE_LOCAL
            directionSign = 1f
        }
        capsAHolder.components.set(tumbleCompA)
        machineMount.addChild(capsAHolder)
        domeTumbleA = tumbleCompA

        val capsBHolder = Entity().apply {
            setName("gacha_dome_capsules_b")
            components.get<TransformComponent>()?.position = GachaConstants.DOME_CENTER_MACHINE_LOCAL.toSdk()
        }
        ProceduralGachaMeshes.attachIblReceiver(loadedAssets.domeCapsB, iblEntity, 0.48f)
        capsBHolder.addChild(loadedAssets.domeCapsB)
        val tumbleCompB = DomeTumbleComponent().apply {
            basePos = GachaConstants.DOME_CENTER_MACHINE_LOCAL
            directionSign = -1f
        }
        capsBHolder.components.set(tumbleCompB)
        machineMount.addChild(capsBHolder)
        domeTumbleB = tumbleCompB

        // Subtle golden star-crown PointLight (220 lm idle -> 900 lm celebration)
        val starLight = Entity().apply {
            setName("gacha_star_crown_light")
            components.get<TransformComponent>()?.position = GachaConstants.STAR_CROWN_MACHINE_LOCAL.toSdk()
            components.set(
                PointLightComponent(
                    color = Color4(1.0f, 0.85f, 0.35f, 1.0f),
                    intensity = 220f,
                    attenuationRadius = 0.70f,
                ),
            )
        }
        machineMount.addChild(starLight)
        starCrownLight = starLight

        val knobModel = loadedAssets.knobModel
        ProceduralGachaMeshes.attachIblReceiver(knobModel, iblEntity, 0.48f)
        val knobHolder = Entity().apply {
            setName(KNOB_NAME)
            components.get<TransformComponent>()?.position = GachaConstants.KNOB_LOCAL_POS.toSdk()
        }
        knobHolder.addChild(knobModel)
        ProceduralGachaMeshes.attachSphereInteraction(knobHolder, radiusMeters = 0.065f)
        machineMount.addChild(knobHolder)
        knobEntity = knobHolder

        // 5. Mount 3D Museum Display Cabinet (`display_cabinet.glb`) + 3 tight museum tier lights (1400 lm, r=0.75m, zero snow spill!)
        val cabinetModel = loadedAssets.cabinetModel
        ProceduralGachaMeshes.attachIblReceiver(cabinetModel, iblEntity, 0.48f)
        cabinetRoot.addChild(cabinetModel)

        val cabinetGrabBar = ProceduralGachaMeshes.createVisionGrabBar(
            name = GRAB_CABINET_NAME,
            widthMeters = 0.34f,
            colliderSize = Vector3(0.46f, 0.09f, 0.10f),
        ).apply {
            components.get<TransformComponent>()?.position = Vector3(0f, -0.042f, 0.14f)
        }
        cabinetRoot.addChild(cabinetGrabBar)

        listOf(
            "cabinet_tier_light_ssr" to Vector3(0f, 0.78f, 0.14f),
            "cabinet_tier_light_sr" to Vector3(0f, 0.50f, 0.14f),
            "cabinet_tier_light_r" to Vector3(0f, 0.22f, 0.14f),
        ).forEach { (lightName, pos) ->
            val tierLight = Entity().apply {
                setName(lightName)
                components.get<TransformComponent>()?.position = pos
                components.set(
                    PointLightComponent(
                        color = Color4(1.0f, 0.94f, 0.84f, 1.0f),
                        intensity = 1400f,
                        attenuationRadius = 0.75f,
                    ),
                )
            }
            cabinetRoot.addChild(tierLight)
        }

        // 5b. Mount V6 Diegetic 3D Holiday UI Carriers (with recursive IBL receiver = 0.48f!)
        // IMPORTANT: Keep carrier roots ALWAYS enabled so child AttachmentPanels never lose their Compose surface!
        // Toggle 3D carrier mesh visibility via dedicated mesh holders (scale 0.0001f + recursive descendant enabled).

        // 1) 3D Walnut & Brass Holiday Control Pad angled toward viewer (draggable!)
        ProceduralGachaMeshes.attachIblReceiver(loadedAssets.holidayPadModel, iblEntity, 0.48f)
        val padMeshHolder = Entity().apply { setName("holiday_pad_mesh_holder") }
        padMeshHolder.addChild(loadedAssets.holidayPadModel)
        holidayPadRoot.addChild(padMeshHolder)
        holidayPadMeshHolder = padMeshHolder
        holidayPadRoot.components.get<TransformComponent>()?.apply {
            position = GachaConstants.HOLIDAY_PAD_WORLD_POS.toSdk()
            eulerAngles = EulerAngles(GachaConstants.HOLIDAY_PAD_PITCH_DEG, 0f, 0f)
            scaleVector = Vector3(
                GachaConstants.HOLIDAY_PAD_SCALE,
                GachaConstants.HOLIDAY_PAD_SCALE,
                GachaConstants.HOLIDAY_PAD_SCALE,
            )
        }
        // Subtle grab collider on the bottom rim of the 3D Holiday Pad so users can drag/reposition it
        val padGrabCollider = Entity().apply {
            setName(GRAB_PAD_NAME)
            components.get<TransformComponent>()?.position = Vector3(0f, -0.068f, 0.0f)
        }
        ProceduralGachaMeshes.attachBoxInteraction(padGrabCollider, Vector3(0.42f, 0.036f, 0.045f))
        holidayPadRoot.addChild(padGrabCollider)
        holidayPadGrabCollider = padGrabCollider
        holidayPadRoot.enabled = true
        setCarrierMeshVisible(padMeshHolder, visible = !latestState.cleanRecordMode)
        padGrabCollider.enabled = !latestState.cleanRecordMode
        content.addEntity(holidayPadRoot)

        // 2) 3D Museum Walnut & Brass Cabinet Crest Plaque physically bolted onto `cabinetRoot` cornice!
        ProceduralGachaMeshes.attachIblReceiver(loadedAssets.cabinetPlaqueModel, iblEntity, 0.48f)
        cabinetPlaqueRoot.addChild(loadedAssets.cabinetPlaqueModel)
        cabinetPlaqueRoot.components.get<TransformComponent>()?.apply {
            position = GachaConstants.CABINET_PLAQUE_LOCAL_POS.toSdk()
            eulerAngles = EulerAngles(0f, 0f, 0f)
            scaleVector = Vector3(1f, 1f, 1f)
        }
        cabinetPlaqueRoot.enabled = true
        cabinetRoot.addChild(cabinetPlaqueRoot)

        // 3) 3D Gilded Fortune Scroll Frame above the gacha machine (root stays ALWAYS enabled; mesh holder toggles!)
        ProceduralGachaMeshes.attachIblReceiver(loadedAssets.fortuneScrollModel, iblEntity, 0.48f)
        val scrollMeshHolder = Entity().apply { setName("fortune_scroll_mesh_holder") }
        scrollMeshHolder.addChild(loadedAssets.fortuneScrollModel)
        fortuneScrollRoot.addChild(scrollMeshHolder)
        fortuneScrollMeshHolder = scrollMeshHolder
        fortuneScrollRoot.components.get<TransformComponent>()?.apply {
            position = GachaConstants.FORTUNE_SCROLL_WORLD_POS.toSdk()
            eulerAngles = EulerAngles(5f, 0f, 0f)
            scaleVector = Vector3(
                GachaConstants.FORTUNE_SCROLL_SCALE,
                GachaConstants.FORTUNE_SCROLL_SCALE,
                GachaConstants.FORTUNE_SCROLL_SCALE,
            )
        }
        fortuneScrollRoot.enabled = true
        setCarrierMeshVisible(
            scrollMeshHolder,
            visible = ((latestState.lastReveal != null || latestState.bannerNotice != null) && !latestState.cleanRecordMode),
        )
        content.addEntity(fortuneScrollRoot)

        // 6. Store preloaded prototypes (including V7 SP Golden Halo)
        capsuleBottomProto = loadedAssets.capBottom
        capsuleTopProtos.putAll(loadedAssets.capTops)
        giftBaseProtos.putAll(loadedAssets.giftBases)
        giftLidProtos.putAll(loadedAssets.giftLids)
        figurePrototypes.putAll(loadedAssets.figures)
        spGoldenHaloProto = loadedAssets.spGoldenHaloProto

        // 7. Build all 8 interactive shelves inside the 3D Museum Display Cabinet
        initializeCabinetShelves()

        // 8. GPU Particles mounted on machineStageRoot + worldPlacedRoot (V7 full-room heavy snow & resonance burst)
        particleEffects.initialize(machineStageRoot, worldPlacedRoot)

        // 8b. Mount V7 Grand Finale Flying Santa & Reindeer Sleigh overhead flight entity!
        ProceduralGachaMeshes.attachIblReceiver(loadedAssets.santaSleighModel, iblEntity, 0.50f)
        val sleighHolder = Entity().apply { setName("flying_santa_mesh_holder") }
        sleighHolder.addChild(loadedAssets.santaSleighModel)
        flyingSantaRoot.addChild(sleighHolder)
        santaMeshHolder = sleighHolder

        val sleighLantern = Entity().apply {
            setName("v7_santa_bow_lantern_light")
            components.get<TransformComponent>()?.position = GachaConstants.SANTA_LANTERN_LOCAL_OFFSET.toSdk()
            components.set(
                PointLightComponent(
                    color = Color4(1.0f, 0.84f, 0.42f, 1.0f),
                    intensity = if (latestState.grandFinaleActive) 950f else 0f,
                    attenuationRadius = 2.2f,
                ),
            )
        }
        flyingSantaRoot.addChild(sleighLantern)
        santaLanternLight = sleighLantern

        particleEffects.attachSantaMagicTrail(flyingSantaRoot, GachaConstants.SANTA_TRAIL_LOCAL_OFFSET)
        ProceduralGachaMeshes.attachBoxInteraction(flyingSantaRoot, Vector3(0.32f, 0.28f, 0.68f))

        val flightComp = SantaFlightComponent().apply {
            active = latestState.grandFinaleActive
        }
        flyingSantaRoot.components.set(flightComp)
        santaFlightComp = flightComp
        flyingSantaRoot.components.get<TransformComponent>()?.apply {
            position = Vector3(-0.66f, GachaConstants.SANTA_ORBIT_CENTER.y, -1.66f)
            eulerAngles = EulerAngles(0f, 70f, -13f)
            scaleVector = Vector3(
                GachaConstants.SANTA_SCALE,
                GachaConstants.SANTA_SCALE,
                GachaConstants.SANTA_SCALE,
            )
        }
        flyingSantaRoot.enabled = true
        setCarrierMeshVisible(sleighHolder, visible = latestState.grandFinaleActive)
        content.addEntity(flyingSantaRoot)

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

        // 1. Sync persisted/target poses for BOTH Gacha Diorama & 3D Display Cabinet
        if (activeDragBase != GRAB_DIORAMA_NAME && activeRotateBase != GRAB_DIORAMA_NAME) {
            val targetDioramaScale = if (state.spaceMode == com.picoapp.santagachadesk.contract.SpaceMode.ROOM_SCALE) {
                GachaConstants.ROOM_SCALE
            } else {
                state.dioramaPose.scale
            }
            stageLerp?.applyTarget(
                StagePose(
                    scale = targetDioramaScale,
                    position = state.dioramaPose.worldPos,
                    yawDeg = GachaSceneMath.quatToYawDeg(state.dioramaPose.worldQuat),
                ),
            )
        }
        if (activeDragBase != GRAB_CABINET_NAME && activeRotateBase != GRAB_CABINET_NAME) {
            cabinetRoot.components.get<TransformComponent>()?.apply {
                position = state.cabinetPose.worldPos.toSdk()
                eulerAngles = EulerAngles(0f, GachaSceneMath.quatToYawDeg(state.cabinetPose.worldQuat), 0f)
                scaleVector = Vector3(state.cabinetPose.scale, state.cabinetPose.scale, state.cabinetPose.scale)
            }
        }

        // 2. Knob crank trigger -> spawn split capsule on chute AND physically tumble dome capsules!
        if (state.knobCrankSeq > lastKnobSeq) {
            lastKnobSeq = state.knobCrankSeq
            crankAnimTimerSec = 0f
            domeTumbleA?.triggerTumbleImpulse(1.25f)
            domeTumbleB?.triggerTumbleImpulse(1.15f)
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
                isHidden = state.lastReveal?.isHiddenEdition == true,
            )
            particleEffects.triggerUnboxBurst(state.unboxBurstRarity)
        }

        // 4b. V7 Room Resonance Combo particle burst
        if (state.resonanceBurstSeq > lastResonanceBurstSeq) {
            lastResonanceBurstSeq = state.resonanceBurstSeq
            state.resonanceBurstPos?.let { pos ->
                particleEffects.triggerResonanceBurst(pos)
            }
        }

        // 5. Update Aurora spotlight, Grand Finale full-room snow, & Flying Santa Sleigh!
        val isUnboxingNow = state.phase == MachinePhase.UNBOXING
        updateCelebrationLighting(
            celebrating = state.celebrationActive || state.grandFinaleActive,
            unboxing = isUnboxingNow,
        )
        particleEffects.syncEnvironment(state.spaceMode, state.celebrationActive, state.grandFinaleActive)
        santaFlightComp?.active = state.grandFinaleActive
        santaMeshHolder?.let { setCarrierMeshVisible(it, visible = state.grandFinaleActive) }
        santaLanternLight?.components?.get<PointLightComponent>()?.intensity =
            if (state.grandFinaleActive) 950f else 0f

        // Sync V6/V7 3D carrier mesh visibility (roots stay ALWAYS enabled for AttachmentPanel stability!)
        val showPad = !state.cleanRecordMode
        val showScroll = (state.lastReveal != null || state.bannerNotice != null) && !state.cleanRecordMode
        holidayPadMeshHolder?.let { setCarrierMeshVisible(it, showPad) }
        holidayPadGrabCollider?.enabled = showPad
        fortuneScrollMeshHolder?.let { setCarrierMeshVisible(it, showScroll) }

        // 6. Sync 8 live 3D shelves inside the Museum Display Cabinet
        syncCabinetShelves(state)

        // 7. Sync independent world-space placed figures under worldPlacedRoot
        syncPlacedFigures(state, prevPlacedAnchors)
    }

    fun handleTap(hitEntity: Entity): Boolean {
        if (!initialized || disposed) return false

        // V7: Tap Flying Santa & Reindeer Sleigh overhead -> +10 Starlight Coins!
        if (latestState.grandFinaleActive && findNamedAncestor(hitEntity, SANTA_SLEIGH_NAME) != null) {
            dispatch(GachaAction.TapFlyingSanta)
            return true
        }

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

        // Dragging the 3D Holiday Control Pad rim lets the user reposition the physical console freely!
        if (findNamedAncestor(targetEntity, GRAB_PAD_NAME) != null) {
            val cur = holidayPadRoot.components.get<TransformComponent>()?.position?.toContract()
                ?: GachaConstants.HOLIDAY_PAD_WORLD_POS
            val next = GachaSceneMath.clampRoomWorldPosition(
                Vec3(cur.x + deltaMetersX, cur.y + deltaMetersY, cur.z + deltaMetersZ),
            )
            holidayPadRoot.components.get<TransformComponent>()?.position = next.toSdk()
            return
        }

        // Dragging the VisionOS grab bar under the Gacha Diorama moves the entire diorama independently!
        if (findNamedAncestor(targetEntity, GRAB_DIORAMA_NAME) != null) {
            val lerp = stageLerp ?: return
            val next = GachaSceneMath.clampRoomWorldPosition(
                Vec3(
                    lerp.currentPos.x + deltaMetersX,
                    lerp.currentPos.y + deltaMetersY,
                    lerp.currentPos.z + deltaMetersZ,
                ),
            )
            lerp.currentPos = next
            lerp.targetPos = next
            machineStageRoot.components.get<TransformComponent>()?.position = next.toSdk()
            activeDragBase = GRAB_DIORAMA_NAME
            activeDragPos = next
            return
        }

        // Dragging the VisionOS grab bar under the 3D Display Cabinet moves the cabinet (+ its flush header) independently!
        if (findNamedAncestor(targetEntity, GRAB_CABINET_NAME) != null) {
            val cur = cabinetRoot.components.get<TransformComponent>()?.position?.toContract()
                ?: latestState.cabinetPose.worldPos
            val next = GachaSceneMath.clampRoomWorldPosition(
                Vec3(cur.x + deltaMetersX, cur.y + deltaMetersY, cur.z + deltaMetersZ),
            )
            cabinetRoot.components.get<TransformComponent>()?.position = next.toSdk()
            activeDragBase = GRAB_CABINET_NAME
            activeDragPos = next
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
        val movedBase = activeDragBase
        if (movedBase != null) {
            val finalPos = activeDragPos
            activeDragBase = null
            activeDragPos = null
            if (finalPos != null) {
                if (movedBase == GRAB_DIORAMA_NAME) {
                    val quat = GachaSceneMath.yawDegToQuat(stageLerp?.currentYawDeg ?: 0f)
                    dispatch(GachaAction.MoveDioramaBase(finalPos, quat))
                    anchorManager.persistAnchorForEntity(
                        instanceId = "base_diorama",
                        previousAnchorUuid = latestState.dioramaPose.anchorUuid,
                        worldPos = finalPos,
                        worldQuat = quat,
                        entityProvider = { machineStageRoot },
                    )
                } else if (movedBase == GRAB_CABINET_NAME) {
                    val quat = latestState.cabinetPose.worldQuat
                    dispatch(GachaAction.MoveCabinetBase(finalPos, quat))
                    anchorManager.persistAnchorForEntity(
                        instanceId = "base_cabinet",
                        previousAnchorUuid = latestState.cabinetPose.anchorUuid,
                        worldPos = finalPos,
                        worldQuat = quat,
                        entityProvider = { cabinetRoot },
                    )
                }
            }
            return
        }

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

        if (findNamedAncestor(targetEntity, GRAB_DIORAMA_NAME) != null) {
            val lerp = stageLerp ?: return
            val nextYaw = GachaSceneMath.normalizeYawDeg(lerp.currentYawDeg + deltaYawDeg)
            lerp.currentYawDeg = nextYaw
            lerp.targetYawDeg = nextYaw
            machineStageRoot.components.get<TransformComponent>()?.eulerAngles = EulerAngles(0f, nextYaw, 0f)
            activeRotateBase = GRAB_DIORAMA_NAME
            activeRotateYawDeg = nextYaw
            return
        }

        if (findNamedAncestor(targetEntity, GRAB_CABINET_NAME) != null) {
            val curYaw = activeRotateYawDeg ?: GachaSceneMath.quatToYawDeg(latestState.cabinetPose.worldQuat)
            val nextYaw = GachaSceneMath.normalizeYawDeg(curYaw + deltaYawDeg)
            cabinetRoot.components.get<TransformComponent>()?.eulerAngles = EulerAngles(0f, nextYaw, 0f)
            activeRotateBase = GRAB_CABINET_NAME
            activeRotateYawDeg = nextYaw
            return
        }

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
        val rotBase = activeRotateBase
        if (rotBase != null) {
            val finalYaw = activeRotateYawDeg ?: 0f
            activeRotateBase = null
            activeRotateYawDeg = null
            val quat = GachaSceneMath.yawDegToQuat(finalYaw)
            if (rotBase == GRAB_DIORAMA_NAME) {
                dispatch(GachaAction.MoveDioramaBase(stageLerp?.currentPos ?: latestState.dioramaPose.worldPos, quat))
            } else if (rotBase == GRAB_CABINET_NAME) {
                dispatch(GachaAction.MoveCabinetBase(latestState.cabinetPose.worldPos, quat))
            }
            return
        }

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
        runCatching { holidayPadRoot.destroy(recursively = true) }
        runCatching { fortuneScrollRoot.destroy(recursively = true) }
        runCatching { flyingSantaRoot.destroy(recursively = true) }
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
        ProceduralGachaMeshes.attachSphereInteraction(capRoot, radiusMeters = 0.065f)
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
        ProceduralGachaMeshes.attachBoxInteraction(giftRoot, Vector3(0.15f, 0.16f, 0.15f))
        machineStageRoot.addChild(giftRoot)
        activeGiftRoot = giftRoot
        activeGiftLid = lidModel
        capsuleHoverTimeSec = 0f
    }

    private fun startPhysicalUnboxingReveal(rarity: Rarity, figure: FigureId?, isHidden: Boolean = false) {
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

        // Spawn rising hero collectible preview inside the gift box (with SP Golden Halo if Hidden Edition!)
        activeRisingFigure?.let { runCatching { it.destroy(recursively = true) } }
        if (figure != null) {
            val rising = cloneOrFallback(figurePrototypes[figure]) { ProceduralGachaMeshes.createFigureFallback(figure) }.apply {
                enabled = false
                components.get<TransformComponent>()?.position = Vector3(0f, 0.02f, 0f)
            }
            ProceduralGachaMeshes.attachIblReceiver(rising, iblEntity, 0.42f)
            if (isHidden) {
                attachSpGoldenHalo(rising)
            }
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
            ProceduralGachaMeshes.attachBoxInteraction(holder, Vector3(0.19f, 0.21f, 0.19f))
            cabinetRoot.addChild(holder)
            cabinetSlotHolders[slot.figure] = holder
            cabinetSlotUnlockedState[slot.figure] = false
            cabinetSlotHiddenState[slot.figure] = false
            populateCabinetSlotVisual(slot, unlocked = false, hasHidden = false)
        }
    }

    private fun syncCabinetShelves(state: GachaState) {
        for (slot in GachaConstants.CABINET_SLOTS) {
            val unlocked = (state.collectionCounts[slot.figure] ?: 0) > 0
            val hasHidden = (state.hiddenCollectionCounts[slot.figure] ?: 0) > 0
            if (cabinetSlotUnlockedState[slot.figure] != unlocked ||
                cabinetSlotHiddenState[slot.figure] != hasHidden
            ) {
                cabinetSlotUnlockedState[slot.figure] = unlocked
                cabinetSlotHiddenState[slot.figure] = hasHidden
                populateCabinetSlotVisual(slot, unlocked = unlocked, hasHidden = hasHidden)
            }
        }
    }

    private fun populateCabinetSlotVisual(
        slot: com.picoapp.santagachadesk.contract.CabinetSlotSpec,
        unlocked: Boolean,
        hasHidden: Boolean,
    ) {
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
            ProceduralGachaMeshes.attachIblReceiver(figModel, iblEntity, 0.48f)
            visualRoot.addChild(figModel)
            if (hasHidden) {
                attachSpGoldenHalo(visualRoot)
            }
            visualRoot.components.get<TransformComponent>()?.scaleVector =
                Vector3(slot.figureScale, slot.figureScale, slot.figureScale)
            visualRoot.components.set(
                CabinetTurntableComponent().apply {
                    speedDegPerSec = if (slot.figure.rarity == Rarity.SSR || hasHidden) 40f else 26f
                },
            )
        } else {
            val holo = ProceduralGachaMeshes.createLockedCabinetHologram(slot.figure.rarity)
            visualRoot.addChild(holo)
            visualRoot.components.set(CabinetTurntableComponent().apply { speedDegPerSec = 18f })
        }
        holder.addChild(visualRoot)
    }

    private fun attachSpGoldenHalo(parent: Entity) {
        val proto = spGoldenHaloProto ?: return
        val haloModel = cloneOrFallback(proto) { Entity().apply { setName("fallback_halo_clone") } }
        ProceduralGachaMeshes.attachIblReceiver(haloModel, iblEntity, 0.50f)
        val haloHolder = Entity().apply {
            setName("v7_sp_golden_halo")
            components.get<TransformComponent>()?.position = Vector3.ZERO
            components.set(HaloSpinComponent())
        }
        haloHolder.addChild(haloModel)
        parent.addChild(haloHolder)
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
                ProceduralGachaMeshes.attachIblReceiver(model, iblEntity, 0.48f)
                val holder = Entity().apply {
                    setName("$PLACED_FIGURE_PREFIX${placed.instanceId}")
                    components.get<TransformComponent>()?.apply {
                        position = placed.worldPos.toSdk()
                        eulerAngles = EulerAngles(0f, yawDeg, 0f)
                        scaleVector = Vector3(placed.scale, placed.scale, placed.scale)
                    }
                }
                holder.addChild(model)
                if (placed.isHiddenEdition) {
                    attachSpGoldenHalo(holder)
                }
                ProceduralGachaMeshes.attachSphereInteraction(holder, radiusMeters = 0.070f)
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

        // V5 True Indoor Physical Lighting: oblique raking key (2400 lm) carves snowdrift relief without clipping!
        val dirKey = Entity().apply {
            setName("gacha_warm_directional_key")
            components.get<TransformComponent>()?.eulerAngles = EulerAngles(-35f, 38f, 0f)
            components.set(
                DirectionalLightComponent(
                    color = Color4(1.0f, 0.94f, 0.86f, 1.0f),
                    intensity = 2400f,
                    castsShadowEnabled = false,
                ),
            )
        }
        lightsRoot.addChild(dirKey)

        // Subtle front soft warm fill (320 lm, tight r=1.4m) — zero blowout on matte snow
        val frontFill = Entity().apply {
            setName("gacha_front_soft_fill")
            components.get<TransformComponent>()?.position = Vector3(-0.14f, 1.38f, -0.78f)
            components.set(
                PointLightComponent(
                    color = Color4(1.0f, 0.96f, 0.90f, 1.0f),
                    intensity = 320f,
                    attenuationRadius = 1.4f,
                ),
            )
        }
        lightsRoot.addChild(frontFill)

        // Hero aurora spotlight: OFF (0f) in idle so snow stays cinema-cool, activates (3200f) on unbox/celebration!
        val spot = Entity().apply {
            setName("gacha_aurora_hero_spot")
            components.get<TransformComponent>()?.apply {
                position = Vector3(-0.24f, 2.25f, -0.65f)
                eulerAngles = EulerAngles(-52f, 8f, 0f)
            }
            components.set(
                SpotLightComponent(
                    color = Color4(0.22f, 0.96f, 0.90f, 1.0f),
                    intensity = 0f,
                    attenuationRadius = 3.8f,
                    innerAngle = 22f,
                    outerAngle = 44f,
                    castsShadowEnabled = false,
                ),
            )
            enabled = false
        }
        lightsRoot.addChild(spot)
        auroraSpotLight = spot

        content.addEntity(lightsRoot)
        studioLightsRoot = lightsRoot
    }

    private fun updateCelebrationLighting(celebrating: Boolean, unboxing: Boolean = false) {
        val spotActive = celebrating || unboxing
        auroraSpotLight?.let { spot ->
            spot.enabled = spotActive
            spot.components.set(
                SpotLightComponent(
                    color = if (celebrating) Color4(0.20f, 0.96f, 0.90f, 1.0f) else Color4(1.0f, 0.86f, 0.42f, 1.0f),
                    intensity = if (spotActive) 3200f else 0f,
                    attenuationRadius = 4.0f,
                    innerAngle = 22f,
                    outerAngle = 46f,
                    castsShadowEnabled = false,
                ),
            )
        }
        starCrownLight?.components?.set(
            PointLightComponent(
                color = Color4(1.0f, 0.85f, 0.35f, 1.0f),
                intensity = if (celebrating) 900f else if (unboxing) 550f else 220f,
                attenuationRadius = 0.70f,
            ),
        )
    }

    private fun cloneOrFallback(proto: Entity?, fallback: () -> Entity): Entity {
        if (proto == null) return fallback()
        return runCatching {
            proto.clone(Entity.CloneOptions(recursive = true, shouldShareMaterialInstance = true))
        }.getOrNull() ?: fallback()
    }

    /**
     * Reliably hides/shows a loaded `.glb` carrier mesh without disabling its parent root
     * (which would detach sibling AttachmentPanels). Uses both microscopic scale AND recursive
     * descendant `enabled` toggling so loaded GLB sub-meshes are guaranteed invisible when hidden!
     */
    private fun setCarrierMeshVisible(meshHolder: Entity, visible: Boolean) {
        val s = if (visible) 1f else 0.0001f
        meshHolder.components.get<TransformComponent>()?.scaleVector = Vector3(s, s, s)
        setEntityTreeEnabled(meshHolder, visible)
    }

    private fun setEntityTreeEnabled(entity: Entity, enabled: Boolean) {
        entity.enabled = enabled
        for (child in entity.getChildren()) {
            setEntityTreeEnabled(child, enabled)
        }
    }

    private data class LoadedV3Bundle(
        val iblTex: TextureResource?,
        val dioramaModel: Entity,
        val machineModel: Entity,
        val knobModel: Entity,
        val domeCapsA: Entity,
        val domeCapsB: Entity,
        val cabinetModel: Entity,
        val holidayPadModel: Entity,
        val cabinetPlaqueModel: Entity,
        val fortuneScrollModel: Entity,
        val capBottom: Entity,
        val capTops: Map<Rarity, Entity>,
        val giftBases: Map<Rarity, Entity>,
        val giftLids: Map<Rarity, Entity>,
        val figures: Map<FigureId, Entity>,
        val santaSleighModel: Entity,
        val spGoldenHaloProto: Entity,
    )

    companion object {
        private const val TAG = "GachaStageV3"
        const val STAGE_ROOT_NAME = "santa_gacha_machine_root"
        const val CABINET_ROOT_NAME = "santa_gacha_cabinet_root"
        const val WORLD_PLACED_ROOT_NAME = "santa_gacha_world_placed_root"
        const val MACHINE_NAME = "gacha_machine_body"
        const val KNOB_NAME = "gacha_turn_knob"
        const val GRAB_DIORAMA_NAME = "grab_diorama"
        const val GRAB_CABINET_NAME = "grab_cabinet"
        const val GRAB_PAD_NAME = "grab_holiday_pad"
        const val CABINET_PLAQUE_NAME = "cabinet_crest_plaque_root"
        const val FORTUNE_SCROLL_NAME = "fortune_scroll_root"
        const val SANTA_SLEIGH_NAME = "v7_flying_santa_sleigh"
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
