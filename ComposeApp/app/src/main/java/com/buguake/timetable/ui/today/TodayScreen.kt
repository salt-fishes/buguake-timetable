package com.buguake.timetable.ui.today

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.buguake.timetable.data.EntryWithCourse
import com.buguake.timetable.data.ScheduleSettings
import com.buguake.timetable.data.TimeUtils
import com.buguake.timetable.data.WEEKDAY_FULL_NAMES
import com.buguake.timetable.data.WeekCalculator
import com.buguake.timetable.ui.theme.AppMotion
import com.buguake.timetable.ui.theme.RollingNumber
import com.buguake.timetable.ui.theme.SketchAdd
import com.buguake.timetable.ui.theme.SketchCalendar
import com.buguake.timetable.ui.theme.SketchSend
import com.buguake.timetable.ui.theme.StickerBadge
import com.buguake.timetable.ui.theme.StickerButton
import com.buguake.timetable.ui.theme.StickerButtonVariant
import com.buguake.timetable.ui.theme.StickerCard
import com.buguake.timetable.ui.theme.StickerIconTile
import com.buguake.timetable.ui.theme.animateFadeAlpha
import com.buguake.timetable.ui.theme.courseBlockColors
import com.buguake.timetable.ui.theme.rememberNowMinute
import com.buguake.timetable.ui.theme.stickerBorderColor
import java.time.LocalDate
import java.time.LocalTime


