#!/usr/bin/env python3
"""
V3 High-Poly Procedural PBR glTF 2.0 (.glb) Engine & Texture Synthesizer
Supports:
- Seamless 1024x1024 / 512x512 procedural Albedo, Tangent Normal, ORM (AO/Roughness/Metallic), and Emissive PNG maps
- Real UV mapping (TEXCOORD_0) + Gram-Schmidt tangent vectors (TANGENT) + smooth normals
- PICO Spatial SDK 6.3.4 verified glTF 2.0 extensions:
  KHR_materials_clearcoat, KHR_materials_ior, KHR_materials_sheen,
  KHR_materials_anisotropy, KHR_materials_emissive_strength
- Radiance .hdr (1024x512 float32) studio + aurora IBL environment map generation
"""

from __future__ import annotations

import io
import json
import math
import os
import struct
from dataclasses import dataclass, field
from typing import Dict, List, Optional, Sequence, Tuple

import cv2
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

Vec3 = Tuple[float, float, float]


# ---------------------------------------------------------------------------
# 1. HDR Studio + Holiday Hearth + Aurora IBL Environment Map Generator
# ---------------------------------------------------------------------------

def generate_holiday_hdr(out_path: str, width: int = 1024, height: int = 512) -> None:
    """
    Generate a 2:1 equirectangular float32 Radiance .hdr IBL map optimized for
    brushed brass, clearcoat lacquer, crystal glass, and festive winter MR scenes.
    """
    os.makedirs(os.path.dirname(out_path), exist_ok=True)
    u = np.linspace(0.0, 1.0, width, dtype=np.float32)[None, :]
    v = np.linspace(0.0, 1.0, height, dtype=np.float32)[:, None]

    theta = (u - 0.5) * (2.0 * np.pi)  # azimuth [-pi, pi]
    phi = (0.5 - v) * np.pi            # elevation [+pi/2 top, -pi/2 bottom]

    dx = np.cos(phi) * np.sin(theta)
    dy = np.sin(phi)
    dz = np.cos(phi) * np.cos(theta)

    # Rich ambient sky-to-cozy-room base dome
    up_t = np.clip(dy * 0.5 + 0.5, 0.0, 1.0)
    sky_top = np.array([0.16, 0.24, 0.42], dtype=np.float32)      # deep winter twilight blue
    horizon = np.array([0.52, 0.42, 0.36], dtype=np.float32)      # warm cozy hearth horizon
    floor_c = np.array([0.22, 0.17, 0.14], dtype=np.float32)      # warm dark walnut desk bounce

    rgb = np.zeros((height, width, 3), dtype=np.float32)
    upper = np.clip(dy, 0.0, 1.0)[..., None]
    lower = np.clip(-dy, 0.0, 1.0)[..., None]
    rgb += horizon[None, None, :] * (1.0 - np.abs(dy)[..., None])
    rgb += sky_top[None, None, :] * (upper ** 0.7)
    rgb += floor_c[None, None, :] * (lower ** 0.6)

    def add_light_disc(dir_vec: Tuple[float, float, float], ang_rad: float, color: Tuple[float, float, float], intensity: float, softness: float = 0.25) -> None:
        lv = np.array(dir_vec, dtype=np.float32)
        lv /= np.linalg.norm(lv)
        dot = np.clip(dx * lv[0] + dy * lv[1] + dz * lv[2], -1.0, 1.0)
        ang = np.arccos(dot)
        mask = np.clip((ang_rad - ang) / max(ang_rad * softness, 1e-4), 0.0, 1.0)
        mask = mask * mask * (3.0 - 2.0 * mask)
        c = np.array(color, dtype=np.float32) * intensity
        rgb[...] += mask[..., None] * c[None, None, :]

    def add_softbox(az_deg: float, el_deg: float, w_deg: float, h_deg: float, color: Tuple[float, float, float], intensity: float) -> None:
        az = math.radians(az_deg)
        el = math.radians(el_deg)
        daz = np.abs(np.arctan2(np.sin(theta - az), np.cos(theta - az)))
        delv = np.abs(phi - el)
        wx = np.clip(1.0 - daz / math.radians(w_deg), 0.0, 1.0)
        wy = np.clip(1.0 - delv / math.radians(h_deg), 0.0, 1.0)
        m = (wx * wx * (3.0 - 2.0 * wx)) * (wy * wy * (3.0 - 2.0 * wy))
        c = np.array(color, dtype=np.float32) * intensity
        rgb[...] += m[..., None] * c[None, None, :]

    # 1. Warm golden key softbox (upper front-right -> crisp brass & crystal glass reflections)
    add_softbox(38.0, 38.0, 26.0, 18.0, (1.00, 0.86, 0.66), 9.5)
    add_light_disc((0.52, 0.68, 0.52), 0.14, (1.00, 0.94, 0.82), 12.0, softness=0.35)

    # 2. Cool crystalline aurora rim softbox (upper back-left -> cool cyan/violet specular edge)
    add_softbox(-128.0, 32.0, 36.0, 16.0, (0.36, 0.88, 1.00), 6.2)
    add_softbox(-152.0, 44.0, 28.0, 12.0, (0.66, 0.44, 1.00), 4.5)

    # 3. Crisp overhead studio ring strip (makes glass domes & baubles gleam)
    overhead = np.exp(-((phi - math.radians(74.0)) / math.radians(10.0)) ** 2)
    rgb += overhead[..., None] * np.array([2.2, 2.35, 2.6], dtype=np.float32)[None, None, :]

    # 4. Warm hearth / fireplace glow on front-left low horizon
    add_softbox(-55.0, 8.0, 24.0, 16.0, (1.00, 0.58, 0.24), 4.8)

    # 5. Scattered festive bokeh sparkles in upper hemisphere for gem/crystal micro-glints
    rng = np.random.default_rng(20261225)
    for _ in range(18):
        az = float(rng.uniform(-180.0, 180.0))
        el = float(rng.uniform(12.0, 62.0))
        col = (1.0, 0.88, 0.55) if rng.random() < 0.65 else (0.45, 0.92, 1.0)
        add_softbox(az, el, 3.2, 2.4, col, float(rng.uniform(4.5, 9.0)))

    # OpenCV expects BGR float32 for .hdr
    bgr = rgb[:, :, ::-1].astype(np.float32)
    ok = cv2.imwrite(out_path, bgr)
    if not ok:
        raise RuntimeError(f"cv2.imwrite failed for HDR: {out_path}")


# ---------------------------------------------------------------------------
# 2. Seamless Procedural Noise & PBR Texture Map Synthesis
# ---------------------------------------------------------------------------

def tileable_value_noise(size: int, grid: int, seed: int) -> np.ndarray:
    """Fast seamless periodic 2D value noise in [0, 1]."""
    rng = np.random.default_rng(seed)
    base = rng.random((grid, grid), dtype=np.float32)
    # Periodic wrap using bicubic/bilinear interpolation on padded grid
    pad = np.pad(base, ((1, 2), (1, 2)), mode="wrap")
    ys = np.linspace(1.0, 1.0 + grid, size, endpoint=False, dtype=np.float32)
    xs = np.linspace(1.0, 1.0 + grid, size, endpoint=False, dtype=np.float32)
    xi = np.floor(xs).astype(np.int32)
    yi = np.floor(ys).astype(np.int32)
    fx = xs - xi
    fy = ys - yi
    # Quintic smoothstep
    ux = fx * fx * fx * (fx * (fx * 6.0 - 15.0) + 10.0)
    uy = fy * fy * fy * (fy * (fy * 6.0 - 15.0) + 10.0)
    v00 = pad[yi[:, None], xi[None, :]]
    v10 = pad[yi[:, None], xi[None, :] + 1]
    v01 = pad[yi[:, None] + 1, xi[None, :]]
    v11 = pad[yi[:, None] + 1, xi[None, :] + 1]
    top = v00 * (1.0 - ux[None, :]) + v10 * ux[None, :]
    bot = v01 * (1.0 - ux[None, :]) + v11 * ux[None, :]
    return top * (1.0 - uy[:, None]) + bot * uy[:, None]


def tileable_fbm(size: int, octaves: Sequence[Tuple[int, float]], seed: int) -> np.ndarray:
    out = np.zeros((size, size), dtype=np.float32)
    wsum = 0.0
    for idx, (grid, weight) in enumerate(octaves):
        out += tileable_value_noise(size, grid, seed + idx * 97) * weight
        wsum += weight
    return out / max(wsum, 1e-6)


def height_to_normal_rgb(height: np.ndarray, strength: float = 2.5) -> np.ndarray:
    """Convert seamless 2D float heightfield [0,1] into OpenGL tangent-space RGB uint8 normal map."""
    h = height.astype(np.float32)
    # Periodic Sobel derivatives
    dx = (
        np.roll(h, -1, axis=1) * 2.0
        + np.roll(np.roll(h, -1, axis=1), -1, axis=0)
        + np.roll(np.roll(h, -1, axis=1), 1, axis=0)
        - np.roll(h, 1, axis=1) * 2.0
        - np.roll(np.roll(h, 1, axis=1), -1, axis=0)
        - np.roll(np.roll(h, 1, axis=1), 1, axis=0)
    ) * (strength * 0.25)
    dy = (
        np.roll(h, -1, axis=0) * 2.0
        + np.roll(np.roll(h, -1, axis=0), -1, axis=1)
        + np.roll(np.roll(h, -1, axis=0), 1, axis=1)
        - np.roll(h, 1, axis=0) * 2.0
        - np.roll(np.roll(h, 1, axis=0), -1, axis=1)
        - np.roll(np.roll(h, 1, axis=0), 1, axis=1)
    ) * (strength * 0.25)
    nx = -dx
    ny = dy  # OpenGL +Y up (top of image is v=0; downward height drop means +Y normal)
    nz = np.ones_like(h)
    inv_len = 1.0 / np.sqrt(nx * nx + ny * ny + nz * nz + 1e-12)
    nx *= inv_len
    ny *= inv_len
    nz *= inv_len
    rgb = np.stack([(nx * 0.5 + 0.5), (ny * 0.5 + 0.5), (nz * 0.5 + 0.5)], axis=-1)
    return np.clip(rgb * 255.0, 0, 255).astype(np.uint8)


def pack_orm_rgb(ao: np.ndarray | float, roughness: np.ndarray | float, metallic: np.ndarray | float) -> np.ndarray:
    """glTF 2.0 ORM packing: R = AO, G = Roughness, B = Metallic."""
    a, r, m = np.broadcast_arrays(
        np.asarray(ao, dtype=np.float32),
        np.asarray(roughness, dtype=np.float32),
        np.asarray(metallic, dtype=np.float32),
    )
    arr = np.stack([np.clip(a, 0.0, 1.0), np.clip(r, 0.0, 1.0), np.clip(m, 0.0, 1.0)], axis=-1)
    return np.clip(arr * 255.0, 0, 255).astype(np.uint8)


def encode_png(arr: np.ndarray, mode: Optional[str] = None) -> bytes:
    im = Image.fromarray(arr, mode=mode)
    buf = io.BytesIO()
    im.save(buf, format="PNG", compress_level=6)
    return buf.getvalue()


@dataclass
class TextureSet:
    albedo_png: bytes
    normal_png: Optional[bytes] = None
    orm_png: Optional[bytes] = None
    emissive_png: Optional[bytes] = None
    size: int = 512


