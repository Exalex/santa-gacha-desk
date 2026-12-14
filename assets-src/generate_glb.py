#!/usr/bin/env python3
"""
V3 High-Poly PBR-Textured Binary glTF 2.0 (.glb) Generator
Project: Santa Gacha Desk (《圣诞盲盒扭蛋机 MR》)
License: CC0 1.0 Universal (100% original procedural geometry & PBR maps)

Produces 26 museum-grade PBR-textured .glb assets with embedded 1024x1024/512x512
Albedo + Normal + ORM (AO/Roughness/Metallic) + Emissive PNG maps and PICO 6.3
verified glTF extensions (clearcoat, IOR, sheen, anisotropy, emissive_strength).
"""

from __future__ import annotations

import json
import math
import os
import shutil
from typing import Dict, List, Tuple

import numpy as np

from pbr_engine import PBRMaterial, PBRMeshBuilder, ProceduralTextureLibrary, generate_holiday_hdr


# ---------------------------------------------------------------------------
# Shared V3 Luxury PBR Material Palette
# ---------------------------------------------------------------------------

def make_materials() -> Dict[str, PBRMaterial]:
    return {
        # Architectural & Machine Materials (1024x1024 hero textures)
        "walnut": PBRMaterial(
            "walnut_wood", texture_key="walnut_wood", texture_size=1024,
            normal_scale=1.1, clearcoat=0.35, clearcoat_roughness=0.18,
        ),
        "timber": PBRMaterial(
            "timber_logs", texture_key="timber_logs", texture_size=512,
            normal_scale=1.3,
        ),
        "crimson_lacquer": PBRMaterial(
            "crimson_lacquer", texture_key="crimson_lacquer", texture_size=1024,
            normal_scale=0.6, clearcoat=0.92, clearcoat_roughness=0.06,
        ),
        "brass": PBRMaterial(
            "brushed_brass", texture_key="brushed_brass", texture_size=1024,
            normal_scale=0.85, anisotropy=(0.65, 0.0),
        ),
        "engraved_gold": PBRMaterial(
            "engraved_gold", texture_key="engraved_gold", texture_size=1024,
            normal_scale=1.25, anisotropy=(0.50, 0.35),
        ),
        "gold_glow": PBRMaterial(
            "gold_glow", base_color=(1.0, 0.86, 0.36, 1.0), metallic=0.85, roughness=0.18,
            emissive=(0.95, 0.72, 0.18), emissive_strength=2.6, clearcoat=0.6,
        ),
        "star_crown_glow": PBRMaterial(
            "star_crown_glow", base_color=(1.0, 0.88, 0.38, 1.0), metallic=0.82, roughness=0.14,
            emissive=(1.0, 0.78, 0.20), emissive_strength=3.6, clearcoat=0.85,
        ),
        "obsidian": PBRMaterial(
            "obsidian_slate", texture_key="obsidian_slate", texture_size=1024,
            normal_scale=1.0, clearcoat=0.25, clearcoat_roughness=0.24,
        ),
        "velvet_red": PBRMaterial(
            "velvet_crimson", texture_key="velvet_crimson", texture_size=512,
            normal_scale=1.1, sheen_color=(0.75, 0.16, 0.22),
        ),
        "iron": PBRMaterial(
            "wrought_iron", base_color=(0.14, 0.15, 0.18, 1.0), metallic=0.86, roughness=0.42,
        ),
        "chrome": PBRMaterial(
            "polished_chrome", base_color=(0.90, 0.93, 0.97, 1.0), metallic=0.96, roughness=0.10,
            clearcoat=0.5, clearcoat_roughness=0.05,
        ),
        # Crystal Glass (PICO 6.3 verified: BLEND + Clearcoat + IOR, NO transmission!)
        "crystal_glass": PBRMaterial(
            "crystal_glass", base_color=(0.88, 0.96, 1.0, 0.20),
            metallic=0.04, roughness=0.04, alpha_mode="BLEND", double_sided=True,
            clearcoat=1.0, clearcoat_roughness=0.04, ior=1.52,
        ),
        "cabinet_glass": PBRMaterial(
            "cabinet_glass", base_color=(0.84, 0.95, 1.0, 0.17),
            metallic=0.05, roughness=0.05, alpha_mode="BLEND", double_sided=True,
            clearcoat=1.0, clearcoat_roughness=0.04, ior=1.52,
        ),
        # Nature & Winter Ecology
        "snow": PBRMaterial(
            "snow_sparkle", texture_key="snow_sparkle", texture_size=1024,
            normal_scale=1.15, clearcoat=0.22, clearcoat_roughness=0.28,
        ),
        "diorama_snow": PBRMaterial(
            "diorama_snow_ao", texture_key="diorama_snow_ao", texture_size=1024,
            normal_scale=1.65, clearcoat=0.0,
        ),
        "diorama_snow_cap": PBRMaterial(
            "diorama_snow_cap", base_color=(0.72, 0.79, 0.87, 1.0),
            texture_key="snow_sparkle", texture_size=512,
            normal_scale=1.35, clearcoat=0.0,
        ),
        "stone": PBRMaterial(
            "frosted_stone", texture_key="frosted_stone", texture_size=1024,
            normal_scale=1.35,
        ),
        "bark": PBRMaterial(
            "pine_bark", texture_key="pine_bark", texture_size=512,
            normal_scale=1.4,
        ),
        # Botanical Pine Frond (PICO 6.3 verified: alphaMode=MASK, alphaCutoff=0.45, doubleSided=True)
        "pine_frond": PBRMaterial(
            "pine_frond_mask", texture_key="pine_frond_mask", texture_size=1024,
            alpha_mode="MASK", alpha_cutoff=0.45, double_sided=True, normal_scale=1.25,
        ),
        # Emissive Lights & Jewels
        "lantern_amber": PBRMaterial(
            "lantern_amber", base_color=(1.0, 0.86, 0.48, 1.0), metallic=0.0, roughness=0.14,
            emissive=(1.0, 0.72, 0.24), emissive_strength=3.4,
        ),
        "fairy_warm": PBRMaterial(
            "fairy_warm", base_color=(1.0, 0.92, 0.64, 1.0), metallic=0.05, roughness=0.12,
            emissive=(1.0, 0.82, 0.34), emissive_strength=3.6,
        ),
        "aurora_cyan": PBRMaterial(
            "aurora_cyan", base_color=(0.24, 0.94, 0.96, 1.0), metallic=0.35, roughness=0.14,
            emissive=(0.18, 0.86, 0.94), emissive_strength=2.8, clearcoat=0.85,
        ),
        "aurora_violet": PBRMaterial(
            "aurora_violet", base_color=(0.64, 0.38, 1.0, 1.0), metallic=0.35, roughness=0.16,
            emissive=(0.52, 0.24, 0.96), emissive_strength=2.4, clearcoat=0.85,
        ),
        "ruby_glow": PBRMaterial(
            "ruby_glow", base_color=(0.98, 0.12, 0.22, 1.0), metallic=0.20, roughness=0.10,
            emissive=(0.96, 0.14, 0.22), emissive_strength=3.0, clearcoat=1.0, clearcoat_roughness=0.05,
        ),
        "emerald_gloss": PBRMaterial(
            "emerald_gloss", base_color=(0.08, 0.54, 0.30, 1.0), metallic=0.30, roughness=0.14,
            clearcoat=0.95, clearcoat_roughness=0.05,
        ),
        "ice_pearl": PBRMaterial(
            "ice_pearl", base_color=(0.76, 0.90, 1.0, 1.0), metallic=0.45, roughness=0.16,
            clearcoat=0.95, clearcoat_roughness=0.06,
        ),
        "champagne_pearl": PBRMaterial(
            "champagne_pearl", base_color=(0.98, 0.88, 0.70, 1.0), metallic=0.72, roughness=0.18,
            clearcoat=0.90, clearcoat_roughness=0.06,
        ),
        # Wrapping Papers & Silk Ribbons (1024x1024!)
        "wrap_r": PBRMaterial(
            "tartan_wrap_r", texture_key="tartan_wrap_r", texture_size=1024,
            normal_scale=1.1, sheen_color=(0.65, 0.15, 0.18),
        ),
        "wrap_sr": PBRMaterial(
            "foil_wrap_sr", texture_key="foil_wrap_sr", texture_size=1024,
            normal_scale=1.2, clearcoat=0.45, clearcoat_roughness=0.16,
        ),
        "wrap_ssr": PBRMaterial(
            "aurora_wrap_ssr", texture_key="aurora_wrap_ssr", texture_size=1024,
            normal_scale=1.1, emissive_strength=1.8, clearcoat=0.90, clearcoat_roughness=0.08,
        ),
        "ribbon_gold": PBRMaterial(
            "silk_ribbon_gold", texture_key="silk_ribbon_gold", texture_size=512,
            normal_scale=0.9, sheen_color=(1.0, 0.88, 0.45),
        ),
        "ribbon_red": PBRMaterial(
            "silk_ribbon_red", texture_key="silk_ribbon_red", texture_size=512,
            normal_scale=0.9, sheen_color=(0.95, 0.28, 0.32),
        ),
        # Collectible Tactile Materials
        "gingerbread": PBRMaterial(
            "gingerbread_crust", texture_key="gingerbread_crust", texture_size=512,
            normal_scale=1.35,
        ),
        "icing": PBRMaterial(
            "royal_icing", base_color=(0.98, 0.97, 0.95, 1.0), metallic=0.0, roughness=0.22,
            clearcoat=0.75, clearcoat_roughness=0.12,
        ),
        "knit_wool": PBRMaterial(
            "knitted_wool", texture_key="knitted_wool", texture_size=512,
            normal_scale=1.35, sheen_color=(0.85, 0.25, 0.28),
        ),
        "fur": PBRMaterial(
            "reindeer_fur", texture_key="reindeer_fur", texture_size=512,
            normal_scale=1.25, sheen_color=(0.62, 0.42, 0.26),
        ),
        "burlap": PBRMaterial(
            "burlap_sack", texture_key="burlap_sack", texture_size=512,
            normal_scale=1.3, sheen_color=(0.55, 0.40, 0.24),
        ),
        "peppermint": PBRMaterial(
            "peppermint_stripe", texture_key="peppermint_stripe", texture_size=512,
            normal_scale=0.7, clearcoat=1.0, clearcoat_roughness=0.05,
        ),
        "window_warm": PBRMaterial(
            "warm_window", texture_key="warm_window", texture_size=512,
            normal_scale=1.0, emissive_strength=2.6, clearcoat=0.7,
        ),
        "coal": PBRMaterial(
            "obsidian_coal", base_color=(0.08, 0.08, 0.10, 1.0), metallic=0.12, roughness=0.28,
            clearcoat=0.4,
        ),
        "carrot": PBRMaterial(
            "carrot_orange", base_color=(0.95, 0.42, 0.08, 1.0), metallic=0.0, roughness=0.55,
        ),
        "skin": PBRMaterial(
            "toy_porcelain_skin", base_color=(0.96, 0.79, 0.67, 1.0), metallic=0.0, roughness=0.38,
            clearcoat=0.25, clearcoat_roughness=0.25,
        ),
        "tan": PBRMaterial(
            "warm_muzzle", base_color=(0.84, 0.67, 0.48, 1.0), metallic=0.0, roughness=0.68,
            sheen_color=(0.85, 0.70, 0.52),
        ),
        "candy_pink": PBRMaterial(
            "candy_pink", base_color=(0.96, 0.36, 0.56, 1.0), metallic=0.10, roughness=0.18,
            clearcoat=0.90,
        ),
        "felt_black": PBRMaterial(
            "felt_black", base_color=(0.09, 0.09, 0.12, 1.0), metallic=0.0, roughness=0.86,
            sheen_color=(0.24, 0.24, 0.30),
        ),
        # V6 Diegetic 3D UI Carrier Matte Screen Backings (zero glare, razor-sharp Compose contrast!)
        "screen_velvet": PBRMaterial(
            "screen_espresso_velvet", base_color=(0.102, 0.090, 0.110, 1.0),
            metallic=0.04, roughness=0.84, sheen_color=(0.22, 0.18, 0.24),
        ),
        "plaque_velvet": PBRMaterial(
            "plaque_emerald_velvet", base_color=(0.078, 0.118, 0.108, 1.0),
            metallic=0.04, roughness=0.84, sheen_color=(0.15, 0.24, 0.21),
        ),
        "scroll_velvet": PBRMaterial(
            "scroll_burgundy_velvet", base_color=(0.145, 0.076, 0.092, 1.0),
            metallic=0.04, roughness=0.84, sheen_color=(0.34, 0.16, 0.20),
        ),
    }


def _add_gear(m: PBRMeshBuilder, mat: PBRMaterial, radius: float, thickness: float, teeth: int, pos, rot) -> None:
    """Decorative steampunk toothed brass gear wheel."""
    m.add_cylinder(mat, radius * 0.84, radius * 0.84, thickness, pos=pos, rot=rot, sectors=teeth * 2)
    m.add_torus(mat, radius * 0.55, thickness * 0.45, pos=pos, rot=rot, major_seg=20, minor_seg=8)
    # Teeth around perimeter (in local XZ before rot)
    from pbr_engine import _euler_matrix
    R = _euler_matrix(rot)
    p0 = np.array(pos, dtype=np.float32)
    for i in range(teeth):
        ang = 2.0 * math.pi * i / teeth
        local_off = np.array([math.cos(ang) * radius * 0.90, 0.0, math.sin(ang) * radius * 0.90], dtype=np.float32)
        world_p = tuple((p0 + R @ local_off).tolist())
        # Tooth box oriented along gear
        m.add_box(mat, (radius * 0.22, thickness * 0.92, radius * 0.16), pos=world_p, rot=rot)


# ---------------------------------------------------------------------------
# 1. Luxury Vintage Brass & Crystal Gacha Machine + Ornate Crank Knob
# ---------------------------------------------------------------------------

def build_gacha_machine(tex: ProceduralTextureLibrary, M: Dict[str, PBRMaterial]) -> PBRMeshBuilder:
    m = PBRMeshBuilder("gacha_machine", tex)

    # Stepped carved dark-walnut & brushed-brass museum base (y = 0.000 .. 0.044)
    m.add_lathe(
        M["walnut"],
        [
            (0.118, 0.000), (0.120, 0.008), (0.114, 0.014),
            (0.108, 0.022), (0.104, 0.032), (0.095, 0.042),
        ],
        sectors=40, cap_bottom=True, cap_top=True, uv_scale=(3.0, 1.0),
    )
    # Brushed-brass base moldings & 16 perimeter rivets
    m.add_torus(M["brass"], 0.118, 0.0045, pos=(0.0, 0.011, 0.0), major_seg=40, minor_seg=12)
    m.add_torus(M["brass"], 0.102, 0.0038, pos=(0.0, 0.034, 0.0), major_seg=36, minor_seg=10)
    for i in range(16):
        ang = 2.0 * math.pi * i / 16.0
        m.add_sphere(M["brass"], 0.0028, pos=(math.cos(ang) * 0.113, 0.022, math.sin(ang) * 0.113), rings=6, sectors=10)

    # Main contoured deep-crimson lacquer body (y = 0.040 .. 0.164)
    m.add_lathe(
        M["crimson_lacquer"],
        [
            (0.094, 0.040), (0.091, 0.065), (0.086, 0.105),
            (0.082, 0.145), (0.085, 0.164),
        ],
        sectors=40, cap_bottom=True, cap_top=True, uv_scale=(2.5, 1.5),
    )

    # 8 Ornate vertical brushed-brass fluted pilasters + rivets around body
    for i in range(8):
        ang = math.radians(22.5 + i * 45.0)
        rx, rz = math.sin(ang) * 0.087, math.cos(ang) * 0.087
        m.add_beveled_box(M["brass"], (0.009, 0.118, 0.009), bevel=0.002, pos=(rx, 0.102, rz), rot=(0.0, ang, 0.0))
        for ry in (0.056, 0.148):
            m.add_sphere(M["engraved_gold"], 0.0032, pos=(math.sin(ang) * 0.092, ry, math.cos(ang) * 0.092), rings=6, sectors=10)

    # Steampunk exposed decorative brass gearwork on Left & Right flanks!
    _add_gear(m, M["brass"], 0.026, 0.006, 12, pos=(-0.090, 0.112, 0.006), rot=(0.0, 0.0, math.pi * 0.5))
    _add_gear(m, M["engraved_gold"], 0.017, 0.006, 9, pos=(-0.091, 0.082, 0.024), rot=(0.0, 0.0, math.pi * 0.5))
    _add_gear(m, M["brass"], 0.026, 0.006, 12, pos=(0.090, 0.112, 0.006), rot=(0.0, 0.0, math.pi * 0.5))
    _add_gear(m, M["engraved_gold"], 0.017, 0.006, 9, pos=(0.091, 0.082, 0.024), rot=(0.0, 0.0, math.pi * 0.5))

    # Front luxury beveled brushed-brass escutcheon plate (at z = +0.082)
    m.add_beveled_box(M["brass"], (0.082, 0.108, 0.014), bevel=0.003, pos=(0.0, 0.102, 0.080))
    m.add_beveled_box(M["obsidian"], (0.068, 0.094, 0.006), bevel=0.002, pos=(0.0, 0.102, 0.085))
    # Ornate crank collar bezel centered at (0, 0.112, 0.088) matching gacha_knob.glb!
    m.add_torus(M["engraved_gold"], 0.030, 0.0052, pos=(0.0, 0.112, 0.088), rot=(math.pi * 0.5, 0.0, 0.0), major_seg=32, minor_seg=12)
    m.add_torus(M["chrome"], 0.023, 0.0024, pos=(0.0, 0.112, 0.089), rot=(math.pi * 0.5, 0.0, 0.0), major_seg=28, minor_seg=10)
    # Glowing emerald & ruby indicator cabochon gems on escutcheon corners
    for sx in (-0.027, 0.027):
        m.add_sphere(M["aurora_cyan"], 0.0040, pos=(sx, 0.143, 0.088), rings=8, sectors=12)
        m.add_sphere(M["gold_glow"], 0.0032, pos=(sx, 0.064, 0.088), rings=8, sectors=12)

    # Recessed velvet-lined dispenser chute & sculpted brushed-brass catcher tray
    m.add_beveled_box(M["velvet_red"], (0.050, 0.042, 0.018), bevel=0.002, pos=(0.0, 0.056, 0.082))
    m.add_beveled_box(M["brass"], (0.064, 0.010, 0.052), bevel=0.003, pos=(0.0, 0.032, 0.104))
    m.add_beveled_box(M["velvet_red"], (0.054, 0.006, 0.040), bevel=0.002, pos=(0.0, 0.037, 0.104))  # plush velvet pad!
    m.add_beveled_box(M["brass"], (0.064, 0.018, 0.007), bevel=0.002, pos=(0.0, 0.042, 0.128))
    m.add_beveled_box(M["brass"], (0.007, 0.018, 0.048), bevel=0.002, pos=(-0.030, 0.042, 0.104))
    m.add_beveled_box(M["brass"], (0.007, 0.018, 0.048), bevel=0.002, pos=(0.030, 0.042, 0.104))

    # Ornate brass & carved walnut waist gallery collar (y = 0.160 .. 0.184)
    m.add_lathe(
        M["brass"],
        [
            (0.086, 0.160), (0.096, 0.166), (0.098, 0.174),
            (0.092, 0.180), (0.088, 0.184),
        ],
        sectors=40, cap_bottom=True, cap_top=True, uv_scale=(3.0, 1.0),
    )
    m.add_torus(M["snow"], 0.093, 0.0045, pos=(0.0, 0.182, 0.0), major_seg=36, minor_seg=10)
    # Dark velvet floor plate inside glass dome (interior capsules split into dome_capsules_a/b.glb for live tumbling!)
    m.add_cylinder(M["velvet_red"], 0.082, 0.082, 0.006, pos=(0.0, 0.184, 0.0), sectors=32)

    # 4 delicate arched brushed-brass meridian cage ribs hugging crystal globe
    for i in range(4):
        ang = math.radians(45.0 + i * 90.0)
        pts = []
        for k in range(15):
            t = k / 14.0
            phi = math.radians(130.0 - t * 92.0)  # from collar up to crown rim
            rr = 0.0945
            pts.append((math.sin(phi) * math.cos(ang) * rr, 0.246 + math.cos(phi) * rr, math.sin(phi) * math.sin(ang) * rr))
        m.add_tube_path(M["brass"], pts, 0.0024, sectors=8, cap_ends=True)

    # True Semi-Transparent Crystal Glass Dome (BLEND + Clearcoat + IOR, centered at y=0.246, r=0.092)
    m.add_sphere(M["crystal_glass"], 0.092, pos=(0.0, 0.246, 0.0), rings=22, sectors=36)

    # Baroque Carved Walnut, Crimson Lacquer & Brass Crown Cupola (y = 0.318 .. 0.392)
    m.add_lathe(
        M["brass"],
        [(0.074, 0.314), (0.078, 0.320), (0.072, 0.328)],
        sectors=36, cap_bottom=True, cap_top=True,
    )
    m.add_lathe(
        M["crimson_lacquer"],
        [(0.070, 0.326), (0.062, 0.338), (0.042, 0.348), (0.022, 0.356)],
        sectors=36, cap_bottom=True, cap_top=True,
    )
    m.add_torus(M["diorama_snow_cap"], 0.070, 0.0048, pos=(0.0, 0.328, 0.0), major_seg=32, minor_seg=10)
    m.add_lathe(
        M["engraved_gold"],
        [(0.020, 0.354), (0.015, 0.362), (0.008, 0.370), (0.011, 0.374)],
        sectors=24, cap_bottom=True, cap_top=True,
    )
    # Radiant faceted golden star finial + glowing aurora crystal halo (enriched V5 emissive!)
    m.add_star3d(M["star_crown_glow"], 0.025, 0.0105, 0.0095, points=5, pos=(0.0, 0.388, 0.0))
    m.add_torus(M["aurora_cyan"], 0.027, 0.0020, pos=(0.0, 0.388, 0.0), rot=(0.25, 0.0, 0.20), major_seg=28, minor_seg=8)
    return m


