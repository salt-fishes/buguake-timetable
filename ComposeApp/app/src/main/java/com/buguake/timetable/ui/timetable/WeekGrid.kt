package com.buguake.timetable.ui.timetable

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.buguake.timetable.data.EntryWithCourse
import com.buguake.timetable.data.SectionTime
import com.buguake.timetable.data.TimeUtils
import com.buguake.timetable.ui.theme.AppMotion
import com.buguake.timetable.ui.theme.Haptics
import com.buguake.timetable.ui.theme.courseBlockColors
import com.buguake.timetable.ui.theme.stickerBorderColor
import com.buguake.timetable.ui.theme.stickerShadowColor
import java.time.LocalDate
import kotlin.math.roundToInt
private val WEEKDAY_NAMES = listOf("一", "二", "三", "四", "五", "六", "日")

/** 课程类型 -> 表格标记符（与 PDF 图例一致）。 */
internal fun typeSymbol(type: String): String = when (type) {
    "讲课" -> "★"
    "实验" -> "○"
    "上机" -> "●"
    "实践" -> "◇"
    "集中实践" -> ":"
    else -> ""
}

@Composable
internal fun DayHeader(
    dayIndex: Int,
    date: LocalDate?,
    isToday: Boolean,
    modifier: Modifier = Modifier,
) {
    // 「今天」标识：圆圈弹入 + 文字颜色平滑过渡（翻页到今天所在周时有生命感）
    val cs = MaterialTheme.colorScheme
    val circleScale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (isToday) 1f else 0f,
        animationSpec = AppMotion.bouncy(),
        label = "todayCircle",
    )
    val weekdayColor by androidx.compose.animation.animateColorAsState(
        targetValue = if (isToday) cs.primary else cs.onSurfaceVariant,
        animationSpec = AppMotion.effects(),
        label = "todayWeekday",
    )
    val dayColor by androidx.compose.animation.animateColorAsState(
        targetValue = if (isToday) cs.onPrimaryContainer else cs.onSurfaceVariant,
        animationSpec = AppMotion.effects(),
        label = "todayDay",
    )
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            WEEKDAY_NAMES[dayIndex - 1],
            style = MaterialTheme.typography.labelMedium,
            color = weekdayColor,
        )
        Spacer(Modifier.height(2.dp))
        // 固定 28dp 高度：圆圈只在内部缩放出现，行高恒定——
        // 否则滑到含今天的周时表头行高突变，整个网格上下抖动
        Box(contentAlignment = Alignment.Center, modifier = Modifier.requiredSize(28.dp)) {
            if (circleScale > 0.01f) {
                Box(
                    Modifier
                        .size(28.dp)
                        .graphicsLayer {
                            scaleX = circleScale
                            scaleY = circleScale
                        }
                        // 今日徽标：荧光黄底 + 贴纸描边的圆徽章
                        .background(cs.primaryContainer, CircleShape)
                        .border(1.5.dp, com.buguake.timetable.ui.theme.stickerBorderColor(), CircleShape)
                )
            }
            Text(
                text = date?.dayOfMonth?.toString() ?: "",
                fontSize = 13.sp,
                fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                color = dayColor,
            )
        }
    }
}

