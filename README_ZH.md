<img src="common/src/main/resources/assets/asvo/icon.png" width="76" align="right" alt="ASVO Icon" />

# Apple Silicon VK Optimization (`asvo`)

[English](README.md) | **简体中文**

专为 **Apple Silicon（macOS + Vulkan / Metal 4）** 打造的 **Minecraft 26.3**（`RenderPearl` Vulkan 后端，支持 **Fabric** 与 **NeoForge**）性能与能效比优化模组。

> [!IMPORTANT]
> **硬件实测声明**：目前仅在 **Apple M1**（MacBook Air，macOS 27.2.1）上完成实机验证。同属 Apple Silicon 的 **M2 / M3 / M4 / M5** 在 UMA 统一内存、TBDR 架构与 Metal 4 / MetalFX 栈上理论上同样适用，但**尚未进行实机测试**，欢迎 M2 及以上机型玩家反馈测试结果！

### AI 辅助开发声明

> [!NOTE]
> **透明披露**：ASVO 的 Java/Gradle 代码、双语文档与模组图标（`assets/asvo/icon.png`）均在开发者本人主导需求设计、安全审核、SPIR-V 工具链校验（`spirv-val` / `spirv-cross`）与 Apple M1 实机测试下，由 **AI 大量辅助完成**。全部源码及 KosmicKrisp Mesa 补丁来源（`native/kosmickrisp/PATCHES.md`）均以 MIT 协议在 GitHub 完全开源，正式安装包统一通过 **GitHub Releases** 发布（因 Modrinth 内容规则限制 AI 辅助代码上架，故不上架 Modrinth）。

## 最低依赖要求（硬性依赖）

| 依赖项 | 最低版本要求 | 说明 |
| :--- | :--- | :--- |
| **Minecraft** | `26.3` | 需 Java `25+`（`RenderPearl` 原生 Vulkan 后端） |
| **macOS** | `26+`（启用 KosmicKrisp 与 MetalFX） | macOS `< 26` 或非 Apple Silicon 将自动回退至系统 MoltenVK + Java 层优化 |
| **Sodium** | `>= 0.9.4-beta.2`（**必需**） | 已基于 `0.9.4-beta.2+mc26.3` 实测；NeoForge 端请使用较新版本的 NeoForge（旧版 NeoForge 与 Sodium `beta.2` 存在箱子透明兼容 bug） |
| **Iris** | `>= 1.12.1-snapshot`（**必需**） | **Iris `1.12.3+`（推荐）** 现已正式上架 **Modrinth**，同时也兼容早期的 `1.12.1-snapshot+mc26.3`（如 `build.6048`）GitHub 构建版。 |

## 核心特性（`1.0.0`）

- **零参数内置 KosmicKrisp 驱动（Vulkan `1.4.368` on Metal 4）**：在 Apple Silicon + macOS 26+ 上自动释放内置实验驱动（基于上游 Mesa `5c23a0a` + 5 个引用 MR + ASVO 适配的 MetalFX Spatial 补丁）并通过 Java 25 FFM `setenv` 自动切换、重绑 LWJGL，无需手动配置启动参数。
- **原生 Apple MetalFX Spatial 3D 超分与动态分辨率 DRS（`MTL4FXSpatialScaler`）**：仅按缩放比例渲染 3D 世界与光影（支持 `30%–100%`，默认 `75%`），UI、HUD 与字体始终保持 100% 原生清晰度，并默认开启基于帧耗时滞回区间与防抖冷却的 **动态分辨率缩放 (DRS)**（`50%–100%` 离散档位，目标 `30–120 FPS`）。`50%–95%` 在 KosmicKrisp 上优先走原生 MetalFX Spatial（最高 2 倍超分）；`30%–45%` 或不支持时自动切换至内联 5-tap AMD FidelityFX CAS / 线性缩放。
- **Iris 阴影图分辨率缩放（`shadow_scale`）**：支持 `50%–100%`（默认 `75%`）无闪烁调节阴影图分辨率，`50%` 档位可直接砍掉 **75%** 阴影绘制像素与带宽开销。
- **HDR 安全级 SPIR-V FP16 降精度 + 孤岛收益剪枝**：将安全的片段着色器算术链（含 `OpDot`、`Select`、`Sqrt`、`Sin`、`Cos`、`Step`、`SmoothStep`、`FSign`、`OpCopyObject` 胶水链）及常量直接降级为原生 16 位 `OpCapability Float16` / `half`（自动回退 `RelaxedPrecision`），通过孤岛净收益剪枝过滤负优化，并经污点传播严格保护 HDR 敏感指令（`Pow`/`Exp`/`Log`）、UV、深度、矩阵、导数、除法与 `NoContraction`。实测将 `OpFConvert` 换算指令削减 **75.5%**（`721,492 → 176,528`）。
- **安全 RenderPass 缝合、顶点写入重定向与 TBDR 精细同步**：对附件一致且无清屏的连续动态 RenderPass 延迟关闭并附带纹理自反馈守卫，同时将通道期间的零碎顶点/索引 `writeToBuffer` 透明重定向至当帧 UMA 临时存储，消除小地图/HUD 叠加造成的 Tile Memory 打断；将 RenderPearl 全局 `ALL_COMMANDS` 屏障收窄为 Synchronization2 依赖，并将 `VK_IMAGE_USAGE_STORAGE_BIT` 严格收敛至 `RGBA8_UNORM`，完整保留 Iris G-Buffer 的 Apple 硬件无损帧缓冲压缩。
- **UMA 零拷贝直写与写屏障合并**：利用 Apple 统一内存免除 `ByteBuffer` 初始化 staging 拷贝，并将连续不冲突的 `writeToBuffer` 屏障延迟合并。
- **磁盘持久化 `VkPipelineCache` 与原生 Sodium 设置界面**：跨启动缓存管线减少切光影卡顿，并在 **视频设置 → Apple Silicon (ASVO)** 内直接提供中英文可视化调参界面（配置同步保存至 `config/asvo.properties`）。

