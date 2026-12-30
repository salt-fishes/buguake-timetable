package com.buguake.timetable.ui.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.buguake.timetable.ui.theme.AppMotion
import com.buguake.timetable.ui.theme.CampusIcon
import com.buguake.timetable.ui.theme.Haptics
import com.buguake.timetable.ui.theme.MineIcon
import com.buguake.timetable.ui.theme.StickerCard
import com.buguake.timetable.ui.theme.TimetableIcon
import com.buguake.timetable.ui.theme.TodayIcon
import com.buguake.timetable.ui.theme.rubberBand
import com.buguake.timetable.ui.theme.smoothVelocity
import com.buguake.timetable.ui.theme.stretchByVelocity
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 底部悬浮贴纸岛导航：四页图标 + 跟手滑移选中胶囊 + 速度形变。
 *
 * 二级页 / 覆盖页打开时由外部把 [visible] 置 false，整座岛淡出并让出内容区。
 */
@Composable
fun AppBottomBar(
    visible: Boolean,
    tab: AppTab,
    onSelect: (AppTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    // 拖动速度在胶囊形变与整岛轻推之间共用；由 BottomBarRow 的手势写入
    var barRawVelocity by remember { mutableFloatStateOf(0f) }
    val barVelocity = smoothVelocity(barRawVelocity)
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(AppMotion.effectsFast()),
        exit = fadeOut(AppMotion.effectsFast()),
        modifier = modifier,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 12.dp),
            contentAlignment = Alignment.Center,
        ) {
            val barShape = RoundedCornerShape(28.dp)
            StickerCard(
                shape = barShape,
                shadowOffset = 2.dp,
                modifier = Modifier
                    .padding(horizontal = 24.dp)
                    .fillMaxWidth()
                    .widthIn(max = 320.dp)
                    // 拖动时整座岛向运动方向轻推 ≤4dp（与胶囊拉伸合成「整块被带动」）
                    .graphicsLayer {
                        translationX = (barVelocity / 0.4f).coerceIn(-1f, 1f) * 4.dp.toPx()
                    },
            ) {
                BottomBarRow(
                    tab = tab,
                    onSelect = onSelect,
                    barVelocity = barVelocity,
                    onRawVelocity = { barRawVelocity = it },
                )
            }
        }
    }
}

