# 🎁 圣诞盲盒扭蛋机 MR | Santa Gacha Desk

> **PICO × TRAE「圣诞空间奇境」Vibe Coding 空间应用征集赛 · 旗舰参赛作品**
> **参加「圣诞空间奇境」征集赛** · Package: `com.picoapp.santagachadesk` · PICO OS 6 Mixed Reality (`StageStyle.Mixed` + `UpperLimbRenderMode.Visible`)

![Santa Gacha Desk V3 High-Poly PBR 3D Showcase](docs/showcase_preview.png)

### 📸 PICO OS 6 实机 MR 渲染画面（V3 高精 PBR 扭蛋机 + 实木玻璃珍宝柜）

![V3实机扭蛋机与手办展柜](docs/v3_live_mr_gacha.jpg)

---

## ✨ 产品亮点 | Highlights

把真实书桌变成一座复古红金 **MR 圣诞盲盒扭蛋机**！无需手柄，伸出真实双手即可扭动鎏金旋钮、掉落发光扭蛋、捏碎拆箱触发分级圣诞烟花，并把 8 款原创 3D 圣诞手办自由摆放在真实书桌与客厅的任意角落。

- **🎡 真实手感扭蛋循环 (Crank & Dispense)**：裸手捏合/轻点/拖拽复古金色旋钮 (`gacha_knob.glb`)，或一键 **「🎲 单抽扭蛋 / 🎉 10连狂欢」**，旋钮 360° 顺滑转动并伴随机械棘轮空间音效，发光扭蛋沿滑道弹跳落入托盘。
- **💥 分级盲盒拆箱 + 圣诞好运签 (Tiered Unbox & Viral Fortune Hooks)**：轻点或捏碎托盘上的 R / SR / SSR 扭蛋触发分级 GPU 粒子爆发（R 银白初雪、SR 暖金星雨、SSR 全屋极光烟花齐放），并弹出专属圣诞好运签（如 `👑 今日圣诞欧皇附体！全屋极光为你点亮！`），天然适配短视频开箱爆款钩子。
- **🧸 8 款 100% 原创 3D 圣诞手办自由摆桌 (Free Desk Decorating)**：
  - **R 经典款 (3)**：姜饼人曲奇 (`fig_gingerbread`)、礼帽小雪人 (`fig_snowman`)、拐杖糖金铃 (`fig_candy_bell`)
  - **SR 闪耀款 (3)**：皇家胡桃夹子 (`fig_nutcracker`)、红鼻鲁道夫 (`fig_reindeer`)、雪顶暖屋 (`fig_mini_cabin`)
  - **SSR 极光典藏 (2)**：极光水晶树 (`fig_aurora_tree`)、鎏金圣诞雪橇 (`fig_golden_sleigh`)
  - 每款手办均具备 `CollisionComponent` + `InteractableComponent` + `HoverEffectComponent`，支持**空间自由拖拽摆放**及**轻点触发跳舞 + 空间铃音**！
- **🎯 爽感保底 + 全屋极光飘雪庆典 (Smart Pity & Room Celebration)**：
  - **3 抽必出 SR+、5 抽必出 SSR** 硬保底 + 未解锁优先机制，确保前 3–5 抽必定高潮迭起。
  - 集齐 **≥ 3 款不同手办**或**任意抽中 SSR** 即可解锁并点亮 **「🌌 全屋圣诞极光飘雪庆典」**。
- **📷 一键「纯净拍大片模式」+ 桌面/全屋无感切换**：支持 **桌面摆件 ↔ 全屋奇境** 丝滑缩放过渡；点击 **「📷 纯净拍大片」** 一键隐藏全部 UI 面板，轻松拍摄高颜值 MR 第一视角短视频与玩家二创视频！

---

## 🎮 交互指南 | Controls