/** 今日页：本周进度 Hero 贴纸卡 + 下一节课倒计时 + 今日课程贴纸时间轴。 */
@Composable
fun TodayScreen(
    entries: List<EntryWithCourse>,
    settings: ScheduleSettings,
    onCourseClick: (EntryWithCourse) -> Unit = {},
    onImportClick: () -> Unit = {},
    onAddClick: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val today = remember { LocalDate.now() }
    val currentWeek = remember(settings.semesterStart) {
        WeekCalculator.currentWeek(settings.semesterStartDate, today)
    }
    val todayEntries = remember(entries, currentWeek, today, settings.sectionTimes) {
        entries
            .filter { it.dayOfWeek == today.dayOfWeek.value && it.isInWeek(currentWeek) }
            .sortedBy { it.minutesOfDay(settings.sectionTimes)?.first ?: 99 * 60 }
    }
    val tomorrow = remember(today) { today.plusDays(1) }
    val tomorrowWeek = remember(settings.semesterStart, tomorrow) {
        WeekCalculator.currentWeek(settings.semesterStartDate, tomorrow)
    }
    val tomorrowTimes = remember(settings.sectionTimes, settings.comboRules, tomorrow) {
        settings.sectionTimesOn(tomorrow)
    }
    val tomorrowEntries = remember(entries, tomorrowWeek, tomorrow, tomorrowTimes) {
        entries
            .filter { it.dayOfWeek == tomorrow.dayOfWeek.value && it.isInWeek(tomorrowWeek) }
            .sortedBy { it.minutesOfDay(tomorrowTimes)?.first ?: 99 * 60 }
    }
    val now = rememberNowMinute()  // 每分钟自动更新
    val nowMinutes = now.hour * 60 + now.minute

    val ongoing = todayEntries.firstOrNull { e ->
        val span = e.minutesOfDay(settings.sectionTimes)?.let { (s, en) -> s..en }
            ?: return@firstOrNull false
        nowMinutes in span
    }
    val next = todayEntries.firstOrNull { e ->
        val sM = e.minutesOfDay(settings.sectionTimes)?.first ?: 24 * 60
        sM > nowMinutes
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // ---- 页头：日期大字 + 星期副行 + 周次贴纸徽章 ----
        item {
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "${today.monthValue} 月 ${today.dayOfMonth} 日",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        WEEKDAY_FULL_NAMES[today.dayOfWeek.value - 1],
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                if (currentWeek >= 1) {
                    StickerBadge("第 $currentWeek 周")
                } else {
                    StickerBadge("未开学")
                }
            }
        }

        when {
            // 还没有任何课程：引导导入 / 手动添加，而不是冷冰冰的「今天没有课」
            entries.isEmpty() -> item {
                var shown by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { shown = true }
                androidx.compose.animation.AnimatedVisibility(
                    visible = shown,
                    enter = fadeIn(AppMotion.effects()) +
                        slideInVertically(AppMotion.spatial()) { it / 10 },
                ) {
                    NoTimetableCard(onImportClick = onImportClick, onAddClick = onAddClick)
                }
            }
            todayEntries.isEmpty() -> item {
                var shown by remember { mutableStateOf(false) }
                LaunchedEffect(Unit) { shown = true }
                androidx.compose.animation.AnimatedVisibility(
                    visible = shown,
                    enter = fadeIn(AppMotion.effects()) +
                        slideInVertically(AppMotion.spatial()) { it / 10 },
                ) {
                    EmptyTodayCard(
                        tomorrowLabel = WEEKDAY_FULL_NAMES[tomorrow.dayOfWeek.value - 1],
                        tomorrowEntries = tomorrowEntries,
                        tomorrowTimes = tomorrowTimes,
                    )
                }
            }
            else -> {
                // 正在上课 / 下一节课：课程边界跨过时平滑滑动切换，而不是硬切
                item {
                    androidx.compose.animation.AnimatedContent(
                        targetState = ongoing,
                        transitionSpec = {
                            val move = AppMotion.spatial<androidx.compose.ui.unit.IntOffset>()
                            if (targetState != null && initialState == null) {
                                (slideInVertically(move) { it / 3 } + fadeIn(AppMotion.effectsFast()))
                                    .togetherWith(fadeOut(AppMotion.effectsFast()))
                            } else if (targetState == null) {
                                fadeIn(AppMotion.effectsFast()).togetherWith(
                                    slideOutVertically(move) { -it / 3 } +
                                        fadeOut(AppMotion.effectsFast())
                                )
                            } else {
                                (slideInHorizontally(move) { it / 4 } + fadeIn(AppMotion.effectsFast()))
                                    .togetherWith(
                                        slideOutHorizontally(move) { -it / 4 } +
                                            fadeOut(AppMotion.effectsFast())
                                    )
                            }
                        },
                        label = "ongoingHero",
                    ) { e ->
                        e?.let { OngoingCard(it, settings, nowMinutes, onClick = { onCourseClick(it) }) }
                    }
                }
                item {
                    androidx.compose.animation.AnimatedContent(
                        targetState = next,
                        transitionSpec = {
                            val move = AppMotion.spatial<androidx.compose.ui.unit.IntOffset>()
                            if (targetState != null && initialState == null) {
                                (slideInVertically(move) { it / 3 } + fadeIn(AppMotion.effectsFast()))
                                    .togetherWith(fadeOut(AppMotion.effectsFast()))
                            } else if (targetState == null) {
                                fadeIn(AppMotion.effectsFast()).togetherWith(
                                    fadeOut(AppMotion.effectsFast())
                                )
                            } else {
                                (slideInHorizontally(move) { it / 4 } + fadeIn(AppMotion.effectsFast()))
                                    .togetherWith(
                                        slideOutHorizontally(move) { -it / 4 } +
                                            fadeOut(AppMotion.effectsFast())
                                    )
                            }
                        },
                        label = "nextHero",
                    ) { e ->
                        e?.let { n ->
                            if (ongoing == null || ongoing.entryId != n.entryId) {
                                NextCard(n, settings, nowMinutes, onClick = { onCourseClick(n) })
                            }
                        }
                    }
                }
                item {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                    ) {
                        Box(
                            Modifier
                                .width(5.dp)
                                .height(18.dp)
                                .clip(RoundedCornerShape(99.dp))
                                .background(com.buguake.timetable.ui.theme.Highlight)
                                .border(1.5.dp, stickerBorderColor(), RoundedCornerShape(99.dp))
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "今日课程",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "${todayEntries.size} 节",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(todayEntries, key = { it.entryId }) { e ->
                    TimelineCard(
                        e = e,
                        settings = settings,
                        nowMinutes = nowMinutes,
                        onClick = { onCourseClick(e) },
                        modifier = Modifier.animateItem(),
                    )
                }
            }
        }
    }
}

/** 首次无课表：引导导入教务课表或手动添加第一门课。 */
@Composable
private fun NoTimetableCard(
    onImportClick: () -> Unit,
    onAddClick: () -> Unit,
) {
    StickerCard(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        shadowOffset = 4.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
            val (tileBg, tileFg) = courseBlockColors(0, dark)
            StickerIconTile(
                icon = SketchCalendar,
                containerColor = tileBg,
                contentColor = tileFg,
                size = 62.dp,
            )
            Spacer(Modifier.height(14.dp))
            Text(
                "还没有课表",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "导入教务课表，或先手动添加第一门课",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(18.dp))
            StickerButton(
                text = "导入课表",
                onClick = onImportClick,
                icon = SketchSend,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            StickerButton(
                text = "手动添加课程",
                onClick = onAddClick,
                icon = SketchAdd,
                variant = StickerButtonVariant.Secondary,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** 今日无课空态：贴纸卡片 + 明日预告。 */
@Composable
private fun EmptyTodayCard(
    tomorrowLabel: String,
    tomorrowEntries: List<EntryWithCourse>,
    tomorrowTimes: List<com.buguake.timetable.data.SectionTime>,
) {
    StickerCard(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        shadowOffset = 3.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val (tileBg, tileFg) = courseBlockColors(0, MaterialTheme.colorScheme.surface.luminance() < 0.5f)
            StickerIconTile(
                icon = SketchCalendar,
                containerColor = tileBg,
                contentColor = tileFg,
                size = 58.dp,
            )
            Spacer(Modifier.height(14.dp))
            Text(
                "今天没有课",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "好好休息，或者安排点自己的事",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .border(1.5.dp, stickerBorderColor(), RoundedCornerShape(12.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
            ) {
                Text(
                    "明天 · $tomorrowLabel",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(4.dp))
                val first = tomorrowEntries.firstOrNull()
                if (first != null) {
                    val span = first.minutesOfDay(tomorrowTimes)
                    val start = span?.let { TimeUtils.hm(LocalTime.of(it.first / 60, it.first % 60)) }
                    Text(
                        buildString {
                            append("有 ${tomorrowEntries.size} 节课，第一节 ")
                            append(first.courseName)
                            if (start != null) append(" $start 开始")
                        },
                        style = MaterialTheme.typography.bodyMedium,
                    )
                } else {
                    Text(
                        "明天也没有课",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun OngoingCard(
    e: EntryWithCourse,
    settings: ScheduleSettings,
    nowMinutes: Int,
    onClick: () -> Unit,
) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val (container, onContainer) = courseBlockColors(e.colorIndex, dark)
    val span = e.minutesOfDay(settings.sectionTimes)
    StickerCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = container,
        shadowOffset = 4.dp,
        onClick = onClick,
    ) {
        Column(Modifier.fillMaxWidth().padding(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StickerBadge("正在上课")
                Spacer(Modifier.weight(1f))
                if (span != null) {
                    Text(
                        "${TimeUtils.hm(LocalTime.of(span.first / 60, span.first % 60))} – " +
                            TimeUtils.hm(LocalTime.of(span.second / 60, span.second % 60)),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = onContainer.copy(alpha = 0.85f),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                e.courseName,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = onContainer,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                buildString {
                    append(e.shortLocation.ifBlank { "未排地点" })
                    if (e.teacher.isNotBlank()) append(" · ").append(e.teacher)
                },
                style = MaterialTheme.typography.bodyMedium,
                color = onContainer.copy(alpha = 0.85f),
                modifier = Modifier.padding(top = 2.dp),
            )
            if (span != null) {
                val fraction = ((nowMinutes - span.first).toFloat() / (span.second - span.first))
                    .coerceIn(0f, 1f)
                // 进度条平滑流动，剩余分钟数字滚动；单调规格禁止弹簧冲过 100%
                val animatedFraction by androidx.compose.animation.core.animateFloatAsState(
                    targetValue = fraction,
                    animationSpec = AppMotion.monotonic(),
                    label = "classProgress",
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 14.dp)
                        .height(10.dp)
                        .clip(RoundedCornerShape(99.dp))
                        .background(onContainer.copy(alpha = 0.18f)),
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth(animatedFraction)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(99.dp))
                            .background(onContainer),
                    )
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(top = 6.dp),
                ) {
                    Text(
                        "还剩 ",
                        style = MaterialTheme.typography.labelMedium,
                        color = onContainer.copy(alpha = 0.85f),
                    )
                    RollingNumber(
                        value = (span.second - nowMinutes).coerceAtLeast(0),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = onContainer,
                    )
                    Text(
                        " 分钟 · ${TimeUtils.hm(LocalTime.of(span.second / 60, span.second % 60))} 下课",
                        style = MaterialTheme.typography.labelMedium,
                        color = onContainer.copy(alpha = 0.85f),
                    )
                }
            }
        }
    }
}

@Composable
private fun NextCard(
    e: EntryWithCourse,
    settings: ScheduleSettings,
    nowMinutes: Int,
    onClick: () -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val sM = e.minutesOfDay(settings.sectionTimes)?.first ?: 24 * 60
    val dark = cs.surface.luminance() < 0.5f
    val (tileBg, tileFg) = courseBlockColors(e.colorIndex, dark)
    StickerCard(
        modifier = Modifier.fillMaxWidth(),
        shadowOffset = 3.dp,
        onClick = onClick,
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "下一节课",
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onSurfaceVariant,
                )
                Spacer(Modifier.weight(1f))
                if (sM > nowMinutes) {
                    StickerBadge("${sM - nowMinutes} 分钟后")
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                // 课程首字贴纸块：与课表课程块同色
                val tileShape = RoundedCornerShape(10.dp)
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(tileShape)
                        .background(tileBg)
                        .border(1.5.dp, stickerBorderColor(), tileShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        e.courseName.take(1),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = tileFg,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        e.courseName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        buildString {
                            append(sectionLabel(e)).append(" · ")
                            append(e.shortLocation.ifBlank { "未排地点" })
                            if (e.teacher.isNotBlank()) append(" · ").append(e.teacher)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = cs.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun TimelineCard(
    e: EntryWithCourse,
    settings: ScheduleSettings,
    nowMinutes: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val span = e.minutesOfDay(settings.sectionTimes)
    val endMinutes = span?.second ?: 0
    val finished = span != null && nowMinutes > endMinutes
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val (container, onContainer) = courseBlockColors(e.colorIndex, dark)
    StickerCard(
        modifier = modifier
            .fillMaxWidth()
            .alpha(animateFadeAlpha(if (finished) 0.55f else 1f)),
        containerColor = container,
        shadowOffset = 2.dp,
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.width(48.dp),
            ) {
                span?.let {
                    Text(
                        TimeUtils.hm(LocalTime.of(it.first / 60, it.first % 60)),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = onContainer,
                    )
                    Text(
                        TimeUtils.hm(LocalTime.of(it.second / 60, it.second % 60)),
                        style = MaterialTheme.typography.labelSmall,
                        color = onContainer.copy(alpha = 0.75f),
                    )
                }
            }
            Box(
                Modifier
                    .padding(horizontal = 10.dp)
                    .width(3.dp)
                    .height(34.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(onContainer.copy(alpha = 0.35f))
            )
            Column(Modifier.weight(1f)) {
                Text(
                    e.courseName,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = onContainer,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    buildString {
                        append(sectionLabel(e)).append(" · ")
                        append(e.shortLocation.ifBlank { "未排地点" })
                        if (e.teacher.isNotBlank()) append(" · ").append(e.teacher)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = onContainer.copy(alpha = 0.82f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (finished) {
                Spacer(Modifier.width(8.dp))
                Text(
                    "已结束",
                    style = MaterialTheme.typography.labelSmall,
                    color = onContainer.copy(alpha = 0.8f),
                )
            }
        }
    }
}

private fun sectionLabel(e: EntryWithCourse): String =
    if (e.sectionRangeLabel.isBlank()) "" else e.sectionRangeLabel
