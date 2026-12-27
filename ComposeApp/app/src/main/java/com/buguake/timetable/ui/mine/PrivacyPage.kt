package com.buguake.timetable.ui.mine

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.buguake.timetable.ui.theme.PageTopBar
import com.buguake.timetable.ui.theme.SketchChevronRight
import com.buguake.timetable.ui.theme.SketchLock
import com.buguake.timetable.ui.theme.StickerBadge
import com.buguake.timetable.ui.theme.StickerCard
import com.buguake.timetable.ui.theme.StickerIconTile
import com.buguake.timetable.ui.theme.StickerSectionCard
import com.buguake.timetable.ui.theme.StickerSectionHeader
import com.buguake.timetable.ui.theme.coursePaletteColors

/** 一条「标题 + 说明」的隐私条款条目。 */
private data class PrivacyPoint(val title: String, val body: String)

/** 一条权限说明；[optional] 为 true 时展示「可选」徽章。 */
private data class PermissionEntry(val name: String, val purpose: String, val optional: Boolean = false)

private val COLLECT_POINTS = listOf(
    PrivacyPoint(
        "课表数据",
        "你导入的课程信息（课程名、教师、地点、周次、时间等）仅保存在设备的本地数据库中。",
    ),
    PrivacyPoint(
        "教务账号凭据",
        "网页导入时在内嵌浏览器里输入的教务账号与密码仅在浏览器会话内使用；App 不读取、不保存、不上传，页面内可一键「清除登录」清除该会话（Cookie）。",
    ),
    PrivacyPoint(
        "云莓凭据与门锁密钥",
        "仅保存在本机，使用 Android Keystore 的 AES-256/GCM 加密。登录、注册与同步由手机直连云莓服务器，App 不中转、不上传、不备份。注册或找回密码时，手机号、姓名与短信验证码由手机直接提交给云莓（账号归属云莓智能）；App 只在本机加密保存登录后的账号标识与密码摘要，不额外保存姓名与验证码。",
    ),
    PrivacyPoint(
        "适配器脚本",
        "只从导入源仓库下载公开的学校索引与适配脚本（预置拾光官方上游与本项目镜像，可自定义），不含任何个人信息。",
    ),
    PrivacyPoint(
        "考试安排",
        "由 App 在你本人已登录教务系统的内嵌浏览器会话内解析，结果经 Android Keystore AES-256/GCM 加密缓存在本机；其中不含账号与密码，不上传，可随时清空。",
    ),
    PrivacyPoint(
        "洗衣房",
        "你选定的默认门店（名称 / 地址 / 公开坐标）与楼栋设备状态快照缓存在本机，均为非敏感公开信息，明文存储、可随换门店覆盖；不含账号、订单或支付数据，定位坐标不落盘。",
    ),
)

private val NETWORK_POINTS = listOf(
    PrivacyPoint(
        "导入源脚本",
        "从 jsDelivr、本站镜像（schedule.saltfish.top/repo）或 GitHub raw 下载学校索引与适配脚本；仓库列表经 GitHub API 校验。",
    ),
    PrivacyPoint(
        "教务网站",
        "在内嵌浏览器中加载你主动选择的教务网站并完成课表导入，App 不中转页面数据。",
    ),
    PrivacyPoint(
        "云莓宿舍开门",
        "注册、找回密码、首次登录与手动「同步门锁」直连云莓服务器（base.yunmeitech.com），短信验证码由云莓下发。",
    ),
    PrivacyPoint(
        "考试安排",
        "由你在教务系统的内嵌浏览器会话内完成读取，App 不中转。",
    ),
    PrivacyPoint(
        "洗衣房",
        "直连顺水平台（batch.shunshuikj.cn）只读查询门店与设备状态：无需登录、不上传任何用户数据；下单由微信 / 支付宝客户端完成（含 ulink.alipay.com 兜底唤起），App 不碰支付与设备控制。",
    ),
    PrivacyPoint(
        "检查更新",
        "仅在你点击时访问官网 schedule.saltfish.top 下载版本清单与 APK，不上传任何设备信息；下载后由系统安装器校验签名并由你确认安装。",
    ),
)

