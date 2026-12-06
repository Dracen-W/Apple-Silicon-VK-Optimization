# Layer 0：KosmicKrisp 与 Metal HUD 零代码基线实测指南

> 适用环境：Apple Silicon（M1–M4）+ **macOS 26 / 27+** + Minecraft 26.3（RenderPearl Vulkan 后端 + Sodium/Iris）

---

## 一、获取 KosmicKrisp 与 Vulkan Loader

**推荐方式（免编译）：LunarG Vulkan SDK for macOS**
1. 前往 [LunarG Vulkan SDK](https://vulkan.lunarg.com/) 下载最新 macOS 版 SDK（含 Vulkan Loader `libvulkan.1.dylib` 与 KosmicKrisp ICD）。
2. 安装后确认以下两类文件路径（具体版本号路径按实际 SDK 安装目录为准）：
   - Loader 动态库：`libvulkan.1.dylib`（常见位于 `$VULKAN_SDK/lib/libvulkan.1.dylib` 或 `/usr/local/lib/libvulkan.1.dylib`）
   - KosmicKrisp ICD 清单：`kosmickrisp_mesa_icd.aarch64.json`（常见位于 `$VULKAN_SDK/share/vulkan/icd.d/` 或 `/usr/local/share/vulkan/icd.d/`）

> 如需自行从 Mesa 上游源码编译，可使用 Homebrew 安装依赖后通过 `meson setup -Dplatforms=macos -Dvulkan-drivers=kosmickrisp` 构建。

---

## 二、对照测试启动配置

建议在同一存档、同一视角与相同渲染设置下，分别记录 **A 组（默认 MoltenVK）** 与 **B 组（KosmicKrisp）** 数据：

### A 组：默认 MoltenVK + Metal HUD
启动器环境变量增加：
```bash
MTL_HUD_ENABLED=1
```

### B 组：KosmicKrisp（Vulkan 1.4）+ Metal HUD
1. **环境变量**：
   ```bash
   MTL_HUD_ENABLED=1
   VK_DRIVER_FILES=/实际路径/kosmickrisp_mesa_icd.aarch64.json
   # 仅排障验证加载器时临时打开，测帧率时请移除：
   # VK_LOADER_DEBUG=all
   ```
2. **JVM 参数**（覆盖 LWJGL 默认加载的自带 `libMoltenVK.dylib`）：
   ```text
   -Dorg.lwjgl.vulkan.libname=/实际路径/libvulkan.1.dylib
   ```

---

## 三、日志与 HUD 验收检查项

启动进入主界面后，检查 `logs/latest.log` 中的 `VulkanBackend` 与 `Minecraft` 输出：

- [ ] `Using graphics backend Vulkan, using drivers: ...` 是否已切换为 KosmicKrisp / Mesa 版本（而非 `1.2.350 MoltenVK`）
- [ ] `Optional FeatureSet [EXT MultiDraw]` 是否从未支持变为 **Enabling**
- [ ] `Optional FeatureSet [Iris graphics pipeline libraries]` 是否从未支持变为 **Enabling**
- [ ] 观察屏幕右上角 **Metal Performance HUD**：记录渲染分辨率、帧耗时（ms）、FPS、GPU 耗时与内存占用；如有条件，另用 Xcode 执行一次 **GPU Frame Capture** 定位头号带宽消耗 Pass。

---

## 四、基线实测记录表

| 测试组别 | 测试场景（静止 / 高速飞行跑图 / 开光影） | 平均 FPS | 1% Low / 最低帧 | GPU 帧耗时 (ms) | HUD 显存/内存 (MB) | `MultiDraw` / `GPL` 状态 | 备注（温度/卡顿体感） |
| :--- | :--- | :--- | :--- | :--- | :--- | :--- | :--- |
| MoltenVK 1.4.2（基线） | | | | | | | |
| KosmicKrisp（Vulkan 1.4） | | | | | | | |
