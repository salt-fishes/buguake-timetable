package com.buguake.timetable.ui.mine

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.buguake.timetable.BuildConfig
import com.buguake.timetable.R
import com.buguake.timetable.data.UpdateChecker
import com.buguake.timetable.data.UpdateDownloader
import com.buguake.timetable.data.UpdateInfo
import com.buguake.timetable.ui.theme.Highlight
import com.buguake.timetable.ui.theme.Ink
import com.buguake.timetable.ui.theme.LaundryIcon
import com.buguake.timetable.ui.theme.PageTopBar
import com.buguake.timetable.ui.theme.SketchCalendar
import com.buguake.timetable.ui.theme.SketchChevronRight
import com.buguake.timetable.ui.theme.SketchLock
import com.buguake.timetable.ui.theme.SketchRefresh
import com.buguake.timetable.ui.theme.SketchSend
import com.buguake.timetable.ui.theme.StickerBadge
import com.buguake.timetable.ui.theme.StickerButton
import com.buguake.timetable.ui.theme.StickerButtonVariant
import com.buguake.timetable.ui.theme.StickerCard
import com.buguake.timetable.ui.theme.StickerDialog
import com.buguake.timetable.ui.theme.StickerIconTile
import com.buguake.timetable.ui.theme.coursePaletteColors
import com.buguake.timetable.ui.theme.stickerBorderColor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 关于页（原生 Compose 贴纸风）：图标 + 版本 + 核心功能速览 + 检查更新 + 开源链接。
 * 内容精简直接，不再内嵌 HTML 文档；更新下载与安装仍走原生实现。
 */
