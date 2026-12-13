#!/usr/bin/env bash
set -euo pipefail

patches_dir="$RUNNER_TEMP/virtualization-support-patches"
rm -rf "$patches_dir"

# 上游 Droidspaces-OSS 的 GKI kABI 补丁与配置清单按 tag 演进，跟随 HEAD 会让
# 上游一次文档改动在同一天改变构建产物，因此默认钉到 v7.5.0。
# 优先级: 环境变量 ABK_DROIDSPACES_REF > config/config 的 droidspaces= > 默认值。
droidspaces_ref="${ABK_DROIDSPACES_REF:-}"
config_file="$GITHUB_WORKSPACE/config/config"
if [ -z "$droidspaces_ref" ] && [ -f "$config_file" ]; then
  droidspaces_ref="$(awk -F= '
    /^[[:space:]]*#/ { next }
    $1 == "droidspaces" {
      gsub(/^[[:space:]]+|[[:space:]]+$/, "", $2)
      print $2
      exit
    }' "$config_file")"
fi
droidspaces_ref="${droidspaces_ref:-$ABK_DROIDSPACES_DEFAULT_REF}"
echo "虚拟化补丁 ref: $droidspaces_ref"

python3 "$GITHUB_WORKSPACE/.github/scripts/cached-downloads.py" clone \
  https://github.com/ravindu644/Droidspaces-OSS.git "$patches_dir" \
  --ref "$droidspaces_ref" --depth 1

resolved_sha="$(git -C "$patches_dir" rev-parse HEAD)"
resolved_tag="$(git -C "$patches_dir" describe --tags --exact-match "$resolved_sha" 2>/dev/null || echo "$droidspaces_ref")"

gki_patches="$patches_dir/Documentation/resources/kernel-patches/GKI"
[ -d "$gki_patches" ] || {
  echo "::error::虚拟化补丁目录缺失: Documentation/resources/kernel-patches/GKI (ref=$droidspaces_ref)"
  exit 1
}

echo "VIRTUALIZATION_PATCHES_REF=$resolved_tag" >> $GITHUB_ENV
echo "VIRTUALIZATION_PATCHES_SHA=$resolved_sha" >> $GITHUB_ENV
echo "VIRTUALIZATION_SUPPORT_PATCHES=$gki_patches" >> $GITHUB_ENV
echo "已检出 Droidspaces-OSS@$resolved_tag ($resolved_sha)"
