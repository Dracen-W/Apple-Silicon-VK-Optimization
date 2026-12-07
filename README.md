<img src="common/src/main/resources/assets/asvo/icon.png" width="76" align="right" alt="ASVO Icon" />

# Apple Silicon VK Optimization (`asvo`)

**English** | [简体中文](README_ZH.md)

Apple Silicon Vulkan & Metal 4 performance and power-efficiency optimization mod for **Minecraft 26.3** (`RenderPearl` Vulkan backend, **Fabric** & **NeoForge**).

> [!IMPORTANT]
> **Hardware Testing Notice**: Currently **tested only on Apple M1** (MacBook Air, macOS 27.2.1). Apple Silicon **M2 / M3 / M4 / M5** chips share the same Unified Memory Architecture (UMA), Tile-Based Deferred Rendering (TBDR), and Metal 4 / MetalFX stack and are expected to work, but have **not yet been verified on real hardware**. Feedback from M2+ testers is welcome!

### AI-Assisted Development Disclosure

> [!NOTE]
> **Transparency Notice**: ASVO's Java/Gradle codebase, bilingual documentation, and mod icon (`assets/asvo/icon.png`) were created with **substantial AI assistance** under human direction, architecture/safety review, SPIR-V validation (`spirv-val` / `spirv-cross`), and real-hardware testing on Apple M1. All source code and KosmicKrisp Mesa patch provenance (`native/kosmickrisp/PATCHES.md`) are open-source under MIT and distributed primarily via **GitHub Releases** (ASVO is not published on Modrinth due to Modrinth's restrictions on AI-assisted code).

## What Features

- **Replace MoltenVK 1.2 with KosmicKrisp (`Vulkan 1.4.368` on Metal 4)**: Auto-stages and switches to a bundled Mesa KosmicKrisp build (`5c23a0a` + 5 upstream MRs + ASVO MetalFX Spatial) via Java 25 FFM `setenv` and LWJGL rebinding—**zero launcher arguments required**.
- **Apple Silicon Unified Memory (UMA) Zero-Copy**: Writes initial buffers directly into `DEVICE_LOCAL | HOST_VISIBLE | HOST_COHERENT` (`MTLStorageModeShared`) memory to eliminate CPU→GPU staging copies, and coalesces consecutive `writeToBuffer` barriers.
- **Native MetalFX Spatial Upscaling + Default-On DRS (`MTL4FXSpatialScaler`)**: Renders the 3D world & shaderpacks at scaled resolution (`30%–100%`, `75%` default) while keeping HUD, fonts, and GUI at 100% native Retina sharpness, with hysteresis-guarded **Dynamic Resolution Scaling (DRS)** enabled by default (`50%–100%` targeting `30–120 FPS`) and automatic inline 5-tap AMD FidelityFX CAS fallback (`30%–45%`).
- **TBDR RenderPass Stitching & Buffer Redirect**: Defers closing compatible dynamic `RenderPass` instances (with a sampled-texture aliasing guard), transparently redirects mid-pass vertex/index writes (e.g., minimap/HUD overlays) into per-frame UMA transient memory so tile memory stays intact, narrows `ALL_COMMANDS` stalls to Synchronization2 barriers, and restricts `STORAGE_BIT` to `RGBA8_UNORM` to preserve Iris G-buffer lossless compression.
- **Flicker-Free Iris Shadow Scaling (`shadow_scale`)**: Scales Iris shadow map resolution (`50%–100%`, `75%` default) to cut up to **-75%** shadow fill & bandwidth with zero flickering.
- **HDR-Safe SPIR-V FP16 with Island Pruning**: Lowers safe fragment math islands (`OpDot`, `Select`, `Sqrt`, `Sin`, `Cos`, `Step`, `SmoothStep`, `FSign`, `OpCopyObject` glue) and representable constants to native 16-bit `half` (with `RelaxedPrecision` fallback), pruning unprofitable conversion islands while keeping HDR `Pow`/`Exp`/`Log`, UVs, depth, matrices, derivatives, divisions, and `NoContraction` in FP32.
- **Persistent `VkPipelineCache` & Sodium Video Settings UI**: Caches compiled Vulkan/Metal PSOs to disk across launches and exposes live EN/ZH controls directly in **Video Settings → Apple Silicon (ASVO)**.

## What's Different

| Render Stage | Default macOS `RenderPearl` Stack | With ASVO (`1.0.0`) |
| :--- | :--- | :--- |
| **Vulkan Driver** | System MoltenVK `1.2` | Bundled **KosmicKrisp `1.4.368` on Metal 4** + `MTL4FXSpatialScaler` |
| **Buffer Uploads** | Mandatory two-stage staging (`vkCmdCopyBuffer`) + `ALL_COMMANDS` barrier | **UMA Shared zero-copy** direct init + coalesced Synchronization2 barriers |
| **Mid-Pass HUD/Minimap Writes** | Breaks `RenderPass` (~15×/frame), flushing Tile Memory to DRAM & back | **Stitched `RenderPass`** + transparent UMA transient vertex/index redirect |
| **Fragment Shader Precision** | Full 32-bit FP32 everywhere | **Native `half` (FP16)** islands (`-75.5% OpFConvert`), HDR & coords isolated in FP32 |
| **Shaded Pixel Load (2× Retina)** | Full `2880x1800` 3D & full-res Iris shadows every frame | **Scaled 3D + DRS + MetalFX Spatial** (100% native UI) & **`75%` Iris shadow scale** |

## What Changes (Measured Impact on Apple M1)

