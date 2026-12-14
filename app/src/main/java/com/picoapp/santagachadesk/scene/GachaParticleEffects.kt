package com.picoapp.santagachadesk.scene

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ParticleComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.particle.ParticleBlendingMode
import com.pico.spatial.core.ecs.particle.ParticleColorGradient
import com.pico.spatial.core.ecs.particle.ParticleColorMode
import com.pico.spatial.core.ecs.particle.ParticleColorVaryingProperty
import com.pico.spatial.core.ecs.particle.ParticleCurveType
import com.pico.spatial.core.ecs.particle.ParticleEmissionLocation
import com.pico.spatial.core.ecs.particle.ParticleEmitterShape
import com.pico.spatial.core.ecs.particle.ParticleEmitterShapeType
import com.pico.spatial.core.ecs.particle.ParticleFacingMode
import com.pico.spatial.core.ecs.particle.ParticleFloatProperty
import com.pico.spatial.core.ecs.particle.ParticleFloatVaryingProperty
import com.pico.spatial.core.ecs.particle.ParticleIntVaryingProperty
import com.pico.spatial.core.ecs.particle.ParticleMaterialType
import com.pico.spatial.core.ecs.particle.ParticlePropertyType
import com.pico.spatial.core.ecs.particle.ParticleSortOrder
import com.pico.spatial.core.ecs.particle.ParticleSpace
import com.pico.spatial.core.ecs.particle.ParticleType
import com.pico.spatial.core.ecs.particle.ParticleVaryingPropertyType
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import com.picoapp.santagachadesk.contract.GachaConstants
import com.picoapp.santagachadesk.contract.Rarity
import com.picoapp.santagachadesk.contract.SpaceMode
import com.picoapp.santagachadesk.contract.Vec3
import com.picoapp.santagachadesk.scene.ProceduralGachaMeshes.toSdk

/**
 * GPU Particle VFX for Santa Gacha Desk V7 on PICO Spatial SDK 6.3.4:
 * - Tiered capsule unboxing bursts (R: ice-silver snow, SR: warm gold sparks, SSR: aurora + firework salvo!)
 * - Diorama ambient aurora snow
 * - V7 Grand Christmas Finale: Full-room (`3.8m × 3.8m`) heavy magical snowfall + golden-cyan aurora sparkles
 * - V7 Room Resonance Combo harmonic star burst in world coordinates
 * - V7 Flying Santa Sleigh golden magic-dust trail (`ParticleSpace.WORLD`)
 */
class GachaParticleEffects {
    private var glowTexture: TextureResource? = null
    private var burstEntity: Entity? = null
    private var burstPc: ParticleComponent? = null

    private val ssrFireworkEntities = mutableListOf<Entity>()
    private val ssrFireworkPcs = mutableListOf<ParticleComponent>()

    private var auroraSnowEntity: Entity? = null
    private var auroraSnowPc: ParticleComponent? = null

    // V7 World-space Grand Finale Full-Room Heavy Snowfall & Aurora Sparkles
    private var finaleSnowEntity: Entity? = null
    private var finaleSnowPc: ParticleComponent? = null
    private var finaleAuroraEntity: Entity? = null
    private var finaleAuroraPc: ParticleComponent? = null

    // V7 World-space Resonance Combo Burst
    private var resonanceBurstEntity: Entity? = null
    private var resonanceBurstPc: ParticleComponent? = null

    // V7 Santa Sleigh golden magic trail
    private var santaTrailPc: ParticleComponent? = null

    private var burstActiveTimerSec: Float = 0f
    private var fireworkActiveTimerSec: Float = 0f
    private var resonanceBurstTimerSec: Float = 0f
    private var celebrationActive: Boolean = false
    private var grandFinaleActive: Boolean = false
    private var currentMode: SpaceMode = SpaceMode.TABLETOP

