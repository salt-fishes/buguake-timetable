package com.buguake.timetable.data

import com.buguake.timetable.schedule.ParsedSchedule
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/** 单节课起止时间。 */
data class SectionTime(
    val section: Int,
    val start: LocalTime,
    val end: LocalTime,
)

/** 已保存的作息表预设（快捷切换用）。 */
data class SectionPreset(val name: String, val csv: String)

/**
 * 组合作息规则（按日期范围生效的公共作息）。
 * 与拾光 `comboSchedule.publicSchedules` 语义一致：timeSlots 已按基础作息补齐为完整节次表。
 */
data class ComboScheduleRule(
    val comboName: String,
    val ruleName: String,
    val startDate: String,   // yyyy-MM-dd（ISO，可直接按字符串比较）
    val endDate: String,
    val defaultClassDuration: Int = 45,
    val defaultBreakDuration: Int = 10,
    val timeSlots: List<SectionTime>,
)

/** 组合作息实体 → 纯模型（解码节次 CSV）。 */
fun ComboScheduleRuleEntity.toComboRule(): ComboScheduleRule = ComboScheduleRule(
    comboName = comboName,
    ruleName = ruleName,
    startDate = startDate,
    endDate = endDate,
    defaultClassDuration = defaultClassDuration,
    defaultBreakDuration = defaultBreakDuration,
    timeSlots = SettingsRepository.decodeSections(sectionTimesCsv),
)

/** 组合作息解析：按日期匹配第一条区间规则，未命中回退基础作息。 */
object ComboScheduleResolver {

    fun effectiveSectionTimes(
        baseTimes: List<SectionTime>,
        rules: List<ComboScheduleRule>,
        date: LocalDate,
    ): List<SectionTime> {
        if (rules.isEmpty()) return baseTimes
        val key = date.toString()
        val matched = rules.firstOrNull { key in it.startDate..it.endDate } ?: return baseTimes
        if (matched.timeSlots.isEmpty()) return baseTimes
        return baseTimes.map { base ->
            matched.timeSlots.firstOrNull { it.section == base.section } ?: base
        }
    }
}

/** 适配脚本导入的课表配置（字段对齐拾光 CourseConfigJsonModel）。 */
data class ImportedCourseConfig(
    val semesterStartDate: LocalDate?,
    val semesterTotalWeeks: Int = 20,
    val defaultClassDuration: Int = 45,
    val defaultBreakDuration: Int = 10,
    val firstDayOfWeek: Int = 1,
)

/** 无固定星期/节次的课程（如实践课、课程设计）：仅在课表页「其他课程」区域展示。 */
data class OtherCourse(
    val name: String,
    val teacher: String = "",
    val weekDesc: String = "",
    /** 结构化周次（1..60）；空表示未提供/无法解析，按每周显示。 */
    val weeks: List<Int> = emptyList(),
)

/**
 * 一次适配脚本导入的完整结果（脚本执行期间只在内存暂存，用户选择目标课表后统一落库）。
 * [timeSlots] / [config] / [comboRules] 为 null 表示脚本未提供；[comboRules] 为空列表表示明确导入空方案。
 * [otherCourses] 为空表示脚本未提供或无此类课程（覆盖导入时会清空目标课表原有其他课程）。
 */
data class ImportedTimetable(
    val schedule: ParsedSchedule,
    val timeSlots: List<SectionTime>? = null,
    val config: ImportedCourseConfig? = null,
    val comboName: String = "",
    val comboRules: List<ComboScheduleRule>? = null,
    val otherCourses: List<OtherCourse> = emptyList(),
)

/** 用户设置（全局显示项 + 活动课表派生的学期信息）。 */
data class ScheduleSettings(
    val semesterStart: Long,          // 活动课表第一周周一 00:00 的 epoch 毫秒
    val sectionsPerDay: Int,          // 一日节数（作息表按此截取/补全）
    val totalWeeks: Int,              // 活动课表总周数（默认 17）
    val showWeekend: Boolean,         // 显示周末列（默认开）
    val showNonCurrentWeek: Boolean,  // 显示非本周课程（默认关，淡化展示）
    val showTeacherOnBlock: Boolean,  // 课程块显示教师（默认开）
    val showLocationOnBlock: Boolean, // 课程块显示地点（默认开）
    val darkMode: String,             // system / light / dark
    val sectionTimes: List<SectionTime>,
    /** 基础作息（未叠加组合作息），用于按日期推导任意一天的生效作息。 */
    val baseSectionTimes: List<SectionTime> = emptyList(),
    /** 活动课表的组合作息规则（按导入顺序）。 */
    val comboRules: List<ComboScheduleRule> = emptyList(),
    val remindEnabled: Boolean,       // 上课前提醒（默认关）
    val remindMinutesBefore: Int,     // 提前提醒分钟数（5/10/15/20）
    val customBgEnabled: Boolean,     // 实验性：自定义背景图（磨砂玻璃风格）
    val customBgPath: String,         // 背景图文件路径（应用私有目录，空 = 未设置）
    val customBgBlurDp: Int,          // 背景模糊强度（dp，0..28）
    val timetableId: Long = 0,        // 活动课表 id（0 = 尚未就绪）
    val timetableName: String = "",   // 活动课表名
    val showExamsOnHome: Boolean = true, // 首页课表是否叠加显示教务考试（默认开）
    val moveScope: String = SettingsRepository.MOVE_SCOPE_ASK, // 长按移动课程范围：ask/this_week/rest_of_term
    val themeColorMode: String = "default", // 主题色来源：default（贴纸原色）/ system（壁纸取种）/ custom
    val themeSeedColor: Int = 0,            // 自定义主题色（品牌底，ARGB；仅 mode=custom 时生效）
    val themeTextColor: Int = 0,            // 自定义文字色（压在主题色上，ARGB；仅 mode=custom 时生效）
    val motionTilt: Boolean = false,        // 纸面受力：课表投影随手持倾角微动（默认关，仅课表页前台监听）
) {
    /** 指定日期生效的作息（命中组合作息规则则覆盖对应节次，否则用基础作息）。 */
    fun sectionTimesOn(date: LocalDate): List<SectionTime> {
        val base = baseSectionTimes.ifEmpty { sectionTimes }
        return ComboScheduleResolver.effectiveSectionTimes(base, comboRules, date)
    }

    val semesterStartDate: LocalDate?
        get() = if (semesterStart == 0L) null
        else java.time.Instant.ofEpochMilli(semesterStart)
            .atZone(ZoneId.systemDefault()).toLocalDate()
}
