# ABK 开发入门 / Developer quick start

[简体中文](#中文) · [English](#english) · [README](../README.md)

| 目标 / Goal | 模板 / Template | 直接创建 / Create |
| --- | --- | --- |
| 构建工作区 / Workspace | [ABK_template](https://github.com/xingguangcuican6666/ABK_template) | [创建 / Create](https://github.com/xingguangcuican6666/ABK_template/generate) |
| 外部构建模块 / Build module | [ABK_module_template](https://github.com/xingguangcuican6666/ABK_module_template) | [创建 / Create](https://github.com/xingguangcuican6666/ABK_module_template/generate) |
| 模块目录 / Catalog | [ABK_repo_template](https://github.com/xingguangcuican6666/ABK_repo_template) | [创建 / Create](https://github.com/xingguangcuican6666/ABK_repo_template/generate) |

## 中文

### 先选一条路径

- **编译内核**：Fork [ABK](https://github.com/xingguangcuican6666/ABK)，启用 Actions。在 App 里登录 GitHub，添加你的 Fork 和目标分支。从[支持表](../KERNEL_VERSION_SUPPORT.md)选择版本。Fork 保留上游关系，模板创建的独立仓库不会自动跟随上游。
- **开发自己的向导**：从工作区模板创建仓库。启用 Actions 后，在工作区弹窗添加 owner/repo 和 main。将配置名称设为 phone，打开调试模式并提交。在 Actions 的 ABK workspace demo 运行记录下载 workspace-receipt，解压后应看到 profile 和 debug。示例只输出 JSON，不会编译内核，也不会自动处理模块。
- **给已有内核工作区添加功能**：从模块模板创建仓库，通过自定义地址试用。确认适配范围后再用目录模板发布。模块目录地址填在构建模块仓库管理里，运行时安装仓库另行配置。

### 从表单到工作流

根目录 overlay.yaml 可直接写 v4。本仓库为兼容旧客户端，在[入口](../overlay.yaml)前三行声明不同版本文件。当前 App 优先加载同分支的 [v4](../overlay-v4.yaml)。修改字段时依次检查控件 ID、dispatch.inputs 映射和工作流的 workflow_dispatch.inputs。下例只列需要对应的行。

```yaml
# overlay.yaml
dispatch:
  inherit: false
  inputs:
    profile: $options.profile
    debug: $options.debug
---
# .github/workflows/demo.yml
on:
  workflow_dispatch:
    inputs:
      profile: {type: string, required: true}
      debug: {type: boolean, default: false}
```

两个文件分别保存。工作流需在默认分支注册，目标分支也要有对应定义。修改工作流后重新加载工作区，检查确认页再提交。详见 [v4 页面和事件](build-overlay-v4.md)、[v3 控件和图标](build-overlay-v3.md)、[v2 字段和翻译](build-overlay-v2.md)及 [v1 兼容协议](build-overlay.md)。

### 模块发布和模块集

1. 从[模块实作教程](https://github.com/xingguangcuican6666/ABK_module_template/blob/main/GUIDE.md)选择 SDK、原生补丁或混合模式。构建端读取 main。修改 module.prop 的唯一 ID 和版本，按[清单规范](module-manifest.md)声明兼容范围。
2. 在目录仓库根目录的 abk-modules.json 中登记条目，repoUrl 指向模块仓库，id 和 version 与清单一致。刷新目录后搜索模块名。目录的版本仅供展示，构建仍拉取 main。
3. 同仓库需要独立勾选时，目录条目声明 kind 为 module_set，moduleSetId 使用稳定 ID。在模块仓库根目录添加 module.conf，格式如下。把示例 URL 替换为真实仓库。

```sh
ABK_MODULE_SET_ITEMS='
note_a|Note A|First note|https://github.com/OWNER/MODULE
note_b|Note B|Second note|https://github.com/OWNER/MODULE
'
```

根目录 patchpack.json 对应如下。两个子项均可单独运行。

```json
{
  "format": 1,
  "steps": [
    {"child":"note_a","op":"append","path":"common/Makefile","text":"# Note A"},
    {"child":"note_b","op":"append","path":"common/Makefile","text":"# Note B"}
  ]
}
```

App 用一行 `https://github.com/OWNER/MODULE#children=note_a,note_b` 传递选择。构建端剥离片段后克隆一次，按原顺序保留已选步骤，未知 ID 会报错。无 child 的步骤和原生补丁仍共享。旧版裸 URL 使用模块默认行为。仅把多个模块放入子目录不会自动产生独立开关。

### 工作区恢复

| 场景 | 操作 |
| --- | --- |
| 缺少 Overlay | 可保存工作区。点当前项进入详情，检查上游同名分支，或编辑分支。配置恢复前不能构建。 |
| 上游有更新 | 查看差异后同步。双方都有提交时先检查自己的修改。409 冲突需在 GitHub 解决。 |
| Actions 未启用 | 在 GitHub 打开 Actions，检查仓库策略、工作流状态及账号权限。未知状态也可能是无权读取策略。 |
| 422 | 阅读返回详情。核对 ref、手动触发入口、必填参数、类型和枚举。刷新配置后重新确认，不要直接删除不认识的参数。 |
| 找不到模块 | 检查公开访问、JSON 格式、main 分支、目录地址和模块地址。归档时把条目移出 modules 数组。 |

## English

### Choose a starting point

- **Build a kernel.** Fork [ABK](https://github.com/xingguangcuican6666/ABK), enable Actions, sign in to the app and add your fork and branch. Pick a [supported combination](../KERNEL_VERSION_SUPPORT.md). A fork retains the upstream relationship. A repository created from a template is independent.
- **Develop a wizard.** Create a workspace from the first template, enable Actions and add owner/repo and main. Set Profile to phone, enable Debug mode and submit. Download workspace-receipt from the ABK workspace demo run and inspect profile and debug. This example emits JSON only. It does not compile kernels or process modules.
- **Extend a kernel workspace.** Create the module template first. Try its URL as a custom module. Publish it through the catalog template once compatibility is known. Add the catalog in the build module manager. Device runtime repositories are configured separately.

### Map inputs

A standalone overlay.yaml can contain v4 directly. The [ABK entry file](../overlay.yaml) uses its first three lines to refer to versioned files for older clients. Current clients prefer [v4](../overlay-v4.yaml) on the selected branch. The YAML example above shows two separate files. Match component IDs to dispatch.inputs and workflow_dispatch.inputs. Register the workflow on the default branch and keep the definition on the target branch too. Reload and review before submitting.

See [v4 routes and events](build-overlay-v4.md), [v3 controls](build-overlay-v3.md), [v2 fields and translations](build-overlay-v2.md) and [v1 compatibility](build-overlay.md).

### Publish modules and sets

1. Follow the [SDK and native patch guide](https://github.com/xingguangcuican6666/ABK_module_template/blob/main/GUIDE.md). Give module.prop a unique ID, increment versionCode and specify [compatibility](module-manifest.md). The builder reads main.
2. Register the module in abk-modules.json at the catalog root. Match id and version to the manifest and point repoUrl at the module. Refresh and search by name. The catalog version is informational and does not pin the checkout.
3. For independent controls within one repository, set kind to module_set and choose a stable moduleSetId. Use the module.conf and patchpack.json examples above at the module root. Each row contains ID, name, description and URL. Replace OWNER/MODULE. Match each ID to a child in the pack. Make each selection independently usable.

The app sends one URL with a fragment such as `#children=note_a,note_b`. ABK removes the fragment before cloning, rejects unknown IDs and retains the selected steps in declaration order. Untagged operations and native patches remain shared. Plain URLs preserve module defaults. Subdirectories alone do not create independent controls.

### Recovery

| Symptom | Action |
| --- | --- |
| Missing Overlay | Save the workspace, open its active row and inspect the matching upstream branch or edit the branch. Building requires a valid configuration. |
| Upstream changes | Review the comparison before syncing, especially when both sides have commits. Resolve 409 conflicts on GitHub. |
| Actions unavailable | Check repository policy, workflow state and write access. Unknown may mean the policy is unreadable. |
| HTTP 422 | Read the response. Check the ref, manual trigger, required inputs, types and choices. Reload and review before resubmitting. |
| Missing module | Check public access, JSON, main and both repository URLs. Archive by moving entries outside the modules array. |
