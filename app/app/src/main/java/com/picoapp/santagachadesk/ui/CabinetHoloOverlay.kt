package com.picoapp.santagachadesk.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pico.spatial.ui.design.Text
import com.picoapp.santagachadesk.contract.FigureId
import com.picoapp.santagachadesk.contract.GachaAction
import com.picoapp.santagachadesk.contract.GachaState
import com.picoapp.santagachadesk.contract.Rarity

/**
 * Compact holographic crest & summon bar mounted directly above the physical 3D Museum Display Cabinet.
 * Uses fixed dimensions (`548.dp × 192.dp`) + single cached AGSL [HoloChamferPanel] so the
 * PICO OS 6 HWUI AttachmentPanel surface never resizes or invalidates into black!
 */
@Composable
fun CabinetHoloOverlay(
    state: GachaState,
    onAction: (GachaAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    val summary = state.cabinetSummary()

    HoloChamferPanel(
        modifier = modifier
            .width(548.dp)
            .height(192.dp),
        accent = Color(0xFFF6C94E),
        chamferDp = 22.dp,
        horizontalPadding = 24.dp,
        verticalPadding = 16.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = "✦ 圣诞珍宝星阁  ${summary.uniqueUnlocked}/${summary.totalCatalog}",
                        fontSize = 23.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = Color(0xFFFFF5D8),
                    )
                    Text(
                        text = "已典藏 ${summary.totalOwnedCount} 件 · 实景摆件 ${state.placedFigures.size} 件（重启自动还原）",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color(0xFF9DEAE4),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HoloIconOrb(
                        glyph = HoloGlyph.ARRANGE_GRID,
                        contentDescriptionText = "一键整理摆件",
                        active = state.placedFigures.isNotEmpty(),
                        accentColor = Color(0xFF2EEAE0),
                        orbSize = 48.dp,
                        onClick = { onAction(GachaAction.ArrangeFiguresOnDesk) },
                    )
                    HoloIconOrb(
                        glyph = HoloGlyph.CLEAR_TRASH,
                        contentDescriptionText = "清空房间摆件",
                        active = false,
                        accentColor = Color(0xFFFF5E74),
                        orbSize = 48.dp,
                        onClick = { onAction(GachaAction.ClearDeskFigures) },
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TierBadgePill("SSR ${summary.ssrUnlocked}/${summary.ssrTotal}", holoRarityColor(Rarity.SSR), Modifier.weight(1f))
                TierBadgePill("SR ${summary.srUnlocked}/${summary.srTotal}", holoRarityColor(Rarity.SR), Modifier.weight(1f))
                TierBadgePill("R ${summary.rUnlocked}/${summary.rTotal}", holoRarityColor(Rarity.R), Modifier.weight(1f))
            }

            // Fixed-height bottom row (always 38.dp tall so panel size never changes!)
            val unlocked = FigureId.entries.filter { (state.collectionCounts[it] ?: 0) > 0 }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (unlocked.isNotEmpty()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        unlocked.take(4).forEach { fig ->
                            val cnt = state.collectionCounts[fig] ?: 0
                            val accent = holoRarityColor(fig.rarity)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(accent.copy(alpha = 0.16f))
                                    .border(1.dp, accent.copy(alpha = 0.78f), RoundedCornerShape(10.dp))
                                    .clickable(role = Role.Button) { onAction(GachaAction.SpawnFromCabinet(fig)) }
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "${fig.cnName} ×$cnt",
                                    fontSize = 13.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color(0xFFFFF9EC),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                } else {
                    Text(
                        text = "轻点展柜内已解锁 3D 藏品，或拖拽摆件到房间任意位置永久定格",
                        fontSize = 14.sp,
                        color = Color(0xFFBBD6F0),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun TierBadgePill(label: String, accent: Color, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(accent.copy(alpha = 0.14f))
            .border(1.2.dp, accent.copy(alpha = 0.80f), shape)
            .padding(vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontSize = 15.sp,
            fontWeight = FontWeight.ExtraBold,
            color = accent,
        )
    }
}
