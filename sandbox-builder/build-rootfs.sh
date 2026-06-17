#!/bin/bash
# Build Alpine ARM64 rootfs for the Android sandbox
# Run this on a Linux PC with QEMU user mode or an ARM64 machine.
set -e

ROOTFS_DIR="$(dirname "$0")/rootfs"
OVERLAY_DIR="$(dirname "$0")/overlay"
OUTPUT_FILE="$(dirname "$0")/../android/app/src/main/assets/sandbox.tar.gz"
ALPINE_VERSION="3.21"
ARCH="aarch64"

echo "==> Building Alpine $ALPINE_VERSION ($ARCH) rootfs"

rm -rf "$ROOTFS_DIR"
mkdir -p "$ROOTFS_DIR"

# Download Alpine minirootfs
ROOTFS_URL="https://dl-cdn.alpinelinux.org/alpine/v${ALPINE_VERSION}/releases/${ARCH}/alpine-minirootfs-${ALPINE_VERSION}.0-${ARCH}.tar.gz"
echo "Downloading $ROOTFS_URL"
curl -sL "$ROOTFS_URL" | tar -xz -C "$ROOTFS_DIR"

# Set up DNS for sandbox networking
mkdir -p "$ROOTFS_DIR/etc"
echo "nameserver 8.8.8.8" > "$ROOTFS_DIR/etc/resolv.conf"
echo "nameserver 1.1.1.1" >> "$ROOTFS_DIR/etc/resolv.conf"

# Install packages (using QEMU or native ARM chroot)
if command -v qemu-aarch64-static &>/dev/null; then
    cp "$(which qemu-aarch64-static)" "$ROOTFS_DIR/usr/bin/"
    CHROOT_CMD="chroot $ROOTFS_DIR /usr/bin/qemu-aarch64-static"
elif [ "$(uname -m)" = "aarch64" ]; then
    CHROOT_CMD="chroot $ROOTFS_DIR"
else
    echo "ERROR: Need qemu-aarch64-static or ARM64 machine to install packages"
    echo "Install: apt-get install qemu-user-static binfmt-support"
    exit 1
fi

# Bootstrap apk
$CHROOT_CMD /sbin/apk --repository "http://dl-cdn.alpinelinux.org/alpine/v${ALPINE_VERSION}/main/" --arch $ARCH --keys-dir /etc/apk/keys --initdb add alpine-base

# Install required packages
$CHROOT_CMD /sbin/apk add --no-cache \
    xvfb \
    x11vnc \
    python3 \
    nodejs \
    npm \
    chromium \
    chromium-chromedriver \
    font-noto \
    font-noto-cjk \
    xterm \
    eudev \
    mesa-dri-gallium \
    sudo \
    novnc \
    py3-pip

# Install websockify via pip
$CHROOT_CMD pip3 install websockify

# Create sandbox user
$CHROOT_CMD adduser -D -s /bin/sh sandbox

# Clean up
$CHROOT_CMD /sbin/apk cache clean
rm -f "$ROOTFS_DIR/usr/bin/qemu-aarch64-static" 2>/dev/null

# Copy overlay files
echo "Copying overlay…"
cp -r "$OVERLAY_DIR"/* "$ROOTFS_DIR/"

# Install tool-server dependencies
if [ -f "$ROOTFS_DIR/sandbox/package.json" ]; then
    $CHROOT_CMD sh -c "cd /sandbox && npm install --production"
fi

# Create archive
echo "Creating $OUTPUT_FILE"
cd "$ROOTFS_DIR"
tar -czf "$OUTPUT_FILE" .

echo "Done: $(du -h "$OUTPUT_FILE" | cut -f1)"
