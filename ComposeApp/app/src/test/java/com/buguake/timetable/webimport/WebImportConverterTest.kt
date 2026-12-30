package com.buguake.timetable.webimport

import com.buguake.timetable.data.SectionTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime

/** 桥 JSON → 内部模型转换（课程/自定义时间/配置/节次）。 */
class WebImportConverterTest {

    private val sectionTimes = listOf(
        SectionTime(1, LocalTime.of(8, 0), LocalTime.of(8, 45)),
        SectionTime(2, LocalTime.of(8, 55), LocalTime.of(9, 40)),
        SectionTime(3, LocalTime.of(10, 0), LocalTime.of(10, 45)),
        SectionTime(4, LocalTime.of(10, 55), LocalTime.of(11, 40)),
    )

    // ---- parseOtherCourses ----

    @Test
    fun `其他课程 - 去重、跳过无效项并保留教师与周次`() {
        val json = """
        [
          {"name":"机械课程设计","teacher":"孙长敬","weekDesc":"1-16周"},
          {"name":"思想政治理论课实践1","teacher":"林国治","weekDesc":"1-16周"},
          {"name":"机械课程设计","teacher":"孙长敬","weekDesc":"重复项"},
          {"name":"   ","teacher":"无名","weekDesc":""},
          {"name":"电子实习A","weeks":"1-6周"}
        ]
        """.trimIndent()
        val list = WebImportConverter.parseOtherCourses(json).getOrThrow()
        assertEquals(3, list.size)
        assertEquals("机械课程设计", list[0].name)
        assertEquals("孙长敬", list[0].teacher)
        assertEquals("1-16周", list[0].weekDesc)
        assertEquals((1..16).toList(), list[0].weeks)
        assertEquals("思想政治理论课实践1", list[1].name)
        assertEquals("林国治", list[1].teacher)
        assertEquals("电子实习A", list[2].name)
        assertEquals("1-6周", list[2].weekDesc)
        assertEquals((1..6).toList(), list[2].weeks)
    }

    @Test
    fun `其他课程 - 支持结构化 weeks 数组与单双周文本`() {
        val json = """
        [
          {"name":"金工实习","teacher":"王老师","weekDesc":"1-8周(单)"},
          {"name":"毕业实习","weeks":[2,4,6,8]}
        ]
        """.trimIndent()
        val list = WebImportConverter.parseOtherCourses(json).getOrThrow()
        assertEquals(listOf(1, 3, 5, 7), list[0].weeks)
        assertEquals(listOf(2, 4, 6, 8), list[1].weeks)
        assertEquals("2-8周(双)", list[1].weekDesc)
    }

    @Test
    fun `其他课程 - 空数组合法`() {
        assertTrue(WebImportConverter.parseOtherCourses("[]").getOrThrow().isEmpty())
    }

    // ---- convertCourses ----

    @Test
    fun `普通课程 - 字段映射与同名分组`() {
        val json = """
        [
          {"name":"高等数学","teacher":"张三","position":"教一 301","day":1,
           "startSection":1,"endSection":2,"weeks":[1,2,3]},
          {"name":"高等数学","teacher":"张三","position":"教一 302","day":3,
           "startSection":3,"endSection":3,"weeks":[1,2,3]},
          {"name":"大学英语","teacher":"李四","position":"文B 202","day":2,
           "startSection":3,"endSection":4,"weeks":[1,2,3,4]}
        ]
        """.trimIndent()
        val (parsed, report) = WebImportConverter.convertCourses(json).getOrThrow()

        assertEquals(2, report.imported)
        assertEquals(0, report.skipped)
        assertEquals(2, parsed.courses.size)
        val math = parsed.courses.first { it.name == "高等数学" }
        assertEquals("张三", math.teacher)
        val mathEntries = parsed.entries.filter { it.course == "高等数学" }
        assertEquals(2, mathEntries.size)
        assertEquals("教一 301", mathEntries[0].room)
        assertEquals("教一 302", mathEntries[1].room)
        assertEquals(listOf(1, 2, 3), mathEntries[0].weeks)
    }

