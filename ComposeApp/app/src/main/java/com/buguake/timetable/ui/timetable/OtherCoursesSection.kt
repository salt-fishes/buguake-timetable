package com.buguake.timetable.ui.timetable

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.buguake.timetable.data.OtherCourseEntity
import com.buguake.timetable.ui.theme.courseBlockColors
import com.buguake.timetable.ui.theme.stickerBorderColor
import com.buguake.timetable.ui.theme.stickerShadow
import com.buguake.timetable.ui.theme.stickerShadowColor

/**
 * 课表网格下方的「其他课程」卡片：展示无固定星期/节次的实践课、课程设计等。
 * 多门课程逐行排列（每门课单独一行），不横向滚动，避免长教师名/多门课被截断。
 */
@Composable
internal fun OtherCoursesSection(
    courses: List<OtherCourseEntity>,
    onCourseClick: (OtherCourseEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (courses.isEmpty()) return
    val shape = RoundedCornerShape(10.dp)
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val (container, onContainer) = courseBlockColors(0, dark)
    Row(
        modifier = modifier.fillMaxWidth().padding(top = 10.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "其他\n课程",
            modifier = Modifier.width(AXIS_WIDTH),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            lineHeight = 15.sp,
        )
        Box(
            modifier = Modifier
                .weight(1f)
                .padding(end = 12.dp)
                .stickerShadow(shape, offsetDp = 1.5f, inkColor = stickerShadowColor())
                .clip(shape)
                .background(container)
                .border(1.5.dp, stickerBorderColor(), shape),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(
                    PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                courses.forEach { course ->
                    val teachers = course.teacher
                        .split(',', '，', '、', ';', '；')
                        .map { it.trim() }
                        .filter { it.isNotEmpty() }
                    val teacherLabel = when {
                        teachers.isEmpty() -> ""
                        teachers.size == 1 -> teachers[0]
                        else -> "${teachers[0]} 等${teachers.size}人"
                    }
                    val label = buildString {
                        append(course.name)
                        if (teacherLabel.isNotBlank()) append(" ").append(teacherLabel)
                    }
                    Text(
                        text = label,
                        color = onContainer,
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(6.dp))
                            .clickable { onCourseClick(course) }
                            .padding(horizontal = 2.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}