private val NETWORK_NOTES = listOf(
    PrivacyPoint(
        "日常开门完全离线",
        "宿舍开门登录一次后，门锁密钥保存在本机，日常开门完全在本机通过蓝牙完成，不再联网。",
    ),
    PrivacyPoint(
        "除此之外",
        "App 不会发起任何数据上报、统计埋点、广告或远程配置请求。",
    ),
    PrivacyPoint(
        "传输安全",
        "内嵌浏览器的传输安全由你访问的教务网站自身决定：部分学校站点仍为 http，此时页面内的通信不受加密保护，请留意所处网络环境。",
    ),
)

private val PERMISSIONS = listOf(
    PermissionEntry(
        "网络（INTERNET）",
        "下载适配脚本、加载教务网页、宿舍开门注册 / 找回密码 / 首次登录与同步、洗衣房只读查询、手动检查更新。",
    ),
    PermissionEntry(
        "安装未知应用（REQUEST_INSTALL_PACKAGES）",
        "仅在你点击「立即更新」并完成 APK 下载后，用于调起系统安装器安装新版；由系统界面确认安装，App 不会静默安装，也不用于其他来源的 APK。",
        optional = true,
    ),
    PermissionEntry(
        "蓝牙（扫描 / 连接，Android 12+ 为 BLUETOOTH_SCAN / CONNECT）",
        "连接宿舍门锁并发送开门指令，仅在你点击「开门」时使用，不在后台运行。",
    ),
    PermissionEntry(
        "位置（仅 Android 11 及以下声明）",
        "旧版系统的蓝牙扫描机制要求；不读取、不上传你的位置。",
    ),
    PermissionEntry(
        "大致位置（ACCESS_COARSE_LOCATION）",
        "仅在你点「附近门店」时使用一次，用于列出附近门店；不后台采集、不留存轨迹、不上传，拒绝授权可改用门店名搜索。",
        optional = true,
    ),
    PermissionEntry(
        "指纹 / 面容（USE_BIOMETRIC）",
        "开启「开门前验证」后在开门时本机校验，验证由系统完成。",
        optional = true,
    ),
    PermissionEntry(
        "通知（POST_NOTIFICATIONS）",
        "课前上课提醒（可关闭）。",
    ),
    PermissionEntry(
        "振动（VIBRATE）",
        "操作反馈（底栏切换、调课落位等）。",
    ),
    PermissionEntry(
        "精确闹钟（SCHEDULE_EXACT_ALARM / USE_EXACT_ALARM）",
        "让课前提醒准点触发。",
    ),
    PermissionEntry(
        "开机自启（RECEIVE_BOOT_COMPLETED）",
        "重启后恢复课前提醒闹钟。",
    ),
    PermissionEntry(
        "日历（READ / WRITE_CALENDAR）",
        "将课表写入系统日历「不挂科课表」、考试写入「不挂科考试」，并支持分别清空；不读取、不修改你的其他日历。",
        optional = true,
    ),
    PermissionEntry(
        "文件 / 照片选择器（无对应系统权限）",
        "通过系统照片选择器只读你主动选择的背景图片；导出 .ics 时写入你指定的位置，不申请存储权限。",
    ),
)

