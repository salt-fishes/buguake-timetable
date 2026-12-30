package com.buguake.timetable.data

import android.content.Context
import com.buguake.timetable.schedule.ParsedSchedule
import com.buguake.timetable.ui.theme.CourseBlockPalettes
import kotlinx.coroutines.flow.Flow

/**
 * 课表仓库：多课表的持久化与查询。所有数据操作以 timetableId 作用域，
 * 活动课表 id 由 SettingsRepository 提供（唯一事实源）。
 */
class ScheduleRepository(private val dao: ScheduleDao) {

    // ---- 查询（按课表作用域） ----

    fun observeAllEntries(timetableId: Long): Flow<List<EntryWithCourse>> =
        dao.observeAllEntries(timetableId)

    fun observeCourses(timetableId: Long): Flow<List<CourseEntity>> =
        dao.observeCourses(timetableId)

    fun observeOtherCourses(timetableId: Long): Flow<List<OtherCourseEntity>> =
        dao.observeOtherCourses(timetableId)

    fun observeTimetables(): Flow<List<TimetableEntity>> = dao.observeTimetables()

    fun observeCourseCounts(): Flow<List<TimetableCourseCount>> = dao.observeCourseCounts()

    suspend fun getTimetable(id: Long): TimetableEntity? = dao.getTimetable(id)

    /** 指定课表的全部条目（课表卡片缩略图等一次性渲染用）。 */
    suspend fun entriesOf(timetableId: Long): List<EntryWithCourse> = dao.getAllEntries(timetableId)

    // ---- 课表管理 ----

    /** 新建课表，返回 id。 */
    suspend fun createTimetable(name: String, startMillis: Long, totalWeeks: Int): Long =
        dao.insertTimetable(
            TimetableEntity(
                name = name.trim().ifBlank { "未命名课表" },
                startMillis = startMillis,
                totalWeeks = totalWeeks.coerceIn(8, 30),
            )
        )

    suspend fun updateTimetable(timetable: TimetableEntity) = dao.updateTimetable(timetable)

    /**
     * 删除课表（课程与排课级联）。仅允许删除非活动课表（调用方校验）。
     * @throws IllegalArgumentException 若是最后一张课表（保证应用内至少一张）
     */
    suspend fun deleteTimetable(timetableId: Long, activeTimetableId: Long) {
        if (timetableId == activeTimetableId) throw IllegalArgumentException("不能删除使用中的课表")
        if (dao.timetableCount() <= 1) throw IllegalArgumentException("至少保留一张课表")
        dao.deleteTimetable(timetableId)
    }

    /**
     * 以现有课表为模板复制：课程与排课结构原样复制，周次重置为整学期。
     * @return 新课表 id
     */
    suspend fun copyTimetable(
        source: TimetableEntity,
        newName: String,
        newStartMillis: Long,
        newTotalWeeks: Int,
    ): Long {
        val newId = dao.insertTimetable(
            TimetableEntity(
                name = newName.trim().ifBlank { "${source.name} 副本" },
                startMillis = newStartMillis,
                totalWeeks = newTotalWeeks.coerceIn(8, 30),
                // 作息跟随源课表
                sectionsPerDay = source.sectionsPerDay,
                sectionTimesCsv = source.sectionTimesCsv,
            )
        )
        val weeks = newTotalWeeks.coerceIn(8, 30)
        dao.copyCourses(source.id, newId, { ScheduleRepository.colorIndexFor(it) }, weeks)
        dao.copyComboRules(source.id, newId)
        return newId
    }

    // ---- 组合作息 ----

    suspend fun getComboRules(timetableId: Long): List<ComboScheduleRuleEntity> =
        dao.getComboRules(timetableId)

    suspend fun replaceComboRules(timetableId: Long, rules: List<ComboScheduleRuleEntity>) =
        dao.replaceComboRules(timetableId, rules)

    suspend fun clearComboRules(timetableId: Long) = dao.deleteComboRules(timetableId)

    // ---- 导入 / 清除 ----

    /** 导入/覆盖指定课表（整表替换，条目级联）。 */
    suspend fun importSchedule(parsed: ParsedSchedule, timetableId: Long) {
        dao.replaceTimetable(timetableId, buildImportItems(parsed, timetableId))
    }

