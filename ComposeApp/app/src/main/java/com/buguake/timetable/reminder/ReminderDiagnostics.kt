package com.buguake.timetable.reminder

import android.app.NotificationManager
import android.content.Context
import android.os.Build

/**
 * 提醒链路诊断快照：全部取自本机状态查询 + 本地持久化时间戳/最近错误，
 * 不涉及网络。用途：「课程提醒」页的「提醒运行证据」面板——本地 app 无处报障，
 * 用户可据此自查「提醒为什么不响」。
 */
object ReminderDiagnostics {

    private const val PREFS = "reminder_diagnostics"
    private const val KEY_LAST_RESCHEDULE = "last_reschedule_at"
    private const val KEY_LAST_FIRED = "last_fired_at"
    private const val KEY_LAST_ALARM = "last_alarm_at"
    private const val KEY_NEXT_ALARM_AT = "next_alarm_at"
    private const val KEY_NEXT_ALARM_LABEL = "next_alarm_label"
    private const val KEY_LAST_ERROR = "last_error"

    /** 诊断面板一行数据。 */
    data class Row(val label: String, val value: String, val ok: Boolean? = null)

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 数据或设置变化触发重排后调用。 */
    fun recordReschedule(context: Context) {
        prefs(context).edit()
            .putLong(KEY_LAST_RESCHEDULE, System.currentTimeMillis())
            .apply()
    }

    /** 真实闹钟广播到达时记录（即使通知因权限/渠道被拦截也算到达）。 */
    fun recordAlarmReceived(context: Context) {
        prefs(context).edit()
            .putLong(KEY_LAST_ALARM, System.currentTimeMillis())
            .apply()
    }

    /** 真实提醒通知成功发出后调用（测试通知不计入）。 */
    fun recordNotificationPosted(context: Context) {
        prefs(context).edit()
            .putLong(KEY_LAST_FIRED, System.currentTimeMillis())
            .remove(KEY_LAST_ERROR)
            .apply()
    }

    /** 登记下一次闹钟后记录，用于诊断「到底有没有排上」。 */
    fun recordScheduled(context: Context, triggerAtMillis: Long, label: String) {
        prefs(context).edit()
            .putLong(KEY_NEXT_ALARM_AT, triggerAtMillis)
            .putString(KEY_NEXT_ALARM_LABEL, label)
            .remove(KEY_LAST_ERROR)
            .apply()
    }

    /** 当前没有可排的提醒（或提醒已关闭）。 */
    fun clearScheduled(context: Context) {
        prefs(context).edit()
            .remove(KEY_NEXT_ALARM_AT)
            .remove(KEY_NEXT_ALARM_LABEL)
            .apply()
    }

    fun recordError(context: Context, message: String) {
        prefs(context).edit()
            .putString(KEY_LAST_ERROR, message.take(160))
            .apply()
    }

    private fun fmtTime(millis: Long): String =
        if (millis <= 0L) "尚未记录"
        else java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.CHINA)
            .format(java.util.Date(millis))

    /** 通知总开关（用户是否在系统层面关掉了本应用的通知）。 */
    fun notificationsEnabled(context: Context): Boolean =
        androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()

    /** 渠道状态描述（开关 + 是否有声）。 */
    fun channelSummary(context: Context): String {
        if (Build.VERSION.SDK_INT < 26) return "已创建"
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ch = nm.getNotificationChannel(ClassReminderScheduler.CHANNEL_ID)
            ?: return "未创建"
        val sound = if (ch.sound != null) "有声音" else "无声"
        return when (ch.importance) {
            NotificationManager.IMPORTANCE_NONE -> "已被系统关闭"
            else -> "已开启 · $sound"
        }
    }

    /** 「上课提醒」渠道是否已创建但被用户单独关闭。 */
    fun channelBlocked(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 26) return false
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val ch = nm.getNotificationChannel(ClassReminderScheduler.CHANNEL_ID) ?: return false
        return ch.importance == NotificationManager.IMPORTANCE_NONE
    }

    /** 闹钟交付方式：精确 / 近似（±10 分钟窗口）。 */
    fun alarmMode(context: Context): String {
        if (Build.VERSION.SDK_INT < 31) return "精确"
        val am = context.getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager
        return if (am.canScheduleExactAlarms()) "精确" else "近似（±10 分钟）"
    }

    fun alarmExact(context: Context): Boolean = alarmMode(context) == "精确"

    /** 组装「提醒运行证据」面板行。nextLine 为「下一节」预告文案（调用方异步算好传入）。 */
    fun snapshot(context: Context, nextLine: String): List<Row> = buildList {
        val p = prefs(context)
        val notifOk = notificationsEnabled(context)
        add(Row("通知总开关", if (notifOk) "已开启" else "已关闭", notifOk))
        val channel = channelSummary(context)
        add(Row("课程提醒渠道", channel, "已关闭" !in channel && "未创建" !in channel))
        val exact = alarmExact(context)
        add(Row("闹钟方式", alarmMode(context), exact))

        val nextAt = p.getLong(KEY_NEXT_ALARM_AT, 0L)
        val nextLabel = p.getString(KEY_NEXT_ALARM_LABEL, "").orEmpty()
        if (nextAt <= 0L) {
            add(Row("已排下一条提醒", "未登记", null))
        } else {
            val overdue = nextAt < System.currentTimeMillis() - 5 * 60_000L
            val text = if (overdue) "$nextLabel（已过期）"
            else "$nextLabel · ${fmtCompact(nextAt)}"
            add(Row("已排下一条提醒", text, !overdue))
        }

        add(Row("最近重排", fmtTime(p.getLong(KEY_LAST_RESCHEDULE, 0L))))
        add(Row("最近闹钟到达", fmtTime(p.getLong(KEY_LAST_ALARM, 0L))))
        add(Row("最近通知发出", fmtTime(p.getLong(KEY_LAST_FIRED, 0L))))
        add(Row("下一节预告", nextLine))
        p.getString(KEY_LAST_ERROR, "").orEmpty().takeIf { it.isNotBlank() }?.let { err ->
            add(Row("最近异常", err, false))
        }
    }

    private fun fmtCompact(millis: Long): String =
        java.text.SimpleDateFormat("MM-dd HH:mm", java.util.Locale.CHINA)
            .format(java.util.Date(millis))
}
