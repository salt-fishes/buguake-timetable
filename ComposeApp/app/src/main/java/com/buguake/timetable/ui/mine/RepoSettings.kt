package com.buguake.timetable.ui.mine

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.buguake.timetable.ui.theme.SketchAdd
import com.buguake.timetable.ui.theme.SketchCheck
import com.buguake.timetable.ui.theme.SketchRefresh
import com.buguake.timetable.ui.theme.SketchSend
import com.buguake.timetable.ui.theme.SketchTrash
import com.buguake.timetable.ui.theme.StickerBadge
import com.buguake.timetable.ui.theme.StickerButton
import com.buguake.timetable.ui.theme.StickerButtonVariant
import com.buguake.timetable.ui.theme.StickerCard
import com.buguake.timetable.ui.theme.StickerDialog
import com.buguake.timetable.ui.theme.StickerIconTile
import com.buguake.timetable.ui.theme.StickerSectionCard
import com.buguake.timetable.ui.theme.StickerSectionHeader
import com.buguake.timetable.ui.theme.StickerTextField
import com.buguake.timetable.ui.theme.coursePaletteColors
import com.buguake.timetable.ui.theme.stickerBorderColor
import com.buguake.timetable.ui.theme.stickerCardColor
import com.buguake.timetable.webimport.RepoDescriptor
import com.buguake.timetable.webimport.RepoStore
import com.buguake.timetable.webimport.SchoolIndexStore
import kotlinx.coroutines.launch

/**
 * 「我的 → 导入源仓库」设置页：选择适配器脚本与学校索引的来源仓库。
 *
 * - 预置：拾光官方上游（默认，适配最新鲜）与本项目镜像（备用）；
 * - 支持添加自定义仓库（owner/name 或 GitHub 网址），可删除；
 * - 缓存按仓库隔离，切换后立即刷新该仓库索引，进入导入页时也会后台刷新。
 */
