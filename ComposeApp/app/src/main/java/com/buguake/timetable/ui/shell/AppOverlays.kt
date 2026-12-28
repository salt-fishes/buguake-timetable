package com.buguake.timetable.ui.shell

import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.buguake.timetable.BuildConfig
import com.buguake.timetable.data.ScheduleRepository
import com.buguake.timetable.data.ScheduleSettings
import com.buguake.timetable.data.SettingsRepository
import com.buguake.timetable.data.WeekCalculator
import com.buguake.timetable.data.AppRefresh
import com.buguake.timetable.reminder.ClassReminderScheduler
import com.buguake.timetable.schedule.OccupancyParser
import com.buguake.timetable.ui.compare.CompareRepository
import com.buguake.timetable.ui.compare.CompareScreen
import com.buguake.timetable.ui.compare.CompareTimetable
import com.buguake.timetable.ui.compare.OccupancyDetection
import com.buguake.timetable.ui.compare.OccupancyReviewScreen
import com.buguake.timetable.ui.mine.AboutPage
import com.buguake.timetable.ui.mine.PrivacyPage
import com.buguake.timetable.ui.mine.ReminderPage
import com.buguake.timetable.ui.mine.SectionTimePage
import com.buguake.timetable.ui.theme.Haptics
import com.buguake.timetable.ui.theme.SwipeBackBox
import com.buguake.timetable.ui.theme.pageEnterCloser
import com.buguake.timetable.ui.theme.pageExitCloser
import com.buguake.timetable.ui.timetable.TimetableInfo
import com.buguake.timetable.webimport.ui.WebImportFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

/** 作息时间独立页：预设保存 / 切换 / 删除 + 逐节时间编辑。 */
@Composable
internal fun SectionTimesOverlay(
    state: AppShellState,
    settings: ScheduleSettings,
    settingsRepo: SettingsRepository,
    showSnackbar: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sectionPresets by remember { mutableStateOf(settingsRepo.sectionPresets()) }
    OverlayPage(
        visible = state.overlay == ShellOverlay.SectionTimes,
        onBack = { state.closeOverlay() },
    ) {
        SectionTimePage(
            settings = settings,
            presets = sectionPresets,
            onSavePreset = { name ->
                scope.launch {
                    settingsRepo.saveSectionPreset(
                        name,
                        SettingsRepository.encodeSections(settings.sectionTimes),
                    )
                    sectionPresets = settingsRepo.sectionPresets()
                }
                showSnackbar("已保存作息预设「$name」")
            },
            onDeletePreset = { name ->
                settingsRepo.deleteSectionPreset(name)
                sectionPresets = settingsRepo.sectionPresets()
            },
            onSetSectionTimes = {
                scope.launch {
                    settingsRepo.setSectionTimes(it)
                    AppRefresh.onDataChanged(context)  // 作息变化影响提醒触发时刻
                }
            },
            onSetSectionsPerDay = {
                scope.launch {
                    settingsRepo.setSectionsPerDay(it)
                    AppRefresh.onDataChanged(context)
                }
            },
            onShowSnackbar = showSnackbar,
            onBack = { state.closeOverlay() },
        )
    }
}

/** 课程提醒独立页：权限引导 / 运行诊断 / 提前量 / 测试。 */
@Composable
internal fun RemindersOverlay(
    state: AppShellState,
    settings: ScheduleSettings,
    settingsRepo: SettingsRepository,
    showSnackbar: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    OverlayPage(
        visible = state.overlay == ShellOverlay.Reminders,
        onBack = { state.closeOverlay() },
    ) {
        ReminderPage(
            settings = settings,
            onSetRemindEnabled = {
                settingsRepo.setRemindEnabled(it)
                AppRefresh.onDataChanged(context)
            },
            onSetRemindMinutes = {
                settingsRepo.setRemindMinutesBefore(it)
                AppRefresh.onDataChanged(context)
            },
            onTestNow = {
                scope.launch {
                    ClassReminderScheduler.fireTest(context)
                }
            },
            onTestInOneMinute = {
                scope.launch {
                    ClassReminderScheduler.fireTestInOneMinute(context)
                }
            },
            onBack = { state.closeOverlay() },
        )
    }
}

