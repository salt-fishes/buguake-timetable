package com.buguake.timetable.ui.mine

import com.buguake.timetable.ui.theme.*

import androidx.activity.compose.BackHandler
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.buguake.timetable.data.ScheduleSettings
import com.buguake.timetable.ui.theme.Haptics
import com.buguake.timetable.data.SectionTime

/** 作息时间页：一日节数调整 + 各节起止时间编辑（独立全屏页面；自定义背景可透出）。 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun SectionTimePage(
    settings: ScheduleSettings,
    presets: List<com.buguake.timetable.data.SectionPreset> = emptyList(),
    onSavePreset: (String) -> Unit = {},
    onDeletePreset: (String) -> Unit = {},
    onSetSectionTimes: (List<SectionTime>) -> Unit,
    onSetSectionsPerDay: (Int) -> Unit,
    onShowSnackbar: (String) -> Unit = {},
    onBack: () -> Unit,
) {
    var editingSection by rememberSaveable { mutableStateOf<Int?>(null) }
    var pickingEnd by rememberSaveable { mutableStateOf(false) }
    var pendingStart by remember { mutableStateOf<java.time.LocalTime?>(null) }
    var timeDialogError by remember { mutableStateOf<String?>(null) }
    var showSavePreset by rememberSaveable { mutableStateOf(false) }
    var pendingDeletePreset by remember { mutableStateOf<String?>(null) }
    var showApplyUniformConfirm by rememberSaveable { mutableStateOf(false) }
    var showRestoreDefaultConfirm by rememberSaveable { mutableStateOf(false) }
    val activePresetName = remember(presets, settings.sectionTimes) {
        presets.firstOrNull { p ->
            runCatching {
                com.buguake.timetable.data.SettingsRepository.decodeSections(p.csv)
            }.getOrNull() == settings.sectionTimes
        }?.name
    }
    val context = androidx.compose.ui.platform.LocalContext.current
    // 统一设置课程时间：默认取当前作息的首节开始时间、首节时长与首节间休息
    var uniformStart by remember(settings.sectionTimes) {
        mutableStateOf(settings.sectionTimes.firstOrNull()?.start ?: java.time.LocalTime.of(8, 0))
    }
    var uniformDur by rememberSaveable {
        mutableIntStateOf(
            settings.sectionTimes.firstOrNull()?.let {
                java.time.Duration.between(it.start, it.end).toMinutes().toInt()
            } ?: 45
        )
    }
    var uniformGap by rememberSaveable {
        mutableIntStateOf(
            if (settings.sectionTimes.size >= 2) {
                java.time.Duration.between(
                    settings.sectionTimes[0].end,
                    settings.sectionTimes[1].start,
                ).toMinutes().toInt().coerceAtLeast(0)
            } else 10
        )
    }
    var pickingUniformStart by rememberSaveable { mutableStateOf(false) }

    fun buildUniformTimes(): List<SectionTime> =
        (1..settings.sectionsPerDay).map { s ->
            val st = uniformStart.plusMinutes(((s - 1) * (uniformDur + uniformGap)).toLong())
            SectionTime(s, st, st.plusMinutes(uniformDur.toLong()))
        }

    fun defaultTimes(): List<SectionTime> {
        val base = com.buguake.timetable.data.SettingsRepository.DEFAULT_SECTION_TIMES
            .take(settings.sectionsPerDay).toMutableList()
        var cursor = base.lastOrNull()?.end ?: java.time.LocalTime.of(8, 0)
        while (base.size < settings.sectionsPerDay) {
            val start = cursor.plusMinutes(10)
            val end = start.plusMinutes(45)
            base += SectionTime(base.size + 1, start, end)
            cursor = end
        }
        return base
    }

    BackHandler { onBack() }

    Surface(
        Modifier.fillMaxSize(),
        color = pageSurfaceColor(),
    ) {
        Column {
            // ---- 顶栏：返回 + 标题（OverlayPage 根部自行避让状态栏） ----
            PageTopBar(
                title = "作息时间设置",
                onBack = onBack,
                statusBarPadding = true,
                modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                actions = {
                    TextButton(onClick = { showRestoreDefaultConfirm = true }) { Text("恢复默认") }
                },
            )

            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // ---- 作息表预设：保存当前作息，一键切换（置于页首便于快速切换） ----
                StickerCard(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        ) {
                            Text("作息表预设", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                            TextButton(onClick = { showSavePreset = true }) { Text("保存当前") }
                        }
                        if (presets.isEmpty()) {
                            Text(
                                "保存当前作息为预设，一键切换",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                        if (presets.isNotEmpty()) {
                            Spacer(Modifier.size(6.dp))
                            androidx.compose.foundation.lazy.LazyRow(
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                items(presets.size) { i ->
                                    val p = presets[i]
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.animateItem(),
                                    ) {
                                        StickerChip(
                                            label = p.name,
                                            selected = p.name == activePresetName,
                                            onClick = {
                                                Haptics.tick(context)
                                                val times = com.buguake.timetable.data.SettingsRepository
                                                    .decodeSections(p.csv)
                                                if (times.isNotEmpty()) {
                                                    // 套用预设的同时把一日节数对齐到预设表
                                                    onSetSectionsPerDay(times.size)
                                                    onSetSectionTimes(times)
                                                    onShowSnackbar("已应用预设「${p.name}」")
                                                }
                                            },
                                        )
                                        IconButton(onClick = { pendingDeletePreset = p.name }) {
                                            Icon(
                                                SketchClose,
                                                contentDescription = "删除预设 ${p.name}",
                                                modifier = Modifier.size(18.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // ---- 一日节数步进器（4..16） ----
                StickerCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(
                            "一日节数",
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = { onSetSectionsPerDay(settings.sectionsPerDay - 1) },
                            enabled = settings.sectionsPerDay > 4,
                        ) { Icon(SketchMinus, contentDescription = "减少一节") }
                        com.buguake.timetable.ui.theme.RollingNumber(
                            value = settings.sectionsPerDay,
                            modifier = Modifier.padding(horizontal = 8.dp),
                        )
                        IconButton(
                            onClick = { onSetSectionsPerDay(settings.sectionsPerDay + 1) },
                            enabled = settings.sectionsPerDay < 16,
                        ) { Icon(SketchAdd, contentDescription = "增加一节") }
                    }
                }

                // ---- 统一设置课程时间：起始 + 每节时长 + 节间休息 → 一键生成整表 ----
                StickerCard(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                        Text("统一设置课程时间", style = MaterialTheme.typography.bodyLarge)
                        Spacer(Modifier.size(4.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text("第一节开始", Modifier.weight(1f))
                            TextButton(onClick = { pickingUniformStart = true }) {
                                Text(
                                    fmt(uniformStart.hour, uniformStart.minute),
                                    color = MaterialTheme.colorScheme.primary,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                        StepperRow("每节时长（分钟）", uniformDur, 20, 90, 5) { uniformDur = it }
                        StepperRow("节间休息（分钟）", uniformGap, 0, 30, 5) { uniformGap = it }
                        Spacer(Modifier.size(2.dp))
                        StickerButton(
                            text = "应用到全部节次",
                            onClick = { showApplyUniformConfirm = true },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }

                // ---- 各节起止时间（普通 Column：避免嵌套 LazyColumn 在大字体下裁掉末行） ----
                StickerCard(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth()) {
                        settings.sectionTimes.forEachIndexed { i, st ->
                            if (i > 0) HorizontalDivider(
                                color = MaterialTheme.colorScheme.outlineVariant
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        editingSection = st.section
                                        pickingEnd = false
                                        pendingStart = null
                                        timeDialogError = null
                                    }
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                            ) {
                                Text("第 ${st.section} 节", Modifier.weight(1f))
                                androidx.compose.animation.AnimatedContent(
                                    targetState = "${fmt(st.start.hour, st.start.minute)} - ${fmt(st.end.hour, st.end.minute)}",
                                    transitionSpec = {
                                        androidx.compose.animation.fadeIn(com.buguake.timetable.ui.theme.AppMotion.effectsFast())
                                            .togetherWith(androidx.compose.animation.fadeOut(com.buguake.timetable.ui.theme.AppMotion.effectsFast()))
                                    },
                                    label = "sectionTime",
                                ) { t ->
                                    Text(t, color = MaterialTheme.colorScheme.primary)
                                }
                                Spacer(Modifier.size(6.dp))
                                Icon(
                                    SketchChevronRight,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // ---- 统一设置的起始时间弹窗 ----
    if (pickingUniformStart) {
        val timeState = rememberTimePickerState(
            initialHour = uniformStart.hour,
            initialMinute = uniformStart.minute,
            is24Hour = true,
        )
        Dialog(
            onDismissRequest = { pickingUniformStart = false },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Surface(
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.padding(horizontal = 24.dp),
            ) {
                Column(
                    Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text("第一节开始时间", style = MaterialTheme.typography.titleMedium)
                    TimePicker(state = timeState)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { pickingUniformStart = false }) { Text("取消") }
                        TextButton(onClick = {
                            uniformStart = java.time.LocalTime.of(timeState.hour, timeState.minute)
                            pickingUniformStart = false
                        }) { Text("确定") }
                    }
                }
            }
        }
    }

    // ---- 保存预设弹窗：输入名称 ----
    if (showSavePreset) {
        var presetName by rememberSaveable { mutableStateOf("") }
        StickerDialog(
            onDismissRequest = { showSavePreset = false },
            title = "保存作息预设",
            confirmText = "保存",
            dismissText = "取消",
            confirmEnabled = presetName.isNotBlank(),
            onConfirm = {
                onSavePreset(presetName.trim())
                showSavePreset = false
            },
            content = {
                StickerTextField(
                    value = presetName,
                    onValueChange = { presetName = it },
                    placeholder = "预设名称",
                    modifier = Modifier.fillMaxWidth(),
                )
            },
        )
    }

    // ---- 统一生成整表确认 ----
    if (showApplyUniformConfirm) {
        StickerDialog(
            onDismissRequest = { showApplyUniformConfirm = false },
            title = "应用到全部节次",
            text = "将覆盖全部 ${settings.sectionsPerDay} 节时间，并清除按日期生效的组合作息规则。",
            confirmText = "应用",
            onConfirm = {
                val times = buildUniformTimes()
                onSetSectionTimes(times)
                onShowSnackbar("已按统一规则生成 ${times.size} 节作息")
                showApplyUniformConfirm = false
            },
        )
    }

    // ---- 恢复默认作息确认 ----
    if (showRestoreDefaultConfirm) {
        StickerDialog(
            onDismissRequest = { showRestoreDefaultConfirm = false },
            title = "恢复默认作息",
            text = "将恢复默认作息时间，并清除按日期生效的组合作息规则。",
            confirmText = "恢复",
            onConfirm = {
                onSetSectionTimes(defaultTimes())
                onShowSnackbar("已恢复默认作息")
                showRestoreDefaultConfirm = false
            },
        )
    }

    // ---- 删除预设确认 ----
    pendingDeletePreset?.let { name ->
        StickerDialog(
            onDismissRequest = { pendingDeletePreset = null },
            title = "删除预设",
            text = "删除作息预设「$name」？当前作息不受影响。",
            confirmText = "删除",
            danger = true,
            onConfirm = {
                onDeletePreset(name)
                pendingDeletePreset = null
            },
        )
    }
    androidx.compose.runtime.key(editingSection to pickingEnd) {
        editingSection?.let { sec ->
            val current = settings.sectionTimes.firstOrNull { it.section == sec }
            if (current != null) {
                val initial = if (pickingEnd) current.end else current.start
                val timeState = rememberTimePickerState(
                    initialHour = initial.hour,
                    initialMinute = initial.minute,
                    is24Hour = true,
                )
                Dialog(
                    onDismissRequest = {
                        editingSection = null
                        pendingStart = null
                        timeDialogError = null
                    },
                    properties = DialogProperties(usePlatformDefaultWidth = false),
                ) {
                    Surface(
                        shape = MaterialTheme.shapes.extraLarge,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    ) {
                        Column(
                            Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                if (pickingEnd) "第 $sec 节 · 结束时间" else "第 $sec 节 · 开始时间",
                                style = MaterialTheme.typography.titleMedium,
                            )
                            TimePicker(state = timeState)
                            timeDialogError?.let { err ->
                                Text(
                                    err,
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(bottom = 6.dp),
                                )
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = {
                                    editingSection = null
                                    pendingStart = null
                                    timeDialogError = null
                                }) {
                                    Text("取消")
                                }
                                TextButton(onClick = {
                                    val picked = java.time.LocalTime.of(timeState.hour, timeState.minute)
                                    if (!pickingEnd) {
                                        pendingStart = picked
                                        pickingEnd = true
                                        timeDialogError = null
                                    } else {
                                        val start = pendingStart ?: current.start
                                        if (!picked.isAfter(start)) {
                                            // 结束时间必须晚于开始时间，否则课表行高与提醒计算都会出错
                                            timeDialogError =
                                                "结束时间需晚于开始时间（开始 ${fmt(start.hour, start.minute)}）"
                                        } else {
                                            onSetSectionTimes(settings.sectionTimes.map {
                                                if (it.section == sec) it.copy(start = start, end = picked) else it
                                            })
                                            onShowSnackbar(
                                                "已更新第 $sec 节：${fmt(start.hour, start.minute)} - ${fmt(picked.hour, picked.minute)}"
                                            )
                                            editingSection = null
                                            pendingStart = null
                                            timeDialogError = null
                                        }
                                    }
                                }) { Text(if (pickingEnd) "确定" else "下一步") }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun fmt(h: Int, m: Int): String = "%02d:%02d".format(h, m)

/** 统一设置卡片里的「标签 − 数值 +」步进行。 */
@Composable
private fun StepperRow(
    label: String,
    value: Int,
    min: Int,
    max: Int,
    step: Int,
    onChange: (Int) -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(label, Modifier.weight(1f))
        IconButton(onClick = { onChange((value - step).coerceAtLeast(min)) }, enabled = value > min) {
            Icon(SketchMinus, contentDescription = "减少", modifier = Modifier.size(18.dp))
        }
        com.buguake.timetable.ui.theme.RollingNumber(
            value = value,
            modifier = Modifier.padding(horizontal = 8.dp),
        )
        IconButton(onClick = { onChange((value + step).coerceAtMost(max)) }, enabled = value < max) {
            Icon(SketchAdd, contentDescription = "增加", modifier = Modifier.size(18.dp))
        }
    }
}


