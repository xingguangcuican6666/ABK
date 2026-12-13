#!/usr/bin/env bash
if [ "$KERNEL_VERSION" = "6.1" ]; then
  [ -f 001-lz4.patch ] && git apply -p1 < 001-lz4.patch || true
  [ -f 002-zstd.patch ] && patch -p1 < 002-zstd.patch || true
elif [ "$KERNEL_VERSION" = "6.6" ]; then
  [ -f 001-lz4.patch ] && git apply -p1 < 001-lz4.patch || true
fi
