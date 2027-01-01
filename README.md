<div align="center">

# ABK

**AnyBase Kernel**

用于构建 GKI、类 LOS 源码和 OnePlus 内核的自动化仓库与 Android 应用，支持 None、NyaSU、KernelSU、BakaSU 或 SukiSU Root 方案。

[![Release](https://img.shields.io/github/v/release/xingguangcuican6666/ABK?label=Release&style=flat-square&logo=github&logoColor=white&color=2ea44f)](https://github.com/xingguangcuican6666/ABK/releases)
[![ABK App](https://img.shields.io/github/actions/workflow/status/xingguangcuican6666/ABK/build-abk-app.yml?label=ABK%20App&style=flat-square&logo=android&logoColor=white)](https://github.com/xingguangcuican6666/ABK/actions/workflows/build-abk-app.yml)
[![KernelSU](https://img.shields.io/badge/KernelSU-Supported-5AA300?style=flat-square)](https://kernelsu.org/)
[![NyaSU](https://img.shields.io/badge/NyaSU-SDK%20Integrated-2ea44f?style=flat-square)](https://github.com/xingguangcuican6666/NyaSU)
[![Ask DeepWiki](https://deepwiki.com/badge.svg)](https://deepwiki.com/xingguangcuican6666/ABK)

简体中文 | [English](README-EN.md)

</div>

## 从这里开始

- **编译内核**：Fork [ABK](https://github.com/xingguangcuican6666/ABK)，启用 Actions，在 App 添加工作区，选择[支持的版本](KERNEL_VERSION_SUPPORT.md)。
- **开发自己的工作区**：用 [Overlay v4](docs/build-overlay-v4.md) 定义页面、事件和工作流参数。模板只生成参数回执。
- **发布模块**：[模块清单](docs/module-manifest.md)定义版本和依赖，[示例教程](https://github.com/xingguangcuican6666/ABK_module_template/blob/main/GUIDE.md)演示 SDK 和 Linux 原生补丁。

[开发指南与故障排查](docs/templates.md#中文) · [文档索引](docs/README.md)

| GitHub 模板 | 入口文件 | 创建仓库 |
| --- | --- | --- |
| [ABK_template](https://github.com/xingguangcuican6666/ABK_template) | overlay.yaml + demo.yml | [使用模板](https://github.com/xingguangcuican6666/ABK_template/generate) |
| [ABK_module_template](https://github.com/xingguangcuican6666/ABK_module_template) | module.prop + patchpack.json + patches/ | [使用模板](https://github.com/xingguangcuican6666/ABK_module_template/generate) |
| [ABK_repo_template](https://github.com/xingguangcuican6666/ABK_repo_template) | abk-modules.json | [使用模板](https://github.com/xingguangcuican6666/ABK_repo_template/generate) |

## 支持我的工作

如果你喜欢这个项目，欢迎在 Ko-fi 上为我点一杯咖啡喵

[![Ko-fi](https://img.shields.io/badge/Ko--fi-F16061?style=for-the-badge&logo=ko-fi&logoColor=white)](https://ko-fi.com/xingguangcuican)

## 项目定位

ABK 的目标是把手动 fork、启用 Actions、填写 GKI 或 OnePlus/Oplus 参数、触发构建、下载产物和刷写安装这些步骤收敛到一个更顺手的流程里。

仓库侧提供 GitHub Actions 构建工作流；App 侧提供 Root 检查、GitHub 授权、fork 检查/同步、构建提交、进度通知、产物下载和刷写/安装入口。

## 快速入口

- [Overlay v4 开发者指南](docs/build-overlay-v4.md) · [构建向导配置模板](overlay.yaml)
- 仓库主页：https://github.com/xingguangcuican6666/ABK
- Releases：https://github.com/xingguangcuican6666/ABK/releases
- Actions：https://github.com/xingguangcuican6666/ABK/actions
- Pages：https://xingguangcuican6666.github.io/ABK/
- ABK App CI：https://github.com/xingguangcuican6666/ABK/actions/workflows/build-abk-app.yml

## 支持范围

- Android 12 / 13 / 14 / 15 / 16 GKI 构建流程，以及 OnePlus/Oplus 机型构建流程。
- Root 方案支持 None、NyaSU、KernelSU、BakaSU 或 SukiSU；NyaSU 和 SDK 使用 `build-catalog/nyasu/module.prop` 中的固定提交。
- 可选内核功能包括 ZRAM、BBG、DDK、NTsync、网络增强、Re-Kernel、虚拟化和 OnePlus 机型选项。
- AnyKernel3 包、kernel img 和运行时模块产物整理。

实际可用性取决于目标设备、内核版本、上游分支状态和当前补丁兼容性。

## 使用方式

1. Fork 本仓库到自己的 GitHub 账号。
2. 首次进入 fork 仓库的 Actions 页面并启用工作流。
3. 使用 ABK App 登录 GitHub，授权后让 App 检查 fork 与上游同步状态。
4. 在 App 的“构建内核”页确认或调整设备推荐参数。
5. 提交构建后等待通知栏和 App 内进度更新。
6. 构建完成后下载需要的内核镜像或 AnyKernel3 包。
7. 在确认风险后按需刷写 boot 镜像或安装模块/APK。

也可以直接在 GitHub Actions 中手动运行对应工作流。

## OnePlus/Oplus 机型构建

App 的“构建内核”页可在 `GKI` 和 `OnePlus` 两种目标间切换。选择 `OnePlus` 后，App 会派发 [`oneplus-custom.yml`](.github/workflows/oneplus-custom.yml)，并通过 OnePlus/Oplus manifest 拉取对应 CPU 分支和机型 XML。
ABK 不再把 `_b/_v/_u/_t` 当作用户选择规则；App、工作流摘要和矩阵任务名会直接显示机型、ColorOS/OxygenOS 系统线、Android KMI 和 CPU，上游 XML 名称只保留为仓库初始化参数。

OnePlus 构建支持 `android12/5.10`、`android13/5.15`、`android14/6.1`、`android15/6.6`、`android16/6.12`，其中 OnePlus 15/15T 使用 `sm8850` 的 `android16/6.12` manifest。可选 Root 方案为 None、NyaSU、KernelSU、BakaSU 或 SukiSU。构建页可为各方案选择外部模块仓库。None 只应用 Linux 补丁，NyaSU 还处理兼容模块的 SDK 补丁。OnePlus 专用开关包括 lz4kd、BBG、BBR、代理优化和 Unicode 零宽绕过修复。6.12 会自动关闭不兼容的 legacy lz4kd，MTK CPU 分支会强制关闭代理优化。

需要批量构建当前支持的全部 OnePlus/Oplus 机型时，可在 GitHub Actions 手动触发 [`oneplus-full-feature-matrix.yml`](.github/workflows/oneplus-full-feature-matrix.yml)。矩阵会读取上游 manifest，按 CPU 分支和 KMI 线生成构建任务。
[跨平台全矩阵](.github/workflows/all-managers-full-feature-matrix.yml) 按 GKI 和 OnePlus 分别发现 None、原生 NyaSU 与 `root-providers/*/module.prop` 声明的实现。留空 `root_variants` 会构建所有兼容方案，填 `Official,BakaSU` 可仅构建指定方案。选中的外部模块从 main 读取清单和补丁范围，按依赖、目标、Root、内核及 CPU 筛选。GKI 在去重前匹配月份和子版本，OnePlus 在取得源码后由 SDK 复核子版本。

## 风险提示

## 🧪 虚拟化支持（实验性）

> **实验性功能：** 不保证所有 GKI 版本均能成功构建或启动，刷入前请务必备份 Boot 镜像。
>
> **TIPS：** 工作流使用的是上游虚拟化补丁，如有更好的补丁可以提个 issues。此外由于存在三个补丁，或许需要反复试验以确保其中一个适配你的机型，请根据他人或实际经验来选择。

虚拟化支持会为内核启用 Linux 容器运行所需的 IPC、PID namespace、SysV IPC、POSIX mqueue 等能力，便于在 Android 上运行完整 Linux 环境、搭建开发环境或运行服务。

补丁与配置清单来自上游 [`ravindu644/Droidspaces-OSS`](https://github.com/ravindu644/Droidspaces-OSS)，按 tag 钉版而非跟随 HEAD：默认 `v7.1.0`，可在 [`config/config`](config/config) 用 `droidspaces=` 改成其它 tag 或 commit，也可用仓库变量 `ABK_DROIDSPACES_REF` 临时覆盖（优先级：仓库变量 > `config/config` > 默认值）。构建日志会打印本次使用的 `Droidspaces-OSS@<tag> (<sha>)`。

**支持范围：** 5.10 / 5.15 / 6.1 / 6.6 / 6.12 / 6.18

**使用方式：** 在手动触发构建时，选择 `虚拟化支持` 选项：

| 选项 | 说明 |
|:---:|:---|
| `off` | 关闭（默认） |
| `678` | 使用 6_7_8 槽位补丁（推荐） |
| `123` | 使用 1_2_3 槽位补丁（备用） |
| `345` | 使用 3_4_5 槽位补丁（备用） |

> **提示：** 6.12 与 6.18 内核仅有一个补丁（`kernel-6.12/` 目录下的 6.12-or-above），选择任意非关闭选项即可，槽位选项会被归一化为 `on`。
>
> **关于槽位：** 上游补丁按固定上下文书写，`6_7_8` 在当前全部 ACK 线（5.10/5.15/6.1/6.6/6.12/6.18）都能干净应用；`1_2_3` 与 `3_4_5` 在多数分支会 reject，因为 `task_struct` 的预留槽位已被占用（5.10 占用 1、2；5.15 占用 1；6.1 占用 1、2、3；6.6 占用 1、2）。reject 后工作流会按所选槽位就地改写 `include/linux/sched.h`，因此 `345` 在 5.10/5.15/6.6 上仍然可用（6.12 走独立补丁，不受槽位影响）；若槽位确实被占用，会明确报错并提示改用 `678`，而不是静默产出破坏 kABI 的内核。

**启用后写入的内核配置**（上游 v7.1.0 GKI 清单，按内核树实际定义的符号逐项开启，未定义的自动跳过）：

- kABI 必需项：`CONFIG_SYSVIPC`、`CONFIG_POSIX_MQUEUE`、`CONFIG_IPC_NS`、`CONFIG_PID_NS`、`CONFIG_DEVTMPFS`
- v7.1.0 新增：`CONFIG_USER_NS`（容器内 Docker 的 unsafe procfs 修复）、`CONFIG_IP6_NF_NAT` 与 `CONFIG_IP6_NF_TARGET_MASQUERADE`（NAT66，缺失时 NAT 容器只有 IPv4）、`CONFIG_MACVLAN`（macvlan 网络模式；上游已在 5.15 GKI 树上验证 8423 个导出符号无一变化）
- 原有可选项：`CONFIG_NETFILTER_XT_MATCH_ADDRTYPE`、`CONFIG_NETFILTER_XT_TARGET_LOG`、`CONFIG_NETFILTER_XT_MATCH_RECENT`、`CONFIG_IP_SET`、`CONFIG_IP_SET_HASH_IP`、`CONFIG_IP_SET_HASH_NET`、`CONFIG_NETFILTER_XT_SET`、`CONFIG_NETFILTER_XT_TARGET_REJECT`/`CONFIG_IP_NF_TARGET_REJECT`、`CONFIG_TMPFS_XATTR`、`CONFIG_TMPFS_POSIX_ACL`

> **不会启用的项：** 上游明确要求 GKI 上保持关闭 `CONFIG_CFS_BANDWIDTH`（`--cpus`）与 `CONFIG_CGROUP_PIDS`（`--pids-limit`）。二者会改变调度器与 cgroup 结构体大小，在 5.15 GKI 树上改动约四千个导出符号的校验和，且没有任何 kABI 补丁可以覆盖；ABK 只产出 `boot.img`，无法同时重刷 `vendor_boot` / `vendor_dlkm` / `system_dlkm`，强行开启会让原厂厂商模块拒绝加载并 bootloop。集成步骤会校验这两项没有被本次构建打开（`android16-6.12` 的 stock `gki_defconfig` 自带 `CONFIG_CFS_BANDWIDTH=y`，属于上游基线，保持原样）。因此容器内 `--cpus` 与 `--pids-limit` 会被跳过并给出警告，内存限制不受影响。

**如果构建失败或刷入后 bootloop：** 可尝试切换到其他槽位补丁（如 678 → 123 或 345），不同内核子版本可能适用不同的补丁。5.10 除 SYSVIPC 补丁外还会应用 `002.5.10_or_lower_use_android_abi_padding_for_posix_mqueue.patch`。
- 刷写内核属于高风险操作，可能导致无法开机、数据损坏或需要恢复出厂 boot 镜像。
- 不建议在不确定设备分区、内核版本、Android 版本和安全补丁级别时强行构建或刷写。
- 一加 ColorOS/OxygenOS 13 / 14 / 15 / 16 等设备兼容性仍需自行验证，异常情况下可能需要清除数据。
- 外部构建模块可提供 NyaSU SDK 源码包和按内核版本组织的 Linux 补丁。None 可应用兼容的 Linux 侧声明式步骤及原生补丁。构建前请审查源码与补丁。
- ABK 仅面向合法授权设备和合法研究/自用场景。禁止用于灰黑产、未授权访问、绕过风控、作弊、窃取数据、破坏服务或其他违法违规用途。

## Stock Config

如果需要让构建产物中的 `/proc/config.gz` 更接近官方内核配置，可以将设备官方内核导出的配置解压并命名为 `stock_defconfig`，提交到 [`config/`](config/) 目录。

构建流程会自动检测并应用该文件；不存在时会跳过，不需要额外开关。

## 外部构建模块

从模块配置选择目录条目或填写模块仓库地址。ABK 从 main 读取模块。根目录已有模块时优先使用根模块，否则扫描直接子目录。新模块推荐 module.prop 与 patchpack.json，按需添加 files/。NyaSU 源码扩展可使用 hooks.toml 与 src/。同仓库独立选择需[声明模块集](docs/templates.md#中文)。

以下三个目录的原生补丁依次累加。Android 专属路由目录（如 patches/android14-6.1/）另用带 common/ 前缀的路径。

```text
patches/common/
patches/6.1/
patches/6.1.118/
```

`common` 适用于所有内核版本，`6.1` 适用于整个 6.1 版本线，`6.1.118` 只适用于 6.1.118。最后一段子版本号可替换为目标内核的实际子版本。每个目录中的补丁按文件名排序应用。发生冲突时构建会停止，并报告模块和冲突路径。运行时模块仓库仍用于设备上的模块安装，与内核构建仓库分开。

## App

ABK App 使用 Material 3 Expressive 风格设计，面向手机端完成完整构建闭环：

- 启动后检查 Root 权限。
- 使用 GitHub Device Flow 登录并请求用户确认授权。
- 选择构建仓库和分支，读取根目录的 [overlay.yaml](docs/build-overlay-v4.md) 生成构建向导。
- 检查 fork 是否落后上游，并提示同步。
- 根据当前内核版本生成推荐构建参数。
- 触发 GitHub Actions 工作流并同步进度。
- 构建完成后下载产物并提供刷写/安装入口。

App 编译由 [`Build ABK App`](.github/workflows/build-abk-app.yml) 工作流完成。

### 内置 ksud

- APK 构建工作流会在构建时从 `SukiSU-Ultra/SukiSU-Ultra` 源码编译 `userspace/ksud`，并把生成的 `ksud` 二进制打包进 APK。
- 当前工作流默认打包 `arm64-v8a`、`armeabi-v7a`、`x86_64` 三个 ABI；运行时会优先使用 APK 内置 `ksud`，不可用时再回退到 `/data/adb/ksud` 或系统 `ksud`。
- 仓库不直接提交预编译 `ksud` 二进制；来源、构建方式和许可证说明见 [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md)。

### Self-hosted Runner（可选）

内核构建也可通过仓库变量选择 GKI 或 OnePlus/Oplus runner，GKI 自托管构建支持持久化下载缓存。默认继续使用 GitHub 托管环境；配置与缓存范围见 [内核 runner 配置](docs/kernel-runner-options.md)。

App 编译工作流（`Build ABK App` / `Build ABK App (dev)`）通过仓库变量 `APP_RUNNER` 选择 runner。**未设置时默认使用 GitHub 托管的 `ubuntu-latest`**，Fork 无需任何配置即可工作。需要在自己的服务器上构建时，请参考 [`docs/self-hosted-runner.md`](docs/self-hosted-runner.md)。

## 贡献者

以下列表按当前 git 历史归一化到可识别的 GitHub 用户名/链接，并按用户名排序；自动化账号与无法可靠映射的身份已过滤：

[@Akuma-Noko](https://github.com/Akuma-Noko)、[@DebugBoard](https://github.com/DebugBoard)、[@DreamFerry](https://github.com/DreamFerry)、[@elysias123](https://github.com/elysias123)、[@fanziyun](https://github.com/fanziyun)、[@Fede2782](https://github.com/Fede2782)、[@FixeQyt](https://github.com/FixeQyt)、[@FunLay123](https://github.com/FunLay123)、[@gsf114](https://github.com/gsf114)、[@guruji-byte](https://github.com/guruji-byte)、[@huime180](https://github.com/huime180)、[@liqideqq](https://github.com/liqideqq)、[@LX200944](https://github.com/LX200944)、[@Mazha0309](https://github.com/Mazha0309)、[@MiRinChan](https://github.com/MiRinChan)、[@prpjzz](https://github.com/prpjzz)、[@ReeViiS69](https://github.com/ReeViiS69)、[@ShirkNeko](https://github.com/ShirkNeko)、[@Starsun](https://github.com/Starsun)、[@TheSillyOk](https://github.com/TheSillyOk)、[@TheWildJames](https://github.com/TheWildJames)、[@Tools-cx-app](https://github.com/Tools-cx-app)、[@ukriu](https://github.com/ukriu)、[@wrnxr233](https://github.com/wrnxr233)、[@Xiaomichael](https://github.com/Xiaomichael)、[@xingguangcuican6666](https://github.com/xingguangcuican6666)、[@yx1234587](https://github.com/yx1234587)、[@zzh20188](https://github.com/zzh20188)。

## 开放源代码许可

完整清单同步维护在 [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md)，App 的“开放源代码许可”页面也使用同一口径。许可证文本和额外义务以上游项目为准。

### 本仓库和内置代码

| 组件 | 来源 | 许可证 |
| --- | --- | --- |
| AnyBase Kernel | [`LICENSE`](LICENSE) | GPL-3.0 |
| ABK Control native bridge | `app/src/main/cpp/uapi/abk_control.h` | GPL-2.0 |
| xingguang DDK module | `ddk/xingguang-ddk/xingguang_ddk.c` | GPL |
| DDK kernel API patch | `ddk/patches/xingguang-ddk/0001-xingguang-ddk-api.patch` | GPL-2.0 |
| ZRAM LZ4 kernel glue | `zram/lz4/Makefile` | GPL-2.0-only |
| LZ4 sources and headers | `zram/lz4`, `zram/include/linux/lz4.h` | BSD-2-Clause |

### 上游项目与工作流引用

| 项目 | 地址 | 许可证 |
| --- | --- | --- |
| zzh20188/GKI_KernelSU_SUSFS | <https://github.com/zzh20188/GKI_KernelSU_SUSFS> | GPL-2.0 |
| WildKernels/GKI_KernelSU_SUSFS | <https://github.com/WildKernels/GKI_KernelSU_SUSFS> | 上游仓库许可证 / 未检测到 SPDX |
| CodeLinaro CLO LA | <https://git.codelinaro.org/clo/la> | 顶层上游各项目许可证 |
| OnePlusOSS/kernel_manifest | <https://github.com/OnePlusOSS/kernel_manifest> | 上游仓库许可证 / 未检测到 SPDX |
| Xiaomichael/kernel_manifest | <https://github.com/Xiaomichael/kernel_manifest> | 上游仓库许可证 / 未检测到 SPDX |
| Xiaomichael/kernel_patches | <https://github.com/Xiaomichael/kernel_patches> | 上游仓库许可证 / 未检测到 SPDX |
| KernelSU | <https://github.com/tiann/KernelSU> | GPL-3.0 |
| KernelSU Next | <https://github.com/KernelSU-Next/KernelSU-Next> | GPL-3.0 |
| SukiSU Ultra | <https://github.com/SukiSU-Ultra/SukiSU-Ultra> | GPL-3.0 |
| BakaSU | <https://github.com/Baka-SU/BakaSU> | GPL-3.0 |
| SUSFS | <https://gitlab.com/simonpunk/susfs4ksu> | GPL-2.0 |
| ShirkNeko/susfs4ksu | <https://github.com/ShirkNeko/susfs4ksu> | GPL-2.0 |
| SukiSU_patch | <https://github.com/ShirkNeko/SukiSU_patch> | GPL-2.0 |
| AnyKernel3 | <https://github.com/WildKernels/AnyKernel3> | GPL-2.0 |
| Xiaomichael/AnyKernel3 | <https://github.com/Xiaomichael/AnyKernel3> | [Custom License](https://github.com/Xiaomichael/AnyKernel3/blob/master/LICENSE) |
| WildKernels/kernel_patches | <https://github.com/WildKernels/kernel_patches> | GPL-2.0 |
| cctv18/susfs4oki | <https://github.com/cctv18/susfs4oki> | GPL-3.0 |
| SukiSU_KernelPatch_patch | <https://github.com/SukiSU-Ultra/SukiSU_KernelPatch_patch> | GPL-2.0 |
| Action-Build | <https://github.com/Numbersf/Action-Build> | [Custom License](https://github.com/Numbersf/Action-Build/blob/SukiSU-Ultra/LICENSE) |
| SUSFS 模块构建来源 | <https://github.com/sidex15/susfs4ksu-module> | AGPL-3.0 |
| GCC prebuilts | <https://github.com/LineageOS/android_prebuilts_gcc_linux-x86_aarch64_aarch64-linux-gnu-6.4.1> | GPL-family toolchain notices |
| Baseband Guard | <https://github.com/vc-teahouse/Baseband-guard> | GPL-2.0 |
| Re-Kernel | <https://github.com/Sakion-Team/Re-Kernel> | GPL-2.0 |
| Droidspaces / 虚拟化支持补丁来源 | <https://github.com/ravindu644/Droidspaces-OSS> | GPL-3.0 |
| ABK_repo 模块仓库 | <https://github.com/xingguangcuican6666/ABK_repo> | GPL-3.0 |
| AOSP kernel/common、manifest、mkbootimg、build-tools | <https://android.googlesource.com/> | GPL-2.0 / Apache-2.0 / AOSP notices |
| Android GKI certified boot images / command line tools | <https://dl.google.com/android/> | Android 分发条款 / Android SDK License |

### Android / Gradle 依赖

Android 依赖来自 `gradle/libs.versions.toml` 和 `app/build.gradle.kts`。当前环境中 Gradle native-platform 初始化失败，因此这里记录直接声明依赖；传递依赖以实际 Gradle 解析结果为准。

| 许可证 | 依赖 |
| --- | --- |
| Apache-2.0 | Android Gradle Plugin, Kotlin Gradle/Compose plugin, AndroidX Core/Lifecycle/Activity/Compose/Material3/Navigation/Work/DataStore/Test, Google Material Components, Retrofit, OkHttp, Gson, kotlinx-serialization-json, libsu, Coil |
| EPL-1.0 | JUnit 4.13.2 |

### Web npm 传递依赖

Web 依赖来自 `web/package-lock.json`。

| 许可证 | 包 |
| --- | --- |
| Apache-2.0 | `@webassemblyjs/leb128`, `@xtuc/long`, `baseline-browser-mapping`, `detect-libc` |
| BSD-2-Clause | `eslint-scope`, `esrecurse`, `estraverse`, `glob-to-regexp`, `terser` |
| BSD-3-Clause | `@xtuc/ieee754`, `fast-uri`, `flat`, `source-map`, `source-map-js` |
| CC-BY-4.0 | `caniuse-lite` |
| ISC | `electron-to-chromium`, `graceful-fs`, `icss-utils`, `isexe`, `picocolors`, `postcss-modules-extract-imports`, `postcss-modules-scope`, `postcss-modules-values`, `semver`, `which` |
| MIT | 其余 npm 传递依赖，包括 `webpack`, `webpack-cli`, `sass`, `sass-loader`, `css-loader`, `mini-css-extract-plugin`, `postcss`, `ajv`, `browserslist`, `chokidar`, `@jridgewell/*`, `@parcel/watcher*`, `@webassemblyjs/*` 的 MIT 包等；完整包名见 [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md)。 |

## License

ABK 本仓库按 GPL-3.0 发布。使用、分发或修改仓库中的第三方项目、补丁、二进制来源和依赖包前，请分别遵守对应上游项目的许可证和使用条款。使用 ABK、工作流、自定义模块或构建产物造成的设备损坏、数据丢失、账号风险、服务中断、合规问题或任何直接/间接损失，均由使用者自行承担。
