package com.picoapp.santagachadesk.audio

import android.os.SystemClock
import android.util.Log
import com.pico.spatial.core.container.SpatialViewContent
import com.pico.spatial.core.ecs.ChannelAudioComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ObjectAudioComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.audio.AudioInterpolatorType
import com.pico.spatial.core.ecs.audio.AudioPlayerController
import com.pico.spatial.core.ecs.audio.Directivity
import com.pico.spatial.core.ecs.audio.DistanceAttenuationMode
import com.pico.spatial.core.ecs.resource.AudioResource
import com.pico.spatial.core.math.Vector3
import com.picoapp.santagachadesk.contract.AssetManifest
import com.picoapp.santagachadesk.contract.GachaConstants
import com.picoapp.santagachadesk.contract.GachaState
import com.picoapp.santagachadesk.contract.Vec3
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Spatial audio controller for Santa Gacha Desk V7 on PICO Spatial SDK 6.3.4.
 * Supports seamless crossfade between Cozy Music-Box BGM (`bgm_gacha_cozy.wav`)
 * and Grand Christmas Anthem (`bgm_finale_anthem.wav`), plus spatialized SFX pools.
 * Strictly capped at <= 22 pooled AudioPlayerControllers (SDK limit is 40).
 */
class SpatialAudioController {
    private data class PooledEmitter(
        val entity: Entity,
        val controller: AudioPlayerController,
    )

    private data class EmitterPool(
        val emitters: List<PooledEmitter>,
        var cursor: Int = 0,
        var lastPlayedMs: Long = 0L,
    )

    private var audioRoot: Entity? = null
    private var cozyBgmController: AudioPlayerController? = null
    private var finaleBgmController: AudioPlayerController? = null
    private val loadedResources = LinkedHashMap<String, AudioResource>()
    private val sfxPools = LinkedHashMap<String, EmitterPool>()

    private var initialized: Boolean = false
    private var released: Boolean = false
    private var bgmEnabled: Boolean = true
    private var sfxEnabled: Boolean = true
    private var finaleModeActive: Boolean = false
    private var bgmStarted: Boolean = false
    private var lastHandledSeqId: Long = -1L

