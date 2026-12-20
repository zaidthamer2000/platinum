package com.zaid.platinumm50remote.transport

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
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import com.zaid.platinumm50remote.domain.IrCommand
import com.zaid.platinumm50remote.domain.IrEncoder
import com.zaid.platinumm50remote.domain.Prepared
import com.zaid.platinumm50remote.domain.TransportKind
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withTimeoutOrNull

data class BridgeDevice(val address: String, val name: String, val rssi: Int)

object BlePermissions {
    fun required(): Array<String> =
        if (Build.VERSION.SDK_INT >= 31) arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
        else arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)

    fun granted(context: Context): Boolean =
        required().all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
}

/**
 * MODE B: BLE link to an ESP32-based IR bridge (see firmware/bridge_esp32).
 * The phone never emits IR here; it asks the bridge to. Audio Bluetooth to the soundbar is unrelated.
 * All framing / ack / error logic lives in BridgeSender + BridgeProtocol (unit-tested); this class is the GATT glue.
 */
@SuppressLint("MissingPermission")
class BluetoothBridgeTransport(private val context: Context) : RemoteTransport {
    override val kind = TransportKind.BLUETOOTH_BRIDGE
    override val handlesHoldNatively: Boolean = true

    private val adapter: BluetoothAdapter? =
        runCatching { (context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter }.getOrNull()
    private val hasBle = context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)

    private val _status = MutableStateFlow<TransportStatus>(
        if (adapter == null || !hasBle) TransportStatus.Unavailable("No Bluetooth LE on this phone") else TransportStatus.Disconnected,
    )
    override val status: StateFlow<TransportStatus> = _status

    private var gatt: BluetoothGatt? = null
    private var commandChar: BluetoothGattCharacteristic? = null
    private var currentMtu = 23
    private var connectResult: CompletableDeferred<Boolean>? = null
    private var writeWaiter: CompletableDeferred<Boolean>? = null
    private var ackWaiter: CompletableDeferred<Int>? = null

    private val link = object : BridgeLink {
        override val isConnected: Boolean get() = _status.value is TransportStatus.Connected && gatt != null
        override val mtu: Int get() = currentMtu
        override suspend fun write(chunk: ByteArray): Boolean = writeAwait(chunk)
        override fun armAck(): CompletableDeferred<Int> = CompletableDeferred<Int>().also { ackWaiter = it }
    }
    private val sender = BridgeSender(link)

