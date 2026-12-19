/*
 * GlucoLuma Sensor — direct Dexcom G6 connection (flow modelled on xDrip+ Ob1G5StateMachine, GPL-3.0-or-later).
 * Copyright (C) 2026 CWLL «SC.MEGAKOMP». GPL-3.0-or-later.
 */
package tk.glucodata.glucoluma.dexcom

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
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import tk.glucodata.Log
import tk.glucodata.glucoluma.companion.Companion
import java.util.ArrayDeque

/**
 * Talks to a Dexcom G6 transmitter every 5 minutes: authenticate, bond once, read the
 * transmitter time and the glucose, then let it go. Values go the same way as companion values
 * (alarms, notification, home, statistics, cloud).
 */
@SuppressLint("MissingPermission")
object G6Collector {
    private const val TAG = "G6Collector"
    private const val PREFS = "glucoluma"
    const val SOURCE = "Dexcom G6"

    private val main = Handler(Looper.getMainLooper())
    private var ctx: Context? = null
    private var gatt: BluetoothGatt? = null
    private var scanning = false
    private val ops = ArrayDeque<() -> Unit>()
    private var busy = false
    private var bondReceiver: BroadcastReceiver? = null

    @Volatile var status: String = "off"; private set
    @Volatile var sensorState: String = ""; private set
    @Volatile var lastMgdl: Int = 0; private set
    @Volatile var lastTime: Long = 0; private set
    @Volatile var battery: Int = -1; private set

    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    fun transmitterId(c: Context): String? = prefs(c).getString("g6Id", null)
    fun address(c: Context): String? = prefs(c).getString("g6Address", null)
    fun pendingCode(c: Context): String? = prefs(c).getString("g6StartCode", null)

    /** Save the 6-character transmitter ID and start. */
    fun configure(c: Context, id: String?) {
        val clean = id?.trim()?.uppercase()?.takeIf { it.length == 6 }
        prefs(c).edit().apply { if (clean == null) remove("g6Id") else putString("g6Id", clean); remove("g6Address") }.apply()
        stop()
        if (clean != null) ensure(c)
    }

    /** Starts a new sensor session with the 4-digit code at the next connection. */
    fun startSensor(c: Context, code: String) {
        if (!G6Protocol.validCode(code)) return
        prefs(c).edit().putString("g6StartCode", code).apply()
        status = "startPending"
    }

