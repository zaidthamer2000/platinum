package com.zaid.platinumm50remote

import com.zaid.platinumm50remote.data.CommandSeed
import com.zaid.platinumm50remote.domain.CommandDraft
import com.zaid.platinumm50remote.domain.CommandValidator
import com.zaid.platinumm50remote.domain.Confidence
import com.zaid.platinumm50remote.domain.Hex
import com.zaid.platinumm50remote.domain.IrCommand
import com.zaid.platinumm50remote.domain.IrEncoder
import com.zaid.platinumm50remote.domain.IrProtocol
import com.zaid.platinumm50remote.domain.Prepared
import com.zaid.platinumm50remote.domain.RemoteButton
import org.junit.Assert.*
import org.junit.Test

class CommandValidatorTest {
    private fun nec(addr: Int?, cmd: Int?, carrier: Int = 38000, repeat: String = "NONE") =
        synthetic(RemoteButton.POWER, verified = false).copy(address = addr, commandCode = cmd, carrierFrequency = carrier, repeatPattern = repeat)

    private fun raw(pattern: List<Int>, carrier: Int = 38000, repeat: String = "NONE") = IrCommand(
        "r", "MUTE", IrProtocol.RAW, carrier, null, null, pattern, repeat, "t", Confidence.CANDIDATE, false, "",
    )

    @Test fun validNecPasses() = assertTrue(CommandValidator.validate(nec(0x12, 0x34)).isEmpty())

    @Test fun necRangeErrors() {
        assertTrue(CommandValidator.validate(nec(256, 0)).any { it.contains("address") })
        assertTrue(CommandValidator.validate(nec(-1, 0)).isNotEmpty())
        assertTrue(CommandValidator.validate(nec(0, 256)).any { it.contains("Command") })
        assertTrue(CommandValidator.validate(nec(null, 5)).isNotEmpty())
        assertTrue(CommandValidator.validate(nec(5, null)).isNotEmpty())
    }

    @Test fun carrierRangeIsEnforcedButNecMayUseDefault() {
        assertTrue(CommandValidator.validate(nec(1, 1, carrier = 0)).isEmpty())
        assertTrue(CommandValidator.validate(nec(1, 1, carrier = 19_999)).any { it.contains("Carrier") })
        assertTrue(CommandValidator.validate(nec(1, 1, carrier = 60_001)).any { it.contains("Carrier") })
        assertTrue(CommandValidator.validate(nec(1, 1, carrier = 20_000)).isEmpty())
        assertTrue(CommandValidator.validate(nec(1, 1, carrier = 36_000)).isEmpty())
    }

    @Test fun necExtendedAddressRange() {
        val ok = nec(0xFFFF, 1).copy(protocol = IrProtocol.NEC_EXT)
        assertTrue(CommandValidator.validate(ok).isEmpty())
        assertTrue(CommandValidator.validate(ok.copy(address = 0x10000)).isNotEmpty())
    }

    @Test fun rawPatternRules() {
        assertTrue(CommandValidator.validate(raw(listOf(9000, 4500, 560))).isEmpty())
        assertTrue(CommandValidator.validate(raw(listOf(9000))).any { it.contains("at least 2") })
        assertTrue(CommandValidator.validate(raw(List(201) { 500 })).any { it.contains("max") })
        assertTrue(CommandValidator.validate(raw(listOf(9000, 0, 560))).any { it.contains("1–65535") })
        assertTrue(CommandValidator.validate(raw(listOf(9000, 70_000))).any { it.contains("1–65535") })
        assertTrue(CommandValidator.validate(raw(List(10) { 60_000 })).any { it.contains("longer than") })
        assertTrue(CommandValidator.validate(raw(listOf(9000, 4500), carrier = 0)).any { it.contains("Carrier") })
    }

    @Test fun repeatPatternRules() {
        assertTrue(CommandValidator.validate(nec(1, 1, repeat = "NEC_STD")).isEmpty())
        assertTrue(CommandValidator.validate(nec(1, 1, repeat = "RAW:9000,2250,560")).isEmpty())
        assertTrue(CommandValidator.validate(nec(1, 1, repeat = "RAW:abc")).isNotEmpty())
        assertTrue(CommandValidator.validate(nec(1, 1, repeat = "RAW:" + List(65) { 500 }.joinToString(","))).isNotEmpty())
        assertTrue(CommandValidator.validate(nec(1, 1, repeat = "WHATEVER")).any { it.contains("Unknown repeat") })
        assertTrue(CommandValidator.validate(raw(listOf(9000, 4500), repeat = "NEC_STD")).any { it.contains("NEC protocols") })
        assertTrue(CommandValidator.validate(nec(1, 1).copy(repeatIntervalMs = 5)).any { it.contains("interval") })
    }

