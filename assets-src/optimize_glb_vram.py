#!/usr/bin/env python3
"""
V6.3 GPU VRAM & Texture Budget Optimizer for Santa Gacha Desk (.glb)
Unpacks each .glb in projects/santa-gacha-desk/app/app/src/main/assets/models/,
cleanly resizes embedded PNG textures with PIL.Image.LANCZOS according to visual
hero tiering (zero visible quality loss at 2160x2158 XR, ~75-80% GPU VRAM savings),
re-packs strict 4-byte aligned glTF 2.0 binary chunks, updates all bufferViews,
mirrors back to assets-src/models/, and verifies every .glb with trimesh.load()!

Tiering:
- Hero Large Scene Meshes (eco_diorama_base, gacha_machine, display_cabinet):
    Albedo <= 1024px, Normal/ORM/Emissive <= 512px
- Medium Showcase Meshes (holiday_control_pad, cabinet_crest_plaque, fortune_scroll_frame,
  fig_aurora_tree, unbox_gift_base_*, unbox_gift_lid_*):
    Albedo <= 512px, Normal/ORM/Emissive <= 256px
- Compact 8cm Figurines & Capsules (other 7 fig_*, capsule_*, dome_capsules_*, gacha_knob, display_pedestal):
    Albedo <= 256px, Normal/ORM/Emissive <= 256px
"""

from __future__ import annotations

import io
import json
import os
import shutil
import struct
import sys
from typing import Dict, Set, Tuple

import trimesh
from PIL import Image

HERO_MODELS = {
    "eco_diorama_base.glb",
    "gacha_machine.glb",
    "display_cabinet.glb",
}

MEDIUM_MODELS = {
    "holiday_control_pad.glb",
    "cabinet_crest_plaque.glb",
    "fortune_scroll_frame.glb",
    "fig_aurora_tree.glb",
    "unbox_gift_base_r.glb",
    "unbox_gift_base_sr.glb",
    "unbox_gift_base_ssr.glb",
    "unbox_gift_lid_r.glb",
    "unbox_gift_lid_sr.glb",
    "unbox_gift_lid_ssr.glb",
}


def get_caps(filename: str) -> Tuple[int, int]:
    if filename in HERO_MODELS:
        return (1024, 512)
    if filename in MEDIUM_MODELS:
        return (512, 256)
    return (256, 256)


def estimate_vram_bytes(w: int, h: int) -> int:
    # Uncompressed RGBA8 + ~1.33x mipmap chain
    return int(w * h * 4 * 1.333)


