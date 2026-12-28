package com.buguake.timetable.webimport

import com.buguake.timetable.data.EntryWithCourse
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
 * isCustomTime, customStartTime?, customEndTime?, color?, remark?}；
 * 配置 {semesterStartDate?, semesterTotalWeeks=20, defaultClassDuration=45,
 * defaultBreakDuration=10, firstDayOfWeek=1}；节次 {number, startTime, endTime, alias?}。
 * color 字段忽略（本项目按课程名稳定哈希分配色板）。
 */
object WebImportConverter {

    // ---- 课程 ----

    /**
     * 桥 saveImportedCourses 的课程 JSON → [ParsedSchedule]。
     *
     * 自定义时间段课次（isCustomTime=true）：真实时间保留在条目上，同时按
     * [sectionTimes] 把时间重叠节次写入 start/endSection 供网格落位；
     * 完全在网格外的课次 startSection 为 null（仅今日页/详情可见，不丢课）。
     * 无法解析的条目跳过并计入 [ConvertReport.skipped]。
     */
    fun convertCourses(
        coursesJsonString: String,
        sectionTimes: List<SectionTime>,
    ): Result<Pair<ParsedSchedule, ConvertReport>> = runCatching {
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
                val sm = parseHm(customStart)
                val em = parseHm(customEnd)
                if (sm == null || em == null) {
                    report.skipped++; continue
                }
                // 时间重叠节次 → 网格落位区间；无重叠则保持在网格外
                val mapped = EntryWithCourse.customTimeSections(sm, em, sectionTimes)
                startSection = mapped?.first
                endSection = mapped?.last
            } else if (startSection == null) {
                // 非自定义课次必须有节次
                report.skipped++; continue
            }

            val teacher = o.optString("teacher", "").trim()
            val remark = o.optString("remark", "").trim()
            val credit = parseCredit(o)
            if (name !in courses) {
                courses[name] = ParsedCourse(
                    name = name, type = "", credit = credit,
                    teacher = teacher, campus = "", building = "", room = "",
                    classNo = "", composition = "",
                    remark = remark.take(300),
                )
                entriesByCourse[name] = mutableListOf()
            } else if (remark.isNotBlank() && courses[name]!!.remark.isBlank()) {
                // 同名课多条目：取首条非空备注
                courses[name] = courses[name]!!.copy(remark = remark.take(300))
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

    // ---- 配置 ----

    data class CourseConfig(
        val semesterStartDate: LocalDate?,
        val semesterTotalWeeks: Int?,
    )

    fun parseCourseConfig(configJsonString: String): Result<CourseConfig> = runCatching {
        val o = JSONObject(configJsonString)
        val dateStr = o.optString("semesterStartDate", "").trim()
        CourseConfig(
            semesterStartDate = dateStr.takeIf { it.isNotBlank() }?.let {
                runCatching { LocalDate.parse(it) }.getOrNull()
                    ?: throw IOException("开学日期格式无效：$it（应为 yyyy-MM-dd）")
            },
            semesterTotalWeeks = if (o.has("semesterTotalWeeks")) o.getInt("semesterTotalWeeks") else null,
        )
    }

    // ---- 节次时间表 ----

    /** 桥 savePresetTimeSlots → SectionTime 列表（无效行过滤；空结果视为错误）。 */
    fun parseTimeSlots(timeSlotsJsonString: String): Result<List<SectionTime>> = runCatching {
        val arr = JSONArray(timeSlotsJsonString)
        val slots = (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val number = o.optInt("number", -1)
            if (number <= 0) return@mapNotNull null
            val start = parseHm(o.optString("startTime", "")) ?: return@mapNotNull null
            val end = parseHm(o.optString("endTime", "")) ?: return@mapNotNull null
            SectionTime(
                section = number,
                start = LocalTime.of(start / 60, start % 60),
                end = LocalTime.of(end / 60, end % 60),
            )
        }.distinctBy { it.section }.sortedBy { it.section }
        if (slots.isEmpty()) throw IOException("节次时间表为空或全部无效（需 number/startTime/endTime 字段）")
        slots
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
                    ?: throw IOException("作息「$ruleName」第 $number 节开始时间无效：$startText")
                val em = parseHm(endText)
                    ?: throw IOException("作息「$ruleName」第 $number 节结束时间无效：$endText")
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
            validateAlignedSlots(aligned, ruleName)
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

    private fun validateAlignedSlots(slots: List<SectionTime>, ruleName: String) {
        var prevEnd = -1
        for ((index, slot) in slots.withIndex()) {
            if (slot.section != index + 1) {
                throw IOException("作息「$ruleName」节次须从 1 开始连续编号")
            }
            val start = slot.start.hour * 60 + slot.start.minute
            val end = slot.end.hour * 60 + slot.end.minute
            if (start >= end) {
                throw IOException("作息「$ruleName」第 ${slot.section} 节开始时间必须早于结束时间")
            }
            if (prevEnd >= 0 && start < prevEnd) {
                throw IOException("作息「$ruleName」第 ${slot.section} 节与前一节时间重叠")
            }
            prevEnd = end
        }
    }

    private fun parseCredit(o: JSONObject): String {
        if (!o.has("credit") || o.isNull("credit")) return ""
        val value = o.optDouble("credit", Double.NaN)
        if (!value.isFinite()) return o.optString("credit", "").trim()
        return if (value == Math.rint(value)) value.toLong().toString() else value.toString()
    }

    /** "HH:mm" → 当日分钟；非法返回 null。 */
    fun parseHm(text: String): Int? {
        val m = Regex("^(\\d{1,2}):(\\d{2})$").find(text.trim()) ?: return null
        val h = m.groupValues[1].toInt()
        val mm = m.groupValues[2].toInt()
        if (h !in 0..23 || mm !in 0..59) return null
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
