package com.buguake.timetable.webimport.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.buguake.timetable.ui.SystemPrompt
import com.buguake.timetable.ui.theme.PageStepHost
import com.buguake.timetable.ui.timetable.TimetableInfo
import com.buguake.timetable.webimport.AdapterData
import com.buguake.timetable.webimport.SchoolData
import com.buguake.timetable.webimport.SchoolIndexStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** 导入流程步骤：学校 → 适配器 → WebView（脚本取到后进入）。 */
private sealed interface Step {
    data object School : Step
    data class Adapter(val school: SchoolData) : Step
    data class Browser(val school: SchoolData, val adapter: AdapterData, val jsContent: String) : Step
}

/** 步骤深度：学校 0 → 适配器 1 → 浏览器 2，用于转场的进/退方向判定。 */
private fun Step.depth(): Int = when (this) {
    Step.School -> 0
    is Step.Adapter -> 1
    is Step.Browser -> 2
}

/**
 * 教务网页导入全流程（学校选择 → 适配器 → 教务网页导入），由 AppShell 以覆盖页托管。
 *
 * @param suggestedTimetableName 「新建课表 → 从教务网站导入」传入的预填名称（不预先建表）。
 */
@Composable
fun WebImportFlow(
    timetables: List<TimetableInfo>,
    defaultStartMillis: Long,
    defaultTotalWeeks: Int,
    suggestedTimetableName: String? = null,
    onClose: () -> Unit,
    /** 进入适配器/浏览器步骤时为 true：外层覆盖页据此停用自身的侧滑返回。 */
    onNestedStepChange: (Boolean) -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { SchoolIndexStore.getInstance(context) }

    var step by remember { mutableStateOf<Step>(Step.School) }
    var index by remember { mutableStateOf(store.loadCached()) }
    // 索引进度与适配器脚本下载进度分开，避免后台刷新索引时误挡适配器列表
    var indexLoading by remember { mutableStateOf(index == null) }
    var indexError by remember { mutableStateOf<String?>(null) }
    var adapterLoading by remember { mutableStateOf(false) }
    var adapterJob by remember { mutableStateOf<Job?>(null) }
    var refreshToken by remember { mutableStateOf(0) }

    fun launchRefresh(force: Boolean) {
        val token = ++refreshToken
        scope.launch {
            indexLoading = true
            indexError = null
            try {
                val result = store.refreshOrCached(force)
                // 只采纳最后一次刷新请求的结果，避免旧请求覆盖新请求
                if (token == refreshToken) {
                    result.onSuccess { index = it }
                        .onFailure { e ->
                            if (e !is CancellationException) indexError = e.message
                        }
                }
            } finally {
                if (token == refreshToken) indexLoading = false
            }
        }
    }

    // 三级流程统一返回：浏览器 → 适配器 → 学校 → 关闭。
    // 浏览器步骤由 ImportWebViewScreen 自己接管（先退 WebView 历史）；
    // 学校/适配器步骤必须在这里逐级回退，否则系统返回会直接关掉整个导入流程。
    fun goBack() {
        when (val s = step) {
            Step.School -> onClose()
            is Step.Adapter -> {
                // 取消在途的适配器脚本请求，防止返回后仍被带进浏览器页
                adapterJob?.cancel()
                adapterJob = null
                adapterLoading = false
                step = Step.School
            }
            is Step.Browser -> step = Step.Adapter(s.school)
        }
    }

    BackHandler(enabled = step !is Step.Browser) { goBack() }

    LaunchedEffect(step.depth()) { onNestedStepChange(step.depth() > 0) }
    DisposableEffect(Unit) { onDispose { onNestedStepChange(false) } }

    // 选学校 → 选适配器 → 浏览器导入：统一走 PageStepHost（深度缩放 + 淡切 + 侧滑返回）
    PageStepHost(
        step = step,
        depth = { it.depth() },
        // 学校页也允许右滑直接关闭整个导入流程（与顶栏返回一致）
        swipeBackEnabled = { true },
        label = "webImportStep",
        onBack = { goBack() },
    ) { s ->
        when (s) {
            Step.School -> SchoolSelectionScreen(
                index = index,
                loading = indexLoading,
                error = indexError,
                onSelectSchool = {
                    adapterJob?.cancel()
                    adapterJob = null
                    adapterLoading = false
                    step = Step.Adapter(it)
                },
                onRefresh = { launchRefresh(force = true) },
                onBack = onClose,
            )

            is Step.Adapter -> AdapterSelectionScreen(
                school = s.school,
                loading = adapterLoading,
                onSelectAdapter = { adapter ->
                    if (!adapterLoading) {
                        adapterJob?.cancel()
                        val from = s
                        adapterJob = scope.launch {
                            adapterLoading = true
                            try {
                                val result = try {
                                    store.adapterJs(s.school, adapter)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    Result.failure(e)
                                }
                                result.onSuccess { js ->
                                    // 返回/离开当前步骤后不再自动进入浏览器
                                    if (step == from) {
                                        step = Step.Browser(s.school, adapter, js)
                                    }
                                }.onFailure { e ->
                                    if (e !is CancellationException) {
                                        SystemPrompt.toast(context, "脚本获取失败，请检查网络后重试")
                                    }
                                }
                            } finally {
                                adapterLoading = false
                            }
                        }
                    }
                },
                onBack = { goBack() },
            )

            is Step.Browser -> ImportWebViewScreen(
                school = s.school,
                adapter = s.adapter,
                jsContent = s.jsContent,
                timetables = timetables,
                defaultStartMillis = defaultStartMillis,
                defaultTotalWeeks = defaultTotalWeeks,
                suggestedTimetableName = suggestedTimetableName,
                onFinished = onClose,
                onBack = {
                    adapterJob?.cancel()
                    adapterJob = null
                    adapterLoading = false
                    step = Step.Adapter(s.school)
                },
            )
        }
    }

    // 每次进入都后台刷新索引：有缓存先展示缓存，拿到新版本后自动替换；
    // 刷新失败时 refreshOrCached 静默回退缓存（此前只在无缓存时刷新，导致永远用旧索引）
    LaunchedEffect(Unit) {
        launchRefresh(force = false)
    }
}
