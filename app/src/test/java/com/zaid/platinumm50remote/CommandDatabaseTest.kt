package com.zaid.platinumm50remote

import com.zaid.platinumm50remote.data.CommandJson
import com.zaid.platinumm50remote.data.CommandSeed
import com.zaid.platinumm50remote.domain.CommMode
import com.zaid.platinumm50remote.domain.Confidence
import com.zaid.platinumm50remote.domain.IrCommand
import com.zaid.platinumm50remote.domain.IrProtocol
import com.zaid.platinumm50remote.domain.RemoteButton
import com.zaid.platinumm50remote.domain.TransportKind
import com.zaid.platinumm50remote.domain.resolveTransportKind
import com.zaid.platinumm50remote.transport.TransportStatus
import com.zaid.platinumm50remote.ui.UiState
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CommandDatabaseTest {
    @Test fun seedCoversEveryButtonAndNothingIsVerified() {
        val seed = CommandSeed.defaults()
        assertEquals(RemoteButton.entries.size, seed.size)
        assertEquals(23, seed.size)
        assertTrue(seed.none { it.verified || it.hasCode })
    }

    @Test fun cannotConstructVerifiedWithoutCode() {
        val unknown = CommandSeed.defaults().first()
        assertThrows(IllegalArgumentException::class.java) { unknown.copy(verified = true) }
    }

    @Test fun cannotConstructVerifiedWithoutUserConfirmation() {
        assertThrows(IllegalArgumentException::class.java) { synthetic(RemoteButton.POWER).copy(confidence = Confidence.CANDIDATE) }
    }

    @Test fun jsonRoundTrip() {
        val c = synthetic(RemoteButton.VOL_UP, repeat = "NEC_STD")
        val back = CommandJson.fromJson(CommandJson.toJson(c))
        assertEquals(c, back)
    }

    @Test fun jsonRoundTripOfUnknownCommand() {
        val c = CommandSeed.defaults()[3]
        val back = CommandJson.fromJson(CommandJson.toJson(c))
        assertEquals(c, back); assertNull(back.protocol); assertFalse(back.verified)
    }

    @Test fun rawPatternSurvivesSerialization() {
        val c = IrCommand("r", "MUTE", IrProtocol.RAW, 36000, null, null, listOf(900, 450, 560), "RAW:9000,2250,560", "t", Confidence.CANDIDATE, false, "n")
        val back = CommandJson.fromJson(CommandJson.toJson(c))
        assertEquals(listOf(900, 450, 560), back.rawPattern); assertEquals(36000, back.carrierFrequency)
    }

    @Test fun tamperedFileCannotForgeVerification() {
        val o = CommandJson.toJson(CommandSeed.defaults().first()).put("verified", true).put("confidence", "USER_CONFIRMED")
        assertFalse(CommandJson.fromJson(JSONObject(o.toString())).verified)
    }

    @Test fun corruptProtocolFieldFallsBackToUnknown() {
        val o = CommandJson.toJson(synthetic(RemoteButton.POWER)).put("protocol", "BOGUS")
        val c = CommandJson.fromJson(o)
        assertNull(c.protocol); assertFalse(c.verified)
    }

    // ---- transport selection / UI state ----
    @Test fun autoModeSelectsByHardware() {
        assertEquals(TransportKind.DIRECT_IR, resolveTransportKind(CommMode.AUTO, true))
        assertEquals(TransportKind.BLUETOOTH_BRIDGE, resolveTransportKind(CommMode.AUTO, false))
        assertEquals(TransportKind.BLUETOOTH_BRIDGE, resolveTransportKind(CommMode.BLUETOOTH_BRIDGE, true))
        assertEquals(TransportKind.DIRECT_IR, resolveTransportKind(CommMode.DIRECT_IR, false))
    }

    @Test fun uiStateReflectsActiveTransport() {
        val ui = UiState(
            mode = CommMode.AUTO, hasIr = false,
            directStatus = TransportStatus.Unavailable("no emitter"), bridgeStatus = TransportStatus.Connected("bridge"),
        )
        assertEquals(TransportKind.BLUETOOTH_BRIDGE, ui.activeKind)
        assertTrue(ui.activeStatus.isUsable)
        assertEquals(0, ui.verifiedCount)
        val withOne = ui.copy(commands = mapOf(RemoteButton.POWER to synthetic(RemoteButton.POWER)))
        assertEquals(1, withOne.verifiedCount)
    }

    @Test fun unavailableTransportIsNotUsable() {
        assertFalse(TransportStatus.Unavailable("x").isUsable)
        assertFalse(TransportStatus.Disconnected.isUsable)
        assertFalse(TransportStatus.Error("x").isUsable)
        assertTrue(TransportStatus.Ready.isUsable)
    }
}
