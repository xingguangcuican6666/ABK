# ABK Agent Protocol v1

Android ABK exposes a localhost-only HTTP API intended to be reached through `adb forward`.

Android 端仅在本机回环地址提供 HTTP API，通过 adb forward 转发。下例先转发默认端口，再启动前台服务。

默认地址和端口 / Default host and port:

- Host: `127.0.0.1`
- Port: `48765`

Service start example:

```bash
adb forward tcp:48765 tcp:48765
adb shell am start-foreground-service \
  -a com.abk.kernel.agent.START \
  -n com.abk.kernel/.agent.AbkAgentService \
  --es host 127.0.0.1 \
  --ei port 48765
```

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
