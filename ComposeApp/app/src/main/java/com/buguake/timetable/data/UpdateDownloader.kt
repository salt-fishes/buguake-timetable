package com.buguake.timetable.data

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * 自有更新源的 APK 下载与安装。
 *
 * - 下载到 `cacheDir/updates/`，完成后校验清单里的 SHA-256；
 * - 用现有 FileProvider 把文件授权给系统安装器；
 * - Android 8+ 需要「安装未知应用」权限，未授权时先引导到系统设置。
 */
object UpdateDownloader {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    /** 下载 APK；[onProgress] 为 0..1，按百分比变化回调（不是每 8KB 都回调）。 */
    suspend fun download(
        context: Context,
        info: UpdateInfo,
        onProgress: (Float) -> Unit,
    ): File = withContext(Dispatchers.IO) {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val target = File(dir, "buguake-${info.version}.apk")
        if (target.exists()) target.delete()

        val request = Request.Builder()
            .url(info.apkUrl)
            .header("Cache-Control", "no-cache")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("下载失败（HTTP ${response.code}）")
            val body = response.body ?: throw IOException("下载失败（空响应）")
            val total = body.contentLength().takeIf { it > 0 } ?: info.size
            var read = 0L
            var lastPct = -1
            body.byteStream().use { input ->
                target.outputStream().use { out ->
                    val buf = ByteArray(8 * 1024)
                    while (true) {
                        ensureActive()
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        read += n
                        if (total > 0) {
                            val pct = (read * 100 / total).toInt()
                            if (pct != lastPct) {
                                lastPct = pct
                                onProgress((read.toFloat() / total).coerceIn(0f, 1f))
                            }
                        }
                    }
                }
            }
        }
        if (target.length() <= 0L) {
            target.delete()
            throw IOException("下载内容为空")
        }
        target
    }

    /** 文件 SHA-256（小写十六进制）。 */
    fun sha256Hex(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(8 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    /** 清单未提供 sha256 时跳过校验（向后兼容）；提供则必须一致。 */
    fun verify(file: File, expected: String): Boolean =
        expected.isBlank() || sha256Hex(file).equals(expected, ignoreCase = true)

    /** 是否已允许本应用安装 APK（Android 8+）。 */
    fun canInstall(context: Context): Boolean =
        context.packageManager.canRequestPackageInstalls()

    /** 拉起系统安装器；调用前请确认 [canInstall]。 */
    fun install(context: Context, file: File) {
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