    @Test
    fun `自定义时间课次 - 保留真实时间且不预映射节次`() {
        val json = """
        [{"name":"晨间实验","teacher":"","position":"","day":2,
          "weeks":[1],"isCustomTime":true,"customStartTime":"08:10","customEndTime":"10:20",
          "remark":"需预习"}]
        """.trimIndent()
        val (parsed, _) = WebImportConverter.convertCourses(json).getOrThrow()
        val e = parsed.entries.single()
        // 节次落位由 EntryWithCourse 按当前作息动态映射，转换层不写死
        assertNull(e.startSection)
        assertNull(e.endSection)
        assertTrue(e.isCustomTime)
        assertEquals("08:10", e.customStartTime)
        assertEquals("10:20", e.customEndTime)
        // 对齐拾光：导入时清空应用内部字段 remark
        assertEquals("", parsed.courses.single().remark)
    }

    @Test
    fun `自定义时间非法 - 整次导入失败`() {
        val json = """
        [
          {"name":"坏时间","teacher":"","position":"","day":1,
           "weeks":[1],"isCustomTime":true,"customStartTime":"8点","customEndTime":"09:00"},
          {"name":"好课","teacher":"","position":"","day":1,"startSection":1,"endSection":1,"weeks":[1]}
        ]
        """.trimIndent()
        assertTrue(WebImportConverter.convertCourses(json).isFailure)
    }

    @Test
    fun `自定义时间完全在网格外 - 节次为 null 但不丢课`() {
        val json = """
        [{"name":"晨训","teacher":"","position":"","day":1,
          "weeks":[1],"isCustomTime":true,"customStartTime":"06:00","customEndTime":"06:50"}]
        """.trimIndent()
        val (parsed, _) = WebImportConverter.convertCourses(json).getOrThrow()
        val e = parsed.entries.single()
        assertNull(e.startSection)
        assertNull(e.endSection)
        assertEquals(1, parsed.courses.size)
    }

    @Test
    fun `无效条目 - 逐条跳过并计数`() {
        val json = """
        [
          {"name":"","teacher":"","position":"","day":1,"startSection":1,"weeks":[1]},
          {"name":"坏星期","teacher":"","position":"","day":9,"startSection":1,"weeks":[1]},
          {"name":"缺节次","teacher":"","position":"","day":1,"weeks":[1]},
          {"name":"好课","teacher":"","position":"","day":1,"startSection":1,"endSection":1,"weeks":[1]}
        ]
        """.trimIndent()
        val (parsed, report) = WebImportConverter.convertCourses(json).getOrThrow()
        assertEquals(4, report.totalReceived)
        assertEquals(1, report.imported)
        assertEquals(3, report.skipped)
        assertEquals(listOf("好课"), parsed.courses.map { it.name })
    }

    @Test
    fun `空课程数组 - 报错而非空课表`() {
        val result = WebImportConverter.convertCourses("[]")
        assertTrue(result.isFailure)
    }

    @Test
    fun `应用内部字段 - 导入时清空 remark 与 color`() {
        val json = """[{"name":"课","teacher":"","position":"","day":1,"startSection":1,
            "endSection":1,"weeks":[1],"remark":"${"甲".repeat(400)}","color":"#FF0000"}]"""
        val (parsed, _) = WebImportConverter.convertCourses(json).getOrThrow()
        assertEquals("", parsed.courses.single().remark)
    }

    // ---- parseCourseConfig ----

    @Test
    fun `配置解析 - 开学日与总周数`() {
        val cfg = WebImportConverter.parseCourseConfig(
            """{"semesterStartDate":"2026-09-07","semesterTotalWeeks":18}"""
        ).getOrThrow()
        assertEquals(LocalDate.of(2026, 9, 7), cfg.semesterStartDate)
        assertEquals(18, cfg.semesterTotalWeeks)
    }

