package com.zaid.platinumm50remote

import com.zaid.platinumm50remote.data.CommandRepository
import com.zaid.platinumm50remote.data.TestRecord
import com.zaid.platinumm50remote.domain.Confidence
import com.zaid.platinumm50remote.domain.IrCommand
import com.zaid.platinumm50remote.domain.IrProtocol
import com.zaid.platinumm50remote.domain.RemoteButton
import com.zaid.platinumm50remote.domain.TransportKind
import com.zaid.platinumm50remote.transport.RemoteTransport
import com.zaid.platinumm50remote.transport.SendOutcome
import com.zaid.platinumm50remote.transport.TransportStatus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Synthetic test data only – these numbers are NOT real Platinum codes. */
fun synthetic(button: RemoteButton, addr: Int = 0x12, cmd: Int = 0x34, verified: Boolean = true, repeat: String = "NONE") = IrCommand(
    commandId = button.defaultCommandId, buttonName = button.name, protocol = IrProtocol.NEC, carrierFrequency = 38000,
    address = addr, commandCode = cmd, rawPattern = emptyList(), repeatPattern = repeat, source = "unit-test",
    confidence = if (verified) Confidence.USER_CONFIRMED else Confidence.CANDIDATE, verified = verified, notes = "",
)

class FakeRepo(initial: Collection<IrCommand> = emptyList()) : CommandRepository {
    override val commands = MutableStateFlow(initial.associateBy { RemoteButton.valueOf(it.buttonName) })
    override val tests = MutableStateFlow(emptyList<TestRecord>())
    override suspend fun upsert(command: IrCommand) { commands.value = commands.value + (RemoteButton.valueOf(command.buttonName) to command) }
    override suspend fun upsertAll(list: List<IrCommand>) { list.forEach { upsert(it) } }
    override suspend fun resetAll() { commands.value = emptyMap(); tests.value = emptyList() }
    override suspend fun logTest(record: TestRecord) { tests.value = tests.value + record }
    override fun exportJson() = ""
    override fun exportTestMatrixCsv() = ""
}

class FakeTransport(
    initial: TransportStatus = TransportStatus.Ready,
    private val result: SendOutcome = SendOutcome.Transmitted,
    override val handlesHoldNatively: Boolean = false,
) : RemoteTransport {
    override val kind = TransportKind.DIRECT_IR
    override val status: StateFlow<TransportStatus> = MutableStateFlow(initial)
    val sent = mutableListOf<IrCommand>()
    var repeats = 0
    var holdStarts = 0
    var holdStops = 0
    override suspend fun send(command: IrCommand): SendOutcome { sent += command; return result }
    override suspend fun sendRepeat(command: IrCommand): SendOutcome { repeats++; return result }
    override suspend fun startHold(command: IrCommand): SendOutcome { holdStarts++; return result }
    override suspend fun stopHold(): SendOutcome { holdStops++; return result }
}

/** Scriptable stand-in for the phone's IR hardware. */
class FakeIrHardware(
    override val hasEmitter: Boolean = true,
    override val carrierRanges: List<IntRange> = listOf(30_000..60_000),
    var failWith: Exception? = null,
) : com.zaid.platinumm50remote.transport.IrHardware {
    val transmissions = mutableListOf<Pair<Int, List<Int>>>()
    override fun transmit(carrierHz: Int, pattern: IntArray) {
        failWith?.let { throw it }
        transmissions += carrierHz to pattern.toList()
    }
}

/** Scriptable BLE link. By default every write succeeds and the bridge acks with code 0. */
class FakeLink(
    override var isConnected: Boolean = true,
    override var mtu: Int = 247,
    var writeOk: Boolean = true,
    var ackCode: Int? = 0,
) : com.zaid.platinumm50remote.transport.BridgeLink {
    val chunks = mutableListOf<ByteArray>()
    var armed = 0
    override suspend fun write(chunk: ByteArray): Boolean { chunks += chunk; return writeOk }
    override fun armAck(): kotlinx.coroutines.CompletableDeferred<Int> {
        armed++
        return kotlinx.coroutines.CompletableDeferred<Int>().also { d -> ackCode?.let { d.complete(it) } }
    }
}
