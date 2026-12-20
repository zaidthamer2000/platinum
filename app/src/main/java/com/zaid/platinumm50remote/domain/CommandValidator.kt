package com.zaid.platinumm50remote.domain

object Hex {
    /** Parses "1F", "0x1F" (case-insensitive). Null for anything else, including negatives. */
    fun parse(s: String): Int? {
        val t = s.trim().removePrefix("0x").removePrefix("0X")
        if (t.isEmpty() || t.startsWith("-") || t.startsWith("+")) return null
        return t.toIntOrNull(16)
    }
}

/** Single source of truth for "can this command be transmitted / stored / imported?". */
object CommandValidator {
    const val MIN_CARRIER_HZ = 20_000
    const val MAX_CARRIER_HZ = 60_000
    const val MAX_PATTERN = 200            // matches BridgeProtocol.MAX_DURATIONS
    const val MAX_REPEAT_PATTERN = 64      // matches the ESP32 firmware repeat buffer
    const val MAX_DURATION_US = 65_535     // bridge wire format is u16
    const val MAX_TOTAL_US = 500_000

    fun isValidCarrier(hz: Int) = hz in MIN_CARRIER_HZ..MAX_CARRIER_HZ

    /** Empty list = valid. A command with no code at all (protocol == null and no data) is valid ("not discovered yet"). */
    fun validate(c: IrCommand): List<String> {
        val e = mutableListOf<String>()
        if (c.buttonName.isNotEmpty() && RemoteButton.entries.none { it.name == c.buttonName }) {
            e.add("Unknown button '${c.buttonName}'")
        }
        when (c.protocol) {
            null -> if (c.address != null || c.commandCode != null || c.rawPattern.isNotEmpty()) {
                e.add("Code data is present but the protocol is missing")
            }
            IrProtocol.NEC -> {
                val a = c.address
                if (a == null || a !in 0..255) e.add("NEC address must be 00–FF")
                checkCommand(c, e)
                checkCarrier(c.carrierFrequency, allowDefault = true, e)
            }
            IrProtocol.NEC_EXT -> {
                val a = c.address
                if (a == null || a !in 0..0xFFFF) e.add("NEC extended address must be 0000–FFFF")
                checkCommand(c, e)
                checkCarrier(c.carrierFrequency, allowDefault = true, e)
            }
            IrProtocol.RAW -> {
                checkCarrier(c.carrierFrequency, allowDefault = false, e)
                val p = c.rawPattern
                when {
                    p.size < 2 -> e.add("Raw pattern needs at least 2 durations")
                    p.size > MAX_PATTERN -> e.add("Raw pattern has ${p.size} durations (max $MAX_PATTERN)")
                    p.any { it !in 1..MAX_DURATION_US } -> e.add("Raw durations must be 1–$MAX_DURATION_US µs")
                    p.sumOf { it.toLong() } > MAX_TOTAL_US -> e.add("Raw pattern is longer than ${MAX_TOTAL_US / 1000} ms")
                }
            }
        }
        checkRepeat(c, e)
        return e
    }

    private fun checkCommand(c: IrCommand, e: MutableList<String>) {
        val cmd = c.commandCode
        if (cmd == null || cmd !in 0..255) e.add("Command must be 00–FF")
    }

    private fun checkCarrier(hz: Int, allowDefault: Boolean, e: MutableList<String>) {
        if (hz == 0 && allowDefault) return
        if (!isValidCarrier(hz)) e.add("Carrier must be $MIN_CARRIER_HZ–$MAX_CARRIER_HZ Hz (got $hz)")
    }

