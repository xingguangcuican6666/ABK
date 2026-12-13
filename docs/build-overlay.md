# Android 构建仓库与 overlay.yaml

在首次设置、设置页的 GitHub 账号区，或构建向导第一步点击「切换构建仓库」。输入仓库名、`所有者/仓库名` 或 GitHub 仓库地址。普通仓库和改名的 Fork 都可以使用。只填仓库名时使用当前登录账号。GitHub 改名或转移仓库后，应用使用 GitHub 返回的完整仓库名。可查看有读取权限的仓库及分支，提交构建需要相应的写入及 Actions 权限。私有源码凭据和签名密钥管理仅对自己的仓库开放。

把 [overlay.yaml 模板](../overlay.yaml) 提交到目标仓库**所选分支根目录**，再切换或重新加载。首次没有选择时，应用仍会查找默认 ABK Fork。所有仓库都必须通过相同的检查。文件缺失、读取失败、格式不支持时会显示具体错误。切换失败不会覆盖原选择。任务队列按 GitHub 仓库 ID 和实际分支名分别保存。

在「构建分支」中输入分支名，或点击下拉箭头从 GitHub 分支列表选择。留空会跟随默认分支。选中具体分支会记住该名称。当前测试分支为 `codex/abk-ui-build-flow`，可直接填入。配置读取、工作流提交和运行记录查询均使用所选分支。所选分支没有配置时不会回退至默认分支。

## 最小示例

下例只显示 GKI，并将 Root 选择提前到版本选择之前。

```yaml
version: 1
workflows:
  gki: my-kernel.yml
stages:
  - id: target
    title: 选择设备
    hint: 本仓库仅提供 GKI
    next: 选择 Root
  - id: root
    layout: flat
    spacing: 16
  - id: version
    validate: source
  - id: features
    confirm: 确认当前功能选项？
  - id: extras
    sections: [summary, modules, kernel_options, stamp]
```

## 版本 1

- `workflows` 至少包含一个目标。可用键为 `gki`、`custom_source`、`oneplus`，顺序决定目标卡片的顺序。值为 `.github/workflows/` 下的文件名。工作流需支持 `workflow_dispatch`，并接受对应 ABK 目标的构建参数。切换仓库不会复制工作流。
- `stages` 必须包含上述五个 ID 各一次，`target` 排第一，其余可重排。阶段使用内置控件，配置文件不执行脚本。
- 每个阶段可指定 `title`、`hint`、`next` 和 `confirm`。前三项控制标题、说明和前进按钮文案。设置 `confirm` 后，前进须确认该提示。缺省文案沿用应用语言。
- `layout` 可选 `cards`（默认）或 `flat`，控制阶段面板的卡片背景。段间距 `spacing` 为 0 至 48 dp，默认 12。
- `validate` 可选 `source` 或 `none`。默认在版本阶段检查自定义源码。最终检查与提交校验始终执行。
- 仅 `extras` 可指定 `oneplus: true` 将该阶段用于 OnePlus（默认关），或用 `sections` 调整摘要、内核选项、外部模块和版本标记的顺序及显示范围。隐藏区块不会清除已保存的配置。
- 文件上限为 64 KiB。未知字段、重复键、不支持的版本或目标均会报错。提交任务前应用会再次读取配置，若解析结果改变则停止本次提交，需重新加载并确认。
