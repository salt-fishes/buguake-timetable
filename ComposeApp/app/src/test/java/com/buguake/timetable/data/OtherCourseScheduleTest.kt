package com.buguake.timetable.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 其他课程周次解析与按周显示规则。 */
class OtherCourseScheduleTest {

    @Test
    fun `解析常见周次文本`() {
        assertEquals((1..16).toList(), OtherCourseSchedule.parseWeeks("1-16周"))
        assertEquals((1..16).toList(), OtherCourseSchedule.parseWeeks("第1-16周"))
        assertEquals(listOf(1, 3, 5, 7), OtherCourseSchedule.parseWeeks("1-8周(单)"))
        assertEquals(listOf(2, 4, 6, 8), OtherCourseSchedule.parseWeeks("1-8周（双）"))
        assertEquals(listOf(1, 2, 3, 10, 11), OtherCourseSchedule.parseWeeks("1-3、10-11周"))
        assertEquals((1..4).toList(), OtherCourseSchedule.parseWeeks("1，2，3，4"))
        assertEquals(emptyList<Int>(), OtherCourseSchedule.parseWeeks("小学期"))
        assertEquals(emptyList<Int>(), OtherCourseSchedule.parseWeeks(""))
    }

    @Test
    fun `压缩周次列表为展示文本`() {
        assertEquals("1-16周", OtherCourseSchedule.formatWeeks((1..16).toList()))
        assertEquals("1-15周(单)", OtherCourseSchedule.formatWeeks((1..15 step 2).toList()))
        assertEquals("2-8周(双)", OtherCourseSchedule.formatWeeks(listOf(2, 4, 6, 8)))
        assertEquals("1-3,5,8-10周", OtherCourseSchedule.formatWeeks(listOf(1, 2, 3, 5, 8, 9, 10)))
        assertEquals("", OtherCourseSchedule.formatWeeks(emptyList()))
    }

    @Test
    fun `按周次过滤其他课程`() {
        val visible = OtherCourseSchedule.isVisibleInWeek("", "1-6周", 5)
        assertTrue(visible)
        assertFalse(OtherCourseSchedule.isVisibleInWeek("", "1-6周", 7))
        assertFalse(OtherCourseSchedule.isVisibleInWeek("", "1-6周", 0))
        assertTrue(OtherCourseSchedule.isVisibleInWeek("", "1-6周", 1))

        // 结构化 weeksCsv 优先于 weekDesc
        assertTrue(OtherCourseSchedule.isVisibleInWeek("1,3,5", "全部周次", 3))
        assertFalse(OtherCourseSchedule.isVisibleInWeek("1,3,5", "全部周次", 4))

        // 解析不到周次时按每周显示（学期内）
        assertTrue(OtherCourseSchedule.isVisibleInWeek("", "小学期", 2))
        assertFalse(OtherCourseSchedule.isVisibleInWeek("", "小学期", 0))
    }

    @Test
    fun `周次展示优先使用原始描述`() {
        assertEquals("1-16周", OtherCourseSchedule.displayWeekText("1,2,3", "1-16周"))
        assertEquals("1-3周", OtherCourseSchedule.displayWeekText("1,2,3", ""))
    }
}
