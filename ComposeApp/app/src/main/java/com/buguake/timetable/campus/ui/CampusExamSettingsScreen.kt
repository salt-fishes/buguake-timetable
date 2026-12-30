package com.buguake.timetable.campus.ui

import com.buguake.timetable.ui.theme.*

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.buguake.timetable.campus.CampusStore
import com.buguake.timetable.campus.exam.CampusExamBundle
import com.buguake.timetable.campus.exam.ExamCalendar
import com.buguake.timetable.data.CalendarExport
import com.buguake.timetable.data.CalendarSync
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

private val FMT_STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("M月d日 HH:mm", Locale.CHINA)

/** 考试提醒统一提前 1 天（考试需要比上课更早的余量）。 */
private const val EXAM_REMIND_MINUTES = 24 * 60

/** 补全用户手填网址的协议；空串保持为空。 */
private fun normalizeExamEntryUrl(raw: String): String {
    val text = raw.trim()
    if (text.isEmpty()) return ""
    val lower = text.lowercase()
    return if (lower.startsWith("http://") || lower.startsWith("https://")) text else "http://$text"
}

private fun hasHost(url: String): Boolean =
    url.substringAfter("://", "").substringBefore('/').isNotBlank()

/**
 * 考试安排 · 设置页：教务入口、读取、同步与导出、缓存清理集中在这里。
 * 主页只负责浏览，保持干净。
 *
 * 操作顺序：先配置教务入口（选学校或填网址）→ 登录教务读取 → 在「同步与导出」处理日历。
 */