private val STORAGE_POINTS = listOf(
    PrivacyPoint(
        "课表数据库",
        "课程数据保存在应用私有数据库（Room）。课表数据库有意参与系统云备份 / 换机迁移，方便换机保留课表；其中不含任何账号凭据。",
    ),
    PrivacyPoint(
        "凭据与缓存",
        "云莓凭据、门锁密钥与考试安排缓存写入 campus_prefs.xml（Android Keystore AES-256/GCM 加密），已通过 backup_rules.xml / data_extraction_rules.xml 显式排除云备份与换机迁移；适配脚本缓存（files/webimport/）同样排除，可随时重新下载。",
    ),
    PrivacyPoint(
        "系统日历",
        "写入的课程与考试分别保存在系统日历「不挂科课表」「不挂科考试」，可在 App 内分别清空。",
    ),
    PrivacyPoint(
        "背景图片",
        "保存在应用私有目录，随卸载删除。",
    ),
    PrivacyPoint(
        "卸载即删除",
        "卸载 App 即删除全部本地数据。",
    ),
)

private val CAMPUS_POINTS = listOf(
    PrivacyPoint(
        "宿舍开门",
        "基于开源项目 yunmei_unintelligent（MIT）移植的第三方接口实现。蓝牙仅在你点击「开门」时启动，用于扫描并连接宿舍门锁、发送开门指令，不采集蓝牙轨迹。该接口通过逆向官方客户端获得，可能随官方更新而失效；本功能与云莓智能官方无关联，使用产生的任何后果由使用者自行承担。",
    ),
    PrivacyPoint(
        "考试安排",
        "兼容正方教务（V9）的学校（实测基准：中国计量大学）。在 App 内嵌浏览器登录教务系统后，读取你本人的考试时间、考场与座位；凭据不落盘（仅浏览器会话），结果加密缓存在本机，不会向任何第三方上报。",
    ),
    PrivacyPoint(
        "洗衣房",
        "直连第三方顺水平台（batch.shunshuikj.cn）只读查询门店与洗衣机 / 烘干机等设备状态：无需登录、无用户身份、不上传任何数据；定位仅用于一次「附近门店」请求。下单、支付、启动设备均跳转官方小程序完成，App 不调用任何写接口。该接口通过逆向获得，可能随官方更新而失效；本功能与顺水官方无关联。",
    ),
)

private val THIRD_PARTY_POINTS = listOf(
    PrivacyPoint(
        "第三方内容",
        "教务网页导入能力基于开源项目「拾光课程表」（Apache-2.0）的桥协议设计与社区适配脚本仓库（MIT），详见仓库 THIRD_PARTY_NOTICES.md。适配脚本仅在你本人有权访问的教务页面内解析，结果只写入本地课表。",
    ),
    PrivacyPoint(
        "未成年人",
        "本 App 面向在校学生的课表管理场景，不设年龄限制，也不收集未成年人信息。",
    ),
)

/**
 * 隐私政策页（原生 Compose 贴纸风）。
 *
 * 与仓库 `PRIVACY_POLICY.md`、官网 `website/privacy.html` 保持同一套结构与事实：
 * 核心承诺 / 我们收集什么 / 联网行为 / 权限说明 / 数据存储与删除 / 校园功能说明 /
 * 第三方内容与未成年人 / 联系与可核验性。页面不再依赖 WebView 或本地 HTML 资源。
 */
