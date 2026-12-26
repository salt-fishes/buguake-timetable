package com.buguake.timetable.widget

import android.content.Context
import android.content.res.Configuration
import com.buguake.timetable.R
import com.buguake.timetable.data.SettingsRepository

/**
 * 小组件配色：贴纸设计系统亮 / 暗两套 token（与 App 内 Color.kt 同源）。
 *
 * RemoteViews 无法传 Drawable 对象，背景用 setBackgroundResource 在
 * 两个预置 drawable 间切换（实色贴纸面 + 墨线描边 + 16dp 圆角）；
 * 文字色直接 setTextColor 程序化写入。深浅色跟随应用内深色模式设置（system/light/dark）。
 */
object WidgetTheme {

    /** 一套配色：背景资源 + 三级文字色。 */
    data class Palette(
        val backgroundRes: Int,
        val textPrimary: Int,
        val textSecondary: Int,
        val accent: Int,
    )

    // 亮色：Ink #2D2A45 / InkDim #6B6685 / Brand #333464
    private const val L_PRIMARY = 0xFF2D2A45.toInt()
    private const val L_SECONDARY = 0xFF6B6685.toInt()
    private const val L_ACCENT = 0xFF333464.toInt()
    // 暗色：InkDark #E3DEE9 / InkDimDark #A9A3BE / DarkPrimary #C5C4F2
    private const val D_PRIMARY = 0xFFE3DEE9.toInt()
    private const val D_SECONDARY = 0xFFA9A3BE.toInt()
    private const val D_ACCENT = 0xFFC5C4F2.toInt()

    fun resolve(context: Context): Palette {
        val settings = SettingsRepository.getInstance(context).current
        val dark = when (settings.darkMode) {
            "light" -> false
            "dark" -> true
            else -> (context.resources.configuration.uiMode and
                Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        }
        // 小组件为 RemoteViews，无法实现液态玻璃；统一纯色背景
        return when {
            dark -> Palette(R.drawable.widget_bg_dark, D_PRIMARY, D_SECONDARY, D_ACCENT)
            else -> Palette(R.drawable.widget_bg, L_PRIMARY, L_SECONDARY, L_ACCENT)
        }
    }
}
