package com.buguake.timetable.campus.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.buguake.timetable.campus.YunmeiAuth
import com.buguake.timetable.ui.theme.AppMotion
import com.buguake.timetable.ui.theme.RollingNumber
import com.buguake.timetable.ui.theme.SketchInfo
import com.buguake.timetable.ui.theme.SketchLock
import com.buguake.timetable.ui.theme.SketchMessage
import com.buguake.timetable.ui.theme.SketchPerson
import com.buguake.timetable.ui.theme.SketchPhone
import com.buguake.timetable.ui.theme.StickerButton
import com.buguake.timetable.ui.theme.StickerButtonVariant
import com.buguake.timetable.ui.theme.StickerTextField

/**
 * 云莓账号的注册 / 找回密码页（三级页，挂在宿舍开门页内部）。
 *
 * 接口与校验规则来自官方「云莓智能」4.2.2：手机号 + 短信验证码 + 姓名 + 密码，
 * 密码 8-16 位且同时含数字、大写、小写字母。
 *
 * 页面只留表单与主按钮；账号归属、密码规则、注册后为何没有门锁等说明，
 * 全部收进右上角 ⓘ 半屏（[CampusInfoSheet]），不再在表单下方堆文字。
 * 发码倒计时状态收敛在 [CampusUnlockScreen]，切页不会重置。
 */

/** 官方服务协议 / 隐私政策（与官方 App 内跳转的地址一致）。 */
private const val URL_AGREEMENT = "https://base.yunmeitech.com/fwxy.html"
private const val URL_PRIVACY = "https://base.yunmeitech.com/privacy.html"

private val REGISTER_INFO = listOf(
    CampusInfoBlock(
        "账号归属",
        "注册的是云莓智能账号，不是本应用账号；手机号、姓名与短信验证码由你的手机直接提交给云莓。",
    ),
    CampusInfoBlock(
        "密码规则",
        "8-16 位，且同时包含数字、大写字母和小写字母。",
    ),
    CampusInfoBlock(
        "注册之后",
        "新账号还没有宿舍门锁。需要宿管或寝室长在云莓里用同一手机号和姓名把你加入宿舍名单，" +
            "之后回到宿舍开门页登录即可同步门锁。",
    ),
    CampusInfoBlock(
        "隐私",
        "App 只在本机加密保存登录后的账号标识与密码摘要，不额外保存姓名与验证码。",
    ),
)

private val RESET_INFO = listOf(
    CampusInfoBlock(
        "会重设什么",
        "重设的是云莓账号密码。成功后其他设备上的旧密码随即失效，本机门锁缓存会被新登录覆盖。",
    ),
    CampusInfoBlock(
        "密码规则",
        "8-16 位，且同时包含数字、大写字母和小写字母。",
    ),
    CampusInfoBlock(
        "隐私",
        "手机号、验证码与新密码由你的手机直接提交给云莓；App 不保存验证码。",
    ),
)