## 实测表现（Apple M1 + Complementary Reimagined `r5.9.3` High，纯默认配置对照）

| 模式 / 显示设置 | 内部 3D → 输出分辨率 | 实测表现 |
| :--- | :--- | :--- |
| **基线对照（关闭 ASVO，2× Retina 原生）** | `2880x1800` 原生渲染 | 直面阳光 **`14 FPS`**（平均 `14` / 1% 最低 `7`） |
| **ASVO 全默认（`75%` 缩放 + `75%` 阴影 + 开启 DRS，2× Retina）** | 动态 `50%–100% → 2880x1800` (`metalfx-spatial`) | 直面阳光 **`31 FPS`**（平均 `25` / 1% 最低 `12`；轻负载场景最高可达 **`50 FPS`**） |
| **默认 2× Retina（未开降低分辨率）+ 75% 固定缩放** | `2160x1350 → 2880x1800` (`metalfx-spatial`) | 最高 **21 FPS**（约 292 万着色像素，M1 满载明显发烫） |
| **默认 2× Retina（未开降低分辨率）+ 50% 超分拉满** | `1440x900 → 2880x1800` (`metalfx-spatial`) | 最高 **36 FPS**（相比 75% 提升 **+71%** 且 UI 维持原生 Retina 锐利；现已进一步开放至最低 `30%` CAS 超分） |
| **开启 macOS 降低分辨率 + ASVO MetalFX (`75%`)** | `1080x674 → 1440x900` (`metalfx-spatial`) | 特定场景可拉到 **60 FPS**（机身明显降温） |
| **SPIR-V `OpFConvert` 换算开销** | `721,492 → 176,528` (`fconverts`) | 原生 FP16 常量与孤岛剪枝使换算指令 **降低 75.5%** |
| **29 秒单局同步与带宽节省** | — | 成功缝合 **`2,563` 个 RenderPass**（`0` 回退）、合并 **`3,059` 次写缓冲屏障**、免除 **`2,137 KB`** staging 拷贝 |

### 优化前后 FPS 对比截图

![Apple M1 优化前后 FPS 对比截图](docs/images/fps_before_after_m1.png)
*Apple M1 实测对比（2× Retina `2880x1800`，关闭 macOS 降低分辨率，Complementary Reimagined High 默认配置 + Xaero 小地图，直面阳光）：未开 ASVO（`14 FPS`，1% 最低 `7`）vs. ASVO 默认 `75%` 渲染/`75%` 阴影 + DRS + MetalFX（`31 FPS`，1% 最低 `12`，阳光与 HDR 天空渲染干净正常）。*

## 源码构建

所有 Gradle 缓存均隔离在仓库内 `./cache/` 目录中：

```bash
GRADLE_USER_HOME="$PWD/cache/gradle" ./gradlew :fabric:build :neoforge:build --no-daemon --offline
```

构建产物位于：
- `fabric/build/libs/asvo-fabric-26.3-1.0.0.jar`
- `neoforge/build/libs/asvo-neoforge-26.3-1.0.0.jar`

> 提示：编译 Sodium UI 集成模块需将 Sodium 0.9.4 API JAR 置于 `cache/libs/sodium-api-0.9.4-beta.2+mc26.3.jar`。

## 相关文档与版权归因

- English README：[README.md](README.md)
- 技术架构与路线图：[docs/ROADMAP.md](docs/ROADMAP.md)
- KosmicKrisp 实验驱动补丁与上游 MR 完整列表：[native/kosmickrisp/PATCHES.md](native/kosmickrisp/PATCHES.md)
- 预编译驱动源码来源、校验和与完整复现构建教程：[native/kosmickrisp/prebuilt/macos-arm64/README.md](native/kosmickrisp/prebuilt/macos-arm64/README.md)
- KosmicKrisp 手动基线测试指南：[docs/KOSMICKRISP_BASELINE_GUIDE.md](docs/KOSMICKRISP_BASELINE_GUIDE.md)
- 第三方代码与开源归因（含 Mesa Draft MR `!46529`）：[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)
- 开源协议：[LICENSE](LICENSE)（MIT）