    fun initialize(stageRoot: Entity, worldRoot: Entity) {
        val tex = ProceduralGachaMeshes.createSoftGlowTexture(64).also { it.toGlobal() }
        glowTexture = tex

        // 1. Primary capsule pop burst at tray
        val burst = Entity().apply {
            setName("gacha_unbox_burst")
            components.get<TransformComponent>()?.position = GachaConstants.CAPSULE_TRAY_POS.toSdk()
        }
        stageRoot.addChild(burst)
        val bPc = ParticleComponent()
        burst.components.set(bPc)
        configureBurstEmitter(bPc, tex, Color4(0.82f, 0.94f, 1f, 1f), Color4(1f, 1f, 1f, 1f), 42)
        burstEntity = burst
        burstPc = bPc

        // 2. Two elevated celebratory firework emitters for SSR & Room Celebration
        val fwSpecs = listOf(
            Triple("ssr_fw_left", Vector3(-0.22f, 0.44f, 0.02f), Color4(0.18f, 0.96f, 0.88f, 1f) to Color4(0.62f, 0.42f, 1f, 1f)),
            Triple("ssr_fw_right", Vector3(0.22f, 0.46f, 0.02f), Color4(1f, 0.84f, 0.26f, 1f) to Color4(1f, 0.30f, 0.52f, 1f)),
        )
        for ((name, pos, colors) in fwSpecs) {
            val e = Entity().apply {
                setName(name)
                components.get<TransformComponent>()?.position = pos
            }
            stageRoot.addChild(e)
            val pc = ParticleComponent()
            e.components.set(pc)
            configureBurstEmitter(pc, tex, colors.first, colors.second, 64)
            ssrFireworkEntities += e
            ssrFireworkPcs += pc
        }

        // 3. Diorama ambient Aurora Snowfall emitter
        val snow = Entity().apply {
            setName("gacha_aurora_snowfall")
            components.get<TransformComponent>()?.position = Vector3(0f, 0.56f, 0f)
        }
        stageRoot.addChild(snow)
        val sPc = ParticleComponent()
        snow.components.set(sPc)
        configureAuroraSnow(sPc, tex, SpaceMode.TABLETOP, celebrating = false)
        auroraSnowEntity = snow
        auroraSnowPc = sPc

        // 4. V7 Grand Finale Full-Room Heavy Snowfall (`3.8m × 3.8m` across real living room ceiling!)
        val roomSnow = Entity().apply {
            setName("v7_finale_room_heavy_snow")
            components.get<TransformComponent>()?.position = Vector3(0f, 2.60f, -1.15f)
        }
        worldRoot.addChild(roomSnow)
        val rsPc = ParticleComponent()
        roomSnow.components.set(rsPc)
        configureFinaleRoomSnow(rsPc, tex, active = false)
        finaleSnowEntity = roomSnow
        finaleSnowPc = rsPc

        // 5. V7 Grand Finale Full-Room Golden-Cyan Aurora Sparkles
        val roomAurora = Entity().apply {
            setName("v7_finale_room_aurora_sparkles")
            components.get<TransformComponent>()?.position = Vector3(0f, 2.48f, -1.25f)
        }
        worldRoot.addChild(roomAurora)
        val raPc = ParticleComponent()
        roomAurora.components.set(raPc)
        configureFinaleRoomAurora(raPc, tex, active = false)
        finaleAuroraEntity = roomAurora
        finaleAuroraPc = raPc

        // 6. V7 World-Space Resonance Combo Burst
        val resBurst = Entity().apply {
            setName("v7_resonance_burst")
            components.get<TransformComponent>()?.position = Vector3(0f, 1.0f, -1.0f)
        }
        worldRoot.addChild(resBurst)
        val rbPc = ParticleComponent()
        resBurst.components.set(rbPc)
        configureBurstEmitter(rbPc, tex, Color4(1.0f, 0.88f, 0.30f, 1.0f), Color4(0.24f, 0.96f, 0.92f, 1.0f), 84)
        resonanceBurstEntity = resBurst
        resonanceBurstPc = rbPc
    }

