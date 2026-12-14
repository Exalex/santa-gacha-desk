package com.picoapp.santagachadesk.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.Text
import com.pico.spatial.ui.design.ToggleButton
import com.pico.spatial.ui.design.ToggleButtonDefaults
import com.pico.spatial.ui.foundation.hover.spatialHoverEffect
import com.picoapp.santagachadesk.contract.BannerNotice
import com.picoapp.santagachadesk.contract.EditionTier
import com.picoapp.santagachadesk.contract.FigureId
import com.picoapp.santagachadesk.contract.GachaAction
import com.picoapp.santagachadesk.contract.GachaConstants
import com.picoapp.santagachadesk.contract.GachaPullResult
import com.picoapp.santagachadesk.contract.GachaState
import com.picoapp.santagachadesk.contract.MachinePhase
import com.picoapp.santagachadesk.contract.Rarity

private object MuseumLuxuryPalette {
    val Ivory = Color(0xFFFAF3E6)
    val WarmMuted = Color(0xFFD6C8B4)
    val BrushedGold = Color(0xFFF3CF7A)
    val BrassBorder = Color(0xAAcfa24d)
    val DarkInk = Color(0xFF1A1206)
    val CrimsonFill = Color(0xFFB8253E)
    val AmberGoldFill = Color(0xFFC9861A)
    val PineEmeraldFill = Color(0xFF1E6F54)
    val RecessedDarkFill = Color(0xCC262026)
    val RecessedActiveFill = Color(0xDD3A2E22)
    val ClearCrimsonFill = Color(0xBB6E1D2B)
    val SsrAccent = Color(0xFF5CF2E6)
    val SrAccent = Color(0xFFF5CE6B)
    val RAccent = Color(0xFF8FD4FF)
}

/**
 * V6 Embedded UI for `holiday_control_pad.glb` (recessed matte espresso screen `0.490m × 0.095m`).
 * Fixed `560.dp × 108.dp` matching the exact 5.16:1 recessed screen aspect ratio with Museum Holiday
 * Luxury palette (warm ivory, brushed gold, crimson, pine emerald) and >= 64dp `eye_hand` gaze buttons.
 */
