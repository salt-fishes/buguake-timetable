package com.buguake.timetable.campus.ui

import com.buguake.timetable.ui.theme.*

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.buguake.timetable.campus.BiometricGate
import com.buguake.timetable.campus.BleUnlocker
import com.buguake.timetable.campus.CampusFailure
import com.buguake.timetable.campus.CampusSaved
import com.buguake.timetable.campus.CampusStore
import com.buguake.timetable.campus.CampusSyncPolicy
import com.buguake.timetable.campus.YmLock
import com.buguake.timetable.campus.YmSchool
import com.buguake.timetable.campus.YmSession
import com.buguake.timetable.campus.YunmeiAuth
import com.buguake.timetable.campus.YunmeiAuthException
import com.buguake.timetable.campus.YunmeiClient
import com.buguake.timetable.campus.httpPost
import com.buguake.timetable.ui.theme.Haptics
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 宿舍开门（云莓），离线优先：
 *
 * 1. 本机有门锁缓存 → 立刻渲染列表并可直接开门，不联网、不登录（开门只需 secret + BLE 参数）；
 * 2. 需要最新列表时用「同步门锁」手动刷新：先复用 token，失效才用本机密码 MD5 静默重登；
 * 3. 只有鉴权类失败才回登录表单，网络失败一律保留缓存与凭据（只标记「离线」）；
 * 4. 可选门闸：开启后开门前验证指纹/面容（60 秒内免重复验证）；
 * 5. 支持「长按应用图标 → 快速开锁」直达：进来就用默认门锁（列表第一把）开门。
 *
 * 账号密码与门锁密钥只存本机（Keystore 加密），直连云莓服务器，本应用不中转、不上传。
 *
 * 结构说明（整页重写版）：状态与业务逻辑全部收敛在根 composable，
 * 主页面 / 数据详情页是两个无状态的内容段，由 [PageStepHost] 统一转场；
 * 不再使用内层 Scaffold 与嵌套交叉淡入，学校选择对话框提到步骤宿主之外，
 * 保证同一时刻只有一段内容在组合树里，互不叠放。
 */
private enum class UnlockStep { Main, Data, Register, Reset }

