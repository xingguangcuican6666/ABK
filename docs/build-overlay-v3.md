[统一模块清单](module-manifest.md)

# Overlay v3 开发指南

[完整示例](../overlay-v3.yaml)覆盖 GKI、类 LOS 和 OnePlus。入口仍为所选分支根目录的 `overlay.yaml`。可以直接写入 v3，或像本仓库一样在前两行分别写入以下注释，让旧版客户端继续使用原格式。

```yaml
# abk-overlay-v2: overlay-v2.yaml
# abk-overlay-v3: overlay-v3.yaml
```

新版优先请求同分支的 v3。声明了 v3 但文件缺失、版本不符或解析失败时终止加载。每份文件上限为 64 KiB。

## 从空白项目开始

以下内容可以直接存为 overlay.yaml。工作流需声明对应的 workflow_dispatch 字段。自定义项目不需要绑定 ABK 的配置字段。

```yaml
version: 3
workflow: compile.yml
templates:
  toggle: {type: switch, default: false}
steps:
  - id: options
    title: "@options"
    components:
      - {template: toggle, id: debug, title: "@debug"}
      - {type: text_input, id: tag, title: "@tag", visible_if: "debug == true", required: true}
  - id: check
    title: "@review"
    type: review
dispatch:
  inherit: false
  inputs:
    debug: $options.debug
    build_tag: $options.tag
i18n:
  options: {zh: 选项, en: Options}
  debug: {zh: 调试构建, en: Debug build}
  tag: {zh: 标记, en: Tag}
  review: {zh: 确认, en: Review}
```

模板、条件、翻译、选项、输入映射遵循 [v2 语法](build-overlay-v2.md)。选项还可以声明 description。隐藏的普通字段不会产生对应的映射值。inherit 开启时会先载入目标原有的全部工作流参数，隐藏控件不会清空底层方案值。自定义工作流建议关闭继承，显式映射需要提交的字段。

## 复用已有构建方案

通过 bind 读写已有配置，适用于需要保留方案导入、队列和设备兼容校验的项目。绑定值优先于 default。界面顺序、可见性、标题和选项在 YAML 定义。下表列出允许写入的字段。

| 控件 | bind |
| --- | --- |
| radio_card | build.target、root.variant |
| switch | use_zram、zram_full_algo、use_bbg、use_ntsync、use_networking、use_rekernel、supp_op、use_lz4kd、use_bbr、use_proxy_optimization、use_unicode_bypass |
| select | virtualization_support |
| multi_select | zram_extra_algos |
| text_input | version、build_time |

多工作流项目第一步须声明始终可见的 build.target 单选卡，其选项与 workflows 键一致。root.variant 绑定现有 Root 实现。第三方自定义方案可使用普通单选卡并显式映射。算法和虚拟化选项由当前内核能力提供。不可绑定任意对象属性或密码。

v3 将旧版整页控件拆开。按需放置 plan_tools（方案、队列和状态）、gki_versions（GKI 版本）、source_editor（源码探测和 defconfig）、device_picker（OnePlus 设备）、kernel_options、module_picker。需要检测源码的步骤声明 validate 为 source。旧版 target_picker、kernel_picker、source_picker、root_picker、features、stamp 仅适用于旧协议。新增业务字段请优先使用无绑定通用控件。
