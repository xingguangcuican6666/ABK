#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
STATE_DIR="${ABK_LOCAL_BUILD_STATE_DIR:-$ROOT_DIR/.local-build}"
ENV_FILE="$STATE_DIR/env.sh"
export ABK_LOCAL_BUILD_WORKSPACE_DIR="${ABK_LOCAL_BUILD_WORKSPACE_DIR:-}"

CLEAN_OUT=0
RESEED=0
NO_PACKAGE=0
PRINT_ENV=0

usage() {
    cat <<'EOF'
Usage: ./rebuild.sh [--clean-out] [--reseed] [--no-package] [--print-env]

  --clean-out   Remove build outputs before compiling.
  --reseed      Reset the workspace in place back to the template baseline.
  --no-package  Stop after kernel build, skip AnyKernel3 and boot image packaging.
  --print-env   Print loaded environment and exit.
EOF
}

log_info() {
    printf '[rebuild] %s\n' "$*"
}

log_warn() {
    printf '[rebuild][warn] %s\n' "$*" >&2
}

log_error() {
    printf '[rebuild][error] %s\n' "$*" >&2
    exit 1
}

require_dir() {
    local path="$1"
    [[ -d "$path" ]] || log_error "missing directory: $path"
}

require_file() {
    local path="$1"
    [[ -f "$path" ]] || log_error "missing file: $path"
}

read_shell_kv() {
    local file="$1"
    local key="$2"

    [[ -f "$file" ]] || return 0
    awk -F= -v target="$key" '
        /^[[:space:]]*#/ { next }
        $1 == target {
            value = substr($0, index($0, "=") + 1)
            gsub(/^[[:space:]\042\047]+|[[:space:]\042\047]+$/, "", value)
            print value
            exit
        }
    ' "$file"
}

bool_is_true() {
    case "${1,,}" in
        1|true|yes|on) return 0 ;;
        *) return 1 ;;
    esac
}

normalize_variant() {
    case "${1,,}" in
        none) printf 'None\n' ;;
        nyasu) printf 'NyaSU\n' ;;
        *) log_error "unsupported root solution: $1 (use None or NyaSU)" ;;
    esac
}

normalize_track() {
    case "${1,,}" in
        stable|"stable(标准)") printf 'Stable(标准)\n' ;;
        *) printf 'Stable(标准)\n' ;;
    esac
}

parse_args() {
    while (($# > 0)); do
        case "$1" in
            --clean-out)
                CLEAN_OUT=1
                ;;
            --reseed)
                RESEED=1
                ;;
            --no-package)
                NO_PACKAGE=1
                ;;
            --print-env)
                PRINT_ENV=1
                ;;
            -h|--help)
                usage
                exit 0
                ;;
            *)
                log_error "unknown argument: $1"
                ;;
        esac
        shift
    done
}

source_env() {
    [[ -f "$ENV_FILE" ]] || log_error "missing $ENV_FILE. Run ./init.sh first."
    # shellcheck disable=SC1090
    source "$ENV_FILE"
    : "${TEMPLATE_NAME:=$(basename "$TEMPLATE_ROOT")}"
    : "${TEMPLATE_BRANCH:=unknown}"
    : "${TEMPLATE_COMMON_BRANCH:=unknown}"
    : "${NYASU_MODULES:=}"
    : "${VIRTUALIZATION_SUPPORT:=off}"
    : "${VIRTUALIZATION_SOURCE:=$SOURCES_DIR/Droidspaces-OSS}"
    : "${VIRTUALIZATION_SUPPORT_PATCHES:=$VIRTUALIZATION_SOURCE/Documentation/resources/kernel-patches/GKI}"
    : "${VIRTUALIZATION_REF:=${ABK_DROIDSPACES_REF:-v7.1.0}}"
    : "${ABK_DROIDSPACES_REF:=$VIRTUALIZATION_REF}"
    : "${REVISION:=r1}"
    : "${ABK_MANAGER_CERT_ENV_FILE:=$ABK_SOURCE/app/signing/abk-manager-cert.env}"
    : "${ABK_MANAGER_PACKAGE:=$(read_shell_kv "$ABK_MANAGER_CERT_ENV_FILE" ABK_MANAGER_PACKAGE)}"
    : "${ABK_MANAGER_CERT_SIZE:=$(read_shell_kv "$ABK_MANAGER_CERT_ENV_FILE" ABK_MANAGER_CERT_SIZE)}"
    : "${ABK_MANAGER_CERT_SHA256:=$(read_shell_kv "$ABK_MANAGER_CERT_ENV_FILE" ABK_MANAGER_CERT_SHA256)}"
    : "${ABK_MANAGER_PACKAGE:=com.abk.kernel}"
    : "${ABK_MANAGER_CERT_SIZE:=1407}"
    : "${ABK_MANAGER_CERT_SHA256:=34e5e843952277759603cd0f949770b24c868530d80d7baeff08776a7e132b16}"
}

setup_logging() {
    mkdir -p "$LOGS_DIR"
    BUILD_LOG="$LOGS_DIR/rebuild-$(date -u +%Y%m%d-%H%M%S).log"
    exec > >(tee -a "$BUILD_LOG") 2>&1
    log_info "logging to $BUILD_LOG"
}

assert_supported_template() {
    [[ "$ANDROID_VERSION" == "$TEMPLATE_ANDROID_VERSION" ]] || log_error "ANDROID_VERSION=$ANDROID_VERSION does not match template $TEMPLATE_ANDROID_VERSION"
    [[ "$KERNEL_VERSION" == "$TEMPLATE_KERNEL_VERSION" ]] || log_error "KERNEL_VERSION=$KERNEL_VERSION does not match template $TEMPLATE_KERNEL_VERSION"
    [[ "$SUB_LEVEL" == "$TEMPLATE_SUB_LEVEL" ]] || log_error "SUB_LEVEL=$SUB_LEVEL does not match template $TEMPLATE_SUB_LEVEL"
    [[ "$OS_PATCH_LEVEL" == "$TEMPLATE_OS_PATCH_LEVEL" ]] || log_error "OS_PATCH_LEVEL=$OS_PATCH_LEVEL does not match template $TEMPLATE_OS_PATCH_LEVEL"
}

clean_bazel_artifacts() {
    local root="$1"

    rm -rf "$root/out" \
           "$root/bazel-bin" \
           "$root/bazel-out" \
           "$root/bazel-testlogs"

    find "$root" -mindepth 1 -maxdepth 1 -type d -name 'bazel-*' -exec rm -rf {} + 2>/dev/null || true
}

ensure_layout() {
    require_dir "$TEMPLATE_ROOT"
    require_dir "$SOURCES_DIR"
    require_dir "$ABK_SOURCE"
    require_dir "$ANYKERNEL3_SOURCE"
    require_dir "$KERNEL_PATCHES_SOURCE"
    require_dir "$SUKISU_PATCHES_SOURCE"
    require_dir "$ACTION_BUILD_SOURCE"
    require_dir "$GCC_SOURCE"
    if [[ "${VIRTUALIZATION_SUPPORT:-off}" != "off" ]]; then
        require_dir "$VIRTUALIZATION_SOURCE"
    fi

    if [[ ! -d "$KERNEL_ROOT" ]]; then
        (( RESEED == 1 )) || log_error "missing $KERNEL_ROOT. Run ./init.sh again or use --reseed."
        return 0
    fi

    require_dir "$KERNEL_ROOT"
    require_file "$DEFCONFIG"
    require_file "$KERNEL_ROOT/build/kernel/kleaf/impl/stamp.bzl"
    require_file "$AVBTOOL"
    require_file "$MKBOOTIMG"
    require_file "$UNPACK_BOOTIMG"
    require_file "$BOOT_SIGN_KEY_PATH"
    mkdir -p "$ARTIFACTS_DIR" "$CACHE_DIR" "$STATE_DATA_DIR"
}

