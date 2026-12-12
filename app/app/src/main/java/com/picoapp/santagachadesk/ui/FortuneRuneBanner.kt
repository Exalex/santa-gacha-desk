package com.picoapp.santagachadesk.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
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
import com.pico.spatial.ui.design.Text
import com.picoapp.santagachadesk.contract.GachaPullResult
import com.picoapp.santagachadesk.contract.Rarity

/**
 * Floating Sci-Fi / Xianxia Holographic Fortune Rune Banner shown above the gacha diorama on unbox.
 * Fixed `560.dp × 150.dp` dimensions + single cached AGSL [HoloChamferPanel] so updating reveal
 * rarity/text never resizes or corrupts the PICO OS 6 HWUI AttachmentPanel surface!
 */
@Composable
fun FortuneRuneBanner(
    reveal: GachaPullResult?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val accent = holoRarityColor(reveal?.rarity ?: Rarity.SR)

    HoloChamferPanel(
        modifier = modifier
            .width(560.dp)
            .height(150.dp)
            .clickable { onDismiss() },
        accent = accent,
        chamferDp = 24.dp,
        horizontalPadding = 28.dp,
        verticalPadding = 18.dp,
    ) {
        if (reveal != null) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(accent.copy(alpha = 0.24f))
                            .border(1.5.dp, accent, RoundedCornerShape(10.dp))
                            .padding(horizontal = 12.dp, vertical = 4.dp),
                    ) {
                        Text(
                            text = "✦ ${reveal.rarity.cnLabel}",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = accent,
                        )
                    }
                    Text(
                        text = if (reveal.isNewDiscovery) "NEW 首次收录入阁" else "珍宝星阁 +1",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFFFE58F),
                    )
                    reveal.triggeredPity?.let { pityCode ->
                        Text(
                            text = if (pityCode == "SSR_PITY") "· 保底天命SSR" else "· 保底星耀SR",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color(0xFF3EF4E2),
                        )
                    }
                }

                Text(
                    text = "${reveal.figure.cnName}  ·  ${reveal.figure.enName}",
                    fontSize = 26.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = Color(0xFFFFFBF2),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )

                Text(
                    text = reveal.fortuneTag,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