    @Test fun unknownButtonAndOrphanDataRejected() {
        assertTrue(CommandValidator.validate(nec(1, 1).copy(buttonName = "NOPE")).any { it.contains("Unknown button") })
        val orphan = CommandSeed.defaults().first().copy(address = 5)
        assertTrue(CommandValidator.validate(orphan).any { it.contains("protocol is missing") })
    }

    @Test fun seedCommandsAreAllValid() = assertTrue(CommandSeed.defaults().all { CommandValidator.validate(it).isEmpty() })

    @Test fun hexParsing() {
        assertEquals(0x1F, Hex.parse("1F")); assertEquals(0x1F, Hex.parse(" 0x1f "))
        assertNull(Hex.parse("")); assertNull(Hex.parse("zz")); assertNull(Hex.parse("-1")); assertNull(Hex.parse("+5"))
    }

    // ---- IrEncoder.prepare: nothing invalid may reach a transport ----
    @Test fun prepareRejectsInvalidAndAcceptsValid() {
        assertTrue(IrEncoder.prepare(nec(300, 1)) is Prepared.Invalid)
        assertTrue(IrEncoder.prepare(CommandSeed.defaults().first()) is Prepared.Invalid)
        val ok = IrEncoder.prepare(nec(0x12, 0x34)) as Prepared.Ok
        assertEquals(67, ok.frame.pattern.size)
    }

    // ---- editor model ----
    @Test fun draftBuildsUnverifiedCandidate() {
        val r = CommandDraft(IrProtocol.NEC, "1F", "0x2a", carrier = "").build(RemoteButton.MUTE, null)
        val c = (r as CommandDraft.Result.Ok).command
        assertEquals(0x1F, c.address); assertEquals(0x2A, c.commandCode)
        assertFalse(c.verified); assertEquals(Confidence.CANDIDATE, c.confidence); assertEquals("MUTE", c.buttonName)
    }

    @Test fun draftReportsEveryProblem() {
        val r = CommandDraft(IrProtocol.NEC, "zz", "").build(RemoteButton.MUTE, null) as CommandDraft.Result.Invalid
        assertEquals(2, r.errors.size)
        val r2 = CommandDraft(IrProtocol.RAW, raw = "9000,abc", carrier = "38000").build(RemoteButton.MUTE, null) as CommandDraft.Result.Invalid
        assertTrue(r2.errors.any { it.contains("whole numbers") })
        val r3 = CommandDraft(IrProtocol.RAW, raw = "9000,4500").build(RemoteButton.MUTE, null) as CommandDraft.Result.Invalid
        assertTrue(r3.errors.any { it.contains("Carrier") })
        val r4 = CommandDraft(IrProtocol.NEC, "100", "01").build(RemoteButton.MUTE, null)   // 0x100 = 256
        assertTrue(r4 is CommandDraft.Result.Invalid)
    }

    @Test fun draftWithNoProtocolClearsTheCode() {
        val c = (CommandDraft(null).build(RemoteButton.POWER, synthetic(RemoteButton.POWER)) as CommandDraft.Result.Ok).command
        assertFalse(c.hasCode); assertFalse(c.verified)
    }

    @Test fun unchangedDraftKeepsVerifiedEntry() {
        val existing = synthetic(RemoteButton.POWER)
        val r = CommandDraft.from(existing).build(RemoteButton.POWER, existing) as CommandDraft.Result.Ok
        assertSame(existing, r.command); assertTrue(r.command.verified)
    }

    @Test fun changedDraftLosesVerification() {
        val existing = synthetic(RemoteButton.POWER)
        val r = CommandDraft.from(existing).copy(command = "FF").build(RemoteButton.POWER, existing) as CommandDraft.Result.Ok
        assertFalse(r.command.verified); assertEquals(0xFF, r.command.commandCode); assertEquals(existing.commandId, r.command.commandId)
    }
}