seed_workspace() {
    log_info "re-seeding workspace from template"

    rm -rf "$KERNEL_ROOT"
    mkdir -p "$WORKSPACE_DIR"

    rsync -a --delete \
        --exclude='out/' \
        --exclude='bazel-bin/' \
        --exclude='bazel-out/' \
        --exclude='bazel-testlogs/' \
        --exclude='bazel-*/' \
        "$TEMPLATE_ROOT"/ \
        "$KERNEL_ROOT"/

    clean_bazel_artifacts "$KERNEL_ROOT"

    rm -rf "$KERNEL_ROOT/gcc"
    rsync -a --delete "$GCC_SOURCE"/ "$KERNEL_ROOT/gcc"/

    rm -f "$STATE_DATA_DIR/profile.env"
    rm -f "$STATE_DATA_DIR/current-profile.env"
}

reset_workspace_state() {
    local repo_tool="$KERNEL_ROOT/.repo/repo/repo"
    local project_list="$KERNEL_ROOT/.repo/project.list"
    local -a missing_projects=()

    log_info "resetting workspace repositories in place"

    require_file "$repo_tool"
    require_file "$project_list"

    if [[ -d "$KERNEL_ROOT/KernelSU" ]]; then
        rm -rf "$KERNEL_ROOT/KernelSU"
    fi
    if [[ -d "$KERNEL_ROOT/Baseband-guard" ]]; then
        rm -rf "$KERNEL_ROOT/Baseband-guard"
    fi
    if [[ -d "$KERNEL_ROOT/gcc" ]]; then
        rm -rf "$KERNEL_ROOT/gcc"
    fi
    rm -rf "$WORKSPACE_DIR/nyasu-source" "$WORKSPACE_DIR/nyasu-worktrees" "$WORKSPACE_DIR"/nyasu-module-*
    rm -rf "$WORKSPACE_DIR/staging"

    while IFS= read -r rel_path; do
        [[ -n "$rel_path" ]] || continue
        if [[ -d "$KERNEL_ROOT/$rel_path/.git" || -L "$KERNEL_ROOT/$rel_path/.git" ]]; then
            git -C "$KERNEL_ROOT/$rel_path" reset --hard HEAD >/dev/null
            git -C "$KERNEL_ROOT/$rel_path" clean -fdx >/dev/null
        else
            missing_projects+=("$rel_path")
        fi
    done <"$project_list"

    if ((${#missing_projects[@]} > 0)); then
        log_info "restoring missing repo projects (${#missing_projects[@]})"
        (
            cd "$KERNEL_ROOT"
            "$repo_tool" sync -c -j4 --force-sync --no-clone-bundle --no-tags "${missing_projects[@]}"
        )
    fi

    rsync -a --delete "$GCC_SOURCE"/ "$KERNEL_ROOT/gcc"/

    clean_bazel_artifacts "$KERNEL_ROOT"
    mkdir -p "$ARTIFACTS_DIR" "$CACHE_DIR" "$STATE_DATA_DIR"
    rm -f "$STATE_DATA_DIR/profile.env" "$STATE_DATA_DIR/current-profile.env"
}

clean_outputs() {
    log_info "cleaning build outputs"
    clean_bazel_artifacts "$KERNEL_ROOT"
    rm -rf "$ARTIFACTS_DIR"/*
    mkdir -p "$ARTIFACTS_DIR" "$CACHE_DIR"
}

resolve_ksu_ref() {
    case "$(normalize_variant "$KSU_VARIANT")" in
        NyaSU) printf '%s\n' main ;;
        None) printf '%s\n' '' ;;
    esac
}

render_profile_snapshot() {
    cat >"$STATE_DATA_DIR/current-profile.env" <<EOF
ANDROID_VERSION=$ANDROID_VERSION
KERNEL_VERSION=$KERNEL_VERSION
SUB_LEVEL=$SUB_LEVEL
OS_PATCH_LEVEL=$OS_PATCH_LEVEL
REVISION=$REVISION
KSU_VARIANT=$(normalize_variant "$KSU_VARIANT")
KSU_TRACK=$(normalize_track "$KSU_TRACK")
KSU_CUSTOM_REF=$KSU_CUSTOM_REF
NYASU_MODULES=$NYASU_MODULES
ENABLE_SUSFS=$ENABLE_SUSFS
VIRTUALIZATION_SUPPORT=$VIRTUALIZATION_SUPPORT
VIRTUALIZATION_REF=${VIRTUALIZATION_REF:-$ABK_DROIDSPACES_REF}
USE_ZRAM=$USE_ZRAM
ZRAM_FULL_ALGO=$ZRAM_FULL_ALGO
ZRAM_EXTRA_ALGOS=$ZRAM_EXTRA_ALGOS
USE_BBG=$USE_BBG
USE_DDK=$USE_DDK
USE_NTSYNC=$USE_NTSYNC
USE_NETWORKING=$USE_NETWORKING
USE_KPM=$USE_KPM
KPM_PASSWORD=$KPM_PASSWORD
USE_REKERNEL=$USE_REKERNEL
SUPP_OP=$SUPP_OP
VERSION_INPUT=$VERSION_INPUT
BUILD_TIME=$BUILD_TIME
ABK_MANAGER_PACKAGE=$ABK_MANAGER_PACKAGE
ABK_MANAGER_CERT_SIZE=$ABK_MANAGER_CERT_SIZE
ABK_MANAGER_CERT_SHA256=$(printf '%s' "$ABK_MANAGER_CERT_SHA256" | tr '[:upper:]' '[:lower:]')
EOF
}

check_profile_compatibility() {
    render_profile_snapshot
    if [[ ! -f "$STATE_DATA_DIR/profile.env" ]]; then
        return 0
    fi
    if cmp -s "$STATE_DATA_DIR/profile.env" "$STATE_DATA_DIR/current-profile.env"; then
        return 0
    fi
    log_error "build knobs changed since the last seeded profile. Re-run with --reseed."
}

store_profile_snapshot() {
    cp "$STATE_DATA_DIR/current-profile.env" "$STATE_DATA_DIR/profile.env"
}

ensure_defconfig_value() {
    local cfg="$1"
    local value="$2"
    local line="${cfg}=${value}"

    if grep -qxF "$line" "$DEFCONFIG"; then
        return 0
    fi

    if grep -Eq "^${cfg}=|^# ${cfg} is not set$" "$DEFCONFIG"; then
        sed -i -E "s|^${cfg}=.*|${line}|; s|^# ${cfg} is not set$|${line}|" "$DEFCONFIG"
    else
        printf '%s\n' "$line" >>"$DEFCONFIG"
    fi
}

disable_defconfig_symbol() {
    local cfg="$1"
    local line="# ${cfg} is not set"

    if grep -qxF "$line" "$DEFCONFIG"; then
        return 0
    fi

    if grep -Eq "^${cfg}=|^# ${cfg} is not set$" "$DEFCONFIG"; then
        sed -i -E "s|^${cfg}=.*|${line}|; s|^# ${cfg} is not set$|${line}|" "$DEFCONFIG"
    else
        printf '%s\n' "$line" >>"$DEFCONFIG"
    fi
}

ensure_line_once() {
    local file="$1"
    local line="$2"
    grep -qF "$line" "$file" || printf '%s\n' "$line" >>"$file"
}

remove_line_if_present() {
    local file="$1"
    local line="$2"
    grep -qF "$line" "$file" || return 0
    python3 - "$file" "$line" <<'PY'
from pathlib import Path
import sys

path = Path(sys.argv[1])
line = sys.argv[2]
lines = path.read_text().splitlines()
path.write_text("\n".join([l for l in lines if l != line]) + "\n")
PY
}

trim_value() {
    local value="$1"
    value="${value#"${value%%[![:space:]]*}"}"
    value="${value%"${value##*[![:space:]]}"}"
    printf '%s\n' "$value"
}

patch_kallsyms_filters() {
    local path="$KERNEL_ROOT/common/scripts/kallsyms.c"
    require_file "$path"

    python3 - "$path" <<'PY'
import pathlib
import sys

path = pathlib.Path(sys.argv[1])
text = path.read_text()
needle = '\t\t".plt_branch.",\t\t/* ppc stub */\n'
insert = needle + '\t\t"__kcfi_typeid_",\t/* CFI type identifiers, including namespaced */\n'
if '"__kcfi_typeid_",\t/* CFI type identifiers, including namespaced */' not in text and needle in text:
    text = text.replace(needle, insert, 1)
    path.write_text(text)
PY
}

zram_uses_backend_objects() {
    local zram_kconfig="$KERNEL_ROOT/common/drivers/block/zram/Kconfig"
    [[ -f "$zram_kconfig" ]] && grep -q '^config ZRAM_BACKEND_ZSTDP$' "$zram_kconfig"
}

enable_zstdp_config() {
    ensure_defconfig_value CONFIG_CRYPTO_ZSTDP y
    disable_defconfig_symbol CONFIG_ZRAM_DEF_COMP_ZSTDP

    if zram_uses_backend_objects; then
        ensure_defconfig_value CONFIG_ZRAM_BACKEND_ZSTDP y
    fi
}


apply_stock_config() {
    local stock_src="$ABK_SOURCE/config/stock_defconfig"
    local stock_dst="$KERNEL_ROOT/common/arch/arm64/configs/stock_defconfig"
    local target_makefile="$KERNEL_ROOT/common/kernel/Makefile"

    [[ -f "$stock_src" ]] || return 0

    mkdir -p "$(dirname "$stock_dst")"
    cp "$stock_src" "$stock_dst"

    if grep -qF '$(obj)/config_data: $(KCONFIG_CONFIG) FORCE' "$target_makefile"; then
        sed -i 's|$(obj)/config_data: $(KCONFIG_CONFIG) FORCE|$(obj)/config_data: arch/arm64/configs/stock_defconfig FORCE|' "$target_makefile"
    fi
}

apply_glibc_fix() {
    local current_sub="$SUB_LEVEL"
    local glibc_version

    [[ "$current_sub" =~ ^[0-9]+$ ]] || current_sub=99999
    if ! {
        [[ "$ANDROID_VERSION" == "android13" && "$KERNEL_VERSION" == "5.10" && "$current_sub" -le 186 ]] ||
        [[ "$ANDROID_VERSION" == "android13" && "$KERNEL_VERSION" == "5.15" && "$current_sub" -le 119 ]] ||
        [[ "$ANDROID_VERSION" == "android14" && "$KERNEL_VERSION" == "6.1" && "$current_sub" -le 43 ]]
    }; then
        return 0
    fi

    glibc_version="$(ldd --version 2>/dev/null | head -n 1 | awk '{print $NF}')"
    if [[ "$(printf '%s\n' "2.38" "$glibc_version" | sort -V | head -n 1)" != "2.38" ]]; then
        return 0
    fi

    log_info "applying glibc 2.38 compatibility fix"
    (
        cd "$KERNEL_ROOT/common"
        sed -i '/\$(Q)\$(MAKE) -C \$(SUBCMD_SRC) OUTPUT=\$(abspath \$(dir \$@))\/ \$(abspath \$@)/s//$(Q)$(MAKE) -C $(SUBCMD_SRC) EXTRA_CFLAGS="$(CFLAGS)" OUTPUT=$(abspath $(dir $@))\/ $(abspath $@)/' tools/bpf/resolve_btfids/Makefile || true
    )
}

apply_supp_op() {
    bool_is_true "$SUPP_OP" || return 0
    log_info "injecting OnePlus 8E support"
    cp "$ABK_SOURCE/hmbird_patch.c" "$KERNEL_ROOT/common/drivers/hmbird_patch.c"
    ensure_line_once "$KERNEL_ROOT/common/drivers/Makefile" 'obj-y += hmbird_patch.o'
}

inject_kernelsu() {
    local variant python_runner
    variant="$(normalize_variant "$KSU_VARIANT")"
    if [[ "$variant" == "None" && -z "${NYASU_MODULES//[[:space:]]/}" ]]; then
        return 0
    fi

    python_runner="$(command -v python3.11 || command -v python3 || true)"
    [[ -n "$python_runner" ]] || log_error "Python 3 is required to prepare external module patches"
    if [[ "$variant" == "NyaSU" ]]; then
        "$python_runner" -c 'import sys; raise SystemExit(0 if sys.version_info >= (3, 11) else 1)' || \
            log_error "NyaSU SDK requires Python 3.11 or newer"
    fi

    rm -rf "$WORKSPACE_DIR/nyasu-source" "$WORKSPACE_DIR/nyasu-worktrees" \
        "$WORKSPACE_DIR"/nyasu-module-*
    log_info "preparing $variant root solution and external module patches"
    "$python_runner" "$ABK_SOURCE/.github/scripts/prepare-nyasu-build.py" \
        --root-solution "$variant" \
        --kernel-root "$KERNEL_ROOT" \
        --nyasu-root "$WORKSPACE_DIR/nyasu-source" \
        --worktree-root "$WORKSPACE_DIR/nyasu-worktrees" \
        --modules "${NYASU_MODULES:-}" \
        --kernel-version "$KERNEL_VERSION" \
        --sub-level "$SUB_LEVEL"
    if [[ "$variant" == "NyaSU" ]]; then
        ensure_defconfig_value CONFIG_KSU y
    fi
}

current_sublevel() {
    local value="${SUB_LEVEL:-99999}"
    [[ "$value" =~ ^[0-9]+$ ]] || value=99999
    printf '%s\n' "$value"
}

sub_in_range() {
    local value="$1"
    local min="$2"
    local max="$3"
    [[ "$value" =~ ^[0-9]+$ ]] || return 1
    (( value >= min && value <= max ))
}

fix_task_mmu_show_pad() {
    local file="$KERNEL_ROOT/common/fs/proc/task_mmu.c"
    [[ -f "$file" ]] || return 0

    if grep -qF 'goto show_pad;' "$file"; then
        sed -i -e 's/goto show_pad;/return 0;/' "$file"
    fi

    if grep -q '^[[:space:]]*show_pad:[[:space:]]*$' "$file" && ! grep -qF 'goto show_pad;' "$file"; then
        sed -i '/^[[:space:]]*show_pad:[[:space:]]*$/d' "$file"
    fi
}

prepare_profile() {
    inject_kernelsu
    apply_stock_config
    apply_glibc_fix
    apply_supp_op

    cp "$DEFCONFIG" "$DEFCONFIG.orig"
}

apply_ntsync() {
    bool_is_true "$USE_NTSYNC" || return 0
    log_info "applying NTsync patch stack"
    (
        cd "$KERNEL_ROOT/common"
        patch -p1 --forward <"$KERNEL_PATCHES_SOURCE/common/ntsync/ntsync_base.patch" || true
        patch -p1 --forward <"$KERNEL_PATCHES_SOURCE/common/ntsync/ntsync_compat_${ANDROID_VERSION}-${KERNEL_VERSION}.patch" || true
    )
    if [[ -f "$KERNEL_ROOT/common/drivers/misc/Kconfig" ]]; then
        sed -i '/^config NTSYNC$/,/^[[:space:]]*help$/{ s/^[[:space:]]*default[[:space:]]\+m$/\tdefault\ty/; }' "$KERNEL_ROOT/common/drivers/misc/Kconfig"
    fi
    ensure_defconfig_value CONFIG_NTSYNC y
}

apply_networking() {
    bool_is_true "$USE_NETWORKING" || return 0
    log_info "enabling networking enhancements"

    ensure_defconfig_value CONFIG_IP_SET y
    ensure_defconfig_value CONFIG_IP_SET_MAX 65534
    ensure_defconfig_value CONFIG_IP_SET_BITMAP_IP y
    ensure_defconfig_value CONFIG_IP_SET_BITMAP_IPMAC y
    ensure_defconfig_value CONFIG_IP_SET_BITMAP_PORT y
    ensure_defconfig_value CONFIG_IP_SET_HASH_IP y
    ensure_defconfig_value CONFIG_IP_SET_HASH_IPMARK y
    ensure_defconfig_value CONFIG_IP_SET_HASH_IPPORT y
    ensure_defconfig_value CONFIG_IP_SET_HASH_IPPORTIP y
    ensure_defconfig_value CONFIG_IP_SET_HASH_IPPORTNET y
    ensure_defconfig_value CONFIG_IP_SET_HASH_IPMAC y
    ensure_defconfig_value CONFIG_IP_SET_HASH_MAC y
    ensure_defconfig_value CONFIG_IP_SET_HASH_NETPORTNET y
    ensure_defconfig_value CONFIG_IP_SET_HASH_NET y
    ensure_defconfig_value CONFIG_IP_SET_HASH_NETNET y
    ensure_defconfig_value CONFIG_IP_SET_HASH_NETPORT y
    ensure_defconfig_value CONFIG_IP_SET_HASH_NETIFACE y
    ensure_defconfig_value CONFIG_IP_SET_LIST_SET y
    ensure_defconfig_value CONFIG_NETFILTER_XT_MATCH_ADDRTYPE y
    ensure_defconfig_value CONFIG_NETFILTER_XT_SET y
    ensure_defconfig_value CONFIG_IP6_NF_NAT y
    ensure_defconfig_value CONFIG_IP6_NF_TARGET_MASQUERADE y
    ensure_defconfig_value CONFIG_TCP_CONG_ADVANCED y
    ensure_defconfig_value CONFIG_TCP_CONG_BIC y
    ensure_defconfig_value CONFIG_TCP_CONG_BBR y
    ensure_defconfig_value CONFIG_TCP_CONG_CUBIC y
    ensure_defconfig_value CONFIG_TCP_CONG_WESTWOOD y
    ensure_defconfig_value CONFIG_TCP_CONG_HTCP y
    ensure_defconfig_value CONFIG_DEFAULT_BBR y
    ensure_defconfig_value CONFIG_DEFAULT_TCP_CONG '"bbr"'
    ensure_defconfig_value CONFIG_NET_SCH_FQ y
    ensure_defconfig_value CONFIG_NET_SCH_FQ_CODEL y
}

apply_virtualization_support() {
    local slot="${VIRTUALIZATION_SUPPORT:-off}"
    local patch_file slot_name ref

    [[ "$slot" != "off" ]] || return 0

    case "$KERNEL_VERSION" in
        5.10|5.15|6.1|6.6|6.12|6.18) ;;
        *) log_error "virtualization support is not implemented for kernel $KERNEL_VERSION" ;;
    esac

    # 6.12 and newer use a single kABI patch and ignore the padding slot selection.
    if [[ "$KERNEL_VERSION" == "6.12" || "$KERNEL_VERSION" == "6.18" ]]; then
        slot="on"
    else
        case "$slot" in
            678|123|345) ;;
            on) slot="678" ;;
            *) log_error "VIRTUALIZATION_SUPPORT must be one of: off, 678, 123, 345" ;;
        esac
    fi

    # Mirror the workflow pin: config/config carries droidspaces=<ref>, default v7.1.0.
    # Following upstream HEAD would let a docs-only change alter build output.
    ref="${ABK_DROIDSPACES_REF:-}"
    if [[ -z "$ref" && -f "$ABK_SOURCE/config/config" ]]; then
        ref="$(awk -F= '
            /^[[:space:]]*#/ { next }
            $1 == "droidspaces" {
                gsub(/^[[:space:]]+|[[:space:]]+$/, "", $2)
                print $2
                exit
            }' "$ABK_SOURCE/config/config")"
    fi
    ref="${ref:-v7.1.0}"

    local repo_url="https://github.com/ravindu644/Droidspaces-OSS.git"
    local marker="$VIRTUALIZATION_SOURCE/.git/abk-droidspaces-ref"
    local cached_ref=""

    # Record which ref produced the checkout. Comparing it avoids both a stale tree
    # after a pin change and a network round trip on every rebuild.
    [[ -f "$marker" ]] && cached_ref="$(cat "$marker" 2>/dev/null || true)"

    if [[ "$cached_ref" == "$ref" && -d "$VIRTUALIZATION_SUPPORT_PATCHES" ]]; then
        log_info "virtualization patches already at $ref"
    else
        log_info "cloning virtualization support patches ($ref)"
        rm -rf "$VIRTUALIZATION_SOURCE"
        mkdir -p "$(dirname "$VIRTUALIZATION_SOURCE")"
        if [[ "$ref" =~ ^[0-9a-fA-F]{40}$ ]]; then
            # A commit pin is not fetchable by --branch; clone and detach onto it.
            git clone --no-checkout "$repo_url" "$VIRTUALIZATION_SOURCE"
            git -C "$VIRTUALIZATION_SOURCE" checkout --detach "$ref"
        else
            git clone --depth 1 --branch "$ref" "$repo_url" "$VIRTUALIZATION_SOURCE"
        fi
        printf '%s\n' "$ref" >"$marker"
    fi
    [[ -d "$VIRTUALIZATION_SUPPORT_PATCHES" ]] || \
        log_error "missing $VIRTUALIZATION_SUPPORT_PATCHES in the Droidspaces checkout ($ref)"

    if [[ "$KERNEL_VERSION" == "6.12" || "$KERNEL_VERSION" == "6.18" ]]; then
        patch_file="$VIRTUALIZATION_SUPPORT_PATCHES/kernel-6.12/001.GKI-6.12-or-above-fix_sysvipc_kabi.patch"
    else
        slot_name="$(sed 's/\(.\)/\1_/g; s/_$//' <<<"$slot")"
        patch_file="$VIRTUALIZATION_SUPPORT_PATCHES/below-kernel-6.12/001.GKI-below-6.12-fix_sysvipc_kabi_${slot_name}.patch"
    fi

    (
        cd "$KERNEL_ROOT/common"
        if patch -p1 --forward --dry-run <"$patch_file" >/dev/null 2>&1; then
            patch -p1 --forward <"$patch_file"
        elif patch -p1 --reverse --dry-run <"$patch_file" >/dev/null 2>&1; then
            :
        elif [[ "$KERNEL_VERSION" == "6.12" || "$KERNEL_VERSION" == "6.18" ]]; then
            perl -0pi -e 's/(\n\tunsigned int\s+rt_priority;\n)/$1\n#ifdef CONFIG_SYSVIPC\n\tunion {\n\t\tchar __kabi_ignored_0;\n\t\tstruct sysv_sem\t\t\tsysvsem;\n\t}__attribute__((packed));\n\tunion {\n\t\tchar __kabi_ignored_1;\n\t\tstruct sysv_shm\t\t\tsysvshm;\n\t}__attribute__((packed));\n#endif\n/s or die "rt_priority anchor not found\n";' include/linux/sched.h
            perl -0pi -e 's/#ifdef CONFIG_SYSVIPC\n\tstruct sysv_sem\s+sysvsem;\n\tstruct sysv_shm\s+sysvshm;\n#endif/#ifdef CONFIG_SYSVIPC\n\t\/\/ struct sysv_sem\t\t\tsysvsem;\n\t\/\/ struct sysv_shm\t\t\tsysvshm;\n#endif/s' include/linux/sched.h
            grep -qF 'char __kabi_ignored_0;' include/linux/sched.h || \
                log_error "virtualization SYSVIPC 6.12+ kABI fallback failed"
        else
            # Upstream hunks are written against a fixed context and ACK branches lay out
            # the KABI reserve block differently (5.10 already uses slots 1/2, 6.1 uses
            # 1/2/3), so 123 and 345 reject on most branches. Rewrite in place for the
            # selected slot, and fail loudly when the slot is already occupied rather than
            # silently producing a kernel that breaks kABI.
            ABK_SYSVIPC_SLOT="$slot" python3 - <<'PY' || \
                log_error "virtualization SYSVIPC kABI fallback failed for slot $slot (reserve slots may be occupied; use 678)"
import os
import re
import sys
from pathlib import Path

slot = os.environ["ABK_SYSVIPC_SLOT"]
sched = Path("include/linux/sched.h")
if not re.fullmatch(r"[1-8]{3}", slot) or len(set(slot)) != 3:
    sys.exit(f"invalid slot: {slot}")
first, second, third = slot

text = sched.read_text()
occupied = sorted(set(re.findall(r"ANDROID_KABI_USE\((\d),", text)))
conflicts = sorted(set(occupied) & set(slot))
if conflicts:
    sys.exit(
        "slot {} is already taken by ANDROID_KABI_USE({}); pick another slot "
        "(678 fits every current ACK line)".format(slot, ",".join(conflicts))
    )

fields = (
    "#ifdef CONFIG_SYSVIPC\n"
    "\tstruct sysv_sem\t\t\tsysvsem;\n"
    "\tstruct sysv_shm\t\t\tsysvshm;\n"
    "#endif"
)
commented = (
    "#ifdef CONFIG_SYSVIPC\n"
    "\t// struct sysv_sem\t\t\tsysvsem;\n"
    "\t// struct sysv_shm\t\t\tsysvshm;\n"
    "#endif"
)
if fields not in text:
    sys.exit("CONFIG_SYSVIPC fields are not in their stock shape")

reserve = (
    "\tANDROID_KABI_RESERVE({});\n"
    "\tANDROID_KABI_RESERVE({});\n"
    "\tANDROID_KABI_RESERVE({});"
).format(first, second, third)
if reserve not in text:
    sys.exit(f"ANDROID_KABI_RESERVE({first},{second},{third}) block not found")
replacement = (
    "\n#ifdef CONFIG_SYSVIPC\n"
    "\tANDROID_KABI_USE({}, struct sysv_sem sysvsem);\n"
    "\t_ANDROID_KABI_REPLACE(ANDROID_KABI_RESERVE({}); ANDROID_KABI_RESERVE({}), "
    "struct sysv_shm sysvshm);\n"
    "#else\n"
    "{}\n"
    "#endif"
).format(first, second, third, reserve)

text = text.replace(fields, commented, 1).replace(reserve, replacement, 1)
sched.write_text(text)
PY
            grep -qF "ANDROID_KABI_USE(${slot:0:1}, struct sysv_sem sysvsem);" include/linux/sched.h || \
                log_error "virtualization SYSVIPC kABI fallback produced no marker for slot $slot"
        fi
    )

    # 5.10 and older also need the POSIX_MQUEUE kABI fix, or enabling
    # CONFIG_POSIX_MQUEUE moves struct user_struct and vendor modules refuse to load.
    if [[ "$KERNEL_VERSION" == "5.10" ]]; then
        patch_file="$VIRTUALIZATION_SUPPORT_PATCHES/below-kernel-6.12/002.5.10_or_lower_use_android_abi_padding_for_posix_mqueue.patch"
        (
            cd "$KERNEL_ROOT/common"
            if patch -p1 --forward --dry-run <"$patch_file" >/dev/null 2>&1; then
                patch -p1 --forward <"$patch_file"
            elif patch -p1 --reverse --dry-run <"$patch_file" >/dev/null 2>&1; then
                :
            else
                perl -0pi -e 's/#ifdef CONFIG_POSIX_MQUEUE\n\t\/\* protected by mq_lock\t\*\/\n\tunsigned long mq_bytes;\t\/\* How many bytes can be allocated to mqueue\? \*\/\n#endif/#ifdef CONFIG_POSIX_MQUEUE\n\t\/\* protected by mq_lock\t\*\/\n\t\/\/unsigned long mq_bytes;\t\/\* How many bytes can be allocated to mqueue? \*\/\n#endif/s' include/linux/sched/user.h
                perl -0pi -e 's/\tANDROID_KABI_RESERVE\(1\);\n\tANDROID_KABI_RESERVE\(2\);\n\tANDROID_OEM_DATA_ARRAY\(1, 2\);/\n#if defined(CONFIG_POSIX_MQUEUE)\n\tANDROID_KABI_USE(1, unsigned long mq_bytes);\n\tANDROID_KABI_RESERVE(2);\n\tANDROID_OEM_DATA_ARRAY(1, 2);\n#else\n\tANDROID_KABI_RESERVE(1);\n\tANDROID_KABI_RESERVE(2);\n\tANDROID_OEM_DATA_ARRAY(1, 2);\n#endif/s' include/linux/sched/user.h
                grep -qF 'ANDROID_KABI_USE(1, unsigned long mq_bytes);' include/linux/sched/user.h || \
                    log_error "virtualization POSIX_MQUEUE kABI fallback failed"
            fi
        )
    fi

    # Enabling IPC_NS on 6.12 and newer makes rust_binder.ko reference init_ipc_ns
    # and put_ipc_ns, which the AOSP common branches do not export yet.
    if [[ "$KERNEL_VERSION" == "6.12" || "$KERNEL_VERSION" == "6.18" ]]; then
        (
            cd "$KERNEL_ROOT/common"
            if [[ -f ipc/msgutil.c ]] && ! grep -qF 'EXPORT_SYMBOL(init_ipc_ns);' ipc/msgutil.c; then
                sed -i '/^struct msg_msgseg {/i EXPORT_SYMBOL(init_ipc_ns);' ipc/msgutil.c
            fi
            if [[ -f ipc/namespace.c ]] && ! grep -qF 'EXPORT_SYMBOL(put_ipc_ns);' ipc/namespace.c; then
                sed -i '/^static struct ns_common \*ipcns_get(/i EXPORT_SYMBOL(put_ipc_ns);' ipc/namespace.c
            fi
        )
    fi

    enable_virtualization_config() {
        local cfg="$1"
        if grep -q "^${cfg}=y" "$DEFCONFIG"; then
            return 0
        elif grep -q "^# ${cfg} is not set" "$DEFCONFIG"; then
            sed -i "s/^# ${cfg} is not set$/${cfg}=y/" "$DEFCONFIG"
        else
            echo "${cfg}=y" >> "$DEFCONFIG"
        fi
    }

    enable_virtualization_config CONFIG_SYSVIPC
    enable_virtualization_config CONFIG_POSIX_MQUEUE
    enable_virtualization_config CONFIG_IPC_NS
    enable_virtualization_config CONFIG_PID_NS
    enable_virtualization_config CONFIG_DEVTMPFS

    # Upstream v7.1.0 GKI list: Docker unsafe-procfs fix, NAT66 and macvlan.
    # macvlan is kABI-safe: upstream measured no change across 8423 exported
    # symbols on a 5.15 GKI tree, and the driver is self-contained.
    enable_virtualization_config CONFIG_USER_NS
    enable_virtualization_config CONFIG_IP6_NF_NAT
    enable_virtualization_config CONFIG_IP6_NF_TARGET_MASQUERADE
    enable_virtualization_config CONFIG_MACVLAN

    enable_virtualization_config CONFIG_NETFILTER_XT_MATCH_ADDRTYPE
    enable_virtualization_config CONFIG_NETFILTER_XT_TARGET_LOG
    enable_virtualization_config CONFIG_NETFILTER_XT_MATCH_RECENT
    enable_virtualization_config CONFIG_IP_SET
    enable_virtualization_config CONFIG_IP_SET_HASH_IP
    enable_virtualization_config CONFIG_IP_SET_HASH_NET
    enable_virtualization_config CONFIG_NETFILTER_XT_SET
    enable_virtualization_config CONFIG_NETFILTER_XT_TARGET_REJECT
    enable_virtualization_config CONFIG_IP_NF_TARGET_REJECT
    enable_virtualization_config CONFIG_TMPFS_XATTR
    enable_virtualization_config CONFIG_TMPFS_POSIX_ACL

    # Upstream v7.1.0 keeps CONFIG_CFS_BANDWIDTH and CONFIG_CGROUP_PIDS off on GKI:
    # they resize scheduler and cgroup structures, change the CRC of roughly four
    # thousand exported symbols, and no kABI patch covers them. A local build only
    # produces boot.img, so vendor_boot/vendor_dlkm/system_dlkm cannot be rebuilt
    # and reflashed together with it. The stock defconfigs of android16-6.12 and
    # android17-6.18 already ship both, which is upstream baseline and stays as is.
    local forbidden
    [[ -f "$DEFCONFIG.orig" ]] || log_error "missing defconfig baseline $DEFCONFIG.orig; cannot verify the virtualization options are kABI-safe"
    for forbidden in CONFIG_CFS_BANDWIDTH CONFIG_CGROUP_PIDS; do
        if ! grep -qxF "${forbidden}=y" "$DEFCONFIG.orig" && grep -qxF "${forbidden}=y" "$DEFCONFIG"; then
            log_error "virtualization refuses to enable ${forbidden}: no kABI patch covers it on GKI and vendor modules would fail to load"
        fi
    done
}

