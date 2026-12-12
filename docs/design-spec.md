# 《圣诞盲盒扭蛋机 MR》(Santa Gacha Desk) — Design Specification

## 1. Product Vision & Viral Loop
`Santa Gacha Desk` is engineered specifically for PICO OS 6 Mixed Reality (`StageStyle.Mixed` + `UpperLimbRenderMode.Visible`) to maximize:
1. **3-second Short-Video Hook**: A gleaming vintage crimson-and-gold glass-dome gacha machine sitting directly on the creator's real desk, with real segmented hands visibly cranking the dial and cracking open glowing blind-box capsules.
2. **Guaranteed Emotional Peak (Draws 1–5)**: Hard SR pity at draw #3 and hard SSR pity at draw #5 guarantee that every short recording session hits an SR sparkle and an SSR full-room aurora firework climax.
3. **Personal UGC & Remix Replayability**: Every unboxed 3D figure can be dragged freely across the user's real desk/room and tapped to dance, paired with one-tap **「📷 纯净拍大片模式」(Clean Record Mode)** so other PICO users can effortlessly record and share their own desk makeovers.

---

## 2. Core Gameplay State Machine (`GachaStore`)
```
IDLE ──(RequestSingleDraw / RequestTenPull / Tap or Drag Knob)──> CRANKING
CRANKING ──(0.72s dial turn + chute roll completes)──> CAPSULE_READY
CAPSULE_READY ──(Tap/Pinch Capsule or "拆开盲盒" CTA)──> UNBOXING
UNBOXING ──(0.55s particle burst + figure spawn hop)──> (Pending queue ? CRANKING : IDLE)
```

### Probability & Pity System (`GachaEngine`)
- **Base Weights**: `R = 62%`, `SR = 28%`, `SSR = 10%`
- **Hard SR+ Pity**: Every 3rd draw without SR/SSR guarantees at least `SR` (`GachaConstants.SR_HARD_PITY = 3`).
- **Hard SSR Pity**: Every 5th draw without SSR guarantees `SSR` (`GachaConstants.SSR_HARD_PITY = 5`).
- **Soft Duplicate Protection**: Within the rolled rarity tier, uncollected figures are prioritized until the tier is completed.
- **Full-Room Aurora Celebration Unlock**: Automatically unlocked & activated upon collecting `>= 3` unique figures OR pulling any `SSR` figure.

---

## 3. Collectible Catalog & 3D Asset Budget

| Asset File | Tier / Role | Triangles | Visual Identity |
| --- | --- | ---: | --- |
| `gacha_machine.glb` | Hero Machine | 3,412 | Vintage red & gold glass dome with 9 nested capsules, chrome chute & star crown |
| `gacha_knob.glb` | Interactive Dial | 476 | Centered Z-axis golden turn-dial with ruby jewel |
| `capsule_r.glb` | R Capsule | 944 | Ice-silver & crimson blind-box capsule |
| `capsule_sr.glb` | SR Capsule | 944 | Metallic gold & emerald shimmer capsule |
| `capsule_ssr.glb` | SSR Capsule | 1,220 | Aurora cyan & gold capsule with floating star crown |
| `fig_gingerbread.glb` | R Collectible | 1,790 | Smiling gingerbread cookie with tilted Santa hat & bow tie |
| `fig_snowman.glb` | R Collectible | 1,506 | Chubby snowman with carrot nose, crimson scarf & top hat |
| `fig_candy_bell.glb` | R Collectible | 1,528 | Golden jingle bell paired with peppermint candy cane & bow |
| `fig_nutcracker.glb` | SR Collectible | 1,504 | Royal red-and-gold nutcracker soldier with shako hat & scepter |
| `fig_reindeer.glb` | SR Collectible | 2,172 | Rudolph reindeer with glowing ruby nose & golden antlers |
| `fig_mini_cabin.glb` | SR Collectible | 540 | Snow-roofed alpine log cabin with glowing warm windows & pine |
| `fig_aurora_tree.glb` | SSR Collectible | 1,988 | Crystalline aurora Christmas tree with spiral gold garland & halo star |
| `fig_golden_sleigh.glb` | SSR Collectible | 872 | Ornate gilded Santa sleigh packed with glowing presents |
| `display_pedestal.glb` | Showcase Base | 600 | Mahogany & brushed gold coaster with velvet pad & golden snowflake |
| **Total Library** | **14 Models** | **19,496** | **All <= 3,500 tris/model; buttery 72/90Hz mobile XR** |

---

## 4. Spatial Audio & Particle Budgets
- **Spatial Audio (`SpatialAudioController`)**:
  - 1 × Stereo looping `ChannelAudioComponent` (`bgm_gacha_cozy.wav`, 48kHz 16-bit PCM).
  - 8 × Mono 3D HRTF `ObjectAudioComponent` pools (14 pooled SFX controllers total).
  - **Total active `AudioPlayerController` count**: `15 / 40` SDK cap (zero runtime allocations).
- **GPU Particles (`GachaParticleEffects`)**:
  - Tiered unbox burst emitter (max 120 particles) + 2 SSR firework emitters (max 120 each) + continuous aurora snowfall (90 ambient / 240 celebration).
  - Strictly mutates `ParticleComponent.mainSimulation` in place per PICO Spatial SDK 6.3.4 requirements.
