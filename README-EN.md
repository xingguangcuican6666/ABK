<div align="center">

# ABK

**AnyBase Kernel**

An automation repository and Android app for building GKI, LOS-like source, and OnePlus kernels with None, NyaSU, KernelSU, BakaSU or SukiSU root support.

[![Release](https://img.shields.io/github/v/release/xingguangcuican6666/ABK?label=Release&style=flat-square&logo=github&logoColor=white&color=2ea44f)](https://github.com/xingguangcuican6666/ABK/releases)
[![ABK App](https://img.shields.io/github/actions/workflow/status/xingguangcuican6666/ABK/build-abk-app.yml?label=ABK%20App&style=flat-square&logo=android&logoColor=white)](https://github.com/xingguangcuican6666/ABK/actions/workflows/build-abk-app.yml)
[![KernelSU](https://img.shields.io/badge/KernelSU-Supported-5AA300?style=flat-square)](https://kernelsu.org/)
[![NyaSU](https://img.shields.io/badge/NyaSU-SDK%20Integrated-2ea44f?style=flat-square)](https://github.com/xingguangcuican6666/NyaSU)
[![Ask DeepWiki](https://deepwiki.com/badge.svg)](https://deepwiki.com/xingguangcuican6666/ABK)

[简体中文](README.md) | English

</div>

## Start here

- **Build a kernel** — Fork [ABK](https://github.com/xingguangcuican6666/ABK), enable Actions, add a workspace in the app and choose a [supported version](KERNEL_VERSION_SUPPORT.md).
- **Create a workspace** — Define pages, events and workflow inputs with [Overlay v4](docs/build-overlay-v4.md). The starter emits an input receipt.
- **Publish a module** — Declare versions and dependencies in the [manifest](docs/module-manifest.md). Follow the [SDK and native Linux patch walkthrough](https://github.com/xingguangcuican6666/ABK_module_template/blob/main/GUIDE.md).

[Developer guide and troubleshooting](docs/templates.md#english) · [Documentation](docs/README.md)

| GitHub template | Entry files | Create repository |
| --- | --- | --- |
| [ABK_template](https://github.com/xingguangcuican6666/ABK_template) | overlay.yaml + demo.yml | [Use template](https://github.com/xingguangcuican6666/ABK_template/generate) |
| [ABK_module_template](https://github.com/xingguangcuican6666/ABK_module_template) | module.prop + patchpack.json + patches/ | [Use template](https://github.com/xingguangcuican6666/ABK_module_template/generate) |
| [ABK_repo_template](https://github.com/xingguangcuican6666/ABK_repo_template) | abk-modules.json | [Use template](https://github.com/xingguangcuican6666/ABK_repo_template/generate) |

## Support My Work

If you like this project, please consider buying me a coffee to support its ongoing development!

[![Ko-fi](https://img.shields.io/badge/Ko--fi-F16061?style=for-the-badge&logo=ko-fi&logoColor=white)](https://ko-fi.com/xingguangcuican)

## Purpose

ABK exists to turn the manual workflow of forking, enabling Actions, filling GKI or OnePlus/Oplus parameters, starting builds, downloading artifacts, and flashing/installing outputs into a more direct process.

The repository provides GitHub Actions kernel build workflows. The Android app handles root checks, GitHub authorization, fork checks/sync, build dispatch, progress notifications, artifact downloads, and flashing/install entry points.

## Quick Links

- [Overlay v4 developer guide](docs/build-overlay-v4.md) · [Build wizard template](overlay.yaml)
- Repository: https://github.com/xingguangcuican6666/ABK
- Releases: https://github.com/xingguangcuican6666/ABK/releases
- Actions: https://github.com/xingguangcuican6666/ABK/actions
- Pages: https://xingguangcuican6666.github.io/ABK/
- ABK App CI: https://github.com/xingguangcuican6666/ABK/actions/workflows/build-abk-app.yml

## Scope

- Android 12 / 13 / 14 / 15 / 16 GKI build workflows, plus OnePlus/Oplus device build workflows.
- Root solutions: None, NyaSU, KernelSU, BakaSU or SukiSU. NyaSU and its SDK use the commit pinned in `build-catalog/nyasu/module.prop`.
- Optional kernel features include ZRAM, BBG, DDK, NTsync, networking, Re-Kernel, virtualization, and OnePlus device-specific options.
- Artifact handling for AnyKernel3 packages, kernel images, and runtime module packages.

Actual compatibility depends on the device, kernel version, upstream branch state, and current patch compatibility.

## Usage

1. Fork this repository to your own GitHub account.
2. Open the Actions page in your fork and enable workflows once.
3. Use the ABK app to sign in to GitHub and authorize access.
4. Let the app check your fork and upstream sync state.
5. Confirm or adjust the recommended build parameters on the Build tab.
6. Dispatch the build and monitor progress from notifications or the app.
7. Download the required kernel image or AnyKernel3 package.
8. Flash or install only after confirming the risk.

You can also run the workflows manually from GitHub Actions.

## OnePlus/Oplus Device Builds

The app's Build tab can switch between `GKI` and `OnePlus` targets. Selecting `OnePlus` dispatches [`oneplus-custom.yml`](.github/workflows/oneplus-custom.yml), which syncs the selected CPU branch and device XML from the OnePlus/Oplus manifest.
ABK no longer uses `_b/_v/_u/_t` as the user-facing selection rule; the app, workflow summaries, and matrix job names show the device, ColorOS/OxygenOS system line, Android KMI, and CPU directly, while the upstream XML name stays only as a repo-init parameter.

OnePlus builds support `android12/5.10`, `android13/5.15`, `android14/6.1`, `android15/6.6`, and `android16/6.12`. OnePlus 15/15T use the `sm8850` `android16/6.12` manifests. The build page accepts external module repositories for all solutions. None applies Linux patches only, while NyaSU also processes SDK patches from compatible modules. OnePlus-specific switches include lz4kd, BBG, BBR, proxy optimization, and the Unicode zero-width bypass fix. Version 6.12 disables the incompatible legacy lz4kd patch, and MTK CPU branches force proxy optimization off.

To batch-build every currently supported OnePlus/Oplus device, manually run [`oneplus-full-feature-matrix.yml`](.github/workflows/oneplus-full-feature-matrix.yml) from GitHub Actions. The matrix reads the upstream manifest and generates jobs by CPU branch and KMI line.
[Cross-platform matrix](.github/workflows/all-managers-full-feature-matrix.yml) discovers None, native NyaSU and `root-providers/*/module.prop` separately for GKI and OnePlus. Leave `root_variants` empty for all compatible variants or enter a subset such as `Official,BakaSU`. Selected external modules are read from main. GKI checks patch months and sublevels before deduplication. OnePlus checks sublevels after source checkout.

## Risk Notice

## 🧪 Virtualization Support (Experimental)

> **Experimental feature:** Successful build and boot is not guaranteed across all GKI versions. Always back up your boot image before flashing.
>
> **TIPS:** The workflow uses upstream virtualization patches. If you have better patches, feel free to open an issue. Since there are three patch variants, you may need to test them repeatedly to find one that fits your device. Choose based on other users' feedback or your own experience.

Virtualization support enables the kernel features needed by Linux container environments, including IPC and PID namespaces, SysV IPC, and POSIX mqueue, so Android devices can run full Linux environments for development or services.

The patches and the required defconfig list come from upstream [`ravindu644/Droidspaces-OSS`](https://github.com/ravindu644/Droidspaces-OSS), pinned to a tag instead of tracking HEAD: `v7.1.0` by default, overridable through `droidspaces=` in [`config/config`](config/config) or, temporarily, through the repository variable `ABK_DROIDSPACES_REF` (precedence: repository variable > `config/config` > default). The build log prints the `Droidspaces-OSS@<tag> (<sha>)` checkout actually used.

**Supported versions:** 5.10 / 5.15 / 6.1 / 6.6 / 6.12 / 6.18

**Usage:** When triggering a build manually, select the `Virtualization Support` option:

| Option | Description |
|:---:|:---|
| `off` | Disabled (default) |
| `678` | Use 6_7_8 slot patch (recommended) |
| `123` | Use 1_2_3 slot patch (fallback) |
| `345` | Use 3_4_5 slot patch (fallback) |

> **Note:** Kernels 6.12 and 6.18 have only one patch (the 6.12-or-above one under `kernel-6.12/`); any non-off option uses it and slot choices are normalized to `on`.
>
> **About slots:** upstream hunks are written against a fixed context, and `6_7_8` applies cleanly on every current ACK line (5.10/5.15/6.1/6.6/6.12/6.18). `1_2_3` and `3_4_5` reject on most branches because the `task_struct` reserve slots are already taken (5.10 uses 1 and 2; 5.15 uses 1; 6.1 uses 1, 2 and 3; 6.6 uses 1 and 2). When a hunk rejects, the workflow rewrites `include/linux/sched.h` in place for the selected slot, so `345` still works on 5.10/5.15/6.6 (6.12 uses its own patch and ignores the slot); when the slot really is occupied it fails with an explicit message pointing at `678` instead of silently producing a kernel that breaks kABI.

**Kernel options written when enabled** (the upstream v7.1.0 GKI list; each symbol is applied only where the kernel tree defines it, and undefined ones are skipped):

- kABI prerequisites: `CONFIG_SYSVIPC`, `CONFIG_POSIX_MQUEUE`, `CONFIG_IPC_NS`, `CONFIG_PID_NS`, `CONFIG_DEVTMPFS`
- New in v7.1.0: `CONFIG_USER_NS` (the Docker unsafe-procfs fix), `CONFIG_IP6_NF_NAT` and `CONFIG_IP6_NF_TARGET_MASQUERADE` (NAT66; without them NAT containers are IPv4 only), and `CONFIG_MACVLAN` (macvlan mode; upstream measured no change across 8423 exported symbols on a 5.15 GKI tree)
- Existing optional ones: `CONFIG_NETFILTER_XT_MATCH_ADDRTYPE`, `CONFIG_NETFILTER_XT_TARGET_LOG`, `CONFIG_NETFILTER_XT_MATCH_RECENT`, `CONFIG_IP_SET`, `CONFIG_IP_SET_HASH_IP`, `CONFIG_IP_SET_HASH_NET`, `CONFIG_NETFILTER_XT_SET`, `CONFIG_NETFILTER_XT_TARGET_REJECT`/`CONFIG_IP_NF_TARGET_REJECT`, `CONFIG_TMPFS_XATTR`, `CONFIG_TMPFS_POSIX_ACL`

> **Never enabled:** upstream requires `CONFIG_CFS_BANDWIDTH` (`--cpus`) and `CONFIG_CGROUP_PIDS` (`--pids-limit`) to stay off on GKI. Both resize scheduler and cgroup structures, changing the checksum of roughly four thousand exported symbols on a 5.15 GKI tree, and no kABI patch covers them. ABK only produces `boot.img` and cannot rebuild and reflash `vendor_boot`, `vendor_dlkm` and `system_dlkm` together with it, so enabling them would make stock vendor modules refuse to load and bootloop the device. The integration step verifies neither was turned on by this build (the stock `gki_defconfig` of `android16-6.12` ships `CONFIG_CFS_BANDWIDTH=y` as part of the upstream baseline and is left as is). Containers therefore skip `--cpus` and `--pids-limit` with a warning; memory limits are unaffected.

**If the build fails or bootloops after flashing:** Try switching to a different slot patch (e.g. 678 → 123 or 345). Different kernel sub-levels may require different patches. On 5.10, `002.5.10_or_lower_use_android_abi_padding_for_posix_mqueue.patch` is applied in addition to the SYSVIPC patch.
- Flashing kernels is high-risk and may cause boot failure, data loss, or require restoring a stock boot image.
- Do not build or flash if you are unsure about the target partition, kernel version, Android version, or security patch level.
- OnePlus ColorOS/OxygenOS 13 / 14 / 15 / 16 compatibility still needs device-side validation and may require data wiping in failure cases.
- External build module repositories can contribute NyaSU SDK source packs and version-specific Linux patches. None supports compatible Linux-side declarative steps and native patches. Review their source and patches before building.
- ABK is intended only for devices and repositories you own or are explicitly authorized to use. Do not use it for unauthorized access, fraud, abuse, anti-risk bypassing, cheating, data theft, service disruption, or other illegal purposes.

## Stock Config

To make `/proc/config.gz` in the built kernel closer to your stock kernel configuration, export the stock kernel config from your device, decompress it, rename it to `stock_defconfig`, and commit it under [`config/`](config/).

The build workflow auto-detects and applies this file. If the file is absent, the step is skipped.

## External Build Modules

Select a catalog entry or add a module URL. ABK reads main. A root module takes precedence over immediate subdirectories. Start with module.prop and patchpack.json, adding files/ as needed. NyaSU source extensions can use hooks.toml and src/. For independent selections within one repository, [declare a module set](docs/templates.md#english).

The three native patch directories below apply cumulatively. Android-specific routed diffs such as patches/android14-6.1/ add a common/ path prefix.

```text
patches/common/
patches/6.1/
patches/6.1.118/
```

Use `common` for every kernel version, `6.1` for the whole 6.1 line, and `6.1.118` for exactly 6.1.118. Replace the final sublevel with another number for a different exact kernel version. Patch files in each directory are applied in filename order. Patch conflicts stop the build and report the module and conflicting paths. Runtime module repositories for device installation remain separate from kernel build repositories.

## App

The ABK app follows a Material 3 Expressive design direction and targets an end-to-end mobile build flow:

- Check root permission on startup.
- Use GitHub Device Flow and ask the user to confirm authorization.
- Select a repository and branch. The app loads [overlay.yaml](docs/build-overlay-v4.md) from the branch root to configure the wizard.
- Check whether the fork is behind upstream and prompt for sync.
- Detect the current kernel version and prefill recommended build parameters.
- Dispatch GitHub Actions workflows and sync progress.
- Download artifacts after successful builds and provide flashing/install entry points.

The app is built by the [`Build ABK App`](.github/workflows/build-abk-app.yml) workflow.

### Bundled ksud

- The APK build workflow compiles `userspace/ksud` from `SukiSU-Ultra/SukiSU-Ultra` during the app build and packages the resulting `ksud` binaries into the APK.
- The workflow currently bundles `arm64-v8a`, `armeabi-v7a`, and `x86_64`; at runtime ABK prefers the APK-bundled `ksud` and falls back to `/data/adb/ksud` or a system `ksud` only when needed.
- This repository does not check in prebuilt `ksud` binaries. Source, build provenance, and license notes are documented in [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md).

### Self-hosted runner (optional)

Kernel builds can also select GKI or OnePlus/Oplus runners through repository variables, with persistent downloads for self-hosted GKI builds. GitHub-hosted runners remain the default. See [kernel runner configuration](docs/kernel-runner-options.md) for options and cache scope.

The app build workflows (`Build ABK App` / `Build ABK App (dev)`) pick their runner from the repository variable `APP_RUNNER`. **When unset, both workflows default to the GitHub-hosted `ubuntu-latest`**, so a fork works with no configuration. To build on your own hardware, see [`docs/self-hosted-runner.md`](docs/self-hosted-runner.md).

## Contributors

The following list is normalized from the current git history to identifiable GitHub usernames/links and sorted by username. Automation accounts and identities without a reliable mapping are filtered out:

[@Akuma-Noko](https://github.com/Akuma-Noko), [@DebugBoard](https://github.com/DebugBoard), [@DreamFerry](https://github.com/DreamFerry), [@elysias123](https://github.com/elysias123), [@fanziyun](https://github.com/fanziyun), [@Fede2782](https://github.com/Fede2782), [@FixeQyt](https://github.com/FixeQyt), [@FunLay123](https://github.com/FunLay123), [@gsf114](https://github.com/gsf114), [@guruji-byte](https://github.com/guruji-byte), [@huime180](https://github.com/huime180), [@liqideqq](https://github.com/liqideqq), [@LX200944](https://github.com/LX200944), [@Mazha0309](https://github.com/Mazha0309), [@MiRinChan](https://github.com/MiRinChan), [@prpjzz](https://github.com/prpjzz), [@ReeViiS69](https://github.com/ReeViiS69), [@ShirkNeko](https://github.com/ShirkNeko), [@Starsun](https://github.com/Starsun), [@TheSillyOk](https://github.com/TheSillyOk), [@TheWildJames](https://github.com/TheWildJames), [@Tools-cx-app](https://github.com/Tools-cx-app), [@ukriu](https://github.com/ukriu), [@wrnxr233](https://github.com/wrnxr233), [@Xiaomichael](https://github.com/Xiaomichael), [@xingguangcuican6666](https://github.com/xingguangcuican6666), [@yx1234587](https://github.com/yx1234587), [@zzh20188](https://github.com/zzh20188).

## Open Source Licenses

The full notice list is maintained in [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md), and the app's Open source licenses page follows the same scope. Upstream license texts and extra obligations remain authoritative.

### Repository and Bundled Code

| Component | Source | License |
| --- | --- | --- |
| AnyBase Kernel | [`LICENSE`](LICENSE) | GPL-3.0 |
| ABK Control native bridge | `app/src/main/cpp/uapi/abk_control.h` | GPL-2.0 |
| xingguang DDK module | `ddk/xingguang-ddk/xingguang_ddk.c` | GPL |
| DDK kernel API patch | `ddk/patches/xingguang-ddk/0001-xingguang-ddk-api.patch` | GPL-2.0 |
| ZRAM LZ4 kernel glue | `zram/lz4/Makefile` | GPL-2.0-only |
| LZ4 sources and headers | `zram/lz4`, `zram/include/linux/lz4.h` | BSD-2-Clause |

### Upstream Projects and Workflow References

| Project | URL | License |
| --- | --- | --- |
| zzh20188/GKI_KernelSU_SUSFS | <https://github.com/zzh20188/GKI_KernelSU_SUSFS> | Upstream repository license |
| WildKernels/GKI_KernelSU_SUSFS | <https://github.com/WildKernels/GKI_KernelSU_SUSFS> | Upstream repository license |
| CodeLinaro CLO LA | <https://git.codelinaro.org/clo/la> | Top-level upstream project licenses |
| OnePlusOSS/kernel_manifest | <https://github.com/OnePlusOSS/kernel_manifest> | Upstream repository license / no SPDX detected |
| Xiaomichael/kernel_manifest | <https://github.com/Xiaomichael/kernel_manifest> | Upstream repository license / no SPDX detected |
| Xiaomichael/kernel_patches | <https://github.com/Xiaomichael/kernel_patches> | Upstream repository license / no SPDX detected |
| KernelSU | <https://github.com/tiann/KernelSU> | GPL-3.0 |
| KernelSU Next | <https://github.com/KernelSU-Next/KernelSU-Next> | GPL-3.0 |
| SukiSU Ultra | <https://github.com/SukiSU-Ultra/SukiSU-Ultra> | GPL-3.0 |
| BakaSU | <https://github.com/Baka-SU/BakaSU> | GPL-3.0 |
| SUSFS | <https://gitlab.com/simonpunk/susfs4ksu> | GPL-2.0 |
| ShirkNeko/susfs4ksu | <https://github.com/ShirkNeko/susfs4ksu> | GPL-2.0 |
| SukiSU_patch | <https://github.com/ShirkNeko/SukiSU_patch> | GPL-2.0 |
| AnyKernel3 | <https://github.com/WildKernels/AnyKernel3> | GPL-2.0 |
| Xiaomichael/AnyKernel3 | <https://github.com/Xiaomichael/AnyKernel3> | Upstream repository license / NOASSERTION |
| WildKernels/kernel_patches | <https://github.com/WildKernels/kernel_patches> | GPL-2.0 |
| cctv18/susfs4oki | <https://github.com/cctv18/susfs4oki> | GPL-3.0 |
| SukiSU_KernelPatch_patch | <https://github.com/SukiSU-Ultra/SukiSU_KernelPatch_patch> | Upstream repository license |
| Action-Build | <https://github.com/Numbersf/Action-Build> | Upstream repository license |
| SUSFS module build source | <https://github.com/sidex15/susfs4ksu-module> | Upstream repository license |
| GCC prebuilts | <https://github.com/LineageOS/android_prebuilts_gcc_linux-x86_aarch64_aarch64-linux-gnu-6.4.1> | GPL-family toolchain notices |
| Baseband Guard | <https://github.com/vc-teahouse/Baseband-guard> | Upstream repository license |
| Re-Kernel | <https://github.com/Sakion-Team/Re-Kernel> | Upstream repository license |
| Droidspaces / virtualization patch source | <https://github.com/ravindu644/Droidspaces-OSS> | Upstream repository license |
| ABK_repo module catalog | <https://github.com/xingguangcuican6666/ABK_repo> | Upstream repository license |
| AOSP kernel/common, manifest, mkbootimg, build-tools | <https://android.googlesource.com/> | GPL-2.0 / Apache-2.0 / AOSP notices |
| Android GKI certified boot images / command line tools | <https://dl.google.com/android/> | Android distribution terms / Android SDK License |

### Android / Gradle Dependencies

Android dependencies are derived from `gradle/libs.versions.toml` and `app/build.gradle.kts`. Gradle native-platform initialization fails in this local environment, so this records direct declared dependencies; transitive dependencies follow the actual Gradle resolution result.

| License | Dependencies |
| --- | --- |
| Apache-2.0 | Android Gradle Plugin, Kotlin Gradle/Compose plugin, AndroidX Core/Lifecycle/Activity/Compose/Material3/Navigation/Work/DataStore/Test, Google Material Components, Retrofit, OkHttp, Gson, kotlinx-serialization-json, libsu, Coil |
| EPL-1.0 | JUnit 4.13.2 |

### Web npm Transitive Dependencies

Web dependencies are derived from `web/package-lock.json`.

| License | Packages |
| --- | --- |
| Apache-2.0 | `@webassemblyjs/leb128`, `@xtuc/long`, `baseline-browser-mapping`, `detect-libc` |
| BSD-2-Clause | `eslint-scope`, `esrecurse`, `estraverse`, `glob-to-regexp`, `terser` |
| BSD-3-Clause | `@xtuc/ieee754`, `fast-uri`, `flat`, `source-map`, `source-map-js` |
| CC-BY-4.0 | `caniuse-lite` |
| ISC | `electron-to-chromium`, `graceful-fs`, `icss-utils`, `isexe`, `picocolors`, `postcss-modules-extract-imports`, `postcss-modules-scope`, `postcss-modules-values`, `semver`, `which` |
| MIT | Remaining npm transitive dependencies, including `webpack`, `webpack-cli`, `sass`, `sass-loader`, `css-loader`, `mini-css-extract-plugin`, `postcss`, `ajv`, `browserslist`, `chokidar`, `@jridgewell/*`, `@parcel/watcher*`, and MIT-licensed `@webassemblyjs/*` packages. See [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md) for the full package list. |

## License

ABK is released under GPL-3.0. This repository also references third-party projects, patches, binary sources, and package dependencies. Before using, redistributing, or modifying them, follow the license and terms of each upstream project. Users are responsible for any device damage, data loss, account risk, service interruption, compliance issue, or direct/indirect loss caused by using ABK, its workflows, custom modules, or generated artifacts.
