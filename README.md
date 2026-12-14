# 🎁 圣诞盲盒扭蛋机 MR | Santa Gacha Desk (V4.1)

> **PICO × TRAE「圣诞空间奇境」Vibe Coding 空间应用征集赛 · 旗舰参赛作品**
> **参加「圣诞空间奇境」征集赛** · Package: `com.picoapp.santagachadesk` · PICO OS 6 Mixed Reality (`StageStyle.Mixed` + `UpperLimbRenderMode.Visible` + Native `eye_hand` Eye-Gaze)

![Santa Gacha Desk V4.1 High-Poly PBR Showcase](docs/showcase_preview.png)

### 📸 PICO OS 6 实机/模拟器混合现实截图 | Live PICO OS 6 MR Captures

| 博物馆级 3D 扭蛋生态盘 + 珍宝展柜 + 原生空间玻璃 UI | 实时拆盒开箱 + 8 款手办收藏与 6DoF 房间定格 |
| :---: | :---: |
| ![Live PICO OS 6 Overview](docs/emu_live_overview.png) | ![Live PICO OS 6 Unboxed](docs/emu_live_unboxed.png) |

---

## ✨ V4.1 旗舰产品亮点 | Highlights

把真实书桌与客厅变成一座 **博物馆级 MR 圣诞盲盒扭蛋生态馆**！支持 **PICO OS 6 原生眼手协同 (`eye_hand` 眼动凝视 + 捏合)** 与 **双手裸手/手柄**，扭动鎏金旋钮、真实拆开缎带礼盒、在 3D 实景珍宝展柜欣赏 8 款高精 PBR 圣诞手办，并永久定格摆放在真实房间的任意角落！

- **🌲 高精 PBR 材质 + 冬日微缩生态盘 + HDR 工作室光照 (Photorealistic PBR & Eco-Diorama)**：
  - 26 个 100% 原创程序化高模 PBR `.glb` 资产（内嵌 1024px Albedo + Normal + ORM + Emissive 贴图，`KHR_materials_clearcoat`/`ior`/`sheen`/`anisotropy`/`emissive_strength`），配合本地 `holiday_studio.hdr` 工作室 IBL 反射与零黑影柔光布光。
  - 复古红金黄铜玻璃穹顶扭蛋机坐落于覆盖雪坡、4 棵多层拟真霜雪松树与暖光维多利亚雪夜路灯的冬日微缩生态盘 (`eco_diorama_base.glb`) 之上。
- **🏛️ 实体 3D 博物馆珍宝展柜 (`display_cabinet.glb`)**：
  - 三层黑胡桃木与拉丝黄铜实体展柜（顶部 SSR 鎏金穹顶、中层 SR 星耀画廊、底层 R 经典雪屋），内置 3 路暖白层板博物馆补光。
  - 已解锁的 8 款圣诞手办在对应展位 **真实 3D 匀速自转展示**，轻点展柜内任意已解锁藏品（或底部「取物」键）即可将其取出并自由摆放进真实客厅！
- **🎀 多段式物理「真实拆礼盒」仪式 (Physical Multi-Part Unboxing)**：
  - 旋转黄铜旋钮 → 分体金属扭蛋滚落绒面托盘 + 丝绒格子/金箔/极光全息多部件礼盒浮现 → 眼手捏合/轻点拆盒 → 丝带盒盖掀飞旋转 + 稀有度光柱冲天 + 分级 GPU 粒子烟花 + 3D 手办从盒中升起并弹出圣诞好运签！
- **🧊 PICO OS 6 原生空间玻璃 UI + `eye_hand` 眼手协同**：
  - 居中悬浮 VisionOS / PICO OS 6 原生磨砂玻璃灵动操作栏 (`Material.Regular` / `Material.Thick`)，采用高对比深炭墨排版、66dp+ 眼动友好大按键 (`单抽` · `十连` · `拆盒/取物` · `声音` · `纯净`)，零边缘裁切、一键进入纯净拍大片模式。
- **📍 全屋 6DoF 永久空间锚定 (`WorldTrackingManager` + 原子 JSON 持久化)**：
  - 摆放进真实房间的 3D 手办挂载于独立的世界根 (`worldPlacedRoot`)，支持空间自由拖拽与双手旋转；每次落位自动原子写入 6DoF 坐标并绑定硬件 `WorldAnchor`，**切换尺度、走动或重启应用后 100% 精准原位还原，永不飘移打散**！

