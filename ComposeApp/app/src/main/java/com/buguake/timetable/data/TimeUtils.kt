package com.buguake.timetable.data

import java.time.LocalTime
import java.time.format.DateTimeFormatter

/** 时间显示与节次换算工具。 */
object TimeUtils {

    private val HM: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    fun hm(t: LocalTime): String = t.format(HM)

    /** 压缩有序周列表为区间文案："1-3,5-15"。 */
    fun compressInts(list: Collection<Int>): String {
        if (list.isEmpty()) return ""
        val sorted = list.toSortedSet()
        val parts = mutableListOf<String>()
        var start = sorted.first(); var prev = start
        for (v in sorted.drop(1)) {
            if (v == prev + 1) { prev = v; continue }
            parts.add(if (start == prev) "$start" else "$start-$prev")
            start = v; prev = v
        }
        parts.add(if (start == prev) "$start" else "$start-$prev")
        return parts.joinToString(",")
    }

    /** 节次的起止分钟（当天 00:00 起），找不到返回 null。 */
    fun sectionMinutes(times: List<SectionTime>, section: Int): Pair<Int, Int>? =
        times.firstOrNull { it.section == section }?.let {
            it.start.hour * 60 + it.start.minute to it.end.hour * 60 + it.end.minute
        }
}

/** 周几中文简称（下标 = dayOfWeek - 1）。 */
val WEEKDAY_SHORT_NAMES = listOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

/** 周几中文全称（下标 = dayOfWeek - 1）。 */
val WEEKDAY_FULL_NAMES = listOf("星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日")
