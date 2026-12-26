package com.buguake.timetable.campus.ui

import com.buguake.timetable.ui.theme.*

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

/**
 * 校园 tab 首页：以功能入口列表承载校园相关功能。
 * 新增功能只需在 [CAMPUS_FEATURES] 追加一条，首页与二级页导航自动生效。
 *
 * 二级页（功能页）与三级页（功能页内部页）统一由 [PageStepHost] 提供
 * 进入/退出方向一致的滑动 + 淡入淡出动画；进入二级页时通知外层隐藏悬浮底栏
 * （导入课表 / 考试导入等全屏流程不再被底栏遮挡）。
 */
@Composable
fun CampusScreen(
    showSnackbar: (String) -> Unit,
    onSubpageActive: (Boolean) -> Unit = {},
    /** 「长按应用图标 → 快速开锁」快捷方式序号（>0 时直接进入宿舍开门页并开门）。 */
    openUnlockSeq: Int = 0,
    /** 开门页消费完本次直达请求后回传序号，供上层做一次性放行（防切页/返回重复开门）。 */
    onUnlockConsumed: (Int) -> Unit = {},
    /** 洗衣房小组件/快捷方式直达序号（>0 时直接进入洗衣房功能页）。 */
    openLaundrySeq: Int = 0,
    onLaundryConsumed: (Int) -> Unit = {},
) {
    var activeId by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(activeId) { onSubpageActive(activeId != null) }
    DisposableEffect(Unit) {
        onDispose { onSubpageActive(false) }
    }

    // 快捷方式进入：直达宿舍开门页（页内会用默认门锁自动开门）
    LaunchedEffect(openUnlockSeq) {
        if (openUnlockSeq > 0) activeId = CAMPUS_FEATURES.first().id
    }

    // 洗衣房小组件/快捷方式进入：直达洗衣房（楼栋由缓存自动带出）
    LaunchedEffect(openLaundrySeq) {
        if (openLaundrySeq > 0) {
            activeId = "laundry"
            onLaundryConsumed(openLaundrySeq)
        }
    }

    // 兜底返回：功能页自身若未处理返回，则退回首页
    BackHandler(enabled = activeId != null) { activeId = null }

    PageStepHost(
        step = activeId,
        depth = { if (it == null) 0 else 1 },
        label = "campusStep",
        onBack = { activeId = null },
    ) { id ->
        val feature = CAMPUS_FEATURES.firstOrNull { it.id == id }
        if (feature == null) {
            CampusHome(onOpen = { activeId = it })
        } else {
            feature.content(showSnackbar, openUnlockSeq, onUnlockConsumed) { activeId = null }
        }
    }
}

/** 校园首页列表。 */
@Composable
private fun CampusHome(onOpen: (String) -> Unit) {
    // 外层 AppShell 已避让状态栏；这里不再套 Scaffold，避免重复加顶部 inset
    Column(
        Modifier
            .fillMaxSize()
            .background(pageSurfaceColor())
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 104.dp),
    ) {
        Text(
            "校园",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            "宿舍开门 · 考试安排 · 洗衣房",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp, bottom = 14.dp),
        )

        CAMPUS_FEATURES.forEachIndexed { index, f ->
            StaggerIn(index) {
                CampusEntryCard(f, index) { onOpen(f.id) }
            }
            if (index != CAMPUS_FEATURES.lastIndex) Spacer(Modifier.height(14.dp))
        }
    }
}

/** 功能入口卡片：贴纸卡片 + 粉彩图标块 + 标题 + 副标题 + 右向箭头。 */
@Composable
private fun CampusEntryCard(feature: CampusFeature, index: Int, onClick: () -> Unit) {
    val (tileBg, tileFg) = coursePaletteColors(
        when (index % 3) {
            0 -> 0    // 蓝
            1 -> 2    // 橙
            else -> 4 // 绿
        }
    )
    StickerCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().padding(bottom = 2.dp),
        shadowOffset = 3.dp,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StickerIconTile(
                icon = feature.icon,
                containerColor = tileBg,
                contentColor = tileFg,
                size = 46.dp,
            )
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    feature.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    feature.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
            Icon(
                SketchChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
