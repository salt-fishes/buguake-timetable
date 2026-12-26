package com.buguake.timetable.webimport.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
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
 * @param presetImportTableId 进入前已经建好的目标课表 id（「新建课表 → 从教务网站导入」路径）。
 *   非空时内嵌浏览器不再弹「选择目标课表」，直接以该课表为导入目标。
 */
@Composable
fun WebImportFlow(
    timetables: List<TimetableInfo>,
    defaultStartMillis: Long,
    defaultTotalWeeks: Int,
    presetImportTableId: Long? = null,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { SchoolIndexStore.getInstance(context) }

    var step by remember { mutableStateOf<Step>(Step.School) }
    var index by remember { mutableStateOf(store.loadCached()) }
    var loading by remember { mutableStateOf(index == null) }
    var error by remember { mutableStateOf<String?>(null) }

    suspend fun refreshIndex(force: Boolean) {
        loading = true
        error = null
        store.refreshOrCached(force)
            .onSuccess { index = it }
            .onFailure { e -> error = e.message }
        loading = false
    }

    // 三级流程统一返回：浏览器 → 适配器 → 学校 → 关闭。
    // 浏览器步骤由 ImportWebViewScreen 自己接管（先退 WebView 历史）；
    // 学校/适配器步骤必须在这里逐级回退，否则系统返回会直接关掉整个导入流程。
    fun goBack() {
        when (val s = step) {
            Step.School -> onClose()
            is Step.Adapter -> step = Step.School
            is Step.Browser -> step = Step.Adapter(s.school)
        }
    }

    BackHandler(enabled = step !is Step.Browser) { goBack() }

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
            loading = loading,
            error = error,
            onSelectSchool = { step = Step.Adapter(it) },
            onRefresh = { scope.launch { refreshIndex(force = true) } },
            onBack = onClose,
        )

        is Step.Adapter -> AdapterSelectionScreen(
            school = s.school,
            loading = loading,
            onSelectAdapter = { adapter ->
                scope.launch {
                    loading = true
                    store.adapterJs(s.school, adapter)
                        .onSuccess { js ->
                            loading = false
                            step = Step.Browser(s.school, adapter, js)
                        }
                        .onFailure { e ->
                            loading = false
                            SystemPrompt.toast(context, "适配器脚本获取失败：${e.message}")
                        }
                }
            },
            onBack = { step = Step.School },
        )

        is Step.Browser -> ImportWebViewScreen(
            school = s.school,
            adapter = s.adapter,
            jsContent = s.jsContent,
            timetables = timetables,
            defaultStartMillis = defaultStartMillis,
            defaultTotalWeeks = defaultTotalWeeks,
            presetImportTableId = presetImportTableId,
            onFinished = onClose,
            onBack = { step = Step.Adapter(s.school) },
        )
        }
    }

    // 每次进入都后台刷新索引：有缓存先展示缓存，拿到新版本后自动替换；
    // 刷新失败时 refreshOrCached 静默回退缓存（此前只在无缓存时刷新，导致永远用旧索引）
    androidx.compose.runtime.LaunchedEffect(Unit) {
        refreshIndex(force = false)
    }
}
