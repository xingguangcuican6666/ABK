# ABK Desktop

Cross-platform (Windows + Linux) desktop shell for ABK, built with Material 3
Expressive. The Flutter UI pairs with the `abk_sidecar` Rust process and drives
the phone-side ABK agent over `adb` (see `../../docs/agent-protocol.md`).

## Run (dev)

```bash
# from the repo root
bash desktop/scripts/run-dev.sh
```

Or run just the Flutter shell against a running sidecar:

```bash
cd desktop/flutter_app
flutter run -d linux    # or: -d windows
```

## Package

- Linux AppImage: `bash desktop/scripts/package-linux-appimage.sh`
- Windows bundle: `pwsh desktop/scripts/package-windows-bundle.ps1`

CI builds both in `.github/workflows/build-abk-desktop.yml`.

## 简体中文

ABK 桌面端支持 Windows 和 Linux。Flutter 界面使用 Material 3 Expressive，配合 Rust 进程 abk_sidecar，通过 adb 连接手机端的 [ABK Agent](../../docs/agent-protocol.md)。

在仓库根目录运行上面的 run-dev.sh 启动开发环境。若 sidecar 已经运行，可进入 desktop/flutter_app 单独执行 flutter run，按平台指定 linux 或 windows。上方 Package 中第一条命令打包 Linux AppImage，第二条生成 Windows 包。CI 工作流为 .github/workflows/build-abk-desktop.yml。
