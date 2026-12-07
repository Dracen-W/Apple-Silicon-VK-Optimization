<img src="common/src/main/resources/assets/asvo/icon.png" width="76" align="right" alt="ASVO Icon" />

# Apple Silicon VK Optimization (`asvo`)

[English](README.md) | **简体中文**

专为 **Apple Silicon（macOS + Vulkan / Metal 4）** 打造的 **Minecraft 26.3**（`RenderPearl` Vulkan 后端，支持 **Fabric** 与 **NeoForge**）性能与能效比优化模组。

> [!IMPORTANT]
> **硬件实测声明**：目前仅在 **Apple M1**（MacBook Air，macOS 27.2.1）上完成实机验证。同属 Apple Silicon 的 **M2 / M3 / M4 / M5** 在 UMA 统一内存、TBDR 架构与 Metal 4 / MetalFX 栈上理论上同样适用，但**尚未进行实机测试**，欢迎 M2 及以上机型玩家反馈测试结果！

### AI 辅助开发声明

> [!NOTE]
> **透明披露**：ASVO 的 Java/Gradle 代码、双语文档与模组图标（`assets/asvo/icon.png`）均在开发者本人主导需求设计、安全审核、SPIR-V 工具链校验（`spirv-val` / `spirv-cross`）与 Apple M1 实机测试下，由 **AI 大量辅助完成**。全部源码及 KosmicKrisp Mesa 补丁来源（`native/kosmickrisp/PATCHES.md`）均以 MIT 协议在 GitHub 完全开源，正式安装包统一通过 **GitHub Releases** 发布（因 Modrinth 内容规则限制 AI 辅助代码上架，故不上架 Modrinth）。

## 核心功能（What Features）

- **用内置 KosmicKrisp（Vulkan `1.4.368` on Metal 4）替换系统 MoltenVK 1.2**：在 Apple Silicon + macOS 26+ 上通过 Java 25 FFM `setenv` 自动切换并重绑 LWJGL 至内置 Mesa KosmicKrisp 实验驱动（`5c23a0a` + 5 个上游 MR + MetalFX Spatial 补丁），**无需任何启动参数**。
- **充分利用 Apple Silicon 统一内存（UMA）零拷贝**：利用 `DEVICE_LOCAL | HOST_VISIBLE | HOST_COHERENT`（`MTLStorageModeShared`）直写初始缓冲免除 CPU→GPU 中转拷贝，并将连续不冲突的 `writeToBuffer` 屏障延迟合并。
- **原生 Apple MetalFX Spatial 超分 + 默认开启 DRS（`MTL4FXSpatialScaler`）**：仅按比例缩放 3D 世界与光影（支持 `30%–100%`，默认 `75%`），HUD、文字与 UI 始终保持 100% 原生 Retina 清晰度；默认开启带滞回区间与防抖冷却的 **动态分辨率缩放 (DRS)**（`50%–100%` 目标 `30–120 FPS`），不支持时自动切换 5-tap AMD FidelityFX CAS（`30%–45%`）。
- **TBDR RenderPass 缝合、顶点写入重定向与精细同步**：延迟关闭兼容的动态 RenderPass（带纹理自采样守卫），将通道期间零碎顶点/索引 `writeToBuffer`（如小地图/HUD）透明重定向至当帧 UMA 临时块以保护片上 Tile Memory；收窄全局 `ALL_COMMANDS` 屏障为 Synchronization2，并将 `STORAGE_BIT` 限定为 `RGBA8_UNORM` 保住 Iris G-Buffer 无损压缩。
- **无闪烁 Iris 阴影图缩放（`shadow_scale`）**：支持 `50%–100%`（默认 `75%`）按比例缩小阴影图分辨率，`50%` 档位可直接砍掉 **75%** 阴影像素填充与显存带宽。
- **HDR 安全级 SPIR-V FP16 降精度 + 孤岛收益剪枝**：将安全的片段算术链（`OpDot`、`Select`、`Sqrt`、`Sin`、`Cos`、`Step`、`SmoothStep`、`FSign`、`OpCopyObject`）及常量降为原生 16 位 `half`，剪枝负收益孤岛，同时严格保护 HDR 敏感指令（`Pow`/`Exp`/`Log`）、UV、深度、矩阵、导数、除法与 `NoContraction` 维持 FP32。
- **磁盘持久化 `VkPipelineCache` 与原生 Sodium 设置页**：跨启动缓存管线减少切光影卡顿，并在 **视频设置 → Apple Silicon (ASVO)** 提供中英文实时调参界面。

