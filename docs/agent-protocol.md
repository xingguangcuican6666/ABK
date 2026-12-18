# ABK Agent Protocol v1

The Android Agent listens only on `127.0.0.1` (default port `48765`). Connect from the ABK desktop app with an authorized ADB device. The desktop sidecar establishes a fresh in-memory credential for each connection over ADB and authenticates every HTTP request, including health checks. Restart or reconnect from the desktop app after the phone process stops.

Android Agent 仅在 `127.0.0.1` 监听，默认端口为 `48765`。请在 ABK 桌面端连接已授权的 ADB 设备。桌面 sidecar 在每次连接时通过 ADB 建立新的内存会话凭证，所有 HTTP 请求均需认证，包括健康检查。手机进程停止后请从桌面端重新连接。

Update the Android app and desktop sidecar together. Forwarding the port alone is not an authenticated session. On Android builds that do not grant the platform `DUMP` permission to the ADB shell, the Agent cannot be started from the desktop.

请配套更新 Android 应用和桌面 sidecar。只转发端口不会建立认证会话。若设备系统没有给 ADB shell 授予平台 `DUMP` 权限，则无法从桌面端启动 Agent。

## 读取接口 / Read endpoints

- `GET /api/v1/health`
- `GET /api/v1/session`
- `GET /api/v1/runtime`
- `GET /api/v1/root-grants`
- `GET /api/v1/root-grants/{packageName}/icon`
- `GET /api/v1/susfs`
- `GET /api/v1/runtime/modules/{moduleId}/webui/files`
- `GET /api/v1/runtime/modules/{moduleId}/webui/files/{relativePath...}`
- `GET /api/v1/runtime/modules/{moduleId}/webui/module-info`
- `GET /api/v1/tasks/{taskId}`
- `GET /api/v1/tasks/{taskId}/download`

## 写入接口 / Write endpoints

- `POST /api/v1/root-grants/{packageName}/allow`
  - 请求体 / Body: `{ "allowed": true|false }`
- `POST /api/v1/susfs/apply`
  - 请求体 / Body: `SusfsConfig` JSON
- `POST /api/v1/runtime/modules/{moduleId}/enable`
  - 请求体 / Body: `{ "enabled": true|false }`
- `POST /api/v1/runtime/modules/{moduleId}/pending-uninstall`
  - 请求体 / Body: `{ "pending": true|false }`
- `POST /api/v1/runtime/modules/{moduleId}/action`
- `POST /api/v1/runtime/modules/{moduleId}/webui/exec`
  - 请求体 / Body: `{ "command": "sh line", "options": { "cwd": "...", "env": { "KEY": "VALUE" } } }`
- `POST /api/v1/runtime/modules/{moduleId}/webui/spawn`
  - 请求体 / Body: `{ "command": "binary", "args": ["--flag"], "options": { "cwd": "...", "env": { "KEY": "VALUE" } } }`
- `POST /api/v1/install/module`
  - 请求体 / Body: `{ "zipPath": "/path/on/device" }`
- `POST /api/v1/install/apk`
  - 请求体 / Body: `{ "apkPath": "/path/on/device" }`
- `POST /api/v1/flash/image`
  - 请求体 / Body: `{ "imagePath": "/path/on/device", "partition": "boot" }`
- `POST /api/v1/diagnostics/export`

## 任务模型 / Task model

耗时写入返回 HTTP 202 和任务快照。按任务 ID 轮询下列接口，直到 state 为 succeeded 或 failed。若提供下载产物，在任务路径末尾追加 /download。

Long-running writes return HTTP `202 Accepted` with a task snapshot:

```json
{
  "id": "uuid",
  "kind": "diagnostics.export",
  "state": "pending|running|succeeded|failed",
  "message": "optional summary",
  "output": ["streamed log lines"],
  "result": {},
  "downloadName": "optional-file-name.zip",
  "downloadContentType": "application/zip"
}
```

Clients poll `GET /api/v1/tasks/{taskId}` until `state` becomes `succeeded` or `failed`.

If a task exposes a downloadable artifact, the client fetches it from `GET /api/v1/tasks/{taskId}/download`.
