package com.buguake.timetable.ui.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import com.buguake.timetable.ui.theme.SwipeBackBox
import com.buguake.timetable.ui.theme.pageEnterCloser
import com.buguake.timetable.ui.theme.pageExitCloser
import com.buguake.timetable.ui.theme.pageSurfaceColor

/**
 * 二级覆盖页容器：Expressive 转场（淡入 + 轻微上滑 + 缩放进入，快速淡出退场）。
 *
 * 内容外罩全屏触摸拦截层——主界面已常驻组合（alpha 0），挡住穿透到课表格子的误触；
 * 拦截层随动画一同出现/消失，退场期间也不会漏点。
 */
@Composable
internal fun OverlayPage(
    visible: Boolean,
    onBack: (() -> Unit)? = null,
    /** 内部还有更深的页面步骤时置 false，让内层侧滑返回优先。 */
    swipeBackEnabled: Boolean = true,
    content: @Composable () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        // 统一转场：深度缩放 + 淡切（进入迎面放大、退出缩回淡出，与各二/三级页一致）
        enter = pageEnterCloser(),
        exit = pageExitCloser(),
    ) {
        // 覆盖页自带纸面/透底背景：主 Scaffold 在覆盖页打开时 alpha 淡隐，
        // 不能依赖它的 containerColor，否则未自绘背景的页面（如课程提醒）会透出系统窗口底色
        Box(Modifier.fillMaxSize().background(pageSurfaceColor())) {
            // 拦截层必须垫在内容【下方】（兄弟节点而非父布局）：
            // 作为父布局会在主传递中先于页面滚动消费事件，导致二级页拖不动；
            // 作为下方兄弟，页面滚动手势优先命中，空白处的点击才落进拦截层，
            // 不会穿透到 alpha 0 的主界面
            Box(
                Modifier
                    .matchParentSize()
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                awaitPointerEvent().changes.forEach { change ->
                                    if (change.pressed) change.consume()
                                }
                            }
                        }
                    }
            )
            SwipeBackBox(
                onBack = { onBack?.invoke() },
                enabled = visible && onBack != null && swipeBackEnabled,
            ) {
                content()
            }
        }
    }
}