@Composable
fun CampusExamSettingsScreen(
    bundle: CampusExamBundle?,
    entryName: String,
    entryUrl: String,
    showSnackbar: (String) -> Unit,
    onPickSchool: () -> Unit,
    onSaveUrl: (String) -> Unit,
    onRead: () -> Unit,
    onCleared: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val store = remember { CampusStore.getInstance(context) }
    val scope = rememberCoroutineScope()
    val cs = MaterialTheme.colorScheme
    val exams = bundle?.exams.orEmpty()
    val hasTimed = exams.any { it.hasTime }

    var showUrlDialog by remember { mutableStateOf(false) }
    var urlDraft by remember { mutableStateOf(entryUrl) }
    var showClearConfirm by remember { mutableStateOf(false) }
    var showClearCalendarConfirm by remember { mutableStateOf(false) }
    var pendingIcs by remember { mutableStateOf<String?>(null) }
    var calendarAction by remember { mutableStateOf<String?>(null) }
    var calendarBusy by remember { mutableStateOf(false) }

    BackHandler { onBack() }

    val icsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/calendar")
    ) { uri ->
        val content = pendingIcs
        pendingIcs = null
        if (uri == null || content == null) return@rememberLauncherForActivityResult
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(content.toByteArray(Charsets.UTF_8))
                    } ?: throw IllegalStateException("无法写入文件")
                }
            }.onSuccess { showSnackbar("已导出 .ics：可导入系统日历或其它日历应用") }
                .onFailure { e -> showSnackbar("导出失败：${e.message ?: "未知错误"}") }
        }
    }

    fun syncToCalendar() {
        if (calendarBusy) return
        val specs = ExamCalendar.specs(exams)
        if (specs.isEmpty()) {
            showSnackbar("没有可写入日历的考试（缺考试时间）")
            return
        }
        calendarBusy = true
        scope.launch {
            try {
                runCatching {
                    withContext(Dispatchers.IO) {
                        CalendarSync.sync(
                            cr = context.contentResolver,
                            specs = specs,
                            remindMinutesBefore = EXAM_REMIND_MINUTES,
                            calendarName = CalendarSync.CAL_EXAM_DISPLAY_NAME,
                        )
                    }
                }.onSuccess { n ->
                    showSnackbar("已把 $n 场考试写入系统日历「${CalendarSync.CAL_EXAM_DISPLAY_NAME}」")
                }.onFailure { e -> showSnackbar("同步失败：${e.message ?: "未知错误"}") }
            } finally {
                calendarBusy = false
            }
        }
    }

    fun clearExamCalendar() {
        if (calendarBusy) return
        calendarBusy = true
        scope.launch {
            try {
                runCatching {
                    withContext(Dispatchers.IO) {
                        CalendarSync.clearSyncedEvents(
                            context.contentResolver,
                            CalendarSync.CAL_EXAM_DISPLAY_NAME,
                        )
                    }
                }.onSuccess { n ->
                    showSnackbar(if (n > 0) "已清空考试日历中的 $n 场考试" else "考试日历里没有需要清空的日程")
                }.onFailure { e ->
                    showSnackbar("清空失败：${e.message ?: "未知错误"}")
                }
            } finally {
                calendarBusy = false
            }
        }
    }

    val calendarPerms = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[android.Manifest.permission.WRITE_CALENDAR] == true &&
            grants[android.Manifest.permission.READ_CALENDAR] == true
        when (calendarAction) {
            "sync" -> if (granted) syncToCalendar() else showSnackbar("需要「日历」权限才能写入系统日历")
            "clear" -> if (granted) clearExamCalendar() else showSnackbar("需要「日历」权限才能清空考试日历")
        }
        calendarAction = null
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(pageSurfaceColor()),
    ) {
        PageTopBar(title = "考试设置", onBack = onBack)
        Column(
            Modifier
                .fillMaxSize()
                // 设置项里含文本输入：键盘弹起时先收缩视口再滚动，避免输入框被盖住
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 104.dp),
        ) {
            // ---- 1. 教务入口 ----
            SettingsCard("教务入口") {
                val entryTitle = entryName.ifBlank {
                    if (entryUrl.isNotBlank()) "自定义教务入口" else "尚未选择学校"
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    StickerIconTile(
                        icon = SketchSchool,
                        containerColor = cs.secondaryContainer,
                        contentColor = cs.onSecondaryContainer,
                        size = 44.dp,
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            entryTitle,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            entryUrl.ifBlank { "尚未填写正方教务网址" },
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (entryUrl.isNotBlank()) {
                        Spacer(Modifier.width(8.dp))
                        StickerBadge("已配置")
                    }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StickerButton(
                        text = "选择学校",
                        onClick = onPickSchool,
                        variant = StickerButtonVariant.Secondary,
                        modifier = Modifier.weight(1f),
                    )
                    StickerButton(
                        text = "填写网址",
                        onClick = {
                            urlDraft = entryUrl
                            showUrlDialog = true
                        },
                        variant = StickerButtonVariant.Secondary,
                        modifier = Modifier.weight(1f),
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "仅支持正方教务（V9），选择学校会自动带出入口网址。",
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                )
            }

            // ---- 2. 读取考试安排 ----
            SettingsCard("读取考试安排") {
                Text(
                    if (entryUrl.isBlank()) "请先在上方选择学校或填写正方教务网址。"
                    else "登录教务后会自动进入「考试信息查询」，按学年与学期筛选。",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(cs.surfaceContainerLow)
                        .border(1.5.dp, stickerBorderColor(), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Text(
                        "课表显示规则",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = cs.primary,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "一周内既有课程又有考试时，首页课表时间轴显示作息时间，" +
                            "考试时间需点击考试详情查看；一周内只有考试时，时间轴才显示考试时间。",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(12.dp))
                StickerButton(
                    text = if (exams.isEmpty()) "读取考试安排" else "重新读取考试安排",
                    onClick = onRead,
                    enabled = entryUrl.isNotBlank(),
                    icon = SketchCalendar,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // ---- 3. 同步与导出 ----
            SettingsCard("同步与导出") {
                Text(
                    "写入系统日历「${CalendarSync.CAL_EXAM_DISPLAY_NAME}」，提前 1 天提醒，与课程日历互不影响。",
                    style = MaterialTheme.typography.bodySmall,
                    color = cs.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                if (exams.isEmpty()) {
                    SoftNotice("读取考试安排后，可在这里同步到系统日历或导出 .ics 文件。")
                } else {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        StickerButton(
                            text = if (calendarBusy) "处理中…" else "同步到日历",
                            enabled = hasTimed && !calendarBusy,
                            onClick = {
                                calendarAction = "sync"
                                calendarPerms.launch(
                                    arrayOf(
                                        android.Manifest.permission.WRITE_CALENDAR,
                                        android.Manifest.permission.READ_CALENDAR,
                                    )
                                )
                            },
                            modifier = Modifier.weight(1f),
                        )
                        StickerButton(
                            text = "导出 .ics",
                            variant = StickerButtonVariant.Secondary,
                            enabled = hasTimed && !calendarBusy,
                            onClick = {
                                pendingIcs = CalendarExport.buildSimpleIcs(
                                    events = ExamCalendar.simpleEvents(exams, EXAM_REMIND_MINUTES),
                                    calendarName = "考试安排",
                                )
                                icsLauncher.launch("考试安排.ics")
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (!hasTimed) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "当前考试都还没有具体时间，暂时无法写入日历或导出。",
                            style = MaterialTheme.typography.labelSmall,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                StickerButton(
                    text = "清空考试日历",
                    variant = StickerButtonVariant.Secondary,
                    enabled = !calendarBusy,
                    icon = SketchTrash,
                    onClick = { showClearCalendarConfirm = true },
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // ---- 4. 数据 ----
            SettingsCard("数据") {
                val term = bundle?.termLabel.orEmpty()
                val updatedAt = bundle?.updatedAt?.takeIf { it > 0 }
                if (exams.isEmpty() && bundle == null) {
                    Text(
                        "还没有缓存的考试数据。",
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                    )
                } else {
                    SettingDataRow("已缓存", "${exams.size} 场考试")
                    if (term.isNotBlank()) {
                        SettingDataRow("学期", term)
                    }
                    if (updatedAt != null) {
                        SettingDataRow(
                            "上次读取",
                            FMT_STAMP.format(Instant.ofEpochMilli(updatedAt).atZone(ZONE_EXAM)),
                        )
                    }
                    if (exams.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        StickerButton(
                            text = "清空考试缓存",
                            variant = StickerButtonVariant.Secondary,
                            icon = SketchTrash,
                            onClick = { showClearConfirm = true },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            Spacer(Modifier.height(24.dp))
        }
    }

    if (showUrlDialog) {
        val normalized = normalizeExamEntryUrl(urlDraft)
        val invalid = urlDraft.trim().isNotEmpty() && !hasHost(normalized)
        StickerDialog(
            onDismissRequest = { showUrlDialog = false },
            title = "正方教务网址",
            confirmText = "保存",
            dismissText = "取消",
            confirmEnabled = !invalid,
            onConfirm = {
                if (invalid) return@StickerDialog
                onSaveUrl(normalized)
                showUrlDialog = false
                showSnackbar(if (normalized.isBlank()) "已清空教务网址" else "已保存正方教务网址")
            },
            content = {
                Text(
                    "填写本校正方教务系统首页地址，例如 http://jwxt.example.edu.cn/",
                    style = MaterialTheme.typography.labelSmall,
                    color = cs.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                StickerTextField(
                    value = urlDraft,
                    onValueChange = { urlDraft = it },
                    placeholder = "http://...",
                    isError = invalid,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (invalid) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "网址格式不正确，请填写完整域名或 IP",
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.error,
                    )
                }
            },
        )
    }

    if (showClearCalendarConfirm) {
        StickerDialog(
            onDismissRequest = { showClearCalendarConfirm = false },
            title = "清空考试日历",
            text = "将删除系统日历「${CalendarSync.CAL_EXAM_DISPLAY_NAME}」中由本应用写入的全部考试日程，不影响课程日历。",
            confirmText = "清空",
            danger = true,
            onConfirm = {
                showClearCalendarConfirm = false
                calendarAction = "clear"
                calendarPerms.launch(
                    arrayOf(
                        android.Manifest.permission.WRITE_CALENDAR,
                        android.Manifest.permission.READ_CALENDAR,
                    )
                )
            },
        )
    }

    if (showClearConfirm) {
        StickerDialog(
            onDismissRequest = { showClearConfirm = false },
            title = "清空考试缓存",
            text = "只清除本机缓存的考试安排，不影响云莓登录、宿舍开门与课表。",
            confirmText = "清空",
            danger = true,
            onConfirm = {
                store.clearExams()
                showClearConfirm = false
                onCleared()
                showSnackbar("已清空考试缓存")
            },
        )
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    StickerSectionCard(modifier = Modifier.padding(vertical = 6.dp)) {
        Text(
            title,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(8.dp))
        content()
    }
}

@Composable
private fun SoftNotice(text: String) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(1.5.dp, stickerBorderColor(), RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun SettingDataRow(label: String, value: String) {
    Row(
        Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(72.dp),
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
    }
}
