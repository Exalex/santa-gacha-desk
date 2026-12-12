package com.picoapp.santagachadesk.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Text
import com.picoapp.santagachadesk.contract.GachaAction
import com.picoapp.santagachadesk.contract.GachaConstants
import com.picoapp.santagachadesk.contract.GachaState
import com.picoapp.santagachadesk.contract.MachinePhase
import com.picoapp.santagachadesk.contract.SpaceMode

/**
 * Sci-Fi Tactical / Xianxia Star-Compass Holographic Console for Santa Gacha Desk V3.
 * Uses a single cached AGSL [HoloChamferPanel] + pure Canvas [StarCompassEnergyOrb]s and
 * fixed dimensions so PICO OS 6's transparent AttachmentPanel surface stays 100% crisp.
 */
@Composable
fun StarCompassControlHud(
    state: GachaState,
    onAction: (GachaAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (state.cleanRecordMode) {
        Box(
            modifier = modifier
                .background(Color.Transparent)
                .padding(8.dp),
            contentAlignment = Alignment.Center,
        ) {
            HoloIconOrb(
                glyph = HoloGlyph.CAMERA_LENS,
                contentDescriptionText = "退出纯净拍大片",
                active = true,
                accentColor = Color(0xFFF6C94E),
                orbSize = 68.dp,
                onClick = { onAction(GachaAction.SetCleanRecordMode(false)) },
            )
        }
        return
    }

    val isReadyToUnbox = state.phase == MachinePhase.CAPSULE_READY && state.activeCapsule != null
    val ssrRemaining = (GachaConstants.SSR_HARD_PITY - state.pity.pullsSinceSsr).coerceAtLeast(1)
    val isAudioOn = state.bgmEnabled || state.sfxEnabled
    val isRoomScale = state.spaceMode == SpaceMode.ROOM_SCALE

    HoloChamferPanel(
        modifier = modifier.width(452.dp),
        accent = if (isReadyToUnbox) Color(0xFFF6C94E) else Color(0xFF2EEAE0),
        chamferDp = 26.dp,
        horizontalPadding = 26.dp,
        verticalPadding = 22.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            // Minimalist Star-Compass Telemetry Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = "✦ 星轨圣诞扭蛋仪",
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFFFFF7E2),
                    )
                    Text(
                        text = "STAR-COMPASS MR  ·  SSR保底 $ssrRemaining 抽",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF7BECE5),
                    )
                }
                HoloIconOrb(
                    glyph = HoloGlyph.CAMERA_LENS,
                    contentDescriptionText = "纯净拍大片",
                    active = false,
                    accentColor = Color(0xFFF6C94E),
                    orbSize = 52.dp,
                    onClick = { onAction(GachaAction.SetCleanRecordMode(true)) },
                )
            }

            // Primary Energy Core Row: Giant Rotating Star-Compass Orb + Satellite ×10 Vortex Orb
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                val corePrimary = if (isReadyToUnbox) Color(0xFF2EEAE0) else Color(0xFFE83248)
                val coreSecondary = Color(0xFFF6C94E)
                val coreLabel = if (isReadyToUnbox) "拆开盲盒" else "单抽扭蛋"
                val coreSub = if (isReadyToUnbox) {
                    val rCode = state.activeCapsule?.rarity?.code ?: "R"
                    val rem = state.pendingQueue.size
                    if (rem > 0) "[$rCode] 余$rem" else "[$rCode] 轻点拆封"
                } else {
                    "SINGLE PULL"
                }

                StarCompassEnergyOrb(
                    orbSize = 160.dp,
                    primary = corePrimary,
                    secondary = coreSecondary,
                    contentDescriptionText = coreLabel,
                    onClick = {
                        if (isReadyToUnbox) {
                            onAction(GachaAction.CrackActiveCapsule)
                        } else {
                            onAction(GachaAction.RequestSingleDraw)
                        }
                    },
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = coreLabel,
                            fontSize = 23.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFFFFFBF0),
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = coreSub,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFFFFE594),
                        )
                    }
                }

                StarCompassEnergyOrb(
                    orbSize = 124.dp,
                    primary = Color(0xFF6B4EFF),
                    secondary = Color(0xFFF6C94E),
                    contentDescriptionText = "10连狂欢",
                    onClick = { onAction(GachaAction.RequestTenPull) },
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "×10",
                            fontSize = 30.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color(0xFFFFF3BE),
                        )
                        Text(
                            text = "十连狂欢",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF9DF7F2),
                        )
                    }
                }
            }

            // Curved Tactical Orbital Icon Dock (zero flat e-commerce text buttons!)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                HoloIconOrb(
                    glyph = HoloGlyph.ROTATE_LEFT,
                    contentDescriptionText = "向左旋转",
                    active = false,
                    orbSize = 54.dp,
                    onClick = { onAction(GachaAction.RotateStage(-30f)) },
                )
                HoloIconOrb(
                    glyph = if (isRoomScale) HoloGlyph.SCALE_ROOM else HoloGlyph.SCALE_DESK,
                    contentDescriptionText = if (isRoomScale) "切换桌面尺度" else "切换全屋尺度",
                    active = isRoomScale,
                    accentColor = Color(0xFF2EEAE0),
                    orbSize = 58.dp,
                    onClick = {
                        val next = if (isRoomScale) SpaceMode.TABLETOP else SpaceMode.ROOM_SCALE
                        onAction(GachaAction.SetSpaceMode(next))
                    },
                )
                HoloIconOrb(
                    glyph = HoloGlyph.AURORA_STAR,
                    contentDescriptionText = "全屋极光飘雪庆典",
                    active = state.celebrationActive,
                    enabled = state.celebrationUnlocked,
                    accentColor = Color(0xFFF6C94E),
                    orbSize = 58.dp,
                    onClick = {
                        if (state.celebrationUnlocked) {
                            onAction(GachaAction.SetCelebrationActive(!state.celebrationActive))
                        }
                    },
                )
                HoloIconOrb(
                    glyph = if (isAudioOn) HoloGlyph.AUDIO_ON else HoloGlyph.AUDIO_OFF,
                    contentDescriptionText = if (isAudioOn) "静音" else "开启音效",
                    active = isAudioOn,
                    accentColor = Color(0xFF7AC8FF),
                    orbSize = 58.dp,
                    onClick = {
                        val next = !isAudioOn
                        onAction(GachaAction.SetBgmEnabled(next))
                        onAction(GachaAction.SetSfxEnabled(next))
                    },
                )
                HoloIconOrb(
                    glyph = HoloGlyph.ROTATE_RIGHT,
                    contentDescriptionText = "向右旋转",
                    active = false,
                    orbSize = 54.dp,
                    onClick = { onAction(GachaAction.RotateStage(30f)) },
                )
            }
        }
    }
}
