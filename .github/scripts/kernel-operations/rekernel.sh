#!/usr/bin/env bash
set -euo pipefail
echo "Integrating Re-Kernel..."
TMP_REKERNEL="$RUNNER_TEMP/rekernel"
rm -rf "$TMP_REKERNEL"
git clone --depth 1 https://github.com/Sakion-Team/Re-Kernel.git "$TMP_REKERNEL"

REKERNEL_SRC="$TMP_REKERNEL/LKM-Source"
if [ ! -d "$REKERNEL_SRC" ]; then
  echo "::error::Re-Kernel upstream 缺少 LKM-Source 目录"
  exit 1
fi

test -f "$REKERNEL_SRC/Makefile"
test -f "$REKERNEL_SRC/Kconfig"
test -f "$REKERNEL_SRC/rekernel_main.c"
test -f "$REKERNEL_SRC/rekernel.h"

# 准备驱动源码（上游已改为多文件结构）
rm -rf common/drivers/rekernel
mkdir -p common/drivers/rekernel
cp "$REKERNEL_SRC"/*.c common/drivers/rekernel/
cp "$REKERNEL_SRC"/*.h common/drivers/rekernel/
cp "$REKERNEL_SRC/Makefile" common/drivers/rekernel/
cp "$REKERNEL_SRC/Kconfig" common/drivers/rekernel/

# 适配上游 LKM Makefile 到 in-tree 构建
sed -i 's/^obj-m[[:space:]]*:=/obj-$(CONFIG_REKERNEL) +=/' common/drivers/rekernel/Makefile

# 适配上游 Kconfig 到 ABK 当前的 in-tree 默认启用方式
sed -i '/depends on MODULES/d' common/drivers/rekernel/Kconfig
sed -i '0,/bool "Re:Kernel module"/s//bool "Re:Kernel support (GKI Vendor Hooks)"/' common/drivers/rekernel/Kconfig
sed -i '0,/default n/s//\tdefault y/' common/drivers/rekernel/Kconfig

# 挂载到驱动树
if ! grep -qF 'source "drivers/rekernel/Kconfig"' common/drivers/Kconfig; then
  sed -i '/^endmenu$/i source "drivers/rekernel/Kconfig"' common/drivers/Kconfig
fi
if ! grep -qF 'obj-$(CONFIG_REKERNEL) += rekernel/' common/drivers/Makefile; then
  echo 'obj-$(CONFIG_REKERNEL) += rekernel/' >> common/drivers/Makefile
fi

# 修正头文件包含路径（适配 in-tree 编译）
if [ -f common/drivers/rekernel/rekernel_binder.c ]; then
  sed -i 's|#include <../android/binder_internal.h>|#include "../../drivers/android/binder_internal.h"|g' common/drivers/rekernel/rekernel_binder.c
  grep -qF '#include <linux/seq_file.h>' common/drivers/rekernel/rekernel_binder.c || \
    sed -i '/#include <trace\/hooks\/binder.h>/a #include <linux/seq_file.h>' common/drivers/rekernel/rekernel_binder.c
fi

# 配置 defconfig（幂等）
grep -q '^CONFIG_REKERNEL=y$' "$DEFCONFIG" || echo "CONFIG_REKERNEL=y" >> "$DEFCONFIG"
grep -q '^CONFIG_REKERNEL_NETWORK=y$' "$DEFCONFIG" || echo "CONFIG_REKERNEL_NETWORK=y" >> "$DEFCONFIG"