@Composable
fun CampusUnlockScreen(
    showSnackbar: (String) -> Unit,
    autoUnlockSeq: Int = 0,
    /** 本次直达请求处理完（已下发开门或确认开不了）后回传序号，上层据此放行归零。 */
    onUnlockConsumed: (Int) -> Unit = {},
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { CampusStore.getInstance(context) }
    val unlocker = remember { BleUnlocker(context) }
    val unlockState by unlocker.state.collectAsState()

    // ---- 本机缓存：离线开门的数据源 ----
    var saved by remember { mutableStateOf(store.load()) }
    var locks by remember { mutableStateOf(saved?.locks.orEmpty()) }
    var defaultLabel by remember { mutableStateOf(saved?.defaultLabel.orEmpty()) }
    var lastSyncAt by remember { mutableStateOf(saved?.updatedAt ?: 0L) }
    var offline by remember { mutableStateOf(false) }
    var client by remember { mutableStateOf<YunmeiClient?>(null) }

    // ---- 登录表单 / 同步状态 ----
    var account by remember { mutableStateOf(saved?.account ?: store.lastAccount()) }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    // 静默同步的在途标记（与 UI 的 busy 分开：syncNow 需要在同一帧内同步置位）
    var syncing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var schoolPicker by remember { mutableStateOf<List<YmSchool>?>(null) }
    var showLogoutConfirm by remember { mutableStateOf(false) }

    // ---- 注册 / 找回密码 ----
    // 提示卡片：注册或登录成功但账号还没有宿舍门锁时，说明该找谁绑定（不是错误，用普通提示语气）
    var authNotice by remember { mutableStateOf<String?>(null) }
    // 短信验证码倒计时（秒）。放在根 composable，切到注册页/找回页不会重置
    var smsLeft by remember { mutableIntStateOf(0) }
    // 说明半屏：原理 / 隐私 / 免责都收在这里，页面本体不再堆长段小字
    var showUnlockInfo by remember { mutableStateOf(false) }
    LaunchedEffect(smsLeft) {
        if (smsLeft > 0) {
            delay(1_000)
            smsLeft -= 1
        }
    }

    // ---- 开关（可选生物识别 + 开门后自动退出） ----
    var gateEnabled by remember { mutableStateOf(store.gateEnabled) }
    var autoExit by remember { mutableStateOf(store.autoExitOnUnlock) }
    var lastGateAt by remember { mutableStateOf(0L) }

    // ---- 页内步骤：主页 ↔ 数据详情 ----
    var step by remember { mutableStateOf(UnlockStep.Main) }

    var pendingUnlock by remember { mutableStateOf<YmLock?>(null) }
    var pendingGate by remember { mutableStateOf<YmLock?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        if (grants.values.all { it }) {
            pendingUnlock?.let { unlocker.unlock(it) }
        } else {
            showSnackbar("需要蓝牙权限才能开门")
        }
        pendingUnlock = null
    }
    val bluetoothLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        pendingUnlock?.let { lock ->
            val adapter = unlocker.bluetoothAdapter()
            if (adapter?.isEnabled == true) unlocker.unlock(lock)
            else showSnackbar("蓝牙未开启")
        }
        pendingUnlock = null
    }

    /** 蓝牙权限 / 开关就绪后真正下发开门指令。 */
    fun continueUnlock(lock: YmLock) {
        val needed = if (android.os.Build.VERSION.SDK_INT >= 31) {
            listOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN)
        } else {
            listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        val missing = needed.filter {
            androidx.core.content.ContextCompat.checkSelfPermission(context, it) !=
                android.content.pm.PackageManager.PERMISSION_GRANTED
        }
        if (missing.isNotEmpty()) {
            pendingUnlock = lock
            permissionLauncher.launch(missing.toTypedArray())
            return
        }
        val adapter = unlocker.bluetoothAdapter()
        if (adapter?.isEnabled != true) {
            pendingUnlock = lock
            bluetoothLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
            return
        }
        unlocker.unlock(lock)
    }

    // API 26/27：没有指纹对话框，用系统锁屏密码界面验证
    val legacyGateLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val lock = pendingGate
        pendingGate = null
        if (lock != null && result.resultCode == android.app.Activity.RESULT_OK) {
            lastGateAt = System.currentTimeMillis()
            continueUnlock(lock)
        } else if (lock != null) {
            showSnackbar("已取消验证")
        }
    }

    /** 开门入口：可选门闸 → 蓝牙检查 → 下发指令。 */
    fun requestUnlock(lock: YmLock) {
        val gateOpen = !gateEnabled || System.currentTimeMillis() - lastGateAt < GATE_GRACE_MS
        if (gateOpen) {
            continueUnlock(lock)
            return
        }
        // 本机没有任何验证方式：不启用门闸，也不把用户挡在门外
        if (BiometricGate.availability(context) == BiometricGate.Availability.NONE) {
            continueUnlock(lock)
            return
        }
        if (BiometricGate.needsLegacyPrompt(context)) {
            val intent = BiometricGate.legacyPromptIntent(context)
            if (intent == null) {
                continueUnlock(lock)
                return
            }
            pendingGate = lock
            legacyGateLauncher.launch(intent)
            return
        }
        val activity = context as? android.app.Activity ?: return
        scope.launch {
            val ok = BiometricGate.authenticate(activity, "开门验证", "验证指纹或面容后开启宿舍门锁")
            if (ok) {
                lastGateAt = System.currentTimeMillis()
                continueUnlock(lock)
            } else {
                showSnackbar("已取消验证")
            }
        }
    }

    /** 缓存写入 + 内存态同步（列表顺序：默认锁置顶）。 */
    fun applyLocks(
        fresh: List<YmLock>,
        userId: String?,
        token: String?,
        school: YmSchool?,
        schoolToken: String?,
    ) {
        val base = saved ?: return
        val newDefault = defaultLabel
            .takeIf { d -> d.isNotBlank() && fresh.any { it.label == d } }
            ?: fresh.firstOrNull()?.label.orEmpty()
        val updated = base.copy(
            userId = userId ?: base.userId,
            token = token ?: base.token,
            schoolNo = school?.schoolNo ?: base.schoolNo,
            schoolName = school?.name ?: base.schoolName,
            serverUrl = school?.serverUrl ?: base.serverUrl,
            schoolToken = schoolToken?.takeIf { it.isNotBlank() } ?: base.schoolToken,
            locks = fresh,
            defaultLabel = newDefault,
            updatedAt = System.currentTimeMillis(),
        )
        store.save(updated)
        saved = updated
        locks = fresh
        defaultLabel = newDefault
        lastSyncAt = updated.updatedAt
        offline = false
    }

    /**
     * 拉取门锁：token 复用优先，失效则密码 MD5 静默重登。
     * 网络失败会以 YunmeiNetworkException 抛出，由调用方保留缓存。
     */
    suspend fun fetchLocks(base: CampusSaved): Triple<List<YmLock>, YunmeiClient, Boolean> =
        withContext(Dispatchers.IO) {
            val reused = YunmeiClient.restore(base) { u, f, h -> httpPost(u, f, h) }
            val viaToken = runCatching { reused.getLocks() }
            val tokenFailure = viaToken.exceptionOrNull()
            // 页面被销毁导致的取消必须原样抛出，不能当成失败去清凭据
            if (tokenFailure is CancellationException) throw tokenFailure
            // 断网时不必再试密码登录：直接按离线处理
            if (tokenFailure != null && CampusSyncPolicy.classify(tokenFailure) == CampusFailure.NETWORK) {
                throw tokenFailure
            }
            val tokenLocks = viaToken.getOrNull()
            if (tokenLocks != null && !CampusSyncPolicy.suspectTokenFailure(base.locks.size, tokenLocks.size)) {
                return@withContext Triple(tokenLocks, reused, false)
            }
            // token 失效 / 返回可疑空列表 → 用本机密码 MD5 静默重登
            val (fresh, schools) = YunmeiClient.login(
                base.account, base.passwordMd5, { u, f, h -> httpPost(u, f, h) }, passwordAlreadyMd5 = true,
            )
            val school = schools.firstOrNull { it.schoolNo == base.schoolNo } ?: schools.firstOrNull()
                ?: throw YunmeiAuthException("账号未绑定学校")
            fresh.selectSchool(school)
            Triple(fresh.getLocks(), fresh, true)
        }

    /** 后台静默同步（「同步门锁」按钮用它；进页面不自动同步）。 */
    fun syncNow() {
        val base = saved ?: return
        if (syncing) return
        syncing = true
        busy = true
        scope.launch {
            error = null
            try {
                val (fresh, freshClient, relogged) = fetchLocks(base)
                client = freshClient
                applyLocks(
                    fresh = fresh,
                    userId = freshClient.session?.userId,
                    token = freshClient.session?.token,
                    school = freshClient.school,
                    schoolToken = freshClient.schoolToken,
                )
                if (relogged) showSnackbar("登录态已续期")
            } catch (t: CancellationException) {
                // 用户离开页面：保留一切，不下任何结论
                throw t
            } catch (t: Throwable) {
                when (CampusSyncPolicy.classify(t)) {
                    CampusFailure.NETWORK -> {
                        offline = true
                        if (locks.isEmpty()) error = "网络不可用，且本机还没有门锁缓存，请联网后重试"
                    }
                    else -> {
                        // 鉴权彻底失效（密码也不对）：清凭据回登录表单，但保留账号预填
                        store.clearCredentials()
                        saved = null
                        locks = emptyList()
                        account = base.account
                        error = t.message ?: "登录已失效，请重新登录"
                    }
                }
            }
            syncing = false
            busy = false
        }
    }

    /** 登录成功：写缓存并把第一把锁设为默认门锁。 */
    suspend fun persistLogin(fresh: YunmeiClient, school: YmSchool) {
        val fetched = withContext(Dispatchers.IO) {
            fresh.selectSchool(school)
            fresh.getLocks()
        }
        val session = fresh.session
        val newSaved = CampusSaved(
            account = account.trim().ifBlank { session?.account.orEmpty() },
            passwordMd5 = session?.passwordMd5.orEmpty(),
            userId = session?.userId.orEmpty(),
            token = session?.token.orEmpty(),
            schoolNo = school.schoolNo,
            schoolName = school.name,
            serverUrl = school.serverUrl,
            schoolToken = fresh.schoolToken.ifBlank { school.token },
            locks = fetched,
            defaultLabel = fetched.firstOrNull()?.label.orEmpty(),
            updatedAt = System.currentTimeMillis(),
        )
        store.save(newSaved)
        saved = newSaved
        locks = fetched
        defaultLabel = newSaved.defaultLabel
        lastSyncAt = newSaved.updatedAt
        offline = false
    }

    /**
     * 登录并落地门锁。注册 / 找回密码成功后也复用同一条链路，[justRegistered] 只影响文案。
     *
     * 登录成功但账号没有学校时**不清空密码**：新注册账号要等宿管/寝室长加入宿舍名单，
     * 用户回来点一次「登录」即可，不必重新输入。
     */
    suspend fun loginCore(user: String, pwd: String, justRegistered: Boolean) {
        busy = true
        error = null
        authNotice = null
        try {
            val (fresh, schools) = withContext(Dispatchers.IO) {
                YunmeiClient.login(user, pwd, { u, f, h -> httpPost(u, f, h) })
            }
            client = fresh
            when {
                schools.isEmpty() -> {
                    authNotice = if (justRegistered) {
                        "账号已创建，还没有宿舍门锁。请让宿管把你加入宿舍名单后再登录。"
                    } else {
                        "账号还没有宿舍门锁。请让宿管把你加入宿舍名单后再同步。"
                    }
                }
                schools.size == 1 -> {
                    persistLogin(fresh, schools.first())
                    password = ""
                    showSnackbar(if (justRegistered) "注册成功，门锁已同步" else "登录成功")
                }
                else -> {
                    // 先保留密码：选择框取消时无需重新输入
                    schoolPicker = schools
                }
            }
        } catch (t: CancellationException) {
            throw t
        } catch (t: Throwable) {
            error = if (justRegistered) {
                "注册成功，但自动登录失败：${t.message ?: "未知错误"}，请手动登录"
            } else {
                t.message ?: "登录失败"
            }
        }
        busy = false
    }

    /** 首次登录（无缓存时的手动登录）。 */
    fun doLogin() {
        val user = account.trim()
        val pwd = password
        scope.launch { loginCore(user, pwd, justRegistered = false) }
    }

    /** 注册：成功后自动用同一密码登录，直接走现有的门锁同步链路。 */
    fun doRegister(tel: String, realName: String, pwd: String, code: String) {
        scope.launch {
            busy = true
            error = null
            authNotice = null
            try {
                val msg = withContext(Dispatchers.IO) {
                    YunmeiAuth.register(tel, realName, code, pwd, { u, f, h -> httpPost(u, f, h) })
                }
                account = tel
                password = pwd
                step = UnlockStep.Main
                showSnackbar(msg.ifBlank { "注册成功" })
                loginCore(tel, pwd, justRegistered = true)
            } catch (t: CancellationException) {
                throw t
            } catch (t: Throwable) {
                error = t.message ?: "注册失败"
            } finally {
                busy = false
            }
        }
    }

    /** 找回密码：重设成功后同样自动登录，避免用户再输一次新密码。 */
    fun doResetPassword(tel: String, code: String, newPwd: String) {
        scope.launch {
            busy = true
            error = null
            authNotice = null
            try {
                val msg = withContext(Dispatchers.IO) {
                    YunmeiAuth.resetPassword(tel, code, newPwd, { u, f, h -> httpPost(u, f, h) })
                }
                account = tel
                password = newPwd
                step = UnlockStep.Main
                showSnackbar(msg.ifBlank { "密码已重置" })
                loginCore(tel, newPwd, justRegistered = false)
            } catch (t: CancellationException) {
                throw t
            } catch (t: Throwable) {
                error = t.message ?: "密码重置失败"
            } finally {
                busy = false
            }
        }
    }

    /** 发短信验证码：成功后开始 60 秒倒计时；失败原样展示服务端 msg。 */
    fun sendCode(tel: String) {
        val invalid = YunmeiAuth.phoneError(tel)
        if (invalid != null) {
            showSnackbar(invalid)
            return
        }
        if (smsLeft > 0) return
        scope.launch {
            try {
                val msg = withContext(Dispatchers.IO) {
                    YunmeiAuth.sendCode(tel, { u, f, h -> httpPost(u, f, h) })
                }
                smsLeft = 60
                showSnackbar(msg.ifBlank { "验证码已发送" })
            } catch (t: CancellationException) {
                throw t
            } catch (t: Throwable) {
                showSnackbar(t.message ?: "验证码发送失败")
            }
        }
    }

    fun pickSchool(school: YmSchool) {
        val fresh = client ?: return
        scope.launch {
            busy = true
            try {
                persistLogin(fresh, school)
            } catch (t: CancellationException) {
                throw t
            } catch (t: Throwable) {
                error = t.message ?: "门锁获取失败"
            }
            busy = false
        }
    }

    /** 清凭据退出登录（有缓存的「退出登录」与无缓存的「重新登录」共用）。 */
    fun signOut(relogin: Boolean) {
        store.clearCredentials()
        saved = null
        locks = emptyList()
        offline = false
        lastSyncAt = 0L
        error = null
        authNotice = null
        password = ""
        if (relogin) account = store.lastAccount()
    }

    /**
     * 长按应用图标「快速开锁」：用默认门锁开门。
     * 若本机还没有门锁缓存（升级后首次使用），先等这次静默同步拿到列表再补开。
     * 每个序号只处理一次，处理完立刻回传消费：否则切页返回重组后会拿旧序号再开一次。
     */
    var handledUnlockSeq by remember { mutableStateOf(-1) }
    LaunchedEffect(autoUnlockSeq, locks.isNotEmpty(), syncing) {
        if (autoUnlockSeq <= 0 || handledUnlockSeq == autoUnlockSeq) return@LaunchedEffect
        val target = saved?.defaultLock
        if (target != null && locks.isNotEmpty()) {
            handledUnlockSeq = autoUnlockSeq
            step = UnlockStep.Main  // 快捷方式进来必须能看到开门过程
            requestUnlock(target)
            onUnlockConsumed(autoUnlockSeq)
        } else if (!syncing) {
            // 同步已结束仍没有门锁：确实开不了，提示一次
            handledUnlockSeq = autoUnlockSeq
            if (saved != null) showSnackbar("尚未同步到门锁，请先登录并同步")
            onUnlockConsumed(autoUnlockSeq)
        }
    }

    // 开门成功后自动退出（可选，默认关）
    LaunchedEffect(unlockState.done) {
        if (unlockState.done && autoExit) {
            delay(3000)
            (context as? android.app.Activity)?.finish()
        }
    }

    // ---- 页面内容段：主页与数据详情，同一时刻只有一段在组合树里 ----

    PageStepHost(
        step = step,
        depth = { if (it == UnlockStep.Main) 0 else 1 },
        label = "unlockStep",
        onBack = { step = UnlockStep.Main },
    ) { current ->
        when (current) {
            UnlockStep.Main -> UnlockPageSurface() {
                // 页头：返回 + 标题 + 说明（数据详情放在已登录的状态行里）
                CampusTopBar(
                    title = "宿舍开门",
                    onBack = onBack,
                    actions = {
                        IconButton(onClick = { showUnlockInfo = true }) {
                            Icon(SketchInfo, contentDescription = "说明")
                        }
                    },
                )

                if (locks.isEmpty()) {
                    UnlockEmptySection(
                        saved = saved,
                        busy = busy,
                        error = error,
                        notice = authNotice,
                        account = account,
                        onAccountChange = { account = it; error = null },
                        password = password,
                        onPasswordChange = { password = it },
                        onLogin = { doLogin() },
                        onRetrySync = { syncNow() },
                        onRelogin = { signOut(relogin = true) },
                        onRegister = { error = null; authNotice = null; step = UnlockStep.Register },
                        onForgot = { error = null; authNotice = null; step = UnlockStep.Reset },
                    )
                } else {
                    Spacer(Modifier.height(2.dp))

                    // 学校 + 同步状态 + 图标动作（刷新 / 数据详情 / 退出）
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                saved?.schoolName.orEmpty(),
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                            )
                            Text(
                                if (offline) "离线 · ${syncTimeText(lastSyncAt)}"
                                else syncTimeText(lastSyncAt),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (offline) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        // 同步中刷新图标持续旋转（比换成一个转圈更连贯）
                        val spin = remember { Animatable(0f) }
                        LaunchedEffect(busy) {
                            if (busy && AppMotion.enabled) {
                                while (true) {
                                    spin.snapTo(0f)
                                    spin.animateTo(360f, tween(900, easing = LinearEasing))
                                }
                            } else {
                                spin.snapTo(0f)
                            }
                        }
                        IconButton(onClick = { syncNow() }, enabled = !busy) {
                            Icon(
                                SketchRefresh,
                                contentDescription = if (busy) "同步中" else "同步门锁",
                                modifier = Modifier.graphicsLayer { rotationZ = spin.value },
                            )
                        }
                        IconButton(onClick = { step = UnlockStep.Data }) {
                            Icon(SketchList, contentDescription = "数据详情")
                        }
                        IconButton(onClick = { showLogoutConfirm = true }) {
                            Icon(SketchLogout, contentDescription = "退出登录")
                        }
                    }

                    AnimatedVisibility(
                        visible = error != null,
                        enter = fadeIn(AppMotion.effectsFast()) + expandVertically(AppMotion.spatialFast()),
                        exit = fadeOut(AppMotion.effectsFast()) + shrinkVertically(AppMotion.spatialFast()),
                    ) {
                        error?.let {
                            Text(
                                it,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(bottom = 6.dp),
                            )
                        }
                    }

                    // 开门进行时：一行进度（转圈 + 文案），不再占一整条进度条
                    val st = unlockState
                    if (st.phase.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(vertical = 4.dp),
                        ) {
                            if (st.running) {
                                CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(
                                st.phase,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (st.failed) MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.primary,
                            )
                        }
                    }

                    // 首次开锁学习提示：一条可点的短标签，学习完成后自动消失
                    val pendingLearn = remember(locks, st.done, saved?.updatedAt) {
                        locks.any { store.learnedMac(it.label).isBlank() }
                    }
                    AnimatedVisibility(
                        visible = pendingLearn,
                        enter = fadeIn(AppMotion.effects()) + expandVertically(AppMotion.spatial()),
                        exit = fadeOut(AppMotion.effectsFast()) + shrinkVertically(AppMotion.spatialFast()),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(999.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f),
                            modifier = Modifier
                                .padding(vertical = 4.dp)
                                .clickable { showUnlockInfo = true },
                        ) {
                            Row(
                                Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    SketchInfo,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(15.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "首次开锁需扫描 · 查看说明",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }
                        }
                    }

                    // 门锁列表（默认门锁置顶，点按即开门）
                    saved?.orderedLocks.orEmpty().forEachIndexed { index, lock ->
                        StaggerIn(index) {
                            UnlockLockTile(
                                lock = lock,
                                isDefault = lock.label == defaultLabel,
                                enabled = !st.running,
                                onUnlock = { requestUnlock(lock) },
                                onSetDefault = {
                                    Haptics.click(context)
                                    defaultLabel = lock.label
                                    store.setDefaultLock(lock.label)
                                    showSnackbar("已设为默认门锁")
                                },
                            )
                        }
                    }

                    Spacer(Modifier.height(6.dp))
                    UnlockSwitchRow(
                        icon = SketchFace,
                        title = "开门前验证指纹/面容",
                        checked = gateEnabled,
                        onCheckedChange = { want ->
                            if (want && !BiometricGate.canAuthenticate(context)) {
                                showSnackbar("本机未设置指纹/面容或锁屏密码，无法开启")
                            } else {
                                gateEnabled = want
                                store.gateEnabled = want
                                if (!want) lastGateAt = 0L
                            }
                        },
                    )
                    UnlockSwitchRow(
                        icon = SketchArrowForward,
                        title = "开门后自动退出",
                        checked = autoExit,
                        onCheckedChange = { want ->
                            autoExit = want
                            store.autoExitOnUnlock = want
                        },
                    )
                    Spacer(Modifier.height(16.dp))
                }
            }

            UnlockStep.Register -> {
                androidx.activity.compose.BackHandler { step = UnlockStep.Main }
                UnlockPageSurface() {
                    CampusRegisterContent(
                        initialPhone = account,
                        busy = busy,
                        error = error,
                        smsLeft = smsLeft,
                        onBack = { step = UnlockStep.Main; error = null },
                        onSendCode = { sendCode(it) },
                        onSubmit = { tel, name, pwd, code -> doRegister(tel, name, pwd, code) },
                    )
                }
            }

            UnlockStep.Reset -> {
                androidx.activity.compose.BackHandler { step = UnlockStep.Main }
                UnlockPageSurface() {
                    CampusResetContent(
                        initialPhone = account,
                        busy = busy,
                        error = error,
                        smsLeft = smsLeft,
                        onBack = { step = UnlockStep.Main; error = null },
                        onSendCode = { sendCode(it) },
                        onSubmit = { tel, code, pwd -> doResetPassword(tel, code, pwd) },
                    )
                }
            }

            UnlockStep.Data -> {
                // 系统返回键：详情页先退回主页，再由上层退回校园首页
                androidx.activity.compose.BackHandler { step = UnlockStep.Main }
                UnlockPageSurface() {
                    UnlockDataSection(
                        onBack = { step = UnlockStep.Main },
                        onShowInfo = { showUnlockInfo = true },
                        account = client?.session?.account ?: account,
                        session = client?.session ?: saved?.let { s ->
                            YmSession(s.account, "", s.passwordMd5, s.userId).also { it.token = s.token }
                        },
                        school = client?.school ?: saved?.let {
                            YmSchool(it.schoolNo, it.schoolName, it.serverUrl, it.schoolToken)
                        },
                        schoolToken = client?.schoolToken ?: saved?.schoolToken.orEmpty(),
                        locks = locks,
                        learnedMac = { store.learnedMac(it.label) },
                    )
                }
            }
        }
    }

    // ---- 多学校选择（手动登录时才会出现）：放在步骤宿主之外，转场不参与、不重建 ----
    schoolPicker?.let { schools ->
        StickerDialog(
            onDismissRequest = { schoolPicker = null; busy = false },
            title = "选择学校",
            confirmText = "关闭",
            dismissText = null,
            onConfirm = { schoolPicker = null; busy = false },
            content = {
                Text(
                    "该账号绑定了多个学校，请选择本次要进入的学校：",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp),
                )
                schools.forEach { school ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                schoolPicker = null
                                pickSchool(school)
                            }
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                    ) {
                        Icon(
                            SketchChevronRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            school.name,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                }
            },
        )
    }

    if (showLogoutConfirm) {
        StickerDialog(
            onDismissRequest = { showLogoutConfirm = false },
            title = "退出登录",
            text = "将清除本机保存的云莓账号凭据与门锁缓存，下次开门需要重新登录并同步。",
            confirmText = "退出登录",
            danger = true,
            onConfirm = {
                showLogoutConfirm = false
                signOut(relogin = true)
            },
        )
    }

    if (showUnlockInfo) {
        CampusInfoSheet(
            title = "关于宿舍开门",
            blocks = UNLOCK_INFO_BLOCKS,
            onDismiss = { showUnlockInfo = false },
        )
    }
}