@Composable
fun GlassOrnamentDockBar(
    state: GachaState,
    onAction: (GachaAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isReadyToUnbox = state.phase == MachinePhase.CAPSULE_READY && state.activeCapsule != null
    val isAudioOn = state.bgmEnabled || state.sfxEnabled
    val unlockedFigures = FigureId.entries.filter { (state.collectionCounts[it] ?: 0) > 0 }
    val nextSummonFigure = unlockedFigures.getOrNull(state.placedFigures.size % unlockedFigures.size.coerceAtLeast(1))
    val brassPillShape = RoundedCornerShape(18.dp)

    PicoTheme {
        Row(
            modifier = modifier
                .width(560.dp)
                .height(108.dp)
                .background(Color.Transparent)
                .padding(horizontal = 10.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // 1. 单抽 (Crimson velvet + warm ivory)
            Button(
                onClick = { onAction(GachaAction.RequestSingleDraw) },
                modifier = Modifier
                    .width(100.dp)
                    .height(76.dp)
                    .spatialHoverEffect(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MuseumLuxuryPalette.CrimsonFill,
                    contentColor = MuseumLuxuryPalette.Ivory,
                ),
            ) {
                Text(
                    text = "单抽",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MuseumLuxuryPalette.Ivory,
                )
            }

            // 2. 十连 (Brushed amber-gold + deep espresso ink)
            Button(
                onClick = { onAction(GachaAction.RequestTenPull) },
                modifier = Modifier
                    .width(100.dp)
                    .height(76.dp)
                    .spatialHoverEffect(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MuseumLuxuryPalette.AmberGoldFill,
                    contentColor = MuseumLuxuryPalette.DarkInk,
                ),
            ) {
                Text(
                    text = "十连",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MuseumLuxuryPalette.DarkInk,
                )
            }

            // 3. 拆盒 / 取物 (Pine emerald when ready or cabinet treasure available)
            Button(
                onClick = {
                    when {
                        isReadyToUnbox -> onAction(GachaAction.CrackActiveCapsule)
                        nextSummonFigure != null -> onAction(GachaAction.SpawnFromCabinet(nextSummonFigure))
                        else -> onAction(GachaAction.RequestSingleDraw)
                    }
                },
                modifier = Modifier
                    .width(106.dp)
                    .height(76.dp)
                    .spatialHoverEffect(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MuseumLuxuryPalette.PineEmeraldFill,
                    contentColor = MuseumLuxuryPalette.Ivory,
                ),
            ) {
                Text(
                    text = if (isReadyToUnbox) "拆盒" else "取物",
                    fontSize = 22.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MuseumLuxuryPalette.Ivory,
                )
            }

            // 4. 声音 / 静音 (Brass-rimmed recessed espresso button)
            ToggleButton(
                checked = isAudioOn,
                onCheckedChange = { next ->
                    onAction(GachaAction.SetBgmEnabled(next))
                    onAction(GachaAction.SetSfxEnabled(next))
                },
                modifier = Modifier
                    .width(96.dp)
                    .height(76.dp)
                    .border(1.2.dp, MuseumLuxuryPalette.BrassBorder, brassPillShape)
                    .spatialHoverEffect(),
                colors = ToggleButtonDefaults.toggleButtonColors(
                    checkedContainerColor = MuseumLuxuryPalette.RecessedActiveFill,
                    checkedContentColor = MuseumLuxuryPalette.BrushedGold,
                    uncheckedContainerColor = MuseumLuxuryPalette.RecessedDarkFill,
                    uncheckedContentColor = MuseumLuxuryPalette.WarmMuted,
                ),
            ) {
                Text(
                    text = if (isAudioOn) "声音" else "静音",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (isAudioOn) MuseumLuxuryPalette.BrushedGold else MuseumLuxuryPalette.WarmMuted,
                )
            }

            // 5. 纯净 (Brass-rimmed recessed espresso button)
            Button(
                onClick = { onAction(GachaAction.SetCleanRecordMode(true)) },
                modifier = Modifier
                    .width(96.dp)
                    .height(76.dp)
                    .border(1.2.dp, MuseumLuxuryPalette.BrassBorder, brassPillShape)
                    .spatialHoverEffect(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MuseumLuxuryPalette.RecessedDarkFill,
                    contentColor = MuseumLuxuryPalette.Ivory,
                ),
            ) {
                Text(
                    text = "纯净",
                    fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = MuseumLuxuryPalette.Ivory,
                )
            }
        }
    }
}

/**
 * Discreet floating restore pill shown ONLY while Clean Record Mode hides the 3D Holiday Pad.
 */
@Composable
fun CleanRecordRestorePill(
    onExitCleanMode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PicoTheme {
        Box(
            modifier = modifier
                .background(Color.Transparent)
                .padding(8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Button(
                onClick = onExitCleanMode,
                modifier = Modifier
                    .heightIn(min = 60.dp)
                    .border(1.5.dp, MuseumLuxuryPalette.BrushedGold, RoundedCornerShape(30.dp))
                    .spatialHoverEffect(),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MuseumLuxuryPalette.RecessedDarkFill,
                    contentColor = MuseumLuxuryPalette.Ivory,
                ),
            ) {
                Text(
                    text = "恢复操控台",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = MuseumLuxuryPalette.BrushedGold,
                )
            }
        }
    }
}

/**
 * V7 Embedded UI for `cabinet_crest_plaque.glb` (recessed emerald-slate velvet `0.440m × 0.115m`).
 * Fixed `480.dp × 124.dp` matching the 3.83:1 recessed plaque aspect ratio with luminous warm ivory
 * & brushed-gold typography: shows `常规 X/8 · 隐藏SP Y/8 · 币 N` plus compact `归位` / `整理` / `奇迹` (or `清空`).
 */
@Composable
fun CabinetGlassHeader(
    state: GachaState,
    onAction: (GachaAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val summary = state.cabinetSummary()
    val hiddenRemaining = (GachaConstants.HIDDEN_HARD_PITY - state.pity.pullsSinceHidden).coerceAtLeast(1)
    val smallBrassShape = RoundedCornerShape(14.dp)

    PicoTheme {
        Column(
            modifier = modifier
                .width(480.dp)
                .height(124.dp)
                .background(Color.Transparent)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "常规 ${summary.uniqueUnlocked}/8 · 隐藏SP ${summary.hiddenUnlocked}/8",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MuseumLuxuryPalette.Ivory,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "币 ${state.starlightCoins} · 共鸣 ${state.discoveredResonances.size}/3 · 隐藏保底 $hiddenRemaining 抽",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MuseumLuxuryPalette.BrushedGold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = { onAction(GachaAction.RecallBasesToDefault) },
                        modifier = Modifier
                            .height(54.dp)
                            .border(1.dp, MuseumLuxuryPalette.BrassBorder, smallBrassShape)
                            .spatialHoverEffect(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MuseumLuxuryPalette.RecessedDarkFill,
                            contentColor = MuseumLuxuryPalette.Ivory,
                        ),
                    ) {
                        Text(text = "归位", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MuseumLuxuryPalette.Ivory)
                    }
                    Button(
                        onClick = { onAction(GachaAction.ArrangeFiguresOnDesk) },
                        modifier = Modifier
                            .height(54.dp)
                            .border(1.dp, MuseumLuxuryPalette.BrassBorder, smallBrassShape)
                            .spatialHoverEffect(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MuseumLuxuryPalette.RecessedDarkFill,
                            contentColor = MuseumLuxuryPalette.Ivory,
                        ),
                    ) {
                        Text(text = "整理", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MuseumLuxuryPalette.Ivory)
                    }
                    if (state.grandFinaleUnlocked) {
                        Button(
                            onClick = { onAction(GachaAction.SetGrandFinaleActive(!state.grandFinaleActive)) },
                            modifier = Modifier
                                .height(54.dp)
                                .border(1.2.dp, MuseumLuxuryPalette.BrushedGold, smallBrassShape)
                                .spatialHoverEffect(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (state.grandFinaleActive) {
                                    MuseumLuxuryPalette.AmberGoldFill
                                } else {
                                    MuseumLuxuryPalette.RecessedActiveFill
                                },
                                contentColor = if (state.grandFinaleActive) {
                                    MuseumLuxuryPalette.DarkInk
                                } else {
                                    MuseumLuxuryPalette.BrushedGold
                                },
                            ),
                        ) {
                            Text(
                                text = "奇迹",
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = if (state.grandFinaleActive) {
                                    MuseumLuxuryPalette.DarkInk
                                } else {
                                    MuseumLuxuryPalette.BrushedGold
                                },
                            )
                        }
                    } else {
                        Button(
                            onClick = { onAction(GachaAction.ClearDeskFigures) },
                            modifier = Modifier
                                .height(54.dp)
                                .border(1.dp, MuseumLuxuryPalette.CrimsonFill, smallBrassShape)
                                .spatialHoverEffect(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MuseumLuxuryPalette.ClearCrimsonFill,
                                contentColor = MuseumLuxuryPalette.Ivory,
                            ),
                        ) {
                            Text(text = "清空", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = MuseumLuxuryPalette.Ivory)
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TierTag("SSR ${summary.ssrUnlocked}/${summary.ssrTotal}", MuseumLuxuryPalette.SsrAccent, Modifier.weight(1f))
                TierTag("SR ${summary.srUnlocked}/${summary.srTotal}", MuseumLuxuryPalette.SrAccent, Modifier.weight(1f))
                TierTag("R ${summary.rUnlocked}/${summary.rTotal}", MuseumLuxuryPalette.RAccent, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun TierTag(text: String, accent: Color, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(accent.copy(alpha = 0.16f))
            .border(1.dp, accent.copy(alpha = 0.55f), shape)
            .padding(vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            fontSize = 15.sp,
            fontWeight = FontWeight.ExtraBold,
            color = accent,
        )
    }
}

/**
 * V7 Embedded UI for `fortune_scroll_frame.glb` (recessed burgundy parchment `0.480m × 0.115m`).
 * Fixed `500.dp × 120.dp` matching the exact 4.17:1 scroll screen aspect ratio!
 * Supports Standard, Hidden `✦ 隐藏款 SP`, `★ 特级隐藏 SSR+`, and live coin/resonance notices.
 */
@Composable
fun RevealGlassBanner(
    reveal: GachaPullResult?,
    notice: BannerNotice?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = when {
        reveal != null && reveal.editionTier == EditionTier.ULTIMATE_SSR_PLUS -> MuseumLuxuryPalette.BrushedGold
        reveal != null && reveal.editionTier == EditionTier.HIDDEN_SP -> MuseumLuxuryPalette.BrushedGold
        reveal != null -> when (reveal.rarity) {
            Rarity.SSR -> MuseumLuxuryPalette.SsrAccent
            Rarity.SR -> MuseumLuxuryPalette.SrAccent
            Rarity.R -> MuseumLuxuryPalette.RAccent
        }
        notice?.highlightGold == true -> MuseumLuxuryPalette.BrushedGold
        else -> MuseumLuxuryPalette.SsrAccent
    }

    PicoTheme {
        Row(
            modifier = modifier
                .width(500.dp)
                .height(120.dp)
                .background(Color.Transparent)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            if (reveal != null) {
                val badgeText = when (reveal.editionTier) {
                    EditionTier.ULTIMATE_SSR_PLUS -> EditionTier.ULTIMATE_SSR_PLUS.cnBadge
                    EditionTier.HIDDEN_SP -> EditionTier.HIDDEN_SP.cnBadge
                    EditionTier.STANDARD -> reveal.rarity.cnLabel
                }
                val discoveryText = when {
                    reveal.editionTier == EditionTier.ULTIMATE_SSR_PLUS -> "✦ 终极珍藏 · 奇迹降临"
                    reveal.editionTier == EditionTier.HIDDEN_SP -> "✦ 隐藏星光光环解锁"
                    reveal.isNewDiscovery -> "✦ 首次解锁"
                    else -> "✦ 图鉴 +1"
                }
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(accent.copy(alpha = 0.24f))
                                .border(1.2.dp, accent.copy(alpha = 0.85f), RoundedCornerShape(8.dp))
                                .padding(horizontal = 9.dp, vertical = 2.dp),
                        ) {
                            Text(
                                text = badgeText,
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = accent,
                            )
                        }
                        Text(
                            text = discoveryText,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = MuseumLuxuryPalette.BrushedGold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        text = "${reveal.figure.cnName} · ${reveal.figure.enName}",
                        fontSize = 21.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MuseumLuxuryPalette.Ivory,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = reveal.fortuneTag,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MuseumLuxuryPalette.WarmMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .height(60.dp)
                        .border(1.2.dp, MuseumLuxuryPalette.BrassBorder, RoundedCornerShape(16.dp))
                        .spatialHoverEffect(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MuseumLuxuryPalette.RecessedActiveFill,
                        contentColor = MuseumLuxuryPalette.BrushedGold,
                    ),
                ) {
                    Text(
                        text = "收下",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MuseumLuxuryPalette.BrushedGold,
                    )
                }
            } else if (notice != null) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(accent.copy(alpha = 0.24f))
                            .border(1.2.dp, accent.copy(alpha = 0.85f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 9.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = notice.badge,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = accent,
                        )
                    }
                    Text(
                        text = notice.title,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MuseumLuxuryPalette.Ivory,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = notice.subtitle,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MuseumLuxuryPalette.WarmMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Button(
                    onClick = onDismiss,
                    modifier = Modifier
                        .height(60.dp)
                        .border(1.2.dp, MuseumLuxuryPalette.BrassBorder, RoundedCornerShape(16.dp))
                        .spatialHoverEffect(),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MuseumLuxuryPalette.RecessedActiveFill,
                        contentColor = MuseumLuxuryPalette.BrushedGold,
                    ),
                ) {
                    Text(
                        text = "收下",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = MuseumLuxuryPalette.BrushedGold,
                    )
                }
            }
        }
    }
}
