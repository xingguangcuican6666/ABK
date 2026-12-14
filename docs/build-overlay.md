[English](#english) · [文档 / Docs](README.md)

[Overlay v4 页面与事件](build-overlay-v4.md) · [官方示例](../overlay-v4.yaml)

[Overlay v3 开发指南](build-overlay-v3.md) · [官方示例](../overlay-v3.yaml)

新版自定义控件与流程见 [Overlay SDK v2](build-overlay-v2.md)。本页保留 v1 接入说明。

# ABK Overlay v1 开发者指南

`overlay.yaml` 是 Android App 与构建仓库之间的配置协议。仓库维护者可以用它决定用户能选哪些构建目标、向导按什么顺序显示、何时要求确认，以及最后触发哪个 GitHub Actions 工作流。

**第一次接入**可以从[根目录模板](../overlay.yaml)开始。已有兼容的 GKI 工作流时，直接复制下面的最小配置即可。维护自定义工作流时，请先核对[提交参数](#提交参数)。

[快速接入](#快速接入) · [完整示例](#完整示例) · [字段参考](#字段参考) · [提交参数](#提交参数) · [验证与发布](#验证与发布) · [排错](#排错)

## 快速接入

### 1. 准备仓库

假设构建仓库为 `example/kernel-build`，要在 `release/6.1` 分支上构建。该分支至少要有以下文件，工作流引用的脚本、本地 Action 和可复用工作流也需要一并提供。

```text
example/kernel-build/
├── overlay.yaml
└── .github/
    └── workflows/
        └── kernel-custom.yml
```

- **已有 ABK Fork**：保留已有工作流，把模板放在每个要开放的分支根目录。文件名区分大小写，固定为 `overlay.yaml`。
- **独立仓库**：准备支持 `workflow_dispatch` 的工作流。可以使用自己的文件名，但输入字段必须与所选目标匹配。App 不会替你复制工作流或脚本。
- **非默认分支**：GitHub 要求手动触发的工作流存在于默认分支。请确保默认分支和所选分支都有对应的工作流文件。App 从所选分支读取 Overlay，并将该分支作为运行时的 `ref`。详见 [GitHub 手动运行工作流说明](https://docs.github.com/en/actions/how-tos/manage-workflow-runs/manually-run-a-workflow)。

### 2. 创建最小配置

将以下内容保存为 `overlay.yaml`，提交到所选分支。这个例子只开放 GKI，使用 App 内置的标题、间距和校验规则。

```yaml
version: 1
workflows:
  gki: kernel-custom.yml
stages:
  - id: target
  - id: version
  - id: root
  - id: features
  - id: extras
```

### 3. 在 App 中验证

1. 登录 GitHub。在首次设置、设置页的 GitHub 账号区或构建向导第一步点击「切换构建仓库」。
2. 输入 `example/kernel-build`，也可以粘贴 GitHub 仓库地址。只填 `kernel-build` 时，App 使用当前登录账号作为所有者。
3. 在「构建分支」选择或输入 `release/6.1`。留空会跟随仓库默认分支，指定名称后重启仍使用该分支。
4. 确认后，第一步应显示 `example/kernel-build@release/6.1`、一个 GKI 目标和五步进度。最后的检查弹窗应显示 `kernel-custom.yml`。只验证布局时，在这里取消即可，无需实际运行工作流。

读取仓库和列出分支需要相应的读取权限。只读账号可以查看向导。提交构建需要仓库写入权限和 Actions 运行权限。私有源码凭据和签名密钥管理只对自己的仓库开放。不要把令牌、密钥或密码写进 Overlay。

## 完整示例

下面的配置把自定义源码排在第一张卡片，将 Root 选择提前到版本之前，在功能选择后增加确认，并让 OnePlus 也显示第五步。文件名与本仓库的三个工作流一致。

```yaml
version: 1
workflows:
  custom_source: kernel-source.yml
  gki: kernel-custom.yml
  oneplus: oneplus-custom.yml

stages:
  - id: target
    title: "选择构建目标"
    hint: "源码构建请准备 HTTPS 地址、源码分支和 defconfig。"
    next: "选择 Root 方案"

  - id: root
    layout: flat
    spacing: 16

  - id: version
    title: "版本与源码"
    validate: source

  - id: features
    layout: cards
    confirm: "已核对所选功能与设备的兼容性？"

  - id: extras
    title: "模块与构建摘要"
    oneplus: true
    sections: [modules, summary]
    next: "检查配置"
```

在这个例子里，选择 OnePlus 后仍有五步。最后一步先显示外部模块，再显示摘要。去掉 `oneplus: true` 后，OnePlus 会在 `features` 结束，确认提示仍生效。GKI 和自定义源码仍然有五步。

## 字段参考

### 文件与顶层字段

使用单个 UTF-8 YAML 文档，文件最大 **65,536 字节**。只支持下表中的三个顶层字段，全部必填。字段名与枚举值区分大小写。解析器拒绝重复键，嵌套深度上限为 10，禁止集合别名。建议直接展开配置。

| 字段 | 类型 | 约束 |
| --- | --- | --- |
| `version` | 整数 | 固定为 `1`，不要写成字符串 `"1"` 或浮点数 `1.0` |
| `workflows` | 映射 | 至少一个目标，按书写顺序显示卡片。删除某个键可隐藏该目标 |
| `stages` | 列表 | 五个内置阶段各出现一次，`target` 必须排第一，其余可以重排 |

### workflows

| 目标键 | App 控件 | 参考工作流 |
| --- | --- | --- |
| `gki` | Android 版本、内核版本、补丁级别等 | [kernel-custom.yml](../.github/workflows/kernel-custom.yml) |
| `custom_source` | 类 LOS 源码仓库、源码 ref、defconfig、版本覆盖等 | [kernel-source.yml](../.github/workflows/kernel-source.yml) |
| `oneplus` | OnePlus/Oplus 平台、设备清单和专用功能 | [oneplus-custom.yml](../.github/workflows/oneplus-custom.yml) |

值只填文件名，按正则 `[A-Za-z0-9_][A-Za-z0-9_.-]*\.ya?ml` 完整匹配。可以写 `build-6.1.yaml`，不能写 `.github/workflows/build-6.1.yaml`、URL 或工作流显示名。目标键决定控件和提交参数，改文件名不会改变参数格式。

### stages

| ID | 控制的内容 | 接入注意事项 |
| --- | --- | --- |
| `target` | 仓库切换、目标卡片、方案与队列 | 已保存的目标不在当前 `workflows` 中时，需要重新选择 |
| `version` | 目标对应的版本、设备或源码字段 | 自定义源码校验失败时会定位到此阶段，即使它已被重排 |
| `root` | 内置 Root 方案选择 | 可调整位置，方案选项由客户端提供 |
| `features` | 当前目标支持的功能开关 | 控件是否可用仍受设备、内核版本等兼容性规则约束 |
| `extras` | 构建摘要、内核选项、外部模块、版本标记 | 可调整区块显示及顺序，默认在 OnePlus 中跳过 |

所有阶段共用一份列表。v1 使用 App 内置控件，不能声明新的目标、任意表单字段、脚本、网络回调或自定义提交参数。

### 每个阶段的属性

| 属性 | 类型 | 默认值 | 行为 |
| --- | --- | --- | --- |
| `id` | 字符串 | 必填 | 上表中的阶段 ID |
| `title` | 字符串 | App 本地化标题 | 替换阶段标题 |
| `hint` | 字符串 | 无 | 在阶段内容上方显示说明 |
| `next` | 字符串 | 下一步或检查配置 | 只替换按钮文案。最后一步始终先进入构建检查 |
| `confirm` | 字符串 | 无 | 前进时弹出确认框。取消会留在当前阶段 |
| `layout` | 枚举 | `cards` | `flat` 会移除支持该布局的向导面板背景和外层内边距。独立控件仍可能保留自己的卡片样式 |
| `spacing` | 整数 | `12` | 阶段内顶层内容间距，范围 0–48 dp。向导面板内部使用该值的一半，向下取整 |
| `validate` | 枚举 | `version` 为 `source`，其余为 `none` | `source` 在前进前调用自定义源码校验，`none` 省略该阶段的提前校验 |

`title`、`hint`、`next` 和 `confirm` 必须是非空白字符串，最长 240 个 UTF-16 代码单元。自定义文案按原样显示。想跟随系统语言时，省略对应字段。对包含 `:`、`#` 或形似布尔值的文案使用引号，例如 `next: "ON"`。不要用空字符串、`null` 或 `confirm: true` 关闭提示，直接删除字段。

**前进顺序**：检查目标是否受支持，执行需要的校验，显示可选的确认提示，然后进入下一步或构建检查。最后一个可见阶段和实际提交时始终执行源码校验。设置 `validate: none` 无法跳过最终校验。把 `source` 放在用户填写源码之前可能导致用户被提前送到版本页。

自定义源码需要 HTTPS 仓库地址、有效的源码 ref、补丁月份或 `lts`，以及包含 `gki_defconfig` 的配置列表。完整规则见 [KernelSupport.validateCustomSource](../app/src/main/java/com/abk/kernel/data/model/KernelSupport.kt)。

### extras 专用属性

- `oneplus` 为布尔值，默认 `false`。设为 `true` 时 OnePlus 也显示该阶段。即使设为 `false`，文件中仍必须定义 `extras`。
- `sections` 为非空、无重复的列表。省略时按下表顺序显示全部区块。在其他阶段填写这两个属性会报错。

| 区块 | 功能 | 对提交的影响 |
| --- | --- | --- |
| `summary` | 展示当前配置 | 只读 |
| `kernel_options` | 编辑内核配置项 | GKI 和自定义源码发送 `custom_kernel_options` |
| `modules` | 添加或移除外部模块 | 三种目标都发送 `nyasu_modules` |
| `stamp` | 编辑版本标记和构建时间 | GKI 和自定义源码发送 `version`、`build_time` |

**隐藏区块不会清空已有配置。** 例如删掉 `modules` 只会隐藏编辑入口，之前选择的模块仍可能随构建提交。OnePlus 即使打开 `extras` 也不会额外发送 `custom_kernel_options`、`version` 或 `build_time`。只面向 OnePlus 的仓库建议使用 `sections: [modules, summary]`。

## 提交参数

维护自定义工作流时，先复制对应参考工作流的 `on.workflow_dispatch.inputs`，再接入自己的构建步骤。App 会先规范化配置，再根据目标生成字符串映射。即使某项为空，键仍可能出现在请求中。只声明页面上可见的字段会导致接口不匹配。

以下三组是**完整键名**。每个目标对应一组，换行仅用于阅读。默认值、类型和选项以各参考工作流为准。

### GKI · 25 项

```text
android_version kernel_version sub_level os_patch_level revision
kernelsu_variant kernelsu_branch custom_ref version build_time
virtualization_support use_zram use_bbg use_ddk use_ntsync
use_networking use_kpm use_rekernel cancel_susfs supp_op
zram_full_algo zram_extra_algos kpm_password custom_kernel_options nyasu_modules
```

### 自定义源码 · 25 项

```text
source_repo source_ref source_private defconfigs device_label version_overrides
kernelsu_variant kernelsu_branch custom_ref version build_time
virtualization_support use_zram use_bbg use_ddk use_ntsync
use_networking use_kpm use_rekernel cancel_susfs
zram_full_algo zram_extra_algos kpm_password custom_kernel_options nyasu_modules
```

### OnePlus · 13 项

```text
cpu device_manifest android_version kernel_version ksu_variant
enable_susfs use_kpm use_lz4kd use_bbg use_bbr
use_proxy_optimization use_unicode_bypass nyasu_modules
```

### 容易接错的值

| 内容 | 传输格式 |
| --- | --- |
| 构建分支与源码分支 | 工作流请求的 `ref` 为构建仓库所选分支。`inputs.source_ref` 只指定自定义内核源码的分支或提交，两者可不同 |
| 布尔开关 | 字符串 `"true"` 或 `"false"`。OnePlus 使用 `enable_susfs`，另两个目标用 `cancel_susfs`，方向相反 |
| Root 方案 | OnePlus 键名为 `ksu_variant`，另两个目标为 `kernelsu_variant` |
| 模块与配置列表 | `nyasu_modules`、`defconfigs`、`custom_kernel_options` 均以换行分隔。内核配置行例如 `CONFIG_EXAMPLE=y` 或 `# CONFIG_EXAMPLE is not set` |
| 版本覆盖 | 自定义源码用一个 JSON 字符串传入 `version_overrides`，例如 `{"os_patch_level":"2025-01","kernel_version_override":"6.1.75"}`。不要拆成两个独立 input |
| 版本字段 | Overlay 顶层 `version: 1` 是协议版本。工作流 `inputs.version` 是用户设置的构建标记 |

## 验证与发布

### 本地检查

在 ABK 源码根目录、已配置 Android SDK 和 Gradle 的环境中执行。第一条命令检查当前仓库模板、文档示例、无效配置和工作流字段。第二条可检查仓库外的文件，无需替换模板或登录 GitHub。

```bash
gradle :app:testDebugUnitTest --rerun --tests '*BuildOverlayTest'

ABK_OVERLAY_FILE=/path/to/overlay.yaml gradle :app:testDebugUnitTest --rerun \
  --tests '*BuildOverlayTest.validateExternalFile'
```

将第二条命令中的 `/path/to/overlay.yaml` 换成实际绝对路径。该命令使用 App 的解析器检查文件，不能证明远端分支、权限、工作流依赖或构建步骤可用。使用 `--rerun` 可避免 Gradle 沿用上次测试结果。

### 上线前自测

1. 在测试分支提交文件，切换到该分支。检查目标卡片顺序、标题、进度总数和最后一步。若已选中该分支，可以再次确认相同的仓库与分支以重新读取配置。
2. 测试一次前进、返回、取消确认。若开放自定义源码，尝试无效的源码地址，确认向导回到 `version`。
3. 核对最终检查框中的仓库、分支、工作流文件。需要端到端验证时，再提交一项测试构建并在 GitHub Actions 查看实际分支和结果。
4. 确认后将文件连同工作流依赖一起发布到目标分支。回滚时恢复上一份已验证配置和对应的工作流。删除文件会使该分支无法加载。

App 会按仓库 ID 和实际分支隔离队列。仓库与分支可访问时，即使缺少 Overlay 或配置格式错误，仍可保存工作区。修复配置后才能构建。任务即将提交时会再次读取所选分支的配置。若解析结果与向导加载时不同，当前任务会失败，需要重新加载并检查。注释和空白不参与比较。

## 排错

| 现象 | 首先检查 |
| --- | --- |
| 列得出分支，但提示缺少 `overlay.yaml` | 在 GitHub 切到同一分支，检查根目录、文件名大小写和扩展名。不会回退到默认分支 |
| 仓库或分支找不到 | 核对完整仓库名、账号可见性和分支名。仓库改名后以 GitHub 返回的正式名称为准 |
| `Expected version: 1, workflows, stages` | 顶层只能有这三个键，协议版本必须为整数 1 |
| `Invalid workflow for …` | 检查目标键和文件名，去掉 `.github/workflows/` 前缀 |
| `Expected target first …` | 检查五个 ID 是否齐全、唯一，确认 `target` 在第一位 |
| `Unknown field in …` 或 `extras.sections` | 检查缩进、字段归属、空列表、拼写和重复区块 |
| `root.title`、`version.spacing` 等 | 检查点号后字段的类型与范围，例如 `spacing: 12`，不要写成 `"12dp"` |
| 页面能打开，提交时报工作流错误 | 检查默认分支和所选分支上的文件、Actions 状态、账号权限，以及该目标的完整 input 列表 |
| 提示配置已更改 | 重新加载分支，确认配置与工作流匹配后重新提交 |
| 只读仓库无法提交 | 切换到有写入权限的仓库或自己的 Fork，并把配置和依赖放到实际构建分支 |

## 实现与兼容性

- [BuildOverlay.kt](../app/src/main/java/com/abk/kernel/data/model/BuildOverlay.kt) 定义 v1 字段、默认值和解析限制。
- [BuildScreen.kt](../app/src/main/java/com/abk/kernel/ui/screens/BuildScreen.kt) 实现阶段导航、校验时机和布局。
- [GitHubRepository.kt](../app/src/main/java/com/abk/kernel/data/repository/GitHubRepository.kt) 读取仓库、分支和配置。
- [MainViewModel.kt](../app/src/main/java/com/abk/kernel/viewmodel/MainViewModel.kt) 的 `processBuildQueue` 和 `KernelBuildConfig.toInputMap` 决定实际提交行为。
- [BuildOverlayTest.kt](../app/src/test/java/com/abk/kernel/data/model/BuildOverlayTest.kt) 覆盖模板、示例和格式校验。

v1 严格拒绝未知字段。扩展协议时应先发布支持新字段的客户端，再更新仓库配置。需要兼容旧客户端时，保留仍使用旧格式的分支。

## 内置构建模块

新版 App 支持在 `features` 阶段设置 `modules`。按数组顺序显示，模块名不可重复。
省略该字段时，客户端按下方顺序显示适用于当前目标的开关。BBG 由三个目标共用。显式列表会替换默认列表，隐藏开关不会清除已保存的参数。
如需显式配置该字段，请先升级 App，旧版会拒绝未知字段。
`extras.sections` 中的 `modules` 仍用于管理外部模块仓库。

```yml
  - id: features
    modules: [zram, oplus_lz4kd, bbg, ntsync, networking, rekernel, virtualization, oneplus_8e, oplus_bbr, oplus_proxy, oplus_unicode]
```

| 模块目录 | 构建参数 | 适配 |
|---|---|---|
| zram | use_zram、zram_full_algo、zram_extra_algos | 6.12 和 6.18 使用新后端，隐藏旧 LZ4K 系列 |
| bbg | use_bbg | Android 17 / 6.18 不支持 |
| ntsync | use_ntsync | 按内核版本检查原生驱动或兼容补丁 |
| networking | use_networking | IPSet 和 BBR |
| rekernel | use_rekernel | 内置 Re-Kernel |
| virtualization | virtualization_support | 5.10 至 6.6 选择 678、123 或 345，6.12 和 6.18 选择 on，关闭为 off |
| oneplus_8e | supp_op | 仅 GKI，Android 17 / 6.18 禁用。使用模块自带的 files/hmbird_patch.c |
| oplus_lz4kd | use_lz4kd | OnePlus 5.10、5.15、6.1、6.6，替换基础压缩补丁的应用步骤 |
| oplus_bbr | use_bbr | OnePlus BBR 和 FQ |
| oplus_proxy | use_proxy_optimization | OnePlus 非 MTK 设备 |
| oplus_unicode | use_unicode_bypass | OnePlus Unicode 零宽绕过修复 |

OnePlus 会自动准备 `oplus_zram` 的基础压缩资源，不需要在 Overlay 中添加开关。未启用 LZ4KD 时，6.1 应用 LZ4 和 Zstd 补丁，6.6 应用 LZ4 补丁。BBG 按构建目标选择配置。
自定义构建与矩阵构建共用 `oneplus-build.yml`。

### 将内建模块移到外部仓库

复制 `build-modules/<目录名>/` 的全部内容到新仓库的 main 分支根目录。模块集可在根目录下放多个这样的子目录。关闭原内建开关，再将新仓库 URL 加入构建模块列表。同一 ID 同时出现两次会报错。OnePlus 自动选择基础包 `oplus_zram`，若要用外部包替换它，在自己的工作流中关闭 `ABK_FEATURE_USE_OPLUS_ZRAM`。

- `module.prop` 定义 SDK 的 id、版本、priority 和可选的 depends。ABK 另支持可选的 `abkTargets=gki,custom_source,oneplus` 和 `abkExcludeCpuPrefix=mt`。选择不兼容的包会报错。
- `patchpack.json` 声明文件、版本限制和配置。纯声明式示例见 `oneplus_8e` 和 `oplus_bbr`。None 只应用 Linux 步骤，NyaSU 还会处理 KernelSU 步骤。
- `module.conf` 保留 ABK Control 展示信息。构建清单根据实际编排的模块生成。
- `host` 步骤依赖 ABK 构建端的 `.github/scripts/kernel-operations/`。外部模块只能请求预注册的操作名，无法指定脚本或执行命令。其他构建器需要注册相同操作。部分操作会从原上游下载补丁资源。

界面顺序不影响编排。依赖组使用独立工作树，组内依赖优先，再按优先级降序和 ID 升序处理。冲突会终止构建。声明式配置使用 `config` 操作，路径为 `common/arch/arm64/configs/gki_defconfig`，`values` 中的配置值均为字符串。

Droidspaces 的配置与补丁参考
[上游 GKI 指南](https://github.com/ravindu644/Droidspaces-OSS/blob/v7.5.0/Documentation/Kernel-Configuration.md)。

### 自定义构建的 Root 实现

在 Overlay v2 的 `workspace.roots` 中声明可选值，例如 `[NyaSU, Official, BakaSU, SukiSU, None]`。每次只选一项。`Official` 对应 KernelSU。GKI 和类 LOS 使用 `kernelsu_variant`，OnePlus 使用 `ksu_variant`。

三个新增实现分别使用 `root-providers/<实现名小写>/` 中的 SDK 模块。`module.prop` 固定上游仓库和提交，`patchpack.json` 为所选源码增加 ABK Release 管理器识别，保留原版管理器。更新源码时须同步核对签名和补丁上下文。补丁无法匹配时构建失败。

这些实现只从外部模块接收 Linux 侧补丁，不接入 NyaSU 专属 Hook。KernelSU、BakaSU 和 SukiSU 自动依赖[公共 ABK Control 模块](module-manifest.md#公共-abk-control-模块)，接口仅供 ABK Release 和已有 root 调用。None 不接入 Control。管理器 APK 需自行安装，BakaSU 的 PR 调试包不属于正式版信任范围。NyaSU 仍沿用原有接入方式。

## English

### Legacy wizard

For a new project start with the [v4 starter](templates.md#english). V1 configures the five built-in stages. The minimal example above enables only GKI. Commit overlay.yaml at the branch root and include every script and local action your workflows use. Register manual workflows on the default branch as well as the selected branch. Add owner/repo or its GitHub URL in Workspaces. A bare name uses your account. A blank branch follows the default. Review the target, five steps and workflow filename before dispatch.

### File contract

Use a single UTF-8 YAML document up to 65,536 bytes. The maximum nesting depth is ten. Avoid duplicate keys, collection aliases and unknown properties. Names are case sensitive. The only top-level keys are integer version 1, a nonempty workflows map and stages.

| Target | Reference | Inputs |
| --- | --- | --- |
| gki | [kernel-custom.yml](../.github/workflows/kernel-custom.yml) | Android, kernel line, sublevel and security patch month |
| custom_source | [kernel-source.yml](../.github/workflows/kernel-source.yml) | HTTPS source URL, ref, defconfigs including gki_defconfig, version overrides |
| oneplus | [oneplus-custom.yml](../.github/workflows/oneplus-custom.yml) | CPU, device manifest and platform options |

Use filenames only, matching `[A-Za-z0-9_][A-Za-z0-9_.-]*\.ya?ml`. Renaming a workflow does not change its inputs. Copy the reference workflow_dispatch declarations. The three field lists above include keys that may be sent even when empty.

Each stage appears once. Keep target first for repository, target, preset and queue selection. Reorder version, root, features and extras as needed. Source validation follows version. Use nonblank title, hint, next and confirm strings up to 240 UTF-16 units or omit them for localized defaults. Quote YAML-sensitive strings. V1 cannot define arbitrary controls, scripts, network callbacks or extra workflow fields.

In extras set oneplus to true to show that stage on OnePlus. The default is false. A nonempty unique sections list orders summary, kernel_options, modules and stamp. Hidden sections retain saved values. OnePlus sends module URLs but omits custom kernel options, version and build time. For OnePlus consider [modules, summary].

### Wire format and recovery

- ref selects the build branch. source_ref selects the source revision. Send version_overrides as a single JSON string. Overlay version and the build label named version have separate meanings.
- Boolean strings are true or false. OnePlus uses ksu_variant and enable_susfs. The other targets use kernelsu_variant and the inverse cancel_susfs.
- Separate nyasu_modules, defconfigs and custom_kernel_options entries with newlines. For Kconfig use CONFIG_EXAMPLE=y or # CONFIG_EXAMPLE is not set.
- In features, modules replaces the default order. Do not duplicate entries. Older clients reject unknown fields. The table above maps directory names to workflow switches. Compatibility checks still apply. LTS uses X and lts together.
- If the file is unavailable, check case, branch and access. If parsing fails, reduce to the minimal example and restore fields gradually. For submission failures compare the target inputs with the registered workflow and use the [recovery guide](templates.md#recovery). Deploy compatible clients before adding new keys.
