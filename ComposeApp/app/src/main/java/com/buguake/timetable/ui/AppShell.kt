package com.buguake.timetable.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.buguake.timetable.campus.LaundryLaunch
import com.buguake.timetable.campus.QuickUnlock
import com.buguake.timetable.campus.ui.CampusScreen
import com.buguake.timetable.data.ScheduleRepository
import com.buguake.timetable.data.ScheduleSettings
import com.buguake.timetable.data.SettingsRepository
import com.buguake.timetable.data.AppRefresh
import com.buguake.timetable.reminder.ClassReminderScheduler
import com.buguake.timetable.ui.mine.MineScreen
import com.buguake.timetable.ui.shell.AboutOverlay
import com.buguake.timetable.ui.shell.AppBottomBar
import com.buguake.timetable.ui.shell.AppTab
import com.buguake.timetable.ui.shell.CompareOverlay
import com.buguake.timetable.ui.shell.MoveReq
import com.buguake.timetable.ui.shell.PrivacyOverlay
import com.buguake.timetable.ui.shell.RemindersOverlay
import com.buguake.timetable.ui.shell.SectionTimesOverlay
import com.buguake.timetable.ui.shell.ShellOverlay
import com.buguake.timetable.ui.shell.TimetableManageOverlay
import com.buguake.timetable.ui.shell.TimetableSheetsHost
import com.buguake.timetable.ui.shell.WebImportOverlay
import com.buguake.timetable.ui.shell.WidgetBindOverlay
import com.buguake.timetable.ui.shell.rememberAppShellState
import com.buguake.timetable.ui.shell.rememberBackgroundActions
import com.buguake.timetable.ui.shell.rememberCalendarActions
import com.buguake.timetable.ui.shell.rememberTimetableUiState
import com.buguake.timetable.ui.theme.AppMotion
import com.buguake.timetable.ui.theme.ComposeAppTheme
import com.buguake.timetable.ui.theme.CustomBackgroundLayer
import com.buguake.timetable.ui.theme.Haptics
import com.buguake.timetable.ui.theme.LocalPageTranslucent
import com.buguake.timetable.ui.theme.RememberSystemMotion
import com.buguake.timetable.ui.theme.ThemeRevealHost
import com.buguake.timetable.ui.timetable.TimetableInfo
import com.buguake.timetable.ui.timetable.TimetableScreen
import com.buguake.timetable.ui.today.TodayScreen
import com.buguake.timetable.widget.ScheduleWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 应用组合根：主题 + 外壳骨架（底部导航 / 四页内容 / 全屏覆盖页 / 弹层宿主）。
 *
 * 具体职责已拆到 `ui/shell/`：
 * - [rememberAppShellState] 导航状态（主 Tab / 覆盖页 / 底栏显隐）
 * - [AppBottomBar] 悬浮贴纸岛底栏
 * - [rememberBackgroundActions] 背景图选图/裁剪/落盘
 * - [rememberCalendarActions] 系统日历同步/清空/.ics 导出
 * - [TimetableSheetsHost] 课程详情/编辑/新增/调课/新建课表弹层
 * - 各全屏覆盖页在 `ui/shell/AppOverlays.kt` 与 `ui/shell/TimetableOverlays.kt`
 */
