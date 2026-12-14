#!/usr/bin/env python3
"""
V3 Textured PBR Multi-Angle 3D GLB Showcase Renderer
Project: Santa Gacha Desk (《圣诞盲盒扭蛋机 MR》)

Directly parses the generated V3 binary glTF 2.0 (.glb) meshes AND their embedded
PNG PBR textures (baseColorTexture, metallicRoughnessTexture, emissiveTexture),
performs UV-sampled Z-buffered PBR shading with alphaMode=MASK pine-needle cutouts
and alphaMode=BLEND crystal glass, and composes a studio 1920x1080 showcase sheet
at docs/showcase_preview.png.
"""

from __future__ import annotations

import io
import json
import math
import os
import struct
from typing import Dict, List, Optional, Tuple

import numpy as np
from PIL import Image, ImageDraw, ImageFont


def load_glb_primitives(path: str) -> List[dict]:
    with open(path, "rb") as f:
        data = f.read()
    magic, version, total_len = struct.unpack_from("<III", data, 0)
    assert magic == 0x46546C67 and version == 2
    json_len, json_type = struct.unpack_from("<II", data, 12)
    assert json_type == 0x4E4F534A
    gltf = json.loads(data[20 : 20 + json_len].decode("utf-8"))
    bin_off = 20 + json_len
    bin_len, bin_type = struct.unpack_from("<II", data, bin_off)
    assert bin_type == 0x004E4942
    bin_data = data[bin_off + 8 : bin_off + 8 + bin_len]

    def read_accessor(acc_idx: int) -> np.ndarray:
        acc = gltf["accessors"][acc_idx]
        bv = gltf["bufferViews"][acc["bufferView"]]
        offset = bv.get("byteOffset", 0) + acc.get("byteOffset", 0)
        count = acc["count"]
        ctype = acc["componentType"]
        atype = acc["type"]
        comps = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4}[atype]
        dtype = {5126: np.float32, 5125: np.uint32, 5123: np.uint16}[ctype]
        arr = np.frombuffer(bin_data, dtype=dtype, count=count * comps, offset=offset)
        return arr.reshape((count, comps)) if comps > 1 else arr

    # Decode embedded PNG images once per GLB (downsample to 256px for fast crisp software raster)
    decoded_imgs: Dict[int, np.ndarray] = {}
    for img_i, img_def in enumerate(gltf.get("images", [])):
        bv = gltf["bufferViews"][img_def["bufferView"]]
        off = bv.get("byteOffset", 0)
        ln = bv["byteLength"]
        im = Image.open(io.BytesIO(bin_data[off : off + ln])).convert("RGBA")
        if im.size[0] > 384:
            im = im.resize((384, 384), Image.Resampling.BILINEAR)
        decoded_imgs[img_i] = np.asarray(im, dtype=np.float32) / 255.0

    textures = gltf.get("textures", [])
    materials = gltf.get("materials", [])

    def get_tex(tex_info: Optional[dict]) -> Optional[np.ndarray]:
        if not tex_info:
            return None
        src = textures[tex_info["index"]]["source"]
        return decoded_imgs.get(src)

    prims = []
    for mesh in gltf.get("meshes", []):
        for p in mesh["primitives"]:
            pos = read_accessor(p["attributes"]["POSITION"]).astype(np.float32)
            nrm = read_accessor(p["attributes"]["NORMAL"]).astype(np.float32)
            uv = read_accessor(p["attributes"]["TEXCOORD_0"]).astype(np.float32) if "TEXCOORD_0" in p["attributes"] else np.zeros((len(pos), 2), dtype=np.float32)
            idx = read_accessor(p["indices"]).astype(np.int32).reshape((-1, 3))
            mat = materials[p["material"]] if "material" in p else {}
            pbr = mat.get("pbrMetallicRoughness", {})
            base_color = np.array(pbr.get("baseColorFactor", [1.0, 1.0, 1.0, 1.0]), dtype=np.float32)
            metallic = float(pbr.get("metallicFactor", 0.0))
            roughness = float(pbr.get("roughnessFactor", 0.5))
            emissive = np.array(mat.get("emissiveFactor", [0.0, 0.0, 0.0]), dtype=np.float32)
            ext = mat.get("extensions", {})
            emis_str = float(ext.get("KHR_materials_emissive_strength", {}).get("emissiveStrength", 1.0))
            alpha_mode = mat.get("alphaMode", "OPAQUE")
            alpha_cutoff = float(mat.get("alphaCutoff", 0.45))
            double_sided = bool(mat.get("doubleSided", False))

            prims.append({
                "pos": pos,
                "nrm": nrm,
                "uv": uv,
                "idx": idx,
                "base_color": base_color,
                "base_tex": get_tex(pbr.get("baseColorTexture")),
                "orm_tex": get_tex(pbr.get("metallicRoughnessTexture")),
                "emis_tex": get_tex(mat.get("emissiveTexture")),
                "metallic": metallic,
                "roughness": roughness,
                "emissive": emissive * min(emis_str, 1.8),
                "alpha_mode": alpha_mode,
                "alpha_cutoff": alpha_cutoff,
                "double_sided": double_sided,
                "transparent": alpha_mode == "BLEND" or base_color[3] < 0.99,
            })
    return prims


