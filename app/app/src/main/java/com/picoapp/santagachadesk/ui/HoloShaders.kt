package com.picoapp.santagachadesk.ui

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.picoapp.santagachadesk.contract.Rarity
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Verified PICO OS 6 / Android API 35 AGSL RuntimeShader + Compose Canvas Holographic UI kit.
 *
 * Critical stability rules enforced:
 * 1. `RuntimeShader` is allocated ONCE via `remember { ... }`.
 * 2. `ShaderBrush(shader)` is allocated ONCE inside `drawWithCache` (NEVER per-frame in `onDrawBehind`).
 * 3. Strictly ONE `RuntimeShader` per `AttachmentPanel` (on the outer `HoloChamferPanel`); inner
 *    rotating Star-Compass Energy Orbs use pure Compose `Canvas` gradients & `rotate()` so Skia's
 *    HWUI `AttachmentPanel` offscreen texture stays 100% translucent and never turns black!
 * 4. Premultiplied alpha `half4(rgb * alpha, alpha)` returned cleanly for transparent chamfer corners.
 */
private const val HOLO_CHAMFER_FRAME_AGSL: String = """
    uniform float2 uResolution;
    uniform float uTime;
    uniform float uChamfer;
    uniform float3 uAccent;

    float sdChamferBox(float2 p, float2 b, float c) {
        float2 q = abs(p) - b;
        float boxDist = max(q.x, q.y);
        float diagDist = (q.x + q.y + c) * 0.70710678;
        return max(boxDist, diagDist);
    }

    half4 main(float2 fragCoord) {
        float2 halfSize = uResolution * 0.5;
        float2 p = fragCoord - halfSize;
        float2 b = max(halfSize - float2(4.0, 4.0), float2(8.0, 8.0));
        float d = sdChamferBox(p, b, uChamfer);

        float inside = 1.0 - smoothstep(-1.5, 1.5, d);
        if (inside <= 0.001) {
            return half4(0.0, 0.0, 0.0, 0.0);
        }

        float2 uv = fragCoord / max(uResolution, float2(1.0, 1.0));

        // Translucent obsidian-indigo holographic glass
        float3 col = mix(float3(0.030, 0.065, 0.148), float3(0.072, 0.045, 0.145), uv.y);

        // Animated holographic scanlines + downward light sweep
        float scan = 0.5 + 0.5 * sin(fragCoord.y * 0.56 - uTime * 3.6);
        col += uAccent * (0.028 * scan);

        float sweepY = fract(uTime * 0.15);
        float sweepBand = exp(-pow((uv.y - sweepY) * 9.5, 2.0));
        col += uAccent * (0.10 * sweepBand);

        // Faint star-compass diamond micro-lattice
        float2 gridP = fract(fragCoord / 36.0) - 0.5;
        float lattice = smoothstep(0.045, 0.0, abs(abs(gridP.x) + abs(gridP.y) - 0.46));
        col += uAccent * (0.045 * lattice);

        // Luminous Fresnel border + orbiting cyan/gold glint
        float edgeDist = abs(d);
        float rimCore = exp(-edgeDist * 0.40);
        float rimGlow = exp(-edgeDist * 0.068);
        float ang = atan(p.y, p.x);
        float glint = 0.55 + 0.45 * sin(ang * 2.0 - uTime * 2.2);
        float3 gold = float3(1.0, 0.84, 0.34);
        float3 rimCol = mix(uAccent, gold, 0.35 + 0.35 * sin(ang + uTime * 1.4));
        col += rimCol * (0.18 * rimGlow + 0.95 * rimCore * glint);

        float alpha = clamp((0.68 + 0.16 * rimGlow + 0.16 * rimCore) * inside, 0.0, 0.94);
        return half4(col * alpha, alpha);
    }
"""

@Composable
fun rememberHoloClock(): State<Float> {
    val time = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val start = withFrameNanos { it }
        while (true) {
            withFrameNanos { now ->
                time.floatValue = ((now - start) / 1_000_000_000.0).toFloat()
            }
        }
    }
    return time
}

/**
 * Outer chamfered octagonal holographic visor backed by a single remembered AGSL `RuntimeShader`
 * and cached `ShaderBrush` (identical proven pattern to `HoloTacticalPanel`).
 */
