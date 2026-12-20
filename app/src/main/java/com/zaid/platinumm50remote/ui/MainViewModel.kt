package com.zaid.platinumm50remote.ui

import android.app.Application
import android.net.Uri
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.zaid.platinumm50remote.data.AppPrefs
import com.zaid.platinumm50remote.data.CommandImport
import com.zaid.platinumm50remote.data.CommandRepository
import com.zaid.platinumm50remote.data.JsonFileCommandRepository
import com.zaid.platinumm50remote.data.PhysicalResponse
import com.zaid.platinumm50remote.data.TestRecord
import com.zaid.platinumm50remote.discovery.Candidate
import com.zaid.platinumm50remote.discovery.SweepEngine
import com.zaid.platinumm50remote.discovery.SweepState
import com.zaid.platinumm50remote.discovery.candidateCommand
import com.zaid.platinumm50remote.domain.CarrierValidator
import com.zaid.platinumm50remote.domain.CommMode
import com.zaid.platinumm50remote.domain.CommandDraft
import com.zaid.platinumm50remote.domain.CommandValidator
import com.zaid.platinumm50remote.domain.Confidence
import com.zaid.platinumm50remote.domain.IrCommand
import com.zaid.platinumm50remote.domain.IrEncoder
import com.zaid.platinumm50remote.domain.IrProtocol
import com.zaid.platinumm50remote.domain.RemoteButton
import com.zaid.platinumm50remote.domain.RemoteController
import com.zaid.platinumm50remote.domain.RemoteEvent
import com.zaid.platinumm50remote.domain.TransportKind
import com.zaid.platinumm50remote.domain.resolveTransportKind
import com.zaid.platinumm50remote.transport.AndroidIrHardware
import com.zaid.platinumm50remote.transport.BlePermissions
import com.zaid.platinumm50remote.transport.BluetoothBridgeTransport
import com.zaid.platinumm50remote.transport.BridgeDevice
import com.zaid.platinumm50remote.transport.DirectIrTransport
import com.zaid.platinumm50remote.transport.HoldRunner
import com.zaid.platinumm50remote.transport.ReconnectPolicy
import com.zaid.platinumm50remote.transport.RemoteTransport
import com.zaid.platinumm50remote.transport.SendOutcome
import com.zaid.platinumm50remote.transport.TransportStatus
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.onCompletion
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.text.DateFormat
import java.util.Date

/** What the user is about to import, shown in a confirmation dialog. */
data class ImportPreview(val text: String, val acceptedCount: Int, val claimedVerified: Int, val rejected: List<String>)

data class UiState(
    val mode: CommMode = CommMode.AUTO,
    val hasIr: Boolean = false,
    val carrierRanges: List<IntRange> = emptyList(),
    val defaultCarrierHz: Int = IrEncoder.NEC_CARRIER_HZ,
    val directStatus: TransportStatus = TransportStatus.Disconnected,
    val bridgeStatus: TransportStatus = TransportStatus.Disconnected,
    val commands: Map<RemoteButton, IrCommand> = emptyMap(),
    val tests: List<TestRecord> = emptyList(),
    val pressed: RemoteButton? = null,
    val lastTx: String? = null,
    val savedBridge: String? = null,
    val scanning: Boolean = false,
    val scanResults: List<BridgeDevice> = emptyList(),
    val reconnectNote: String? = null,
    val pending: IrCommand? = null,
    val targetHint: RemoteButton? = null,
    val importPreview: ImportPreview? = null,
    val sweep: SweepState = SweepState(),
) {
    val activeKind: TransportKind get() = resolveTransportKind(mode, hasIr)
    val activeStatus: TransportStatus get() = if (activeKind == TransportKind.DIRECT_IR) directStatus else bridgeStatus
    val verifiedCount: Int get() = commands.values.count { it.verified }
}

private class Snapshot(
    val direct: TransportStatus,
    val bridge: TransportStatus,
    val commands: Map<RemoteButton, IrCommand>,
    val tests: List<TestRecord>,
)

class MainViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = AppPrefs(app)
    val repository: CommandRepository = JsonFileCommandRepository(app.filesDir)
    private val direct = DirectIrTransport(AndroidIrHardware(app))
    private val bridge = BluetoothBridgeTransport(app)

    private val _ui = MutableStateFlow(
        UiState(
            mode = prefs.mode, hasIr = direct.hasEmitter, carrierRanges = direct.carrierRanges,
            defaultCarrierHz = prefs.necCarrierHz, savedBridge = prefs.bridgeAddress,
        ),
    )
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private fun activeTransport(): RemoteTransport? =
        if (_ui.value.activeKind == TransportKind.DIRECT_IR) direct else bridge

    val controller = RemoteController(viewModelScope, repository, { activeTransport() }, { System.currentTimeMillis() })
    private val sweepEngine = SweepEngine(viewModelScope, { activeTransport() })

    private var userDisconnected = false
    private var reconnectJob: Job? = null

    init {
        viewModelScope.launch {
            combine(direct.status, bridge.status, repository.commands, repository.tests) { d, b, c, t ->
                Snapshot(d, b, c, t)
            }.collect { snap ->
                _ui.update {
                    it.copy(directStatus = snap.direct, bridgeStatus = snap.bridge, commands = snap.commands, tests = snap.tests)
                }
            }
        }
        viewModelScope.launch { controller.activeButton.collect { b -> _ui.update { it.copy(pressed = b) } } }
        viewModelScope.launch { sweepEngine.state.collect { s -> _ui.update { it.copy(sweep = s) } } }
        viewModelScope.launch {
            controller.events.collect { e ->
                when (e) {
                    is RemoteEvent.Blocked -> _messages.tryEmit(e.reason)
                    is RemoteEvent.Sent -> {
                        val tag = if (e.verified) "" else " (unverified candidate)"
                        when (val o = e.outcome) {
                            is SendOutcome.Failed -> {
                                _messages.tryEmit("${e.button.label}: ${o.reason}")
                                _ui.update { it.copy(lastTx = "${e.button.label} failed") }
                            }
                            SendOutcome.Transmitted ->
                                _ui.update { it.copy(lastTx = "${e.button.label} transmitted$tag – soundbar response not confirmed") }
                            SendOutcome.BridgeAcknowledged ->
                                _ui.update { it.copy(lastTx = "${e.button.label} emitted by bridge$tag – soundbar response not confirmed") }
                        }
                    }
                }
            }
        }
        // Unexpected bridge loss -> bounded automatic reconnect.
        viewModelScope.launch {
            var wasConnected = false
            bridge.status.collect { s ->
                if (wasConnected && s is TransportStatus.Disconnected && !userDisconnected) scheduleReconnect()
                if (s is TransportStatus.Connected) {
                    reconnectJob?.cancel()
                    _ui.update { it.copy(reconnectNote = null) }
                }
                wasConnected = s is TransportStatus.Connected
            }
        }
        // Reconnect to the last bridge once at start-up, only if permissions are already granted (no prompt).
        val saved = prefs.bridgeAddress
        if (saved != null && prefs.mode != CommMode.DIRECT_IR && BlePermissions.granted(app)) {
            viewModelScope.launch { connectInternal(saved) }
        }
    }

    // ---- remote -------------------------------------------------------------------------------
    fun onPress(b: RemoteButton) = controller.press(b)
    fun onRelease(b: RemoteButton) = controller.release(b)

    // ---- settings -----------------------------------------------------------------------------
    fun setMode(m: CommMode) { prefs.mode = m; _ui.update { it.copy(mode = m) } }

    /** Returns an error text, or null when the carrier was accepted and stored. */
    fun setDefaultCarrier(text: String): String? {
        val hz = text.trim().toIntOrNull() ?: return "Enter a whole number of Hz"
        if (!CommandValidator.isValidCarrier(hz)) {
            return "Carrier must be ${CommandValidator.MIN_CARRIER_HZ}–${CommandValidator.MAX_CARRIER_HZ} Hz"
        }
        val s = _ui.value
        if (s.activeKind == TransportKind.DIRECT_IR && s.hasIr && CarrierValidator.resolve(hz, s.carrierRanges) == null) {
            return "Not supported by this phone's IR hardware (" + s.carrierRanges.joinToString { "${it.first}–${it.last}" } + " Hz)"
        }
        prefs.necCarrierHz = hz
        _ui.update { it.copy(defaultCarrierHz = hz) }
        return null
    }

    fun resetSettings() {
        userDisconnected = true
        reconnectJob?.cancel()
        prefs.clear(); bridge.disconnect()
        _ui.update { it.copy(mode = CommMode.AUTO, savedBridge = null, scanResults = emptyList(), defaultCarrierHz = IrEncoder.NEC_CARRIER_HZ, reconnectNote = null) }
        _messages.tryEmit("Settings reset")
    }

    fun clearDatabase() { viewModelScope.launch { repository.resetAll(); _messages.tryEmit("Command database cleared") } }
    fun exportJson(): String = repository.exportJson()
    fun exportCsv(): String = repository.exportTestMatrixCsv()

    // ---- export / import (files via the system file picker) -----------------------------------
    fun exportToUri(uri: Uri) {
        viewModelScope.launch {
            val json = repository.exportJson()
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val out = getApplication<Application>().contentResolver.openOutputStream(uri, "wt") ?: error("no output stream")
                    out.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                }.isSuccess
            }
            _messages.tryEmit(if (ok) "Command database exported" else "Export failed")
        }
    }

    fun stageImport(uri: Uri) {
        viewModelScope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    getApplication<Application>().contentResolver.openInputStream(uri)?.use { readLimited(it, CommandImport.MAX_CHARS * 4) }
                }.getOrNull()
            }
            if (text == null) { _messages.tryEmit("Could not read that file (or it is too large)"); return@launch }
            val preview = CommandImport.parse(text, keepVerified = true)
            _ui.update { it.copy(importPreview = ImportPreview(text, preview.accepted.size, preview.claimedVerified, preview.rejected)) }
        }
    }

    fun confirmImport(keepVerified: Boolean) {
        val p = _ui.value.importPreview ?: return
        _ui.update { it.copy(importPreview = null) }
        viewModelScope.launch {
            val r = repository.importJson(p.text, keepVerified)
            _messages.tryEmit("Imported ${r.accepted.size} command(s), rejected ${r.rejected.size}")
        }
    }

    fun cancelImport() = _ui.update { it.copy(importPreview = null) }

    private fun readLimited(input: InputStream, limit: Int): String? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(8192)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            out.write(buf, 0, n)
            if (out.size() > limit) return null
        }
        return out.toString(Charsets.UTF_8.name())
    }

    // ---- command editor -----------------------------------------------------------------------
    /** Saved edits are always unverified candidates. Returns the parse/validation result for the dialog. */
    fun saveCommandEdit(button: RemoteButton, draft: CommandDraft): CommandDraft.Result {
        val existing = repository.get(button)
        val r = draft.build(button, existing)
        if (r is CommandDraft.Result.Ok && r.command !== existing) {
            viewModelScope.launch {
                repository.upsert(r.command)
                _messages.tryEmit(
                    if (r.command.hasCode) "${button.label} saved as unverified – test it on the soundbar" else "${button.label} code cleared",
                )
            }
        }
        return r
    }

    /** Transmits the edited command once and arms the "did it react?" confirmation in Signal testing. */
    fun testEdited(button: RemoteButton, draft: CommandDraft): CommandDraft.Result {
        val r = draft.build(button, repository.get(button))
        if (r is CommandDraft.Result.Ok) {
            if (!r.command.hasCode) { _messages.tryEmit("Nothing to transmit"); return r }
            _ui.update { it.copy(targetHint = button) }
            sendCandidate(r.command)
        }
        return r
    }

    // ---- BLE bridge ---------------------------------------------------------------------------
    private var scanJob: Job? = null

    fun startScan() {
        if (!BlePermissions.granted(getApplication())) { _messages.tryEmit("Bluetooth permission is required to scan"); return }
        scanJob?.cancel()
        _ui.update { it.copy(scanning = true, scanResults = emptyList()) }
        scanJob = viewModelScope.launch {
            withTimeoutOrNull(10_000) {
                bridge.scan()
                    .catch { _messages.tryEmit(it.message ?: "Scan error") }
                    .onCompletion { _ui.update { s -> s.copy(scanning = false) } }
                    .collect { d -> _ui.update { s -> s.copy(scanResults = (s.scanResults.filter { it.address != d.address } + d)) } }
            }
            _ui.update { it.copy(scanning = false) }
        }
    }

    private suspend fun connectInternal(address: String): Boolean {
        userDisconnected = true            // suppress auto-reconnect for the disconnect() inside connect()
        val ok = try { bridge.connect(address) } finally { userDisconnected = false }
        return ok
    }

    fun connectBridge(address: String) {
        viewModelScope.launch {
            scanJob?.cancel(); reconnectJob?.cancel()
            prefs.bridgeAddress = address
            _ui.update { it.copy(savedBridge = address, reconnectNote = null) }
            if (!connectInternal(address)) {
                val s = bridge.status.value
                _messages.tryEmit((s as? TransportStatus.Error)?.message ?: "Bridge connection failed")
            }
        }
    }

    fun reconnectBridge() { prefs.bridgeAddress?.let { connectBridge(it) } }

    fun disconnectBridge() {
        userDisconnected = true
        reconnectJob?.cancel()
        bridge.disconnect()
        _ui.update { it.copy(reconnectNote = null) }
    }

    private fun scheduleReconnect() {
        val addr = prefs.bridgeAddress ?: return
        if (_ui.value.mode == CommMode.DIRECT_IR || !BlePermissions.granted(getApplication())) return
        reconnectJob?.cancel()
        reconnectJob = viewModelScope.launch {
            var attempt = 0
            while (true) {
                val wait = ReconnectPolicy.delayMs(attempt) ?: break
                _ui.update { it.copy(reconnectNote = "Bridge lost – reconnecting in ${wait / 1000}s (attempt ${attempt + 1}/3)") }
                delay(wait)
                if (connectInternal(addr)) { _ui.update { it.copy(reconnectNote = null) }; return@launch }
                attempt++
            }
            _ui.update { it.copy(reconnectNote = "Bridge reconnect failed – use Reconnect in Settings") }
            _messages.tryEmit("Bridge reconnect failed")
        }
    }

    // ---- discovery / testing ------------------------------------------------------------------
    fun sendCandidate(c: IrCommand) {
        viewModelScope.launch {
            val t = activeTransport()
            if (t == null || !t.status.value.isUsable) {
                _messages.tryEmit("No usable transport: ${t?.status?.value?.let { statusText(it) } ?: "none"}")
                return@launch
            }
            _ui.update { it.copy(pending = c) }
            when (val r = t.send(c)) {
                is SendOutcome.Failed -> _messages.tryEmit("Not transmitted: ${r.reason}")
                else -> _messages.tryEmit("Transmitted ${c.describe()} – did the soundbar react?")
            }
        }
    }

    fun sendNecCandidate(cand: Candidate, extended: Boolean = false) =
        sendCandidate(candidateCommand(cand, extended, _ui.value.defaultCarrierHz))

    /** Sends the pending candidate and holds it for 2 s so the user can judge whether auto-repeat works. */
    fun holdTestPending() {
        viewModelScope.launch {
            val p = _ui.value.pending ?: return@launch
            val t = activeTransport() ?: return@launch
            val withRepeat = if (p.protocol == IrProtocol.RAW) p else p.copy(repeatPattern = "NEC_STD")
            if (IrEncoder.frameFor(withRepeat)?.repeat == null) {
                _messages.tryEmit("Hold test needs a NEC code or a RAW repeat pattern"); return@launch
            }
            if (t.send(withRepeat) is SendOutcome.Failed) return@launch
            withTimeoutOrNull(2000) { delay(350); HoldRunner.run(t, withRepeat) }
            _messages.tryEmit("Hold test done – did the effect keep repeating (e.g. volume kept changing)?")
        }
    }

    fun recordResult(button: RemoteButton, responded: Boolean, holdWorks: Boolean) {
        viewModelScope.launch {
            val p = _ui.value.pending ?: return@launch
            val now = System.currentTimeMillis()
            if (responded) {
                val existing = repository.get(button)
                val verified = p.copy(
                    commandId = existing?.commandId ?: button.defaultCommandId,
                    buttonName = button.name,
                    repeatPattern = if (holdWorks && p.protocol != IrProtocol.RAW) "NEC_STD" else "NONE",
                    source = "user-tested on ${Build.MODEL} → Platinum M50 (${if (activeTransport() === direct) "direct IR" else "BLE bridge"})",
                    confidence = Confidence.USER_CONFIRMED,
                    verified = true,
                    notes = "User confirmed physical response on ${DateFormat.getDateTimeInstance().format(Date(now))}",
                )
                repository.upsert(verified)
                _messages.tryEmit("${button.label} saved as verified (${p.describe()})")
            }
            repository.logTest(
                TestRecord(now, button.label, p.describe(), true, if (responded) PhysicalResponse.RESPONDED else PhysicalResponse.NO_RESPONSE, responded),
            )
            _ui.update { it.copy(pending = null, targetHint = null) }
        }
    }

    fun dismissPending() = _ui.update { it.copy(pending = null, targetHint = null) }

    fun startSweep(fromIndex: Int, toIndex: Int, delayMs: Long) =
        sweepEngine.start(fromIndex, toIndex, delayMs, carrierHz = _ui.value.defaultCarrierHz)

    fun stopSweep() = sweepEngine.stop()

    override fun onCleared() { bridge.disconnect() }
}
