package com.buguake.timetable.ui.mine

import com.buguake.timetable.ui.theme.*

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.buguake.timetable.data.ScheduleSettings
import com.buguake.timetable.data.SettingsRepository
import com.buguake.timetable.reminder.ClassReminderScheduler
import com.buguake.timetable.reminder.ReminderDiagnostics
import com.buguake.timetable.ui.theme.PageTopBar
import com.buguake.timetable.ui.theme.StickerBottomSheet
import com.buguake.timetable.ui.theme.StickerButton
import com.buguake.timetable.ui.theme.StickerButtonVariant
import com.buguake.timetable.ui.theme.StickerCard
import com.buguake.timetable.ui.theme.StickerChip
import com.buguake.timetable.ui.theme.stickerCardColor
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * 课程提醒页：权限引导（通知 / 精确闹钟）+ 提前量 + 「提醒运行证据」诊断 + 测试。
 * 参考成熟课表应用的做法：本地提醒最常见的故障是「通知被关 / 精确闹钟被拒 /
 * 厂商省电延迟交付」，本页把这三件事变成看得见的状态，而不是让用户以为应用坏了。
 */
@Composable
fun ReminderPage(
    settings: ScheduleSettings,
    onSetRemindEnabled: (Boolean) -> Unit,
    onSetRemindMinutes: (Int) -> Unit,
    onTestNow: () -> Unit,
    onTestInOneMinute: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    // 从系统设置页返回时刷新权限状态（ON_RESUME 计数器驱动重查）
    var resumeTick by remember { mutableIntStateOf(0) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_RESUME) resumeTick++
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    var notifEnabled by remember { mutableStateOf(ReminderDiagnostics.notificationsEnabled(context)) }
    var exactAlarm by remember { mutableStateOf(ReminderDiagnostics.alarmExact(context)) }
    var nextLine by remember { mutableStateOf("查询中…") }
    var notifDeniedOnce by rememberSaveable { mutableStateOf(false) }
    var exactInitialized by remember { mutableStateOf(false) }

    val hasNotifPermission = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
        PackageManager.PERMISSION_GRANTED
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            notifEnabled = ReminderDiagnostics.notificationsEnabled(context)
            onSetRemindEnabled(true)
        } else {
            notifDeniedOnce = true
        }
        resumeTick++
    }

    LaunchedEffect(
        settings.remindEnabled,
        settings.remindMinutesBefore,
        settings.timetableId,
        settings.semesterStart,
        settings.totalWeeks,
        settings.sectionTimes,
        settings.comboRules,
        resumeTick,
    ) {
        val nowNotif = ReminderDiagnostics.notificationsEnabled(context)
        val nowExact = ReminderDiagnostics.alarmExact(context)
        notifEnabled = nowNotif
        if (exactInitialized && exactAlarm != nowExact && settings.remindEnabled) {
            runCatching { ClassReminderScheduler.reschedule(context) }
        }
        exactAlarm = nowExact
        exactInitialized = true

        val next = runCatching { ClassReminderScheduler.findNext(context) }.getOrNull()
        nextLine = when {
            !settings.remindEnabled -> "提醒已关闭"
            next == null -> "当前没有可登记的未来课程"
            else -> {
                val name = if (next.entries.size > 1) {
                    "${next.entry.courseName} 等${next.entries.size}门"
                } else next.entry.courseName
                val ahead = settings.remindMinutesBefore
                val aheadText = if (ahead == 0) "准点" else "提前 $ahead 分钟"
                "$name · ${formatRemindMoment(next.remindAt)}（$aheadText）"
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // ---- 页头 ----
        PageTopBar(title = "课程提醒", onBack = onBack)

        // ---- 说明卡：一句关键原理 ----
        StickerSectionCard {
            Text(
                "调课、重启或升级后自动重排，无需后台常驻",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        // ---- 自动课程提醒 ----
        StickerSectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "上课提醒",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.weight(1f),
                )
                val reminderContext = androidx.compose.ui.platform.LocalContext.current
                Switch(
                    checked = settings.remindEnabled,
                    onCheckedChange = { checked ->
                        com.buguake.timetable.ui.theme.Haptics.tick(reminderContext)
                        if (!checked) {
                            onSetRemindEnabled(false)
                        } else if (hasNotifPermission) {
                            onSetRemindEnabled(true)
                        } else if (notifDeniedOnce) {
                            openAppNotificationSettings(reminderContext)
                        } else {
                            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                )
            }
            // 开关打开后「提前多久」选择行平滑展开
            androidx.compose.animation.AnimatedVisibility(
                visible = settings.remindEnabled,
                enter = androidx.compose.animation.expandVertically(com.buguake.timetable.ui.theme.AppMotion.spatial()) +
                    androidx.compose.animation.fadeIn(com.buguake.timetable.ui.theme.AppMotion.effects()),
                exit = androidx.compose.animation.shrinkVertically(com.buguake.timetable.ui.theme.AppMotion.spatialFast()) +
                    androidx.compose.animation.fadeOut(com.buguake.timetable.ui.theme.AppMotion.effectsFast()),
            ) {
            Column {
                Spacer(Modifier.height(8.dp))
                Text(
                    "提前多久",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    SettingsRepository.REMIND_MINUTES_CHOICES.sorted().forEach { m ->
                        StickerChip(
                            label = if (m == 0) "准点" else "$m 分",
                            selected = settings.remindMinutesBefore == m,
                            onClick = { onSetRemindMinutes(m) },
                        )
                    }
                }
            }
            }
        }

        // ---- 权限引导：通知总开关 ----
        if (!notifEnabled) {
            val canRequestNotif = Build.VERSION.SDK_INT >= 33 &&
                !hasNotifPermission && !notifDeniedOnce
            PermissionCard(
                title = "允许通知",
                body = if (canRequestNotif) {
                    "系统需要你的授权，才会展示课程提醒。"
                } else {
                    "系统通知已关闭，课程提醒不会显示。请在系统设置中允许本应用发送通知。"
                },
                buttonText = if (canRequestNotif) "允许通知" else "打开系统设置",
                onAction = {
                    if (canRequestNotif) {
                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        openAppNotificationSettings(context)
                    }
                },
            )
        }

        // ---- 权限引导：通知渠道被单独关闭 ----
        if (notifEnabled && ReminderDiagnostics.channelBlocked(context)) {
            PermissionCard(
                title = "课程提醒渠道被关闭",
                body = "系统已单独关闭「上课提醒」通知渠道，提醒会被静默拦截。",
                buttonText = "打开渠道设置",
                onAction = { openReminderChannelSettings(context) },
            )
        }

        // ---- 权限引导：精确闹钟 ----
        if (Build.VERSION.SDK_INT >= 31 && !exactAlarm) {
            PermissionCard(
                title = "提高准时性",
                body = "当前使用近似闹钟（±10 分钟），允许精确闹钟可减少延迟。",
                buttonText = "允许精确闹钟",
                danger = false,
                onAction = {
                    startSettingsSafely(
                        context,
                        Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                            .setData(Uri.parse("package:${context.packageName}")),
                    )
                },
            )
        }

        // ---- 提醒运行证据（诊断面板） ----
        StickerSectionCard {
            Text(
                "提醒运行证据",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(6.dp))
            ReminderDiagnostics.snapshot(context, nextLine).forEachIndexed { i, row ->
                if (i > 0) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        row.label,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        row.value,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = when (row.ok) {
                            null -> MaterialTheme.colorScheme.onSurfaceVariant
                            true -> MaterialTheme.colorScheme.primary
                            false -> MaterialTheme.colorScheme.error
                        },
                        modifier = Modifier.weight(2f),
                        textAlign = androidx.compose.ui.text.style.TextAlign.End,
                    )
                }
            }
        }

        // ---- 测试 ----
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StickerButton(
                text = "立即测试",
                onClick = onTestNow,
                variant = StickerButtonVariant.Secondary,
                modifier = Modifier.weight(1f),
            )
            StickerButton(
                text = "一分钟测试",
                onClick = onTestInOneMinute,
                variant = StickerButtonVariant.Secondary,
                modifier = Modifier.weight(1f),
            )
        }
        Text(
            "立即测试验证通知展示；一分钟测试真实排一个 60 秒后的闹钟。",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // ---- 风险提示 ----
        StickerSectionCard(containerColor = MaterialTheme.colorScheme.errorContainer) {
            Text(
                "重要课程请设置双保险",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.error,
            )
            Text(
                "强制停止应用、关闭通知或修改系统时间可能导致提醒失效；重要课程和考试请同时设置系统闹钟。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

private fun startSettingsSafely(context: android.content.Context, intent: Intent) {
    runCatching { context.startActivity(intent) }
        .onFailure {
            android.widget.Toast.makeText(context, "无法打开系统设置", android.widget.Toast.LENGTH_SHORT).show()
        }
}

private fun openAppNotificationSettings(context: android.content.Context) {
    val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    startSettingsSafely(context, intent)
}

private fun openReminderChannelSettings(context: android.content.Context) {
    val intent = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
        .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        .putExtra(Settings.EXTRA_CHANNEL_ID, ClassReminderScheduler.CHANNEL_ID)
    startSettingsSafely(context, intent)
}

private fun formatRemindMoment(at: LocalDateTime): String {
    val today = LocalDate.now()
    val date = at.toLocalDate()
    val day = when (date) {
        today -> "今天"
        today.plusDays(1) -> "明天"
        else -> "${date.monthValue}月${date.dayOfMonth}日"
    }
    return "$day ${at.hour.toString().padStart(2, '0')}:${at.minute.toString().padStart(2, '0')}"
}

/** 权限引导卡：标题 + 说明 + 贴纸按钮（深链系统设置）。 */
@Composable
private fun PermissionCard(
    title: String,
    body: String,
    buttonText: String,
    onAction: () -> Unit,
    danger: Boolean = true,
) {
    val container = if (danger) MaterialTheme.colorScheme.errorContainer
        else MaterialTheme.colorScheme.primaryContainer
    val content = if (danger) MaterialTheme.colorScheme.onErrorContainer
        else MaterialTheme.colorScheme.onPrimaryContainer
    StickerCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = container,
        shadowOffset = 3.dp,
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = content,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                body,
                style = MaterialTheme.typography.bodyMedium,
                color = content.copy(alpha = 0.85f),
            )
            Spacer(Modifier.height(10.dp))
            StickerButton(
                text = buttonText,
                onClick = onAction,
                variant = StickerButtonVariant.Secondary,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