    @Test
    fun `配置解析 - 坏日期报错`() {
        val result = WebImportConverter.parseCourseConfig("""{"semesterStartDate":"明年开学"}""")
        assertTrue(result.isFailure)
    }

    @Test
    fun `开学日转第 1 周周一 - 非周一开学归到所在周`() {
        // 2026-09-09 是周三 → 第 1 周周一为 2026-09-07
        val millis = WebImportConverter.semesterStartMillis(LocalDate.of(2026, 9, 9))
        val expected = LocalDate.of(2026, 9, 7).atStartOfDay(java.time.ZoneId.systemDefault())
            .toInstant().toEpochMilli()
        assertEquals(expected, millis)
    }

    // ---- parseTimeSlots ----

    @Test
    fun `节次表 - 全部无效报错`() {
        assertTrue(WebImportConverter.parseTimeSlots("""[{"foo":1}]""").isFailure)
    }

    @Test
    fun `节次表 - 空数组合法且保留原作息`() {
        assertTrue(WebImportConverter.parseTimeSlots("[]").getOrThrow().isEmpty())
    }

    @Test
    fun `HH MM 解析 - 边界与非法`() {
        assertEquals(0, WebImportConverter.parseHm("00:00"))
        assertEquals(23 * 60 + 59, WebImportConverter.parseHm("23:59"))
        assertNull(WebImportConverter.parseHm("24:00"))
        assertNull(WebImportConverter.parseHm("8:0"))
        assertNull(WebImportConverter.parseHm(""))
    }

    // ---- credit ----

    @Test
    fun `学分字段 - 数字格式化为整数字符串或小数`() {
        val json = """
        [
          {"name":"高等数学","teacher":"","position":"","day":1,"startSection":1,"endSection":2,"weeks":[1],"credit":4.0},
          {"name":"大学物理","teacher":"","position":"","day":2,"startSection":1,"endSection":2,"weeks":[1],"credit":3.5}
        ]
        """.trimIndent()
        val (parsed, _) = WebImportConverter.convertCourses(json).getOrThrow()
        assertEquals("4", parsed.courses.first { it.name == "高等数学" }.credit)
        assertEquals("3.5", parsed.courses.first { it.name == "大学物理" }.credit)
    }

    // ---- parseTimeSlots strictness ----

    @Test
    fun `节次表 - 有效行解析并按节次排序`() {
        val slots = WebImportConverter.parseTimeSlots(
            """[{"number":2,"startTime":"08:55","endTime":"09:40"},
               {"number":1,"startTime":"08:00","endTime":"08:45"}]"""
        ).getOrThrow()
        assertEquals(2, slots.size)
        assertEquals(1, slots[0].section)
        assertEquals(LocalTime.of(8, 55), slots[1].start)
    }

    @Test
    fun `节次表 - 编号不连续或非从1开始报错`() {
        assertTrue(
            WebImportConverter.parseTimeSlots(
                """[{"number":2,"startTime":"08:55","endTime":"09:40"}]"""
            ).isFailure
        )
        assertTrue(
            WebImportConverter.parseTimeSlots(
                """[{"number":1,"startTime":"08:00","endTime":"08:45"},
                   {"number":3,"startTime":"10:00","endTime":"10:45"}]"""
            ).isFailure
        )
    }

    @Test
    fun `节次表 - 时间格式错误或重叠报错`() {
        assertTrue(
            WebImportConverter.parseTimeSlots(
                """[{"number":1,"startTime":"8:00","endTime":"08:45"}]"""
            ).isFailure
        )
        assertTrue(
            WebImportConverter.parseTimeSlots(
                """[{"number":1,"startTime":"08:30","endTime":"08:20"}]"""
            ).isFailure
        )
        assertTrue(
            WebImportConverter.parseTimeSlots(
                """[{"number":1,"startTime":"08:00","endTime":"08:50"},
                   {"number":2,"startTime":"08:45","endTime":"09:30"}]"""
            ).isFailure
        )
    }

