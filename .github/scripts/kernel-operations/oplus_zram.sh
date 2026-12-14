#!/usr/bin/env bash
cp "$WORKSPACE/kernel_patches/zram_patches/001-lz4.patch" "$COMMON_ROOT/"
cp "$WORKSPACE/kernel_patches/zram_patches/lz4armv8.S" "$COMMON_ROOT/lib/"
cp "$WORKSPACE/kernel_patches/zram_patches/002-zstd.patch" "$COMMON_ROOT/"
if [ "$EFFECTIVE_USE_LZ4KD" != true ]; then
  case "$KERNEL_VERSION" in
    6.1|6.6) git apply -p1 001-lz4.patch ;;
  esac
  if [ "$KERNEL_VERSION" = 6.1 ]; then
    patch --batch --forward -p1 < 002-zstd.patch
  fi
fi
