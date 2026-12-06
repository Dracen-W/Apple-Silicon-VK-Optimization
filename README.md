# Apple Silicon VK Optimization (`asvo`)

Apple Silicon (M1–M4) Vulkan performance & power-efficiency optimization mod for **Minecraft 26.3** (`RenderPearl` Vulkan backend, Fabric & NeoForge, compatible with Sodium & Iris).

## Implemented in `0.1.0-alpha.2`

- **Zero-Config Bundled KosmicKrisp (Vulkan 1.4.363 on Metal 4)**  
  On **Apple Silicon + macOS 26+**, ASVO automatically extracts the bundled `libvulkan.1.dylib` and Mesa `libvulkan_kosmickrisp.dylib` into `<gameDir>/cache/asvo/driver/kosmickrisp-1.4.363/`, injects `VK_DRIVER_FILES` via Java 25 FFM `setenv`, and automatically rebinds LWJGL `VK` (`VK.destroy()` + `VK.create(loader)`) if an early graphics probe (e.g., Sodium) already loaded MoltenVK—unlocking `VK_EXT_multi_draw` with zero launcher arguments. On macOS `< 26` or non-Apple-Silicon hardware, ASVO cleanly falls back to the system/default MoltenVK driver.
- **Apple Silicon UMA Zero-Copy Buffer Initialization**  
  Bypasses `uploadStaging -> vkCmdCopyBuffer` in `VulkanDevice.createBuffer(..., ByteBuffer)` by allocating `DEVICE_LOCAL | HOST_VISIBLE | HOST_COHERENT` (`MTLStorageModeShared`) memory directly and flushing initial data straight into VMA-mapped unified memory.
- **TBDR RenderPass & Transfer/Clear Barrier Narrowing**  
  Replaces RenderPearl's global `VK_PIPELINE_STAGE_2_ALL_COMMANDS_BIT -> ALL_COMMANDS_BIT` stalls across `writeToBuffer`, `submitRenderPass()`, and 8 texture/buffer transfer & clear paths with narrow Synchronization2 stage/access dependencies, plus pure-attachment texture auditing.
- **Disk-Persisted `VkPipelineCache` with Smart External Yield**  
  Persists compiled pipelines per GPU/driver UUID under `<gameDir>/cache/asvo/` and automatically yields to Iris's external pipeline cache when present.
- **Optional Metal Performance HUD**  
  Toggle Apple's native Metal Performance HUD with `metal_hud=true` or `-Dasvo.metal_hud=true`.

## Configuration (`config/asvo.properties`)

All toggles can be changed in `<gameDir>/config/asvo.properties` (and driver paths/HUD can also be overridden via `-Dasvo.*` JVM properties):

```properties
enabled=true
use_bundled_kosmickrisp=true
pipeline_cache=true
uma_zero_copy=true
tbdr_memoryless=true
metal_hud=false
allow_non_apple_silicon=false
vulkan_loader=
vk_driver_files=
```

## Local Isolated Build

All Gradle and SDK caches stay inside `./cache/` without polluting `~/.gradle` or `/usr/local`:

```bash
GRADLE_USER_HOME="$PWD/cache/gradle" ./gradlew :fabric:build :neoforge:build --no-daemon
```

Built JARs are emitted to:
- `fabric/build/libs/asvo-fabric-26.3-0.1.0-alpha.2.jar`
- `neoforge/build/libs/asvo-neoforge-26.3-0.1.0-alpha.2.jar`

## Documentation & Notices

- Architecture & roadmap: [docs/ROADMAP.md](docs/ROADMAP.md)
- KosmicKrisp manual baseline guide: [docs/KOSMICKRISP_BASELINE_GUIDE.md](docs/KOSMICKRISP_BASELINE_GUIDE.md)
- Third-party binary notices: [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)
- License: [LICENSE](LICENSE) (MIT)