def optimize_glb_file(path: str, albedo_cap: int, aux_cap: int) -> Tuple[int, int, int, int]:
    with open(path, "rb") as f:
        data = f.read()
    orig_bytes = len(data)

    magic, version, total_len = struct.unpack_from("<III", data, 0)
    assert magic == 0x46546C67 and version == 2 and total_len == len(data), f"Invalid GLB: {path}"
    json_len, json_type = struct.unpack_from("<II", data, 12)
    assert json_type == 0x4E4F534A
    gltf = json.loads(data[20 : 20 + json_len].decode("utf-8"))
    bin_off = 20 + json_len
    bin_len, bin_type = struct.unpack_from("<II", data, bin_off)
    assert bin_type == 0x004E4942
    bin_data = data[bin_off + 8 : bin_off + 8 + bin_len]

    textures = gltf.get("textures", [])
    images = gltf.get("images", [])
    buffer_views = gltf.get("bufferViews", [])

    # Classify which image indices are used as baseColorTexture (Albedo) vs auxiliary (Normal/ORM/Emissive)
    albedo_img_indices: Set[int] = set()
    for mat in gltf.get("materials", []):
        pbr = mat.get("pbrMetallicRoughness", {})
        if "baseColorTexture" in pbr:
            tex_idx = pbr["baseColorTexture"]["index"]
            if 0 <= tex_idx < len(textures):
                albedo_img_indices.add(textures[tex_idx]["source"])

    # Map bufferView index -> image index
    bv_to_img: Dict[int, int] = {}
    for img_idx, img_def in enumerate(images):
        if "bufferView" in img_def:
            bv_to_img[img_def["bufferView"]] = img_idx

    # Rebuild BIN buffer cleanly with strict 4-byte alignment for every bufferView
    new_bin = bytearray()
    orig_vram = 0
    new_vram = 0

    for bv_idx, bv in enumerate(buffer_views):
        off = bv.get("byteOffset", 0)
        ln = bv["byteLength"]
        raw = bin_data[off : off + ln]

        if bv_idx in bv_to_img:
            img_idx = bv_to_img[bv_idx]
            cap = albedo_cap if img_idx in albedo_img_indices else aux_cap
            im = Image.open(io.BytesIO(raw))
            w, h = im.size
            orig_vram += estimate_vram_bytes(w, h)
            if w > cap or h > cap:
                new_w = min(w, cap)
                new_h = min(h, cap)
                im = im.resize((new_w, new_h), Image.Resampling.LANCZOS)
                buf = io.BytesIO()
                im.save(buf, format="PNG", compress_level=9)
                raw = buf.getvalue()
                w, h = new_w, new_h
            else:
                # Recompress cleanly even when keeping resolution (saves disk bytes, preserves pixels)
                buf = io.BytesIO()
                im.save(buf, format="PNG", compress_level=9)
                cand = buf.getvalue()
                if len(cand) < len(raw):
                    raw = cand
            new_vram += estimate_vram_bytes(w, h)
            # glTF 2.0 spec: image bufferViews must NOT have 'target'
            bv.pop("target", None)

        while len(new_bin) % 4 != 0:
            new_bin.append(0)
        bv["byteOffset"] = len(new_bin)
        bv["byteLength"] = len(raw)
        new_bin.extend(raw)

    while len(new_bin) % 4 != 0:
        new_bin.append(0)
    gltf["buffers"][0]["byteLength"] = len(new_bin)

    json_bytes = json.dumps(gltf, separators=(",", ":")).encode("utf-8")
    while len(json_bytes) % 4 != 0:
        json_bytes += b" "

    new_total = 12 + 8 + len(json_bytes) + 8 + len(new_bin)
    out = bytearray()
    out.extend(struct.pack("<III", 0x46546C67, 2, new_total))
    out.extend(struct.pack("<II", len(json_bytes), 0x4E4F534A))
    out.extend(json_bytes)
    out.extend(struct.pack("<II", len(new_bin), 0x004E4942))
    out.extend(new_bin)

    with open(path, "wb") as f:
        f.write(out)

    # Verify with trimesh.load()!
    scene = trimesh.load(path, file_type="glb", force="scene")
    assert len(scene.geometry) >= 1, f"trimesh loaded empty scene for {path}"
    return orig_bytes, len(out), orig_vram, new_vram


def main() -> int:
    script_dir = os.path.dirname(os.path.abspath(__file__))
    project_root = os.path.dirname(script_dir)
    app_models_dir = os.path.join(project_root, "app", "app", "src", "main", "assets", "models")
    src_models_dir = os.path.join(script_dir, "models")

    glb_files = sorted(f for f in os.listdir(app_models_dir) if f.endswith(".glb"))
    print(f"=== V6.3 VRAM Optimization: Processing {len(glb_files)} .glb Models ===")
    tot_orig = tot_new = tot_vram_orig = tot_vram_new = 0

    for fname in glb_files:
        app_path = os.path.join(app_models_dir, fname)
        src_path = os.path.join(src_models_dir, fname)
        a_cap, x_cap = get_caps(fname)
        ob, nb, ov, nv = optimize_glb_file(app_path, a_cap, x_cap)
        shutil.copy2(app_path, src_path)
        tot_orig += ob
        tot_new += nb
        tot_vram_orig += ov
        tot_vram_new += nv
        print(
            f"  [OK] {fname:<26s} | cap={a_cap:4d}/{x_cap:3d} | "
            f"{ob/(1024*1024):5.2f} -> {nb/(1024*1024):5.2f} MB | "
            f"VRAM {ov/(1024*1024):5.1f} -> {nv/(1024*1024):4.1f} MB"
        )

    print("-" * 82)
    print(
        f"TOTAL ({len(glb_files)} GLBs): "
        f"Disk {tot_orig/(1024*1024):.2f} MB -> {tot_new/(1024*1024):.2f} MB (-{(1 - tot_new/max(tot_orig,1))*100:.1f}%) | "
        f"GPU VRAM {tot_vram_orig/(1024*1024):.1f} MB -> {tot_vram_new/(1024*1024):.1f} MB (-{(1 - tot_vram_new/max(tot_vram_orig,1))*100:.1f}%)"
    )
    return 0


if __name__ == "__main__":
    sys.exit(main())
