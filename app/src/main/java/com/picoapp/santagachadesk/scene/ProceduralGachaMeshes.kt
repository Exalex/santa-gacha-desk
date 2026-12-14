package com.picoapp.santagachadesk.scene

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.util.Log
import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EnvironmentLightingSettingsComponent
import com.pico.spatial.core.ecs.HoverEffectComponent
import com.pico.spatial.core.ecs.ImageBasedLightReceiverComponent
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.picoapp.santagachadesk.contract.AssetManifest
import com.picoapp.santagachadesk.contract.FigureId
import com.picoapp.santagachadesk.contract.Quat4
import com.picoapp.santagachadesk.contract.Rarity
import com.picoapp.santagachadesk.contract.Vec3
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.sqrt

/**
 * Resilient V3 `.glb` loader with procedural fallback geometry, Local HDR IBL receiver helpers,
 * glowing rarity unboxing pillars, holographic locked-slot plinths, and collision helpers.
 */
object ProceduralGachaMeshes {
    private const val TAG = "ProceduralGachaMeshes"

    fun Vec3.toSdk(): Vector3 = Vector3(x, y, z)

    fun Vector3.toContract(): Vec3 = Vec3(x, y, z)

    fun Quat4.toSdk(): Quat = Quat(x, y, z, w)

    fun Quat.toContract(): Quat4 = Quat4(x, y, z, w)

    suspend fun loadModelOrFallback(
        assetRelativePath: String,
        fallback: () -> Entity,
    ): Entity {
        val uri = AssetManifest.toAssetUri(assetRelativePath)
        val loaded = runCatching {
            withContext(Dispatchers.IO) {
                Entity.loadSuspend(uri)
            }
        }.onFailure { err ->
            Log.w(TAG, "Failed to load $uri, using procedural fallback: ${err.message}")
        }.getOrNull()
        return loaded ?: fallback()
    }

    /**
     * Recursively attaches Local HDR IBL reflection receiver to every descendant node of a loaded
     * `.glb` so brass, glass, snow, lacquer, and cabinet interiors receive bright ambient fill.
     */
    fun attachIblReceiver(entity: Entity, iblEntity: Entity?, envScale: Float = 0.55f) {
        if (iblEntity == null) return
        val stack = ArrayDeque<Entity>()
        stack.add(entity)
        while (stack.isNotEmpty()) {
            val cur = stack.removeLast()
            runCatching {
                cur.components.set(ImageBasedLightReceiverComponent(iblEntity))
                cur.components.set(EnvironmentLightingSettingsComponent(envScale))
            }
            runCatching { cur.getChildren() }.getOrNull()?.forEach { child ->
                stack.add(child)
            }
        }
    }

    fun attachSphereInteraction(entity: Entity, radiusMeters: Float) {
        entity.components.set(
            CollisionComponent(
                collisionShape = listOf(ShapeResource.createSphere(radiusMeters.coerceAtLeast(0.025f))),
                physicsMaterial = PhysicsMaterialResource(),
            ),
        )
        entity.components.set(InteractableComponent())
        entity.components.set(HoverEffectComponent())
    }

    fun attachBoxInteraction(entity: Entity, sizeMeters: Vector3) {
        entity.components.set(
            CollisionComponent(
                collisionShape = listOf(
                    ShapeResource.createBox(
                        Vector3(
                            sizeMeters.x.coerceAtLeast(0.03f),
                            sizeMeters.y.coerceAtLeast(0.03f),
                            sizeMeters.z.coerceAtLeast(0.03f),
                        ),
                    ),
                ),
                physicsMaterial = PhysicsMaterialResource(),
            ),
        )
        entity.components.set(InteractableComponent())
        entity.components.set(HoverEffectComponent())
    }

