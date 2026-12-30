package com.buguake.timetable.campus.ui

import com.buguake.timetable.ui.theme.*

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.buguake.timetable.campus.laundry.DeviceStatus
import com.buguake.timetable.campus.laundry.LaundryDevice
import com.buguake.timetable.campus.laundry.LaundryHouse
import com.buguake.timetable.campus.laundry.LaundryStoreInfo
import com.buguake.timetable.campus.laundry.LaundryWidgetData
import com.buguake.timetable.campus.laundry.LaundryWidgetRow
import com.buguake.timetable.campus.laundry.LaundryJump
import com.buguake.timetable.campus.laundry.LaundryStore
import com.buguake.timetable.campus.laundry.ShunshuiClient
import com.buguake.timetable.widget.LaundryWidgetProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 洗衣房 · 主页（当前门店 + 楼栋列表）。
 * 门店栏可点击换门店；门店详情（分类+楼栋）缓存离线可用，失败时提示并保留缓存。
 */
@Composable
fun LaundryHome(
    store: LaundryStore,
    client: ShunshuiClient,
    showSnackbar: (String) -> Unit,
    onPickStore: () -> Unit,
    onOpenHouse: (LaundryHouse, LaundryStoreInfo) -> Unit,
    onBack: () -> Unit,
    /** 每次详情加载结束回传最终 info（网络或缓存），供上层做"无楼栋直达"判断。 */
    onInfoLoaded: (LaundryStoreInfo?) -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val default = store.defaultStore()
    var info by remember { mutableStateOf<LaundryStoreInfo?>(null) }
    var loading by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }

    fun loadInfo() {
        val d = default ?: return
        scope.launch {
            loading = true
            loadError = null
            try {
                info = client.storeInfo(d)
                store.saveStoreInfo(d.id, info!!)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                loadError = e.message ?: "网络请求失败"
                if (info == null) info = store.loadStoreInfo(d.id)
            } finally {
                loading = false
                onInfoLoaded(info)
            }
        }
    }

    LaunchedEffect(default?.id) {
        if (default != null) {
            if (info == null) info = store.loadStoreInfo(default.id)
            loadInfo()
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(pageSurfaceColor()),
    ) {
            CampusTopBar(
                title = default?.name ?: "洗衣房",
                onBack = onBack,
                actions = {
                    IconButton(onClick = onPickStore) {
                        Icon(SketchPin, contentDescription = "选择门店")
                    }
                    if (loading) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else if (default != null) {
                        IconButton(onClick = { loadInfo() }) {
                            Icon(SketchRefresh, contentDescription = "刷新")
                        }
                    }
                },
            )

            if (default == null) {
                CampusEmptyState(
                    icon = LaundryIcon,
                    title = "还没有选择门店",
                    hint = "选择学校附近门店查看空闲洗衣机",
                    actionLabel = "选择门店",
                    onAction = onPickStore,
                )
            } else {
                val houses = info?.houses.orEmpty()
                // 有缓存楼栋时在线失败仍保留列表，只在顶部提示一次；无缓存时由中央错误态展示
                if (loadError != null && houses.isNotEmpty()) {
                    Text(
                        loadError.orEmpty(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
                if (info == null && loading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            CircularProgressIndicator()
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "正在读取门店信息…",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                } else if (houses.isEmpty() && !loading) {
                    if (loadError == null) {
                        // 无楼栋门店（实测如含辉苑，house 为空数组）：以门店整体作为"虚拟楼栋"直取设备
                        // （/wash/device/list 用 house_id=0，已实测可用）
                        LazyColumn(
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            item {
                                HouseCard(LaundryHouse(0, "全部设备", true, 0), highlighted = false) {
                                    onOpenHouse(
                                        LaundryHouse(0, default.name, true, 0),
                                        LaundryStoreInfo(default.id, info?.categories.orEmpty(), emptyList()),
                                    )
                                }
                            }
                        }
                    } else {
                        EmptyHint(
                            text = loadError ?: "该门店暂无楼栋信息",
                            actionLabel = "重试",
                            action = { loadInfo() },
                            secondaryLabel = "换门店",
                            secondaryAction = onPickStore,
                        )
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 104.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(houses, key = { it.id }) { h ->
                            HouseCard(h, highlighted = h.id == store.lastHouseId(default.id)) {
                                store.setLastHouseId(default.id, h.id)
                                info?.let { onOpenHouse(h, it) }
                            }
                        }
                    }
                }
            }
    }
}

/** 楼栋卡片：楼栋名 / 登记设备数 / 在线或停用；上次选择的楼栋高亮并带角标。 */
@Composable
private fun HouseCard(h: LaundryHouse, highlighted: Boolean, onClick: () -> Unit) {
    val dark = MaterialTheme.colorScheme.surface.luminance() < 0.5f
    val (pastelBg, pastelFg) = coursePaletteColors(4)
    StickerCard(
        onClick = onClick,
        containerColor = if (highlighted) pastelBg else stickerCardColor(),
        shadowOffset = 2.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        h.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = if (highlighted) pastelFg else MaterialTheme.colorScheme.onSurface,
                    )
                    if (highlighted) {
                        Spacer(Modifier.width(8.dp))
                        StickerBadge("上次", containerColor = stickerCardColor(), contentColor = MaterialTheme.colorScheme.onSurface)
                    }
                }
                Text(
                    "${h.count} 台" + if (h.onlineUse) "" else " · 已停用",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (highlighted) pastelFg.copy(alpha = 0.82f)
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Icon(
                SketchChevronRight,
                contentDescription = null,
                tint = if (highlighted) pastelFg else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun EmptyHint(
    text: String,
    actionLabel: String,
    action: () -> Unit,
    secondaryLabel: String? = null,
    secondaryAction: (() -> Unit)? = null,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(top = 80.dp, start = 16.dp, end = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 16.dp),
        )
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StickerButton(text = actionLabel, onClick = action)
            if (secondaryLabel != null && secondaryAction != null) {
                StickerButton(
                    text = secondaryLabel,
                    onClick = secondaryAction,
                    variant = StickerButtonVariant.Secondary,
                )
            }
        }
    }
}

/**
 * 洗衣房 · 设备状态页（洗衣机/烘干机等多分类，随门店动态渲染）。
 *
 * - 首次进入逐分类拉全（每类各自分页，翻到空页为止）；60s 轮询只重拉当前选中分类；
 * - 剩余时间为本地倒计时，不做每秒请求；
 * - 仅页面组合存活（可见）时轮询，本模块无任何后台任务。
 */
@Composable
fun LaundryDevices(
    store: LaundryStore,
    client: ShunshuiClient,
    info: LaundryStoreInfo,
    house: LaundryHouse,
    showSnackbar: (String) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val categories = info.categories
    var selected by rememberSaveable { mutableStateOf(0) }
    // categoryId → 设备列表；fetchAtMs 记录各类拉取时间（本地倒计时基准）
    val devices = remember { mutableStateMapOf<Int, List<LaundryDevice>>() }
    val fetchAtMs = remember { mutableStateMapOf<Int, Long>() }
    var loading by remember { mutableStateOf(categories.isNotEmpty()) }
    var refreshing by remember { mutableStateOf(false) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var reloadTick by remember { mutableStateOf(0) }
    var tick by remember { mutableStateOf(0) }

    val currentCategory = categories.getOrNull(selected) ?: categories.firstOrNull()

    /** 把当前内存中的各分类空闲数写入小组件数据并刷新桌面上已添加的实例。 */
    fun refreshWidget() {
        val rows = categories.mapNotNull { cat ->
            val list = devices[cat.id] ?: return@mapNotNull null
            LaundryWidgetRow(cat.name, list.count { it.status == DeviceStatus.IDLE && it.online }, list.size)
        }
        if (rows.isEmpty()) return
        store.saveWidgetSnapshot(
            LaundryWidgetData(
                storeId = info.storeId,
                houseId = house.id,
                houseName = house.name,
                updatedAt = System.currentTimeMillis(),
                rows = rows,
                categories = categories,
            ),
        )
        LaundryWidgetProvider.updateAll(context)
    }

    /** 拉取某分类；返回失败文案（成功为 null）。notifyError 仅在手动刷新时弹 Toast，轮询静默。 */
    suspend fun fetchCategory(catId: Int, notifyError: Boolean = false): String? {
        val res = try {
            Result.success(client.pagedDevices(info.storeId, house.id, catId))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
        res.onSuccess { list ->
            devices[catId] = list
            fetchAtMs[catId] = System.currentTimeMillis()
            store.saveSnapshot(info.storeId, house.id, list)
            refreshWidget()
        }
        val err = res.exceptionOrNull()?.let { it.message ?: "网络请求失败" }
        if (err != null && notifyError) showSnackbar(err)
        return err
    }

    // 首次进入：缓存快照先上屏，再逐分类拉全；全部失败且无缓存时区分错误态并提示一次
    LaunchedEffect(house.id, reloadTick) {
        store.loadSnapshot(info.storeId, house.id)?.let { (cached, at) ->
            if (devices.isEmpty() && cached.isNotEmpty()) {
                cached.groupBy { it.categoryId }.forEach { (k, v) ->
                    devices[k] = v
                    fetchAtMs[k] = at
                }
                loading = false
            }
        }
        if (devices.values.all { it.isEmpty() }) loading = true
        var firstError: String? = null
        categories.forEach { cat ->
            fetchCategory(cat.id)?.let { if (firstError == null) firstError = it }
        }
        loading = false
        if (firstError != null && devices.values.all { it.isEmpty() }) {
            loadError = firstError
        } else {
            loadError = null
        }
    }

    // 60s 校准轮询：倒计时本地每秒自减，每分钟向服务端校准一次（只重拉当前选中分类；失败静默）
    LaunchedEffect(house.id, selected) {
        while (isActive) {
            delay(60_000)
            currentCategory?.let { fetchCategory(it.id, notifyError = false) }
        }
    }

    // 本地倒计时驱动（每秒重组；无运行中设备时无可见变化）
    LaunchedEffect(Unit) {
        while (isActive) {
            delay(1_000)
            tick++
        }
    }

    Column(Modifier.fillMaxSize()) {
        CampusTopBar(
            title = house.name,
            onBack = onBack,
            actions = {
                IconButton(
                    onClick = {
                        val cat = currentCategory ?: return@IconButton
                        scope.launch {
                            refreshing = true
                            fetchCategory(cat.id, notifyError = true)
                            refreshing = false
                        }
                    },
                    enabled = !refreshing,
                ) {
                    if (refreshing) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(SketchRefresh, contentDescription = "刷新")
                    }
                }
            },
        )

        // 分类切换：只有 1 类时隐藏（单分类门店）
        if (categories.size > 1) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                items(categories.size) { i ->
                    val cat = categories[i]
                    val list = devices[cat.id].orEmpty()
                    val idle = list.count { it.status == DeviceStatus.IDLE && it.online }
                    StickerChip(
                        label = "${cat.name} $idle/${list.size}",
                        selected = i == selected,
                        onClick = { selected = i },
                    )
                }
            }
        }

        val list = currentCategory?.let { devices[it.id] }.orEmpty()
        val idleCount = list.count { it.status == DeviceStatus.IDLE && it.online }
        // 空闲的排前面，其次按剩余时间；离线/未知置底
        val sorted = list.sortedWith(
            compareBy<LaundryDevice> {
                when {
                    !it.online -> 3
                    it.status == DeviceStatus.IDLE -> 0
                    it.status == DeviceStatus.RUNNING -> 1
                    else -> 2
                }
            }.thenBy { it.remainSeconds },
        )

        if (loading && list.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        } else if (list.isEmpty() && loadError != null) {
            EmptyHint(
                text = "加载失败：${loadError.orEmpty()}",
                actionLabel = "重试",
                action = {
                    loadError = null
                    reloadTick++
                },
            )
        } else if (list.isEmpty()) {
            Text(
                "本楼暂无${currentCategory?.name ?: "设备"}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 48.dp),
                textAlign = TextAlign.Center,
            )
        } else {
            val updated = currentCategory?.let { fetchAtMs[it.id] }?.let { formatClock(it) } ?: "—"
            Text(
                "空闲 $idleCount / 共 ${list.size} · $updated 更新",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 104.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(sorted, key = { it.id }) { d ->
                    // tick 作为参数传入保证每秒重组：倒计时本地流逝，每 60s 向服务端校准
                    val remain = remainNow(d, fetchAtMs[d.categoryId] ?: 0L, tick)
                    // 设备增删 / 空闲排序变化时平滑移动，不再瞬移
                    androidx.compose.foundation.layout.Box(Modifier.animateItem()) {
                        DeviceCard(d, remainSec = remain) {
                            val opened = LaundryJump.openInMiniProgram(context, d.actionCode)
                            if (!opened) showSnackbar("跳转失败，链接已复制，可在微信内打开")
                        }
                    }
                }
            }
        }
    }
}

/** 剩余秒数 = 抓取时的剩余 − 已流逝（tick 仅用于让调用方每秒重算）。 */
private fun remainNow(d: LaundryDevice, nowMs: Long, tick: Int): Int {
    val elapsed = if (nowMs > 0) ((System.currentTimeMillis() - nowMs) / 1000).toInt() else 0
    return (d.remainSeconds - elapsed).coerceAtLeast(0)
}

/** 设备卡片：名称 / 状态 / 剩余时间 / 去开洗；空闲绿、运行橙贴纸面。 */
@Composable
private fun DeviceCard(d: LaundryDevice, remainSec: Int, onWash: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val idle = d.online && d.status == DeviceStatus.IDLE
    val running = d.online && d.status == DeviceStatus.RUNNING
    val (greenBg, greenFg) = coursePaletteColors(4)
    val (orangeBg, orangeFg) = coursePaletteColors(2)
    val bg = when {
        idle -> greenBg
        running -> orangeBg
        else -> stickerCardColor()
    }
    val fg = when {
        idle -> greenFg
        running -> orangeFg
        else -> cs.onSurface
    }
    StickerCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = bg,
        shadowOffset = 2.dp,
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    d.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = fg,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                )
                Box(
                    Modifier
                        .size(9.dp)
                        .background(fg.copy(alpha = if (idle || running) 0.85f else 0.5f), RoundedCornerShape(50))
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                when {
                    !d.online -> "离线"
                    d.status == DeviceStatus.IDLE -> "空闲"
                    d.status == DeviceStatus.RUNNING -> "剩余 ${formatRemain(remainSec)}"
                    d.status == DeviceStatus.PROTECTING -> "保护中"
                    else -> "未知"
                },
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = when {
                    idle || running -> fg
                    !d.online -> cs.onSurfaceVariant
                    d.status == DeviceStatus.PROTECTING -> cs.onSurfaceVariant
                    else -> cs.error
                },
            )
            Spacer(Modifier.height(8.dp))
            StickerButton(
                text = "去开洗",
                onClick = onWash,
                enabled = d.online && d.actionCode.isNotBlank(),
                variant = if (idle) StickerButtonVariant.Primary else StickerButtonVariant.Secondary,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private fun formatRemain(sec: Int): String = "%d:%02d".format(sec / 60, sec % 60)

private fun formatClock(ms: Long): String =
    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(ms))
