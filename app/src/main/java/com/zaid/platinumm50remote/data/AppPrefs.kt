package com.zaid.platinumm50remote.data

import android.content.Context
import com.zaid.platinumm50remote.domain.CommMode

class AppPrefs(context: Context) {
    private val sp = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var mode: CommMode
        get() = runCatching { CommMode.valueOf(sp.getString("mode", null) ?: "AUTO") }.getOrDefault(CommMode.AUTO)
        set(v) = sp.edit().putString("mode", v.name).apply()

    var bridgeAddress: String?
        get() = sp.getString("bridge_address", null)
        set(v) = sp.edit().putString("bridge_address", v).apply()

    /** Carrier used for NEC candidates (sweep / manual). 38 kHz is only a hypothesis, hence configurable. */
    var necCarrierHz: Int
        get() = sp.getInt("nec_carrier_hz", 38_000)
        set(v) = sp.edit().putInt("nec_carrier_hz", v).apply()

    fun clear() = sp.edit().clear().apply()
}
