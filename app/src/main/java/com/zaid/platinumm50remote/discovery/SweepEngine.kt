package com.zaid.platinumm50remote.discovery

import com.zaid.platinumm50remote.domain.Confidence
import com.zaid.platinumm50remote.domain.IrCommand
import com.zaid.platinumm50remote.domain.IrEncoder
import com.zaid.platinumm50remote.domain.IrProtocol
import com.zaid.platinumm50remote.transport.RemoteTransport
import com.zaid.platinumm50remote.transport.SendOutcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class Candidate(val address: Int, val command: Int) {
    val index: Int get() = address * 256 + command
    fun hex(): String = "A=%02X C=%02X".format(address, command)

    companion object {
        fun fromIndex(i: Int) = Candidate(i / 256, i % 256)
    }
}

fun candidateCommand(c: Candidate, extended: Boolean = false, carrierHz: Int = IrEncoder.NEC_CARRIER_HZ): IrCommand = IrCommand(
    commandId = "candidate",
    buttonName = "",
    protocol = if (extended) IrProtocol.NEC_EXT else IrProtocol.NEC,
    carrierFrequency = carrierHz,
    address = c.address,
    commandCode = c.command,
    rawPattern = emptyList(),
    repeatPattern = "NONE",
    source = "sweep",
    confidence = Confidence.CANDIDATE,
    verified = false,
    notes = "Untested candidate",
)

data class SweepState(
    val running: Boolean = false,
    val current: Candidate? = null,
    val history: List<Candidate> = emptyList(),
    val sent: Int = 0,
    val total: Int = 0,
    val message: String? = null,
)

/**
 * Walks the NEC (8-bit address) code space in order: index = address*256 + command.
 * The user watches the soundbar and taps "Something happened"; the last [historySize] candidates
 * are then offered for individual re-testing. The engine never decides a code worked.
 */
class SweepEngine(
    private val scope: CoroutineScope,
    private val transport: () -> RemoteTransport?,
) {
    private val _state = MutableStateFlow(SweepState())
    val state: StateFlow<SweepState> = _state.asStateFlow()
    private var job: Job? = null

    fun start(fromIndex: Int, toIndex: Int, delayMs: Long, historySize: Int = 12, carrierHz: Int = IrEncoder.NEC_CARRIER_HZ) {
        if (_state.value.running) return
        val t = transport()
        if (t == null || !t.status.value.isUsable) {
            _state.update { it.copy(message = "No usable transport – cannot sweep") }
            return
        }
        val from = fromIndex.coerceIn(0, 0xFFFF)
        val to = toIndex.coerceIn(from, 0xFFFF)
        job = scope.launch {
            _state.value = SweepState(running = true, total = to - from + 1)
            for (i in from..to) {
                if (!isActive) return@launch
                val cand = Candidate.fromIndex(i)
                val r = t.send(candidateCommand(cand, carrierHz = carrierHz))
                if (r is SendOutcome.Failed) {
                    _state.update { it.copy(running = false, message = "Stopped: ${r.reason}") }
                    return@launch
                }
                _state.update { it.copy(current = cand, sent = it.sent + 1, history = (it.history + cand).takeLast(historySize)) }
                delay(delayMs)
            }
            _state.update { it.copy(running = false, message = "Sweep finished – nothing is verified until you confirm a response") }
        }
    }

    fun stop() {
        job?.cancel()
        _state.update { it.copy(running = false, message = "Paused at ${it.current?.hex() ?: "start"}") }
    }
}