@OptIn(ExperimentalCoroutinesApi::class)
@Composable
fun AppRoot() {
    // 系统「动画时长缩放」→ AppMotion：用户在开发者选项/无障碍里关掉动画时，
    // 全应用自定义动效瞬时完成（含底栏胶囊、页签转场、二级页缩放）
    RememberSystemMotion()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settingsRepo = remember { SettingsRepository.getInstance(context) }
    val scheduleRepo = remember { ScheduleRepository.getInstance(context) }

    val settings by settingsRepo.settings.collectAsState(initial = SettingsRepository.defaultSettings())
    // 多课表：条目/课程按活动课表作用域，切换活动课表自动换数据源
    val entries by settingsRepo.activeTimetableIdFlow
        .flatMapLatest { scheduleRepo.observeAllEntries(it) }
        .collectAsState(initial = emptyList())
    val courses by settingsRepo.activeTimetableIdFlow
        .flatMapLatest { scheduleRepo.observeCourses(it) }
        .collectAsState(initial = emptyList())
    val otherCourses by settingsRepo.activeTimetableIdFlow
        .flatMapLatest { scheduleRepo.observeOtherCourses(it) }
        .collectAsState(initial = emptyList())
    // 本地数据首帧读盘完成前先显示加载态，避免课表页/今日页闪现「空课表」引导
    val dataLoadedFlow = remember {
        combine(
            settingsRepo.activeTimetableIdFlow.flatMapLatest { scheduleRepo.observeAllEntries(it) },
            settingsRepo.activeTimetableIdFlow.flatMapLatest { scheduleRepo.observeOtherCourses(it) },
        ) { _, _ -> true }
    }
    val dataLoaded by dataLoadedFlow.collectAsState(initial = false)
    val timetables by scheduleRepo.observeTimetables().collectAsState(initial = emptyList())
    val courseCounts by scheduleRepo.observeCourseCounts().collectAsState(initial = emptyList())
    val timetableInfos = remember(timetables, courseCounts) {
        timetables.map { t ->
            TimetableInfo(t, courseCounts.firstOrNull { it.timetableId == t.id }?.courseCount ?: 0)
        }
    }

    val shell = rememberAppShellState()
    val timetableUi = rememberTimetableUiState()

    // 「长按应用图标 → 快速开锁」：切到校园页，由 CampusUnlockScreen 用默认门锁直接开门
    val quickUnlockSeq by QuickUnlock.seq.collectAsState()
    // 直达开门只消费一次：开门页处理完回传序号，之后（切页返回、重组）放行值归 0，不再重复开门；
    // saveable 保证旋转/重建界面后也不会拿旧序号再开一次
    var consumedUnlockSeq by rememberSaveable { mutableIntStateOf(0) }
    val pendingUnlockSeq = if (quickUnlockSeq > consumedUnlockSeq) quickUnlockSeq else 0
    // 「洗衣房小组件 / 快捷方式」直达：切到校园页并打开洗衣房（楼栋由缓存自动带出）
    val laundrySeq by LaundryLaunch.seq.collectAsState()
    var consumedLaundrySeq by rememberSaveable { mutableIntStateOf(0) }
    val pendingLaundrySeq = if (laundrySeq > consumedLaundrySeq) laundrySeq else 0

    // 快捷方式直达：切到校园页并收起所有覆盖页/二级页/弹层——
    // 否则会出现"门已经开了，屏幕还停在关于页"的错位观感
    LaunchedEffect(quickUnlockSeq) {
        if (quickUnlockSeq <= 0) return@LaunchedEffect
        shell.tab = AppTab.Campus
        shell.dismissSecondary()
        timetableUi.dismissTransient()
    }
    LaunchedEffect(laundrySeq) {
        if (laundrySeq <= 0) return@LaunchedEffect
        shell.tab = AppTab.Campus
        shell.dismissSecondary()
        timetableUi.dismissTransient()
    }

    // 全应用提示统一走系统 Toast（不再用 Snackbar）：二级覆盖页、WebView 之上都能看到，
    // 也不会被页面内容或滚动区遮挡。下游沿用 showSnackbar 这个名字，换的只是出口
    val showSnackbar: (String) -> Unit = { msg -> SystemPrompt.toast(context, msg) }
    val backgroundActions = rememberBackgroundActions(settingsRepo, showSnackbar)
    val calendarActions = rememberCalendarActions(settings, entries, showSnackbar)

    // ---- 启动逻辑：回填默认课表（升级迁移）→ 重排提醒 ----
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            settingsRepo.ensureActiveTimetableReady()
        }
        // 应用更新/覆盖安装会清掉 AlarmManager 闹钟：每次启动重排一次课前提醒；
        // 同时强刷一次小组件（防升级后残留旧渲染数据）
        withContext(Dispatchers.IO) {
            ClassReminderScheduler.reschedule(context)
            ScheduleWidgetProvider.requestUpdate(context)
        }
    }

    // ---- 系统手势/按键返回：覆盖页显示时返回先关闭覆盖页，回到原界面原位置 ----
    // 覆盖页内部的下一级页面（如对比页的识别校正、导入流程的选校/WebView）各自有更靠后的
    // BackHandler，会优先消费返回。
    BackHandler(enabled = shell.overlayShown) {
        shell.closeOverlay()
    }
    // 非课表 Tab 返回时先回到课表首页，再按一次才退出
    BackHandler(enabled = !shell.overlayShown && shell.tab != AppTab.Timetable) {
        shell.tab = AppTab.Timetable
    }

    // ---- 深色模式解析 ----
    val darkTheme = when (settings.darkMode) {
        "light" -> false
        "dark" -> true
        else -> isSystemInDarkTheme()
    }

    ComposeAppTheme(
        darkTheme = darkTheme,
        themeColorMode = settings.themeColorMode,
        themeSeedColor = settings.themeSeedColor,
        themeTextColor = settings.themeTextColor,
    ) {
        // 圆形主题切换宿主：记录触点 + 承载「旧主题快照」遮罩（只组合一份界面）
        ThemeRevealHost {
            // 自定义背景图只决定「是否透明透出背景」；贴纸表面样式始终一致（不再走旧玻璃分支）。
            // 未选图时透明层没有意义，统一走纸面底。
            val glassOn = settings.customBgEnabled && settings.customBgPath.isNotBlank()
            // 页面壳通过 CompositionLocal 读取「是否透出背景」，不再层层传 glass 参数
            CompositionLocalProvider(LocalPageTranslucent provides glassOn) {
                CustomBackgroundLayer(
                    enabled = glassOn,
                    imagePath = settings.customBgPath,
                ) {
                    // 主界面常驻组合：二级页只是盖在上面，返回时保留滚动位置等全部状态
                    // （原先 if(!overlayShown) 会把整个 Scaffold 拆掉重组，返回即丢位置）；
                    // alpha 跟随动画淡隐，避免生切换底
                    val shellAlpha by animateFloatAsState(
                        targetValue = if (shell.overlayShown) 0f else 1f,
                        animationSpec = AppMotion.effectsFast(),
                        label = "shellAlpha",
                    )
                    Box(Modifier.fillMaxSize()) {
                        Scaffold(
                            modifier = Modifier.fillMaxSize().alpha(shellAlpha),
                            containerColor = if (glassOn) Color.Transparent
                            else MaterialTheme.colorScheme.surface,
                            bottomBar = {
                                // 统一为悬浮贴纸岛底栏：内容从岛下方穿过，岛体在二级页（含导入/考试）隐藏
                                AppBottomBar(
                                    visible = shell.bottomBarVisible,
                                    tab = shell.tab,
                                    onSelect = { shell.tab = it },
                                )
                            },
                            snackbarHost = {},  // 轻提示统一走系统 Toast，二级页打开时也能看到
                        ) { padding ->
                            // Tab 方向性转场：切到右边页从右滑入，切到左边页从左滑入
                            AnimatedContent(
                                targetState = shell.tab,
                                transitionSpec = {
                                    val move = AppMotion.spatial<androidx.compose.ui.unit.IntOffset>()
                                    val fade = AppMotion.effectsFast<Float>()
                                    if (targetState > initialState) {
                                        (slideInHorizontally(move) { it / 6 } + fadeIn(fade))
                                            .togetherWith(
                                                slideOutHorizontally(move) { -it / 8 } + fadeOut(fade)
                                            )
                                    } else {
                                        (slideInHorizontally(move) { -it / 6 } + fadeIn(fade))
                                            .togetherWith(
                                                slideOutHorizontally(move) { it / 8 } + fadeOut(fade)
                                            )
                                    }
                                },
                                label = "tabSwitch",
                                // 内容区不再避让底部悬浮岛：只保留顶部 padding，内容通到屏幕底、从岛下方穿过
                                modifier = Modifier.padding(top = padding.calculateTopPadding()),
                            ) { page ->
                                if (!dataLoaded) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator()
                                    }
                                } else when (page) {
                                    AppTab.Timetable -> TimetableScreen(
                                        entries = entries,
                                        otherCourses = otherCourses,
                                        settings = settings,
                                        onCourseClick = { timetableUi.selectedEntry = it },
                                        onShowSnackbar = showSnackbar,
                                        onImportClick = {
                                            timetableUi.importSuggestedName = ""
                                            shell.openOverlay(ShellOverlay.WebImport)
                                        },
                                        onAddClick = { timetableUi.openAddCourse() },
                                        onAddAt = { day, sec -> timetableUi.openAddCourse(day, sec) },
                                        onMoveEntry = { entry, day, start, end, week ->
                                            timetableUi.pendingMove = MoveReq(entry, day, start, end, week)
                                        },
                                        timetables = timetableInfos,
                                        onSwitchTimetable = { id ->
                                            settingsRepo.setActiveTimetable(id)
                                            AppRefresh.onDataChanged(context)
                                            val name = timetableInfos
                                                .firstOrNull { it.timetable.id == id }?.timetable?.name ?: ""
                                            Haptics.click(context)  // 切换课表触感
                                            showSnackbar("已切换到《$name》")
                                        },
                                        onNewTimetable = { timetableUi.showNewTimetableDialog = true },
                                        onOpenManage = { shell.openOverlay(ShellOverlay.TimetableManage) },
                                        onOpenMoveCourse = {
                                            if (settings.semesterStartDate == null) {
                                                showSnackbar("请先在「我的」设置开学时间，才能按日期调课")
                                            } else {
                                                timetableUi.showMoveCourse = true
                                            }
                                        },
                                    )

                                    AppTab.Today -> TodayScreen(
                                        entries = entries,
                                        settings = settings,
                                        onCourseClick = { timetableUi.selectedEntry = it },
                                        onImportClick = {
                                            timetableUi.importSuggestedName = ""
                                            shell.openOverlay(ShellOverlay.WebImport)
                                        },
                                        onAddClick = { timetableUi.openAddCourse() },
                                    )

                                    AppTab.Campus -> CampusScreen(
                                        showSnackbar = showSnackbar,
                                        onSubpageActive = { shell.campusSubpageActive = it },
                                        openUnlockSeq = pendingUnlockSeq,
                                        onUnlockConsumed = { consumedUnlockSeq = it },
                                        openLaundrySeq = pendingLaundrySeq,
                                        onLaundryConsumed = { consumedLaundrySeq = it },
                                    )

                                    AppTab.Mine -> MineScreen(
                                        settings = settings,
                                        onDetailActive = { shell.mineDetailActive = it },
                                        courseCount = courses.size,
                                        entryCount = entries.size,
                                        onImport = {
                                            timetableUi.importSuggestedName = ""
                                            shell.openOverlay(ShellOverlay.WebImport)
                                        },
                                        onSetSemesterStart = { date ->
                                            scope.launch {
                                                settingsRepo.setSemesterStart(date)  // 写库完成后再刷新，避免小组件读到旧日期
                                                AppRefresh.onDataChanged(context)
                                                Haptics.tick(context)  // 学期设置轻震
                                            }
                                        },
                                        onSetTotalWeeks = {
                                            scope.launch {
                                                settingsRepo.setTotalWeeks(it)
                                                AppRefresh.onDataChanged(context)
                                                Haptics.tick(context)  // 周数设置轻震
                                            }
                                        },
                                        onSetShowWeekend = {
                                            settingsRepo.setShowWeekend(it)
                                            AppRefresh.onDataChanged(context)  // 周末开关影响小组件与提醒
                                        },
                                        onSetShowNonCurrentWeek = { settingsRepo.setShowNonCurrentWeek(it) },
                                        onSetShowTeacherOnBlock = { settingsRepo.setShowTeacherOnBlock(it) },
                                        onSetShowLocationOnBlock = { settingsRepo.setShowLocationOnBlock(it) },
                                        onSetShowExamsOnHome = { settingsRepo.setShowExamsOnHome(it) },
                                        onSetMotionTilt = { settingsRepo.setMotionTilt(it) },
                                        onSetMoveScope = { settingsRepo.setMoveScope(it) },
                                        onSetDarkMode = { settingsRepo.setDarkMode(it) },
                                        onSetThemeColor = { mode, brand, text ->
                                            settingsRepo.setThemeColorMode(mode)
                                            settingsRepo.setThemeSeedColor(brand)
                                            settingsRepo.setThemeTextColor(text)
                                        },
                                        onOpenSectionTimes = { shell.openOverlay(ShellOverlay.SectionTimes) },
                                        onOpenReminders = { shell.openOverlay(ShellOverlay.Reminders) },
                                        onPickBackground = backgroundActions.pick,
                                        onClearBackground = backgroundActions.clear,
                                        onSyncCalendar = calendarActions.syncCalendar,
                                        onClearCalendar = calendarActions.requestClearCalendar,
                                        onExportIcs = calendarActions.exportIcs,
                                        onClearData = {
                                            scope.launch {
                                                val affected = timetableInfos
                                                    .firstOrNull { it.timetable.id == settings.timetableId }
                                                withContext(Dispatchers.IO) {
                                                    scheduleRepo.clearTimetable(settings.timetableId)
                                                }
                                                AppRefresh.onDataChanged(context)
                                                Haptics.heavy(context)  // 危险操作完成的强反馈
                                                showSnackbar("已清除《${affected?.timetable?.name ?: "当前课表"}》")
                                            }
                                        },
                                        onShowSnackbar = showSnackbar,
                                        onOpenAbout = { shell.openOverlay(ShellOverlay.About) },
                                        onOpenPrivacy = { shell.openOverlay(ShellOverlay.Privacy) },
                                        onOpenTimetableManage = { shell.openOverlay(ShellOverlay.TimetableManage) },
                                        onOpenWidgetBind = { shell.openOverlay(ShellOverlay.WidgetBind) },
                                        onOpenCompare = { shell.openOverlay(ShellOverlay.Compare) },
                                    )
                                }
                            }
                        }

                        // ---- 全屏覆盖页（显隐由 shell.overlay 决定） ----
                        TimetableManageOverlay(
                            state = shell,
                            uiState = timetableUi,
                            settings = settings,
                            timetableInfos = timetableInfos,
                            settingsRepo = settingsRepo,
                            scheduleRepo = scheduleRepo,
                            showSnackbar = showSnackbar,
                        )
                        WidgetBindOverlay(
                            state = shell,
                            settingsRepo = settingsRepo,
                            timetableInfos = timetableInfos,
                        )
                        SectionTimesOverlay(
                            state = shell,
                            settings = settings,
                            settingsRepo = settingsRepo,
                            showSnackbar = showSnackbar,
                        )
                        RemindersOverlay(
                            state = shell,
                            settings = settings,
                            settingsRepo = settingsRepo,
                            showSnackbar = showSnackbar,
                        )
                        CompareOverlay(
                            state = shell,
                            settings = settings,
                            timetableInfos = timetableInfos,
                            scheduleRepo = scheduleRepo,
                            showSnackbar = showSnackbar,
                        )
                        WebImportOverlay(
                            state = shell,
                            uiState = timetableUi,
                            timetables = timetableInfos,
                            defaultStartMillis = settings.semesterStart,
                            defaultTotalWeeks = settings.totalWeeks,
                        )
                        AboutOverlay(state = shell)
                        PrivacyOverlay(state = shell)
                    }
                }

                // ---- 课程详情/编辑/新增/调课/新建课表弹层 ----
                TimetableSheetsHost(
                    uiState = timetableUi,
                    settings = settings,
                    entries = entries,
                    timetableInfos = timetableInfos,
                    settingsRepo = settingsRepo,
                    scheduleRepo = scheduleRepo,
                    showSnackbar = showSnackbar,
                    onOpenWebImport = { shell.openOverlay(ShellOverlay.WebImport) },
                )
                backgroundActions.cropDialog()
                calendarActions.dialogHost()
            }
        }
    }
}