@Composable
fun HoloChamferPanel(
    modifier: Modifier = Modifier,
    accent: Color = Color(0xFF2EEAE0),
    chamferDp: Dp = 24.dp,
    horizontalPadding: Dp = 24.dp,
    verticalPadding: Dp = 20.dp,
    content: @Composable BoxScope.() -> Unit,
) {
    val clock = rememberHoloClock()
    val shader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(HOLO_CHAMFER_FRAME_AGSL) }.getOrNull()
        } else {
            null
        }
    }

    Box(
        modifier = modifier
            .background(Color.Transparent)
            .drawWithCache {
                val chamferPx = chamferDp.toPx()
                val brush = shader?.let { ShaderBrush(it) }
                onDrawBehind {
                    val t = clock.value
                    if (shader != null && brush != null) {
                        shader.setFloatUniform("uResolution", size.width, size.height)
                        shader.setFloatUniform("uTime", t)
                        shader.setFloatUniform("uChamfer", chamferPx)
                        shader.setFloatUniform("uAccent", accent.red, accent.green, accent.blue)
                        drawRect(brush = brush)
                    } else {
                        drawChamferFallback(accent, chamferPx)
                    }
                    drawTacticalCornerBrackets(accent, chamferPx)
                }
            }
            .padding(horizontal = horizontalPadding, vertical = verticalPadding),
        content = content,
    )
}

/**
 * Pure Compose Canvas rotating Xianxia Star-Compass Energy Core Orb (zero nested RuntimeShader!).
 */
@Composable
fun StarCompassEnergyOrb(
    orbSize: Dp,
    primary: Color,
    secondary: Color,
    contentDescriptionText: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val clock = rememberHoloClock()
    Box(
        modifier = modifier
            .size(orbSize)
            .semantics(mergeDescendants = true) {
                contentDescription = contentDescriptionText
                role = Role.Button
            }
            .clickable(onClick = onClick)
            .drawWithCache {
                onDrawBehind {
                    val t = clock.value
                    val cx = size.width * 0.5f
                    val cy = size.height * 0.5f
                    val center = Offset(cx, cy)
                    val outerR = size.minDimension * 0.48f

                    // Glowing translucent energy core fill
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                primary.copy(alpha = 0.85f),
                                Color(0xD6181236),
                                Color(0xCC0A1328),
                            ),
                            center = center,
                            radius = outerR,
                        ),
                        radius = outerR,
                        center = center,
                    )

                    // Outer rotating sweep-gradient Star-Compass ring
                    rotate(degrees = (t * 42f) % 360f, pivot = center) {
                        drawCircle(
                            brush = Brush.sweepGradient(
                                colors = listOf(secondary, primary, Color.Transparent, secondary),
                                center = center,
                            ),
                            radius = outerR,
                            center = center,
                            style = Stroke(width = 4.2f),
                        )
                        // 8-point celestial astrolabe ticks
                        for (i in 0 until 12) {
                            val a = (i * 30.0) * PI / 180.0
                            val rIn = if (i % 3 == 0) outerR * 0.74f else outerR * 0.84f
                            drawLine(
                                color = if (i % 3 == 0) secondary.copy(alpha = 0.92f) else primary.copy(alpha = 0.68f),
                                start = Offset(cx + (cos(a) * rIn).toFloat(), cy + (sin(a) * rIn).toFloat()),
                                end = Offset(cx + (cos(a) * outerR).toFloat(), cy + (sin(a) * outerR).toFloat()),
                                strokeWidth = if (i % 3 == 0) 3.0f else 1.8f,
                                cap = StrokeCap.Round,
                            )
                        }
                    }

                    // Counter-rotating inner dashed arcane ring
                    rotate(degrees = -(t * 64f) % 360f, pivot = center) {
                        drawCircle(
                            color = primary.copy(alpha = 0.78f),
                            radius = outerR * 0.70f,
                            center = center,
                            style = Stroke(
                                width = 2.2f,
                                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f)),
                            ),
                        )
                    }
                }
            },
        contentAlignment = Alignment.Center,
        content = content,
    )
}

