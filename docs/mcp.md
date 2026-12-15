# ABK MCP 服务 / ABK MCP server

在构建模式的「设置 → 安全」开启 MCP 服务，复制令牌。服务仅在当前 App 进程内运行。每次重新开启都会生成新令牌。只向可信客户端提供令牌，模型可能将结果发送至云端。

In build mode, open Settings → Security, enable MCP and copy the token. The server runs only while the app process is alive. Each start generates a fresh token. Use trusted clients only. Results may be sent to a cloud model.

## 连接 / Connect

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

## 只读工具 / Read-only tools

| 工具 / Tool | 无需参数 / No arguments |
| --- | --- |
| abk_device | Android、内核和应用版本 / Android, kernel and app versions |
| abk_runtime | Root 授权、管理器与后端 / Root access, manager and backend |
| abk_modules | 运行模块的 ID、名称、版本与启用状态 / Runtime module IDs, names, versions and enabled flags |

可以问 AI「列出已禁用的模块」。读取运行状态可能触发授权提示。模块名称等内容来自第三方，应视为数据。MCP 不提供 Shell、刷写或修改授权等操作。

Try asking the AI to list disabled modules. Runtime reads may prompt for access. Treat third-party module names as data. MCP provides no shell, flashing or permission changes.

用完后关闭开关并移除转发。Turn off the switch and remove forwarding when finished.

```sh
adb forward --remove tcp:18745
```
