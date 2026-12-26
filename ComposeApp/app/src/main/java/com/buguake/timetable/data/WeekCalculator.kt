package com.buguake.timetable.data

import java.time.DayOfWeek
import java.time.LocalDate

/** 周次计算工具。 */
object WeekCalculator {

    /** 当前是第几周（第一周周一 = 第 1 周）；早于开学返回 <=0。
     *  必须用 floorDiv：Int 除法向零截断会让开学日前后 6 天内的日期误算成第 1 周
     *  （如开学 9-10、今天 9-2，差 -5 天，-5/7 截断 = 0 → 错得第 1 周）。 */
    fun currentWeek(semesterStart: LocalDate?, today: LocalDate = LocalDate.now()): Int {
        if (semesterStart == null) return 1
        // 归一到周一，容忍开学日设置非周一
        val startMonday = semesterStart.with(DayOfWeek.MONDAY)
        val days = java.time.temporal.ChronoUnit.DAYS.between(startMonday, today)
        return Math.floorDiv(days, 7).toInt() + 1
    }

    /** 某周的周一日期。 */
    fun mondayOfWeek(semesterStart: LocalDate, week: Int): LocalDate {
        val startMonday = semesterStart.with(DayOfWeek.MONDAY)
        return startMonday.plusWeeks((week - 1).toLong())
    }
}
