package com.buguake.timetable.ui.timetable

import com.buguake.timetable.data.TimetableEntity
/** 课表列表项聚合信息（管理页/切换面板/小组件设置共用）。 */
data class TimetableInfo(
    val timetable: TimetableEntity,
    val courseCount: Int,
)

/** 桌面小组件实例信息。 */
data class WidgetInstanceInfo(val widgetId: Int, val compact: Boolean, val sizeLabel: String)