## 与默认渲染栈的区别（What's Different）

| 渲染环节 | macOS 默认 `RenderPearl` 后端 | 开启 ASVO（`1.0.0`）后 |
| :--- | :--- | :--- |
| **Vulkan 驱动** | 系统自带 MoltenVK `1.2` | 内置 **KosmicKrisp `1.4.368` on Metal 4** + `MTL4FXSpatialScaler` |
| **缓冲数据上传** | 强制两段式 staging（`vkCmdCopyBuffer`）+ 全局 `ALL_COMMANDS` 屏障 | **UMA Shared 零拷贝直写** + 延迟合并 Synchronization2 窄屏障 |
| **渲染期间小地图/HUD 写入** | 每次打断 RenderPass（每帧 ~15 次），反复把 Tile Memory 刷回内存 | **RenderPass 缝合** + 顶点/索引写入透明重定向到 UMA 临时缓冲 |
| **片段着色器精度** | 全程 32 位 FP32 运算 | **原生 `half`（FP16）**安全算术链（`-75.5% OpFConvert`），坐标与 HDR 保 FP32 |
| **2× Retina 像素负载** | 毎帧满载 `2880x1800` 3D 渲染与全分辨率光影阴影图 | **缩放 3D + DRS + MetalFX Spatial**（UI 保持原生清晰）与 **`75%` 阴影缩放** |

## 带来了什么变化（What Changes · Apple M1 实测）

实测环境：**Apple M1**（MacBook Air，macOS 27.2.1，默认 `2×` Retina `2880x1800`，Complementary Reimagined High 默认配置 + Xaero 小地图）：

- **直面阳光重负载场景**：**`14 FPS → 31 FPS`**（瞬时帧率 **+121%**；平均 `14 → 25 FPS`，1% 最低 `7 → 12 FPS`），HDR 天空与阳光渲染干净无异常。
- **日常跑图与降分辨率档位**：全尺寸 `2×` Retina 默认设置下轻负载场景最高可达 **`50 FPS`**；若同时开启 macOS **降低分辨率** 可触及 **`60 FPS`**，且机身**明显更凉爽安静**。
- **底层资源消耗变化**：SPIR-V `OpFConvert` 换算指令 **-75.5%**（`721,492 → 176,528`）；29 秒单局实测缝合 **`2,563` 个 RenderPass**（`0` 回退）、合并 **`3,059` 次写缓冲屏障**、免除 **`2,137 KB`** staging 拷贝。

![Apple M1 优化前后 FPS 对比截图](docs/images/fps_before_after_m1.png)
*Apple M1 实测对比（2× Retina `2880x1800`，关闭 macOS 降低分辨率，Complementary Reimagined High 默认配置 + Xaero 小地图，直面阳光）：未开 ASVO（`14 FPS`，1% 最低 `7`）vs. ASVO 默认 `75%` 渲染/`75%` 阴影 + DRS + MetalFX（`31 FPS`，1% 最低 `12`，阳光与 HDR 天空渲染干净正常）。*

