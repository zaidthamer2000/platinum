package com.zaid.platinumm50remote.transport

import com.zaid.platinumm50remote.domain.IrCommand
import com.zaid.platinumm50remote.domain.IrEncoder
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** Keeps sending repeat frames until the calling coroutine is cancelled (finger lifted). */
object HoldRunner {
    suspend fun run(transport: RemoteTransport, command: IrCommand) {
        val frame = IrEncoder.frameFor(command) ?: return
        val repeat = frame.repeat ?: return
        if (transport.handlesHoldNatively) {
            try {
                if (transport.startHold(command) is SendOutcome.Failed) return
                awaitCancellation()
            } finally {
                withContext(NonCancellable) { transport.stopHold() }
            }
        } else {
            val firstMs = frame.pattern.sum() / 1000
            delay((frame.repeatIntervalMs - firstMs).coerceAtLeast(10).toLong())
            val repeatMs = repeat.sum() / 1000
            while (true) {
                if (transport.sendRepeat(command) is SendOutcome.Failed) return
                delay((frame.repeatIntervalMs - repeatMs).coerceAtLeast(10).toLong())
            }
        }
    }
}
