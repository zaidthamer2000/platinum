package com.zaid.platinumm50remote

import com.zaid.platinumm50remote.domain.CarrierValidator
import com.zaid.platinumm50remote.domain.Confidence
import com.zaid.platinumm50remote.domain.IrCommand
import com.zaid.platinumm50remote.domain.IrEncoder
import com.zaid.platinumm50remote.domain.IrProtocol
import com.zaid.platinumm50remote.domain.RemoteButton
import org.junit.Assert.*
import org.junit.Test

class IrEncoderTest {
    @Test fun necFrameStructure() {
        val p = IrEncoder.necFrame(0x01, 0x00, false)!!
        assertEquals(67, p.size)
        assertEquals(9000, p[0]); assertEquals(4500, p[1])
        assertEquals(560, p[2]); assertEquals(1690, p[3])   // address bit0 = 1 (LSB first)
        assertEquals(560, p[5])                              // address bit1 = 0
        assertEquals(560, p[18]); assertEquals(560, p[19])   // inverted address 0xFE: bit0 = 0
        assertEquals(1690, p[21])                            // inverted address bit1 = 1
        assertEquals(560, p[35])                             // command 0x00 bit0 = 0
        assertEquals(1690, p[51])                            // inverted command 0xFF bit0 = 1
        assertEquals(560, p.last())                          // stop mark
    }

    @Test fun necTotalDuration() {
        // address 0x00, command 0x00 -> 16 ones, 16 zeros
        assertEquals(67980, IrEncoder.necFrame(0, 0, false)!!.sum())
    }

    @Test fun necMarksAndSpacesAlternate() {
        val p = IrEncoder.necFrame(0xA5, 0x5A, false)!!
        for (i in 2 until p.size - 1 step 2) assertEquals(560, p[i]) // every bit starts with a 560 µs mark
    }

    @Test fun necExtendedUsesSixteenBitAddress() {
        val p = IrEncoder.necFrame(0x1234, 0x01, true)!!
        assertEquals(67, p.size)
        assertEquals(560, p[3])   // 0x34 bit0 = 0
        assertEquals(1690, p[7])  // 0x34 bit2 = 1
    }

    @Test fun necRejectsOutOfRange() {
        assertNull(IrEncoder.necFrame(256, 0, false))
        assertNull(IrEncoder.necFrame(0, 256, false))
        assertNull(IrEncoder.necFrame(-1, 0, false))
        assertNull(IrEncoder.necFrame(0x10000, 0, true))
    }

    @Test fun parseRepeat() {
        assertNull(IrEncoder.parseRepeat("NONE"))
        assertArrayEquals(IrEncoder.NEC_REPEAT_FRAME, IrEncoder.parseRepeat("NEC_STD"))
        assertArrayEquals(intArrayOf(1, 2, 3), IrEncoder.parseRepeat("RAW:1,2,3"))
        assertNull(IrEncoder.parseRepeat("RAW:abc"))
        assertNull(IrEncoder.parseRepeat("garbage"))
    }

    @Test fun frameForUnknownCommandIsNull() {
        val seed = com.zaid.platinumm50remote.data.CommandSeed.defaults().first()
        assertNull(IrEncoder.frameFor(seed))
    }

    @Test fun frameForNecIncludesRepeat() {
        val f = IrEncoder.frameFor(synthetic(RemoteButton.VOL_UP, repeat = "NEC_STD"))!!
        assertEquals(38000, f.carrierHz)
        assertEquals(67, f.pattern.size)
        assertArrayEquals(IrEncoder.NEC_REPEAT_FRAME, f.repeat)
    }

    @Test fun rawNeedsCarrier() {
        val raw = IrCommand("x", "POWER", IrProtocol.RAW, 0, null, null, listOf(500, 500), "NONE", "t", Confidence.CANDIDATE, false, "")
        assertNull(IrEncoder.frameFor(raw))
        assertNotNull(IrEncoder.frameFor(raw.copy(carrierFrequency = 36000)))
    }

    // ---- carrier validation ----
    @Test fun carrierInsideRange() {
        val ranges = listOf(30000..60000)
        assertEquals(38000, CarrierValidator.resolve(38000, ranges))
        assertTrue(CarrierValidator.isSupported(56000, ranges))
    }

    @Test fun carrierOutsideRangeRejected() {
        assertNull(CarrierValidator.resolve(38000, listOf(20000..30000, 40000..60000)))
    }

    @Test fun carrierWithNoReportedRangesIsAttempted() {
        assertEquals(38000, CarrierValidator.resolve(38000, emptyList()))
        assertNull(CarrierValidator.resolve(0, emptyList()))
    }
}
