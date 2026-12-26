package com.buguake.timetable.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * 贴纸设计系统 · 弹层与页头：底部弹层、贴纸对话框、二级页页头、分区小标题。
 */

/** 贴纸底部弹层：卡片面 + 24dp 顶角 + 纸绘拖柄（描边会与 M3 弹层自身布局错位成横线，故不画外框）。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StickerBottomSheet(
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    /** 长表单传 true：直接全展开，配合「标题/底部按钮固定 + 主体滚动」不会把按钮藏到半展开区外。 */
    skipPartiallyExpanded: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val cs = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = skipPartiallyExpanded)
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        modifier = modifier,
        sheetState = sheetState,
        shape = shape,
        containerColor = cs.surfaceContainerLowest,
        contentColor = cs.onSurface,
        tonalElevation = 0.dp,
        scrimColor = Color.Black.copy(alpha = 0.45f),
        dragHandle = {
            Box(
                Modifier
                    .padding(top = 10.dp, bottom = 4.dp)
                    .size(width = 44.dp, height = 4.dp)
                    .clip(StickerShapePill)
                    .background(cs.outlineVariant),
            )
        },
        content = content,
    )
}

/**
 * 贴纸风对话框：纸面卡片 + 墨线描边 + 硬投影；正文区可滚动、底部按钮固定。
 * 用于确认 / 提示 / 轻量表单，替代 M3 默认 AlertDialog 外观。
 * 纯不可逆操作传 danger = true 使用红色主按钮。
 */
@Composable
fun StickerDialog(
    onDismissRequest: () -> Unit,
    title: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    text: String? = null,
    confirmText: String = "确定",
    dismissText: String? = "取消",
    onDismiss: (() -> Unit)? = null,
    danger: Boolean = false,
    confirmEnabled: Boolean = true,
    dismissEnabled: Boolean = true,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            StickerCard(
                modifier = modifier.fillMaxWidth(),
                shape = StickerShapeLarge,
                shadowOffset = 4.dp,
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                ) {
                    Column(
                        Modifier
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState()),
                    ) {
                        Text(
                            title,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (text != null) {
                            Text(
                                text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                        if (content != null) {
                            Column(Modifier.padding(top = 12.dp), content = content)
                        }
                    }
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .padding(top = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (dismissText != null) {
                            StickerButton(
                                text = dismissText,
                                onClick = { onDismiss?.invoke() ?: onDismissRequest() },
                                enabled = dismissEnabled,
                                variant = StickerButtonVariant.Secondary,
                                modifier = Modifier.weight(1f),
                            )
                        }
                        StickerButton(
                            text = confirmText,
                            onClick = onConfirm,
                            enabled = confirmEnabled,
                            variant = if (danger) StickerButtonVariant.Danger else StickerButtonVariant.Primary,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

/** 次级/三级页统一页头：返回 + 标题 + 右侧动作。 */
@Composable
fun PageTopBar(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    statusBarPadding: Boolean = false,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (statusBarPadding) Modifier.statusBarsPadding() else Modifier)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack, modifier = Modifier.size(48.dp)) {
                Icon(SketchArrowBack, contentDescription = "返回")
            }
        }
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .padding(start = if (onBack != null) 4.dp else 12.dp),
        )
        Row(verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

/** 分区小标题（「常用」「更多设置」「外观」…）。 */
@Composable
fun StickerSectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        modifier = modifier.padding(top = 8.dp),
    )
}