@Composable
fun PrivacyPage(
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    fun openUrl(url: String) {
        runCatching {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface),
    ) {
        PageTopBar(title = "隐私政策", onBack = onBack, statusBarPadding = true)
        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 8.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            PrivacyHeroCard()

            StickerSectionHeader("我们收集什么")
            StickerSectionCard { PrivacyPointList(COLLECT_POINTS) }

            StickerSectionHeader("联网行为")
            StickerSectionCard {
                Text(
                    "联网仅用于以下六件事，App 自身没有账号或数据服务，所有请求均由你的手机直连对应服务方：",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
                PrivacyPointList(NETWORK_POINTS)
                Spacer(Modifier.height(12.dp))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    NETWORK_NOTES.forEach { note ->
                        PrivacyNote(note.title, note.body)
                    }
                }
            }

            StickerSectionHeader("权限说明")
            StickerSectionCard(contentPadding = PaddingValues(vertical = 2.dp)) {
                Text(
                    "以下权限与 AndroidManifest.xml 一一对应（无清单外权限）：",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
                PERMISSIONS.forEachIndexed { index, item ->
                    if (index > 0) PrivacyDivider()
                    PermissionRow(item)
                }
            }

            StickerSectionHeader("数据存储与删除")
            StickerSectionCard { PrivacyPointList(STORAGE_POINTS) }

            StickerSectionHeader("校园功能说明")
            StickerSectionCard {
                CAMPUS_POINTS.forEachIndexed { index, point ->
                    if (index > 0) {
                        Spacer(Modifier.height(12.dp))
                        PrivacyDivider()
                        Spacer(Modifier.height(12.dp))
                    }
                    Column {
                        Text(
                            point.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            point.body,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                }
            }

            StickerSectionHeader("第三方内容与未成年人")
            StickerSectionCard { PrivacyPointList(THIRD_PARTY_POINTS) }

            StickerSectionHeader("联系与可核验性")
            StickerSectionCard(contentPadding = PaddingValues(vertical = 4.dp)) {
                PrivacyLinkRow("邮箱", "xunguang255@163.com") { openUrl("mailto:xunguang255@163.com") }
                PrivacyDivider()
                PrivacyLinkRow("GitHub Issues", "salt-fishes/buguake-timetable") {
                    openUrl("https://github.com/salt-fishes/buguake-timetable/issues")
                }
                PrivacyDivider()
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                    Text(
                        "开源可核验",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "本项目以 MIT 协议开源，本政策的每条数据与权限声明均可对照仓库源码核验；完整逐条对照表见 PRIVACY_POLICY.md「声明的可核验性」。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }

            Text(
                "版本 v1.7 · 更新日期 2026-12-27 · 与仓库 PRIVACY_POLICY.md、官网隐私政策内容一致",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }
    }
}

/** 顶部承诺卡：锁图标 + 核心承诺 + 贴纸徽章 + 云莓注册说明。 */
@Composable
private fun PrivacyHeroCard() {
    StickerCard(modifier = Modifier.fillMaxWidth(), shadowOffset = 3.dp) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                val (tileBg, tileFg) = coursePaletteColors(0)
                StickerIconTile(
                    icon = SketchLock,
                    containerColor = tileBg,
                    contentColor = tileFg,
                    size = 46.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "核心承诺",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        "不收集、不上传、不存储个人身份信息",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        "版本 v1.7 · 更新日期 2026-12-27",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text(
                "本 App 自身不收集、不上传、不存储任何个人身份信息。课表与设置只保存在你的设备本地；无广告、无统计埋点、无第三方上报 SDK。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            val (greenBg, greenFg) = coursePaletteColors(4)
            val (orangeBg, orangeFg) = coursePaletteColors(2)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StickerBadge("本地存储")
                StickerBadge("无广告", containerColor = greenBg, contentColor = greenFg)
                StickerBadge("无统计埋点", containerColor = orangeBg, contentColor = orangeFg)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "在 App 内主动注册云莓账号或找回密码时，手机号、姓名与短信验证码由手机直接提交给云莓，App 不额外保存姓名与验证码。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun PrivacyPointList(points: List<PrivacyPoint>) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        points.forEach { point -> PrivacyPointRow(point) }
    }
}

@Composable
private fun PrivacyPointRow(point: PrivacyPoint) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier
                .padding(top = 7.dp)
                .size(6.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primary),
        )
        Column(Modifier.weight(1f)) {
            Text(
                point.title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                point.body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

/** 浅纸底提示条：用于离线 / 传输安全等补充说明。 */
@Composable
private fun PrivacyNote(title: String, body: String) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Text(
            title,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            body,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun PermissionRow(item: PermissionEntry) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                item.name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f),
            )
            if (item.optional) {
                Spacer(Modifier.width(8.dp))
                StickerBadge("可选")
            }
        }
        Text(
            item.purpose,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

@Composable
private fun PrivacyLinkRow(title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Icon(
            SketchChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun PrivacyDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
}