apply_zram_stack() {
    bool_is_true "$USE_ZRAM" || return 0
    [[ "$KERNEL_VERSION" != "6.12" ]] || log_error "ZRAM enhancement is disabled for kernel 6.12"

    log_info "applying ZRAM patch stack"
    (
        cd "$KERNEL_ROOT/common"
        rm -f lib/lz4/lz4_compress.c lib/lz4/lz4_decompress.c lib/lz4/lz4defs.h lib/lz4/lz4hc_compress.c
        cp -r "$ABK_SOURCE/zram/lz4/." ./lib/lz4/
        cp -r "$ABK_SOURCE/zram/include/linux/." ./include/linux/
        bash "$ABK_SOURCE/zram/apply_lz4_neon.sh"

        if [[ -f "fs/f2fs/Makefile" ]] && ! grep -qF 'f2fs-$(CONFIG_F2FS_IOSTAT) += iostat.o' "fs/f2fs/Makefile"; then
            printf '%s\n' 'f2fs-$(CONFIG_F2FS_IOSTAT) += iostat.o' >>"fs/f2fs/Makefile"
        fi

        cp -r "$SUKISU_PATCHES_SOURCE/other/zram/lz4k/include/linux/." ./include/linux/
        cp -r "$SUKISU_PATCHES_SOURCE/other/zram/lz4k/lib/." ./lib/
        cp -r "$SUKISU_PATCHES_SOURCE/other/zram/lz4k/crypto/." ./crypto/
        cp -r "$SUKISU_PATCHES_SOURCE/other/zram/lz4k_oplus" ./lib/

        for patch_name in lz4kd.patch lz4k_oplus.patch; do
            local_patch="$SUKISU_PATCHES_SOURCE/other/zram/zram_patch/${KERNEL_VERSION}/${patch_name}"
            [[ -f "$local_patch" ]] || continue
            cp "$local_patch" ./
            patch -p1 -F 3 <"$patch_name" || true
        done

        log_info "integrating zstdp support"
        mkdir -p "$CACHE_DIR"
        export RUNNER_TEMP="$CACHE_DIR"
        export ZZH_PATCHES="$ABK_SOURCE"
        bash "$ABK_SOURCE/zram/setup_zstdp.sh" integrate "$PWD"
    )
}

