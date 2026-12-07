# Apple Silicon VK Optimization (`asvo`) — 项目目标与技术规划

> 仓库：`Apple-Silicon-VK-Optimization` ｜ Mod ID：`asvo` ｜ 协议：MIT  
> 目标版本：Minecraft Java Edition **26.3**（Fabric + NeoForge 双端，兼容 Sodium 0.9.4 beta + Iris 1.12.1 snapshot）

---

## 一、项目定位与核心目标

**Apple Silicon VK Optimization（ASVO）** 是一个专为 **Apple Silicon（M1–M4 / G13–G16）+ macOS Vulkan 渲染后端** 打造的独立性能与能效优化 Mod。

桌面端 Vulkan 游戏引擎普遍基于 **即时渲染（IMR）+ 独立显存（VRAM）** 模型设计；将其直接搬到 Apple Silicon 的 **分块延迟渲染（TBDR）+ 统一内存（UMA）** 架构上，会产生大量的片外 LPDDR 冗余读写、不必要的全局管线同步和寄存器压力。ASVO 的核心目标不是堆砌噱头功能，而是精准消除这几类底层硬件错配：

1. **消除卡顿毛刺（拉高 1% Low FPS）**：消除管道编译无缓存带来的启动/切维度/切光影卡顿，以及区块/粒子上传阶段的冗余 Staging 拷贝与全管线同步屏障。
2. **降低片外 LPDDR 带宽与整机功耗**：利用 Apple Silicon UMA（`MTLStorageModeShared`）+ 系统级缓存（SLC）+ TBDR `Memoryless` 附件 + 硬件级 HSR 排序，把无谓的 DRAM 读写压下来，缓解笔记本高负载发热降频。
3. **提升实际渲染效率与光影上限**：配合 macOS 26/27+ 上的 **KosmicKrisp（Vulkan 1.4 on Metal 4）** 与可选的 **SPIR-V FP16 降精度 / MetalFX 硬件缩放**，让原生 Vulkan 与 Iris 光影在 Mac 上跑得更稳、更省电。

---

## 二、目标平台与兼容策略

| 维度 | 当前实测基线（Apple M1 已验证） | 长期兼容目标 |
| :--- | :--- | :--- |
| **硬件** | **目前仅在 Apple M1**（MacBook Air，macOS 27.2.1）完成实机验证 | 全系 Apple Silicon（M1–M5）；Intel Mac / Windows / Linux 静默跳过（零侵入） |
| **系统与驱动** | macOS 26 / 27+ + **KosmicKrisp（Vulkan 1.4.368 / Metal 4 + MetalFX Spatial）** | 自动探测驱动：优先命中 KosmicKrisp，旧版 macOS 自动平滑降级至 MoltenVK + UMA 缓冲优化 |
| **MC 渲染栈** | MC 26.3 + **Sodium `>= 0.9.4-beta.2`** + **Iris `>= 1.12.1-snapshot`**（硬依赖） | **Iris `1.12.3+`** 现已上架 **Modrinth**（亦兼容 `1.12.1-snapshot` `build.6048`） |

---

## 三、技术立项依据：MC 26.3 `RenderPearl` 字节码实锤

在对 `minecraft-merged-deobf-26.3.jar` 中 `com.mojang.renderpearl.backend.vulkan.*` 的只读分析中，已确认以下 5 项直接决定架构设计的客观事实：

1. **持久缓冲写入仍在走两段式拷贝（UMA 红利未吃满）**  
   `VulkanTransientMemory` 虽然已存在 `useDeviceMemoryForMappedGpuStaging` 探测逻辑，但所有持久/半静态缓冲的更新路径（`VulkanCommandEncoder.writeToBuffer` 与 `VulkanDevice.createBuffer(..., ByteBuffer)`）仍无条件调用 `transientMemory.uploadStaging(...)` 再执行 `VK12.vkCmdCopyBuffer(...)`。
