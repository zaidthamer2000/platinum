package com.zaid.platinumm50remote

import com.zaid.platinumm50remote.domain.IrEncoder
import com.zaid.platinumm50remote.domain.RemoteButton
import com.zaid.platinumm50remote.transport.BridgeCompat
import com.zaid.platinumm50remote.transport.BridgeOutcome
import com.zaid.platinumm50remote.transport.BridgeProtocol
import com.zaid.platinumm50remote.transport.BridgeSender
import com.zaid.platinumm50remote.transport.DirectIrTransport
import com.zaid.platinumm50remote.transport.ReconnectPolicy
import com.zaid.platinumm50remote.transport.SendOutcome
import com.zaid.platinumm50remote.transport.TransportStatus
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class DirectIrTransportTest {
    @Test fun phoneWithoutIrEmitterReportsItClearly() = runTest {
        val hw = FakeIrHardware(hasEmitter = false, carrierRanges = emptyList())
        val t = DirectIrTransport(hw)
        assertFalse(t.hasEmitter)
        val s = t.status.value
        assertTrue(s is TransportStatus.Unavailable); assertFalse(s.isUsable)
        assertTrue((s as TransportStatus.Unavailable).reason.contains("no IR emitter"))
        val r = t.send(synthetic(RemoteButton.POWER)) as SendOutcome.Failed
        assertTrue(r.reason.contains("no IR emitter"))
        assertTrue(hw.transmissions.isEmpty())
    }

    @Test fun supportedPhoneTransmitsExactPattern() = runTest {
        val hw = FakeIrHardware()
        val t = DirectIrTransport(hw)
        assertTrue(t.status.value.isUsable)
        assertEquals(SendOutcome.Transmitted, t.send(synthetic(RemoteButton.POWER)))
        val (hz, pattern) = hw.transmissions.single()
        assertEquals(38000, hz)
        assertEquals(IrEncoder.necFrame(0x12, 0x34, false)!!.toList(), pattern)
    }

    @Test fun carrierOutsideHardwareRangeIsRefusedNotSilentlyChanged() = runTest {
        val hw = FakeIrHardware(carrierRanges = listOf(40_000..56_000))
        val r = DirectIrTransport(hw).send(synthetic(RemoteButton.POWER)) as SendOutcome.Failed
        assertTrue(r.reason.contains("38000")); assertTrue(r.reason.contains("40000-56000"))
        assertTrue(hw.transmissions.isEmpty())
    }

    @Test fun configuredCarrierIsUsed() = runTest {
        val hw = FakeIrHardware()
        DirectIrTransport(hw).send(synthetic(RemoteButton.POWER).copy(carrierFrequency = 36_000))
        assertEquals(36_000, hw.transmissions.single().first)
    }

    @Test fun deviceThatReportsNoRangesIsStillAttempted() = runTest {
        val hw = FakeIrHardware(carrierRanges = emptyList())
        assertEquals(SendOutcome.Transmitted, DirectIrTransport(hw).send(synthetic(RemoteButton.POWER)))
        assertEquals(1, hw.transmissions.size)
    }

    @Test fun hardwareExceptionBecomesFailureNotCrash() = runTest {
        val hw = FakeIrHardware(failWith = IllegalStateException("IR busy"))
        val r = DirectIrTransport(hw).send(synthetic(RemoteButton.POWER)) as SendOutcome.Failed
        assertTrue(r.reason.contains("IR busy"))
    }

    @Test fun invalidCommandNeverReachesHardware() = runTest {
        val hw = FakeIrHardware()
        val t = DirectIrTransport(hw)
        val r = t.send(synthetic(RemoteButton.POWER, addr = 300)) as SendOutcome.Failed
        assertTrue(r.reason.startsWith("Invalid command"))
        assertTrue(t.send(com.zaid.platinumm50remote.data.CommandSeed.defaults().first()) is SendOutcome.Failed)
        assertTrue(hw.transmissions.isEmpty())
    }

    @Test fun repeatFrameIsSentOnlyWhenKnown() = runTest {
        val hw = FakeIrHardware()
        val t = DirectIrTransport(hw)
        assertTrue(t.sendRepeat(synthetic(RemoteButton.VOL_UP)) is SendOutcome.Failed)
        assertTrue(hw.transmissions.isEmpty())
        assertEquals(SendOutcome.Transmitted, t.sendRepeat(synthetic(RemoteButton.VOL_UP, repeat = "NEC_STD")))
        assertEquals(IrEncoder.NEC_REPEAT_FRAME.toList(), hw.transmissions.single().second)
    }
}

