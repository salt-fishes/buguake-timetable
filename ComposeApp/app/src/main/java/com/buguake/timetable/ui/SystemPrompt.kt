package com.buguake.timetable.ui

import android.content.Context
import android.widget.Toast

/**
 * 全应用轻提示的统一出口：走系统 Toast，浮在窗口最上层，
 * 二级覆盖页、WebView 之上都能看到，不会被页面内容或滚动区遮挡。
 *
 * 需要交互的提示 / 输入 / 单选弹窗使用应用内贴纸风 StickerDialog
 * （WebView 适配脚本回调弹窗见 ImportWebViewScreen 的 Bridge*Dialog）。
 */
object SystemPrompt {

    /** 轻提示（系统 Toast）。空消息直接忽略。 */
    fun toast(context: Context, message: String, long: Boolean = false) {
        if (message.isBlank()) return
        runCatching {
            Toast.makeText(
                context,
                message,
                if (long) Toast.LENGTH_LONG else Toast.LENGTH_SHORT,
            ).show()
        }
    }
}