configure_zram_options() {
    local modules_bzl="$KERNEL_ROOT/common/modules.bzl"

    bool_is_true "$USE_ZRAM" || return 0

    if [[ "$KERNEL_VERSION" == "6.1" ]]; then
        ensure_defconfig_value CONFIG_ZSMALLOC y
        ensure_defconfig_value CONFIG_ZRAM y
    fi

    if grep -q '^CONFIG_ZSMALLOC=y$' "$DEFCONFIG" && grep -q '^CONFIG_ZRAM=y$' "$DEFCONFIG"; then
        cat "$ABK_SOURCE/config/zram.config" >>"$DEFCONFIG"
    fi

    if [[ -f "$modules_bzl" ]]; then
        if grep -q '^CONFIG_ZSMALLOC=y$' "$DEFCONFIG" && grep -q '^CONFIG_ZRAM=y$' "$DEFCONFIG"; then
            remove_line_if_present "$modules_bzl" '    "drivers/block/zram/zram.ko",'
            remove_line_if_present "$modules_bzl" '    "mm/zsmalloc.ko",'
        else
            ensure_line_once "$modules_bzl" '    "drivers/block/zram/zram.ko",'
            ensure_line_once "$modules_bzl" '    "mm/zsmalloc.ko",'
        fi
    fi

    if bool_is_true "$ZRAM_FULL_ALGO"; then
        ensure_defconfig_value CONFIG_CRYPTO_LZO y
        ensure_defconfig_value CONFIG_CRYPTO_LZ4 y
        ensure_defconfig_value CONFIG_CRYPTO_DEFLATE y
        ensure_defconfig_value CONFIG_CRYPTO_ZSTD y
        enable_zstdp_config
        ensure_defconfig_value CONFIG_ZRAM_DEF_COMP_LZORLE y
        ensure_defconfig_value CONFIG_ZRAM_DEF_COMP '"lzo-rle"'
    elif [[ -n "$ZRAM_EXTRA_ALGOS" ]]; then
        local algo
        IFS=',' read -r -a algos <<<"$ZRAM_EXTRA_ALGOS"
        for raw_algo in "${algos[@]}"; do
            algo="$(trim_value "$raw_algo")"
            [[ -n "$algo" ]] || continue
            case "${algo,,}" in
                lzo) ensure_defconfig_value CONFIG_CRYPTO_LZO y ;;
                lz4) ensure_defconfig_value CONFIG_CRYPTO_LZ4 y ;;
                lz4hc) ensure_defconfig_value CONFIG_CRYPTO_LZ4HC y ;;
                lz4k) ensure_defconfig_value CONFIG_CRYPTO_LZ4K y ;;
                lz4k_oplus) ensure_defconfig_value CONFIG_CRYPTO_LZ4K_OPLUS y ;;
                lz4kd) ensure_defconfig_value CONFIG_CRYPTO_LZ4KD y ;;
                deflate) ensure_defconfig_value CONFIG_CRYPTO_DEFLATE y ;;
                842) ensure_defconfig_value CONFIG_CRYPTO_842 y ;;
                zstd) ensure_defconfig_value CONFIG_CRYPTO_ZSTD y ;;
                zstdp) enable_zstdp_config ;;
                *) log_warn "unknown ZRAM algorithm: $algo" ;;
            esac
        done
    fi
}

