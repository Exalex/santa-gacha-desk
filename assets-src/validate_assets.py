#!/usr/bin/env python3
"""
V3 Automated Asset Validator for Santa Gacha Desk (《圣诞盲盒扭蛋机 MR》)
Verifies:
1. All 26 V3 high-poly PBR .glb models exist in both assets-src/models/ and
   app/app/src/main/assets/models/, carry valid glTF 2.0 binary headers, JSON/BIN
   chunks, POSITION+NORMAL+TEXCOORD_0+TANGENT attributes, embedded PNG textures,
   and clean finite bounds.
2. Radiance HDR studio envmap (envmaps/holiday_studio.hdr) exists & is valid float32 HDR.
3. All 9 .wav audio files exist & match 48kHz 16-bit PCM (stereo BGM + 8 mono SFX).
4. All 1024x1024 icons & 1920x1080 V3 docs/showcase_preview.png exist and are valid PNGs.
"""

from __future__ import annotations

import json
import os
import struct
import sys
import wave
from typing import Tuple

import cv2
import numpy as np
from PIL import Image

EXPECTED_GLBS = [
    "gacha_machine.glb",
    "gacha_knob.glb",
    "dome_capsules_a.glb",
    "dome_capsules_b.glb",
    "eco_diorama_base.glb",
    "display_cabinet.glb",
    "unbox_gift_base_r.glb",
    "unbox_gift_base_sr.glb",
    "unbox_gift_base_ssr.glb",
    "unbox_gift_lid_r.glb",
    "unbox_gift_lid_sr.glb",
    "unbox_gift_lid_ssr.glb",
    "capsule_bottom.glb",
    "capsule_top_r.glb",
    "capsule_top_sr.glb",
    "capsule_top_ssr.glb",
    "capsule_r.glb",
    "capsule_sr.glb",
    "capsule_ssr.glb",
    "fig_gingerbread.glb",
    "fig_snowman.glb",
    "fig_candy_bell.glb",
    "fig_nutcracker.glb",
    "fig_reindeer.glb",
    "fig_mini_cabin.glb",
    "fig_aurora_tree.glb",
    "fig_golden_sleigh.glb",
    "display_pedestal.glb",
    "holiday_control_pad.glb",
    "cabinet_crest_plaque.glb",
    "fortune_scroll_frame.glb",
    "flying_santa_sleigh.glb",
    "sp_golden_halo.glb",
]

EXPECTED_WAVS = {
    "bgm_gacha_cozy.wav": 2,
    "bgm_finale_anthem.wav": 2,
    "sfx_knob_crank.wav": 1,
    "sfx_capsule_drop.wav": 1,
    "sfx_open_r.wav": 1,
    "sfx_open_sr.wav": 1,
    "sfx_open_ssr.wav": 1,
    "sfx_place_figure.wav": 1,
    "sfx_celebration.wav": 1,
    "sfx_ui_click.wav": 1,
    "sfx_finale_fanfare.wav": 1,
    "sfx_resonance_chime.wav": 1,
}


def validate_glb(path: str) -> Tuple[int, int, int]:
    if not os.path.isfile(path):
        raise AssertionError(f"Missing GLB: {path}")
    with open(path, "rb") as f:
        data = f.read()
    if len(data) < 28:
        raise AssertionError(f"GLB too small: {path}")
    magic, version, total_len = struct.unpack_from("<III", data, 0)
    assert magic == 0x46546C67, f"Bad GLB magic in {path}"
    assert version == 2, f"Expected glTF v2 in {path}"
    assert total_len == len(data), f"Length mismatch in {path}: header={total_len} actual={len(data)}"
    json_len, json_type = struct.unpack_from("<II", data, 12)
    assert json_type == 0x4E4F534A, f"Missing JSON chunk in {path}"
    gltf = json.loads(data[20 : 20 + json_len].decode("utf-8"))
    bin_off = 20 + json_len
    bin_len, bin_type = struct.unpack_from("<II", data, bin_off)
    assert bin_type == 0x004E4942, f"Missing BIN chunk in {path}"
    assert bin_len > 0 and bin_off + 8 + bin_len == len(data), f"Invalid BIN chunk in {path}"
    bin_data = data[bin_off + 8 : bin_off + 8 + bin_len]

    # Verify embedded PNG images
    images = gltf.get("images", [])
    assert len(images) >= 1, f"Expected embedded PBR textures in {path}, got 0 images"
    for img in images:
        bv = gltf["bufferViews"][img["bufferView"]]
        assert "target" not in bv, f"glTF spec forbids bufferView.target on image in {path}"
        off = bv.get("byteOffset", 0)
        assert bin_data[off : off + 8] == b"\x89PNG\r\n\x1a\n", f"Corrupt PNG header in {path}"

    # Verify no unsupported KHR_materials_transmission (PICO 6.3 rule)
    assert "KHR_materials_transmission" not in gltf.get("extensionsUsed", []), f"Unsupported transmission ext in {path}"

    tris = 0
    for mesh in gltf.get("meshes", []):
        for prim in mesh.get("primitives", []):
            attrs = prim["attributes"]
            for req in ("POSITION", "NORMAL", "TEXCOORD_0", "TANGENT"):
                assert req in attrs, f"Missing {req} attribute in {path}"
            acc = gltf["accessors"][prim["indices"]]
            tris += acc["count"] // 3
            p_acc = gltf["accessors"][attrs["POSITION"]]
            assert "min" in p_acc and "max" in p_acc, f"Missing POSITION min/max in {path}"
            assert bool(np.all(np.isfinite(p_acc["min"])) and np.all(np.isfinite(p_acc["max"]))), f"Non-finite bounds in {path}"

    assert tris > 100, f"Too few triangles in {path}: {tris}"
    return tris, len(images), len(data)


