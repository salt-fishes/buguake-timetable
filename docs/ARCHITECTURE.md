# 架构总览（Android 客户端）

> 范围：`ComposeApp/` 单模块 Android 应用（`com.buguake.timetable`）。
> 设计规范见根目录 [UI_UX_DESIGN.md](../UI_UX_DESIGN.md)，文档索引见 [README.md](README.md)。

## 1. 总体分层

单向依赖，底部不知道上层：

```text
MainActivity（Splash / edge-to-edge / 快捷方式 Intent）
  └─ ui/AppShell.kt · AppRoot（组合根：主题 / 外壳 / 数据订阅 / 弹层宿主）
       ├─ ui/shell/   导航状态、底栏、覆盖页宿主、动作协调（选图裁剪 / 日历 / 课表弹层）
       ├─ 功能 UI      ui/timetable · ui/today · ui/mine · ui/compare
       │               campus/ui · webimport/ui
       ├─ 设计系统     ui/theme（贴纸 token、通用组件、页面壳、动效、图标）
       ├─ 领域与数据   data · campus · campus/exam · campus/laundry · schedule · webimport
       └─ 平台适配     reminder · widget · Room / SharedPreferences / OkHttp / WebView / BLE / Keystore
```

- **单模块**：不拆 Gradle 多模块、不引入 Hilt / Navigation-Compose；导航与状态由 Compose 原生状态 + `ui/shell/` 承载。
- **UI → 数据**：UI 只通过仓库/Store 读写数据；`data/` 及各领域包不反向依赖 UI。
- **UI 不直接碰 SharedPreferences**：设置走 `SettingsRepository`，最近访问学校走 `webimport/RecentSchoolStore`，自定义仓库走 `RepoStore`。
- **统一刷新出口**：任何影响课表/设置/小组件的变更完成后调用 `data/AppRefresh.onDataChanged(context)`（刷新桌面小组件 + 重排课前提醒）。

## 2. 包职责

| 路径 | 职责 |
|---|---|
| `MainActivity.kt` | 启动页、edge-to-edge、通知权限延后申请；接收「快速开锁」「洗衣房」快捷方式 Intent 并校验调用方 |
| `ui/AppShell.kt` | `AppRoot()` 组合根：订阅设置与课表 Flow、快捷方式序号消费、主题解析、Scaffold + 底栏 + 四个主页面、挂载覆盖页与弹层宿主 |
| `ui/shell/` | 外壳支撑：`ShellNavigation`（`AppTab` / `ShellOverlay` / `AppShellState`）、`AppBottomBar`、`OverlayHost`、`AppOverlays`、`TimetableOverlays`、`TimetableSheetsHost`、`TimetableUiState`、`AppBackgroundActions`、`AppCalendarActions` |
| `ui/theme/` | 贴纸设计系统：`Color` / `Theme` / `ThemeColor`、`StickerSurface`（卡片/硬投影/徽章/图标块）、`StickerControls`（按钮/chip/输入框）、`StickerOverlays`（底部弹层/对话框/页头/分区标题）、`AppBackdrop`（自定义背景层）、`PageSurface`、`PageStepHost`、`Anim` / `AppMotion` / `StickerMotion` / `Haptics` / `ThemeReveal` / `SketchIcons` / `AppIcons` / `TiltSensor` |
| `ui/timetable/` | 课表主屏与周网格拆分为 `TimetableScreen` + `WeekGrid`（网格/拖拽/课程块/时间红线）；`AddCourseSheet` / `CourseDetailSheet` / `CourseEditSheet` / `MoveDayDialog`；`TimetableManagePage` / `TimetableDialogs` / `WidgetBindPage` / `TimetableModels`；`TimetableShare` / `WeekSnapSlider` |
| `ui/today/` | 今日页：当前课/下一节/时间轴，可点开课程详情；空课表引导卡 |
| `ui/mine/` | 我的页：`MineScreen`（状态/对话框/一级首页）、`MineDetailPages`（显示样式/日历导出/数据管理/导入源仓库二级页）、`MineRows`（列表行组件）、`RepoSettings`、`SectionTimePage`、`ReminderPage`、`ThemeColorPicker`、`AboutPage`、`PrivacyPage`（两者均为原生 Compose 贴纸页） |
| `ui/compare/` | 课表对比：`CompareScreen`、`OccupancyReviewScreen`、`CompareRepository`（图片对比课表本地存储） |
| `campus/` | 云莓开门（`YunmeiClient`、`BleUnlocker`、`CampusStore`、`LocalCrypto`、`BiometricGate`、`QuickUnlock`）、考试（`campus/exam/`）、洗衣房（`campus/laundry/`）、`LaundryLaunch` |
| `campus/ui/` | 校园首页与功能注册表（`CampusFeature`）、`CampusScreen`、`CampusTopBar`；宿舍开门（`CampusUnlockScreen` + `UnlockComponents` + `CampusAuthScreens`）；`LaundryFeature` / `LaundryScreen` / `LaundryStorePicker`；`CampusExamFeature` / `CampusExamScreen` / `CampusExamSettingsScreen` / `CampusExamImportScreen` / `CampusExamWeek` |
| `webimport/` | 学校索引与仓库同步（`SchoolIndex`、`SchoolIndexStore`、`RepoSyncManager`）、`RecentSchoolStore`、`WebImportConverter`、桥接（`bridge/`） |
| `webimport/ui/` | `WebImportFlow`（学校 → 适配器 → 浏览器）、`SchoolSelectionScreen`、`AdapterSelectionScreen`、`ImportWebViewScreen`、`JwxtWebView`、`WebViewPostInterceptor` |
| `data/` | Room（`AppDatabase` / `ScheduleDao` / `ScheduleEntities` / `ScheduleRepository`）、设置（`ScheduleModels` + `SettingsRepository`）、`WeekCalculator`、`TimeUtils`（含星期名常量）、日历同步/导出、`AppRefresh`、更新检查/下载 |
| `schedule/` | 解析模型（`ScheduleModels`）与截图占用识别（`OccupancyParser`） |
| `reminder/` | 课前提醒：精确闹钟排程、开机重排、诊断、通知接收器 |
| `widget/` | 桌面小组件：课程 4×2 / 3×2 / 2×2、洗衣房 2×1、列表服务、`WidgetTheme` |