apply_bbg() {
    bool_is_true "$USE_BBG" || return 0
    log_info "applying Baseband Guard"
    (
        cd "$KERNEL_ROOT"
        wget -qO- https://github.com/vc-teahouse/Baseband-guard/raw/main/setup.sh | bash
    )
    ensure_defconfig_value CONFIG_BBG y
    sed -i '/^config LSM$/,/^help$/{ /^[[:space:]]*default/ { /baseband_guard/! s/selinux/selinux,baseband_guard/ } }' "$KERNEL_ROOT/common/security/Kconfig"
}

apply_ddk() {
    bool_is_true "$USE_DDK" || return 0
    log_info "applying DDK patch stack"
    (
        cd "$KERNEL_ROOT"
        bash "$ABK_SOURCE/ddk/setup.sh"
    )
    require_file "$KERNEL_ROOT/common/include/linux/xingguang_ddk.h"
    ensure_defconfig_value CONFIG_XINGGUANG_DDK y
}

apply_rekernel() {
    bool_is_true "$USE_REKERNEL" || return 0

    local tmp_rekernel="$STATE_DATA_DIR/rekernel"
    log_info "integrating Re-Kernel"
    rm -rf "$tmp_rekernel"
    git clone --depth 1 https://github.com/Sakion-Team/Re-Kernel.git "$tmp_rekernel"

    mkdir -p "$KERNEL_ROOT/common/drivers/rekernel"
    cp "$tmp_rekernel/LKM-Source/rekernel.c" "$KERNEL_ROOT/common/drivers/rekernel/"
    cp "$tmp_rekernel/LKM-Source/rekernel.h" "$KERNEL_ROOT/common/drivers/rekernel/"

    cat >"$KERNEL_ROOT/common/drivers/rekernel/Kconfig" <<'EOF'
menu "Re:Kernel"
config REKERNEL
    bool "Re:Kernel support (GKI Vendor Hooks)"
    default y
    help
      Enable Re-Kernel support via GKI Vendor Hooks.

config REKERNEL_NETWORK
    bool "Re:Kernel NetReceive unfreeze support"
    depends on REKERNEL
    default n
endmenu
EOF

    cat >"$KERNEL_ROOT/common/drivers/rekernel/Makefile" <<'EOF'
obj-$(CONFIG_REKERNEL) += rekernel.o
ccflags-$(CONFIG_REKERNEL_NETWORK) += -DNETWORK_FILTER
EOF

    if ! grep -qF 'source "drivers/rekernel/Kconfig"' "$KERNEL_ROOT/common/drivers/Kconfig"; then
        sed -i '/^endmenu$/i source "drivers/rekernel/Kconfig"' "$KERNEL_ROOT/common/drivers/Kconfig"
    fi
    ensure_line_once "$KERNEL_ROOT/common/drivers/Makefile" 'obj-$(CONFIG_REKERNEL) += rekernel/'

    sed -i 's|#include <../android/binder_internal.h>|#include "../../drivers/android/binder_internal.h"|g' "$KERNEL_ROOT/common/drivers/rekernel/rekernel.c"
    grep -qF '#include <linux/seq_file.h>' "$KERNEL_ROOT/common/drivers/rekernel/rekernel.c" \
        || sed -i '/#include <trace\/hooks\/signal.h>/a #include <linux/seq_file.h>' "$KERNEL_ROOT/common/drivers/rekernel/rekernel.c"

    ensure_defconfig_value CONFIG_REKERNEL y
    ensure_defconfig_value CONFIG_REKERNEL_NETWORK y
}

