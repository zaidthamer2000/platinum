package com.zaid.platinumm50remote.domain

import com.zaid.platinumm50remote.data.CommandRepository
import com.zaid.platinumm50remote.transport.HoldRunner
import com.zaid.platinumm50remote.transport.RemoteTransport
import com.zaid.platinumm50remote.transport.SendOutcome
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface RemoteEvent {
    /** [verified] is false when the stored code is only a candidate. */
    data class Sent(val button: RemoteButton, val outcome: SendOutcome, val verified: Boolean) : RemoteEvent
    data class Blocked(val button: RemoteButton, val reason: String) : RemoteEvent
}

/**
 * Pure press/release logic (no Android types) so it can be unit-tested.
 * - rejects buttons with no stored code (never invents one)
 * - ignores accidental duplicate taps within [debounceMs]
 * - repeats (long-press) only for buttons whose stored command has a repeat pattern
 */
class RemoteController(
    private val scope: CoroutineScope,
    private val repository: CommandRepository,
    private val transport: () -> RemoteTransport?,
    private val nowMs: () -> Long,
    private val debounceMs: Long = 150,
    private val holdDelayMs: Long = 350,
) {
    private val _events = MutableSharedFlow<RemoteEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<RemoteEvent> = _events.asSharedFlow()

    private val _active = MutableStateFlow<RemoteButton?>(null)
    val activeButton: StateFlow<RemoteButton?> = _active.asStateFlow()

    private var job: Job? = null
    private var lastButton: RemoteButton? = null
    private var lastAt = Long.MIN_VALUE / 2

    fun press(button: RemoteButton) {
        val cmd = repository.get(button)
        if (cmd == null || !cmd.hasCode) {
            _events.tryEmit(RemoteEvent.Blocked(button, "${button.label}: no IR code stored yet. Discover it in Settings › Signal testing."))
            return
        }
        val t = transport()
        if (t == null || !t.status.value.isUsable) {
            _events.tryEmit(RemoteEvent.Blocked(button, "No usable transport (${t?.status?.value?.label ?: "none"})."))
            return
        }
        val now = nowMs()
        if (lastButton == button && now - lastAt < debounceMs) return
        lastButton = button; lastAt = now

        job?.cancel()
        _active.value = button
        // ATOMIC + NonCancellable: a very quick tap-and-release must still emit one complete frame.
        job = scope.launch(start = CoroutineStart.ATOMIC) {
            val first = withContext(NonCancellable) { t.send(cmd) }
            _events.tryEmit(RemoteEvent.Sent(button, first, cmd.verified))
            if (first is SendOutcome.Failed) return@launch
            if (button.repeatable && cmd.repeatSupported) {
                delay(holdDelayMs)
                HoldRunner.run(t, cmd)
            }
        }
    }

    fun release(button: RemoteButton) {
        if (_active.value == button) {
            job?.cancel()
            _active.value = null
        }
    }
}
