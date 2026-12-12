#!/usr/bin/env python3
"""
Procedural 1024x1024 Layered Spatial Icon Generator (PICO OS 6 Ready)
Project: Santa Gacha Desk (《圣诞盲盒扭蛋机 MR》)
License: CC0 1.0 Universal

Generates:
- assets-src/icons/icon_bg.png (1024x1024 cozy aurora holiday backdrop)
- assets-src/icons/icon_fg.png (1024x1024 crisp vintage red-and-gold gacha machine + capsules)
- assets-src/icons/icon_preview_composite.png (1024x1024 Vibe Lab store icon)
- Mirrors into Android res/drawable/icon_3d_layer_0.png, icon_3d_layer_1.png,
  icon_3d_sdf_0.png, icon_3d_sdf_1.png, ic_launcher_foreground.png,
  and res/mipmap-xxxhdpi/ic_spatial_launcher.png.
"""

from __future__ import annotations

import math
import os
import shutil
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

SIZE = 1024


def make_bg() -> Image.Image:
    y, x = np.mgrid[0:SIZE, 0:SIZE].astype(np.float32)
    nx = (x - SIZE * 0.5) / (SIZE * 0.5)
    ny = (y - SIZE * 0.5) / (SIZE * 0.5)
    rad = np.sqrt(nx * nx + ny * ny)

    # Rich festive midnight-aurora to warm ruby radial glow
    r = np.clip(22 + 95 * np.exp(-rad * 1.45) + 42 * np.exp(-((nx + 0.3) ** 2 + (ny + 0.55) ** 2) * 3.0), 0, 255)
    g = np.clip(30 + 62 * np.exp(-rad * 1.35) + 125 * np.exp(-((nx - 0.28) ** 2 + (ny + 0.42) ** 2) * 2.5), 0, 255)
    b = np.clip(64 + 85 * np.exp(-rad * 1.20) + 115 * np.exp(-((nx - 0.20) ** 2 + (ny + 0.35) ** 2) * 2.2), 0, 255)

    arr = np.stack([r, g, b, np.full_like(r, 255.0)], axis=-1).astype(np.uint8)
    img = Image.fromarray(arr, mode="RGBA")
    draw = ImageDraw.Draw(img, "RGBA")

    # Soft bokeh snow & golden stars in background
    rng = np.random.default_rng(202512)
    for _ in range(55):
        cx = int(rng.integers(60, SIZE - 60))
        cy = int(rng.integers(60, SIZE - 60))
        rr = int(rng.integers(5, 22))
        alpha = int(rng.integers(45, 130))
        col = (255, 232, 160, alpha) if rng.random() > 0.55 else (210, 245, 255, alpha)
        draw.ellipse((cx - rr, cy - rr, cx + rr, cy + rr), fill=col)

    # Subtle golden circular frame halo
    draw.ellipse((56, 56, SIZE - 56, SIZE - 56), outline=(255, 215, 108, 120), width=10)
    return img.filter(ImageFilter.GaussianBlur(radius=1.2))


