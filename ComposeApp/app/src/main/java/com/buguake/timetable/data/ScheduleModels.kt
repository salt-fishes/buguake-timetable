package com.buguake.timetable.data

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
    val semesterStartDate: LocalDate?
        get() = if (semesterStart == 0L) null
        else java.time.Instant.ofEpochMilli(semesterStart)
            .atZone(ZoneId.systemDefault()).toLocalDate()
}
