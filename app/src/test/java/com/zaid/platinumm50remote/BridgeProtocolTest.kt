package com.zaid.platinumm50remote

import com.zaid.platinumm50remote.transport.BridgeProtocol
import org.junit.Assert.*
import org.junit.Test

class BridgeProtocolTest {
    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test fun sendRawFrameLayout() {
        val f = BridgeProtocol.sendRaw(38000, intArrayOf(9000, 4500, 560))
        assertArrayEquals(bytes(0xA5, 0x01, 0x01, 0x08, 0x00, 0x70, 0x94, 0x28, 0x23, 0x94, 0x11, 0x30, 0x02), f)
    }

    @Test fun startRepeatFrameLayout() {
        val f = BridgeProtocol.startRepeat(38000, 108, intArrayOf(9000, 2250, 560))
        assertArrayEquals(bytes(0xA5, 0x01, 0x03, 0x0A, 0x00, 0x70, 0x94, 0x6C, 0x00, 0x28, 0x23, 0xCA, 0x08, 0x30, 0x02), f)
    }

    @Test fun stopRepeatFrame() {
        assertArrayEquals(bytes(0xA5, 0x01, 0x04, 0x00, 0x00), BridgeProtocol.stopRepeat())
    }

    @Test fun invalidInputRejected() {
        assertThrows(IllegalArgumentException::class.java) { BridgeProtocol.sendRaw(0, intArrayOf(1)) }
        assertThrows(IllegalArgumentException::class.java) { BridgeProtocol.sendRaw(38000, IntArray(0)) }
        assertThrows(IllegalArgumentException::class.java) { BridgeProtocol.sendRaw(38000, IntArray(201)) }
        assertThrows(IllegalArgumentException::class.java) { BridgeProtocol.startRepeat(38000, 5, intArrayOf(1)) }
    }

    @Test fun durationsAreClampedToSixteenBits() {
        val f = BridgeProtocol.sendRaw(38000, intArrayOf(70000))
        assertEquals(0xFF, f[f.size - 1].toInt() and 0xFF); assertEquals(0xFF, f[f.size - 2].toInt() and 0xFF)
    }

    @Test fun ackParsing() {
        assertEquals(BridgeProtocol.Ack(1, 0), BridgeProtocol.parseAck(bytes(0x81, 0x00)))
        assertEquals(BridgeProtocol.Ack(3, 7), BridgeProtocol.parseAck(bytes(0x83, 0x07)))
        assertNull(BridgeProtocol.parseAck(bytes(0x01, 0x00)))   // not a status notification
        assertNull(BridgeProtocol.parseAck(bytes(0x81)))          // too short
        assertNull(BridgeProtocol.parseAck(null))
    }

    @Test fun chunkingPreservesFrame() {
        val frame = BridgeProtocol.sendRaw(38000, IntArray(67) { 560 })
        val small = BridgeProtocol.chunk(frame, 23)
        assertTrue(small.all { it.size <= 20 })
        assertArrayEquals(frame, small.fold(ByteArray(0)) { a, b -> a + b })
        assertEquals(1, BridgeProtocol.chunk(frame, 247).size)
    }
}