    /** 解析结果 → 课程与条目实体列表（颜色稳定分配、条目级教师回退课程级）。 */
    private fun buildImportItems(
        parsed: ParsedSchedule,
        timetableId: Long,
    ): List<Pair<CourseEntity, List<ScheduleEntryEntity>>> {
        val byName = LinkedHashMap<String, CourseEntity>()
        val entriesByCourse = LinkedHashMap<String, MutableList<ScheduleEntryEntity>>()
        // 颜色唯一分配：不同课程名拿到不同色板索引（色板 12 组，超出部分才回用）
        val usedColors = mutableSetOf<Int>()
        for (c in parsed.courses) {
            val colorIndex = freeColorIndex(colorIndexFor(c.name), usedColors)
            usedColors.add(colorIndex)
            byName[c.name] = CourseEntity(
                timetableId = timetableId,
                name = c.name,
                type = c.type,
                credit = c.credit,
                classNo = c.classNo,
                composition = c.composition,
                colorIndex = colorIndex,
                remark = c.remark.take(300),
            )
            entriesByCourse[c.name] = mutableListOf()
        }
        val teacherByName = parsed.courses.associate { it.name to it.teacher }
        for (e in parsed.entries) {
            entriesByCourse.getOrPut(e.course) { mutableListOf() }.add(
                ScheduleEntryEntity(
                    courseId = 0L, // replaceTimetable / applyTimetableImport 事务内回填
                    dayOfWeek = e.dayOfWeek,
                    startSection = e.startSection,
                    endSection = e.endSection,
                    weeksCsv = e.weeks.joinToString(","),
                    campus = e.campus,
                    building = e.building,
                    room = e.room,
                    // 条目级教师缺失时回退课程级（同一门课教师通常相同）
                    teacher = e.teacher.ifBlank { teacherByName[e.course] ?: "" },
                    isCustomTime = e.isCustomTime,
                    customStartTime = e.customStartTime,
                    customEndTime = e.customEndTime,
                )
            )
        }
        return byName.map { (name, course) -> course to (entriesByCourse[name] ?: emptyList()) }
    }

    // ---- 适配脚本导入（选择目标课表后统一落库） ----

    /**
     * 把一次适配脚本解析结果写入指定课表（单事务）：
     * 覆盖课程/条目；按脚本提供情况更新学期配置、作息时间与组合作息规则。
     */
    suspend fun applyImportedTimetable(timetableId: Long, data: ImportedTimetable) {
        val tt = dao.getTimetable(timetableId)
            ?: throw IllegalStateException("目标课表不存在")
        val items = buildImportItems(data.schedule, timetableId)

        var updated = tt
        data.config?.let { cfg ->
            if (cfg.semesterStartDate != null) {
                val millis = WeekCalculator.mondayOfWeek(cfg.semesterStartDate, 1)
                    .atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
                updated = updated.copy(startMillis = millis)
            }
            updated = updated.copy(totalWeeks = cfg.semesterTotalWeeks.coerceIn(8, 30))
        }
        data.timeSlots?.let { slots ->
            updated = updated.copy(
                sectionTimesCsv = SettingsRepository.encodeSections(slots),
                sectionsPerDay = slots.maxOf { it.section },
            )
        }

        val combos = data.comboRules
        val comboEntities: List<ComboScheduleRuleEntity>? = when {
            combos != null -> combos.mapIndexed { index, rule ->
                ComboScheduleRuleEntity(
                    timetableId = timetableId,
                    comboName = data.comboName,
                    ruleName = rule.ruleName,
                    startDate = rule.startDate,
                    endDate = rule.endDate,
                    defaultClassDuration = rule.defaultClassDuration,
                    defaultBreakDuration = rule.defaultBreakDuration,
                    sectionTimesCsv = SettingsRepository.encodeSections(rule.timeSlots),
                    sortOrder = index,
                )
            }
            // 新基础作息覆盖后旧组合作息（按旧基础对齐）已失效，清除避免继续生效
            data.timeSlots != null -> emptyList()
            else -> null
        }

        val otherCourseItems = data.otherCourses.mapIndexed { index, item ->
            OtherCourseEntity(
                timetableId = timetableId,
                name = item.name,
                teacher = item.teacher,
                weekDesc = item.weekDesc,
                weeksCsv = item.weeks.joinToString(","),
                sortOrder = index,
            )
        }

        dao.applyTimetableImport(
            timetable = updated.takeIf { it != tt },
            timetableId = timetableId,
            items = items,
            otherCourses = otherCourseItems,
            comboRules = comboEntities,
        )
    }