---

## 🎮 交互指南 | Controls (`eye_hand` / Hand Tracking / Controller)

| 交互目标 | 眼手协同 (`eye_hand`) / 裸手 / 手柄 | 触发效果 |
| --- | --- | --- |
| **底部居中原生玻璃栏** | 眼动凝视 + 捏合 / Trigger 点击 | `单抽`、`十连`、`拆盒/取物`、`声音`、`纯净`（隐藏全部面板拍大片） |
| **金色旋钮 / 扭蛋机** | 凝视捏合 / 拖拽 | 360° 机械棘轮旋转旋钮，掉落分体扭蛋与多部件物理礼盒 |
| **托盘扭蛋 / 缎带礼盒** | 凝视捏合 / 轻点 | 掀飞丝带盒盖，触发 R/SR/SSR 光柱与烟花粒子爆发并解锁手办 |
| **3D 珍宝展柜藏品** | 凝视捏合 / 轻点 | 将已解锁的 3D 手办直接取出投放到真实房间中 |
| **房间内 3D 手办** | 捏住拖拽 / 双手旋转 / 轻点 | 全屋自由 6DoF 摆放（重启自动还原）、轻点触发跳跃旋转舞蹈与空间铃音 |

---

## 🧱 技术架构 | Architecture

- **SDK & Stack**: PICO Spatial SDK `6.3.4` (`com.pico.spatial:bom:6.3.4`), Android API 35 (`arm64-v8a`), Kotlin `2.1.20`, Jetpack Compose Spatial UI (`PicoTheme`, `SpatialView`, `AttachmentPanelStyle(Material.Regular/Thick)`), `WorldTrackingManager`.
- **核心模块 (`app/app/src/main/java/com/picoapp/santagachadesk/`)**:
  - `contract/GachaContract.kt`: 纯 JVM 状态、8 款手办与展柜 8 展位精确坐标定义。
  - `core/GachaEngine.kt`: 权重随机、3 抽 SR / 5 抽 SSR 硬保底、未收录优先与圣诞好运签引擎。
  - `core/GachaPersistence.kt` & `core/GachaStore.kt`: 单向数据流 MVI 状态与原子 `.tmp -> rename` 6DoF JSON 持久化。
  - `scene/RoomAnchorManager.kt`: 双层持久化桥接（JSON 秒级还原 + PICO OS 6 `WorldTrackingManager` 硬件 `WorldAnchor` 绑定）。
  - `scene/GachaStageController.kt` & `GachaAnimationSystem`: 并行 IO 加载 26 个 PBR `.glb` + HDR IBL 反射、3 层博物馆补光、物理开箱与 3 独立世界根隔离 (`machineStageRoot` / `cabinetRoot` / `worldPlacedRoot`)。
  - `audio/SpatialAudioController.kt`: 立体声八音盒 BGM + 8 路单声道 3D HRTF 音效池。
  - `ui/NativeGlassPanels.kt`: 高对比深炭墨原生 PICO OS 6 空间玻璃操作栏、珍宝柜顶栏与开箱横幅。

---

## 🛠️ 本地构建与验证 | Build & Verification

在 Windows PowerShell 5.1 中运行：

```powershell
# 1. 激活独立工具链（JDK 21 / Android SDK 35 / Gradle Home）
. d:\workspace\antiWorkspace\picoApp\env\activate.ps1

# 2. 校验全部 V3/V4 PBR 3D 模型、HDR 贴图、空间音频与图标资产（可选）
python .\assets-src\validate_assets.py

# 3. 运行全部 15 项 JVM 单元测试并构建 Debug APK
Set-Location .\app
.\gradlew.bat testDebugUnitTest assembleDebug --no-daemon
```

构建产物：`app/app/build/outputs/apk/debug/app-debug.apk`

---

## 🏆 Vibe Lab 参赛信息 | Event Info

- **活动名称**: PICO × TRAE「圣诞空间奇境」Vibe Coding 空间应用征集赛
- **版本说明关键字**: `参加「圣诞空间奇境」征集赛`
- **推荐宣传话题**: `#PICO×TRAE圣诞空间奇境# #VibeCoding# #PICOSpacePro# #MR#`
- **发布配置**: 详见 [`vibelab.yaml`](vibelab.yaml) 与 [`docs/vibelab-checklist.md`](docs/vibelab-checklist.md)