configure_kernel_options() {
    local variant
    variant="$(normalize_variant "$KSU_VARIANT")"

    # zstdp symbol namespacing introduces names like
    # abk_zstdp___kcfi_typeid_*, which bypass the stock __kcfi_typeid_
    # prefix filter in scripts/kallsyms.c and break base-relative kallsyms.
    patch_kallsyms_filters

    if [[ "$variant" == "NyaSU" ]]; then
        ensure_defconfig_value CONFIG_KSU y
        ensure_defconfig_value CONFIG_TMPFS_XATTR y
        ensure_defconfig_value CONFIG_TMPFS_POSIX_ACL y
    else
        disable_defconfig_symbol CONFIG_KSU
    fi
    disable_defconfig_symbol CONFIG_KPM
    disable_defconfig_symbol CONFIG_KSU_SUSFS
    disable_defconfig_symbol CONFIG_KSU_SUSFS_SUS_PATH
    disable_defconfig_symbol CONFIG_KSU_SUSFS_SUS_MOUNT
    disable_defconfig_symbol CONFIG_KSU_SUSFS_SUS_KSTAT
    disable_defconfig_symbol CONFIG_KSU_SUSFS_SPOOF_UNAME
    disable_defconfig_symbol CONFIG_KSU_SUSFS_ENABLE_LOG
    disable_defconfig_symbol CONFIG_KSU_SUSFS_HIDE_KSU_SUSFS_SYMBOLS
    disable_defconfig_symbol CONFIG_KSU_SUSFS_SPOOF_CMDLINE_OR_BOOTCONFIG
    disable_defconfig_symbol CONFIG_KSU_SUSFS_OPEN_REDIRECT
    disable_defconfig_symbol CONFIG_KSU_SUSFS_SUS_MAP

    sed -i 's/check_defconfig//' "$KERNEL_ROOT/common/build.config.gki"
}

