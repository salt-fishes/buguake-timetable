package com.buguake.timetable.ui.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue

/** 底部导航四大主页面。 */
enum class AppTab(val label: String) {
    Timetable("课表"),
    Today("今日"),
    Campus("校园"),
    Mine("我的"),
}

/** 由 AppShell 托管的全屏覆盖页（同一时刻最多一个）。 */
enum class ShellOverlay {
    TimetableManage,
    WidgetBind,
    SectionTimes,
    Reminders,
    Compare,
    WebImport,
    About,
    Privacy,
}

/**
 * 应用外壳导航状态：主 Tab + 覆盖页 + 二级页底栏隐藏标记。
 *
 * 覆盖页显隐、底栏显隐、快捷方式收起二级页全部由这里派生，新增覆盖页无需再手写
 * 布尔白名单；系统返回只需关闭当前覆盖页。
 */
@Stable
class AppShellState(
    initialTab: AppTab = AppTab.Timetable,
    initialOverlay: ShellOverlay? = null,
) {
    var tab by mutableStateOf(initialTab)
    var overlay by mutableStateOf(initialOverlay)

    /** 校园 tab 内是否处于功能二级页（由 CampusScreen 回报）。 */
    var campusSubpageActive by mutableStateOf(false)

    /** 我的 tab 内是否处于二级设置页（由 MineScreen 回报）。 */
    var mineDetailActive by mutableStateOf(false)

    val overlayShown: Boolean get() = overlay != null

    val bottomBarVisible: Boolean
        get() = overlay == null && !campusSubpageActive && !mineDetailActive

    fun openOverlay(target: ShellOverlay) {
        overlay = target
    }

    fun closeOverlay() {
        overlay = null
    }

    /** 收起所有覆盖页与二级页（快捷方式直达前使用，回到干净的一级界面）。 */
    fun dismissSecondary() {
        overlay = null
        campusSubpageActive = false
        mineDetailActive = false
    }

    companion object {
        val Saver = listSaver<AppShellState, Any>(
            save = { listOf(it.tab.name, it.overlay?.name ?: "") },
            restore = { values ->
                val tab = runCatching { AppTab.valueOf(values[0] as String) }
                    .getOrDefault(AppTab.Timetable)
                val overlayName = values[1] as String
                val overlay = overlayName
                    .takeIf { it.isNotEmpty() }
                    ?.let { runCatching { ShellOverlay.valueOf(it) }.getOrNull() }
                AppShellState(tab, overlay)
            },
        )
    }
}

@Composable
fun rememberAppShellState(): AppShellState =
    rememberSaveable(saver = AppShellState.Saver) { AppShellState() }