    /**
     * 导入为新课表：按脚本配置（缺省用当前开学日/周数）建表并写入全部导入数据。
     * 写入失败时回滚删除新建的空课表。
     */
    suspend fun createTimetableFromImport(
        name: String,
        defaultStartMillis: Long,
        defaultTotalWeeks: Int,
        data: ImportedTimetable,
    ): Long {
        val startMillis = data.config?.semesterStartDate?.let {
            WeekCalculator.mondayOfWeek(it, 1)
                .atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        } ?: defaultStartMillis
        val totalWeeks = (data.config?.semesterTotalWeeks ?: defaultTotalWeeks).coerceIn(8, 30)
        val id = createTimetable(name, startMillis, totalWeeks)
        try {
            applyImportedTimetable(id, data)
        } catch (e: Throwable) {
            runCatching { dao.deleteTimetable(id) }
            throw e
        }
        return id
    }

    /** 清除指定课表（课程、条目及其他课程一并级联清除）。 */
    suspend fun clearTimetable(timetableId: Long) = dao.clearTimetableAll(timetableId)

    // ---- 排课编辑 ----

    suspend fun renameCourse(courseId: Long, name: String) =
        dao.updateCourseName(courseId, name.trim(), System.currentTimeMillis())

    suspend fun updateEntryInfo(
        entryId: Long, teacher: String, campus: String, building: String, room: String,
    ) = dao.updateEntryInfo(
        entryId,
        teacher.trim(), campus.trim(), building.trim(), room.trim(),
    )

    /** 长按拖拽移动排课：改星期与起止节次（保持时长由调用方计算好）。 */
    suspend fun moveEntry(entryId: Long, dayOfWeek: Int, startSection: Int, endSection: Int) =
        dao.updateEntryTime(entryId, dayOfWeek, startSection, endSection)

    suspend fun deleteEntry(entryId: Long) = dao.deleteEntry(entryId)

    /**
     * 调课（范围可选）：
     * - 整学期：直接更新星期与节次；
     * - 仅本周：原条目从该周周次中移除，另建一条仅含该周、位于新位置的条目；
     *   若原条目只剩该周，等价于整学期移动。
     */
    suspend fun moveEntryScoped(
        entryId: Long,
        newDay: Int,
        newStart: Int,
        newEnd: Int,
        week: Int,
        thisWeekOnly: Boolean,
    ) {
        val e = dao.getEntryById(entryId) ?: return
        if (!thisWeekOnly) {
            dao.updateEntryTime(entryId, newDay, newStart, newEnd)
            return
        }
        val weeks = e.weeksCsv.split(",").mapNotNull { it.trim().toIntOrNull() }
        if (week !in weeks || weeks.size <= 1) {
            dao.updateEntryTime(entryId, newDay, newStart, newEnd)
            return
        }
        dao.updateEntryWeeks(entryId, weeks.filter { it != week }.sorted().joinToString(","))
        dao.insertEntry(
            e.copy(
                id = 0,
                dayOfWeek = newDay,
                startSection = newStart,
                endSection = newEnd,
                weeksCsv = week.toString(),
            )
        )
    }

