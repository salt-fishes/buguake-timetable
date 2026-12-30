package com.buguake.timetable.webimport

import com.buguake.timetable.data.OtherCourse
import com.buguake.timetable.data.SectionTime
import com.buguake.timetable.schedule.ParsedCourse
import com.buguake.timetable.schedule.ParsedEntry
import com.buguake.timetable.schedule.ParsedSchedule
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * 桥 JSON → 课表内部模型的转换层。
 *
 * 字段契约与拾光课程表 `CourseImportExport.kt` 一致（JSON 字段名逐字对齐）：
 * 课程 {name, teacher, position, day, startSection?, endSection?, weeks[],
 * isCustomTime, customStartTime?, customEndTime?, color?, remark?, credit?}；
 * 配置 {semesterStartDate?, semesterTotalWeeks=20, defaultClassDuration=45,
 * defaultBreakDuration=10, firstDayOfWeek=1}；节次 {number, startTime, endTime, alias?}。
 *
 * 校验语义对齐拾光 `CourseConversionRepository`：
 * - 时间段编号从 1 连续、HH:mm 严格格式、开始早于结束、时间段不重叠；
 * - 自定义时间段必填且格式/先后合法，否则整次导入失败；
 * - color / remark 为应用内部字段，导入时按拾光语义清空；credit 保留。
 */
object WebImportConverter {

    private val HM_REGEX = Regex("^(?:[01]\\d|2[0-3]):[0-5]\\d$")

    // ---- 课程 ----

    /**
     * 桥 saveImportedCourses 的课程 JSON → [ParsedSchedule]。
     *
     * 自定义时间段课次的真实时间保留在条目上，网格落位由 EntryWithCourse 按当前作息动态映射。
     * 结构无效的条目跳过并计入 [ConvertReport.skipped]；自定义时间非法则整次失败（对齐上游）。
     */
    fun convertCourses(coursesJsonString: String): Result<Pair<ParsedSchedule, ConvertReport>> = runCatching {
        val arr = JSONArray(coursesJsonString)
        val courses = LinkedHashMap<String, ParsedCourse>()
        val entriesByCourse = LinkedHashMap<String, MutableList<ParsedEntry>>()
        val report = ConvertReport()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i)
            if (o == null) { report.skipped++; continue }
            val name = o.optString("name", "").trim()
            if (name.isEmpty()) { report.skipped++; continue }
            val day = o.optInt("day", -1)
            if (day !in 1..7) { report.skipped++; continue }
            val weeks = o.optJSONArray("weeks")?.let { w ->
                (0 until w.length()).mapNotNull { j -> w.optInt(j, -1).takeIf { it > 0 } }
            } ?: emptyList()
            if (weeks.isEmpty()) { report.skipped++; continue }

            val isCustom = o.optBoolean("isCustomTime", false)
            var startSection: Int? = o.optInt("startSection", -1).takeIf { it > 0 }
            var endSection: Int? = o.optInt("endSection", -1).takeIf { it > 0 }
            var customStart = ""
            var customEnd = ""
            if (isCustom) {
                customStart = o.optString("customStartTime", "").trim()
                customEnd = o.optString("customEndTime", "").trim()
                if (customStart.isEmpty() || customEnd.isEmpty()) {
                    throw IOException("自定义时间不能为空")
                }
                val sm = parseHm(customStart)
                    ?: throw IOException("自定义时间格式错误：$customStart")
                val em = parseHm(customEnd)
                    ?: throw IOException("自定义时间格式错误：$customEnd")
                if (sm >= em) {
                    throw IOException("自定义开始时间必须早于结束时间")
                }
            } else if (startSection == null) {
                // 非自定义课次必须有起始节次
                report.skipped++; continue
            }