configure_kernel_name() {
    local clean_version ghash bid kmi_local

    sed -i '/^[[:space:]]*"protected_exports_list"[[:space:]]*:[[:space:]]*"android\/abi_gki_protected_exports_aarch64",$/d' "$KERNEL_ROOT/common/BUILD.bazel"
    sed -i '/kmi_symbol_list_strict_mode/d' "$KERNEL_ROOT/common/BUILD.bazel"
    rm -rf "$KERNEL_ROOT/common/android/abi_gki_protected_exports_"*
    sed -i '/stable_scmversion_cmd/s/-maybe-dirty//g' "$KERNEL_ROOT/build/kernel/kleaf/impl/stamp.bzl"

    clean_version="${VERSION_INPUT//[[:space:]]/}"
    if [[ -n "$clean_version" ]]; then
        clean_version="$(sed -E 's/^[0-9]+\.[0-9]+\.[0-9]+//' <<<"$clean_version")"
        sed -i "\$s|echo \"\$res\"|echo \"${clean_version}\"|" "$KERNEL_ROOT/common/scripts/setlocalversion" || true
        sed -i "/^CONFIG_LOCALVERSION=/ s/=\"[^\"]*\"/=\"${clean_version}\"/" "$KERNEL_ROOT/common/arch/arm64/configs/gki_defconfig" || true
        return 0
    fi

    ghash="$(git -C "$KERNEL_ROOT/common" rev-parse --verify HEAD | cut -c1-13)"
    bid="ab$((RANDOM % 90000000 + 10000000))"
    kmi_local="-${ANDROID_VERSION}-11-g${ghash}-${bid}-4k"
    sed -i "\$s|echo \"\$res\"|echo \"${kmi_local}\"|" "$KERNEL_ROOT/common/scripts/setlocalversion" || true
    sed -i "/^CONFIG_LOCALVERSION=/ s/=\"[^\"]*\"/=\"${kmi_local}\"/" "$KERNEL_ROOT/common/arch/arm64/configs/gki_defconfig" || true
}

set_build_time_override() {
    local datestr
    if [[ -n "$BUILD_TIME" && "$BUILD_TIME" != "N" && "$BUILD_TIME" != "n" ]]; then
        datestr="$BUILD_TIME"
    else
        datestr="$(TZ='UTC' date +'%a %b %d %T %Z %Y')"
    fi

    BUILD_TIMESTAMP="$datestr"
    export KBUILD_BUILD_TIMESTAMP="$datestr"
    export KBUILD_BUILD_VERSION=1

    if grep -q 'UTS_VERSION=' "$KERNEL_ROOT/common/scripts/mkcompile_h"; then
        perl -pi -e "s{UTS_VERSION=\"\\\$\\\(.*?\\\)\"}{UTS_VERSION=\"#1 SMP PREEMPT $datestr\"}" "$KERNEL_ROOT/common/scripts/mkcompile_h"
    else
        perl -0777 -pi -e "s{cat <<EOF}{cat <<EOF\n#undef UTS_VERSION\n#define UTS_VERSION \"#1 SMP PREEMPT $datestr\" } unless /UTS_VERSION/" "$KERNEL_ROOT/common/scripts/mkcompile_h"
    fi
}

finalize_profile() {
    apply_ntsync
    apply_networking
    apply_virtualization_support
    apply_zram_stack
    configure_zram_options
    apply_bbg
    apply_ddk
    apply_rekernel
    configure_kernel_options
    configure_kernel_name
    set_build_time_override
}

prepare_defconfig_fragment() {
    FRAG_PATH="$KERNEL_ROOT/common/arch/arm64/configs/ksu.fragment"
    diff "$DEFCONFIG.orig" "$DEFCONFIG" | grep '^>' | sed 's/^> //; s/^[[:space:]]*//' >"$FRAG_PATH" || true
    cp "$DEFCONFIG.orig" "$DEFCONFIG"
}

kernel_dist_dir() {
    case "$ANDROID_VERSION" in
        android12|android13)
            printf '%s\n' "$KERNEL_ROOT/out/${ANDROID_VERSION}-${KERNEL_VERSION}/dist"
            ;;
        *)
            printf '%s\n' "$KERNEL_ROOT/bazel-bin/common/kernel_aarch64"
            ;;
    esac
}

run_kernel_build() {
    local frag_flag=""
    local lto_flag="--lto=thin"
    local bazel_help=""
    local -a build_args
    local dist_dir=""

    mkdir -p "$CCACHE_DIR" "$BAZEL_DISK_CACHE"
    ccache --max-size=15G >/dev/null
    ccache --set-config=compression=true >/dev/null

    sed -i 's/BUILD_SYSTEM_DLKM=1/BUILD_SYSTEM_DLKM=0/' "$KERNEL_ROOT/common/build.config.gki.aarch64"
    sed -i '/MODULES_ORDER=android\/gki_aarch64_modules/d' "$KERNEL_ROOT/common/build.config.gki.aarch64"
    sed -i '/KMI_SYMBOL_LIST_STRICT_MODE/d' "$KERNEL_ROOT/common/build.config.gki.aarch64"

    (
        cd "$KERNEL_ROOT"
        if [[ -f "build/build.sh" ]]; then
            log_info "building kernel with legacy build/build.sh"
            LTO=thin BUILD_CONFIG=common/build.config.gki.aarch64 build/build.sh CC="/usr/bin/ccache clang"
        else
            log_info "building kernel with Bazel"
            if [[ -s "$FRAG_PATH" ]]; then
                frag_flag="--defconfig_fragment=//common:arch/arm64/configs/ksu.fragment"
            fi
            if [[ "$KERNEL_VERSION" == "6.12" ]]; then
                lto_flag="--lto=none"
            fi
            bazel_help="$(tools/bazel help build 2>&1 || true)"
            build_args=(
                "--disk_cache=$BAZEL_DISK_CACHE"
                "--config=fast"
                "$lto_flag"
            )
            if grep -Fq "kmi_symbol_list_strict_mode" <<<"$bazel_help"; then
                build_args+=("--nokmi_symbol_list_strict_mode")
            else
                log_warn "skipping unsupported Bazel flag: --nokmi_symbol_list_strict_mode"
            fi
            if grep -Fq "kmi_symbol_list_violations_check" <<<"$bazel_help"; then
                build_args+=("--nokmi_symbol_list_violations_check")
            else
                log_warn "skipping unsupported Bazel flag: --nokmi_symbol_list_violations_check"
            fi
            if [[ -n "$frag_flag" ]]; then
                build_args+=("$frag_flag")
            fi
            build_args+=("//common:kernel_aarch64_dist")
            tools/bazel build "${build_args[@]}"
        fi
    )

    dist_dir="$(kernel_dist_dir)"
    require_file "$dist_dir/Image"
}