DOME_CENTER_LOCAL = (0.0, 0.246, 0.0)


def build_dome_capsules_cluster(
    name: str,
    cap_specs: List[Tuple[Tuple[float, float, float], Tuple[float, float, float], PBRMaterial, PBRMaterial]],
    tex: ProceduralTextureLibrary,
    M: Dict[str, PBRMaterial],
) -> PBRMeshBuilder:
    """
    Balanced 3D cluster of glossy metallic-pearlescent capsules strictly centered around
    local origin (0, 0, 0) with max outer radius <= 0.060m so both clusters can counter-tumble
    360 deg around (0, 0.246, 0) inside gacha_machine.glb's crystal dome with ZERO glass clipping!
    """
    m = PBRMeshBuilder(name, tex)
    r_c = 0.0172
    for (cx, cy, cz), rot, top_m, bot_m in cap_specs:
        m.add_sphere(top_m, r_c, pos=(cx, cy, cz), rot=rot, rings=10, sectors=18, phi_start=0.0, phi_end=math.pi * 0.5)
        m.add_sphere(bot_m, r_c, pos=(cx, cy, cz), rot=rot, rings=10, sectors=18, phi_start=math.pi * 0.5, phi_end=math.pi)
        m.add_torus(M["brass"], r_c * 1.01, 0.0019, pos=(cx, cy, cz), rot=rot, major_seg=18, minor_seg=6)
    return m


def build_dome_capsules_a(tex: ProceduralTextureLibrary, M: Dict[str, PBRMaterial]) -> PBRMeshBuilder:
    """Cluster A (8 interleaved metallic-pearlescent capsules, centered at 0,0,0, max R <= 0.059m)."""
    specs = [
        ((-0.036, -0.022,  0.014), (0.25, 0.4,  0.15), M["crimson_lacquer"], M["champagne_pearl"]),
        (( 0.036, -0.020,  0.016), (-0.2, 0.8, -0.30), M["emerald_gloss"],   M["engraved_gold"]),
        (( 0.000, -0.024, -0.035), (0.35, 1.2,  0.20), M["aurora_cyan"],     M["gold_glow"]),
        ((-0.026,  0.006, -0.022), (-0.4, 0.3,  0.35), M["aurora_violet"],   M["champagne_pearl"]),
        (( 0.028,  0.008, -0.018), (0.15, -0.6, 0.40), M["ice_pearl"],       M["crimson_lacquer"]),
        (( 0.004,  0.004,  0.034), (0.45, 0.2, -0.25), M["gold_glow"],       M["crimson_lacquer"]),
        ((-0.016,  0.030,  0.010), (-0.3, 0.9,  0.18), M["candy_pink"],      M["ice_pearl"]),
        (( 0.018, -0.034, -0.010), (0.22, -0.4, -0.15), M["engraved_gold"],  M["emerald_gloss"]),
    ]
    return build_dome_capsules_cluster("dome_capsules_a", specs, tex, M)


def build_dome_capsules_b(tex: ProceduralTextureLibrary, M: Dict[str, PBRMaterial]) -> PBRMeshBuilder:
    """Cluster B (8 complementary interleaved metallic-pearlescent capsules, centered at 0,0,0, max R <= 0.059m)."""
    specs = [
        ((-0.032, -0.020, -0.024), (-0.3, 0.5, -0.20), M["ruby_glow"],       M["engraved_gold"]),
        (( 0.032, -0.022, -0.022), (0.30, -0.7, 0.25), M["aurora_cyan"],     M["champagne_pearl"]),
        ((-0.004, -0.026,  0.034), (-0.25, 1.1, 0.12), M["emerald_gloss"],   M["gold_glow"]),
        ((-0.028,  0.008,  0.022), (0.40, 0.2, -0.35), M["champagne_pearl"], M["aurora_violet"]),
        (( 0.028,  0.006,  0.022), (-0.35, -0.5, 0.3), M["ice_pearl"],       M["engraved_gold"]),
        (( 0.000,  0.002, -0.002), (0.50, 0.6,  0.22), M["gold_glow"],       M["aurora_cyan"]),
        (( 0.016,  0.030, -0.008), (0.18, -0.9, -0.2), M["crimson_lacquer"], M["engraved_gold"]),
        ((-0.004,  0.034,  0.004), (-0.2, 0.4,  0.30), M["aurora_violet"],   M["gold_glow"]),
    ]
    return build_dome_capsules_cluster("dome_capsules_b", specs, tex, M)


def build_gacha_knob(tex: ProceduralTextureLibrary, M: Dict[str, PBRMaterial]) -> PBRMeshBuilder:
    """Ornate Steampunk Brass Butterfly Crank centered at (0,0,0) on Z spin axis."""
    m = PBRMeshBuilder("gacha_knob", tex)
    # Chrome rear axle + knurled brass backplate
    m.add_cylinder(M["chrome"], 0.011, 0.011, 0.016, pos=(0.0, 0.0, -0.004), rot=(math.pi * 0.5, 0.0, 0.0), sectors=20)
    m.add_cylinder(M["brass"], 0.027, 0.025, 0.009, pos=(0.0, 0.0, 0.004), rot=(math.pi * 0.5, 0.0, 0.0), sectors=28)
    m.add_torus(M["engraved_gold"], 0.025, 0.0028, pos=(0.0, 0.0, 0.008), rot=(math.pi * 0.5, 0.0, 0.0), major_seg=28, minor_seg=8)
    # 12 knurled studs around plate rim
    for i in range(12):
        ang = 2.0 * math.pi * i / 12.0
        m.add_sphere(M["engraved_gold"], 0.0022, pos=(math.cos(ang) * 0.025, math.sin(ang) * 0.025, 0.006), rings=6, sectors=8)
    # Sculpted ergonomic butterfly handle bar
    m.add_beveled_box(M["engraved_gold"], (0.052, 0.013, 0.018), bevel=0.0035, pos=(0.0, 0.0, 0.016))
    for sx in (-0.026, 0.026):
        m.add_cylinder(M["brass"], 0.0085, 0.0085, 0.018, pos=(sx, 0.0, 0.016), rot=(math.pi * 0.5, 0.0, 0.0), sectors=16)
        m.add_sphere(M["gold_glow"], 0.0055, pos=(sx, 0.0, 0.025), rings=8, sectors=12)
    # Center faceted glowing ruby cabochon + gold bezel
    m.add_torus(M["brass"], 0.0105, 0.0022, pos=(0.0, 0.0, 0.024), rot=(math.pi * 0.5, 0.0, 0.0), major_seg=20, minor_seg=8)
    m.add_crystal(M["ruby_glow"], 0.0095, 0.011, sides=8, pos=(0.0, 0.0, 0.025), rot=(math.pi * 0.5, 0.0, 0.0))
    return m


# ---------------------------------------------------------------------------
# 2. Living Winter Eco-Diorama Base (eco_diorama_base.glb)
# ---------------------------------------------------------------------------

def build_eco_diorama_base(tex: ProceduralTextureLibrary, M: Dict[str, PBRMaterial]) -> Tuple[PBRMeshBuilder, Tuple[float, float, float]]:
    """
    Sculpted snowy winter woodland terrace (~0.54m wide x 0.44m deep).
    Sits flush at y=0.0. Central recessed dark-walnut & brass landing pad at y=0.018
    for gacha_machine.glb! Returns (builder, lantern_bulb_local_pos).
    """
    m = PBRMeshBuilder("eco_diorama_base", tex)

    # Outer carved dark-walnut diorama tray rim (top tucked at y=0.014 beneath undulating snowdrifts!)
    m.add_lathe(
        M["walnut"],
        [(0.265, 0.000), (0.272, 0.006), (0.268, 0.013), (0.258, 0.016)],
        sectors=48, cap_bottom=True, cap_top=True, uv_scale=(4.0, 1.0),
    )
    m.add_torus(M["brass"], 0.269, 0.0042, pos=(0.0, 0.009, 0.0), major_seg=48, minor_seg=10)

    # Sculpted organic undulating snowdrift terrain disc (higher around back/sides, flat clear pad in center!)
    rings, secs = 18, 48
    verts, uvs, tris = [], [], []
    r_max = 0.260
    for ir in range(rings + 1):
        rf = ir / float(rings)
        rad = rf * r_max
        for isec in range(secs + 1):
            ang = 2.0 * math.pi * (isec / float(secs))
            cx, cz = math.cos(ang) * rad, math.sin(ang) * rad
            # Keep center pad (r < 0.130) flat at y=0.019; rise into scenic snowdrifts around rim (especially back -Z)
            edge_t = max(0.0, (rf - 0.46) / 0.54)
            drift = (
                0.028 * (edge_t ** 1.25) * (0.58 - 0.42 * math.sin(ang))  # taller at back (-Z, sin=-1)
                + 0.009 * edge_t * math.sin(ang * 3.0 + 0.7)
                + 0.005 * edge_t * math.cos(ang * 5.0 - 0.4)
            )
            rim_tuck = 1.0 - max(0.0, (rf - 0.90) / 0.10) * 0.65
            cy = 0.019 + max(0.0, drift) * rim_tuck
            verts.append((cx, cy, cz))
            # Exact 1:1 planar UV [0..1] matching baked contact AO footprints in diorama_snow_ao!
            uvs.append((cx / (2.0 * r_max) + 0.5, cz / (2.0 * r_max) + 0.5))

    v_arr = np.array(verts, dtype=np.float32)
    stride = secs + 1
    for ir in range(rings):
        for isec in range(secs):
            i0 = ir * stride + isec
            i1 = i0 + 1
            i2 = i0 + stride
            i3 = i2 + 1
            # Upward +Y CCW winding: (i1-i0) x (i2-i0) = (+Z) x (+X) = +Y!
            tris.append((i0, i1, i2))
            tris.append((i1, i3, i2))
    f_arr = np.array(tris, dtype=np.uint32)
    # Compute smooth upward vertex normals from terrain faces
    n_arr = np.zeros_like(v_arr)
    p0, p1, p2 = v_arr[f_arr[:, 0]], v_arr[f_arr[:, 1]], v_arr[f_arr[:, 2]]
    fn = np.cross(p1 - p0, p2 - p0)
    np.add.at(n_arr, f_arr[:, 0], fn)
    np.add.at(n_arr, f_arr[:, 1], fn)
    np.add.at(n_arr, f_arr[:, 2], fn)
    n_arr /= np.maximum(np.linalg.norm(n_arr, axis=1, keepdims=True), 1e-8)
    m._emit(M["diorama_snow"], v_arr, n_arr, np.array(uvs, dtype=np.float32), f_arr)

    # Central flat recessed machine plinth (top flush at y = 0.022)
    m.add_cylinder(M["obsidian"], 0.130, 0.128, 0.006, pos=(0.0, 0.019, 0.0), sectors=40, uv_scale=(2.0, 2.0))
    m.add_torus(M["brass"], 0.129, 0.0032, pos=(0.0, 0.022, 0.0), major_seg=40, minor_seg=10)

    # 7 Mossy frosted granite boulders nestled in the snowdrifts
    boulders = [
        ((-0.185, 0.032, -0.085), (0.034, 0.022, 0.028), (0.1, 0.5, 0.15)),
        ((-0.145, 0.028, -0.145), (0.024, 0.018, 0.022), (-0.1, 1.2, 0.05)),
        ((0.175, 0.030, -0.110), (0.032, 0.020, 0.026), (0.08, -0.7, -0.1)),
        ((0.205, 0.025, 0.025), (0.022, 0.015, 0.020), (0.05, 0.9, 0.0)),
        ((-0.210, 0.024, 0.040), (0.020, 0.014, 0.018), (-0.1, 0.3, 0.1)),
        ((0.135, 0.022, 0.155), (0.022, 0.013, 0.017), (0.0, 0.4, 0.0)),
        ((0.035, 0.035, -0.195), (0.038, 0.024, 0.026), (0.12, 0.2, -0.08)),
    ]
    for bpos, bsc, brot in boulders:
        m.add_sphere(M["stone"], 1.0, pos=bpos, rot=brot, scale=bsc, rings=10, sectors=14)
        # Small snow cap perched on upper side of rock
        m.add_sphere(M["diorama_snow_cap"], 1.0, pos=(bpos[0], bpos[1] + bsc[1] * 0.55, bpos[2]), scale=(bsc[0] * 0.78, bsc[1] * 0.38, bsc[2] * 0.78), rings=7, sectors=12)

    # 4 Realistic Layered Frosted Pine Trees (botanical pine_frond_mask!) framing the backdrop
    pine_specs = [
        ((-0.168, 0.036, -0.132), 0.165, 0.056, 6, 101),
        ((0.162, 0.036, -0.138), 0.150, 0.052, 6, 202),
        ((-0.205, 0.030, -0.035), 0.112, 0.040, 5, 303),
        ((0.198, 0.030, -0.042), 0.105, 0.038, 5, 404),
    ]
    for ppos, ph, prad, ptiers, pseed in pine_specs:
        tips = m.add_realistic_pine_tree(M["bark"], M["pine_frond"], pos=ppos, height=ph, base_radius=prad, tiers=ptiers, seed=pseed)
        # Sprinkle warm fairy-light pinpoints on the 2 hero backdrop pines!
        if ph > 0.14:
            for idx_t in range(0, len(tips), 5):
                m.add_sphere(M["fairy_warm"], 0.0026, pos=tips[idx_t], rings=5, sectors=8)

    # Warm Glowing Wrought-Iron Victorian Snow Lantern (front-left scenic focal point!)
    lantern_bulb = m.add_victorian_lantern(M["iron"], M["lantern_amber"], M["diorama_snow_cap"], pos=(-0.176, 0.022, 0.098), scale=1.08)

    # Carved Wooden Post-and-Rail Snow Fence curving along front-right edge
    fence_angles = [math.radians(a) for a in (-8.0, 12.0, 32.0, 52.0)]
    f_r = 0.215
    posts = []
    for ang in fence_angles:
        fx, fz = math.cos(ang) * f_r, math.sin(ang) * f_r
        fy = 0.020
        posts.append((fx, fy, fz))
        m.add_cylinder(M["walnut"], 0.0055, 0.0048, 0.042, pos=(fx, fy + 0.021, fz), sectors=8)
        m.add_sphere(M["diorama_snow_cap"], 0.0062, pos=(fx, fy + 0.042, fz), scale=(1.0, 0.55, 1.0), rings=6, sectors=10)
    for i in range(len(posts) - 1):
        pA, pB = posts[i], posts[i + 1]
        for rail_h in (0.015, 0.030):
            m.add_tube_path(M["walnut"], [(pA[0], pA[1] + rail_h, pA[2]), (pB[0], pB[1] + rail_h, pB[2])], 0.0032, sectors=8)

    # 2 Tiny scenic wrapped holiday parcels tucked beside the lantern (reuse machine lacquer/gold/emerald for fast load)
    m.add_beveled_box(M["crimson_lacquer"], (0.024, 0.022, 0.024), bevel=0.002, pos=(-0.148, 0.031, 0.122), rot=(0.0, 0.38, 0.0))
    m.add_ribbon_bow(M["gold_glow"], M["gold_glow"], pos=(-0.148, 0.042, 0.122), scale=0.45, loops=4)
    m.add_beveled_box(M["emerald_gloss"], (0.019, 0.017, 0.019), bevel=0.002, pos=(-0.175, 0.028, 0.135), rot=(0.0, -0.45, 0.0))
    m.add_ribbon_bow(M["crimson_lacquer"], M["gold_glow"], pos=(-0.175, 0.037, 0.135), scale=0.38, loops=4)

    return m, lantern_bulb