    /**
     * Attaches trailing golden magic-dust particles to the tail of `flying_santa_sleigh.glb`.
     */
    fun attachSantaMagicTrail(sleighRoot: Entity, tailLocalOffset: Vec3) {
        val tex = glowTexture ?: return
        val trailEntity = Entity().apply {
            setName("v7_santa_magic_trail")
            components.get<TransformComponent>()?.position = tailLocalOffset.toSdk()
        }
        sleighRoot.addChild(trailEntity)
        val pc = ParticleComponent()
        trailEntity.components.set(pc)
        pc.isEmitting = grandFinaleActive
        pc.isLoop = true
        pc.isMainSimulationEnabled = true
        pc.isSubSimulationEnabled = false
        pc.emitterShape = ParticleEmitterShape(
            type = ParticleEmitterShapeType.SPHERE,
            size = Vector3(0.055f, 0.045f, 0.055f),
            emissionLocation = ParticleEmissionLocation.VOLUME,
        )
        pc.birthRateFull = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.CONSTANT, 58f, 58f)
        pc.mainSimulation.apply {
            maxParticleCount = 180
            simulationSpace = ParticleSpace.WORLD
            startColor = ParticleColorVaryingProperty(
                ParticleVaryingPropertyType.RANDOM,
                Color4(1.0f, 0.88f, 0.35f, 1.0f),
                Color4(0.42f, 0.98f, 0.92f, 0.95f),
            )
            startSize = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.RANDOM, 0.014f, 0.032f)
            startSpeed = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.RANDOM, 0.04f, 0.14f)
            startRotation = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.RANDOM, 0f, 360f)
            lifetime = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.RANDOM, 1.4f, 2.4f)
            emitSpreadingAngle = 60f

            isMotionEnabled = true
            acceleration = Vector3(0f, -0.08f, 0f)
            drag = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.CONSTANT, 0.55f, 0.55f)
            isNoiseEnabled = true
            noiseStrength = 0.08f
            noiseScale = 1.4f
            noiseAnimationSpeed = 0.8f

            isColorGradientEnabled = true
            colorGradient = ParticleColorGradient(
                startColor = Color4(1f, 1f, 1f, 1f),
                endColor = Color4(1f, 0.85f, 0.45f, 0f),
            )
            isSizeCurveEnabled = true
            sizeCurveX.apply { curveType = ParticleCurveType.LINEAR; start = 1.0f; end = 0.12f }
            sizeCurveY.apply { curveType = ParticleCurveType.LINEAR; start = 1.0f; end = 0.12f }
            sizeCurveZ.apply { curveType = ParticleCurveType.LINEAR; start = 1.0f; end = 0.12f }

            particleType = ParticleType.BILLBOARD
            facingMode = ParticleFacingMode.CAMERA_POSITION
            sortOrder = ParticleSortOrder.INCREASING_AGE
            material.apply {
                materialType = ParticleMaterialType.DEFAULT_UNLIT
                blendingMode = ParticleBlendingMode.ADDITIVE
                colorMode = ParticleColorMode.MULTIPLY
                baseColorMap = tex
            }
        }
        santaTrailPc = pc
    }

    fun triggerUnboxBurst(rarity: Rarity) {
        val pc = burstPc ?: return
        val tex = glowTexture ?: return

        val (cA, cB, count) = when (rarity) {
            Rarity.R -> Triple(Color4(0.84f, 0.94f, 1.0f, 1.0f), Color4(1.0f, 0.42f, 0.48f, 1.0f), 40)
            Rarity.SR -> Triple(Color4(1.0f, 0.86f, 0.30f, 1.0f), Color4(0.22f, 0.86f, 0.52f, 1.0f), 64)
            Rarity.SSR -> Triple(Color4(0.18f, 0.96f, 0.90f, 1.0f), Color4(1.0f, 0.86f, 0.28f, 1.0f), 96)
        }
        pc.isEmitting = false
        configureBurstEmitter(pc, tex, cA, cB, count)
        pc.isEmitting = true
        burstActiveTimerSec = 1.4f

        if (rarity == Rarity.SSR) {
            triggerCelebrationFireworks()
        }
    }

    fun triggerResonanceBurst(worldPos: Vec3) {
        val pc = resonanceBurstPc ?: return
        val tex = glowTexture ?: return
        resonanceBurstEntity?.components?.get<TransformComponent>()?.position = worldPos.toSdk()
        pc.isEmitting = false
        configureBurstEmitter(
            pc,
            tex,
            Color4(1.0f, 0.88f, 0.32f, 1.0f),
            Color4(0.28f, 0.98f, 0.92f, 1.0f),
            88,
        )
        pc.isEmitting = true
        resonanceBurstTimerSec = 1.6f
    }

    fun triggerCelebrationFireworks() {
        fireworkActiveTimerSec = 2.0f
        for (pc in ssrFireworkPcs) {
            pc.isEmitting = false
            pc.isEmitting = true
        }
    }

    fun syncEnvironment(mode: SpaceMode, celebrating: Boolean, grandFinale: Boolean) {
        val turnedOnCelebration = celebrating && !celebrationActive
        val turnedOnFinale = grandFinale && !grandFinaleActive
        val envChanged = mode != currentMode || celebrating != celebrationActive
        val finaleChanged = grandFinale != grandFinaleActive

        currentMode = mode
        celebrationActive = celebrating
        grandFinaleActive = grandFinale

        val tex = glowTexture ?: return
        if (envChanged) {
            auroraSnowPc?.let { pc ->
                auroraSnowEntity?.components?.get<TransformComponent>()?.position = Vector3(
                    0f,
                    if (mode == SpaceMode.ROOM_SCALE) 0.86f else 0.56f,
                    0f,
                )
                configureAuroraSnow(pc, tex, mode, celebrating)
            }
        }
        if (finaleChanged) {
            finaleSnowPc?.let { configureFinaleRoomSnow(it, tex, active = grandFinale) }
            finaleAuroraPc?.let { configureFinaleRoomAurora(it, tex, active = grandFinale) }
            santaTrailPc?.isEmitting = grandFinale
        }
        if (turnedOnCelebration || turnedOnFinale) {
            triggerCelebrationFireworks()
        }
    }

    fun tick(dt: Float) {
        if (burstActiveTimerSec > 0f) {
            burstActiveTimerSec = (burstActiveTimerSec - dt).coerceAtLeast(0f)
            if (burstActiveTimerSec == 0f) {
                burstPc?.isEmitting = false
            }
        }
        if (fireworkActiveTimerSec > 0f) {
            fireworkActiveTimerSec = (fireworkActiveTimerSec - dt).coerceAtLeast(0f)
            if (fireworkActiveTimerSec == 0f) {
                ssrFireworkPcs.forEach { it.isEmitting = false }
            }
        }
        if (resonanceBurstTimerSec > 0f) {
            resonanceBurstTimerSec = (resonanceBurstTimerSec - dt).coerceAtLeast(0f)
            if (resonanceBurstTimerSec == 0f) {
                resonanceBurstPc?.isEmitting = false
            }
        }
    }

    fun dispose() {
        burstEntity?.destroy(recursively = true)
        burstEntity = null
        burstPc = null
        ssrFireworkEntities.forEach { it.destroy(recursively = true) }
        ssrFireworkEntities.clear()
        ssrFireworkPcs.clear()
        auroraSnowEntity?.destroy(recursively = true)
        auroraSnowEntity = null
        auroraSnowPc = null
        finaleSnowEntity?.destroy(recursively = true)
        finaleSnowEntity = null
        finaleSnowPc = null
        finaleAuroraEntity?.destroy(recursively = true)
        finaleAuroraEntity = null
        finaleAuroraPc = null
        resonanceBurstEntity?.destroy(recursively = true)
        resonanceBurstEntity = null
        resonanceBurstPc = null
        santaTrailPc = null
        glowTexture?.close()
        glowTexture = null
    }

    private fun configureFinaleRoomSnow(
        pc: ParticleComponent,
        tex: TextureResource,
        active: Boolean,
    ) {
        pc.isEmitting = active
        pc.isLoop = true
        pc.isMainSimulationEnabled = true
        pc.isSubSimulationEnabled = false
        pc.warmupDuration = if (active) 2.2f else 0f
        pc.emitterShape = ParticleEmitterShape(
            type = ParticleEmitterShapeType.BOX,
            size = Vector3(3.80f, 0.28f, 3.80f),
            emissionLocation = ParticleEmissionLocation.VOLUME,
        )
        pc.birthRateFull = ParticleFloatVaryingProperty(
            ParticleVaryingPropertyType.CONSTANT,
            if (active) 118f else 0f,
            if (active) 118f else 0f,
        )
        pc.mainSimulation.apply {
            maxParticleCount = 420
            simulationSpace = ParticleSpace.WORLD
            startColor = ParticleColorVaryingProperty(
                ParticleVaryingPropertyType.RANDOM,
                Color4(0.98f, 0.99f, 1.0f, 0.95f),
                Color4(0.74f, 0.90f, 1.0f, 0.88f),
            )
            startSize = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.RANDOM, 0.014f, 0.028f)
            startSpeed = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.RANDOM, 0.04f, 0.14f)
            startRotation = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.RANDOM, 0f, 360f)
            lifetime = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.RANDOM, 3.6f, 5.6f)
            emitSpreadingAngle = 45f

            isMotionEnabled = true
            acceleration = Vector3(0.03f, -0.32f, 0.02f)
            drag = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.CONSTANT, 0.35f, 0.35f)
            isNoiseEnabled = true
            noiseStrength = 0.22f
            noiseScale = 1.1f
            noiseAnimationSpeed = 0.85f

            isColorGradientEnabled = true
            colorGradient = ParticleColorGradient(
                startColor = Color4(1f, 1f, 1f, 0.96f),
                endColor = Color4(0.88f, 0.95f, 1f, 0f),
            )
            particleType = ParticleType.BILLBOARD
            facingMode = ParticleFacingMode.CAMERA_POSITION
            sortOrder = ParticleSortOrder.INCREASING_AGE
            material.apply {
                materialType = ParticleMaterialType.DEFAULT_UNLIT
                blendingMode = ParticleBlendingMode.ADDITIVE
                colorMode = ParticleColorMode.MULTIPLY
                baseColorMap = tex
            }
        }
    }

    private fun configureFinaleRoomAurora(
        pc: ParticleComponent,
        tex: TextureResource,
        active: Boolean,
    ) {
        pc.isEmitting = active
        pc.isLoop = true
        pc.isMainSimulationEnabled = true
        pc.isSubSimulationEnabled = false
        pc.warmupDuration = if (active) 1.5f else 0f
        pc.emitterShape = ParticleEmitterShape(
            type = ParticleEmitterShapeType.BOX,
            size = Vector3(3.40f, 0.36f, 3.40f),
            emissionLocation = ParticleEmissionLocation.VOLUME,
        )
        pc.birthRateFull = ParticleFloatVaryingProperty(
            ParticleVaryingPropertyType.CONSTANT,
            if (active) 42f else 0f,
            if (active) 42f else 0f,
        )
        pc.mainSimulation.apply {
            maxParticleCount = 160
            simulationSpace = ParticleSpace.WORLD
            startColor = ParticleColorVaryingProperty(
                ParticleVaryingPropertyType.RANDOM,
                Color4(1.0f, 0.86f, 0.36f, 0.92f),
                Color4(0.28f, 0.96f, 0.90f, 0.90f),
            )
            startSize = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.RANDOM, 0.012f, 0.024f)
            startSpeed = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.RANDOM, 0.03f, 0.10f)
            startRotation = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.RANDOM, 0f, 360f)
            lifetime = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.RANDOM, 2.8f, 4.4f)
            emitSpreadingAngle = 55f

            isMotionEnabled = true
            acceleration = Vector3(0f, -0.18f, 0f)
            drag = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.CONSTANT, 0.40f, 0.40f)
            isNoiseEnabled = true
            noiseStrength = 0.20f
            noiseScale = 1.3f
            noiseAnimationSpeed = 1.0f
            isVortexEnabled = true
            vortexStrength = 0.50f
            vortexDirection = Vector3(0f, 1f, 0f)

            isColorGradientEnabled = true
            colorGradient = ParticleColorGradient(
                startColor = Color4(1f, 1f, 1f, 0.95f),
                endColor = Color4(1f, 1f, 1f, 0f),
            )
            particleType = ParticleType.BILLBOARD
            facingMode = ParticleFacingMode.CAMERA_POSITION
            sortOrder = ParticleSortOrder.INCREASING_AGE
            material.apply {
                materialType = ParticleMaterialType.DEFAULT_UNLIT
                blendingMode = ParticleBlendingMode.ADDITIVE
                colorMode = ParticleColorMode.MULTIPLY
                baseColorMap = tex
            }
        }
    }

    private fun configureBurstEmitter(
        pc: ParticleComponent,
        tex: TextureResource,
        colorA: Color4,
        colorB: Color4,
        burstCount: Int,
    ) {
        pc.isEmitting = false
        pc.isLoop = false
        pc.isMainSimulationEnabled = true
        pc.isSubSimulationEnabled = false
        pc.emissionDuration = ParticleFloatProperty(ParticlePropertyType.CONSTANT, 0.30f, 0.30f)
        pc.emitterShape = ParticleEmitterShape(
            type = ParticleEmitterShapeType.SPHERE,
            size = Vector3(0.03f, 0.03f, 0.03f),
            emissionLocation = ParticleEmissionLocation.SURFACE,
        )
        pc.birthRateFull = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.CONSTANT, 0f, 0f)
        pc.mainBurstCount = ParticleIntVaryingProperty(
            ParticleVaryingPropertyType.RANDOM,
            (burstCount * 0.8f).toInt().coerceAtLeast(16),
            burstCount.coerceAtMost(110),
        )
        pc.mainBurstCycles = 1
        pc.mainBurstStartTime = 0f
        pc.mainBurstTime = 0.20f
        pc.mainBurstInterval = 0.2f
        pc.mainBurstProbability = 1.0f

        pc.mainSimulation.apply {
            maxParticleCount = 120
            simulationSpace = ParticleSpace.LOCAL
            startColor = ParticleColorVaryingProperty(ParticleVaryingPropertyType.RANDOM, colorA, colorB)
            startSize = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.RANDOM, 0.008f, 0.020f)
            startSpeed = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.RANDOM, 0.24f, 0.56f)
            startRotation = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.RANDOM, 0f, 360f)
            lifetime = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.RANDOM, 0.7f, 1.35f)
            emitSpreadingAngle = 180f

            isMotionEnabled = true
            acceleration = Vector3(0f, -0.42f, 0f)
            drag = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.CONSTANT, 0.85f, 0.85f)

            isColorGradientEnabled = true
            colorGradient = ParticleColorGradient(
                startColor = Color4(1f, 1f, 1f, 1f),
                endColor = Color4(1f, 1f, 1f, 0f),
            )
            isSizeCurveEnabled = true
            sizeCurveX.apply { curveType = ParticleCurveType.LINEAR; start = 1.1f; end = 0.1f }
            sizeCurveY.apply { curveType = ParticleCurveType.LINEAR; start = 1.1f; end = 0.1f }
            sizeCurveZ.apply { curveType = ParticleCurveType.LINEAR; start = 1.1f; end = 0.1f }

            particleType = ParticleType.BILLBOARD
            facingMode = ParticleFacingMode.CAMERA_POSITION
            sortOrder = ParticleSortOrder.INCREASING_AGE
            material.apply {
                materialType = ParticleMaterialType.DEFAULT_UNLIT
                blendingMode = ParticleBlendingMode.ADDITIVE
                colorMode = ParticleColorMode.MULTIPLY
                baseColorMap = tex
            }
        }
    }

    private fun configureAuroraSnow(
        pc: ParticleComponent,
        tex: TextureResource,
        mode: SpaceMode,
        celebrating: Boolean,
    ) {
        val box = when {
            celebrating && mode == SpaceMode.ROOM_SCALE -> Vector3(1.50f, 0.18f, 1.50f)
            celebrating -> Vector3(0.95f, 0.12f, 0.95f)
            mode == SpaceMode.ROOM_SCALE -> Vector3(1.00f, 0.12f, 1.00f)
            else -> Vector3(0.55f, 0.08f, 0.55f)
        }
        val birth = when {
            celebrating && mode == SpaceMode.ROOM_SCALE -> 72f
            celebrating -> 48f
            else -> 16f
        }
        val (cA, cB) = if (celebrating) {
            Color4(0.32f, 0.98f, 0.92f, 0.95f) to Color4(1.0f, 0.88f, 0.45f, 0.90f)
        } else {
            Color4(0.96f, 0.98f, 1.0f, 0.82f) to Color4(0.80f, 0.92f, 1.0f, 0.72f)
        }

        pc.isEmitting = true
        pc.isLoop = true
        pc.isMainSimulationEnabled = true
        pc.isSubSimulationEnabled = false
        pc.warmupDuration = 1.0f
        pc.emitterShape = ParticleEmitterShape(
            type = ParticleEmitterShapeType.BOX,
            size = box,
            emissionLocation = ParticleEmissionLocation.VOLUME,
        )
        pc.birthRateFull = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.CONSTANT, birth, birth)

        pc.mainSimulation.apply {
            maxParticleCount = if (celebrating) 240 else 90
            simulationSpace = ParticleSpace.LOCAL
            startColor = ParticleColorVaryingProperty(ParticleVaryingPropertyType.RANDOM, cA, cB)
            startSize = ParticleFloatVaryingProperty(
                ParticleVaryingPropertyType.RANDOM,
                if (celebrating) 0.007f else 0.005f,
                if (celebrating) 0.017f else 0.011f,
            )
            startSpeed = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.RANDOM, 0.02f, 0.06f)
            startRotation = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.RANDOM, 0f, 360f)
            lifetime = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.RANDOM, 2.2f, 3.8f)
            emitSpreadingAngle = 40f

            isMotionEnabled = true
            acceleration = Vector3(0f, -0.11f, 0f)
            drag = ParticleFloatVaryingProperty(ParticleVaryingPropertyType.CONSTANT, 0.35f, 0.35f)
            isNoiseEnabled = true
            noiseStrength = if (celebrating) 0.12f else 0.05f
            noiseScale = 1.2f
            noiseAnimationSpeed = if (celebrating) 1.0f else 0.45f
            isVortexEnabled = celebrating
            vortexStrength = if (celebrating) 0.65f else 0f
            vortexDirection = Vector3(0f, 1f, 0f)

            isColorGradientEnabled = true
            colorGradient = ParticleColorGradient(
                startColor = Color4(1f, 1f, 1f, 0.95f),
                endColor = Color4(1f, 1f, 1f, 0f),
            )
            particleType = ParticleType.BILLBOARD
            facingMode = ParticleFacingMode.CAMERA_POSITION
            sortOrder = ParticleSortOrder.INCREASING_AGE
            material.apply {
                materialType = ParticleMaterialType.DEFAULT_UNLIT
                blendingMode = ParticleBlendingMode.ADDITIVE
                colorMode = ParticleColorMode.MULTIPLY
                baseColorMap = tex
            }
        }
    }
}
