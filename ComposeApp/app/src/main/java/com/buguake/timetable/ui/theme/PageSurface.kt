package com.buguake.timetable.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * 二级页 / 覆盖页是否透出自定义背景图。
 *
 * 由 AppShell 顶层按“自定义背景已启用且已选图”提供一次，页面壳只读本 CompositionLocal，
 * 不再把 `glass` 布尔参数层层透传到每个页面。
 */
val LocalPageTranslucent = staticCompositionLocalOf { false }

/** 页面纸面底色：自定义背景透出时透明，否则使用当前主题纸面 surface。 */
@Composable
fun pageSurfaceColor(): Color =
    if (LocalPageTranslucent.current) Color.Transparent else MaterialTheme.colorScheme.surface
