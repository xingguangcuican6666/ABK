# ABK 模块清单 v1

沿用 SDK 的 module.prop，声明式修改仍在 patchpack.json 中。一个仓库可在根目录放置一个模块，也可在多个直接子目录分别放置模块。外部仓库从 main 读取。选择一个仓库会发现其中所有适用的模块，任何一个已选模块的显式兼容性检查失败都会停止构建。

## 开发功能或修复模块

从 [NTSync 示例](../build-modules/ntsync) 了解目录结构。外部模块无需声明内建工作流开关。以下是一个修复模块的清单示例，开发者还需要提供实际补丁。

```properties
abkSchema=1
abkType=fix
id=example_fix
name=Example fix
version=1.0
versionCode=100
priority=50
abkTargets=gki,custom_source
abkKernels=6.1,6.6
abkRoots=None,NyaSU
depends=example_base
abkMinVersions=example_base:120
conflicts=example_legacy
```

使用 v1 时声明 id、name、version、versionCode。版本比较使用整数 versionCode。列表以逗号分隔。下表中的约束均可省略。

| 字段 | 含义 |
| --- | --- |
| abkTargets | 构建目标，支持 gki、custom_source、oneplus |
| abkKernels | 内核版本线，精确匹配。补丁级别、日期范围由 patchpack 继续检查 |
| abkRoots | 允许的工作流 Root 值，KernelSU 使用 Official |
| abkExcludeCpuPrefix | 禁用的 CPU 前缀 |
| depends | 必须同时选择的补丁模块 ID。依赖顺序和环检测交给 SDK |
| abkMinVersions | 每项写作 ID:整数。要求相应模块存在，若有顺序依赖还需填写 depends |
| conflicts | 不允许同时存在的 ID，任意一方声明即生效 |

## 模块类型和执行边界

| 类型 | 位置与行为 |
| --- | --- |
| kernel | build-catalog 选出与目标匹配的唯一内核来源 |
| root | build-catalog 记录 NyaSU，root-providers 记录三个替代实现。None 不选择 Root 模块 |
| feature | build-modules 或外部仓库的功能补丁 |
| fix | 外部修复补丁，与 feature 使用相同的 SDK 计划和隔离流程 |
| packager | build-catalog 选出 Bundle 或 AnyKernel3 打包适配器 |

内核和打包清单描述现有工作流阶段，具体下载、编译和打包命令仍在工作流内。新增此类适配器还需要实现相应工作流。外部补丁仓库不能注册阶段处理器。仅受信任的内建功能目录读取 abkFlag 和 abkValues，默认启用值为 true。abkInput 标注 Overlay 对应字段，always 表示随目标启用。应用测试检查目标与字段的一致性。外部仓库按用户选择接入，不读取这些开关。

未声明 abkSchema 的旧版 SDK 模块默认归为 feature，只有 patches 目录的旧式仓库按 fix 处理。声明式模块仍需通过 SDK 操作校验。重复 ID、重复键、未知协议、目标不匹配和冲突都会报错。构建不会自动下载依赖或擅自改选其他实现。
