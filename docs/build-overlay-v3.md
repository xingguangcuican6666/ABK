[English](#english) · [文档 / Docs](README.md)

[统一模块清单](module-manifest.md)

# Overlay v3 开发指南

[完整示例](../overlay-v3.yaml)覆盖 GKI、类 LOS 和 OnePlus。入口仍为所选分支根目录的 `overlay.yaml`。可以直接写入 v3，或像本仓库一样在前两行分别写入以下注释，让旧版客户端继续使用原格式。

```yaml
# abk-overlay-v2: overlay-v2.yaml
# abk-overlay-v3-deps: overlay-v3.yaml
```

新版优先请求同分支的 v3。声明了 v3 但文件缺失、版本不符或解析失败时终止加载。每份文件上限为 64 KiB。

## 从空白项目开始

以下内容可以直接存为 overlay.yaml。工作流需声明对应的 workflow_dispatch 字段。自定义项目不需要绑定 ABK 的配置字段。

```yaml
version: 3
workflow: compile.yml
templates:
  toggle: {type: switch, default: false}
steps:
  - id: options
    title: "@options"
    components:
      - {template: toggle, id: debug, title: "@debug"}
      - {type: text_input, id: tag, title: "@tag", visible_if: "debug == true", required: true}
  - id: check
    title: "@review"
    type: review
dispatch:
  inherit: false
  inputs:
    debug: $options.debug
    build_tag: $options.tag
i18n:
  options: {zh: 选项, en: Options}
  debug: {zh: 调试构建, en: Debug build}
  tag: {zh: 标记, en: Tag}
  review: {zh: 确认, en: Review}
```

模板、条件、翻译、选项、输入映射遵循 [v2 语法](build-overlay-v2.md)。选项还可以声明 description。隐藏的普通字段不会产生对应的映射值。inherit 开启时会先载入目标原有的全部工作流参数，隐藏控件不会清空底层方案值。自定义工作流建议关闭继承，显式映射需要提交的字段。

## 复用已有构建方案

通过 bind 读写已有配置，适用于需要保留方案导入、队列和设备兼容校验的项目。绑定值优先于 default。界面顺序、可见性、标题和选项在 YAML 定义。下表列出允许写入的字段。

| 控件 | bind |
| --- | --- |
| radio_card | build.target、root.variant |
| switch | use_zram、zram_full_algo、use_bbg、use_ntsync、use_networking、use_rekernel、supp_op、use_lz4kd、use_bbr、use_proxy_optimization、use_unicode_bypass |
| select | virtualization_support |
| multi_select | zram_extra_algos |
| text_input | version、build_time |

多工作流项目第一步须声明始终可见的 build.target 单选卡，其选项与 workflows 键一致。root.variant 绑定现有 Root 实现。第三方自定义方案可使用普通单选卡并显式映射。算法和虚拟化选项由当前内核能力提供。不可绑定任意对象属性或密码。

v3 将旧版整页控件拆开。按需放置 plan_tools（方案、队列和状态）、gki_versions（GKI 版本）、source_editor（源码探测和 defconfig）、device_picker（OnePlus 设备）、kernel_options、module_picker。需要检测源码的步骤声明 validate 为 source。旧版 target_picker、kernel_picker、source_picker、root_picker、features、stamp 仅适用于旧协议。新增业务字段请优先使用无绑定通用控件。

## 图标、折叠块和选项样式

使用本节属性的仓库建议采用页首的双入口。支持依赖预览的客户端识别 `abk-overlay-v3-deps`，也支持此前的 `abk-overlay-v3-ui`。只认识旧标记的客户端继续读取 v2。新版仍支持原来的 `abk-overlay-v3`。独立 v3 文件也可以直接放在 overlay.yaml 中，此时旧客户端不会自动降级。

下面的片段可以放入任意步骤的 components 列表。折叠只控制展示，已选值仍参与校验和提交。需要排除参数时请用 visible_if。标题和说明可替换成翻译键。

```yaml
- type: icon
  icon: info
  title: 请选择适合设备的配置
- type: expandable
  title: 高级选项
  description: 按需调整压缩算法
  icon: tune
  expanded: false
  children:
    - type: multi_select
      style: chips
      id: algorithms
      title: 压缩算法
      options: [lz4, zstd, lzo]
- type: radio_card
  id: machine
  title: 设备类型
  style: icon_cards
  default: phone
  options:
    - {value: phone, icon: phone_android, label: 手机, description: 手持设备}
    - {value: desktop, icon: computer, label: 电脑}
```

| 控件 | 配置方式 |
| --- | --- |
| icon | 用 icon 指定图标名，可带 title |
| card、expandable | 可为标题添加 icon。折叠块用 expanded 控制初始展开，默认收起。children 中的字段仍沿用所在步骤的 ID 前缀 |
| radio_card | style 为 icon_cards 时显示左侧图标和右侧选中标记，每项可独立指定 icon，缺省为 build。choice_panel 将选项放在同一面板，选中项高亮描边 |
| multi_select | style 为 chips 时显示多选标签，每行最多三个，宽度不足自动换行 |
| text_input | style 为 preview 时需绑定 version 或 build_time，复用实际版本和时间预览。放在折叠块中时已填写的预览字段会替代默认摘要 |

步骤标题和以上组件共用[图标名称表](../app/src/main/java/com/abk/kernel/data/model/OverlayIconNames.kt)。使用小写下划线名称，如 memory、code、phone_android、shield。加载时会校验名称，图标来自 App 内置的 Material Icons，无需联网。

## 依赖预览

`module_index` 最多包含 128 项。内建模块由[清单生成命令](module-manifest.md#自动加载依赖)同步。自定义外部仓库的条目可放在生成区结束注释之后，继续缩进为同一列表的元素。下面是独立示例。

```yaml
module_index:
  - {id: network, name: 网络增强, input: use_networking}
  - id: example
    name: 示例模块
    repository: https://github.com/example/module
    depends: [network]
```

选择该仓库后，App 在模块选择器和确认页显示“示例模块 → 网络增强”。已经手动选择的功能不会重复显示为自动依赖。取消选择后重新计算，自动依赖不写回预设，也不增加工作流参数。

input 指向工作流字段，values 默认为 true。还可使用 build.target、root.variant 或 always。targets 和 roots 限制适用范围。repository 用于匹配已选仓库地址。索引只负责预览，不授予下载或执行权限。未登记的外部仓库依赖会在工作流读取实际清单后解析，最终以构建日志为准。

## English

### Declarative forms and bindings

Use the complete compile.yml example above with an overlay.yaml at the branch root. Standalone v3 does not downgrade automatically. For compatibility retain the two marker lines above. Newer clients recognize abk-overlay-v3-deps, abk-overlay-v3-ui and abk-overlay-v3. A declared extension must exist, match the version and parse successfully. Each file is limited to 64 KiB.

Templates, expressions, translations and dispatch rules follow [v2](build-overlay-v2.md). Options may include descriptions. Hidden custom values are omitted. With inherit enabled, hidden controls do not remove inherited native fields. Prefer explicit mappings for custom workflows.

Use bind for presets, queue integration and device compatibility. Bound values override defaults. See the control-to-bind table above for exact names. Multiple workflows require an always-visible build.target radio_card on the first step with options matching the workflow keys. Use root.variant for native choices, ordinary radio cards for custom providers. Available algorithms and virtualization options depend on the kernel. Passwords and arbitrary properties cannot be bound.

Use plan_tools for plans, queue and status, gki_versions for kernel selection, source_editor with validate set to source for source inspection and defconfigs, device_picker for OnePlus, kernel_options for configuration and module_picker for external modules. The older target_picker, kernel_picker, source_picker, root_picker, features and stamp controls belong to previous protocols.

### Presentation and dependencies

Use [built-in icon names](../app/src/main/java/com/abk/kernel/data/model/OverlayIconNames.kt) such as memory or phone_android. Names are validated offline. The icon control accepts a title. Cards and expandable groups accept icons. Set expanded for initial visibility. Collapsing preserves field IDs, validation and submission. Use visible_if to omit values.

Radio styles include icon_cards with optional per-choice icons and choice_panel with outlined selection. Multi-select chips wrap at three per row or earlier. Preview text fields bind to version or build_time and can supply the collapsed summary.

In module_index, input references a workflow field, build.target, root.variant or always. Values default to true. Restrict by targets and roots. Match external sources by repository. Automatic dependencies are recalculated, deduplicated and excluded from saved presets and dispatch fields. The index previews relationships only. The build resolves actual manifests and reports the final graph.