| 交互目标 | 裸手手势 (Hand Tracking) | 手柄 / 射线 (Controller / Gaze) | 触发效果 |
| --- | --- | --- | --- |
| **金色旋钮 / 机身** | 捏合轻点或拖拽 | Trigger 点选 | 360° 旋转旋钮，掉落 R / SR / SSR 盲盒扭蛋 |
| **托盘发光扭蛋** | 捏合轻点 | Trigger 点选 | 拆开盲盒，爆发分级 GPU 粒子 + 弹出好运签 + 生成 3D 手办 |
| **桌面 3D 手办** | 捏住自由拖拽 | Grip / Trigger 拖拽 | 自由摆放在真实书桌/客厅任意位置 |
| **桌面 3D 手办** | 轻点 | Trigger 轻点 | 触发手办开心跳跃旋转舞蹈 + 3D 空间清脆音效 |
| **左侧控台面板** | 戳击 / 射线点击 | Trigger 点击 | 单抽、10连、桌面/全屋切换、极光庆典开关、纯净拍大片模式 |
| **右侧图鉴面板** | 戳击 / 射线点击 | Trigger 点击 | 查看 8 款收集进度与保底计数、一键整齐陈列、清空桌面 |

---

## 🧱 技术架构 | Architecture

- **SDK & Stack**: PICO Spatial SDK `6.3.4` (`com.pico.spatial:bom:6.3.4`), Android API 35 (`arm64-v8a`), Kotlin `2.1.20`, Jetpack Compose Spatial UI (`PicoTheme`, `SpatialView`, `AttachmentPanel`).
- **核心模块 (`app/app/src/main/java/com/picoapp/santagachadesk/`)**:
  - `contract/GachaContract.kt`: 纯 JVM 状态、手办图鉴、资源清单与动作定义。
  - `core/GachaEngine.kt`: 概率权重、3抽SR / 5抽SSR 硬保底、软防重复与好运签生成器。
  - `core/GachaStore.kt`: 单向数据流 MVI 状态容器 (`StateFlow<GachaState>`)。
  - `scene/GachaStageController.kt` & `GachaAnimationSystem`: ECS 3D 场景控制、旋钮动画、滑道弹跳、手办自由拖拽与跳跃舞蹈系统。
  - `scene/GachaParticleEffects.kt`: 基于 `ParticleComponent` 的分级拆箱爆发与全屋极光飘雪系统。
  - `audio/SpatialAudioController.kt`: 立体声八音盒 BGM (`ChannelAudioComponent`) + 8 路单声道 3D HRTF 音效池 (`ObjectAudioComponent`，严格控制在 20 路控制器以内)。
  - `ui/`: `GachaControlPanel.kt`、`CollectionBookPanel.kt`、`FortuneRevealBanner.kt`。

---

## 🎨 100% 原创 CC0 资产 | Original Procedural Assets

所有 3D 模型、空间音频与分层图标均由 `assets-src/` 下的 Python 脚本 100% 原创程序化生成（CC0 1.0，无第三方版权风险）：

- **14 个低模 PBR `.glb` 模型** (`assets-src/generate_glb.py`，总计 19,496 三角面，远低于移动 XR 72/90Hz 渲染预算)
- **9 条 48kHz 16-bit `.wav` 空间音频** (`assets-src/synth_audio.py`，1 条立体声八音盒 BGM + 8 条单声道 3D 点声源 SFX)
- **1024×1024 分层空间图标** (`assets-src/generate_icons.py`) + **多角度 3D 实模渲染展示图** (`assets-src/render_showcase.py` -> `docs/showcase_preview.png`)

---

## 🛠️ 本地构建与验证 | Build & Verification

在 Windows PowerShell 5.1 中运行：

```powershell
# 1. 激活独立工具链（JDK 21 / Android SDK 35 / Gradle Home）
. d:\workspace\antiWorkspace\picoApp\env\activate.ps1

# 2. 重新生成并校验全部 3D / 音频 / 图标资产（可选）
python .\assets-src\validate_assets.py

# 3. 运行 JVM 单元测试并构建 Debug APK
Set-Location .\app
.\gradlew.bat testDebugUnitTest assembleDebug
```

构建产物：`app/app/build/outputs/apk/debug/app-debug.apk`

---

## 🏆 Vibe Lab 参赛信息 | Event Info

- **活动名称**: PICO × TRAE「圣诞空间奇境」Vibe Coding 空间应用征集赛
- **版本说明关键字**: `参加「圣诞空间奇境」征集赛`
- **推荐宣传话题**: `#PICO×TRAE圣诞空间奇境# #VibeCoding# #PICOSpacePro# #MR#`
- **发布配置**: 详见 [`vibelab.yaml`](vibelab.yaml) 与 [`docs/vibelab-checklist.md`](docs/vibelab-checklist.md)
