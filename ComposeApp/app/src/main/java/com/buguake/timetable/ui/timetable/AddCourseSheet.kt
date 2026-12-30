package com.buguake.timetable.ui.timetable

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.buguake.timetable.ui.theme.AppMotion
import com.buguake.timetable.ui.theme.StaggerIn
import com.buguake.timetable.ui.theme.StickerBottomSheet
import com.buguake.timetable.ui.theme.StickerButton
import com.buguake.timetable.ui.theme.StickerButtonVariant
import com.buguake.timetable.ui.theme.StickerChip
import com.buguake.timetable.ui.theme.StickerTextField
import kotlinx.coroutines.delay
import java.time.LocalDate

/** 新增排课：课程名 / 教师 / 地点 / 星期 / 节次 / 自定义周次。
 *  @param maxWeek 已识别课表的最长周（默认选中 1..maxWeek；0 表示无课表，默认 1-17）
 *  @param totalWeeks 当前学期总周数（周次选择范围）
 *  @param sectionsPerDay 一日节数（节次下拉上限）
 *  @param prefillDay / prefillSection 长按网格空白处的预填落点（星期 / 起始节） */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddCourseSheet(
    maxWeek: Int = 17,
    totalWeeks: Int = 17,
    sectionsPerDay: Int = 12,
    prefillDay: Int? = null,
    prefillSection: Int? = null,
    saving: Boolean = false,
    onSave: (
        name: String, teacher: String, campus: String, building: String, room: String,
        dayOfWeek: Int, startSection: Int?, endSection: Int?, weeks: List<Int>,
    ) -> Unit,
    onDismiss: () -> Unit,
) {
    val maxSection = sectionsPerDay.coerceIn(1, 16)
    val allWeeksRange = 1..totalWeeks.coerceIn(8, 30)
    // 自定义周次：默认按识别到的最长周选中 1..maxWeek（可手动增删）
    val defaultMax = maxWeek.coerceIn(1, allWeeksRange.last)
    var name by rememberSaveable { mutableStateOf("") }
    var teacher by rememberSaveable { mutableStateOf("") }
    var campus by rememberSaveable { mutableStateOf("") }
    var building by rememberSaveable { mutableStateOf("") }
    var room by rememberSaveable { mutableStateOf("") }
    // 默认落在今天；从网格长按进入时使用预填落点
    var day by rememberSaveable {
        mutableIntStateOf((prefillDay ?: LocalDate.now().dayOfWeek.value).coerceIn(1, 7))
    }
    val initStart = (prefillSection ?: 1).coerceIn(1, maxSection)
    val initEnd = ((prefillSection ?: 2).coerceIn(1, maxSection)).coerceAtLeast(initStart)
    var startSec by rememberSaveable { mutableIntStateOf(initStart) }
    var endSec by rememberSaveable { mutableIntStateOf(initEnd) }
    var selectedWeeks by rememberSaveable { mutableStateOf((1..defaultMax).toSet()) }
    val canSave = name.trim().isNotEmpty() && selectedWeeks.isNotEmpty()
    // 批量勾选的视觉错峰：状态同帧落库（「已选 N 周」立刻正确、不阻塞继续点击），
    // 只有勾选外观按周次次序依次弹出。token 一变就重放，连点不会排队积压
    var staggerToken by remember { mutableIntStateOf(0) }
    var staggerDelays by remember { mutableStateOf<Map<Int, Long>>(emptyMap()) }
    fun applyBulk(target: Set<Int>) {
        val newly = (target - selectedWeeks).sorted()
        selectedWeeks = target
        // 每项约 35ms，整体压在约 400ms 内（周次多时自动收紧间隔）
        val step = if (newly.isEmpty()) 0L else minOf(35L, 400L / newly.size)
        staggerDelays = newly.withIndex().associate { (i, w) -> w to i * step }
        staggerToken++
    }

    StickerBottomSheet(onDismissRequest = onDismiss, skipPartiallyExpanded = true) {
        Column(Modifier.fillMaxWidth()) {
            // 标题固定
            StaggerIn(0) {
                Text(
                    "新增课程",
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 20.dp).padding(top = 4.dp, bottom = 6.dp),
                )
            }
            // 表单主体可滚动，底部保存/取消按钮始终可见
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                StaggerIn(1) {
                    StickerTextField(
                        value = name,
                        onValueChange = { name = it },
                        placeholder = "课程名 *",
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                StaggerIn(2) {
                    StickerTextField(
                        value = teacher,
                        onValueChange = { teacher = it },
                        placeholder = "教师",
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                StaggerIn(3) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StickerTextField(
                            value = campus,
                            onValueChange = { campus = it },
                            placeholder = "校区（选填）",
                            modifier = Modifier.weight(1f),
                        )
                        StickerTextField(
                            value = building,
                            onValueChange = { building = it },
                            placeholder = "楼号（选填）",
                            modifier = Modifier.weight(1f),
                        )
                    }
                    StickerTextField(
                        value = room,
                        onValueChange = { room = it },
                        placeholder = "教室（选填）",
                        modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                    )
                }

                // 星期选择（周一~周日）
                StaggerIn(4) {
                    Text(
                        "星期",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        listOf("一", "二", "三", "四", "五", "六", "日").forEachIndexed { i, label ->
                            StickerChip(
                                label = label,
                                selected = day == i + 1,
                                onClick = { day = i + 1 },
                            )
                        }
                    }
                }

                // 节次范围（下拉选择 1..一日节数；起止自动联动，避免出现倒置区间）
                StaggerIn(5) {
                    Text(
                        "节次",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("从", style = MaterialTheme.typography.bodyMedium)
                        SectionDropdown(
                            selected = startSec,
                            maxSection = maxSection,
                            onSelect = { v ->
                                startSec = v
                                if (endSec < v) endSec = v
                            },
                        )
                        Text(
                            "到",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(start = 12.dp),
                        )
                        SectionDropdown(
                            selected = endSec,
                            maxSection = maxSection,
                            onSelect = { v ->
                                endSec = v
                                if (startSec > v) startSec = v
                            },
                        )
                    }
                }

                // 自定义周次（1..学期总周数 多选；默认选中识别到的最长周范围）
                StaggerIn(6) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            "周次",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            "已选 ${selectedWeeks.size} 周",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selectedWeeks.isEmpty()) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(onClick = { applyBulk((1..defaultMax).toSet()) }) { Text("重置") }
                        TextButton(onClick = { applyBulk(allWeeksRange.toSet()) }) { Text("全选") }
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        items(allWeeksRange.toList()) { w ->
                            // 每个 chip 自己的弹入（1.0→1.08→1.0）：批量操作时按周次次序依次出现；
                            // 单个点击不叠加这段动画（点击反馈交给 chip 自身），避免连点抖动
                            val pop = remember { Animatable(1f) }
                            val delayMs = staggerDelays[w]
                            LaunchedEffect(staggerToken, delayMs) {
                                if (delayMs == null || !AppMotion.enabled) return@LaunchedEffect
                                delay(delayMs)
                                pop.animateTo(1.08f, AppMotion.spatialFast())
                                pop.animateTo(1f, AppMotion.bouncy())
                            }
                            StickerChip(
                                label = "$w",
                                selected = w in selectedWeeks,
                                onClick = {
                                    selectedWeeks = if (w in selectedWeeks) selectedWeeks - w
                                    else selectedWeeks + w
                                },
                                modifier = Modifier.graphicsLayer {
                                    scaleX = pop.value
                                    scaleY = pop.value
                                },
                            )
                        }
                    }
                    if (selectedWeeks.isEmpty()) {
                        Text(
                            "至少选择 1 周",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
                Spacer(Modifier.height(2.dp))
            }
            // 底部操作栏固定
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp)
                    .padding(top = 10.dp, bottom = 20.dp),
            ) {
                StickerButton(
                    text = "取消",
                    onClick = onDismiss,
                    enabled = !saving,
                    variant = StickerButtonVariant.Secondary,
                )
                Spacer(Modifier.weight(1f))
                StickerButton(
                    text = if (saving) "保存中…" else "保存",
                    enabled = canSave && !saving,
                    onClick = {
                        if (canSave && !saving) {
                            onSave(
                                name.trim(), teacher, campus, building, room, day,
                                startSec, endSec, selectedWeeks.sorted(),
                            )
                        }
                    },
                )
            }
        }
    }
}

/** 节次下拉（1..maxSection）。 */
@Composable
private fun SectionDropdown(
    selected: Int,
    maxSection: Int,
    onSelect: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    StickerChip(
        label = "$selected 节",
        selected = false,
        onClick = { expanded = true },
        modifier = Modifier.padding(start = 6.dp),
    )
    DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
        (1..maxSection).forEach { v ->
            DropdownMenuItem(
                text = { Text("第 $v 节") },
                onClick = { onSelect(v); expanded = false },
            )
        }
    }
}
