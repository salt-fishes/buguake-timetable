package com.buguake.timetable.campus.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.buguake.timetable.ui.theme.StickerBottomSheet

/** 说明页的一条：小标题 + 正文。 */
internal data class CampusInfoBlock(val heading: String, val body: String)

/**
 * 校园页统一的「ⓘ 说明」半屏：页面本体只留主操作，
 * 离线原理、隐私、免责、首次使用注意事项全部收在这里，随时可查。
 */
@Composable
internal fun CampusInfoSheet(
    title: String,
    blocks: List<CampusInfoBlock>,
    onDismiss: () -> Unit,
) {
    StickerBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .padding(top = 4.dp, bottom = 28.dp),
        ) {
            Text(
                title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            blocks.forEach { block ->
                Text(
                    block.heading,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 18.dp, bottom = 4.dp),
                )
                Text(
                    block.body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
