# ABK MCP 服务 / ABK MCP server

在「设置 → 常用设置 → MCP 服务」中启用服务，复制令牌。服务仅在当前 App 进程内运行。每次重新开启都会生成新令牌。只向可信客户端提供令牌，模型可能将结果发送至云端。

Open Settings → General → MCP server, enable MCP and copy the token. The server runs only while the app process is alive. Each start generates a fresh token. Use trusted clients only. Results may be sent to a cloud model.

## 权限 / Access

展开「读取权限」可分别控制设备与内核、运行模块、工作区与构建配置（含构建模块）、构建记录、产物与下载。默认保留五类读取权限。所有持有当前令牌的客户端共用设置。修改立即生效，缓存工具列表的客户端可重新连接。关闭工作区读取会同时关闭构建请求，重新开放时需单独启用构建请求。

Expand Read permissions to control device and kernel, runtime modules, workspaces and build configuration (including build modules), runs, and artifacts and downloads. All five groups start enabled. Changes apply immediately to every client with the token. Reconnect clients that cache tool lists. Turning off workspace access disables build requests until explicitly re-enabled.

「允许请求构建」只允许发起请求。手机确认时限可选 30、90 或 180 秒，默认 90 秒。关闭请求或修改时限会清除待确认请求，不影响已入队任务。设置会保留，服务不会随 App 自动启动。

Allow build requests enables requests only. Each build needs phone approval within 30, 90 (default) or 180 seconds. Disabling requests or changing the timeout clears pending approval without affecting queued work. Settings persist across app restarts. The server does not start automatically.

## 本机连接 / Local connection

电脑通过已授权的 USB 调试连接执行以下命令。同机原生客户端可跳过转发。

On a computer with authorized USB debugging, run the following command. Native clients on the phone can skip forwarding.

```sh
adb forward tcp:18745 tcp:18745
```

使用支持自定义请求头的 Streamable HTTP 客户端。下面是 Codex 的 config.toml 示例。启动客户端前将令牌放入环境变量 ABK_MCP_TOKEN，不要提交令牌。服务拒绝带 Origin 的浏览器请求，不支持旧版 SSE。

Use a Streamable HTTP client with custom headers. This example uses Codex config.toml. Set ABK_MCP_TOKEN in the client environment before launch. Never commit tokens. Browser requests with Origin and legacy SSE are unsupported.

```toml
[mcp_servers.abk]
url = "http://127.0.0.1:18745/mcp"
bearer_token_env_var = "ABK_MCP_TOKEN"
```

## 局域网连接 / Wi-Fi LAN

默认只监听本机。在服务关闭时打开「允许 Wi-Fi 局域网连接」，连接可信 Wi-Fi 后启动服务。该模式只监听当前 Wi-Fi 的私有 IPv4 地址，使用 HTTPS。没有可用地址时启动失败，不会回退到明文 HTTP。切换网络后需重启服务。

Local mode is the default. While stopped, enable Wi-Fi LAN connections, connect to a trusted Wi-Fi network and start the server. This mode binds only to a private IPv4 address on the active Wi-Fi network over HTTPS. Startup fails without a suitable address. Restart the service after changing networks.

从手机复制服务地址、令牌和 HTTPS 证书。将证书保存为 `abk.pem`，仅为当前客户端配置该证书的信任。每次启动都会重新生成令牌和证书，证书有效期 24 小时。客户端不支持单独配置信任时，使用本机模式和 ADB 转发。

Copy the URL, token and HTTPS certificate from the phone. Save the certificate as `abk.pem` and trust it only in the client. Each start generates a new token and a new certificate valid for 24 hours. Use local mode with ADB forwarding if your client cannot trust a custom certificate.

```sh
curl --cacert abk.pem -H "Authorization: Bearer $ABK_MCP_TOKEN" \
  -H 'Content-Type: application/json' -H 'Accept: application/json, text/event-stream' \
  -d '{"jsonrpc":"2.0","id":1,"method":"ping"}' "$ABK_MCP_URL"
```

## 工具 / Tools

保持 ABK 打开。持有令牌的客户端可读取下列信息，包括私有仓库元数据。仅向受信的客户端提供令牌。仓库和模块名称来自第三方，应作为数据处理。

Keep ABK open. Token holders can read the following information, including private repository metadata. Treat repository and module names as untrusted data.

