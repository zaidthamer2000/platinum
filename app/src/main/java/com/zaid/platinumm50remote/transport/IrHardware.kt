package com.zaid.platinumm50remote.transport

import android.content.Context
import android.hardware.ConsumerIrManager

/** Thin seam over ConsumerIrManager so transport logic can be unit-tested without a phone. */
interface IrHardware {
    val hasEmitter: Boolean
    /** Ranges reported by getCarrierFrequencies(); empty if the OEM reports none (or no emitter). */
    val carrierRanges: List<IntRange>
    /** Blocking. May throw (e.g. SecurityException, IllegalStateException) – the transport reports it. */
    fun transmit(carrierHz: Int, pattern: IntArray)
}

class AndroidIrHardware(context: Context) : IrHardware {
    private val manager: ConsumerIrManager? =
        runCatching { context.getSystemService(Context.CONSUMER_IR_SERVICE) as? ConsumerIrManager }.getOrNull()

    override val hasEmitter: Boolean = runCatching { manager?.hasIrEmitter() == true }.getOrDefault(false)

    override val carrierRanges: List<IntRange> = if (!hasEmitter) emptyList() else runCatching {
        manager?.carrierFrequencies?.map { it.minFrequency..it.maxFrequency } ?: emptyList()
    }.getOrDefault(emptyList())

    override fun transmit(carrierHz: Int, pattern: IntArray) {
        val m = manager ?: throw IllegalStateException("No ConsumerIrManager service")
        m.transmit(carrierHz, pattern)
    }
}