def make_fg() -> Image.Image:
    img = Image.new("RGBA", (SIZE, SIZE), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img, "RGBA")
    cx = SIZE // 2

    # Subtle drop shadow beneath machine
    draw.ellipse((230, 815, 794, 895), fill=(15, 10, 22, 130))

    # --- 1. Glass Dome (center y = 395, radius = 218) ---
    dome_r = 218
    dome_y = 390
    draw.ellipse(
        (cx - dome_r, dome_y - dome_r, cx + dome_r, dome_y + dome_r),
        fill=(195, 236, 255, 120),
        outline=(240, 250, 255, 235),
        width=12,
    )

    # Colorful blind-box capsules nested inside the glass dome
    capsules = [
        (cx - 88, dome_y + 72, 62, (230, 56, 72), (248, 250, 255)),
        (cx + 88, dome_y + 72, 62, (28, 175, 112), (255, 210, 86)),
        (cx, dome_y + 84, 66, (44, 232, 222), (255, 206, 72)),
        (cx - 56, dome_y - 12, 58, (255, 198, 66), (220, 42, 60)),
        (cx + 60, dome_y - 14, 58, (158, 106, 255), (255, 224, 112)),
        (cx, dome_y - 88, 54, (255, 108, 165), (248, 250, 255)),
    ]
    for px, py, r, top_c, bot_c in capsules:
        draw.pieslice((px - r, py - r, px + r, py + r), 180, 360, fill=(*top_c, 255))
        draw.pieslice((px - r, py - r, px + r, py + r), 0, 180, fill=(*bot_c, 255))
        draw.line((px - r, py, px + r, py), fill=(255, 240, 190, 255), width=7)
        draw.ellipse((px - r, py - r, px + r, py + r), outline=(255, 255, 255, 180), width=4)

    # Specular glass highlight arc
    draw.arc(
        (cx - dome_r + 24, dome_y - dome_r + 24, cx + dome_r - 24, dome_y + dome_r - 24),
        start=200,
        end=260,
        fill=(255, 255, 255, 220),
        width=18,
    )

    # --- 2. Vintage Red & Gold Crown Lid + Star Finial ---
    draw.rounded_rectangle((cx - 148, 152, cx + 148, 204), radius=24, fill=(214, 34, 48, 255), outline=(255, 208, 76, 255), width=8)
    draw.rounded_rectangle((cx - 170, 190, cx + 170, 218), radius=14, fill=(250, 252, 255, 255))
    # Golden star finial on top
    star_pts = []
    for i in range(10):
        ang = -math.pi * 0.5 + i * math.pi / 5.0
        rad = 64 if i % 2 == 0 else 28
        star_pts.append((cx + math.cos(ang) * rad, 118 + math.sin(ang) * rad))
    draw.polygon(star_pts, fill=(255, 216, 78, 255), outline=(255, 248, 200, 255))

    # --- 3. Crimson Vintage Machine Base & Golden Collar ---
    draw.rounded_rectangle((cx - 195, 558, cx + 195, 606), radius=20, fill=(246, 194, 62, 255), outline=(255, 236, 150, 255), width=6)
    base_poly = [(cx - 182, 602), (cx + 182, 602), (cx + 220, 825), (cx - 220, 825)]
    draw.polygon(base_poly, fill=(208, 28, 42, 255), outline=(250, 196, 62, 255))
    draw.rounded_rectangle((cx - 242, 815, cx + 242, 862), radius=22, fill=(242, 188, 56, 255), outline=(255, 238, 160, 255), width=6)

    # Front chrome plate + golden crank dial
    draw.rounded_rectangle((cx - 94, 628, cx + 94, 795), radius=22, fill=(226, 234, 246, 255), outline=(248, 198, 72, 255), width=7)
    # Turn knob
    ky = 690
    draw.ellipse((cx - 56, ky - 56, cx + 56, ky + 56), fill=(248, 196, 60, 255), outline=(188, 128, 24, 255), width=6)
    draw.rounded_rectangle((cx - 58, ky - 18, cx + 58, ky + 18), radius=14, fill=(255, 224, 108, 255), outline=(180, 120, 22, 255), width=5)
    draw.ellipse((cx - 20, ky - 20, cx + 20, ky + 20), fill=(242, 34, 58, 255), outline=(255, 235, 180, 255), width=4)
    # Chute opening
    draw.rounded_rectangle((cx - 54, 744, cx + 54, 788), radius=12, fill=(46, 16, 24, 255), outline=(245, 194, 62, 255), width=4)

    # Sparkle stars around hero machine
    for sx, sy, sr in [(188, 250, 28), (835, 278, 34), (805, 650, 24)]:
        pts = [
            (sx, sy - sr), (sx + sr * 0.28, sy - sr * 0.28),
            (sx + sr, sy), (sx + sr * 0.28, sy + sr * 0.28),
            (sx, sy + sr), (sx - sr * 0.28, sy + sr * 0.28),
            (sx - sr, sy), (sx - sr * 0.28, sy - sr * 0.28),
        ]
        draw.polygon(pts, fill=(255, 244, 185, 245))

    return img


def make_sdf_mask(img: Image.Image) -> Image.Image:
    """Create a smooth grayscale SDF-like mask from alpha channel."""
    alpha = img.getchannel("A")
    blurred = alpha.filter(ImageFilter.GaussianBlur(radius=10))
    return Image.merge("RGBA", (blurred, blurred, blurred, alpha))


def main() -> None:
    script_dir = os.path.dirname(os.path.abspath(__file__))
    project_root = os.path.dirname(script_dir)
    icons_dir = os.path.join(script_dir, "icons")
    drawable_dir = os.path.join(project_root, "app", "app", "src", "main", "res", "drawable")
    mipmap_dir = os.path.join(project_root, "app", "app", "src", "main", "res", "mipmap-xxxhdpi")
    os.makedirs(icons_dir, exist_ok=True)
    os.makedirs(drawable_dir, exist_ok=True)
    os.makedirs(mipmap_dir, exist_ok=True)

    bg = make_bg()
    fg = make_fg()
    comp = Image.alpha_composite(bg, fg)

    bg_path = os.path.join(icons_dir, "icon_bg.png")
    fg_path = os.path.join(icons_dir, "icon_fg.png")
    comp_path = os.path.join(icons_dir, "icon_preview_composite.png")

    bg.save(bg_path, "PNG")
    fg.save(fg_path, "PNG")
    comp.save(comp_path, "PNG")

    # Mirror into Android Spatial 3D icon resources
    shutil.copy2(bg_path, os.path.join(drawable_dir, "icon_3d_layer_0.png"))
    shutil.copy2(fg_path, os.path.join(drawable_dir, "icon_3d_layer_1.png"))
    make_sdf_mask(bg).save(os.path.join(drawable_dir, "icon_3d_sdf_0.png"), "PNG")
    make_sdf_mask(fg).save(os.path.join(drawable_dir, "icon_3d_sdf_1.png"), "PNG")
    fg.resize((432, 432), Image.LANCZOS).save(os.path.join(drawable_dir, "ic_launcher_foreground.png"), "PNG")
    comp.resize((512, 512), Image.LANCZOS).save(os.path.join(mipmap_dir, "ic_spatial_launcher.png"), "PNG")

    print("=== Santa Gacha Desk: Generated 1024x1024 Layered Spatial Icons ===")
    for p in (bg_path, fg_path, comp_path):
        print(f"  [OK] {os.path.basename(p)} ({os.path.getsize(p) / 1024:.1f} KB)")


if __name__ == "__main__":
    main()