# ---------------------------------------------------------------------------
# 3. True 3D Museum Treasure Display Cabinet (display_cabinet.glb)
# ---------------------------------------------------------------------------

CABINET_SLOTS = [
    # Top Tier: SSR Golden Vault (2 slots)
    {"slot": 0, "tier": "SSR", "figureId": "fig_aurora_tree",   "pos": (-0.150, 0.625, 0.015), "maxHeight": 0.220},
    {"slot": 1, "tier": "SSR", "figureId": "fig_golden_sleigh", "pos": ( 0.150, 0.625, 0.015), "maxHeight": 0.220},
    # Middle Tier: SR Amethyst-Gold Gallery (3 slots)
    {"slot": 2, "tier": "SR",  "figureId": "fig_nutcracker",    "pos": (-0.215, 0.355, 0.015), "maxHeight": 0.220},
    {"slot": 3, "tier": "SR",  "figureId": "fig_reindeer",      "pos": ( 0.000, 0.355, 0.015), "maxHeight": 0.220},
    {"slot": 4, "tier": "SR",  "figureId": "fig_mini_cabin",    "pos": ( 0.215, 0.355, 0.015), "maxHeight": 0.220},
    # Bottom Tier: R Cozy Winter Shelf (3 slots)
    {"slot": 5, "tier": "R",   "figureId": "fig_gingerbread",   "pos": (-0.215, 0.095, 0.015), "maxHeight": 0.215},
    {"slot": 6, "tier": "R",   "figureId": "fig_snowman",       "pos": ( 0.000, 0.095, 0.015), "maxHeight": 0.215},
    {"slot": 7, "tier": "R",   "figureId": "fig_candy_bell",    "pos": ( 0.215, 0.095, 0.015), "maxHeight": 0.215},
]


def build_display_cabinet(tex: ProceduralTextureLibrary, M: Dict[str, PBRMaterial]) -> PBRMeshBuilder:
    """
    True 3-tier dark-walnut, obsidian-slate & brushed-brass collector's museum cabinet
    (0.76m wide x 0.92m tall x 0.25m deep, rests at y=0.0, front open facing +Z).
    """
    m = PBRMeshBuilder("display_cabinet", tex)
    W = 0.74
    H = 0.88
    D = 0.24

    # 4 Carved Brushed-Brass Bun Feet (y = 0.000 .. 0.036)
    for sx in (-W * 0.44, W * 0.44):
        for sz in (-D * 0.38, D * 0.38):
            m.add_lathe(
                M["brass"],
                [(0.018, 0.000), (0.026, 0.012), (0.022, 0.026), (0.028, 0.036)],
                pos=(sx, 0.0, sz), sectors=18, cap_bottom=True, cap_top=True,
            )

    # Heavy Beveled Dark-Walnut Plinth Base (y = 0.034 .. 0.085)
    m.add_beveled_box(M["walnut"], (W + 0.036, 0.026, D + 0.030), bevel=0.005, pos=(0.0, 0.047, 0.0), uv_tile=2.0)
    m.add_beveled_box(M["walnut"], (W + 0.012, 0.028, D + 0.010), bevel=0.004, pos=(0.0, 0.072, 0.0), uv_tile=2.0)
    m.add_beveled_box(M["brass"], (W + 0.022, 0.006, D + 0.018), bevel=0.0015, pos=(0.0, 0.060, 0.0))

    # Obsidian-Slate Recessed Back Panel (z = -D*0.5 + 0.012)
    m.add_beveled_box(M["walnut"], (W, H - 0.08, 0.016), bevel=0.003, pos=(0.0, 0.470, -D * 0.5 + 0.008), uv_tile=2.5)
    m.add_box(M["obsidian"], (W - 0.06, H - 0.12, 0.008), pos=(0.0, 0.470, -D * 0.5 + 0.018), uv_tile=2.5)

    # Left & Right Carved Walnut Pillars + Transparent Crystal Glass Side Viewing Panels!
    for side in (-1.0, 1.0):
        px = side * (W * 0.5 - 0.016)
        # Front & Back vertical walnut stiles
        m.add_beveled_box(M["walnut"], (0.034, H - 0.08, 0.036), bevel=0.004, pos=(px, 0.470, D * 0.5 - 0.018), uv_tile=2.0)
        m.add_beveled_box(M["walnut"], (0.034, H - 0.08, 0.036), bevel=0.004, pos=(px, 0.470, -D * 0.5 + 0.018), uv_tile=2.0)
        # Fluted brushed-brass decorative front column pilaster
        m.add_cylinder(M["brass"], 0.011, 0.011, H - 0.12, pos=(side * (W * 0.5 - 0.002), 0.470, D * 0.5 - 0.004), sectors=16)
        for ry in (0.10, 0.345, 0.615, 0.845):
            m.add_torus(M["engraved_gold"], 0.0135, 0.0032, pos=(side * (W * 0.5 - 0.002), ry, D * 0.5 - 0.004), major_seg=18, minor_seg=8)
        # Side crystal glass window pane (BLEND + Clearcoat + IOR)
        m.add_box(M["cabinet_glass"], (0.004, H - 0.14, D - 0.072), pos=(px, 0.470, 0.0))

    # 3 Horizontal Illuminated Shelves (y=0.085 bottom deck, y=0.345 middle, y=0.615 top) + Crown Roof (y=0.865)
    shelf_specs = [
        (0.085, M["brass"],         M["lantern_amber"], "R"),
        (0.345, M["engraved_gold"], M["aurora_violet"], "SR"),
        (0.615, M["engraved_gold"], M["gold_glow"],     "SSR"),
    ]
    for sy, trim_mat, glow_mat, tier_lbl in shelf_specs:
        # Walnut shelf slab
        m.add_beveled_box(M["walnut"], (W - 0.04, 0.022, D - 0.02), bevel=0.003, pos=(0.0, sy - 0.011, 0.004), uv_tile=2.0)
        # Front brushed-brass molding lip
        m.add_beveled_box(trim_mat, (W - 0.03, 0.012, 0.010), bevel=0.002, pos=(0.0, sy - 0.009, D * 0.5 - 0.006))
        # Recessed overhead glowing LED spotlight strip illuminating the shelf below!
        if sy > 0.10:
            m.add_box(glow_mat, (W - 0.10, 0.005, 0.010), pos=(0.0, sy - 0.023, D * 0.32))
            # 3 discrete miniature brass spotlight pucks
            for lx in (-0.21, 0.0, 0.21):
                m.add_cylinder(M["brass"], 0.012, 0.010, 0.006, pos=(lx, sy - 0.024, 0.030), sectors=14)
                m.add_cylinder(glow_mat, 0.008, 0.008, 0.003, pos=(lx, sy - 0.027, 0.030), sectors=12)

    # Top Crown Cornice + SSR Overhead Golden Vault Spotlight Rail (y = 0.860 .. 0.920)
    m.add_beveled_box(M["walnut"], (W + 0.020, 0.024, D + 0.020), bevel=0.004, pos=(0.0, 0.870, 0.004), uv_tile=2.0)
    m.add_beveled_box(M["walnut"], (W + 0.052, 0.026, D + 0.044), bevel=0.006, pos=(0.0, 0.896, 0.008), uv_tile=2.2)
    m.add_beveled_box(M["engraved_gold"], (W + 0.036, 0.010, D + 0.032), bevel=0.002, pos=(0.0, 0.884, 0.006))
    # SSR Vault warm-gold & aurora LED ceiling rail + twin spotlight pucks
    m.add_box(M["aurora_cyan"], (W - 0.12, 0.005, 0.010), pos=(0.0, 0.857, D * 0.32))
    for lx in (-0.150, 0.150):
        m.add_cylinder(M["engraved_gold"], 0.015, 0.012, 0.007, pos=(lx, 0.855, 0.020), sectors=16)
        m.add_cylinder(M["gold_glow"], 0.011, 0.011, 0.003, pos=(lx, 0.852, 0.020), sectors=14)

    # Crown Medallion Pediment Crest on top center (y = 0.91 .. 0.955)
    m.add_beveled_box(M["walnut"], (0.24, 0.032, 0.036), bevel=0.005, pos=(0.0, 0.920, D * 0.44))
    m.add_beveled_box(M["engraved_gold"], (0.21, 0.022, 0.010), bevel=0.002, pos=(0.0, 0.920, D * 0.50))
    m.add_star3d(M["gold_glow"], 0.022, 0.009, 0.008, points=6, pos=(0.0, 0.922, D * 0.52 + 0.004))

    # Tier-Specific Architectural Dividers & Gold Arches!
    # SSR Golden Vault (Top): Central ornate brass divider + 2 glowing golden vault arches!
    m.add_box(M["cabinet_glass"], (0.005, 0.235, D - 0.055), pos=(0.0, 0.738, 0.005))
    m.add_cylinder(M["engraved_gold"], 0.007, 0.007, 0.240, pos=(0.0, 0.738, D * 0.44), sectors=14)
    for ax in (-0.150, 0.150):
        m.add_torus(M["engraved_gold"], 0.122, 0.0068, pos=(ax, 0.728, D * 0.45), rot=(-math.pi * 0.5, 0.0, 0.0), major_seg=28, minor_seg=10, arc=math.pi)
        m.add_torus(M["aurora_cyan"], 0.114, 0.0030, pos=(ax, 0.728, D * 0.44), rot=(-math.pi * 0.5, 0.0, 0.0), major_seg=24, minor_seg=8, arc=math.pi)

    # SR Amethyst-Gold Gallery (Middle): 2 crystal glass dividers + violet-gold accent bars
    for dx in (-0.108, 0.108):
        m.add_box(M["cabinet_glass"], (0.005, 0.245, D - 0.055), pos=(dx, 0.480, 0.005))
        m.add_cylinder(M["brass"], 0.0045, 0.0045, 0.245, pos=(dx, 0.480, D * 0.45), sectors=12)
    m.add_box(M["aurora_violet"], (W - 0.08, 0.005, 0.005), pos=(0.0, 0.352, -D * 0.5 + 0.025))

    # R Cozy Winter Shelf (Bottom): 2 subtle glass dividers + frosted snow trim accent
    for dx in (-0.108, 0.108):
        m.add_box(M["cabinet_glass"], (0.005, 0.235, D - 0.055), pos=(dx, 0.215, 0.005))
    m.add_box(M["snow"], (W - 0.09, 0.005, 0.008), pos=(0.0, 0.090, D * 0.44))

    # 8 Velvet & Brass Circular Display Risers positioned at EXACT CABINET_SLOTS coordinates!
    # Each riser's top surface is at EXACTLY slot["pos"][1]!
    for slot in CABINET_SLOTS:
        sx, sy, sz = slot["pos"]
        tier = slot["tier"]
        rim_m = M["gold_glow"] if tier == "SSR" else (M["engraved_gold"] if tier == "SR" else M["brass"])
        vel_m = M["obsidian"] if tier == "SSR" else M["velvet_red"]
        rad = 0.064 if tier == "SSR" else 0.056
        # Riser base sits from sy - 0.010 up to sy
        m.add_cylinder(rim_m, rad + 0.004, rad + 0.002, 0.010, pos=(sx, sy - 0.005, sz), sectors=28)
        m.add_cylinder(vel_m, rad - 0.002, rad - 0.002, 0.003, pos=(sx, sy - 0.001, sz), sectors=28)
        if tier == "SSR":
            m.add_torus(M["aurora_cyan"], rad + 0.003, 0.0020, pos=(sx, sy - 0.001, sz), major_seg=28, minor_seg=8)
        elif tier == "SR":
            m.add_torus(M["aurora_violet"], rad + 0.002, 0.0018, pos=(sx, sy - 0.001, sz), major_seg=24, minor_seg=8)

    return m


# ---------------------------------------------------------------------------
# 4. Multi-Part Physical Unboxing Gift & Split-Half Capsule System
# ---------------------------------------------------------------------------

def build_unbox_gift_base(name: str, wrap_mat: PBRMaterial, rib_mat: PBRMaterial, inner_mat: PBRMaterial, tex: ProceduralTextureLibrary, M: Dict[str, PBRMaterial]) -> PBRMeshBuilder:
    """Hollow open-top textured gift box base (0.084m wide, y = 0.000..0.066)."""
    m = PBRMeshBuilder(name, tex)
    W, H, t = 0.084, 0.066, 0.0065
    # Bottom floor slab
    m.add_beveled_box(wrap_mat, (W, t, W), bevel=0.002, pos=(0.0, t * 0.5, 0.0), uv_tile=1.0)
    m.add_box(inner_mat, (W - 2 * t, 0.003, W - 2 * t), pos=(0.0, t + 0.0015, 0.0))
    # 4 outer walls forming genuine hollow interior cavity
    for sz in (-1.0, 1.0):
        m.add_beveled_box(wrap_mat, (W, H, t), bevel=0.002, pos=(0.0, H * 0.5, sz * (W * 0.5 - t * 0.5)), uv_tile=1.0)
        m.add_box(inner_mat, (W - 2 * t, H - t - 0.002, 0.002), pos=(0.0, H * 0.5 + 0.002, sz * (W * 0.5 - t - 0.001)))
    for sx in (-1.0, 1.0):
        m.add_beveled_box(wrap_mat, (t, H, W - 2 * t), bevel=0.002, pos=(sx * (W * 0.5 - t * 0.5), H * 0.5, 0.0), uv_tile=1.0)
        m.add_box(inner_mat, (0.002, H - t - 0.002, W - 2 * t), pos=(sx * (W * 0.5 - t - 0.001), H * 0.5 + 0.002, 0.0))
    # Silk cross ribbons running vertically up all 4 exterior sides
    rw = 0.015
    m.add_beveled_box(rib_mat, (rw, H + 0.001, W + 0.0025), bevel=0.001, pos=(0.0, H * 0.5, 0.0))
    m.add_beveled_box(rib_mat, (W + 0.0025, H + 0.001, rw), bevel=0.001, pos=(0.0, H * 0.5, 0.0))
    # Brushed-brass luxury corner clasps on bottom 4 corners
    for sx in (-1.0, 1.0):
        for sz in (-1.0, 1.0):
            m.add_beveled_box(M["engraved_gold"], (0.012, 0.014, 0.012), bevel=0.002, pos=(sx * (W * 0.5 - 0.003), 0.007, sz * (W * 0.5 - 0.003)))
    return m


def build_unbox_gift_lid(name: str, wrap_mat: PBRMaterial, rib_mat: PBRMaterial, knot_mat: PBRMaterial, tex: ProceduralTextureLibrary, M: Dict[str, PBRMaterial], tier: str) -> PBRMeshBuilder:
    """
    Separate beveled gift box lid + lush sculpted 6-loop silk bow!
    PIVOT ORIGIN (0, 0, 0) is at the exact underside rim of the lid so seating it at
    y = 0.056 over unbox_gift_base_*.glb fits cleanly, and lifting/flipping opens naturally!
    """
    m = PBRMeshBuilder(name, tex)
    W, H = 0.092, 0.020
    # Beveled overhanging lid cap (y = 0.000 .. 0.020)
    m.add_beveled_box(wrap_mat, (W, H, W), bevel=0.0032, pos=(0.0, H * 0.5, 0.0), uv_tile=1.0)
    # Crossed silk ribbons across top & edges of lid
    rw = 0.016
    m.add_beveled_box(rib_mat, (rw, H + 0.0025, W + 0.0025), bevel=0.0012, pos=(0.0, H * 0.5 + 0.0005, 0.0))
    m.add_beveled_box(rib_mat, (W + 0.0025, H + 0.0025, rw), bevel=0.0012, pos=(0.0, H * 0.5 + 0.0005, 0.0))
    # Sculpted 6-loop silk bow + curling ribbon tails on top of lid
    m.add_ribbon_bow(rib_mat, knot_mat, pos=(0.0, H + 0.001, 0.0), scale=1.18, loops=6)
    if tier == "SR":
        # Embossed golden wax-seal medallion & corner gem studs
        for sx in (-1.0, 1.0):
            for sz in (-1.0, 1.0):
                m.add_crystal(M["gold_glow"], 0.005, 0.008, sides=6, pos=(sx * 0.036, H + 0.002, sz * 0.036))
    elif tier == "SSR":
        # Radiant faceted star crest & aurora halo above bow!
        m.add_star3d(M["gold_glow"], 0.020, 0.0085, 0.007, points=5, pos=(0.0, H + 0.034, 0.0))
        m.add_torus(M["aurora_cyan"], 0.022, 0.0018, pos=(0.0, H + 0.034, 0.0), rot=(0.35, 0.0, 0.2), major_seg=24, minor_seg=8)
        for sx in (-1.0, 1.0):
            for sz in (-1.0, 1.0):
                m.add_crystal(M["aurora_cyan"], 0.0055, 0.010, sides=6, pos=(sx * 0.036, H + 0.003, sz * 0.036))
    return m


