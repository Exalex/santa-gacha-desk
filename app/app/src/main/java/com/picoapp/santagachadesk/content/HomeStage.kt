package com.picoapp.santagachadesk.content

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.EulerAngles
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.ui.foundation.content.AttachmentPanelStyle
import com.pico.spatial.ui.foundation.content.SpatialView
import com.pico.spatial.ui.foundation.gesture.TargetEntity
import com.pico.spatial.ui.foundation.gesture.detectSpatialDragGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialRotateGesture
import com.pico.spatial.ui.foundation.gesture.detectSpatialTapGesture
import com.pico.spatial.ui.platform.LengthUnit
import com.pico.spatial.ui.platform.LocalPhysicalLengthConverter
import com.pico.spatial.ui.platform.LocalStageUpperLimbRenderModelManager
import com.pico.spatial.ui.platform.Material
import com.pico.spatial.ui.platform.MaterialHighlight
import com.pico.spatial.ui.platform.ability.UpperLimbRenderMode
import com.picoapp.santagachadesk.audio.SpatialAudioController
import com.picoapp.santagachadesk.contract.GachaAction
import com.picoapp.santagachadesk.contract.GachaConstants
import com.picoapp.santagachadesk.contract.Quat4
import com.picoapp.santagachadesk.core.FileGachaPersistence
import com.picoapp.santagachadesk.core.GachaStore
import com.picoapp.santagachadesk.scene.GachaSceneMath
import com.picoapp.santagachadesk.scene.GachaStageController
import com.picoapp.santagachadesk.ui.CabinetHoloOverlay
import com.picoapp.santagachadesk.ui.FortuneRuneBanner
import com.picoapp.santagachadesk.ui.StarCompassControlHud
import java.io.File

private val TransparentHoloPanelStyle = AttachmentPanelStyle(
    backgroundMaterial = Material.None,
    cornerRadius = 0.dp,
    highlight = MaterialHighlight.Hidden,
)

/**
 * V3 Mixed-Reality Spatial Stage for 《圣诞盲盒扭蛋机 MR》(Santa Gacha Desk).
 *
 * Uses ECS `panelEntity.enabled` toggling for `PANEL_CABINET_HOLO` and `PANEL_FORTUNE_RUNE`
 * instead of collapsing Compose trees to 0×0, keeping every HWUI transparent AttachmentPanel
 * surface 100% crisp across all state transitions.
 */
