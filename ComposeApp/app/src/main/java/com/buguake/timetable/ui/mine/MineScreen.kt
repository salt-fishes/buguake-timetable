package com.buguake.timetable.ui.mine

import com.buguake.timetable.ui.theme.*

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.buguake.timetable.ui.theme.AppMotion
import com.buguake.timetable.ui.theme.Haptics
import com.buguake.timetable.data.ScheduleSettings
import com.buguake.timetable.data.WeekCalculator
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** 我的页内部层级：一级首页 + 四个二级设置页。 */
private enum class MinePage { Main, Display, Calendar, Data, Repo }

/** 我的页：学期设置 / 显示开关 / 导入 / 数据。 */
@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalLayoutApi::class,
)
@Composable
fun MineScreen(
    settings: ScheduleSettings,
    onDetailActive: (Boolean) -> Unit = {},
    courseCount: Int,
    entryCount: Int,
    onImport: () -> Unit,
    onSetSemesterStart: (LocalDate) -> Unit,
    onSetTotalWeeks: (Int) -> Unit,
    onSetShowWeekend: (Boolean) -> Unit,
    onSetShowNonCurrentWeek: (Boolean) -> Unit,
    onSetShowTeacherOnBlock: (Boolean) -> Unit = {},
    onSetShowLocationOnBlock: (Boolean) -> Unit = {},
    onSetShowExamsOnHome: (Boolean) -> Unit = {},
    onSetMotionTilt: (Boolean) -> Unit = {},
    onSetMoveScope: (String) -> Unit = {},
    onSetDarkMode: (String) -> Unit,
    /** 主题色：mode（default/system/custom）+ 主题色 + 文字色（ARGB）。 */
    onSetThemeColor: (String, Int, Int) -> Unit = { _, _, _ -> },
    onOpenSectionTimes: () -> Unit,
    onOpenReminders: () -> Unit,
    onOpenTimetableManage: () -> Unit = {},
    onOpenWidgetBind: () -> Unit = {},
    onOpenCompare: () -> Unit = {},
    onPickBackground: () -> Unit,
    onClearBackground: () -> Unit,
    onSyncCalendar: () -> Unit,
    onClearCalendar: () -> Unit,
    onExportIcs: () -> Unit,
    onClearData: () -> Unit,
    onShowSnackbar: (String) -> Unit,
    onOpenAbout: () -> Unit,
    onOpenPrivacy: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var showDatePicker by rememberSaveable { mutableStateOf(false) }
    var showWeekDialog by rememberSaveable { mutableStateOf(false) }
    var showClearConfirm by rememberSaveable { mutableStateOf(false) }
    var showClearBgConfirm by rememberSaveable { mutableStateOf(false) }
    var showMoveScopeDialog by rememberSaveable { mutableStateOf(false) }
    // 二级设置页：Main = 一级（常用），其余为显示/日历/数据/仓库
    var minePage by rememberSaveable { mutableStateOf(MinePage.Main) }
    BackHandler(enabled = minePage != MinePage.Main) { minePage = MinePage.Main }
    // 二级页打开时通知外层隐藏悬浮底栏
    LaunchedEffect(minePage) { onDetailActive(minePage != MinePage.Main) }
    DisposableEffect(Unit) { onDispose { onDetailActive(false) } }
    val today = remember { LocalDate.now() }
    val context = LocalContext.current

    // 一级页滚动状态：放在 PageStepHost 之外，进二级页前记住位置，返回时还原到设置入口处
    val firstLevelScroll = rememberScrollState()
    Column(modifier.fillMaxSize()) {
        // 一级 ↔ 二级页整体转场：统一走 PageStepHost（深度缩放 + 淡切 + 侧滑返回）
        com.buguake.timetable.ui.theme.PageStepHost(
            step = minePage,
            depth = { if (it == MinePage.Main) 0 else 1 },
            label = "mineDetail",
            onBack = { minePage = MinePage.Main },
        ) { page ->
            // 内容统一按动画目标帧渲染
            val detailPage = page
            // 每页独立滚动：二级页进入时在头部（位置 0），一级页共用 firstLevelScroll 记住位置
            val pageScroll = if (page == MinePage.Main) firstLevelScroll else rememberScrollState()
            Column(
                Modifier
                    .fillMaxSize()
                    // 二级页输入框（如自定义仓库地址、自定义主题色）获得焦点时，先按键盘高度
                    // 收缩视口再滚动，保证输入框和下方按钮能滚到键盘上方
                    // （imePadding 必须排在 verticalScroll 之前）
                    .imePadding()
                    .verticalScroll(pageScroll)
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
        // ---- 页面标题：一级「我的」；二级页带返回 ----
        val pageTitle = when (detailPage) {
            MinePage.Display -> "显示与样式"
            MinePage.Calendar -> "日历与导出"
            MinePage.Data -> "数据管理"
            MinePage.Repo -> "导入源仓库"
            MinePage.Main -> ""
        }
        if (pageTitle.isNotEmpty()) {
            PageTopBar(
                title = pageTitle,
                onBack = { Haptics.tick(context); minePage = MinePage.Main },
                modifier = Modifier.padding(top = 4.dp, bottom = 4.dp),
            )
        } else {
            Text(
                "我的",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                "学期设置 · 外观 · 提醒与数据",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp, bottom = 4.dp),
            )
        }

        // ---- 以下为一级页内容：学期 / 常用 / 更多设置（二级页隐藏） ----
        if (detailPage == MinePage.Main) {

        // ---- 学期信息：全页视觉重心，最常查看/修改的两项 ----
        StickerCard(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                val rawWeek = WeekCalculator.currentWeek(settings.semesterStartDate, today)
                if (rawWeek < 1) {
                    // 边界处理：开学前显示倒计时
                    val daysToStart =
                        settings.semesterStartDate?.let { java.time.temporal.ChronoUnit.DAYS.between(today, it) }
                    Text(
                        text = when {
                            settings.semesterStartDate == null -> "未设置开学时间"
                            daysToStart != null && daysToStart > 0 -> "距开学还有 $daysToStart 天"
                            else -> "今天开学"
                        },
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                } else {
                    Text(
                        "第 $rawWeek 周",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                }
                HorizontalDivider(
                    Modifier.padding(vertical = 10.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                )
                // 开学时间：未设置时同样可点，避免空态没有设置入口
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showDatePicker = true }
                        .padding(vertical = 6.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            settings.semesterStartDate?.let {
                                "开学：${it.format(DateTimeFormatter.ofPattern("yyyy 年 M 月 d 日"))}"
                            } ?: "开学时间未设置",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (settings.semesterStartDate == null) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (settings.semesterStartDate == null) {
                            Text(
                                "点此选择第 1 周周一",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Icon(
                        SketchChevronRight,
                        contentDescription = "修改开学时间",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showWeekDialog = true }
                        .padding(vertical = 6.dp),
                ) {
                    Text("学期周数", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    Text(
                        "${settings.totalWeeks} 周",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.width(6.dp))
                    Icon(
                        SketchChevronRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        // ---- 常用：最高频的四个入口 ----
        StickerSectionHeader("常用")
        StickerCard(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                StickerButton(
                    text = "导入课表（教务网页导入）",
                    onClick = onImport,
                    icon = SketchCalendar,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
                CardDivider()
                ActionRow(
                    "作息时间",
                    "统一设置 / 作息预设 / 逐节微调",
                    trailing = "${fmt(settings.sectionTimes.first().start.hour, settings.sectionTimes.first().start.minute)}" +
                        " - ${fmt(settings.sectionTimes.last().end.hour, settings.sectionTimes.last().end.minute)}",
                    icon = SketchCalendar,
                ) { Haptics.tick(context); onOpenSectionTimes() }
                CardDivider()
                ActionRow(
                    "课程提醒",
                    if (settings.remindEnabled) {
                        val ahead = if (settings.remindMinutesBefore == 0) "准点提醒"
                        else "提前 ${settings.remindMinutesBefore} 分钟"
                        "已开启 · $ahead · 点击查看权限与诊断"
                    } else {
                        "已关闭 · 点击进入设置"
                    },
                    icon = SketchBell,
                ) { Haptics.tick(context); onOpenReminders() }
                CardDivider()
                ActionRow(
                    "桌面小组件",
                    "2×2 / 3×2 / 4×2（今明双栏）三种尺寸，分别绑定课表",
                    icon = SketchStar,
                ) { Haptics.tick(context); onOpenWidgetBind() }
            }
        }

        // ---- 更多设置：低频项，各归各的二级页 ----
        StickerSectionHeader("更多设置")
        StickerCard(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                ActionRow(
                    "课表管理",
                    "多课表切换 / 重命名 / 复制",
                    icon = SketchWrench,
                ) { Haptics.tick(context); onOpenTimetableManage() }
                CardDivider()
                ActionRow(
                    "课表对比（实验性）",
                    "勾选多张课表，找共同空闲时间",
                    icon = SketchSearch,
                ) { Haptics.tick(context); onOpenCompare() }
                CardDivider()
                ActionRow(
                    "导入源仓库",
                    "适配器脚本与学校索引来源 · 支持自定义",
                    icon = SketchRefresh,
                ) { Haptics.tick(context); minePage = MinePage.Repo }
                CardDivider()
                ActionRow(
                    "显示与样式",
                    "显示开关 · 长按范围 · 纸面背景 · 深色模式",
                    icon = SketchFace,
                ) { Haptics.tick(context); minePage = MinePage.Display }
                CardDivider()
                ActionRow(
                    "日历与导出",
                    "同步系统日历 · 清空 · 导出 .ics",
                    icon = SketchSend,
                ) { Haptics.tick(context); minePage = MinePage.Calendar }
                CardDivider()
                ActionRow(
                    "数据管理",
                    "课程统计 · 清除当前课表",
                    icon = SketchList,
                ) { Haptics.tick(context); minePage = MinePage.Data }
                CardDivider()
                ActionRow(
                    "关于不挂科课表",
                    trailing = "版本 ${com.buguake.timetable.BuildConfig.VERSION_NAME}",
                    icon = SketchInfo,
                ) { onOpenAbout() }
                CardDivider()
                ActionRow("隐私政策", trailing = "无广告", icon = SketchLock) { onOpenPrivacy() }
            }
        }
        }  // if (detailPage == MinePage.Main) 一级页：学期 / 常用 / 更多设置

        // ---- 二级页：按层级渲染对应内容 ----
        when (detailPage) {
            MinePage.Display -> MineDisplayPage(
                settings = settings,
                onSetShowWeekend = onSetShowWeekend,
                onSetShowNonCurrentWeek = onSetShowNonCurrentWeek,
                onSetShowTeacherOnBlock = onSetShowTeacherOnBlock,
                onSetShowLocationOnBlock = onSetShowLocationOnBlock,
                onSetShowExamsOnHome = onSetShowExamsOnHome,
                onSetMotionTilt = onSetMotionTilt,
                onRequestMoveScope = { showMoveScopeDialog = true },
                onPickBackground = onPickBackground,
                onRequestClearBackground = { showClearBgConfirm = true },
                onSetDarkMode = onSetDarkMode,
                onSetThemeColor = onSetThemeColor,
            )
            MinePage.Calendar -> MineCalendarPage(
                entryCount = entryCount,
                onSyncCalendar = onSyncCalendar,
                onClearCalendar = onClearCalendar,
                onExportIcs = onExportIcs,
            )
            MinePage.Data -> MineDataPage(
                settings = settings,
                courseCount = courseCount,
                entryCount = entryCount,
                onRequestClearData = { showClearConfirm = true },
            )
            MinePage.Repo -> MineRepoPage(onShowSnackbar = onShowSnackbar)
            MinePage.Main -> Unit
        }            }  // Column
        }  // PageStepHost
    }

    if (showDatePicker) {
        val initMillis = settings.semesterStartDate
            ?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
        val dateState = androidx.compose.material3.rememberDatePickerState(initialSelectedDateMillis = initMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(onClick = {
                    dateState.selectedDateMillis?.let { ms ->
                        val d = java.time.Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                        onSetSemesterStart(d)
                        onShowSnackbar("开学时间已更新")
                    }
                    showDatePicker = false
                }) { Text("确定") }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) { Text("取消") }
            },
        ) {
            DatePicker(state = dateState)
        }
    }

    // 长按移动课程的作用范围：选好后调课不再每次弹窗询问
    if (showMoveScopeDialog) {
        val options = listOf(
            com.buguake.timetable.data.SettingsRepository.MOVE_SCOPE_ASK to "每次询问",
            com.buguake.timetable.data.SettingsRepository.MOVE_SCOPE_THIS_WEEK to "仅本周",
            com.buguake.timetable.data.SettingsRepository.MOVE_SCOPE_REST to "以后每周",
        )
        StickerDialog(
            onDismissRequest = { showMoveScopeDialog = false },
            title = "长按移动课程范围",
            confirmText = "关闭",
            dismissText = null,
            onConfirm = { showMoveScopeDialog = false },
            content = {
                options.forEach { (value, label) ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                onSetMoveScope(value)
                                showMoveScopeDialog = false
                            }
                            .padding(vertical = 6.dp),
                    ) {
                        RadioButton(
                            selected = settings.moveScope == value,
                            onClick = {
                                onSetMoveScope(value)
                                showMoveScopeDialog = false
                            },
                        )
                        Text(
                            label,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.padding(start = 8.dp),
                        )
                    }
                }
                Text(
                    "选「仅本周/以后每周」后，拖动课程块将直接按该范围调整，不再询问。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            },
        )
    }

    if (showClearConfirm) {
        StickerDialog(
            onDismissRequest = { showClearConfirm = false },
            title = "清除当前课表",
            text = "将删除《${settings.timetableName.ifBlank { "我的课表" }}》的全部课程与排课（其他课表不受影响），此操作不可恢复。",
            confirmText = "清除",
            danger = true,
            onConfirm = {
                onClearData()
                showClearConfirm = false
            },
        )
    }

    if (showClearBgConfirm) {
        StickerDialog(
            onDismissRequest = { showClearBgConfirm = false },
            title = "清除背景图片",
            text = "将移除自定义背景图片，恢复默认纸色背景。",
            confirmText = "清除",
            danger = true,
            onConfirm = {
                showClearBgConfirm = false
                onClearBackground()
            },
        )
    }

    if (showWeekDialog) {
        var sel by rememberSaveable { mutableIntStateOf(settings.totalWeeks) }
        StickerDialog(
            onDismissRequest = { showWeekDialog = false },
            title = "学期总周数",
            confirmText = "确定",
            dismissText = "取消",
            onConfirm = {
                onSetTotalWeeks(sel)
                onShowSnackbar("学期周数已更新为 $sel 周")
                showWeekDialog = false
            },
            content = {
                Text(
                    "当前 ${sel} 周（课表按此生成周数）",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    (8..30).forEach { w ->
                        StickerChip(
                            label = "$w",
                            selected = sel == w,
                            onClick = { sel = w },
                        )
                    }
                }
            },
        )
    }

    // ---- 作息时间编辑已移至独立页面 SectionTimePage ----
}

/** 24 小时制时间格式化。 */
private fun fmt(h: Int, m: Int): String = "%02d:%02d".format(h, m)
