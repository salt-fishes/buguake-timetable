package com.buguake.timetable.ui.theme

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** 背景解码结果的进程级缓存：key = path@mtime，容量 2 张（1440px 下采样每张约 15MB）。 */
private val bgDecodeCache = object : android.util.LruCache<String, Bitmap>(2) {}

/**
 * 纸面背景层：纸色打底（可选自定义图片直铺 + 轻遮罩保证前景可读）。
 * 历史上的模糊/scrim/内置渐变光斑随磨砂玻璃一并退役。
 */
@Composable
fun CustomBackgroundLayer(
    enabled: Boolean,
    imagePath: String,
    content: @Composable () -> Unit,
) {
    if (!enabled) {
        content()
        return
    }
    val cs = MaterialTheme.colorScheme
    // 以文件 mtime 作为缓存键：覆盖选择新图后立即刷新（路径不变也能重解码）。
    // 解码在 IO 线程异步做：首帧先渲染纸色占位，解码完成后换图。
    val stamp = if (imagePath.isNotBlank()) File(imagePath).lastModified() else 0L
    val bitmap by produceState<Bitmap?>(null, imagePath, stamp) {
        if (imagePath.isBlank()) return@produceState
        value = withContext(Dispatchers.IO) {
            val key = "$imagePath@$stamp"
            bgDecodeCache.get(key) ?: decodeDownsampled(imagePath, maxDim = 1440)?.also {
                bgDecodeCache.put(key, it)
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
            // 轻遮罩：贴纸卡片压在图片上仍需前景文字可读
            Box(Modifier.matchParentSize().background(cs.surface.copy(alpha = 0.30f)))
        } else {
            Box(Modifier.matchParentSize().background(cs.surface))
        }
        content()
    }
}

/** 解码本地图片，按最大边降采样（避免整图内存）。 */
private fun decodeDownsampled(path: String, maxDim: Int): Bitmap? = runCatching {
    val f = File(path)
    if (!f.exists()) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxDim) sample *= 2
    BitmapFactory.decodeFile(
        path,
        BitmapFactory.Options().apply { inSampleSize = sample },
    )
}.getOrNull()
