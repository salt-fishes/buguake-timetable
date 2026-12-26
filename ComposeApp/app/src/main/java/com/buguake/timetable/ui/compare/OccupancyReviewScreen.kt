package com.buguake.timetable.ui.compare

import com.buguake.timetable.ui.theme.*

import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.buguake.timetable.schedule.OccupancyParser
import com.buguake.timetable.data.WEEKDAY_SHORT_NAMES
import com.buguake.timetable.ui.theme.Haptics
import kotlin.math.roundToInt


/** 截图识别的原始结果（校正界面输入，grid 供叠加与校正网格初始化）。 */
data class OccupancyDetection(
    val imagePath: String,
    val grid: OccupancyParser.Grid,
)

/**
 * 占用识别人工校正：原图叠加识别框 + 可点选的占用网格（7 天 × N 节）。
 * 算法负责大部分格子，用户点选修正长尾——保存前必须过这一步。
 */
@Composable
fun OccupancyReviewScreen(
    detection: OccupancyDetection,
    onSave: (name: String, dayCount: Int, blocks: List<CompareBlock>) -> Unit,
    onCancel: () -> Unit,
) {
    val context = LocalContext.current
    val bitmap = remember { BitmapFactory.decodeFile(detection.imagePath) }
    var name by rememberSaveable { mutableStateOf("") }
    val grid = detection.grid
    // 校正网格固定 7 天 × 12 节（对比语义与数据库课表对齐），识别结果只做预填
    var occupied by remember {
        mutableStateOf(
            grid.blocks
                .flatMap { b -> ((b.day * 100L + b.startSection)..(b.day * 100L + b.endSection)).asSequence() }
                .filter { it / 100L in 1..7 && it % 100L in 1..12 }
                .toSet()
        )
    }
    // 已覆盖天数：勾选未覆盖的天会自动扩展（截图没拍到但用户勾了 = 该天纳入对比）
    var coveredDays by remember { mutableStateOf(grid.dayCount.coerceIn(1, 7)) }

    fun toggle(day: Int, section: Int) {
        val key = day * 100L + section
        occupied = if (key in occupied) occupied - key else occupied + key
        if (day > coveredDays) coveredDays = day
        Haptics.tick(context)
    }

    // 背景必须不透明：校正界面叠在对比页之上，透明会透出下层内容
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        // 页头：返回 + 标题（与其它二/三级页统一）
        PageTopBar(
            title = "识别结果校正",
            onBack = { Haptics.tick(context); onCancel() },
        )
        Text(
            "算法只保证大概，请对照原图点选修正：填色格 = 有课。确认后保存。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp, bottom = 12.dp),
        )

        // 原图 + 识别框叠加（灰显，突出校正网格）
        if (bitmap != null) {
            val overlay = remember { OccupancyParser.drawOverlay(bitmap, grid) }
            androidx.compose.foundation.Canvas(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(overlay.width.toFloat() / overlay.height)
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
            ) {
                drawImage(
                    image = overlay.asImageBitmap(),
                    dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()),
                    alpha = 0.55f,
                )
            }
            Spacer(Modifier.height(12.dp))
        }

        // 校正网格：固定 周一~周日 × 1~12 节（贴纸色块：有课品牌底荧光字 / 空闲绿）
        val displaySections = 12
        val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
        val (freeBg, freeFg) = courseBlockColors(4, dark)
        Row {
            Column(Modifier.width(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(22.dp))
                repeat(displaySections) { row ->
                    Box(Modifier.height(36.dp), contentAlignment = Alignment.Center) {
                        Text(
                            "${row + 1}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Column(Modifier.weight(1f)) {
                Row(Modifier.fillMaxWidth()) {
                    repeat(7) { d ->
                        Box(Modifier.weight(1f).height(22.dp), contentAlignment = Alignment.Center) {
                            Text(
                                WEEKDAY_SHORT_NAMES[d],
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = if (d < coveredDays) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.outlineVariant,
                            )
                        }
                    }
                }
                repeat(displaySections) { row ->
                    Row(Modifier.fillMaxWidth()) {
                        repeat(7) { day ->
                            val covered = day < coveredDays
                            val on = (day + 1) * 100L + (row + 1) in occupied
                            Box(
                                Modifier
                                    .padding(1.5.dp)
                                    .weight(1f)
                                    .height(36.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(
                                        when {
                                            on -> MaterialTheme.colorScheme.secondaryContainer
                                            covered -> freeBg
                                            else -> MaterialTheme.colorScheme.surfaceContainerLow
                                        },
                                    )
                                    .clickable { toggle(day + 1, row + 1) },
                                contentAlignment = Alignment.Center,
                            ) {
                                if (on) {
                                    Text(
                                        "课",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))
        if (grid.dayCount < 7) {
            Text(
                "截图识别到 ${grid.dayCount} 天；表头变淡的天未入镜，点一下该天任意格子会自动纳入对比。",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(12.dp))
        StickerTextField(
            value = name,
            onValueChange = { name = it },
            placeholder = "课表名称（如：张三）",
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StickerButton(
                text = "取消",
                onClick = onCancel,
                variant = StickerButtonVariant.Secondary,
                modifier = Modifier.weight(1f),
            )
            StickerButton(
                text = "保存",
                modifier = Modifier.weight(1f),
                onClick = {
                    val blocks = occupied.map { key ->
                        CompareBlock(
                            day = (key / 100L).toInt(),
                            startSection = (key % 100L).toInt(),
                            endSection = (key % 100L).toInt(),
                        )
                    }
                    onSave(name.ifBlank { "对比课表" }, coveredDays, blocks)
                },
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}
