package com.buguake.timetable.ui.mine

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.buguake.timetable.data.ScheduleSettings
import com.buguake.timetable.ui.theme.*

/** 我的 · 二级页「显示与样式」：显示开关 + 纸面背景 + 外观（深色模式 / 主题色）。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MineDisplayPage(
    settings: ScheduleSettings,
    onSetShowWeekend: (Boolean) -> Unit,
    onSetShowNonCurrentWeek: (Boolean) -> Unit,
    onSetShowTeacherOnBlock: (Boolean) -> Unit,
    onSetShowLocationOnBlock: (Boolean) -> Unit,
    onSetShowExamsOnHome: (Boolean) -> Unit,
    onSetMotionTilt: (Boolean) -> Unit,
    onRequestMoveScope: () -> Unit,
    onPickBackground: () -> Unit,
    onRequestClearBackground: () -> Unit,
    onSetDarkMode: (String) -> Unit,
    onSetThemeColor: (String, Int, Int) -> Unit,
) {
    val context = LocalContext.current
        StickerSectionHeader("显示")
        StickerCard(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                SwitchRow("显示周末", settings.showWeekend, onSetShowWeekend, Modifier.padding(horizontal = 16.dp))
                CardDivider()
                SwitchRow(
                    "显示非本周课程（淡化）",
                    settings.showNonCurrentWeek,
                    onSetShowNonCurrentWeek,
                    Modifier.padding(horizontal = 16.dp),
                )
                CardDivider()
                SwitchRow(
                    "课程块显示教师",
                    settings.showTeacherOnBlock,
                    onSetShowTeacherOnBlock,
                    Modifier.padding(horizontal = 16.dp),
                )
                CardDivider()
                SwitchRow(
                    "课程块显示地点",
                    settings.showLocationOnBlock,
                    onSetShowLocationOnBlock,
                    Modifier.padding(horizontal = 16.dp),
                )
                CardDivider()
                SwitchRow(
                    "首页显示考试",
                    settings.showExamsOnHome,
                    onSetShowExamsOnHome,
                    Modifier.padding(horizontal = 16.dp),
                )
                CardDivider()
                SwitchRow(
                    "纸面受力微动",
                    settings.motionTilt,
                    onSetMotionTilt,
                    Modifier.padding(horizontal = 16.dp),
                )
                CardDivider()
                ActionRow(
                    "长按移动课程范围",
                    subtitle = "拖动课程块调整时间时的作用范围",
                    trailing = when (settings.moveScope) {
                        com.buguake.timetable.data.SettingsRepository.MOVE_SCOPE_THIS_WEEK -> "仅本周"
                        com.buguake.timetable.data.SettingsRepository.MOVE_SCOPE_REST -> "以后每周"
                        else -> "每次询问"
                    },
                ) { onRequestMoveScope() }
                CardDivider()
                Column(
                    Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column {
                        Text("纸面背景图片（可选）", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            if (settings.customBgPath.isBlank()) "未设置" else "已设置",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        StickerButton(
                            text = if (settings.customBgPath.isBlank()) "选择背景图片" else "更换背景图片",
                            onClick = onPickBackground,
                            variant = StickerButtonVariant.Secondary,
                            modifier = Modifier.weight(1f),
                        )
                        if (settings.customBgPath.isNotBlank()) {
                            StickerButton(
                                text = "清除背景",
                                onClick = { onRequestClearBackground() },
                                variant = StickerButtonVariant.Secondary,
                            )
                        }
                    }
                }
            }
        }

    // ---- 外观：主题色相关 ----
        StickerSectionHeader("外观")
        StickerCard(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
                Text(
                    "深色模式",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Spacer(Modifier.height(4.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 16.dp),
                ) {
                    StickerChip(
                        label = "跟随系统",
                        selected = settings.darkMode == "system",
                        onClick = {
                            Haptics.tick(context)
                            // 先抓图再切主题：新主题从手指按下那一点长出来（关动画时自动退化为硬切）
                            com.buguake.timetable.ui.theme.ThemeReveal.captureThen {
                                onSetDarkMode("system")
                            }
                        },
                    )
                    StickerChip(
                        label = "亮色",
                        selected = settings.darkMode == "light",
                        onClick = {
                            Haptics.tick(context)
                            com.buguake.timetable.ui.theme.ThemeReveal.captureThen {
                                onSetDarkMode("light")
                            }
                        },
                    )
                    StickerChip(
                        label = "暗色",
                        selected = settings.darkMode == "dark",
                        onClick = {
                            Haptics.tick(context)
                            com.buguake.timetable.ui.theme.ThemeReveal.captureThen {
                                onSetDarkMode("dark")
                            }
                        },
                    )
                }

                Spacer(Modifier.height(8.dp))
                Text(
                    "主题色",
                    style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Spacer(Modifier.height(4.dp))
                // 只换品牌色与高亮色：纸面 / 卡片面 / 墨色 / 描边保持贴纸 token（见 ui/theme/ThemeColor.kt）
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(horizontal = 16.dp),
                ) {
                    StickerChip(
                        label = "贴纸原色",
                        selected = settings.themeColorMode == THEME_COLOR_DEFAULT,
                        onClick = {
                            Haptics.tick(context)
                            onSetThemeColor(
                                THEME_COLOR_DEFAULT,
                                settings.themeSeedColor,
                                settings.themeTextColor,
                            )
                        },
                    )
                    // 壁纸取色要 Android 12+；低版本直接不提供该选项
                    if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                        StickerChip(
                            label = "跟随系统",
                            selected = settings.themeColorMode == THEME_COLOR_SYSTEM,
                            onClick = {
                                Haptics.tick(context)
                                onSetThemeColor(
                                    THEME_COLOR_SYSTEM,
                                    settings.themeSeedColor,
                                    settings.themeTextColor,
                                )
                            },
                        )
                    }
                    StickerChip(
                        label = "自定义",
                        selected = settings.themeColorMode == THEME_COLOR_CUSTOM,
                        onClick = {
                            Haptics.tick(context)
                            // 首次切到自定义：预填贴纸原色 + 它的推荐文字色，而不是从纯红开始
                            val pair = themePairOrDefault(
                                settings.themeSeedColor,
                                settings.themeTextColor,
                            )
                            onSetThemeColor(THEME_COLOR_CUSTOM, pair.first, pair.second)
                        },
                    )
                }
                if (settings.themeColorMode == THEME_COLOR_CUSTOM) {
                    ThemeColorPicker(
                        brandColor = settings.themeSeedColor,
                        textColor = settings.themeTextColor,
                        onBrand = {
                            onSetThemeColor(THEME_COLOR_CUSTOM, it, settings.themeTextColor)
                        },
                        onText = {
                            onSetThemeColor(THEME_COLOR_CUSTOM, settings.themeSeedColor, it)
                        },
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }
        }
}

/** 我的 · 二级页「日历与导出」。 */
@Composable
internal fun MineCalendarPage(
    entryCount: Int,
    onSyncCalendar: () -> Unit,
    onClearCalendar: () -> Unit,
    onExportIcs: () -> Unit,
) {
        StickerSectionHeader("系统日历")
        StickerCard(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                ActionRow(
                    "同步到系统日历",
                    if (entryCount > 0) "写入「不挂科课表」" else "请先导入或添加课程",
                    enabled = entryCount > 0,
                ) { onSyncCalendar() }
                CardDivider()
                ActionRow("清空课程日历", "仅删除本应用写入的课程", danger = true) { onClearCalendar() }
                CardDivider()
                ActionRow(
                    "导出 .ics 文件",
                    if (entryCount > 0) "供其他日历应用导入" else "请先导入或添加课程",
                    enabled = entryCount > 0,
                ) { onExportIcs() }
            }
        }
}

/** 我的 · 二级页「数据管理」。 */
@Composable
internal fun MineDataPage(
    settings: ScheduleSettings,
    courseCount: Int,
    entryCount: Int,
    onRequestClearData: () -> Unit,
) {
        StickerSectionHeader("数据")
        StickerCard(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.fillMaxWidth()) {
                Text(
                    "当前《${settings.timetableName.ifBlank { "我的课表" }}》：$courseCount 门课程 · $entryCount 条排课",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
                CardDivider()
                ActionRow("清除当前课表", "删除当前课表全部课程与排课，不可恢复", danger = true) {
                    onRequestClearData()
                }
            }
        }
}

/** 我的 · 二级页「导入源仓库」。 */
@Composable
internal fun MineRepoPage(onShowSnackbar: (String) -> Unit) {
    RepoSettingsContent(onShowSnackbar = onShowSnackbar)
}