def rotation_matrix(yaw_deg: float, pitch_deg: float) -> np.ndarray:
    y, p = math.radians(yaw_deg), math.radians(pitch_deg)
    cy, sy = math.cos(y), math.sin(y)
    cp, sp = math.cos(p), math.sin(p)
    ry = np.array([[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]], dtype=np.float32)
    rx = np.array([[1, 0, 0], [0, cp, -sp], [0, sp, cp]], dtype=np.float32)
    return rx @ ry


def render_meshes(
    scene_items: List[Tuple[List[dict], Tuple[float, float, float], float]],
    width: int,
    height: int,
    yaw_deg: float = -22.0,
    pitch_deg: float = 15.0,
    bg_top: Tuple[int, int, int] = (14, 20, 38),
    bg_bot: Tuple[int, int, int] = (28, 20, 36),
    margin: float = 0.84,
) -> Image.Image:
    grad_t = np.linspace(0.0, 1.0, height, dtype=np.float32)[:, None, None]
    c_top = np.array(bg_top, dtype=np.float32)[None, None, :]
    c_bot = np.array(bg_bot, dtype=np.float32)[None, None, :]
    color_buf = np.broadcast_to(c_top * (1.0 - grad_t) + c_bot * grad_t, (height, width, 3)).copy()
    z_buf = np.full((height, width), -1e9, dtype=np.float32)

    rot = rotation_matrix(yaw_deg, pitch_deg)

    transformed_prims = []
    all_pts = []
    for prims, offset, scale in scene_items:
        off = np.array(offset, dtype=np.float32)
        for p in prims:
            v = (p["pos"] * scale + off) @ rot.T
            n = p["nrm"] @ rot.T
            n /= np.maximum(np.linalg.norm(n, axis=1, keepdims=True), 1e-8)
            all_pts.append(v)
            transformed_prims.append({**p, "v": v, "n": n})

    pts_cat = np.concatenate(all_pts, axis=0)
    mn, mx = pts_cat.min(axis=0), pts_cat.max(axis=0)
    center = (mn + mx) * 0.5
    span = np.maximum(mx - mn, 1e-5)
    px_scale = min((width * margin) / span[0], (height * margin) / span[1])

    light_key = np.array([0.48, 0.72, 0.52], dtype=np.float32)
    light_key /= np.linalg.norm(light_key)
    light_rim = np.array([-0.65, 0.35, -0.45], dtype=np.float32)
    light_rim /= np.linalg.norm(light_rim)
    view_dir = np.array([0.0, 0.0, 1.0], dtype=np.float32)
    half_v = light_key + view_dir
    half_v /= np.linalg.norm(half_v)

    ordered = [p for p in transformed_prims if not p["transparent"]] + [p for p in transformed_prims if p["transparent"]]

    for p in ordered:
        v = p["v"] - center
        n = p["n"]
        uv = p["uv"]
        idx = p["idx"]
        sx = v[:, 0] * px_scale + width * 0.5
        sy = -v[:, 1] * px_scale + height * 0.52
        sz = v[:, 2]

        i0, i1, i2 = idx[:, 0], idx[:, 1], idx[:, 2]
        x0, y0, z0 = sx[i0], sy[i0], sz[i0]
        x1, y1, z1 = sx[i1], sy[i1], sz[i1]
        x2, y2, z2 = sx[i2], sy[i2], sz[i2]
        u0, v0 = uv[i0, 0], uv[i0, 1]
        u1, v1 = uv[i1, 0], uv[i1, 1]
        u2, v2 = uv[i2, 0], uv[i2, 1]

        area = (x1 - x0) * (y2 - y0) - (y1 - y0) * (x2 - x0)
        transparent = p["transparent"]
        double_sided = p["double_sided"]
        is_mask = p["alpha_mode"] == "MASK"
        cutoff = p["alpha_cutoff"]

        if transparent or double_sided:
            vis = np.abs(area) > 0.20
        else:
            vis = area < -0.20  # front-facing CCW in Y-up has negative screen area
        vis_idx = np.nonzero(vis)[0]
        if len(vis_idx) == 0:
            continue

        fn = (n[i0] + n[i1] + n[i2]) / 3.0
        fn /= np.maximum(np.linalg.norm(fn, axis=1, keepdims=True), 1e-8)
        if double_sided:
            flip = area > 0
            fn[flip] = -fn[flip]

        ndotl = np.clip(fn @ light_key, 0.0, 1.0)
        rim = np.clip(fn @ light_rim, 0.0, 1.0)
        ndoth = np.clip(fn @ half_v, 0.0, 1.0)
        hemi = 0.30 + 0.18 * np.clip(fn[:, 1], -1.0, 1.0)

        base_f = p["base_color"][:3]
        base_a = float(p["base_color"][3])
        base_tex = p["base_tex"]
        orm_tex = p["orm_tex"]
        emis_tex = p["emis_tex"]
        emissive = p["emissive"]
        metallic_f = p["metallic"]
        roughness_f = p["roughness"]

        if transparent:
            z_mean = (z0[vis_idx] + z1[vis_idx] + z2[vis_idx]) / 3.0
            vis_idx = vis_idx[np.argsort(z_mean)]

        # Fast path for untextured primitives
        if base_tex is None and orm_tex is None and emis_tex is None:
            spec_pow = max(6.0, 72.0 * (1.0 - roughness_f) ** 2)
            spec = np.power(ndoth, spec_pow) * (0.30 + 0.70 * metallic_f)
            tri_col = (
                base_f[None, :] * (hemi[:, None] + 0.88 * ndotl[:, None])
                + np.array([0.42, 0.76, 1.0], dtype=np.float32)[None, :] * (0.24 * rim[:, None])
                + (base_f[None, :] * metallic_f + (1.0 - metallic_f)) * spec[:, None] * 0.90
                + emissive[None, :] * 0.95
            )
            tri_col = np.clip(tri_col, 0.0, 1.0) * 255.0

            for t in vis_idx:
                a = area[t]
                min_x = max(0, int(math.floor(min(x0[t], x1[t], x2[t]))))
                max_x = min(width - 1, int(math.ceil(max(x0[t], x1[t], x2[t]))))
                min_y = max(0, int(math.floor(min(y0[t], y1[t], y2[t]))))
                max_y = min(height - 1, int(math.ceil(max(y0[t], y1[t], y2[t]))))
                if min_x > max_x or min_y > max_y:
                    continue
                xs = np.arange(min_x, max_x + 1, dtype=np.float32)[None, :] + 0.5
                ys = np.arange(min_y, max_y + 1, dtype=np.float32)[:, None] + 0.5
                inv_a = -1.0 / a
                w0 = ((x1[t] - x2[t]) * (ys - y2[t]) - (y1[t] - y2[t]) * (xs - x2[t])) * inv_a
                w1 = ((x2[t] - x0[t]) * (ys - y0[t]) - (y2[t] - y0[t]) * (xs - x0[t])) * inv_a
                w2 = 1.0 - w0 - w1
                inside = (w0 >= -1e-4) & (w1 >= -1e-4) & (w2 >= -1e-4)
                if not np.any(inside):
                    continue
                z_interp = w0 * z0[t] + w1 * z1[t] + w2 * z2[t]
                z_sub = z_buf[min_y : max_y + 1, min_x : max_x + 1]
                mask = inside & (z_interp > z_sub)
                if not np.any(mask):
                    continue
                c_sub = color_buf[min_y : max_y + 1, min_x : max_x + 1]
                if transparent:
                    # Preserve crisp crystal specular gleam on glass!
                    glass_a = min(0.85, base_a + float(spec[t]) * 0.55)
                    c_sub[mask] = c_sub[mask] * (1.0 - glass_a) + tri_col[t] * glass_a
                else:
                    z_sub[mask] = z_interp[mask]
                    c_sub[mask] = tri_col[t]
        else:
            th, tw = base_tex.shape[:2] if base_tex is not None else orm_tex.shape[:2]
            for t in vis_idx:
                a = area[t]
                min_x = max(0, int(math.floor(min(x0[t], x1[t], x2[t]))))
                max_x = min(width - 1, int(math.ceil(max(x0[t], x1[t], x2[t]))))
                min_y = max(0, int(math.floor(min(y0[t], y1[t], y2[t]))))
                max_y = min(height - 1, int(math.ceil(max(y0[t], y1[t], y2[t]))))
                if min_x > max_x or min_y > max_y:
                    continue
                xs = np.arange(min_x, max_x + 1, dtype=np.float32)[None, :] + 0.5
                ys = np.arange(min_y, max_y + 1, dtype=np.float32)[:, None] + 0.5
                inv_a = -1.0 / a
                w0 = ((x1[t] - x2[t]) * (ys - y2[t]) - (y1[t] - y2[t]) * (xs - x2[t])) * inv_a
                w1 = ((x2[t] - x0[t]) * (ys - y0[t]) - (y2[t] - y0[t]) * (xs - x0[t])) * inv_a
                w2 = 1.0 - w0 - w1
                inside = (w0 >= -1e-4) & (w1 >= -1e-4) & (w2 >= -1e-4)
                if not np.any(inside):
                    continue
                z_interp = w0 * z0[t] + w1 * z1[t] + w2 * z2[t]
                z_sub = z_buf[min_y : max_y + 1, min_x : max_x + 1]
                mask = inside & (z_interp > z_sub)
                if not np.any(mask):
                    continue

                u_px = (w0[mask] * u0[t] + w1[mask] * u1[t] + w2[mask] * u2[t]) % 1.0
                v_px = (w0[mask] * v0[t] + w1[mask] * v1[t] + w2[mask] * v2[t]) % 1.0
                ui = np.clip((u_px * (tw - 1)).astype(np.int32), 0, tw - 1)
                vi = np.clip((v_px * (th - 1)).astype(np.int32), 0, th - 1)

                if base_tex is not None:
                    samp = base_tex[vi, ui]
                    albedo = samp[:, :3] * base_f[None, :]
                    alpha_px = samp[:, 3] * base_a
                else:
                    albedo = np.broadcast_to(base_f, (len(ui), 3))
                    alpha_px = np.full(len(ui), base_a, dtype=np.float32)

                if is_mask:
                    keep = alpha_px >= cutoff
                    if not np.any(keep):
                        continue
                    # Narrow mask to surviving alpha-cutout pixels
                    my, mx_i = np.nonzero(mask)
                    my, mx_i = my[keep], mx_i[keep]
                    albedo = albedo[keep]
                    ui, vi = ui[keep], vi[keep]
                    alpha_px = alpha_px[keep]
                    z_keep = z_interp[my, mx_i]
                else:
                    my, mx_i = np.nonzero(mask)
                    z_keep = z_interp[my, mx_i]

                if orm_tex is not None:
                    oh, ow = orm_tex.shape[:2]
                    oui = np.clip((u_px[:len(ui)] * (ow - 1)).astype(np.int32), 0, ow - 1) if not is_mask else np.clip((ui * (ow - 1) // max(tw - 1, 1)), 0, ow - 1)
                    ovi = np.clip((v_px[:len(vi)] * (oh - 1)).astype(np.int32), 0, oh - 1) if not is_mask else np.clip((vi * (oh - 1) // max(th - 1, 1)), 0, oh - 1)
                    orm_s = orm_tex[ovi, oui]
                    ao = 0.55 + 0.45 * orm_s[:, 0]
                    rough = orm_s[:, 1]
                    metal = orm_s[:, 2]
                else:
                    ao = 1.0
                    rough = roughness_f
                    metal = metallic_f

                spec_pow = np.maximum(6.0, 68.0 * (1.0 - rough) ** 2)
                spec = np.power(float(ndoth[t]), spec_pow) * (0.28 + 0.72 * metal)
                lit = (
                    albedo * (float(hemi[t]) + 0.90 * float(ndotl[t])) * (ao[:, None] if isinstance(ao, np.ndarray) else ao)
                    + np.array([0.42, 0.76, 1.0], dtype=np.float32)[None, :] * (0.20 * float(rim[t]))
                    + (albedo * (metal[:, None] if isinstance(metal, np.ndarray) else metal) + (1.0 - (metal[:, None] if isinstance(metal, np.ndarray) else metal))) * (spec[:, None] if isinstance(spec, np.ndarray) else spec) * 0.85
                )
                if emis_tex is not None:
                    eh, ew = emis_tex.shape[:2]
                    eui = np.clip(ui * (ew - 1) // max(tw - 1, 1), 0, ew - 1)
                    evi = np.clip(vi * (eh - 1) // max(th - 1, 1), 0, eh - 1)
                    lit += emis_tex[evi, eui, :3] * emissive[None, :] * 1.1
                else:
                    lit += emissive[None, :] * 0.95

                pix_col = np.clip(lit, 0.0, 1.0) * 255.0
                c_sub = color_buf[min_y : max_y + 1, min_x : max_x + 1]
                if transparent:
                    a_c = alpha_px[:, None]
                    c_sub[my, mx_i] = c_sub[my, mx_i] * (1.0 - a_c) + pix_col * a_c
                else:
                    z_sub[my, mx_i] = z_keep
                    c_sub[my, mx_i] = pix_col

    return Image.fromarray(np.clip(color_buf, 0, 255).astype(np.uint8), mode="RGB")


def load_font(size: int, bold: bool = False) -> ImageFont.FreeTypeFont | ImageFont.ImageFont:
    for path in (
        "C:/Windows/Fonts/msyhbd.ttc" if bold else "C:/Windows/Fonts/msyh.ttc",
        "C:/Windows/Fonts/simhei.ttf",
        "C:/Windows/Fonts/segoeui.ttf",
        "C:/Windows/Fonts/arial.ttf",
    ):
        if os.path.exists(path):
            try:
                return ImageFont.truetype(path, size)
            except Exception:
                pass
    return ImageFont.load_default()


def main() -> None:
    script_dir = os.path.dirname(os.path.abspath(__file__))
    project_root = os.path.dirname(script_dir)
    models_dir = os.path.join(script_dir, "models")
    docs_dir = os.path.join(project_root, "docs")
    os.makedirs(docs_dir, exist_ok=True)

    with open(os.path.join(script_dir, "v3_asset_manifest.json"), "r", encoding="utf-8") as mf:
        manifest = json.load(mf)

    print("=== Santa Gacha Desk V3: Rendering High-Res Textured PBR 3D Showcase ===")
    canvas = Image.new("RGB", (1920, 1080), (10, 14, 28))
    draw = ImageDraw.Draw(canvas)

    f_title = load_font(34, bold=True)
    f_sub = load_font(17, bold=False)
    f_sec = load_font(20, bold=True)
    f_card = load_font(15, bold=True)
    f_badge = load_font(13, bold=True)

    draw.text((34, 20), "Santa Gacha Desk V3 · High-Poly PBR 3D Asset Showcase", fill=(255, 224, 130), font=f_title)
    draw.text((34, 64), "Embedded 1024px Albedo + Normal + ORM + Emissive Maps | Botanical Masked Pine | Crystal Glass Dome | 3D Display Cabinet | Physical Unboxing", fill=(156, 214, 240), font=f_sub)
    draw.line([(34, 94), (1886, 94)], fill=(58, 86, 138), width=2)

    # ---- Left Hero Panel: Luxury Brass & Crystal Gacha Machine on Living Winter Eco-Diorama ----
    diorama = load_glb_primitives(os.path.join(models_dir, "eco_diorama_base.glb"))
    machine = load_glb_primitives(os.path.join(models_dir, "gacha_machine.glb"))
    knob = load_glb_primitives(os.path.join(models_dir, "gacha_knob.glb"))
    dome_a = load_glb_primitives(os.path.join(models_dir, "dome_capsules_a.glb"))
    dome_b = load_glb_primitives(os.path.join(models_dir, "dome_capsules_b.glb"))
    unbox_base = load_glb_primitives(os.path.join(models_dir, "unbox_gift_base_ssr.glb"))
    unbox_lid = load_glb_primitives(os.path.join(models_dir, "unbox_gift_lid_ssr.glb"))

    hero_img = render_meshes(
        [
            (diorama, (0.0, 0.0, 0.0), 1.0),
            (machine, (0.0, 0.022, 0.0), 1.0),
            (dome_a, (0.0, 0.022 + 0.246, 0.0), 1.0),
            (dome_b, (0.0, 0.022 + 0.246, 0.0), 1.0),
            (knob, (0.0, 0.022 + 0.112, 0.088), 1.0),
            (unbox_base, (0.165, 0.020, 0.125), 0.72),
            (unbox_lid, (0.165, 0.020 + 0.056 * 0.72 + 0.018, 0.125), 0.72),
        ],
        width=600, height=620, yaw_deg=-24.0, pitch_deg=17.0,
        bg_top=(14, 22, 46), bg_bot=(34, 22, 42), margin=0.88,
    )
    canvas.paste(hero_img, (34, 112))
    draw.rounded_rectangle([34, 112, 634, 732], radius=14, outline=(224, 178, 74), width=2)
    draw.text((52, 124), "Luxury Brass/Crystal Machine + Winter Eco-Diorama", fill=(255, 226, 140), font=f_sec)

    # ---- Bottom Left: Multi-Part Physical Unboxing Trio (R / SR / SSR mid-pop!) ----
    ub_r = load_glb_primitives(os.path.join(models_dir, "unbox_gift_base_r.glb"))
    ul_r = load_glb_primitives(os.path.join(models_dir, "unbox_gift_lid_r.glb"))
    ub_sr = load_glb_primitives(os.path.join(models_dir, "unbox_gift_base_sr.glb"))
    ul_sr = load_glb_primitives(os.path.join(models_dir, "unbox_gift_lid_sr.glb"))
    cap_b = load_glb_primitives(os.path.join(models_dir, "capsule_bottom.glb"))
    cap_t = load_glb_primitives(os.path.join(models_dir, "capsule_top_ssr.glb"))
    unbox_img = render_meshes(
        [
            (ub_r, (-0.115, 0.0, 0.0), 1.0),
            (ul_r, (-0.115, 0.072, 0.0), 1.0),
            (ub_sr, (0.0, 0.0, 0.0), 1.0),
            (ul_sr, (0.0, 0.078, 0.0), 1.0),
            (unbox_base, (0.115, 0.0, 0.0), 1.0),
            (unbox_lid, (0.115, 0.084, 0.0), 1.0),
            (cap_b, (0.0, 0.028, 0.088), 0.95),
            (cap_t, (0.0, 0.044, 0.088), 0.95),
        ],
        width=600, height=296, yaw_deg=-18.0, pitch_deg=18.0,
        bg_top=(18, 22, 42), bg_bot=(32, 20, 44), margin=0.86,
    )
    canvas.paste(unbox_img, (34, 750))
    draw.rounded_rectangle([34, 750, 634, 1046], radius=14, outline=(104, 212, 240), width=2)
    draw.text((52, 760), "Multi-Part Physical Unboxing (R Tartan / SR Foil / SSR Aurora + Split Capsule)", fill=(166, 232, 255), font=f_card)

    # ---- Center Hero Panel: True 3D Museum Display Cabinet populated with all 8 Figures! ----
    cabinet = load_glb_primitives(os.path.join(models_dir, "display_cabinet.glb"))
    fig_cache: Dict[str, List[dict]] = {}
    cab_items = [(cabinet, (0.0, 0.0, 0.0), 1.0)]
    for slot in manifest["displayCabinetSlots"]:
        fid = slot["figureId"]
        prims = load_glb_primitives(os.path.join(models_dir, f"{fid}.glb"))
        fig_cache[fid] = prims
        sx, sy, sz = slot["pos"]
        cab_items.append((prims, (sx, sy, sz), 1.45))

    cab_img = render_meshes(
        cab_items,
        width=540, height=934, yaw_deg=-15.0, pitch_deg=9.0,
        bg_top=(12, 18, 36), bg_bot=(26, 20, 38), margin=0.88,
    )
    canvas.paste(cab_img, (654, 112))
    draw.rounded_rectangle([654, 112, 1194, 1046], radius=14, outline=(224, 178, 74), width=2)
    draw.text((672, 124), "3D Museum Display Cabinet (8 Live Shelf Slots)", fill=(255, 226, 140), font=f_sec)

    # ---- Right Panel: Photorealistic Pine Tree Hero + 7 Upgraded Collectibles Grid ----
    tree_img = render_meshes(
        [(fig_cache["fig_aurora_tree"], (0.0, 0.0, 0.0), 1.0)],
        width=332, height=455, yaw_deg=-26.0, pitch_deg=14.0,
        bg_top=(14, 26, 48), bg_bot=(24, 34, 46), margin=0.86,
    )
    canvas.paste(tree_img, (1214, 112))
    draw.rounded_rectangle([1214, 112, 1546, 567], radius=12, outline=(72, 232, 228), width=2)
    draw.text((1228, 122), "HERO: Photorealistic Pine Tree", fill=(120, 250, 244), font=f_card)
    draw.text((1228, 144), "6-Tier Masked Fronds + Snow + Lights", fill=(185, 220, 240), font=f_badge)

    cards = [
        ("fig_golden_sleigh", "Golden Sleigh", "SSR", (72, 232, 228), 1562, 112, 324, 220),
        ("fig_mini_cabin",    "Alpine Cabin",  "SR",  (248, 198, 78), 1562, 347, 324, 220),
        ("fig_nutcracker",    "Nutcracker",    "SR",  (248, 198, 78), 1214, 583, 215, 224),
        ("fig_reindeer",      "Rudolph",       "SR",  (248, 198, 78), 1441, 583, 215, 224),
        ("fig_gingerbread",   "Gingerbread",   "R",   (150, 200, 248), 1668, 583, 218, 224),
        ("fig_snowman",       "Snowman",       "R",   (150, 200, 248), 1214, 822, 215, 224),
        ("fig_candy_bell",    "Candy Bell",    "R",   (150, 200, 248), 1441, 822, 215, 224),
        ("display_pedestal",  "Walnut Plinth", "BASE",(214, 178, 112), 1668, 822, 218, 224),
    ]
    for fid, label, tier, col, x, y, w, h in cards:
        prims = fig_cache[fid] if fid in fig_cache else load_glb_primitives(os.path.join(models_dir, f"{fid}.glb"))
        img = render_meshes([(prims, (0.0, 0.0, 0.0), 1.0)], width=w, height=h, yaw_deg=-26.0, pitch_deg=17.0, bg_top=(18, 24, 44), bg_bot=(32, 24, 44), margin=0.82)
        canvas.paste(img, (x, y))
        draw.rounded_rectangle([x, y, x + w, y + h], radius=10, outline=col, width=2)
        draw.text((x + 10, y + 8), f"[{tier}] {label}", fill=col, font=f_badge)

    out_path = os.path.join(docs_dir, "showcase_preview.png")
    canvas.save(out_path, format="PNG")
    print(f"  [OK] Saved V3 Textured Showcase -> {out_path} ({os.path.getsize(out_path) / 1024:.1f} KB)")


if __name__ == "__main__":
    main()