@Composable
fun RepoSettingsContent(
    onShowSnackbar: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repoStore = remember { RepoStore.getInstance(context) }
    val indexStore = remember { SchoolIndexStore.getInstance(context) }

    var choices by remember { mutableStateOf(repoStore.choices()) }
    var selectedId by remember { mutableStateOf(repoStore.selected().id) }
    var input by remember { mutableStateOf("") }
    var inputError by remember { mutableStateOf<String?>(null) }
    var refreshing by remember { mutableStateOf(false) }
    var refreshMsg by remember { mutableStateOf<String?>(null) }
    var cacheTick by remember { mutableIntStateOf(0) }
    var pendingRemoveId by remember { mutableStateOf<String?>(null) }

    val selectedRepo = choices.firstOrNull { it.id == selectedId } ?: repoStore.selected()
    val cachedIndex = remember(selectedId, cacheTick) { indexStore.loadCached() }

    /** 强制刷新当前仓库索引（切换仓库 / 点击刷新共用）。 */
    fun refreshCurrent() {
        if (refreshing) return
        scope.launch {
            refreshing = true
            refreshMsg = null
            indexStore.refresh(force = true)
                .onSuccess {
                    refreshMsg = "已更新：${it.schools.size} 所学校（${it.versionId}）"
                }
                .onFailure { refreshMsg = "刷新失败：${it.message}" }
            refreshing = false
            cacheTick++
        }
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // ---- 当前数据源：状态 / 本地缓存 / 手动刷新 ----
        StickerCard(modifier = Modifier.fillMaxWidth(), shadowOffset = 3.dp) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val (tileBg, tileFg) = coursePaletteColors(0)
                    StickerIconTile(
                        icon = SketchSend,
                        containerColor = tileBg,
                        contentColor = tileFg,
                        size = 46.dp,
                    )
                    Spacer(Modifier.size(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "当前数据源",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            "${selectedRepo.owner}/${selectedRepo.name}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            selectedRepo.label,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                HorizontalDivider(
                    Modifier.padding(vertical = 12.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                )

                if (cachedIndex != null) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                "本地索引缓存",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                "${cachedIndex.schools.size} 所学校",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        StickerBadge("已缓存")
                    }
                    Text(
                        "版本 ${cachedIndex.versionId}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                } else {
                    Text(
                        "尚未缓存学校索引",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "点下方按钮下载当前仓库的学校索引。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }

                Spacer(Modifier.height(12.dp))
                StickerButton(
                    text = if (refreshing) "正在刷新索引…" else "刷新当前仓库索引",
                    onClick = { refreshCurrent() },
                    enabled = !refreshing,
                    icon = SketchRefresh,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (refreshing) {
                    Row(
                        Modifier.padding(top = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(14.dp),
                            strokeWidth = 2.dp,
                        )
                        Spacer(Modifier.size(8.dp))
                        Text(
                            "正在从 ${selectedRepo.owner}/${selectedRepo.name} 拉取最新索引…",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                refreshMsg?.let { msg ->
                    Text(
                        msg,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (msg.startsWith("刷新失败")) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                }
            }
        }

        // ---- 仓库来源：预置官方 / 本项目镜像 / 自定义 ----
        StickerSectionHeader("仓库来源")
        val (selectedBg, selectedFg) = coursePaletteColors(0)
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            choices.forEach { repo ->
                val isPreset = repo.id == RepoDescriptor.OURS.id ||
                    repo.id == RepoDescriptor.OFFICIAL.id
                val selected = repo.id == selectedId
                RepoOptionCard(
                    repo = repo,
                    selected = selected,
                    selectable = !refreshing,
                    onSelect = {
                        if (repo.id != selectedId && !refreshing) {
                            repoStore.select(repo)
                            selectedId = repo.id
                            refreshMsg = null
                            onShowSnackbar("已切换到 ${repo.owner}/${repo.name}，正在刷新索引…")
                            refreshCurrent()
                        }
                    },
                    onRemove = if (isPreset) null else ({ pendingRemoveId = repo.id }),
                    selectedBg = selectedBg,
                    selectedFg = selectedFg,
                )
            }
        }
        Text(
            "适配器脚本与学校索引都从所选仓库下载；切换后立即刷新索引，缓存按仓库隔离。进入导入页时也会自动检查更新。",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp),
        )

        // ---- 添加自定义仓库 ----
        StickerSectionHeader("添加自定义仓库")
        StickerSectionCard {
            Text(
                "支持 owner/name 或 GitHub 仓库网址，仓库需包含学校索引与适配器脚本。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            StickerTextField(
                value = input,
                onValueChange = {
                    input = it
                    inputError = null
                },
                placeholder = "owner/name 或 GitHub 仓库网址",
                isError = inputError != null,
                enabled = !refreshing,
                modifier = Modifier.fillMaxWidth(),
            )
            inputError?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            StickerButton(
                text = "添加仓库",
                variant = StickerButtonVariant.Secondary,
                icon = SketchAdd,
                onClick = {
                    val repo = RepoDescriptor.fromInput(input)
                    when {
                        repo == null ->
                            inputError = "格式不对：请输入 owner/name 或完整 GitHub 网址"
                        choices.any { it.id == repo.id } ->
                            inputError = "该仓库已在列表中"
                        else -> {
                            repoStore.addCustom(repo)
                            choices = repoStore.choices()
                            input = ""
                            onShowSnackbar("已添加 ${repo.owner}/${repo.name}")
                        }
                    }
                },
                enabled = input.isNotBlank() && !refreshing,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }

    pendingRemoveId?.let { id ->
        val repo = choices.firstOrNull { it.id == id }
        StickerDialog(
            onDismissRequest = { pendingRemoveId = null },
            title = "删除自定义仓库",
            text = "将移除自定义仓库 ${repo?.let { "${it.owner}/${it.name}" } ?: ""}；已下载的缓存不会自动清除。",
            confirmText = "删除",
            danger = true,
            onConfirm = {
                pendingRemoveId = null
                repoStore.removeCustom(id)
                choices = repoStore.choices()
                selectedId = repoStore.selected().id
                cacheTick++
            },
        )
    }
}

/** 单个仓库选项：选中态高亮 + 勾选圆标；自定义仓库右侧可删除。 */
@Composable
private fun RepoOptionCard(
    repo: RepoDescriptor,
    selected: Boolean,
    selectable: Boolean,
    onSelect: () -> Unit,
    onRemove: (() -> Unit)?,
    selectedBg: Color,
    selectedFg: Color,
) {
    val cs = MaterialTheme.colorScheme
    val contentColor = if (selected) selectedFg else cs.onSurface
    val subColor = if (selected) selectedFg.copy(alpha = 0.82f) else cs.onSurfaceVariant
    StickerCard(
        onClick = onSelect,
        containerColor = if (selected) selectedBg else stickerCardColor(),
        shadowOffset = if (selected) 3.dp else 2.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = if (onRemove != null) 0.dp else 12.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // 贴纸风选中标记：墨线圆圈 + 选中时品牌底 + 纸绘对勾
            Box(
                Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(if (selected) cs.primary else Color.Transparent)
                    .border(
                        1.5.dp,
                        if (selected) stickerBorderColor() else cs.outlineVariant,
                        CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(
                        SketchCheck,
                        contentDescription = "当前使用",
                        tint = cs.onPrimary,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
            Spacer(Modifier.size(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${repo.owner}/${repo.name}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = contentColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (selected) {
                        Spacer(Modifier.size(6.dp))
                        StickerBadge("使用中")
                    }
                }
                Text(
                    repo.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = subColor,
                )
            }
            if (onRemove != null) {
                IconButton(onClick = onRemove, enabled = selectable) {
                    Icon(
                        SketchTrash,
                        contentDescription = "删除自定义仓库",
                        tint = if (selected) selectedFg else cs.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
