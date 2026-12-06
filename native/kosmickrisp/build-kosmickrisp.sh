#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
MESA_SRC="${ROOT_DIR}/cache/mesa-src"
MESA_BUILD="${ROOT_DIR}/cache/mesa-build"
VENV_BIN="${ROOT_DIR}/cache/mesa-venv/bin"
VK_SDK_MACOS="${ROOT_DIR}/cache/vulkan-sdk/sdk/macOS"

export PATH="${VENV_BIN}:/opt/homebrew/opt/llvm/bin:/opt/homebrew/bin:/usr/bin:/bin:/usr/sbin:/sbin"
export PKG_CONFIG_PATH="${VK_SDK_MACOS}/lib/pkgconfig:/opt/homebrew/opt/llvm/lib/pkgconfig:/opt/homebrew/opt/libclc/share/pkgconfig:/opt/homebrew/opt/spirv-llvm-translator/lib/pkgconfig:${PKG_CONFIG_PATH:-}"
export CMAKE_PREFIX_PATH="/opt/homebrew/opt/llvm:/opt/homebrew/opt/spirv-llvm-translator:${VK_SDK_MACOS}:${CMAKE_PREFIX_PATH:-}"
export LIBRARY_PATH="/opt/homebrew/opt/zstd/lib:${LIBRARY_PATH:-}"

if [ ! -d "${MESA_SRC}/.git" ]; then
  echo "Expected Mesa checkout at ${MESA_SRC}" >&2
  exit 1
fi

rm -rf "${MESA_BUILD}"
meson setup "${MESA_BUILD}" "${MESA_SRC}" \
  --buildtype=release \
  -Dplatforms=macos \
  -Dvulkan-drivers=kosmickrisp \
  -Dgallium-drivers= \
  -Dopengl=false \
  -Dzstd=disabled \
  -Dshared-llvm=enabled \
  -Dstrip=true \
  --prefer-static

ninja -C "${MESA_BUILD}" src/kosmickrisp/vulkan/libvulkan_kosmickrisp.dylib
echo "Built: ${MESA_BUILD}/src/kosmickrisp/vulkan/libvulkan_kosmickrisp.dylib"
