package com.buguake.timetable.data

/**
 * 「其他课程」（无固定星期/节次）的周次解析与展示工具。
 *
 * 兼容教务导出的多种周次写法：`1-16周`、`第1-16周`、`1-16周(单)`、`1,3,5周`、
 * 全角括号/逗号与纯数字区间；解析不到周次时返回空列表（表示不限制周次）。
 */
object OtherCourseSchedule {

    private val SEGMENT_REGEX = Regex("""(\d+)\s*(?:-\s*(\d+))?\s*(?:\(\s*(单|双)\s*\)|(单|双))?""")

    /** 解析周次文本为去重升序周次列表；无法识别的片段会被忽略。 */
    fun parseWeeks(text: String): List<Int> {
        if (text.isBlank()) return emptyList()
        val normalized = buildString {
            for (raw in text) {
                when (raw) {
                    in '０'..'９' -> append('0' + (raw - '０'))
                    '，', '、', '；', ';' -> append(',')
                    '（' -> append('(')
                    '）' -> append(')')
                    '－', '—', '–', '~', '～', '至', '到' -> append('-')
                    '第', '周' -> Unit
                    else -> append(raw)
                }
            }
        }
        val result = sortedSetOf<Int>()
        for (part in normalized.split(',')) {
            val segment = part.trim()
            if (segment.isEmpty()) continue
            val match = SEGMENT_REGEX.matchEntire(segment) ?: continue
            val start = match.groupValues[1].toIntOrNull() ?: continue
            val end = match.groupValues[2].toIntOrNull() ?: start
            val parity = match.groupValues[3].ifBlank { match.groupValues[4] }
            if (start < 1 || end < start || end > 60) continue
            for (w in start..end) {
                if (parity == "单" && w % 2 == 0) continue
                if (parity == "双" && w % 2 == 1) continue
                result += w
            }
        }
        return result.toList()
    }

    /** 将周次列表压缩成 `1-16周` / `1-15周(单)` / `1-8,10-16周` 形式。 */
    fun formatWeeks(weeks: List<Int>): String {
        val sorted = weeks.filter { it in 1..60 }.distinct().sorted()
        if (sorted.isEmpty()) return ""
        // 连续同奇偶的等差数列优先标成单/双周
        if (sorted.size >= 3) {
            val first = sorted.first()
            val parity = first % 2
            val isStepTwo = sorted.all { it % 2 == parity } &&
                sorted.last() - first == 2 * (sorted.size - 1) &&
                sorted.zipWithNext().all { (a, b) -> b - a == 2 }
            if (isStepTwo) {
                return "$first-${sorted.last()}周(${if (parity == 1) "单" else "双"})"
            }
        }
        val parts = ArrayList<String>()
        var runStart = sorted.first()
        var runEnd = sorted.first()
        for (i in 1 until sorted.size) {
            val w = sorted[i]
            if (w == runEnd + 1) {
                runEnd = w
            } else {
                parts += if (runStart == runEnd) "$runStart" else "$runStart-$runEnd"
                runStart = w
                runEnd = w
            }
        }
        parts += if (runStart == runEnd) "$runStart" else "$runStart-$runEnd"
        return parts.joinToString(",") + "周"
    }

    fun parseCsv(csv: String): List<Int> = csv.split(',')
        .mapNotNull { it.trim().toIntOrNull() }
        .filter { it in 1..60 }
        .distinct()
        .sorted()

    /** 优先使用结构化周次列；旧数据没有该列时回退解析 weekDesc。 */
    fun effectiveWeeks(weeksCsv: String, weekDesc: String): List<Int> {
        val direct = parseCsv(weeksCsv)
        return if (direct.isNotEmpty()) direct else parseWeeks(weekDesc)
    }

    /** 当前周是否展示该课程：学期外的周（< 1）不显示；无周次信息时按每周显示。 */
    fun isVisibleInWeek(weeksCsv: String, weekDesc: String, week: Int): Boolean {
        if (week < 1) return false
        val weeks = effectiveWeeks(weeksCsv, weekDesc)
        return weeks.isEmpty() || week in weeks
    }

    /** 课表卡片/详情中展示的周次文案。 */
    fun displayWeekText(weeksCsv: String, weekDesc: String): String {
        if (weekDesc.isNotBlank()) return weekDesc
        return formatWeeks(parseCsv(weeksCsv))
    }
}
