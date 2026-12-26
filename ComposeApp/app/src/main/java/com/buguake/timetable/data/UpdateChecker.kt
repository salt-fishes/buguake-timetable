package com.buguake.timetable.data

import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/** 自有更新源返回的新版本信息。 */
data class UpdateInfo(
    val versionCode: Int,
    val version: String,
    val notes: String,
    val apkUrl: String,
    val sha256: String,
    val size: Long,
)

/**
 * 检查更新：请求自有服务器上的 `update.json`（Cloudflare → nginx 静态文件）。
 *
 * 版本比较用 **versionCode**（整数单调递增），不再比 versionName 字符串——
 * `1.10` 与 `1.9`、带 `-beta` 后缀这类情况都不会再判错。
 *
 * 只在用户点「检查更新」时调用，不做任何后台轮询。
 */
object UpdateChecker {

    /** 更新清单地址：官网同域，Cloudflare 终结 TLS。 */
    const val MANIFEST_URL = "https://schedule.saltfish.top/downloads/update.json"

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    /** 返回新版本；已是最新时 null；网络/清单异常抛出 [IOException]。 */
    fun check(currentVersionCode: Int): UpdateInfo? =
        check(currentVersionCode) { url -> get(url) }

    /** 可注入取数逻辑的版本，供单元测试使用。 */
    internal fun check(
        currentVersionCode: Int,
        fetch: (String) -> Pair<Int, String>,
    ): UpdateInfo? {
        val (code, body) = fetch(MANIFEST_URL)
        if (code == 404) throw IOException("更新清单不存在（HTTP 404）")
        if (code !in 200..299) throw IOException("更新服务器返回 HTTP $code")

        val json = runCatching { JSONObject(body) }
            .getOrElse { throw IOException("更新清单解析失败") }

        val versionCode = json.optInt("versionCode", 0)
        val version = json.optString("versionName").trim()
            .removePrefix("v").removePrefix("V")
        val apkUrl = json.optString("apkUrl").trim()
        if (versionCode <= 0 || version.isBlank() || apkUrl.isBlank()) {
            throw IOException("更新清单字段不完整")
        }
        if (versionCode <= currentVersionCode) return null

        return UpdateInfo(
            versionCode = versionCode,
            version = version,
            notes = json.optString("notes").trim(),
            apkUrl = apkUrl,
            sha256 = json.optString("sha256").trim().lowercase(),
            size = json.optLong("size", 0L),
        )
    }

    private fun get(url: String): Pair<Int, String> {
        val request = Request.Builder()
            .url(url)
            // 清单必须拿最新的：绕过 OkHttp 与中间缓存的本地副本
            .header("Cache-Control", "no-cache")
            .header("User-Agent", "buguake-timetable")
            .build()
        client.newCall(request).execute().use { response ->
            return response.code to (response.body?.string() ?: "")
        }
    }
}
