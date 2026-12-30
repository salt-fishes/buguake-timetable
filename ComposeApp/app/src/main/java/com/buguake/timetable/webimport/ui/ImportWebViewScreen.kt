package com.buguake.timetable.webimport.ui

import com.buguake.timetable.ui.SystemPrompt
import com.buguake.timetable.ui.theme.*

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.buguake.timetable.BuildConfig
import com.buguake.timetable.data.AppRefresh
import com.buguake.timetable.data.ScheduleRepository
import com.buguake.timetable.data.SettingsRepository
import com.buguake.timetable.ui.theme.AppMotion
import com.buguake.timetable.ui.timetable.TimetableInfo
import com.buguake.timetable.webimport.AdapterData
import com.buguake.timetable.webimport.SchoolData
import com.buguake.timetable.webimport.WebImportResult
import com.buguake.timetable.webimport.bridge.JS_BRIDGE_INIT
import com.buguake.timetable.webimport.bridge.WebBridgeHandler
import com.buguake.timetable.webimport.bridge.WebDialogHost
import com.buguake.timetable.webimport.bridge.wrapAdapterScript
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 桥弹窗的 UI 状态（Host 渲染，Handler 回调驱动）。 */
private sealed interface BridgeDialog {
    data class Alert(
        val title: String,
        val content: String,
        val confirmText: String,
        val onResult: (Boolean) -> Unit,
    ) : BridgeDialog

    data class Prompt(
        val title: String,
        val tip: String,
        val defaultText: String,
        val validatorJs: String?,
        val onCancel: () -> Unit,
        val onSubmit: (input: String, onValidationError: (String) -> Unit, onSuccess: () -> Unit) -> Unit,
    ) : BridgeDialog

    data class SingleSelection(
        val title: String,
        val items: List<String>,
        val defaultSelectedIndex: Int,
        val onResult: (Int?) -> Unit,
    ) : BridgeDialog
}

/**
 * 教务网页导入屏：内嵌浏览器登录教务 → 执行适配器脚本解析导入数据 →
 * 解析成功后选择保存到新课表或覆盖已有课表。
 *
 * 账号密码只在 WebView 会话内；「清除登录」一键清 Cookie。
 * 脚本执行期间不写数据库，目标课表在导入成功后再选择。
 */
