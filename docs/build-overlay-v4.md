# Overlay v4 页面与事件

v4 沿用 [v3 的表单、原生绑定、翻译和工作流映射](build-overlay-v3.md)。可直接将以下示例保存为分支根目录的 `overlay.yaml`，并创建接受字符串输入 `profile` 的 `.github/workflows/demo.yml`。

```yaml
version: 4
workflow: demo.yml
templates:
  option:
    parameters: [key, label]
    components:
      - {type: switch, id: "$key", title: "$label"}
steps:
  - id: setup
    title: 构建设置
    components:
      - {template: option, args: {key: custom, label: 自定义配置}}
      - type: navigation
        title: "@advanced"
        subtitle: 选择配置并填写名称
        icon: settings
        route: advanced
        visible_if: "custom == true"
pages:
  advanced:
    title: "@advanced"
    components:
      - type: switch
        id: debug
        title: 调试模式
        on_change:
          - when: "debug == true"
            set: {profile: debug}
          - when: "debug == false"
            reset: profile
      - {type: text_input, id: profile, title: 配置名称, required: true}
      - type: button
        title: 完成
        on_click:
          - validate: true
          - back: true
dispatch:
  inputs:
    profile: $advanced.profile
i18n:
  advanced: {zh: 高级设置, en: Advanced, ru: Настройки}
```

打开“自定义配置”后，进入“高级设置”，开启“调试模式”会将名称填为 `debug`。关闭调试会清空名称。“完成”先校验再返回。关闭自定义配置后，工作流不再接收 `profile`。返回手势只负责导航，编辑立即生效，向导提交时仍会校验。

## 路由与字段

- `steps` 决定向导进度。独立子页写在 `pages`，使用唯一 ID，支持 `title`、`icon`、`spacing`、`visible_if` 和 `components`。入口的图标由 `navigation.icon` 指定。
- 子页可继续打开其他子页。再次进入栈内页面会返回该层。栈随工作区和配置版本切换而重置。页面不可达时，未绑定字段不参与参数映射和校验。启用 `inherit` 时仍会继承原生输入。
- 条件使用 `字段 == 值` 或 `字段 != 值`，引用已声明的字段。当前页可省略前缀，跨页写 `页面ID.字段ID`。入口可达时即计算子页，即使用户尚未打开它。校验错误归到首个可达的向导步骤。
- 模板用 `args` 传入标量，参数须与 `parameters` 一一对应。整项值为 `$参数名` 时替换。模板的 `components` 自动包装成卡片。也可使用单个 `type` 控件作为模板体。

## 事件

字段支持 `on_change`，按钮支持 `on_click`。每条动作可附带 `when`，按顺序读取更新后的值。程序赋值不会递归触发事件。

| 动作 | 行为 |
| --- | --- |
| `set: {profile: debug}` | 写入已声明的字段。多选使用列表 |
| `reset: [profile, debug]` | 恢复声明的默认值，也接受单个字段名 |
| `validate: true` | 校验整个可达表单，失败提示首个错误并停止后续动作 |
| `navigate: advanced` | 打开可达子页并停止本次事件 |
| `back: true` | 返回上一层并停止本次事件 |

可写范围包括自定义字段、原生开关、版本、时间和额外 ZRAM 算法。仅修改事件前或当前可编辑的字段。不能通过事件改写仓库、Root 方案、目标或任意工作流参数。没有脚本、文件、网络或直接提交动作。每个事件最多 16 条动作，每条最多写 16 项。最多 24 个子页，所有组件合计最多 160 个，组件嵌套最多 6 层，文件最多 64 KiB。

## 原生组件与兼容

[官方配置](../overlay-v4.yaml) 用 `module_graph`、`module_picker`、`module_inactive` 组合构建模块页。如需缩进列表，可将 `module_graph` 替换为 `module_tree`。内核选项编辑器 `kernel_options` 需要独占一个子页以保留搜索、导入和工具栏操作。设备、源码、GKI 版本选择和方案库留在向导步骤。维护内建模块后运行 `python3 .github/scripts/prepare-nyasu-build.py --sync-overlay-index` 同步 v3 和 v4。

需要兼容旧版时，保留 [入口文件](../overlay.yaml) 前两行 v2、v3 标记，在第三行加 `# abk-overlay-v4: overlay-v4.yaml`。三个文件与入口在同一仓库分支。新版优先读取 v4，缺失或解析失败时显示错误。

## 模块依赖图

```yaml
- type: module_graph
  title: "@modules.graph"
  layout: tree
  direction: vertical
  interactive: true
```

可放在步骤或子页中。标题可省略，默认使用 App 翻译。当前支持纵向树形布局。交互默认开启，可点按节点看详情、双指缩放、放大后拖动，右上角的居中按钮还原视图，放大按钮打开独立图页。返回后保留原页滚动位置。设为 `false` 时仅预览。

图和管理列表共用 `module_index`，按当前配置选择模块。v4 索引支持可选的 `kind`、`version`、`kernels`（内核版本字符串列表）。唯一的顶层 `kind: kernel` 模块作为根，其他情况以构建目标为根。实线从模块指向 `depends` 声明的依赖，虚线表示所属构建。多个模块依赖同一个 ID 时只绘制一次。未列入索引的外部仓库也会显示，名称和版本优先取自本地目录，不推断依赖或兼容范围。

`module_inactive` 可搜索当前目标的未启用内建模块和外部目录的单个模块。绑定到可编辑布尔开关的内建模块可直接启用。需选择方案或参数的模块仍从原有向导配置。模块集和自定义地址通过 `module_picker` 添加。
