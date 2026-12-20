package com.zaid.platinumm50remote.data

import com.zaid.platinumm50remote.domain.Confidence
import com.zaid.platinumm50remote.domain.IrCommand
import com.zaid.platinumm50remote.domain.RemoteButton

/** Every button exists in the database from day one, with NO code. Nothing here is a real IR code. */
object CommandSeed {
    fun defaults(): List<IrCommand> = RemoteButton.entries.map { b ->
        IrCommand(
            commandId = b.defaultCommandId,
            buttonName = b.name,
            protocol = null,
            carrierFrequency = 0,
            address = null,
            commandCode = null,
            rawPattern = emptyList(),
            repeatPattern = "NONE",
            source = "none",
            confidence = Confidence.NONE,
            verified = false,
            notes = "No code discovered yet",
        )
    }
}
