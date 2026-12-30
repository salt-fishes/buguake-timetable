package com.buguake.timetable.reminder

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.buguake.timetable.MainActivity
import com.buguake.timetable.data.AppDatabase
import com.buguake.timetable.data.EntryWithCourse
import com.buguake.timetable.data.ScheduleSettings
import com.buguake.timetable.data.SettingsRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.math.max

/**
 * 课前提醒调度：扫描下一节待提醒课程，在其开始前 N 分钟用闹钟触发
 * [ReminderReceiver]；每次触发后由接收器续排下一条，形成链式调度。
 *
 * 可靠性要点：
 * - 后台/开机路径先等设置首读完成，并直接从最新偏好+Room 读取配置（避免旧内存快照排空提醒）；
 * - 扫描覆盖学期余下时间（寒暑假超过 28 天也不会断链）；
 * - 闹钟携带目标课程信息，延迟交付不会误丢当前课程；
 * - 精确闹钟权限被撤回时自动降级为窗口闹钟；
 * - 重排串行化，避免并发写入旧日程覆盖新日程。
 */
object ClassReminderScheduler {

    const val ACTION_FIRE = "com.buguake.timetable.action.FIRE_CLASS_REMINDER"
    const val ACTION_TEST_FIRE = "com.buguake.timetable.action.FIRE_TEST_REMINDER"
    const val CHANNEL_ID = "class_reminder"

    private const val REQUEST_CODE = 2001
    private const val REQUEST_CODE_TEST = 2002
    private const val TEST_NOTIFICATION_ID = 0x7EA50001

    private const val EXTRA_REMIND_AT = "reminder_remind_at"
    private const val EXTRA_START_AT = "reminder_start_at"
    private const val EXTRA_WEEK = "reminder_week"
    private const val EXTRA_ENTRY_IDS = "reminder_entry_ids"

    /** 窗口闹钟最大延迟容忍（±10 分钟窗口 + 少量余量）。 */
    private const val FIRE_GRACE_SECONDS = 15 * 60L
    /** 上课开始超过该分钟数就不再补发「即将上课」通知。 */
    private const val LATE_NOTIFY_MINUTES = 15L

    private val scheduleMutex = Mutex()

    data class UpcomingClass(
        val remindAt: LocalDateTime,
        val startAt: LocalDateTime,
        val entry: EntryWithCourse,
        val week: Int,
        val entries: List<EntryWithCourse> = listOf(entry),
    )

    /** 重排下一条提醒（内部切 IO 线程，串行执行）。 */
    suspend fun reschedule(context: Context) = withContext(Dispatchers.IO) {
        scheduleMutex.withLock { rescheduleLocked(context, LocalDateTime.now()) }
    }

    /**
     * 找到 [from] 之后最近的一节待提醒课程。
     * @param graceSec 容忍已过时刻的秒数（接收器触发时用于匹配刚到的闹钟）。
     */
    suspend fun findNext(
        context: Context,
        from: LocalDateTime = LocalDateTime.now(),
        graceSec: Long = 0L,
    ): UpcomingClass? = withContext(Dispatchers.IO) {
        val settings = freshSettings(context)
        if (!settings.remindEnabled) return@withContext null
        findNextWithSettings(context, settings, from, graceSec)
    }

    private suspend fun freshSettings(context: Context): ScheduleSettings =
        SettingsRepository.getInstance(context).freshSnapshot()

    private suspend fun findNextWithSettings(
        context: Context,
        settings: ScheduleSettings,
        from: LocalDateTime,
        graceSec: Long,
    ): UpcomingClass? {
        if (!settings.remindEnabled) return null
        val entries = AppDatabase.getInstance(context).scheduleDao().getAllEntries(settings.timetableId)
        return ReminderPlanner.findNext(entries, settings, from, graceSec)?.toUpcoming()
    }

    private fun PlannedReminder.toUpcoming(): UpcomingClass =
        UpcomingClass(remindAt, startAt, entries.first(), week, entries)