@Composable
fun HomeStage() {
    val context = LocalContext.current
    val density = LocalDensity.current
    val converter = LocalPhysicalLengthConverter.current
    val upperLimbManager = LocalStageUpperLimbRenderModelManager.current

    val persistence = remember(context) {
        FileGachaPersistence(File(context.filesDir, FileGachaPersistence.DEFAULT_FILE_NAME))
    }
    val store = remember(persistence) { GachaStore(persistence = persistence) }
    val state by store.state.collectAsState()

    val stageController = remember(store) { GachaStageController(store::dispatch) }
    val audioController = remember { SpatialAudioController() }

    var cabinetPanelEntity by remember { mutableStateOf<Entity?>(null) }
    var revealPanelEntity by remember { mutableStateOf<Entity?>(null) }

    LaunchedEffect(upperLimbManager) {
        runCatching {
            upperLimbManager.setUpperLimbRenderMode(UpperLimbRenderMode.Visible)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            audioController.release()
            stageController.dispose()
        }
    }

    SpatialView(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectSpatialTapGesture(context, TargetEntity.any()) { tap ->
                    tap.targetEntity?.let { hit ->
                        stageController.handleTap(hit)
                    }
                }
            }
            .pointerInput(Unit) {
                detectSpatialDragGesture(
                    context = context,
                    targetedToEntity = TargetEntity.any(),
                    onDragEnd = {
                        stageController.handleDragEnd()
                    },
                ) { drag ->
                    val dx = with(density) {
                        converter.dpToLength(drag.dragAmount.x.toDp(), LengthUnit.Meters)
                    }
                    val dy = with(density) {
                        -converter.dpToLength(drag.dragAmount.y.toDp(), LengthUnit.Meters)
                    }
                    val dz = with(density) {
                        converter.dpToLength(drag.dragAmount.z.toDp(), LengthUnit.Meters)
                    }
                    stageController.handleDragDelta(drag.targetEntity, dx, dy, dz)
                }
            }
            .pointerInput(Unit) {
                detectSpatialRotateGesture(
                    context = context,
                    targetedToEntity = TargetEntity.any(),
                    onRotateEnd = {
                        stageController.handleRotateEnd()
                    },
                ) { rotate ->
                    val q = rotate.rotation.toQuaternion()
                    val deltaYaw = GachaSceneMath.quatToYawDeg(Quat4(q.x, q.y, q.z, q.w))
                    stageController.handleRotateDelta(rotate.targetEntity, deltaYaw)
                }
            },
        attachments = {
            AttachmentPanel(id = PANEL_STAR_COMPASS, style = TransparentHoloPanelStyle) {
                Box(modifier = Modifier.background(Color.Transparent)) {
                    StarCompassControlHud(
                        state = state,
                        onAction = store::dispatch,
                    )
                }
            }
            AttachmentPanel(id = PANEL_CABINET_HOLO, style = TransparentHoloPanelStyle) {
                Box(modifier = Modifier.background(Color.Transparent)) {
                    CabinetHoloOverlay(
                        state = state,
                        onAction = store::dispatch,
                    )
                }
            }
            AttachmentPanel(id = PANEL_FORTUNE_RUNE, style = TransparentHoloPanelStyle) {
                Box(modifier = Modifier.background(Color.Transparent)) {
                    FortuneRuneBanner(
                        reveal = state.lastReveal,
                        onDismiss = { store.dispatch(GachaAction.DismissRevealBanner) },
                    )
                }
            }
        },
        update = { _, _ ->
            stageController.syncState(state)
            audioController.syncState(state)
            cabinetPanelEntity?.enabled = !state.cleanRecordMode
            revealPanelEntity?.enabled = (state.lastReveal != null && !state.cleanRecordMode)
        },
    ) { content, attachments ->
        // Mount floating spatial UI panels immediately so HUD is live on frame 1!
        attachments.entity(PANEL_STAR_COMPASS)?.let { panel ->
            panel.components.get<TransformComponent>()?.apply {
                position = Vector3(-0.78f, 1.38f, -1.10f)
                eulerAngles = EulerAngles(0f, 22f, 0f)
                scaleVector = Vector3(1.18f, 1.18f, 1.18f)
            }
            content.addEntity(panel)
        }

        attachments.entity(PANEL_CABINET_HOLO)?.let { panel ->
            panel.components.get<TransformComponent>()?.apply {
                position = Vector3(
                    GachaConstants.CABINET_WORLD_POS.x,
                    GachaConstants.CABINET_WORLD_POS.y + 1.06f,
                    GachaConstants.CABINET_WORLD_POS.z + 0.04f,
                )
                eulerAngles = EulerAngles(4f, GachaConstants.CABINET_WORLD_YAW_DEG, 0f)
                scaleVector = Vector3(1.12f, 1.12f, 1.12f)
            }
            panel.enabled = !store.state.value.cleanRecordMode
            content.addEntity(panel)
            cabinetPanelEntity = panel
        }

        attachments.entity(PANEL_FORTUNE_RUNE)?.let { panel ->
            panel.components.get<TransformComponent>()?.apply {
                position = Vector3(-0.08f, 1.94f, -1.10f)
                eulerAngles = EulerAngles(6f, 0f, 0f)
                scaleVector = Vector3(1.18f, 1.18f, 1.18f)
            }
            panel.enabled = (store.state.value.lastReveal != null && !store.state.value.cleanRecordMode)
            content.addEntity(panel)
            revealPanelEntity = panel
        }

        // Initialize 3D PBR scene (parallelized GLB loads) and spatial audio
        stageController.initialize(content, store.state.value)
        audioController.initialize(content)
        audioController.startBgm()
    }
}

private const val PANEL_STAR_COMPASS = "v3_star_compass_hud"
private const val PANEL_CABINET_HOLO = "v3_cabinet_holo_crest"
private const val PANEL_FORTUNE_RUNE = "v3_fortune_rune_banner"