## 3. 启动与导航模型

### 3.1 主 Tab 与全屏覆盖页
`ui/shell/ShellNavigation.kt`：

- `AppTab`：`Timetable` / `Today` / `Campus` / `Mine`，由 `AppBottomBar` 渲染悬浮贴纸岛（跟手胶囊 + 速度形变）。
- `ShellOverlay`：`TimetableManage` / `WidgetBind` / `SectionTimes` / `Reminders` / `Compare` / `WebImport` / `About` / `Privacy`，同一时刻最多一个。
- `AppShellState`：`tab`、`overlay`、`campusSubpageActive`、`mineDetailActive`；派生 `overlayShown` 与 `bottomBarVisible = overlay == null && !campusSubpageActive && !mineDetailActive`。`tab` / `overlay` 可保存，快捷方式直达时 `dismissSecondary()` 收起全部二级层。
- `AppRoot` 的全局 `BackHandler(enabled = shell.overlayShown)` 兜底关闭当前覆盖页；覆盖页内部的下一级页面（对比识别校正、导入流程步骤、WebView 等）在自己的组合位置声明更靠后的 `BackHandler`，优先消费系统返回。

### 3.2 多级页面壳
`ui/theme/PageStepHost.kt` 是所有二级/三级流程的统一宿主：

```kotlin
PageStepHost(
    step = step,                      // sealed step / enum
    depth = { depthOf(it) },          // 进入更深一层迎面放大，返回反向缩回
    onBack = { goBack() },            // 顶栏 / 系统返回 / 侧滑统一汇入
) { current -> /* 当前步骤内容 */ }
```

每层自带 `SwipeBackBox`；各功能只负责维护自己的 `step` 与 `goBack()`：

- 校园：`CampusScreen`（首页 ↔ 功能）→ `LaundryFeature` / `CampusExamFeature` / `CampusUnlockScreen` 内部步骤。
- 我的：`MinePage` 枚举（Main / Display / Calendar / Data / Repo）在 `MineScreen` 内切换，二级页内容在 `MineDetailPages.kt`。
- 教务导入：`WebImportFlow` 的 School → Adapter → Browser；Browser 页先退 WebView 历史。
- 全屏覆盖页容器：`ui/shell/OverlayHost.kt` 的 `OverlayPage`（深度缩放 + 淡切 + 内容下方触摸拦截层 + 侧滑返回），主界面常驻组合并用 alpha 淡隐以保留滚动位置。

### 3.3 页面背景
- 自定义背景开启且已选图时，`AppRoot` 通过 `CompositionLocalProvider(LocalPageTranslucent provides glassOn)` 提供一次；
- 页面根布局用 `pageSurfaceColor()`（`ui/theme/PageSurface.kt`）取纸面/透明底，**不再传 `glass` 参数**；
- 贴纸表面（卡片、课程块、底栏）始终实色，不受背景开关影响。

## 4. 状态与数据流

```text
Room(ScheduleDao) ──Flow──┐
                          ├─ ScheduleRepository ─┐
SharedPreferences ────────┘                      ├─ AppRoot collectAsState ─ UI
  (SettingsRepository) ── Flow<ScheduleSettings> ┘
```

