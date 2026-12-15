/*
 * 橘瓣 OrangeChat
 * 衍生自 RikkaHub (https://github.com/rikkahub/rikkahub)，原作者 RE
 * 本项目基于 GNU AGPL v3 开源，详见根目录 LICENSE 文件
 */

package me.rerere.rikkahub.data.toy

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

private const val TAG = "ToyManager"

/** 一款玩具能做什么：页面和工具都按这个自动生成，加新款只加一行 */
data class ToyProfile(
    val model: String,
    val displayName: String,
    val suckModes: Int,
    val suckLevels: Int,
)

/** 脚本里的一步：level 0 表示停顿；seconds 为空表示一直保持 */
data class ToyStep(val mode: Int, val level: Int, val seconds: Double?)

data class ToyState(
    val bluetoothOn: Boolean = true,
    val hasPermission: Boolean = true,
    val scanning: Boolean = false,
    val connecting: Boolean = false,
    val connected: Boolean = false,
    val deviceName: String? = null,
    val profile: ToyProfile? = null,
    val battery: Int? = null,
    val mode: Int = 0,
    val level: Int = 0,
    /** 当前这一步还剩几秒；null 表示一直保持或没在动 */
    val stepRemaining: Int? = null,
    /** 脚本是否在跑（多步或有时长） */
    val scriptRunning: Boolean = false,
    val message: String? = null,
)

/**
 * 司沃康 BLE（0x55 协议）直连。官方 App 同款连法：connectGatt(autoConnect=false, LE)，不配对。
 * 服务 FFE0，写 FFE1，通知 FFE2。吮吸：55 09 头 00 模式 档位 [00]；停：55 09 00 00 00 00 [00]。
 * 电量：发 55 02 00 00 00 00 00，通知回 55 02 电量 ...。2.0 协议 7 字节，否则 6 字节。
 */
@SuppressLint("MissingPermission")
object ToyManager {
    private val SERVICE: UUID = UUID.fromString("0000ffe0-0000-1000-8000-00805f9b34fb")
    private val WRITE: UUID = UUID.fromString("0000ffe1-0000-1000-8000-00805f9b34fb")
    private val NOTIFY: UUID = UUID.fromString("0000ffe2-0000-1000-8000-00805f9b34fb")
    private val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    private const val PREFS = "toy_manager"
    private const val KEY_ADDR = "last_address"
    private const val KEY_NAME = "last_name"
    private const val KEY_V2 = "last_v2"

    /** 已知型号；没列到的司沃康设备按 8 模式 5 档兜底 */
    private val profiles = mapOf(
        "SX589A" to ToyProfile("SX589A", "青提", 8, 5),
    )

    private fun profileFor(name: String?): ToyProfile =
        profiles[name?.uppercase()] ?: ToyProfile(name ?: "未知", name ?: "玩具", 8, 5)

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _state = MutableStateFlow(ToyState())
    val state: StateFlow<ToyState> = _state.asStateFlow()

    private lateinit var appContext: Context
    private var gatt: BluetoothGatt? = null
    private var writeChar: BluetoothGattCharacteristic? = null
    private var isV2 = true
    private val writeMutex = Mutex()
    private var pendingWrite: CompletableDeferred<Boolean>? = null
    private var pendingConnect: CompletableDeferred<Boolean>? = null
    private var scriptJob: Job? = null
    private var batteryJob: Job? = null

    fun init(context: Context) {
        if (!::appContext.isInitialized) appContext = context.applicationContext
    }

    private fun prefs() = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 配过玩具才注册工具 */
    fun hasPairedToy(context: Context): Boolean {
        init(context)
        return prefs().getString(KEY_ADDR, null) != null
    }

    fun pairedName(): String? = if (::appContext.isInitialized) prefs().getString(KEY_NAME, null) else null

    fun forget() {
        disconnect()
        prefs().edit().clear().apply()
        _state.update { ToyState() }
    }

