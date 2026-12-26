package com.buguake.timetable.ui.theme

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.GraphicsLayerScope
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import androidx.compose.runtime.snapshotFlow
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sign

/**
 * 贴纸交互物理（纯 Compose，零新依赖）。
 *
 * 与 `AppMotion` 的分工：`AppMotion` 只放 `FiniteAnimationSpec`；
 * 这里是「修饰符 / 曲线 / 挂起等待」这类不是规格的东西，避免把两套语义混在一个文件里。
 */

/**
 * 越界阻尼：超出边界后的位移按指数饱和——越拉越沉，但永远拉得动，松手弹回。
 * 只作用于**展示位置**；真源仍然只落在合法范围内。
 */
fun rubberBand(over: Float, limit: Float): Float {
    if (over == 0f || limit <= 0f) return 0f
    return limit * (1f - exp(-abs(over) / limit)) * sign(over)
}

/**
 * 速度形变：贴纸沿运动方向被拉长、垂直方向被压扁。
 * X/Y 增益刻意不等（0.75 / 0.25）——机械动画等比形变，手绘是不对称的。
 *
 * [velocity] 必须是**已平滑**的速度（拖动事件里的瞬时速度会跟着帧抖）。
 * reduced-motion 时完全不形变：动画停住后不能残留歪姿。
 */
fun GraphicsLayerScope.stretchByVelocity(
    velocity: Float,
    gainAlong: Float = 0.75f,
    gainAcross: Float = 0.25f,
    limit: Float = 0.12f,
) {
    if (!AppMotion.enabled) return
    scaleX /= 1f - (velocity * gainAlong).coerceIn(-limit, limit)
    scaleY /= 1f - (velocity * gainAcross).coerceIn(-limit, limit)
}

/**
 * 等位置弹簧接近目标（阈值按量程比例取），用于「按压保持到落位」：
 * 元素带着按压力飞到落点，落定瞬间才回弹。
 */
suspend fun awaitSettle(
    value: () -> Float,
    target: Float,
    range: Float,
    timeoutMs: Long = 700,
) {
    val threshold = (range * 0.025f).coerceAtLeast(0.002f)
    withTimeoutOrNull(timeoutMs) {
        snapshotFlow(value).filter { abs(it - target) < threshold }.first()
    }
}

/**
 * 原始速度 → 归一化速度（约 -0.4..0.4）→ 再交给 [smoothVelocity] 过一条弹簧。
 * 直接用 VelocityTracker 的瞬时值会让形变跟着帧抖。
 */
@Composable
fun smoothVelocity(raw: Float): Float {
    val v by animateFloatAsState(
        targetValue = raw,
        animationSpec = if (AppMotion.enabled) {
            androidx.compose.animation.core.spring(
                dampingRatio = 0.7f,
                stiffness = androidx.compose.animation.core.Spring.StiffnessMedium,
            )
        } else {
            androidx.compose.animation.core.snap()
        },
        label = "smoothVelocity",
    )
    return v
}
