package com.buguake.timetable.ui.timetable

import com.buguake.timetable.ui.theme.*

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.graphics.asImageBitmap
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
import com.buguake.timetable.ui.theme.AppMotion
import com.buguake.timetable.campus.ui.toTimetableEntry
import com.buguake.timetable.data.EntryWithCourse
import com.buguake.timetable.data.OtherCourseEntity
import com.buguake.timetable.data.ScheduleRepository
import com.buguake.timetable.data.ScheduleSettings
import com.buguake.timetable.data.SectionTime
import com.buguake.timetable.data.SettingsRepository
import com.buguake.timetable.data.TimeUtils
import com.buguake.timetable.data.WeekCalculator
import com.buguake.timetable.ui.theme.Haptics
import com.buguake.timetable.ui.theme.courseBlockColors
import com.buguake.timetable.ui.theme.courseBlockColorsDynamic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import kotlin.math.roundToInt
import java.time.LocalTime

internal val ROW_HEIGHT = 56.dp
internal val AXIS_WIDTH = 46.dp

// 翻页范围余量：HorizontalPager 需要有限页数，向前/向后放宽到实际用不到的边界，
// 视觉效果即「翻页不做限制」
private const val WEEK_PAGE_FLOOR = -260
private const val WEEK_PAGE_CEIL_EXTRA = 104