def build_capsule_bottom(tex: ProceduralTextureLibrary, M: Dict[str, PBRMaterial]) -> PBRMeshBuilder:
    """Lower half of split capsule. PIVOT (0,0,0) at equatorial split seam (y = -0.028 .. 0.0)."""
    m = PBRMeshBuilder("capsule_bottom", tex)
    r = 0.028
    m.add_sphere(M["crimson_lacquer"], r, pos=(0.0, 0.0, 0.0), rings=14, sectors=28, phi_start=math.pi * 0.5, phi_end=math.pi)
    m.add_torus(M["brass"], r * 0.99, 0.0022, pos=(0.0, -0.001, 0.0), major_seg=28, minor_seg=8)
    m.add_cylinder(M["velvet_red"], r * 0.92, r * 0.92, 0.003, pos=(0.0, -0.002, 0.0), sectors=24)
    return m


def build_capsule_top(name: str, dome_mat: PBRMaterial, band_mat: PBRMaterial, tex: ProceduralTextureLibrary, M: Dict[str, PBRMaterial], with_crown: bool = False) -> PBRMeshBuilder:
    """Upper half of split capsule. PIVOT (0,0,0) at equatorial split seam (y = 0.0 .. +0.028)."""
    m = PBRMeshBuilder(name, tex)
    r = 0.028
    m.add_sphere(dome_mat, r, pos=(0.0, 0.0, 0.0), rings=14, sectors=28, phi_start=0.0, phi_end=math.pi * 0.5)
    m.add_torus(band_mat, r * 1.01, 0.0026, pos=(0.0, 0.001, 0.0), major_seg=28, minor_seg=10)
    # Front latch clasp button
    m.add_cylinder(M["engraved_gold"], 0.007, 0.006, 0.004, pos=(0.0, 0.002, r), rot=(math.pi * 0.5, 0.0, 0.0), sectors=16)
    m.add_sphere(M["ruby_glow"] if not with_crown else M["aurora_cyan"], 0.0038, pos=(0.0, 0.002, r + 0.0025), rings=8, sectors=12)
    if with_crown:
        m.add_torus(M["gold_glow"], 0.017, 0.0024, pos=(0.0, r + 0.006, 0.0), major_seg=22, minor_seg=8)
        m.add_star3d(M["gold_glow"], 0.015, 0.0065, 0.005, points=5, pos=(0.0, r + 0.019, 0.0))
    return m


def build_capsule_full(name: str, top_mat: PBRMaterial, bot_mat: PBRMaterial, band_mat: PBRMaterial, tex: ProceduralTextureLibrary, M: Dict[str, PBRMaterial], with_crown: bool = False) -> PBRMeshBuilder:
    """Complete assembled glossy PBR capsule resting cleanly at y = 0.0."""
    m = PBRMeshBuilder(name, tex)
    r = 0.026
    cy = r
    m.add_sphere(top_mat, r, pos=(0.0, cy + 0.0008, 0.0), rings=14, sectors=28, phi_start=0.0, phi_end=math.pi * 0.5)
    m.add_sphere(bot_mat, r, pos=(0.0, cy - 0.0008, 0.0), rings=14, sectors=28, phi_start=math.pi * 0.5, phi_end=math.pi)
    m.add_torus(band_mat, r * 1.01, 0.0028, pos=(0.0, cy, 0.0), major_seg=28, minor_seg=10)
    m.add_cylinder(M["engraved_gold"], 0.0068, 0.006, 0.004, pos=(0.0, cy, r), rot=(math.pi * 0.5, 0.0, 0.0), sectors=14)
    if with_crown:
        m.add_torus(M["gold_glow"], 0.016, 0.0024, pos=(0.0, cy + r + 0.005, 0.0), major_seg=22, minor_seg=8)
        m.add_star3d(M["gold_glow"], 0.014, 0.006, 0.005, points=5, pos=(0.0, cy + r + 0.018, 0.0))
    return m


# ---------------------------------------------------------------------------
# 5. HERO PHOTOREALISTIC CHRISTMAS TREE + 7 UPGRADED PBR COLLECTIBLES
# ---------------------------------------------------------------------------

def build_fig_aurora_tree(tex: ProceduralTextureLibrary, M: Dict[str, PBRMaterial]) -> PBRMeshBuilder:
    """
    SSR HERO: Photorealistic Botanical Layered Frosted Pine Christmas Tree!
    ZERO green cones — built from 6 dense tiers of individually angled 3D curved
    botanical pine boughs (alphaMode=MASK 1024x1024 needle+snow textures & normal maps),
    gnarled bark trunk, 28 glossy metallic baubles, helical glowing fairy lights,
    faceted glowing crystal star topper, carved walnut/brass plinth, and mini gifts!
    """
    m = PBRMeshBuilder("fig_aurora_tree", tex)

    # Luxury carved walnut & brushed-brass museum tree stand + velvet tree skirt
    m.add_lathe(
        M["walnut"],
        [(0.036, 0.000), (0.038, 0.005), (0.034, 0.010)],
        sectors=32, cap_bottom=True, cap_top=True,
    )
    m.add_torus(M["engraved_gold"], 0.036, 0.0024, pos=(0.0, 0.008, 0.0), major_seg=32, minor_seg=8)
    m.add_cylinder(M["velvet_red"], 0.032, 0.028, 0.004, pos=(0.0, 0.011, 0.0), sectors=28)

    # Botanical 6-tier realistic frosted pine tree (height ~0.102m starting at y=0.010)
    tips = m.add_realistic_pine_tree(
        M["bark"], M["pine_frond"],
        pos=(0.0, 0.010, 0.0), height=0.098, base_radius=0.044, tiers=6, seed=1225,
    )

    # Helical copper-gold fairy-light wire wrapping gently around the boughs + 30 glowing LED bulbs!
    wire_pts = []
    for i in range(42):
        t = i / 41.0
        ang = t * 7.2 * math.pi
        r = (1.0 - t * 0.78) * 0.038 + 0.006
        y = 0.026 + t * 0.072
        wire_pts.append((math.cos(ang) * r, y, math.sin(ang) * r))
    m.add_tube_path(M["brass"], wire_pts, 0.0008, sectors=6, cap_ends=False)
    for i in range(0, len(wire_pts), 1):
        if i % 2 == 0:
            bulb_mat = M["fairy_warm"] if i % 6 != 0 else M["aurora_cyan"]
            m.add_sphere(bulb_mat, 0.0020, pos=wire_pts[i], rings=6, sectors=10)

    # 24 Glossy clearcoat metallic baubles hanging from actual bough tips!
    bauble_mats = [M["crimson_lacquer"], M["engraved_gold"], M["aurora_cyan"], M["champagne_pearl"], M["aurora_violet"]]
    for idx, tpos in enumerate(tips):
        if idx % 2 == 0 and idx < 48:
            bmat = bauble_mats[idx % len(bauble_mats)]
            # Hang slightly beneath tip with tiny brass cap
            bx, by, bz = tpos[0] * 0.92, tpos[1] - 0.0025, tpos[2] * 0.92
            if by > 0.018:
                m.add_sphere(bmat, 0.0034, pos=(bx, by, bz), rings=8, sectors=12)
                m.add_cylinder(M["brass"], 0.0012, 0.0012, 0.0020, pos=(bx, by + 0.0036, bz), sectors=8)

    # Radiant faceted golden-crystal star topper + delicate aurora halo (at y = 0.114)
    m.add_cylinder(M["engraved_gold"], 0.0022, 0.0016, 0.009, pos=(0.0, 0.106, 0.0), sectors=10)
    m.add_star3d(M["gold_glow"], 0.013, 0.0055, 0.0048, points=5, pos=(0.0, 0.115, 0.0))
    m.add_torus(M["aurora_cyan"], 0.0155, 0.0014, pos=(0.0, 0.115, 0.0), rot=(0.35, 0.0, 0.25), major_seg=24, minor_seg=8)

    # 3 Miniature luxury presents tucked under the lowest boughs (glossy lacquer/gold/aurora)
    m.add_beveled_box(M["crimson_lacquer"], (0.013, 0.011, 0.013), bevel=0.0015, pos=(-0.016, 0.0175, 0.014), rot=(0.0, 0.45, 0.0))
    m.add_box(M["gold_glow"], (0.0025, 0.012, 0.014), pos=(-0.016, 0.0175, 0.014), rot=(0.0, 0.45, 0.0))
    m.add_beveled_box(M["emerald_gloss"], (0.011, 0.010, 0.011), bevel=0.0015, pos=(0.017, 0.017, 0.012), rot=(0.0, -0.35, 0.0))
    m.add_box(M["gold_glow"], (0.0022, 0.011, 0.012), pos=(0.017, 0.017, 0.012), rot=(0.0, -0.35, 0.0))
    m.add_beveled_box(M["aurora_violet"], (0.010, 0.012, 0.010), bevel=0.0015, pos=(0.002, 0.018, 0.019), rot=(0.0, 0.15, 0.0))
    m.add_box(M["aurora_cyan"], (0.0020, 0.013, 0.011), pos=(0.002, 0.018, 0.019), rot=(0.0, 0.15, 0.0))
    return m


def build_fig_gingerbread(tex: ProceduralTextureLibrary, M: Dict[str, PBRMaterial]) -> PBRMeshBuilder:
    """R Tier: Baked Biscuit-Crust Gingerbread Cookie with Piped Royal Icing, Velvet Santa Hat & Candy Cane."""
    m = PBRMeshBuilder("fig_gingerbread", tex)
    m.add_lathe(M["snow"], [(0.028, 0.000), (0.027, 0.005), (0.024, 0.008)], sectors=28, cap_bottom=True, cap_top=True)
    # Sculpted biscuit legs, torso, arms, head (porous baked gingerbread_crust PBR!)
    for sx in (-1.0, 1.0):
        m.add_sphere(M["gingerbread"], 0.0095, pos=(sx * 0.011, 0.018, 0.0), scale=(0.88, 1.45, 0.62), rot=(0.0, 0.0, sx * -0.14), rings=12, sectors=18)
        m.add_torus(M["icing"], 0.0072, 0.0016, pos=(sx * 0.012, 0.012, 0.0), scale=(1.0, 1.0, 0.72), major_seg=18, minor_seg=8)
    m.add_sphere(M["gingerbread"], 0.020, pos=(0.0, 0.040, 0.0), scale=(1.04, 1.15, 0.54), rings=14, sectors=22)
    for sx in (-1.0, 1.0):
        m.add_sphere(M["gingerbread"], 0.008, pos=(sx * 0.022, 0.045, 0.0), scale=(1.55, 0.78, 0.58), rot=(0.0, 0.0, sx * 0.42), rings=10, sectors=16)
        m.add_torus(M["icing"], 0.0058, 0.0014, pos=(sx * 0.028, 0.048, 0.0), rot=(0.0, 0.0, sx * 1.1), major_seg=14, minor_seg=6)
    m.add_sphere(M["gingerbread"], 0.0175, pos=(0.0, 0.067, 0.0), scale=(1.04, 0.98, 0.58), rings=14, sectors=22)

    # Glossy coal eyes, rosy cheeks, curved piped icing smile, bow tie & gumdrop buttons
    for sx in (-1.0, 1.0):
        m.add_sphere(M["coal"], 0.0026, pos=(sx * 0.0058, 0.070, 0.010), rings=8, sectors=12)
        m.add_sphere(M["icing"], 0.0009, pos=(sx * 0.0052, 0.071, 0.0122), rings=5, sectors=8)  # cute catchlight!
        m.add_sphere(M["candy_pink"], 0.0032, pos=(sx * 0.0095, 0.065, 0.0092), scale=(1.1, 0.8, 0.5), rings=8, sectors=12)
    smile_pts = [(-0.006, 0.063, 0.0102), (-0.0025, 0.0608, 0.0108), (0.0025, 0.0608, 0.0108), (0.006, 0.063, 0.0102)]
    m.add_tube_path(M["icing"], smile_pts, 0.0013, sectors=8)
    m.add_ribbon_bow(M["ribbon_red"], M["gold_glow"], pos=(0.0, 0.052, 0.0105), scale=0.42, loops=4)
    m.add_sphere(M["emerald_gloss"], 0.0036, pos=(0.0, 0.043, 0.0112), rings=8, sectors=12)
    m.add_sphere(M["ruby_glow"], 0.0036, pos=(0.0, 0.033, 0.0112), rings=8, sectors=12)

    # Plush crimson velvet Santa hat with fluffy fur trim & tilted pom-pom
    m.add_torus(M["snow"], 0.0155, 0.0042, pos=(0.002, 0.080, 0.0), rot=(0.0, 0.0, -0.22), major_seg=24, minor_seg=10)
    hat_pts = [(0.002, 0.081, 0.0), (0.006, 0.093, -0.001), (0.013, 0.102, -0.003), (0.019, 0.100, -0.004)]
    m.add_tube_path(M["velvet_red"], hat_pts, [0.0145, 0.010, 0.005, 0.0022], sectors=16)
    m.add_sphere(M["snow"], 0.0052, pos=(0.020, 0.099, -0.004), rings=10, sectors=14)

    # Miniature peppermint candy cane held in right hand!
    cane_pts = [
        (0.028, 0.022, 0.007), (0.028, 0.056, 0.007),
        (0.026, 0.064, 0.007), (0.021, 0.066, 0.007), (0.018, 0.062, 0.007),
    ]
    m.add_tube_path(M["peppermint"], cane_pts, 0.0028, sectors=12, uv_scale=(1.0, 3.0))
    return m


def build_fig_snowman(tex: ProceduralTextureLibrary, M: Dict[str, PBRMaterial]) -> PBRMeshBuilder:
    """R Tier: Crystalline Sparkle Snowman with Knitted Wool Scarf, Bark Twigs & Felt Top Hat."""
    m = PBRMeshBuilder("fig_snowman", tex)
    m.add_lathe(M["ice_pearl"], [(0.029, 0.000), (0.028, 0.005), (0.026, 0.007)], sectors=28, cap_bottom=True, cap_top=True)
    # 3 organic stacked sparkling snowballs (snow_sparkle PBR!)
    m.add_sphere(M["snow"], 0.025, pos=(0.0, 0.026, 0.0), scale=(1.05, 0.90, 1.05), rings=16, sectors=24, uv_scale=(2.0, 2.0))
    m.add_sphere(M["snow"], 0.0185, pos=(0.0, 0.051, 0.0), scale=(1.02, 0.94, 1.02), rings=14, sectors=22, uv_scale=(1.5, 1.5))
    m.add_sphere(M["snow"], 0.0155, pos=(0.0, 0.073, 0.0), rings=14, sectors=22, uv_scale=(1.5, 1.5))

    # Woven knitted crimson-and-gold wool scarf wrapping neck + draped tail (knitted_wool + sheen!)
    m.add_torus(M["knit_wool"], 0.0155, 0.0052, pos=(0.0, 0.060, 0.0), major_seg=26, minor_seg=12, uv_scale=(3.0, 1.0))
    scarf_pts = [(0.009, 0.060, 0.014), (0.013, 0.048, 0.019), (0.016, 0.036, 0.021)]
    m.add_tube_path(M["knit_wool"], scarf_pts, [0.0052, 0.0055, 0.0050], sectors=10, uv_scale=(1.0, 2.0))

    # Sculpted ridged carrot nose, coal eyes, pebble smile & buttons
    m.add_lathe(M["carrot"], [(0.0038, 0.0), (0.0028, 0.007), (0.0008, 0.016)], pos=(0.0, 0.073, 0.0145), rot=(math.pi * 0.5, 0.0, 0.0), sectors=14, cap_bottom=True, cap_top=True)
    for sx in (-1.0, 1.0):
        m.add_sphere(M["coal"], 0.0024, pos=(sx * 0.0055, 0.077, 0.0138), rings=8, sectors=12)
    for i in range(5):
        ang = math.radians(-38.0 + i * 19.0)
        m.add_sphere(M["coal"], 0.0014, pos=(math.sin(ang) * 0.0085, 0.0675 + abs(i - 2) * 0.0008, math.cos(ang) * 0.0148), rings=6, sectors=8)
    for by, bz in ((0.049, 0.0185), (0.037, 0.0225), (0.025, 0.0255)):
        m.add_sphere(M["coal"], 0.0028, pos=(0.0, by, bz), rings=8, sectors=10)

    # Organic bark twig arms with tiny knitted mittens!
    for sx in (-1.0, 1.0):
        arm_pts = [(sx * 0.017, 0.049, 0.0), (sx * 0.028, 0.056, 0.004), (sx * 0.037, 0.065, 0.006)]
        m.add_tube_path(M["bark"], arm_pts, [0.0026, 0.0020, 0.0015], sectors=8)
        m.add_sphere(M["knit_wool"], 0.0052, pos=(sx * 0.039, 0.067, 0.007), scale=(1.1, 0.9, 0.8), rings=8, sectors=12)

    # Brushed felt top hat with crimson silk ribbon, brass buckle & holly berry sprig
    m.add_lathe(
        M["felt_black"],
        [(0.020, 0.000), (0.020, 0.003), (0.013, 0.004), (0.0138, 0.024), (0.000, 0.024)],
        pos=(0.0, 0.085, 0.0), rot=(0.0, 0.0, 0.12), sectors=26, cap_bottom=True,
    )
    m.add_cylinder(M["ribbon_red"], 0.0134, 0.0134, 0.0055, pos=(-0.0008, 0.091, 0.0), rot=(0.0, 0.0, 0.12), sectors=24)
    m.add_beveled_box(M["engraved_gold"], (0.0065, 0.0065, 0.003), bevel=0.0008, pos=(-0.0008, 0.091, 0.0135), rot=(0.0, 0.0, 0.12))
    m.add_sphere(M["ruby_glow"], 0.0024, pos=(0.008, 0.091, 0.011), rings=6, sectors=10)
    return m


