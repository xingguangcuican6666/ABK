#!/usr/bin/env bash
if [ "${EFFECTIVE_ZRAM_LEGACY_LZ4K:-true}" = "true" ]; then
  echo "升级 LZ4..."
  rm -f lib/lz4/lz4_compress.c lib/lz4/lz4_decompress.c lib/lz4/lz4defs.h lib/lz4/lz4hc_compress.c

  cp -r $ZZH_PATCHES/zram/lz4/* ./lib/lz4/
  cp -r $ZZH_PATCHES/zram/include/linux/* ./include/linux/
  bash $ZZH_PATCHES/zram/apply_lz4_neon.sh

  if [ -f "fs/f2fs/Makefile" ] && ! grep -qF "f2fs-\$(CONFIG_F2FS_IOSTAT) += iostat.o" "fs/f2fs/Makefile"; then
    echo "f2fs-\$(CONFIG_F2FS_IOSTAT) += iostat.o" >> "fs/f2fs/Makefile"
  fi

  cp -r $SUKISU_PATCHES/other/zram/lz4k/include/linux/* ./include/linux/
  cp -r $SUKISU_PATCHES/other/zram/lz4k/lib/* ./lib/
  cp -r $SUKISU_PATCHES/other/zram/lz4k/crypto/* ./crypto/
  cp -r $SUKISU_PATCHES/other/zram/lz4k_oplus ./lib/

  for zram_patch_name in lz4kd.patch lz4k_oplus.patch; do
    zram_patch_file="$SUKISU_PATCHES/other/zram/zram_patch/${ABK_KERNEL_VERSION}/$zram_patch_name"
    if [ ! -f "$zram_patch_file" ]; then
      echo "::warning::$zram_patch_name 不存在，跳过 ${ABK_KERNEL_VERSION} 的 SukiSU ZRAM 集成补丁"
      continue
    fi

    cp "$zram_patch_file" ./
    if ! patch -p1 -F 3 < "$zram_patch_name"; then
      echo "::warning::$zram_patch_name 应用失败，可能已应用或上下文不匹配"
    fi
  done
else
  echo "${ABK_KERNEL_VERSION} 检测到新式 zram backend，跳过 legacy LZ4K/LZ4KD/LZ4K_OPLUS 补丁栈。"
fi
