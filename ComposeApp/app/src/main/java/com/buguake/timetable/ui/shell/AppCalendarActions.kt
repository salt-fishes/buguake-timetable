package com.buguake.timetable.ui.shell

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.buguake.timetable.data.CalendarExport
import com.buguake.timetable.data.CalendarSync
import com.buguake.timetable.data.EntryWithCourse
import com.buguake.timetable.data.ScheduleSettings
import com.buguake.timetable.ui.theme.Haptics
import com.buguake.timetable.ui.theme.StickerDialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId

/** 系统日历同步 / 清空 / .ics 导出动作 + 清空确认弹窗宿主。 */
@Stable
internal class CalendarActions(
    val exportIcs: () -> Unit,
    val syncCalendar: () -> Unit,
    val requestClearCalendar: () -> Unit,
    val dialogHost: @Composable () -> Unit,
)

/**
 * 日历与导出：系统日历同步课程 / 清空已同步课程（共用一次日历权限申请）以及 .ics 导出。
 */
@Composable
internal fun rememberCalendarActions(
    settings: ScheduleSettings,
    entries: List<EntryWithCourse>,
    showSnackbar: (String) -> Unit,
): CalendarActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // ---- 导出到系统日历（.ics）：SAF 选保存位置后写入，零权限 ----
    var pendingIcsExport by remember { mutableStateOf<String?>(null) }
    val icsSaver = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/calendar")
    ) { uri ->
        if (uri != null) {
            val content = pendingIcsExport
            pendingIcsExport = null
            if (content != null) {
                scope.launch {
                    val result = runCatching {
                        withContext(Dispatchers.IO) {
                            context.contentResolver.openOutputStream(uri)?.use { out ->
                                out.write(content.toByteArray(Charsets.UTF_8))
                            } ?: throw IllegalStateException("无法写入文件")
                        }
                    }
                    result.onSuccess { showSnackbar("已导出：可导入到系统日历或日历应用") }
                        .onFailure { e ->
                            showSnackbar("导出失败：${e.message ?: "未知错误"}")
                        }
                }
            }
        } else {
            pendingIcsExport = null
        }
    }
    val doExportIcs: () -> Unit = {
        val start = settings.semesterStart.takeIf { it > 0L }
            ?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() }
        if (start == null) {
            showSnackbar("请先设置开学时间")
        } else {
            val ics = CalendarExport.buildIcs(
                entries = entries,
                sectionTimes = settings.sectionTimes,
                semesterStart = start,
                opts = CalendarExport.Options(
                    timetableId = settings.timetableId,
                    timetableName = settings.timetableName,
                    totalWeeks = settings.totalWeeks,
                    remindMinutesBefore = if (settings.remindEnabled) settings.remindMinutesBefore else 0,
                ),
                sectionTimesForDate = { date -> settings.sectionTimesOn(date) },
            )
            pendingIcsExport = ics
            icsSaver.launch("课表_${settings.timetableName.ifBlank { "我的课表" }}.ics")
        }
    }

    // ---- 系统日历：同步课程 / 清空已同步课程（共用一次日历权限申请） ----
    var calendarAction by remember { mutableStateOf<String?>(null) }
    var showClearCalendarConfirm by remember { mutableStateOf(false) }

    fun runCalendarSync() {
        scope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val start = settings.semesterStart.takeIf { it > 0L }
                        ?.let {
                            Instant.ofEpochMilli(it)
                                .atZone(ZoneId.systemDefault()).toLocalDate()
                        }
                        ?: throw IllegalStateException("请先在上方设置开学时间")
                    val specs = CalendarSync.buildEventSpecs(
                        entries = entries,
                        sectionTimes = settings.sectionTimes,
                        semesterStart = start,
                        totalWeeks = settings.totalWeeks,
                        sectionTimesForDate = { date -> settings.sectionTimesOn(date) },
                    )
                    CalendarSync.sync(
                        context.contentResolver,
                        specs,
                        if (settings.remindEnabled) settings.remindMinutesBefore else 0,
                    )
                }
            }
            result.onSuccess { n ->
                Haptics.click(context)  // 同步完成确认触感
                showSnackbar("已把 $n 节课程写入系统日历「不挂科课表」")
            }.onFailure { e ->
                showSnackbar("同步失败：${e.message ?: "未知错误"}")
            }
        }
    }

    fun runCalendarClear() {
        scope.launch {
            val removed = runCatching {
                withContext(Dispatchers.IO) {
                    CalendarSync.clearSyncedEvents(context.contentResolver)
                }
            }
            removed.onSuccess { n ->
                Haptics.click(context)  // 清空完成确认触感
                showSnackbar(if (n > 0) "已从系统日历移除 $n 节课程" else "系统日历里没有可清理的课程")
            }.onFailure { e ->
                showSnackbar("清理失败：${e.message ?: "未知错误"}")
            }
        }
    }

    val calendarPerms = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[android.Manifest.permission.WRITE_CALENDAR] == true &&
            grants[android.Manifest.permission.READ_CALENDAR] == true
        when (calendarAction) {
            "sync" -> if (granted) runCalendarSync()
            else showSnackbar("需要「日历」权限才能同步，请在弹窗或系统设置中允许")
            "clear" -> if (granted) runCalendarClear()
            else showSnackbar("需要「日历」权限才能清理，请在弹窗或系统设置中允许")
        }
        calendarAction = null
    }
    fun requestCalendarPermission(action: String) {
        calendarAction = action
        calendarPerms.launch(
            arrayOf(
                android.Manifest.permission.READ_CALENDAR,
                android.Manifest.permission.WRITE_CALENDAR,
            )
        )
    }
    val doSyncCalendar: () -> Unit = {
        if (settings.semesterStart <= 0L) {
            showSnackbar("请先设置开学时间")
        } else {
            requestCalendarPermission("sync")
        }
    }

    return CalendarActions(
        exportIcs = doExportIcs,
        syncCalendar = doSyncCalendar,
        requestClearCalendar = { showClearCalendarConfirm = true },
        dialogHost = {
            if (showClearCalendarConfirm) {
                StickerDialog(
                    onDismissRequest = { showClearCalendarConfirm = false },
                    title = "清空系统日历中的课程",
                    text = "将删除系统日历「不挂科课表」里本应用写入的全部课程事件，不会影响你的其他日历与日程。",
                    confirmText = "清空",
                    danger = true,
                    onConfirm = {
                        showClearCalendarConfirm = false
                        requestCalendarPermission("clear")
                    },
                )
            }
        },
    )
}