def build_fig_candy_bell(tex: ProceduralTextureLibrary, M: Dict[str, PBRMaterial]) -> PBRMeshBuilder:
    """R Tier: Engraved Cast-Brass Holiday Sleigh Bell with Helical Peppermint Candy Cane & Velvet Bow."""
    m = PBRMeshBuilder("fig_candy_bell", tex)
    m.add_lathe(M["walnut"], [(0.029, 0.000), (0.028, 0.005), (0.025, 0.008)], sectors=28, cap_bottom=True, cap_top=True)
    m.add_torus(M["brass"], 0.027, 0.0018, pos=(0.0, 0.006, 0.0), major_seg=28, minor_seg=8)

    # Sculpted curved cast-brass sleigh bell profile (engraved_gold PBR + anisotropy!)
    bell_prof = [
        (0.027, 0.000), (0.024, 0.005), (0.019, 0.016), (0.016, 0.028),
        (0.014, 0.036), (0.009, 0.042), (0.003, 0.045),
    ]
    m.add_lathe(M["engraved_gold"], bell_prof, pos=(-0.006, 0.011, 0.0), rot=(0.0, 0.0, 0.18), sectors=32, cap_bottom=True, cap_top=True, uv_scale=(2.0, 1.5))
    m.add_torus(M["gold_glow"], 0.026, 0.0032, pos=(-0.006, 0.012, 0.0), rot=(0.0, 0.0, 0.18), major_seg=28, minor_seg=10)
    m.add_sphere(M["gold_glow"], 0.0065, pos=(-0.002, 0.012, 0.0), rings=10, sectors=14)  # clapper

    # Smooth helical UV-mapped clearcoat peppermint candy cane curving behind bell!
    pts = []
    for i in range(10):
        pts.append((0.018, 0.010 + i * 0.0062, -0.005))
    for i in range(1, 12):
        ang = math.pi * (i / 11.0)
        pts.append((0.018 - 0.012 * (1.0 - math.cos(ang)), 0.066 + 0.012 * math.sin(ang), -0.005))
    pts.append((-0.006, 0.056, -0.005))
    m.add_tube_path(M["peppermint"], pts, 0.0048, sectors=16, cap_ends=True, uv_scale=(1.0, 4.0))

    # Lush sculpted crimson velvet bow & holly berries perched at bell crown
    m.add_ribbon_bow(M["ribbon_red"], M["engraved_gold"], pos=(-0.012, 0.056, 0.007), scale=0.88, loops=6)
    for sx in (-1.0, 1.0):
        m.add_sphere(M["emerald_gloss"], 0.0075, pos=(-0.012 + sx * 0.011, 0.052, 0.011), scale=(1.5, 0.55, 0.35), rot=(0.2, 0.0, sx * -0.4), rings=8, sectors=12)
    m.add_sphere(M["ruby_glow"], 0.0032, pos=(-0.012, 0.052, 0.015), rings=8, sectors=10)
    return m


def build_fig_nutcracker(tex: ProceduralTextureLibrary, M: Dict[str, PBRMaterial]) -> PBRMeshBuilder:
    """SR Tier: Museum Painted Lacquer & Brass Royal Nutcracker Soldier with Scepter."""
    m = PBRMeshBuilder("fig_nutcracker", tex)
    m.add_lathe(M["walnut"], [(0.028, 0.000), (0.027, 0.006), (0.024, 0.009)], sectors=28, cap_bottom=True, cap_top=True)
    m.add_torus(M["engraved_gold"], 0.026, 0.0020, pos=(0.0, 0.008, 0.0), major_seg=28, minor_seg=8)
    # Polished obsidian boots & white trousers
    for sx in (-0.008, 0.008):
        m.add_cylinder(M["coal"], 0.0062, 0.0058, 0.018, pos=(sx, 0.018, 0.0), sectors=14)
        m.add_torus(M["engraved_gold"], 0.0060, 0.0014, pos=(sx, 0.026, 0.0), major_seg=14, minor_seg=6)
        m.add_cylinder(M["icing"], 0.0056, 0.0060, 0.012, pos=(sx, 0.032, 0.0), sectors=14)
    # Contoured crimson-lacquer royal tunic coat + gold bullion chest frogs + belt
    m.add_lathe(M["crimson_lacquer"], [(0.018, 0.036), (0.016, 0.048), (0.017, 0.064), (0.013, 0.067)], sectors=24, cap_bottom=True, cap_top=True)
    m.add_cylinder(M["coal"], 0.0168, 0.0168, 0.005, pos=(0.0, 0.044, 0.0), sectors=24)
    m.add_beveled_box(M["gold_glow"], (0.009, 0.0075, 0.0045), bevel=0.001, pos=(0.0, 0.044, 0.0165))
    for gy in (0.051, 0.0565, 0.062):
        m.add_beveled_box(M["engraved_gold"], (0.018, 0.0024, 0.0035), bevel=0.0006, pos=(0.0, gy, 0.0162))
        for sx in (-0.009, 0.009):
            m.add_sphere(M["gold_glow"], 0.0018, pos=(sx, gy, 0.0172), rings=6, sectors=8)
    # Ornate fringed gold epaulets & sleeves + royal gilded scepter
    for sx in (-1.0, 1.0):
        m.add_sphere(M["engraved_gold"], 0.0072, pos=(sx * 0.019, 0.064, 0.0), scale=(1.1, 0.75, 0.95), rings=10, sectors=14)
        m.add_cylinder(M["crimson_lacquer"], 0.0048, 0.0054, 0.022, pos=(sx * 0.020, 0.051, 0.0), sectors=14)
        m.add_sphere(M["skin"], 0.0044, pos=(sx * 0.020, 0.039, 0.002), rings=8, sectors=12)
    m.add_cylinder(M["engraved_gold"], 0.0020, 0.0022, 0.056, pos=(0.024, 0.046, 0.007), sectors=12)
    m.add_crystal(M["aurora_cyan"], 0.0052, 0.011, sides=6, pos=(0.024, 0.078, 0.007))
    # Porcelain painted face, glossy eyes, rosy cheeks, sculpted mustache & beard
    m.add_cylinder(M["skin"], 0.0128, 0.0128, 0.019, pos=(0.0, 0.076, 0.0), sectors=22)
    for sx in (-1.0, 1.0):
        m.add_sphere(M["coal"], 0.0022, pos=(sx * 0.0048, 0.079, 0.0122), rings=8, sectors=10)
        m.add_sphere(M["candy_pink"], 0.0024, pos=(sx * 0.0075, 0.075, 0.0112), rings=6, sectors=10)
        m.add_tube_path(M["snow"], [(0.0, 0.073, 0.0135), (sx * 0.006, 0.074, 0.0132), (sx * 0.011, 0.071, 0.0115)], [0.0026, 0.0022, 0.0012], sectors=8)
    m.add_beveled_box(M["snow"], (0.012, 0.010, 0.0045), bevel=0.0015, pos=(0.0, 0.066, 0.012))
    # Tall brushed-felt royal shako with gold braid, ruby crest & feather plume!
    m.add_lathe(M["felt_black"], [(0.014, 0.085), (0.0155, 0.098), (0.0172, 0.111), (0.000, 0.111)], sectors=24, cap_bottom=True)
    m.add_torus(M["engraved_gold"], 0.0148, 0.0024, pos=(0.0, 0.087, 0.0), major_seg=24, minor_seg=8)
    m.add_star3d(M["gold_glow"], 0.0068, 0.0030, 0.0032, points=5, pos=(0.0, 0.098, 0.0165))
    m.add_sphere(M["ruby_glow"], 0.0026, pos=(0.0, 0.098, 0.0185), rings=6, sectors=10)
    return m


def build_fig_reindeer(tex: ProceduralTextureLibrary, M: Dict[str, PBRMaterial]) -> PBRMeshBuilder:
    """SR Tier: Sculptural Velvet-Fur Rudolph Reindeer with Tartan Saddle, Brass Bell & Golden Antlers."""
    m = PBRMeshBuilder("fig_reindeer", tex)
    m.add_lathe(M["snow"], [(0.030, 0.000), (0.029, 0.005), (0.026, 0.008)], sectors=28, cap_bottom=True, cap_top=True)
    # 4 tapered legs with polished hooves
    for lx, lz in ((-0.010, 0.013), (0.010, 0.013), (-0.010, -0.013), (0.010, -0.013)):
        m.add_cylinder(M["coal"], 0.0042, 0.0038, 0.007, pos=(lx, 0.010, lz), sectors=12)
        m.add_cylinder(M["fur"], 0.0038, 0.0048, 0.020, pos=(lx, 0.023, lz), sectors=12)
    # Sculpted fur body + cozy tartan saddle blanket + fluffy tail
    m.add_sphere(M["fur"], 0.0185, pos=(0.0, 0.037, 0.0), scale=(0.88, 0.88, 1.38), rings=14, sectors=22, uv_scale=(2.0, 2.0))
    m.add_sphere(M["wrap_r"], 0.0192, pos=(0.0, 0.039, -0.002), scale=(0.91, 0.86, 0.72), rings=12, sectors=20)
    m.add_sphere(M["snow"], 0.0062, pos=(0.0, 0.043, -0.025), rings=8, sectors=12)
    # Knitted winter collar + engraved brass jingle bell
    m.add_torus(M["knit_wool"], 0.012, 0.0042, pos=(0.0, 0.050, 0.016), rot=(0.35, 0.0, 0.0), major_seg=22, minor_seg=10)
    m.add_sphere(M["gold_glow"], 0.0055, pos=(0.0, 0.045, 0.028), rings=10, sectors=14)
    # Graceful neck, head, warm muzzle & glowing ruby Rudolph nose!
    m.add_cylinder(M["fur"], 0.0092, 0.0078, 0.020, pos=(0.0, 0.056, 0.017), rot=(0.22, 0.0, 0.0), sectors=16)
    m.add_sphere(M["fur"], 0.0145, pos=(0.0, 0.069, 0.020), scale=(0.94, 0.92, 1.18), rings=14, sectors=20)
    m.add_sphere(M["tan"], 0.0092, pos=(0.0, 0.065, 0.033), scale=(1.05, 0.84, 0.92), rings=10, sectors=16)
    m.add_sphere(M["ruby_glow"], 0.0052, pos=(0.0, 0.067, 0.041), rings=10, sectors=16)
    for sx in (-1.0, 1.0):
        m.add_sphere(M["coal"], 0.0025, pos=(sx * 0.0068, 0.073, 0.031), rings=8, sectors=12)
        m.add_sphere(M["icing"], 0.0008, pos=(sx * 0.0062, 0.074, 0.0332), rings=5, sectors=8)
        m.add_sphere(M["fur"], 0.0062, pos=(sx * 0.014, 0.075, 0.016), scale=(1.45, 0.55, 0.65), rot=(0.0, 0.0, sx * -0.35), rings=8, sectors=12)
    # Organically curving branching golden antlers!
    for s in (-1.0, 1.0):
        main_antler = [(s * 0.007, 0.079, 0.018), (s * 0.014, 0.090, 0.016), (s * 0.021, 0.100, 0.014), (s * 0.024, 0.109, 0.012)]
        m.add_tube_path(M["engraved_gold"], main_antler, [0.0026, 0.0022, 0.0018, 0.0010], sectors=10)
        m.add_tube_path(M["gold_glow"], [(s * 0.014, 0.090, 0.016), (s * 0.008, 0.101, 0.021)], [0.0019, 0.0009], sectors=8)
        m.add_tube_path(M["gold_glow"], [(s * 0.019, 0.097, 0.015), (s * 0.028, 0.101, 0.021)], [0.0018, 0.0009], sectors=8)
    return m


def build_fig_mini_cabin(tex: ProceduralTextureLibrary, M: Dict[str, PBRMaterial]) -> PBRMeshBuilder:
    """SR Tier: Architectural Timber-Log Alpine Chalet with Frosted Stone Chimney, Warm Glowing Windows & Mini Pine."""
    m = PBRMeshBuilder("fig_mini_cabin", tex)
    # Sculpted snowy hillside plinth
    m.add_lathe(M["walnut"], [(0.042, 0.000), (0.041, 0.005)], sectors=32, cap_bottom=True, cap_top=True)
    m.add_lathe(M["snow"], [(0.040, 0.004), (0.039, 0.010), (0.036, 0.012)], sectors=32, cap_bottom=True, cap_top=True)

    # Stacked timber-log cabin body (timber_logs PBR!)
    m.add_beveled_box(M["timber"], (0.046, 0.032, 0.038), bevel=0.002, pos=(-0.005, 0.027, 0.0), uv_tile=1.0)
    # Corner interlocking log ends protruding slightly
    for sx in (-1.0, 1.0):
        for sz in (-1.0, 1.0):
            for ly in (0.016, 0.024, 0.032, 0.039):
                m.add_cylinder(M["bark"], 0.0026, 0.0026, 0.008, pos=(-0.005 + sx * 0.024, ly, sz * 0.019), rot=(0.0, 0.0, math.pi * 0.5), sectors=8)

    # Steep A-frame timber + thick scalloped snow-draped roof
    m.add_beveled_box(M["snow"], (0.056, 0.0085, 0.034), bevel=0.0025, pos=(-0.005, 0.052, 0.012), rot=(0.70, 0.0, 0.0))
    m.add_beveled_box(M["snow"], (0.056, 0.0085, 0.034), bevel=0.0025, pos=(-0.005, 0.052, -0.012), rot=(-0.70, 0.0, 0.0))
    m.add_beveled_box(M["crimson_lacquer"], (0.052, 0.006, 0.009), bevel=0.0018, pos=(-0.005, 0.064, 0.0))
    # Crystal icicles hanging along front roof eaves!
    for ix in (-0.025, -0.015, -0.005, 0.005, 0.015):
        m.add_crystal(M["ice_pearl"], 0.0018, 0.009, sides=5, pos=(ix, 0.038, 0.025))

    # Warm glowing leaded-glass mullion windows (warm_window + emissive_strength!) & crimson wreath door
    m.add_beveled_box(M["crimson_lacquer"], (0.012, 0.020, 0.003), bevel=0.0008, pos=(-0.015, 0.021, 0.0195))
    m.add_torus(M["emerald_gloss"], 0.0040, 0.0014, pos=(-0.015, 0.024, 0.0215), rot=(math.pi * 0.5, 0.0, 0.0), major_seg=14, minor_seg=6)
    m.add_box(M["window_warm"], (0.014, 0.013, 0.003), pos=(0.005, 0.027, 0.0195))
    m.add_box(M["window_warm"], (0.014, 0.013, 0.003), pos=(-0.0285, 0.027, 0.0), rot=(0.0, math.pi * 0.5, 0.0))

    # Frosted stone chimney + curling snow-smoke puffs
    m.add_beveled_box(M["stone"], (0.011, 0.026, 0.011), bevel=0.0018, pos=(0.009, 0.062, -0.007))
    m.add_sphere(M["snow"], 0.0065, pos=(0.009, 0.078, -0.007), rings=8, sectors=12)
    m.add_sphere(M["snow"], 0.0050, pos=(0.013, 0.086, -0.006), rings=8, sectors=12)
    m.add_sphere(M["snow"], 0.0038, pos=(0.017, 0.092, -0.005), rings=8, sectors=10)

    # Miniature realistic botanical layered pine tree beside the porch!
    m.add_realistic_pine_tree(M["bark"], M["pine_frond"], pos=(0.026, 0.011, 0.011), height=0.044, base_radius=0.016, tiers=4, seed=77)
    m.add_star3d(M["gold_glow"], 0.005, 0.0022, 0.0022, points=5, pos=(0.026, 0.058, 0.011))
    return m


def build_fig_golden_sleigh(tex: ProceduralTextureLibrary, M: Dict[str, PBRMaterial]) -> PBRMeshBuilder:
    """SSR Tier: Baroque Gilded Santa Sleigh with Sweeping Scrolled Runners, Velvet Seat, Burlap Sack & Lantern."""
    m = PBRMeshBuilder("fig_golden_sleigh", tex)
    # Sweeping S-curved gilded sleigh runners (left & right)
    for sx in (-0.019, 0.019):
        runner_pts = [
            (sx, 0.006, -0.036), (sx, 0.004, -0.012), (sx, 0.004, 0.018),
            (sx, 0.011, 0.034), (sx, 0.024, 0.040), (sx, 0.030, 0.033),
        ]
        m.add_tube_path(M["engraved_gold"], runner_pts, 0.0026, sectors=10)
        for sz in (-0.020, 0.014):
            m.add_cylinder(M["brass"], 0.0018, 0.0018, 0.015, pos=(sx, 0.012, sz), sectors=8)
    # Carved crimson-lacquer hull with gilded trim & quilted velvet cushion
    m.add_beveled_box(M["crimson_lacquer"], (0.040, 0.018, 0.054), bevel=0.0035, pos=(0.0, 0.026, -0.002))
    m.add_beveled_box(M["engraved_gold"], (0.044, 0.005, 0.058), bevel=0.0015, pos=(0.0, 0.036, -0.002))
    m.add_beveled_box(M["velvet_red"], (0.034, 0.009, 0.026), bevel=0.0025, pos=(0.0, 0.036, 0.008))
    # High curved baroque backrest + gold scroll arch + front prow dashboard
    m.add_beveled_box(M["crimson_lacquer"], (0.040, 0.024, 0.007), bevel=0.0025, pos=(0.0, 0.045, -0.028), rot=(-0.22, 0.0, 0.0))
    m.add_torus(M["gold_glow"], 0.020, 0.0030, pos=(0.0, 0.055, -0.030), rot=(-math.pi * 0.5, 0.0, 0.0), major_seg=22, minor_seg=8, arc=math.pi)
    m.add_beveled_box(M["engraved_gold"], (0.040, 0.015, 0.006), bevel=0.002, pos=(0.0, 0.040, 0.026), rot=(0.38, 0.0, 0.0))
    # Overflowing woven burlap gift sack + luxury textured presents + warm prow lantern!
    m.add_sphere(M["burlap"], 0.017, pos=(0.0, 0.046, -0.012), scale=(1.12, 0.96, 0.98), rings=12, sectors=18)
    m.add_beveled_box(M["wrap_r"], (0.015, 0.015, 0.015), bevel=0.0018, pos=(-0.008, 0.048, 0.007), rot=(0.12, 0.35, 0.0))
    m.add_beveled_box(M["wrap_ssr"], (0.014, 0.016, 0.014), bevel=0.0018, pos=(0.009, 0.049, 0.005), rot=(-0.10, -0.40, 0.12))
    m.add_beveled_box(M["wrap_sr"], (0.012, 0.011, 0.012), bevel=0.0015, pos=(0.001, 0.059, 0.001), rot=(0.0, 0.5, 0.0))
    m.add_star3d(M["gold_glow"], 0.010, 0.0042, 0.0035, points=5, pos=(0.0, 0.042, 0.031))
    m.add_sphere(M["lantern_amber"], 0.0052, pos=(0.0, 0.050, 0.031), rings=8, sectors=12)
    return m


