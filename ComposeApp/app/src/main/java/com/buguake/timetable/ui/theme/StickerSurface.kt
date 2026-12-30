package com.buguake.timetable.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 贴纸设计系统 · 表面原语。
 *
 * 统一承载「实色贴纸面 + 1.5dp 墨线描边 + 纵向硬投影」的卡片与贴纸装饰，
 * 全部颜色取自 MaterialTheme 的贴纸 token（见 Color.kt / Theme.kt）。
 */

val StickerShapeLarge = RoundedCornerShape(16.dp)
val StickerShapeButton = RoundedCornerShape(14.dp)
val StickerShapeSmall = RoundedCornerShape(8.dp)
val StickerShapePill = RoundedCornerShape(99.dp)

/** 当前是否暗色主题（以 surface 亮度判断）。 */
@Composable
fun isDarkTheme(): Boolean = MaterialTheme.colorScheme.surface.luminance() < 0.5f

/** 贴纸描边色：亮色 = 墨线；暗色 = 中调灰紫（勾勒可辨但不刺眼）。 */
@Composable
fun stickerBorderColor(): Color = MaterialTheme.colorScheme.outline

/** 贴纸硬投影色：亮色 = 墨线；暗色 = 比纸面更深的暗色（压出层次而非加亮）。 */
@Composable
fun stickerShadowColor(): Color =
    if (isDarkTheme()) ShadowDark else MaterialTheme.colorScheme.outline

/** 硬投影（贴纸语言）：在内容后方偏移 [offsetDp] 处画一圈墨色实心轮廓。 */
internal fun Modifier.stickerShadow(
    shape: Shape,
    offsetDp: Float,
    inkColor: Color,
): Modifier = drawBehind {
    val off = offsetDp.dp.toPx()
    val outline = shape.createOutline(size, layoutDirection, this)
    translate(off, off) {
        when (val o = outline) {
            is androidx.compose.ui.graphics.Outline.Rectangle -> drawRect(inkColor)
            is androidx.compose.ui.graphics.Outline.Rounded ->
                drawPath(androidx.compose.ui.graphics.Path().apply { addRoundRect(o.roundRect) }, inkColor)
            is androidx.compose.ui.graphics.Outline.Generic -> drawPath(o.path, inkColor)
        }
    }
}

/** 贴纸卡片容器色（亮色白纸 / 暗色卡片面）。 */
@Composable
fun stickerCardColor(): Color = MaterialTheme.colorScheme.surfaceContainerLowest

/** 贴纸卡片：实色面 + 1.5dp 墨线 + 2dp 硬投影（可选点击按压回弹）。 */
@Composable
fun StickerCard(
    modifier: Modifier = Modifier,
    shape: Shape = StickerShapeLarge,
    containerColor: Color = stickerCardColor(),
    borderColor: Color = stickerBorderColor(),
    shadowColor: Color = stickerShadowColor(),
    shadowOffset: Dp = 2.dp,
    borderWidth: Dp = 1.5.dp,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed) 0.985f else 1f,
        animationSpec = AppMotion.spatialFast(),
        label = "stickerCardPress",
    )
    val base = modifier
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .stickerShadow(shape, offsetDp = shadowOffset.value, inkColor = shadowColor)
        .clip(shape)
        .background(containerColor)
        .border(borderWidth, borderColor, shape)
    val clickable = if (onClick != null) {
        base.clickable(
            interactionSource = interaction,
            indication = null,
            enabled = enabled,
            role = Role.Button,
            onClick = onClick,
        )
    } else base
    Box(clickable, content = content)
}

/**
 * 贴纸分区卡片：填满宽度的 [StickerCard] + 统一内边距的单列内容。
 * 用于「我的」、提醒、考试设置等页面里的设置/说明分组卡片。
 */
@Composable
fun StickerSectionCard(
    modifier: Modifier = Modifier,
    containerColor: Color = stickerCardColor(),
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    StickerCard(modifier = modifier.fillMaxWidth(), containerColor = containerColor) {
        Column(Modifier.fillMaxWidth().padding(contentPadding), content = content)
    }
}

/** 贴纸小徽章：荧光黄底 + 墨线描边（用于「使用中」「上次」「倒计时」等）。 */
@Composable
fun StickerBadge(
    text: String,
    modifier: Modifier = Modifier,
    containerColor: Color = Highlight,
    contentColor: Color = Ink,
) {
    val shape = StickerShapePill
    Box(
        modifier = modifier
            .stickerShadow(shape, offsetDp = 1.5f, inkColor = stickerShadowColor())
            .clip(shape)
            .background(containerColor)
            .border(1.5.dp, stickerBorderColor(), shape)
            .padding(horizontal = 9.dp, vertical = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = contentColor,
            maxLines = 1,
        )
    }
}

/** 贴纸图标块：粉彩底 + 墨线描边的小方块，用于入口/课程标识。 */
@Composable
fun StickerIconTile(
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .size(size)
            .stickerShadow(shape, offsetDp = 1.5f, inkColor = stickerShadowColor())
            .clip(shape)
            .background(containerColor)
            .border(1.5.dp, stickerBorderColor(), shape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = contentColor, modifier = Modifier.size(size * 0.5f))
    }
}

/** 课程色块（与课表课程块同一套 10 组粉彩色板），供今日页/卡片复用。 */
@Composable
fun coursePaletteColors(colorIndex: Int): Pair<Color, Color> {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    return courseBlockColors(colorIndex, dark)
}
