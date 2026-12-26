package com.buguake.timetable.campus.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.buguake.timetable.campus.exam.CampusExam
import com.buguake.timetable.data.EntryWithCourse
import com.buguake.timetable.ui.theme.StickerDialog
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/** 考试详情（点击网格中的块；首页课表合并展示的考试块也复用）。 */
@Composable
internal fun ExamDetailDialog(e: CampusExam, onDismiss: () -> Unit) {
    StickerDialog(
        onDismissRequest = onDismiss,
        title = e.courseName,
        confirmText = "关闭",
        dismissText = null,
        onConfirm = onDismiss,
        content = {
            DetailRow("考试", e.examName)
            DetailRow("时间", examDateText(e) + " " + examTimeText(e))
            DetailRow("考场", listOf(e.campus, e.location).filter { it.isNotBlank() }.joinToString(" "))
            DetailRow("座位", if (e.seat.isNotBlank()) "${e.seat} 号" else "")
            DetailRow("方式", e.method)
            DetailRow("教师", e.teacher)
            DetailRow("学分", e.credit)
            DetailRow("学期", e.termText)
        },
    )
}

@Composable
private fun DetailRow(label: String, value: String) {
    if (value.isBlank()) return
    Row(Modifier.fillMaxWidth().padding(vertical = 3.dp)) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(52.dp),
        )
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

/** 考试 → 课表条目：自定义时间段 + 只属于该周，其余交给课表自己的映射逻辑。
 *  id 用负数（首页课表合并展示时借此与真实课程条目区分，避免与数据库自增 id 冲突）。
 *  块内副标题不显示教师，改为「学分 · 座位号」+ 换行的地点（完整信息看详情弹窗/列表）。 */
internal fun CampusExam.toTimetableEntry(week: Int, id: Long): EntryWithCourse {
    val start = LocalDateTime.ofInstant(Instant.ofEpochMilli(startAt), ZONE_EXAM)
    val end = LocalDateTime.ofInstant(Instant.ofEpochMilli(endAt), ZONE_EXAM)
    fun hm(t: LocalDateTime) = "%02d:%02d".format(t.hour, t.minute)
    val seatLine = listOfNotNull(
        credit.takeIf { it.isNotBlank() }?.let { "$it 学分" },
        seat.takeIf { it.isNotBlank() }?.let { "$it 号" },
    ).joinToString(" · ")
    return EntryWithCourse(
        entryId = id,
        courseId = id,
        courseName = courseName,
        type = "",
        credit = credit,
        colorIndex = abs((courseCode + timeText).hashCode()) % 10,  // 10 组课程粉彩色板
        dayOfWeek = start.dayOfWeek.value,
        startSection = null,
        endSection = null,
        weeksCsv = week.toString(),
        campus = "",
        building = "",
        room = "",
        // 地点放在 teacher 文本里用换行与座位号分行（块内地点行取 room 字段，这里置空）
        teacher = listOf(seatLine, location).filter { it.isNotBlank() }.joinToString("\n"),
        isCustomTime = true,
        customStartTime = hm(start),
        customEndTime = hm(end),
        remark = "",
    )
}

internal fun dateOf(e: CampusExam): LocalDate =
    LocalDate.ofInstant(Instant.ofEpochMilli(e.startAt), ZONE_EXAM)

/** 某天属于第几周（以第一周周一为基准，容忍开学日不是周一）。 */
internal fun weekIndex(date: LocalDate, semesterStart: LocalDate): Int {
    val startMonday = semesterStart.with(DayOfWeek.MONDAY)
    val days = ChronoUnit.DAYS.between(startMonday, date.with(DayOfWeek.MONDAY))
    return (days / 7).toInt() + 1
}