private fun DrawScope.drawChamferFallback(accent: Color, c: Float) {
    val w = size.width
    val h = size.height
    val path = Path().apply {
        moveTo(c, 0f)
        lineTo(w - c, 0f)
        lineTo(w, c)
        lineTo(w, h - c)
        lineTo(w - c, h)
        lineTo(c, h)
        lineTo(0f, h - c)
        lineTo(0f, c)
        close()
    }
    drawPath(path, Color(0xB80E162B))
    drawPath(path, accent.copy(alpha = 0.85f), style = Stroke(width = 2.5f))
}

private fun DrawScope.drawTacticalCornerBrackets(accent: Color, chamferPx: Float) {
    val w = size.width
    val h = size.height
    val c = chamferPx.coerceAtMost(minOf(w, h) * 0.25f)
    val len = 26f
    val gold = Color(0xFFF6C94E)

    drawLine(gold, Offset(c, 4f), Offset(c + len, 4f), strokeWidth = 3.2f, cap = StrokeCap.Round)
    drawLine(gold, Offset(4f, c), Offset(c, 4f), strokeWidth = 3.2f, cap = StrokeCap.Round)
    drawLine(accent, Offset(w - c - len, 4f), Offset(w - c, 4f), strokeWidth = 3.2f, cap = StrokeCap.Round)
    drawLine(accent, Offset(w - c, 4f), Offset(w - 4f, c), strokeWidth = 3.2f, cap = StrokeCap.Round)
    drawLine(accent, Offset(4f, h - c), Offset(c, h - 4f), strokeWidth = 3.2f, cap = StrokeCap.Round)
    drawLine(accent, Offset(c, h - 4f), Offset(c + len, h - 4f), strokeWidth = 3.2f, cap = StrokeCap.Round)
    drawLine(gold, Offset(w - c - len, h - 4f), Offset(w - c, h - 4f), strokeWidth = 3.2f, cap = StrokeCap.Round)
    drawLine(gold, Offset(w - c, h - 4f), Offset(w - 4f, h - c), strokeWidth = 3.2f, cap = StrokeCap.Round)
    drawCircle(gold, radius = 3.5f, center = Offset(c, 4f))
    drawCircle(accent, radius = 3.5f, center = Offset(w - c, h - 4f))
}

enum class HoloGlyph {
    AUDIO_ON,
    AUDIO_OFF,
    SCALE_ROOM,
    SCALE_DESK,
    AURORA_STAR,
    CAMERA_LENS,
    ROTATE_LEFT,
    ROTATE_RIGHT,
    ARRANGE_GRID,
    CLEAR_TRASH,
}

