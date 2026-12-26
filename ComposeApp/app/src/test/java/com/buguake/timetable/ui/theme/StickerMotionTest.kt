package com.buguake.timetable.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 越界阻尼：饱和、单调、奇对称（正负方向手感一致）。 */
class StickerMotionTest {

    @Test
    fun `rubberBand is zero inside the boundary`() {
        assertEquals(0f, rubberBand(0f, 1f), 0.0001f)
    }

    @Test
    fun `rubberBand saturates but never reaches the limit`() {
        val small = rubberBand(0.2f, 1f)
        // over=10 时 float 仍能区分 1 - e^-10，再大就与 1 无法区分了
        val large = rubberBand(10f, 1f)
        assertTrue(small > 0f)
        assertTrue(large > small)
        assertTrue(large < 1f)
        // 越拉越沉：无限远只逼近 limit
        assertTrue(large > 0.99f)
    }

    @Test
    fun `rubberBand is symmetric around zero`() {
        val a = rubberBand(2.7f, 0.8f)
        val b = rubberBand(-2.7f, 0.8f)
        assertEquals(a, -b, 0.0001f)
    }
}