class ProceduralTextureLibrary:
    """Generates and caches rich procedural PBR texture sets (1024x1024 hero / 512x512 detail)."""

    def __init__(self) -> None:
        self._cache: Dict[str, TextureSet] = {}

    def get(self, key: str, size: int = 1024) -> TextureSet:
        ckey = f"{key}_{size}"
        if ckey not in self._cache:
            self._cache[ckey] = self._generate(key, size)
        return self._cache[ckey]

    def get_resized(self, key: str, albedo_size: int, aux_size: int) -> TextureSet:
        """
        VRAM-friendly PBR texture fetch: generates high-quality base texture once at
        max(albedo_size, aux_size) and caches cleanly downsampled Albedo (albedo_size)
        and Normal/ORM/Emissive (aux_size) PNG bytes!
        """
        ckey = f"{key}_a{albedo_size}_x{aux_size}"
        if ckey in self._cache:
            return self._cache[ckey]
        base_size = max(albedo_size, aux_size)
        src = self.get(key, size=base_size)

        def resize_png(png_b: Optional[bytes], target: int) -> Optional[bytes]:
            if png_b is None or target >= base_size:
                return png_b
            im = Image.open(io.BytesIO(png_b))
            if im.size[0] == target and im.size[1] == target:
                return png_b
            im = im.resize((target, target), Image.Resampling.LANCZOS)
            buf = io.BytesIO()
            im.save(buf, format="PNG", compress_level=9)
            return buf.getvalue()

        out = TextureSet(
            albedo_png=resize_png(src.albedo_png, albedo_size) or src.albedo_png,
            normal_png=resize_png(src.normal_png, aux_size),
            orm_png=resize_png(src.orm_png, aux_size),
            emissive_png=resize_png(src.emissive_png, aux_size),
            size=albedo_size,
        )
        self._cache[ckey] = out
        return out

    def _generate(self, key: str, s: int) -> TextureSet:
        y, x = np.mgrid[0:s, 0:s].astype(np.float32) / float(s)

        if key == "walnut_wood":
            n1 = tileable_fbm(s, [(6, 0.5), (16, 0.3), (48, 0.2)], 101)
            n2 = tileable_fbm(s, [(8, 0.5), (32, 0.3), (96, 0.2)], 102)
            rings = np.sin((x * 16.0 + n1 * 4.2 + np.sin(y * 6.28318) * 0.35) * math.pi) * 0.5 + 0.5
            pores = tileable_fbm(s, [(24, 0.3), (96, 0.4), (192, 0.3)], 103)
            grain = rings * 0.65 + n2 * 0.25 + (1.0 - pores) * 0.10
            c_dark = np.array([0.13, 0.065, 0.038], dtype=np.float32)
            c_mid = np.array([0.27, 0.145, 0.082], dtype=np.float32)
            c_hi = np.array([0.38, 0.22, 0.125], dtype=np.float32)
            alb = c_dark * (1.0 - grain[..., None]) + c_mid * grain[..., None]
            alb = alb * 0.82 + c_hi * (np.clip(rings - 0.6, 0.0, 1.0)[..., None] * 0.45)
            h = grain * 0.65 + pores * 0.35
            rough = 0.26 + (1.0 - grain) * 0.22
            ao = 0.78 + 0.22 * grain
            metal = np.zeros((s, s), dtype=np.float32)
            return TextureSet(
                encode_png(np.clip(alb * 255, 0, 255).astype(np.uint8)),
                encode_png(height_to_normal_rgb(h, 2.2)),
                encode_png(pack_orm_rgb(ao, rough, metal)),
                size=s,
            )

        if key == "timber_logs":
            n = tileable_fbm(s, [(8, 0.45), (24, 0.35), (72, 0.20)], 109)
            # Horizontal stacked cabin logs (6 rows)
            log_phase = (y * 6.0) % 1.0
            log_arch = np.sin(log_phase * math.pi)
            seam = np.clip((log_arch - 0.08) / 0.14, 0.0, 1.0)
            wood_stripes = np.sin((y * 38.0 + n * 5.0) * math.pi) * 0.5 + 0.5
            c_bark = np.array([0.20, 0.10, 0.055], dtype=np.float32)
            c_log = np.array([0.46, 0.26, 0.13], dtype=np.float32)
            alb = (c_bark * (1.0 - wood_stripes[..., None]) + c_log * wood_stripes[..., None]) * (0.45 + 0.55 * seam[..., None])
            h = log_arch * 0.75 + wood_stripes * 0.15 + n * 0.10
            rough = 0.52 + (1.0 - seam) * 0.35 + n * 0.12
            ao = 0.45 + 0.55 * seam
            return TextureSet(
                encode_png(np.clip(alb * 255, 0, 255).astype(np.uint8)),
                encode_png(height_to_normal_rgb(h, 4.0)),
                encode_png(pack_orm_rgb(ao, rough, np.zeros((s, s), dtype=np.float32))),
                size=s,
            )

        if key == "crimson_lacquer":
            micro = tileable_fbm(s, [(8, 0.5), (32, 0.3), (128, 0.2)], 111)
            flake = tileable_value_noise(s, 192, 112)
            c_deep = np.array([0.46, 0.032, 0.058], dtype=np.float32)
            c_rich = np.array([0.74, 0.068, 0.105], dtype=np.float32)
            alb = c_deep * (1.0 - micro[..., None]) + c_rich * micro[..., None]
            alb += np.array([0.12, 0.04, 0.03], dtype=np.float32) * (np.clip(flake - 0.78, 0.0, 1.0)[..., None] * 1.6)
            rough = 0.14 + micro * 0.09
            metal = 0.18 + np.clip(flake - 0.72, 0.0, 1.0) * 0.35
            return TextureSet(
                encode_png(np.clip(alb * 255, 0, 255).astype(np.uint8)),
                encode_png(height_to_normal_rgb(micro * 0.4 + flake * 0.15, 0.8)),
                encode_png(pack_orm_rgb(0.92 + 0.08 * micro, rough, metal)),
                size=s,
            )

        if key == "brushed_brass":
            # Fine horizontal brushed grain + subtle patina + decorative filigree variation
            streak = tileable_fbm(s, [(4, 0.3), (16, 0.3), (64, 0.4)], 121)
            # Stretch horizontally for authentic brushed metal
            streak_u = np.roll(streak, 3, axis=1) * 0.35 + np.roll(streak, -3, axis=1) * 0.35 + streak * 0.30
            fine_y = tileable_value_noise(s, 160, 122)
            brush = 0.55 * streak_u + 0.45 * np.mean(
                np.stack([np.roll(fine_y, k, axis=1) for k in (-4, -2, 0, 2, 4)], axis=0), axis=0
            )
            c_pat = np.array([0.68, 0.48, 0.17], dtype=np.float32)
            c_gold = np.array([0.96, 0.79, 0.36], dtype=np.float32)
            alb = c_pat * (1.0 - brush[..., None]) + c_gold * brush[..., None]
            rough = 0.16 + (1.0 - brush) * 0.16
            metal = np.full((s, s), 0.94, dtype=np.float32)
            return TextureSet(
                encode_png(np.clip(alb * 255, 0, 255).astype(np.uint8)),
                encode_png(height_to_normal_rgb(brush, 1.4)),
                encode_png(pack_orm_rgb(0.88 + 0.12 * brush, rough, metal)),
                size=s,
            )

        if key == "engraved_gold":
            # Ornate embossed gold scrollwork / filigree for bell, crown, VIP gift, sleigh trim
            base_n = tileable_fbm(s, [(8, 0.5), (32, 0.3), (96, 0.2)], 131)
            sx = np.sin(x * 16.0 * math.pi) * np.cos(y * 16.0 * math.pi)
            sy = np.sin((x + y) * 12.0 * math.pi) * np.sin((x - y) * 12.0 * math.pi)
            scroll = np.clip(np.abs(sx + sy * 0.7) * 0.65, 0.0, 1.0)
            emboss = np.clip((scroll - 0.32) * 2.4, 0.0, 1.0)
            c_recess = np.array([0.58, 0.38, 0.11], dtype=np.float32)
            c_gold = np.array([1.0, 0.84, 0.34], dtype=np.float32)
            alb = c_recess * (1.0 - emboss[..., None]) + c_gold * emboss[..., None]
            alb = alb * (0.90 + 0.10 * base_n[..., None])
            rough = 0.34 - 0.18 * emboss + base_n * 0.06
            metal = 0.86 + 0.12 * emboss
            return TextureSet(
                encode_png(np.clip(alb * 255, 0, 255).astype(np.uint8)),
                encode_png(height_to_normal_rgb(emboss * 0.8 + base_n * 0.2, 3.0)),
                encode_png(pack_orm_rgb(0.72 + 0.28 * emboss, rough, metal)),
                size=s,
            )

        if key == "obsidian_slate":
            n = tileable_fbm(s, [(6, 0.4), (20, 0.35), (64, 0.25)], 141)
            vein = np.abs(np.sin((x * 4.0 + y * 2.5 + n * 3.0) * math.pi))
            vein = np.power(1.0 - np.clip(vein, 0.0, 1.0), 8.0)
            c_dark = np.array([0.06, 0.075, 0.11], dtype=np.float32)
            c_mid = np.array([0.13, 0.15, 0.21], dtype=np.float32)
            c_vein = np.array([0.45, 0.42, 0.34], dtype=np.float32)
            alb = c_dark * (1.0 - n[..., None]) + c_mid * n[..., None] + c_vein * (vein[..., None] * 0.45)
            rough = 0.28 + n * 0.24 - vein * 0.10
            metal = 0.12 + vein * 0.35
            return TextureSet(
                encode_png(np.clip(alb * 255, 0, 255).astype(np.uint8)),
                encode_png(height_to_normal_rgb(n * 0.7 + vein * 0.3, 1.8)),
                encode_png(pack_orm_rgb(0.82 + 0.18 * n, rough, metal)),
                size=s,
            )

        if key == "velvet_crimson":
            n = tileable_fbm(s, [(12, 0.4), (48, 0.35), (144, 0.25)], 151)
            weave = (np.sin(x * 160.0 * math.pi) * np.sin(y * 160.0 * math.pi)) * 0.5 + 0.5
            c_a = np.array([0.34, 0.025, 0.055], dtype=np.float32)
            c_b = np.array([0.58, 0.055, 0.095], dtype=np.float32)
            alb = c_a * (1.0 - n[..., None]) + c_b * n[..., None]
            alb *= 0.90 + 0.10 * weave[..., None]
            rough = 0.72 + n * 0.18
            return TextureSet(
                encode_png(np.clip(alb * 255, 0, 255).astype(np.uint8)),
                encode_png(height_to_normal_rgb(n * 0.6 + weave * 0.4, 2.0)),
                encode_png(pack_orm_rgb(0.80 + 0.20 * n, rough, np.zeros((s, s), dtype=np.float32))),
                size=s,
            )

        if key == "diorama_snow_ao":
            # V5 Cinema-Grade Non-Overexposed Sculpted Snow Terrain:
            # - Glacier shadow valleys: #7D96B8
            # - Sunlit ridges/crests:   #B8CAE0 (strictly <= 0.82 reflectance, NEVER clips 255 white!)
            # - Deep cool-blue Contact AO: #5A7194 under plinth, 4 pines, 7 rocks, fence & lantern post
            # - Warm golden lantern glow pool: #E8B978 softly radiating on snow under (-0.176, 0.098)
            # - Matte snow ORM roughness: 0.85-0.93, zero clearcoat, strong multi-octave normal relief
            r_max = 0.260
            wx = (x - 0.5) * (2.0 * r_max)
            wz = (y - 0.5) * (2.0 * r_max)
            rad = np.sqrt(wx * wx + wz * wz)
            ang = np.arctan2(wz, wx)
            rf = np.clip(rad / r_max, 0.0, 1.0)

            # High-relief wind-swept snowdrift ripples + directional wind sastrugi
            drift_n = tileable_fbm(s, [(4, 0.42), (10, 0.28), (28, 0.18), (80, 0.12)], 163)
            wind_wave = np.sin((wx * 26.0 + wz * 14.0 + drift_n * 3.6) * math.pi) * 0.5 + 0.5
            micro = tileable_value_noise(s, 224, 164)

            # Match sculpted 3D snowdrift elevation troughs vs ridges for strong visual contour contrast
            edge_t = np.clip((rf - 0.44) / 0.56, 0.0, 1.0)
            ridge = (
                0.52 * np.power(edge_t, 1.15) * (0.58 - 0.42 * np.sin(ang))
                + 0.28 * edge_t * (np.sin(ang * 3.0 + 0.7) * 0.5 + 0.5)
                + 0.20 * edge_t * (np.cos(ang * 5.0 - 0.4) * 0.5 + 0.5)
            )
            # Directional sunlit-ridge modulation (raking key from +X/+Z -> sunlit crests vs glacier troughs)
            t_snow = np.clip(drift_n * 0.46 + ridge * 0.34 + wind_wave * 0.20, 0.0, 1.0)
            t_snow = np.clip((t_snow - 0.18) / 0.68, 0.0, 1.0)

            c_valley = np.array([0.490, 0.588, 0.722], dtype=np.float32)  # #7D96B8 glacier blue-grey trough
            c_crest = np.array([0.722, 0.792, 0.878], dtype=np.float32)   # #B8CAE0 crisp cool snow crest (<=0.82!)
            alb = c_valley * (1.0 - t_snow[..., None]) + c_crest * t_snow[..., None]

            # Deep, unmistakable soft cool-blue Contact AO (#5A7194)
            ao = np.ones((s, s), dtype=np.float32)

            def bake_ao_disc(cx: float, cz: float, r_inner: float, r_outer: float, strength: float) -> None:
                d = np.sqrt((wx - cx) ** 2 + (wz - cz) ** 2)
                t = np.clip((d - r_inner) / max(r_outer - r_inner, 1e-5), 0.0, 1.0)
                smooth = t * t * (3.0 - 2.0 * t)
                ao[...] *= 1.0 - strength * (1.0 - smooth)

            # 1. Central Gacha Machine Plinth deep contact shadow (r=0.125 pad -> rich penumbra to r=0.190)
            bake_ao_disc(0.0, 0.0, 0.124, 0.190, 0.72)
            # 2. All 4 Botanical Pine Trees (deep canopy shadow + dark trunk base)
            for px, pz, r_can, r_tr in (
                (-0.168, -0.132, 0.088, 0.032),
                ( 0.162, -0.138, 0.082, 0.030),
                (-0.205, -0.035, 0.066, 0.025),
                ( 0.198, -0.042, 0.062, 0.024),
            ):
                bake_ao_disc(px, pz, r_tr * 0.4, r_can, 0.62)
                bake_ao_disc(px, pz, 0.005, r_tr, 0.48)
            # 3. All 7 Frosted Granite Boulders
            for bx, bz, br in (
                (-0.185, -0.085, 0.050),
                (-0.145, -0.145, 0.040),
                ( 0.175, -0.110, 0.048),
                ( 0.205,  0.025, 0.035),
                (-0.210,  0.040, 0.032),
                ( 0.135,  0.155, 0.032),
                ( 0.035, -0.195, 0.052),
            ):
                bake_ao_disc(bx, bz, br * 0.30, br * 1.25, 0.62)
            # 4. Victorian Lantern Post base + 2 Miniature Parcels
            bake_ao_disc(-0.176, 0.098, 0.008, 0.032, 0.56)
            bake_ao_disc(-0.148, 0.122, 0.010, 0.034, 0.55)
            bake_ao_disc(-0.175, 0.135, 0.008, 0.030, 0.52)
            # 5. All 4 Wooden Snow Fence Posts + subtle arc shadow beneath rails (r=0.215 at -8..52 deg)
            for deg in (-8.0, 12.0, 32.0, 52.0):
                a_r = math.radians(deg)
                bake_ao_disc(math.cos(a_r) * 0.215, math.sin(a_r) * 0.215, 0.006, 0.028, 0.58)
            for deg in (2.0, 22.0, 42.0):
                a_r = math.radians(deg)
                bake_ao_disc(math.cos(a_r) * 0.215, math.sin(a_r) * 0.215, 0.004, 0.022, 0.32)
            # 6. Outer walnut rim groove contact shadow
            rim_ao = np.clip((rf - 0.87) / 0.13, 0.0, 1.0)
            ao *= 1.0 - 0.42 * rim_ao * rim_ao

            # Blend contact AO deeply toward rich cool-blue #5A7194
            c_ao_tint = np.array([0.353, 0.443, 0.580], dtype=np.float32)  # #5A7194
            occ = np.clip(1.0 - ao, 0.0, 1.0)[..., None]
            alb = alb * (1.0 - occ * 0.82) + c_ao_tint * (occ * 0.82)

            # Warm Golden Lantern Glow Pool (#E8B978) softly radiating onto snow right under (-0.176, 0.098)!
            d_lan = np.sqrt((wx - (-0.176)) ** 2 + (wz - 0.098) ** 2)
            lan_pool = np.exp(-((d_lan / 0.092) ** 2)) * np.clip((d_lan - 0.008) / 0.018, 0.25, 1.0)
            c_warm_pool = np.array([0.910, 0.725, 0.471], dtype=np.float32)  # #E8B978
            alb = alb * (1.0 - lan_pool[..., None] * 0.58) + c_warm_pool * (lan_pool[..., None] * 0.58)

            # Clamp max snow albedo strictly below 0.82 on cool snow (warm lantern pool stays rich golden, never blown white!)
            alb = np.clip(alb, 0.0, 0.88)

            # Matte crisp snow ORM roughness strictly in [0.85, 0.93], zero metallic!
            rough = np.clip(0.85 + (1.0 - drift_n) * 0.06 + (1.0 - wind_wave) * 0.02, 0.85, 0.93)
            metal = np.zeros((s, s), dtype=np.float32)
            # Strong multi-octave snowdrift normal map relief for oblique directional lighting
            h = drift_n * 0.48 + ridge * 0.30 + wind_wave * 0.16 + micro * 0.06
            return TextureSet(
                encode_png(np.clip(alb * 255, 0, 255).astype(np.uint8)),
                encode_png(height_to_normal_rgb(h, 5.4)),
                encode_png(pack_orm_rgb(np.clip(ao * 0.88 + 0.12 * drift_n, 0.22, 1.0), rough, metal)),
                size=s,
            )

        if key == "snow_sparkle":
            soft = tileable_fbm(s, [(4, 0.45), (14, 0.35), (48, 0.20)], 161)
            micro = tileable_value_noise(s, 192, 162)
            glint = np.clip((micro - 0.86) / 0.14, 0.0, 1.0)
            c_shad = np.array([0.82, 0.89, 0.98], dtype=np.float32)
            c_hi = np.array([0.97, 0.985, 1.00], dtype=np.float32)
            alb = c_shad * (1.0 - soft[..., None]) + c_hi * soft[..., None]
            alb = np.clip(alb + glint[..., None] * 0.12, 0.0, 1.0)
            rough = 0.66 - glint * 0.56 + (1.0 - soft) * 0.12
            metal = glint * 0.35
            return TextureSet(
                encode_png(np.clip(alb * 255, 0, 255).astype(np.uint8)),
                encode_png(height_to_normal_rgb(soft * 0.80 + micro * 0.20, 2.6)),
                encode_png(pack_orm_rgb(0.84 + 0.16 * soft, rough, metal)),
                size=s,
            )

        if key == "frosted_stone":
            n = tileable_fbm(s, [(6, 0.4), (18, 0.3), (56, 0.2), (128, 0.1)], 171)
            moss_n = tileable_fbm(s, [(8, 0.6), (28, 0.4)], 172)
            frost = np.clip((moss_n - 0.62) * 3.0, 0.0, 1.0)
            moss = np.clip((0.36 - moss_n) * 3.5, 0.0, 1.0)
            c_rock = np.array([0.30, 0.33, 0.38], dtype=np.float32) * (0.65 + 0.6 * n[..., None])
            c_moss = np.array([0.16, 0.30, 0.17], dtype=np.float32)
            c_snow = np.array([0.88, 0.93, 0.99], dtype=np.float32)
            alb = c_rock * (1.0 - moss[..., None]) + c_moss * moss[..., None]
            alb = alb * (1.0 - frost[..., None] * 0.85) + c_snow * (frost[..., None] * 0.85)
            rough = 0.78 - frost * 0.25 + moss * 0.12
            return TextureSet(
                encode_png(np.clip(alb * 255, 0, 255).astype(np.uint8)),
                encode_png(height_to_normal_rgb(n * 0.85 + frost * 0.15, 4.2)),
                encode_png(pack_orm_rgb(0.68 + 0.32 * n, rough, np.zeros((s, s), dtype=np.float32))),
                size=s,
            )

        if key == "pine_bark":
            n = tileable_fbm(s, [(10, 0.4), (32, 0.35), (96, 0.25)], 181)
            furrow = np.sin((x * 22.0 + n * 3.2) * math.pi) * 0.5 + 0.5
            c_a = np.array([0.14, 0.08, 0.045], dtype=np.float32)
            c_b = np.array([0.30, 0.18, 0.10], dtype=np.float32)
            alb = c_a * (1.0 - furrow[..., None]) + c_b * furrow[..., None]
            return TextureSet(
                encode_png(np.clip(alb * 255, 0, 255).astype(np.uint8)),
                encode_png(height_to_normal_rgb(furrow * 0.7 + n * 0.3, 4.5)),
                encode_png(pack_orm_rgb(0.65 + 0.35 * furrow, 0.86 - 0.12 * furrow, np.zeros((s, s), dtype=np.float32))),
                size=s,
            )

        if key == "pine_frond_mask":
            return self._generate_pine_frond_rgba(s)

        if key == "tartan_wrap_r":
            # Luxury Christmas tartan velvet wrapping paper (deep crimson, forest green, gold hairline)
            tx = (x * 4.0) % 1.0
            ty = (y * 4.0) % 1.0
            n = tileable_fbm(s, [(16, 0.5), (64, 0.5)], 191)
            weave = (np.sin(x * 220.0 * math.pi) * np.sin(y * 220.0 * math.pi)) * 0.5 + 0.5
            alb = np.tile(np.array([0.62, 0.055, 0.085], dtype=np.float32), (s, s, 1))
            green_x = (tx > 0.35) & (tx < 0.65)
            green_y = (ty > 0.35) & (ty < 0.65)
            alb[green_x] = alb[green_x] * 0.45 + np.array([0.04, 0.26, 0.13]) * 0.55
            alb[green_y] = alb[green_y] * 0.45 + np.array([0.04, 0.26, 0.13]) * 0.55
            gold_line = (np.abs(tx - 0.5) < 0.022) | (np.abs(ty - 0.5) < 0.022) | (np.abs(tx - 0.14) < 0.015) | (np.abs(ty - 0.14) < 0.015)
            alb[gold_line] = np.array([0.94, 0.76, 0.28], dtype=np.float32)
            alb *= 0.90 + 0.10 * weave[..., None]
            metal = np.where(gold_line, 0.82, 0.02).astype(np.float32)
            rough = np.where(gold_line, 0.24, 0.62 + n * 0.12).astype(np.float32)
            h = weave * 0.45 + n * 0.25 + gold_line.astype(np.float32) * 0.30
            return TextureSet(
                encode_png(np.clip(alb * 255, 0, 255).astype(np.uint8)),
                encode_png(height_to_normal_rgb(h, 2.2)),
                encode_png(pack_orm_rgb(0.86 + 0.14 * weave, rough, metal)),
                size=s,
            )

        if key == "foil_wrap_sr":
            # Emerald & embossed gold-foil damask wrapping paper
            n = tileable_fbm(s, [(12, 0.5), (48, 0.5)], 195)
            p1 = np.cos(x * 12.0 * math.pi) * np.cos(y * 12.0 * math.pi)
            p2 = np.cos((x + y) * 12.0 * math.pi) * np.cos((x - y) * 12.0 * math.pi)
            motif = np.clip((np.abs(p1) * 0.6 + np.abs(p2) * 0.5 - 0.48) * 4.0, 0.0, 1.0)
            c_em = np.array([0.05, 0.30, 0.22], dtype=np.float32) * (0.85 + 0.25 * n[..., None])
            c_gold = np.array([0.98, 0.80, 0.30], dtype=np.float32)
            alb = c_em * (1.0 - motif[..., None]) + c_gold * motif[..., None]
            metal = 0.18 + 0.76 * motif
            rough = 0.38 - 0.22 * motif + n * 0.08
            return TextureSet(
                encode_png(np.clip(alb * 255, 0, 255).astype(np.uint8)),
                encode_png(height_to_normal_rgb(motif * 0.75 + n * 0.25, 2.8)),
                encode_png(pack_orm_rgb(0.84 + 0.16 * motif, rough, metal)),
                size=s,
            )

        if key == "aurora_wrap_ssr":
            # Iridescent holographic aurora foil with golden geometric starbursts
            n = tileable_fbm(s, [(6, 0.5), (20, 0.3), (64, 0.2)], 199)
            phase = (x * 2.0 + y * 1.5 + n * 1.2) * 2.0 * math.pi
            irid = np.stack([
                0.35 + 0.35 * np.sin(phase + 0.0),
                0.65 + 0.30 * np.sin(phase + 2.0),
                0.80 + 0.20 * np.sin(phase + 4.0),
            ], axis=-1)
            star = np.clip((np.abs(np.sin(x * 16.0 * math.pi) * np.sin(y * 16.0 * math.pi)) - 0.62) * 5.0, 0.0, 1.0)
            c_gold = np.array([1.0, 0.88, 0.44], dtype=np.float32)
            alb = irid * (1.0 - star[..., None] * 0.85) + c_gold * (star[..., None] * 0.85)
            emis = alb * (0.28 + 0.55 * star[..., None])
            metal = 0.78 + 0.18 * star
            rough = 0.14 + (1.0 - star) * 0.08
            return TextureSet(
                encode_png(np.clip(alb * 255, 0, 255).astype(np.uint8)),
                encode_png(height_to_normal_rgb(star * 0.7 + n * 0.3, 2.4)),
                encode_png(pack_orm_rgb(0.92 + 0.08 * star, rough, metal)),
                encode_png(np.clip(emis * 255, 0, 255).astype(np.uint8)),
                size=s,
            )

        if key == "silk_ribbon_gold" or key == "silk_ribbon_red":
            weave = np.sin(x * 180.0 * math.pi) * 0.5 + 0.5
            sheen_wave = tileable_fbm(s, [(8, 0.5), (32, 0.5)], 205 if "gold" in key else 206)
            edge = ((y < 0.09) | (y > 0.91)).astype(np.float32)
            if key == "silk_ribbon_gold":
                base = np.array([0.96, 0.76, 0.24], dtype=np.float32)
                trim = np.array([1.0, 0.92, 0.55], dtype=np.float32)
                metal_v = 0.72
            else:
                base = np.array([0.82, 0.07, 0.13], dtype=np.float32)
                trim = np.array([0.96, 0.78, 0.28], dtype=np.float32)
                metal_v = 0.18
            alb = base * (1.0 - edge[..., None]) + trim * edge[..., None]
            alb *= 0.88 + 0.12 * sheen_wave[..., None]
            rough = 0.28 + 0.12 * weave - edge * 0.10
            metal = np.where(edge > 0.5, 0.85, metal_v).astype(np.float32)
            return TextureSet(
                encode_png(np.clip(alb * 255, 0, 255).astype(np.uint8)),
                encode_png(height_to_normal_rgb(weave * 0.5 + edge * 0.5, 1.5)),
                encode_png(pack_orm_rgb(0.90 + 0.10 * weave, rough, metal)),
                size=s,
            )

        if key == "gingerbread_crust":
            n1 = tileable_fbm(s, [(8, 0.4), (24, 0.35), (80, 0.25)], 211)
            pores = tileable_value_noise(s, 144, 212)
            pit = np.clip((pores - 0.72) * 3.5, 0.0, 1.0)
            c_a = np.array([0.52, 0.26, 0.09], dtype=np.float32)
            c_b = np.array([0.76, 0.44, 0.18], dtype=np.float32)
            alb = c_a * (1.0 - n1[..., None]) + c_b * n1[..., None]
            alb *= 1.0 - pit[..., None] * 0.35
            h = n1 * 0.65 - pit * 0.35
            return TextureSet(
                encode_png(np.clip(alb * 255, 0, 255).astype(np.uint8)),
                encode_png(height_to_normal_rgb(h, 4.0)),
                encode_png(pack_orm_rgb(0.76 + 0.24 * (1.0 - pit), 0.78 + 0.16 * pit, np.zeros((s, s), dtype=np.float32))),
                size=s,
            )

        if key == "knitted_wool":
            # Classic V-stitch Christmas knitted sweater/scarf pattern
            cols = (x * 28.0) % 1.0
            rows = (y * 28.0) % 1.0
            v_stitch = np.cos((rows + np.abs(cols - 0.5) * 1.4) * 2.0 * math.pi) * 0.5 + 0.5
            stripe = ((y * 6.0) % 1.0)
            is_cream = (stripe > 0.72) & (stripe < 0.86)
            is_gold = (stripe > 0.66) & (stripe <= 0.72)
            alb = np.tile(np.array([0.74, 0.08, 0.12], dtype=np.float32), (s, s, 1))
            alb[is_cream] = np.array([0.94, 0.91, 0.84], dtype=np.float32)
            alb[is_gold] = np.array([0.92, 0.72, 0.22], dtype=np.float32)
            alb *= 0.76 + 0.24 * v_stitch[..., None]
            return TextureSet(
                encode_png(np.clip(alb * 255, 0, 255).astype(np.uint8)),
                encode_png(height_to_normal_rgb(v_stitch, 3.8)),
                encode_png(pack_orm_rgb(0.72 + 0.28 * v_stitch, 0.88 - 0.10 * v_stitch, np.zeros((s, s), dtype=np.float32))),
                size=s,
            )

        if key == "reindeer_fur":
            n = tileable_fbm(s, [(12, 0.35), (48, 0.35), (144, 0.30)], 221)
            # Anisotropic vertical hair strands
            strands = np.mean(np.stack([np.roll(n, k, axis=0) for k in (-3, -1, 0, 1, 3)], axis=0), axis=0)
            c_a = np.array([0.36, 0.19, 0.09], dtype=np.float32)
            c_b = np.array([0.60, 0.37, 0.19], dtype=np.float32)
            alb = c_a * (1.0 - strands[..., None]) + c_b * strands[..., None]
            return TextureSet(
                encode_png(np.clip(alb * 255, 0, 255).astype(np.uint8)),
                encode_png(height_to_normal_rgb(strands, 3.2)),
                encode_png(pack_orm_rgb(0.76 + 0.24 * strands, 0.82 - 0.12 * strands, np.zeros((s, s), dtype=np.float32))),
                size=s,
            )

        if key == "burlap_sack":
            wx = np.sin(x * 110.0 * math.pi) * 0.5 + 0.5
            wy = np.sin(y * 110.0 * math.pi) * 0.5 + 0.5
            weave = np.maximum(wx, wy) * 0.65 + (wx * wy) * 0.35
            n = tileable_fbm(s, [(8, 0.5), (32, 0.5)], 225)
            c_a = np.array([0.44, 0.28, 0.15], dtype=np.float32)
            c_b = np.array([0.68, 0.49, 0.28], dtype=np.float32)
            alb = (c_a * (1.0 - weave[..., None]) + c_b * weave[..., None]) * (0.85 + 0.20 * n[..., None])
            return TextureSet(
                encode_png(np.clip(alb * 255, 0, 255).astype(np.uint8)),
                encode_png(height_to_normal_rgb(weave * 0.7 + n * 0.3, 3.5)),
                encode_png(pack_orm_rgb(0.72 + 0.28 * weave, 0.90, np.zeros((s, s), dtype=np.float32))),
                size=s,
            )

        if key == "peppermint_stripe":
            # True diagonal helical peppermint candy cane stripe with crisp gold pinstripe
            diag = (x * 2.0 + y * 5.0) % 1.0
            is_red = (diag < 0.44)
            is_pin = ((diag >= 0.44) & (diag < 0.49)) | ((diag >= 0.95) & (diag <= 1.0))
            alb = np.tile(np.array([0.97, 0.98, 1.00], dtype=np.float32), (s, s, 1))
            alb[is_red] = np.array([0.88, 0.07, 0.13], dtype=np.float32)
            alb[is_pin] = np.array([0.96, 0.78, 0.26], dtype=np.float32)
            rough = np.where(is_pin, 0.16, 0.10).astype(np.float32)
            metal = np.where(is_pin, 0.80, 0.04).astype(np.float32)
            h = is_red.astype(np.float32) * 0.3 + is_pin.astype(np.float32) * 0.5
            return TextureSet(
                encode_png(np.clip(alb * 255, 0, 255).astype(np.uint8)),
                encode_png(height_to_normal_rgb(h, 0.9)),
                encode_png(pack_orm_rgb(np.ones((s, s), dtype=np.float32), rough, metal)),
                size=s,
            )

        if key == "warm_window":
            # Warm cozy glowing mullion window panes with frosted glass edge
            px = (x * 2.0) % 1.0
            py = (y * 2.0) % 1.0
            mullion = (px < 0.09) | (px > 0.91) | (py < 0.09) | (py > 0.91)
            dist = np.sqrt((px - 0.5) ** 2 + (py - 0.5) ** 2)
            glow = np.clip(1.0 - dist * 1.15, 0.25, 1.0)
            alb = np.stack([1.0 * glow, 0.78 * glow, 0.34 * glow], axis=-1)
            emis = np.stack([1.0 * glow, 0.72 * glow, 0.26 * glow], axis=-1)
            alb[mullion] = np.array([0.18, 0.09, 0.05], dtype=np.float32)
            emis[mullion] = np.array([0.0, 0.0, 0.0], dtype=np.float32)
            rough = np.where(mullion, 0.65, 0.12).astype(np.float32)
            return TextureSet(
                encode_png(np.clip(alb * 255, 0, 255).astype(np.uint8)),
                encode_png(height_to_normal_rgb(mullion.astype(np.float32), 2.5)),
                encode_png(pack_orm_rgb(np.where(mullion, 0.85, 1.0), rough, np.zeros((s, s), dtype=np.float32))),
                encode_png(np.clip(emis * 255, 0, 255).astype(np.uint8)),
                size=s,
            )

        if key == "arcane_rune_ring":
            # Sci-Fi / Arcane gold & glowing cyan/violet rune band texture
            n = tileable_fbm(s, [(8, 0.5), (32, 0.5)], 241)
            u_cell = (x * 16.0) % 1.0
            v_mid = np.abs(y - 0.5)
            border = (v_mid > 0.36) & (v_mid < 0.44)
            glyph = (
                (np.abs(u_cell - 0.5) < 0.08) & (v_mid < 0.28)
            ) | (
                (np.abs(v_mid - 0.18) < 0.05) & (np.abs(u_cell - 0.5) < 0.28)
            ) | (
                (np.abs((u_cell - 0.5) - (y - 0.5)) < 0.06) & (v_mid < 0.24)
            )
            alb = np.tile(np.array([0.10, 0.12, 0.18], dtype=np.float32), (s, s, 1)) * (0.8 + 0.4 * n[..., None])
            alb[border] = np.array([0.96, 0.78, 0.28], dtype=np.float32)
            alb[glyph] = np.array([0.24, 0.96, 0.98], dtype=np.float32)
            emis = np.zeros((s, s, 3), dtype=np.float32)
            emis[glyph] = np.array([0.20, 0.95, 1.00], dtype=np.float32)
            emis[border] = np.array([0.40, 0.28, 0.06], dtype=np.float32)
            metal = np.where(border, 0.94, np.where(glyph, 0.20, 0.65)).astype(np.float32)
            rough = np.where(glyph, 0.12, np.where(border, 0.18, 0.36)).astype(np.float32)
            return TextureSet(
                encode_png(np.clip(alb * 255, 0, 255).astype(np.uint8)),
                encode_png(height_to_normal_rgb(border.astype(np.float32) * 0.7 - glyph.astype(np.float32) * 0.5, 3.0)),
                encode_png(pack_orm_rgb(0.85 + 0.15 * border, rough, metal)),
                encode_png(np.clip(emis * 255, 0, 255).astype(np.uint8)),
                size=s,
            )

        if key == "portal_vortex":
            # Radial swirling aurora energy portal membrane (RGBA with soft edge falloff)
            dx_c = (x - 0.5) * 2.0
            dy_c = (y - 0.5) * 2.0
            r = np.sqrt(dx_c * dx_c + dy_c * dy_c)
            ang = np.arctan2(dy_c, dx_c)
            swirl = np.sin(ang * 5.0 + r * 14.0) * 0.5 + 0.5
            swirl2 = np.cos(ang * 3.0 - r * 10.0) * 0.5 + 0.5
            ring_pulse = np.exp(-((r - 0.78) / 0.14) ** 2)
            alpha = np.clip((1.0 - np.clip((r - 0.86) / 0.14, 0.0, 1.0)) * (0.34 + 0.42 * swirl + 0.24 * ring_pulse), 0.0, 0.85)
            alpha[r > 0.99] = 0.0
            c_cyan = np.array([0.16, 0.92, 0.96], dtype=np.float32)
            c_vio = np.array([0.54, 0.30, 0.98], dtype=np.float32)
            c_gold = np.array([1.00, 0.86, 0.42], dtype=np.float32)
            col = c_cyan * swirl[..., None] + c_vio * (1.0 - swirl[..., None])
            col = col * (0.75 + 0.25 * swirl2[..., None]) + c_gold * (ring_pulse[..., None] * 0.55)
            rgba = np.concatenate([np.clip(col * 255, 0, 255), np.clip(alpha[..., None] * 255, 0, 255)], axis=-1).astype(np.uint8)
            emis = np.clip(col * (0.75 + 0.5 * ring_pulse[..., None]) * 255, 0, 255).astype(np.uint8)
            return TextureSet(
                encode_png(rgba, mode="RGBA"),
                None,
                None,
                encode_png(emis),
                size=s,
            )

        if key == "frost_imp_crystal":
            # Cracked obsidian-ice crystal skin with glowing violet frost veins
            n = tileable_fbm(s, [(6, 0.45), (18, 0.35), (56, 0.20)], 251)
            crack = np.power(1.0 - np.clip(np.abs(np.sin((x * 6.0 + n * 4.5) * math.pi)), 0.0, 1.0), 10.0)
            c_ice = np.array([0.14, 0.13, 0.28], dtype=np.float32) * (0.7 + 0.5 * n[..., None])
            c_vein = np.array([0.62, 0.36, 1.00], dtype=np.float32)
            alb = c_ice * (1.0 - crack[..., None]) + c_vein * crack[..., None]
            emis = c_vein * (crack[..., None] * 0.95)
            rough = 0.24 + (1.0 - crack) * 0.16
            metal = 0.30 + crack * 0.20
            return TextureSet(
                encode_png(np.clip(alb * 255, 0, 255).astype(np.uint8)),
                encode_png(height_to_normal_rgb(n * 0.65 - crack * 0.45, 3.6)),
                encode_png(pack_orm_rgb(0.80 + 0.20 * n, rough, metal)),
                encode_png(np.clip(emis * 255, 0, 255).astype(np.uint8)),
                size=s,
            )

        if key == "stone_rune_floor":
            # Frosted winter stone tiles with engraved glowing cyan/gold compass runes
            n = tileable_fbm(s, [(8, 0.4), (24, 0.35), (72, 0.25)], 261)
            gx = (x * 12.0) % 1.0
            gy = (y * 2.0) % 1.0
            mortar = (gx < 0.05) | (gy < 0.06)
            rune = (np.abs(gy - 0.5) < 0.055) & (np.abs(gx - 0.5) < 0.26)
            snow = np.clip((n - 0.58) * 3.0, 0.0, 1.0) * (~mortar).astype(np.float32)
            c_stone = np.array([0.24, 0.28, 0.35], dtype=np.float32) * (0.7 + 0.5 * n[..., None])
            c_snow = np.array([0.90, 0.95, 1.00], dtype=np.float32)
            alb = c_stone * (1.0 - snow[..., None] * 0.75) + c_snow * (snow[..., None] * 0.75)
            alb[mortar] *= 0.45
            alb[rune] = np.array([0.26, 0.94, 0.96], dtype=np.float32)
            emis = np.zeros((s, s, 3), dtype=np.float32)
            emis[rune] = np.array([0.22, 0.92, 0.96], dtype=np.float32)
            h = n * 0.6 + snow * 0.25 - mortar.astype(np.float32) * 0.5 - rune.astype(np.float32) * 0.35
            rough = 0.74 - snow * 0.18 - rune.astype(np.float32) * 0.5
            return TextureSet(
                encode_png(np.clip(alb * 255, 0, 255).astype(np.uint8)),
                encode_png(height_to_normal_rgb(h, 4.0)),
                encode_png(pack_orm_rgb(np.where(mortar, 0.45, 0.88), rough, np.zeros((s, s), dtype=np.float32))),
                encode_png(np.clip(emis * 255, 0, 255).astype(np.uint8)),
                size=s,
            )

        raise KeyError(f"Unknown procedural texture key: {key}")

    def _generate_pine_frond_rgba(self, s: int) -> TextureSet:
        """
        Synthesize a hyper-detailed botanical spruce/pine bough spray with:
        - Central woody twig + 9 angled lateral branchlets
        - ~1,400 individual crisp tapered pine needles fanning naturally
        - Organic crystalline frost/snow clinging to upper needle tips
        - Crisp RGBA alpha mask for glTF alphaMode='MASK' (zero depth glitches!)
        - Matching Tangent-Space Normal Map & ORM map so light shimmers across individual needles!
        """
        alb_im = Image.new("RGBA", (s, s), (0, 0, 0, 0))
        h_im = Image.new("L", (s, s), 0)
        snow_im = Image.new("L", (s, s), 0)

        d_alb = ImageDraw.Draw(alb_im)
        d_h = ImageDraw.Draw(h_im)
        d_snow = ImageDraw.Draw(snow_im)

        rng = np.random.default_rng(12252026)

        def draw_needle_spray(x0: float, y0: float, x1: float, y1: float, needle_len: float, count: int, snow_prob: float) -> None:
            dx, dy = x1 - x0, y1 - y0
            ang_twig = math.atan2(dy, dx)
            # Draw dense needles along both sides of this twig
            for i in range(count):
                t = (i + float(rng.uniform(-0.3, 0.3))) / max(count - 1, 1)
                t = max(0.0, min(1.0, t))
                bx = x0 + dx * t
                by = y0 + dy * t
                for side in (-1.0, 1.0):
                    spread = float(rng.uniform(0.32, 0.92)) * side
                    n_ang = ang_twig + spread
                    l = needle_len * (0.55 + 0.55 * (1.0 - t * 0.48)) * float(rng.uniform(0.75, 1.22))
                    ex = bx + math.cos(n_ang) * l
                    ey = by + math.sin(n_ang) * l
                    # Rich natural evergreen spruce color variation
                    g_val = int(rng.integers(58, 128))
                    r_val = int(g_val * float(rng.uniform(0.24, 0.42)))
                    b_val = int(g_val * float(rng.uniform(0.38, 0.62)))
                    # Brighter sunlit needles toward outer tips
                    boost = int(t * 24)
                    r_val = min(255, r_val + boost // 2)
                    g_val = min(255, g_val + boost)
                    b_val = min(255, b_val + boost // 2)

                    w = max(2, int(s * 0.0048))
                    d_alb.line([(bx, by), (ex, ey)], fill=(r_val, g_val, b_val, 255), width=w)
                    d_h.line([(bx, by), (ex, ey)], fill=int(130 + t * 90), width=w)

                    # Frosted snow tips clinging organically near outer half
                    if rng.random() < snow_prob * (0.35 + 0.95 * t):
                        sx = bx + (ex - bx) * float(rng.uniform(0.45, 0.72))
                        sy = by + (ey - by) * float(rng.uniform(0.45, 0.72))
                        sw = max(2, int(s * 0.0065))
                        d_alb.line([(sx, sy), (ex, ey)], fill=(232, 242, 255, 255), width=sw)
                        d_h.line([(sx, sy), (ex, ey)], fill=235, width=sw)
                        d_snow.line([(sx, sy), (ex, ey)], fill=255, width=sw)

            # Central woody brown spine (drawn after back needles, before top tufts)
            bw = max(3, int(s * 0.011))
            d_alb.line([(x0, y0), (x1, y1)], fill=(78, 46, 26, 255), width=bw)
            d_h.line([(x0, y0), (x1, y1)], fill=200, width=bw)

        # v=1 (bottom of image, y=s*0.97) is stem root; v=0 (top of image, y=s*0.04) is bough tip!
        cx = s * 0.50
        # Lateral sub-branches from base to tip
        branches = [
            (0.88, -0.34, 0.66, 0.145, 58, 0.22),
            (0.86,  0.34, 0.64, 0.145, 58, 0.22),
            (0.72, -0.38, 0.48, 0.140, 62, 0.30),
            (0.70,  0.38, 0.46, 0.140, 62, 0.30),
            (0.55, -0.32, 0.32, 0.130, 56, 0.40),
            (0.53,  0.32, 0.30, 0.130, 56, 0.40),
            (0.38, -0.24, 0.18, 0.115, 48, 0.52),
            (0.36,  0.24, 0.16, 0.115, 48, 0.52),
            (0.22, -0.14, 0.08, 0.095, 36, 0.62),
            (0.22,  0.14, 0.08, 0.095, 36, 0.62),
        ]
        for y_start, dx_frac, y_end, nlen, cnt, sprob in branches:
            draw_needle_spray(
                cx, y_start * s,
                cx + dx_frac * s, y_end * s,
                nlen * s, cnt, sprob,
            )

        # Central main spine spray
        draw_needle_spray(cx, 0.96 * s, cx, 0.05 * s, 0.135 * s, 96, 0.48)

        # Soft snow fluff blobs nestled near tip clusters
        for _ in range(28):
            tx = cx + float(rng.uniform(-0.28, 0.28)) * s
            ty = float(rng.uniform(0.08, 0.62)) * s
            if alb_im.getpixel((int(np.clip(tx, 0, s - 1)), int(np.clip(ty, 0, s - 1))))[3] > 128:
                rad = float(rng.uniform(0.012, 0.028)) * s
                d_alb.ellipse([tx - rad, ty - rad * 0.7, tx + rad, ty + rad * 0.7], fill=(238, 245, 255, 255))
                d_h.ellipse([tx - rad, ty - rad * 0.7, tx + rad, ty + rad * 0.7], fill=245)
                d_snow.ellipse([tx - rad, ty - rad * 0.7, tx + rad, ty + rad * 0.7], fill=255)

        alb_arr = np.array(alb_im, dtype=np.uint8)
        h_arr = np.array(h_im.filter(ImageFilter.GaussianBlur(radius=1.0)), dtype=np.float32) / 255.0
        snow_arr = np.array(snow_im, dtype=np.float32) / 255.0

        # Bleed RGB into transparent margins so mipmaps NEVER show black dark fringes!
        alpha_mask = alb_arr[:, :, 3] > 127
        bg_green = np.array([28, 72, 40], dtype=np.uint8)
        alb_arr[~alpha_mask, :3] = bg_green

        rough = 0.56 - snow_arr * 0.14
        ao = 0.62 + 0.38 * h_arr
        metal = snow_arr * 0.08
        return TextureSet(
            encode_png(alb_arr, mode="RGBA"),
            encode_png(height_to_normal_rgb(h_arr, 3.6)),
            encode_png(pack_orm_rgb(ao, rough, metal)),
            size=s,
        )


# ---------------------------------------------------------------------------
# 3. PBR Material Spec with PICO 6.3 Verified Extensions
# ---------------------------------------------------------------------------

@dataclass
class PBRMaterial:
    name: str
    base_color: Tuple[float, float, float, float] = (1.0, 1.0, 1.0, 1.0)
    metallic: float = 0.0
    roughness: float = 0.5
    emissive: Tuple[float, float, float] = (0.0, 0.0, 0.0)
    emissive_strength: float = 1.0
    alpha_mode: str = "OPAQUE"  # OPAQUE | MASK | BLEND
    alpha_cutoff: float = 0.45
    double_sided: bool = False
    texture_key: Optional[str] = None
    texture_size: int = 1024
    normal_scale: float = 1.0
    clearcoat: float = 0.0
    clearcoat_roughness: float = 0.08
    ior: Optional[float] = None
    sheen_color: Optional[Tuple[float, float, float]] = None
    anisotropy: Optional[Tuple[float, float]] = None  # (strength, rotation_rad)


# ---------------------------------------------------------------------------
# 4. Vectorized High-Poly Mesh Builder with UV + Smooth Normals + Tangents
# ---------------------------------------------------------------------------

def _euler_matrix(rot: Vec3) -> np.ndarray:
    rx, ry, rz = rot
    cx, sx = math.cos(rx), math.sin(rx)
    cy, sy = math.cos(ry), math.sin(ry)
    cz, sz = math.cos(rz), math.sin(rz)
    mx = np.array([[1, 0, 0], [0, cx, -sx], [0, sx, cx]], dtype=np.float32)
    my = np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]], dtype=np.float32)
    mz = np.array([[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]], dtype=np.float32)
    return mz @ my @ mx


