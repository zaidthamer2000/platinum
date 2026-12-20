package com.zaid.platinumm50remote.domain

/** Timing data ready for a transport. Durations are microseconds, starting with a mark (ON). */
class IrFrame(
    val carrierHz: Int,
    val pattern: IntArray,
    val repeat: IntArray?,
    val repeatIntervalMs: Int,
)

sealed class Prepared {
    data class Ok(val frame: IrFrame) : Prepared()
    data class Invalid(val reasons: List<String>) : Prepared()
}

object IrEncoder {
    const val NEC_CARRIER_HZ = 38_000
    private const val HDR_MARK = 9000
    private const val HDR_SPACE = 4500
    private const val BIT_MARK = 560
    private const val ZERO_SPACE = 560
    private const val ONE_SPACE = 1690
    val NEC_REPEAT_FRAME = intArrayOf(9000, 2250, 560)

    /**
     * Standard NEC: addr, ~addr, cmd, ~cmd, LSB first. Extended NEC: 16-bit address (low byte first), cmd, ~cmd.
     * Returns null for out-of-range input. 67 entries: header(2) + 32 bits(64) + stop mark(1).
     */
    fun necFrame(address: Int, command: Int, extended: Boolean): IntArray? {
        if (command !in 0..255) return null
        if (extended) {
            if (address !in 0..0xFFFF) return null
        } else if (address !in 0..255) return null

        val bytes = if (extended) {
            intArrayOf(address and 0xFF, (address shr 8) and 0xFF, command, command.inv() and 0xFF)
        } else {
            intArrayOf(address, address.inv() and 0xFF, command, command.inv() and 0xFF)
        }
        val out = ArrayList<Int>(67)
        out.add(HDR_MARK); out.add(HDR_SPACE)
        for (b in bytes) {
            for (bit in 0 until 8) {
                out.add(BIT_MARK)
                out.add(if (((b shr bit) and 1) == 1) ONE_SPACE else ZERO_SPACE)
            }
        }
        out.add(BIT_MARK)
        return out.toIntArray()
    }

    fun parseRepeat(spec: String): IntArray? = when {
        spec == "NONE" || spec.isBlank() -> null
        spec == "NEC_STD" -> NEC_REPEAT_FRAME
        spec.startsWith("RAW:") -> runCatching {
            spec.removePrefix("RAW:").split(",").map { it.trim().toInt() }.toIntArray()
        }.getOrNull()?.takeIf { it.size >= 2 }
        else -> null
    }

    /** Validates then encodes. Every transport calls this, so an invalid command can never reach the hardware. */
    fun prepare(c: IrCommand): Prepared {
        if (!c.hasCode) return Prepared.Invalid(listOf("Command has no code"))
        val problems = CommandValidator.validate(c)
        if (problems.isNotEmpty()) return Prepared.Invalid(problems)
        val f = frameFor(c) ?: return Prepared.Invalid(listOf("Command could not be encoded"))
        return Prepared.Ok(f)
    }

    /** Builds the transmit frame for a command, or null if the command has no usable code. */
    fun frameFor(c: IrCommand): IrFrame? {
        if (!c.hasCode) return null
        val repeat = parseRepeat(c.repeatPattern)
        return when (c.protocol) {
            IrProtocol.NEC, IrProtocol.NEC_EXT -> {
                val p = necFrame(c.address ?: return null, c.commandCode ?: return null, c.protocol == IrProtocol.NEC_EXT)
                    ?: return null
                IrFrame(if (c.carrierFrequency > 0) c.carrierFrequency else NEC_CARRIER_HZ, p, repeat, c.repeatIntervalMs)
            }
            IrProtocol.RAW -> {
                if (c.carrierFrequency <= 0) return null
                IrFrame(c.carrierFrequency, c.rawPattern.toIntArray(), repeat, c.repeatIntervalMs)
            }
            null -> null
        }
    }
}

object CarrierValidator {
    /** True when [hz] lies in any range the hardware reports. */
    fun isSupported(hz: Int, ranges: List<IntRange>): Boolean = ranges.any { hz in it }

    /**
     * Returns the carrier to use, or null if the hardware reports ranges and [hz] is outside all of them.
     * If the device reports no ranges at all we cannot validate, so the requested value is attempted.
     */
    fun resolve(hz: Int, ranges: List<IntRange>): Int? = when {
        hz <= 0 -> null
        ranges.isEmpty() -> hz
        isSupported(hz, ranges) -> hz
        else -> null
    }
}