def build_display_pedestal(tex: ProceduralTextureLibrary, M: Dict[str, PBRMaterial]) -> PBRMeshBuilder:
    """Luxury Beveled Dark-Walnut & Brushed-Brass Museum Display Plinth."""
    m = PBRMeshBuilder("display_pedestal", tex)
    m.add_lathe(
        M["walnut"],
        [(0.074, 0.000), (0.075, 0.005), (0.068, 0.011), (0.065, 0.016)],
        sectors=40, cap_bottom=True, cap_top=True, uv_scale=(3.0, 1.0),
    )
    m.add_torus(M["engraved_gold"], 0.068, 0.0036, pos=(0.0, 0.015, 0.0), major_seg=36, minor_seg=10)
    m.add_cylinder(M["velvet_red"], 0.062, 0.062, 0.004, pos=(0.0, 0.0165, 0.0), sectors=36)
    m.add_star3d(M["gold_glow"], 0.028, 0.011, 0.0022, points=6, pos=(0.0, 0.0192, 0.0), rot=(math.pi * 0.5, 0.0, 0.0))
    return m


# ---------------------------------------------------------------------------
# 6. V6 Diegetic 3D Christmas UI Carriers (Walnut, Brushed Brass & Holly!)
# ---------------------------------------------------------------------------

def _add_holly_sprig(m: PBRMeshBuilder, M: Dict[str, PBRMaterial], pos: Tuple[float, float, float], scale: float = 1.0) -> None:
    """3D sculpted frosted holly leaves + 3 glossy red berries + tiny golden bell."""
    px, py, pz = pos
    s = scale
    # 3 fanned sculpted glossy holly leaves (angled cleanly outward on bezel corner)
    leaf_specs = [
        ((-0.016 * s,  0.008 * s, 0.0), (0.15, -0.20,  0.55)),
        (( 0.018 * s,  0.010 * s, 0.0), (0.12,  0.22, -0.35)),
        ((-0.006 * s, -0.014 * s, 0.0), (0.18, -0.10,  1.25)),
    ]
    for (lx, ly, lz), lrot in leaf_specs:
        m.add_sphere(M["emerald_gloss"], 0.012 * s, pos=(px + lx, py + ly, pz + lz), rot=lrot, scale=(1.55, 0.58, 0.24), rings=8, sectors=12)
        m.add_cylinder(M["engraved_gold"], 0.0009 * s, 0.0007 * s, 0.022 * s, pos=(px + lx, py + ly, pz + lz + 0.002 * s), rot=(0.0, 0.0, lrot[2] + math.pi * 0.5), sectors=6)
    # 3 glossy crimson holly berries clustered at center
    for bx, by, bz in ((0.0, 0.002 * s, 0.004 * s), (-0.0055 * s, -0.003 * s, 0.0035 * s), (0.0055 * s, -0.003 * s, 0.0035 * s)):
        m.add_sphere(M["ruby_glow"], 0.0046 * s, pos=(px + bx, py + by, pz + bz), rings=8, sectors=12)
    # Tiny golden jingle bell tucked neatly below berries
    m.add_sphere(M["gold_glow"], 0.0062 * s, pos=(px + 0.004 * s, py - 0.013 * s, pz + 0.002 * s), rings=8, sectors=12)
    m.add_torus(M["brass"], 0.0062 * s, 0.0012 * s, pos=(px + 0.004 * s, py - 0.013 * s, pz + 0.002 * s), rot=(math.pi * 0.5, 0.0, 0.0), major_seg=14, minor_seg=6)


def build_holiday_control_pad(tex: ProceduralTextureLibrary, M: Dict[str, PBRMaterial]) -> PBRMeshBuilder:
    """
    V6 3D Christmas Walnut & Brass Control Pad (for bottom 5-button bar).
    - Centered at (0, 0, 0), front screen facing +Z
    - Total outer frame: 0.560m W x 0.145m H x 0.026m D (z = -0.013 .. +0.013)
    - Recessed matte dark-espresso velvet screen plane at EXACT z = +0.0080m
    - Clean unobstructed inner screen opening: 0.490m W x 0.095m H (x in [-0.245, +0.245], y in [-0.0475, +0.0475])
    """
    m = PBRMeshBuilder("holiday_control_pad", tex)
    W, H, D = 0.560, 0.145, 0.026
    SW, SH = 0.490, 0.095

    # Main beveled dark-walnut tablet backing chassis (z = -0.013 .. +0.007)
    m.add_beveled_box(M["walnut"], (W, H, 0.020), bevel=0.0045, pos=(0.0, 0.0, -0.003), uv_tile=2.2)

    # Flat matte recessed espresso-velvet screen panel (front surface at EXACT z = +0.0080m!)
    m.add_box(M["screen_velvet"], (SW + 0.004, SH + 0.004, 0.002), pos=(0.0, 0.0, 0.0070))

    # 4-sided raised dark-walnut bezel frame creating a real 5mm recessed pocket (z = +0.007 .. +0.013)
    bez_h = (H - SH) * 0.5  # 0.025m top & bottom bezel height
    bez_w = (W - SW) * 0.5  # 0.035m left & right bezel width
    m.add_beveled_box(M["walnut"], (W, bez_h, 0.009), bevel=0.0025, pos=(0.0,  (SH + bez_h) * 0.5, 0.0085), uv_tile=2.0)
    m.add_beveled_box(M["walnut"], (W, bez_h, 0.009), bevel=0.0025, pos=(0.0, -(SH + bez_h) * 0.5, 0.0085), uv_tile=2.0)
    m.add_beveled_box(M["walnut"], (bez_w, H, 0.009), bevel=0.0025, pos=( (SW + bez_w) * 0.5, 0.0, 0.0085), uv_tile=1.5)
    m.add_beveled_box(M["walnut"], (bez_w, H, 0.009), bevel=0.0025, pos=(-(SW + bez_w) * 0.5, 0.0, 0.0085), uv_tile=1.5)

    # Delicate brushed-brass inner bevel trim framing the exact 0.490m x 0.095m screen opening
    t_in = 0.0032
    m.add_beveled_box(M["brass"], (SW + t_in * 2, t_in, 0.0055), bevel=0.0008, pos=(0.0,  SH * 0.5 + t_in * 0.5, 0.0108))
    m.add_beveled_box(M["brass"], (SW + t_in * 2, t_in, 0.0055), bevel=0.0008, pos=(0.0, -SH * 0.5 - t_in * 0.5, 0.0108))
    m.add_beveled_box(M["brass"], (t_in, SH + t_in * 2, 0.0055), bevel=0.0008, pos=( SW * 0.5 + t_in * 0.5, 0.0, 0.0108))
    m.add_beveled_box(M["brass"], (t_in, SH + t_in * 2, 0.0055), bevel=0.0008, pos=(-SW * 0.5 - t_in * 0.5, 0.0, 0.0108))

    # Brushed-brass outer rim molding rails hugging top/bottom/side edges
    m.add_beveled_box(M["brass"], (W + 0.004, 0.0055, 0.014), bevel=0.0015, pos=(0.0,  H * 0.5, 0.001))
    m.add_beveled_box(M["brass"], (W + 0.004, 0.0055, 0.014), bevel=0.0015, pos=(0.0, -H * 0.5, 0.001))
    m.add_beveled_box(M["brass"], (0.0055, H + 0.004, 0.014), bevel=0.0015, pos=( W * 0.5, 0.0, 0.001))
    m.add_beveled_box(M["brass"], (0.0055, H + 0.004, 0.014), bevel=0.0015, pos=(-W * 0.5, 0.0, 0.001))

    # 4 Ornate Riveted Brushed-Brass Corner Brackets (strictly outside inner screen!)
    for sx in (-1.0, 1.0):
        for sy in (-1.0, 1.0):
            cx, cy = sx * (W * 0.5 - 0.014), sy * (H * 0.5 - 0.010)
            m.add_beveled_box(M["engraved_gold"], (0.032, 0.022, 0.012), bevel=0.0022, pos=(cx, cy, 0.0082))
            m.add_sphere(M["gold_glow"], 0.0028, pos=(cx - sx * 0.006, cy, 0.0145), rings=6, sectors=10)
            m.add_sphere(M["gold_glow"], 0.0028, pos=(cx + sx * 0.007, cy - sy * 0.003, 0.0145), rings=6, sectors=10)

    # Subtle twin rear brushed-brass easel kickstands (weighted tabletop console silhouette!)
    for sx in (-0.165, 0.165):
        m.add_beveled_box(M["brass"], (0.020, 0.016, 0.008), bevel=0.002, pos=(sx, 0.012, -0.015))
        m.add_tube_path(M["brass"], [(sx, 0.010, -0.016), (sx, -0.028, -0.036), (sx, -0.068, -0.044)], 0.0045, sectors=10)
        m.add_cylinder(M["walnut"], 0.008, 0.007, 0.006, pos=(sx, -0.070, -0.044), sectors=12)

    # Subtle centered brass decorative emblem pin on top & bottom bezel center
    m.add_star3d(M["gold_glow"], 0.0085, 0.0038, 0.0035, points=5, pos=(0.0, H * 0.5 - 0.011, 0.0142))
    m.add_beveled_box(M["engraved_gold"], (0.072, 0.0055, 0.004), bevel=0.001, pos=(0.0, -H * 0.5 + 0.011, 0.0138))

    # Charming 3D Sculpted Holly Sprig + 3 Glossy Red Berries + Tiny Golden Bell on TOP-LEFT corner bezel!
    # Placed at (-0.264, +0.064, +0.014) -> strictly clear of inner screen [-0.245..+0.245, -0.0475..+0.0475]!
    _add_holly_sprig(m, M, pos=(-0.264, 0.064, 0.0145), scale=0.92)
    return m


def build_cabinet_crest_plaque(tex: ProceduralTextureLibrary, M: Dict[str, PBRMaterial]) -> PBRMeshBuilder:
    """
    V6 3D Museum Walnut & Brass Cabinet Crest Plaque (bolted physically onto display_cabinet.glb cornice!).
    - Centered at (0, 0, 0), front recessed face at +Z
    - Total outer frame: 0.500m W x 0.165m H x 0.028m D (z = -0.014 .. +0.014)
    - Recessed deep emerald-slate velvet screen plane at EXACT z = +0.0080m
    - Clean unobstructed inner display area: 0.440m W x 0.115m H (x in [-0.220, +0.220], y in [-0.0575, +0.0575])
    - Two carved walnut & brass mounting feet descend from y = -0.0825m down to EXACT y = -0.1050m!
      (Mount plaque at y = 0.909 + 0.105 = 1.014m on display_cabinet.glb -> ZERO floating gap!)
    """
    m = PBRMeshBuilder("cabinet_crest_plaque", tex)
    W, H, D = 0.500, 0.165, 0.028
    SW, SH = 0.440, 0.115

    # Solid beveled dark-walnut plaque backing (z = -0.014 .. +0.007)
    m.add_beveled_box(M["walnut"], (W, H, 0.021), bevel=0.0045, pos=(0.0, 0.0, -0.0035), uv_tile=2.0)

    # Flat recessed deep emerald-slate velvet display face (front plane at EXACT z = +0.0080m!)
    m.add_box(M["plaque_velvet"], (SW + 0.004, SH + 0.004, 0.002), pos=(0.0, 0.0, 0.0070))

    # 4-sided raised walnut bezel frame (z = +0.007 .. +0.014)
    bez_h = (H - SH) * 0.5  # 0.025m
    bez_w = (W - SW) * 0.5  # 0.030m
    m.add_beveled_box(M["walnut"], (W, bez_h, 0.010), bevel=0.0025, pos=(0.0,  (SH + bez_h) * 0.5, 0.0090), uv_tile=2.0)
    m.add_beveled_box(M["walnut"], (W, bez_h, 0.010), bevel=0.0025, pos=(0.0, -(SH + bez_h) * 0.5, 0.0090), uv_tile=2.0)
    m.add_beveled_box(M["walnut"], (bez_w, H, 0.010), bevel=0.0025, pos=( (SW + bez_w) * 0.5, 0.0, 0.0090), uv_tile=1.5)
    m.add_beveled_box(M["walnut"], (bez_w, H, 0.010), bevel=0.0025, pos=(-(SW + bez_w) * 0.5, 0.0, 0.0090), uv_tile=1.5)

    # Brushed-brass inner fillet framing 0.440m x 0.115m + outer cornice trim
    t_in = 0.0035
    m.add_beveled_box(M["engraved_gold"], (SW + t_in * 2, t_in, 0.006), bevel=0.0009, pos=(0.0,  SH * 0.5 + t_in * 0.5, 0.0115))
    m.add_beveled_box(M["engraved_gold"], (SW + t_in * 2, t_in, 0.006), bevel=0.0009, pos=(0.0, -SH * 0.5 - t_in * 0.5, 0.0115))
    m.add_beveled_box(M["engraved_gold"], (t_in, SH + t_in * 2, 0.006), bevel=0.0009, pos=( SW * 0.5 + t_in * 0.5, 0.0, 0.0115))
    m.add_beveled_box(M["engraved_gold"], (t_in, SH + t_in * 2, 0.006), bevel=0.0009, pos=(-SW * 0.5 - t_in * 0.5, 0.0, 0.0115))
    m.add_beveled_box(M["brass"], (W + 0.012, 0.008, D + 0.004), bevel=0.002, pos=(0.0,  H * 0.5 + 0.002, 0.0))
    m.add_beveled_box(M["brass"], (W + 0.012, 0.008, D + 0.004), bevel=0.002, pos=(0.0, -H * 0.5 - 0.002, 0.0))

    # 4 Brass corner rosettes
    for sx in (-1.0, 1.0):
        for sy in (-1.0, 1.0):
            m.add_beveled_box(M["engraved_gold"], (0.026, 0.022, 0.012), bevel=0.002, pos=(sx * (W * 0.5 - 0.012), sy * (H * 0.5 - 0.010), 0.009))
            m.add_sphere(M["gold_glow"], 0.0030, pos=(sx * (W * 0.5 - 0.012), sy * (H * 0.5 - 0.010), 0.0155), rings=6, sectors=10)

    # Ornate Carved Brass Crown Arch Scrollwork + Golden Star Finial strictly ABOVE top bezel (y = +0.076 .. +0.126, zero screen overlap!)
    m.add_torus(M["engraved_gold"], 0.068, 0.0052, pos=(0.0, H * 0.5 - 0.004, 0.004), rot=(-math.pi * 0.5, 0.0, 0.0), scale=(1.65, 0.42, 1.0), major_seg=28, minor_seg=10, arc=math.pi)
    m.add_cylinder(M["brass"], 0.010, 0.006, 0.016, pos=(0.0, H * 0.5 + 0.012, 0.004), sectors=14)
    m.add_star3d(M["star_crown_glow"], 0.017, 0.0072, 0.0065, points=5, pos=(0.0, H * 0.5 + 0.028, 0.006))
    # Flanking tiny golden holly leaves hugging top arch
    for sx in (-1.0, 1.0):
        m.add_sphere(M["emerald_gloss"], 0.011, pos=(sx * 0.042, H * 0.5 + 0.012, 0.008), rot=(0.0, 0.0, sx * -0.32), scale=(1.7, 0.55, 0.30), rings=7, sectors=12)
        m.add_sphere(M["ruby_glow"], 0.0042, pos=(sx * 0.025, H * 0.5 + 0.011, 0.011), rings=7, sectors=10)

    # TWO STURDY CARVED WALNUT & BRASS MOUNTING FEET (y = -0.0825 down to EXACT y = -0.1050m!)
    # Spaced at x = ±0.175m so they cleanly straddle display_cabinet's central crest medallion & bolt flush onto top cornice!
    for sx in (-0.175, 0.175):
        m.add_beveled_box(M["walnut"], (0.048, 0.018, 0.040), bevel=0.003, pos=(sx, -0.0915, 0.0))
        m.add_beveled_box(M["brass"],  (0.058, 0.007, 0.048), bevel=0.002, pos=(sx, -0.1015, 0.0))
        for rx in (-0.020, 0.020):
            m.add_sphere(M["engraved_gold"], 0.0028, pos=(sx + rx, -0.098, 0.021), rings=6, sectors=8)
    return m