def validate_hdr(path: str) -> Tuple[int, int]:
    if not os.path.isfile(path):
        raise AssertionError(f"Missing HDR: {path}")
    img = cv2.imread(path, cv2.IMREAD_ANYDEPTH | cv2.IMREAD_COLOR)
    assert img is not None and img.dtype == np.float32, f"Invalid float32 HDR: {path}"
    h, w = img.shape[:2]
    assert w >= 512 and h >= 256 and float(img.max()) > 2.0, f"Low-range/small HDR: {path} {w}x{h} max={img.max()}"
    return w, h


def validate_wav(path: str, expected_channels: int) -> float:
    if not os.path.isfile(path):
        raise AssertionError(f"Missing WAV: {path}")
    with wave.open(path, "rb") as wf:
        ch = wf.getnchannels()
        sw = wf.getsampwidth()
        sr = wf.getframerate()
        frames = wf.getnframes()
        raw = wf.readframes(frames)
    assert ch == expected_channels, f"{path}: expected {expected_channels}ch, got {ch}ch"
    assert sw == 2, f"{path}: expected 16-bit PCM, got {sw*8}-bit"
    assert sr == 48000, f"{path}: expected 48000Hz, got {sr}Hz"
    assert frames > 0, f"{path}: 0 frames"
    arr = np.frombuffer(raw, dtype=np.int16).astype(np.float64) / 32768.0
    rms = float(np.sqrt(np.mean(arr * arr)))
    assert rms > 1e-4, f"{path}: silent audio (rms={rms})"
    return float(frames / sr)


def validate_png(path: str, min_w: int, min_h: int) -> Tuple[int, int]:
    if not os.path.isfile(path):
        raise AssertionError(f"Missing PNG: {path}")
    with Image.open(path) as im:
        w, h = im.size
        im.verify()
    assert w >= min_w and h >= min_h, f"{path}: size {w}x{h} < {min_w}x{min_h}"
    return (w, h)


def main() -> int:
    script_dir = os.path.dirname(os.path.abspath(__file__))
    project_root = os.path.dirname(script_dir)
    app_assets = os.path.join(project_root, "app", "app", "src", "main", "assets")
    app_res = os.path.join(project_root, "app", "app", "src", "main", "res")

    print("=== Validating Santa Gacha Desk V3 PBR Assets ===")
    total_tris = 0
    total_bytes = 0
    total_imgs = 0
    for name in EXPECTED_GLBS:
        t_src, i_src, b_src = validate_glb(os.path.join(script_dir, "models", name))
        t_app, i_app, b_app = validate_glb(os.path.join(app_assets, "models", name))
        assert t_src == t_app and b_src == b_app, f"Mirror mismatch for {name}"
        total_tris += t_app
        total_bytes += b_app
        total_imgs += i_app
    print(f"  [PASS] {len(EXPECTED_GLBS)}/{len(EXPECTED_GLBS)} V3 PBR .glb models valid ({total_tris:,d} tris, {total_imgs} embedded PNG maps, {total_bytes / (1024 * 1024):.2f} MB)")

    w1, h1 = validate_hdr(os.path.join(script_dir, "envmaps", "holiday_studio.hdr"))
    w2, h2 = validate_hdr(os.path.join(app_assets, "envmaps", "holiday_studio.hdr"))
    assert (w1, h1) == (w2, h2)
    print(f"  [PASS] Radiance HDR envmap valid ({w2}x{h2} float32)")

    for name, ch in EXPECTED_WAVS.items():
        d_src = validate_wav(os.path.join(script_dir, "audio", name), ch)
        d_app = validate_wav(os.path.join(app_assets, "audio", name), ch)
        assert abs(d_src - d_app) < 1e-4, f"Mirror mismatch for {name}"
    print(f"  [PASS] {len(EXPECTED_WAVS)}/{len(EXPECTED_WAVS)} .wav audio assets valid (48kHz 16-bit PCM, 2 stereo BGMs + 10 mono SFX)")

    png_checks = [
        (os.path.join(script_dir, "icons", "icon_bg.png"), 1024, 1024),
        (os.path.join(script_dir, "icons", "icon_fg.png"), 1024, 1024),
        (os.path.join(script_dir, "icons", "icon_preview_composite.png"), 1024, 1024),
        (os.path.join(app_res, "drawable", "icon_3d_layer_0.png"), 1024, 1024),
        (os.path.join(app_res, "drawable", "icon_3d_layer_1.png"), 1024, 1024),
        (os.path.join(app_res, "drawable", "icon_3d_sdf_0.png"), 1024, 1024),
        (os.path.join(app_res, "drawable", "icon_3d_sdf_1.png"), 1024, 1024),
        (os.path.join(app_res, "mipmap-xxxhdpi", "ic_spatial_launcher.png"), 512, 512),
        (os.path.join(project_root, "docs", "showcase_preview.png"), 1920, 1080),
    ]
    for path, mw, mh in png_checks:
        validate_png(path, mw, mh)
    print(f"  [PASS] {len(png_checks)}/{len(png_checks)} PNG icons & V3 3D showcase preview valid")
    print("ALL V3 ASSET CHECKS PASSED.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