def _compute_tangents(pos: np.ndarray, nrm: np.ndarray, uv: np.ndarray, idx: np.ndarray) -> np.ndarray:
    """Compute MikkTSpace-style smooth vertex tangents (VEC4) orthogonalized against vertex normals."""
    n_verts = len(pos)
    tan1 = np.zeros((n_verts, 3), dtype=np.float32)
    tan2 = np.zeros((n_verts, 3), dtype=np.float32)

    i0, i1, i2 = idx[:, 0], idx[:, 1], idx[:, 2]
    p0, p1, p2 = pos[i0], pos[i1], pos[i2]
    u0, u1, u2 = uv[i0], uv[i1], uv[i2]

    dp1 = p1 - p0
    dp2 = p2 - p0
    du1 = u1 - u0
    du2 = u2 - u0

    det = du1[:, 0] * du2[:, 1] - du2[:, 0] * du1[:, 1]
    safe = np.abs(det) > 1e-10
    inv_det = np.zeros_like(det)
    inv_det[safe] = 1.0 / det[safe]

    sdir = (dp1 * du2[:, 1:2] - dp2 * du1[:, 1:2]) * inv_det[:, None]
    tdir = (dp2 * du1[:, 0:1] - dp1 * du2[:, 0:1]) * inv_det[:, None]

    np.add.at(tan1, i0, sdir)
    np.add.at(tan1, i1, sdir)
    np.add.at(tan1, i2, sdir)
    np.add.at(tan2, i0, tdir)
    np.add.at(tan2, i1, tdir)
    np.add.at(tan2, i2, tdir)

    # Gram-Schmidt orthogonalize
    dot = np.sum(nrm * tan1, axis=1, keepdims=True)
    t = tan1 - nrm * dot
    t_len = np.linalg.norm(t, axis=1, keepdims=True)

    # Fallback tangent where UV derivative was degenerate
    bad = (t_len[:, 0] < 1e-6)
    if np.any(bad):
        nb = nrm[bad]
        ref = np.where(np.abs(nb[:, 1:2]) < 0.9, np.array([[0.0, 1.0, 0.0]], dtype=np.float32), np.array([[1.0, 0.0, 0.0]], dtype=np.float32))
        fb = np.cross(ref, nb)
        fb /= np.maximum(np.linalg.norm(fb, axis=1, keepdims=True), 1e-8)
        t[bad] = fb
        t_len[bad] = 1.0

    t /= np.maximum(t_len, 1e-8)
    cross_nt = np.cross(nrm, t)
    w = np.where(np.sum(cross_nt * tan2, axis=1) < 0.0, -1.0, 1.0).astype(np.float32)
    return np.concatenate([t, w[:, None]], axis=1).astype(np.float32)