@Composable
fun HoloIconOrb(
    glyph: HoloGlyph,
    contentDescriptionText: String,
    active: Boolean,
    enabled: Boolean = true,
    accentColor: Color = Color(0xFF2EEAE0),
    orbSize: Dp = 58.dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val ringColor = when {
        !enabled -> Color(0x447A8BA8)
        active -> accentColor
        else -> Color(0x889CC2E8)
    }
    val fillCenter = when {
        !enabled -> Color(0x550C1222)
        active -> accentColor.copy(alpha = 0.28f)
        else -> Color(0x990D162C)
    }

    Box(
        modifier = modifier
            .size(orbSize)
            .semantics {
                contentDescription = contentDescriptionText
                role = Role.Button
            }
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(orbSize)) {
            val r = size.minDimension * 0.46f
            val cx = size.width * 0.5f
            val cy = size.height * 0.5f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(fillCenter, Color(0xCC091022)),
                    center = Offset(cx, cy),
                    radius = r,
                ),
                radius = r,
            )
            drawCircle(color = ringColor, radius = r, style = Stroke(width = if (active) 3.4f else 2.0f))
            if (active) {
                drawCircle(color = ringColor.copy(alpha = 0.35f), radius = r * 0.80f, style = Stroke(width = 1.4f))
            }

            val iconColor = if (!enabled) Color(0x558A9AB4) else if (active) Color(0xFFFFF8E8) else Color(0xFFD6E8FA)
            val s = Stroke(width = 3.0f, cap = StrokeCap.Round)
            when (glyph) {
                HoloGlyph.AUDIO_ON, HoloGlyph.AUDIO_OFF -> {
                    val speaker = Path().apply {
                        moveTo(cx - r * 0.38f, cy - r * 0.15f)
                        lineTo(cx - r * 0.16f, cy - r * 0.15f)
                        lineTo(cx + r * 0.08f, cy - r * 0.36f)
                        lineTo(cx + r * 0.08f, cy + r * 0.36f)
                        lineTo(cx - r * 0.16f, cy + r * 0.15f)
                        lineTo(cx - r * 0.38f, cy + r * 0.15f)
                        close()
                    }
                    drawPath(speaker, iconColor)
                    if (glyph == HoloGlyph.AUDIO_ON) {
                        drawArc(
                            color = accentColor,
                            startAngle = -45f,
                            sweepAngle = 90f,
                            useCenter = false,
                            topLeft = Offset(cx - r * 0.06f, cy - r * 0.28f),
                            size = Size(r * 0.56f, r * 0.56f),
                            style = s,
                        )
                    } else {
                        drawLine(Color(0xFFFF5E74), Offset(cx + r * 0.18f, cy - r * 0.22f), Offset(cx + r * 0.44f, cy + r * 0.22f), 3.4f, StrokeCap.Round)
                        drawLine(Color(0xFFFF5E74), Offset(cx + r * 0.44f, cy - r * 0.22f), Offset(cx + r * 0.18f, cy + r * 0.22f), 3.4f, StrokeCap.Round)
                    }
                }
                HoloGlyph.SCALE_ROOM, HoloGlyph.SCALE_DESK -> {
                    val boxR = if (glyph == HoloGlyph.SCALE_ROOM) r * 0.38f else r * 0.24f
                    val diamond = Path().apply {
                        moveTo(cx, cy - boxR)
                        lineTo(cx + boxR, cy)
                        lineTo(cx, cy + boxR)
                        lineTo(cx - boxR, cy)
                        close()
                    }
                    drawPath(diamond, iconColor, style = s)
                    drawCircle(accentColor, radius = 3.5f, center = Offset(cx, cy))
                }
                HoloGlyph.AURORA_STAR -> {
                    val star = Path()
                    for (i in 0 until 8) {
                        val a = -PI.toFloat() * 0.5f + i * PI.toFloat() * 0.25f
                        val rad = if (i % 2 == 0) r * 0.46f else r * 0.18f
                        val px = cx + cos(a) * rad
                        val py = cy + sin(a) * rad
                        if (i == 0) star.moveTo(px, py) else star.lineTo(px, py)
                    }
                    star.close()
                    drawPath(star, if (active) Color(0xFFF6C94E) else iconColor, style = s)
                }
                HoloGlyph.CAMERA_LENS -> {
                    drawCircle(iconColor, radius = r * 0.38f, style = s)
                    drawCircle(accentColor, radius = r * 0.16f)
                }
                HoloGlyph.ROTATE_LEFT, HoloGlyph.ROTATE_RIGHT -> {
                    val dir = if (glyph == HoloGlyph.ROTATE_LEFT) -1f else 1f
                    drawArc(
                        color = iconColor,
                        startAngle = if (dir < 0) -140f else -40f,
                        sweepAngle = if (dir < 0) -220f else 220f,
                        useCenter = false,
                        topLeft = Offset(cx - r * 0.34f, cy - r * 0.34f),
                        size = Size(r * 0.68f, r * 0.68f),
                        style = s,
                    )
                    drawCircle(accentColor, radius = 4f, center = Offset(cx + dir * r * 0.26f, cy - r * 0.22f))
                }
                HoloGlyph.ARRANGE_GRID -> {
                    val off = r * 0.20f
                    for (gx in listOf(-off, off)) {
                        for (gy in listOf(-off, off)) {
                            drawCircle(iconColor, radius = r * 0.11f, center = Offset(cx + gx, cy + gy))
                        }
                    }
                }
                HoloGlyph.CLEAR_TRASH -> {
                    drawLine(iconColor, Offset(cx - r * 0.26f, cy - r * 0.26f), Offset(cx + r * 0.26f, cy + r * 0.26f), 3.2f, StrokeCap.Round)
                    drawLine(iconColor, Offset(cx + r * 0.26f, cy - r * 0.26f), Offset(cx - r * 0.26f, cy + r * 0.26f), 3.2f, StrokeCap.Round)
                }
            }
        }
    }
}

fun holoRarityColor(rarity: Rarity): Color = when (rarity) {
    Rarity.R -> Color(0xFF7AC8FF)
    Rarity.SR -> Color(0xFFFFCA4A)
    Rarity.SSR -> Color(0xFF2EEAE0)
}