    private suspend fun rescheduleLocked(context: Context, from: LocalDateTime) {
        ensureChannel(context)
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        runCatching { am.cancel(firePendingIntent(context)) }
        ReminderDiagnostics.recordReschedule(context)

        val settings = freshSettings(context)
        if (!settings.remindEnabled) {
            ReminderDiagnostics.clearScheduled(context)
            return
        }
        val next = findNextWithSettings(context, settings, from, graceSec = 0L)
        if (next == null) {
            ReminderDiagnostics.clearScheduled(context)
            return
        }
        if (setAlarm(context, next)) {
            ReminderDiagnostics.recordScheduled(
                context,
                triggerAtMillis = next.remindAt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(),
                label = labelOf(next),
            )
        } else {
            ReminderDiagnostics.clearScheduled(context)
        }
    }

    private fun labelOf(up: UpcomingClass): String {
        val first = up.entries.first()
        return if (up.entries.size > 1) "${first.courseName} 等${up.entries.size}门"
        else first.courseName
    }

    /**
     * 处理正式提醒闹钟：校验目标课程是否仍有效，发送通知（允许窗口闹钟延迟），并续排下一条。
     * 由 [ReminderReceiver] 用 goAsync() 在后台调用。
     */
    internal suspend fun handleAlarm(context: Context, intent: Intent?) = withContext(Dispatchers.IO) {
        ReminderDiagnostics.recordAlarmReceived(context)
        val now = LocalDateTime.now()
        val settings = freshSettings(context)

        if (!settings.remindEnabled) {
            scheduleMutex.withLock { rescheduleLocked(context, now) }
            return@withContext
        }

        val remindMs = intent?.getLongExtra(EXTRA_REMIND_AT, 0L) ?: 0L
        val startMs = intent?.getLongExtra(EXTRA_START_AT, 0L) ?: 0L
        val targetWeek = intent?.getIntExtra(EXTRA_WEEK, 0) ?: 0
        val entryIds = intent?.getLongArrayExtra(EXTRA_ENTRY_IDS)?.toHashSet().orEmpty()

        if (remindMs > 0L && startMs > 0L && targetWeek > 0 && entryIds.isNotEmpty()) {
            val zone = ZoneId.systemDefault()
            val targetStart = Instant.ofEpochMilli(startMs).atZone(zone).toLocalDateTime()
            val targetRemind = Instant.ofEpochMilli(remindMs).atZone(zone).toLocalDateTime()

            // 时钟被大幅改动或闹钟过早/过晚：直接按最新时间重排，避免误报
            if (now.isBefore(targetRemind.minusSeconds(60)) ||
                now.isAfter(targetStart.plusMinutes(LATE_NOTIFY_MINUTES))
            ) {
                scheduleMutex.withLock { rescheduleLocked(context, now) }
                return@withContext
            }

            // 校验目标课程仍存在于当前课表，且未在排程后被移动/删除
            val entries = AppDatabase.getInstance(context).scheduleDao()
                .getAllEntries(settings.timetableId)
            val date = targetStart.toLocalDate()
            val dayTimes = settings.sectionTimesOn(date)
            val targetTime = targetStart.toLocalTime().withSecond(0).withNano(0)
            val matches = entries.filter { e ->
                e.entryId in entryIds &&
                    e.dayOfWeek == date.dayOfWeek.value &&
                    e.isInWeek(targetWeek) &&
                    e.minutesOfDay(dayTimes)?.let { m ->
                        LocalTime.of(m.first / 60, m.first % 60) == targetTime
                    } == true
            }
            if (matches.isEmpty()) {
                // 数据已变化（旧闹钟未及时取消）：静默重排
                scheduleMutex.withLock { rescheduleLocked(context, now) }
                return@withContext
            }

            val up = UpcomingClass(targetRemind, targetStart, matches.first(), targetWeek, matches)
            notifyUpcoming(context, up, test = false)
            val nextFrom = maxOf(now, targetStart.plusSeconds(1))
            scheduleMutex.withLock { rescheduleLocked(context, nextFrom) }
            return@withContext
        }

        // 兼容旧版未携带目标的闹钟：容差内补发并续排
        val entries = AppDatabase.getInstance(context).scheduleDao()
            .getAllEntries(settings.timetableId)
        val up = ReminderPlanner.findNext(entries, settings, now, FIRE_GRACE_SECONDS)?.toUpcoming()
        if (up != null && !now.isAfter(up.startAt.plusMinutes(LATE_NOTIFY_MINUTES))) {
            notifyUpcoming(context, up, test = false)
            val nextFrom = maxOf(now, up.startAt.plusSeconds(1))
            scheduleMutex.withLock { rescheduleLocked(context, nextFrom) }
        } else {
            scheduleMutex.withLock { rescheduleLocked(context, now) }
        }
    }