@Composable
private fun BottomBarRow(
    tab: AppTab,
    onSelect: (AppTab) -> Unit,
    barVelocity: Float,
    onRawVelocity: (Float) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val tabs = AppTab.entries
    // 胶囊位置唯一真源（槽位单位的连续值）。点击、拖动、松手吸附都只写它一个。
    var pillPos by remember { mutableFloatStateOf(tab.ordinal.toFloat()) }
    // 拖动中 / 落位动画中：都阻止「tab 变化」再起一条位移动画
    var dragging by remember { mutableStateOf(false) }
    var settling by remember { mutableStateOf(false) }
    // 抓取点 / 跨槽触感 / 落位协程都只在手势内部使用，不需要参与重组
    val settleJob = remember { arrayOfNulls<Job>(1) }
    // 按压力（0..1）：松手后保持到落位完成才回弹
    val press = remember { Animatable(0f) }
    val velocityTracker = remember { VelocityTracker() }
    // 位置动画的唯一驱动：点击 / 快捷方式跳转改 tab 时滑过去。拖动与落位期间让位。
    LaunchedEffect(tab, dragging, settling) {
        if (dragging || settling) return@LaunchedEffect
        val targetPos = tab.ordinal.toFloat()
        if (abs(pillPos - targetPos) > 0.001f) {
            animate(
                initialValue = pillPos,
                targetValue = targetPos,
                animationSpec = AppMotion.spatial(),
            ) { value, _ -> pillPos = value }
        }
    }
    // 水平内缩 8dp：悬浮岛两端是圆弧，胶囊若顶到槽位边缘会被弧线切到
    BoxWithConstraints(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp)) {
        val slot = maxWidth / tabs.size
        val slotPx = with(LocalDensity.current) { slot.toPx() }
        val pillW = 56.dp
        val pillInsetPx = with(LocalDensity.current) { ((slot - pillW) / 2).toPx() }
        // 滑移胶囊：绘制在图标层【之下】，仅作视觉指示，不拦截点击。
        // 偏移在组合期算好：拖动每帧都重组 → 每帧都会重新放置。
        val pillLeftPx = pillInsetPx + pillPos * slotPx
        Box(
            Modifier
                .align(Alignment.CenterStart)
                .offset { IntOffset(pillLeftPx.roundToInt(), 0) }
                .width(pillW)
                .height(44.dp)
                .graphicsLayer {
                    // 速度形变（沿运动方向拉长、垂直方向压扁）
                    stretchByVelocity(barVelocity)
                    // 按压保持到落位——形变很小，只是「被按住」的证据
                    val p = press.value
                    scaleX *= 1f - 0.02f * p
                    scaleY *= 1f - 0.04f * p
                }
                .clip(MaterialTheme.shapes.large)
                .background(MaterialTheme.colorScheme.secondaryContainer),
        )
        // 图标与胶囊用同一套槽位公式：每槽位宽度 = slot，图标居中，整槽位可点；
        // 横向拖动跟手移动胶囊，点击（未过滑动阈值）仍走各槽位的 clickable。
        fun settleDrag() {
            if (!dragging) return
            val target = pillPos.roundToInt().coerceIn(0, tabs.lastIndex)
            Haptics.tick(context)  // 松手吸附触感
            if (target != tab.ordinal) onSelect(tabs[target])
            // 先立起 settling 再放开 dragging：tab 变化产生的 LaunchedEffect 会直接让位
            settling = true
            dragging = false
            settleJob[0] = scope.launch {
                // 带着按压力飞向落点：位置先到，按压后放
                animate(
                    initialValue = pillPos,
                    targetValue = target.toFloat(),
                    animationSpec = AppMotion.spatialFast(),
                ) { value, _ -> pillPos = value }
                pillPos = target.toFloat()
                onRawVelocity(0f)
                press.animateTo(0f, AppMotion.bouncy())
                settling = false
            }
        }
        Row(
            Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    // 手势内部局部量：不参与重组，也不会被重组丢掉
                    var grabDx = 0f
                    var tickSlot = pillPos.roundToInt()
                    detectHorizontalDragGestures(
                        onDragStart = { down ->
                            settleJob[0]?.cancel()
                            dragging = true
                            settling = false
                            velocityTracker.resetTracking()
                            // 抓取点 = 手指落在胶囊内的横向偏移
                            grabDx = down.x - (pillInsetPx + pillPos * slotPx)
                            tickSlot = pillPos.roundToInt()
                            scope.launch { press.animateTo(1f, AppMotion.bouncy()) }
                            Haptics.tick(context)  // 拖动开始轻震
                        },
                        onDragEnd = { settleDrag() },
                        onDragCancel = { settleDrag() },
                    ) { change, _ ->
                        change.consume()
                        // 逐帧由手指绝对位置反算胶囊位置：slop 判定之前的那段位移也一并算进来
                        val raw = (change.position.x - grabDx - pillInsetPx) / slotPx
                        val lo = 0f
                        val hi = tabs.lastIndex.toFloat()
                        // 越界阻尼——两端拉出去越拉越沉，松手弹回；真源仍钳在合法槽位
                        val over = when {
                            raw < lo -> raw - lo
                            raw > hi -> raw - hi
                            else -> 0f
                        }
                        pillPos = if (AppMotion.enabled) {
                            raw - over + rubberBand(over, limit = 0.15f)
                        } else {
                            raw.coerceIn(lo, hi)
                        }
                        // 速度取「槽位/秒」再除以 10 归一化，形变幅度上限 12%
                        velocityTracker.addPosition(change.uptimeMillis, change.position)
                        val vx = velocityTracker.calculateVelocity().x
                        onRawVelocity((vx / slotPx / 10f).coerceIn(-0.4f, 0.4f))
                        // 拖动每跨过一个槽位：轻震一格
                        val hoveredSlot = pillPos.roundToInt().coerceIn(0, tabs.lastIndex)
                        if (hoveredSlot != tickSlot && hoveredSlot in tabs.indices) {
                            tickSlot = hoveredSlot
                            Haptics.tick(context)
                        }
                    }
                },
        ) {
            tabs.forEachIndexed { i, item ->
                // 选中图标轻微放大回弹（软弹规格，与胶囊位移弹簧错拍收尾）
                val iconScale by animateFloatAsState(
                    targetValue = if (tab == item) 1.15f else 1f,
                    animationSpec = AppMotion.bouncy(),
                    label = "tabScale$i",
                )
                // 选中/未选颜色平滑过渡
                val tabTint by animateColorAsState(
                    targetValue = if (tab == item) MaterialTheme.colorScheme.onSecondaryContainer
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = AppMotion.effects(),
                    label = "tabTint$i",
                )
                Box(
                    Modifier
                        .width(slot)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,  // 底栏去水波纹
                        ) {
                            onSelect(item)
                            Haptics.tick(context)  // 页签切换轻震
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
                    ) {
                        Icon(
                            item.icon,
                            contentDescription = null,
                            tint = tabTint,
                            modifier = Modifier
                                .size(20.dp)
                                .graphicsLayer {
                                    scaleX = iconScale
                                    scaleY = iconScale
                                },
                        )
                        Text(
                            item.label,
                            fontSize = 10.sp,
                            lineHeight = 12.sp,
                            fontWeight = if (tab == item) FontWeight.SemiBold else FontWeight.Normal,
                            color = tabTint,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

private val AppTab.icon: ImageVector
    get() = when (this) {
        AppTab.Timetable -> TimetableIcon
        AppTab.Today -> TodayIcon
        AppTab.Campus -> CampusIcon
        AppTab.Mine -> MineIcon
    }