    // ---- parseComboSchedule ----

    private val baseSlots = listOf(
        SectionTime(1, LocalTime.of(8, 0), LocalTime.of(8, 45)),
        SectionTime(2, LocalTime.of(8, 55), LocalTime.of(9, 40)),
        SectionTime(3, LocalTime.of(10, 0), LocalTime.of(10, 45)),
        SectionTime(4, LocalTime.of(10, 55), LocalTime.of(11, 40)),
    )

    @Test
    fun `组合作息 - 草稿覆盖对应节次，缺省补齐，超出丢弃`() {
        val json = """
        {
          "name": "冬夏作息",
          "publicSchedules": [
            {
              "name": "夏季", "startDate": "2026-05-01", "endDate": "2026-09-30",
              "defaultClassDuration": 50, "defaultBreakDuration": 5,
              "timeSlots": [
                {"number":1,"startTime":"07:30","endTime":"08:15"},
                {"number":2,"startTime":"08:25","endTime":"09:10"},
                {"number":9,"startTime":"23:00","endTime":"23:45"}
              ]
            }
          ]
        }
        """.trimIndent()
        val combo = WebImportConverter.parseComboSchedule(json, baseSlots).getOrThrow()
        assertEquals("冬夏作息", combo.name)
        val s = combo.publicSchedules.single()
        assertEquals("夏季", s.name)
        assertEquals(LocalDate.of(2026, 5, 1), s.startDate)
        assertEquals(LocalDate.of(2026, 9, 30), s.endDate)
        assertEquals(50, s.defaultClassDuration)
        assertEquals(5, s.defaultBreakDuration)
        assertEquals(4, s.timeSlots.size)
        assertEquals(LocalTime.of(7, 30), s.timeSlots[0].start)
        assertEquals(LocalTime.of(8, 15), s.timeSlots[0].end)
        // 第 3、4 节未在草稿给出：沿用基础作息
        assertEquals(LocalTime.of(10, 0), s.timeSlots[2].start)
        assertEquals(LocalTime.of(11, 40), s.timeSlots[3].end)
    }

    @Test
    fun `组合作息 - 日期格式或先后顺序非法报错`() {
        val badDate = """{"publicSchedules":[{"name":"x","startDate":"2026/05/01","endDate":"2026-09-30","timeSlots":[]}]}"""
        assertTrue(WebImportConverter.parseComboSchedule(badDate, baseSlots).isFailure)
        val reversed = """{"publicSchedules":[{"name":"x","startDate":"2026-10-01","endDate":"2026-09-30","timeSlots":[]}]}"""
        assertTrue(WebImportConverter.parseComboSchedule(reversed, baseSlots).isFailure)
    }

    @Test
    fun `组合作息 - 覆盖后节次重叠或时间倒置报错`() {
        val overlap = """{"publicSchedules":[{"name":"x","startDate":"2026-05-01","endDate":"2026-09-30",
            "timeSlots":[{"number":2,"startTime":"08:30","endTime":"09:10"}]}]}"""
        assertTrue(WebImportConverter.parseComboSchedule(overlap, baseSlots).isFailure)
        val reversed = """{"publicSchedules":[{"name":"x","startDate":"2026-05-01","endDate":"2026-09-30",
            "timeSlots":[{"number":1,"startTime":"09:00","endTime":"08:00"}]}]}"""
        assertTrue(WebImportConverter.parseComboSchedule(reversed, baseSlots).isFailure)
    }

    @Test
    fun `组合作息 - 缺少基础作息或空方案`() {
        assertTrue(
            WebImportConverter.parseComboSchedule(
                """{"publicSchedules":[]}""", emptyList()
            ).isFailure
        )
        val empty = WebImportConverter.parseComboSchedule(
            """{"name":"空方案","publicSchedules":[]}""", baseSlots
        ).getOrThrow()
        assertTrue(empty.publicSchedules.isEmpty())
    }
}
