# 内核版本支持表

本文档记录当前自动构建矩阵中枚举的 `android_version`、`kernel_version`、`sub_level`、`os_patch_level` 组合。自定义构建也建议按这些组合填写。

说明：

- 自动构建入口：`.github/workflows/main.yml`
- 分版本矩阵：`.github/workflows/kernel-a*.yml`
- 自定义构建入口：`.github/workflows/kernel-custom.yml`
- 实际校验位置：`.github/workflows/build.yml`
- LTS 构建统一填写：`sub_level=X`，`os_patch_level=lts`。只有表中列出 `X/lts` 的内核线才在自动构建矩阵中启用。
- Android 12 / 5.10 需要填写 `revision`，其它内核线 `revision` 留空即可。

## English · Kernel support matrix

Use the Android version, kernel line, sublevel and security patch month from the same row. See main.yml for the entry point, kernel-a*.yml for individual matrices, kernel-custom.yml for custom builds and build.yml for validation under .github/workflows/. Pair X with lts only on lines listing that combination. Android 12 / 5.10 also requires revision. Leave revision blank on other lines.

## Android 12 / 5.10

| sub_level | os_patch_level | revision |
|---|---|---|
| 66 | 2022-01 | r11 |
| 81 | 2022-03 | r11 |
| 101 | 2022-04 | r28 |
| 110 | 2022-07 | r1 |
| 117 | 2022-09 | r1 |
| 136 | 2022-11 | r15 |
| 149 | 2023-01 | r1 |
| 160 | 2023-03 | r1 |
| 168 | 2023-04 | r9 |
| 177 | 2023-07 | r3 |
| 185 | 2023-09 | r1 |
| 198 | 2024-01 | r17 |
| 205 | 2024-03 | r1 |
| 209 | 2024-05 | r13 |
| 218 | 2024-08 | r14 |
| 226 | 2024-11 | r8 |
| 233 | 2025-02 | r1 |
| 236 | 2025-05 | r1 |
| 237 | 2025-06 | r1 |
| 240 | 2025-09 | r1 |
| 246 | 2025-12 | r1 |
| X | lts | r1 |

## Android 13 / 5.15

| sub_level | os_patch_level |
|---|---|
| 74 | 2023-01 |
| 78 | 2023-03 |
| 94 | 2023-05 |
| 104 | 2023-07 |
| 119 | 2023-09 |
| 123 | 2023-11 |
| 137 | 2024-01 |
| 144 | 2024-03 |
| 148 | 2024-05 |
| 149 | 2024-07 |
| 151 | 2024-08 |
| 153 | 2024-09 |
| 167 | 2024-11 |
| 170 | 2025-01 |
| 178 | 2025-03 |
| 180 | 2025-05 |
| 185 | 2025-07 |
| 189 | 2025-09 |
| 194 | 2025-12 |
| X | lts |

## Android 14 / 6.1

| sub_level | os_patch_level |
|---|---|
| 25 | 2023-10 |
| 43 | 2023-11 |
| 57 | 2024-01 |
| 68 | 2024-03 |
| 75 | 2024-05 |
| 78 | 2024-06 |
| 84 | 2024-07 |
| 90 | 2024-08 |
| 93 | 2024-09 |
| 99 | 2024-10 |
| 112 | 2024-11 |
| 115 | 2024-12 |
| 118 | 2025-01 |
| 124 | 2025-02 |
| 128 | 2025-03 |
| 129 | 2025-04 |
| 134 | 2025-05 |
| 138 | 2025-06 |
| 141 | 2025-07 |
| 145 | 2025-09 |
| 157 | 2025-12 |
| X | lts |

## Android 15 / 6.6

| sub_level | os_patch_level |
|---|---|
| 50 | 2024-10 |
| 56 | 2024-11 |
| 57 | 2024-12 |
| 58 | 2025-01 |
| 66 | 2025-02 |
| 77 | 2025-03 |
| 82 | 2025-04 |
| 87 | 2025-05 |
| 89 | 2025-06 |
| 92 | 2025-07 |
| 98 | 2025-09 |
| 102 | 2025-10 |
| 118 | 2026-01 |
| X | lts |

Note: 6.6.77 maps to 2025-03. Use 6.6.118 for 2026-01.

注意：`6.6.77` 对应 `2025-03`，不是 `2026-01`；`2026-01` 对应 `6.6.118`。

## Android 16 / 6.12

| sub_level | os_patch_level |
|---|---|
| 23 | 2025-06 |
| 30 | 2025-07 |
| 38 | 2025-09 |
| 58 | 2025-12 |

## Android 17 / 6.18

| sub_level | os_patch_level |
|---|---|
| 20 | 2026-04 |
| 21 | 2026-06 |
| 32 | 2026-09 |
| X | lts |