            val teacher = o.optString("teacher", "").trim()
            val credit = parseCredit(o)
            if (name !in courses) {
                courses[name] = ParsedCourse(
                    name = name, type = "", credit = credit,
                    teacher = teacher, campus = "", building = "", room = "",
                    classNo = "", composition = "",
                    remark = "", // 对齐拾光：导入时清空应用内部字段 remark
                )
                entriesByCourse[name] = mutableListOf()
            } else if (credit.isNotBlank() && courses[name]!!.credit.isBlank()) {
                courses[name] = courses[name]!!.copy(credit = credit)
            }
            entriesByCourse.getValue(name).add(
                ParsedEntry(
                    course = name, dayOfWeek = day,
                    startSection = startSection, endSection = endSection,
                    weeks = weeks.distinct().sorted(),
                    room = o.optString("position", "").trim(),
                    teacher = teacher,
                    isCustomTime = isCustom,
                    customStartTime = customStart, customEndTime = customEnd,
                )
            )
        }
        if (courses.isEmpty()) throw IOException("未解析到有效课程（共 ${arr.length()} 条）")
        report.imported = courses.size
        report.totalReceived = arr.length()
        ParsedSchedule(
            courses = courses.values.toList(),
            entries = entriesByCourse.values.flatten(),
        ) to report
    }

    // ---- 其他课程（无固定星期/节次，如实践课/课程设计） ----

    /**
     * 桥 saveUnscheduledCourses 的其他课程 JSON → [OtherCourse] 列表。
     * 字段 {name, teacher?, weekDesc?}；无效/重名条目跳过，空数组合法（表示无其他课程）。
     */
    fun parseOtherCourses(jsonString: String): Result<List<OtherCourse>> = runCatching {
        val arr = JSONArray(jsonString)
        val seen = HashSet<String>()
        val result = ArrayList<OtherCourse>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val name = o.optString("name", "").trim()
            if (name.isEmpty()) continue
            val teacher = o.optString("teacher", "").trim()
            val rawWeekDesc = o.optString("weekDesc", "").trim()
            val weeksArray = o.optJSONArray("weeks")
            val weeksFromArray = weeksArray?.let { arr ->
                (0 until arr.length())
                    .mapNotNull { idx -> arr.optInt(idx, -1).takeIf { it in 1..60 } }
                    .distinct()
                    .sorted()
            }.orEmpty()
            // 旧适配器把周次放在 weeks 字符串里；新适配器可传结构化 weeks 数组
            val legacyWeeksText = if (weeksArray == null) o.optString("weeks", "").trim() else ""
            val weekDesc = rawWeekDesc
                .ifBlank { legacyWeeksText }
                .ifBlank { com.buguake.timetable.data.OtherCourseSchedule.formatWeeks(weeksFromArray) }
            val weeks = weeksFromArray.ifEmpty {
                com.buguake.timetable.data.OtherCourseSchedule.parseWeeks(weekDesc)
            }
            val key = name + "\u0000" + teacher
            if (!seen.add(key)) continue
            result += OtherCourse(name = name, teacher = teacher, weekDesc = weekDesc, weeks = weeks)
        }
        result
    }

    // ---- 配置 ----

    data class CourseConfig(
        val semesterStartDate: LocalDate?,
        val semesterTotalWeeks: Int = 20,
        val defaultClassDuration: Int = 45,
        val defaultBreakDuration: Int = 10,
        val firstDayOfWeek: Int = 1,
    )

    fun parseCourseConfig(configJsonString: String): Result<CourseConfig> = runCatching {
        val o = JSONObject(configJsonString)
        val dateStr = o.optString("semesterStartDate", "").trim()
        val date = if (dateStr.isBlank()) null else {
            runCatching { LocalDate.parse(dateStr) }.getOrElse {
                throw IOException("开学日期格式无效：$dateStr（应为 yyyy-MM-dd）")
            }
        }
        CourseConfig(
            semesterStartDate = date,
            semesterTotalWeeks = o.optInt("semesterTotalWeeks", 20),
            defaultClassDuration = o.optInt("defaultClassDuration", 45),
            defaultBreakDuration = o.optInt("defaultBreakDuration", 10),
            firstDayOfWeek = o.optInt("firstDayOfWeek", 1),
        )
    }

    // ---- 节次时间表 ----

    /** 桥 savePresetTimeSlots → SectionTime 列表；严格校验对齐拾光。 */
    fun parseTimeSlots(timeSlotsJsonString: String): Result<List<SectionTime>> = runCatching {
        val arr = JSONArray(timeSlotsJsonString)
        // 空数组对齐拾光 validateTimeSlotsOrThrow：合法，写入时保持目标课表原作息不变
        val raw = ArrayList<SectionTime>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: throw IOException("节次时间表第 ${i + 1} 项不是对象")
            val number = o.optInt("number", -1)
            if (number <= 0) throw IOException("时间段编号无效：$number")
            val startText = o.optString("startTime", "").trim()
            val endText = o.optString("endTime", "").trim()
            val start = parseHm(startText) ?: throw IOException("时间格式错误：$startText")
            val end = parseHm(endText) ?: throw IOException("时间格式错误：$endText")
            raw += SectionTime(
                section = number,
                start = LocalTime.of(start / 60, start % 60),
                end = LocalTime.of(end / 60, end % 60),
            )
        }
        val sorted = raw.sortedBy { it.section }
        validateTimeSlots(sorted, "节次时间表")
        sorted
    }

    /** 时间段校验：编号从 1 连续、开始早于结束、相邻不重叠（对齐拾光 validateTimeSlotsOrThrow）。 */
    private fun validateTimeSlots(slots: List<SectionTime>, label: String) {
        var lastEnd = -1
        slots.forEachIndexed { index, slot ->
            if (slot.section != index + 1) {
                throw IOException("$label：时间段编号不连续或未从1开始")
            }
            val start = slot.start.hour * 60 + slot.start.minute
            val end = slot.end.hour * 60 + slot.end.minute
            if (start >= end) {
                throw IOException("$label：第 ${slot.section} 节开始时间必须早于结束时间")
            }
            if (lastEnd != -1 && start < lastEnd) {
                throw IOException("$label：第 ${slot.section} 节与上一节时间段配置存在重叠")
            }
            lastEnd = end
        }
    }

    // ---- 组合作息（拾光 saveComboSchedule） ----

    /** 桥 saveComboSchedule 的组合作息方案（按日期范围生效的公共作息列表）。 */
    data class ComboSchedule(
        val name: String,
        val publicSchedules: List<ComboPublicSchedule>,
    )

    data class ComboPublicSchedule(
        val name: String,
        val startDate: LocalDate,
        val endDate: LocalDate,
        val defaultClassDuration: Int,
        val defaultBreakDuration: Int,
        val timeSlots: List<SectionTime>,
    )

    /**
     * 解析 saveComboSchedule JSON，并按拾光语义与基础作息对齐：
     * 草稿中给出的节次覆盖对应编号，未给出的用基础作息补齐，超出基础节数的丢弃。
     * 对齐后的节次须从 1 连续编号、时间合法且不重叠。
     */
    fun parseComboSchedule(
        comboJsonString: String,
        baseSlots: List<SectionTime>,
    ): Result<ComboSchedule> = runCatching {
        val base = baseSlots.distinctBy { it.section }.sortedBy { it.section }
        if (base.isEmpty()) throw IOException("组合作息缺少基础作息（需先导入基础时间段）")
        validateTimeSlots(base, "基础作息")
        val root = JSONObject(comboJsonString)
        val comboName = root.optString("name", "").trim()
        val arr = root.optJSONArray("publicSchedules") ?: JSONArray()
        val schedules = ArrayList<ComboPublicSchedule>(arr.length())
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: throw IOException("组合作息第 ${i + 1} 条不是对象")
            val ruleName = o.optString("name", "").trim().ifBlank { "公共作息 ${i + 1}" }
            val startDate = parseIsoDate(o.optString("startDate", "").trim(), "作息「$ruleName」startDate")
            val endDate = parseIsoDate(o.optString("endDate", "").trim(), "作息「$ruleName」endDate")
            if (startDate.isAfter(endDate)) {
                throw IOException("作息「$ruleName」生效开始日期晚于结束日期")
            }
            // 草稿只记录基础作息里存在的节次：超出基础节数的自动丢弃
            val baseNumbers = base.map { it.section }.toSet()
            val draft = HashMap<Int, Pair<Int, Int>>()
            val draftArr = o.optJSONArray("timeSlots") ?: JSONArray()
            for (j in 0 until draftArr.length()) {
                val so = draftArr.optJSONObject(j) ?: continue
                val number = so.optInt("number", -1)
                if (number <= 0 || number !in baseNumbers) continue
                val startText = so.optString("startTime", "").trim()
                val endText = so.optString("endTime", "").trim()
                val sm = parseHm(startText)
                    ?: throw IOException("作息「$ruleName」第 $number 节时间格式错误：$startText")
                val em = parseHm(endText)
                    ?: throw IOException("作息「$ruleName」第 $number 节时间格式错误：$endText")
                draft[number] = sm to em
            }
            val aligned = base.map { b ->
                val d = draft[b.section]
                if (d == null) b else SectionTime(
                    section = b.section,
                    start = LocalTime.of(d.first / 60, d.first % 60),
                    end = LocalTime.of(d.second / 60, d.second % 60),
                )
            }
            validateTimeSlots(aligned, "作息「$ruleName」")
            val duration = o.optInt("defaultClassDuration", 45).let { if (it > 0) it else 45 }
            val breakTime = o.optInt("defaultBreakDuration", 10).let { if (it >= 0) it else 10 }
            schedules += ComboPublicSchedule(
                name = ruleName,
                startDate = startDate,
                endDate = endDate,
                defaultClassDuration = duration,
                defaultBreakDuration = breakTime,
                timeSlots = aligned,
            )
        }
        ComboSchedule(comboName, schedules)
    }

    private fun parseIsoDate(text: String, label: String): LocalDate =
        runCatching { LocalDate.parse(text) }.getOrElse {
            throw IOException("$label 格式无效：$text（应为 yyyy-MM-dd）")
        }

    private fun parseCredit(o: JSONObject): String {
        if (!o.has("credit") || o.isNull("credit")) return ""
        val value = o.optDouble("credit", Double.NaN)
        if (!value.isFinite()) return o.optString("credit", "").trim()
        return if (value == Math.rint(value)) value.toLong().toString() else value.toString()
    }

    /** "HH:mm"（两位小时，严格对齐拾光）→ 当日分钟；非法返回 null。 */
    fun parseHm(text: String): Int? {
        val t = text.trim()
        if (!HM_REGEX.matches(t)) return null
        val h = t.substring(0, 2).toInt()
        val mm = t.substring(3, 5).toInt()
        return h * 60 + mm
    }

    /** LocalDate → 第 1 周周一 00:00 的 epoch 毫秒（开学日所在 ISO 周的周一，对齐 WeekCalculator 语义）。 */
    fun semesterStartMillis(date: LocalDate): Long =
        com.buguake.timetable.data.WeekCalculator.mondayOfWeek(date, 1)
            .atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
}

/** 转换汇总（提示用户用）。 */
data class ConvertReport(
    var totalReceived: Int = 0,
    var imported: Int = 0,
    var skipped: Int = 0,
)
