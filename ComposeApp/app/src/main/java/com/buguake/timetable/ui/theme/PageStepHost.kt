package com.buguake.timetable.ui.theme

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

/**
 * 二级/三级页统一层级宿主。
 *
 * [depth] 给出每一层级的深度：进入更深一层迎面放大、返回反向缩回（规格统一走 AppMotion）；
 * 每一层包一层 [SwipeBackBox]，顶栏返回、系统返回与右侧滑动手势统一汇入 [onBack]。
 * 校园功能、教务导入、我的二级页等所有多级流程共用这一套页面壳。
 */
@Composable
fun <T> PageStepHost(
    step: T,
    depth: (T) -> Int,
    modifier: Modifier = Modifier,
    swipeBackEnabled: (T) -> Boolean = { depth(it) > 0 },
    onBack: (() -> Unit)? = null,
    label: String = "pageStep",
    content: @Composable (T) -> Unit,
) {
    AnimatedContent(
        targetState = step,
        modifier = modifier,
        transitionSpec = {
            val deeper = depth(targetState) > depth(initialState)
            if (deeper) {
                pageEnterCloser().togetherWith(pageExitFurther())
            } else {
                pageEnterFurther().togetherWith(pageExitCloser())
            }
        },
        label = label,
    ) { current ->
        SwipeBackBox(
            onBack = { onBack?.invoke() },
            enabled = onBack != null && swipeBackEnabled(current),
        ) {
            content(current)
        }
    }
}