@Composable
fun AboutPage(
    versionName: String,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var checkingUpdate by remember { mutableStateOf(false) }
    var state by remember { mutableStateOf<UpdateUi>(UpdateUi.Idle) }
    var downloadJob by remember { mutableStateOf<Job?>(null) }
    // 已下载、等待用户授予「安装未知应用」权限的安装包
    var pendingInstall by remember { mutableStateOf<File?>(null) }

    fun install(file: File) {
        runCatching { UpdateDownloader.install(context, file) }
            .onFailure { state = UpdateUi.Error("无法打开安装器：${it.message ?: "未知错误"}") }
    }

    val installPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val file = pendingInstall ?: return@rememberLauncherForActivityResult
        pendingInstall = null
        if (UpdateDownloader.canInstall(context)) {
            install(file)
        } else {
            state = UpdateUi.Error("未授予「安装未知应用」权限，无法安装。可在系统设置里允许后重试。")
        }
    }

    fun startDownload(info: UpdateInfo) {
        downloadJob = scope.launch {
            state = UpdateUi.Downloading(info, 0f)
            runCatching {
                UpdateDownloader.download(context, info) { progress ->
                    state = UpdateUi.Downloading(info, progress)
                }
            }.onSuccess { file ->
                if (!UpdateDownloader.verify(file, info.sha256)) {
                    file.delete()
                    state = UpdateUi.Error("安装包校验失败，已删除，请稍后重试")
                    return@onSuccess
                }
                if (UpdateDownloader.canInstall(context)) {
                    state = UpdateUi.Idle
                    install(file)
                } else {
                    // 先拉起系统授权页；返回后由 installPermission 回调继续安装
                    pendingInstall = file
                    state = UpdateUi.Idle
                    installPermission.launch(
                        Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:${context.packageName}"),
                        )
                    )
                }
            }.onFailure { e ->
                if (e is CancellationException) throw e
                state = UpdateUi.Error("下载失败：${e.message ?: "未知错误"}")
            }
        }
    }

    fun checkUpdate() {
        if (checkingUpdate) return
        checkingUpdate = true
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    UpdateChecker.check(BuildConfig.VERSION_CODE)
                }
            }.onSuccess { info ->
                state = if (info == null) UpdateUi.UpToDate
                else UpdateUi.Available(info)
            }.onFailure { e ->
                state = UpdateUi.Error(
                    "无法连接更新服务器：${e.message ?: "未知错误"}"
                )
            }
            checkingUpdate = false
        }
    }

    fun openUrl(url: String) {
        runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        PageTopBar(title = "关于", onBack = onBack, statusBarPadding = true)
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 8.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // ---- 头部：真实应用图标 + 名称 + 版本徽章 ----
            Row(verticalAlignment = Alignment.CenterVertically) {
                val iconShape = RoundedCornerShape(16.dp)
                Image(
                    painter = painterResource(R.mipmap.ic_launcher),
                    contentDescription = "应用图标",
                    modifier = Modifier
                        .size(64.dp)
                        .clip(iconShape)
                        .border(1.5.dp, stickerBorderColor(), iconShape),
                )
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "不挂科课表",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "选学校 · 登教务 · 一键导入课表",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(top = 8.dp),
                    ) {
                        StickerBadge("v$versionName")
                        val (greenBg, greenFg) = coursePaletteColors(4)
                        StickerBadge("免费开源", containerColor = greenBg, contentColor = greenFg)
                    }
                }
            }

            // ---- 核心功能速览：四行紧凑贴纸卡 ----
            StickerCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    val (blueBg, blueFg) = coursePaletteColors(0)
                    val (orangeBg, orangeFg) = coursePaletteColors(2)
                    val (greenBg, greenFg) = coursePaletteColors(4)
                    val (yellowBg, yellowFg) = coursePaletteColors(8)
                    AboutFeatureRow(SketchSend, blueBg, blueFg, "教务网页导入", "选学校、登教务，一键导入课程与周次")
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    AboutFeatureRow(SketchLock, greenBg, greenFg, "宿舍蓝牙开门", "登录一次离线开门，可选指纹/面容验证")
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    AboutFeatureRow(LaundryIcon, orangeBg, orangeFg, "洗衣房空闲查询", "只读查看空闲设备，一键跳转开洗")
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    AboutFeatureRow(SketchCalendar, yellowBg, yellowFg, "课表与提醒", "周视图、今日页、桌面小组件与课前提醒")
                }
            }

            // ---- 更新卡 ----
            StickerCard(modifier = Modifier.fillMaxWidth(), shadowOffset = 3.dp) {
                Row(
                    Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "当前版本 v$versionName",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            "从官网更新源检查新版本，仅支持 Android 8.0+",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp),
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    StickerButton(
                        text = if (checkingUpdate) "检查中…" else "检查更新",
                        onClick = { checkUpdate() },
                        enabled = !checkingUpdate,
                        icon = SketchRefresh,
                    )
                }
            }

            // ---- 链接 ----
            StickerCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.fillMaxWidth()) {
                    AboutLinkRow("开源仓库", "github.com/salt-fishes/buguake-timetable") {
                        openUrl("https://github.com/salt-fishes/buguake-timetable")
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    AboutLinkRow("项目官网", "schedule.saltfish.top") {
                        openUrl("https://schedule.saltfish.top")
                    }
                }
            }

            Text(
                "本应用与云莓智能、顺水平台及各高校教务系统无官方关联；使用产生的后果由使用者自行承担。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
            Text(
                "MIT License · 感谢拾光课程表生态与所有适配贡献者",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp, vertical = 0.dp),
            )
        }
    }

    when (val ui = state) {
        UpdateUi.Idle -> Unit

        UpdateUi.UpToDate -> StickerDialog(
            onDismissRequest = { state = UpdateUi.Idle },
            title = "已是最新版本",
            text = "当前版本 v$versionName 已是最新，无需更新。",
            confirmText = "知道了",
            dismissText = null,
            onConfirm = { state = UpdateUi.Idle },
        )

        is UpdateUi.Available -> StickerDialog(
            onDismissRequest = { state = UpdateUi.Idle },
            title = "发现新版本 v${ui.info.version}",
            text = ui.info.notes.ifBlank { "建议更新到最新版本。" },
            confirmText = "立即更新",
            dismissText = "稍后",
            onConfirm = { startDownload(ui.info) },
        )

        is UpdateUi.Downloading -> StickerDialog(
            // 下载中不允许点外部消失：避免状态与在途协程脱节
            onDismissRequest = {},
            title = "正在下载 v${ui.info.version}",
            confirmText = "取消",
            dismissText = null,
            onConfirm = {
                downloadJob?.cancel()
                downloadJob = null
                state = UpdateUi.Idle
            },
            content = {
                LinearProgressIndicator(
                    progress = { ui.progress },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    "${(ui.progress * 100).toInt()}%",
                    modifier = Modifier.padding(top = 8.dp),
                )
            },
        )

        is UpdateUi.Error -> StickerDialog(
            onDismissRequest = { state = UpdateUi.Idle },
            title = "更新失败",
            text = ui.message,
            confirmText = "知道了",
            dismissText = null,
            onConfirm = { state = UpdateUi.Idle },
        )
    }
}

@Composable
private fun AboutFeatureRow(
    icon: ImageVector,
    tileBg: androidx.compose.ui.graphics.Color,
    tileFg: androidx.compose.ui.graphics.Color,
    title: String,
    subtitle: String,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StickerIconTile(icon, tileBg, tileFg, size = 38.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun AboutLinkRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            SketchChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** 「检查更新」的页面状态。 */
private sealed interface UpdateUi {
    data object Idle : UpdateUi
    data object UpToDate : UpdateUi
    data class Available(val info: UpdateInfo) : UpdateUi
    data class Downloading(val info: UpdateInfo, val progress: Float) : UpdateUi
    data class Error(val message: String) : UpdateUi
}
