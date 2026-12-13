#!/usr/bin/env bash
CONFIG_FILE="$DEFCONFIG"

set_config_value() {
  local symbol="$1"
  local value="$2"
  local clean_symbol tmp

  clean_symbol="${symbol#CONFIG_}"
  tmp="$(mktemp)"
  grep -v -E "^(CONFIG_${clean_symbol}=|# CONFIG_${clean_symbol} is not set$)" "$CONFIG_FILE" > "$tmp" || true
  case "$value" in
    n)
      printf '# CONFIG_%s is not set\n' "$clean_symbol" >> "$tmp"
      ;;
    *)
      printf 'CONFIG_%s=%s\n' "$clean_symbol" "$value" >> "$tmp"
      ;;
  esac
  mv "$tmp" "$CONFIG_FILE"
}

disable_config() {
  set_config_value "$1" n
}

enable_legacy_full_algos() {
  set_config_value CONFIG_CRYPTO_LZO y
  set_config_value CONFIG_CRYPTO_LZ4 y
  set_config_value CONFIG_CRYPTO_DEFLATE y
  set_config_value CONFIG_CRYPTO_ZSTD y
}

enable_modern_full_algos() {
  set_config_value CONFIG_ZRAM_BACKEND_LZO y
  set_config_value CONFIG_ZRAM_BACKEND_LZ4 y
  set_config_value CONFIG_ZRAM_BACKEND_LZ4HC y
  set_config_value CONFIG_ZRAM_BACKEND_ZSTD y
  set_config_value CONFIG_ZRAM_BACKEND_DEFLATE y
  set_config_value CONFIG_ZRAM_BACKEND_842 y
}

enable_legacy_algo() {
  local algo="$1"
  case "$algo" in
    "lzo")        set_config_value CONFIG_CRYPTO_LZO y ;;
    "lz4")        set_config_value CONFIG_CRYPTO_LZ4 y ;;
    "lz4hc")      set_config_value CONFIG_CRYPTO_LZ4HC y ;;
    "lz4k")       set_config_value CONFIG_CRYPTO_LZ4K y ;;
    "lz4k_oplus") set_config_value CONFIG_CRYPTO_LZ4K_OPLUS y ;;
    "lz4kd")      set_config_value CONFIG_CRYPTO_LZ4KD y ;;
    "deflate")    set_config_value CONFIG_CRYPTO_DEFLATE y ;;
    "842")        set_config_value CONFIG_CRYPTO_842 y ;;
    "zstd")       set_config_value CONFIG_CRYPTO_ZSTD y ;;
    *) echo "::warning::未知的 ZRAM 算法: $algo，跳过" ;;
  esac
}

enable_modern_algo() {
  local algo="$1"
  case "$algo" in
    "lzo")        set_config_value CONFIG_ZRAM_BACKEND_LZO y ;;
    "lz4")        set_config_value CONFIG_ZRAM_BACKEND_LZ4 y ;;
    "lz4hc")      set_config_value CONFIG_ZRAM_BACKEND_LZ4HC y ;;
    "deflate")    set_config_value CONFIG_ZRAM_BACKEND_DEFLATE y ;;
    "842")        set_config_value CONFIG_ZRAM_BACKEND_842 y ;;
    "zstd")       set_config_value CONFIG_ZRAM_BACKEND_ZSTD y ;;
    "lz4k"|"lz4k_oplus"|"lz4kd")
      echo "::warning::${algo} 暂不支持新式 zram backend（6.12/6.18），跳过"
      ;;
    *)
      echo "::warning::未知的 ZRAM 算法: $algo，跳过"
      ;;
  esac
}

if [ "${ABK_KERNEL_VERSION}" = "5.10" ]; then
  set_config_value CONFIG_MODULE_SIG n
fi

set_config_value CONFIG_ZSMALLOC y
set_config_value CONFIG_ZRAM y

python3 - "$KERNEL_ROOT" <<'PY'
import re
import sys
from pathlib import Path

root = Path(sys.argv[1])
ENTRIES = ("drivers/block/zram/zram.ko", "mm/zsmalloc.ko")
QUOTES = "\"'"
patched, skipped = [], []
for rel in ("common/modules.bzl", "common/bazel/modules_private.bzl"):
    path = root / rel
    if not path.exists():
        skipped.append(rel)
        continue
    text = path.read_text(encoding="utf-8")
    new = text
    for entry in ENTRIES:
        escaped = re.escape(entry)
        line_pattern = re.compile(
            rf"^[ \t]*[{QUOTES}]{escaped}[{QUOTES}][ \t]*,?[ \t]*(?:#.*)?\n?",
            re.M,
        )
        new, removed_count = line_pattern.subn("", new)
        if removed_count == 0:
            new = re.sub(rf"[{QUOTES}]{escaped}[{QUOTES}][ \t]*,", "", new)
        if entry in new:
            raise SystemExit(f"{rel}: 无法安全移除模块条目 {entry}")
    if new != text:
        path.write_text(new, encoding="utf-8")
        patched.append(rel)
print("ZRAM/ZSMALLOC 模块清单清理:", ", ".join(patched) if patched else "无条目可删")
print("未找到的清单文件:", ", ".join(skipped) if skipped else "无")
PY

if grep -q "CONFIG_ZSMALLOC=y" "$CONFIG_FILE" && grep -q "CONFIG_ZRAM=y" "$CONFIG_FILE"; then
  if [ "${EFFECTIVE_MODERN_GKI:-false}" != "true" ]; then
    while IFS= read -r line; do
      case "$line" in
        ''|'#'*) continue ;;
        CONFIG_*=*)
          set_config_value "${line%%=*}" "${line#*=}"
          ;;
      esac
    done < "$ZZH_PATCHES/config/zram.config"
  fi
fi

# ---- ZRAM 完整算法支持 ----
if [ "${EFFECTIVE_ZRAM_FULL_ALGO:-false}" = "true" ]; then
  echo "启用 ZRAM 完整算法支持..."
  if [ "${EFFECTIVE_MODERN_GKI:-false}" = "true" ]; then
    enable_modern_full_algos
  else
    enable_legacy_full_algos
  fi
elif [ -n "${EFFECTIVE_ZRAM_EXTRA_ALGOS:-}" ]; then
  # ---- 自定义单独算法 ----
  echo "添加自定义 ZRAM 算法: $EFFECTIVE_ZRAM_EXTRA_ALGOS"
  IFS=',' read -ra ALGOS <<< "$EFFECTIVE_ZRAM_EXTRA_ALGOS"
  for raw_algo in "${ALGOS[@]}"; do
    algo=$(echo "$raw_algo" | tr '[:upper:]' '[:lower:]' | tr -d ' ')
    if [ "${EFFECTIVE_MODERN_GKI:-false}" = "true" ]; then
      enable_modern_algo "$algo"
    else
      enable_legacy_algo "$algo"
    fi
  done
fi