def build_fortune_scroll_frame(tex: ProceduralTextureLibrary, M: Dict[str, PBRMaterial]) -> PBRMeshBuilder:
    """
    V6 3D Gilded Holiday Scroll / Collector Reveal Frame (for unbox fortune banner).
    - Centered at (0, 0, 0), front parchment screen facing +Z
    - Total outer physical dimensions: 0.560m W x 0.160m H x 0.024m D (z = -0.012 .. +0.012)
    - Flat recessed dark-burgundy/walnut velvet parchment screen at EXACT z = +0.0080m
    - Clean unobstructed inner display area: 0.480m W x 0.115m H (x in [-0.240, +0.240], y in [-0.0575, +0.0575])
    - Turned walnut & brushed-brass scroll rollers capping left & right edges at x = ±0.265m + miniature crimson silk bow on top!
    """
    m = PBRMeshBuilder("fortune_scroll_frame", tex)
    W, H, D = 0.560, 0.160, 0.024
    SW, SH = 0.480, 0.115

    # Beveled dark-walnut scroll body backing between the two rollers (width 0.516m, z = -0.010 .. +0.007)
    m.add_beveled_box(M["walnut"], (0.516, H - 0.008, 0.017), bevel=0.0035, pos=(0.0, 0.0, -0.0015), uv_tile=2.0)

    # Flat recessed dark-burgundy parchment velvet screen (front surface at EXACT z = +0.0080m!)
    m.add_box(M["scroll_velvet"], (SW + 0.006, SH + 0.004, 0.002), pos=(0.0, 0.0, 0.0070))

    # Top & bottom gilded walnut + brushed-brass scroll rails (inner clear edge at y = ±0.0575m)
    rail_h = (H - SH) * 0.5  # 0.0225m
    m.add_beveled_box(M["walnut"], (0.514, rail_h, 0.009), bevel=0.0025, pos=(0.0,  (SH + rail_h) * 0.5, 0.0075), uv_tile=2.0)
    m.add_beveled_box(M["walnut"], (0.514, rail_h, 0.009), bevel=0.0025, pos=(0.0, -(SH + rail_h) * 0.5, 0.0075), uv_tile=2.0)
    # Brushed-gold inner scroll fillet + outer gilded molding lips
    t_in = 0.0032
    m.add_beveled_box(M["engraved_gold"], (SW + 0.008, t_in, 0.0055), bevel=0.0008, pos=(0.0,  SH * 0.5 + t_in * 0.5, 0.0102))
    m.add_beveled_box(M["engraved_gold"], (SW + 0.008, t_in, 0.0055), bevel=0.0008, pos=(0.0, -SH * 0.5 - t_in * 0.5, 0.0102))
    m.add_beveled_box(M["brass"], (0.518, 0.005, 0.012), bevel=0.0014, pos=(0.0,  H * 0.5 - 0.002, 0.004))
    m.add_beveled_box(M["brass"], (0.518, 0.005, 0.012), bevel=0.0014, pos=(0.0, -H * 0.5 + 0.002, 0.004))

    # Ornate Turned-Walnut & Brushed-Brass Scroll Rollers capping Left & Right edges (x = ±0.265m, r = 0.012m -> outer W = 0.554..0.560m!)
    for sx in (-1.0, 1.0):
        rx = sx * 0.265
        m.add_cylinder(M["walnut"], 0.0118, 0.0118, H - 0.008, pos=(rx, 0.0, 0.001), sectors=24, uv_scale=(1.5, 2.0))
        # Decorative brass bands wrapping each roller
        for by in (-0.068, -0.044, 0.044, 0.068):
            m.add_torus(M["engraved_gold"], 0.0122, 0.0022, pos=(rx, by, 0.001), major_seg=22, minor_seg=8)
        # Turned brass scroll endcap finials at top & bottom of each roller
        for sy in (-1.0, 1.0):
            m.add_lathe(
                M["engraved_gold"],
                [(0.0125, 0.000), (0.0145, 0.005), (0.009, 0.011), (0.011, 0.017), (0.004, 0.022), (0.001, 0.025)],
                pos=(rx, sy * (H * 0.5 - 0.006), 0.001),
                rot=(0.0, 0.0, 0.0 if sy > 0 else math.pi),
                sectors=20, cap_bottom=True, cap_top=True,
            )

    # Charming miniature crimson silk ribbon bow + golden jewel knot centered cleanly on TOP scroll rail!
    # Placed at (0.0, +0.080, +0.009) -> strictly clear of inner screen [-0.240..+0.240, -0.0575..+0.0575]!
    m.add_ribbon_bow(M["ribbon_red"], M["gold_glow"], pos=(0.0, H * 0.5 - 0.001, 0.008), scale=0.82, loops=6)
    return m


# ---------------------------------------------------------------------------
# 7. V7 Grand Christmas Finale & Hidden SP Assets (VRAM-Safe!)
# ---------------------------------------------------------------------------

def _add_leaping_reindeer(
    m: PBRMeshBuilder,
    M: Dict[str, PBRMaterial],
    pos: Tuple[float, float, float],
    pitch_rad: float,
    is_rudolph: bool,
    scale: float = 1.0,
) -> Tuple[float, float, float]:
    """
    Build a dynamic mid-air leaping reindeer facing +Z with glowing golden antlers!
    Returns harness collar attachment local position for golden reins.
    """
    from pbr_engine import _euler_matrix
    px, py, pz = pos
    R = _euler_matrix((pitch_rad, 0.0, 0.0))
    s = scale

    def tp(lx: float, ly: float, lz: float) -> Tuple[float, float, float]:
        v = R @ np.array([lx * s, ly * s, lz * s], dtype=np.float32)
        return (px + float(v[0]), py + float(v[1]), pz + float(v[2]))

    # Sculpted muscular torso & fluffy snow tail
    m.add_sphere(M["fur"], 0.025 * s, pos=tp(0.0, 0.0, 0.0), rot=(pitch_rad, 0.0, 0.0), scale=(0.82, 0.86, 1.55), rings=10, sectors=16)
    m.add_sphere(M["diorama_snow_cap"], 0.0085 * s, pos=tp(0.0, 0.008, -0.040), rings=6, sectors=10)

    # Dynamic mid-air galloping legs: forelegs tucked forward, hindlegs kicked back!
    for sx in (-0.013, 0.013):
        # Front leaping leg
        f_pts = [tp(sx, -0.010, 0.024), tp(sx, -0.026, 0.044), tp(sx, -0.040, 0.036)]
        m.add_tube_path(M["fur"], f_pts, [0.0055 * s, 0.0044 * s, 0.0036 * s], sectors=8)
        m.add_sphere(M["coal"], 0.0042 * s, pos=f_pts[-1], rings=6, sectors=8)
        # Rear kicking leg
        b_pts = [tp(sx, -0.008, -0.024), tp(sx, -0.024, -0.046), tp(sx, -0.034, -0.064)]
        m.add_tube_path(M["fur"], b_pts, [0.0058 * s, 0.0045 * s, 0.0036 * s], sectors=8)
        m.add_sphere(M["coal"], 0.0042 * s, pos=b_pts[-1], rings=6, sectors=8)

    # Festive harness collar & golden jingle bell
    collar_p = tp(0.0, 0.014, 0.028)
    m.add_torus(M["crimson_lacquer"] if is_rudolph else M["emerald_gloss"], 0.018 * s, 0.0052 * s, pos=collar_p, rot=(pitch_rad + 0.55, 0.0, 0.0), major_seg=18, minor_seg=8)
    m.add_sphere(M["star_crown_glow"], 0.0072 * s, pos=tp(0.0, 0.004, 0.044), rings=8, sectors=10)

    # Proud arched neck, head, warm muzzle & Rudolph's glowing ruby nose!
    neck_pts = [tp(0.0, 0.010, 0.024), tp(0.0, 0.032, 0.038), tp(0.0, 0.048, 0.046)]
    m.add_tube_path(M["fur"], neck_pts, [0.0135 * s, 0.0115 * s, 0.010 * s], sectors=10)
    m.add_sphere(M["fur"], 0.0175 * s, pos=tp(0.0, 0.052, 0.052), rot=(pitch_rad, 0.0, 0.0), scale=(0.90, 0.90, 1.25), rings=10, sectors=16)
    m.add_sphere(M["tan"], 0.0115 * s, pos=tp(0.0, 0.047, 0.070), scale=(1.02, 0.84, 0.92), rings=8, sectors=12)
    if is_rudolph:
        m.add_sphere(M["ruby_glow"], 0.0072 * s, pos=tp(0.0, 0.050, 0.081), rings=8, sectors=12)
    else:
        m.add_sphere(M["coal"], 0.0048 * s, pos=tp(0.0, 0.050, 0.080), rings=6, sectors=10)

    # Ears & bright eyes
    for sx in (-1.0, 1.0):
        m.add_sphere(M["coal"], 0.0028 * s, pos=tp(sx * 0.009, 0.057, 0.064), rings=6, sectors=8)
        m.add_sphere(M["fur"], 0.0075 * s, pos=tp(sx * 0.017, 0.060, 0.046), rot=(0.0, 0.0, sx * -0.45), scale=(1.45, 0.55, 0.60), rings=6, sectors=8)

    # Radiant Glowing Branching Golden Antlers (high readability from below!)
    for side in (-1.0, 1.0):
        ant = [tp(side * 0.008, 0.065, 0.048), tp(side * 0.018, 0.082, 0.044), tp(side * 0.028, 0.098, 0.038), tp(side * 0.032, 0.112, 0.034)]
        m.add_tube_path(M["star_crown_glow"], ant, [0.0032 * s, 0.0028 * s, 0.0022 * s, 0.0012 * s], sectors=8)
        m.add_tube_path(M["gold_glow"], [ant[1], tp(side * 0.011, 0.096, 0.056)], [0.0024 * s, 0.0010 * s], sectors=6)
        m.add_tube_path(M["gold_glow"], [ant[2], tp(side * 0.038, 0.104, 0.050)], [0.0022 * s, 0.0010 * s], sectors=6)

    return collar_p


def build_flying_santa_sleigh(tex: ProceduralTextureLibrary, M: Dict[str, PBRMaterial]) -> PBRMeshBuilder:
    """
    V7 GRAND FINALE HERO: Magical Santa Claus riding an ornate crimson-and-gold sleigh
    pulled by TWO leaping glowing-antler reindeer!
    - Facing strictly +Z, centered at (0, 0, 0) at sleigh center
    - Total length ~0.68m (z = -0.20 .. +0.47), strong glowing underside readability for y ≈ 2.0m ceiling flight!
    - Tail magic-dust particle trail anchor: (0.0, -0.015, -0.200)
    """
    m = PBRMeshBuilder("flying_santa_sleigh", tex)

    # 1. Sweeping Baroque S-Curved Brushed-Gold Runners (bright & visible from below!)
    for side in (-1.0, 1.0):
        rx = side * 0.066
        runner_pts = [
            (rx, -0.048, -0.170), (rx, -0.052, -0.075), (rx, -0.052, 0.055),
            (rx, -0.038,  0.118), (rx,  0.004,  0.148), (rx,  0.024, 0.132),
            (rx,  0.016,  0.114),
        ]
        m.add_tube_path(M["engraved_gold"], runner_pts, 0.0072, sectors=10)
        # Subtle glowing gold underside runner edge so ceiling silhouette pops dramatically!
        m.add_tube_path(M["star_crown_glow"], [(rx, -0.056, -0.150), (rx, -0.056, 0.060)], 0.0032, sectors=6)
        for sz in (-0.110, -0.010, 0.068):
            m.add_cylinder(M["brass"], 0.0048, 0.0052, 0.044, pos=(rx, -0.028, sz), sectors=8)

    # 2. Ornate Beveled Crimson-Lacquer & Engraved-Gold Sleigh Hull (centered around 0,0,0)
    m.add_beveled_box(M["crimson_lacquer"], (0.128, 0.022, 0.215), bevel=0.005, pos=(0.0, -0.008, -0.025))
    m.add_beveled_box(M["engraved_gold"],   (0.136, 0.007, 0.222), bevel=0.002, pos=(0.0, -0.018, -0.025))  # gilded belly trim!
    for side in (-1.0, 1.0):
        m.add_beveled_box(M["crimson_lacquer"], (0.016, 0.056, 0.205), bevel=0.004, pos=(side * 0.064, 0.022, -0.025), rot=(0.0, 0.0, -side * 0.18))
        m.add_beveled_box(M["engraved_gold"],   (0.019, 0.010, 0.214), bevel=0.002, pos=(side * 0.069, 0.050, -0.025), rot=(0.0, 0.0, -side * 0.18))
    # Curved prow dashboard + golden crest star + high scrolled backrest
    m.add_beveled_box(M["crimson_lacquer"], (0.132, 0.064, 0.018), bevel=0.004, pos=(0.0, 0.026, 0.088), rot=(0.48, 0.0, 0.0))
    m.add_cylinder(M["engraved_gold"], 0.009, 0.009, 0.142, pos=(0.0, 0.056, 0.104), rot=(0.0, 0.0, math.pi * 0.5), sectors=12)
    m.add_star3d(M["star_crown_glow"], 0.026, 0.011, 0.009, points=5, pos=(0.0, 0.032, 0.106), rot=(0.48, 0.0, 0.0))
    m.add_beveled_box(M["crimson_lacquer"], (0.134, 0.088, 0.018), bevel=0.004, pos=(0.0, 0.044, -0.138), rot=(-0.28, 0.0, 0.0))
    m.add_torus(M["star_crown_glow"], 0.064, 0.007, pos=(0.0, 0.080, -0.150), rot=(-math.pi * 0.5 - 0.24, 0.0, 0.0), major_seg=20, minor_seg=8, arc=math.pi)

    # Twin Warm Glowing Brass Bow Lanterns (highly visible from below!)
    for side in (-1.0, 1.0):
        lx, ly, lz = side * 0.076, 0.038, 0.108
        m.add_cylinder(M["brass"], 0.010, 0.013, 0.006, pos=(lx, ly - 0.013, lz), sectors=8)
        m.add_sphere(M["lantern_amber"], 0.0145, pos=(lx, ly, lz), rings=8, sectors=12)
        m.add_cylinder(M["brass"], 0.014, 0.004, 0.010, pos=(lx, ly + 0.014, lz), sectors=8)

    # 3. Overflowing Woven Burlap Gift Sack + Festive Presents in Back (z = -0.095)
    m.add_sphere(M["burlap"], 0.056, pos=(0.0, 0.056, -0.086), scale=(1.12, 0.96, 0.92), rings=10, sectors=16)
    m.add_torus(M["ribbon_red"], 0.024, 0.0045, pos=(0.0, 0.104, -0.090), major_seg=14, minor_seg=6)
    m.add_beveled_box(M["emerald_gloss"],  (0.030, 0.030, 0.030), bevel=0.003, pos=(-0.032, 0.092, -0.064), rot=(0.2, 0.4, 0.1))
    m.add_beveled_box(M["star_crown_glow"], (0.026, 0.026, 0.026), bevel=0.003, pos=( 0.034, 0.090, -0.066), rot=(-0.15, -0.3, 0.2))
    m.add_beveled_box(M["aurora_cyan"],    (0.024, 0.028, 0.024), bevel=0.003, pos=( 0.004, 0.104, -0.072), rot=(0.1, 0.5, -0.1))

    # 4. Jolly Waving Santa Claus Seated in Sleigh (z = +0.008)!
    # Red velvet torso + white fur coat hem + black belt & golden buckle
    m.add_sphere(M["velvet_red"], 0.044, pos=(0.0, 0.056, 0.006), scale=(1.05, 1.15, 0.92), rings=10, sectors=16)
    m.add_torus(M["diorama_snow_cap"], 0.036, 0.009, pos=(0.0, 0.096, 0.008), major_seg=16, minor_seg=8)
    m.add_cylinder(M["coal"], 0.045, 0.045, 0.011, pos=(0.0, 0.048, 0.006), sectors=16)
    m.add_beveled_box(M["star_crown_glow"], (0.018, 0.016, 0.008), bevel=0.002, pos=(0.0, 0.048, 0.048))
    # Santa head, rosy cheeks, fluffy white beard & tilted red velvet hat!
    m.add_sphere(M["skin"], 0.027, pos=(0.0, 0.122, 0.012), rings=10, sectors=16)
    m.add_sphere(M["diorama_snow_cap"], 0.028, pos=(0.0, 0.104, 0.024), scale=(1.05, 1.05, 0.78), rings=9, sectors=14)
    for sx in (-1.0, 1.0):
        m.add_sphere(M["coal"], 0.0034, pos=(sx * 0.009, 0.127, 0.036), rings=6, sectors=8)
        m.add_sphere(M["candy_pink"], 0.0052, pos=(sx * 0.014, 0.121, 0.033), rings=6, sectors=8)
    m.add_torus(M["diorama_snow_cap"], 0.025, 0.0075, pos=(0.0, 0.142, 0.010), rot=(-0.15, 0.0, -0.18), major_seg=18, minor_seg=8)
    hat_pts = [(0.0, 0.145, 0.008), (0.008, 0.168, -0.002), (0.022, 0.180, -0.016), (0.034, 0.172, -0.026)]
    m.add_tube_path(M["velvet_red"], hat_pts, [0.024, 0.016, 0.008, 0.003], sectors=10)
    m.add_sphere(M["diorama_snow_cap"], 0.0095, pos=(0.036, 0.170, -0.028), rings=7, sectors=10)
    # Left arm holding reins + Right arm waving joyfully overhead!
    m.add_tube_path(M["velvet_red"], [(-0.036, 0.082, 0.006), (-0.048, 0.068, 0.036), (-0.034, 0.062, 0.056)], [0.013, 0.011, 0.009], sectors=8)
    m.add_sphere(M["diorama_snow_cap"], 0.0105, pos=(-0.034, 0.062, 0.058), rings=6, sectors=8)
    m.add_tube_path(M["velvet_red"], [( 0.036, 0.084, 0.006), ( 0.064, 0.114, 0.014), ( 0.072, 0.148, 0.020)], [0.013, 0.011, 0.009], sectors=8)
    m.add_sphere(M["diorama_snow_cap"], 0.0115, pos=( 0.072, 0.152, 0.021), rings=7, sectors=10)

    # 5. TWO Leaping Glowing-Antler Reindeer Pulling Ahead (+Z)!
    collar_l = _add_leaping_reindeer(m, M, pos=(-0.068, 0.016, 0.325), pitch_rad=-0.22, is_rudolph=True,  scale=1.18)
    collar_r = _add_leaping_reindeer(m, M, pos=( 0.068, 0.002, 0.285), pitch_rad=-0.16, is_rudolph=False, scale=1.15)

    # 6. Graceful Curved Golden Harness Reins & Sleigh Trace Shafts!
    hand_l = (-0.034, 0.062, 0.058)
    for collar_p, mid_x in ((collar_l, -0.054), (collar_r, 0.048)):
        rein_pts = [
            hand_l,
            (mid_x * 0.7, 0.048, 0.125),
            (mid_x,       0.026, 0.215),
            collar_p,
        ]
        m.add_tube_path(M["star_crown_glow"], rein_pts, 0.0028, sectors=6)
    # Lower trace straps connecting prow runners to reindeer flanks
    m.add_tube_path(M["engraved_gold"], [(-0.066, 0.008, 0.132), (-0.068, -0.008, 0.225), (-0.068, 0.010, 0.305)], 0.0032, sectors=6)
    m.add_tube_path(M["engraved_gold"], [( 0.066, 0.008, 0.132), ( 0.068, -0.012, 0.205), ( 0.068, -0.002, 0.268)], 0.0032, sectors=6)
    return m


