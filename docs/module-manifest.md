[English](#english) · [文档 / Docs](README.md)

# ABK 模块清单 v1

沿用 SDK 的 module.prop，声明式修改仍在 patchpack.json 中。一个仓库可在根目录放置一个模块，也可在多个直接子目录分别放置模块。外部仓库从 main 读取。选择一个仓库会发现其中所有适用的模块，任何一个已选模块的显式兼容性检查失败都会停止构建。

## 开发功能或修复模块

从 [NTSync 示例](../build-modules/ntsync) 了解目录结构。外部模块无需声明内建工作流开关。以下是一个修复模块的清单示例，开发者还需要提供实际补丁。

```properties
abkSchema=1
abkType=fix
id=example_fix
name=Example fix
version=1.0
versionCode=100
priority=50
abkTargets=gki,custom_source
abkKernels=6.1,6.6
abkRoots=None,NyaSU
depends=example_base
abkMinVersions=example_base:120
conflicts=example_legacy
```

使用 v1 时声明 id、name、version、versionCode。版本比较使用整数 versionCode。列表以逗号分隔。下表中的约束均可省略。

| 字段 | 含义 |
| --- | --- |
| abkTargets | 构建目标，支持 gki、custom_source、oneplus |
| abkKernels | 内核版本线，精确匹配。补丁级别、日期范围由 patchpack 继续检查 |
| abkRoots | 允许的工作流 Root 值，KernelSU 使用 Official |
| abkExcludeCpuPrefix | 禁用的 CPU 前缀 |
| depends | 递归加载的补丁模块 ID，多个 ID 用逗号分隔 |
| abkMinVersions | 每项写作 ID:整数。要求相应模块存在，若有顺序依赖还需填写 depends |
| conflicts | 不允许同时存在的 ID，任意一方声明即生效 |

## 模块类型和执行边界

| 类型 | 位置与行为 |
| --- | --- |
| kernel | build-catalog 选出与目标匹配的唯一内核来源 |
| root | build-catalog 记录 NyaSU，root-providers 记录三个替代实现。None 不选择 Root 模块 |
| feature | build-modules 或外部仓库的功能补丁 |
| fix | 外部修复补丁，与 feature 使用相同的 SDK 计划和隔离流程 |
| packager | build-catalog 选出 Bundle 或 AnyKernel3 打包适配器 |

内核和打包清单描述现有工作流阶段，具体下载、编译和打包命令仍在工作流内。新增此类适配器还需要实现相应工作流。外部补丁仓库不能注册阶段处理器。仅受信任的内建功能目录读取 abkFlag 和 abkValues，默认启用值为 true。abkInput 标注 Overlay 对应字段，always 表示随目标启用。应用测试检查目标与字段的一致性。外部仓库按用户选择接入，不读取这些开关。

未声明 abkSchema 的旧版 SDK 模块默认归为 feature，只有 patches 目录的旧式仓库按 fix 处理。声明式模块仍需通过 SDK 操作校验。重复 ID、重复键、未知协议、目标不匹配和冲突都会报错。构建不会根据缺失的 ID 猜测远端仓库地址或切换 Root 实现。

## 自动加载依赖

构建从当前目标、打包器、Root 实现、已开启功能和用户选定的外部仓库开始。解析器先复用已选择的模块，再按 ID 从 build-modules 和 control-modules 查找缺失项。仅 feature 和 fix 可作为补丁依赖。内建模块可以省略 abkFlag 和 abkInput，仅由其他模块引用。

例如在 module.prop 中写入以下内容，即使用户没有手动打开网络增强，也会将它加入构建。

```properties
depends=abk_networking
abkMinVersions=abk_networking:100
```

共享依赖只加载一次。解析器会报告缺失路径或循环链，再对完整集合检查版本、冲突、构建目标和 Root 约束。SDK 负责执行分组和补丁排序。abkMinVersions 单独使用不会触发加载。外部依赖若不在内建目录内，需由用户选择相应仓库。构建日志中的“自动依赖”列出实际补入的路径。

修改清单后，在仓库根目录运行以下命令并一并提交更新的 Overlay。测试会检查生成区与清单是否同步。

```sh
python3 .github/scripts/prepare-nyasu-build.py --sync-overlay-index
```

## 公共 ABK Control 模块

[控制模块清单](../control-modules/abk_control/module.prop) 固定 Control 核心和接口的源码提交。公共补丁负责链接控制核心、构建清单和注册接口。构建脚本从 SDK 检出目录读取固定提交中的文件，生成清单后再集成所选 Root。清单记录实际 Root 值及其源码提交，过滤 Root 实现和 Control 自身，避免将它们显示为可管理的功能模块。

| Root | 接入方式 |
| --- | --- |
| None | 不加载 Control，仍可使用 Linux 侧补丁 |
| NyaSU | 使用原生内置实现，不重复应用公共模块 |
| KernelSU、SukiSU | 使用公共模块，identity 适配器核对独立的 ABK 管理器身份 |
| BakaSU | 使用公共模块，signature 适配器核对管理器注册记录中的 ABK 正式签名槽位 |

替代实现的 module.prop 用 `depends=abk_control` 和 `abkControlAdapter` 声明依赖和身份校验方式。公共模块属于仓库内建依赖，外部仓库不能用同名 ID 替换它。原版管理器可继续使用自身管理接口，Control 只接受已验证的 ABK 或已有 root。修改上游版本时应复核管理器身份接口、权限检查、Kbuild 和分发表，重新验证清单与对应管理器。

已有内核需要重新编译并刷入才能获得新增接口。只更新 App 不会改变内核的 Control 支持。

## 全矩阵与模块兼容性

跨平台全矩阵使用与实际构建相同的 Root 注册表。默认包含 None、NyaSU 以及 `root-providers/*/module.prop` 中注册的 `abkVariant`。KernelSU 的标识是 `Official`。可以在 `root_variants` 填入 `Official,BakaSU` 缩小范围。未知或重复标识会在派发前报错。单独派发的工作流使用静态下拉菜单，新增实现时还需更新相应的 `kernelsu_variant.options`。

规划器读取指定外部仓库 main 分支的清单，解析传递依赖，按 `abkTargets` 和 `abkRoots` 分别生成 GKI 与 OnePlus 的方案列表。子矩阵按 `abkKernels`、`patchpack.json` 的 `kernels` 和 `targets`、机型 CPU 前缀限制过滤。GKI 在同一子版本选最新月份之前匹配目标。OnePlus 在规划阶段只能匹配 Android 和内核主次版本，具体子版本由 SDK 取得源码后复核。外部仓库在构建时会重新拉取，期间 main 变更可能使校验失败。

FIDO 支持 NyaSU、Official、BakaSU 和 SukiSU，排除 None。替代实现只接收与 control-modules/abk_control/policies 下同名文件完全匹配的声明式替换步骤。模块以 abkProviderPolicy 指定自身 ID，更新策略时需要同步审核。F2FS 不要求 Root，支持范围以补丁包的目标表为准。Oplus LZ4KD 依赖 Oplus ZRAM。没有明确依赖的独立模块无需填写 `depends`。

## English

### Author a module

Start with the [complete example](https://github.com/xingguangcuican6666/ABK_module_template/blob/main/GUIDE.md). ABK reads main and detects a root module first, otherwise direct child directories. The first properties example above is a manifest, not a complete patch. Supply patchpack.json or matching patches. External modules need no built-in workflow flag.

Schema 1 requires id, name, version and integer versionCode. Lists use commas. abkTargets accepts gki, custom_source and oneplus. abkKernels restricts kernel lines. The pack checks dates and sublevels. abkRoots uses workflow identifiers including Official for KernelSU. abkExcludeCpuPrefix excludes CPU families. conflicts rejects a conflicting ID declared on either side.

### Resolution

The selected kernel, packager, Root implementation, enabled features and selected external repositories seed the graph. The resolver reuses selected IDs and searches build-modules and control-modules for missing feature or fix dependencies. A shared dependency loads once. Declare depends to load it and abkMinVersions to require a minimum versionCode. A version constraint alone never fetches anything. Select external dependencies explicitly. Missing IDs, cycles, duplicates, unknown schemas, incompatibilities and conflicts stop the plan. The SDK groups changes and orders patches. The build log records automatic dependency paths.

Legacy SDK modules default to feature and patch-only repositories to fix. Built-ins can omit abkFlag and abkInput when used only as dependencies. After changing a built-in manifest run `python3 .github/scripts/prepare-nyasu-build.py --sync-overlay-index` from the ABK root and commit the updated overlays.

### Providers and matrix

The kernel and packager entries select source and packaging adapters. None skips Control. NyaSU has native Control. Other providers declare the built-in abk_control dependency and adapter. The generated feature list excludes Root and Control themselves. Updating the app alone cannot add a kernel interface.

The cross-platform matrix discovers None, NyaSU and abkVariant entries under root-providers. Limit root_variants with a comma-separated list such as Official,BakaSU. Unknown or repeated values fail before dispatch. Update static kernelsu_variant choices separately. The planner resolves external manifests and filters by target, Root, kernel line, patch targets and CPU. GKI matches eligible months before choosing the latest. OnePlus rechecks the sublevel after fetching sources. Changes on main between planning and checkout may invalidate a build.

FIDO excludes None. F2FS uses its exact target table independently of Root. Oplus LZ4KD depends on Oplus ZRAM. See [module sets](templates.md#publish-modules-and-sets) for independent child selection.

### Device plugin settings

None builds a standalone `/dev/abk_plugins` node only when an applied plugin declares `abkSettings`. The build embeds the ABK release package name and certificate SHA-256. A runtime worker duplicates the active SELinux policydb, creates the `abk_app` domain and an exclusive `abk_plugins_device` type, and clones the installed `untrusted_app*` permissions to `abk_app`. For the certificate-verified ABK package, writes to `setprocattr("current")` are rewritten to `abk_app`; other processes keep their original domains. The device also checks the caller UID against the verified package and rejects other callers with `EACCES`. No manual SELinux policy or device-node ownership setup is required.

Run `ABK_TEST_SDK_REPO=/path/to/NyaSU python3 -m pytest -q .github/tests/test_prepare_nyasu_build.py -k settings` from the ABK root to validate staging and metadata generation. This does not replace a full kernel build or on-device testing.

<a id="plugin-settings"></a>
## 可选的设备端插件设置 v1

不声明设置的插件沿用原构建流程。BBG 的构建开关、工作区选择与已安装模块的 WebUI 都不会自动产生设备端设置。仅对实际应用的插件读取 module.prop 的两个可选字段。

```properties
abkControlApi=1
abkSettings=files/settings/settings.json
```

[SDK](https://github.com/xingguangcuican6666/NyaSU/pull/4) 在编译前校验声明并生成只读描述。声明中的 schema 为 1，title 为插件名称，groups 是分组列表。每组包含 id、title、items。支持 switch、select、slider、number、info。所有键在插件内唯一。参见[模板示例](https://github.com/xingguangcuican6666/ABK_module_template/blob/main/GUIDE.md#plugin-settings)。

插件通过 common 树内建驱动包含 `<linux/abk_plugin.h>`，注册与 module.prop 同 ID 的长期有效 abk_plugin_ops。读取和写入均使用有符号 32 位整数。开关使用 0 和 1。回调返回 0 或负 errno，在互斥锁中执行，不得重入注册表。释放数据前注销。注册失败应保留插件自身的安全默认行为。声明没有对应回调时客户端不会显示入口。启动值由插件设置。storage 支持 runtime（默认）、plugin（插件自行持久化）和 persistent（ABK 恢复已验证的编辑）。恢复默认逐项写入，遇错停止并回读，已成功的写入不会回滚。只读 info 跳过重置。

### 设置页面

每个插件拥有独立页面。i18n 以语言或语言地区代码映射原文，例如 `{"zh":{"Log changes":"记录设置变化"}}`。按地区、语言、原文顺序回退。条目可通过 `"visibleWhen":{"id":"enabled","equals":1}` 依赖前面的开关或单选值，父项隐藏时子项也隐藏。隐藏不改变设备值，重置仍会处理所有可写项。可写项声明 `"restartRequired":true` 后展示重启提示，插件需立即返回已暂存的值供客户端核对。

### 开机恢复

只有选择 persistent 的插件才由 Android 客户端保存配置。ABK 在应用私有的免备份目录记录用户修改且设备回读一致的字段。用户解锁后触发恢复。系统未投递启动广播或管理器权限尚未就绪时，打开设置页可重试。同次启动已恢复的字段不会重复写入。内核 release、version、架构、访问通道或插件声明变化时跳过旧设置。应用清除数据或卸载后记录消失。请勿依赖客户端完成内核早期初始化。

### 传输与验证

- 同一份驱动、描述和注册表位于 common。NyaSU、KernelSU、BakaSU、SukiSU 沿用原 ABK Control 鉴权。状态新增 abk_plugins 数组，每项包含 spec 和按声明顺序排列的 values。命令 `plugin ID KEY INTEGER` 写一个值，`plugin ID` 恢复默认。没有任意脚本或文件路径入口。
- None 使用独立的 /dev/abk_plugins，读返回相同的数组，写只接受上述命令。仅当实际应用的插件声明 abkSettings 时才在 common 树编入该驱动。构建脚本把 ABK 正式签名的包名与证书 SHA-256 写入内核；驱动在运行时复制当前 SELinux policydb，创建 abk_app 域与 /dev/abk_plugins 专属类型，克隆设备上 untrusted_app* 类型的权限给 abk_app，并把通过 APK v2 签名校验的 ABK 包进程的 setprocattr("current") 请求重定向到 abk_app；其余进程保持原域。设备节点本身还会校验调用者 UID 属于已校验的 ABK 包，访问失败返回 EACCES。无需系统集成方手工配置 SELinux 策略或所有权。

### 跨仓库回归测试

准备包含插件设置支持的 SDK 和模板源码。以下测试在临时目录内启用模板的可选示例，分别为每个 Provider 生成设置描述，用宿主编译器运行相同的驱动回调，并比对注册前、启用后、重置和注销后的状态。测试使用内核环境替身，无法验证真实鉴权和设备访问。

```sh
ABK_TEST_SDK_REPO=/path/to/NyaSU \
ABK_TEST_PLUGIN_TEMPLATE=/path/to/ABK_module_template \
python3 -m pytest -q .github/tests/test_plugin_contract.py
```