/** 宿舍开门的说明内容：从页面本体移出的原理 / 隐私 / 免责，集中在这里完整保留。 */
private val UNLOCK_INFO_BLOCKS = listOf(
    CampusInfoBlock(
        "日常开门不联网",
        "登录一次后，账号、密码与门锁密钥经 Android Keystore AES-256/GCM 加密只存本机；" +
            "之后每次开门都在本机通过蓝牙完成，不再连接服务器。",
    ),
    CampusInfoBlock(
        "首次开锁为什么慢",
        "每把门锁第一次开门会先扫描并记住它的 MAC 地址，所以会慢一些；" +
            "学习完成后再次开锁直接连接，速度更快。每个门锁只需学习一次。",
    ),
    CampusInfoBlock(
        "指纹 / 面容验证",
        "开启后每次开门先验证，验证通过 60 秒内可连续开门；关闭则点按直接开。",
    ),
    CampusInfoBlock(
        "快速开锁与自动退出",
        "长按桌面应用图标「快速开锁」会用默认门锁直接开门；" +
            "开启「开门后自动退出」后，开门成功 3 秒关闭应用，适合从快捷方式进来即走。",
    ),
    CampusInfoBlock(
        "接口说明",
        "门锁数据来自云莓服务器接口，由第三方逆向所得，可能随官方客户端更新失效。" +
            "本应用与云莓智能官方无关联，使用产生的任何后果由使用者自行承担。",
    ),
)

/** 验证通过后的免重复验证窗口。 */
private const val GATE_GRACE_MS = 60_000L

/** 「上次同步 x 分钟前」文案。 */
private fun syncTimeText(at: Long): String {
    if (at <= 0L) return "尚未同步"
    val minutes = (System.currentTimeMillis() - at) / 60_000L
    return when {
        minutes < 1 -> "刚刚同步"
        minutes < 60 -> "${minutes} 分钟前同步"
        minutes < 60 * 24 -> "${minutes / 60} 小时前同步"
        else -> "${minutes / (60 * 24)} 天前同步"
    }
}