def build_sp_golden_halo(tex: ProceduralTextureLibrary, M: Dict[str, PBRMaterial]) -> PBRMeshBuilder:
    """
    V7 Hidden-Edition (SP / SSR+) Dazzling Starlight Aura Ring + Floating Crown Gems!
    - Origin (0, 0, 0) at base y = 0.0, outer radius ~0.056m, height y = 0.004 .. 0.116m
    - Lightweight (~1,800 tris, < 0.2 MB, ZERO heavy bitmaps -> near-zero VRAM impact!)
    """
    m = PBRMeshBuilder("sp_golden_halo", tex)
    # Subtle glowing golden-aurora + brushed-brass ground resonance ring (y = 0.005)
    m.add_torus(M["brass"],           0.050, 0.0020, pos=(0.0, 0.003, 0.0), major_seg=28, minor_seg=6)
    m.add_torus(M["star_crown_glow"], 0.052, 0.0022, pos=(0.0, 0.005, 0.0), major_seg=28, minor_seg=6)
    m.add_torus(M["aurora_cyan"],     0.056, 0.0014, pos=(0.0, 0.004, 0.0), major_seg=28, minor_seg=6)

    # Twin interwoven tilted golden & aurora starlight aura rings encircling the figure (y = 0.064)
    m.add_torus(M["star_crown_glow"], 0.055, 0.0024, pos=(0.0, 0.064, 0.0), rot=(0.28, 0.0,  0.18), major_seg=32, minor_seg=8)
    m.add_torus(M["aurora_cyan"],     0.053, 0.0016, pos=(0.0, 0.066, 0.0), rot=(-0.24, 0.6, -0.22), major_seg=28, minor_seg=6)

    # 6 Tiny Faceted Floating Crystal Stars & Crown Gems orbiting y = 0.042 .. 0.112m!
    for i in range(6):
        ang = 2.0 * math.pi * i / 6.0
        r = 0.055 if i % 2 == 0 else 0.048
        y = 0.044 + (i % 3) * 0.026 + (0.010 if i % 2 == 1 else 0.0)
        sx, sz = math.cos(ang) * r, math.sin(ang) * r
        if i % 2 == 0:
            m.add_star3d(M["star_crown_glow"], 0.0085, 0.0038, 0.0032, points=5, pos=(sx, y, sz), rot=(0.15, -ang, 0.0))
        else:
            m.add_crystal(M["aurora_cyan"], 0.0048, 0.013, sides=6, pos=(sx, y, sz), rot=(0.1, ang, 0.15))

    # Radiant miniature SP Crown Star Arc hovering delicately at y = 0.110m!
    m.add_torus(M["star_crown_glow"], 0.022, 0.0018, pos=(0.0, 0.110, 0.0), major_seg=24, minor_seg=6)
    for k in range(3):
        ang = math.radians(-45.0 + k * 45.0)
        m.add_crystal(M["gold_glow"], 0.0036, 0.009, sides=4, pos=(math.sin(ang) * 0.022, 0.115, math.cos(ang) * 0.022))
    return m


# ---------------------------------------------------------------------------
# Batch Export & Mirror into Android Assets + Manifest Metadata
# ---------------------------------------------------------------------------

def main() -> None:
    script_dir = os.path.dirname(os.path.abspath(__file__))
    project_root = os.path.dirname(script_dir)
    src_models_dir = os.path.join(script_dir, "models")
    app_models_dir = os.path.join(project_root, "app", "app", "src", "main", "assets", "models")
    src_env_path = os.path.join(script_dir, "envmaps", "holiday_studio.hdr")
    app_env_path = os.path.join(project_root, "app", "app", "src", "main", "assets", "envmaps", "holiday_studio.hdr")
    os.makedirs(src_models_dir, exist_ok=True)
    os.makedirs(app_models_dir, exist_ok=True)
    os.makedirs(os.path.dirname(app_env_path), exist_ok=True)

    # Refresh HDR studio envmap
    generate_holiday_hdr(src_env_path)
    shutil.copy2(src_env_path, app_env_path)

    tex = ProceduralTextureLibrary()
    M = make_materials()

    diorama_builder, lantern_bulb = build_eco_diorama_base(tex, M)

    import sys
    only_diorama = "--only-diorama" in sys.argv
    v5_update = "--v5-update" in sys.argv
    v6_carriers = "--v6-carriers" in sys.argv
    v7_finale = "--v7-finale" in sys.argv
    if only_diorama:
        src_path = os.path.join(src_models_dir, "eco_diorama_base.glb")
        app_path = os.path.join(app_models_dir, "eco_diorama_base.glb")
        tris, nbytes, bounds = diorama_builder.export_glb(src_path, max_tex_size=1024)
        shutil.copy2(src_path, app_path)
        print(f"=== Santa Gacha Desk V4.2: Updated ONLY eco_diorama_base.glb ===")
        print(f"  [OK] eco_diorama_base.glb | {tris:6,d} tris | {nbytes / (1024 * 1024):5.2f} MB | y=[{bounds['min'][1]:+.3f}, {bounds['max'][1]:+.3f}]")
        return

    if v7_finale:
        v7_targets = [
            ("flying_santa_sleigh.glb", build_flying_santa_sleigh(tex, M), 256, 256),
            ("sp_golden_halo.glb",      build_sp_golden_halo(tex, M),      128, 128),
        ]
        manifest_path = os.path.join(script_dir, "v3_asset_manifest.json")
        manifest_data = {}
        if os.path.exists(manifest_path):
            with open(manifest_path, "r", encoding="utf-8") as mf:
                manifest_data = json.load(mf)
        manifest_data["v7GrandFinale"] = {
            "flying_santa_sleigh.glb": {
                "forwardAxis": "+Z",
                "origin": "sleigh_center_0_0_0",
                "tailTrailAnchorLocal": [0.0, -0.015, -0.200],
                "bowLanternsLocal": [[-0.076, 0.038, 0.108], [0.076, 0.038, 0.108]],
            },
            "sp_golden_halo.glb": {
                "origin": "figure_base_0_0_0",
                "radius": 0.056,
            },
            "audio": [
                "audio/bgm_finale_anthem.wav",
                "audio/sfx_finale_fanfare.wav",
                "audio/sfx_resonance_chime.wav",
            ],
        }
        manifest_data.setdefault("models", {})
        print("=== Santa Gacha Desk V7: Generating Flying Santa Sleigh & Hidden SP Golden Halo ===")
        for fname, bld, a_cap, x_cap in v7_targets:
            sp = os.path.join(src_models_dir, fname)
            ap = os.path.join(app_models_dir, fname)
            tris, nbytes, bounds = bld.export_glb(sp, max_tex_size=a_cap, max_aux_size=x_cap)
            shutil.copy2(sp, ap)
            manifest_data["models"][fname] = {"tris": tris, "bytes": nbytes, "bounds": bounds}
            print(f"  [OK] {fname:<26s} | {tris:6,d} tris | {nbytes / (1024 * 1024):5.2f} MB | x=[{bounds['min'][0]:+.3f},{bounds['max'][0]:+.3f}] y=[{bounds['min'][1]:+.3f},{bounds['max'][1]:+.3f}] z=[{bounds['min'][2]:+.3f},{bounds['max'][2]:+.3f}]")
        with open(manifest_path, "w", encoding="utf-8") as mf:
            json.dump(manifest_data, mf, indent=2)
        return

    if v6_carriers:
        v6_targets = [
            ("holiday_control_pad.glb", build_holiday_control_pad(tex, M), 1024),
            ("cabinet_crest_plaque.glb", build_cabinet_crest_plaque(tex, M), 1024),
            ("fortune_scroll_frame.glb", build_fortune_scroll_frame(tex, M), 1024),
        ]
        manifest_path = os.path.join(script_dir, "v3_asset_manifest.json")
        manifest_data = {}
        if os.path.exists(manifest_path):
            with open(manifest_path, "r", encoding="utf-8") as mf:
                manifest_data = json.load(mf)
        manifest_data["v6DiegeticCarriers"] = {
            "holiday_control_pad.glb": {
                "outerDimsMeters": [0.560, 0.145, 0.026],
                "innerScreenMeters": [0.490, 0.095],
                "screenFrontZ": 0.0080,
                "recommendedComposePanelZ": 0.0120,
            },
            "cabinet_crest_plaque.glb": {
                "outerDimsMeters": [0.500, 0.165, 0.028],
                "innerScreenMeters": [0.440, 0.115],
                "screenFrontZ": 0.0080,
                "recommendedComposePanelZ": 0.0120,
                "feetBottomY": -0.1050,
                "cabinetCorniceTopY": 0.9090,
                "recommendedMountOnCabinetY": 1.0120,
            },
            "fortune_scroll_frame.glb": {
                "outerDimsMeters": [0.560, 0.160, 0.024],
                "innerScreenMeters": [0.480, 0.115],
                "screenFrontZ": 0.0080,
                "recommendedComposePanelZ": 0.0120,
            },
        }
        manifest_data.setdefault("models", {})
        print("=== Santa Gacha Desk V6: Generating 3 Diegetic 3D Christmas UI Carriers ===")
        for fname, bld, cap in v6_targets:
            sp = os.path.join(src_models_dir, fname)
            ap = os.path.join(app_models_dir, fname)
            tris, nbytes, bounds = bld.export_glb(sp, max_tex_size=cap)
            shutil.copy2(sp, ap)
            manifest_data["models"][fname] = {"tris": tris, "bytes": nbytes, "bounds": bounds}
            print(f"  [OK] {fname:<26s} | {tris:6,d} tris | {nbytes / (1024 * 1024):5.2f} MB | x=[{bounds['min'][0]:+.3f},{bounds['max'][0]:+.3f}] y=[{bounds['min'][1]:+.3f},{bounds['max'][1]:+.3f}] z=[{bounds['min'][2]:+.3f},{bounds['max'][2]:+.3f}]")
        with open(manifest_path, "w", encoding="utf-8") as mf:
            json.dump(manifest_data, mf, indent=2)
        return

    if v5_update:
        v5_targets = [
            ("eco_diorama_base.glb", diorama_builder, 1024),
            ("gacha_machine.glb", build_gacha_machine(tex, M), 1024),
            ("dome_capsules_a.glb", build_dome_capsules_a(tex, M), 512),
            ("dome_capsules_b.glb", build_dome_capsules_b(tex, M), 512),
        ]
        manifest_path = os.path.join(script_dir, "v3_asset_manifest.json")
        manifest_data = {}
        if os.path.exists(manifest_path):
            with open(manifest_path, "r", encoding="utf-8") as mf:
                manifest_data = json.load(mf)
        manifest_data["gachaDomeCenterLocal"] = list(DOME_CENTER_LOCAL)
        manifest_data["gachaStarCrownLocal"] = [0.0, 0.388, 0.0]
        manifest_data.setdefault("models", {})
        print("=== Santa Gacha Desk V5: Updating Snow Diorama + Split Tumbling Dome Capsules ===")
        for fname, bld, cap in v5_targets:
            sp = os.path.join(src_models_dir, fname)
            ap = os.path.join(app_models_dir, fname)
            tris, nbytes, bounds = bld.export_glb(sp, max_tex_size=cap)
            shutil.copy2(sp, ap)
            manifest_data["models"][fname] = {"tris": tris, "bytes": nbytes, "bounds": bounds}
            print(f"  [OK] {fname:<24s} | {tris:6,d} tris | {nbytes / (1024 * 1024):5.2f} MB | y=[{bounds['min'][1]:+.3f}, {bounds['max'][1]:+.3f}]")
        with open(manifest_path, "w", encoding="utf-8") as mf:
            json.dump(manifest_data, mf, indent=2)
        return

    builders: List[Tuple[str, PBRMeshBuilder]] = [
        # Core Gacha Machine + Split Tumbling Dome Capsules + Eco-Diorama + 3D Display Cabinet
        ("gacha_machine.glb", build_gacha_machine(tex, M)),
        ("gacha_knob.glb", build_gacha_knob(tex, M)),
        ("dome_capsules_a.glb", build_dome_capsules_a(tex, M)),
        ("dome_capsules_b.glb", build_dome_capsules_b(tex, M)),
        ("eco_diorama_base.glb", diorama_builder),
        ("display_cabinet.glb", build_display_cabinet(tex, M)),
        # Multi-part physical unboxing gift boxes (Base + Separate Lid/Bow)
        ("unbox_gift_base_r.glb", build_unbox_gift_base("unbox_gift_base_r", M["wrap_r"], M["ribbon_gold"], M["velvet_red"], tex, M)),
        ("unbox_gift_base_sr.glb", build_unbox_gift_base("unbox_gift_base_sr", M["wrap_sr"], M["ribbon_red"], M["velvet_red"], tex, M)),
        ("unbox_gift_base_ssr.glb", build_unbox_gift_base("unbox_gift_base_ssr", M["wrap_ssr"], M["ribbon_gold"], M["obsidian"], tex, M)),
        ("unbox_gift_lid_r.glb", build_unbox_gift_lid("unbox_gift_lid_r", M["wrap_r"], M["ribbon_gold"], M["gold_glow"], tex, M, "R")),
        ("unbox_gift_lid_sr.glb", build_unbox_gift_lid("unbox_gift_lid_sr", M["wrap_sr"], M["ribbon_red"], M["gold_glow"], tex, M, "SR")),
        ("unbox_gift_lid_ssr.glb", build_unbox_gift_lid("unbox_gift_lid_ssr", M["wrap_ssr"], M["ribbon_gold"], M["aurora_cyan"], tex, M, "SSR")),
        # Multi-part split-half capsules + legacy assembled capsules
        ("capsule_bottom.glb", build_capsule_bottom(tex, M)),
        ("capsule_top_r.glb", build_capsule_top("capsule_top_r", M["ice_pearl"], M["brass"], tex, M, with_crown=False)),
        ("capsule_top_sr.glb", build_capsule_top("capsule_top_sr", M["emerald_gloss"], M["engraved_gold"], tex, M, with_crown=False)),
        ("capsule_top_ssr.glb", build_capsule_top("capsule_top_ssr", M["aurora_cyan"], M["gold_glow"], tex, M, with_crown=True)),
        ("capsule_r.glb", build_capsule_full("capsule_r", M["ice_pearl"], M["crimson_lacquer"], M["brass"], tex, M, with_crown=False)),
        ("capsule_sr.glb", build_capsule_full("capsule_sr", M["emerald_gloss"], M["engraved_gold"], M["gold_glow"], tex, M, with_crown=False)),
        ("capsule_ssr.glb", build_capsule_full("capsule_ssr", M["aurora_cyan"], M["gold_glow"], M["aurora_violet"], tex, M, with_crown=True)),
        # 8 Upgraded High-Detail PBR Collectibles + Display Pedestal
        ("fig_gingerbread.glb", build_fig_gingerbread(tex, M)),
        ("fig_snowman.glb", build_fig_snowman(tex, M)),
        ("fig_candy_bell.glb", build_fig_candy_bell(tex, M)),
        ("fig_nutcracker.glb", build_fig_nutcracker(tex, M)),
        ("fig_reindeer.glb", build_fig_reindeer(tex, M)),
        ("fig_mini_cabin.glb", build_fig_mini_cabin(tex, M)),
        ("fig_aurora_tree.glb", build_fig_aurora_tree(tex, M)),
        ("fig_golden_sleigh.glb", build_fig_golden_sleigh(tex, M)),
        ("display_pedestal.glb", build_display_pedestal(tex, M)),
        ("holiday_control_pad.glb", build_holiday_control_pad(tex, M)),
        ("cabinet_crest_plaque.glb", build_cabinet_crest_plaque(tex, M)),
        ("fortune_scroll_frame.glb", build_fortune_scroll_frame(tex, M)),
    ]

    total_tris = 0
    total_bytes = 0
    manifest: dict = {
        "envmap": "envmaps/holiday_studio.hdr",
        "gachaMachineMountOnDioramaY": 0.022,
        "gachaKnobMountLocal": [0.0, 0.112, 0.088],
        "gachaTrayCenterLocal": [0.0, 0.040, 0.104],
        "dioramaLanternBulbLocal": [round(v, 4) for v in lantern_bulb],
        "unboxGiftLidSeatOffsetLocal": [0.0, 0.056, 0.0],
        "capsuleSplitSeamRadius": 0.028,
        "displayCabinetSlots": CABINET_SLOTS,
        "models": {},
    }

    hero_1024 = {
        "gacha_machine.glb",
        "eco_diorama_base.glb",
        "display_cabinet.glb",
        "fig_aurora_tree.glb",
        "unbox_gift_base_r.glb",
        "unbox_gift_base_sr.glb",
        "unbox_gift_base_ssr.glb",
    }

    print(f"=== Santa Gacha Desk V3: Generating {len(builders)} High-Poly PBR-Textured .glb Models ===")
    for filename, builder in builders:
        src_path = os.path.join(src_models_dir, filename)
        app_path = os.path.join(app_models_dir, filename)
        cap = 1024 if filename in hero_1024 else 512
        tris, nbytes, bounds = builder.export_glb(src_path, max_tex_size=cap)
        shutil.copy2(src_path, app_path)
        total_tris += tris
        total_bytes += nbytes
        manifest["models"][filename] = {"tris": tris, "bytes": nbytes, "bounds": bounds}
        print(f"  [OK] {filename:<26s} | {tris:6,d} tris | {nbytes / (1024 * 1024):5.2f} MB | y=[{bounds['min'][1]:+.3f}, {bounds['max'][1]:+.3f}]")

    manifest_path = os.path.join(script_dir, "v3_asset_manifest.json")
    with open(manifest_path, "w", encoding="utf-8") as mf:
        json.dump(manifest, mf, indent=2)
    print(f"Total: {len(builders)} models | {total_tris:,d} tris | {total_bytes / (1024 * 1024):.2f} MB")
    print(f"Lantern bulb local pos: {manifest['dioramaLanternBulbLocal']}")


if __name__ == "__main__":
    main()
