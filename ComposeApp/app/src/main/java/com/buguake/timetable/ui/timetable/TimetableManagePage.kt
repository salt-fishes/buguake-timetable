package com.buguake.timetable.ui.timetable

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.buguake.timetable.data.TimetableEntity
import com.buguake.timetable.ui.theme.PageTopBar
import com.buguake.timetable.ui.theme.StickerBadge
import com.buguake.timetable.ui.theme.StickerCard
import com.buguake.timetable.ui.theme.StickerDialog
import com.buguake.timetable.ui.theme.StickerTextField
import com.buguake.timetable.ui.theme.SketchEdit
import com.buguake.timetable.ui.theme.SketchTrash
import com.buguake.timetable.ui.theme.coursePaletteColors
import com.buguake.timetable.ui.theme.pageSurfaceColor
import com.buguake.timetable.ui.theme.rememberPopScale
import com.buguake.timetable.ui.theme.stickerCardColor
/**
 * 课表管理页：切换 / 重命名 / 复制 / 改开学日与周数 / 删除 / 新建。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TimetableManagePage(
    timetables: List<TimetableInfo>,
    activeId: Long,
    onSwitch: (TimetableEntity) -> Unit,
    onUpdate: (TimetableEntity) -> Unit,
    onEditSchedule: (TimetableEntity) -> Unit,
    onCopy: (TimetableEntity) -> Unit,
    onDelete: (TimetableEntity) -> Unit,
    onCreate: () -> Unit,
    /** 直接进入教务网页导入（不预先建课表，在导入页里选目标课表）。 */
    onImportFromWeb: () -> Unit = {},
    onBack: () -> Unit,
) {
    var editTarget by remember { mutableStateOf<TimetableEntity?>(null) }
    var deleteTarget by remember { mutableStateOf<TimetableInfo?>(null) }

    Column(
        Modifier
            .fillMaxSize()
            .background(pageSurfaceColor()),
    ) {
        PageTopBar(
            title = "课表管理",
            onBack = onBack,
            statusBarPadding = true,
            actions = {
                TextButton(onClick = onImportFromWeb) { Text("从教务导入") }
                TextButton(onClick = onCreate) { Text("新建") }
            },
        )
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(timetables, key = { it.timetable.id }) { info ->
                val t = info.timetable
                val active = t.id == activeId
                val (activeBg, activeFg) = coursePaletteColors(0)
                StickerCard(
                    onClick = { if (!active) onSwitch(t) },
                    containerColor = if (active) activeBg else stickerCardColor(),
                    modifier = Modifier.fillMaxWidth().animateItem(),
                ) {
                    Column(Modifier.padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        t.name,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (active) activeFg else MaterialTheme.colorScheme.onSurface,
                                    )
                                    // 「使用中」徽章弹性弹入
                                    val badgeScale = com.buguake.timetable.ui.theme.rememberPopScale(active)
                                    if (active && badgeScale > 0.01f) {
                                        Spacer(Modifier.width(8.dp))
                                        Box(
                                            Modifier.graphicsLayer {
                                                scaleX = badgeScale
                                                scaleY = badgeScale
                                            }
                                        ) {
                                            StickerBadge("使用中")
                                        }
                                    }
                                }
                                Text(
                                    buildString {
                                        append("开学 ${fmtDate(t.startMillis)} · ${t.totalWeeks} 周 · ${info.courseCount} 门课程")
                                        if (t.sectionTimesCsv.isNotBlank()) append(" · 自定义作息")
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (active) activeFg.copy(alpha = 0.85f)
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                )
                            }
                            IconButton(onClick = { editTarget = t }) {
                                Icon(
                                    SketchEdit,
                                    contentDescription = "编辑",
                                    tint = if (active) activeFg else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (!active) {
                                IconButton(onClick = { deleteTarget = info }) {
                                    Icon(
                                        SketchTrash,
                                        contentDescription = "删除",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(top = 2.dp),
                        ) {
                            TextButton(onClick = { onEditSchedule(t) }) { Text("作息") }
                            TextButton(onClick = { onCopy(t) }) { Text("复制") }
                        }
                    }
                }
            }
        }
    }

    // 重命名/开学日/周数编辑
    editTarget?.let { t ->
        var name by rememberSaveable { mutableStateOf(t.name) }
        var start by rememberSaveable { mutableStateOf(t.startMillis) }
        var weeks by rememberSaveable { mutableStateOf(t.totalWeeks) }
        StickerDialog(
            onDismissRequest = { editTarget = null },
            title = "编辑课表",
            confirmText = "保存",
            dismissText = "取消",
            confirmEnabled = name.isNotBlank(),
            onConfirm = {
                onUpdate(t.copy(name = name.trim().ifBlank { t.name }, startMillis = start, totalWeeks = weeks))
                editTarget = null
            },
            content = {
                StickerTextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = "课表名",
                    modifier = Modifier.fillMaxWidth(),
                )
                DateField("开学日", start) { start = it }
                WeeksRow(weeks) { weeks = it }
            },
        )
    }

    // 删除确认
    deleteTarget?.let { info ->
        StickerDialog(
            onDismissRequest = { deleteTarget = null },
            title = "删除课表",
            text = "将删除《${info.timetable.name}》的全部 ${info.courseCount} 门课程，不可恢复。",
            confirmText = "删除",
            danger = true,
            onConfirm = {
                onDelete(info.timetable)
                deleteTarget = null
            },
        )
    }
}
