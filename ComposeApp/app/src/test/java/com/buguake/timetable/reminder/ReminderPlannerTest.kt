package com.buguake.timetable.reminder

import com.buguake.timetable.data.ComboScheduleRule
import com.buguake.timetable.data.EntryWithCourse
import com.buguake.timetable.data.ScheduleSettings
import com.buguake.timetable.data.SectionTime
import com.buguake.timetable.data.SettingsRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId

/** 提醒下一节计算：自定义时间、跨假期、同一时刻合并、组合作息、延迟容差。 */
class ReminderPlannerTest {

    private fun millisOf(date: LocalDate): Long =
        date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private val baseTimes = listOf(
        SectionTime(1, LocalTime.of(8, 0), LocalTime.of(8, 45)),
        SectionTime(2, LocalTime.of(8, 55), LocalTime.of(9, 40)),
        SectionTime(3, LocalTime.of(10, 0), LocalTime.of(10, 45)),
    )

    private fun settings(): ScheduleSettings {
        val start = LocalDate.of(2026, 9, 7) // 周一
        return SettingsRepository.defaultSettings().copy(
            semesterStart = millisOf(start),
            totalWeeks = 30,
            sectionsPerDay = 12,
            showWeekend = true,
            remindEnabled = true,
            remindMinutesBefore = 10,
            sectionTimes = baseTimes,
            baseSectionTimes = baseTimes,
            comboRules = emptyList(),
        )
    }

    private fun entry(
        id: Long,
        day: Int,
        weeksCsv: String,
        startSection: Int? = 1,
        name: String = "课程$id",
        isCustomTime: Boolean = false,
        customStart: String = "",
        customEnd: String = "",
    ) = EntryWithCourse(
        entryId = id,
        courseId = id,
        courseName = name,
        type = "",
        credit = "",
        colorIndex = 0,
        dayOfWeek = day,
        startSection = if (isCustomTime) null else startSection,
        endSection = if (isCustomTime) null else startSection,
        weeksCsv = weeksCsv,
        campus = "",
        building = "",
        room = "A101",
        teacher = "张老师",
        isCustomTime = isCustomTime,
        customStartTime = customStart,
        customEndTime = customEnd,
    )

    @Test
    fun `普通课程 - 按提前分钟数得到提醒时刻`() {
        val planned = ReminderPlanner.findNext(
            entries = listOf(entry(1, day = 1, weeksCsv = "1")),
            settings = settings(),
            from = LocalDateTime.of(2026, 9, 7, 6, 0),
        )
        assertEquals(LocalDateTime.of(2026, 9, 7, 7, 50), planned?.remindAt)
        assertEquals(LocalDateTime.of(2026, 9, 7, 8, 0), planned?.startAt)
        assertEquals(1, planned?.week)
        assertEquals(1, planned?.entries?.size)
    }

    @Test
    fun `自定义时间课程 - 按真实开始时间提醒`() {
        val planned = ReminderPlanner.findNext(
            entries = listOf(
                entry(
                    id = 2, day = 1, weeksCsv = "1", isCustomTime = true,
                    customStart = "08:10", customEnd = "09:20",
                )
            ),
            settings = settings(),
            from = LocalDateTime.of(2026, 9, 7, 6, 0),
        )
        assertEquals(LocalDateTime.of(2026, 9, 7, 8, 0), planned?.remindAt)
        assertEquals(LocalDateTime.of(2026, 9, 7, 8, 10), planned?.startAt)
    }

    @Test
    fun `长假超过 28 天 - 仍能找到下学期前的下一节课`() {
        val planned = ReminderPlanner.findNext(
            entries = listOf(entry(3, day = 1, weeksCsv = "20")),
            settings = settings(),
            from = LocalDateTime.of(2026, 9, 7, 6, 0),
        )
        val expectedDate = LocalDate.of(2026, 9, 7).plusWeeks(19)
        assertEquals(expectedDate.atTime(7, 50), planned?.remindAt)
        assertEquals(20, planned?.week)
    }

    @Test
    fun `开学前 - 能排到第 1 周第一节课`() {
        val planned = ReminderPlanner.findNext(
            entries = listOf(entry(4, day = 1, weeksCsv = "1")),
            settings = settings(),
            from = LocalDateTime.of(2026, 8, 1, 12, 0),
        )
        assertEquals(LocalDateTime.of(2026, 9, 7, 7, 50), planned?.remindAt)
    }

    @Test
    fun `同一时刻多门课 - 合并到同一提醒`() {
        val planned = ReminderPlanner.findNext(
            entries = listOf(
                entry(5, day = 1, weeksCsv = "1", name = "高等数学"),
                entry(6, day = 1, weeksCsv = "1", name = "大学英语"),
            ),
            settings = settings(),
            from = LocalDateTime.of(2026, 9, 7, 6, 0),
        )
        assertEquals(2, planned?.entries?.size)
        assertEquals(setOf("高等数学", "大学英语"), planned?.entries?.map { it.courseName }?.toSet())
    }

    @Test
    fun `组合作息 - 按当日生效时间计算`() {
        val s = settings().copy(
            comboRules = listOf(
                ComboScheduleRule(
                    comboName = "夏秋切换",
                    ruleName = "夏秋",
                    startDate = "2026-09-08",
                    endDate = "2026-09-08",
                    timeSlots = listOf(
                        SectionTime(1, LocalTime.of(9, 0), LocalTime.of(9, 45)),
                    ),
                )
            )
        )
        val planned = ReminderPlanner.findNext(
            entries = listOf(entry(7, day = 2, weeksCsv = "1")),
            settings = s,
            from = LocalDateTime.of(2026, 9, 8, 7, 0),
        )
        assertEquals(LocalDateTime.of(2026, 9, 8, 8, 50), planned?.remindAt)
        assertEquals(LocalDateTime.of(2026, 9, 8, 9, 0), planned?.startAt)
    }

    @Test
    fun `隐藏周末仅影响显示 - 周末课程仍会提醒`() {
        val s = settings().copy(showWeekend = false)
        val planned = ReminderPlanner.findNext(
            entries = listOf(entry(8, day = 6, weeksCsv = "1")),
            settings = s,
            from = LocalDateTime.of(2026, 9, 7, 6, 0),
        )
        assertEquals(LocalDateTime.of(2026, 9, 12, 7, 50), planned?.remindAt)
    }

    @Test
    fun `窗口闹钟晚到 - 在容差内仍匹配当前课程`() {
        val entries = listOf(entry(9, day = 1, weeksCsv = "1"))
        val missed = ReminderPlanner.findNext(
            entries, settings(), LocalDateTime.of(2026, 9, 7, 7, 58), graceSeconds = 0,
        )
        assertNull(missed)
        val late = ReminderPlanner.findNext(
            entries, settings(), LocalDateTime.of(2026, 9, 7, 7, 58), graceSeconds = 600,
        )
        assertEquals(LocalDateTime.of(2026, 9, 7, 7, 50), late?.remindAt)
        assertTrue(late != null)
    }
}