- **`SettingsRepository`**（`data/SettingsRepository.kt`）：`schedule_settings` 偏好 + Room 中活动课表（开学日 / 总周数 / 一日节数 / 作息表）合并为 `settings: Flow<ScheduleSettings>`；`activeTimetableIdFlow` 是活动课表的唯一真源；提供 `defaultSettings()` 纯内存默认值、作息编解码、预设、小组件绑定、`awaitReady()` 就绪门闩。
- **`ScheduleRepository`**（`data/ScheduleRepository.kt`）：多课表（`timetables` / `courses` / `schedule_entries`）的 CRUD、复制、导入、调课（`moveEntryScoped` / `moveDayBetweenWeeks`）、按课表观察 Flow。
- **本地 Store**：`CampusStore`（加密保存云莓账号/门锁/考试缓存）、`LaundryStore`（默认门店/缓存）、`RepoStore` + `SchoolIndexStore`（仓库选择与索引缓存）、`RecentSchoolStore`（最近访问学校）、`CompareRepository`（图片对比课表 JSON）。
- **刷新链**：写库/写设置 → `AppRefresh.onDataChanged(context)` → `ScheduleWidgetProvider.requestUpdate` + `ClassReminderScheduler.reschedule`；界面通过 Room/设置 Flow 自动重组。
- **快捷方式直达**：`QuickUnlock.seq` / `LaundryLaunch.seq` 在 `MainActivity` 入队，`AppRoot` 消费一次：切到校园 Tab、收起二级层，把序号传给 `CampusScreen`。

## 5. 设计系统使用约定

- 颜色/形状/动效 token 只在 `ui/theme/` 定义；文案与视觉按 `UI_UX_DESIGN.md`。
- 组件入口：
  - 表面与装饰：`StickerCard`、`StickerSectionCard`、`StickerBadge`、`StickerIconTile`、`stickerShadow`、`stickerBorderColor()`、`stickerShadowColor()`
  - 控件：`StickerButton`、`StickerChip`、`StickerTextField`
  - 弹层与页头：`StickerBottomSheet`（长表单 `skipPartiallyExpanded = true`）、`StickerDialog`（应用内确认/输入统一用它，危险操作 `danger = true`）、`PageTopBar`、`StickerSectionHeader`
  - 页面壳：`PageStepHost`、`pageSurfaceColor()`、`CustomBackgroundLayer`
- 不要在业务页面里再包一层 `GlassCard` / `PageCard` 之类的私有卡片壳；直接组合上述组件。
- 图标统一用 `SketchIcons` / `AppIcons` 的纸绘矢量；动效统一走 `AppMotion`；触感走 `Haptics`。

## 6. 扩展指南

### 新增一个全屏覆盖页
1. 在 `ShellOverlay` 增加枚举项。
2. 需要的话在 `AppShellState` 增加打开入口（或在调用处 `shell.openOverlay(...)`）。
3. 在 `ui/shell/AppOverlays.kt` 或 `TimetableOverlays.kt` 用 `OverlayPage(visible = state.overlay == ShellOverlay.X, onBack = { state.closeOverlay() })` 托管内容；涉及专属动作/弹层放到独立 `ui/shell/` 文件。
4. `AppRoot` 挂载该宿主；底栏显隐与系统返回自动生效。

### 新增校园功能
1. 在 `CampusFeature.kt` 的 `CAMPUS_FEATURES` 追加一条（id/title/subtitle/icon/content）。
2. `content` 内实现功能壳，内部多级页面用 `PageStepHost` + 自己的 `goBack()`，顶栏/系统返回/侧滑统一走 `goBack()`。
3. 数据层逻辑放 `campus/` 对应领域包，UI 只通过 Store/Client 调用。

### 新增「我的」二级页
1. 在 `MinePage` 增加枚举，并在 `MineScreen` 的 `when (detailPage)` 分派。
2. 二级页内容放 `MineDetailPages.kt`（列表行复用 `MineRows.kt`），可点击行用 `ActionRow` / `SwitchRow` / `StickerCard`。
3. 设置项写 `SettingsRepository`，需要刷新小组件/提醒时调用 `AppRefresh.onDataChanged(context)`。

### 文件规模约定
- 单屏/单功能协调文件尽量 ≤ 600 行；超过时按「页面壳 / 网格或内容块 / 弹层宿主 / 行组件」拆到同包文件，不改包名。
- 组合根 `AppShell.kt` 只做组装，不把新的业务动作继续堆进去，放 `ui/shell/` 对应文件。

## 7. 验证

```powershell
cd ComposeApp
.\gradlew.bat :app:testDebugUnitTest :app:assembleDebug --console=plain
adb install -r app\build\outputs\apk\debug\app-debug.apk
```

模拟器人工冒烟：四个主 Tab、底栏显隐、全屏覆盖页进出与逐级返回（洗衣房 / 考试 / 教务导入 / 对比校正）、我的二级页与导入源仓库、亮/暗主题与自定义背景开关。

## 8. 明确不做

- 不拆 Gradle 多模块、不引入 DI 框架或 Navigation-Compose；
- 不改变数据库结构、偏好语义、网络/BLE/导入脚本协议；
- 不把业务规则搬进 Composable（页面只做展示与交互，数据与副作用走仓库/Store/协调器）。