    fun permissionsNeeded(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.ACCESS_FINE_LOCATION,
            )
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }

    fun hasPermission(): Boolean = permissionsNeeded().all {
        ContextCompat.checkSelfPermission(appContext, it) == PackageManager.PERMISSION_GRANTED
    }

    private fun adapter(): BluetoothAdapter? =
        (appContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter

    private fun refreshEnv(): Boolean {
        val perm = hasPermission()
        val on = adapter()?.isEnabled == true
        _state.update { it.copy(hasPermission = perm, bluetoothOn = on) }
        return perm && on
    }

    /** 只看当前是否连着，不发起连接 */
    fun isConnected(): Boolean = _state.value.connected && gatt != null

    /** 确保已连接：连着直接返回；有记住的设备直接连；否则扫描司沃康设备 */
    private val connectMutex = Mutex()

    suspend fun ensureConnected(): Boolean = connectMutex.withLock { ensureConnectedLocked() }

    private suspend fun ensureConnectedLocked(): Boolean {
        if (_state.value.connected && gatt != null) return true
        if (!refreshEnv()) {
            _state.update {
                it.copy(message = if (!it.hasPermission) "还没给附近设备权限" else "手机蓝牙没开")
            }
            return false
        }
        val addr = prefs().getString(KEY_ADDR, null)
        if (addr != null) {
            isV2 = prefs().getBoolean(KEY_V2, true)
            val dev = runCatching { adapter()?.getRemoteDevice(addr) }.getOrNull()
            if (dev != null && connect(dev, prefs().getString(KEY_NAME, null))) return true
        }
        val found = scan() ?: run {
            _state.update { it.copy(message = "没找到玩具，开机后靠近手机再试") }
            return false
        }
        return connect(found.first, found.second)
    }

    private suspend fun scan(): Pair<BluetoothDevice, String?>? {
        val scanner = adapter()?.bluetoothLeScanner ?: return null
        _state.update { it.copy(scanning = true, message = "正在找玩具") }
        val result = CompletableDeferred<Pair<BluetoothDevice, String?>>()
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, r: ScanResult) {
                val data = r.scanRecord?.manufacturerSpecificData ?: return
                if (data.size() == 0) return
                val b = data.valueAt(0) ?: return
                if (b.size >= 12 && b[0] == 0x53.toByte() && b[1] == 0x56.toByte() && b[2] == 0x41.toByte()) {
                    isV2 = b[3].toInt() == 2 && b.size >= 16
                    result.complete(r.device to (r.device.name ?: r.scanRecord?.deviceName))
                }
            }
        }
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        runCatching { scanner.startScan(null, settings, cb) }
        val found = withTimeoutOrNull(12_000) { result.await() }
        runCatching { scanner.stopScan(cb) }
        _state.update { it.copy(scanning = false) }
        return found
    }

    private suspend fun connect(dev: BluetoothDevice, name: String?): Boolean {
        _state.update { it.copy(connecting = true, message = "正在连接") }
        runCatching { gatt?.close() }
        gatt = null
        writeChar = null
        val done = CompletableDeferred<Boolean>()
        pendingConnect = done
        gatt = dev.connectGatt(appContext, false, callback, BluetoothDevice.TRANSPORT_LE)
        val ok = withTimeoutOrNull(12_000) { done.await() } == true
        pendingConnect = null
        if (!ok) {
            runCatching { gatt?.close() }
            gatt = null
            _state.update { it.copy(connecting = false, connected = false, message = "连接失败，玩具可能被别的 App 连着") }
            return false
        }
        val shownName = name ?: dev.name
        prefs().edit()
            .putString(KEY_ADDR, dev.address)
            .putString(KEY_NAME, shownName)
            .putBoolean(KEY_V2, isV2)
            .apply()
        _state.update {
            it.copy(
                connecting = false, connected = true, deviceName = shownName,
                profile = profileFor(shownName), message = null,
            )
        }
        // 先停一下（官方连上后也会发停止），再读电量
        write(suckFrame(0, 0))
        startBatteryLoop()
        return true
    }

    fun disconnect() {
        scriptJob?.cancel()
        batteryJob?.cancel()
        val g = gatt
        _state.update {
            it.copy(connected = false, connecting = false, mode = 0, level = 0, stepRemaining = null, scriptRunning = false)
        }
        scope.launch {
            if (g != null && writeChar != null) write(suckFrame(0, 0))
            if (gatt === g) {
                gatt = null
                writeChar = null
            }
            runCatching { g?.disconnect(); g?.close() }
        }
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            Log.d(TAG, "state status=$status new=$newState")
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                g.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                pendingConnect?.complete(false)
                pendingWrite?.complete(false)
                if (gatt === g) {
                    runCatching { g.close() }
                    gatt = null
                    writeChar = null
                    scriptJob?.cancel()
                    batteryJob?.cancel()
                    _state.update {
                        it.copy(connected = false, mode = 0, level = 0, stepRemaining = null, scriptRunning = false, message = "玩具断开了")
                    }
                }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val svc = g.getService(SERVICE)
            val w = svc?.getCharacteristic(WRITE)
            if (w == null) {
                pendingConnect?.complete(false)
                return
            }
            writeChar = w
            svc.getCharacteristic(NOTIFY)?.let { n ->
                g.setCharacteristicNotification(n, true)
                n.getDescriptor(CCCD)?.let { d ->
                    if (Build.VERSION.SDK_INT >= 33) {
                        g.writeDescriptor(d, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                    } else {
                        @Suppress("DEPRECATION")
                        d.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                        @Suppress("DEPRECATION")
                        g.writeDescriptor(d)
                    }
                }
            }
            scope.launch {
                delay(600)
                pendingConnect?.complete(true)
            }
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            scope.launch {
                delay(100)
                pendingConnect?.complete(true)
            }
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            pendingWrite?.complete(status == BluetoothGatt.GATT_SUCCESS)
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            handleNotify(c.value ?: return)
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) {
            handleNotify(value)
        }
    }

    private fun handleNotify(v: ByteArray) {
        if (v.size < 4) return
        val b0 = v[0].toInt() and 0xFF
        val b1 = v[1].toInt() and 0xFF
        val battery = when {
            b0 == 0x55 && b1 == 0x02 -> minOf(v[2].toInt() and 0xFF, 100)
            b0 == 0x12 && b1 == 0x80 -> v[3].toInt() and 0xFF
            else -> null
        }
        if (battery != null) _state.update { it.copy(battery = battery) }
    }

    private fun startBatteryLoop() {
        batteryJob?.cancel()
        batteryJob = scope.launch {
            while (isActive && _state.value.connected) {
                write(frame(0x02, 0, 0, 0))
                delay(60_000)
            }
        }
    }

    /** 立刻读一次电量（状态查询用），最多等 1.5 秒 */
    suspend fun refreshBattery(): Int? {
        if (!_state.value.connected) return _state.value.battery
        write(frame(0x02, 0, 0, 0))
        delay(800)
        return _state.value.battery
    }

    private fun frame(cmd: Int, head: Int, mode: Int, level: Int): ByteArray {
        val b = byteArrayOf(0x55, cmd.toByte(), head.toByte(), 0, mode.toByte(), level.toByte())
        return if (isV2) b + byteArrayOf(0) else b
    }

    private fun suckFrame(mode: Int, level: Int) = frame(0x09, 0, mode, level)

    private suspend fun write(bytes: ByteArray): Boolean = writeMutex.withLock {
        val g = gatt ?: return false
        val c = writeChar ?: return false
        val done = CompletableDeferred<Boolean>()
        pendingWrite = done
        val started = runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                g.writeCharacteristic(c, bytes, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) == BluetoothGatt.GATT_SUCCESS
            } else {
                @Suppress("DEPRECATION")
                c.value = bytes
                c.writeType = BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                @Suppress("DEPRECATION")
                g.writeCharacteristic(c)
            }
        }.getOrDefault(false)
        // 青提 FFE1 只支持无响应写入；回调不一定来，发出去就算成功，间隔 100ms 同官方
        if (started) withTimeoutOrNull(150) { done.await() }
        pendingWrite = null
        delay(100)
        started
    }

    private suspend fun applySuck(mode: Int, level: Int): Boolean {
        val ok = if (level <= 0) write(suckFrame(0, 0)) else write(suckFrame(mode, level))
        if (ok) _state.update { it.copy(mode = if (level <= 0) 0 else mode, level = maxOf(level, 0)) }
        return ok
    }

    /** 页面点按：立即生效、一直保持，打断正在跑的脚本 */
    fun setNow(mode: Int, level: Int) {
        scriptJob?.cancel()
        scriptJob = scope.launch {
            if (!ensureConnected()) return@launch
            applySuck(mode, level)
            _state.update { it.copy(stepRemaining = null, scriptRunning = false) }
        }
    }

    /** 立刻停 */
    suspend fun stopNow(): Boolean {
        scriptJob?.cancel()
        scriptJob = null
        _state.update { it.copy(stepRemaining = null, scriptRunning = false) }
        if (!_state.value.connected) return true
        return applySuck(0, 0)
    }

    fun stopAsync() {
        scope.launch { stopNow() }
    }

    /**
     * 跑脚本：steps 按顺序执行，repeat 次（-1 一直循环）。
     * 最后一步没写 seconds 就一直保持；全部有时长且次数有限时，跑完自动停。
     */
    fun play(steps: List<ToyStep>, repeat: Int) {
        scriptJob?.cancel()
        scriptJob = scope.launch {
            _state.update { it.copy(scriptRunning = true) }
            var round = 0
            try {
                loop@ while (isActive && (repeat < 0 || round < repeat)) {
                    for (s in steps) {
                        if (!applySuck(s.mode, s.level)) break@loop
                        val sec = s.seconds ?: run {
                            _state.update { it.copy(stepRemaining = null, scriptRunning = false) }
                            return@launch
                        }
                        var left = (sec * 1000).toLong()
                        while (left > 0 && isActive) {
                            _state.update { it.copy(stepRemaining = ((left + 999) / 1000).toInt()) }
                            val d = minOf(left, 1000L)
                            delay(d)
                            left -= d
                        }
                    }
                    round++
                }
                applySuck(0, 0)
            } finally {
                _state.update { it.copy(stepRemaining = null, scriptRunning = false) }
            }
        }
    }
}