Tested on **Apple M1** (MacBook Air, macOS 27.2.1, default `2×` Retina `2880x1800`, Complementary Reimagined High + Xaero Minimap):

- **Facing Direct Sunlight**: **`14 FPS → 31 FPS`** (**+121%** instant FPS; avg `14 → 25 FPS`, `1% low 7 → 12 FPS`) with clean HDR sunlight & shadows.
- **Lighter Scenes & Lower Display Resolution**: Up to **`50 FPS`** at default settings on full `2×` Retina, or **`60 FPS`** with macOS *Reduce Resolution* ON and a noticeably **cooler, quieter M1 chassis**.
- **Under the Hood**: **`-75.5%`** SPIR-V `OpFConvert` overhead (`721,492 → 176,528`), **`2,563`** stitched RenderPasses (`0` aliasing breaks), **`3,059`** coalesced write barriers, and **`2,137 KB`** staging eliminated in a 29s run.

![Before and After FPS Comparison on Apple M1](docs/images/fps_before_after_m1.png)
*Facing direct sunlight on Apple M1 (2× Retina `2880x1800`, macOS Reduce Resolution OFF, default Complementary Reimagined High + Xaero Minimap): Without ASVO (`14 FPS`, 1% low `7`) vs. ASVO Default `75%` Render Scale / `75%` Shadow Scale + DRS + MetalFX (`31 FPS`, 1% low `12`, clean HDR sky/sunlight).*

| Mode / Display Setting | Internal 3D → Output Resolution | Measured Result |
| :--- | :--- | :--- |
| **Baseline (Without ASVO, 2× Retina)** | `2880x1800` native | **`14 FPS`** (avg `14` / 1% low `7` facing sun) |
| **ASVO Default (`75%` Scale + `75%` Shadow + DRS, 2× Retina)** | Dynamic `50%–100% → 2880x1800` (`metalfx-spatial`) | **`31 FPS`** facing sun (avg `25` / 1% low `12`; up to **`50 FPS`** in lighter scenes) |
| **Default 2× Retina (Reduce Resolution OFF) + 75% Fixed Scale** | `2160x1350 → 2880x1800` (`metalfx-spatial`) | Up to **21 FPS** (2.92M shaded pixels; M1 chassis runs hot) |
| **Default 2× Retina (Reduce Resolution OFF) + 50% MetalFX** | `1440x900 → 2880x1800` (`metalfx-spatial`) | Up to **36 FPS** (**+71%** vs 75% scale while keeping 100% sharp Retina UI; `30%–45%` CAS mode also available) |
| **macOS Reduce Resolution ON + ASVO MetalFX (`75%`)** | `1080x674 → 1440x900` (`metalfx-spatial`) | Reaches **60 FPS** in favorable scenes (noticeably cooler chassis) |
| **SPIR-V `OpFConvert` Overhead (Session)** | `721,492 → 176,528` (`fconverts`) | **-75.5%** conversion ops via native FP16 constants & island pruning |
| **29s Session TBDR / UMA Savings** | — | **`2,563`** stitched RenderPasses (`0` breaks), **`3,059`** coalesced write barriers, **`2,137 KB`** staging eliminated |

## Requirements & Minimum Versions

| Dependency | Minimum Version | Notes |
| :--- | :--- | :--- |
| **Minecraft** | `26.3` | Java `25+` (`RenderPearl` Vulkan backend) |
| **macOS** | `26+` (for KosmicKrisp & MetalFX) | Falls back cleanly to system MoltenVK + Java optimizations on older macOS |
| **Sodium** | `>= 0.9.4-beta.2` **(Required)** | Tested on `0.9.4-beta.2+mc26.3`. On NeoForge, use an up-to-date NeoForge build (older NeoForge builds caused invisible chests with Sodium `beta.2`). |
| **Iris** | `>= 1.12.1-snapshot` **(Required)** | **Iris `1.12.3+` (recommended)** is now published on **Modrinth**; also compatible with earlier `1.12.1-snapshot+mc26.3` (`build.6048`) GitHub snapshot builds. |

## Building from Source

All Gradle caches remain isolated inside `./cache/`:

```bash
GRADLE_USER_HOME="$PWD/cache/gradle" ./gradlew :fabric:build :neoforge:build --no-daemon --offline
```

Output JARs:
- `fabric/build/libs/asvo-fabric-26.3-1.0.0.jar`
- `neoforge/build/libs/asvo-neoforge-26.3-1.0.0.jar`

> Note: Local offline builds auto-detect `cache/libs/sodium-api-0.9.4-beta.2+mc26.3.jar` when present; online/CI builds automatically fetch and unpack Sodium from Modrinth Maven via `common/build.gradle`.

## Documentation & Notices

- Simplified Chinese README: [README_ZH.md](README_ZH.md)
- Architecture & Roadmap: [docs/ROADMAP.md](docs/ROADMAP.md)
- Experimental KosmicKrisp Patch Set & Upstream MR Citations: [native/kosmickrisp/PATCHES.md](native/kosmickrisp/PATCHES.md)
- Prebuilt Driver Provenance & Reproducible Build Guide: [native/kosmickrisp/prebuilt/macos-arm64/README.md](native/kosmickrisp/prebuilt/macos-arm64/README.md)
- KosmicKrisp Baseline Guide: [docs/KOSMICKRISP_BASELINE_GUIDE.md](docs/KOSMICKRISP_BASELINE_GUIDE.md)
- Third-Party Notices & Attributions (incl. Mesa `!46529`): [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)
- License: [LICENSE](LICENSE) (MIT)
