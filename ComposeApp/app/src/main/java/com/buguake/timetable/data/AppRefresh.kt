package com.buguake.timetable.data

import android.content.Context
import com.buguake.timetable.reminder.ClassReminderScheduler
import com.buguake.timetable.widget.ScheduleWidgetProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** 数据或设置变化后的统一刷新入口：更新小组件 + 重排提醒。 */
object AppRefresh {
    fun onDataChanged(context: Context) {
        ScheduleWidgetProvider.requestUpdate(context)
        CoroutineScope(Dispatchers.IO).launch {
            ClassReminderScheduler.reschedule(context)
        }
    }
}
