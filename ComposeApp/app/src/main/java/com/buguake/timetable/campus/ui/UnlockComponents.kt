package com.buguake.timetable.campus.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.buguake.timetable.campus.*
import com.buguake.timetable.ui.theme.*
@Composable
internal fun UnlockPageSurface(
    content: @Composable ColumnScope.() -> Unit,
) {
    Box(
        Modifier
            .fillMaxSize()
            .background(pageSurfaceColor())
    ) {
        Column(
            Modifier
                .fillMaxSize()
                // 外层 AppShell 已避让状态栏：这里再加 statusBarsPadding 会多空约 24dp
                // 账号/密码输入时键盘弹起：先按键盘高度收缩视口，再在收缩后的空间里滚动，
                // 这样焦点输入框能被滚到键盘上方（imePadding 必须排在 verticalScroll 之前）
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 104.dp),
            content = content,
        )
    }
}

/** 无门锁缓存时的内容：首次登录表单，或「有凭据待同步」状态。 */
@Composable
internal fun UnlockEmptySection(
    saved: CampusSaved?,
    busy: Boolean,
    error: String?,
    notice: String?,
    account: String,
    onAccountChange: (String) -> Unit,
    password: String,
    onPasswordChange: (String) -> Unit,
    onLogin: () -> Unit,
    onRetrySync: () -> Unit,
    onRelogin: () -> Unit,
    onRegister: () -> Unit,
    onForgot: () -> Unit,
) {
    Spacer(Modifier.height(8.dp))
    if (saved == null) {
        AnimatedVisibility(
            visible = notice != null,
            enter = fadeIn(AppMotion.effects()) + expandVertically(AppMotion.spatial()),
            exit = fadeOut(AppMotion.effectsFast()) + shrinkVertically(AppMotion.spatialFast()),
        ) {
            Column {
                notice?.let { AuthNoticeCard(it) }
                Spacer(Modifier.height(12.dp))
            }
        }
        StickerTextField(
            value = account,
            onValueChange = onAccountChange,
            placeholder = "手机号 / 云莓账号",
            leadingIcon = SketchPhone,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(10.dp))
        StickerTextField(
            value = password,
            onValueChange = onPasswordChange,
            placeholder = "密码",
            leadingIcon = SketchLock,
            visualTransformation = PasswordVisualTransformation(),
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Password,
                imeAction = androidx.compose.ui.text.input.ImeAction.Done,
            ),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                onDone = {
                    if (!busy && account.isNotBlank() && password.isNotBlank()) onLogin()
                },
            ),
            modifier = Modifier.fillMaxWidth(),
        )
        AnimatedVisibility(
            visible = error != null,
            enter = fadeIn(AppMotion.effectsFast()) + expandVertically(AppMotion.spatialFast()),
            exit = fadeOut(AppMotion.effectsFast()) + shrinkVertically(AppMotion.spatialFast()),
        ) {
            error?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        StickerButton(
            text = if (busy) "登录中…" else "登录",
            onClick = onLogin,
            enabled = !busy && account.isNotBlank() && password.isNotBlank(),
            modifier = Modifier.fillMaxWidth(),
        )
        Row(
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth(),
        ) {
            TextButton(onClick = onRegister, enabled = !busy) {
                Icon(SketchPerson, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(5.dp))
                Text("注册")
            }
            TextButton(onClick = onForgot, enabled = !busy) {
                Icon(SketchKey, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(5.dp))
                Text("找回密码")
            }
        }
    } else {
        if (busy) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(
                "正在同步门锁…",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(vertical = 8.dp),
            )
        } else {
            Text(
                error ?: "账号已登录，但还没有宿舍门锁。请让宿管或寝室长把你加入宿舍名单后，再点「重试同步」。",
                style = MaterialTheme.typography.bodyMedium,
                color = if (error != null) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                StickerButton(text = "重试同步", onClick = onRetrySync, enabled = !busy)
                Spacer(Modifier.width(10.dp))
                StickerButton(
                    text = "重新登录",
                    onClick = onRelogin,
                    variant = StickerButtonVariant.Secondary,
                )
            }
        }
    }
}

/**
 * 账号提示卡（不是错误）：注册成功但还没宿舍、或登录后没有学校时使用。
 * 语气与错误区分开，避免用户以为操作失败。
 */
@Composable
private fun AuthNoticeCard(text: String) {
    val (bg, fg) = coursePaletteColors(0)
    StickerCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = bg,
        shadowOffset = 2.dp,
    ) {
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                SketchInfo,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text,
                style = MaterialTheme.typography.bodySmall,
                color = fg,
            )
        }
    }
}

/** 门锁卡片：默认锁置顶加粗、点按开门、非默认可设为默认。 */
@Composable
internal fun UnlockLockTile(
    lock: YmLock,
    isDefault: Boolean,
    enabled: Boolean,
    onUnlock: () -> Unit,
    onSetDefault: () -> Unit,
) {
    val (tileBg, tileFg) = coursePaletteColors(0)
    StickerCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        shadowOffset = 3.dp,
        onClick = if (enabled) onUnlock else null,
    ) {
        Row(
            Modifier.padding(start = 12.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StickerIconTile(
                icon = SketchLock,
                containerColor = tileBg,
                contentColor = tileFg,
                size = 38.dp,
            )
            Spacer(Modifier.width(12.dp))
            Text(
                lock.label,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (isDefault) FontWeight.Bold else FontWeight.SemiBold,
                maxLines = 1,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (isDefault) {
                Icon(
                    SketchStarFilled,
                    contentDescription = "默认门锁",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 6.dp).size(18.dp),
                )
            } else {
                IconButton(onClick = onSetDefault) {
                    Icon(
                        SketchStar,
                        contentDescription = "设为默认门锁",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
            StickerButton(
                text = "开门",
                onClick = onUnlock,
                enabled = enabled,
            )
        }
    }
}

/** 设置开关行：图标 + 标题 + Switch（切换带轻触感），说明收进 ⓘ。 */
@Composable
internal fun UnlockSwitchRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    val context = LocalContext.current
    StickerCard(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        shadowOffset = 2.dp,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 4.dp),
        ) {
            val tint by animateColorAsState(
                targetValue = if (checked) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
                animationSpec = AppMotion.effects(),
                label = "switchTint",
            )
            Icon(
                icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                title,
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.weight(1f),
            )
            Switch(
                checked = checked,
                onCheckedChange = {
                    Haptics.tick(context)
                    onCheckedChange(it)
                },
            )
        }
    }
}