@Composable
internal fun SectionAxis(
    sections: IntRange,
    sectionTimes: List<SectionTime>,
    modifier: Modifier = Modifier,
    // 考试周自动调整：被考试覆盖的节次行改显考试的真实时间区间（"HH:mm" to "HH:mm"）
    overrideTimes: Map<Int, Pair<String, String>> = emptyMap(),
) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        for (s in sections) {
            val t = sectionTimes.firstOrNull { it.section == s }
            val ov = overrideTimes[s]
            Column(
                modifier = Modifier.height(ROW_HEIGHT),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    s.toString(),
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                // 考试周自动调整：常规作息 ↔ 考试真实时间，文字交叉淡换
                androidx.compose.animation.AnimatedContent(
                    targetState = ov,
                    transitionSpec = {
                        (fadeIn(AppMotion.effectsFast()) togetherWith fadeOut(AppMotion.effectsFast()))
                    },
                    label = "axisTime",
                ) { o ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        when {
                            o != null -> {
                                Text(
                                    o.first,
                                    fontSize = 10.sp,
                                    lineHeight = 12.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    o.second,
                                    fontSize = 10.sp,
                                    lineHeight = 12.sp,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                            t != null -> {
                                Text(
                                    TimeUtils.hm(t.start),
                                    fontSize = 10.sp,
                                    lineHeight = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    TimeUtils.hm(t.end),
                                    fontSize = 10.sp,
                                    lineHeight = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun WeekGridPage(
    week: Int,
    allEntries: List<EntryWithCourse>,
    visibleDays: List<Int>,
    maxSection: Int,
    isCurrentWeek: Boolean,
    today: LocalDate,
    sectionTimes: List<SectionTime>,
    showNonCurrentWeek: Boolean,
    showTeacherOnBlock: Boolean,
    showLocationOnBlock: Boolean,
    onCourseClick: (EntryWithCourse) -> Unit,
    onMoveEntry: (EntryWithCourse, Int, Int, Int, Int) -> Unit,
    onAddAt: (day: Int, section: Int) -> Unit = { _, _ -> },  // 长按空白格添加课程
    tilt: Float = 0f,
) {
    val density = LocalDensity.current
    val rowHeightPx = with(density) { ROW_HEIGHT.toPx() }
    // 自定义时间段课次按作息表映射为重叠节次区间参与网格布局；
    // 完全落在网格外（无重叠）的条目不进网格，仅出现在今日页/详情
    val layoutEntries = remember(allEntries, sectionTimes) {
        allEntries.mapNotNull { it.withEffectiveSections(sectionTimes) }
    }
    // 拖拽状态：grab=手指抓取点（块内偏移），pointerLocal=手指当前块内位置（均为块局部像素）
    var drag by remember { mutableStateOf<GridDrag?>(null) }
    var gridCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var gridSize by remember { mutableStateOf(IntSize.Zero) }
    // 刚落位的块：唯一弹入一次（拖拽回弹动效）
    var bounceEntryId by remember { mutableStateOf<Long?>(null) }

    fun handleDragEnd() {
        val d = drag
        drag = null
        if (d == null || gridSize.width <= 0 || visibleDays.isEmpty()) return
        // 幽灵块左上角（网格像素坐标）
        val topLeft = d.ghostTopLeft()
        val colW = gridSize.width.toFloat() / visibleDays.size
        val start0 = d.entry.startSection ?: 1
        val end0 = d.entry.endSection ?: start0
        val dur = end0 - start0
        // 目标列按块中心 x；目标起始节按块顶 y 取整
        val dayIdx = ((topLeft.x + d.widthPx / 2) / colW).toInt()
            .coerceIn(0, visibleDays.size - 1)
        val newDay = visibleDays[dayIdx]
        var newStart = (topLeft.y / rowHeightPx).roundToInt() + 1
        newStart = newStart.coerceIn(1, (maxSection - dur).coerceAtLeast(1))
        // 冲突避让：与本周同天其他课程重叠时，向上/向下找最近空位
        fun conflicts(s: Int): Boolean = layoutEntries.any {
            it.entryId != d.entry.entryId && it.dayOfWeek == newDay && it.isInWeek(week) &&
                (it.startSection ?: 1) <= s + dur && (it.endSection ?: it.startSection ?: 1) >= s
        }
        val finalStart = if (!conflicts(newStart)) newStart else {
            var found = -1
            for (off in 1 until maxSection) {
                val up = newStart - off
                if (up >= 1 && !conflicts(up)) { found = up; break }
                val down = newStart + off
                if (down + dur <= maxSection && !conflicts(down)) { found = down; break }
            }
            found
        }
        if (finalStart >= 1) {
            bounceEntryId = d.entry.entryId  // 落位后目标块弹入一次
            onMoveEntry(d.entry, newDay, finalStart, finalStart + dur, week)
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned {
                gridCoords = it
                gridSize = it.size
            }
            // 长按空白格：按落点换算星期与节次，交给上层打开添加课程（预填时间）
            .pointerInput(visibleDays, maxSection) {
                detectTapGestures(onLongPress = { offset ->
                    if (visibleDays.isEmpty() || gridSize.width <= 0) return@detectTapGestures
                    val colW = gridSize.width.toFloat() / visibleDays.size
                    val dayIdx = (offset.x / colW).toInt().coerceIn(0, visibleDays.size - 1)
                    val section = (offset.y / rowHeightPx).toInt().coerceIn(0, maxSection - 1)
                    onAddAt(visibleDays[dayIdx], section + 1)
                })
            }
    ) {
        Row(Modifier.fillMaxSize()) {
            for (d in visibleDays) {
                val dayEntries = layoutEntries.filter { it.dayOfWeek == d }
                DayColumn(
                    dayEntries = dayEntries,
                    week = week,
                    maxSection = maxSection,
                    isToday = isCurrentWeek && today.dayOfWeek.value == d,
                    sectionTimes = sectionTimes,
                    showNonCurrentWeek = showNonCurrentWeek,
                    showTeacherOnBlock = showTeacherOnBlock,
                    showLocationOnBlock = showLocationOnBlock,
                    draggedEntryId = drag?.entry?.entryId,
                    bounceEntryId = bounceEntryId,
                    onDragStart = { entry, grab, blockCoords, sizePx ->
                        // 自定义时间段课次不可拖拽：拖拽落位写入的是节次坐标，会破坏真实时间语义
                        if (!entry.isCustomTime) {
                            // 块在网格内的位置用 localPositionOf 直接换算，
                            // 不经窗口坐标（窗口坐标不含链上 offset，会跳到列顶）
                            val grid = gridCoords
                            val originInGrid = if (grid != null && blockCoords.isAttached) {
                                grid.localPositionOf(blockCoords, Offset.Zero)
                            } else Offset.Zero
                            drag = GridDrag(
                                entry,
                                originInGrid,
                                grab,
                                grab,
                                sizePx.width.toFloat(),
                                sizePx.height.toFloat(),
                            )
                        }
                    },
                    onDragDelta = { pointerLocal ->
                        // 手指位置为块内绝对坐标，逐帧替换而非累计增量，保证严格跟手
                        drag?.let { drag = it.copy(pointerLocal = pointerLocal) }
                    },
                    onDragEnd = { handleDragEnd() },
                    onCourseClick = onCourseClick,
                    tilt = tilt,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }

        // 拖拽幽灵块：跟随手指浮于网格之上
        drag?.let { d ->
            DragGhost(drag = d)
        }
    }
}

/** 拖拽中的课程块（位置均为「网格」像素坐标系，不经窗口坐标换算）。 */
private data class GridDrag(
    val entry: EntryWithCourse,
    val blockOrigin: Offset,   // 拖起时块在网格中的位置
    val grab: Offset,          // 手指抓取点（块内偏移）
    val pointerLocal: Offset,  // 手指当前在块内的位置（每帧绝对替换）
    val widthPx: Float,
    val heightPx: Float,
) {
    /** 幽灵块左上角（网格 px）：保持抓取点相对块的位置不变。 */
    fun ghostTopLeft(): Offset = blockOrigin + pointerLocal - grab
}

@Composable
private fun DragGhost(
    drag: GridDrag,
) {
    val isDark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val (container, onContainer) = courseBlockColors(drag.entry.colorIndex, isDark)
    val borderColor = stickerBorderColor()
    val shadowColor = stickerShadowColor()
    val shape = RoundedCornerShape(8.dp)
    // 幽灵块严格跟手（逐帧绝对替换）；仅出现时轻微弹入做质感
    val target = drag.ghostTopLeft()
    val appear = remember { androidx.compose.animation.core.Animatable(0.92f) }
    LaunchedEffect(Unit) {
        appear.animateTo(
            1f,
            androidx.compose.animation.core.spring(
                stiffness = androidx.compose.animation.core.Spring.StiffnessMedium,
                dampingRatio = androidx.compose.animation.core.Spring.DampingRatioMediumBouncy,
            ),
        )
    }
    Box(
        Modifier
            .absoluteOffset { IntOffset(target.x.roundToInt(), target.y.roundToInt()) }
            .graphicsLayer {
                scaleX = appear.value
                scaleY = appear.value
            }
            .size(with(LocalDensity.current) { drag.widthPx.toDp() }, with(LocalDensity.current) { drag.heightPx.toDp() })
            .drawBehind {
                drawRoundRect(
                    color = shadowColor,
                    topLeft = Offset(3.dp.toPx(), 4.dp.toPx()),
                    size = Size(size.width, size.height),
                    cornerRadius = CornerRadius(8.dp.toPx()),
                )
            }
            .clip(shape)
            .background(container)
            .border(1.5.dp, borderColor, shape)
            .padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
        Text(
            text = drag.entry.courseName,
            color = onContainer,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun DayColumn(
    dayEntries: List<EntryWithCourse>,
    week: Int,
    maxSection: Int,
    isToday: Boolean,
    sectionTimes: List<SectionTime>,
    showNonCurrentWeek: Boolean,
    showTeacherOnBlock: Boolean,
    showLocationOnBlock: Boolean,
    draggedEntryId: Long?,
    bounceEntryId: Long?,
    onDragStart: (EntryWithCourse, Offset, LayoutCoordinates, IntSize) -> Unit,
    onDragDelta: (Offset) -> Unit,
    onDragEnd: () -> Unit,
    onCourseClick: (EntryWithCourse) -> Unit,
    tilt: Float = 0f,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier) {
        val colWidth = maxWidth

        // 去网格线：不画节次背景分隔线，课程块以贴纸形式直接落在纸面上

        // 课程块（先过滤掉不显示的，再冲突分槽，避免隐藏条目占槽位）
        val visibleEntries = remember(dayEntries, week, showNonCurrentWeek) {
            if (showNonCurrentWeek) dayEntries
            else dayEntries.filter { it.isInWeek(week) }
        }
        val clusters = remember(visibleEntries) { clusterByOverlap(visibleEntries) }
        for (cluster in clusters) {
            val slotCount = cluster.maxOf { it.second } + 1
            val cellW = colWidth / slotCount
            for ((entry, slot) in cluster) {
                // 块的布局坐标（拖拽起点换算用；localPositionOf 需要完整链坐标）
                var blockCoords by remember(entry.entryId) { mutableStateOf<LayoutCoordinates?>(null) }
                CourseBlock(
                    entry = entry,
                    showTeacher = showTeacherOnBlock,
                    showLocation = showLocationOnBlock,
                    dimmed = !entry.isInWeek(week),
                    isDragging = draggedEntryId == entry.entryId,
                    bounce = bounceEntryId == entry.entryId,
                    onDragStart = { grab ->
                        blockCoords?.let {
                            onDragStart(
                                entry, grab, it,
                                IntSize(it.size.width, it.size.height),
                            )
                        }
                    },
                    onDragDelta = onDragDelta,
                    onDragEnd = onDragEnd,
                    tilt = tilt,
                    // 四周留距：块与块/网格线之间保留 2dp 间隙
                    modifier = Modifier
                        .offset(x = cellW * slot + 2.dp, y = blockTop(entry) + 3.dp)
                        .width(cellW - 4.dp)
                        .height(blockHeight(entry) - 6.dp)
                        .onGloballyPositioned { blockCoords = it },
                    onClick = { onCourseClick(entry) },
                )
            }
        }

        // 当前时间指示（仅今日列）：贴在正在上课的课程卡片右侧
        if (isToday) {
            NowIndicator(
                sectionTimes = sectionTimes,
                maxSection = maxSection,
                week = week,
                clusters = clusters,
                colWidth = colWidth,
                modifier = Modifier.align(Alignment.TopStart),
            )
        }
    }
}

private fun blockTop(e: EntryWithCourse) =
    ((((e.startSection ?: 1) - 1) * ROW_HEIGHT.value) + 1f).dp

private fun blockHeight(e: EntryWithCourse) =
    (((e.endSection ?: e.startSection ?: 1) - (e.startSection ?: 1) + 1) * ROW_HEIGHT.value - 2f).dp

/** 重叠课程聚类：返回若干簇，每簇为 (entry, 槽位)。 */
private fun clusterByOverlap(
    entries: List<EntryWithCourse>
): List<List<Pair<EntryWithCourse, Int>>> {
    val sorted = entries.sortedBy { it.startSection ?: 99 }
    val clusters = mutableListOf<MutableList<EntryWithCourse>>()
    for (e in sorted) {
        val c = clusters.lastOrNull()
        if (c != null && c.any { it.overlaps(e) }) c.add(e) else clusters.add(mutableListOf(e))
    }
    return clusters.map { members ->
        val placed = mutableListOf<Pair<EntryWithCourse, Int>>()
        for (e in members.sortedBy { it.startSection ?: 99 }) {
            var slot = 0
            while (placed.any { (other, s) -> s == slot && other.overlaps(e) }) slot++
            placed.add(e to slot)
        }
        placed
    }
}

@Composable
private fun CourseBlock(
    entry: EntryWithCourse,
    showTeacher: Boolean = true,
    showLocation: Boolean = true,
    dimmed: Boolean,
    onClick: () -> Unit,
    isDragging: Boolean = false,
    bounce: Boolean = false,
    onDragStart: ((Offset) -> Unit)? = null,
    onDragDelta: ((Offset) -> Unit)? = null,   // 参数 = 手指在本块内的位置（绝对坐标）
    onDragEnd: (() -> Unit)? = null,
    tilt: Float = 0f,                           // 纸面受力：投影方向随手持倾角微动（度）
    modifier: Modifier = Modifier,
) {
    // 课程块颜色：固定粉彩色板（亮暗自动适配）——始终使用贴纸粉彩块
    val isDarkTheme = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val (container, onContainer) = courseBlockColors(entry.colorIndex, isDarkTheme)
    // 课程名按块宽自适应：保证每行约显示三个字（参考主流课表排版）
    // 按压：触点方向 + 非对称收尾 + 保持到落位（项 2/3/5）
    var pressed by remember(entry.entryId) { mutableStateOf(false) }
    // 落位弹入期间继续按着：松手不再「先复原、再自己飞」
    var settling by remember(entry.entryId) { mutableStateOf(false) }
    // 触点相对块中心的归一化偏移（-1..1）：驱动按压方向与硬投影方向
    var touch by remember(entry.entryId) { mutableStateOf(Offset.Zero) }
    var blockSizePx by remember(entry.entryId) { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val smoothTouch by androidx.compose.animation.core.animateOffsetAsState(
        targetValue = touch,
        animationSpec = AppMotion.spatialFast(),
        label = "blockTouch",
    )
    val pressActive = pressed || isDragging || settling
    // 近手侧压缩、远手侧等量拉伸：靠 transformOrigin 偏向触点实现（等比缩放做不到）
    val pressScaleX by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressActive) 1f - 0.015f * kotlin.math.abs(smoothTouch.x) else 1f,
        animationSpec = AppMotion.squishX(),
        label = "blockPressX",
    )
    val pressScaleY by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressActive) 1f - 0.015f * kotlin.math.abs(smoothTouch.y) else 1f,
        animationSpec = AppMotion.squishY(),
        label = "blockPressY",
    )
    val pressProgress by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressActive) 1f else 0f,
        animationSpec = AppMotion.effectsFast(),
        label = "blockPressProgress",
    )

    fun normalizeTouch(p: Offset): Offset {
        val w = blockSizePx.width
        val h = blockSizePx.height
        if (w <= 0 || h <= 0) return Offset.Zero
        return Offset(
            ((p.x - w / 2f) / (w / 2f)).coerceIn(-1f, 1f),
            ((p.y - h / 2f) / (h / 2f)).coerceIn(-1f, 1f),
        )
    }
    // 拖拽中原块 / 非本周淡化：透明度平滑过渡
    val blockAlpha by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (isDragging) 0.25f else if (dimmed) 0.38f else 1f,
        animationSpec = AppMotion.effects(),
        label = "blockAlpha",
    )
    // 拖拽落位回弹：仅拖拽落地的目标块弹入一次（0.92→1）
    val bounceScale = remember(entry.entryId) { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(bounce) {
        if (bounce) {
            // 落位弹入期间保持按压力，弹完才松手（项 2）
            settling = true
            bounceScale.snapTo(0.92f)
            bounceScale.animateTo(
                1f,
                AppMotion.bouncy(),
            )
            settling = false
        }
    }
    val scaleModifier = Modifier.graphicsLayer {
        scaleX = pressScaleX * bounceScale.value
        scaleY = pressScaleY * bounceScale.value
        // 支点偏向触点：近手侧先陷、远手侧略翘；按中心则接近等比
        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(
            0.5f + smoothTouch.x * 0.10f,
            0.5f + smoothTouch.y * 0.10f,
        )
    }
    // 长按拖拽换位置（与单击手势独立：短按点击、长按拖起）
    val hapticContext = androidx.compose.ui.platform.LocalContext.current
    val dragModifier = if (onDragStart != null && onDragDelta != null) {
        Modifier.pointerInput(entry.entryId) {
            detectDragGesturesAfterLongPress(
                onDragStart = { pos ->
                    Haptics.tick(hapticContext)  // 课程拖起触感
                    touch = normalizeTouch(pos)
                    onDragStart?.invoke(pos)
                },
                onDrag = { change, _ ->
                    change.consume()
                    // 绝对坐标：每次上报手指在块内的位置，避免增量累计漂移
                    touch = normalizeTouch(change.position)
                    onDragDelta?.invoke(change.position)
                },
                onDragEnd = {
                    touch = Offset.Zero
                    onDragEnd?.invoke()
                },
                onDragCancel = {
                    touch = Offset.Zero
                    onDragEnd?.invoke()
                },
            )
        }
    } else Modifier
    val gestureModifier = Modifier.pointerInput(entry.entryId) {
        detectTapGestures(
            onPress = { pos ->
                pressed = true
                touch = normalizeTouch(pos)
                try {
                    awaitRelease()
                } finally {
                    pressed = false
                    touch = Offset.Zero
                }
            },
            onTap = { onClick() },
        )
    }
    val blockShape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp)
    val borderColor = com.buguake.timetable.ui.theme.stickerBorderColor()
    val shadowColor = com.buguake.timetable.ui.theme.stickerShadowColor()
    BoxWithConstraints(
        modifier = modifier
            .padding(horizontal = 2.dp)
            .alpha(blockAlpha)
            .then(scaleModifier)
            .then(dragModifier)
            .onGloballyPositioned { blockSizePx = it.size }
            // 贴纸块：2dp 硬投影 + 1.5dp 描边（去网格线后由块体自身勾勒轮廓）
            .drawBehind {
                // 项 5：硬投影朝手指反方向偏移并加长（2dp → 最长 5dp），
                // 不画高光——「被捏离纸面」的证据只有投影的方向与长度。
                // 项 6：基准 45° 再叠加手持倾角（限幅 ±6°），全页投影一致微动。
                val rad = Math.toRadians(tilt.toDouble())
                val cos = kotlin.math.cos(rad).toFloat()
                val sin = kotlin.math.sin(rad).toFloat()
                val baseX = 2.dp.toPx()
                val baseY = 2.dp.toPx()
                val k = pressProgress
                drawRoundRect(
                    color = shadowColor,
                    topLeft = Offset(
                        (baseX * cos - baseY * sin) - smoothTouch.x * 3.dp.toPx() * k,
                        (baseX * sin + baseY * cos) - smoothTouch.y * 3.dp.toPx() * k,
                    ),
                    size = Size(size.width, size.height),
                    cornerRadius = CornerRadius(8.dp.toPx()),
                )
            }
            .background(container, blockShape)
            .border(1.5.dp, borderColor, blockShape)
            .clip(blockShape)
            .then(gestureModifier)
            .padding(horizontal = 2.dp, vertical = 4.dp)
    ) {
        // 课程名按块宽自适应：显示周末（7 列）时列宽只有约 49dp，旧公式会把字号压到约 10sp。
        // 改为按「一行约 3.3 字」换算并抬高下限（10.5sp），窄列下课程名约 12sp、副信息约 9.8sp。
        val nameSize = (maxWidth.value / 3.35f).coerceIn(10.5f, 14f)
        // 单节块更矮：收紧行数、行距与行间隔，避免文字被块底硬切（省略号收尾）
        val shortBlock = maxHeight < 84.dp
        val nameMaxLines = if (shortBlock) 2 else 3
        val metaMaxLines = if (shortBlock) 1 else 2
        val nameLineHeight = if (shortBlock) nameSize * 1.15f else nameSize * 1.22f
        val metaLineHeight = if (shortBlock) nameSize * 0.92f else nameSize * 0.98f
        // 类型标记放进副信息行，不再拼在课程名后把名字多挤出一行
        val symbol = typeSymbol(entry.type)
        val location = condensedLocation(entry)
        val t = if (showTeacher) entry.teacher else ""
        val l = if (showLocation) location else ""
        // 显示周末（7 列）时块内可用宽约 40dp：类型符号后省略空格，避免三字姓名被拆成两行
        val narrowBlock = maxWidth < 44.dp
        val meta = buildString {
            if (symbol.isNotBlank()) append(symbol).append(if (narrowBlock) "" else " ")
            if (t.isNotBlank()) append(t)
            if (l.isNotBlank()) append(if (t.isNotBlank()) " " else "").append(l)
        }.trim()
        Column {
            Text(
                text = entry.courseName,
                fontSize = nameSize.sp,
                fontWeight = FontWeight.SemiBold,
                color = onContainer,
                lineHeight = nameLineHeight.sp,
                overflow = TextOverflow.Ellipsis,
                maxLines = nameMaxLines,
            )
            if (meta.isNotEmpty()) {
                Spacer(Modifier.height(if (shortBlock) 1.dp else 2.dp))
                Text(
                    text = meta,
                    fontSize = (nameSize * 0.82f).coerceAtLeast(10.5f).sp,
                    color = onContainer.copy(alpha = 0.85f),
                    lineHeight = metaLineHeight.sp,
                    maxLines = metaMaxLines,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** 压缩地点：楼号与场地重复时去重（环宇楼 + 环宇楼A404 → 环宇楼A404）；未排地点只留原文。 */
private fun condensedLocation(e: EntryWithCourse): String {
    if (e.room.isBlank() || e.room == "未排地点") return e.room.ifBlank { e.building.ifBlank { e.campus } }
    val buildingPart = if (!e.room.contains(e.building)) e.building else ""
    return listOf(buildingPart, e.room).filter { it.isNotBlank() }.joinToString("")
}

/**
 * 当前时间指示（今日列）：每分钟自动更新，位置平滑游走。
 *
 * 几何：向左指的三角形（◀），左顶点（顶角）恰好点在正在上课的课程卡片右边缘上，
 * 三角形主体向右伸出卡片外侧；不在上课时退化为贴在今日列右边界，仍以顶角接触边界。
 */
@Composable
private fun NowIndicator(
    sectionTimes: List<SectionTime>,
    maxSection: Int,
    week: Int,
    clusters: List<List<Pair<EntryWithCourse, Int>>>,
    colWidth: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
) {
    val now = com.buguake.timetable.ui.theme.rememberNowMinute()
    val nowMinutes = now.hour * 60 + now.minute
    val first = sectionTimes.firstOrNull() ?: return
    val last = sectionTimes.lastOrNull() ?: return
    val firstM = first.start.hour * 60 + first.start.minute
    val lastM = last.end.hour * 60 + last.end.minute
    if (nowMinutes < firstM || nowMinutes > lastM) return

    var yRatio = 0f
    for (i in sectionTimes.indices) {
        val st = sectionTimes[i]
        if (st.section > maxSection) break
        val sM = st.start.hour * 60 + st.start.minute
        val eM = st.end.hour * 60 + st.end.minute
        if (nowMinutes <= eM) {
            yRatio = if (nowMinutes >= sM) {
                (st.section - 1) + (nowMinutes - sM).toFloat() / (eM - sM).toFloat()
            } else {
                (st.section - 1).toFloat()
            }
            break
        }
    }
    // 分钟跳变时平滑游走，不再瞬移
    val animatedRatio by androidx.compose.animation.core.animateFloatAsState(
        targetValue = yRatio.coerceIn(0f, maxSection.toFloat()),
        animationSpec = AppMotion.spatialFast(),
        label = "nowIndicatorY",
    )
    val y = (animatedRatio * ROW_HEIGHT.value).dp

    // 找到此刻正在上的课（本周条目），取最右侧槽位的卡片右边缘作为顶角锚点；
    // 课程卡片视觉右边缘 = cellW * (slot + 1) - 4dp（与 CourseBlock 的 2dp 外边距 + 2dp 内边距一致）
    val active = clusters.asSequence()
        .flatten()
        .filter { (entry, _) ->
            if (!entry.isInWeek(week)) return@filter false
            val range = entry.minutesOfDay(sectionTimes) ?: return@filter false
            nowMinutes >= range.first && nowMinutes < range.second
        }
        .maxByOrNull { it.second }
    val anchorX = if (active != null) {
        val (entry, slot) = active
        val cluster = clusters.firstOrNull { c -> c.any { it.first.entryId == entry.entryId } }
        val slotCount = (cluster?.maxOfOrNull { it.second } ?: slot) + 1
        val cellW = colWidth / slotCount
        cellW * (slot + 1) - 4.dp
    } else {
        // 课间 / 无课时：顶角贴在今日列右边界
        colWidth
    }

    // 用今日 accent（红）与表头的今日高亮同色，避免被当成杂线
    val lineColor = MaterialTheme.colorScheme.error
    val triangleHalf = 6.dp
    val triangleWidth = 7.dp
    Canvas(
        modifier
            .offset(
                x = anchorX,
                y = (y - triangleHalf).coerceAtLeast(0.dp),
            )
            .size(width = triangleWidth, height = triangleHalf * 2),
    ) {
        // 左顶点 (0, h/2) 为顶角，主体向右展开
        val triangle = Path().apply {
            moveTo(0f, size.height / 2f)
            lineTo(size.width, 0f)
            lineTo(size.width, size.height)
            close()
        }
        drawPath(triangle, color = lineColor)
    }
}
