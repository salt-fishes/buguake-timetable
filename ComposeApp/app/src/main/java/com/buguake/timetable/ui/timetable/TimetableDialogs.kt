package com.buguake.timetable.ui.timetable

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.buguake.timetable.ui.theme.SketchAdd
import com.buguake.timetable.ui.theme.SketchMinus
import com.buguake.timetable.ui.theme.StickerChip
import com.buguake.timetable.ui.theme.StickerDialog
import com.buguake.timetable.ui.theme.StickerTextField
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Date
import java.util.Locale
private val DATE_FMT = SimpleDateFormat("yyyy-MM-dd", Locale.getDefault())

internal fun fmtDate(millis: Long): String =
    if (millis == 0L) "未设置" else DATE_FMT.format(Date(millis))

/** 日期行：显示 + 点「修改」弹系统日期选择器（与「我的 → 学期」一致，避免手输 ISO 文本出错）。 */
@Composable
internal fun DateField(label: String, millis: Long, onChange: (Long) -> Unit) {
    var showPicker by rememberSaveable { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(fmtDate(millis), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        TextButton(onClick = { showPicker = true }) { Text("修改") }
    }
    if (showPicker) {
        val currentDate = if (millis == 0L) null else {
            Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
        }
        val state = rememberDatePickerState(
            initialSelectedDateMillis = currentDate
                ?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli(),
        )
        DatePickerDialog(
            onDismissRequest = { showPicker = false },
            confirmButton = {
                TextButton(
                    enabled = state.selectedDateMillis != null,
                    onClick = {
                        state.selectedDateMillis?.let { ms ->
                            val picked = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
                            onChange(
                                picked.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
                            )
                        }
                        showPicker = false
                    },
                ) { Text("确定") }
            },
            dismissButton = { TextButton(onClick = { showPicker = false }) { Text("取消") } },
        ) {
            DatePicker(state = state)
        }
    }
}

/** 节数 +/- 行。 */
@Composable
internal fun WeeksRow(weeks: Int, onChange: (Int) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("总周数", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        IconButton(onClick = { onChange((weeks - 1).coerceIn(8, 30)) }) {
            Icon(SketchMinus, contentDescription = "减少一周")
        }
        com.buguake.timetable.ui.theme.RollingNumber(
            value = weeks,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Bold,
        )
        IconButton(onClick = { onChange((weeks + 1).coerceIn(8, 30)) }) {
            Icon(SketchAdd, contentDescription = "增加一周")
        }
    }
}

/**
 * 新建课表对话框：选择复制来源，课表名可现在填或留空
 * （留空时用"未命名"，之后可改）。导入流程见「我的」页教务网页导入入口。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NewTimetableDialog(
    timetables: List<TimetableInfo>,
    onConfirm: (name: String, copyFromId: Long?) -> Unit,
    onDismiss: () -> Unit,
    /** 选定「从教务网站导入」并确认：已按名字建好空白课表，调用方据此进入教务网页导入流程。 */
    onImportFromWeb: (name: String) -> Unit = {},
) {
    var name by rememberSaveable { mutableStateOf("") }
    // null = 空白课表；>0 = 复制现有课表 id
    var copyFrom by rememberSaveable { mutableStateOf(0L) }
    // 来源除「空白 / 复制现有」外，还有「从教务网站导入」直接进导入流程
    var fromWeb by rememberSaveable { mutableStateOf(false) }

    StickerDialog(
        onDismissRequest = onDismiss,
        title = "新建课表",
        confirmText = if (fromWeb) "创建并导入" else "创建",
        dismissText = "取消",
        onConfirm = {
            if (fromWeb) {
                onImportFromWeb(name.trim())
            } else {
                onConfirm(name.trim(), copyFrom.takeIf { it != 0L })
            }
        },
        content = {
            StickerTextField(
                value = name,
                onValueChange = { name = it },
                placeholder = "课表名（可留空，稍后设置）",
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(12.dp))
            Text("课程来源", style = MaterialTheme.typography.labelLarge)
            Spacer(Modifier.height(4.dp))
            // 自动换行：课表多时不会被挤出屏幕
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                StickerChip(
                    label = "空白课表",
                    selected = !fromWeb && copyFrom == 0L,
                    onClick = { fromWeb = false; copyFrom = 0L },
                )
                StickerChip(
                    label = "从教务网站导入",
                    selected = fromWeb,
                    onClick = { fromWeb = true; copyFrom = 0L },
                )
                timetables.forEach { info ->
                    StickerChip(
                        label = "复制《${info.timetable.name}》",
                        selected = !fromWeb && copyFrom == info.timetable.id,
                        onClick = { fromWeb = false; copyFrom = info.timetable.id },
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                when {
                    fromWeb -> "建好课表后直接进入教务网页导入：选学校 → 登录教务 → 一键拉取课程"
                    copyFrom == 0L -> "创建空课表，之后通过教务网页导入填充课程"
                    else -> "复制该课表全部课程（周次重置为整学期），之后可修改"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
    )
}