    /**
     * 立即发送一条测试提醒：取下一节即将到来的课按真实文案预览；
     * 无课时用示例文案。返回 false 表示缺少通知权限。
     */
    suspend fun fireTest(context: Context): Boolean = withContext(Dispatchers.IO) {
        ensureChannel(context)
        if (!hasNotificationPermission(context)) {
            ReminderDiagnostics.recordError(context, "通知权限未开启")
            return@withContext false
        }
        val settings = freshSettings(context)
        val entries = AppDatabase.getInstance(context).scheduleDao()
            .getAllEntries(settings.timetableId)
        val planned = ReminderPlanner.findNext(
            entries = entries,
            settings = settings,
            from = LocalDateTime.now().plusSeconds(1),
            leadMinutesOverride = 0,
        )
        if (planned != null) {
            notifyUpcoming(context, planned.toUpcoming(), test = true)
        } else {
            postNotification(
                context,
                title = "测试提醒：即将上课",
                body = "示例：高等数学 · 今天 08:00 · 未排地点",
                notificationId = TEST_NOTIFICATION_ID,
            )
            true
        }
    }

    private fun setAlarm(context: Context, up: UpcomingClass): Boolean {
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val triggerAt = up.remindAt.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val pi = firePendingIntent(context, up)
        return scheduleAlarmCompat(context, am, triggerAt, pi, windowMillis = 10 * 60_000L)
    }

