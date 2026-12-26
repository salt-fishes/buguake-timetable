package com.buguake.timetable.campus.ui

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.buguake.timetable.campus.CampusStore
import com.buguake.timetable.campus.exam.CampusExamBundle
import com.buguake.timetable.ui.theme.PageStepHost
import com.buguake.timetable.webimport.SchoolData
import com.buguake.timetable.webimport.SchoolIndexStore
import com.buguake.timetable.webimport.ui.SchoolSelectionScreen
import kotlinx.coroutines.launch

/** 入口提示：本功能是校园本地化，仅覆盖正方教务。 */
private const val ZHENGFANG_HINT = "考试安排目前仅兼容正方教务系统（V9），其它教务系统暂不支持。"

/** 考试功能内部步骤（二级 = 列表，三级 = 设置 / 选学校 / 教务页面）。 */
private sealed interface ExamStep {
    data object List : ExamStep
    data object Settings : ExamStep
    data object PickSchool : ExamStep
    data object Import : ExamStep
}

/**
 * 校园「考试安排」功能壳：负责步骤编排与转场动画。
 *
 * 与课程导入一致，选学校复用同一套学校选择器（拾光索引），
 * 只是加了"仅兼容正方教务"的提示，并自动带出该校的正方入口地址。
 */
@Composable
fun CampusExamFeature(
    showSnackbar: (String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { CampusStore.getInstance(context) }
    val indexStore = remember { SchoolIndexStore.getInstance(context) }

    var step by remember { mutableStateOf<ExamStep>(ExamStep.List) }
    var bundle by remember { mutableStateOf(store.loadExams()) }
    var index by remember { mutableStateOf(indexStore.loadCached()) }
    var loading by remember { mutableStateOf(index == null) }
    var indexError by remember { mutableStateOf<String?>(null) }

    suspend fun refreshIndex(force: Boolean) {
        loading = true
        indexError = null
        indexStore.refreshOrCached(force)
            .onSuccess { index = it }
            .onFailure { e -> indexError = e.message }
        loading = false
    }

    // 二级/三级统一返回：设置 → 列表 → 校园首页；选校 / 导入 → 设置。
    // 页面自身的返回键与侧滑返回都汇入这里，保证系统返回、顶栏、侧滑结果一致。
    fun goBack() {
        when (step) {
            ExamStep.List -> onBack()
            ExamStep.Settings -> step = ExamStep.List
            ExamStep.PickSchool, ExamStep.Import -> step = ExamStep.Settings
        }
    }

    // 列表页由 CampusExamScreen 自己接管返回；设置/导入页有各自的 BackHandler；
    // 这里兜底选校页（以及任何未单独处理的步骤），避免系统返回直接退出考试功能。
    BackHandler(enabled = step != ExamStep.List) { goBack() }

    PageStepHost(
        step = step,
        depth = {
            when (it) {
                ExamStep.List -> 0
                ExamStep.Settings -> 1
                ExamStep.PickSchool -> 2
                ExamStep.Import -> 2
            }
        },
        label = "campusStep",
        onBack = { goBack() },
    ) { current ->
        when (current) {
            ExamStep.List -> CampusExamScreen(
                bundle = bundle,
                onOpenSettings = { step = ExamStep.Settings },
                onBack = onBack,
            )

            ExamStep.Settings -> CampusExamSettingsScreen(
                bundle = bundle,
                entryName = store.examEntryName,
                entryUrl = store.examEntryUrl,
                showSnackbar = showSnackbar,
                onPickSchool = { step = ExamStep.PickSchool },
                onSaveUrl = { store.examEntryUrl = it },
                onRead = { step = ExamStep.Import },
                onCleared = { bundle = null },
                onBack = { step = ExamStep.List },
            )

            ExamStep.PickSchool -> SchoolSelectionScreen(
                index = index,
                loading = loading,
                error = indexError,
                onSelectSchool = { school ->
                    val url = zhengfangUrl(school)
                    store.examEntryName = school.name
                    if (url.isNotBlank()) {
                        store.examEntryUrl = url
                    } else {
                        showSnackbar("该校索引里没有正方教务入口，请在下一页的地址栏手动输入")
                    }
                    step = ExamStep.Import
                },
                onRefresh = { scope.launch { refreshIndex(force = true) } },
                onBack = { step = ExamStep.Settings },
                banner = ZHENGFANG_HINT,
                // 考试功能在校园 tab 内（外层 AppShell 已避让状态栏），不再叠加状态栏留白
                applyStatusBarPadding = false,
            )

            ExamStep.Import -> CampusExamImportScreen(
                title = store.examEntryName.ifBlank { "教务系统" },
                startUrl = store.examQueryUrl.ifBlank { store.examEntryUrl },
                showSnackbar = showSnackbar,
                onSaved = { saved, pageUrl ->
                    bundle = saved
                    if (pageUrl.isNotBlank()) store.examQueryUrl = pageUrl
                    step = ExamStep.Settings
                },
                onBack = { step = ExamStep.Settings },
            )
        }
    }

    // 每次进入都后台刷新索引：有缓存先展示缓存，拿到新版本后自动替换；
    // 刷新失败时 refreshOrCached 静默回退缓存
    LaunchedEffect(Unit) {
        refreshIndex(force = false)
    }
}

/** 取该校的正方教务入口：优先名字/ID 命中正方的适配器；没有则返回空串（由用户手填）。 */
private fun zhengfangUrl(school: SchoolData): String =
    school.adapters.firstOrNull {
        it.importUrl.isNotBlank() &&
            (it.name.contains("正方") || it.adapterId.contains("zf", ignoreCase = true))
    }?.importUrl.orEmpty()
