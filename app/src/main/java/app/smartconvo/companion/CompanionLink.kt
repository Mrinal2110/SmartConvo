package app.smartconvo.companion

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
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull

data class FoundCompanion(val address: String, val name: String, val rssi: Int)

/**
 * BLE GATT client for one SmartConvo companion. Every GATT operation is serialised
 * (Android allows only one in flight) and awaited with a timeout.
 *
 * Callers must hold BLUETOOTH_CONNECT / BLUETOOTH_SCAN (Android 12+) or the legacy
 * Bluetooth + location permissions; [CompanionController] checks before calling.
 */
@SuppressLint("MissingPermission")
class CompanionLink(
    private val context: Context,
    private val onControl: (ByteArray) -> Unit,
    private val onAudio: (ByteArray) -> Unit,
    private val onDisconnected: () -> Unit,
) {
    private val adapter: BluetoothAdapter? = context.getSystemService(BluetoothManager::class.java)?.adapter
    private var gatt: BluetoothGatt? = null
    private var control: BluetoothGattCharacteristic? = null
    private var audioDown: BluetoothGattCharacteristic? = null
    private val ops = Mutex()
    @Volatile private var pending: CompletableDeferred<Any?>? = null
    @Volatile private var connected: CompletableDeferred<Boolean>? = null
    @Volatile private var linkUp = false
    @Volatile var mtu = 23; private set

    val bluetoothOn: Boolean get() = adapter?.isEnabled == true

    /** Companions advertising the SmartConvo service nearby. */
    fun scan(): Flow<FoundCompanion> = callbackFlow {
        val scanner = adapter?.bluetoothLeScanner ?: run { close(); return@callbackFlow }
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val name = result.scanRecord?.deviceName ?: result.device.name ?: "SmartConvo companion"
                trySend(FoundCompanion(result.device.address, name, result.rssi))
            }
            override fun onScanFailed(errorCode: Int) { close(IllegalStateException("Bluetooth scan failed ($errorCode)")) }
        }
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(Protocol.SERVICE)).build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanner.startScan(listOf(filter), settings, cb)
        awaitClose { runCatching { scanner.stopScan(cb) } }
    }

    fun isBonded(address: String) = adapter?.getRemoteDevice(address)?.bondState == BluetoothDevice.BOND_BONDED

    /**
     * Pairs with LE Secure Connections. Android shows its own dialog where the person types
     * the 6-digit code that the companion displays. Returns true once bonded.
     */
    suspend fun bond(address: String): Boolean {
        val device = adapter?.getRemoteDevice(address) ?: return false
        if (device.bondState == BluetoothDevice.BOND_BONDED) return true
        val done = CompletableDeferred<Boolean>()
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                val d: BluetoothDevice? = if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                else @Suppress("DEPRECATION") i.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                if (d?.address != address) return
                when (i.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.ERROR)) {
                    BluetoothDevice.BOND_BONDED -> done.complete(true)
                    BluetoothDevice.BOND_NONE -> done.complete(false)
                }
            }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(BluetoothDevice.ACTION_BOND_STATE_CHANGED), ContextCompat.RECEIVER_EXPORTED)
        return try {
            if (!device.createBond()) return false
            withTimeoutOrNull(90_000) { done.await() } ?: false
        } finally {
            context.unregisterReceiver(receiver)
        }
    }

    /** Best effort: Android has no public API to delete a bond, so this uses the hidden one. */
    fun removeBond(address: String): Boolean = runCatching {
        val device = adapter?.getRemoteDevice(address) ?: return false
        device.javaClass.getMethod("removeBond").invoke(device) as Boolean
    }.getOrDefault(false)

    /** Connects, negotiates the MTU, subscribes and reads the device info. Throws on failure. */
    suspend fun connect(address: String, autoConnect: Boolean): ByteArray {
        close()
        val device = adapter?.getRemoteDevice(address) ?: error("Bluetooth is off")
        val up = CompletableDeferred<Boolean>()
        connected = up
        gatt = device.connectGatt(context, autoConnect, callback, BluetoothDevice.TRANSPORT_LE)
        val ok = if (autoConnect) up.await() else withTimeout(15_000) { up.await() }
        check(ok) { "Could not connect to the companion" }
        val g = gatt ?: error("Connection closed")
        op { g.requestMtu(Protocol.PREFERRED_MTU) }
        check(mtu >= Protocol.MIN_MTU) { "This phone's Bluetooth is too slow for companion audio (MTU $mtu)" }
        op { g.discoverServices() }
        val service = g.getService(Protocol.SERVICE) ?: error("This device is not a SmartConvo companion")
        control = service.getCharacteristic(Protocol.CONTROL)
        audioDown = service.getCharacteristic(Protocol.AUDIO_DOWN)
        val up2 = service.getCharacteristic(Protocol.AUDIO_UP)
        val info = service.getCharacteristic(Protocol.INFO)
        check(control != null && audioDown != null && up2 != null && info != null) { "Companion firmware is too old" }
        // The first encrypted read makes Android resume encryption with the bonded keys.
        val infoBytes = op { readCharacteristic(g, info) } as ByteArray
        subscribe(g, control!!)
        subscribe(g, up2)
        g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
        return infoBytes
    }

    suspend fun sendControl(bytes: ByteArray) {
        val g = gatt ?: error("Not connected")
        op { write(g, control!!, bytes, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) }
    }

    suspend fun sendAudio(bytes: ByteArray) {
        val g = gatt ?: error("Not connected")
        op { write(g, audioDown!!, bytes, BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) }
    }

    fun close() {
        gatt?.let { runCatching { it.disconnect(); it.close() } }
        gatt = null; control = null; audioDown = null; mtu = 23; linkUp = false
        pending?.cancel(); pending = null
        connected?.complete(false)
    }

    private suspend fun subscribe(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
        check(g.setCharacteristicNotification(c, true)) { "Could not enable notifications" }
        val cccd = c.getDescriptor(Protocol.CCCD) ?: error("Companion is missing a descriptor")
        op {
            if (Build.VERSION.SDK_INT >= 33) g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE) == BluetoothGatt.GATT_SUCCESS
            else @Suppress("DEPRECATION") run { cccd.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE; g.writeDescriptor(cccd) }
        }
    }

    private fun readCharacteristic(g: BluetoothGatt, c: BluetoothGattCharacteristic) = g.readCharacteristic(c)

    private fun write(g: BluetoothGatt, c: BluetoothGattCharacteristic, v: ByteArray, type: Int): Boolean =
        if (Build.VERSION.SDK_INT >= 33) g.writeCharacteristic(c, v, type) == BluetoothGatt.GATT_SUCCESS
        else @Suppress("DEPRECATION") run { c.writeType = type; c.value = v; g.writeCharacteristic(c) }

    /** Runs one GATT operation and waits for its callback. */
    private suspend fun op(start: () -> Boolean): Any? = ops.withLock {
        val d = CompletableDeferred<Any?>()
        pending = d
        var started = false
        for (attempt in 0 until 20) {
            if (start()) { started = true; break }
            kotlinx.coroutines.delay(10) // the stack is still busy with the previous write
        }
        check(started) { "Bluetooth is busy" }
        try { withTimeout(8_000) { d.await() } } finally { pending = null }
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                linkUp = true
                connected?.complete(true)
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                val wasUp = linkUp
                linkUp = false
                connected?.complete(false)
                pending?.completeExceptionally(IllegalStateException("Companion disconnected"))
                if (g == gatt) {
                    runCatching { g.close() }
                    gatt = null
                    if (wasUp) onDisconnected()
                }
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, value: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) mtu = value
            pending?.complete(value)
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) pending?.complete(Unit)
            else pending?.completeExceptionally(IllegalStateException("Service discovery failed ($status)"))
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) = finish(status)

        override fun onCharacteristicWrite(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) = finish(status)

        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) pending?.complete(value) else finish(status)
        }

        @Deprecated("Android 12 and older")
        override fun onCharacteristicRead(g: BluetoothGatt, c: BluetoothGattCharacteristic, status: Int) {
            @Suppress("DEPRECATION")
            if (status == BluetoothGatt.GATT_SUCCESS) pending?.complete(c.value ?: ByteArray(0)) else finish(status)
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic, value: ByteArray) = dispatch(c, value)

        @Deprecated("Android 12 and older")
        override fun onCharacteristicChanged(g: BluetoothGatt, c: BluetoothGattCharacteristic) {
            @Suppress("DEPRECATION")
            dispatch(c, c.value ?: return)
        }

        private fun dispatch(c: BluetoothGattCharacteristic, value: ByteArray) {
            when (c.uuid) {
                Protocol.CONTROL -> onControl(value.copyOf())
                Protocol.AUDIO_UP -> onAudio(value.copyOf())
            }
        }

        private fun finish(status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) pending?.complete(Unit)
            else pending?.completeExceptionally(
                IllegalStateException(
                    when (status) {
                        BluetoothGatt.GATT_INSUFFICIENT_AUTHENTICATION, BluetoothGatt.GATT_INSUFFICIENT_ENCRYPTION ->
                            "The companion is not paired with this phone. Pair it again."
                        else -> "Bluetooth error ($status)"
                    },
                ),
            )
        }
    }
}