/** 课表对比全屏覆盖页 + 截图识别校正三级页。 */
@Composable
internal fun CompareOverlay(
    state: AppShellState,
    settings: ScheduleSettings,
    timetableInfos: List<TimetableInfo>,
    scheduleRepo: ScheduleRepository,
    showSnackbar: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var compareTimetables by remember { mutableStateOf<List<CompareTimetable>>(emptyList()) }
    var pendingOccupancy by remember { mutableStateOf<OccupancyDetection?>(null) }

    // ---- 课表对比：系统照片选择器 → 本地占用识别 → 人工校正 ----
    val compareImagePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val result = runCatching {
                    withContext(Dispatchers.IO) {
                        val dst = File(context.cacheDir, "occ_" + System.currentTimeMillis() + ".jpg")
                        context.contentResolver.openInputStream(uri)!!.use { input ->
                            dst.outputStream().use { input.copyTo(it) }
                        }
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(dst.absolutePath, bounds)
                        var sample = 1
                        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1600) sample *= 2
                        val bmp = BitmapFactory.decodeFile(
                            dst.absolutePath,
                            BitmapFactory.Options().apply { inSampleSize = sample },
                        ) ?: throw IllegalStateException("无法解码图片")
                        val grid = OccupancyParser.parse(context, bmp)
                        val overlay = OccupancyParser.drawOverlay(bmp, grid)
                        val reviewFile = File(context.filesDir, "occ_review_" + System.currentTimeMillis() + ".png")
                        reviewFile.outputStream().use {
                            overlay.compress(android.graphics.Bitmap.CompressFormat.PNG, 90, it)
                        }
                        overlay.recycle(); bmp.recycle()
                        OccupancyDetection(reviewFile.absolutePath, grid)
                    }
                }
                result.onSuccess { pendingOccupancy = it }
                    .onFailure { e -> showSnackbar("识别失败：" + (e.message ?: "未知错误")) }
            }
        }
    }

    // 系统返回：识别校正页打开时先关校正页（优先于外壳关闭对比页）
    BackHandler(enabled = state.overlay == ShellOverlay.Compare && pendingOccupancy != null) {
        pendingOccupancy = null
    }

    OverlayPage(
        visible = state.overlay == ShellOverlay.Compare,
        onBack = { state.closeOverlay() },
    ) {
        LaunchedEffect(state.overlay) {
            if (state.overlay == ShellOverlay.Compare) compareTimetables = CompareRepository.load(context)
        }
        CompareScreen(
            timetables = timetableInfos,
            compareTimetables = compareTimetables,
            sectionsPerDay = settings.sectionsPerDay,
            totalWeeks = settings.totalWeeks,
            defaultWeek = maxOf(
                1,
                WeekCalculator.currentWeek(settings.semesterStartDate, LocalDate.now()),
            ),
            loadEntries = { id ->
                scheduleRepo.observeAllEntries(id).first()
            },
            onPickImage = {
                compareImagePicker.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onDeleteCompare = { id ->
                scope.launch {
                    compareTimetables = CompareRepository.remove(context, id)
                    Haptics.heavy(context)
                    showSnackbar("已删除对比课表")
                }
            },
            onBack = { state.closeOverlay() },
        )
        // ---- 截图识别校正（三级页）：与全部二/三级页统一进出场 + 侧滑返回 ----
        // 退场动画期间 pendingOccupancy 已置空，用 reviewLast 保留内容渲染最后一帧
        val reviewOpen = pendingOccupancy != null
        val reviewLast = remember { mutableStateOf<OccupancyDetection?>(null) }
        if (reviewOpen) reviewLast.value = pendingOccupancy
        AnimatedVisibility(
            visible = reviewOpen,
            enter = pageEnterCloser(),
            exit = pageExitCloser(),
        ) {
            reviewLast.value?.let { det ->
                SwipeBackBox(
                    onBack = { pendingOccupancy = null },
                    enabled = true,
                ) {
                    OccupancyReviewScreen(
                        detection = det,
                        onSave = { name, dayCount, blocks ->
                            pendingOccupancy = null
                            scope.launch {
                                compareTimetables = CompareRepository.add(
                                    context,
                                    CompareTimetable(
                                        CompareRepository.nextId(compareTimetables),
                                        name, dayCount, blocks,
                                    ),
                                )
                                Haptics.click(context)
                                showSnackbar("已添加对比课表「" + name + "」")
                            }
                        },
                        onCancel = { pendingOccupancy = null },
                    )
                }
            }
        }
    }
}

/** 教务网页导入全屏覆盖页：学校 → 适配器 → WebView。 */
@Composable
internal fun WebImportOverlay(
    state: AppShellState,
    uiState: TimetableUiState,
    timetables: List<TimetableInfo>,
    defaultStartMillis: Long,
    defaultTotalWeeks: Int,
) {
    val close = {
        state.closeOverlay()
        uiState.importSuggestedName = ""
    }
    OverlayPage(
        visible = state.overlay == ShellOverlay.WebImport,
        onBack = close,
    ) {
        WebImportFlow(
            timetables = timetables,
            defaultStartMillis = defaultStartMillis,
            defaultTotalWeeks = defaultTotalWeeks,
            suggestedTimetableName = uiState.importSuggestedName.takeIf { it.isNotBlank() },
            onClose = close,
        )
    }
}

/** 关于页 / 隐私政策页。 */
@Composable
internal fun AboutOverlay(state: AppShellState) {
    OverlayPage(
        visible = state.overlay == ShellOverlay.About,
        onBack = { state.closeOverlay() },
    ) {
        AboutPage(
            versionName = BuildConfig.VERSION_NAME,
            onBack = { state.closeOverlay() },
        )
    }
}

@Composable
internal fun PrivacyOverlay(state: AppShellState) {
    OverlayPage(
        visible = state.overlay == ShellOverlay.Privacy,
        onBack = { state.closeOverlay() },
    ) {
        PrivacyPage(
            onBack = { state.closeOverlay() },
        )
    }
}