/** 课表页：第 N 周标题 + 网格（可隐藏周末）+ 左右滑动切周。 */
@OptIn(
    ExperimentalMaterial3Api::class,
    ExperimentalFoundationApi::class
)
@Composable
fun TimetableScreen(
    entries: List<EntryWithCourse>,
    otherCourses: List<OtherCourseEntity> = emptyList(),
    settings: ScheduleSettings,
    onCourseClick: (EntryWithCourse) -> Unit,
    onShowSnackbar: (String) -> Unit,
    onImportClick: () -> Unit = {},
    onAddClick: () -> Unit = {},
    onAddAt: (day: Int, section: Int) -> Unit = { _, _ -> },  // 长按网格空白处添加课程
    onMoveEntry: (EntryWithCourse, Int, Int, Int, Int) -> Unit = { _, _, _, _, _ -> },
    timetables: List<TimetableInfo> = emptyList(),
    onSwitchTimetable: (Long) -> Unit = {},
    onNewTimetable: () -> Unit = {},   // 自动新建未命名课表并进入导入流程
    onOpenManage: () -> Unit = {},
    onOpenMoveCourse: () -> Unit = {},  // 打开按天调课页
    modifier: Modifier = Modifier,
) {
    val today = remember { LocalDate.now() }
    val semesterStart = settings.semesterStartDate
    val context = androidx.compose.ui.platform.LocalContext.current
    // 纸面受力（项 6）：仅课表页前台注册加速度计，默认关；离开页面自动注销
    val tilt = com.buguake.timetable.ui.theme.rememberTiltDegrees(settings.motionTilt)
    // 教务系统读取的考试合并进课表网格：负数 id 与真实课程条目区分；
    // 设置里关掉「首页显示考试」则完全不加载。
    // 读取涉及偏好 + Keystore 解密 + JSON，异步化避免落在首帧组合期（v1.6 P0-2）；
    // 未就绪前为 null，考试叠加晚一拍出现，不影响课程网格首帧。
    val examBundle by produceState<com.buguake.timetable.campus.exam.CampusExamBundle?>(null, settings.showExamsOnHome) {
        if (!settings.showExamsOnHome) return@produceState
        value = withContext(Dispatchers.IO) {
            com.buguake.timetable.campus.CampusStore.getInstance(context).loadExams()
        }
    }
    val examPairs = remember(examBundle, semesterStart, settings.showExamsOnHome) {
        if (semesterStart == null || !settings.showExamsOnHome) emptyList()
        else examBundle?.exams.orEmpty().filter { it.hasTime }.mapIndexed { i, e ->
            val week = com.buguake.timetable.campus.ui.weekIndex(
                com.buguake.timetable.campus.ui.dateOf(e), semesterStart,
            )
            e.toTimetableEntry(week, -(i.toLong() + 1)) to e
        }
    }
    val examEntries = examPairs.map { it.first }
    // 展示中的周是否包含今天
    fun weekContainsToday(w: Int): Boolean {
        val start = semesterStart?.let { WeekCalculator.mondayOfWeek(it, w) } ?: return false
        return !today.isBefore(start) && today.isBefore(start.plusDays(7))
    }
    val rawCurrentWeek = WeekCalculator.currentWeek(settings.semesterStartDate, today)
    val maxEntryWeek = maxOf(
        entries.maxOfOrNull { e -> e.weeks.maxOrNull() ?: 0 } ?: 0,
        examEntries.maxOfOrNull { e -> e.weeks.maxOrNull() ?: 0 } ?: 0,
    )
    // 翻页范围不做限制：HorizontalPager 需要有限页数，向前后各放宽足够大的余量
    // （往前约 5 年，往后在总周数基础上再加 2 年；有更早的考试周则再往左扩）
    val minExamWeek = examEntries.minOfOrNull { e -> e.weeks.minOrNull() ?: Int.MAX_VALUE } ?: Int.MAX_VALUE
    val minWeek = minOf(WEEK_PAGE_FLOOR, minExamWeek)
    val maxWeek = maxOf(settings.totalWeeks, maxEntryWeek, rawCurrentWeek) + WEEK_PAGE_CEIL_EXTRA

    val pageCount = maxWeek - minWeek + 1
    val pagerState = rememberPagerState(
        initialPage = (rawCurrentWeek - minWeek).coerceIn(0, pageCount - 1)
    ) { pageCount }
    // 切换课表后：按新课表的开学时间重新定位周次（开学前会落到 0/负周，同样随日期走）
    LaunchedEffect(settings.timetableId) {
        val w = rawCurrentWeek.coerceIn(minWeek, maxWeek)
        pagerState.scrollToPage(w - minWeek)
    }
    // 页码 → 周次：第 0 页对应 minWeek（可为很大的负数）
    val selectedWeek = pagerState.currentPage + minWeek
    // 翻页是否进行中：滑动过程中冻结「随周次切换的内容」（轴考试时间/网格外考试列表），
    // 落定后再切换，避免滑动中途内容高度变化引起上下抖动
    val paging by remember { androidx.compose.runtime.derivedStateOf { pagerState.currentPageOffsetFraction != 0f } }
    val settledWeekState = remember { mutableStateOf(selectedWeek) }
    LaunchedEffect(paging, selectedWeek) {
        if (!paging) settledWeekState.value = selectedWeek
    }
    val settledWeek = settledWeekState.value
    val scope = rememberCoroutineScope()
    var showWeekPicker by rememberSaveable { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    var examDetail by remember { mutableStateOf<com.buguake.timetable.campus.exam.CampusExam?>(null) }
    var otherCourseDetail by remember { mutableStateOf<OtherCourseEntity?>(null) }

    val visibleDays = remember(settings.showWeekend) {
        if (settings.showWeekend) (1..7).toList() else (1..5).toList()
    }
    // 一日节数由设置决定（作息页可调），网格按此渲染
    val maxSection = settings.sectionsPerDay

    LaunchedEffect(Unit) {
        if (!settings.showWeekend && today.dayOfWeek.value >= 6) {
            onShowSnackbar("今天是周末，已显示本周一")
        }
    }

    Column(modifier.fillMaxSize()) {
        // ---- 空状态：无课表数据时引导导入（首启引导） ----
        if (entries.isEmpty() && examEntries.isEmpty() && otherCourses.isEmpty()) {
            var shown by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) { shown = true }
            androidx.compose.animation.AnimatedVisibility(
                visible = shown,
                enter = fadeIn(AppMotion.effects()) + slideInVertically(
                    initialOffsetY = { it / 12 },
                    animationSpec = AppMotion.spatial(),
                ),
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 16.dp),
                ) {
                    StickerCard(
                        modifier = Modifier.fillMaxWidth(),
                        shadowOffset = 4.dp,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.fillMaxWidth().padding(22.dp),
                        ) {
                            val (tileBg, tileFg) = coursePaletteColors(0)
                            StickerIconTile(
                                icon = SketchCalendar,
                                containerColor = tileBg,
                                contentColor = tileFg,
                                size = 64.dp,
                            )
                            Spacer(Modifier.height(14.dp))
                            Text(
                                "欢迎使用不挂科课表",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "选择学校，登录教务，一键导入课表",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Spacer(Modifier.height(18.dp))
                            Column(
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                StaggerIn(0) {
                                    GuideStep(1, "在「我的」页选择你的学校", "或点下方直接导入，从学校列表开始")
                                }
                                StaggerIn(1) {
                                    GuideStep(2, "在内嵌浏览器登录教务系统", "账号密码只在浏览器会话内，App 不读取")
                                }
                                StaggerIn(2) {
                                    GuideStep(3, "点击执行导入", "课程、周次、地点自动落位")
                                }
                            }
                            Spacer(Modifier.height(20.dp))
                            StaggerIn(3) {
                                StickerButton(
                                    text = "导入课表",
                                    onClick = onImportClick,
                                    icon = SketchSend,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            Spacer(Modifier.height(10.dp))
                            StaggerIn(4) {
                                StickerButton(
                                    text = "手动添加课程",
                                    onClick = onAddClick,
                                    icon = SketchAdd,
                                    variant = StickerButtonVariant.Secondary,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                            Spacer(Modifier.height(12.dp))
                            StaggerIn(5) {
                                Text(
                                    "教务网页导入已上线，更多学校持续适配中",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
            return@Column
        }

        // ---- 标题栏：第 N 周大字 + 日期范围小字（玻璃模式包一层玻璃舱） ----
        val headerContent: @Composable () -> Unit = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showWeekPicker = true }
                    .padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    // 「第 N 周」同一行内联显示：三个 Text 若直接放进 Column 会竖排堆叠。
                    // 开学前周次可为 0/负（随真实日期自动定位），不再钳到第 1 周
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "第 ",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                        // 周数数字滚动切换（水平方向与翻页一致，Expressive 弹性规格）
                        androidx.compose.animation.AnimatedContent(
                            targetState = selectedWeek,
                            transitionSpec = {
                                val move = AppMotion.spatialFast<androidx.compose.ui.unit.IntOffset>()
                                if (targetState > initialState) {
                                    (slideInHorizontally(move) { it / 3 } +
                                        fadeIn(AppMotion.effectsFast()))
                                        .togetherWith(
                                            slideOutHorizontally(move) { -it / 3 } +
                                                fadeOut(AppMotion.effectsFast())
                                        )
                                } else {
                                    (slideInHorizontally(move) { -it / 3 } +
                                        fadeIn(AppMotion.effectsFast()))
                                        .togetherWith(
                                            slideOutHorizontally(move) { it / 3 } +
                                                fadeOut(AppMotion.effectsFast())
                                        )
                                }
                            },
                            label = "weekNumber",
                        ) { week ->
                            Text(
                                "$week",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Text(
                            " 周",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    // 副标题：开学前显示倒计时，其余显示该周日期范围
                    Text(
                        text = when {
                            semesterStart == null -> "未设置开学时间"
                            selectedWeek < 1 -> {
                                val daysToStart =
                                    java.time.temporal.ChronoUnit.DAYS.between(today, semesterStart)
                                if (daysToStart > 0) "距开学还有 $daysToStart 天" else "今天开学"
                            }
                            else -> weekDateRangeLabel(settings.semesterStartDate, selectedWeek)
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 1.dp),
                    )
                }
                Spacer(Modifier.weight(1f))
                // 分享整周课表：离屏绘制 PNG 后调起系统分享
                IconButton(onClick = {
                    if (sharing) return@IconButton
                    val monday = settings.semesterStartDate?.let {
                        WeekCalculator.mondayOfWeek(it, selectedWeek)
                    }
                    if (monday == null) {
                        onShowSnackbar("请先在「我的」设置开学时间")
                        return@IconButton
                    }
                    sharing = true
                    scope.launch {
                        runCatching {
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                val bmp = TimetableShare.renderWeek(
                                    week = selectedWeek,
                                    monday = monday,
                                    entries = entries,
                                    visibleDays = visibleDays,
                                    maxSection = maxSection,
                                    showNonCurrentWeek = settings.showNonCurrentWeek,
                                    timetableName = settings.timetableName,
                                )
                                TimetableShare.share(context, bmp, selectedWeek)
                            }
                        }.onFailure {
                            onShowSnackbar("生成分享图失败：${it.message ?: "未知错误"}")
                        }
                        sharing = false
                    }
                }) {
                    // 图标 ↔ 加载圈交叉淡入，避免瞬切
                    androidx.compose.animation.Crossfade(
                        targetState = sharing,
                        animationSpec = AppMotion.effectsFast(),
                        label = "shareBusy",
                    ) { busy ->
                        if (busy) {
                            androidx.compose.material3.CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                            )
                        } else {
                            Icon(
                                SketchShare,
                                contentDescription = "分享本周课表",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                IconButton(onClick = onAddClick) {
                    Icon(
                        SketchAdd,
                        contentDescription = "新增课程",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(onClick = {
                    // 周数滑杆 + 课表切换面板（原"回到本周"职能并入面板）
                    showWeekPicker = true
                }) {
                    Icon(
                        SketchCalendar,
                        contentDescription = "周数与课表",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        // 标题舱不再包容器背景：标题/图标直接放在纸面背景之上（亮暗模式由主题色保证可读）
        headerContent()

        // ---- 星期表头（轴角落显示展示周的月份，随滑动切换） ----
        Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            Box(
                Modifier.width(AXIS_WIDTH),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "${cornerMonth(semesterStart, selectedWeek, today)}月",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
            for (d in visibleDays) {
                DayHeader(
                    dayIndex = d,
                    date = semesterStart?.let {
                        WeekCalculator.mondayOfWeek(it, selectedWeek).plusDays((d - 1).toLong())
                    },
                    isToday = weekContainsToday(selectedWeek) && today.dayOfWeek.value == d,
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // ---- 网格主体（外层统一纵向滚动） ----
        val gridHeight = maxSection * ROW_HEIGHT.value
        // 考试周自动调整：当周只有考试（没有常规课程）时，轴上被考试覆盖的节次行改显考试真实时间；
        // 一周内既有课程又有考试时保持作息时间，考试时间只在点击考试详情时查看。
        val axisExamTimes = remember(entries, examPairs, settledWeek, settings.sectionTimes) {
            buildAxisExamTimes(
                regularEntries = entries,
                examEntries = examPairs.map { it.first },
                week = settledWeek,
                sectionTimes = settings.sectionTimes,
            )
        }
        // 本周放不进网格的考试：真实时间与作息表任何一节都不重叠（如深夜场），
        // 网格里不渲染，列在网格下方避免丢数据（与考试安排列表互为补充）
        val offGridExams = remember(examPairs, settledWeek, settings.sectionTimes) {
            examPairs.mapNotNull { (entry, exam) ->
                if (settledWeek in entry.weeks &&
                    entry.withEffectiveSections(settings.sectionTimes) == null
                ) exam else null
            }
        }
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(bottom = 96.dp)
        ) {
            Row(Modifier.fillMaxWidth()) {
                SectionAxis(
                    sections = 1..maxSection,
                    sectionTimes = settings.sectionTimes,
                    overrideTimes = axisExamTimes,
                    modifier = Modifier
                        .width(AXIS_WIDTH)
                        .height(gridHeight.dp),
                )
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.weight(1f).height(gridHeight.dp),
                ) { page ->
                    val pageWeek = page + minWeek
                    WeekGridPage(
                        week = pageWeek,
                        allEntries = entries + examEntries,
                        visibleDays = visibleDays,
                        maxSection = maxSection,
                        isCurrentWeek = pageWeek == rawCurrentWeek && weekContainsToday(pageWeek),
                        today = today,
                        sectionTimes = settings.sectionTimes,
                        showNonCurrentWeek = settings.showNonCurrentWeek,
                        showTeacherOnBlock = settings.showTeacherOnBlock,
                        showLocationOnBlock = settings.showLocationOnBlock,
                    onCourseClick = { entry ->
                        // 考试块（负数 id）点击弹考试详情，不进课程详情
                        val exam = examPairs.firstOrNull { it.first.entryId == entry.entryId }?.second
                        if (exam != null) {
                            Haptics.tick(context)
                            examDetail = exam
                        } else onCourseClick(entry)
                    },
                        onMoveEntry = { entry, day, start, end, week ->
                            // 考试块不可拖动改时间，拖动只对真实课程条目生效
                            if (entry.entryId >= 0) onMoveEntry(entry, day, start, end, week)
                        },
                        onAddAt = onAddAt,
                        tilt = tilt,
                    )
                }
            }

            // 无固定星期/节次的其他课程（实践课、课程设计等）：有数据时才显示
            OtherCoursesSection(
                courses = otherCourses,
                onCourseClick = { otherCourseDetail = it },
            )

            // 网格外考试：沿用考试安排列表的卡片样式，点击同样弹考试详情；出现/消失平滑展开
            androidx.compose.animation.AnimatedVisibility(
                visible = offGridExams.isNotEmpty(),
                enter = androidx.compose.animation.expandVertically(AppMotion.spatial()) +
                    fadeIn(AppMotion.effects()),
                exit = androidx.compose.animation.shrinkVertically(AppMotion.spatialFast()) +
                    fadeOut(AppMotion.effectsFast()),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Text(
                        "不在作息表时间内的考试",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    val now = System.currentTimeMillis()
                    offGridExams.forEach { e ->
                        com.buguake.timetable.campus.ui.ExamCard(e, past = e.hasTime && e.startAt < now)
                    }
                }
            }
        }
    }

    if (showWeekPicker) {
        StickerBottomSheet(onDismissRequest = { showWeekPicker = false }) {
            // ---- 周数：滑杆 + 回到本周 ----
            // 滑杆只在学期内取值（第 1 周 ~ 学期最后有课的周）；
            // 首页手势左右滑动不受此限制，仍可滑到学期外的 0/负周与未来周
            val sliderMin = 1f
            val sliderMax = maxOf(settings.totalWeeks, maxEntryWeek).toFloat()
            var panelWeek by remember(selectedWeek) {
                mutableStateOf(selectedWeek.coerceIn(1, maxOf(settings.totalWeeks, maxEntryWeek)).toFloat())
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("周数", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                androidx.compose.material3.TextButton(onClick = {
                    scope.launch { pagerState.animateScrollToPage(rawCurrentWeek - minWeek) }
                    Haptics.tick(context)
                    showWeekPicker = false
                }) { Text("回到本周") }
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // 带惯性吸附：甩得快会先滑过目标刻度再被吸回，慢速松手直接吸附、不过冲；
                // 落定后才切页 + 轻震（拖动过程只更新周次数字预览）
                WeekSnapSlider(
                    week = panelWeek.toInt(),
                    range = sliderMin.toInt()..sliderMax.toInt(),
                    onPreview = { panelWeek = it.toFloat() },
                    onSettle = { week ->
                        Haptics.tick(context)  // 周次落定轻震
                        scope.launch { pagerState.animateScrollToPage(week - minWeek) }
                    },
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "${panelWeek.toInt()}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(start = 10.dp),
                )
            }
            HorizontalDivider(
                Modifier.padding(vertical = 8.dp),
                color = MaterialTheme.colorScheme.outlineVariant,
            )
            // ---- 课表：卡片切换 + 新建/管理 ----
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("课表", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.weight(1f))
                TextButton(onClick = {
                    showWeekPicker = false
                    onNewTimetable()
                }) { Text("新建") }
                TextButton(onClick = {
                    showWeekPicker = false
                    onOpenManage()
                }) { Text("管理") }
                TextButton(onClick = {
                    showWeekPicker = false
                    onOpenMoveCourse()
                }) { Text("调课") }
            }
            LazyRow(
                contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(bottom = 24.dp),
            ) {
                items(timetables, key = { it.timetable.id }) { info ->
                    TimetableCard(
                        info = info,
                        active = info.timetable.id == settings.timetableId,
                        maxSection = maxSection,
                        onClick = {
                            onSwitchTimetable(info.timetable.id)
                            showWeekPicker = false
                        },
                    )
                }
            }
        }
    }

    // 首页网格中的考试块：点击弹考试详情（与考试安排页同一套弹窗）
    examDetail?.let { e ->
        com.buguake.timetable.campus.ui.ExamDetailDialog(e) { examDetail = null }
    }

    // 其他课程详情：点击「其他课程」横条中的课程查看教师与周次说明
    otherCourseDetail?.let { course ->
        val detail = buildList {
            add(course.name)
            if (course.teacher.isNotBlank()) add("教师：${course.teacher}")
            if (course.weekDesc.isNotBlank()) add("周次：${course.weekDesc}")
            if (course.teacher.isBlank() && course.weekDesc.isBlank()) add("无固定星期/节次")
        }.joinToString("\n")
        StickerDialog(
            onDismissRequest = { otherCourseDetail = null },
            title = "其他课程",
            text = detail,
            confirmText = "知道了",
            dismissText = null,
            onConfirm = { otherCourseDetail = null },
        )
    }
}

/** 课表切换卡片：迷你课表缩略图（异步渲染）+ 名称 + 选中勾。 */
@Composable
private fun TimetableCard(
    info: TimetableInfo,
    active: Boolean,
    maxSection: Int,
    onClick: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    // 缩略图按课表内容异步渲染（与分享图同源绘制，等比缩小）
    val thumb by produceState<android.graphics.Bitmap?>(
        null, info.timetable.id, maxSection,
    ) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val entries = ScheduleRepository.getInstance(context).entriesOf(info.timetable.id)
                val tt = info.timetable
                val today = LocalDate.now()
                val startMillis = if (tt.startMillis == 0L) SettingsRepository.DEFAULT_SEMESTER_START_MILLIS else tt.startMillis
                val startDate = java.time.Instant.ofEpochMilli(startMillis)
                    .atZone(java.time.ZoneId.systemDefault()).toLocalDate()
                val week = WeekCalculator.currentWeek(startDate, today).coerceAtLeast(1)
                val bmp = TimetableShare.renderWeek(
                    week = week,
                    monday = WeekCalculator.mondayOfWeek(startDate, week),
                    entries = entries,
                    visibleDays = (1..7).toList(),
                    maxSection = maxSection,
                    showNonCurrentWeek = true,
                )
                Bitmap.createScaledBitmap(bmp, 220, 264, true)
                    .also { scaled -> if (scaled != bmp) bmp.recycle() }
            }.getOrNull()
        }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        // 选中态容器色平滑过渡：贴纸底 + 墨线描边 + 硬投影
        val containerColor by androidx.compose.animation.animateColorAsState(
            targetValue = if (active) Highlight else stickerCardColor(),
            animationSpec = AppMotion.effects(),
            label = "ttCardBg",
        )
        val cardShape = RoundedCornerShape(12.dp)
        Box(
            Modifier
                .size(width = 110.dp, height = 132.dp)
                .stickerShadow(cardShape, offsetDp = 2f, inkColor = stickerShadowColor())
                .clip(cardShape)
                .background(containerColor)
                .border(1.5.dp, stickerBorderColor(), cardShape)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            // 缩略图异步渲染完成后交叉淡入，不再瞬现
            androidx.compose.animation.Crossfade(
                targetState = thumb,
                animationSpec = AppMotion.effects(),
                label = "ttThumb",
            ) { bmp ->
                bmp?.let {
                    Image(
                        bitmap = it.asImageBitmap(),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    )
                }
            }
            // 「使用中」勾选：弹性弹入
            val checkScale = com.buguake.timetable.ui.theme.rememberPopScale(active)
            if (active && checkScale > 0.01f) {
                Box(
                    Modifier
                        .align(Alignment.Center)
                        .graphicsLayer {
                            scaleX = checkScale
                            scaleY = checkScale
                        }
                        .size(30.dp)
                        .stickerShadow(CircleShape, offsetDp = 1.5f, inkColor = stickerShadowColor())
                        .clip(CircleShape)
                        .background(Highlight)
                        .border(1.5.dp, stickerBorderColor(), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        SketchCheck,
                        contentDescription = "使用中",
                        tint = Ink,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
        Text(
            info.timetable.name,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
            color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
    }
}


private fun weekDateRangeLabel(start: LocalDate?, week: Int): String {
    start ?: return ""
    val mon = WeekCalculator.mondayOfWeek(start, week)
    val sun = mon.plusDays(6)
    return "${mon.monthValue}月${mon.dayOfMonth}日 到 ${sun.monthValue}月${sun.dayOfMonth}日"
}

/** 轴角落月份：跟随展示中的周（开学前回退到今天所在月）。 */
private fun cornerMonth(start: LocalDate?, week: Int, today: LocalDate): Int =
    start?.let { WeekCalculator.mondayOfWeek(it, week).monthValue } ?: today.monthValue

/** 首启引导步骤行：贴纸编号徽章 + 标题/说明。 */
@Composable
private fun GuideStep(number: Int, title: String, detail: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier
                .size(30.dp)
                .stickerShadow(CircleShape, offsetDp = 1.5f, inkColor = stickerShadowColor())
                .clip(CircleShape)
                .background(Highlight)
                .border(1.5.dp, stickerBorderColor(), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "$number",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = Ink,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column {
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
