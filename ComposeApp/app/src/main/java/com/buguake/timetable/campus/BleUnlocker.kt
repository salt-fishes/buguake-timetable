package com.buguake.timetable.campus

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.random.Random

/** 开门流程状态（UI 渲染进度与提示）。 */
data class UnlockUiState(
    val running: Boolean = false,
    val phase: String = "",
    val done: Boolean = false,
    val failed: Boolean = false,
)

/**
 * 蓝牙开门执行器：优先用已学到的真实 MAC 快速直连；连不上/掉线/超时自动回退扫描。
 * 扫描连接成功后记住真实 MAC，下次即可跳过扫描快速开门。
 *
 * 指令格式移植自 zxy19/yunmei_unintelligent（MIT）UnlockService.getPwd：
 * 0xD0, len=secret.len+14, secret, 0xA5, 6 位随机数字（每字节一位）, "ID01", 0xA7。
 * 使用 Android 原生 BLE API（原项目依赖 FastBLE 库，此处不引入）。
 */
class BleUnlocker(private val context: Context) {

    private val _state = MutableStateFlow(UnlockUiState())
    val state: StateFlow<UnlockUiState> = _state

    private var job: Job? = null

    fun bluetoothAdapter(): BluetoothAdapter? =
        (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    fun unlock(lock: YmLock) {
        if (_state.value.running) return
        _state.value = UnlockUiState(running = true, phase = "准备中…")
        job = CoroutineScope(Dispatchers.IO).launch {
            try {
                performUnlock(lock)
                _state.value = UnlockUiState(running = false, phase = "开门完成", done = true)
            } catch (t: Throwable) {
                _state.value = UnlockUiState(running = false, phase = t.message ?: "开门失败", failed = true)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun performUnlock(lock: YmLock) {
        val adapter = bluetoothAdapter() ?: throw YunmeiException("设备不支持蓝牙")
        if (!adapter.isEnabled) throw YunmeiException("请先开启蓝牙")

        val store = CampusStore.getInstance(context)
        val knownMac = store.learnedMac(lock.label).ifBlank { lock.mac }

        if (knownMac.isNotBlank()) {
            setPhase("快速连接中…")
            val ok = try {
                connectAndWrite(adapter.getRemoteDevice(knownMac), lock)
                true
            } catch (t: Throwable) {
                false
            }
            if (ok) {
                persistMac(store, lock, knownMac)
                return
            }
            setPhase("快速连接失败，改用扫描…")
        }

        val scanned = scanFirstDevice(adapter, lock)
        connectAndWrite(scanned.device, lock)
        persistMac(store, lock, scanned.device.address)
    }

    /** 连接 → 订阅 → 写指令 → 断开；任一步失败抛出异常，供上层回退扫描。 */
    @SuppressLint("MissingPermission")
    private suspend fun connectAndWrite(device: android.bluetooth.BluetoothDevice, lock: YmLock) {
        val written = CompletableDeferred<Unit>()
        val gatt = connectGatt(device, lock, written)
        try {
            setPhase("写入开门指令…")
            val ok = withTimeoutOrNull(12_000) { written.await() }
            if (ok == null) {
                val error = YunmeiException("开门超时，请靠近宿舍门重试")
                written.completeExceptionally(error)
                throw error
            }
            // 留出门锁执行时间，随后断开
            delay(600)
        } finally {
            withContext(Dispatchers.IO) { runCatching { gatt.disconnect(); gatt.close() } }
        }
    }

    /** 记住真实 MAC，下次即可跳过扫描直连。 */
    private fun persistMac(store: CampusStore, lock: YmLock, mac: String) {
        if (mac.isBlank()) return
        lock.mac = mac
        if (store.learnedMac(lock.label) != mac) runCatching { store.saveLearnedMac(lock.label, mac) }
    }

    private fun setPhase(text: String) {
        _state.value = _state.value.copy(phase = text)
    }

    /** 扫描第一个广播目标服务 UUID 的设备（15 秒超时）。 */
    @SuppressLint("MissingPermission")
    private suspend fun scanFirstDevice(adapter: BluetoothAdapter, lock: YmLock): android.bluetooth.le.ScanResult =
        suspendCancellableCoroutine { cont ->
            val scanner = adapter.bluetoothLeScanner
            if (scanner == null) {
                cont.resumeWithException(YunmeiException("蓝牙扫描不可用"))
                return@suspendCancellableCoroutine
            }
            setPhase("扫描门锁（请靠近宿舍门）…")
            lateinit var scanCb: android.bluetooth.le.ScanCallback
            scanCb = object : android.bluetooth.le.ScanCallback() {
                override fun onScanResult(callbackType: Int, result: android.bluetooth.le.ScanResult) {
                    runCatching { scanner.stopScan(this) }
                    setPhase("找到门锁，连接中…")
                    if (cont.isActive) cont.resume(result)
                }

                override fun onScanFailed(errorCode: Int) {
                    if (cont.isActive) cont.resumeWithException(YunmeiException("扫描失败（错误码 $errorCode）"))
                }
            }
            val filter = android.bluetooth.le.ScanFilter.Builder()
                .setServiceUuid(ParcelUuid(UUID.fromString(lock.serviceUuid)))
                .build()
            scanner.startScan(
                listOf(filter),
                android.bluetooth.le.ScanSettings.Builder()
                    .setScanMode(android.bluetooth.le.ScanSettings.SCAN_MODE_LOW_LATENCY)
                    .build(),
                scanCb,
            )
            CoroutineScope(Dispatchers.IO).launch {
                delay(15_000)
                runCatching { scanner.stopScan(scanCb) }
                if (cont.isActive) cont.resumeWithException(YunmeiException("附近未发现门锁，请靠近宿舍门重试"))
            }
        }

    /** 连接并走完整链路；任何一步失败都会以异常完结 [written]。 */
    @SuppressLint("MissingPermission")
    private fun connectGatt(
        device: android.bluetooth.BluetoothDevice,
        lock: YmLock,
        written: CompletableDeferred<Unit>,
    ): BluetoothGatt = device.connectGatt(context, false, object : BluetoothGattCallback() {
        private val mainHandler = Handler(Looper.getMainLooper())
        private var chunks: List<ByteArray> = emptyList()
        private var chunkIndex = 0

        private fun fail(message: String) {
            mainHandler.removeCallbacksAndMessages(null)
            if (written.isCompleted) return
            setPhase(message)
            written.completeExceptionally(YunmeiException(message))
        }

        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> gatt.discoverServices()
                BluetoothProfile.STATE_DISCONNECTED -> {
                    fail("连接已断开")
                    gatt.close()
                }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) return fail("服务发现失败")
            val service = gatt.getService(UUID.fromString(lock.serviceUuid))
            val notifyChar = service?.getCharacteristic(UUID.fromString(lock.notifyCharUuid))
            val writeChar = service?.getCharacteristic(UUID.fromString(lock.writeCharUuid))
            if (service == null || notifyChar == null || writeChar == null) return fail("门锁特征值缺失")
            gatt.setCharacteristicNotification(notifyChar, true)
            val cccd = notifyChar.getDescriptor(UUID.fromString("00002902-0000-1000-8000-00805f9b34fb"))
            if (cccd != null) {
                cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                if (!gatt.writeDescriptor(cccd)) fail("订阅失败")
            } else {
                writeCommand(gatt, writeChar)
            }
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) return fail("订阅失败（状态 $status）")
            val service = gatt.getService(UUID.fromString(lock.serviceUuid))
            val writeChar = service?.getCharacteristic(UUID.fromString(lock.writeCharUuid))
            if (writeChar != null) writeCommand(gatt, writeChar)
        }

        override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            if (written.isCompleted) return
            if (status != BluetoothGatt.GATT_SUCCESS) {
                android.util.Log.w(
                    "WebImport",
                    "写开门指令失败：第 ${chunkIndex + 1}/${chunks.size} 包，状态 $status",
                )
                fail("指令写入失败（状态 $status）")
                return
            }
            chunkIndex++
            if (chunkIndex >= chunks.size) {
                setPhase("开门完成")
                written.complete(Unit)
                return
            }
            // 官方客户端在每包成功回调后等 100ms，再发下一包。
            mainHandler.postDelayed({
                if (!written.isCompleted) writeNextChunk(gatt, characteristic)
            }, BLE_CHUNK_INTERVAL_MS)
        }

        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            android.util.Log.i(
                "WebImport",
                "门锁回执: ${characteristic.value?.joinToString("") { "%02x".format(it) }}"
            )
        }

        @SuppressLint("MissingPermission")
        private fun writeCommand(gatt: BluetoothGatt, writeChar: BluetoothGattCharacteristic) {
            chunks = splitBleCommand(buildUnlockPayload(lock.secret))
            chunkIndex = 0
            writeNextChunk(gatt, writeChar)
        }

        /** 按官方客户端做法：20 字节一包，等上一包成功回调后再发下一包。 */
        @SuppressLint("MissingPermission")
        private fun writeNextChunk(gatt: BluetoothGatt, writeChar: BluetoothGattCharacteristic) {
            val chunk = chunks.getOrNull(chunkIndex) ?: return
            android.util.Log.i(
                "WebImport",
                "写开门指令：第 ${chunkIndex + 1}/${chunks.size} 包，${chunk.size} 字节",
            )
            val ok: Boolean = if (android.os.Build.VERSION.SDK_INT >= 33) {
                gatt.writeCharacteristic(writeChar, chunk, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) ==
                    BluetoothGatt.GATT_SUCCESS
            } else {
                @Suppress("DEPRECATION")
                run {
                    writeChar.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                    writeChar.value = chunk
                    gatt.writeCharacteristic(writeChar)
                }
            }
            if (!ok) fail("指令写入被拒绝")
        }
    }, android.bluetooth.BluetoothDevice.TRANSPORT_LE)

    /** 开门指令 payload（协议见类注释）。 */
    internal fun buildUnlockPayload(secret: String): ByteArray {
        val out = ByteArrayOutputStream()
        var pw = Random.nextInt(1_000_000)
        out.write(0xD0)
        out.write(secret.length + 2 + 2 + 10)
        out.write(secret.toByteArray(Charsets.UTF_8))
        out.write(0xA5)
        repeat(6) {
            out.write(pw % 10)
            pw /= 10
        }
        out.write(0x49) // I
        out.write(0x44) // D
        out.write(0x30) // 0
        out.write(0x31) // 1
        out.write(0xA7)
        return out.toByteArray()
    }
}

/** 官方客户端固定按 20 字节一包发送；部分门锁特征值缓冲区只有 20 字节。 */
internal const val BLE_CHUNK_SIZE = 20

/** 官方客户端在每包成功回调后等 100ms，给门锁固件留出处理时间。 */
private const val BLE_CHUNK_INTERVAL_MS = 100L

/** 把完整开门指令切成 20 字节一包；末包不足 20 字节也照发。 */
internal fun splitBleCommand(
    payload: ByteArray,
    chunkSize: Int = BLE_CHUNK_SIZE,
): List<ByteArray> {
    require(chunkSize > 0) { "chunkSize must be positive" }
    return payload.toList().chunked(chunkSize).map { it.toByteArray() }
}
