package com.buguake.timetable.ui.timetable

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.buguake.timetable.data.EntryWithCourse
import com.buguake.timetable.data.WEEKDAY_SHORT_NAMES
import com.buguake.timetable.ui.theme.StickerBottomSheet
import com.buguake.timetable.ui.theme.StickerButton
import com.buguake.timetable.ui.theme.StickerButtonVariant
import com.buguake.timetable.ui.theme.StickerDialog
import com.buguake.timetable.ui.theme.StickerTextField


/** 编辑排课：课程名（全局）+ 本节的教师/地点；支持删除本条。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CourseEditSheet(
    entry: EntryWithCourse,
    saving: Boolean = false,
    onSave: (courseName: String, teacher: String, campus: String, building: String, room: String) -> Unit,
    onDelete: (EntryWithCourse) -> Unit,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable { mutableStateOf(entry.courseName) }
    var teacher by rememberSaveable { mutableStateOf(entry.teacher) }
    var campus by rememberSaveable { mutableStateOf(entry.campus) }
    var building by rememberSaveable { mutableStateOf(entry.building) }
    var room by rememberSaveable { mutableStateOf(entry.room) }
    var confirmDelete by rememberSaveable { mutableStateOf(false) }

    StickerBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                "编辑课程",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Text(
                "${WEEKDAY_SHORT_NAMES.getOrElse(entry.dayOfWeek - 1) { "" }} · ${entry.sectionRangeLabel} · 第 ${
                    com.buguake.timetable.data.TimeUtils.compressInts(entry.weeks)
                } 周",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            StickerTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = "课程名",
                modifier = Modifier.fillMaxWidth(),
            )
            StickerTextField(
                value = teacher,
                onValueChange = { teacher = it },
                placeholder = "教师",
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StickerTextField(
                    value = campus,
                    onValueChange = { campus = it },
                    placeholder = "校区",
                    modifier = Modifier.weight(1f),
                )
                StickerTextField(
                    value = building,
                    onValueChange = { building = it },
                    placeholder = "楼号",
                    modifier = Modifier.weight(1f),
                )
            }
            StickerTextField(
                value = room,
                onValueChange = { room = it },
                placeholder = "场地",
                modifier = Modifier.fillMaxWidth(),
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(top = 6.dp),
            ) {
                StickerButton(
                    text = "删除本节",
                    enabled = !saving,
                    onClick = { confirmDelete = true },
                    variant = StickerButtonVariant.Danger,
                )
                Spacer(Modifier.weight(1f))
                StickerButton(
                    text = if (saving) "保存中…" else "保存",
                    enabled = name.trim().isNotEmpty() && !saving,
                    onClick = {
                        if (name.trim().isNotEmpty() && !saving) {
                            onSave(name.trim(), teacher, campus, building, room)
                        }
                    },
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
            },
        )
    }
}
