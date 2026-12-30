package com.buguake.timetable.campus.ui

import com.buguake.timetable.ui.theme.*

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.buguake.timetable.campus.YunmeiNetworkException
import com.buguake.timetable.campus.laundry.LaundryStore
import com.buguake.timetable.campus.laundry.LaundryStoreItem
import com.buguake.timetable.campus.laundry.ShunshuiClient
import com.buguake.timetable.campus.laundry.distanceKm
import com.buguake.timetable.campus.laundry.distanceLabel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 洗衣房 · 门店选择页（功能的入口）。
 *
 * 双通道发现门店：附近门店（按坐标，主通道）+ 门店名搜索（兜底）。
 * 实测搜索只匹配门店名子串且结果不全，提示语必须引导输入完整校名；
 * 定位仅在你点「附近门店」时用一次，拒绝授权不阻断（退化为搜索通道）。
 */
@Composable
fun LaundryStorePicker(
    store: LaundryStore,
    client: ShunshuiClient,
    showSnackbar: (String) -> Unit,
    onSelect: (LaundryStoreItem) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var keyword by remember { mutableStateOf(store.lastKeyword) }
    var results by remember { mutableStateOf<List<LaundryStoreItem>>(emptyList()) }
    var searched by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }
    // 仅内存：用户本次会话的定位坐标（不入库、不上传）
    var userLoc by remember { mutableStateOf<Pair<Double, Double>?>(null) }
    var locating by remember { mutableStateOf(false) }
    var locationUsable by remember { mutableStateOf(hasCoarseLocation(context)) }

    suspend fun searchNow(kw: String) {
        searching = true
        searchError = null
        try {
            // 防抖取消旧请求不能当成搜索失败展示
            val res = try {
                Result.success(client.searchStores(kw))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            results = res.getOrDefault(emptyList())
            res.exceptionOrNull()?.let { err ->
                searchError = err.message ?: "网络请求失败"
            }
            searched = true
            store.lastKeyword = kw
        } finally {
            searching = false
        }
    }

    suspend fun fetchNearbyNow() {
        val loc = userLoc ?: return
        locating = true
        try {
            val res = try {
                Result.success(client.nearStores(loc.first, loc.second))
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            }
            if (res.isFailure) {
                showSnackbar(res.exceptionOrNull()?.message ?: "网络请求失败")
                return
            }
            val list = res.getOrDefault(emptyList())
            if (list.isNotEmpty()) {
                results = list
                searchError = null
                store.saveCandidates(list)
                searched = false
            } else {
                showSnackbar("附近没找到门店，试试直接搜索学校名")
            }
        } finally {
            locating = false
        }
    }

    fun locateAndFetch() {
        scope.launch {
            if (userLoc == null) {
                userLoc = lastKnownLocation(context)
                if (userLoc == null) {
                    showSnackbar("拿不到定位，请直接搜索学校名")
                    return@launch
                }
            }
            fetchNearbyNow()
        }
    }

    val locationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        locationUsable = granted && hasCoarseLocation(context)
        if (granted) {
            locateAndFetch()
        } else if (!locationUsable) {
            showSnackbar("未授权定位，可直接搜索学校全名")
        }
    }

    // 搜索 400ms 防抖；空串清空结果
    LaunchedEffect(keyword) {
        val kw = keyword.trim()
        if (kw.isEmpty()) {
            results = emptyList(); searched = false; searching = false; searchError = null
            return@LaunchedEffect
        }
        delay(400)
        searchNow(kw)
    }

    // 打开时先展示上次「附近门店」的缓存候选（离线也可切换）
    LaunchedEffect(Unit) {
        if (keyword.isBlank()) {
            store.loadCandidates()?.let { (cached, _) -> results = cached }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(pageSurfaceColor())
            // 门店搜索框在顶部：键盘弹起时上移，避免被键盘盖住
            .imePadding(),
    ) {
            CampusTopBar(title = "选择门店", onBack = onBack)

            StickerTextField(
                value = keyword,
                onValueChange = { keyword = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                placeholder = "输入完整学校/门店名",
                leadingIcon = SketchSearch,
                trailingIcon = if (searching) {
                    {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp).padding(end = 4.dp),
                            strokeWidth = 2.dp,
                        )
                    }
                } else null,
            )

            Row(
                Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StickerButton(
                    text = if (locating) "定位中…" else "附近门店",
                    onClick = {
                        if (locationUsable) locateAndFetch()
                        else locationLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                    },
                    enabled = !locating,
                    icon = SketchPin,
                )
                if (!locationUsable) {
                    Text(
                        "未开定位 · 用学校全名搜索",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            val recent = store.recentStores()
            val showRecent = keyword.isBlank() && recent.isNotEmpty()
            if (showRecent) {
                Text(
                    "最近选择",
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
            val recentIds = if (showRecent) recent.map { it.id }.toSet() else emptySet()

            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (showRecent) {
                    items(recent, key = { "recent_${it.id}" }) { s ->
                        StoreCard(s, userLoc = null) { onSelect(s) }
                    }
                    item { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)) }
                }
                if (searched && results.isEmpty() && !searching) {
                    item {
                        Text(
                            searchError?.let { "搜索失败：$it" } ?: "没搜到，换个更完整的名称试试",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (searchError != null) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 24.dp),
                        )
                    }
                }
                items(results.filter { it.id !in recentIds }, key = { "r_${it.id}" }) { s ->
                    StoreCard(s, userLoc = userLoc) { onSelect(s) }
                }
            }
    }
}

/** 门店卡片：名称 / 地址 / 标签（+ 附近模式下的距离）。 */
@Composable
private fun StoreCard(s: LaundryStoreItem, userLoc: Pair<Double, Double>?, onClick: () -> Unit) {
    StickerCard(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        shadowOffset = 2.dp,
    ) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(s.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (s.address.isNotBlank()) {
                    Text(
                        s.address,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                    )
                }
                if (s.tags.isNotEmpty()) {
                    Text(
                        s.tags.joinToString(" · "),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            userLoc?.let { loc ->
                Spacer(Modifier.width(8.dp))
                StickerBadge(distanceLabel(distanceKm(loc.first, loc.second, s.lat, s.lng)))
            }
        }
    }
}

private fun hasCoarseLocation(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED

/** 一次性取系统最近已知位置（不申请后台、不持续监听）；拿不到返回 null。 */
private fun lastKnownLocation(context: Context): Pair<Double, Double>? {
    if (!hasCoarseLocation(context)) return null
    val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager ?: return null
    var best: Location? = null
    var bestAccuracy = Float.MAX_VALUE
    for (provider in lm.getProviders(true)) {
        val l = runCatching { lm.getLastKnownLocation(provider) }.getOrNull() ?: continue
        if (l.accuracy < bestAccuracy) {
            best = l
            bestAccuracy = l.accuracy
        }
    }
    return best?.let { it.latitude to it.longitude }
}
