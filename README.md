# Manus Agent Android

An Android APK that runs an AI agent sandbox on-device via PRoot, with live VNC streaming and online LLM access.

## Features
- **On-device sandbox**: Alpine Linux runs inside PRoot (no root required)
- **Live VNC streaming**: Watch the agent's desktop in real-time via noVNC
- **Direct LLM integration**: Uses NVIDIA API for AI agent capabilities
- **Modern Material3 UI**: Bottom sheet chat, dark theme, pinch-to-zoom VNC
- **Tool server**: Python, Bash, Browse, Read/Write files

## Prerequisites
- Linux build machine (x86_64)
- Docker or QEMU user mode for ARM64 rootfs building
- Android SDK 34 + NDK 26+
- Java 17+

## Quick Start
```bash
# 1. Build the Alpine rootfs (needs QEMU aarch64 or ARM64 machine)
sudo make rootfs

# 2. Build or download PRoot for ARM64
make proot

# 3. Build the APK
make android

# 4. Install on device
adb install android/app/build/outputs/apk/debug/app-debug.apk
```

## Architecture
- `android/` - Android app (Kotlin + Gradle)
- `sandbox-builder/` - Build scripts for the Alpine rootfs
- `build-proot.sh` - Cross-compiles PRoot for ARM64

## Components
1. **ConfigActivity**: First-launch API key setup with QR scanning
2. **MainActivity**: Bottom sheet chat + VNC viewer
3. **SandboxService**: Foreground service running PRoot + Alpine
4. **VncActivity**: Fullscreen VNC with pinch-to-zoom
