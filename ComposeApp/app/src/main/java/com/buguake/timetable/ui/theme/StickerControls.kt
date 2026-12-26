package com.buguake.timetable.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * 贴纸设计系统 · 控件：按钮、chip、输入框。
 */

/** 贴纸按钮变体。 */
enum class StickerButtonVariant { Primary, Secondary, Danger }

/** 贴纸按钮：14dp 圆角 + 墨线描边 + 2dp 硬投影 + 按压回弹，最小高度 48dp。 */
@Composable
fun StickerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    variant: StickerButtonVariant = StickerButtonVariant.Primary,
    icon: ImageVector? = null,
) {
    val cs = MaterialTheme.colorScheme
    val bg: Color
    val fg: Color
    when (variant) {
        StickerButtonVariant.Primary -> {
            bg = cs.primary
            fg = cs.onPrimary
        }
        StickerButtonVariant.Secondary -> {
            bg = cs.surfaceContainerLowest
            fg = cs.onSurface
        }
        StickerButtonVariant.Danger -> {
            bg = cs.error
            fg = cs.onError
        }
    }
    val shape = StickerShapeButton
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by androidx.compose.animation.core.animateFloatAsState(
        targetValue = if (pressed && enabled) 0.965f else 1f,
        animationSpec = AppMotion.spatialFast(),
        label = "stickerButtonPress",
    )
    val container = if (enabled) bg else cs.surfaceContainerHigh
    val content = if (enabled) fg else cs.onSurfaceVariant.copy(alpha = 0.7f)
    val border = if (enabled) stickerBorderColor() else cs.outlineVariant
    Box(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .heightIn(min = 48.dp)
            .stickerShadow(
                shape = shape,
                offsetDp = if (enabled) 2f else 0f,
                inkColor = if (enabled) stickerShadowColor() else Color.Transparent,
            )
            .clip(shape)
            .background(container)
            .border(1.5.dp, border, shape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            if (icon != null) {
                Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(
                text,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = content,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * 贴纸选择 chip：选中 = 品牌底 + 荧光字 + 实线墨边；未选 = 白纸底 + 虚线淡边。
 * 外层点击区保持 48dp 高，视觉药丸 36dp。
 */
@Composable
fun StickerChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    modifierInner: Modifier = Modifier,
) {
    val cs = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val bg = if (selected) cs.secondaryContainer else cs.surfaceContainerLowest
    val fg = if (selected) cs.onSecondaryContainer else cs.onSurface
    val pill = StickerShapePill
    Box(
        modifier = modifier
            .heightIn(min = 48.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .selectable(
                selected = selected,
                enabled = enabled,
                role = Role.Checkbox,
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .padding(vertical = 4.dp)
            .then(modifierInner),
        contentAlignment = Alignment.Center,
    ) {
        val borderColor = if (selected) stickerBorderColor() else cs.outlineVariant
        val shape = pill
        Box(
            modifier = Modifier
                .heightIn(min = 36.dp)
                .then(
                    if (selected) {
                        Modifier
                            .stickerShadow(shape, offsetDp = 1.5f, inkColor = stickerShadowColor())
                            .clip(shape)
                            .background(bg)
                            .border(1.5.dp, borderColor, shape)
                    } else {
                        Modifier
                            .clip(shape)
                            .background(bg)
                            .drawBehind {
                                drawRoundRect(
                                    color = borderColor,
                                    topLeft = Offset.Zero,
                                    size = Size(size.width, size.height),
                                    cornerRadius = CornerRadius(size.height / 2f),
                                    style = Stroke(
                                        width = 1.25.dp.toPx(),
                                        pathEffect = PathEffect.dashPathEffect(
                                            floatArrayOf(5.dp.toPx(), 4.dp.toPx()),
                                        ),
                                    ),
                                )
                            }
                    },
                )
                .padding(horizontal = 14.dp, vertical = 7.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** 贴纸输入框：纸色内底 + 1.5dp 墨线描边（聚焦时品牌色），支持前置图标与占位文案。 */
@Composable
fun StickerTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    singleLine: Boolean = true,
    enabled: Boolean = true,
    leadingIcon: ImageVector? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    isError: Boolean = false,
    textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    minHeight: Dp = if (singleLine) 52.dp else 96.dp,
) {
    val cs = MaterialTheme.colorScheme
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = StickerShapeButton
    val borderColor = when {
        isError -> cs.error
        focused -> cs.primary
        else -> cs.outline
    }
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier,
        enabled = enabled,
        singleLine = singleLine,
        textStyle = textStyle.copy(color = cs.onSurface),
        cursorBrush = SolidColor(cs.primary),
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        visualTransformation = visualTransformation,
        interactionSource = interaction,
        decorationBox = { inner ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = minHeight)
                    .clip(shape)
                    .background(cs.surfaceContainerLow)
                    .border(1.5.dp, borderColor, shape)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = if (singleLine) Alignment.CenterVertically else Alignment.Top,
            ) {
                if (leadingIcon != null) {
                    Icon(
                        leadingIcon,
                        contentDescription = null,
                        tint = if (focused) cs.primary else cs.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) {
                        Text(
                            placeholder,
                            style = textStyle,
                            color = cs.onSurfaceVariant.copy(alpha = 0.75f),
                            maxLines = if (singleLine) 1 else 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    inner()
                }
                if (trailingIcon != null) {
                    Spacer(Modifier.width(8.dp))
                    trailingIcon()
                }
            }
        },
    )
}
