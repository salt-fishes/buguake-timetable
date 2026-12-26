package com.buguake.timetable.ui.timetable

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.buguake.timetable.data.EntryWithCourse
import com.buguake.timetable.data.TimeUtils
import com.buguake.timetable.data.WEEKDAY_SHORT_NAMES
import com.buguake.timetable.ui.theme.StickerBadge
import com.buguake.timetable.ui.theme.StickerBottomSheet
import com.buguake.timetable.ui.theme.StickerButton
import com.buguake.timetable.ui.theme.StickerButtonVariant
import com.buguake.timetable.ui.theme.StickerDialog
import com.buguake.timetable.ui.theme.courseBlockColors
import com.buguake.timetable.ui.theme.stickerBorderColor


/** 课程详情：时间 / 地点 / 教师 / 学分（教师与学分只在详情展示，不上格子）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CourseDetailSheet(
    entry: EntryWithCourse,
    onEdit: (EntryWithCourse) -> Unit = {},
    onDelete: (EntryWithCourse) -> Unit = {},
    onDismiss: () -> Unit,
) {
    var confirmDelete by remember { mutableStateOf(false) }
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val (container, onContainer) = courseBlockColors(entry.colorIndex, dark)
    StickerBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(top = 4.dp, bottom = 28.dp),
        ) {
            // 头部：课程首字贴纸块 + 课程名 + 类型/学分徽章
            Row(verticalAlignment = Alignment.CenterVertically) {
                val tileShape = RoundedCornerShape(12.dp)
                Box(
                    Modifier
                        .size(46.dp)
                        .clip(tileShape)
                        .background(container)
                        .border(1.5.dp, stickerBorderColor(), tileShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        entry.courseName.take(1),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = onContainer,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        entry.courseName,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 4.dp),
                    ) {
                        if (entry.type.isNotBlank()) {
                            StickerBadge(entry.type)
                        }
                        if (entry.credit.isNotBlank()) {
                            StickerBadge(
                                text = "${entry.credit} 学分",
                                containerColor = container,
                                contentColor = onContainer,
                            )
                        }
                    }
                }
            }

            HorizontalDivider(
                Modifier.padding(vertical = 14.dp),
                color = MaterialTheme.colorScheme.outlineVariant,
            )

            // 信息块：纸色内底 + 墨线描边，标签列自适应不裁字
            Column(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .border(1.5.dp, stickerBorderColor(), RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
            ) {
                DetailRow("时间", timeLabel(entry))
                DetailRow("地点", entry.fullLocation.ifBlank { "—" })
                DetailRow("教师", entry.teacher.ifBlank { "—" })
                if (entry.remark.isNotBlank()) DetailRow("备注", entry.remark)
            }

            // 操作行：贴纸主按钮 + 危险操作
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 16.dp),
            ) {
                StickerButton(
                    text = "编辑",
                    onClick = { onEdit(entry); onDismiss() },
                    modifier = Modifier.weight(1f),
                )
                StickerButton(
                    text = "删除本节",
                    onClick = { confirmDelete = true },
                    variant = StickerButtonVariant.Danger,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }

    if (confirmDelete) {
        StickerDialog(
            onDismissRequest = { confirmDelete = false },
            title = "删除本节课程",
            text = "将删除《${entry.courseName}》这一条排课" +
                "（${WEEKDAY_SHORT_NAMES.getOrElse(entry.dayOfWeek - 1) { "" }} ${entry.sectionRangeLabel}），不可恢复。",
            confirmText = "删除",
            danger = true,
            onConfirm = {
                confirmDelete = false
                onDelete(entry)
                onDismiss()
            },
        )
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(Modifier.padding(vertical = 6.dp), verticalAlignment = Alignment.Top) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(48.dp).padding(top = 1.dp),
        )
        Text(value, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
    }
}

private fun timeLabel(e: EntryWithCourse): String {
    val day = WEEKDAY_SHORT_NAMES.getOrElse(e.dayOfWeek - 1) { "" }
    return buildString {
        append(day).append(" · ").append(e.sectionRangeLabel)
        val w = TimeUtils.compressInts(e.weeks)
        if (w.isNotBlank()) append(" · 第 $w 周")
    }
}