2. **`writeToBuffer` 每次写入都插入全局核弹级管线屏障**  
   `VulkanCommandEncoder.writeToBuffer` 在 `vkCmdCopyBuffer` 后紧接着调用 `VulkanCommandEncoder.memoryBarrier`，传入：
   - `srcStageMask = dstStageMask = VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT`（`65536L`）
   - `srcAccessMask = dstAccessMask = VK_ACCESS_2_MEMORY_READ_BIT | VK_ACCESS_2_MEMORY_WRITE_BIT`（`98304L`）  
   每次小缓冲写入都会在 TBDR 管线上强行制造全命令阶段屏障与缓存冲刷。
3. **完全缺失 `VkPipelineCache`（零代码盲区）**  
   `VulkanRenderPipeline.compile` 调用 `VK12.vkCreateGraphicsPipelines` 时（字节码偏移 `1627` 与 `1699`）硬编码传入 `0L`（`VK_NULL_HANDLE`），既无内存级 `VkPipelineCache` 也无磁盘持久化，导致频繁触发 `SPIR-V → MSL → AGXMetal` 重编译卡顿。
4. **未启用 TBDR `Memoryless / Transient` 瞬态附件**  
   `VulkanGpuTexture` 全部走常规 `vmaCreateImage`，未对单 Pass 内消费完毕的临时深度/模板/中间附件启用 `VK_IMAGE_USAGE_TRANSIENT_ATTACHMENT_BIT` + `DONT_CARE`（对应 Metal `MTLStorageModeMemoryless`），导致 Tile Memory 不必要地刷回 LPDDR。
5. **全链路统一着色器入口**  
   MC 本体、Sodium 与 Iris 的所有 Vulkan 着色器最终都汇总至 `VulkanRenderPipeline.compile` 中的 `VK12.vkCreateShaderModule`，后续实施 SPIR-V 级优化具备天然的单一稳定 Hook 点。

---

## 四、分阶段实施路线图与验收标准

### Layer 0：零代码实测与基线采集（当前第一优先级）
- **目标**：在不修改一行 MC/Mod 代码的前提下，完成 **MoltenVK 1.4.2 vs KosmicKrisp（Vulkan 1.4）** 同场景对比，并用 **Metal Performance HUD**（`MTL_HUD_ENABLED=1`）+ **Xcode GPU Frame Capture** 摸清当前整合包的真实 GPU 瓶颈。
- **详细步骤**：见 [KOSMICKRISP_BASELINE_GUIDE.md](KOSMICKRISP_BASELINE_GUIDE.md)。
- **验收标准**：获得包含平均 FPS、1% Low FPS、GPU 帧耗时、内存占用与扩展解锁情况（`EXT MultiDraw`、`Iris graphics pipeline libraries`）的完整对比表。

### Phase 1：纯 Java MVP（零第三方 native 依赖，围绕 RenderPearl 四大实锤）
全部能力直接调用 MC 26.3 内置的 LWJGL Vulkan/VMA API 实现，无跨语言构建负担：

1. **MVP-1 · 磁盘持久化 `VkPipelineCache`**
   - **内容**：在 `VulkanDevice` 生命周期内创建并维护 `VkPipelineCache`，校验 VendorID/DeviceID/DriverVersion/PipelineCacheUUID 后落盘保存与加载；在 `VulkanRenderPipeline.compile` 传入有效 cache 句柄。
   - **验收**：二次冷启动进入世界、切换维度、重加载光影时，管线编译耗时与卡顿毛刺显著下降，无渲染错误。

2. **MVP-2 · UMA `Shared` 零拷贝直写 + 屏障精简**
   - **内容**：
     - 面向线性缓冲（顶点/索引/UBO/粒子）启用 `DEVICE_LOCAL | HOST_VISIBLE | HOST_COHERENT`（`MTLStorageModeShared`）直写与 `Shared` Slab 槽位切换；
     - 结合帧围栏/Submit 序号延迟回收旧槽位，避免读写竞争，绕开 `uploadStaging → vkCmdCopyBuffer`；
     - 淘汰 `writeToBuffer` 附带的全局 `ALL_COMMANDS → ALL_COMMANDS` 屏障，改为精确的局部阶段依赖与 SLC 友好三缓冲。
   - **注意边界**：**纹理（Atlas / 阴影图 / 光照图）保持 `Private`**，以保留 Apple GPU 专有 Swizzle 与硬件无损压缩。
   - **验收**：高粒子/高速飞行跑图加载区块时 1% Low FPS 改善且无画面撕裂或 VMA 泄漏。

