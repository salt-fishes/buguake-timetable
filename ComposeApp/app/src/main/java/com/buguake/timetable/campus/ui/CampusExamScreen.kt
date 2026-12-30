package com.buguake.timetable.campus.ui

import com.buguake.timetable.ui.theme.*

import androidx.activity.compose.BackHandler
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.luminance
import com.buguake.timetable.ui.theme.AppMotion
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.buguake.timetable.campus.exam.CampusExam
import com.buguake.timetable.campus.exam.CampusExamBundle
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val ZONE_EXAM: ZoneId = ZoneId.of("Asia/Shanghai")
internal val FMT_EXAM_DATE: DateTimeFormatter = DateTimeFormatter.ofPattern("M月d日 EEEE", Locale.CHINA)
internal val FMT_EXAM_HM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")
private val FMT_EXAM_STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("M月d日 HH:mm", Locale.CHINA)

/**
 * 校园「考试安排」主页：只展示考试列表（按学期分组）。
 *
 * 周次网格展示已移到首页课表（考试合并进课表网格），本页不再提供视图切换。
 * 页面上不放任何动作按钮（读取、日历、导出都在设置页）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CampusExamScreen(
    bundle: CampusExamBundle?,
    onOpenSettings: () -> Unit,
    onBack: () -> Unit,
) {
    val exams = bundle?.exams.orEmpty()
    var showInfo by remember { mutableStateOf(false) }

    BackHandler { onBack() }

    Column(
        Modifier
            .fillMaxSize()
            .background(pageSurfaceColor()),
    ) {
        CampusTopBar(
            title = "考试安排",
            onBack = onBack,
            actions = {
                IconButton(onClick = onOpenSettings) {
                    Icon(SketchSettings, contentDescription = "考试设置")
                }
                IconButton(onClick = { showInfo = true }) {
                    Icon(SketchInfo, contentDescription = "说明")
                }
            },
        )

        if (bundle != null && exams.isNotEmpty()) {
            Text(
                summary(bundle),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
            )
        }

        // 空态 ↔ 列表：淡入淡出过渡，不再硬切
        androidx.compose.animation.AnimatedContent(
            targetState = exams.isEmpty(),
            transitionSpec = {
                androidx.compose.animation.fadeIn(AppMotion.effects())
                    .togetherWith(androidx.compose.animation.fadeOut(AppMotion.effectsFast()))
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
            label = "examStage",
        ) { empty ->
            when {
                empty -> ExamEmptyState(onOpenSettings)
                else -> ExamListView(exams = exams, modifier = Modifier.fillMaxSize())
            }
        }
    }

    if (showInfo) {
        CampusInfoSheet(
            title = "关于考试安排",
            blocks = EXAM_INFO,
            onDismiss = { showInfo = false },
        )
    }
}

private val EXAM_INFO = listOf(
    CampusInfoBlock(
        "数据来源",
        "在应用内登录正方教务系统，读取考试时间、考场与座位，结果经 Keystore 加密缓存在本机。",
    ),
    CampusInfoBlock(
        "账号安全",
        "账号密码只在应用内的登录会话中使用，不保存到别处。",
    ),
    CampusInfoBlock(
        "写入日历 / 导出",
        "可把考试写入系统日历「不挂科考试」，或导出 .ics 文件；缓存可随时清空。",
    ),
    CampusInfoBlock(
        "兼容范围",
        "兼容正方教务（V9）的学校（实测基准：中国计量大学），其他教务系统可能读不到。",
    ),
)

private fun summary(bundle: CampusExamBundle): String {
    val at = bundle.updatedAt.takeIf { it > 0 }
        ?.let { FMT_EXAM_STAMP.format(Instant.ofEpochMilli(it).atZone(ZONE_EXAM)) }
    return listOfNotNull(
        "${bundle.exams.size} 场",
        bundle.termLabel.takeIf { it.isNotBlank() },
        at?.let { "$it 读取" },
    ).joinToString(" · ")
}

@Composable
private fun ExamEmptyState(onOpenSettings: () -> Unit) {
    CampusEmptyState(
        icon = SketchCalendar,
        title = "还没有考试数据",
        hint = "在考试设置中选择学校并登录正方教务，读取考试时间与考场",
        actionLabel = "去设置",
        onAction = onOpenSettings,
    )
}

/** 列表视图：按学期分组，组内按时间先后。 */
@Composable
private fun ExamListView(exams: List<CampusExam>, modifier: Modifier = Modifier) {
    val now = System.currentTimeMillis()
    val grouped = exams.groupBy { it.termText.ifBlank { "未标注学期" } }
        .toList()
        .sortedByDescending { (term, _) -> term }
    var detail by remember { mutableStateOf<CampusExam?>(null) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 104.dp),
    ) {
        grouped.forEach { (term, list) ->
            item(key = "head-$term") { ExamSectionTitle(term) }
            items(list.sortedBy { it.startAt }, key = { it.courseCode + it.timeText + it.seat }) { e ->
                ExamCard(
                    e,
                    past = e.hasTime && e.startAt < now,
                    modifier = Modifier.animateItem(),
                    onClick = { detail = e },
                )
            }
        }
    }
    detail?.let { e -> ExamDetailDialog(e) { detail = null } }
}

