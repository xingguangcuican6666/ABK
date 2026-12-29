[English](#english) · [文档 / Docs](README.md)

# ABK Overlay SDK v2

在所选分支根目录创建 `overlay.yaml`，将下面的例子复制进去。把 `build-demo.yml` 改成同一仓库中实际存在的 workflow 文件名。工作流需要声明 `workflow_dispatch`，并接受示例中的输入。新增表单和步骤不需要重新编译 App。

本仓库兼容旧 App，保留 [v1 入口](../overlay.yaml) 和 [v2 正式向导](../overlay-v2.yaml)。
当且仅当入口首行为 `# abk-overlay-v2: overlay-v2.yaml`，新版 App 从同一分支读取固定文件 `overlay-v2.yaml`，读取失败直接报错。单文件接入无需这行。旧版只识别 [v1](build-overlay.md)。

## 可复制的表单

```yaml
version: 2
workflow: build-demo.yml
i18n:
  release.name: {zh: 版本名称, en: Version name, ru: Название версии}
  input.debug_build: {zh: 调试构建, en: Debug build, ru: Отладочная сборка}
  value.debug_build.false: {zh: 关闭, en: "Off", ru: Выключено}
templates:
  flag:
    type: switch
    default: false
steps:
  - id: options
    title: 构建选项
    icon: tune
    components:
      - type: card
        title: 发布设置
        children:
          - type: text_input
            id: label
            title: "@release.name"
            required: true
          - template: flag
            id: advanced
            title: 自定义压缩算法
          - template: flag
            id: debug
            title: 调试模式
  - id: compression
    title: 压缩算法
    visible_if: options.advanced == true
    components:
      - type: multi_select
        id: algorithms
        title: 至少选择一项
        required: true
        default: [lz4]
        options:
          - {label: LZ4, value: lz4}
          - {label: ZSTD, value: zstd}
          - {label: Debug, value: debug, visible_if: "options.debug == true"}
      - type: slider
        id: level
        title: 压缩级别
        min: 1
        max: 9
        default: 3
        enabled_if: options.debug != true
  - id: check
    title: 检查参数
    type: review
    icon: check
dispatch:
  ref: $repository.branch
  inputs:
    version: $options.label
    debug_build: $options.debug
    algorithms: {from: $compression.algorithms, transform: join, separator: "|"}
    level: $compression.level
```

输入版本名称 `weekly`，打开自定义算法并选中 LZ4 和 ZSTD，会发送
`version=weekly`、`debug_build=false`、`algorithms=lz4|zstd`、`level=3`。
关闭自定义算法后，后两个字段省略，工作流应给它们设置默认值或允许缺省。

## 步骤与控件

- `steps` 按顺序排列，支持 1 到 32 步。第一步始终可见。每步给出唯一 `id` 和非空 `components`，单个控件也可以只写 `type`。自定义步骤建议填写 `title`。
- 支持 `hint`、`next`、`confirm`、`spacing`（0 到 48 dp）、`layout: flat` 或 `cards`、`validate: source`、`oneplus: false`。图标有 memory、shield、tune、build、check、settings、extension。
- `templates` 存放可复用的控件定义。使用处以同名字段覆盖模板，子控件数组整体替换。每个输入控件的 id 在当前步骤内唯一，卡片不创建新的变量空间。
- 步骤和控件可以设置 `visible_if`，输入控件可以设置 `enabled_if`。表达式只支持等于和不等于。当前步骤可直接写此前控件的 id，跨步骤使用 `步骤.id`。引用应先定义后使用。隐藏字段不参与校验和发送，禁用字段使用默认值。条件选项不可见时会从结果中排除。
- `required` 检查非空，布尔值 false 也算已填写。文本最长 4096 个字符。整数控件默认范围 0 到 100。请将 YAML 中的 `off`、`on` 和需要保留格式的版本号放入引号。

| type | 参数或用途 |
|---|---|
| card、expandable | children 容器，后者默认折叠 |
| notice | title 和 description 提示 |
| switch、checkbox | 布尔值，默认 false |
| text_input、number_input | 文本、整数输入，整数支持 min 和 max |
| slider | 整数滑块，范围跨度最多 10000 |
| radio_card、select、multi_select | options 为标量列表或 label/value 对象，值不可重复或含逗号 |
| review | 展示本次实际发送的字段 |
| target_picker | 内置目标、仓库操作与构建计划 |
| kernel_picker、source_picker | 根据当前目标显示版本、源码或机型配置 |
| root_picker、features | 原生 Root 选择和功能模块，步骤级 modules 设置各个目标的[内建模块顺序](build-overlay.md#内置构建模块) |
| kernel_options、module_picker、stamp、summary | 内核参数、外部模块、版本信息、自动生成的摘要 |

## 多语言与确认页

在顶层 `i18n` 中为每条文案声明语言表。App 按当前语言标签（如 `zh-TW`）、语言（`zh`）、`default`、`en`、第一条翻译的顺序查找。步骤的 title、hint、next、confirm，控件的 title、description 和选项的 label 都可以写成带引号的 `"@翻译键"`。普通字符串保持原样。模板可复用相同的翻译键。YAML 中的 on、off、yes、no 等文本请加引号。

确认页和 `review`、`summary` 使用同一份摘要。确认页自动生成，无需额外添加 review 步骤。翻译只影响展示，工作流继续接收原始值。

- `input.工作流字段名` 指定摘要名称。未声明时复用绑定的控件标题，最后才将字段名转换成可读文本。
- `value.工作流字段名.原始值` 指定值的显示文本。可以用它翻译枚举或反向布尔值。普通布尔开关使用 App 的启用和禁用文案，单选和多选复用选项标签。
- `input.工作流字段名.子键` 让扁平 JSON 对象按子项显示。空值省略，KPM 密码遮挡。
- 原生 Root 卡片使用 `root.none`、`root.none_desc`、`root.oneplus_none`、`root.nyasu`、`root.nyasu_desc`。内建模块复用对应的 input 文案，虚拟化选项复用 value 文案。必填错误可声明 `error.required`。

## 绑定与边界

单工作流用 `workflow` 或 `dispatch.workflow`。多目标用 `workflows` 代替，键限 gki、custom_source、oneplus，第一步应直接包含 target_picker。文件名只接受 .yml 或 .yaml，派发分支固定为当前选中分支。

默认仅发送 `dispatch.inputs`。设置 `inherit: true` 会先复制 [原生字段](build-overlay.md)，再按声明覆盖。映射值可以是常量、`$步骤.id` 或多选 join 规则，最终均为字符串。多选按选项定义顺序拼接，默认分隔符为逗号。支持 `$inputs.原生字段名`、`$build.target`、`$root.variant`、`$kernel.android_version`、`$kernel.kernel_version`、`$kernel.sub_level`、`$kernel.os_patch_level` 和 `$repository.branch`。原生字段在对应目标下不存在时省略。

每份 YAML 上限 64 KiB，展开后最多 160 个控件，嵌套最多 6 层，最终输入最多 25 个字段。表单按仓库、分支和 YAML 摘要隔离。排队后配置改变会拒绝派发。表单值会保存到本地配置和队列，不要用普通输入框收集密钥。声明不能执行脚本或读取 App 登录令牌。工作流作者应通过环境变量读取用户输入，避免直接插入 shell 命令。

## 工作区

在首页「设备与仓库」、构建页或设置页打开「工作区」，输入仓库、分支和可选名称，点击「保存并切换」。App 会先读取该分支的 Overlay。成功后可从列表一键切回。同一仓库和分支再次保存会更新名称。「取消收藏」只移除入口，保留本地配置和文件。

构建参数、方案、构建模块仓库、刷写筛选和下载记录随工作区切换。工作区共享设备设置和磁盘下载目录。切换不会取消 GitHub 上的任务。正在监控构建或下载文件时，需等待操作结束。

开发者可在 v2 顶层声明以下可选设置。示例中根方案来自自定义工作流字段，预编译包由独立仓库发布。

```yml
workspace:
  roots: [ExampleSU, None]
  root_input: root_method
  artifact_prefixes: ["device-x-"]
  prebuilt: true
  release_repo: example/kernel-releases
  tag_prefix: "stable-"
i18n:
  value.root_method.None: {zh: 无 Root, en: No root}
```

- 首页按当前分支的工作流文件、工作流名称和内核产物识别构建。提交标题不参与判断。对名称不明确的工作流，完整刷新会额外检查最近最多五次成功运行的产物。可用 `artifact_prefixes` 补充特有的内核产物前缀。
- `roots` 控制刷写页的 Root 筛选项。省略时从当前工作区的构建队列和已解析参数中收集。自定义表单可用 `root_input` 指向实际派发的字段名。缺少可识别参数的历史运行只在「全部」下展示。
- `prebuilt: false` 隐藏预编译入口。默认读取当前仓库的 Releases，未指定 `tag_prefix` 时按内核附件和兼容的全功能包标签识别。GitHub Releases 属于整个仓库，同仓库的不同分支可配置不同标签前缀。访客未选工作区时使用 App 默认发布源。

## English

### Forms

Copy the YAML above to the selected branch. In the sample, enter weekly, enable custom algorithms and select LZ4 and ZSTD. Disabling the option omits the two dependent fields, so the workflow must allow omission or define defaults.

Define 1–32 steps with unique IDs. Keep step one visible. Use nonempty components or a single type. Optional fields include title, hint, next, confirm, spacing (0–48 dp), layout (flat or cards), validate (source) and oneplus. Templates can be overridden by field. Child lists are replaced together. IDs are unique within each step, including inside cards.

Conditions use == and !=. Reference earlier fields by ID or step.id. visible_if hides fields from validation and submission. enabled_if disables editing and uses defaults. Hidden choices are excluded. Required booleans accept false. Quote YAML words such as on and off and formatted versions.

| Control | Behavior |
| --- | --- |
| card, expandable, notice | Group children, collapse initially or display title and description. |
| switch, checkbox | Boolean, false by default. |
| text_input, number_input, slider | Up to 4096 characters, integers default to 0–100, slider span at most 10000. |
| radio_card, select, multi_select | Scalar options or label/value pairs. Values must be unique and comma-free. |
| review, summary | Preview dispatch values. Confirmation is generated automatically. |
| target_picker, kernel_picker, source_picker | Native target, repository, plans, kernel version, source and device selection. |
| root_picker, features, kernel_options, module_picker, stamp | Native Root, ordered features, kernel settings, modules and version information. |

### Localization, dispatch and workspaces

Use quoted @keys in titles, hints, next, confirm, descriptions and option labels. Lookup follows locale tag, language, default, en and first available translation. Display translations never change submitted values.

Use workflow or dispatch.workflow for one workflow. Multiple workflows use gki, custom_source and oneplus with target_picker on the first step. Only .yml and .yaml filenames are accepted. The selected branch is the dispatch ref. Explicit inputs are the default. inherit copies native fields before overrides. Map constants, $step.id, native $inputs fields, build target, Root variant, kernel fields or repository branch. Multiple selections join in definition order with commas unless overridden. Missing native fields are omitted.

Files are limited to 64 KiB, 160 expanded controls, depth six and 25 final fields. Values persist locally and in queues. Keep secrets out of ordinary fields. Use workflow environment variables for user input. Form state is scoped to repository, branch and YAML digest. Reload after changes.

Save a repository, branch and optional name in Workspaces. Saving again renames the entry. Removing a favorite leaves data intact. Presets, module repositories, history and filters follow the workspace. Device settings and the download directory are shared. Wait for monitored tasks or downloads before switching. Remote tasks continue.

The workspace example above configures roots and root_input for filtering, artifact_prefixes for kernel detection, release_repo and tag_prefix for releases. Set prebuilt to false to hide prebuilt images. Unknown variants appear under All. Full refresh may inspect artifacts of up to five recent successful runs. Commit titles are ignored.