class BridgeSenderTest {
    private val frame = BridgeProtocol.sendRaw(38000, IntArray(67) { 560 })

    @Test fun ackedFrameIsReportedAsBridgeAcknowledgedNotSoundbarResponse() = runTest {
        val link = FakeLink()
        assertEquals(SendOutcome.BridgeAcknowledged, BridgeSender(link).send(frame))
        assertEquals(1, link.armed); assertArrayEquals(frame, link.chunks.single())
    }

    @Test fun notConnectedFailsWithoutWriting() = runTest {
        val link = FakeLink(isConnected = false)
        val r = BridgeSender(link).send(frame) as SendOutcome.Failed
        assertTrue(r.reason.contains("not connected")); assertTrue(link.chunks.isEmpty())
    }

    @Test fun smallMtuChunksAndReassemblesInOrder() = runTest {
        val link = FakeLink(mtu = 23)
        BridgeSender(link).send(frame)
        assertTrue(link.chunks.size > 1); assertTrue(link.chunks.all { it.size <= 20 })
        assertArrayEquals(frame, link.chunks.fold(ByteArray(0)) { a, b -> a + b })
    }

    @Test fun failedWriteStopsAndReports() = runTest {
        val link = FakeLink(mtu = 23, writeOk = false)
        val r = BridgeSender(link).send(frame) as SendOutcome.Failed
        assertTrue(r.reason.contains("write failed")); assertEquals(1, link.chunks.size)
    }

    @Test fun missingAckTimesOut() = runTest {
        val link = FakeLink(ackCode = null)
        val r = BridgeSender(link, ackTimeoutMs = 500).send(frame) as SendOutcome.Failed
        assertTrue(r.reason.contains("did not acknowledge"))
    }

    @Test fun firmwareErrorCodesAreSurfaced() = runTest {
        val r = BridgeSender(FakeLink(ackCode = 2)).send(frame) as SendOutcome.Failed
        assertTrue(r.reason.contains("error 2")); assertTrue(r.reason.contains("malformed"))
    }

    @Test fun disconnectDuringSendIsReported() = runTest {
        val r = BridgeSender(FakeLink(ackCode = -1)).send(frame) as SendOutcome.Failed
        assertTrue(r.reason.contains("disconnected"))
    }

    @Test fun fireAndForgetSkipsAck() = runTest {
        val link = FakeLink(ackCode = null)
        assertEquals(SendOutcome.Transmitted, BridgeSender(link).send(frame, expectAck = false))
    }

    @Test fun outcomeMapping() {
        assertEquals(SendOutcome.BridgeAcknowledged, BridgeOutcome.fromAck(0))
        assertTrue(BridgeOutcome.fromAck(null) is SendOutcome.Failed)
        assertTrue(BridgeOutcome.fromAck(1).let { it is SendOutcome.Failed && it.reason.contains("header") })
        assertTrue(BridgeOutcome.fromAck(99).let { it is SendOutcome.Failed && it.reason.contains("unknown") })
    }
}

class BridgeCompatAndReconnectTest {
    @Test fun compatibleFirmware() {
        val c = BridgeCompat.check(byteArrayOf(1, 2, 7)) as BridgeCompat.Compatible
        assertEquals(2, c.fwMajor); assertEquals(7, c.fwMinor)
        assertTrue(BridgeCompat.check(byteArrayOf(1)) is BridgeCompat.Compatible)
    }

    @Test fun incompatibleOrMissingInfoIsRefused() {
        assertTrue(BridgeCompat.check(byteArrayOf(2, 0, 0)) is BridgeCompat.Incompatible)
        assertTrue(BridgeCompat.check(byteArrayOf()) is BridgeCompat.Incompatible)
        assertTrue(BridgeCompat.check(null) is BridgeCompat.Incompatible)
        assertTrue((BridgeCompat.check(byteArrayOf(9)) as BridgeCompat.Incompatible).reason.contains("v9"))
    }

    @Test fun reconnectBacksOffThenGivesUp() {
        assertEquals(2_000L, ReconnectPolicy.delayMs(0)); assertEquals(5_000L, ReconnectPolicy.delayMs(1))
        assertEquals(10_000L, ReconnectPolicy.delayMs(2)); assertNull(ReconnectPolicy.delayMs(3))
    }
}
