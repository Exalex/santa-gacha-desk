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
import androidx.compose.ui.unit.Dp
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
import com.picoapp.santagachadesk.ui.CabinetGlassHeader
import com.picoapp.santagachadesk.ui.CleanRecordRestorePill
import com.picoapp.santagachadesk.ui.GlassOrnamentDockBar
import com.picoapp.santagachadesk.ui.RevealGlassBanner
import java.io.File

/**
 * Transparent borderless AttachmentPanelStyle so the physical 3D walnut & brushed-brass
 * carrier models (`holiday_control_pad.glb`, `cabinet_crest_plaque.glb`, `fortune_scroll_frame.glb`)
 * serve as the real 3D frames around each embedded interactive Compose screen!
 */
private val DiegeticEmbeddedStyle = AttachmentPanelStyle(
    backgroundMaterial = Material.None,
    cornerRadius = 12.dp,
    highlight = MaterialHighlight.Hidden,
)

/**
 * V6 Diegetic 3D Holiday Spatial Stage for 《圣诞盲盒扭蛋机 MR》(Santa Gacha Desk).
 *
 * - Embeds all 3 interactive UI screens strictly INSIDE their matching 3D walnut & brushed-brass
 *   carriers at local `z = +0.012f` (4mm cleanly in front of each carrier's `z = +0.008m` velvet screen),
 *   sized precisely via `LocalPhysicalLengthConverter.dpToLength` so zero overflow ever occurs!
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

    var holidayPadPanelEntity by remember { mutableStateOf<Entity?>(null) }
    var holidayPadPanelScale by remember { mutableStateOf(1f) }
    var fortuneScrollPanelEntity by remember { mutableStateOf<Entity?>(null) }
    var fortuneScrollPanelScale by remember { mutableStateOf(1f) }
    var cleanRestoreEntity by remember { mutableStateOf<Entity?>(null) }

    fun fitScaleToBezel(widthDp: Dp, heightDp: Dp, targetWidthM: Float, targetHeightM: Float): Float {
        val rawW = converter.dpToLength(widthDp, LengthUnit.Meters).coerceAtLeast(0.05f)
        val rawH = converter.dpToLength(heightDp, LengthUnit.Meters).coerceAtLeast(0.02f)
        return minOf(targetWidthM / rawW, targetHeightM / rawH)
    }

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
            AttachmentPanel(id = PANEL_HOLIDAY_PAD, style = DiegeticEmbeddedStyle) {
                Box(modifier = Modifier.background(Color.Transparent)) {
                    GlassOrnamentDockBar(
                        state = state,
                        onAction = store::dispatch,
                    )
                }
            }
            AttachmentPanel(id = PANEL_CABINET_PLAQUE, style = DiegeticEmbeddedStyle) {
                Box(modifier = Modifier.background(Color.Transparent)) {
                    CabinetGlassHeader(
                        state = state,
                        onAction = store::dispatch,
                    )
                }
            }
            AttachmentPanel(id = PANEL_FORTUNE_SCROLL, style = DiegeticEmbeddedStyle) {
                Box(modifier = Modifier.background(Color.Transparent)) {
                    RevealGlassBanner(
                        reveal = state.lastReveal,
                        notice = state.bannerNotice,
                        onDismiss = { store.dispatch(GachaAction.DismissRevealBanner) },
                    )
                }
            }
            AttachmentPanel(id = PANEL_CLEAN_RESTORE, style = DiegeticEmbeddedStyle) {
                Box(modifier = Modifier.background(Color.Transparent)) {
                    CleanRecordRestorePill(
                        onExitCleanMode = { store.dispatch(GachaAction.SetCleanRecordMode(false)) },
                    )
                }
            }
        },
        update = { _, _ ->
            stageController.syncState(state)
            audioController.syncState(state)
            // Keep ALL AttachmentPanels ALWAYS `enabled = true` so PICO OS 6 never drops/blacks their
            // Android Surface; show/hide strictly via microscopic `scaleVector` (`0.0001f`).
            val showPad = !state.cleanRecordMode
            val showScroll = (state.lastReveal != null || state.bannerNotice != null) && !state.cleanRecordMode
            holidayPadPanelEntity?.components?.get<TransformComponent>()?.scaleVector =
                if (showPad) Vector3(holidayPadPanelScale, holidayPadPanelScale, 1f) else Vector3(0.0001f, 0.0001f, 1f)
            fortuneScrollPanelEntity?.components?.get<TransformComponent>()?.apply {
                position = Vector3(
                    0.0f,
                    0.0f,
                    if (showScroll) GachaConstants.FORTUNE_SCROLL_SCREEN_Z_OFFSET else -0.002f,
                )
                scaleVector = if (showScroll) {
                    Vector3(fortuneScrollPanelScale, fortuneScrollPanelScale, 1f)
                } else {
                    Vector3(0.0001f, 0.0001f, 1f)
                }
            }
            cleanRestoreEntity?.components?.get<TransformComponent>()?.scaleVector =
                if (state.cleanRecordMode) Vector3(0.82f, 0.82f, 0.82f) else Vector3(0.0001f, 0.0001f, 0.0001f)
        },
    ) { content, attachments ->
        // Initialize all 3D models & diegetic walnut/brass carrier roots first
        stageController.initialize(content, store.state.value)
        audioController.initialize(content)
        audioController.startBgm()

        // 1. Mount Holiday Control Pad embedded screen strictly inside `holiday_control_pad.glb` (`0.490m × 0.095m`)
        //    ALWAYS `enabled = true` (hide/show strictly via scaleVector so PICO Surface stays GPU-warm!)
        attachments.entity(PANEL_HOLIDAY_PAD)?.let { panel ->
            val s = fitScaleToBezel(560.dp, 108.dp, targetWidthM = 0.464f, targetHeightM = 0.089f)
            val showPad = !store.state.value.cleanRecordMode
            panel.components.get<TransformComponent>()?.apply {
                position = Vector3(0.0f, 0.0f, GachaConstants.CARRIER_SCREEN_Z_OFFSET)
                eulerAngles = EulerAngles(0f, 0f, 0f)
                scaleVector = if (showPad) Vector3(s, s, 1f) else Vector3(0.0001f, 0.0001f, 1f)
            }
            panel.enabled = true
            stageController.holidayPadRoot.addChild(panel)
            holidayPadPanelScale = s
            holidayPadPanelEntity = panel
        }

        // 2. Mount Cabinet Crest Plaque screen strictly inside `cabinet_crest_plaque.glb` (`0.440m × 0.115m`)
        attachments.entity(PANEL_CABINET_PLAQUE)?.let { panel ->
            val s = fitScaleToBezel(480.dp, 124.dp, targetWidthM = 0.416f, targetHeightM = 0.108f)
            panel.components.get<TransformComponent>()?.apply {
                position = Vector3(0.0f, 0.0f, GachaConstants.CARRIER_SCREEN_Z_OFFSET)
                eulerAngles = EulerAngles(0f, 0f, 0f)
                scaleVector = Vector3(s, s, 1f)
            }
            panel.enabled = true
            stageController.cabinetPlaqueRoot.addChild(panel)
        }

        // 3. Mount Fortune Scroll screen strictly inside `fortune_scroll_frame.glb` (`0.480m × 0.115m`)
        //    Mounted at z = +0.018m (10mm cleanly in front of burgundy parchment +0.008m, inside +0.036m brass rollers)
        //    ALWAYS `enabled = true` on ALWAYS-enabled `fortuneScrollRoot`, hidden via `scaleVector = 0.0001f`
        //    so its Android Surface stays GPU-warm from frame 1 (zero solid-black surface bug!).
        attachments.entity(PANEL_FORTUNE_SCROLL)?.let { panel ->
            val s = fitScaleToBezel(500.dp, 120.dp, targetWidthM = 0.452f, targetHeightM = 0.108f)
            val showScroll = (store.state.value.lastReveal != null || store.state.value.bannerNotice != null) &&
                !store.state.value.cleanRecordMode
            panel.components.get<TransformComponent>()?.apply {
                position = Vector3(
                    0.0f,
                    0.0f,
                    if (showScroll) GachaConstants.FORTUNE_SCROLL_SCREEN_Z_OFFSET else -0.002f,
                )
                eulerAngles = EulerAngles(0f, 0f, 0f)
                scaleVector = if (showScroll) Vector3(s, s, 1f) else Vector3(0.0001f, 0.0001f, 1f)
            }
            panel.enabled = true
            stageController.fortuneScrollRoot.addChild(panel)
            fortuneScrollPanelScale = s
            fortuneScrollPanelEntity = panel
        }

        // 4. Discreet Clean Record Mode restore pill (ALWAYS enabled = true; scaled to 0.0001f unless active)
        attachments.entity(PANEL_CLEAN_RESTORE)?.let { panel ->
            val showRestore = store.state.value.cleanRecordMode
            panel.components.get<TransformComponent>()?.apply {
                position = Vector3(0.0f, 1.07f, -1.14f)
                eulerAngles = EulerAngles(-14f, 0f, 0f)
                scaleVector = if (showRestore) Vector3(0.82f, 0.82f, 0.82f) else Vector3(0.0001f, 0.0001f, 0.0001f)
            }
            panel.enabled = true
            content.addEntity(panel)
            cleanRestoreEntity = panel
        }
    }
}

private const val PANEL_HOLIDAY_PAD = "v6_holiday_pad_screen"
private const val PANEL_CABINET_PLAQUE = "v6_cabinet_plaque_screen"
private const val PANEL_FORTUNE_SCROLL = "v6_fortune_scroll_screen"
private const val PANEL_CLEAN_RESTORE = "v6_clean_restore_pill"
