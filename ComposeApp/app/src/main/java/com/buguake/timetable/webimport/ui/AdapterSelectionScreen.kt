package com.buguake.timetable.webimport.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.buguake.timetable.ui.theme.StickerBadge
import com.buguake.timetable.ui.theme.StickerCard
import com.buguake.timetable.ui.theme.PageTopBar
import com.buguake.timetable.ui.theme.pageSurfaceColor
import com.buguake.timetable.webimport.AdapterData
import com.buguake.timetable.webimport.SchoolData
/** 适配器选择屏：某学校/工具集下的适配器列表。 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AdapterSelectionScreen(
    school: SchoolData,
    /** 取适配器脚本（联网/读缓存）期间置 true：给出明确反馈，并挡住重复点击。 */
    loading: Boolean = false,
    onSelectAdapter: (AdapterData) -> Unit,
    onBack: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(pageSurfaceColor()),
    ) {
        PageTopBar(
            title = school.name,
            onBack = onBack,
            statusBarPadding = true,
        )
        Box(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(school.adapters, key = { it.adapterId }) { adapter ->
                StickerCard(
                    onClick = { onSelectAdapter(adapter) },
                    // 取脚本期间不再接受点击：否则会并发触发两次导入流程
                    modifier = Modifier.fillMaxWidth().alpha(if (loading) 0.55f else 1f),
                    shadowOffset = 2.dp,
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                adapter.name,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f),
                            )
                            StickerBadge(adapter.category.label)
                        }
                        if (adapter.description.isNotBlank()) {
                            Text(
                                adapter.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(
                            buildString {
                                append("维护者：${adapter.maintainer.ifBlank { "社区" }}")
                                if (adapter.importUrl.isNotBlank()) append(" · 有默认入口")
                                else append(" · 需自行输入教务网址")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                    }
                }
            }
        }

        // 点适配器后要先把脚本拿到手（首次是联网下载，几秒内界面毫无变化会像"点了没反应"）：
        // 这里给明确的进度反馈，配合 Card 的 enabled=false 挡住重复点击
        if (loading) {
            Surface(
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.78f),
                modifier = Modifier.fillMaxSize(),
            ) {
                Column(
                    Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(36.dp), strokeWidth = 3.dp)
                    Spacer(Modifier.height(14.dp))
                    Text("正在准备导入脚本…", style = MaterialTheme.typography.bodyMedium)
                    Text(
                        "首次使用需联网下载该学校的适配器",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
        }
    }
}
