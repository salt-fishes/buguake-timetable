package com.buguake.timetable.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** 闹钟触发：发上课提醒通知并续排下一条（链式调度）；测试闹钟走独立动作。 */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != ClassReminderScheduler.ACTION_FIRE &&
            action != ClassReminderScheduler.ACTION_TEST_FIRE
        ) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (action) {
                    ClassReminderScheduler.ACTION_FIRE ->
                        ClassReminderScheduler.handleAlarm(context, intent)
                    ClassReminderScheduler.ACTION_TEST_FIRE ->
                        ClassReminderScheduler.handleTestFire(context)
                }
            } catch (e: Throwable) {
                ReminderDiagnostics.recordError(
                    context,
                    "处理提醒失败：${e.message ?: e.javaClass.simpleName}",
                )
            } finally {
                pending.finish()
            }
        }
    }
}