@dataclass
class _Bucket:
    material: PBRMaterial
    pos: List[np.ndarray] = field(default_factory=list)
    nrm: List[np.ndarray] = field(default_factory=list)
    uv: List[np.ndarray] = field(default_factory=list)
    idx: List[np.ndarray] = field(default_factory=list)
    vcount: int = 0

    def add(self, p: np.ndarray, n: np.ndarray, u: np.ndarray, f: np.ndarray) -> None:
        self.pos.append(p.astype(np.float32))
        self.nrm.append(n.astype(np.float32))
        self.uv.append(u.astype(np.float32))
        self.idx.append(f.astype(np.uint32) + np.uint32(self.vcount))
        self.vcount += len(p)


class PBRMeshBuilder:
    def __init__(self, name: str, tex_lib: ProceduralTextureLibrary) -> None:
        self.name = name
        self.tex_lib = tex_lib
        self._buckets: Dict[str, _Bucket] = {}

    def _bucket(self, mat: PBRMaterial) -> _Bucket:
        if mat.name not in self._buckets:
            self._buckets[mat.name] = _Bucket(material=mat)
        return self._buckets[mat.name]

    def _emit(
        self,
        mat: PBRMaterial,
        pos: np.ndarray,
        nrm: np.ndarray,
        uv: np.ndarray,
        tris: np.ndarray,
        pos_off: Vec3 = (0.0, 0.0, 0.0),
        rot: Vec3 = (0.0, 0.0, 0.0),
        scale: Vec3 = (1.0, 1.0, 1.0),
        uv_scale: Tuple[float, float] = (1.0, 1.0),
    ) -> None:
        sc = np.array(scale, dtype=np.float32)
        p = pos * sc[None, :]
        inv_sc = np.where(np.abs(sc) > 1e-8, 1.0 / sc, 1.0)
        n = nrm * inv_sc[None, :]
        if rot[0] or rot[1] or rot[2]:
            R = _euler_matrix(rot)
            p = p @ R.T
            n = n @ R.T
        n /= np.maximum(np.linalg.norm(n, axis=1, keepdims=True), 1e-8)
        p = p + np.array(pos_off, dtype=np.float32)[None, :]
        u = uv * np.array(uv_scale, dtype=np.float32)[None, :]
        self._bucket(mat).add(p, n, u, tris)

    # ---- Primitives ----

    def add_box(
        self,
        mat: PBRMaterial,
        size: Vec3,
        pos: Vec3 = (0.0, 0.0, 0.0),
        rot: Vec3 = (0.0, 0.0, 0.0),
        uv_tile: float = 1.0,
    ) -> None:
        hx, hy, hz = size[0] * 0.5, size[1] * 0.5, size[2] * 0.5
        faces = [
            ((0, 0, 1), [(-hx, -hy, hz), (hx, -hy, hz), (hx, hy, hz), (-hx, hy, hz)], (size[0], size[1])),
            ((0, 0, -1), [(hx, -hy, -hz), (-hx, -hy, -hz), (-hx, hy, -hz), (hx, hy, -hz)], (size[0], size[1])),
            ((1, 0, 0), [(hx, -hy, hz), (hx, -hy, -hz), (hx, hy, -hz), (hx, hy, hz)], (size[2], size[1])),
            ((-1, 0, 0), [(-hx, -hy, -hz), (-hx, -hy, hz), (-hx, hy, hz), (-hx, hy, -hz)], (size[2], size[1])),
            ((0, 1, 0), [(-hx, hy, hz), (hx, hy, hz), (hx, hy, -hz), (-hx, hy, -hz)], (size[0], size[2])),
            ((0, -1, 0), [(-hx, -hy, -hz), (hx, -hy, -hz), (hx, -hy, hz), (-hx, -hy, hz)], (size[0], size[2])),
        ]
        verts, norms, uvs, tris = [], [], [], []
        max_dim = max(size[0], size[1], size[2], 1e-4)
        for nrm_v, q, (uw, vh) in faces:
            b = len(verts)
            verts.extend(q)
            norms.extend([nrm_v] * 4)
            su = (uw / max_dim) * uv_tile
            sv = (vh / max_dim) * uv_tile
            uvs.extend([(0.0, 0.0), (su, 0.0), (su, sv), (0.0, sv)])
            tris.append((b, b + 1, b + 2))
            tris.append((b, b + 2, b + 3))
        self._emit(
            mat,
            np.array(verts, dtype=np.float32),
            np.array(norms, dtype=np.float32),
            np.array(uvs, dtype=np.float32),
            np.array(tris, dtype=np.uint32),
            pos_off=pos,
            rot=rot,
        )

    def add_beveled_box(
        self,
        mat: PBRMaterial,
        size: Vec3,
        bevel: float = 0.004,
        pos: Vec3 = (0.0, 0.0, 0.0),
        rot: Vec3 = (0.0, 0.0, 0.0),
        uv_tile: float = 1.0,
    ) -> None:
        """Rounded-chamfer luxury box (smooth edges catch specular highlights!)."""
        sx, sy, sz = size
        b = min(bevel, sx * 0.28, sy * 0.28, sz * 0.28)
        # Build via subdivided super-ellipsoid-like rounded cube grid (2x3 segments per axis)
        def axis_pts(half: float, bev: float) -> List[float]:
            inner = max(half - bev, 1e-5)
            return [-half, -inner, inner, half]

        # Build smooth beveled cube by projecting a 6-face subdivided cube onto a rounded-box SDF
        n = 5
        verts, norms, uvs, tris = [], [], [], []
        inner = np.array([max(sx * 0.5 - b, 1e-5), max(sy * 0.5 - b, 1e-5), max(sz * 0.5 - b, 1e-5)], dtype=np.float32)

        face_defs = [
            ((0, 0, 1), (1, 0, 0), (0, 1, 0)),
            ((0, 0, -1), (-1, 0, 0), (0, 1, 0)),
            ((1, 0, 0), (0, 0, -1), (0, 1, 0)),
            ((-1, 0, 0), (0, 0, 1), (0, 1, 0)),
            ((0, 1, 0), (1, 0, 0), (0, 0, -1)),
            ((0, -1, 0), (1, 0, 0), (0, 0, 1)),
        ]
        # Non-uniform grid clustered near edges for sharp clean bevels
        ts = np.array([-1.0, -0.92, -0.78, 0.0, 0.78, 0.92, 1.0], dtype=np.float32)
        m = len(ts)
        for fn, fu, fv in face_defs:
            base_idx = len(verts)
            fn_a = np.array(fn, dtype=np.float32)
            fu_a = np.array(fu, dtype=np.float32)
            fv_a = np.array(fv, dtype=np.float32)
            for j in range(m):
                for i in range(m):
                    # Point on outer box
                    raw = (fn_a + fu_a * ts[i] + fv_a * ts[j]) * np.array([sx * 0.5, sy * 0.5, sz * 0.5], dtype=np.float32)
                    clamped = np.clip(raw, -inner, inner)
                    diff = raw - clamped
                    dlen = float(np.linalg.norm(diff))
                    if dlen > 1e-7:
                        nrm_v = diff / dlen
                        pt = clamped + nrm_v * b
                    else:
                        nrm_v = fn_a
                        pt = raw
                    verts.append(pt)
                    norms.append(nrm_v)
                    uvs.append(((ts[i] * 0.5 + 0.5) * uv_tile, (ts[j] * 0.5 + 0.5) * uv_tile))
            for j in range(m - 1):
                for i in range(m - 1):
                    i0 = base_idx + j * m + i
                    i1 = i0 + 1
                    i2 = i0 + m
                    i3 = i2 + 1
                    tris.append((i0, i1, i3))
                    tris.append((i0, i3, i2))

        self._emit(
            mat,
            np.array(verts, dtype=np.float32),
            np.array(norms, dtype=np.float32),
            np.array(uvs, dtype=np.float32),
            np.array(tris, dtype=np.uint32),
            pos_off=pos,
            rot=rot,
        )

    def add_sphere(
        self,
        mat: PBRMaterial,
        radius: float,
        pos: Vec3 = (0.0, 0.0, 0.0),
        rot: Vec3 = (0.0, 0.0, 0.0),
        scale: Vec3 = (1.0, 1.0, 1.0),
        rings: int = 18,
        sectors: int = 28,
        phi_start: float = 0.0,
        phi_end: float = math.pi,
        uv_scale: Tuple[float, float] = (1.0, 1.0),
    ) -> None:
        r_idx = np.linspace(phi_start, phi_end, rings + 1, dtype=np.float32)
        s_idx = np.linspace(0.0, 2.0 * math.pi, sectors + 1, dtype=np.float32)
        phi, th = np.meshgrid(r_idx, s_idx, indexing="ij")
        nx = np.sin(phi) * np.cos(th)
        ny = np.cos(phi)
        nz = np.sin(phi) * np.sin(th)
        verts = np.stack([nx * radius, ny * radius, nz * radius], axis=-1).reshape(-1, 3)
        norms = np.stack([nx, ny, nz], axis=-1).reshape(-1, 3)
        u = (th / (2.0 * math.pi)).reshape(-1)
        v = ((phi - phi_start) / max(phi_end - phi_start, 1e-6)).reshape(-1)
        uv = np.stack([u, v], axis=-1)

        stride = sectors + 1
        tris = []
        for r in range(rings):
            for s in range(sectors):
                i0 = r * stride + s
                i1 = i0 + 1
                i2 = i0 + stride
                i3 = i2 + 1
                # Outward CCW winding: (i1-i0) x (i2-i0) = (+Z) x (-Y) = +X
                tris.append((i0, i1, i2))
                tris.append((i1, i3, i2))
        self._emit(mat, verts, norms, uv, np.array(tris, dtype=np.uint32), pos_off=pos, rot=rot, scale=scale, uv_scale=uv_scale)

    def add_lathe(
        self,
        mat: PBRMaterial,
        profile: Sequence[Tuple[float, float]],
        pos: Vec3 = (0.0, 0.0, 0.0),
        rot: Vec3 = (0.0, 0.0, 0.0),
        sectors: int = 32,
        uv_scale: Tuple[float, float] = (1.0, 1.0),
        cap_bottom: bool = False,
        cap_top: bool = False,
    ) -> None:
        """
        Revolve a 2D (radius, y) profile around Y axis with smooth normals & clean cylindrical UV.
        Profile ordered from bottom to top.
        """
        prof = np.array(profile, dtype=np.float32)
        n_p = len(prof)
        # Compute arc-length V coordinate
        segs = np.sqrt(np.diff(prof[:, 0]) ** 2 + np.diff(prof[:, 1]) ** 2)
        cum = np.concatenate([[0.0], np.cumsum(segs)])
        v_coords = cum / max(float(cum[-1]), 1e-6)

        # Compute smooth 2D outward profile normals (dr, dy) -> outward normal (dy, -dr)
        pr_nrm = np.zeros((n_p, 2), dtype=np.float32)
        for i in range(n_p):
            i_prev = max(0, i - 1)
            i_next = min(n_p - 1, i + 1)
            dr = prof[i_next, 0] - prof[i_prev, 0]
            dy = prof[i_next, 1] - prof[i_prev, 1]
            nr, ny = dy, -dr
            ln = math.hypot(nr, ny)
            if ln < 1e-7:
                nr, ny = 1.0, 0.0
            else:
                nr, ny = nr / ln, ny / ln
            pr_nrm[i] = (nr, ny)

        verts, norms, uvs, tris = [], [], [], []
        for i in range(n_p):
            r, y = float(prof[i, 0]), float(prof[i, 1])
            nr, ny = float(pr_nrm[i, 0]), float(pr_nrm[i, 1])
            for s in range(sectors + 1):
                u = s / float(sectors)
                th = 2.0 * math.pi * u
                ct, st = math.cos(th), math.sin(th)
                verts.append((r * ct, y, r * st))
                norms.append((nr * ct, ny, nr * st))
                uvs.append((u, float(v_coords[i])))

        stride = sectors + 1
        for i in range(n_p - 1):
            for s in range(sectors):
                i0 = i * stride + s
                i1 = i0 + 1
                i2 = i0 + stride
                i3 = i2 + 1
                tris.append((i0, i2, i1))
                tris.append((i1, i2, i3))

        if cap_bottom and prof[0, 0] > 1e-5:
            c_idx = len(verts)
            y0, r0 = float(prof[0, 1]), float(prof[0, 0])
            verts.append((0.0, y0, 0.0))
            norms.append((0.0, -1.0, 0.0))
            uvs.append((0.5, 0.5))
            ring_start = len(verts)
            for s in range(sectors + 1):
                th = 2.0 * math.pi * (s / sectors)
                ct, st = math.cos(th), math.sin(th)
                verts.append((r0 * ct, y0, r0 * st))
                norms.append((0.0, -1.0, 0.0))
                uvs.append((0.5 + 0.5 * ct, 0.5 + 0.5 * st))
            for s in range(sectors):
                tris.append((c_idx, ring_start + s, ring_start + s + 1))

        if cap_top and prof[-1, 0] > 1e-5:
            c_idx = len(verts)
            yt, rt = float(prof[-1, 1]), float(prof[-1, 0])
            verts.append((0.0, yt, 0.0))
            norms.append((0.0, 1.0, 0.0))
            uvs.append((0.5, 0.5))
            ring_start = len(verts)
            for s in range(sectors + 1):
                th = 2.0 * math.pi * (s / sectors)
                ct, st = math.cos(th), math.sin(th)
                verts.append((rt * ct, yt, rt * st))
                norms.append((0.0, 1.0, 0.0))
                uvs.append((0.5 + 0.5 * ct, 0.5 + 0.5 * st))
            for s in range(sectors):
                tris.append((c_idx, ring_start + s + 1, ring_start + s))

        self._emit(
            mat,
            np.array(verts, dtype=np.float32),
            np.array(norms, dtype=np.float32),
            np.array(uvs, dtype=np.float32),
            np.array(tris, dtype=np.uint32),
            pos_off=pos,
            rot=rot,
            uv_scale=uv_scale,
        )

    def add_cylinder(
        self,
        mat: PBRMaterial,
        r_bottom: float,
        r_top: float,
        height: float,
        pos: Vec3 = (0.0, 0.0, 0.0),
        rot: Vec3 = (0.0, 0.0, 0.0),
        sectors: int = 24,
        cap_bottom: bool = True,
        cap_top: bool = True,
        uv_scale: Tuple[float, float] = (1.0, 1.0),
    ) -> None:
        hy = height * 0.5
        self.add_lathe(
            mat,
            [(r_bottom, -hy), (r_top, hy)],
            pos=pos,
            rot=rot,
            sectors=sectors,
            uv_scale=uv_scale,
            cap_bottom=cap_bottom,
            cap_top=cap_top,
        )

    def add_torus(
        self,
        mat: PBRMaterial,
        major_r: float,
        minor_r: float,
        pos: Vec3 = (0.0, 0.0, 0.0),
        rot: Vec3 = (0.0, 0.0, 0.0),
        scale: Vec3 = (1.0, 1.0, 1.0),
        major_seg: int = 32,
        minor_seg: int = 14,
        arc: float = 2.0 * math.pi,
        uv_scale: Tuple[float, float] = (2.0, 1.0),
    ) -> None:
        verts, norms, uvs, tris = [], [], [], []
        for i in range(major_seg + 1):
            u = i / float(major_seg)
            th = arc * u
            ct, st = math.cos(th), math.sin(th)
            for j in range(minor_seg + 1):
                v = j / float(minor_seg)
                ph = 2.0 * math.pi * v
                cp, sp = math.cos(ph), math.sin(ph)
                rr = major_r + minor_r * cp
                verts.append((rr * ct, minor_r * sp, rr * st))
                norms.append((cp * ct, sp, cp * st))
                uvs.append((u, v))
        stride = minor_seg + 1
        for i in range(major_seg):
            for j in range(minor_seg):
                i0 = i * stride + j
                i1 = i0 + 1
                i2 = i0 + stride
                i3 = i2 + 1
                tris.append((i0, i1, i2))
                tris.append((i1, i3, i2))
        self._emit(
            mat,
            np.array(verts, dtype=np.float32),
            np.array(norms, dtype=np.float32),
            np.array(uvs, dtype=np.float32),
            np.array(tris, dtype=np.uint32),
            pos_off=pos,
            rot=rot,
            scale=scale,
            uv_scale=uv_scale,
        )

    def add_tube_path(
        self,
        mat: PBRMaterial,
        points: Sequence[Vec3],
        radii: Sequence[float] | float,
        sectors: int = 14,
        cap_ends: bool = True,
        uv_scale: Tuple[float, float] = (1.0, 1.0),
    ) -> None:
        """Sweep a smooth variable-radius tube along a 3D polyline using Parallel Transport Frames."""
        pts = np.array(points, dtype=np.float32)
        n_pts = len(pts)
        if n_pts < 2:
            return
        if isinstance(radii, (int, float)):
            rads = np.full(n_pts, float(radii), dtype=np.float32)
        else:
            rads = np.array(radii, dtype=np.float32)

        # Tangents & arc length
        tangents = np.zeros_like(pts)
        tangents[0] = pts[1] - pts[0]
        tangents[-1] = pts[-1] - pts[-2]
        for i in range(1, n_pts - 1):
            tangents[i] = pts[i + 1] - pts[i - 1]
        tangents /= np.maximum(np.linalg.norm(tangents, axis=1, keepdims=True), 1e-7)

        arc = np.zeros(n_pts, dtype=np.float32)
        for i in range(1, n_pts):
            arc[i] = arc[i - 1] + float(np.linalg.norm(pts[i] - pts[i - 1]))
        total_arc = max(float(arc[-1]), 1e-6)

        t0 = tangents[0]
        ref = np.array([0.0, 0.0, 1.0], dtype=np.float32) if abs(t0[2]) < 0.9 else np.array([1.0, 0.0, 0.0], dtype=np.float32)
        normal = np.cross(t0, ref)
        normal /= max(float(np.linalg.norm(normal)), 1e-6)
        binormal = np.cross(t0, normal)

        verts, norms, uvs, tris = [], [], [], []
        for i in range(n_pts):
            if i > 0:
                tp, tc = tangents[i - 1], tangents[i]
                ax = np.cross(tp, tc)
                sin_a = float(np.linalg.norm(ax))
                cos_a = float(np.clip(np.dot(tp, tc), -1.0, 1.0))
                if sin_a > 1e-6:
                    ax /= sin_a
                    ang = math.atan2(sin_a, cos_a)
                    c, s = math.cos(ang), math.sin(ang)
                    normal = normal * c + np.cross(ax, normal) * s + ax * float(np.dot(ax, normal)) * (1.0 - c)
                    normal -= float(np.dot(normal, tc)) * tc
                    normal /= max(float(np.linalg.norm(normal)), 1e-6)
                    binormal = np.cross(tc, normal)
            v_coord = float(arc[i] / total_arc)
            r = float(rads[i])
            for j in range(sectors + 1):
                u_coord = j / float(sectors)
                ang = 2.0 * math.pi * u_coord
                n_vec = math.cos(ang) * normal + math.sin(ang) * binormal
                verts.append(pts[i] + n_vec * r)
                norms.append(n_vec)
                uvs.append((u_coord, v_coord))

        stride = sectors + 1
        for i in range(n_pts - 1):
            for j in range(sectors):
                i0 = i * stride + j
                i1 = i0 + 1
                i2 = i0 + stride
                i3 = i2 + 1
                tris.append((i0, i1, i3))
                tris.append((i0, i3, i2))

        if cap_ends:
            # Start cap
            c0 = len(verts)
            verts.append(pts[0])
            norms.append(-tangents[0])
            uvs.append((0.5, 0.5))
            for j in range(sectors):
                tris.append((c0, j + 1, j))
            # End cap
            c1 = len(verts)
            verts.append(pts[-1])
            norms.append(tangents[-1])
            uvs.append((0.5, 0.5))
            base = (n_pts - 1) * stride
            for j in range(sectors):
                tris.append((c1, base + j, base + j + 1))

        self._emit(
            mat,
            np.array(verts, dtype=np.float32),
            np.array(norms, dtype=np.float32),
            np.array(uvs, dtype=np.float32),
            np.array(tris, dtype=np.uint32),
            uv_scale=uv_scale,
        )

    def add_star3d(
        self,
        mat: PBRMaterial,
        r_outer: float,
        r_inner: float,
        depth: float,
        points: int = 5,
        pos: Vec3 = (0.0, 0.0, 0.0),
        rot: Vec3 = (0.0, 0.0, 0.0),
    ) -> None:
        ring = []
        for i in range(points * 2):
            ang = math.pi * 0.5 + i * math.pi / points
            r = r_outer if i % 2 == 0 else r_inner
            ring.append((math.cos(ang) * r, math.sin(ang) * r, 0.0))
        front = (0.0, 0.0, depth * 0.5)
        back = (0.0, 0.0, -depth * 0.5)

        verts, norms, uvs, tris = [], [], [], []
        n = len(ring)
        for i in range(n):
            p1 = np.array(ring[i], dtype=np.float32)
            p2 = np.array(ring[(i + 1) % n], dtype=np.float32)
            # Front facet
            pf = np.array(front, dtype=np.float32)
            nf = np.cross(p1 - pf, p2 - pf)
            nf /= max(float(np.linalg.norm(nf)), 1e-8)
            b = len(verts)
            verts.extend([pf, p1, p2])
            norms.extend([nf, nf, nf])
            uvs.extend([(0.5, 0.5), (0.5 + p1[0] / (2 * r_outer), 0.5 + p1[1] / (2 * r_outer)), (0.5 + p2[0] / (2 * r_outer), 0.5 + p2[1] / (2 * r_outer))])
            tris.append((b, b + 1, b + 2))
            # Back facet
            pb = np.array(back, dtype=np.float32)
            nb = np.cross(p2 - pb, p1 - pb)
            nb /= max(float(np.linalg.norm(nb)), 1e-8)
            b2 = len(verts)
            verts.extend([pb, p2, p1])
            norms.extend([nb, nb, nb])
            uvs.extend([(0.5, 0.5), (0.5 + p2[0] / (2 * r_outer), 0.5 + p2[1] / (2 * r_outer)), (0.5 + p1[0] / (2 * r_outer), 0.5 + p1[1] / (2 * r_outer))])
            tris.append((b2, b2 + 1, b2 + 2))

        self._emit(
            mat,
            np.array(verts, dtype=np.float32),
            np.array(norms, dtype=np.float32),
            np.array(uvs, dtype=np.float32),
            np.array(tris, dtype=np.uint32),
            pos_off=pos,
            rot=rot,
        )

    def add_crystal(
        self,
        mat: PBRMaterial,
        radius: float,
        height: float,
        sides: int = 6,
        pos: Vec3 = (0.0, 0.0, 0.0),
        rot: Vec3 = (0.0, 0.0, 0.0),
    ) -> None:
        """Faceted elongated gemstone / crystal pylon with crisp flat facet normals."""
        hy = height * 0.5
        mid_y = height * 0.10
        ring = []
        for i in range(sides):
            ang = 2.0 * math.pi * i / sides
            ring.append(np.array([math.cos(ang) * radius, mid_y, math.sin(ang) * radius], dtype=np.float32))
        top = np.array([0.0, hy, 0.0], dtype=np.float32)
        bot = np.array([0.0, -hy, 0.0], dtype=np.float32)
        verts, norms, uvs, tris = [], [], [], []
        for i in range(sides):
            p1, p2 = ring[i], ring[(i + 1) % sides]
            # Upper facet
            nu = np.cross(p2 - top, p1 - top)
            nu /= max(float(np.linalg.norm(nu)), 1e-8)
            b = len(verts)
            verts.extend([top, p2, p1])
            norms.extend([nu, nu, nu])
            uvs.extend([(0.5, 0.0), (1.0, 0.5), (0.0, 0.5)])
            tris.append((b, b + 1, b + 2))
            # Lower facet
            nl = np.cross(p1 - bot, p2 - bot)
            nl /= max(float(np.linalg.norm(nl)), 1e-8)
            b2 = len(verts)
            verts.extend([bot, p1, p2])
            norms.extend([nl, nl, nl])
            uvs.extend([(0.5, 1.0), (0.0, 0.5), (1.0, 0.5)])
            tris.append((b2, b2 + 1, b2 + 2))
        self._emit(
            mat,
            np.array(verts, dtype=np.float32),
            np.array(norms, dtype=np.float32),
            np.array(uvs, dtype=np.float32),
            np.array(tris, dtype=np.uint32),
            pos_off=pos,
            rot=rot,
        )

    def add_pine_frond_bough(
        self,
        mat: PBRMaterial,
        length: float,
        width: float,
        droop: float = 0.22,
        pos: Vec3 = (0.0, 0.0, 0.0),
        rot: Vec3 = (0.0, 0.0, 0.0),
    ) -> None:
        """
        Sculpted 3D botanical pine bough made from:
        - A cambered V-tented horizontal frond (3 columns x 4 length rows) that droops naturally
        - An intersecting vertical spine fin so the branch looks lush & volumetric from EVERY angle!
        UV: v=1 at stem origin (0,0,0), v=0 at outer tip (0, -droop*L, +L).
        """
        rows = 4
        # 1. Cambered tented horizontal frond
        verts, norms, uvs, tris = [], [], [], []
        us = [0.0, 0.5, 1.0]
        xs = [-width * 0.5, 0.0, width * 0.5]
        y_arch = [-width * 0.14, width * 0.08, -width * 0.14]  # tented peak in center!
        for r in range(rows + 1):
            t = r / float(rows)  # 0 at stem, 1 at tip
            z = t * length
            y_d = -droop * length * (t * t) + 0.06 * length * math.sin(t * math.pi)
            taper = 0.65 + 0.35 * math.sin(min(t * 1.15, 1.0) * math.pi * 0.85)
            v_coord = 1.0 - t
            for c in range(3):
                vx = xs[c] * taper
                vy = y_d + y_arch[c] * (1.0 - 0.3 * t)
                verts.append((vx, vy, z))
                # Upward-fanned botanical normal so overhead & side light both catch needles
                nx = -0.35 if c == 0 else (0.35 if c == 2 else 0.0)
                ny = 0.90
                nz = 0.22 * t
                ln = math.sqrt(nx * nx + ny * ny + nz * nz)
                norms.append((nx / ln, ny / ln, nz / ln))
                uvs.append((us[c], v_coord))

        for r in range(rows):
            for c in range(2):
                i0 = r * 3 + c
                i1 = i0 + 1
                i2 = i0 + 3
                i3 = i2 + 1
                tris.append((i0, i2, i1))
                tris.append((i1, i2, i3))

        # 2. Angled cross-fin frond (gives rich 3D thickness from eye-level horizontal views!)
        base_f = len(verts)
        for r in range(rows + 1):
            t = r / float(rows)
            z = t * length
            y_d = -droop * length * (t * t) + 0.06 * length * math.sin(t * math.pi)
            h_half = width * 0.34 * (0.7 + 0.3 * math.sin(t * math.pi))
            v_coord = 1.0 - t
            for k, (ux, dy_off) in enumerate([(0.12, -h_half), (0.88, h_half)]):
                verts.append((0.0, y_d + dy_off, z))
                norms.append((0.85, 0.45, 0.20))
                uvs.append((ux, v_coord))
        for r in range(rows):
            i0 = base_f + r * 2
            i1 = i0 + 1
            i2 = i0 + 2
            i3 = i2 + 1
            tris.append((i0, i2, i1))
            tris.append((i1, i2, i3))

        self._emit(
            mat,
            np.array(verts, dtype=np.float32),
            np.array(norms, dtype=np.float32),
            np.array(uvs, dtype=np.float32),
            np.array(tris, dtype=np.uint32),
            pos_off=pos,
            rot=rot,
        )

    def add_realistic_pine_tree(
        self,
        mat_bark: PBRMaterial,
        mat_frond: PBRMaterial,
        pos: Vec3 = (0.0, 0.0, 0.0),
        height: float = 0.095,
        base_radius: float = 0.042,
        tiers: int = 6,
        seed: int = 42,
        rot_y: float = 0.0,
    ) -> List[Tuple[float, float, float]]:
        """
        Build a genuinely botanical, layered frosted spruce/pine tree (ZERO green cones!).
        Returns a list of outer bough tip world-local positions for hanging ornaments/fairy lights!
        """
        rng = np.random.default_rng(seed)
        px, py, pz = pos
        # Tapered bark trunk
        self.add_cylinder(
            mat_bark,
            base_radius * 0.16,
            base_radius * 0.04,
            height * 0.88,
            pos=(px, py + height * 0.44, pz),
            sectors=12,
        )

        tip_positions: List[Tuple[float, float, float]] = []
        for tier in range(tiers):
            f = tier / max(tiers - 1, 1)  # 0 at bottom, 1 at top
            y_tier = py + height * (0.24 + f * 0.62)
            bough_len = base_radius * (1.06 * (1.0 - f * 0.72))
            bough_w = bough_len * (0.72 + 0.16 * (1.0 - f))
            n_boughs = max(5, int(round(13 - f * 7)))
            yaw_off = rot_y + tier * 0.58 + float(rng.uniform(-0.15, 0.15))

            for k in range(n_boughs):
                ang = yaw_off + (2.0 * math.pi * k / n_boughs) + float(rng.uniform(-0.14, 0.14))
                pitch = 0.12 + 0.12 * (1.0 - f) + float(rng.uniform(-0.06, 0.06))
                roll = float(rng.uniform(-0.22, 0.22))
                bl = bough_len * float(rng.uniform(0.86, 1.14))
                bw = bough_w * float(rng.uniform(0.88, 1.12))
                y_j = y_tier + float(rng.uniform(-0.002, 0.002)) * (height / 0.10)
                # Offset slightly outward from trunk
                r_start = base_radius * 0.06 * (1.0 - f * 0.5)
                bx = px + math.sin(ang) * r_start
                bz = pz + math.cos(ang) * r_start
                self.add_pine_frond_bough(
                    mat_frond,
                    length=bl,
                    width=bw,
                    droop=0.16 * (1.0 - 0.45 * f),
                    pos=(bx, y_j, bz),
                    rot=(pitch, ang, roll),
                )
                # Record outer tip for baubles / fairy lights
                tip_r = r_start + bl * 0.84
                tip_y = y_j - bl * (0.14 + 0.12 * (1.0 - f))
                tip_positions.append((px + math.sin(ang) * tip_r, tip_y, pz + math.cos(ang) * tip_r))

        # Lush upright crown tuft at very top (4 vertical cross-fronds)
        crown_y = py + height * 0.82
        crown_l = height * 0.20
        for k in range(4):
            ang = rot_y + k * (math.pi * 0.5)
            self.add_pine_frond_bough(
                mat_frond,
                length=crown_l,
                width=crown_l * 0.65,
                droop=0.05,
                pos=(px, crown_y, pz),
                rot=(-1.28, ang, 0.0),
            )
        return tip_positions

    def add_ribbon_bow(
        self,
        mat_ribbon: PBRMaterial,
        mat_knot: PBRMaterial,
        pos: Vec3 = (0.0, 0.0, 0.0),
        scale: float = 1.0,
        loops: int = 6,
    ) -> None:
        """Lush multi-loop sculpted silk gift bow with sweeping ribbon tails."""
        px, py, pz = pos
        for i in range(loops):
            ang = (2.0 * math.pi * i / loops) + (0.25 if loops == 6 else 0.0)
            tilt = 0.48 if i % 2 == 0 else 0.72
            r_maj = 0.014 * scale * (1.0 if i % 2 == 0 else 0.82)
            r_min = 0.0042 * scale
            lx = px + math.cos(ang) * (r_maj * 0.92)
            lz = pz + math.sin(ang) * (r_maj * 0.92)
            ly = py + (0.0075 if i % 2 == 0 else 0.0105) * scale
            self.add_torus(
                mat_ribbon,
                r_maj,
                r_min,
                pos=(lx, ly, lz),
                rot=(tilt, -ang + math.pi * 0.5, 0.0),
                scale=(1.25, 0.42, 0.92),
                major_seg=22,
                minor_seg=10,
            )
        # Flowing curled ribbon tails draping outward
        for side in (-1.0, 1.0):
            tail_pts = [
                (px + side * 0.004 * scale, py + 0.004 * scale, pz + 0.004 * scale),
                (px + side * 0.018 * scale, py + 0.002 * scale, pz + 0.016 * scale),
                (px + side * 0.028 * scale, py - 0.004 * scale, pz + 0.026 * scale),
                (px + side * 0.036 * scale, py - 0.002 * scale, pz + 0.032 * scale),
            ]
            self.add_tube_path(
                mat_ribbon,
                tail_pts,
                [0.0035 * scale, 0.0042 * scale, 0.0038 * scale, 0.0025 * scale],
                sectors=10,
            )
        # Sculpted silky center knot
        self.add_sphere(mat_knot, 0.0068 * scale, pos=(px, py + 0.0065 * scale, pz), scale=(1.15, 0.85, 1.15), rings=10, sectors=16)

    def add_victorian_lantern(
        self,
        mat_iron: PBRMaterial,
        mat_glow: PBRMaterial,
        mat_snow: PBRMaterial,
        pos: Vec3 = (0.0, 0.0, 0.0),
        scale: float = 1.0,
    ) -> Tuple[float, float, float]:
        """Ornate wrought-iron Victorian snowy street lantern. Returns bulb local (x, y, z)."""
        px, py, pz = pos
        s = scale
        # Fluted pedestal + lamp post
        self.add_lathe(
            mat_iron,
            [
                (0.013 * s, 0.0),
                (0.012 * s, 0.008 * s),
                (0.008 * s, 0.018 * s),
                (0.0045 * s, 0.028 * s),
                (0.0036 * s, 0.095 * s),
                (0.0075 * s, 0.102 * s),
                (0.0045 * s, 0.108 * s),
            ],
            pos=(px, py, pz),
            sectors=16,
            cap_bottom=True,
            cap_top=True,
        )
        # Lantern base cup & glowing amber glass core
        bulb_y = py + 0.124 * s
        self.add_cylinder(mat_iron, 0.008 * s, 0.012 * s, 0.006 * s, pos=(px, py + 0.111 * s, pz), sectors=6)
        self.add_cylinder(mat_glow, 0.010 * s, 0.013 * s, 0.022 * s, pos=(px, bulb_y, pz), sectors=6)
        # 6 thin wrought-iron corner struts framing the glass
        for i in range(6):
            ang = i * math.pi / 3.0
            sx = px + math.cos(ang) * 0.0125 * s
            sz = pz + math.sin(ang) * 0.0125 * s
            self.add_cylinder(mat_iron, 0.0011 * s, 0.0013 * s, 0.024 * s, pos=(sx, bulb_y, sz), sectors=6)
        # Ornate pagoda hood + snow cap + finial
        self.add_lathe(
            mat_iron,
            [
                (0.018 * s, 0.135 * s),
                (0.014 * s, 0.143 * s),
                (0.005 * s, 0.152 * s),
                (0.002 * s, 0.159 * s),
            ],
            pos=(px, py, pz),
            sectors=6,
            cap_bottom=True,
            cap_top=True,
        )
        # Snow puff perched on top of lantern roof
        self.add_sphere(mat_snow, 0.014 * s, pos=(px, py + 0.145 * s, pz), scale=(1.15, 0.42, 1.15), rings=8, sectors=14)
        return (px, bulb_y, pz)

    def triangle_count(self) -> int:
        return sum(int(sum(len(f) for f in b.idx)) for b in self._buckets.values())

    # ---- glTF 2.0 Binary Export ----

    def export_glb(self, out_path: str, max_tex_size: int = 1024, max_aux_size: Optional[int] = None, per_key_albedo: Optional[Dict[str, int]] = None) -> Tuple[int, int, Dict[str, List[float]]]:
        """
        Serialize to strict glTF 2.0 binary (.glb) with embedded PNG PBR textures,
        TEXCOORD_0, TANGENT, and PICO 6.3 verified PBR material extensions.
        Returns (tri_count, byte_size, bounds_dict).
        """
        bin_chunks = bytearray()
        buffer_views: List[dict] = []
        accessors: List[dict] = []
        images: List[dict] = []
        textures: List[dict] = []
        samplers: List[dict] = [
            {
                "magFilter": 9729,  # LINEAR
                "minFilter": 9987,  # LINEAR_MIPMAP_LINEAR
                "wrapS": 10497,     # REPEAT
                "wrapT": 10497,
            }
        ]
        materials: List[dict] = []
        primitives: List[dict] = []
        extensions_used: set[str] = set()
        img_cache: Dict[int, int] = {}  # id(png_bytes) -> texture_idx

        def append_bv(data: bytes, target: Optional[int] = None) -> int:
            while len(bin_chunks) % 4 != 0:
                bin_chunks.append(0)
            off = len(bin_chunks)
            bin_chunks.extend(data)
            bv: dict = {
                "buffer": 0,
                "byteOffset": off,
                "byteLength": len(data),
            }
            if target is not None:
                bv["target"] = target
            bv_idx = len(buffer_views)
            buffer_views.append(bv)
            return bv_idx

        def add_png_texture(png_bytes: bytes) -> int:
            key = id(png_bytes)
            if key in img_cache:
                return img_cache[key]
            bv_idx = append_bv(png_bytes, target=None)  # glTF spec: NO target on image bufferView
            img_idx = len(images)
            images.append({"bufferView": bv_idx, "mimeType": "image/png"})
            tex_idx = len(textures)
            textures.append({"sampler": 0, "source": img_idx})
            img_cache[key] = tex_idx
            return tex_idx

        global_min = np.array([1e9, 1e9, 1e9], dtype=np.float32)
        global_max = np.array([-1e9, -1e9, -1e9], dtype=np.float32)
        total_tris = 0

        for bucket in self._buckets.values():
            if not bucket.idx:
                continue
            pos = np.concatenate(bucket.pos, axis=0).astype(np.float32)
            nrm = np.concatenate(bucket.nrm, axis=0).astype(np.float32)
            uv = np.concatenate(bucket.uv, axis=0).astype(np.float32)
            idx = np.concatenate(bucket.idx, axis=0).astype(np.uint32)
            total_tris += len(idx)

            # Sanitize normals & compute tangents
            n_len = np.linalg.norm(nrm, axis=1, keepdims=True)
            nrm = np.where(n_len > 1e-7, nrm / np.maximum(n_len, 1e-7), np.array([[0.0, 1.0, 0.0]], dtype=np.float32))
            tan = _compute_tangents(pos, nrm, uv, idx)

            pmin = pos.min(axis=0)
            pmax = pos.max(axis=0)
            global_min = np.minimum(global_min, pmin)
            global_max = np.maximum(global_max, pmax)

            # Build glTF material dict
            m = bucket.material
            pbr_dict: dict = {
                "baseColorFactor": [round(c, 5) for c in m.base_color],
                "metallicFactor": round(m.metallic, 4),
                "roughnessFactor": round(m.roughness, 4),
            }
            mat_dict: dict = {
                "name": m.name,
                "pbrMetallicRoughness": pbr_dict,
            }
            mat_exts: dict = {}

            if m.texture_key is not None:
                eff_albedo = min(m.texture_size, per_key_albedo.get(m.texture_key, max_tex_size) if per_key_albedo else max_tex_size)
                eff_aux = min(eff_albedo, max_aux_size if max_aux_size is not None else eff_albedo)
                tset = self.tex_lib.get_resized(m.texture_key, albedo_size=eff_albedo, aux_size=eff_aux)
                pbr_dict["baseColorTexture"] = {"index": add_png_texture(tset.albedo_png)}
                if tset.orm_png is not None:
                    orm_idx = add_png_texture(tset.orm_png)
                    pbr_dict["metallicRoughnessTexture"] = {"index": orm_idx}
                    pbr_dict["metallicFactor"] = 1.0
                    pbr_dict["roughnessFactor"] = 1.0
                    mat_dict["occlusionTexture"] = {"index": orm_idx, "strength": 0.85}
                if tset.normal_png is not None:
                    mat_dict["normalTexture"] = {"index": add_png_texture(tset.normal_png), "scale": round(m.normal_scale, 3)}
                if tset.emissive_png is not None:
                    mat_dict["emissiveTexture"] = {"index": add_png_texture(tset.emissive_png)}
                    mat_dict["emissiveFactor"] = [1.0, 1.0, 1.0]

            if any(e > 1e-4 for e in m.emissive):
                mat_dict["emissiveFactor"] = [round(e, 5) for e in m.emissive]
            if m.emissive_strength > 1.01 and "emissiveFactor" in mat_dict:
                mat_exts["KHR_materials_emissive_strength"] = {"emissiveStrength": round(m.emissive_strength, 3)}
                extensions_used.add("KHR_materials_emissive_strength")

            if m.alpha_mode != "OPAQUE":
                mat_dict["alphaMode"] = m.alpha_mode
                if m.alpha_mode == "MASK":
                    mat_dict["alphaCutoff"] = round(m.alpha_cutoff, 3)
            if m.double_sided:
                mat_dict["doubleSided"] = True

            if m.clearcoat > 1e-3:
                mat_exts["KHR_materials_clearcoat"] = {
                    "clearcoatFactor": round(m.clearcoat, 3),
                    "clearcoatRoughnessFactor": round(m.clearcoat_roughness, 3),
                }
                extensions_used.add("KHR_materials_clearcoat")
            if m.ior is not None:
                mat_exts["KHR_materials_ior"] = {"ior": round(m.ior, 3)}
                extensions_used.add("KHR_materials_ior")
            if m.sheen_color is not None:
                # Per PICO 6.3 blueprint: sheenColorFactor supported; omit sheenRoughnessFactor
                mat_exts["KHR_materials_sheen"] = {"sheenColorFactor": [round(c, 4) for c in m.sheen_color]}
                extensions_used.add("KHR_materials_sheen")
            if m.anisotropy is not None:
                mat_exts["KHR_materials_anisotropy"] = {
                    "anisotropyStrength": round(m.anisotropy[0], 3),
                    "anisotropyRotation": round(m.anisotropy[1], 4),
                }
                extensions_used.add("KHR_materials_anisotropy")

            if mat_exts:
                mat_dict["extensions"] = mat_exts

            mat_idx = len(materials)
            materials.append(mat_dict)

            # Write vertex buffers
            pos_bv = append_bv(pos.tobytes(), 34962)
            pos_acc = len(accessors)
            accessors.append({
                "bufferView": pos_bv,
                "componentType": 5126,
                "count": len(pos),
                "type": "VEC3",
                "min": [round(float(v), 6) for v in pmin],
                "max": [round(float(v), 6) for v in pmax],
            })

            nrm_bv = append_bv(nrm.tobytes(), 34962)
            nrm_acc = len(accessors)
            accessors.append({
                "bufferView": nrm_bv,
                "componentType": 5126,
                "count": len(nrm),
                "type": "VEC3",
            })

            uv_bv = append_bv(uv.tobytes(), 34962)
            uv_acc = len(accessors)
            accessors.append({
                "bufferView": uv_bv,
                "componentType": 5126,
                "count": len(uv),
                "type": "VEC2",
            })

            tan_bv = append_bv(tan.tobytes(), 34962)
            tan_acc = len(accessors)
            accessors.append({
                "bufferView": tan_bv,
                "componentType": 5126,
                "count": len(tan),
                "type": "VEC4",
            })

            idx_flat = idx.reshape(-1)
            idx_bv = append_bv(idx_flat.tobytes(), 34963)
            idx_acc = len(accessors)
            accessors.append({
                "bufferView": idx_bv,
                "componentType": 5125,
                "count": len(idx_flat),
                "type": "SCALAR",
            })

            primitives.append({
                "attributes": {
                    "POSITION": pos_acc,
                    "NORMAL": nrm_acc,
                    "TEXCOORD_0": uv_acc,
                    "TANGENT": tan_acc,
                },
                "indices": idx_acc,
                "material": mat_idx,
            })

        while len(bin_chunks) % 4 != 0:
            bin_chunks.append(0)

        gltf: dict = {
            "asset": {
                "version": "2.0",
                "generator": "PicoApp V3 High-Res PBR Procedural GLB Engine (CC0)",
            },
            "scene": 0,
            "scenes": [{"name": self.name, "nodes": [0]}],
            "nodes": [{"name": self.name, "mesh": 0}],
            "meshes": [{"name": self.name, "primitives": primitives}],
            "materials": materials,
            "accessors": accessors,
            "bufferViews": buffer_views,
            "buffers": [{"byteLength": len(bin_chunks)}],
        }
        if textures:
            gltf["samplers"] = samplers
            gltf["images"] = images
            gltf["textures"] = textures
        if extensions_used:
            gltf["extensionsUsed"] = sorted(extensions_used)

        json_bytes = json.dumps(gltf, separators=(",", ":")).encode("utf-8")
        while len(json_bytes) % 4 != 0:
            json_bytes += b" "

        total_length = 12 + 8 + len(json_bytes) + 8 + len(bin_chunks)
        os.makedirs(os.path.dirname(out_path), exist_ok=True)
        with open(out_path, "wb") as f:
            f.write(struct.pack("<III", 0x46546C67, 2, total_length))
            f.write(struct.pack("<II", len(json_bytes), 0x4E4F534A))
            f.write(json_bytes)
            f.write(struct.pack("<II", len(bin_chunks), 0x004E4942))
            f.write(bin_chunks)

        bounds = {
            "min": [round(float(v), 4) for v in global_min],
            "max": [round(float(v), 4) for v in global_max],
        }
        return total_tris, total_length, bounds