/** 数据详情页内容段：脱敏开关 + 账号 / 学校 / 门锁全部数据。 */
@Composable
internal fun UnlockDataSection(
    onBack: () -> Unit,
    onShowInfo: () -> Unit,
    account: String,
    session: YmSession?,
    school: YmSchool?,
    schoolToken: String,
    locks: List<YmLock>,
    learnedMac: (YmLock) -> String,
) {
    var reveal by remember { mutableStateOf(false) }

    CampusTopBar(
        title = "数据详情",
        onBack = onBack,
        actions = {
            IconButton(onClick = { reveal = !reveal }) {
                Icon(
                    SketchEye,
                    contentDescription = if (reveal) "隐藏敏感信息" else "显示敏感信息",
                )
            }
            IconButton(onClick = onShowInfo) {
                Icon(SketchInfo, contentDescription = "说明")
            }
        },
    )
    Spacer(Modifier.height(2.dp))

    // ---- 账号 ----
    DataSectionTitle("账号")
    DataCard {
        DataLine("云莓账号", maskSecret(account, reveal))
        CardDivider()
        DataLine("用户 ID", maskSecret(session?.userId ?: "", reveal))
        CardDivider()
        DataLine("账号 MD5", maskSecret(session?.accountMd5 ?: "", reveal), mono = true)
        CardDivider()
        DataLine("密码 MD5", maskSecret(session?.passwordMd5 ?: "", reveal), mono = true)
        CardDivider()
        DataLine("会话 token", maskSecret(session?.token ?: "", reveal), mono = true)
    }

    // ---- 学校 / 服务器 ----
    DataSectionTitle("学校 / 服务器")
    DataCard {
        DataLine("学校名称", school?.name ?: "—")
        CardDivider()
        DataLine("学校编号", school?.schoolNo ?: "—")
        CardDivider()
        DataLine("服务器地址", school?.serverUrl ?: "—", mono = true)
        CardDivider()
        DataLine("学校 token", maskSecret(schoolToken.ifBlank { school?.token ?: "" }, reveal), mono = true)
    }

    // ---- 门锁 ----
    DataSectionTitle("门锁（${locks.size} 把）")
    if (locks.isEmpty()) {
        DataCard { DataLine("门锁", "账号下没有绑定的门锁") }
    } else {
        locks.forEachIndexed { index, lock ->
            val learned = learnedMac(lock)
            val macText = when {
                learned.isNotBlank() -> learned
                lock.mac.isNotBlank() -> lock.mac
                else -> ""
            }
            val macHint = when {
                learned.isNotBlank() -> "本地已学习（快速连接）"
                lock.mac.isNotBlank() -> "服务器下发 lockNo（非真实 MAC，需扫描）"
                else -> "暂无"
            }
            DataCard {
                DataLine("门锁 ${index + 1}", lock.label)
                CardDivider()
                DataLine("服务 UUID", lock.serviceUuid, mono = true)
                CardDivider()
                DataLine("写特征 UUID", lock.writeCharUuid, mono = true)
                CardDivider()
                DataLine("通知特征 UUID", lock.notifyCharUuid, mono = true)
                CardDivider()
                DataLine("secret", maskSecret(lock.secret, reveal), mono = true)
                CardDivider()
                DataLine("MAC", maskSecret(macText, reveal), mono = true, hint = macHint)
            }
        }
    }

    Spacer(Modifier.height(20.dp))
}

@Composable
private fun DataSectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 20.dp, bottom = 8.dp),
    )
}

@Composable
private fun DataCard(content: @Composable ColumnScope.() -> Unit) {
    StickerSectionCard(
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 4.dp),
        content = content,
    )
}

@Composable
private fun DataLine(
    label: String,
    value: String,
    mono: Boolean = false,
    hint: String? = null,
) {
    Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Text(
                label,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.width(104.dp),
            )
            Spacer(Modifier.width(8.dp))
            SelectionContainer(Modifier.weight(1f)) {
                Text(
                    value.ifBlank { "—" },
                    // 等宽值（MD5/token）用更小一号，避免在窄屏上把最后一个字符挤到下一行
                    style = if (mono) MaterialTheme.typography.labelMedium
                    else MaterialTheme.typography.bodyMedium,
                    fontFamily = if (mono) FontFamily.Monospace else null,
                )
            }
        }
        hint?.let {
            Text(
                it,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 112.dp, top = 2.dp),
            )
        }
    }
}

@Composable
private fun CardDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
}

/** 默认脱敏：保留首尾各 3 位，中间以圆点代替；开启明文后原样返回。 */
private fun maskSecret(value: String, reveal: Boolean): String {
    if (value.isBlank()) return ""
    if (reveal) return value
    if (value.length <= 6) return "•".repeat(value.length.coerceAtLeast(4))
    return value.take(3) + "•".repeat((value.length - 6).coerceAtMost(12)) + value.takeLast(3)
}
