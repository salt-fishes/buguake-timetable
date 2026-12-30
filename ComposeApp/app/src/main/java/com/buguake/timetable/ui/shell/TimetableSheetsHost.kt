package com.buguake.timetable.ui.shell

import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.buguake.timetable.data.EntryWithCourse
import com.buguake.timetable.data.ScheduleRepository
import com.buguake.timetable.data.ScheduleSettings
import com.buguake.timetable.data.SettingsRepository
import com.buguake.timetable.data.WEEKDAY_SHORT_NAMES
import com.buguake.timetable.data.AppRefresh
import com.buguake.timetable.ui.theme.Haptics
import com.buguake.timetable.ui.theme.StickerChip
import com.buguake.timetable.ui.theme.StickerDialog
import com.buguake.timetable.ui.timetable.AddCourseSheet
import com.buguake.timetable.ui.timetable.CourseDetailSheet
import com.buguake.timetable.ui.timetable.CourseEditSheet
import com.buguake.timetable.ui.timetable.MoveDayDialog
import com.buguake.timetable.ui.timetable.NewTimetableDialog
import com.buguake.timetable.ui.timetable.TimetableInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 课表相关弹层宿主：课程详情 / 编辑 / 新增、按日期调课、拖动调课范围确认、新建课表。
 *
 * 始终由 AppRoot 常驻组合：拖动调课的「设置里固定范围则直接执行」监听在页面切换期间也不会中断。
 */