    private fun checkRepeat(c: IrCommand, e: MutableList<String>) {
        val spec = c.repeatPattern
        when {
            spec == "NONE" || spec.isBlank() -> Unit
            spec == "NEC_STD" -> if (c.protocol != IrProtocol.NEC && c.protocol != IrProtocol.NEC_EXT) {
                e.add("NEC_STD repeat only applies to NEC protocols")
            }
            spec.startsWith("RAW:") -> {
                val p = IrEncoder.parseRepeat(spec)
                if (p == null) e.add("Repeat pattern is not a list of numbers")
                else if (p.size > MAX_REPEAT_PATTERN || p.any { it !in 1..MAX_DURATION_US }) {
                    e.add("Repeat pattern must have ≤ $MAX_REPEAT_PATTERN durations of 1–$MAX_DURATION_US µs")
                }
            }
            else -> e.add("Unknown repeat pattern '$spec' (use NONE, NEC_STD or RAW:…)")
        }
        if (c.repeatIntervalMs !in 20..2000) e.add("Repeat interval must be 20–2000 ms")
    }
}

/** Editable text fields of one command, as typed by the user. Pure so it can be unit-tested. */
data class CommandDraft(
    val protocol: IrProtocol?,
    val address: String = "",
    val command: String = "",
    val raw: String = "",
    val carrier: String = "",
    val repeat: String = "NONE",
) {
    sealed class Result {
        data class Ok(val command: IrCommand) : Result()
        data class Invalid(val errors: List<String>) : Result()
    }

    /** protocol == null means "clear the code". Saved edits are ALWAYS unverified candidates. */
    fun build(button: RemoteButton, existing: IrCommand?): Result {
        val id = existing?.commandId ?: button.defaultCommandId
        val proto = protocol ?: return Result.Ok(
            IrCommand(id, button.name, null, 0, null, null, emptyList(), "NONE", "none", Confidence.NONE, false, "Code cleared by user"),
        )
        val errors = mutableListOf<String>()
        var addr: Int? = null
        var cmd: Int? = null
        var raws: List<Int> = emptyList()
        if (proto == IrProtocol.RAW) {
            val parts = raw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            val nums = parts.map { it.toIntOrNull() }
            if (nums.any { it == null }) errors.add("Raw pattern must be comma-separated whole numbers") else raws = nums.filterNotNull()
        } else {
            addr = Hex.parse(address)
            cmd = Hex.parse(command)
            if (addr == null) errors.add("Address is not valid hex")
            if (cmd == null) errors.add("Command is not valid hex")
        }
        val carrierText = carrier.trim()
        val hz = if (carrierText.isEmpty()) {
            if (proto == IrProtocol.RAW) { errors.add("Carrier (Hz) is required for raw patterns"); 0 } else 0
        } else carrierText.toIntOrNull() ?: run { errors.add("Carrier must be a whole number of Hz"); 0 }
        if (errors.isNotEmpty()) return Result.Invalid(errors)

        val candidate = IrCommand(
            commandId = id, buttonName = button.name, protocol = proto, carrierFrequency = hz,
            address = addr, commandCode = cmd, rawPattern = raws,
            repeatPattern = repeat.trim().ifEmpty { "NONE" },
            source = "manual edit", confidence = Confidence.CANDIDATE, verified = false,
            notes = "Edited by hand – not verified on the soundbar",
            repeatIntervalMs = existing?.repeatIntervalMs ?: 108,
        )
        val problems = CommandValidator.validate(candidate)
        if (problems.isNotEmpty()) return Result.Invalid(problems)
        // Nothing actually changed: keep the existing entry (and its verification) untouched.
        if (existing != null && existing.sameSignal(candidate)) return Result.Ok(existing)
        return Result.Ok(candidate)
    }

    companion object {
        fun from(c: IrCommand?): CommandDraft = if (c == null || c.protocol == null) CommandDraft(null) else CommandDraft(
            protocol = c.protocol,
            address = c.address?.let { "%02X".format(it) } ?: "",
            command = c.commandCode?.let { "%02X".format(it) } ?: "",
            raw = c.rawPattern.joinToString(","),
            carrier = if (c.carrierFrequency > 0) c.carrierFrequency.toString() else "",
            repeat = c.repeatPattern,
        )
    }
}
