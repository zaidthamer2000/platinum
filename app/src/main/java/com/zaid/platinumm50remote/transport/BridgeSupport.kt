package com.zaid.platinumm50remote.transport

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

/** What the sender needs from the BLE layer. Implemented over GATT in BluetoothBridgeTransport, faked in tests. */
interface BridgeLink {
    val isConnected: Boolean
    val mtu: Int
    /** Writes one ATT-sized chunk, true when the stack confirmed it. */
    suspend fun write(chunk: ByteArray): Boolean
    /** Arms a waiter that is completed with the bridge's status code (or -1 on disconnect). Must be called BEFORE writing. */
    fun armAck(): CompletableDeferred<Int>
}

object BridgeOutcome {
    /** Firmware codes (see bridge_esp32.ino): 0 ok, 1 bad magic/version, 2 malformed or unknown frame. */
    fun describeCode(code: Int): String = when (code) {
        1 -> "bad frame header or protocol version"
        2 -> "malformed or unknown frame"
        else -> "unknown error"
    }

    fun fromAck(code: Int?): SendOutcome = when (code) {
        null -> SendOutcome.Failed("Frame written but the bridge did not acknowledge it")
        0 -> SendOutcome.BridgeAcknowledged
        -1 -> SendOutcome.Failed("Bridge disconnected")
        else -> SendOutcome.Failed("Bridge reported error $code (${describeCode(code)})")
    }
}

/** Serialises frames, chunks them to the MTU and waits for the bridge acknowledgement. */
class BridgeSender(private val link: BridgeLink, private val ackTimeoutMs: Long = 1500) {
    private val mutex = Mutex()

    suspend fun send(frame: ByteArray, expectAck: Boolean = true): SendOutcome = mutex.withLock {
        if (!link.isConnected) return@withLock SendOutcome.Failed("Bridge not connected")
        val ack = link.armAck()
        for (part in BridgeProtocol.chunk(frame, link.mtu)) {
            if (!link.write(part)) return@withLock SendOutcome.Failed("BLE write failed")
        }
        if (!expectAck) return@withLock SendOutcome.Transmitted
        BridgeOutcome.fromAck(withTimeoutOrNull(ackTimeoutMs) { ack.await() })
    }
}

/** Firmware/app compatibility, decided from the bridge's info characteristic: [protocol][fwMajor][fwMinor]. */
sealed class BridgeCompat {
    data class Compatible(val fwMajor: Int, val fwMinor: Int) : BridgeCompat()
    data class Incompatible(val reason: String) : BridgeCompat()

    companion object {
        fun check(info: ByteArray?): BridgeCompat {
            if (info == null || info.isEmpty()) return Incompatible("Bridge did not report firmware information")
            val protocol = info[0].toInt() and 0xFF
            if (protocol != BridgeProtocol.VERSION) {
                return Incompatible("Incompatible bridge firmware (protocol v$protocol, app needs v${BridgeProtocol.VERSION})")
            }
            return Compatible(
                if (info.size > 1) info[1].toInt() and 0xFF else 0,
                if (info.size > 2) info[2].toInt() and 0xFF else 0,
            )
        }
    }
}

/** Automatic reconnect after an UNEXPECTED disconnect: three attempts, then give up (user can press Reconnect). */
object ReconnectPolicy {
    fun delayMs(attempt: Int): Long? = when (attempt) {
        0 -> 2_000L
        1 -> 5_000L
        2 -> 10_000L
        else -> null
    }
}