@SuppressLint("SetJavaScriptEnabled")
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ImportWebViewScreen(
    school: SchoolData,
    adapter: AdapterData,
    jsContent: String,
    timetables: List<TimetableInfo>,
    defaultStartMillis: Long,
    defaultTotalWeeks: Int,
    /** 「新建课表 → 从教务网站导入」传入的预填名称，不预先创建空课表。 */
    suggestedTimetableName: String? = null,
    onFinished: () -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settingsRepo = remember { SettingsRepository.getInstance(context) }
    val scheduleRepo = remember { ScheduleRepository.getInstance(context) }

    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var progress by remember { mutableStateOf(0) }
    var dialog by remember { mutableStateOf<BridgeDialog?>(null) }
    // 脚本执行完成后待保存的导入结果
    var pendingResult by remember { mutableStateOf<WebImportResult?>(null) }
    var injecting by remember { mutableStateOf(false) }
    var savingImport by remember { mutableStateOf(false) }
    var saveError by remember { mutableStateOf<String?>(null) }
    val activeTimetableId by settingsRepo.activeTimetableIdFlow.collectAsState()
    // 桌面模式：教务/CAS 页面按 PC 设计，手机 UA 常被拒或排版错乱；默认开启
    var desktopMode by remember { mutableStateOf(true) }
    // 无默认入口时直接进入编辑态，避免出现"看似空白、不知从何下手"的页面（对齐拾光 WebViewScreen）
    var currentUrl by remember { mutableStateOf(adapter.importUrl) }
    var urlInput by remember { mutableStateOf(adapter.importUrl) }
    var isEditingUrl by remember { mutableStateOf(adapter.importUrl.isBlank()) }
    var pageTitle by remember { mutableStateOf("") }
    // 原始 UA（切回手机模式用）；JwxtWebView 建好 WebView 后回填
    var defaultUserAgent by remember { mutableStateOf<String?>(null) }
    // 安全证书错误待确认（对齐拾光 ShowSslWarning）
    var sslWarning by remember { mutableStateOf<SslWarningState?>(null) }

    fun resolveSslWarning(proceed: Boolean) {
        val pending = sslWarning ?: return
        sslWarning = null
        if (proceed) pending.onProceed() else pending.onCancel()
    }
    DisposableEffect(Unit) {
        onDispose {
            // 页面退出时仍有未处理的证书错误：取消加载避免 WebView/SslErrorHandler 悬挂
            sslWarning?.onCancel?.invoke()
        }
    }

    val keyboard = LocalSoftwareKeyboardController.current
    val urlFocus = remember { FocusRequester() }
    LaunchedEffect(isEditingUrl) {
        if (isEditingUrl) {
            runCatching { urlFocus.requestFocus() }
            keyboard?.show()
        }
    }
    // 脚本执行兜底：30 秒没有回调就恢复按钮并提示，避免一直卡在“正在执行…”
    LaunchedEffect(injecting) {
        if (injecting) {
            kotlinx.coroutines.delay(30_000)
            if (injecting && pendingResult == null) {
                injecting = false
                SystemPrompt.toast(context, "未收到导入结果，请确认已登录并进入课表页面后重试")
            }
        }
    }

    fun evaluateJs(script: String, callback: ((String?) -> Unit)?) {
        webViewRef?.evaluateJavascript(script, callback)
    }

    val handler = remember {
        WebBridgeHandler(
            scope = scope,
            dialogHost = object : WebDialogHost {
                override fun showAlert(title: String, content: String, confirmText: String, onResult: (Boolean) -> Unit) {
                    dialog = BridgeDialog.Alert(title, content, confirmText, onResult)
                }

                override fun showPrompt(
                    title: String,
                    tip: String,
                    defaultText: String,
                    validatorJsFunction: String?,
                    onCancel: () -> Unit,
                    onSubmit: (input: String, onValidationError: (String) -> Unit, onSuccess: () -> Unit) -> Unit,
                ) {
                    dialog = BridgeDialog.Prompt(title, tip, defaultText, validatorJsFunction, onCancel, onSubmit)
                }

                override fun showSingleSelection(
                    title: String,
                    items: List<String>,
                    defaultSelectedIndex: Int,
                    onResult: (Int?) -> Unit,
                ) {
                    dialog = BridgeDialog.SingleSelection(title, items, defaultSelectedIndex, onResult)
                }
            },
            showToast = { msg -> SystemPrompt.toast(context, msg) },
            evaluateJs = ::evaluateJs,
            onImportReady = { result ->
                dialog = null
                saveError = null
                injecting = false
                savingImport = false
                pendingResult = result
            },
        )
    }

    // 拾光桥对象：适配器脚本 → Native。JS 接口运行在 WebView 后台线程，
    // 所有消息统一切到主线程处理，避免在后台线程改 Compose 状态导致闪退。
    val shiguangBridge = remember {
        object {
            @JavascriptInterface
            fun postMessage(msg: String?) {
                msg ?: return
                scope.launch(Dispatchers.Main) {
                    handler.onMessageReceived(msg)
                }
            }
        }
    }

    // 系统返回 / 顶栏返回统一行为：先退出地址栏编辑 → WebView 可后退则退页面 → 退出导入
    fun handleBack() {
        if (isEditingUrl) {
            isEditingUrl = false
            keyboard?.hide()
        } else {
            val wv = webViewRef
            if (wv != null && wv.canGoBack()) wv.goBack() else onBack()
        }
    }
    BackHandler(enabled = pendingResult == null) { handleBack() }
    var showClearLoginConfirm by remember { mutableStateOf(false) }

    fun goToUrl(raw: String) {
        val t = raw.trim()
        if (t.isEmpty()) return
        val url = if (t.startsWith("http://") || t.startsWith("https://")) t else "https://$t"
        keyboard?.hide()
        currentUrl = url
        isEditingUrl = false
        webViewRef?.loadUrl(url)
    }

    fun injectAdapter() {
        val wv = webViewRef
        if (wv == null || currentUrl.isBlank() || currentUrl == "about:blank") {
            // 还没进任何教务页面就注入，脚本找不到页面元素会静默失败——先把原因说清楚
            SystemPrompt.toast(context, "请先在上方地址栏打开本校教务系统并登录，再执行导入")
            if (!isEditingUrl) {
                urlInput = currentUrl
                isEditingUrl = true
            }
            return
        }
        handler.resetSessionState()
        pendingResult = null
        saveError = null
        injecting = true
        evaluateJs(wrapAdapterScript(jsContent), null)
        SystemPrompt.toast(context, "已注入适配器脚本，正在执行…")
    }

    fun saveToNewTimetable(name: String) {
        val result = pendingResult ?: return
        if (savingImport) return
        savingImport = true
        saveError = null
        scope.launch {
            val outcome = runCatching {
                withContext(Dispatchers.IO) {
                    scheduleRepo.createTimetableFromImport(
                        name = name.trim().ifBlank { "导入课表" },
                        defaultStartMillis = defaultStartMillis,
                        defaultTotalWeeks = defaultTotalWeeks,
                        data = result.timetable,
                    )
                }
            }
            outcome.onSuccess { id ->
                savingImport = false
                pendingResult = null
                settingsRepo.setActiveTimetable(id)
                AppRefresh.onDataChanged(context)
                SystemPrompt.toast(context, "导入成功，已保存到《${name.trim().ifBlank { "导入课表" }}》")
                onFinished()
            }.onFailure { e ->
                savingImport = false
                saveError = "保存失败：${e.message ?: "未知错误"}"
            }
        }
    }

    fun saveToExistingTimetable(id: Long) {
        val result = pendingResult ?: return
        if (savingImport) return
        savingImport = true
        saveError = null
        val targetName = timetables.firstOrNull { it.timetable.id == id }?.timetable?.name ?: "已选课表"
        scope.launch {
            val outcome = runCatching {
                withContext(Dispatchers.IO) {
                    scheduleRepo.applyImportedTimetable(id, result.timetable)
                }
            }
            outcome.onSuccess {
                savingImport = false
                pendingResult = null
                settingsRepo.setActiveTimetable(id)
                AppRefresh.onDataChanged(context)
                SystemPrompt.toast(context, "导入成功，已覆盖《$targetName》")
                onFinished()
            }.onFailure { e ->
                savingImport = false
                saveError = "保存失败：${e.message ?: "未知错误"}"
            }
        }
    }

    Column(
        // 边到边下窗口不再为软键盘缩放（API 30+），键盘高度改由 imePadding 让位
        modifier = Modifier
            .imePadding()
            .fillMaxSize()
            .background(pageSurfaceColor()),
    ) {
        if (isEditingUrl) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 4.dp, end = 8.dp, top = 6.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = {
                    isEditingUrl = false
                    keyboard?.hide()
                }) {
                    Icon(SketchArrowBack, contentDescription = "取消输入网址")
                }
                StickerTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    placeholder = "输入教务系统网址，如 https://xxx.edu.cn",
                    textStyle = MaterialTheme.typography.bodyMedium,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { goToUrl(urlInput) }),
                    modifier = Modifier.weight(1f).focusRequester(urlFocus),
                )
                IconButton(
                    onClick = { goToUrl(urlInput) },
                    enabled = urlInput.trim().isNotBlank() && urlInput.trim() != "https://",
                ) {
                    Icon(SketchArrowForward, contentDescription = "打开网址")
                }
            }
        } else {
            PageTopBar(
                title = pageTitle.ifBlank { adapter.name.ifBlank { school.name } },
                onBack = { handleBack() },
                statusBarPadding = true,
                actions = {
                    // 有默认入口的适配器也要能改网址：教务域名随时可能变更
                    IconButton(onClick = {
                        urlInput = currentUrl.takeIf { it.isNotBlank() && it != "about:blank" } ?: urlInput
                        isEditingUrl = true
                    }) {
                        Icon(SketchEdit, contentDescription = "输入网址")
                    }
                    // 桌面/手机模式切换：切 UA + 重载（Cookie 会话保留）
                    TextButton(onClick = {
                        desktopMode = !desktopMode
                        webViewRef?.let { wv ->
                            applyDesktopMode(wv, desktopMode, defaultUserAgent)
                            wv.reload()
                        }
                    }) {
                        androidx.compose.animation.AnimatedContent(
                            targetState = desktopMode,
                            transitionSpec = {
                                androidx.compose.animation.fadeIn(AppMotion.effectsFast())
                                    .togetherWith(androidx.compose.animation.fadeOut(AppMotion.effectsFast()))
                            },
                            label = "uaToggle",
                        ) { desktop ->
                            Text(
                                if (desktop) "桌面" else "手机",
                                style = MaterialTheme.typography.labelLarge,
                            )
                        }
                    }
                },
            )
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = progress < 100,
            enter = androidx.compose.animation.expandVertically(AppMotion.spatial()) +
                androidx.compose.animation.fadeIn(AppMotion.effects()),
            exit = androidx.compose.animation.shrinkVertically(AppMotion.spatialFast()) +
                androidx.compose.animation.fadeOut(AppMotion.effectsFast()),
        ) {
            val animatedProgress by androidx.compose.animation.core.animateFloatAsState(
                targetValue = progress / 100f,
                animationSpec = AppMotion.effects(),
                label = "webProgress",
            )
            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            JwxtWebView(
                bridgeName = "_shiguangNativeBridge",
                bridge = shiguangBridge,
                startUrl = adapter.importUrl.takeIf { it.isNotBlank() },
                desktopMode = desktopMode,
                onPageStarted = { view, url ->
                    // 正式包不打印页面地址：教务 URL 常带会话参数
                    if (BuildConfig.DEBUG) android.util.Log.i("WebImport", "页面加载: $url")
                    val real = url.takeIf { it.isNotBlank() && it != "about:blank" }
                    if (real != null) {
                        currentUrl = real
                        // 正在编辑时不覆盖用户输入，否则打字会被导航事件打断
                        if (!isEditingUrl) urlInput = real
                    }
                    // 每次导航都确保桥已挂载（脚本幂等）
                    view.evaluateJavascript(JS_BRIDGE_INIT, null)
                },
                onPageFinished = { view, _ ->
                    // 标题栏显示教务页自己的标题（选学期/课表页一眼可辨）
                    view.evaluateJavascript("document.title") { raw ->
                        val title = raw?.trim('"')?.replace("\\\"", "\"")?.trim().orEmpty()
                        if (title.isNotBlank() && title != "null") pageTitle = title
                    }
                },
                onHistoryChanged = { view, _ -> view.evaluateJavascript(JS_BRIDGE_INIT, null) },
                onProgress = { progress = it },
                onWebView = { webViewRef = it },
                onDefaultUserAgent = { defaultUserAgent = it },
                onSslError = { failingUrl, onProceed, onCancel ->
                    // 连续多次证书错误时先取消上一个，只保留当前待确认项
                    sslWarning?.onCancel?.invoke()
                    sslWarning = SslWarningState(failingUrl, onProceed, onCancel)
                },
                modifier = Modifier.fillMaxSize(),
            )
            // 没有默认入口且尚未输入网址时，WebView 是空白页：给出明确引导
            if (currentUrl.isBlank() || currentUrl == "about:blank") {
                Column(
                    Modifier
                        .fillMaxSize()
                        .background(pageSurfaceColor())
                        .padding(horizontal = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(
                        "输入本校教务系统网址并登录",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(12.dp))
                    StickerButton(
                        text = "输入网址",
                        onClick = { isEditingUrl = true },
                        icon = SketchEdit,
                    )
                }
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StickerButton(
                text = "清除登录",
                variant = StickerButtonVariant.Secondary,
                onClick = { showClearLoginConfirm = true },
                enabled = !injecting,
                modifier = Modifier.weight(1f),
            )
            StickerButton(
                text = if (injecting) "正在执行…" else "执行导入",
                onClick = { injectAdapter() },
                enabled = pendingResult == null && !injecting,
                modifier = Modifier.weight(2f),
            )
        }
    }

    // ---- 清除登录确认 ----
    if (showClearLoginConfirm) {
        StickerDialog(
            onDismissRequest = { showClearLoginConfirm = false },
            title = "清除教务登录",
            text = "将清除教务登录状态并刷新页面，需要重新登录。",
            confirmText = "清除登录",
            danger = true,
            onConfirm = {
                showClearLoginConfirm = false
                injecting = false
                CookieManager.getInstance().removeAllCookies(null)
                CookieManager.getInstance().flush()
                webViewRef?.reload()
                SystemPrompt.toast(context, "已清除登录会话")
            },
        )
    }

    // ---- 导入成功后：选择保存到新课表 / 已有课表 ----
    val result = pendingResult
    if (result != null) {
        SaveImportDialog(
            result = result,
            timetables = timetables,
            activeId = activeTimetableId,
            initialName = suggestedTimetableName?.takeIf { it.isNotBlank() } ?: "${school.name}课表",
            saving = savingImport,
            error = saveError,
            onSaveNew = { name -> saveToNewTimetable(name) },
            onOverwrite = { id -> saveToExistingTimetable(id) },
            onDismiss = {
                if (!savingImport) {
                    pendingResult = null
                    saveError = null
                    SystemPrompt.toast(context, "已放弃保存，可重新执行导入")
                }
            },
        )
    }

    // ---- 桥回调弹窗：统一使用应用贴纸风对话框（对齐拾光 WebDialogHost 的三种回调） ----
    // 顶层层级由 Compose Dialog 自身窗口保证，WebView 页面内容无法遮挡或伪装。
    val activeDialog = dialog
    val closeActiveDialog = { if (dialog === activeDialog) dialog = null }
    when (activeDialog) {
        is BridgeDialog.Alert -> BridgeAlertDialog(
            data = activeDialog,
            onClose = closeActiveDialog,
        )
        is BridgeDialog.Prompt -> BridgePromptDialog(
            data = activeDialog,
            onClose = closeActiveDialog,
        )
        is BridgeDialog.SingleSelection -> BridgeSingleSelectionDialog(
            data = activeDialog,
            onClose = closeActiveDialog,
        )
        null -> Unit
    }

    // ---- 安全证书错误：继续访问 / 取消（对齐拾光 SslWarningHost，贴纸风） ----
    sslWarning?.let { warning ->
        BridgeSslWarningDialog(
            url = warning.url,
            onProceed = { resolveSslWarning(true) },
            onCancel = { resolveSslWarning(false) },
        )
    }
}