    fun scan(): Flow<BridgeDevice> = callbackFlow {
        val scanner = adapter?.bluetoothLeScanner
        if (scanner == null || !BlePermissions.granted(context)) {
            close(IllegalStateException("Bluetooth unavailable or permission denied"))
            return@callbackFlow
        }
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val name = result.scanRecord?.deviceName ?: runCatching { result.device.name }.getOrNull() ?: "IR bridge"
                trySend(BridgeDevice(result.device.address, name, result.rssi))
            }
            override fun onScanFailed(errorCode: Int) { close(IllegalStateException("Scan failed (code $errorCode)")) }
        }
        val filter = ScanFilter.Builder().setServiceUuid(ParcelUuid(BridgeProtocol.SERVICE)).build()
        scanner.startScan(listOf(filter), ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), cb)
        awaitClose { runCatching { scanner.stopScan(cb) } }
    }

    suspend fun connect(address: String): Boolean {
        disconnect()
        val bt = adapter
        if (bt == null || !hasBle) return false
        if (!BlePermissions.granted(context)) { _status.value = TransportStatus.Error("Bluetooth permission denied"); return false }
        val device: BluetoothDevice = runCatching { bt.getRemoteDevice(address) }.getOrNull()
            ?: run { _status.value = TransportStatus.Error("Invalid bridge address"); return false }
        _status.value = TransportStatus.Connecting
        val result = CompletableDeferred<Boolean>()
        connectResult = result
        gatt = device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
        val ok = withTimeoutOrNull(12_000) { result.await() } ?: false
        if (!ok) {
            val current = _status.value
            disconnect(keepStatus = current is TransportStatus.Error)
            if (current !is TransportStatus.Error) _status.value = TransportStatus.Error("Could not connect (timeout or not a compatible bridge)")
        }
        return ok
    }

    fun disconnect(keepStatus: Boolean = false) {
        runCatching { gatt?.disconnect(); gatt?.close() }
        gatt = null; commandChar = null; currentMtu = 23
        ackWaiter?.complete(-1)
        if (!keepStatus && adapter != null && hasBle) _status.value = TransportStatus.Disconnected
    }

    private val callback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (newState == BluetoothProfile.STATE_CONNECTED && status == BluetoothGatt.GATT_SUCCESS) {
                g.requestMtu(247)
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                runCatching { g.close() }
                if (gatt === g) { gatt = null; commandChar = null }
                if (connectResult?.isCompleted == false) connectResult?.complete(false)
                ackWaiter?.complete(-1)
                writeWaiter?.complete(false)
                if (_status.value is TransportStatus.Connected || _status.value is TransportStatus.Connecting) {
                    _status.value = TransportStatus.Disconnected
                }
            }
        }

        override fun onMtuChanged(g: BluetoothGatt, newMtu: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS) currentMtu = newMtu
            g.discoverServices()
        }

        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            val service = g.getService(BridgeProtocol.SERVICE)
            val cmd = service?.getCharacteristic(BridgeProtocol.COMMAND_CHAR)
            val info = service?.getCharacteristic(BridgeProtocol.INFO_CHAR)
            val statusChar = service?.getCharacteristic(BridgeProtocol.STATUS_CHAR)
            if (status != BluetoothGatt.GATT_SUCCESS || cmd == null || info == null || statusChar == null) {
                _status.value = TransportStatus.Error("Device is not a Platinum M50 IR bridge")
                connectResult?.complete(false); return
            }
            commandChar = cmd
            g.readCharacteristic(info)
        }

        @Deprecated("Deprecated in API 33; the value is populated on all versions")
        override fun onCharacteristicRead(g: BluetoothGatt, ch: BluetoothGattCharacteristic, status: Int) {
            if (ch.uuid != BridgeProtocol.INFO_CHAR) return
            @Suppress("DEPRECATION") val value: ByteArray? = if (status == BluetoothGatt.GATT_SUCCESS) ch.value else null
            when (val compat = BridgeCompat.check(value)) {
                is BridgeCompat.Incompatible -> {
                    _status.value = TransportStatus.Error(compat.reason)
                    connectResult?.complete(false)
                    return
                }
                is BridgeCompat.Compatible -> Unit
            }
            val statusChar = g.getService(BridgeProtocol.SERVICE)?.getCharacteristic(BridgeProtocol.STATUS_CHAR)
            val cccd = statusChar?.getDescriptor(BridgeProtocol.CCCD)
            if (statusChar == null || cccd == null) { connectResult?.complete(false); return }
            g.setCharacteristicNotification(statusChar, true)
            val enable = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            val started = if (Build.VERSION.SDK_INT >= 33) {
                g.writeDescriptor(cccd, enable) == BluetoothStatusCodes.SUCCESS
            } else {
                @Suppress("DEPRECATION") run { cccd.value = enable; g.writeDescriptor(cccd) }
            }
            if (!started) connectResult?.complete(false)
        }

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            if (d.uuid == BridgeProtocol.CCCD) {
                val ok = status == BluetoothGatt.GATT_SUCCESS
                if (ok) _status.value = TransportStatus.Connected(g.device.name ?: g.device.address)
                connectResult?.complete(ok)
            }
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, ch: BluetoothGattCharacteristic, status: Int) {
            writeWaiter?.complete(status == BluetoothGatt.GATT_SUCCESS)
        }

        @Deprecated("Deprecated in API 33; the value is populated on all versions")
        override fun onCharacteristicChanged(g: BluetoothGatt, ch: BluetoothGattCharacteristic) {
            if (ch.uuid != BridgeProtocol.STATUS_CHAR) return
            @Suppress("DEPRECATION") val ack = BridgeProtocol.parseAck(ch.value)
            if (ack != null) ackWaiter?.complete(ack.code)
        }
    }

    private suspend fun writeAwait(bytes: ByteArray): Boolean {
        val g = gatt ?: return false
        val ch = commandChar ?: return false
        val waiter = CompletableDeferred<Boolean>()
        writeWaiter = waiter
        val started = if (Build.VERSION.SDK_INT >= 33) {
            g.writeCharacteristic(ch, bytes, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT) == BluetoothStatusCodes.SUCCESS
        } else {
            @Suppress("DEPRECATION") run {
                ch.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                ch.value = bytes
                g.writeCharacteristic(ch)
            }
        }
        if (!started) return false
        return withTimeoutOrNull(2000) { waiter.await() } ?: false
    }

    private suspend fun frameSend(build: () -> ByteArray): SendOutcome {
        val bytes = try { build() } catch (e: IllegalArgumentException) { return SendOutcome.Failed(e.message ?: "Invalid frame") }
        return sender.send(bytes)
    }

    override suspend fun send(command: IrCommand): SendOutcome = when (val p = IrEncoder.prepare(command)) {
        is Prepared.Invalid -> SendOutcome.Failed("Invalid command: " + p.reasons.joinToString("; "))
        is Prepared.Ok -> frameSend { BridgeProtocol.sendRaw(p.frame.carrierHz, p.frame.pattern) }
    }

    /** One repeat frame, sent as raw. Normal holds use startHold/stopHold so the bridge owns the timing. */
    override suspend fun sendRepeat(command: IrCommand): SendOutcome = when (val p = IrEncoder.prepare(command)) {
        is Prepared.Invalid -> SendOutcome.Failed("Invalid command: " + p.reasons.joinToString("; "))
        is Prepared.Ok -> {
            val r = p.frame.repeat
            if (r == null) SendOutcome.Failed("No repeat pattern known for this command")
            else frameSend { BridgeProtocol.sendRaw(p.frame.carrierHz, r) }
        }
    }

    override suspend fun startHold(command: IrCommand): SendOutcome = when (val p = IrEncoder.prepare(command)) {
        is Prepared.Invalid -> SendOutcome.Failed("Invalid command: " + p.reasons.joinToString("; "))
        is Prepared.Ok -> {
            val r = p.frame.repeat
            if (r == null) SendOutcome.Failed("No repeat pattern known for this command")
            else frameSend { BridgeProtocol.startRepeat(p.frame.carrierHz, p.frame.repeatIntervalMs, r) }
        }
    }

    override suspend fun stopHold(): SendOutcome = frameSend { BridgeProtocol.stopRepeat() }
}
