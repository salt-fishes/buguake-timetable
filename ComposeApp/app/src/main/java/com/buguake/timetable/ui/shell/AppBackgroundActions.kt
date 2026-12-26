package com.buguake.timetable.ui.shell

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import com.buguake.timetable.data.SettingsRepository
import com.buguake.timetable.data.AppRefresh
import com.buguake.timetable.ui.BackgroundCropDialog
import com.buguake.timetable.ui.theme.Haptics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** 我的页「纸面背景」相关动作 + 裁剪兜底弹窗宿主。 */
@Stable
internal class BackgroundActions(
    val pick: () -> Unit,
    val clear: () -> Unit,
    val cropDialog: @Composable () -> Unit,
)

/**
 * 背景图导入管线：系统照片选择器（零权限）→ 系统原生裁剪（不可用时回退应用内裁剪）
 * → 落盘 bg_custom.jpg 并刷新界面/小组件；另提供恢复默认纸色背景。
 */
@Composable
internal fun rememberBackgroundActions(
    settingsRepo: SettingsRepository,
    showSnackbar: (String) -> Unit,
): BackgroundActions {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // 选图后走系统原生裁剪（按屏幕比例）；系统裁剪不可用时回退应用内裁剪的源图
    var pendingCropSource by remember { mutableStateOf<Bitmap?>(null) }
    var cropFallbackSource by remember { mutableStateOf<Bitmap?>(null) }

    // 裁剪结果（系统裁剪输出文件）→ 落盘为背景并刷新
    fun saveBackground(cropped: Bitmap) {
        val oldPath = settingsRepo.current.customBgPath
        scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    val dst = File(context.filesDir, "bg_custom.jpg")
                    // 换图时清理旧背景文件（路径不同才删，避免误删刚写入的新图）
                    if (oldPath.isNotBlank() &&
                        File(oldPath).absolutePath != dst.absolutePath
                    ) File(oldPath).delete()
                    dst.outputStream().use {
                        cropped.compress(Bitmap.CompressFormat.JPEG, 88, it)
                    }
                    dst.absolutePath
                }
            }.onSuccess { path ->
                settingsRepo.setCustomBgPath(path)
                settingsRepo.setCustomBgEnabled(true)
                AppRefresh.onDataChanged(context)  // 落盘后立即刷新（界面/小组件）
                Haptics.click(context)
                showSnackbar("背景已更新")
            }.onFailure { e ->
                showSnackbar("保存背景失败：${e.message ?: "未知错误"}")
            }
        }
    }

    // 系统原生裁剪（com.android.camera.action.CROP）：输入/输出都走应用自己的
    // FileProvider 缓存文件（file_paths 已含 cache/share/），输出按屏幕比例
    val cropLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == android.app.Activity.RESULT_OK) {
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        val outFile = File(context.cacheDir, "share/bg_crop_out.jpg")
                        BitmapFactory.decodeFile(outFile.absolutePath)
                            ?: error("裁剪结果为空")
                    }
                }.onSuccess { bmp ->
                    cropFallbackSource = null
                    saveBackground(bmp)
                }
                    .onFailure { e ->
                        // 有些 ROM 不支持 com.android.camera.action.CROP，或裁剪应用不回写输出文件：
                        // 这时改用应用内裁剪（源图还在手上），而不是把用户堵在一句报错上
                        val fallback = cropFallbackSource
                        if (fallback != null) {
                            showSnackbar("系统裁剪不可用，改用应用内裁剪")
                            pendingCropSource = fallback
                        } else {
                            showSnackbar("无法读取图片：${e.message ?: "未知错误"}")
                        }
                    }
            }
        }
    }

    fun launchSystemCrop(src: Bitmap) {
        val dm = context.resources.displayMetrics
        val w = dm.widthPixels.coerceAtLeast(1)
        val h = dm.heightPixels
        val inFile = File(context.cacheDir, "share/bg_incoming.jpg")
        val outFile = File(context.cacheDir, "share/bg_crop_out.jpg").apply { delete() }
        val inUri = FileProvider.getUriForFile(
            context, context.packageName + ".fileprovider", inFile,
        )
        val outUri = FileProvider.getUriForFile(
            context, context.packageName + ".fileprovider", outFile,
        )
        val intent = android.content.Intent("com.android.camera.action.CROP").apply {
            setDataAndType(inUri, "image/*")
            // 输入读 + 输出写：两个授权都必须给。只给 READ 时，裁剪应用无法写入
            // EXTRA_OUTPUT 指向的 FileProvider Uri（华为等 ROM 直接失败），输出文件为空
            // → 回到本应用 decodeFile 得到 null，表现为"裁剪后无法保存"。
            // clipData 里同时带上进出的 Uri，是各 ROM 兼容性最好的写法。
            addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            clipData = android.content.ClipData
                .newUri(context.contentResolver, "crop_in", inUri)
                .apply { addItem(android.content.ClipData.Item(outUri)) }
            putExtra("crop", "true")
            putExtra("scale", true)
            putExtra("aspectX", w)
            putExtra("aspectY", h)
            putExtra("outputX", 1080)
            putExtra("outputY", (1080.0 * h / w).toInt())
            putExtra("outputFormat", Bitmap.CompressFormat.JPEG.toString())
            putExtra("return-data", false)
            putExtra(android.provider.MediaStore.EXTRA_OUTPUT, outUri)
        }
        try {
            cropLauncher.launch(intent)
        } catch (e: android.content.ActivityNotFoundException) {
            pendingCropSource = src  // 系统无裁剪组件 → 应用内裁剪兜底
        }
    }

    val bgPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        val bmp = decodeBackgroundBitmap(context.contentResolver, uri)
                        // 先落缓存文件（系统裁剪的输入）；bitmap 同时留作应用内裁剪兜底
                        val inFile = File(context.cacheDir, "share/bg_incoming.jpg")
                        inFile.parentFile?.mkdirs()
                        inFile.outputStream().use {
                            bmp.compress(Bitmap.CompressFormat.JPEG, 92, it)
                        }
                        bmp
                    }
                }.onSuccess { bmp ->
                    cropFallbackSource = bmp
                    launchSystemCrop(bmp)
                }
                    .onFailure { e -> showSnackbar("无法读取图片：${e.message ?: "未知错误"}") }
            }
        }
    }

    return BackgroundActions(
        pick = {
            bgPicker.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
            )
        },
        clear = {
            val path = settingsRepo.current.customBgPath
            scope.launch {
                withContext(Dispatchers.IO) {
                    if (path.isNotBlank()) File(path).delete()
                    settingsRepo.setCustomBgPath("")
                }
                showSnackbar("已恢复默认纸色背景")
            }
        },
        cropDialog = {
            pendingCropSource?.let { src ->
                BackgroundCropDialog(
                    source = src,
                    onDismiss = {
                        pendingCropSource = null
                        cropFallbackSource = null
                    },
                    onConfirm = { cropped ->
                        pendingCropSource = null
                        cropFallbackSource = null
                        scope.launch { saveBackground(cropped) }
                    },
                )
            }
        },
    )
}

/** 背景图解码：两次解码（先边界后位图）降采样至 ≤2048px，交给裁剪后再落盘。 */
private fun decodeBackgroundBitmap(
    cr: android.content.ContentResolver,
    uri: android.net.Uri,
): Bitmap {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    cr.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it, null, bounds) }
    var sample = 1
    while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 2048) sample *= 2
    return cr.openInputStream(uri)!!.use {
        BitmapFactory.decodeStream(
            it, null,
            BitmapFactory.Options().apply { inSampleSize = sample },
        )
    } ?: throw IllegalStateException("无法解码图片")
}