@Composable
internal fun TimetableSheetsHost(
    uiState: TimetableUiState,
    settings: ScheduleSettings,
    entries: List<EntryWithCourse>,
    timetableInfos: List<TimetableInfo>,
    settingsRepo: SettingsRepository,
    scheduleRepo: ScheduleRepository,
    showSnackbar: (String) -> Unit,
    onOpenWebImport: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // 保存/删除期间禁用按钮：等落库成功后再关闭弹层，失败保留用户输入
    var addSaving by remember { mutableStateOf(false) }
    var editSaving by remember { mutableStateOf(false) }
    LaunchedEffect(uiState.editingEntry?.entryId) { editSaving = false }
    LaunchedEffect(uiState.showAddCourse) { if (uiState.showAddCourse) addSaving = false }

    // ---- 按日期调课弹窗：选「被调日期 → 调到日期」，落点直接覆盖（无独立页面） ----
    if (uiState.showMoveCourse) {
        MoveDayDialog(
            semesterStart = settings.semesterStartDate,
            onConfirm = { fromWeek, fromDay, toWeek, toDay ->
                uiState.showMoveCourse = false
                scope.launch {
                    runCatching {
                        withContext(Dispatchers.IO) {
                            scheduleRepo.moveDayBetweenWeeks(
                                settings.timetableId, fromWeek, fromDay, toWeek, toDay,
                            )
                        }
                    }.onSuccess {
                        AppRefresh.onDataChanged(context)
                        Haptics.heavy(context)
                        showSnackbar("调课完成：第 $fromWeek 周周$fromDay → 第 $toWeek 周周$toDay，落点已覆盖")
                    }.onFailure {
                        showSnackbar("调课失败：${it.message ?: "未知错误"}")
                    }
                }
            },
            onDismiss = { uiState.showMoveCourse = false },
        )
    }

    // ---- 新建课表弹窗：名字可留空稍后设置；选空白/复制现有/直接从教务网站导入 ----
    val confirmNewTimetable: (String, Long?) -> Unit = { name, copyFrom ->
        uiState.showNewTimetableDialog = false
        // copyFrom == null 是「空白课表」来源，必须真的建表
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    if (copyFrom != null) {
                        // 复制现有课表：结构原样复制，沿用源课表的开学日与周数
                        val src = scheduleRepo.getTimetable(copyFrom)
                            ?: throw IllegalStateException("源课表不存在")
                        scheduleRepo.copyTimetable(
                            src, name.ifBlank { "未命名" }, src.startMillis, src.totalWeeks,
                        )
                    } else {
                        // 空白课表：用全局学期设置作为开学日与周数
                        scheduleRepo.createTimetable(
                            name.ifBlank { "未命名" },
                            settings.semesterStart,
                            settings.totalWeeks,
                        )
                    }
                }
            }
            result.onSuccess { id ->
                settingsRepo.setActiveTimetable(id)
                AppRefresh.onDataChanged(context)
                showSnackbar("已创建《${name.ifBlank { "未命名" }}》")
            }.onFailure { e ->
                showSnackbar("创建失败：${e.message ?: "未知错误"}")
            }
        }
    }

    // 新建课表 → 从教务网站导入：不预先建空表；把名称带入导入流程，导入成功后默认新建该课表
    val startWebImportWithNewTimetable: (String) -> Unit = { name ->
        uiState.showNewTimetableDialog = false
        uiState.importSuggestedName = name.trim()
        onOpenWebImport()
    }

    if (uiState.showNewTimetableDialog) {
        NewTimetableDialog(
            timetables = timetableInfos,
            onConfirm = confirmNewTimetable,
            onDismiss = { uiState.showNewTimetableDialog = false },
            onImportFromWeb = startWebImportWithNewTimetable,
        )
    }

    // 执行调课（固定范围与弹窗确认共用）：thisWeekOnly=true 仅本周，false 以后每周
    val performMove: suspend (MoveReq, Boolean) -> Unit = { m, thisWeekOnly ->
        runCatching {
            withContext(Dispatchers.IO) {
                scheduleRepo.moveEntryScoped(
                    m.entry.entryId, m.day, m.start, m.end, m.week, thisWeekOnly,
                )
            }
        }.onSuccess {
            AppRefresh.onDataChanged(context)
            Haptics.heavy(context)
            showSnackbar(
                if (thisWeekOnly) "已调整（仅第 ${m.week} 周）：${WEEKDAY_SHORT_NAMES[m.day - 1]} 第 ${m.start}-${m.end} 节"
                else "已调整（以后每周）：${WEEKDAY_SHORT_NAMES[m.day - 1]} 第 ${m.start}-${m.end} 节"
            )
        }.onFailure {
            // 协程被取消（如界面重组）不算调课失败，不打扰用户
            if (it !is kotlinx.coroutines.CancellationException) {
                showSnackbar("调整失败：${it.message ?: "未知错误"}")
            }
        }
    }

    // ---- 调课范围确认：以后每周 / 仅本周 ----
    // 设置里固定了范围时直接执行，不再每次弹窗询问（ask = 每次问）。
    // 用 Unit key + snapshotFlow 监听：effect 内部要清空 pendingMove，
    // 若把 pendingMove 当 key，置空时会重启 effect、取消正在执行的调课协程
    val currentMoveScope by rememberUpdatedState(settings.moveScope)
    LaunchedEffect(Unit) {
        snapshotFlow { uiState.pendingMove }.collect { m ->
            if (m != null && currentMoveScope != SettingsRepository.MOVE_SCOPE_ASK) {
                uiState.pendingMove = null
                performMove(m, currentMoveScope == SettingsRepository.MOVE_SCOPE_THIS_WEEK)
            }
        }
    }
    uiState.pendingMove?.let { m ->
        // 0 = 未选（必须明确选择）；true = 仅本周；false = 以后每周
        var scopeChoice by remember(m.entry.entryId, m.day, m.start, m.end, m.week) {
            mutableStateOf<Boolean?>(null)
        }
        StickerDialog(
            onDismissRequest = { uiState.pendingMove = null },
            title = "调整课程",
            text = "把《${m.entry.courseName}》移到${WEEKDAY_SHORT_NAMES[m.day - 1]} 第 ${m.start}-${m.end} 节。",
            confirmText = "确认调课",
            dismissText = "取消",
            confirmEnabled = scopeChoice != null,
            onConfirm = {
                scopeChoice?.let { thisWeekOnly ->
                    uiState.pendingMove = null
                    scope.launch { performMove(m, thisWeekOnly) }
                }
            },
            content = {
                Text(
                    "调整范围",
                    style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                    color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    StickerChip(
                        label = "仅本周",
                        selected = scopeChoice == true,
                        onClick = { scopeChoice = true },
                    )
                    StickerChip(
                        label = "以后每周",
                        selected = scopeChoice == false,
                        onClick = { scopeChoice = false },
                    )
                }
            },
        )
    }

    // ---- 课程详情弹层 ----
    uiState.selectedEntry?.let { e ->
        CourseDetailSheet(
            entry = e,
            onEdit = { uiState.editingEntry = it },
            onDelete = { entry ->
                scope.launch {
                    runCatching {
                        withContext(Dispatchers.IO) {
                            scheduleRepo.deleteEntry(entry.entryId)
                        }
                    }.onSuccess {
                        uiState.selectedEntry = null
                        AppRefresh.onDataChanged(context)
                        Haptics.heavy(context)  // 删除课程强反馈
                        showSnackbar("已删除本节")
                    }.onFailure { err ->
                        if (err is kotlinx.coroutines.CancellationException) throw err
                        showSnackbar("删除失败：${err.message ?: "未知错误"}")
                    }
                }
            },
            onDismiss = { uiState.selectedEntry = null },
        )
    }

    // ---- 课程编辑弹层 ----
    uiState.editingEntry?.let { e ->
        CourseEditSheet(
            entry = e,
            saving = editSaving,
            onSave = { name, teacher, campus, building, room ->
                if (!editSaving) {
                    editSaving = true
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) {
                                if (name != e.courseName) scheduleRepo.renameCourse(e.courseId, name)
                                scheduleRepo.updateEntryInfo(e.entryId, teacher, campus, building, room)
                            }
                        }.onSuccess {
                            editSaving = false
                            uiState.editingEntry = null
                            AppRefresh.onDataChanged(context)
                            Haptics.click(context)  // 保存成功触感
                            showSnackbar("已保存")
                        }.onFailure { err ->
                            editSaving = false
                            if (err is kotlinx.coroutines.CancellationException) throw err
                            showSnackbar("保存失败：${err.message ?: "未知错误"}")
                        }
                    }
                }
            },
            onDelete = { entry ->
                if (!editSaving) {
                    editSaving = true
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) {
                                scheduleRepo.deleteEntry(entry.entryId)
                            }
                        }.onSuccess {
                            editSaving = false
                            uiState.editingEntry = null
                            uiState.selectedEntry = null
                            AppRefresh.onDataChanged(context)
                            Haptics.heavy(context)  // 删除课程强反馈
                            showSnackbar("已删除本节")
                        }.onFailure { err ->
                            editSaving = false
                            if (err is kotlinx.coroutines.CancellationException) throw err
                            showSnackbar("删除失败：${err.message ?: "未知错误"}")
                        }
                    }
                }
            },
            onDismiss = { if (!editSaving) uiState.editingEntry = null },
        )
    }

    // ---- 新增课程弹窗 ----
    if (uiState.showAddCourse) {
        // 周次上限用设置的总周数；默认选中识别到的最长周（不超过总周数）
        val maxWeek = (entries.maxOfOrNull { e -> e.weeks.maxOrNull() ?: 0 } ?: 0)
            .coerceIn(1, settings.totalWeeks)
        AddCourseSheet(
            maxWeek = maxWeek,
            totalWeeks = settings.totalWeeks,
            sectionsPerDay = settings.sectionsPerDay,
            prefillDay = uiState.addCoursePrefill?.first,
            prefillSection = uiState.addCoursePrefill?.second,
            saving = addSaving,
            onSave = { name, teacher, campus, building, room, day, s, e, weeks ->
                if (!addSaving) {
                    addSaving = true
                    scope.launch {
                        runCatching {
                            withContext(Dispatchers.IO) {
                                scheduleRepo.addEntry(
                                    settings.timetableId,
                                    name, teacher,
                                    campus = campus, building = building, room = room,
                                    day, s, e, weeks,
                                )
                            }
                        }.onSuccess {
                            addSaving = false
                            uiState.showAddCourse = false
                            uiState.addCoursePrefill = null
                            AppRefresh.onDataChanged(context)
                            Haptics.click(context)  // 添加成功触感
                            showSnackbar("已添加：$name")
                        }.onFailure { err ->
                            addSaving = false
                            if (err is kotlinx.coroutines.CancellationException) throw err
                            showSnackbar("添加失败：${err.message ?: "未知错误"}")
                        }
                    }
                }
            },
            onDismiss = {
                if (!addSaving) {
                    uiState.showAddCourse = false
                    uiState.addCoursePrefill = null
                }
            },
        )
    }
}
