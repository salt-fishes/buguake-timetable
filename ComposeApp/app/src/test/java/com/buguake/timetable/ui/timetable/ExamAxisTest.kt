package com.buguake.timetable.ui.timetable

import com.buguake.timetable.data.EntryWithCourse
import com.buguake.timetable.data.SectionTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalTime

/** 首页节次轴：混合周显示作息时间，纯考试周才显示考试时间。 */
class ExamAxisTest {

    private val sectionTimes = listOf(
        SectionTime(1, LocalTime.of(8, 0), LocalTime.of(8, 45)),
        SectionTime(2, LocalTime.of(8, 50), LocalTime.of(9, 35)),
        SectionTime(3, LocalTime.of(9, 55), LocalTime.of(10, 40)),
        SectionTime(4, LocalTime.of(10, 45), LocalTime.of(11, 30)),
    )

    private fun entry(
        id: Long,
        day: Int,
        weeksCsv: String,
        isCustomTime: Boolean = false,
        start: String = "",
        end: String = "",
    ) = EntryWithCourse(
        entryId = id,
        courseId = id,
        courseName = "课程$id",
        type = "",
        credit = "",
        colorIndex = 0,
        dayOfWeek = day,
        startSection = if (isCustomTime) null else 2,
        endSection = if (isCustomTime) null else 3,
        weeksCsv = weeksCsv,
        campus = "",
        building = "",
        room = "",
        teacher = "",
        isCustomTime = isCustomTime,
        customStartTime = start,
        customEndTime = end,
    )

    @Test
    fun `同一周既有课程又有考试 - 不覆盖节次轴`() {
        val regular = entry(1, day = 1, weeksCsv = "5")
        val exam = entry(2, day = 3, weeksCsv = "5", isCustomTime = true, start = "09:30", end = "11:00")

        val axis = buildAxisExamTimes(
            regularEntries = listOf(regular),
            examEntries = listOf(exam),
            week = 5,
            sectionTimes = sectionTimes,
        )
        assertTrue(axis.isEmpty())
    }

    @Test
    fun `当周只有考试 - 节次轴显示考试真实时间`() {
        val exam = entry(2, day = 3, weeksCsv = "5", isCustomTime = true, start = "09:30", end = "11:00")

        val axis = buildAxisExamTimes(
            regularEntries = emptyList(),
            examEntries = listOf(exam),
            week = 5,
            sectionTimes = sectionTimes,
        )
        // 09:30-11:00 与第 2/3/4 节重叠
        assertEquals(mapOf(2 to ("09:30" to "11:00"), 3 to ("09:30" to "11:00"), 4 to ("09:30" to "11:00")), axis)
    }

    @Test
    fun `其他周有课程不影响本周只有考试的轴`() {
        val regularOtherWeek = entry(1, day = 1, weeksCsv = "4")
        val exam = entry(2, day = 3, weeksCsv = "5", isCustomTime = true, start = "09:30", end = "11:00")

        val axis = buildAxisExamTimes(
            regularEntries = listOf(regularOtherWeek),
            examEntries = listOf(exam),
            week = 5,
            sectionTimes = sectionTimes,
        )
        assertEquals(setOf(2, 3, 4), axis.keys)
    }
}
