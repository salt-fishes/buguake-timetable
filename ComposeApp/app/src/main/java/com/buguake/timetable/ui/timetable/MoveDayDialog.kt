package com.buguake.timetable.ui.timetable

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.buguake.timetable.data.WEEKDAY_SHORT_NAMES
import com.buguake.timetable.data.WeekCalculator
import com.buguake.timetable.ui.theme.StickerDialog
import com.buguake.timetable.ui.theme.stickerBorderColor
import com.buguake.timetable.ui.theme.stickerShadow
import com.buguake.timetable.ui.theme.stickerShadowColor
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private val DATE_FMT = DateTimeFormatter.ofPattern("M月d日")

/**
 * 按日期调课弹窗：选「被调日期 → 调到日期」（任意日期，可跨周），落点当天课程直接覆盖。
 * 按日期调课天然是一次性调整，无范围选项。
 */
@Composable
fun MoveDayDialog(
    semesterStart: LocalDate?,
    onConfirm: (fromWeek: Int, fromDay: Int, toWeek: Int, toDay: Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var fromDate by remember { mutableStateOf(LocalDate.now()) }
    var toDate by remember { mutableStateOf(LocalDate.now().plus(1, ChronoUnit.DAYS)) }
    var pickingFrom by remember { mutableStateOf(false) }
    var pickingTo by remember { mutableStateOf(false) }

    val fromWeek = WeekCalculator.currentWeek(semesterStart, fromDate)
    val toWeek = WeekCalculator.currentWeek(semesterStart, toDate)
    val fromDay = fromDate.dayOfWeek.value
    val toDay = toDate.dayOfWeek.value
    val sameSlot = fromWeek == toWeek && fromDay == toDay
    val outOfTerm = fromWeek < 1 || toWeek < 1

    StickerDialog(
        onDismissRequest = onDismiss,
        title = "按日期调课",
        confirmText = "确认调课",
        dismissText = "取消",
        confirmEnabled = !sameSlot && !outOfTerm,
        onConfirm = { onConfirm(fromWeek, fromDay, toWeek, toDay) },
        content = {
            DateSlot("原日期", fromDate, fromWeek) { pickingFrom = true }
            Spacer(Modifier.padding(top = 8.dp))
            DateSlot("目标日期", toDate, toWeek) { pickingTo = true }
            val hint = when {
                outOfTerm -> "日期在学期外，无法调课"
                sameSlot -> "原日期与目标日期相同"
                else -> "目标日期已有的课程会被直接覆盖。"
            }
            Text(
                hint,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(top = 10.dp),
            )
        },
    )

    if (pickingFrom) {
        DatePick(initial = fromDate, onPick = { fromDate = it; pickingFrom = false }, onDismiss = { pickingFrom = false })
    }
    if (pickingTo) {
        DatePick(initial = toDate, onPick = { toDate = it; pickingTo = false }, onDismiss = { pickingTo = false })
    }
}

@Composable
private fun DateSlot(label: String, date: LocalDate, week: Int, onPick: () -> Unit) {
    Text(
        label,
        style = MaterialTheme.typography.bodyMedium,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(top = 6.dp),
    )
    val slotShape = RoundedCornerShape(14.dp)
    Text(
        "${date.format(DATE_FMT)} ${WEEKDAY_SHORT_NAMES[date.dayOfWeek.value - 1]} · " +
            if (week < 1) "学期外" else "第 $week 周",
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp)
            .stickerShadow(slotShape, 2f, stickerShadowColor())
            .clip(slotShape)
            .background(MaterialTheme.colorScheme.surfaceContainerLowest)
            .border(
                1.5.dp,
                stickerBorderColor(),
                slotShape,
            )
            .clickable { onPick() }
            .padding(horizontal = 14.dp, vertical = 12.dp),
    )
}

@Composable
private fun DatePick(
    initial: LocalDate,
    onPick: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                state.selectedDateMillis?.let { ms ->
                    onPick(Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate())
                }
            }) { Text("确定") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("取消") } },
    ) {
        DatePicker(state = state)
    }
}