    @JvmStatic
    fun ensure(c: Context) {
        ctx = c.applicationContext
        if (transmitterId(c) == null) { status = "off"; return }
        main.post {
            if (gatt != null || scanning) return@post
            val addr = address(c)
            val adapter = (c.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
            if (adapter == null || !adapter.isEnabled) { status = "bluetoothOff"; return@post }
            if (addr != null) connect(adapter.getRemoteDevice(addr)) else scan(adapter)
        }
    }

    fun stop() {
        main.post {
            runCatching { stopScan() }
            runCatching { gatt?.disconnect(); gatt?.close() }
            gatt = null; ops.clear(); busy = false
            status = "off"
        }
    }

    // ---------------- scanning / connecting ----------------
    private val scanCb = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val c = ctx ?: return
            val id = transmitterId(c) ?: return
            val name = result.scanRecord?.deviceName ?: runCatching { result.device.name }.getOrNull()
            if (name == G6Protocol.advertisedName(id)) {
                stopScan()
                prefs(c).edit().putString("g6Address", result.device.address).apply()
                connect(result.device)
            }
        }
        override fun onScanFailed(errorCode: Int) { scanning = false; status = "scanFailed"; retry(60_000) }
    }

    private fun scan(adapter: BluetoothAdapter) {
        val scanner = adapter.bluetoothLeScanner ?: return
        scanning = true
        status = "searching"
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        runCatching { scanner.startScan(listOf<ScanFilter>(), settings, scanCb) }.onFailure { scanning = false; status = "permission" }
        main.postDelayed({ if (scanning) { stopScan(); status = "notFound"; retry(60_000) } }, 6 * 60_000L)
    }

    private fun stopScan() {
        if (!scanning) return
        scanning = false
        val adapter = (ctx?.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
        runCatching { adapter?.bluetoothLeScanner?.stopScan(scanCb) }
    }

    private fun connect(device: BluetoothDevice) {
        val c = ctx ?: return
        status = "waiting"
        gatt = if (Build.VERSION.SDK_INT >= 23) device.connectGatt(c, true, cb, BluetoothDevice.TRANSPORT_LE) else device.connectGatt(c, true, cb)
    }

    private fun retry(ms: Long) { ctx?.let { c -> main.postDelayed({ ensure(c) }, ms) } }

    // ---------------- serial GATT operations ----------------
    private fun enqueue(op: () -> Unit) { main.post { ops.add(op); next() } }
    private fun next() { if (busy) return; val op = ops.poll() ?: return; busy = true; runCatching(op).onFailure { busy = false; next() } }
    private fun done() { main.post { busy = false; next() } }

    private fun write(uuid: java.util.UUID, value: ByteArray) = enqueue {
        val g = gatt; val ch = g?.getService(G6Protocol.CGM_SERVICE)?.getCharacteristic(uuid)
        if (g == null || ch == null) { busy = false; return@enqueue }
        @Suppress("DEPRECATION") run {
            ch.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
            ch.value = value
            if (!g.writeCharacteristic(ch)) { busy = false; next() }
        }
    }

    private fun read(uuid: java.util.UUID) = enqueue {
        val g = gatt; val ch = g?.getService(G6Protocol.CGM_SERVICE)?.getCharacteristic(uuid)
        if (g == null || ch == null || !g.readCharacteristic(ch)) { busy = false; next() }
    }

    private fun subscribe(uuid: java.util.UUID) = enqueue {
        val g = gatt; val ch = g?.getService(G6Protocol.CGM_SERVICE)?.getCharacteristic(uuid)
        if (g == null || ch == null) { busy = false; return@enqueue }
        g.setCharacteristicNotification(ch, true)
        val d = ch.getDescriptor(G6Protocol.CCCD)
        if (d == null) { busy = false; next(); return@enqueue }
        val indicate = (ch.properties and BluetoothGattCharacteristic.PROPERTY_INDICATE) != 0
        @Suppress("DEPRECATION") run {
            d.value = if (indicate) BluetoothGattDescriptor.ENABLE_INDICATION_VALUE else BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            if (!g.writeDescriptor(d)) { busy = false; next() }
        }
    }

    // ---------------- protocol ----------------
    private var dexAnchor: Pair<Int, Long>? = null   // transmitter seconds ↔ phone ms

    private fun dexTimeNow(): Int? = dexAnchor?.let { (dex, at) -> dex + ((System.currentTimeMillis() - at) / 1000).toInt() }

    private val cb = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, st: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                status = "connected"
                main.post { ops.clear(); busy = false; g.discoverServices() }
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                main.post { ops.clear(); busy = false }
                if (status != "off") status = if (lastTime > 0) "waiting" else "waiting"
                // autoConnect keeps waiting for the next 5-minute window
                runCatching { g.connect() }
            }
        }

        override fun onServicesDiscovered(g: BluetoothGatt, st: Int) {
            if (g.getService(G6Protocol.CGM_SERVICE) == null) { status = "noService"; return }
            subscribe(G6Protocol.AUTHENTICATION)
            authenticate()
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, st: Int) = done()

        override fun onCharacteristicWrite(g: BluetoothGatt, ch: BluetoothGattCharacteristic, st: Int) {
            done()
            val op = ch.value?.firstOrNull()?.toInt()
            if (ch.uuid == G6Protocol.AUTHENTICATION && (op == 0x01 || op == 0x04)) read(G6Protocol.AUTHENTICATION)
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicRead(g: BluetoothGatt, ch: BluetoothGattCharacteristic, st: Int) {
            done(); ch.value?.let { handle(ch.uuid, it) }
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic) {
            ch.value?.let { handle(ch.uuid, it) }
        }
    }

    private var lastAuthHandled = 0L
    private var lastChallenge: ByteArray? = null
    private var lastChallengeAt = 0L

    private fun authenticate() {
        status = "authenticating"
        write(G6Protocol.AUTHENTICATION, G6Protocol.authRequest().second)
    }

    private fun handle(uuid: java.util.UUID, p: ByteArray) {
        val c = ctx ?: return
        val id = transmitterId(c) ?: return
        if (p.isEmpty()) return
        try {
            when (p[0].toInt() and 0xff) {
                G6Protocol.AUTH_CHALLENGE_RX -> if (p.size >= 17 && !(p.contentEquals(lastChallenge) && System.currentTimeMillis() - lastChallengeAt < 3000)) {
                    lastChallenge = p; lastChallengeAt = System.currentTimeMillis()
                    write(G6Protocol.AUTHENTICATION, G6Protocol.authChallengeTx(G6Protocol.challengeHash(p.copyOfRange(9, 17), id)))
                }
                G6Protocol.AUTH_STATUS_RX -> if (p.size >= 3) {
                    if (System.currentTimeMillis() - lastAuthHandled < 500) return
                    lastAuthHandled = System.currentTimeMillis()
                    val authenticated = p[1].toInt() == 1
                    val bonded = p[2].toInt() == 1
                    when {
                        !authenticated -> status = "wrongId"
                        !bonded -> bond()
                        else -> getData()
                    }
                }
                G6Protocol.BOND_REQUEST_RX -> Unit
                G6Protocol.TIME_RX -> G6Protocol.parseTime(p)?.let { t ->
                    dexAnchor = t.currentTime to System.currentTimeMillis()
                    battery = t.status
                    val code = pendingCode(c)
                    if (code != null) {
                        write(G6Protocol.CONTROL, G6Protocol.sessionStartTx(System.currentTimeMillis(), t.currentTime, code))
                        prefs(c).edit().remove("g6StartCode").apply()
                        sensorState = "started"
                    }
                    write(G6Protocol.CONTROL, G6Protocol.glucoseTx())
                }
                G6Protocol.SESSION_START_RX -> sensorState = "started"
                G6Protocol.GLUCOSE_RX -> G6Protocol.parseGlucose(p)?.let { gl ->
                    sensorState = G6Protocol.stateText(gl.state)
                    val now = System.currentTimeMillis()
                    val dexNow = dexTimeNow()
                    val time = if (dexNow != null) now - (dexNow - gl.timestamp).coerceAtLeast(0) * 1000L else now
                    if (gl.usable && gl.mgdl in 39..401) {
                        lastMgdl = gl.mgdl; lastTime = time
                        status = "ok"
                        Companion.onDirect(SOURCE, gl.mgdl.toDouble(), time, gl.trendPerMin)
                    } else {
                        status = "sensor"
                    }
                    write(G6Protocol.CONTROL, G6Protocol.disconnectTx())
                }
            }
        } catch (e: Throwable) { Log.stack(TAG, e) }
    }

    private fun getData() {
        status = "reading"
        subscribe(G6Protocol.CONTROL)
        write(G6Protocol.CONTROL, G6Protocol.timeTx())
    }

    private fun bond() {
        val c = ctx ?: return
        val g = gatt ?: return
        status = "bonding"
        write(G6Protocol.AUTHENTICATION, G6Protocol.keepAlive(25))
        write(G6Protocol.AUTHENTICATION, G6Protocol.bondRequest())
        if (bondReceiver == null) {
            bondReceiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    val state = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, -1)
                    if (state == BluetoothDevice.BOND_BONDED) { status = "bonded"; main.postDelayed({ authenticate() }, 1500) }
                }
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= 33) c.registerReceiver(bondReceiver, IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED), Context.RECEIVER_EXPORTED)
                else c.registerReceiver(bondReceiver, IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED))
            }
        }
        main.postDelayed({ runCatching { if (g.device.bondState != BluetoothDevice.BOND_BONDED) g.device.createBond() } }, 1200)
    }
}
