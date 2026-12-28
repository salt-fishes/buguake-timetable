package com.buguake.timetable.webimport

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * 导入源仓库描述与索引/脚本同步。
 *
 * 同步策略（比拾光原版的 git 拉取轻量）：
 * - 索引：单文件下载 `school_index.pb`（约 58KB），按 `version_id` 去重；
 *   本地有缓存时会对比各镜像版本，避免被滞后的 CDN/镜像卡在旧数据；
 * - 脚本：进入导入 WebView 前按需下载单个 `.js` 并本地缓存（懒加载），
 *   缓存常驻；仅手动刷新索引（force）时清空脚本缓存；
 * - 镜像回退：jsDelivr CDN → 本站镜像 → raw.githubusercontent（国内直连不稳）。
 *
 * 安全边界：仓库来源可配置，默认官方仓库（过渡期）；协议版本不匹配时
 * 由调用方提示，不静默失败。
 */

/**
 * 应用内导入源的自有镜像（站点静态文件，路径与 GitHub 分支结构一致）：
 * `https://schedule.saltfish.top/repo/<owner>/<name>/<branch>/<path>`
 *
 * 只镜像两个预置仓库；自定义仓库仍直接走 jsDelivr / GitHub。
 * 同步脚本：`website/tools/sync-repo.ps1`，随 deploy.ps1 一起上传。
 */
internal val SELF_HOSTED_REPO_MIRRORS = mapOf(
    RepoDescriptor.OFFICIAL.id to
        "https://schedule.saltfish.top/repo/ShiGuangSchedule/shiguang_warehouse",
    RepoDescriptor.OURS.id to
        "https://schedule.saltfish.top/repo/salt-fishes/shiguang_warehouse",
)

/**
 * 导入源候选 URL（顺序即回退顺序）：
 * jsDelivr CDN → 本站镜像 → raw.githubusercontent。
 *
 * 本站镜像放在 raw 之前：国内直连 raw 经常超时，自有镜像最快；
 * 但它可能比 jsDelivr 稍旧，所以仍以 CDN 为第一优先。
 */
internal fun repoCandidateUrls(
    repo: RepoDescriptor,
    branch: String,
    path: String,
): List<String> = buildList {
    add("https://cdn.jsdelivr.net/gh/${repo.owner}/${repo.name}@$branch/$path")
    SELF_HOSTED_REPO_MIRRORS[repo.id]?.let { add("$it/$branch/$path") }
    add("https://raw.githubusercontent.com/${repo.owner}/${repo.name}/$branch/$path")
}

/** 自动刷新索引的最小间隔：避免每次进入导入页都重复联网检查（手动刷新不受限）。 */
internal const val INDEX_REFRESH_MIN_INTERVAL_MS = 30 * 60 * 1000L

/**
 * 判断索引 version_id 是否比本地缓存新。
 * 拾光索引形如 `TIME_20261223073455_854`，定长数字前缀按字典序即时间序；
 * 其他格式也按字典序兜底。本地无缓存时任何非空版本都算新。
 */
internal fun isNewerVersionId(candidate: String, current: String?): Boolean =
    candidate.isNotBlank() && (current.isNullOrBlank() || candidate > current)

