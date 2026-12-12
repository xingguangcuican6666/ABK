# ABK UI

本模块是 Compose 组件库在 ABK 仓库中的独立源码版本，可以随仓库单独构建，无需相邻目录或本地 AAR。基础控件依赖 Compose Foundation 和 Animation。

- Controls.kt 定义明暗色板、面板、按钮、标签页、等高线和进度条。
- Inputs.kt 定义输入、选择、搜索、图标操作和开关动效。
- Structure.kt 定义布局、列表、分段选择、底部导航和平板侧栏。
- Feedback.kt 定义加载、徽标、弹窗和空状态。

App 侧的 ui/theme/Theme.kt 将动态取色、自定义色和普通 Material 3 主题映射到组件库。ui/components/AppActions.kt 处理图标与文字插槽、危险操作颜色、输入法和对话框。AppCards.kt 和 AppTopBar.kt 保留背景模糊、透明度和折叠行为。

在仓库根目录运行 `gradle :app:assembleDebug :app:testDebugUnitTest`。OnboardingUiTest 在 Android 35 的 Robolectric 环境渲染中英文界面，截图位于 app/build/reports/ui-preview。overview.png 为状态概览和导航的独立组合示例，使用测试状态。测试不发起真实登录、授权或构建。
