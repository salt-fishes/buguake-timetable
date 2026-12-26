package com.buguake.timetable.campus.ui

import com.buguake.timetable.ui.theme.*

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import com.buguake.timetable.ui.theme.LockIcon
import com.buguake.timetable.ui.theme.LaundryIcon

/**
 * 校园 tab 的功能入口注册表：新增校园功能只需在此追加一条，
 * 首页入口列表与二级页导航会自动生效，无需改动导航代码。
 *
 * [content] 的 `unlockSeq` 由「长按应用图标 → 快速开锁」快捷方式驱动（0 = 非快捷方式进入）；
 * `onUnlockConsumed` 由开门页在消费完本次请求后回传序号，供上层做一次性放行。
 */
data class CampusFeature(
    val id: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val content: @Composable (
        showSnackbar: (String) -> Unit,
        unlockSeq: Int,
        onUnlockConsumed: (Int) -> Unit,
        onBack: () -> Unit,
    ) -> Unit,
)

val CAMPUS_FEATURES: List<CampusFeature> = listOf(
    CampusFeature(
        id = "unlock",
        title = "宿舍开门",
        subtitle = "登录一次，离线开门",
        icon = LockIcon,
        content = { showSnackbar, unlockSeq, onUnlockConsumed, onBack ->
            CampusUnlockScreen(
                showSnackbar = showSnackbar,
                autoUnlockSeq = unlockSeq,
                onUnlockConsumed = onUnlockConsumed,
                onBack = onBack,
            )
        },
    ),
    CampusFeature(
        id = "exam",
        title = "考试安排",
        subtitle = "读取考试时间与考场",
        icon = SketchCalendar,
        content = { showSnackbar, _, _, onBack ->
            CampusExamFeature(
                showSnackbar = showSnackbar,
                onBack = onBack,
            )
        },
    ),
    CampusFeature(
        id = "laundry",
        title = "洗衣房",
        subtitle = "看空闲洗衣机，一键开洗",
        icon = LaundryIcon,
        content = { showSnackbar, _, _, onBack ->
            LaundryFeature(
                showSnackbar = showSnackbar,
                onBack = onBack,
            )
        },
    ),
)
