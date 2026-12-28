package com.buguake.timetable.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.buguake.timetable.data.EntryWithCourse

/** 待确认的调课请求：范围（以后每周/仅本周）由用户在弹窗中选择。 */
internal data class MoveReq(
    val entry: EntryWithCourse,
    val day: Int,
    val start: Int,
    val end: Int,
    val week: Int,
)

/**
 * 课表相关弹层状态：课程详情 / 编辑 / 新增 / 按日期调课 / 新建课表 / 导入预置目标。
 * 可保存的弹层开关走 listSaver，与原有 rememberSaveable 行为一致。
 */
@Stable
internal class TimetableUiState(
    initialShowAddCourse: Boolean = false,
    initialShowMoveCourse: Boolean = false,
    initialShowNewTimetableDialog: Boolean = false,
    initialImportSuggestedName: String = "",
    initialAddCoursePrefill: Pair<Int, Int>? = null,
) {
    var selectedEntry by mutableStateOf<EntryWithCourse?>(null)
    var editingEntry by mutableStateOf<EntryWithCourse?>(null)
    var showAddCourse by mutableStateOf(initialShowAddCourse)
    var addCoursePrefill by mutableStateOf(initialAddCoursePrefill)
    var showMoveCourse by mutableStateOf(initialShowMoveCourse)
    var pendingMove by mutableStateOf<MoveReq?>(null)
    var showNewTimetableDialog by mutableStateOf(initialShowNewTimetableDialog)
    /** 「新建课表 → 从教务网站导入」传入的预填名称；导入成功后再决定新建/覆盖。 */
    var importSuggestedName by mutableStateOf(initialImportSuggestedName)

    /** 打开新增课程弹层：先收起详情/编辑弹层，避免两个面板叠放；可预填网格落点。 */
    fun openAddCourse(day: Int? = null, section: Int? = null) {
        selectedEntry = null
        editingEntry = null
        addCoursePrefill = if (day != null && section != null) day to section else null
        showAddCourse = true
    }

    /** 快捷方式直达前收起所有课程弹层。 */
    fun dismissTransient() {
        selectedEntry = null
        editingEntry = null
        showAddCourse = false
        addCoursePrefill = null
        showMoveCourse = false
        pendingMove = null
        showNewTimetableDialog = false
    }

    companion object {
        val Saver = listSaver<TimetableUiState, Any>(
            save = {
                listOf(
                    it.showAddCourse,
                    it.showMoveCourse,
                    it.showNewTimetableDialog,
                    it.importSuggestedName,
                    it.addCoursePrefill?.first ?: 0,
                    it.addCoursePrefill?.second ?: 0,
                )
            },
            restore = { v ->
                val day = v[4] as Int
                val section = v[5] as Int
                TimetableUiState(
                    initialShowAddCourse = v[0] as Boolean,
                    initialShowMoveCourse = v[1] as Boolean,
                    initialShowNewTimetableDialog = v[2] as Boolean,
                    initialImportSuggestedName = v[3] as String,
                    initialAddCoursePrefill = if (day > 0) day to section else null,
                )
            },
        )
    }
}

@Composable
internal fun rememberTimetableUiState(): TimetableUiState =
    rememberSaveable(saver = TimetableUiState.Saver) { TimetableUiState() }