@Composable
private fun ExamSectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 10.dp, bottom = 2.dp),
    )
}

@Composable
internal fun ExamCard(
    e: CampusExam,
    past: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
) {
    // 已结束考试的置灰平滑过渡
    val pastAlpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (past) 0.6f else 1f,
        animationSpec = AppMotion.effects(),
        label = "examPast",
    )
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val (pastelBg, pastelFg) = if (past) {
        stickerCardColor() to MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        courseBlockColors(2, dark)   // 橙色粉彩：与课程块同一套贴纸语言
    }
    StickerCard(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp)
            .alpha(pastAlpha),
        containerColor = pastelBg,
        shadowOffset = 2.dp,
        onClick = onClick,
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    examDateText(e),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (past) MaterialTheme.colorScheme.onSurfaceVariant else pastelFg,
                    modifier = Modifier.weight(1f),
                )
                val badge = when {
                    past -> "已结束"
                    e.method.isNotBlank() -> e.method
                    else -> ""
                }
                if (badge.isNotBlank()) {
                    if (past) {
                        Text(
                            badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        StickerBadge(badge)
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                e.courseName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = if (past) MaterialTheme.colorScheme.onSurface else pastelFg,
            )
            Text(
                examTimeText(e),
                style = MaterialTheme.typography.bodySmall,
                color = if (past) MaterialTheme.colorScheme.onSurfaceVariant
                else pastelFg.copy(alpha = 0.85f),
            )
            val place = examPlaceText(e)
            if (place.isNotBlank()) {
                Text(
                    place,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (past) MaterialTheme.colorScheme.onSurface else pastelFg,
                )
            }
            val meta = listOfNotNull(
                e.teacher.takeIf { it.isNotBlank() }?.let { "教师 $it" },
                e.credit.takeIf { it.isNotBlank() }?.let { "$it 学分" },
            ).joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(
                    meta,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (past) MaterialTheme.colorScheme.onSurfaceVariant
                    else pastelFg.copy(alpha = 0.8f),
                )
            }
        }
    }
}

internal fun examDateText(e: CampusExam): String =
    if (e.hasTime) FMT_EXAM_DATE.format(Instant.ofEpochMilli(e.startAt).atZone(ZONE_EXAM)) else "时间待定"

internal fun examTimeText(e: CampusExam): String =
    if (e.hasTime) {
        FMT_EXAM_HM.format(Instant.ofEpochMilli(e.startAt).atZone(ZONE_EXAM)) + "-" +
            FMT_EXAM_HM.format(Instant.ofEpochMilli(e.endAt).atZone(ZONE_EXAM))
    } else {
        e.timeText.ifBlank { "教务系统未给出时间" }
    }

internal fun examPlaceText(e: CampusExam): String {
    val place = listOf(e.campus, e.location).filter { it.isNotBlank() }.joinToString(" ")
    return when {
        place.isBlank() -> ""
        e.seat.isNotBlank() -> "$place · ${e.seat} 号"
        else -> place
    }
}
