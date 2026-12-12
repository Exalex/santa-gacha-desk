# Vibe Lab Submission & Competition QA Checklist (`santa-gacha-desk`)

## 1. Technical & SDK Compliance
- [x] **Package ID**: `com.picoapp.santagachadesk` (`compileSdk = 35`, `minSdk = 35`, `targetSdk = 35`, `arm64-v8a`)
- [x] **PICO Spatial SDK**: `com.pico.spatial:bom:6.3.4` with stock Compose exclusions preserved in `app/app/build.gradle.kts`
- [x] **MR Stage Configuration**: `StageStyle.Mixed` (`pico.spatial.stage.style = "1"`) + `UpperLimbRenderMode.Visible` (`pico.spatial.stage.upperlimb = "1"` + runtime `LocalStageUpperLimbRenderModelManager`)
- [x] **Separate PointerInput Modifiers**: `detectSpatialTapGesture` and `detectSpatialDragGesture` bound in separate `.pointerInput(Unit)` blocks
- [x] **Audio Controller Limit**: `15` pre-allocated pooled controllers (well within SDK 40-instance cap), stereo BGM + mono point-source SFX
- [x] **100% Original Assets**: All 14 `.glb` models, 9 `.wav` files, and 1024×1024 layered icons generated via `assets-src/*.py` and validated by `assets-src/validate_assets.py`
- [x] **Automated Tests & APK Build**: `.\gradlew.bat testDebugUnitTest assembleDebug` passes cleanly

## 2. Competition Submission Requirements (PICO × TRAE「圣诞空间奇境」)
- [x] `vibelab.yaml` prepared with `version.notes` containing **`参加「圣诞空间奇境」征集赛`**
- [x] `vibelab.yaml` icon pointed to 1024×1024 `assets-src/icons/icon_preview_composite.png`
- [ ] Push `projects/santa-gacha-desk` to GitHub repository and record full 40-char Commit SHA
- [ ] Fill `build.repo_url` in `vibelab.yaml` (if private repo, attach Vibe Lab Deploy Key)
- [ ] Capture 2560×1440 MR headset landscape cover + 3–5 in-headset screenshots (use **📷 纯净拍大片模式**!) and populate `app.landscape` & `app.detail_images`
- [ ] Submit to Vibe Lab before **2026-12-24** (recommended target: **2026-12-18 / 12-19**)

## 3. Viral Short-Video Shooting Checklist (12/20 – 01/05)
- [ ] Turn on **📷 纯净拍大片模式** after cranking or keep the sleek floating fortune banner for the first 3-second hook
- [ ] Shoot the **5-draw pity SSR reveal** showing real hand cranking knob -> glowing aurora capsule pop -> full-room aurora snowfall & fireworks
- [ ] Drag 3–5 unboxed Christmas figures next to a real keyboard/coffee mug and tap them to dance for the ending desk-makeover shot
- [ ] Publish across Douyin / Xiaohongshu / Bilibili / WeChat Channels with required tags:
  `#PICO×TRAE圣诞空间奇境# #VibeCoding# #PICOSpacePro# #MR#`