/** 一个脚本仓库（GitHub owner/name + 索引/资源分支）。 */
data class RepoDescriptor(
    val owner: String,
    val name: String,
    val indexBranch: String = "index-pb-release",
    val mainBranch: String = "main",
) {
    val id: String get() = "${owner}_$name"

    /** 展示名。 */
    val label: String
        get() = when (id) {
            OFFICIAL.id -> "拾光官方（推荐）"
            OURS.id -> "本项目镜像"
            else -> "自定义"
        }

    companion object {
        /** 拾光官方上游仓库：默认导入源（社区生态主仓，适配最新鲜）。 */
        val OFFICIAL = RepoDescriptor("ShiGuangSchedule", "shiguang_warehouse")

        /** 旧组织名预设：已合并进 ShiGuangSchedule，保留常量用于迁移旧选择。 */
        const val LEGACY_OFFICIAL_ID = "XingHeYuZhuan_shiguang_warehouse"

        /** 本项目维护的镜像仓库：官方上游失效时的备用源。 */
        val OURS = RepoDescriptor("salt-fishes", "shiguang_warehouse")

        /** 预置仓库（顺序即展示顺序：拾光官方在上）。 */
        val PRESETS = listOf(OFFICIAL, OURS)

        /**
         * 从用户输入解析仓库：支持 "owner/name" 与完整 GitHub 仓库网址。
         * 格式非法返回 null。
         */
        fun fromInput(text: String): RepoDescriptor? {
            val t = text.trim().removePrefix("https://").removePrefix("http://")
            val path = t.removePrefix("github.com/").removePrefix("raw.githubusercontent.com/").trim('/')
            val seg = path.split("/", "?", "#").filter { it.isNotBlank() }
            if (seg.size < 2) return null
            val owner = seg[0]
            val name = seg[1].removeSuffix(".git")
            val ok = Regex("^[A-Za-z0-9_.-]+$")
            if (!ok.matches(owner) || !ok.matches(name)) return null
            return RepoDescriptor(owner, name)
        }
    }
}

/**
 * 导入源仓库的本地选择与自定义列表（SharedPreferences，非敏感）。
 *
 * 预置两项：拾光官方上游（默认）与本项目镜像；用户可另加自定义仓库。
 * 索引与脚本缓存按仓库 id 隔离（filesDir/webimport/<owner>_<name>/），切换即换源，
 * 不需要清缓存。历史版本（v1.4/v1.5.0）固定使用官方仓库；曾短暂默认镜像，
 * v1.6 起未手动选择过的用户恢复默认拾光官方。
 */
class RepoStore private constructor(context: Context) {

    private val prefs = context.getSharedPreferences("webimport_repo", Context.MODE_PRIVATE)

    /** 当前导入源（从未选择时为拾光官方上游；旧组织预设自动迁到新仓库）。 */
    fun selected(): RepoDescriptor =
        prefs.getString(K_SELECTED, null)?.let { decode(it) }?.let { repo ->
            if (repo.id == RepoDescriptor.LEGACY_OFFICIAL_ID) RepoDescriptor.OFFICIAL else repo
        } ?: RepoDescriptor.OFFICIAL

    fun select(repo: RepoDescriptor) {
        prefs.edit().putString(K_SELECTED, encode(repo)).apply()
    }

    /** 用户添加的自定义仓库。 */
    fun customs(): List<RepoDescriptor> =
        prefs.getString(K_CUSTOMS, null)
            ?.let { runCatching { org.json.JSONArray(it) }.getOrNull() }
            ?.let { arr ->
                (0 until arr.length()).mapNotNull { i -> decode(arr.optString(i)) }
            }
            ?: emptyList()

    /** 添加自定义仓库；与预置/已有重复时忽略。 */
    fun addCustom(repo: RepoDescriptor) {
        if (RepoDescriptor.PRESETS.any { it.id == repo.id }) return
        val updated = (customs() + repo).distinctBy { it.id }
        saveCustoms(updated)
    }

    fun removeCustom(repoId: String) {
        saveCustoms(customs().filterNot { it.id == repoId })
        if (selected().id == repoId) select(RepoDescriptor.OFFICIAL)
    }

    /** 全部可选仓库（预置在前，顺序即 UI 展示顺序）。 */
    fun choices(): List<RepoDescriptor> = (RepoDescriptor.PRESETS + customs()).distinctBy { it.id }

    private fun saveCustoms(list: List<RepoDescriptor>) {
        val arr = org.json.JSONArray()
        list.forEach { arr.put(encode(it)) }
        prefs.edit().putString(K_CUSTOMS, arr.toString()).apply()
    }

    private fun encode(r: RepoDescriptor) = org.json.JSONObject()
        .put("owner", r.owner).put("name", r.name)
        .put("indexBranch", r.indexBranch).put("mainBranch", r.mainBranch)
        .toString()

