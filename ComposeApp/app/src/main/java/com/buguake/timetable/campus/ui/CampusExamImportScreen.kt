package com.buguake.timetable.campus.ui

import com.buguake.timetable.ui.theme.*

import android.os.Handler
import android.os.Looper
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.buguake.timetable.BuildConfig
import com.buguake.timetable.campus.CampusStore
import com.buguake.timetable.campus.exam.CampusExamBundle
import com.buguake.timetable.campus.exam.JwxtExamParser
import com.buguake.timetable.webimport.ui.JwxtWebView
import org.json.JSONObject

/** 最多自动跳转几次（防止定位失败时来回打转）。 */
private const val MAX_NAV_HOPS = 2

/** 单次读取的兜底超时（秒）：宁可报错，也不能一直卡在「处理中」。 */
private const val READ_TIMEOUT_SECONDS = 20L

/** 相对地址兜底：脚本已回传绝对地址，这里再保一层（WebView.loadUrl 不接受相对路径）。 */
private fun resolveUrl(base: String?, target: String): String {
    if (target.isBlank()) return ""
    if (target.startsWith("http://") || target.startsWith("https://")) return target
    val origin = base?.let { runCatching { java.net.URI(it) }.getOrNull() }
        ?.let { "${it.scheme}://${it.authority}" }
        ?: return target
    return origin + target
}

/** 把用户输入整理成可加载的网址；缺协议补 http://，没有主机名返回空串。 */
private fun normalizeSchoolUrl(raw: String): String {
    val text = raw.trim()
    if (text.isEmpty()) return ""
    val lower = text.lowercase()
    val url = if (lower.startsWith("http://") || lower.startsWith("https://")) text else "http://$text"
    val host = url.substringAfter("://").substringBefore('/').trim()
    return if (host.isBlank()) "" else url
}

