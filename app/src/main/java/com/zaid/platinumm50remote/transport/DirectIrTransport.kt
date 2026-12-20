package com.zaid.platinumm50remote.transport

import com.zaid.platinumm50remote.domain.CarrierValidator
import com.zaid.platinumm50remote.domain.IrCommand
import com.zaid.platinumm50remote.domain.IrEncoder
import com.zaid.platinumm50remote.domain.Prepared
import com.zaid.platinumm50remote.domain.TransportKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** MODE A: the phone's built-in IR emitter. Never crashes when no emitter exists – it reports why instead. */
class DirectIrTransport(private val hw: IrHardware) : RemoteTransport {
    override val kind = TransportKind.DIRECT_IR

    val hasEmitter: Boolean get() = hw.hasEmitter
    val carrierRanges: List<IntRange> get() = hw.carrierRanges

    private val _status = MutableStateFlow<TransportStatus>(
        if (hw.hasEmitter) TransportStatus.Ready else TransportStatus.Unavailable(NO_EMITTER),
    )
    override val status: StateFlow<TransportStatus> = _status

    private val mutex = Mutex()

    override suspend fun send(command: IrCommand): SendOutcome = when (val p = IrEncoder.prepare(command)) {
        is Prepared.Invalid -> SendOutcome.Failed("Invalid command: " + p.reasons.joinToString("; "))
        is Prepared.Ok -> transmit(p.frame.carrierHz, p.frame.pattern)
    }

    override suspend fun sendRepeat(command: IrCommand): SendOutcome = when (val p = IrEncoder.prepare(command)) {
        is Prepared.Invalid -> SendOutcome.Failed("Invalid command: " + p.reasons.joinToString("; "))
        is Prepared.Ok -> {
            val r = p.frame.repeat
            if (r == null) SendOutcome.Failed("No repeat pattern known for this command") else transmit(p.frame.carrierHz, r)
        }
    }

    private suspend fun transmit(carrierHz: Int, pattern: IntArray): SendOutcome {
        if (!hw.hasEmitter) return SendOutcome.Failed(NO_EMITTER)
        val hz = CarrierValidator.resolve(carrierHz, hw.carrierRanges)
            ?: return SendOutcome.Failed(
                "Carrier $carrierHz Hz is outside the hardware ranges: " +
                    hw.carrierRanges.joinToString { "${it.first}-${it.last}" },
            )
        return withContext(Dispatchers.IO) {
            try {
                mutex.withLock { hw.transmit(hz, pattern) }
                SendOutcome.Transmitted
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                SendOutcome.Failed("IR transmit failed: ${e.message ?: e.javaClass.simpleName}")
            }
        }
    }

    companion object {
        const val NO_EMITTER = "This phone has no IR emitter (ConsumerIrManager.hasIrEmitter() is false)"
    }
}
