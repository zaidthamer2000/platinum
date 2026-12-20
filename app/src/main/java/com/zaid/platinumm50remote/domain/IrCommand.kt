package com.zaid.platinumm50remote.domain

enum class IrProtocol { NEC, NEC_EXT, RAW }

/** NONE = nothing known, CANDIDATE = a code exists but was not confirmed, USER_CONFIRMED = user saw the soundbar react. */
enum class Confidence { NONE, CANDIDATE, USER_CONFIRMED }

/**
 * One row of the local command database.
 *
 * Invariant (enforced): a command can only be `verified` if it carries a usable code AND its
 * confidence is USER_CONFIRMED. Unknown commands can never be marked verified.
 *
 * repeatPattern: "NONE", "NEC_STD" (standard NEC repeat frame) or "RAW:9000,2250,560".
 */
data class IrCommand(
    val commandId: String,
    val buttonName: String,
    val protocol: IrProtocol?,
    val carrierFrequency: Int,
    val address: Int?,
    val commandCode: Int?,
    val rawPattern: List<Int>,
    val repeatPattern: String,
    val source: String,
    val confidence: Confidence,
    val verified: Boolean,
    val notes: String,
    val repeatIntervalMs: Int = 108,
) {
    val hasCode: Boolean
        get() = when (protocol) {
            null -> false
            IrProtocol.RAW -> rawPattern.size >= 2
            IrProtocol.NEC, IrProtocol.NEC_EXT -> address != null && commandCode != null
        }

    val repeatSupported: Boolean get() = repeatPattern != "NONE"

    init {
        require(!verified || (hasCode && confidence == Confidence.USER_CONFIRMED)) {
            "A command cannot be verified without a code and user confirmation ($commandId)"
        }
    }

    /** True when both commands would put the same signal on the air (ignores id/notes/verification). */
    fun sameSignal(o: IrCommand): Boolean =
        protocol == o.protocol && carrierFrequency == o.carrierFrequency && address == o.address &&
            commandCode == o.commandCode && rawPattern == o.rawPattern && repeatPattern == o.repeatPattern

    fun describe(): String = when (protocol) {
        null -> "no code"
        IrProtocol.RAW -> "RAW n=${rawPattern.size} @${carrierFrequency}Hz"
        IrProtocol.NEC -> "NEC A=%02X C=%02X".format(address ?: 0, commandCode ?: 0)
        IrProtocol.NEC_EXT -> "NECx A=%04X C=%02X".format(address ?: 0, commandCode ?: 0)
    }
}

enum class CommMode { AUTO, DIRECT_IR, BLUETOOTH_BRIDGE }
enum class TransportKind { DIRECT_IR, BLUETOOTH_BRIDGE }

/** Which transport a mode selects, given IR hardware presence. */
fun resolveTransportKind(mode: CommMode, hasIrEmitter: Boolean): TransportKind = when (mode) {
    CommMode.DIRECT_IR -> TransportKind.DIRECT_IR
    CommMode.BLUETOOTH_BRIDGE -> TransportKind.BLUETOOTH_BRIDGE
    CommMode.AUTO -> if (hasIrEmitter) TransportKind.DIRECT_IR else TransportKind.BLUETOOTH_BRIDGE
}