    suspend fun initialize(content: SpatialViewContent) {
        if (initialized || released) return

        val loaded = withContext(Dispatchers.IO) {
            val map = LinkedHashMap<String, AudioResource>(AssetManifest.Audio.ALL.size)
            for (path in AssetManifest.Audio.ALL) {
                val uri = AssetManifest.toAssetUri(path)
                val name = path.substringAfterLast('/').substringBeforeLast('.')
                runCatching {
                    AudioResource.load(name = name, path = uri, loadType = LoadType.FROM_ASSETS)
                }.onSuccess { res ->
                    if (res.valid) map[path] = res
                }.onFailure { err ->
                    Log.w(TAG, "Failed to load audio $uri", err)
                }
            }
            map
        }

        withContext(Dispatchers.Main) {
            if (released) {
                loaded.values.forEach { runCatching { it.close() } }
                return@withContext
            }
            loadedResources.putAll(loaded)

            val root = Entity().apply { setName("gacha_audio_root") }
            audioRoot = root
            content.addEntity(root)

            var totalControllers = 0
            loadedResources[AssetManifest.Audio.BGM_COZY]?.let { bgmRes ->
                val bgmEntity = Entity().apply {
                    setName("audio_bgm_gacha_cozy")
                    components.set(ChannelAudioComponent(volume = BGM_VOLUME))
                }
                root.addChild(bgmEntity)
                val ctrl = bgmEntity.prepareAudio(bgmRes)
                if (ctrl.valid) {
                    ctrl.setLoop(true)
                    ctrl.setVolume(if (bgmEnabled && !finaleModeActive) BGM_VOLUME else 0f)
                    cozyBgmController = ctrl
                    totalControllers++
                }
            }

            loadedResources[AssetManifest.Audio.BGM_FINALE_ANTHEM]?.let { anthemRes ->
                val anthemEntity = Entity().apply {
                    setName("audio_bgm_finale_anthem")
                    components.set(ChannelAudioComponent(volume = FINALE_BGM_VOLUME))
                }
                root.addChild(anthemEntity)
                val ctrl = anthemEntity.prepareAudio(anthemRes)
                if (ctrl.valid) {
                    ctrl.setLoop(true)
                    ctrl.setVolume(if (bgmEnabled && finaleModeActive) FINALE_BGM_VOLUME else 0f)
                    finaleBgmController = ctrl
                    totalControllers++
                }
            }

            for (path in AssetManifest.Audio.ALL) {
                if (path == AssetManifest.Audio.BGM_COZY || path == AssetManifest.Audio.BGM_FINALE_ANTHEM) continue
                val res = loadedResources[path] ?: continue
                val poolSize = poolSizeFor(path)
                val emitters = ArrayList<PooledEmitter>(poolSize)
                val baseName = path.substringAfterLast('/').substringBeforeLast('.')
                val isUi = path == AssetManifest.Audio.SFX_UI_CLICK

                for (slot in 0 until poolSize) {
                    if (totalControllers >= MAX_CONTROLLERS) break
                    val emitter = Entity().apply {
                        setName("audio_sfx_${baseName}_$slot")
                        components.get<TransformComponent>()?.position = DEFAULT_WORLD_POS
                        components.set(
                            ObjectAudioComponent(
                                volume = volumeFor(path),
                                directivity = Directivity(pattern = 0f, sharpness = 0f),
                                distanceAttenuationMode = if (isUi) {
                                    DistanceAttenuationMode.FIXED
                                } else {
                                    DistanceAttenuationMode.INVERSE_SQUARED
                                },
                                reverbVolume = if (isUi) 0.12f else 0.38f,
                                soundRadiusLevel = 0.16f,
                            ),
                        )
                    }
                    root.addChild(emitter)
                    val ctrl = emitter.prepareAudio(res)
                    if (ctrl.valid) {
                        ctrl.setLoop(false)
                        ctrl.setVolume(if (sfxEnabled) volumeFor(path) else 0f)
                        emitters += PooledEmitter(emitter, ctrl)
                        totalControllers++
                    }
                }
                if (emitters.isNotEmpty()) {
                    sfxPools[path] = EmitterPool(emitters)
                }
            }

            initialized = true
            if (bgmStarted && bgmEnabled) {
                syncBgmPlayback(fadeMs = 0L)
            }
        }
    }

    fun startBgm() {
        bgmStarted = true
        if (!initialized || released || !bgmEnabled) return
        syncBgmPlayback(fadeMs = 0L)
    }

    fun syncState(state: GachaState) {
        val bgmStateChanged = bgmEnabled != state.bgmEnabled ||
            sfxEnabled != state.sfxEnabled ||
            finaleModeActive != state.grandFinaleActive
        if (bgmStateChanged) {
            bgmEnabled = state.bgmEnabled
            sfxEnabled = state.sfxEnabled
            finaleModeActive = state.grandFinaleActive
            applyVolumeState()
        }
        val cue = state.lastAudioCue ?: return
        if (cue.sequenceId > lastHandledSeqId) {
            lastHandledSeqId = cue.sequenceId
            playSfx(cue.assetPath, cue.worldPosition)
        }
    }

    fun playSfx(assetPath: String, worldPos: Vec3? = null) {
        if (!initialized || released || !sfxEnabled) return
        val key = assetPath.removePrefix(AssetManifest.ASSET_URI_PREFIX)
        val pool = sfxPools[key] ?: return

        val now = SystemClock.elapsedRealtime()
        if (now - pool.lastPlayedMs < RETRIGGER_GUARD_MS) return
        pool.lastPlayedMs = now

        val chosen = pool.emitters.firstOrNull { it.controller.valid && !it.controller.isPlaying() }
            ?: pool.emitters[pool.cursor % pool.emitters.size].also {
                pool.cursor = (pool.cursor + 1) % pool.emitters.size
            }

        chosen.entity.components.get<TransformComponent>()?.position =
            if (worldPos != null) Vector3(worldPos.x, worldPos.y, worldPos.z) else DEFAULT_WORLD_POS

        val ctrl = chosen.controller
        if (!ctrl.valid) return
        runCatching {
            if (ctrl.isPlaying()) ctrl.stop()
            ctrl.setVolume(volumeFor(key))
            ctrl.seekTo(0L)
            ctrl.play()
        }
    }

