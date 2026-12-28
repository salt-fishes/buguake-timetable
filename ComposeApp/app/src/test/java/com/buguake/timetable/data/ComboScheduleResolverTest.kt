package com.buguake.timetable.data

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

/** 组合作息按日期匹配与基础作息回退。 */
class ComboScheduleResolverTest {

    private val base = listOf(
        SectionTime(1, LocalTime.of(8, 0), LocalTime.of(8, 45)),
        SectionTime(2, LocalTime.of(8, 55), LocalTime.of(9, 40)),
    )

    private val summer = ComboScheduleRule(
        comboName = "冬夏作息",
        ruleName = "夏季",
        startDate = "2026-05-01",
        endDate = "2026-09-30",
        timeSlots = listOf(
            SectionTime(1, LocalTime.of(7, 30), LocalTime.of(8, 15)),
            SectionTime(2, LocalTime.of(8, 25), LocalTime.of(9, 10)),
        ),
    )

    private val winter = ComboScheduleRule(
        comboName = "冬夏作息",
        ruleName = "冬季",
        startDate = "2026-10-01",
        endDate = "2027-04-30",
        timeSlots = listOf(
            SectionTime(1, LocalTime.of(8, 30), LocalTime.of(9, 15)),
            SectionTime(2, LocalTime.of(9, 25), LocalTime.of(10, 10)),
        ),
    )

    @Test
    fun `命中区间 - 使用对应公共作息`() {
        val summerTimes = ComboScheduleResolver.effectiveSectionTimes(base, listOf(summer, winter), LocalDate.of(2026, 6, 1))
        assertEquals(LocalTime.of(7, 30), summerTimes[0].start)
        val winterTimes = ComboScheduleResolver.effectiveSectionTimes(base, listOf(summer, winter), LocalDate.of(2026, 11, 1))
        assertEquals(LocalTime.of(8, 30), winterTimes[0].start)
    }

    @Test
    fun `区间边界 - 起止日当天生效`() {
        val start = ComboScheduleResolver.effectiveSectionTimes(base, listOf(summer), LocalDate.of(2026, 5, 1))
        assertEquals(LocalTime.of(7, 30), start[0].start)
        val end = ComboScheduleResolver.effectiveSectionTimes(base, listOf(summer), LocalDate.of(2026, 9, 30))
        assertEquals(LocalTime.of(7, 30), end[0].start)
    }

    @Test
    fun `未命中或规则为空 - 回退基础作息`() {
        val outside = ComboScheduleResolver.effectiveSectionTimes(base, listOf(summer, winter), LocalDate.of(2026, 4, 30))
        assertEquals(base, outside)
        val none = ComboScheduleResolver.effectiveSectionTimes(base, emptyList(), LocalDate.of(2026, 6, 1))
        assertEquals(base, none)
    }

    @Test
    fun `多条规则同时命中 - 取列表顺序第一条`() {
        val duplicate = summer.copy(
            ruleName = "覆盖夏季",
            timeSlots = listOf(
                SectionTime(1, LocalTime.of(6, 0), LocalTime.of(6, 45)),
                SectionTime(2, LocalTime.of(6, 55), LocalTime.of(7, 40)),
            ),
        )
        val times = ComboScheduleResolver.effectiveSectionTimes(
            base, listOf(summer, duplicate), LocalDate.of(2026, 6, 1),
        )
        assertEquals(LocalTime.of(7, 30), times[0].start)
    }
}