@Composable
internal fun ColumnScope.CampusRegisterContent(
    initialPhone: String,
    busy: Boolean,
    error: String?,
    smsLeft: Int,
    onBack: () -> Unit,
    onSendCode: (String) -> Unit,
    onSubmit: (tel: String, realName: String, password: String, code: String) -> Unit,
) {
    var phone by rememberSaveable { mutableStateOf(initialPhone) }
    var realName by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf("") }
    var code by rememberSaveable { mutableStateOf("") }
    var agreed by rememberSaveable { mutableStateOf(false) }
    var localError by rememberSaveable { mutableStateOf<String?>(null) }
    var showInfo by rememberSaveable { mutableStateOf(false) }

    fun submit() {
        val invalid = YunmeiAuth.phoneError(phone)
            ?: YunmeiAuth.nameError(realName)
            ?: YunmeiAuth.passwordError(password)
            ?: YunmeiAuth.confirmError(password, confirm)
            ?: YunmeiAuth.codeError(code)
            ?: if (!agreed) "请先勾选服务协议与隐私政策" else null
        if (invalid != null) {
            localError = invalid
            return
        }
        localError = null
        onSubmit(phone.trim(), realName.trim(), password, code.trim())
    }

    CampusTopBar(
        title = "注册云莓账号",
        onBack = onBack,
        actions = {
            IconButton(onClick = { showInfo = true }) {
                Icon(SketchInfo, contentDescription = "说明")
            }
        },
    )
    Spacer(Modifier.height(6.dp))

    AuthField(
        value = phone,
        onValueChange = { phone = it.filter { ch -> ch.isDigit() }.take(11); localError = null },
        label = "手机号",
        icon = SketchPhone,
        keyboardType = KeyboardType.Phone,
    )
    AuthField(
        value = realName,
        onValueChange = { realName = it; localError = null },
        label = "姓名",
        icon = SketchPerson,
    )
    AuthField(
        value = password,
        onValueChange = { password = it; localError = null },
        label = "密码",
        icon = SketchLock,
        password = true,
    )
    Text(
        "8-16 位，需同时包含大小写字母和数字",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp),
    )
    AuthField(
        value = confirm,
        onValueChange = { confirm = it; localError = null },
        label = "确认密码",
        icon = SketchLock,
        password = true,
    )

    Row(verticalAlignment = Alignment.CenterVertically) {
        StickerTextField(
            value = code,
            onValueChange = { code = it.filter { ch -> ch.isDigit() }.take(YunmeiAuth.CODE_LENGTH); localError = null },
            placeholder = "验证码",
            leadingIcon = SketchMessage,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        StickerButton(
            text = if (smsLeft > 0) "${smsLeft}s" else "获取验证码",
            variant = StickerButtonVariant.Secondary,
            onClick = { onSendCode(phone.trim()) },
            enabled = !busy && smsLeft <= 0 && phone.length == 11,
        )
    }

    Spacer(Modifier.height(2.dp))
    AuthAgreement(checked = agreed, onCheckedChange = { agreed = it; localError = null })

    Spacer(Modifier.height(10.dp))
    StickerButton(
        text = if (busy) "注册中…" else "注册并登录",
        onClick = { submit() },
        enabled = !busy,
        modifier = Modifier.fillMaxWidth(),
    )

    val shownError = localError ?: error
    AnimatedVisibility(
        visible = shownError != null,
        enter = fadeIn(AppMotion.effectsFast()) + expandVertically(AppMotion.spatialFast()),
        exit = fadeOut(AppMotion.effectsFast()) + shrinkVertically(AppMotion.spatialFast()),
    ) {
        shownError?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
    Spacer(Modifier.height(16.dp))

    if (showInfo) {
        CampusInfoSheet(
            title = "关于云莓账号",
            blocks = REGISTER_INFO,
            onDismiss = { showInfo = false },
        )
    }
}

@Composable
internal fun ColumnScope.CampusResetContent(
    initialPhone: String,
    busy: Boolean,
    error: String?,
    smsLeft: Int,
    onBack: () -> Unit,
    onSendCode: (String) -> Unit,
    onSubmit: (tel: String, code: String, newPassword: String) -> Unit,
) {
    var phone by rememberSaveable { mutableStateOf(initialPhone) }
    var code by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var confirm by rememberSaveable { mutableStateOf("") }
    var localError by rememberSaveable { mutableStateOf<String?>(null) }
    var showInfo by rememberSaveable { mutableStateOf(false) }

    fun submit() {
        val invalid = YunmeiAuth.phoneError(phone)
            ?: YunmeiAuth.codeError(code)
            ?: YunmeiAuth.passwordError(password)
            ?: YunmeiAuth.confirmError(password, confirm)
        if (invalid != null) {
            localError = invalid
            return
        }
        localError = null
        onSubmit(phone.trim(), code.trim(), password)
    }

    CampusTopBar(
        title = "找回密码",
        onBack = onBack,
        actions = {
            IconButton(onClick = { showInfo = true }) {
                Icon(SketchInfo, contentDescription = "说明")
            }
        },
    )
    Spacer(Modifier.height(6.dp))

    AuthField(
        value = phone,
        onValueChange = { phone = it.filter { ch -> ch.isDigit() }.take(11); localError = null },
        label = "注册手机号",
        icon = SketchPhone,
        keyboardType = KeyboardType.Phone,
    )

    Row(verticalAlignment = Alignment.CenterVertically) {
        StickerTextField(
            value = code,
            onValueChange = { code = it.filter { ch -> ch.isDigit() }.take(YunmeiAuth.CODE_LENGTH); localError = null },
            placeholder = "验证码",
            leadingIcon = SketchMessage,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
            modifier = Modifier.weight(1f),
        )
        Spacer(Modifier.width(8.dp))
        StickerButton(
            text = if (smsLeft > 0) "${smsLeft}s" else "获取验证码",
            variant = StickerButtonVariant.Secondary,
            onClick = { onSendCode(phone.trim()) },
            enabled = !busy && smsLeft <= 0 && phone.length == 11,
        )
    }

    AuthField(
        value = password,
        onValueChange = { password = it; localError = null },
        label = "新密码",
        icon = SketchLock,
        password = true,
    )
    Text(
        "8-16 位，需同时包含大小写字母和数字",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp),
    )
    AuthField(
        value = confirm,
        onValueChange = { confirm = it; localError = null },
        label = "确认新密码",
        icon = SketchLock,
        password = true,
    )

    Spacer(Modifier.height(10.dp))
    StickerButton(
        text = if (busy) "提交中…" else "重设密码并登录",
        onClick = { submit() },
        enabled = !busy,
        modifier = Modifier.fillMaxWidth(),
    )

    val shownError = localError ?: error
    AnimatedVisibility(
        visible = shownError != null,
        enter = fadeIn(AppMotion.effectsFast()) + expandVertically(AppMotion.spatialFast()),
        exit = fadeOut(AppMotion.effectsFast()) + shrinkVertically(AppMotion.spatialFast()),
    ) {
        shownError?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
    Spacer(Modifier.height(16.dp))

    if (showInfo) {
        CampusInfoSheet(
            title = "关于找回密码",
            blocks = RESET_INFO,
            onDismiss = { showInfo = false },
        )
    }
}

@Composable
private fun AuthField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    icon: ImageVector,
    keyboardType: KeyboardType = KeyboardType.Text,
    password: Boolean = false,
) {
    StickerTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = label,
        leadingIcon = icon,
        keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else keyboardType),
        visualTransformation = if (password) PasswordVisualTransformation()
        else androidx.compose.ui.text.input.VisualTransformation.None,
        modifier = Modifier.fillMaxWidth(),
    )
    Spacer(Modifier.height(10.dp))
}

/** 注册前必须勾选的云莓协议（与官方 App 同一份文档），压缩成一行；窄屏/大字号自动换行。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AuthAgreement(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = checked, onCheckedChange = onCheckedChange)
            Text("同意", style = MaterialTheme.typography.labelMedium)
        }
        TextButton(
            onClick = { context.openExternal(URL_AGREEMENT) },
            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp),
        ) { Text("《服务协议》", style = MaterialTheme.typography.labelMedium) }
        TextButton(
            onClick = { context.openExternal(URL_PRIVACY) },
            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp),
        ) { Text("《隐私政策》", style = MaterialTheme.typography.labelMedium) }
    }
}

private fun Context.openExternal(url: String) {
    runCatching {
        startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