| 模式 / 显示设置 | 内部 3D → 输出分辨率 | 实测表现 |
| :--- | :--- | :--- |
| **基线对照（关闭 ASVO，2× Retina 原生）** | `2880x1800` 原生渲染 | 直面阳光 **`14 FPS`**（平均 `14` / 1% 最低 `7`） |
| **ASVO 全默认（`75%` 缩放 + `75%` 阴影 + 开启 DRS，2× Retina）** | 动态 `50%–100% → 2880x1800` (`metalfx-spatial`) | 直面阳光 **`31 FPS`**（平均 `25` / 1% 最低 `12`；轻负载场景最高可达 **`50 FPS`**） |
| **默认 2× Retina（未开降低分辨率）+ 75% 固定缩放** | `2160x1350 → 2880x1800` (`metalfx-spatial`) | 最高 **21 FPS**（约 292 万着色像素，M1 满载明显发烫） |
| **默认 2× Retina（未开降低分辨率）+ 50% 超分拉满** | `1440x900 → 2880x1800` (`metalfx-spatial`) | 最高 **36 FPS**（相比 75% 提升 **+71%** 且 UI 维持原生 Retina 锐利；现已进一步开放至最低 `30%` CAS 超分） |
| **开启 macOS 降低分辨率 + ASVO MetalFX (`75%`)** | `1080x674 → 1440x900` (`metalfx-spatial`) | 特定场景可拉到 **60 FPS**（机身明显降温） |
| **SPIR-V `OpFConvert` 换算开销** | `721,492 → 176,528` (`fconverts`) | 原生 FP16 常量与孤岛剪枝使换算指令 **降低 75.5%** |
| **29 秒单局同步与带宽节省** | — | 成功缝合 **`2,563` 个 RenderPass**（`0` 回退）、合并 **`3,059` 次写缓冲屏障**、免除 **`2,137 KB`** staging 拷贝 |

## 最低依赖要求（硬性依赖）

| 依赖项 | 最低版本要求 | 说明 |
| :--- | :--- | :--- |
| **Minecraft** | `26.3` | 需 Java `25+`（`RenderPearl` 原生 Vulkan 后端） |
| **macOS** | `26+`（启用 KosmicKrisp 与 MetalFX） | macOS `< 26` 或非 Apple Silicon 将自动回退至系统 MoltenVK + Java 层优化 |
| **Sodium** | `>= 0.9.4-beta.2`（**必需**） | 已基于 `0.9.4-beta.2+mc26.3` 实测；NeoForge 端请使用较新版本的 NeoForge（旧版 NeoForge 与 Sodium `beta.2` 存在箱子透明兼容 bug） |
| **Iris** | `>= 1.12.1-snapshot`（**必需**） | **Iris `1.12.3+`（推荐）** 现已正式上架 **Modrinth**，同时也兼容早期的 `1.12.1-snapshot+mc26.3`（如 `build.6048`）GitHub 构建版。 |

## 源码构建

所有 Gradle 缓存均隔离在仓库内 `./cache/` 目录中：

```bash
GRADLE_USER_HOME="$PWD/cache/gradle" ./gradlew :fabric:build :neoforge:build --no-daemon --offline
```

构建产物位于：
- `fabric/build/libs/asvo-fabric-26.3-1.0.0.jar`
- `neoforge/build/libs/asvo-neoforge-26.3-1.0.0.jar`

> 提示：本地离线构建会自动检测 `cache/libs/sodium-api-0.9.4-beta.2+mc26.3.jar`；联网或 CI 构建会通过 `common/build.gradle` 自动从 Modrinth Maven 拉取并解压 Sodium 依赖。

## 相关文档与版权归因

- English README：[README.md](README.md)
- 技术架构与路线图：[docs/ROADMAP.md](docs/ROADMAP.md)
- KosmicKrisp 实验驱动补丁与上游 MR 完整列表：[native/kosmickrisp/PATCHES.md](native/kosmickrisp/PATCHES.md)
- 预编译驱动源码来源、校验和与完整复现构建教程：[native/kosmickrisp/prebuilt/macos-arm64/README.md](native/kosmickrisp/prebuilt/macos-arm64/README.md)
- KosmicKrisp 手动基线测试指南：[docs/KOSMICKRISP_BASELINE_GUIDE.md](docs/KOSMICKRISP_BASELINE_GUIDE.md)
- 第三方代码与开源归因（含 Mesa Draft MR `!46529`）：[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)
- 开源协议：[LICENSE](LICENSE)（MIT）