write_metadata() {
    local meta="$ARTIFACTS_DIR/build-meta.txt"
    local ksu_dir="$KERNEL_ROOT/KernelSU"
    local ksu_commit="disabled"
    local build_timestamp="${BUILD_TIMESTAMP:-${KBUILD_BUILD_TIMESTAMP:-${BUILD_TIME:-unknown}}}"

    if [[ -d "$ksu_dir/.git" ]]; then
        ksu_commit="$(git -C "$ksu_dir" rev-parse HEAD)"
    elif [[ "$(normalize_variant "$KSU_VARIANT")" == "NyaSU" && -d "$WORKSPACE_DIR/nyasu-source/.git" ]]; then
        ksu_commit="$(git -C "$WORKSPACE_DIR/nyasu-source" rev-parse HEAD)"
    fi

    cat >"$meta" <<EOF
built_at_utc=$(date -u +%Y-%m-%dT%H:%M:%SZ)
template_branch=$TEMPLATE_BRANCH
template_common_branch=${TEMPLATE_COMMON_BRANCH:-unknown}
template_common_commit=$(git -C "$KERNEL_ROOT/common" rev-parse HEAD)
ksu_variant=$(normalize_variant "$KSU_VARIANT")
ksu_track=$(normalize_track "$KSU_TRACK")
ksu_ref=$(resolve_ksu_ref)
ksu_commit=$ksu_commit
revision=$REVISION
enable_susfs=$ENABLE_SUSFS
use_zram=$USE_ZRAM
use_bbg=$USE_BBG
use_ddk=$USE_DDK
use_ntsync=$USE_NTSYNC
use_networking=$USE_NETWORKING
use_kpm=$USE_KPM
use_rekernel=$USE_REKERNEL
virtualization_support=$VIRTUALIZATION_SUPPORT
build_timestamp=$build_timestamp
EOF
}

package_anykernel() {
    local src_dir
    local stage_dir="$WORKSPACE_DIR/staging/AnyKernel3"
    local zip_name="${ANDROID_VERSION}-${KERNEL_VERSION}.${SUB_LEVEL}-${OS_PATCH_LEVEL}-AnyKernel3.zip"

    src_dir="$(kernel_dist_dir)"
    require_file "$src_dir/Image"
    rm -rf "$stage_dir"
    mkdir -p "$stage_dir"
    rsync -a --delete --exclude='.git' "$ANYKERNEL3_SOURCE"/ "$stage_dir"/
    cp "$src_dir/Image" "$stage_dir/Image"
    (
        cd "$stage_dir"
        zip -qr "$ARTIFACTS_DIR/$zip_name" ./*
    )
}

package_boot_images() {
    local src_dir
    local stage_dir="$WORKSPACE_DIR/staging/bootimgs"
    local prefix="${ANDROID_VERSION}-${KERNEL_VERSION}.${SUB_LEVEL}-${OS_PATCH_LEVEL}"

    src_dir="$(kernel_dist_dir)"
    require_file "$src_dir/Image"
    require_file "$src_dir/Image.lz4"
    rm -rf "$stage_dir"
    mkdir -p "$stage_dir"
    cp "$src_dir/Image" "$stage_dir/"
    cp "$src_dir/Image.lz4" "$stage_dir/"
    gzip -n -k -f -9 "$stage_dir/Image"

    (
        cd "$stage_dir"
        "$MKBOOTIMG" --header_version 4 --kernel Image --output boot.img
        "$AVBTOOL" add_hash_footer --partition_name boot --partition_size $((64 * 1024 * 1024)) --image boot.img --algorithm SHA256_RSA2048 --key "$BOOT_SIGN_KEY_PATH"
        cp boot.img "$ARTIFACTS_DIR/${prefix}-boot.img"

        "$MKBOOTIMG" --header_version 4 --kernel Image.gz --output boot-gz.img
        "$AVBTOOL" add_hash_footer --partition_name boot --partition_size $((64 * 1024 * 1024)) --image boot-gz.img --algorithm SHA256_RSA2048 --key "$BOOT_SIGN_KEY_PATH"
        cp boot-gz.img "$ARTIFACTS_DIR/${prefix}-boot-gz.img"

        "$MKBOOTIMG" --header_version 4 --kernel Image.lz4 --output boot-lz4.img
        "$AVBTOOL" add_hash_footer --partition_name boot --partition_size $((64 * 1024 * 1024)) --image boot-lz4.img --algorithm SHA256_RSA2048 --key "$BOOT_SIGN_KEY_PATH"
        cp boot-lz4.img "$ARTIFACTS_DIR/${prefix}-boot-lz4.img"
    )
}

print_loaded_env() {
    cat <<EOF
ROOT_DIR=$ROOT_DIR
TEMPLATE_ROOT=$TEMPLATE_ROOT
TEMPLATE_NAME=$TEMPLATE_NAME
KERNEL_ROOT=$KERNEL_ROOT
ANDROID_VERSION=$ANDROID_VERSION
KERNEL_VERSION=$KERNEL_VERSION
SUB_LEVEL=$SUB_LEVEL
OS_PATCH_LEVEL=$OS_PATCH_LEVEL
REVISION=$REVISION
TEMPLATE_BRANCH=$TEMPLATE_BRANCH
KSU_VARIANT=$KSU_VARIANT
KSU_TRACK=$KSU_TRACK
ENABLE_SUSFS=$ENABLE_SUSFS
USE_ZRAM=$USE_ZRAM
USE_BBG=$USE_BBG
USE_DDK=$USE_DDK
USE_NTSYNC=$USE_NTSYNC
USE_NETWORKING=$USE_NETWORKING
USE_KPM=$USE_KPM
USE_REKERNEL=$USE_REKERNEL
VIRTUALIZATION_SUPPORT=$VIRTUALIZATION_SUPPORT
ABK_MANAGER_PACKAGE=$ABK_MANAGER_PACKAGE
ABK_MANAGER_CERT_SIZE=$ABK_MANAGER_CERT_SIZE
EOF
}

main() {
    parse_args "$@"
    source_env
    if (( PRINT_ENV == 1 )); then
        print_loaded_env
        exit 0
    fi

    setup_logging
    assert_supported_template
    ensure_layout

    if (( RESEED == 1 )); then
        if [[ -d "$KERNEL_ROOT/.repo" ]]; then
            reset_workspace_state
        else
            seed_workspace
        fi
        ensure_layout
    fi

    if (( CLEAN_OUT == 1 )); then
        clean_outputs
    fi

    check_profile_compatibility
    if [[ ! -f "$STATE_DATA_DIR/profile.env" || ! -f "$DEFCONFIG.orig" || ! -s "$KERNEL_ROOT/common/arch/arm64/configs/ksu.fragment" || $RESEED -eq 1 ]]; then
        log_info "realizing profile into workspace"
        prepare_profile
        finalize_profile
        store_profile_snapshot
    fi

    prepare_defconfig_fragment
    run_kernel_build
    mkdir -p "$ARTIFACTS_DIR"
    write_metadata

    if (( NO_PACKAGE == 0 )); then
        package_anykernel
        package_boot_images
    fi

    log_info "build completed"
    log_info "artifacts: $ARTIFACTS_DIR"
}

main "$@"
