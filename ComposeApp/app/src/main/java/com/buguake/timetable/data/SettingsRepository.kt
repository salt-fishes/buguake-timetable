package com.buguake.timetable.data

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 设置仓库：全局项存 SharedPreferences；学期信息（开学日/周数/名称）派生自
 * Room 中的活动课表（多课表的唯一事实源 = activeTimetableId）。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SettingsRepository private constructor(context: Context) :
    SharedPreferences.OnSharedPreferenceChangeListener {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("schedule_settings", Context.MODE_PRIVATE)

    private val dao = AppDatabase.getInstance(context).scheduleDao()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // 就绪门闩：偏好首读 + 活动课表首条数据都在 IO 线程完成后放行（v1.6 P0-2/P1-3）。
    // 提醒重排、开机广播等路径必须先 awaitReady()，否则会读到 timetableId=0 排空提醒。
    private val ready = CompletableDeferred<Unit>()

    /** 挂起直到设置仓库完成首读（偏好 + 活动课表）。幂等，可重复调用。 */
    suspend fun awaitReady() = ready.await()

    private val _activeTimetableId = MutableStateFlow(1L)
    val activeTimetableIdFlow: StateFlow<Long> = _activeTimetableId
    val activeTimetableId: Long get() = _activeTimetableId.value

    // 初始值用纯内存默认（不碰磁盘）；真实偏好在 init 的 IO 首读后替换并 recompute
    private var prefsSettings: ScheduleSettings = defaultSettings()
    private var activeTimetable: TimetableEntity? = null
    private var activeComboRules: List<ComboScheduleRuleEntity> = emptyList()

    private val _settings = MutableStateFlow(prefsSettings)
    val settings: Flow<ScheduleSettings> = _settings

    val current: ScheduleSettings get() = _settings.value

    // 监听偏好变化 + 活动课表变化，任一变化都重算合并设置。
    // 注意：SharedPreferences 只以【弱引用】持有 listener——必须由本单例自身实现接口并
    // 注册 this（强引用与单例同生命周期）。若用独立 SAM lambda 存字段，该字段在 init 后
    // 从未被读取，R8 会将其裁剪，弱引用随之被 GC，之后所有设置写入都不再刷新界面。
    override fun onSharedPreferenceChanged(prefs: SharedPreferences?, key: String?) {
        prefsSettings = readPrefs()
        recompute()
    }

    init {
        prefs.registerOnSharedPreferenceChangeListener(this)
        scope.launch {
            // 首次磁盘读取全部移出主线程（构造期零 I/O）
            _activeTimetableId.value = prefs.getLong(KEY_ACTIVE_TIMETABLE, 1L)
            prefsSettings = readPrefs()
            recompute()
            _activeTimetableId
                .flatMapLatest { id -> dao.observeTimetable(id) }
                .collect { tt ->
                    activeTimetable = tt
                    recompute()
                    ready.complete(Unit) // 首条课表数据到达即就绪（重复调用为 no-op）
                }
        }
        scope.launch {
            // 组合作息规则变化（导入/清空）同样驱动当前生效作息重算
            _activeTimetableId
                .flatMapLatest { id -> dao.observeComboRules(id) }
                .collect { rules ->
                    activeComboRules = rules
                    recompute()
                }
        }
    }

    private fun merged(): ScheduleSettings = merge(prefsSettings, activeTimetable, activeComboRules)

    private fun merge(
        prefsSettings: ScheduleSettings,
        tt: TimetableEntity?,
        ruleEntities: List<ComboScheduleRuleEntity>,
    ): ScheduleSettings {
        val base = prefsSettings
        // 作息按活动课表派生：课表未单独设置（0/空）时继承全局偏好
        val perDay = tt?.sectionsPerDay?.takeIf { it in 4..16 } ?: base.sectionsPerDay
        val baseTimes = sectionTimesFor(tt?.sectionTimesCsv, perDay, base.sectionTimes)
        val rules = ruleEntities.map { r ->
            ComboScheduleRule(
                comboName = r.comboName,
                ruleName = r.ruleName,
                startDate = r.startDate,
                endDate = r.endDate,
                defaultClassDuration = r.defaultClassDuration,
                defaultBreakDuration = r.defaultBreakDuration,
                timeSlots = decodeSections(r.sectionTimesCsv),
            )
        }
        val times = ComboScheduleResolver.effectiveSectionTimes(baseTimes, rules, LocalDate.now())
        return base.copy(
            semesterStart = tt?.startMillis?.takeIf { it != 0L } ?: base.semesterStart,
            totalWeeks = tt?.totalWeeks ?: base.totalWeeks,
            sectionsPerDay = perDay,
            sectionTimes = times,
            baseSectionTimes = baseTimes,
            comboRules = rules,
            timetableId = tt?.id ?: 0L,
            timetableName = tt?.name ?: "",
        )
    }

    /**
     * 提醒重排/开机广播等后台路径专用：等待首读完成，并直接从最新偏好与 Room 组装设置，
     * 避免写入后监听器尚未回调时 `current` 仍是旧值（例如刚打开提醒却被重排成关闭）。
     */
    suspend fun freshSnapshot(): ScheduleSettings {
        awaitReady()
        val id = _activeTimetableId.value
        val tt = runCatching { dao.getTimetable(id) }.getOrNull()
        val rules = runCatching { dao.getComboRules(id) }.getOrDefault(emptyList())
        return merge(readPrefs(), tt, rules)
    }

    private fun recompute() {
        _settings.value = merged()
    }

    /** 切换活动课表（UI 确认后调用；切换后由调用方触发 AppRefresh）。 */
    fun setActiveTimetable(id: Long) {
        prefs.edit().putLong(KEY_ACTIVE_TIMETABLE, id).apply()
        _activeTimetableId.value = id
    }

    /**
     * 首启/升级回填：库中无课表时用旧偏好建默认课表；活动 id 失效时指向第一张。
     * 在 App 启动时（任何数据读取前）调用一次。
     */
    suspend fun ensureActiveTimetableReady() {
        if (dao.timetableCount() == 0) {
            val id = dao.insertTimetable(
                TimetableEntity(
                    name = "我的课表",
                    startMillis = prefs.getLong(KEY_SEMESTER_START, DEFAULT_SEMESTER_START_MILLIS),
                    totalWeeks = prefs.getInt(KEY_TOTAL_WEEKS, DEFAULT_TOTAL_WEEKS).coerceIn(8, 30),
                )
            )
            setActiveTimetable(id)
        } else if (dao.getTimetable(_activeTimetableId.value) == null) {
            dao.getTimetables().firstOrNull()?.let { setActiveTimetable(it.id) }
        }
    }

    /** 修改活动课表开学日（写 Room 并等待完成；活动课表未就绪时兜底写旧偏好）。
     *  suspend：调用方在写入完成后再触发小组件/提醒刷新，避免读到旧日期的竞态。 */
    suspend fun setSemesterStart(date: LocalDate) {
        val millis = date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val tt = dao.getTimetable(_activeTimetableId.value)
        if (tt != null) dao.updateTimetable(tt.copy(startMillis = millis))
        else prefs.edit().putLong(KEY_SEMESTER_START, millis).apply()
    }

    /** 修改活动课表总周数（8..30），写入完成后再返回。 */
    suspend fun setTotalWeeks(n: Int) {
        val tt = dao.getTimetable(_activeTimetableId.value)
        if (tt != null) dao.updateTimetable(tt.copy(totalWeeks = n.coerceIn(8, 30)))
        else prefs.edit().putInt(KEY_TOTAL_WEEKS, n.coerceIn(8, 30)).apply()
    }

    // ---- 小组件按实例绑定课表（widgetId → timetableId；0 = 跟随活动课表） ----

    fun getWidgetTimetableId(widgetId: Int): Long =
        prefs.getLong(KEY_WIDGET_TIMETABLE + widgetId, 0L)

    fun setWidgetTimetableId(widgetId: Int, timetableId: Long) {
        prefs.edit().putLong(KEY_WIDGET_TIMETABLE + widgetId, timetableId).apply()
    }

    /** 剪除已从桌面移除的小组件绑定（对比当前存活实例 id 集）。 */
    fun pruneWidgetBindings(validWidgetIds: Set<Int>) {
        val stale = prefs.all.keys
            .filter { it.startsWith(KEY_WIDGET_TIMETABLE) }
            .mapNotNull { key ->
                key.removePrefix(KEY_WIDGET_TIMETABLE).toIntOrNull()?.let { key to it }
            }
            .filter { (_, wid) -> wid !in validWidgetIds }
            .map { (key, _) -> key }
        if (stale.isNotEmpty()) {
            prefs.edit().apply { stale.forEach { remove(it) } }.apply()
        }
    }

    fun setShowWeekend(value: Boolean) = prefs.edit().putBoolean(KEY_SHOW_WEEKEND, value).apply()
    fun setShowTeacherOnBlock(value: Boolean) = prefs.edit().putBoolean(KEY_SHOW_TEACHER_ON_BLOCK, value).apply()
    fun setShowLocationOnBlock(value: Boolean) = prefs.edit().putBoolean(KEY_SHOW_LOCATION_ON_BLOCK, value).apply()

    fun setShowNonCurrentWeek(value: Boolean) =
        prefs.edit().putBoolean(KEY_SHOW_NON_CURRENT, value).apply()

    /** 纸面受力：课表投影随手持倾角微动（默认关）。 */
    fun setMotionTilt(value: Boolean) =
        prefs.edit().putBoolean(KEY_MOTION_TILT, value).apply()

    fun setDarkMode(mode: String) = prefs.edit().putString(KEY_DARK_MODE, mode).apply()

    /** 主题色来源：default（贴纸原色）/ system（跟随壁纸）/ custom（自定义种子色）。 */
    fun setThemeColorMode(mode: String) =
        prefs.edit().putString(KEY_THEME_COLOR_MODE, mode).apply()

    /** 自定义主题色（品牌底，ARGB）。 */
    fun setThemeSeedColor(argb: Int) = prefs.edit().putInt(KEY_THEME_SEED_COLOR, argb).apply()

    /** 自定义文字色（压在主题色上的文字/图标，ARGB）。 */
    fun setThemeTextColor(argb: Int) = prefs.edit().putInt(KEY_THEME_TEXT_COLOR, argb).apply()

    /** 上课前提醒开关。 */
    fun setRemindEnabled(value: Boolean) =
        prefs.edit().putBoolean(KEY_REMIND_ENABLED, value).apply()

    /** 课前提醒提前分钟数（限定可选档位；0 = 准点）。 */
    fun setRemindMinutesBefore(minutes: Int) {
        val v = if (minutes in REMIND_MINUTES_CHOICES) minutes else REMIND_MINUTES_DEFAULT
        prefs.edit().putInt(KEY_REMIND_MINUTES, v).apply()
    }

    /** 实验性：自定义背景开关。 */
    fun setCustomBgEnabled(value: Boolean) =
        prefs.edit().putBoolean(KEY_CUSTOM_BG_ENABLED, value).apply()

    /** 实验性：背景图路径（应用私有文件；置空即清除）。 */
    fun setCustomBgPath(path: String) =
        prefs.edit().putString(KEY_CUSTOM_BG_PATH, path).apply()

    /** 实验性：背景模糊强度（0..28dp）。 */
    fun setCustomBgBlur(dp: Int) =
        prefs.edit().putInt(KEY_CUSTOM_BG_BLUR, dp.coerceIn(0, 28)).apply()

    /** 首页课表是否叠加显示考试。 */
    fun setShowExamsOnHome(value: Boolean) =
        prefs.edit().putBoolean(KEY_SHOW_EXAMS_ON_HOME, value).apply()

    /** 长按移动课程的作用范围（ask = 每次询问）。 */
    fun setMoveScope(scope: String) =
        prefs.edit().putString(KEY_MOVE_SCOPE, scope).apply()

    // ---- 作息表预设（保存当前作息，快捷切换）----

    fun sectionPresets(): List<SectionPreset> {
        val raw = prefs.getString(KEY_SECTION_PRESETS, "") ?: ""
        return raw.split('\n').mapNotNull { line ->
            val i = line.indexOf('\t')
            if (i <= 0) null else SectionPreset(line.substring(0, i), line.substring(i + 1))
        }
    }

    /** 保存/覆盖同名预设（csv = encodeSections 后的完整作息表）。 */
    fun saveSectionPreset(name: String, csv: String) {
        if (name.isBlank() || csv.isBlank()) return
        val rest = sectionPresets().filter { it.name != name }
        val joined = (rest + SectionPreset(name, csv)).joinToString("\n") { "${it.name}\t${it.csv}" }
        prefs.edit().putString(KEY_SECTION_PRESETS, joined).apply()
    }

    fun deleteSectionPreset(name: String) {
        val rest = sectionPresets().filter { it.name != name }
        val joined = rest.joinToString("\n") { "${it.name}\t${it.csv}" }
        prefs.edit().putString(KEY_SECTION_PRESETS, joined).apply()
    }

    /** 调整一日节数：写活动课表（完成后再返回，调用方随后刷新小组件/提醒）。 */
    suspend fun setSectionsPerDay(n: Int) {
        val count = n.coerceIn(4, 16)
        val tt = dao.getTimetable(_activeTimetableId.value)
        if (tt != null) {
            // 手动调整基础作息后，旧的组合作息规则（按旧节数对齐）已失效
            dao.deleteComboRules(tt.id)
            dao.updateTimetable(tt.copy(sectionsPerDay = count))
        }
        else prefs.edit().putInt(KEY_SECTIONS_PER_DAY, count).apply()
    }

    /** 覆盖整张节次时间表：写活动课表。 */
    suspend fun setSectionTimes(times: List<SectionTime>) {
        val tt = dao.getTimetable(_activeTimetableId.value)
        if (tt != null) {
            // 手动编辑基础作息时清除组合作息，确保用户刚设置的时间立即生效
            dao.deleteComboRules(tt.id)
            dao.updateTimetable(tt.copy(sectionTimesCsv = encodeSections(times)))
        }
        else prefs.edit().putString(KEY_SECTION_TIMES, encodeSections(times)).apply()
    }

    private fun readPrefs(): ScheduleSettings {
        val n = prefs.getInt(KEY_SECTIONS_PER_DAY, 12).coerceIn(4, 16)
        // 作息表按一日节数补全（缺的用默认值）或截断
        val base = decodeSections(
            prefs.getString(KEY_SECTION_TIMES, null) ?: encodeSections(DEFAULT_SECTION_TIMES)
        )
        val times = (1..n).map { s ->
            base.firstOrNull { it.section == s }
                ?: DEFAULT_SECTION_TIMES.firstOrNull { it.section == s }
                ?: SectionTime(s, LocalTime.of(8, 0), LocalTime.of(8, 45))
        }
        return ScheduleSettings(
            semesterStart = prefs.getLong(KEY_SEMESTER_START, DEFAULT_SEMESTER_START_MILLIS),
            sectionsPerDay = n,
            totalWeeks = prefs.getInt(KEY_TOTAL_WEEKS, DEFAULT_TOTAL_WEEKS).coerceIn(8, 30),
            showWeekend = prefs.getBoolean(KEY_SHOW_WEEKEND, true),
            showNonCurrentWeek = prefs.getBoolean(KEY_SHOW_NON_CURRENT, false),
            showTeacherOnBlock = prefs.getBoolean(KEY_SHOW_TEACHER_ON_BLOCK, true),
            showLocationOnBlock = prefs.getBoolean(KEY_SHOW_LOCATION_ON_BLOCK, true),
            darkMode = prefs.getString(KEY_DARK_MODE, "system") ?: "system",
            sectionTimes = times,
            remindEnabled = prefs.getBoolean(KEY_REMIND_ENABLED, false),
            remindMinutesBefore = prefs.getInt(KEY_REMIND_MINUTES, REMIND_MINUTES_DEFAULT)
                .let { if (it in REMIND_MINUTES_CHOICES) it else REMIND_MINUTES_DEFAULT },
            // 磨砂玻璃默认开启（正式化）：新装/老用户首次读取默认 true，关掉后记住用户选择
            customBgEnabled = prefs.getBoolean(KEY_CUSTOM_BG_ENABLED, true),
            customBgPath = prefs.getString(KEY_CUSTOM_BG_PATH, "") ?: "",
            customBgBlurDp = prefs.getInt(KEY_CUSTOM_BG_BLUR, CUSTOM_BG_BLUR_DEFAULT),
            showExamsOnHome = prefs.getBoolean(KEY_SHOW_EXAMS_ON_HOME, true),
            moveScope = prefs.getString(KEY_MOVE_SCOPE, MOVE_SCOPE_ASK) ?: MOVE_SCOPE_ASK,
            themeColorMode = prefs.getString(KEY_THEME_COLOR_MODE, "default") ?: "default",
            themeSeedColor = prefs.getInt(KEY_THEME_SEED_COLOR, 0),
            themeTextColor = prefs.getInt(KEY_THEME_TEXT_COLOR, 0),
            motionTilt = prefs.getBoolean(KEY_MOTION_TILT, false),
        )
    }

    companion object {
        private const val KEY_SECTIONS_PER_DAY = "sections_per_day"
        private const val KEY_TOTAL_WEEKS = "total_weeks"
        private const val KEY_SEMESTER_START = "semester_start"
        private const val KEY_ACTIVE_TIMETABLE = "active_timetable_id"
        private const val KEY_WIDGET_TIMETABLE = "widget_timetable_"
        private const val KEY_SHOW_WEEKEND = "show_weekend"
        private const val KEY_SHOW_TEACHER_ON_BLOCK = "show_teacher_on_block"
        private const val KEY_SHOW_LOCATION_ON_BLOCK = "show_location_on_block"
        private const val KEY_SHOW_NON_CURRENT = "show_non_current_week"
        private const val KEY_DARK_MODE = "dark_mode"
        private const val KEY_THEME_COLOR_MODE = "theme_color_mode"
        private const val KEY_THEME_SEED_COLOR = "theme_seed_color"
        private const val KEY_THEME_TEXT_COLOR = "theme_text_color"
        private const val KEY_MOTION_TILT = "motion_tilt"
        private const val KEY_SECTION_TIMES = "section_times"
        private const val KEY_REMIND_ENABLED = "remind_enabled"
        private const val KEY_REMIND_MINUTES = "remind_minutes_before"
        private const val KEY_CUSTOM_BG_ENABLED = "custom_bg_enabled"
        private const val KEY_CUSTOM_BG_PATH = "custom_bg_path"
        private const val KEY_CUSTOM_BG_BLUR = "custom_bg_blur_dp"
        private const val KEY_SHOW_EXAMS_ON_HOME = "show_exams_on_home"
        private const val KEY_MOVE_SCOPE = "move_scope"
        private const val KEY_SECTION_PRESETS = "section_presets"

        /** 长按移动课程的作用范围取值。 */
        const val MOVE_SCOPE_ASK = "ask"            // 每次弹窗询问
        const val MOVE_SCOPE_THIS_WEEK = "this_week" // 固定「仅本周」
        const val MOVE_SCOPE_REST = "rest_of_term"   // 固定「以后每周」

        /** 课前提醒默认提前分钟数。 */
        const val REMIND_MINUTES_DEFAULT = 10

        /** 提前量可选档位（0 = 准点提醒）。 */
        val REMIND_MINUTES_CHOICES = setOf(0, 5, 10, 15, 20, 30, 45, 60)

        /** 自定义背景默认模糊强度（dp）。 */
        const val CUSTOM_BG_BLUR_DEFAULT = 20

        /** 默认开学日：2026-08-31（周一），可在设置中修改。 */
        val DEFAULT_SEMESTER_START_LOCAL: LocalDate = LocalDate.of(2026, 8, 31)
        val DEFAULT_SEMESTER_START_MILLIS: Long =
            DEFAULT_SEMESTER_START_LOCAL.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

        /** 默认学期总周数。 */
        const val DEFAULT_TOTAL_WEEKS = 17

        val DEFAULT_SECTION_TIMES: List<SectionTime> = listOf(
            SectionTime(1, LocalTime.of(8, 0), LocalTime.of(8, 45)),
            SectionTime(2, LocalTime.of(8, 50), LocalTime.of(9, 35)),
            SectionTime(3, LocalTime.of(9, 55), LocalTime.of(10, 40)),
            SectionTime(4, LocalTime.of(10, 45), LocalTime.of(11, 30)),
            SectionTime(5, LocalTime.of(11, 35), LocalTime.of(12, 20)),
            SectionTime(6, LocalTime.of(13, 30), LocalTime.of(14, 15)),
            SectionTime(7, LocalTime.of(14, 20), LocalTime.of(15, 5)),
            SectionTime(8, LocalTime.of(15, 15), LocalTime.of(16, 0)),
            SectionTime(9, LocalTime.of(16, 5), LocalTime.of(16, 50)),
            SectionTime(10, LocalTime.of(18, 0), LocalTime.of(18, 45)),
            SectionTime(11, LocalTime.of(18, 50), LocalTime.of(19, 35)),
            SectionTime(12, LocalTime.of(19, 40), LocalTime.of(20, 25)),
        )

        private val TIME_FMT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

        /** 纯内存默认设置（不碰磁盘）：仓库首读完成前的临时值，真实偏好在 IO 首读后替换。 */
        fun defaultSettings(): ScheduleSettings = ScheduleSettings(
            semesterStart = DEFAULT_SEMESTER_START_MILLIS,
            sectionsPerDay = 12,
            totalWeeks = DEFAULT_TOTAL_WEEKS,
            showWeekend = true,
            showNonCurrentWeek = false,
            showTeacherOnBlock = true,
            showLocationOnBlock = true,
            darkMode = "system",
            sectionTimes = sectionTimesFor(null, 12, DEFAULT_SECTION_TIMES),
            remindEnabled = false,
            remindMinutesBefore = REMIND_MINUTES_DEFAULT,
            customBgEnabled = true,
            customBgPath = "",
            customBgBlurDp = CUSTOM_BG_BLUR_DEFAULT,
            showExamsOnHome = true,
            moveScope = MOVE_SCOPE_ASK,
        )

        fun encodeSections(times: List<SectionTime>): String =
            times.joinToString(";") { "${it.section},${it.start.format(TIME_FMT)},${it.end.format(TIME_FMT)}" }

        fun decodeSections(text: String): List<SectionTime> =
            text.split(";").mapNotNull { part ->
                val f = part.trim().split(",")
                if (f.size != 3) return@mapNotNull null
                val section = f[0].toIntOrNull() ?: return@mapNotNull null
                // 格式为 "HH:mm"，不能用 toIntOrNull（曾因此把整张表解析成空列表）
                val start = runCatching { LocalTime.parse(f[1].trim()) }.getOrNull()
                    ?: return@mapNotNull null
                val end = runCatching { LocalTime.parse(f[2].trim()) }.getOrNull()
                    ?: return@mapNotNull null
                SectionTime(section, start, end)
            }.sortedBy { it.section }

        /**
         * 按课表存储的作息（csv/节数，0/空 = 未单独设置）换算完整节次时间表，
         * 缺项依次回退 [fallback]（调用方通常传全局设置）与内置默认值。
         */
        fun sectionTimesFor(
            csv: String?,
            perDay: Int,
            fallback: List<SectionTime>,
        ): List<SectionTime> {
            val n = (if (perDay in 4..16) perDay else fallback.size).coerceIn(4, 16)
            val base = csv?.takeIf { it.isNotBlank() }?.let { decodeSections(it) }
            return (1..n).map { s ->
                base?.firstOrNull { it.section == s }
                    ?: fallback.firstOrNull { it.section == s }
                    ?: SectionTime(s, LocalTime.of(8, 0), LocalTime.of(8, 45))
            }
        }

        @Volatile private var INSTANCE: SettingsRepository? = null

        fun getInstance(context: Context): SettingsRepository =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: SettingsRepository(context.applicationContext).also { INSTANCE = it }
            }
    }
}
