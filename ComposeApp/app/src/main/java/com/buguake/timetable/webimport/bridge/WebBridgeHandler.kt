package com.buguake.timetable.webimport.bridge

import com.buguake.timetable.data.ComboScheduleRule
import com.buguake.timetable.data.ImportedCourseConfig
import com.buguake.timetable.data.ImportedTimetable
import com.buguake.timetable.data.OtherCourse
import com.buguake.timetable.data.SectionTime
import com.buguake.timetable.schedule.ParsedSchedule
import com.buguake.timetable.webimport.ConvertReport
import com.buguake.timetable.webimport.WebImportConverter
import com.buguake.timetable.webimport.WebImportResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** 弹窗宿主：Handler 把 JS 弹窗请求转交 UI 层渲染，结果经回调回给 Handler。 */
interface WebDialogHost {
    fun showAlert(title: String, content: String, confirmText: String, onResult: (Boolean) -> Unit)

    /**
     * Prompt 输入弹窗。用户点确认时宿主回调 [onSubmit]：
     * Handler 完成校验后，成功调 [onSuccess]（宿主关闭弹窗），失败调 [onValidationError]
     * （宿主把错误信息显示在输入框下方，弹窗保持打开）；用户取消走 [onCancel]。
     */
    fun showPrompt(
        title: String,
        tip: String,
        defaultText: String,
        validatorJsFunction: String?,
        onCancel: () -> Unit,
        onSubmit: (input: String, onValidationError: (String) -> Unit, onSuccess: () -> Unit) -> Unit,
    )

    fun showSingleSelection(
        title: String,
        items: List<String>,
        defaultSelectedIndex: Int,
        onResult: (selectedIndex: Int?) -> Unit,
    )
}

/**
 * JS 桥消息处理器：路由拾光适配脚本的全部动作，行为对齐拾光课程表 WebBridgeHandler.kt
 * （Apache 2.0，本项目重写实现）。
 *
 * 导入期间只在内存暂存解析结果（课程 / 配置 / 作息 / 组合作息），不直接写数据库；
 * `notifyTaskCompletion` 时把完整结果交给 UI，在导入成功后由用户选择保存到哪张课表。
 * 所有公开方法均应在主线程调用（由 ImportWebViewScreen 统一派发）。
 */
