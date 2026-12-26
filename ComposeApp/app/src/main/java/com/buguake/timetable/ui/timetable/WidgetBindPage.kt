package com.buguake.timetable.ui.timetable

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.buguake.timetable.ui.theme.PageTopBar
import com.buguake.timetable.ui.theme.StickerCard
import com.buguake.timetable.ui.theme.StickerChip
import com.buguake.timetable.ui.theme.pageSurfaceColor
/** 小组件绑定设置页：每个桌面实例选择展示哪张课表。 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun WidgetBindPage(
    widgets: List<WidgetInstanceInfo>,
    timetables: List<TimetableInfo>,
    bindings: Map<Int, Long>,
    onBind: (widgetId: Int, timetableId: Long) -> Unit,
    onBack: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(pageSurfaceColor()),
    ) {
        PageTopBar(
            title = "桌面小组件",
            onBack = onBack,
            statusBarPadding = true,
        )
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(bottom = 104.dp)
        ) {
            Text(
                "为桌面上的每个小组件选择展示的课表；未设置的跟随当前课表。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.padding(top = 12.dp))
            if (widgets.isEmpty()) {
                StickerCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        "桌面上还没有不挂科课表小组件\n长按桌面空白处 → 小部件 → 不挂科课表 添加",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
            widgets.forEachIndexed { index, w ->
                val bound = bindings[w.widgetId] ?: 0L
                StickerCard(
                    modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
                    shadowOffset = 2.dp,
                ) {
                    Column(Modifier.fillMaxWidth().padding(14.dp)) {
                        Text(
                            "小组件 ${index + 1}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            w.sizeLabel,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(6.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            timetables.forEach { info ->
                                StickerChip(
                                    label = info.timetable.name,
                                    selected = bound == info.timetable.id,
                                    onClick = { onBind(w.widgetId, info.timetable.id) },
                                )
                            }
                            StickerChip(
                                label = "跟随当前",
                                selected = bound == 0L,
                                onClick = { onBind(w.widgetId, 0L) },
                            )
                        }
                    }
                }
            }
        }
    }
}