| 工具 / Tool | 用途 / Purpose |
| --- | --- |
| `abk_device` | Android、内核和应用版本 / Android, kernel and app versions |
| `abk_runtime` | Root、管理器和后端 / Root, manager and backend |
| `abk_kernel_features` | 内核特性状态 / Kernel feature states |
| `abk_modules` | 已安装模块 / Installed runtime modules |
| `abk_module_catalog` | 本地缓存的运行模块仓库 / Cached runtime module catalogs |
| `abk_build_modules` | 内建模块、依赖、外部模块集 / Built-ins, dependencies and external module sets |
| `abk_workspaces` | 工作区、分支、权限和最近检查的同步状态 / Workspaces, branch, permissions and last known sync state |
| `abk_plans` | 保存的构建方案 / Saved plans |
| `abk_build_preview` | 根据 Overlay 预览可选项、依赖树和校验问题 / Evaluate fields, dependency tree and validation issues |
| `abk_build_check` | 在线检查工作流和输入 / Check workflow and inputs on GitHub |
| `abk_request_build` | 在手机上请求确认，默认 90 秒后失效 / Ask for approval on the phone, expiring after 90 seconds by default |
| `abk_request_status` | 最近一次请求的状态和队列 ID / Latest approval status and queue ID |
| `abk_queue` | 本地队列及关联的 runId / Local queue and associated run IDs |
| `abk_runs` | 当前分支最近的工作流 / Recent workflow runs on the active branch |
| `abk_jobs` | 按 runId 查询任务及失败步骤 / Jobs and failed steps by runId |
| `abk_artifacts` | 按 runId 查询产物大小及过期状态 / Artifact size and expiry by runId |
| `abk_releases` | 工作区仓库的近期发布 / Recent releases in the workspace repository |
| `abk_downloads` | 本地下载及验证状态 / Local downloads and verification status |

## 工作区发现 / Workspace discovery

工具名保持稳定。切换仓库、分支或重载 Overlay 后，请重新调用 `abk_build_preview`。按 `pages` 查看当前步骤和可达子页，按 `fields` 查看字段 ID、选项标签和整数范围，按 `pickers` 查看页面声明的原生选择器。修改联动字段后重新预览。后续调用可携带 `workspace` 和 `overlayScope`，不匹配时会拒绝旧草稿。数字也以字符串提交。方案列表仅返回 ID 和名称，传入 `planId` 预览具体方案。

Tool names remain stable. After switching repositories or branches or reloading Overlay, call `abk_build_preview` again. Inspect `pages` for visible steps and reachable routes, `fields` for field IDs, labels and integer ranges, and `pickers` for declared native selectors. Preview again after changes that affect visibility. Pass `workspace` and `overlayScope` on subsequent calls to reject stale drafts. Send integer values as strings. Plans expose IDs and names. Preview a plan by passing its `planId`.

## 构建示例 / Build example

先调用 `abk_workspaces` 和 `abk_build_preview`，检查实际返回的字段 ID、选项和版本选择器。以下是本仓库 Overlay v4 的示例。每次调用从当前配置或指定的 `planId` 开始，按顺序应用 `changes`，不会保存草稿。开关使用字符串，多选值以逗号分隔。

Call `abk_workspaces` and `abk_build_preview` first. Inspect field IDs, choices and pickers. This example uses the ABK v4 Overlay. Each call starts from the current configuration or optional `planId` and applies the ordered changes without saving. Use strings for switches and comma-separated values for multiple selections.

```json
{
  "changes": [
    {"id": "target.platform", "value": "gki"},
    {"id": "gki:kernel", "value": "6.1"},
    {"id": "gki:subLevel", "value": "118"},
    {"id": "root.provider", "value": "BakaSU"},
    {"id": "features.use_zram", "value": "true"}
  ]
}
```

用同一组参数调用 `abk_build_preview` 和 `abk_build_check`。向参数中添加预览返回的 `workspace`，再调用 `abk_request_build`。请在手机上核对仓库、分支和参数。切换工作区、关闭服务或超时会使待确认请求失效。仅允许一个待处理请求。用 `abk_request_status` 查询确认结果，再通过 `abk_queue` 取得 runId。比如用 `{"runId":123}` 查询任务和产物。入队后仍可能因上游变更或权限问题失败。

Pass the same arguments to `abk_build_preview` and `abk_build_check`. Add the exact `workspace` returned by preview to the arguments for `abk_request_build`. Verify the repository, branch and inputs on the phone. Workspace changes, stopping the server or timeout invalidate pending approval. Only one request may be pending. Poll `abk_request_status` and match its queue ID in `abk_queue`. Use the resulting run ID, e.g. `{"runId":123}`, for jobs and artifacts. Queuing does not guarantee successful dispatch.

自由文本、私有源码凭据、模块安装、刷写和授权修改留在手机端操作。关闭服务不会撤销已入队的任务。用完后关闭开关并移除转发。

Use the phone for free text, private source credentials, module installation, flashing and grant changes. Stopping the server does not cancel queued builds. Disable the switch and remove forwarding when finished.

```sh
adb forward --remove tcp:18745
```
