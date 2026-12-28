package com.buguake.timetable.webimport

import com.buguake.timetable.data.ImportedTimetable

/** 一次适配脚本任务的解析结果（用于导入成功后的目标课表选择弹窗）。 */
data class WebImportResult(
    val timetable: ImportedTimetable,
    val report: ConvertReport,
)