    /**
     * 按日期调课（落点直接覆盖）：把「fromWeek 的 fromDay」当天的课，调到「toWeek 的 toDay」。
     * 典型场景：10月1日（第3周周三）的课调到10月3日（第3周周五），或跨周调（第3周周一 → 第5周周六）。
     * - 覆盖落点：toWeek 的 toDay 上有课的条目剔除该周（剔空则整条删除）；
     * - 搬运：fromDay 上含 fromWeek 的条目剔除 fromWeek（剔空则原位改为目标位置+目标周），
     *   另建一条只含 toWeek、位于 toDay 的条目——源条目其余周次原样保留。
     * 同日同周为空操作。
     */
    suspend fun moveDayBetweenWeeks(
        timetableId: Long,
        fromWeek: Int,
        fromDay: Int,
        toWeek: Int,
        toDay: Int,
    ) {
        if (fromDay == toDay && fromWeek == toWeek) return
        val all = dao.getAllEntries(timetableId)
        fun weeksOf(csv: String) = csv.split(",").mapNotNull { it.trim().toIntOrNull() }

        // 覆盖落点：目标位置上有课的条目让位
        all.filter { it.dayOfWeek == toDay && toWeek in weeksOf(it.weeksCsv) }.forEach { t ->
            val weeks = weeksOf(t.weeksCsv)
            if (weeks.size <= 1) dao.deleteEntry(t.entryId)
            else dao.updateEntryWeeks(t.entryId, weeks.filter { it != toWeek }.sorted().joinToString(","))
        }
        // 搬运源日当周的课
        all.filter { it.dayOfWeek == fromDay && fromWeek in weeksOf(it.weeksCsv) }.forEach { s ->
            val start = s.startSection ?: return@forEach
            val end = s.endSection ?: start
            val weeks = weeksOf(s.weeksCsv)
            if (weeks.size <= 1) {
                // 整条就是这一天：原地改成目标位置与目标周
                dao.updateEntryTime(s.entryId, toDay, start, end)
                dao.updateEntryWeeks(s.entryId, toWeek.toString())
            } else {
                dao.updateEntryWeeks(s.entryId, weeks.filter { it != fromWeek }.sorted().joinToString(","))
                val entity = dao.getEntryById(s.entryId) ?: return@forEach
                dao.insertEntry(
                    entity.copy(
                        id = 0,
                        dayOfWeek = toDay,
                        startSection = start,
                        endSection = end,
                        weeksCsv = toWeek.toString(),
                    )
                )
            }
        }
    }

    /**
     * 新增一条排课（课表内课程名已存在则复用，否则新建课程）。
     * @return 新增条目的 id
     */
    suspend fun addEntry(
        timetableId: Long,
        name: String,
        teacher: String,
        campus: String,
        building: String,
        room: String,
        dayOfWeek: Int,
        startSection: Int?,
        endSection: Int?,
        weeks: List<Int>,
    ): Long {
        val n = name.trim()
        if (n.isEmpty()) throw IllegalArgumentException("课程名不能为空")
        var courseId = dao.findCourseByName(n, timetableId)?.id
        if (courseId == null) {
            // 新课程颜色避开已占用的色板索引
            val used = runCatching { dao.usedColorIndices(timetableId) }.getOrDefault(emptyList())
            courseId = dao.insertCourse(
                CourseEntity(
                    timetableId = timetableId,
                    name = n,
                    type = "",
                    credit = "",
                    classNo = "",
                    composition = "",
                    colorIndex = freeColorIndex(colorIndexFor(n), used.toSet()),
                )
            )
        }
        return dao.insertEntry(
            ScheduleEntryEntity(
                courseId = courseId,
                dayOfWeek = dayOfWeek,
                startSection = startSection,
                endSection = endSection,
                weeksCsv = weeks.joinToString(","),
                campus = campus.trim(),
                building = building.trim(),
                room = room.trim(),
                teacher = teacher.trim(),
            )
        )
    }

    companion object {
        @Volatile private var INSTANCE: ScheduleRepository? = null

        fun getInstance(context: Context): ScheduleRepository =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: ScheduleRepository(
                    AppDatabase.getInstance(context).scheduleDao()
                ).also { INSTANCE = it }
            }

        /** 课程名 -> 稳定颜色索引（0..色板数-1，对应 CourseBlockPalettes 十二组派生色）。 */
        fun colorIndexFor(name: String): Int {
            var h = 0
            for (ch in name) h = h * 31 + ch.code
            val n = CourseBlockPalettes.size
            return ((h % n) + n) % n
        }

        /** 从期望索引起找第一个未被占用的色板索引；色板全部占满后回退期望色复用，避免死循环。 */
        internal fun freeColorIndex(desired: Int, used: Set<Int>): Int {
            val n = CourseBlockPalettes.size
            if (n <= 0) return 0
            val start = ((desired % n) + n) % n
            // 课程数可超过色板数（例如 14 门课 / 12 组色板）：满色后允许复用；
            // 否则 while 永远找不到空位，导入协程会卡死在「保存中…」。
            if (used.size >= n) return start
            var i = start
            while (i in used) i = (i + 1) % n
            return i
        }
    }
}