class WebBridgeHandler(
    private val scope: CoroutineScope,
    private val dialogHost: WebDialogHost,
    private val showToast: (String) -> Unit,
    private val evaluateJs: (script: String, callback: ((String?) -> Unit)?) -> Unit,
    private val onImportReady: (WebImportResult) -> Unit,
) {
    /** 本轮导入最近一次成功解析的基础作息（saveComboSchedule 的前置骨架）。 */
    private var latestPresetTimeSlots: List<SectionTime>? = null

    /** 本轮导入是否已成功解析组合作息；成功后禁止再解析基础作息覆盖。 */
    private var isComboScheduleImported = false

    // ---- 暂存的导入数据 ----
    private var stagedSchedule: ParsedSchedule? = null
    private var stagedReport: ConvertReport? = null
    private var stagedOtherCourses: List<OtherCourse> = emptyList()
    private var stagedTimeSlots: List<SectionTime>? = null
    private var stagedConfig: WebImportConverter.CourseConfig? = null
    private var stagedCombo: WebImportConverter.ComboSchedule? = null

    /** 每次注入适配脚本前调用：清空上一轮任务的全部暂存与顺序状态。 */
    fun resetSessionState() {
        latestPresetTimeSlots = null
        isComboScheduleImported = false
        stagedSchedule = null
        stagedReport = null
        stagedOtherCourses = emptyList()
        stagedTimeSlots = null
        stagedConfig = null
        stagedCombo = null
    }

    fun onMessageReceived(jsonString: String) {
        val message = JsBridgeMessage.parse(jsonString) ?: run {
            // 正式包不记录原始消息内容（可能含课表文本），只记失败事实
            if (com.buguake.timetable.BuildConfig.DEBUG) {
                android.util.Log.w(TAG, "桥消息解析失败: ${jsonString.take(200)}")
            } else {
                android.util.Log.w(TAG, "桥消息解析失败（内容已省略）")
            }
            return
        }
        android.util.Log.i(TAG, "桥动作: ${message.action} callbackId=${message.callbackId}")
        val callbackId = message.callbackId
        when (message.action) {
            "showToast" -> parseShowToast(message.payload)?.let { showToast(it.message) }
            "showAlert" -> parseShowAlert(message.payload)?.let {
                dialogHost.showAlert(
                    it.titleText, it.contentText, it.confirmText ?: "确定",
                ) { confirmed ->
                    if (callbackId != null) {
                        resolveJsPromise(callbackId, if (confirmed) "true" else "false")
                    }
                }
            }
            "showPrompt" -> parseShowPrompt(message.payload)?.let {
                showPrompt(it, callbackId)
            }
            "showSingleSelection" -> parseShowSingleSelection(message.payload)?.let { p ->
                val items = parseSelectionItems(p.itemsJsonString)
                if (items.isEmpty()) {
                    showToast("单选列表数据错误，无法显示。")
                    if (callbackId != null) rejectJsPromise(callbackId, "选项列表 JSON 无效")
                    return@let
                }
                dialogHost.showSingleSelection(p.titleText, items, p.defaultSelectedIndex) { index ->
                    if (callbackId != null) {
                        resolveJsPromise(callbackId, index?.toString() ?: "null")
                    }
                }
            }
            "saveImportedCourses" -> parseSaveCourses(message.payload)?.let {
                saveImportedCourses(it.coursesJsonString, callbackId)
            }
            "saveUnscheduledCourses" -> parseSaveUnscheduledCourses(message.payload)?.let {
                saveUnscheduledCourses(it.otherCoursesJsonString, callbackId)
            }
            "saveCourseConfig" -> parseSaveConfig(message.payload)?.let {
                saveCourseConfig(it.configJsonString, callbackId)
            }
            "savePresetTimeSlots" -> parseSaveTimeSlots(message.payload)?.let {
                savePresetTimeSlots(it.timeSlotsJsonString, callbackId)
            }
            "saveComboSchedule" -> parseSaveComboSchedule(message.payload)?.let {
                saveComboSchedule(it.comboScheduleJsonString, callbackId)
            }
            "notifyTaskCompletion" -> notifyTaskCompletion()
        }
    }

    /** Prompt 弹窗：validatorJsFunction 非空时在页面内执行校验，失败信息回显输入框。 */
    private fun showPrompt(p: ShowPromptPayload, callbackId: String?) {
        dialogHost.showPrompt(
            p.titleText, p.tipText, p.defaultText, p.validatorJsFunction,
            onCancel = { if (callbackId != null) resolveJsPromise(callbackId, "null") },
            onSubmit = { input, onValidationError, onSuccess ->
                val encodedInput = JSONObject.quote(input)
                val validator = p.validatorJsFunction
                if (validator.isNullOrEmpty()) {
                    if (callbackId != null) resolveJsPromise(callbackId, encodedInput)
                    onSuccess()
                } else {
                    // 在页面上下文执行 JS 校验函数：返回空/"false" = 通过，否则为错误提示文案
                    evaluateJs("$validator($encodedInput)") { result ->
                        val error = result?.trim('"')
                        if (error.isNullOrEmpty() || error.equals("false", ignoreCase = true)) {
                            if (callbackId != null) resolveJsPromise(callbackId, encodedInput)
                            scope.launch(Dispatchers.Main) { onSuccess() }
                        } else {
                            scope.launch(Dispatchers.Main) { onValidationError(error) }
                        }
                    }
                }
            },
        )
    }

    // ---- 四个数据动作（只解析暂存，不写库） ----

    private fun saveImportedCourses(coursesJsonString: String, callbackId: String?) {
        scope.launch(Dispatchers.Default) {
            val result = WebImportConverter.convertCourses(coursesJsonString)
            withContext(Dispatchers.Main) {
                result.onSuccess { (parsed, report) ->
                    stagedSchedule = parsed
                    stagedReport = report
                    android.util.Log.i(
                        TAG,
                        "saveImportedCourses: imported=${report.imported} skipped=${report.skipped}",
                    )
                    val skippedNote = if (report.skipped > 0) "，跳过 ${report.skipped} 条无效数据" else ""
                    showToast("已解析课程：${report.imported} 门$skippedNote")
                    if (callbackId != null) resolveJsPromise(callbackId, "true")
                }.onFailure { e ->
                    showToast("课程解析失败：${e.message}")
                    if (callbackId != null) rejectJsPromise(callbackId, "课程导入失败：${e.message}")
                }
            }
        }
    }

    private fun saveUnscheduledCourses(otherCoursesJsonString: String, callbackId: String?) {
        scope.launch(Dispatchers.Default) {
            val result = WebImportConverter.parseOtherCourses(otherCoursesJsonString)
            withContext(Dispatchers.Main) {
                result.onSuccess { list ->
                    stagedOtherCourses = list
                    android.util.Log.i(TAG, "saveUnscheduledCourses: count=${list.size}")
                    if (list.isNotEmpty()) showToast("已解析 ${list.size} 门其他课程")
                    if (callbackId != null) resolveJsPromise(callbackId, "true")
                }.onFailure { e ->
                    showToast("其他课程解析失败：${e.message}")
                    if (callbackId != null) rejectJsPromise(callbackId, "其他课程导入失败：${e.message}")
                }
            }
        }
    }

    private fun saveCourseConfig(configJsonString: String, callbackId: String?) {
        scope.launch(Dispatchers.Default) {
            val result = WebImportConverter.parseCourseConfig(configJsonString)
            withContext(Dispatchers.Main) {
                result.onSuccess { config ->
                    stagedConfig = config
                    showToast("课表配置已解析")
                    if (callbackId != null) resolveJsPromise(callbackId, "true")
                }.onFailure { e ->
                    showToast("课表配置解析失败：${e.message}")
                    if (callbackId != null) rejectJsPromise(callbackId, "课表配置导入失败：${e.message}")
                }
            }
        }
    }

    private fun savePresetTimeSlots(timeSlotsJsonString: String, callbackId: String?) {
        if (isComboScheduleImported) {
            val errorMsg = "顺序拦截：已导入作息方案，禁止再调用基础时间导入以防覆盖方案状态。"
            showToast("作息导入失败：适配脚本调用顺序非法。")
            if (callbackId != null) rejectJsPromise(callbackId, errorMsg)
            return
        }
        scope.launch(Dispatchers.Default) {
            val result = WebImportConverter.parseTimeSlots(timeSlotsJsonString)
            withContext(Dispatchers.Main) {
                result.onSuccess { slots ->
                    // 空数组保持目标课表原作息不变（对齐拾光 importTimeSlots 的空列表语义）
                    if (slots.isNotEmpty()) stagedTimeSlots = slots
                    latestPresetTimeSlots = slots
                    showToast(
                        if (slots.isEmpty()) "时间段为空，将保留目标课表原作息"
                        else "时间段已解析（${slots.size} 节）"
                    )
                    if (callbackId != null) resolveJsPromise(callbackId, "true")
                }.onFailure { e ->
                    showToast("节次时间表解析失败：${e.message}")
                    if (callbackId != null) rejectJsPromise(callbackId, "节次导入失败：${e.message}")
                }
            }
        }
    }

    private fun saveComboSchedule(comboScheduleJsonString: String, callbackId: String?) {
        val baseSlots = latestPresetTimeSlots
        if (baseSlots.isNullOrEmpty()) {
            val errorMsg = "顺序拦截：saveComboSchedule 必须在 savePresetTimeSlots 执行成功后调用！"
            showToast("作息方案导入失败：未找到前置的基础时间配置。")
            if (callbackId != null) rejectJsPromise(callbackId, errorMsg)
            return
        }
        scope.launch(Dispatchers.Default) {
            val result = WebImportConverter.parseComboSchedule(comboScheduleJsonString, baseSlots)
            withContext(Dispatchers.Main) {
                result.onSuccess { combo ->
                    stagedCombo = combo
                    isComboScheduleImported = true
                    val n = combo.publicSchedules.size
                    showToast(if (n > 0) "作息方案已解析（$n 条规则）" else "作息方案已解析（恢复基础作息）")
                    if (callbackId != null) resolveJsPromise(callbackId, "true")
                }.onFailure { e ->
                    showToast("作息方案解析失败：${e.message}")
                    if (callbackId != null) rejectJsPromise(callbackId, "作息方案导入失败：${e.message}")
                }
            }
        }
    }

    private fun notifyTaskCompletion() {
        val schedule = stagedSchedule
        if (schedule == null) {
            showToast("导入未完成：未收到课程数据")
            resetSessionState()
            return
        }
        val config = stagedConfig?.let {
            ImportedCourseConfig(
                semesterStartDate = it.semesterStartDate,
                semesterTotalWeeks = it.semesterTotalWeeks,
                defaultClassDuration = it.defaultClassDuration,
                defaultBreakDuration = it.defaultBreakDuration,
                firstDayOfWeek = it.firstDayOfWeek,
            )
        }
        val comboRules = stagedCombo?.let { combo ->
            combo.publicSchedules.map { s ->
                ComboScheduleRule(
                    comboName = combo.name,
                    ruleName = s.name,
                    startDate = s.startDate.toString(),
                    endDate = s.endDate.toString(),
                    defaultClassDuration = s.defaultClassDuration,
                    defaultBreakDuration = s.defaultBreakDuration,
                    timeSlots = s.timeSlots,
                )
            }
        }
        val result = WebImportResult(
            timetable = ImportedTimetable(
                schedule = schedule,
                timeSlots = stagedTimeSlots,
                config = config,
                comboName = stagedCombo?.name.orEmpty(),
                comboRules = comboRules,
                otherCourses = stagedOtherCourses,
            ),
            report = stagedReport ?: ConvertReport(),
        )
        resetSessionState()
        onImportReady(result)
    }

    // ---- Promise 回程 ----

    private fun resolveJsPromise(callbackId: String, resultRawJs: String) {
        scope.launch(Dispatchers.Main) {
            evaluateJs(buildJsCallbackScript(callbackId, isSuccess = true, resultRawJs = resultRawJs), null)
        }
    }

    private fun rejectJsPromise(callbackId: String, errorText: String) {
        android.util.Log.w(TAG, "Promise reject[$callbackId]: $errorText")
        val safeErrorJson = JSONObject.quote(errorText)
        scope.launch(Dispatchers.Main) {
            evaluateJs(buildJsCallbackScript(callbackId, isSuccess = false, resultRawJs = safeErrorJson), null)
        }
    }

    companion object {
        private const val TAG = "WebImport"
    }
}