    fun release() {
        if (released) return
        released = true
        initialized = false

        listOfNotNull(cozyBgmController, finaleBgmController).forEach { ctrl ->
            runCatching {
                if (ctrl.valid && ctrl.isPlaying()) ctrl.stop()
                ctrl.close()
            }
        }
        cozyBgmController = null
        finaleBgmController = null

        sfxPools.values.forEach { pool ->
            pool.emitters.forEach { e ->
                runCatching {
                    if (e.controller.valid && e.controller.isPlaying()) e.controller.stop()
                    e.controller.close()
                }
            }
        }
        sfxPools.clear()

        loadedResources.values.forEach { runCatching { it.close() } }
        loadedResources.clear()

        audioRoot?.let { root ->
            runCatching { if (root.valid) root.destroy(recursively = true) }
        }
        audioRoot = null
    }

    private fun syncBgmPlayback(fadeMs: Long) {
        if (!initialized || released) return
        val activeCtrl = if (finaleModeActive && finaleBgmController != null) finaleBgmController else cozyBgmController
        val inactiveCtrl = if (activeCtrl === finaleBgmController) cozyBgmController else finaleBgmController
        val targetVol = if (activeCtrl === finaleBgmController) FINALE_BGM_VOLUME else BGM_VOLUME

        inactiveCtrl?.let { ctrl ->
            if (ctrl.valid) {
                runCatching {
                    if (fadeMs > 0L) ctrl.fade(0f, fadeMs, AudioInterpolatorType.CUBIC) else ctrl.setVolume(0f)
                    if (ctrl.isPlaying()) ctrl.pause()
                }
            }
        }
        activeCtrl?.let { ctrl ->
            if (ctrl.valid) {
                runCatching {
                    if (bgmEnabled && bgmStarted) {
                        ctrl.setLoop(true)
                        if (!ctrl.isPlaying()) ctrl.play()
                        if (fadeMs > 0L) {
                            ctrl.fade(targetVol, fadeMs, AudioInterpolatorType.CUBIC)
                        } else {
                            ctrl.setVolume(targetVol)
                        }
                    } else {
                        if (fadeMs > 0L) ctrl.fade(0f, fadeMs, AudioInterpolatorType.CUBIC) else ctrl.setVolume(0f)
                        if (ctrl.isPlaying()) ctrl.pause()
                    }
                }
            }
        }
    }

    private fun applyVolumeState() {
        if (!initialized || released) return
        syncBgmPlayback(fadeMs = 260L)
        sfxPools.forEach { (key, pool) ->
            val v = if (sfxEnabled) volumeFor(key) else 0f
            pool.emitters.forEach { e ->
                if (e.controller.valid) {
                    runCatching {
                        e.controller.setVolume(v)
                        if (!sfxEnabled && e.controller.isPlaying()) e.controller.stop()
                    }
                }
            }
        }
    }

    private fun poolSizeFor(path: String): Int = when (path) {
        AssetManifest.Audio.SFX_CELEBRATION,
        AssetManifest.Audio.SFX_FINALE_FANFARE,
        AssetManifest.Audio.SFX_RESONANCE_CHIME,
        AssetManifest.Audio.SFX_OPEN_SSR -> 1
        else -> 2
    }

    private fun volumeFor(path: String): Float = when (path) {
        AssetManifest.Audio.SFX_UI_CLICK -> 0.55f
        AssetManifest.Audio.SFX_OPEN_SSR,
        AssetManifest.Audio.SFX_FINALE_FANFARE,
        AssetManifest.Audio.SFX_CELEBRATION -> 0.96f
        AssetManifest.Audio.SFX_RESONANCE_CHIME -> 0.92f
        else -> 0.88f
    }

    companion object {
        private const val TAG = "GachaAudio"
        private const val MAX_CONTROLLERS = 22
        private const val BGM_VOLUME = 0.46f
        private const val FINALE_BGM_VOLUME = 0.54f
        private const val RETRIGGER_GUARD_MS = 35L
        private val DEFAULT_WORLD_POS = Vector3(
            GachaConstants.TABLETOP_ANCHOR.x,
            GachaConstants.TABLETOP_ANCHOR.y + 0.18f * GachaConstants.TABLETOP_SCALE,
            GachaConstants.TABLETOP_ANCHOR.z,
        )
    }
}
