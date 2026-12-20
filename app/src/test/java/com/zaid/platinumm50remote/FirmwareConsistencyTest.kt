package com.zaid.platinumm50remote

import com.zaid.platinumm50remote.domain.CommandValidator
import com.zaid.platinumm50remote.transport.BridgeProtocol
import org.junit.Assert.*
import org.junit.Test
import java.io.File

/** Reads the real ESP32 sketch from the repository and checks it agrees with the app's wire protocol. */
class FirmwareConsistencyTest {
    private val ino: String by lazy {
        val candidates = listOf(File("../firmware/bridge_esp32/bridge_esp32.ino"), File("firmware/bridge_esp32/bridge_esp32.ino"))
        val f = candidates.firstOrNull { it.exists() }
            ?: throw AssertionError("bridge_esp32.ino not found (looked in ${candidates.map { it.absolutePath }})")
        f.readText()
    }

    private fun uuid(name: String): String =
        Regex("""$name\s*=\s*"([^"]+)"""").find(ino)?.groupValues?.get(1)
            ?: throw AssertionError("$name not found in firmware")

    @Test fun uuidsMatchTheApp() {
        assertEquals(BridgeProtocol.SERVICE.toString(), uuid("SERVICE_UUID"))
        assertEquals(BridgeProtocol.COMMAND_CHAR.toString(), uuid("COMMAND_UUID"))
        assertEquals(BridgeProtocol.STATUS_CHAR.toString(), uuid("STATUS_UUID"))
        assertEquals(BridgeProtocol.INFO_CHAR.toString(), uuid("INFO_UUID"))
    }

    @Test fun frameConstantsMatchTheApp() {
        assertTrue(ino.contains("f[0] != 0xA5") && BridgeProtocol.MAGIC == 0xA5)
        assertTrue(ino.contains("f[1] != ${BridgeProtocol.VERSION}"))
        assertTrue(ino.contains("type == 0x0${BridgeProtocol.TYPE_SEND_RAW}"))
        assertTrue(ino.contains("type == 0x0${BridgeProtocol.TYPE_START_REPEAT}"))
        assertTrue(ino.contains("type == 0x0${BridgeProtocol.TYPE_STOP_REPEAT}"))
    }

    @Test fun reportedProtocolVersionMatches() {
        val v = Regex("""infoVal\[3\]\s*=\s*\{\s*(\d+)""").find(ino)!!.groupValues[1].toInt()
        assertEquals(BridgeProtocol.VERSION, v)
    }

    @Test fun bufferLimitsAreAtLeastWhatTheAppMaySend() {
        val rawCap = Regex("""static uint16_t buf\[(\d+)\]""").find(ino)!!.groupValues[1].toInt()
        val repCap = Regex("""repBuf\[(\d+)\]""").find(ino)!!.groupValues[1].toInt()
        assertTrue("firmware raw buffer $rawCap < app max ${BridgeProtocol.MAX_DURATIONS}", rawCap >= BridgeProtocol.MAX_DURATIONS)
        assertTrue("firmware repeat buffer $repCap < validator max ${CommandValidator.MAX_REPEAT_PATTERN}", repCap >= CommandValidator.MAX_REPEAT_PATTERN)
        val rx = Regex("""rx\[(\d+)\]""").find(ino)!!.groupValues[1].toInt()
        assertTrue("rx buffer $rx too small for a ${BridgeProtocol.MAX_DURATIONS}-duration frame", rx >= 5 + 2 + BridgeProtocol.MAX_DURATIONS * 2)
    }
}
