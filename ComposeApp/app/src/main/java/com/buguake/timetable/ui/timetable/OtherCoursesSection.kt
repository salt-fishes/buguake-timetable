package com.buguake.timetable.ui.timetable

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.buguake.timetable.data.OtherCourseEntity
import com.buguake.timetable.data.OtherCourseSchedule
import com.buguake.timetable.ui.theme.SketchChevronRight
import com.buguake.timetable.ui.theme.SketchList
import com.buguake.timetable.ui.theme.StickerCard
import com.buguake.timetable.ui.theme.StickerDialog
import com.buguake.timetable.ui.theme.StickerIconTile
import com.buguake.timetable.ui.theme.stickerCardColor

/**
 * 课表网格下方的「其他课程」区域：展示无固定星期/节次的实践课、课程设计等。
 * 每门课程独立成卡，使用应用统一的贴纸卡片语言；当前周不在课程周次内时由调用方过滤。
 */
@Composable
internal fun OtherCoursesSection(
    courses: List<OtherCourseEntity>,
    onCourseClick: (OtherCourseEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (courses.isEmpty()) return
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(top = 4.dp, bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "其他课程",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
            Spacer(Modifier.width(6.dp))
            Text(
                "${courses.size} 门",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        courses.forEach { course ->
            OtherCourseCard(course = course, onClick = { onCourseClick(course) })
        }
    }
}

/** 单门其他课程卡片：独立卡片 + 图标 + 课程名 + 教师/周次。 */
@Composable
private fun OtherCourseCard(course: OtherCourseEntity, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val weekText = OtherCourseSchedule.displayWeekText(course.weeksCsv, course.weekDesc)
    val meta = listOf(course.teacher.trim(), weekText.trim())
        .filter { it.isNotBlank() }
        .joinToString(" · ")
    StickerCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        containerColor = stickerCardColor(),
        shadowOffset = 2.dp,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StickerIconTile(
                icon = SketchList,
                containerColor = cs.secondaryContainer,
                contentColor = cs.onSecondaryContainer,
                size = 40.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = course.name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = meta.ifBlank { "无固定星期与节次" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = cs.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                SketchChevronRight,
                contentDescription = null,
                tint = cs.onSurfaceVariant,
            )
        }
    }
}

/** 其他课程详情：与卡片一致的贴纸弹窗，展示教师与周次。 */
@Composable
internal fun OtherCourseDetailDialog(course: OtherCourseEntity, onDismiss: () -> Unit) {
    val weekText = OtherCourseSchedule.displayWeekText(course.weeksCsv, course.weekDesc)
    StickerDialog(
        onDismissRequest = onDismiss,
        title = course.name,
        confirmText = "知道了",
        dismissText = null,
        onConfirm = onDismiss,
        content = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (course.teacher.isNotBlank()) {
                    OtherCourseDetailRow("教师", course.teacher)
                }
                if (weekText.isNotBlank()) {
                    OtherCourseDetailRow("周次", weekText)
                }
                if (course.teacher.isBlank() && weekText.isBlank()) {
                    Text(
                        "无固定星期与节次",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        },
    )
}

@Composable
private fun OtherCourseDetailRow(label: String, value: String) {
    Row(verticalAlignment = Alignment.Top, modifier = Modifier.fillMaxWidth()) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(48.dp),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}