/** 待处理的证书错误（回调来自 JwxtWebView 的 onReceivedSslError）。 */
private data class SslWarningState(
    val url: String,
    val onProceed: () -> Unit,
    val onCancel: () -> Unit,
)

/** 安全证书错误确认：继续访问放行本次加载，取消则中止。 */
@Composable
private fun BridgeSslWarningDialog(
    url: String,
    onProceed: () -> Unit,
    onCancel: () -> Unit,
) {
    val message = if (url.isBlank()) {
        "网站证书不安全或已过期，继续访问可能导致数据泄露。"
    } else {
        "网站证书不安全或已过期（$url），继续访问可能导致数据泄露。"
    }
    StickerDialog(
        onDismissRequest = onCancel,
        title = "安全警告",
        text = message,
        confirmText = "继续访问",
        dismissText = "取消",
        danger = true,
        onConfirm = onProceed,
        onDismiss = onCancel,
    )
}

/**
 * 导入成功后的保存目标选择弹窗：新建课表（可预填名称）/ 覆盖已有课表。
 * 用户确认后由父组件统一落库并返回课表页。
 */
@Composable
private fun SaveImportDialog(
    result: WebImportResult,
    timetables: List<TimetableInfo>,
    activeId: Long?,
    initialName: String,
    saving: Boolean,
    error: String?,
    onSaveNew: (String) -> Unit,
    onOverwrite: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    // 没解析到任何课程（未登录 / 页面不对）不显示“导入成功”
    if (result.report.imported <= 0) {
        StickerDialog(
            onDismissRequest = onDismiss,
            title = "未解析到课程",
            text = "可能尚未登录教务系统，或当前页面不是课表页。请返回后重新登录并进入课表页面再执行导入。",
            confirmText = "知道了",
            dismissText = null,
            onConfirm = onDismiss,
        )
        return
    }
    var mode by remember { mutableStateOf(PickerMode.NEW) }
    var newName by remember(initialName) { mutableStateOf(initialName) }
    val initialExistingId = remember(timetables, activeId) {
        timetables.firstOrNull { it.timetable.id == activeId }?.timetable?.id
            ?: timetables.firstOrNull()?.timetable?.id
    }
    var existingId by remember { mutableStateOf(initialExistingId) }
    val keyboardController = LocalSoftwareKeyboardController.current
    LaunchedEffect(timetables, activeId) {
        if (existingId == null || timetables.none { it.timetable.id == existingId }) {
            existingId = initialExistingId
        }
    }
    val canConfirm = !saving && when (mode) {
        PickerMode.NEW -> newName.trim().isNotEmpty()
        PickerMode.EXISTING -> existingId != null
    }
    val skippedNote = if (result.report.skipped > 0) "（跳过 ${result.report.skipped} 条无效数据）" else ""

    StickerDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        title = "导入成功",
        confirmText = when {
            saving -> "保存中…"
            mode == PickerMode.NEW -> "创建并保存"
            else -> "覆盖保存"
        },
        dismissText = "放弃",
        confirmEnabled = canConfirm,
        dismissEnabled = !saving,
        danger = mode == PickerMode.EXISTING,
        onConfirm = {
            when (mode) {
                PickerMode.NEW -> if (newName.trim().isNotEmpty()) onSaveNew(newName.trim())
                PickerMode.EXISTING -> existingId?.let(onOverwrite)
            }
        },
        onDismiss = onDismiss,
        content = {
            Text(
                "已解析 ${result.report.imported} 门课程$skippedNote，请选择保存到哪张课表",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                StickerChip(
                    label = "新建课表",
                    selected = mode == PickerMode.NEW,
                    onClick = { mode = PickerMode.NEW },
                    enabled = !saving,
                )
                StickerChip(
                    label = "已有课表",
                    selected = mode == PickerMode.EXISTING,
                    onClick = { mode = PickerMode.EXISTING },
                    enabled = !saving && timetables.isNotEmpty(),
                )
            }
            Spacer(Modifier.height(10.dp))

            when (mode) {
                PickerMode.NEW -> {
                    StickerTextField(
                        value = newName,
                        onValueChange = { newName = it },
                        placeholder = "新课表名称",
                        enabled = !saving,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(onDone = { keyboardController?.hide() }),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                PickerMode.EXISTING -> {
                    // 外层 StickerDialog 已提供纵向滚动：这里不能再嵌 verticalScroll，
                    // 否则会被外层以无限高度测量并抛出 IllegalStateException（点击「已有课表」闪退）。
                    Column(Modifier.fillMaxWidth()) {
                        timetables.forEach { info ->
                            val selected = existingId == info.timetable.id
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable(enabled = !saving) { existingId = info.timetable.id }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                RadioButton(
                                    selected = selected,
                                    onClick = { existingId = info.timetable.id },
                                    enabled = !saving,
                                )
                                Column(Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            info.timetable.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        if (info.timetable.id == activeId) {
                                            Spacer(Modifier.width(6.dp))
                                            StickerBadge("使用中")
                                        }
                                    }
                                    Text(
                                        "${info.courseCount} 门课程",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                    Text(
                        "保存会覆盖所选课表的原有课程、作息与配置，不可恢复",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }
            }
            error?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
    )
}

/** 保存目标模式。 */
private enum class PickerMode { NEW, EXISTING }

/** 桥回调：确认提示（对应拾光 AlertDialogHost）。确定返回 true，取消 / 返回返回 false。 */
@Composable
private fun BridgeAlertDialog(
    data: BridgeDialog.Alert,
    onClose: () -> Unit,
) {
    StickerDialog(
        onDismissRequest = {
            onClose()
            data.onResult(false)
        },
        title = data.title,
        text = data.content.takeIf { it.isNotBlank() },
        confirmText = data.confirmText.ifBlank { "确定" },
        dismissText = "取消",
        onConfirm = {
            onClose()
            data.onResult(true)
        },
        onDismiss = {
            onClose()
            data.onResult(false)
        },
    )
}

/**
 * 桥回调：输入提示（对应拾光 PromptHost）。
 * 适配器可通过 validatorJsFunction 在页面内校验，失败信息内联显示在输入框下方且弹窗保持打开。
 */
@Composable
private fun BridgePromptDialog(
    data: BridgeDialog.Prompt,
    onClose: () -> Unit,
) {
    var input by remember(data) { mutableStateOf(data.defaultText) }
    var error by remember(data) { mutableStateOf<String?>(null) }
    var validating by remember(data) { mutableStateOf(false) }
    val keyboard = LocalSoftwareKeyboardController.current
    val fieldFocus = remember { FocusRequester() }

    LaunchedEffect(data) {
        // 等弹窗窗口挂好后再聚焦，避免 FocusRequester 尚未附着时抛出异常
        repeat(2) { androidx.compose.runtime.withFrameNanos { } }
        runCatching { fieldFocus.requestFocus() }
        keyboard?.show()
    }

    fun submit() {
        if (validating) return
        validating = true
        error = null
        data.onSubmit(
            input,
            { message ->
                validating = false
                error = message
            },
            {
                validating = false
                onClose()
            },
        )
    }

    StickerDialog(
        onDismissRequest = {
            if (!validating) {
                onClose()
                data.onCancel()
            }
        },
        title = data.title,
        confirmText = if (validating) "校验中…" else "确定",
        dismissText = "取消",
        confirmEnabled = !validating,
        dismissEnabled = !validating,
        onConfirm = { submit() },
        onDismiss = {
            if (!validating) {
                onClose()
                data.onCancel()
            }
        },
        content = {
            if (data.tip.isNotBlank()) {
                Text(
                    data.tip,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(10.dp))
            }
            StickerTextField(
                value = input,
                onValueChange = {
                    input = it
                    error = null
                },
                placeholder = "请输入",
                enabled = !validating,
                isError = error != null,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submit() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(fieldFocus),
            )
            error?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(top = 6.dp),
                )
            }
        },
    )
}

/**
 * 桥回调：单选列表（对应拾光 SingleSelectionHost）。
 * 未提供默认项（-1）时不预选，未选中前禁用确定；取消 / 返回返回 null。
 */
@Composable
private fun BridgeSingleSelectionDialog(
    data: BridgeDialog.SingleSelection,
    onClose: () -> Unit,
) {
    var selectedIndex by remember(data) {
        mutableStateOf(data.defaultSelectedIndex.takeIf { it in data.items.indices })
    }
    StickerDialog(
        onDismissRequest = {
            onClose()
            data.onResult(null)
        },
        title = data.title,
        confirmText = "确定",
        dismissText = "取消",
        confirmEnabled = selectedIndex != null,
        onConfirm = {
            val index = selectedIndex
            if (index != null) {
                onClose()
                data.onResult(index)
            }
        },
        onDismiss = {
            onClose()
            data.onResult(null)
        },
        content = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 300.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                data.items.forEachIndexed { index, item ->
                    val selected = selectedIndex == index
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(
                                if (selected) {
                                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                                } else {
                                    androidx.compose.ui.graphics.Color.Transparent
                                }
                            )
                            .clickable { selectedIndex = index }
                            .padding(vertical = 4.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = { selectedIndex = index },
                        )
                        Text(
                            item,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 6.dp),
                        )
                    }
                }
            }
        },
    )
}
