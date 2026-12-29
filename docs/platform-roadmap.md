[English](#english) · [文档 / Docs](README.md)

# ABK 构建平台后续方案审阅稿

本文记录待审阅的方向，不代表发布承诺。当前协议见 [Overlay v3](build-overlay-v3.md) 和 [模块清单 v1](module-manifest.md)。以下内容尚未作为完整功能交付。

## 先解决哪类维护成本

建议先把一次构建中实际使用的版本和参数记录下来。三个上游都可能改动源码，拆仓本身无法减少适配次数。如果失败时能定位具体变动，再决定哪些组件值得独立发布，维护收益更容易衡量。

建议用同一个项目验收各阶段。保存一个能成功构建的方案，更新一个依赖，再分别重建旧版和新版。两次构建应能列出依赖差异、命中的缓存和产物来源。任一版本失败时都应保留诊断信息。

## 一、构建计划和锁文件

建议由同一套解析器生成两份文件。构建计划用于展示本次要执行的步骤、约束和被排除项，abk.lock 用于重建。锁文件至少包括以下内容。

- 工作区标识、仓库、分支以及解析后的提交，Overlay 内容摘要和协议版本。
- 源码仓库及 manifest 各项目实际提交、内核版本、补丁级别、配置摘要。
- 模块 ID、来源、精确提交、补丁摘要、执行顺序和 SDK 版本。
- 工具链、构建环境、第三方 Action、下载文件与打包模板的版本或摘要。

只记录密钥引用，不写凭据、密码或签名材料。导出前提示可能包含的私有仓库名称。历史页提供“按锁文件重建”“更新依赖并构建”和“导出配置”。原提交或下载物不可用时指出具体依赖，不静默切换到最新版本。锁定输入可改善复现性，字节级一致性还需要处理时间戳、签名和工具链环境。

**待审阅**　锁文件先随构建产物保存，还是也允许用户主动提交到工作区分支？建议默认随产物保存，避免自动写入用户仓库。

## 二、独立 SDK 和本地命令行

将通用的清单解析、依赖图、版本约束、补丁计划、冲突检查、隔离和报告逐步移出 NyaSU。NyaSU 专用功能保留在自身仓库。优先以同一组样例对比新旧解析器结果，再切换工作流。

建议命令行先支持 validate、plan、lock，后续再支持 build。开发者应能在没有 Android App 和 GitHub 令牌的情况下校验本地项目。涉及私有远端的检查单独标记为待联网验证。SDK 使用固定版本，公布支持的 Overlay 和模块清单版本范围。

**验收**　None 方案可在没有 NyaSU 检出的环境完成准备。相同输入在本地和 Actions 生成等价计划。旧版模块能通过兼容测试。

## 三、精简工作流与缓存

将工作流缩减为环境准备、校验、缓存恢复、执行计划、打包和报告上传。先迁移 GKI，再迁移类 LOS 和 OnePlus。逐步让 kernel 与 packager 清单选择已安装的适配器，避免把平台差异复制到每个工作流。

分别缓存只读下载、工具链和编译对象。对象缓存应根据架构、编译器、配置和源码差异失效。隔离不可信分支写入的缓存。签名步骤单独运行，密钥不进入缓存。以相同内核和配置分别测量冷构建、热构建、单模块改动三种情况，记录耗时与产物差异后再决定默认策略。

**待审阅**　优先缩短 GitHub 托管 Runner 的构建时间，还是先适配自托管 Runner？建议先做前者，保留本地执行入口。

## 四、工作区升级为项目

每个项目独立保存仓库与分支、Overlay 修订、构建预设、模块固定版本、队列、历史、产物与预编译来源。工作区名称只是显示名，使用稳定标识关联数据。切换后，后台任务仍属于发起项目。运行管理始终显示当前设备状态。

从现有工作区迁移时，保留原收藏和当前选中项。无法确认归属的旧记录单独展示。删除项目时区分移除本地记录、删除下载文件和远端操作。创建项目继续提供快速开始与自定义接入。

**验收**　用同一仓库的两个分支分别排队构建，再切换账号，确认历史、通知跳转、产物和凭据不会跨项目混用。

## 五、模块索引与上游维护

索引记录维护者、来源、版本、支持范围、依赖、变更记录和最后验证结果。让 App 在提交前展示不兼容原因，工作流在实际源码上复核。预设三种更新方式。

| 通道 | 建议行为 |
| --- | --- |
| Stable | 默认使用通过验证的固定版本 |
| Latest | 显式选择后解析上游当前提交，写入本次锁文件 |
| Custom | 用户指定提交，记录来源和验证状态 |

定期检测上游变化，先跑清单和补丁检查，再做代表性内核编译。涉及管理器身份变化的更新需要单独复核及设备测试。检查失败保留上一稳定版，报告具体失败位置。不要仅凭补丁应用成功自动发布。

区分官方维护、审阅过的社区版本和用户自行添加的来源。审核标识绑定到具体内容摘要。来源变化后重新提示。Overlay 只调用受限组件，模块按声明式操作执行。第三方工作流本身可以运行代码，界面应持续展示仓库和分支的信任提示。

## 六、仓库拆分和发布边界

| 候选仓库 | 建议职责 | 何时拆分 |
| --- | --- | --- |
| ABK | App、默认 Overlay、官方项目和工作流入口 | 继续保留 |
| ABK-SDK | 通用引擎、CLI、规范和兼容测试 | 本地计划与 CI 一致后 |
| ABK-Modules | 官方模块、版本索引和兼容矩阵 | 模块需要独立发版时 |
| NyaSU | 自身实现及专用能力 | 保留独立维护 |

第三方作者可以自行发布仓库。三个替代 Root 实现可先保留在同一目录，待维护者、发布周期或权限边界出现明显差异后再独立拆分。跨仓发布时先发布向后兼容的 SDK，再更新模块，最后切换官方项目引用。回退只需恢复上一次验证通过的版本组合。

## 建议审阅顺序

1. 锁文件的存放位置和隐私范围。
2. SDK 抽离边界及兼容周期。
3. 工作流迁移顺序、缓存基准和 Runner 支持。
4. 项目迁移方式和旧记录归属。
5. 社区审核责任、版本晋级规则与拆仓条件。

## English

### Review draft

These proposals are not release commitments. Begin with one known working project. Update one dependency, rebuild both revisions and compare inputs, cache hits and artifact provenance. Retain diagnostics for failed builds.

1. **Plans and locks.** Generate a readable plan and abk.lock from one resolver. Record repository revisions, workflow and Overlay versions, module sources, configuration, patches, tools and packaging. Store references instead of secret material. Warn about private repository names on export. Prefer attaching locks to artifacts. Decide if users should also commit them. Provide rebuild, upgrade and export actions. Report missing inputs without falling back to latest. Timestamps, signatures and toolchains also affect reproducibility.
2. **SDK and CLI.** Extract manifest parsing, graphs, constraints, planning, conflict detection, isolation and reporting. Keep provider-specific behavior with its provider. Compare old and new plans using shared fixtures. Implement validate, plan and lock before build. Support offline checks, indicate pending remote checks and document supported schema ranges. None should prepare without a NyaSU checkout.
3. **Workflows.** Migrate GKI first, then custom sources and OnePlus. Use adapters for sources and packaging. Separate download, toolchain and object caches. Invalidate on architecture, compiler, configuration or source changes. Isolate untrusted caches and signing. Compare cold, warm and single-module rebuilds on hosted runners before tuning self-hosted environments.
4. **Projects.** Use stable IDs and preserve favorites during migration. Keep branches, presets, module pins, history, queues and artifacts separate. Leave ambiguous records unassigned. Distinguish removing records, downloads and remote content. Test notifications and credentials across two branches and accounts. Device status follows the connected device.
5. **Registry.** Record maintainers, provenance, compatibility, dependencies, changes and verification. Stable uses validated pins. Latest resolves a commit into the lock. Custom records an explicit revision and validation state. Check manifests and patches before representative builds. Retain the last stable version on failure. Bind review to content digests and repeat review when sources change.
6. **Release boundaries.** Keep the app and default project in ABK. Split a generic SDK only after local and CI plans agree. Split official modules when release schedules require it. Keep NyaSU independent. Publish a compatible SDK first, then modules and finally project references. Roll back to a previously verified combination.

Review privacy and lock storage first, followed by SDK compatibility, runner benchmarks, project migration and community review responsibilities.