/**
 * 教务系统登录 + 读取考试屏。
 *
 * WebView 外壳与课程导入**共用** [JwxtWebView]（同一套 UA/桌面模式/清除登录）；
 * 差别只在桥名、注入脚本与保存动作。
 *
 * 页面只保留三块：顶栏（修改网址 / 清除登录）、教务页面、底部状态与「读取考试安排」。
 * 网址栏默认收起，避免挤压页面；登录后点一次读取，脚本会自动打开「考试信息查询」，
 * 再弹学年/学期选择，确认后读回落盘并回到考试列表。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CampusExamImportScreen(
    startUrl: String,
    showSnackbar: (String) -> Unit,
    onSaved: (CampusExamBundle, String) -> Unit,
    onBack: () -> Unit,
    onUrlEdited: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val store = remember { CampusStore.getInstance(context) }
    val pageTitle = remember { store.examEntryName.ifBlank { "读取考试安排" } }
    val keyboard = LocalSoftwareKeyboardController.current
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var progress by remember { mutableStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("请在页面中登录教务系统，再点击「读取考试安排」") }
    var statusIsError by remember { mutableStateOf(false) }
    var urlInput by remember { mutableStateOf(startUrl) }
    var editingUrl by remember { mutableStateOf(startUrl.isBlank()) }
    var currentUrl by remember { mutableStateOf(startUrl) }
    var pageLoaded by remember { mutableStateOf(false) }
    var terms by remember { mutableStateOf<JwxtExamParser.TermOptions?>(null) }
    var showClearLoginConfirm by remember { mutableStateOf(false) }
    var pickedYear by remember { mutableStateOf("") }
    var pickedSemester by remember { mutableStateOf("") }
    var pickedLabel by remember { mutableStateOf("") }
    // 自动跳转考试页：跳过去后由 onPageFinished 续跑 start()
    var autoContinue by remember { mutableStateOf(false) }
    var navHops by remember { mutableStateOf(0) }
    // 每轮读取的序号：超时兜底只清理同一轮，不会误清后续操作
    var attempt by remember { mutableStateOf(0) }
    val main = remember { Handler(Looper.getMainLooper()) }
    val script = remember {
        runCatching {
            context.assets.open("jwxt_exam.js").bufferedReader().use { it.readText() }
        }.getOrDefault("")
    }

    fun setStatus(text: String, error: Boolean = false) {
        main.post {
            status = text
            statusIsError = error
            busy = false
        }
    }

    /** 每次页面加载后重挂脚本（幂等）。 */
    fun injectScript(wv: WebView) {
        if (script.isNotBlank()) wv.evaluateJavascript(script, null)
    }

    /** 注入脚本并触发 read()；脚本没挂上（页面刚换过上下文）时立刻报错并重挂。 */
    fun callRead(wv: WebView, xnm: String, xqm: String) {
        injectScript(wv)
        wv.evaluateJavascript(
            "(function(){ if (!window.__campusExam) return 'missing';" +
                " window.__campusExam.read('$xnm','$xqm'); return 'ok'; })()"
        ) { result ->
            if (result != null && result.contains("missing")) {
                setStatus("脚本注入失败，请返回后重试", error = true)
            }
        }
    }

    /** 超时兜底：本轮若一直没有回传，就把状态从「处理中」解开并给出可操作的提示。 */
    fun armWatchdog(token: Int) {
        main.postDelayed({
            if (attempt == token && busy) {
                busy = false
                statusIsError = true
                status = "读取超时：请确认已登录教务系统且网络可用，然后重试"
            }
        }, READ_TIMEOUT_SECONDS * 1000)
    }

    /** 注入脚本并触发 start()；脚本没挂上时立刻报错，而不是一直等。 */
    fun callStart(wv: WebView) {
        injectScript(wv)
        wv.evaluateJavascript(
            "(function(){ if (!window.__campusExam) return 'missing';" +
                " window.__campusExam.start(); return 'ok'; })()"
        ) { result ->
            if (result != null && result.contains("missing")) {
                setStatus("脚本注入失败，请返回后重试", error = true)
            }
        }
    }

    /**
     * 桥消息处理：解析回传并按 kind 分派。
     * 注意：本方法运行在 JS 桥线程，所有 UI/WebView 操作都必须再 post 回主线程
     * （WebView 的方法在非创建线程调用会抛异常，曾导致消息整条丢失、界面一直卡住）。
     */
    fun handleBridgeMessage(json: String?) {
        val payload = json ?: return
        val o = runCatching { JSONObject(payload) }.getOrNull()
        if (o == null) {
            setStatus("回传数据无法解析，请重试", error = true)
            return
        }
        if (!o.optBoolean("ok")) {
            setStatus(o.optString("msg").ifBlank { "读取失败，请重试" }, error = true)
            return
        }
        when (o.optString("kind")) {
            // 自动跳到考试查询页（原生负责导航，页面加载完成后续跑）
            "navigating" -> {
                val raw = o.optString("url")
                // WebView 方法必须在 UI 线程调用（这里是 JS 桥线程）
                main.post {
                    val url = resolveUrl(webViewRef?.url, raw)
                    if (navHops >= MAX_NAV_HOPS || url.isBlank()) {
                        busy = false
                        statusIsError = true
                        status = "没能自动打开「考试信息查询」，请在页面里手动进入该页后重试"
                    } else {
                        navHops++
                        autoContinue = true
                        attempt++
                        status = "正在打开「考试信息查询」…"
                        statusIsError = false
                        armWatchdog(attempt)
                        webViewRef?.loadUrl(url)
                    }
                }
            }

            "terms" -> {
                val parsed = JwxtExamParser.parseTerms(payload).getOrNull()
                if (parsed == null) {
                    setStatus("未能读取页面上的学期选项", error = true)
                    return
                }
                main.post {
                    busy = false
                    statusIsError = false
                    if (parsed.years.isEmpty() && parsed.semesters.isEmpty()) {
                        // 页面上没有筛选下拉：直接读取全部
                        pickedLabel = ""
                        status = "正在读取考试安排…"
                        busy = true
                        attempt++
                        armWatchdog(attempt)
                        webViewRef?.let { callRead(it, "", "") }
                    } else {
                        terms = parsed
                        pickedYear = parsed.currentYear
                            .takeIf { y -> parsed.years.any { it.code == y } }
                            ?: parsed.years.firstOrNull()?.code.orEmpty()
                        pickedSemester = parsed.currentSemester
                            .takeIf { s -> parsed.semesters.any { it.code == s } }
                            ?: parsed.semesters.firstOrNull()?.code.orEmpty()
                        status = "请选择要读取的学年与学期"
                    }
                }
            }

            "exams" -> {
                JwxtExamParser.parse(o.optString("data"))
                    .onSuccess { (exams, report) ->
                        val bundle = CampusExamBundle(
                            updatedAt = System.currentTimeMillis(),
                            exams = exams,
                            termLabel = pickedLabel,
                        )
                        store.saveExams(bundle)
                        // 注意：webViewRef.url 必须在 UI 线程读取（桥线程调用会抛异常）
                        main.post {
                            val pageUrl = webViewRef?.url.orEmpty()
                            busy = false
                            statusIsError = false
                            status = "已读取 ${report.parsed} 场考试"
                            onSaved(bundle, pageUrl)
                            showSnackbar(
                                buildString {
                                    append("已读取 ${report.parsed} 场考试")
                                    if (report.withoutTime > 0) {
                                        append("（${report.withoutTime} 场时间待定）")
                                    }
                                }
                            )
                        }
                    }
                    .onFailure { e -> setStatus(e.message ?: "解析失败", error = true) }
            }

            else -> setStatus("未知回传类型，请返回后重试", error = true)
        }
    }

    val bridge = remember {
        object {
            @JavascriptInterface
            fun post(json: String?) {
                // 兜底：桥线程里任何异常都不能让整条消息静默丢失（否则界面会一直卡在"处理中"）
                try {
                    handleBridgeMessage(json)
                } catch (t: Throwable) {
                    android.util.Log.w("CampusExam", "桥消息处理失败", t)
                    setStatus("读取出错：${t.message ?: t.javaClass.simpleName}", error = true)
                }
            }
        }
    }

    // 顶栏返回与系统返回一致：先收起网址编辑 → WebView 可后退则退页面 → 否则离开本页
    fun handleBack() {
        if (editingUrl) {
            editingUrl = false
            keyboard?.hide()
            return
        }
        val wv = webViewRef
        if (wv != null && wv.canGoBack()) wv.goBack() else onBack()
    }
    BackHandler(enabled = true) { handleBack() }

    fun goTo(raw: String) {
        val url = normalizeSchoolUrl(raw)
        if (url.isEmpty()) {
            status = "请输入完整的教务系统网址"
            statusIsError = true
            return
        }
        keyboard?.hide()
        editingUrl = false
        val changed = url != currentUrl
        urlInput = url
        currentUrl = url
        // 手动改的网址同步回教务入口，下次读取和设置页都沿用新地址
        if (changed) onUrlEdited(url)
        pageLoaded = false
        progress = 0
        autoContinue = false
        navHops = 0
        status = "正在打开教务系统…"
        statusIsError = false
        webViewRef?.loadUrl(url)
    }

    fun startRead() {
        val wv = webViewRef ?: return
        if (!pageLoaded || busy) return
        busy = true
        statusIsError = false
        navHops = 0
        status = "正在检查当前页面…"
        attempt++
        armWatchdog(attempt)
        callStart(wv)
    }

    val cs = MaterialTheme.colorScheme

    Column(
        // 键盘弹起时整体上移（登录表单在 WebView 内，网址输入框在顶部），免得输入框被键盘盖住
        Modifier
            .fillMaxSize()
            .imePadding()
            .background(pageSurfaceColor()),
    ) {
        PageTopBar(
            title = pageTitle,
            onBack = { handleBack() },
            actions = {
                IconButton(
                    onClick = {
                        if (editingUrl) {
                            editingUrl = false
                            keyboard?.hide()
                        } else {
                            urlInput = currentUrl
                                .takeIf { it.isNotBlank() && it != "about:blank" }
                                ?: urlInput
                            editingUrl = true
                        }
                    },
                    enabled = !busy,
                ) {
                    Icon(
                        if (editingUrl) SketchCheck else SketchEdit,
                        contentDescription = if (editingUrl) "完成网址编辑" else "修改教务网址",
                    )
                }
                IconButton(
                    onClick = { showClearLoginConfirm = true },
                    enabled = !busy,
                ) {
                    Icon(SketchLogout, contentDescription = "清除登录")
                }
            },
        )

        // 网址编辑栏：默认收起；点顶栏铅笔或空态按钮展开
        AnimatedVisibility(
            visible = editingUrl,
            enter = expandVertically(AppMotion.spatial()) + fadeIn(AppMotion.effects()),
            exit = shrinkVertically(AppMotion.spatialFast()) + fadeOut(AppMotion.effectsFast()),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StickerTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    placeholder = "正方教务网址，如 http://jwxt.xxx.edu.cn",
                    textStyle = MaterialTheme.typography.bodySmall,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { goTo(urlInput) }),
                    leadingIcon = SketchSchool,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                StickerButton(
                    text = "前往",
                    variant = StickerButtonVariant.Secondary,
                    enabled = urlInput.trim().isNotBlank() && !busy,
                    onClick = { goTo(urlInput) },
                )
            }
        }

        // 页面加载进度：首次加载用下方占位遮罩，后续页内跳转用细进度条
        if (pageLoaded && progress in 1..99) {
            val animatedProgress by animateFloatAsState(
                targetValue = progress / 100f,
                animationSpec = AppMotion.effects(),
                label = "examWebProgress",
            )
            LinearProgressIndicator(
                progress = { animatedProgress },
                modifier = Modifier.fillMaxWidth(),
                color = cs.primary,
                trackColor = cs.surfaceContainerHigh,
            )
        }

        Box(Modifier.weight(1f).fillMaxWidth()) {
            JwxtWebView(
                bridgeName = "CampusExamBridge",
                bridge = bridge,
                startUrl = startUrl.takeIf { it.isNotBlank() },
                desktopMode = true,
                onPageStarted = { _, url ->
                    if (BuildConfig.DEBUG) android.util.Log.i("CampusExam", "页面加载: $url")
                    val real = url.takeIf { it.isNotBlank() && it != "about:blank" }
                    if (real != null) {
                        currentUrl = real
                        // 正在编辑时不覆盖用户输入，否则打字会被导航事件打断
                        if (!editingUrl) urlInput = real
                    }
                },
                onPageFinished = { view, url ->
                    injectScript(view)
                    val real = url.takeIf { it.isNotBlank() && it != "about:blank" }
                    if (real != null) {
                        pageLoaded = true
                        currentUrl = real
                        if (!editingUrl) urlInput = real
                        if (status == "正在打开教务系统…") {
                            status = "页面已打开：请登录教务系统，再点击「读取考试安排」"
                        }
                    }
                    if (autoContinue) {
                        autoContinue = false
                        // 超时后不再续跑；正常打开考试页后稍等页面脚本就绪再点一次 start
                        view.postDelayed({ if (busy) callStart(view) }, 600)
                    }
                },
                onHistoryChanged = { view, _ -> injectScript(view) },
                onProgress = { progress = it },
                onWebView = { webViewRef = it },
                modifier = Modifier.fillMaxSize(),
            )

            val hasUrl = currentUrl.isNotBlank() && currentUrl != "about:blank"
            if (!hasUrl || !pageLoaded) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .background(pageSurfaceColor())
                        .padding(horizontal = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    if (!hasUrl) {
                        StickerIconTile(
                            icon = SketchSchool,
                            containerColor = cs.secondaryContainer,
                            contentColor = cs.onSecondaryContainer,
                            size = 54.dp,
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            "还没有打开教务系统",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "先填写本校正方教务网址，打开页面并登录后，再点击下方「读取考试安排」。",
                            style = MaterialTheme.typography.bodySmall,
                            color = cs.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(16.dp))
                        if (editingUrl) {
                            Text(
                                "在上方输入网址后点「前往」",
                                style = MaterialTheme.typography.labelLarge,
                                color = cs.primary,
                            )
                        } else {
                            StickerButton(
                                text = "填写教务网址",
                                icon = SketchEdit,
                                onClick = {
                                    urlInput = currentUrl
                                        .takeIf { it.isNotBlank() && it != "about:blank" }
                                        ?: urlInput
                                    editingUrl = true
                                },
                            )
                        }
                    } else {
                        CircularProgressIndicator(
                            modifier = Modifier.size(30.dp),
                            strokeWidth = 3.dp,
                        )
                        Spacer(Modifier.height(14.dp))
                        Text(
                            "正在打开教务系统…",
                            style = MaterialTheme.typography.bodyMedium,
                            color = cs.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // 底部操作区：状态说明 + 主按钮
        Column(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 8.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top,
            ) {
                Box(
                    Modifier
                        .padding(top = 6.dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                statusIsError -> cs.error
                                busy -> cs.primary
                                else -> cs.onSurfaceVariant.copy(alpha = 0.5f)
                            }
                        ),
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    status,
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (statusIsError) cs.error else cs.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(8.dp))
            StickerButton(
                text = if (busy) "正在读取…" else "读取考试安排",
                onClick = { startRead() },
                enabled = pageLoaded && !busy,
                icon = SketchCalendar,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "读取时会自动进入「考试信息查询」，再选择学年与学期",
                style = MaterialTheme.typography.labelSmall,
                color = cs.onSurfaceVariant.copy(alpha = 0.85f),
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    if (showClearLoginConfirm) {
        StickerDialog(
            onDismissRequest = { showClearLoginConfirm = false },
            title = "清除教务登录",
            text = "将清除教务登录状态并重新加载页面，需要重新登录。",
            confirmText = "清除登录",
            danger = true,
            onConfirm = {
                showClearLoginConfirm = false
                CookieManager.getInstance().removeAllCookies(null)
                CookieManager.getInstance().flush()
                autoContinue = false
                navHops = 0
                progress = 0
                editingUrl = false
                val hasUrl = currentUrl.isNotBlank() && currentUrl != "about:blank"
                if (hasUrl) {
                    pageLoaded = false
                    webViewRef?.reload()
                }
                status = "已清除登录，请在页面重新登录教务系统"
                statusIsError = false
            },
        )
    }

    // ---- 学年 / 学期选择：贴纸 chip 流式布局，弹窗内可滚动 ----
    terms?.let { t ->
        // 学年下拉有 30+ 项（2001–2031）：只留最近 8 年并保证含当前选中项
        val yearChoices = remember(t) {
            val recent = t.years
                .filter { it.code.toIntOrNull() != null }
                .sortedByDescending { it.code.toIntOrNull() ?: 0 }
                .take(8)
            val current = t.years.filter { it.code == t.currentYear }
            (current + recent).distinctBy { it.code }
        }
        val semesterChoices = remember(t) {
            buildList {
                add("" to "全部学期")
                t.semesters.forEach { add(it.code to it.label.ifBlank { it.code }) }
            }
        }
        val preview = listOf(
            yearChoices.firstOrNull { it.code == pickedYear }?.label.orEmpty()
                .ifBlank { yearChoices.firstOrNull { it.code == pickedYear }?.code.orEmpty() },
            semesterChoices.firstOrNull { it.first == pickedSemester }?.second.orEmpty(),
        ).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "全部" }

        fun cancelTerms() {
            terms = null
            busy = false
            status = "已取消读取，可再次点击「读取考试安排」"
            statusIsError = false
        }

        StickerDialog(
            onDismissRequest = { cancelTerms() },
            title = "选择学期",
            confirmText = "读取",
            dismissText = "取消",
            onConfirm = {
                val yearLabel = yearChoices.firstOrNull { it.code == pickedYear }?.label.orEmpty()
                    .ifBlank { yearChoices.firstOrNull { it.code == pickedYear }?.code.orEmpty() }
                val semLabel = semesterChoices.firstOrNull { it.first == pickedSemester }?.second.orEmpty()
                val year = pickedYear
                val semester = pickedSemester
                terms = null
                val wv = webViewRef
                if (wv == null) {
                    busy = false
                    status = "教务页面尚未就绪，请返回后重试"
                    statusIsError = true
                    return@StickerDialog
                }
                pickedLabel = listOf(yearLabel, semLabel)
                    .filter { it.isNotBlank() && it != "全部学期" }
                    .joinToString(" ")
                busy = true
                statusIsError = false
                attempt++
                status = "正在读取考试安排…"
                armWatchdog(attempt)
                callRead(wv, year, semester)
            },
            content = {
                if (yearChoices.isNotEmpty()) {
                    Text(
                        "学年",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = cs.primary,
                    )
                    Spacer(Modifier.height(2.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        yearChoices.forEach { y ->
                            StickerChip(
                                label = y.label.ifBlank { y.code },
                                selected = pickedYear == y.code,
                                onClick = { pickedYear = y.code },
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                if (semesterChoices.isNotEmpty()) {
                    Text(
                        "学期",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = cs.primary,
                    )
                    Spacer(Modifier.height(2.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        semesterChoices.forEach { (code, label) ->
                            StickerChip(
                                label = label,
                                selected = pickedSemester == code,
                                onClick = { pickedSemester = code },
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(cs.surfaceContainerLow)
                        .border(1.5.dp, stickerBorderColor(), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                ) {
                    Text(
                        "将读取",
                        style = MaterialTheme.typography.labelSmall,
                        color = cs.onSurfaceVariant,
                    )
                    Text(
                        preview,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = cs.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            },
        )
    }
}
