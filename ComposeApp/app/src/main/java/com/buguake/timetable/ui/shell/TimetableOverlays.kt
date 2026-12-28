package com.buguake.timetable.ui.shell

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.buguake.timetable.data.ScheduleRepository
import com.buguake.timetable.data.ScheduleSettings
import com.buguake.timetable.data.SettingsRepository
import com.buguake.timetable.data.TimetableEntity
import com.buguake.timetable.data.AppRefresh
import com.buguake.timetable.ui.theme.Haptics
import com.buguake.timetable.ui.timetable.TimetableInfo
import com.buguake.timetable.ui.timetable.TimetableManagePage
import com.buguake.timetable.ui.timetable.WidgetBindPage
import com.buguake.timetable.ui.timetable.WidgetInstanceInfo
import com.buguake.timetable.widget.ScheduleWidgetCompactProvider
import com.buguake.timetable.widget.ScheduleWidgetMediumProvider
import com.buguake.timetable.widget.ScheduleWidgetProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 课表管理全屏覆盖页：切换 / 重命名 / 复制 / 改开学日与周数 / 删除 / 新建 / 从教务导入。
 */
@Composable
internal fun TimetableManageOverlay(
    state: AppShellState,
    uiState: TimetableUiState,
    settings: ScheduleSettings,
    timetableInfos: List<TimetableInfo>,
    settingsRepo: SettingsRepository,
    scheduleRepo: ScheduleRepository,
    showSnackbar: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    OverlayPage(
        visible = state.overlay == ShellOverlay.TimetableManage,
        onBack = { state.closeOverlay() },
    ) {
        TimetableManagePage(
            timetables = timetableInfos,
            activeId = settings.timetableId,
            onSwitch = { t ->
                settingsRepo.setActiveTimetable(t.id)
                AppRefresh.onDataChanged(context)
                Haptics.click(context)  // 切换课表触感
                showSnackbar("已切换到《${t.name}》")
            },
            onUpdate = { t ->
                scope.launch {
                    withContext(Dispatchers.IO) {
                        scheduleRepo.updateTimetable(t)
                    }
                    AppRefresh.onDataChanged(context)
                    Haptics.click(context)
                    showSnackbar("已保存")
                }
            },
            onEditSchedule = { t ->
                // 切到该课表后进入作息编辑（作息页编辑的是活动课表）
                settingsRepo.setActiveTimetable(t.id)
                AppRefresh.onDataChanged(context)
                state.openOverlay(ShellOverlay.SectionTimes)
                showSnackbar("已切换到《${t.name}》，请调整作息时间")
            },
            onCopy = { t ->
                scope.launch {
                    val result = runCatching {
                        withContext(Dispatchers.IO) {
                            scheduleRepo.copyTimetable(
                                t, "${t.name} 副本", t.startMillis, t.totalWeeks,
                            )
                        }
                    }
                    result.onSuccess {
                        AppRefresh.onDataChanged(context)
                        Haptics.click(context)  // 复制成功触感
                        showSnackbar("已复制为《${t.name} 副本》")
                    }.onFailure { e ->
                        showSnackbar("复制失败：${e.message ?: "未知错误"}")
                    }
                }
            },
            onDelete = { t ->
                scope.launch {
                    val result = runCatching {
                        withContext(Dispatchers.IO) {
                            scheduleRepo.deleteTimetable(t.id, settings.timetableId)
                        }
                    }
                    result.onSuccess {
                        AppRefresh.onDataChanged(context)
                        Haptics.heavy(context)  // 删除课表强反馈
                        showSnackbar("已删除《${t.name}》")
                    }.onFailure { e ->
                        showSnackbar(e.message ?: "删除失败")
                    }
                }
            },
            onCreate = {
                state.closeOverlay()
                uiState.showNewTimetableDialog = true
            },
            onImportFromWeb = {
                // 不预建课表：直接进导入流程，导入成功后再选择保存目标
                uiState.importSuggestedName = ""
                state.openOverlay(ShellOverlay.WebImport)
            },
            onBack = { state.closeOverlay() },
        )
    }
}

/**
 * 小组件绑定全屏覆盖页：枚举桌面上的小组件实例，每个实例选择展示哪张课表。
 */
@Composable
internal fun WidgetBindOverlay(
    state: AppShellState,
    settingsRepo: SettingsRepository,
    timetableInfos: List<TimetableInfo>,
) {
    val context = LocalContext.current
    // 绑定写入后自增，驱动实例与绑定关系重新读取
    var refresh by remember { mutableIntStateOf(0) }
    OverlayPage(
        visible = state.overlay == ShellOverlay.WidgetBind,
        onBack = { state.closeOverlay() },
    ) {
        val widgetInstances = remember(state.overlay, refresh) {
            queryWidgetInstances(context)
        }
        val bindings = remember(widgetInstances, refresh) {
            widgetInstances.associate { it.widgetId to settingsRepo.getWidgetTimetableId(it.widgetId) }
        }
        WidgetBindPage(
            widgets = widgetInstances,
            timetables = timetableInfos,
            bindings = bindings,
            onBind = { widgetId, ttId ->
                settingsRepo.setWidgetTimetableId(widgetId, ttId)
                refresh++
                AppRefresh.onDataChanged(context)
            },
            onBack = { state.closeOverlay() },
        )
    }
}

/** 枚举桌面上的不挂科课表小组件实例（4×2 / 3×2 / 2×2）。 */
private fun queryWidgetInstances(context: Context): List<WidgetInstanceInfo> {
    val mgr = android.appwidget.AppWidgetManager.getInstance(context)
    val large = android.content.ComponentName(context, ScheduleWidgetProvider::class.java)
    val medium = android.content.ComponentName(context, ScheduleWidgetMediumProvider::class.java)
    val compact = android.content.ComponentName(context, ScheduleWidgetCompactProvider::class.java)
    return mgr.getAppWidgetIds(large).map {
        WidgetInstanceInfo(it, compact = false, sizeLabel = "4×2 今明双栏")
    } + mgr.getAppWidgetIds(medium).map {
        WidgetInstanceInfo(it, compact = false, sizeLabel = "3×2 列表")
    } + mgr.getAppWidgetIds(compact).map {
        WidgetInstanceInfo(it, compact = true, sizeLabel = "2×2 紧凑")
    }
}
