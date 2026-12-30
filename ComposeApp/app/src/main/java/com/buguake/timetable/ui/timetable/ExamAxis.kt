package com.buguake.timetable.ui.timetable

import com.buguake.timetable.data.EntryWithCourse
import com.buguake.timetable.data.SectionTime

/**
 * 首页节次轴的考试时间覆盖规则：
 * - 当周只要存在常规课程（即使开启了「显示非本周课程」以外的情况，课程仍属于该周），
 *   节次轴保持作息时间，考试真实时间只在点击考试详情时查看；
 * - 当周只有考试、没有常规课程时，被考试覆盖的节次改显考试真实起止时间。
 */
internal fun buildAxisExamTimes(
    regularEntries: List<EntryWithCourse>,
    examEntries: List<EntryWithCourse>,
    week: Int,
    sectionTimes: List<SectionTime>,
): Map<Int, Pair<String, String>> {
    if (regularEntries.any { week in it.weeks }) return emptyMap()
    return buildMap {
        examEntries.forEach { entry ->
            if (week !in entry.weeks) return@forEach
            val eff = entry.withEffectiveSections(sectionTimes) ?: return@forEach
            val start = entry.customStartTime.ifBlank { return@forEach }
            val end = entry.customEndTime.ifBlank { return@forEach }
            val s0 = eff.startSection ?: return@forEach
            val e0 = eff.endSection ?: s0
            for (sec in s0..e0) put(sec, start to end)
        }
    }
}