    private fun scheduleAlarmCompat(
        context: Context,
        am: AlarmManager,
        triggerAt: Long,
        pi: PendingIntent,
        windowMillis: Long,
    ): Boolean = try {
        val canExact = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        if (canExact) {
            try {
                am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pi)
            } catch (_: SecurityException) {
                am.setWindow(AlarmManager.RTC_WAKEUP, triggerAt, windowMillis, pi)
            }
        } else {
            am.setWindow(AlarmManager.RTC_WAKEUP, triggerAt, windowMillis, pi)
        }
        true
    } catch (e: Exception) {
        ReminderDiagnostics.recordError(context, "设闹钟失败：${e.message ?: "未知错误"}")
        false
    }

    private fun notifyUpcoming(context: Context, up: UpcomingClass, test: Boolean): Boolean {
        if (!hasNotificationPermission(context)) {
            ReminderDiagnostics.recordError(context, "通知权限未开启")
            return false
        }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        ensureChannel(nm)
        val entries = up.entries
        val first = entries.first()
        val title = when {
            test && entries.size > 1 -> "测试提醒：${first.courseName} 等${entries.size}门"
            test -> "测试提醒：${first.courseName}"
            entries.size > 1 -> "即将上课：${first.courseName} 等${entries.size}门"
            else -> "即将上课：${first.courseName}"
        }
        val timeText = formatWhen(up.startAt)
        val body = buildString {
            append(timeText)
            if (entries.size == 1) {
                append(" · ").append(first.shortLocation.ifBlank { "未排地点" })
                if (first.teacher.isNotBlank()) append(" · ").append(first.teacher)
            } else {
                entries.forEach { e ->
                    append("\n").append(e.courseName)
                        .append(" · ").append(e.shortLocation.ifBlank { "未排地点" })
                    if (e.teacher.isNotBlank()) append(" · ").append(e.teacher)
                }
            }
        }
        val notificationId = if (test) TEST_NOTIFICATION_ID else {
            up.entries.map { it.entryId }.hashCode() * 31 + up.startAt.hashCode()
        }
        val posted = postNotification(context, title, body, notificationId)
        if (posted && !test) ReminderDiagnostics.recordNotificationPosted(context)
        return posted
    }

    private fun postNotification(
        context: Context,
        title: String,
        body: String,
        notificationId: Int,
    ): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val pi = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val notification = androidx.core.app.NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(body))
            .setContentIntent(pi)
            .setAutoCancel(true)
            .setPriority(androidx.core.app.NotificationCompat.PRIORITY_HIGH)
            .setCategory(androidx.core.app.NotificationCompat.CATEGORY_ALARM)
            .build()
        return runCatching {
            nm.notify(notificationId, notification)
            true
        }.getOrElse { e ->
            ReminderDiagnostics.recordError(context, "发送通知失败：${e.message ?: "未知错误"}")
            false
        }
    }

    private fun firePendingIntent(
        context: Context,
        up: UpcomingClass? = null,
    ): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java).setAction(ACTION_FIRE)
        if (up != null) {
            val zone = ZoneId.systemDefault()
            intent.putExtra(
                EXTRA_REMIND_AT,
                up.remindAt.atZone(zone).toInstant().toEpochMilli(),
            )
            intent.putExtra(
                EXTRA_START_AT,
                up.startAt.atZone(zone).toInstant().toEpochMilli(),
            )
            intent.putExtra(EXTRA_WEEK, up.week)
            intent.putExtra(EXTRA_ENTRY_IDS, up.entries.map { it.entryId }.toLongArray())
        }
        return PendingIntent.getBroadcast(
            context, REQUEST_CODE, intent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }

    /**
     * 一分钟测试：真排一个 60 秒后的闹钟（与正式提醒同一交付链路），
     * 返回 false 表示缺少通知权限。
     */
    suspend fun fireTestInOneMinute(context: Context): Boolean = withContext(Dispatchers.IO) {
        ensureChannel(context)
        if (!hasNotificationPermission(context)) {
            ReminderDiagnostics.recordError(context, "通知权限未开启")
            return@withContext false
        }
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val pi = PendingIntent.getBroadcast(
            context, REQUEST_CODE_TEST,
            Intent(context, ReminderReceiver::class.java).setAction(ACTION_TEST_FIRE),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val triggerAt = System.currentTimeMillis() + 60_000L
        scheduleAlarmCompat(context, am, triggerAt, pi, windowMillis = 30_000L)
    }

    /** 一分钟测试闹钟到点：直接发测试通知（不续排、不动正式链），并记录到达时间。 */
    internal suspend fun handleTestFire(context: Context) = withContext(Dispatchers.IO) {
        ReminderDiagnostics.recordAlarmReceived(context)
        ensureChannel(context)
        if (hasNotificationPermission(context)) {
            postNotification(
                context,
                title = "一分钟测试到达",
                body = "闹钟链路正常。如果这条迟到了很久，说明系统在延迟交付闹钟（省电策略）。",
                notificationId = TEST_NOTIFICATION_ID,
            )
        } else {
            ReminderDiagnostics.recordError(context, "通知权限未开启")
        }
    }

    private fun hasNotificationPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < 33 ||
            context.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    internal fun ensureChannel(context: Context) {
        ensureChannel(context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
    }

    private fun ensureChannel(nm: NotificationManager) {
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "上课提醒", NotificationManager.IMPORTANCE_HIGH)
        )
    }

    private fun formatWhen(at: LocalDateTime): String {
        val date = at.toLocalDate()
        val today = LocalDate.now()
        val day = when (date) {
            today -> "今天"
            today.plusDays(1) -> "明天"
            today.minusDays(1) -> "昨天"
            else -> "${date.monthValue}月${date.dayOfMonth}日"
        }
        return "$day ${at.hour.toString().padStart(2, '0')}:${at.minute.toString().padStart(2, '0')}"
    }
}
