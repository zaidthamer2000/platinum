package com.zaid.platinumm50remote.transport

import com.zaid.platinumm50remote.domain.IrCommand
import com.zaid.platinumm50remote.domain.TransportKind
import kotlinx.coroutines.flow.StateFlow

sealed class TransportStatus(val label: String) {
    data class Unavailable(val reason: String) : TransportStatus("Unavailable")
    object Ready : TransportStatus("Ready")
    object Disconnected : TransportStatus("Not connected")
    object Connecting : TransportStatus("Connecting…")
    data class Connected(val name: String) : TransportStatus("Connected")
    data class Error(val message: String) : TransportStatus("Error")

    val isUsable: Boolean get() = this is Ready || this is Connected
}

/**
 * What a send call can honestly report.
 * Transmitted      = the phone's IR LED was driven. It does NOT mean the soundbar reacted.
 * BridgeAcknowledged = the ESP32 bridge reports it emitted the signal. Still not proof the soundbar reacted.
 */
sealed class SendOutcome {
    object Transmitted : SendOutcome()
    object BridgeAcknowledged : SendOutcome()
    data class Failed(val reason: String) : SendOutcome()
}

interface RemoteTransport {
    val kind: TransportKind
    val status: StateFlow<TransportStatus>

    /** True when the transport schedules NEC-style repeat frames itself (timing-critical, e.g. on the ESP32). */
    val handlesHoldNatively: Boolean get() = false

    suspend fun send(command: IrCommand): SendOutcome
    suspend fun sendRepeat(command: IrCommand): SendOutcome
    suspend fun startHold(command: IrCommand): SendOutcome = SendOutcome.Failed("Hold not supported by this transport")
    suspend fun stopHold(): SendOutcome = SendOutcome.Transmitted
}
