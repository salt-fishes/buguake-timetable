package com.buguake.timetable.reminder

import com.buguake.timetable.data.EntryWithCourse
import com.buguake.timetable.data.ScheduleSettings
import com.buguake.timetable.data.WeekCalculator
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** 下一次待触发的提醒（同一提醒时刻的多门课合并为一组）。 */
data class PlannedReminder(
    val remindAt: LocalDateTime,
    val startAt: LocalDateTime,
    val entries: List<EntryWithCourse>,
    val week: Int,
)

/**
 * 纯 Kotlin 的下一节提醒计算：不依赖 Android，便于单元测试。
 *
 * - 支持普通节次、自定义时间课程、按日期生效的组合作息；
 * - 扫描范围至少 28 天，并自动延伸到当前学期结束，避免寒暑假超过 28 天时提醒链中断；
 * - 同一提醒时刻的多门课合并返回；不再受「显示周末」纯展示开关影响。
 */
object ReminderPlanner {

    const val DEFAULT_SCAN_DAYS = 28
    const val MAX_SCAN_DAYS = 400

    fun findNext(
        entries: List<EntryWithCourse>,
        settings: ScheduleSettings,
        from: LocalDateTime,
        graceSeconds: Long = 0L,
        leadMinutesOverride: Int? = null,
        scanDaysOverride: Int? = null,
    ): PlannedReminder? {
        val lead = leadMinutesOverride ?: settings.remindMinutesBefore
        val lowerBound = from.minusSeconds(graceSeconds.coerceAtLeast(0L))
        val today = from.toLocalDate()
        val end = scanEndDate(settings, today, scanDaysOverride)
        val days = (ChronoUnit.DAYS.between(today, end) + 1)
            .coerceIn(1L, MAX_SCAN_DAYS.toLong()).toInt()

        var bestRemindAt: LocalDateTime? = null
        var bestStartAt: LocalDateTime? = null
        var bestWeek = 0
        val bestEntries = LinkedHashMap<Long, EntryWithCourse>()

        var date = today
        repeat(days) {
            val week = WeekCalculator.currentWeek(settings.semesterStartDate, date)
            if (week >= 1) {
                val dayTimes = settings.sectionTimesOn(date)
                for (e in entries) {
                    if (e.dayOfWeek != date.dayOfWeek.value || !e.isInWeek(week)) continue
                    val minutes = e.minutesOfDay(dayTimes) ?: continue
                    val start = date.atTime(minutes.first / 60, minutes.first % 60)
                    val remindAt = start.minusMinutes(lead.toLong())
                    if (remindAt.isBefore(lowerBound)) continue
                    when {
                        bestRemindAt == null || remindAt.isBefore(bestRemindAt) -> {
                            bestRemindAt = remindAt
                            bestStartAt = start
                            bestWeek = week
                            bestEntries.clear()
                            bestEntries[e.entryId] = e
                        }
                        remindAt == bestRemindAt -> bestEntries[e.entryId] = e
                    }
                }
            }
            date = date.plusDays(1)
        }
        val remindAt = bestRemindAt ?: return null
        val startAt = bestStartAt ?: return null
        return PlannedReminder(remindAt, startAt, bestEntries.values.toList(), bestWeek)
    }

    private fun scanEndDate(
        settings: ScheduleSettings,
        today: LocalDate,
        scanDaysOverride: Int?,
    ): LocalDate {
        val baseDays = (scanDaysOverride ?: DEFAULT_SCAN_DAYS).coerceIn(1, MAX_SCAN_DAYS)
        val minEnd = today.plusDays((baseDays - 1).toLong())
        val start = settings.semesterStartDate ?: return minEnd
        val semesterEnd = WeekCalculator.mondayOfWeek(start, settings.totalWeeks.coerceIn(8, 30))
            .plusDays(6)
        return if (semesterEnd.isAfter(minEnd)) semesterEnd else minEnd
    }
}
