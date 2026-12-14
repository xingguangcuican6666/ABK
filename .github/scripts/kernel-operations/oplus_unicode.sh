#!/usr/bin/env bash
if [ "$KERNEL_VERSION" = "6.1" ] || [ "$KERNEL_VERSION" = "6.6" ] || [ "$KERNEL_VERSION" = "6.12" ]; then
  cp "$WORKSPACE/kernel_patches/common/unicode_bypass_fix_6.1+.patch" "$COMMON_ROOT/unicode_bypass_fix.patch"
else
  cp "$WORKSPACE/kernel_patches/common/unicode_bypass_fix_6.1-.patch" "$COMMON_ROOT/unicode_bypass_fix.patch"
fi
patch --batch --forward -p1 < unicode_bypass_fix.patch
