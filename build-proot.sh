#!/bin/bash
# Cross-compile PRoot for Android ARM64 using Android NDK
set -e

NDK_DIR="${ANDROID_NDK_HOME:-$ANDROID_HOME/ndk/26.3.11579264}"
OUTPUT_DIR="$(dirname "$0")/../android/app/src/main/assets"

if [ ! -d "$NDK_DIR" ]; then
    echo "ERROR: Android NDK not found at $NDK_DIR"
    echo "Set ANDROID_NDK_HOME or ANDROID_HOME"
    exit 1
fi

TOOLCHAIN="$NDK_DIR/toolchains/llvm/prebuilt/linux-x86_64"
CC="$TOOLCHAIN/bin/aarch64-linux-android21-clang"
SYSROOT="$TOOLCHAIN/sysroot"

echo "==> Building PRoot for ARM64"
echo "Using NDK: $NDK_DIR"

BUILD_DIR="/tmp/proot-build"
rm -rf "$BUILD_DIR"
mkdir -p "$BUILD_DIR"

cd "$BUILD_DIR"
git clone --depth=1 https://github.com/proot-me/proot.git
cd proot

# Apply Android-specific patches if needed
# (PRoot may need patches for Android's missing ptrace features)

make -C src \
    CC="$CC" \
    SYSROOT="$SYSROOT" \
    CFLAGS="-static -Os -s -DNO_SYSCALL_LEVEL=1 -DWITHOUT_SEIZE=1" \
    proot

cp src/proot "$OUTPUT_DIR/proot-arm64"
echo "PRoot binary: $(ls -lh "$OUTPUT_DIR/proot-arm64")"
echo "Done"
