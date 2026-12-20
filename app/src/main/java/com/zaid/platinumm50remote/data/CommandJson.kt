package com.zaid.platinumm50remote.data

import com.zaid.platinumm50remote.domain.Confidence
import com.zaid.platinumm50remote.domain.IrCommand
import com.zaid.platinumm50remote.domain.IrProtocol
import org.json.JSONArray
import org.json.JSONObject

object CommandJson {
    fun toJson(c: IrCommand): JSONObject = JSONObject().apply {
        put("command_id", c.commandId)
        put("button_name", c.buttonName)
        put("protocol", c.protocol?.name ?: JSONObject.NULL)
        put("carrier_frequency", c.carrierFrequency)
        put("address", c.address ?: JSONObject.NULL)
        put("command_code", c.commandCode ?: JSONObject.NULL)
        put("raw_pattern", JSONArray(c.rawPattern))
        put("repeat_pattern", c.repeatPattern)
        put("repeat_interval_ms", c.repeatIntervalMs)
        put("source", c.source)
        put("confidence", c.confidence.name)
        put("verified", c.verified)
        put("notes", c.notes)
    }

    /** Tolerant reader: a file that claims `verified` without a code/confirmation is downgraded, never trusted. */
    fun fromJson(o: JSONObject): IrCommand {
        val protocol = if (o.isNull("protocol")) null
        else runCatching { IrProtocol.valueOf(o.getString("protocol")) }.getOrNull()
        val raw = o.optJSONArray("raw_pattern")?.let { a -> List(a.length()) { a.getInt(it) } } ?: emptyList()
        val confidence = runCatching { Confidence.valueOf(o.optString("confidence", "NONE")) }
            .getOrDefault(Confidence.NONE)
        val base = IrCommand(
            commandId = o.getString("command_id"),
            buttonName = o.getString("button_name"),
            protocol = protocol,
            carrierFrequency = o.optInt("carrier_frequency", 0),
            address = if (o.isNull("address")) null else o.getInt("address"),
            commandCode = if (o.isNull("command_code")) null else o.getInt("command_code"),
            rawPattern = raw,
            repeatPattern = o.optString("repeat_pattern", "NONE"),
            source = o.optString("source", "unknown"),
            confidence = confidence,
            verified = false,
            notes = o.optString("notes", ""),
            repeatIntervalMs = o.optInt("repeat_interval_ms", 108),
        )
        val claimsVerified = o.optBoolean("verified", false)
        return if (claimsVerified && base.hasCode && confidence == Confidence.USER_CONFIRMED) base.copy(verified = true) else base
    }

    fun listToJson(list: Collection<IrCommand>): String = JSONArray().also { a -> list.forEach { a.put(toJson(it)) } }.toString(2)
}