    /**
     * Subtle VisionOS-style satin frosted grab handle bar mounted beneath draggable 3D bases
     * (`grab_diorama` / `grab_cabinet`) with generous eye-gaze collision & hover glow.
     */
    fun createVisionGrabBar(name: String, widthMeters: Float, colliderSize: Vector3): Entity {
        val root = Entity().apply { setName(name) }
        val barMat = PhysicallyBasedMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(Color4(0.92f, 0.95f, 1.0f, 0.62f))
            setRoughness(0.18f)
            setMetallic(0.15f)
        }
        val pill = ModelEntity(
            MeshResource.createBox(Vector3(widthMeters, 0.011f, 0.012f), 0.005f),
            barMat,
        )
        root.addChild(pill)
        attachBoxInteraction(root, colliderSize)
        return root
    }

    /**
     * Translucent holographic mystery plinth displayed in locked 3D Display Cabinet slots.
     */
    fun createLockedCabinetHologram(rarity: Rarity): Entity {
        val root = Entity().apply { setName("locked_holo_${rarity.code}") }
        val tint = when (rarity) {
            Rarity.SSR -> Color4(0.18f, 0.96f, 0.90f, 0.42f)
            Rarity.SR -> Color4(1.0f, 0.78f, 0.28f, 0.38f)
            Rarity.R -> Color4(0.45f, 0.76f, 1.0f, 0.34f)
        }
        val holoMat = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(tint)
            setOpacity(0.45f)
            setDepthWrite(false)
        }
        val ring = ModelEntity(MeshResource.createTorus(0.032f, 0.0035f), holoMat).apply {
            components.get<TransformComponent>()?.position = Vector3(0f, 0.012f, 0f)
        }
        val crystal = ModelEntity(MeshResource.createCone(0.075f, 0.022f), holoMat).apply {
            components.get<TransformComponent>()?.position = Vector3(0f, 0.055f, 0f)
        }
        root.addChild(ring)
        root.addChild(crystal)
        return root
    }

    /**
     * Vertical glowing rarity light beam radiating from an unboxing gift box during reveal!
     */
    fun createUnboxingLightPillar(rarity: Rarity): Entity {
        val color = when (rarity) {
            Rarity.SSR -> Color4(0.22f, 0.98f, 0.92f, 0.55f)
            Rarity.SR -> Color4(1.0f, 0.82f, 0.25f, 0.50f)
            Rarity.R -> Color4(0.60f, 0.86f, 1.0f, 0.42f)
        }
        val mat = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
            setBaseColor(color)
            setOpacity(0.42f)
            setDepthWrite(false)
        }
        return ModelEntity(MeshResource.createCylinder(height = 0.28f, radius = 0.042f), mat).apply {
            setName("unbox_light_pillar_${rarity.code}")
            components.get<TransformComponent>()?.position = Vector3(0f, 0.14f, 0f)
        }
    }

    fun createMachineFallback(): Entity {
        val root = Entity().apply { setName("fallback_gacha_machine") }
        val redMat = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
            setBaseColor(Color4(0.76f, 0.09f, 0.14f, 1f))
            setRoughness(0.25f)
            setMetallic(0.22f)
        }
        val body = ModelEntity(MeshResource.createCylinder(height = 0.16f, radius = 0.088f), redMat).apply {
            components.get<TransformComponent>()?.position = Vector3(0f, 0.08f, 0f)
        }
        root.addChild(body)
        return root
    }

    fun createKnobFallback(): Entity {
        val goldMat = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
            setBaseColor(Color4(0.96f, 0.78f, 0.24f, 1f))
            setMetallic(0.90f)
            setRoughness(0.20f)
        }
        return ModelEntity(MeshResource.createBox(Vector3(0.046f, 0.014f, 0.018f), 0.003f), goldMat)
    }

    fun createCabinetFallback(): Entity {
        val woodMat = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
            setBaseColor(Color4(0.24f, 0.12f, 0.07f, 1f))
            setRoughness(0.45f)
        }
        return ModelEntity(MeshResource.createBox(Vector3(0.76f, 0.94f, 0.25f), 0.01f), woodMat).apply {
            components.get<TransformComponent>()?.position = Vector3(0f, 0.47f, 0f)
        }
    }

    fun createDioramaFallback(): Entity {
        val snowMat = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
            setBaseColor(Color4(0.93f, 0.96f, 1f, 1f))
            setRoughness(0.75f)
        }
        return ModelEntity(MeshResource.createCylinder(height = 0.022f, radius = 0.27f), snowMat).apply {
            components.get<TransformComponent>()?.position = Vector3(0f, 0.011f, 0f)
        }
    }

    fun createCapsuleFallback(rarity: Rarity): Entity {
        val color = when (rarity) {
            Rarity.R -> Color4(0.76f, 0.88f, 0.98f, 1f)
            Rarity.SR -> Color4(0.98f, 0.82f, 0.28f, 1f)
            Rarity.SSR -> Color4(0.20f, 0.94f, 0.88f, 1f)
        }
        val mat = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
            setBaseColor(color)
            setRoughness(0.20f)
            setMetallic(0.45f)
        }
        return ModelEntity(MeshResource.createSphere(0.026f), mat)
    }

    fun createGiftBoxFallback(rarity: Rarity, isLid: Boolean): Entity {
        val color = when (rarity) {
            Rarity.R -> Color4(0.76f, 0.14f, 0.18f, 1f)
            Rarity.SR -> Color4(0.12f, 0.56f, 0.30f, 1f)
            Rarity.SSR -> Color4(0.20f, 0.92f, 0.88f, 1f)
        }
        val mat = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
            setBaseColor(color)
            setRoughness(0.28f)
            setMetallic(0.35f)
        }
        val h = if (isLid) 0.022f else 0.062f
        val w = if (isLid) 0.090f else 0.084f
        return ModelEntity(MeshResource.createBox(Vector3(w, h, w), 0.004f), mat).apply {
            components.get<TransformComponent>()?.position = Vector3(0f, h * 0.5f, 0f)
        }
    }

    fun createFigureFallback(figure: FigureId): Entity {
        val color = when (figure.rarity) {
            Rarity.R -> Color4(0.85f, 0.50f, 0.25f, 1f)
            Rarity.SR -> Color4(0.92f, 0.22f, 0.28f, 1f)
            Rarity.SSR -> Color4(0.22f, 0.92f, 0.84f, 1f)
        }
        val mat = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
            setBaseColor(color)
            setRoughness(0.35f)
            setMetallic(0.25f)
        }
        return ModelEntity(MeshResource.createCone(height = 0.085f, radius = 0.026f), mat).apply {
            components.get<TransformComponent>()?.position = Vector3(0f, 0.042f, 0f)
        }
    }

    fun createSoftGlowTexture(size: Int = 64): TextureResource {
        val safe = size.coerceIn(16, 128)
        val half = safe / 2f
        val bitmap = Bitmap.createBitmap(safe, safe, Bitmap.Config.ARGB_8888)
        for (y in 0 until safe) {
            for (x in 0 until safe) {
                val dx = x - half
                val dy = y - half
                val dist = (sqrt(dx * dx + dy * dy) / half).coerceIn(0f, 1f)
                val falloff = (1f - dist) * (1f - dist)
                val alpha = (255f * falloff).toInt().coerceIn(0, 255)
                bitmap.setPixel(x, y, AndroidColor.argb(alpha, 255, 255, 255))
            }
        }
        return TextureResource.create(bitmap)
    }
}