    private fun decode(json: String): RepoDescriptor? = runCatching {
        val o = org.json.JSONObject(json)
        RepoDescriptor(
            o.getString("owner"), o.getString("name"),
            o.optString("indexBranch", "index-pb-release"),
            o.optString("mainBranch", "main"),
        )
    }.getOrNull()

    companion object {
        private const val K_SELECTED = "selected_repo"
        private const val K_CUSTOMS = "custom_repos"

        @Volatile private var INSTANCE: RepoStore? = null

        fun getInstance(context: Context): RepoStore =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: RepoStore(context.applicationContext).also { INSTANCE = it }
            }
    }
}

/** 索引刷新结果。 */
data class IndexRefresh(
    /** 本次是否写入了新版本（false = version_id 未变，使用缓存）。 */
    val updated: Boolean,
    val versionId: String,
    val protocolVersion: Int,
    val schoolCount: Int,
    /** 协议版本是否为客户端支持的版本（false 时调用方应提示用户可能不兼容）。 */
    val protocolSupported: Boolean,
)

class RepoSyncManager(
    context: Context,
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build(),
) {
    private val baseDir = java.io.File(context.filesDir, "webimport")

    // ---- URL 构造（镜像回退顺序即数组顺序） ----

    internal fun candidateUrls(repo: RepoDescriptor, branch: String, path: String): List<String> =
        repoCandidateUrls(repo, branch, path)

    // ---- 下载 ----

    private fun downloadUrl(url: String): ByteArray {
        val request = Request.Builder()
            .url(url)
            .header("Cache-Control", "no-cache")
            .build()
        client.newCall(request).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            return resp.body?.bytes() ?: throw IOException("空响应体")
        }
    }

    /** 依次尝试镜像下载，全部失败返回聚合错误。 */
    suspend fun download(repo: RepoDescriptor, branch: String, path: String): Result<ByteArray> =
        withContext(Dispatchers.IO) {
            val errors = mutableListOf<String>()
            for (url in candidateUrls(repo, branch, path)) {
                try {
                    return@withContext Result.success(downloadUrl(url))
                } catch (e: Exception) {
                    android.util.Log.w("WebImport", "镜像下载失败: $url → ${e.message}")
                    errors.add("$url → ${e.message}")
                }
            }
            Result.failure(IOException("所有镜像下载失败：\n" + errors.joinToString("\n")))
        }

    // ---- 索引 ----

    private fun repoDir(repo: RepoDescriptor) = java.io.File(baseDir, repo.id)
    private fun indexFile(repo: RepoDescriptor) = java.io.File(repoDir(repo), "school_index.pb")
    private fun metaFile(repo: RepoDescriptor) = java.io.File(repoDir(repo), "index_meta.json")

    private class DownloadedIndex(
        val url: String,
        val bytes: ByteArray,
        val index: SchoolIndexData,
    )

    /**
     * 依次尝试各镜像，返回可用的最新索引。
     *
     * - 本地无缓存：首个可用镜像即可（后续进入导入页还会再刷新）；
     * - 本地有缓存：若首个镜像返回的版本比缓存新，直接采用；若与缓存相同
     *   （典型是 jsDelivr 分支缓存滞后），继续尝试后面的镜像，直到拿到更新版本
     *   或全部试完，避免被单个旧镜像卡在旧数据上。
     */
    private suspend fun downloadNewestIndex(
        repo: RepoDescriptor,
        cachedVersion: String?,
    ): DownloadedIndex = withContext(Dispatchers.IO) {
        val errors = mutableListOf<String>()
        var best: DownloadedIndex? = null
        for (url in candidateUrls(repo, repo.indexBranch, INDEX_PATH)) {
            val bytes = try {
                downloadUrl(url)
            } catch (e: Exception) {
                android.util.Log.w("WebImport", "索引镜像下载失败: $url → ${e.message}")
                errors.add("$url → ${e.message}")
                continue
            }
            val index = runCatching { SchoolIndexDecoder.decode(bytes) }.getOrElse { e ->
                android.util.Log.w("WebImport", "索引解析失败: $url → ${e.message}")
                errors.add("$url → 解析失败：${e.message}")
                continue
            }
            if (index.versionId.isBlank()) {
                android.util.Log.w("WebImport", "索引缺少 version_id: $url")
                errors.add("$url → 缺少 version_id")
                continue
            }
            val candidate = DownloadedIndex(url, bytes, index)
            if (best == null || isNewerVersionId(index.versionId, best.index.versionId)) {
                best = candidate
            }
            if (isNewerVersionId(index.versionId, cachedVersion)) {
                return@withContext candidate
            }
        }
        best ?: throw IOException("所有镜像下载失败：\n" + errors.joinToString("\n"))
    }

    private fun clearScriptsCache(repo: RepoDescriptor) {
        val dir = java.io.File(repoDir(repo), "scripts")
        if (dir.exists()) dir.deleteRecursively()
    }

    private fun lastIndexFetchAt(repo: RepoDescriptor): Long = runCatching {
        val f = metaFile(repo)
        if (!f.exists()) 0L else JSONObject(f.readText()).optLong("fetchedAt", 0L)
    }.getOrDefault(0L)

    private fun writeIndexMeta(
        repo: RepoDescriptor,
        versionId: String,
        protocolVersion: Int,
        sourceUrl: String?,
    ) {
        val json = JSONObject()
            .put("versionId", versionId)
            .put("protocolVersion", protocolVersion)
            .put("fetchedAt", System.currentTimeMillis())
        if (!sourceUrl.isNullOrBlank()) json.put("sourceUrl", sourceUrl)
        metaFile(repo).writeText(json.toString())
    }

    /**
     * 刷新索引：下载各镜像 → 取最新版本 → 与本地 version_id 比对 → 原子写入。
     * [force] 为 true 时即使 version_id 相同也重写并清空脚本缓存（用于手动刷新）。
     * 非强制刷新在 [INDEX_REFRESH_MIN_INTERVAL_MS] 内直接复用本地缓存，避免重复联网。
     */
    suspend fun refreshIndex(
        repo: RepoDescriptor = RepoDescriptor.OFFICIAL,
        force: Boolean = false,
    ): Result<IndexRefresh> = withContext(Dispatchers.IO) {
        runCatching {
            val existing = cachedIndex(repo)
            if (!force && existing != null &&
                System.currentTimeMillis() - lastIndexFetchAt(repo) < INDEX_REFRESH_MIN_INTERVAL_MS
            ) {
                return@runCatching IndexRefresh(
                    updated = false, versionId = existing.versionId,
                    protocolVersion = existing.protocolVersion,
                    schoolCount = existing.schools.size,
                    protocolSupported = existing.protocolVersion == SchoolIndexDecoder.SUPPORTED_PROTOCOL_VERSION,
                )
            }

            val downloaded = downloadNewestIndex(repo, existing?.versionId)
            val index = downloaded.index
            android.util.Log.i(
                "WebImport",
                "索引下载成功: v${index.protocolVersion} ${index.versionId}，${index.schools.size} 校（来源 ${downloaded.url}）",
            )
            val protocolSupported =
                index.protocolVersion == SchoolIndexDecoder.SUPPORTED_PROTOCOL_VERSION

            // 协议不兼容时不覆盖本地缓存，保留旧索引可用，由调用方提示升级
            if (!protocolSupported) {
                return@runCatching IndexRefresh(
                    updated = false, versionId = index.versionId,
                    protocolVersion = index.protocolVersion,
                    schoolCount = index.schools.size,
                    protocolSupported = false,
                )
            }

            // 远端所有镜像都不比本地新：保留本地较新的缓存，避免被旧镜像回退
            if (existing != null && index.versionId < existing.versionId) {
                writeIndexMeta(repo, existing.versionId, existing.protocolVersion, downloaded.url)
                return@runCatching IndexRefresh(
                    updated = false, versionId = existing.versionId,
                    protocolVersion = existing.protocolVersion,
                    schoolCount = existing.schools.size,
                    protocolSupported = existing.protocolVersion == SchoolIndexDecoder.SUPPORTED_PROTOCOL_VERSION,
                )
            }

            val unchanged = existing != null && existing.versionId == index.versionId
            if (unchanged && !force) {
                writeIndexMeta(repo, index.versionId, index.protocolVersion, downloaded.url)
                return@runCatching IndexRefresh(
                    updated = false, versionId = index.versionId,
                    protocolVersion = index.protocolVersion,
                    schoolCount = index.schools.size,
                    protocolSupported = true,
                )
            }

            val dir = repoDir(repo)
            dir.mkdirs()
            val tmp = java.io.File(dir, "school_index.pb.tmp")
            tmp.writeBytes(downloaded.bytes)
            if (!tmp.renameTo(indexFile(repo))) {
                indexFile(repo).delete()
                if (!tmp.renameTo(indexFile(repo))) throw IOException("索引写入失败")
            }
            writeIndexMeta(repo, index.versionId, index.protocolVersion, downloaded.url)
            // 仅手动刷新索引（force）时清空脚本缓存；自动刷新索引不动脚本缓存
            if (force) {
                clearScriptsCache(repo)
            }
            IndexRefresh(
                updated = true, versionId = index.versionId,
                protocolVersion = index.protocolVersion,
                schoolCount = index.schools.size,
                protocolSupported = true,
            )
        }
    }

    /** 本地缓存的索引（未下载过返回 null）。 */
    fun cachedIndex(repo: RepoDescriptor = RepoDescriptor.OFFICIAL): SchoolIndexData? {
        val f = indexFile(repo)
        if (!f.exists()) return null
        return runCatching { SchoolIndexDecoder.decode(f.readBytes()) }.getOrNull()
    }

    // ---- 适配器脚本（懒加载） ----

    /**
     * 获取适配器 JS 内容：本地缓存优先（常驻，不按时间自动过期）；
     * 未命中或缓存损坏时从 main 分支 `resources/<schoolFolder>/<jsPath>` 下载并缓存。
     * 手动刷新索引（force）会清空脚本缓存，下次进入时重新下载。
     */
    suspend fun fetchAdapterScript(
        schoolFolder: String,
        jsPath: String,
        repo: RepoDescriptor = RepoDescriptor.OFFICIAL,
    ): Result<String> = withContext(Dispatchers.IO) {
        // 整段都在 IO 线程：脚本的读缓存/写缓存是磁盘 IO，调用方从主线程的
        // scope.launch 进来，不切线程会让"点适配器"到进浏览器之间整段卡住
        runCatching {
            val file = scriptFile(repo, schoolFolder, jsPath)
            val cached = if (file.exists()) runCatching { file.readText() }.getOrNull() else null
            val validCached = cached?.takeIf {
                it.contains("shiguangBridge") || it.contains("AndroidBridge")
            }
            if (validCached != null) return@runCatching validCached

            val bytes = download(repo, repo.mainBranch, "resources/$schoolFolder/$jsPath").getOrThrow()
            val text = String(bytes, Charsets.UTF_8)
            if (!text.contains("shiguangBridge") && !text.contains("AndroidBridge")) {
                throw IOException("脚本内容异常（缺少桥协议调用），已拒绝缓存")
            }
            file.parentFile?.mkdirs()
            file.writeText(text)
            android.util.Log.i("WebImport", "适配器脚本下载成功: $schoolFolder/$jsPath (${bytes.size}B)")
            text
        }
    }

    private fun scriptFile(repo: RepoDescriptor, schoolFolder: String, jsPath: String) =
        java.io.File(java.io.File(repoDir(repo), "scripts/$schoolFolder"), jsPath)

    companion object {
        private const val INDEX_PATH = "school_index.pb"
    }
}
