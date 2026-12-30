package com.buguake.timetable.data

import com.buguake.timetable.ui.theme.CourseBlockPalettes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 课程配色分配：色板占满后必须回退复用，不能无限循环卡死导入。 */
class CourseColorAssignmentTest {

    @Test
    fun `课程数超过色板数时色板内唯一且不卡死`() {
        val paletteSize = CourseBlockPalettes.size
        val used = mutableSetOf<Int>()
        val indices = (1..paletteSize + 4).map { i ->
            val assigned = ScheduleRepository.freeColorIndex(
                ScheduleRepository.colorIndexFor("课程$i"),
                used,
            )
            used.add(assigned)
            assigned
        }
        assertEquals(paletteSize + 4, indices.size)
        // 前 paletteSize 门课颜色互不相同
        assertEquals(paletteSize, indices.take(paletteSize).toSet().size)
        // 超出部分合法复用已有色板
        assertTrue(indices.all { it in 0 until paletteSize })
    }

    @Test
    fun `空色板或重复期望色也稳定返回合法索引`() {
        val n = CourseBlockPalettes.size
        assertEquals(0, ScheduleRepository.freeColorIndex(0, (0 until n).toSet()))
        val idx = ScheduleRepository.freeColorIndex(5, emptySet())
        assertEquals(5 % n, idx)
        assertTrue(idx in 0 until n)
    }
}
