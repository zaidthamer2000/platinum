package com.zaid.platinumm50remote.transport

import java.util.UUID

/**
 * Wire protocol between the app and the ESP32 IR bridge (version 1).
 *
 * Frame:  [0xA5][version][type][len lo][len hi][body…]            (little-endian)
 *   0x01 SEND_RAW      body: carrierHz u16, then durations u16 each (µs, alternating mark/space, mark first)
 *   0x03 START_REPEAT  body: carrierHz u16, intervalMs u16, then durations u16 each (the repeat frame)
 *   0x04 STOP_REPEAT   body: empty
 * Status characteristic notifies: [0x80 | type][code]   code 0 = emitted OK, anything else = error.
 * Info characteristic (read): [protocolVersion][fwMajor][fwMinor]
 */
object BridgeProtocol {
    const val VERSION = 1
    const val MAGIC = 0xA5
    const val TYPE_SEND_RAW = 0x01
    const val TYPE_START_REPEAT = 0x03
    const val TYPE_STOP_REPEAT = 0x04
    const val MAX_DURATIONS = 200

    val SERVICE: UUID = UUID.fromString("7b9a0001-5d3c-4f6e-9a0b-2c1d8e4f6a10")
    val COMMAND_CHAR: UUID = UUID.fromString("7b9a0002-5d3c-4f6e-9a0b-2c1d8e4f6a10")
    val STATUS_CHAR: UUID = UUID.fromString("7b9a0003-5d3c-4f6e-9a0b-2c1d8e4f6a10")
    val INFO_CHAR: UUID = UUID.fromString("7b9a0004-5d3c-4f6e-9a0b-2c1d8e4f6a10")
    val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    data class Ack(val type: Int, val code: Int)

    private fun frame(type: Int, body: ByteArray): ByteArray {
        val out = ByteArray(5 + body.size)
        out[0] = MAGIC.toByte(); out[1] = VERSION.toByte(); out[2] = type.toByte()
        out[3] = (body.size and 0xFF).toByte(); out[4] = ((body.size shr 8) and 0xFF).toByte()
        body.copyInto(out, 5)
        return out
    }

    private fun u16(v: Int, out: ByteArray, at: Int) {
        out[at] = (v and 0xFF).toByte(); out[at + 1] = ((v shr 8) and 0xFF).toByte()
    }

    private fun durations(pattern: IntArray, out: ByteArray, from: Int) {
        pattern.forEachIndexed { i, d -> u16(d.coerceIn(0, 0xFFFF), out, from + i * 2) }
    }

    fun sendRaw(carrierHz: Int, pattern: IntArray): ByteArray {
        require(carrierHz in 1..0xFFFF) { "carrier out of range" }
        require(pattern.size in 1..MAX_DURATIONS) { "pattern length out of range" }
        val body = ByteArray(2 + pattern.size * 2)
        u16(carrierHz, body, 0); durations(pattern, body, 2)
        return frame(TYPE_SEND_RAW, body)
    }

    fun startRepeat(carrierHz: Int, intervalMs: Int, pattern: IntArray): ByteArray {
        require(carrierHz in 1..0xFFFF) { "carrier out of range" }
        require(intervalMs in 20..2000) { "interval out of range" }
        require(pattern.size in 1..MAX_DURATIONS) { "pattern length out of range" }
        val body = ByteArray(4 + pattern.size * 2)
        u16(carrierHz, body, 0); u16(intervalMs, body, 2); durations(pattern, body, 4)
        return frame(TYPE_START_REPEAT, body)
    }

    fun stopRepeat(): ByteArray = frame(TYPE_STOP_REPEAT, ByteArray(0))

    fun parseAck(bytes: ByteArray?): Ack? {
        if (bytes == null || bytes.size < 2) return null
        val t = bytes[0].toInt() and 0xFF
        if (t and 0x80 == 0) return null
        return Ack(t and 0x7F, bytes[1].toInt() and 0xFF)
    }

    /** Splits a frame into ATT-sized writes (mtu - 3 payload bytes each). */
    fun chunk(frame: ByteArray, mtu: Int): List<ByteArray> {
        val size = (mtu - 3).coerceAtLeast(20)
        return frame.toList().chunked(size).map { it.toByteArray() }
    }
}
