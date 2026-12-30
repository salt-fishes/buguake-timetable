package com.buguake.timetable.ui.onboarding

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.buguake.timetable.ui.theme.Highlight
import com.buguake.timetable.ui.theme.Ink
import com.buguake.timetable.ui.theme.SketchAdd
import com.buguake.timetable.ui.theme.SketchCalendar
import com.buguake.timetable.ui.theme.SketchSend
import com.buguake.timetable.ui.theme.StaggerIn
import com.buguake.timetable.ui.theme.StickerBadge
import com.buguake.timetable.ui.theme.StickerButton
import com.buguake.timetable.ui.theme.StickerButtonVariant
import com.buguake.timetable.ui.theme.StickerCard
import com.buguake.timetable.ui.theme.StickerIconTile
import com.buguake.timetable.ui.theme.coursePaletteColors
import com.buguake.timetable.ui.theme.stickerBorderColor
import com.buguake.timetable.ui.theme.stickerShadow
import com.buguake.timetable.ui.theme.stickerShadowColor

/**
 * 首启空状态的新手教程卡片：课表页与今日页共用一个版本，
 * 不再出现「一个只有按钮、一个只有三步标题」的割裂引导。
 *
 * 结构：欢迎语 → 3 步导入教程（每步带说明）→ 手动添加兜底提示 → 操作按钮 → 导入后提示。
 */
@Composable
fun FirstRunGuideCard(
    onImportClick: () -> Unit,
    onAddClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    StickerCard(
        modifier = modifier.fillMaxWidth().padding(top = 8.dp),
        shadowOffset = 4.dp,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val (tileBg, tileFg) = coursePaletteColors(0)
            StickerIconTile(
                icon = SketchCalendar,
                containerColor = tileBg,
                contentColor = tileFg,
                size = 54.dp,
            )
            Spacer(Modifier.height(10.dp))
            StickerBadge("新手教程 · 3 步导入")
            Spacer(Modifier.height(8.dp))
            Text(
                "欢迎使用不挂科课表",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "还没有课表？跟着下面 3 步从教务系统导入，也可以直接手动添加课程。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(12.dp))
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                StaggerIn(0) {
                    GuideStepRow(
                        number = 1,
                        title = "选择学校",
                        desc = "从学校列表找到你的学校；没有适配的学校也能手动添加。",
                    )
                }
                StaggerIn(1) {
                    GuideStepRow(
                        number = 2,
                        title = "登录教务系统",
                        desc = "在应用内打开学校教务页面并登录，账号密码不会保存。",
                    )
                }
                StaggerIn(2) {
                    GuideStepRow(
                        number = 3,
                        title = "点击执行导入",
                        desc = "进入课表页后点「执行导入」，课程会按周次自动排进课表。",
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .border(1.5.dp, stickerBorderColor(), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.Top,
            ) {
                Text(
                    "找不到学校或导入失败？用「手动添加课程」逐门录入即可，之后还能随时修改时间与周次。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(12.dp))
            StaggerIn(3) {
                StickerButton(
                    text = "导入课表",
                    onClick = onImportClick,
                    icon = SketchSend,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(8.dp))
            StaggerIn(4) {
                StickerButton(
                    text = "手动添加课程",
                    onClick = onAddClick,
                    icon = SketchAdd,
                    variant = StickerButtonVariant.Secondary,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "导入后：左右滑切周 · 点课程看详情 · 「我的」设开学时间",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

/** 新手教程步骤行：编号圆徽章 + 标题 + 一句说明。 */
@Composable
private fun GuideStepRow(
    number: Int,
    title: String,
    desc: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .stickerShadow(CircleShape, offsetDp = 1.5f, inkColor = stickerShadowColor())
                .clip(CircleShape)
                .background(Highlight)
                .border(1.5.dp, stickerBorderColor(), CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "$number",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = Ink,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                desc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