3. **MVP-3 · TBDR `Memoryless` 瞬态附件优化**
   - **内容**：审计 `VulkanRenderPass` / `VulkanCommandEncoder.createRenderPass` 与 `VulkanGpuTexture`，为单 Pass 消费完毕的瞬态深度/中间目标补充 `VK_IMAGE_USAGE_TRANSIENT_ATTACHMENT_BIT`、`LAZILY_ALLOCATED` 与正确的 `DONT_CARE` `loadOp/storeOp`（映射 `MTLStorageModeMemoryless`）。
   - **验收**：Xcode GPU Frame Capture 下可见中间附件 Tile Load/Store DRAM 带宽下降。

### Phase 2 & Phase 3：进阶优化（已在 `0.1.0-alpha.6` 完成落地）
1. **SPIR-V FP16 降精度 + 原生常量与孤岛收益剪枝（已实现）**：在 `vkCreateShaderModule` 统一入口（覆盖 RenderPearl 与 Iris）针对安全算术及胶水指令链降为原生 `OpCapability Float16` / `half`（自动回退 `RelaxedPrecision`），将可精确表达常量直接发射为 `OpConstant %half` 并裁剪不划算连通孤岛（实测削减 75.5% `OpFConvert`），同时经由污点传播保护 UV、深度、矩阵、导数、分母与 `NoContraction`。
2. **安全 RenderPass 缝合 + 写屏障合并（已实现）**：延迟关闭附件匹配且无清屏的连续动态 RenderPass 并附带纹理自反馈守卫（29s 实测缝合 `2,563` 次、`0` 回退），同时将连续 `writeToBuffer` 屏障延迟合并（`3,059` 次），并将 `STORAGE_BIT` 限定为 `RGBA8_UNORM` 保留 Iris G-Buffer 的无损压缩。
3. **3D 场景缩放 + 原生 MetalFX Spatial / CAS 超分（已实现）**：
   - 基于上游 Mesa `main` (`5c23a0a`) 整合 5 个 KosmicKrisp MR 及基于 Draft MR `!46529` 裁切适配的 `MTL4FXSpatialScaler`（`vkCmdPushConstants` 通道），默认 `render_scale=0.75`（减少 44% 着色像素）；不支持时自动回退至内联 5-tap AMD FidelityFX CAS 或线性缩放，HUD/UI 维持 100% 原生清晰度。
4. **原生 Sodium 0.9.4 视频设置界面深度整合（已实现）**：
   - 通过 `ConfigEntryPoint` / `@ConfigEntryPointForge` 在 Sodium 视频设置挂载 **Apple Silicon (ASVO)** 独立标签页（内置 `en_us` / `zh_cn` 双语），支持图形化调节 `render_scale`、`upscaler`、`cas_sharpness` 及各 GPU/驱动开关并持久化至 `config/asvo.properties`。
   - 运行时声明 `Sodium >= 0.9.4-beta.2` 与 `Iris >= 1.12.1-snapshot` 为硬性最低依赖（Iris `1.12.3+` 现已正式上架 Modrinth，同时兼容早期 `1.12.1-snapshot` GitHub 构建）。

---

## 五、当前仓库结构

```text
Apple-Silicon-VK-Optimization/
├── README.md / README_ZH.md      # 中英文说明与实测对比文档
├── docs/                         # 路线图与 KosmicKrisp 基线指南
├── native/kosmickrisp/           # 上游 Mesa MR 补丁归档与 PATCHES.md 索引
├── common/                       # 平台无关核心（Java 25 + LWJGL + Mixin + Sodium UI + lang）
├── fabric/                       # Fabric 26.3 客户端（sodium >= 0.9.4-beta.2, iris >= 1.12.1-snapshot）
└── neoforge/                     # NeoForge 26.3 客户端（sodium >= 0.9.4-beta.2, iris >= 1.12.1-snapshot）
```
