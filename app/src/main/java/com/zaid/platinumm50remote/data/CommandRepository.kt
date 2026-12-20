package com.zaid.platinumm50remote.data

import com.zaid.platinumm50remote.domain.IrCommand
import com.zaid.platinumm50remote.domain.RemoteButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class PhysicalResponse { RESPONDED, NO_RESPONSE, NOT_OBSERVED }

/** One row of the test matrix: Button | Candidate | Transmitted | Physical response | Verified. */
data class TestRecord(
    val timestamp: Long,
    val button: String,
    val candidate: String,
    val transmitted: Boolean,
    val response: PhysicalResponse,
    val verified: Boolean,
)

interface CommandRepository {
    val commands: StateFlow<Map<RemoteButton, IrCommand>>
    val tests: StateFlow<List<TestRecord>>
    fun get(button: RemoteButton): IrCommand? = commands.value[button]
    suspend fun upsert(command: IrCommand)
    suspend fun upsertAll(list: List<IrCommand>)
    suspend fun resetAll()
    suspend fun logTest(record: TestRecord)
    fun exportJson(): String
    fun exportTestMatrixCsv(): String

    /** Validates the file, then stores every accepted entry (later entries win per button). */
    suspend fun importJson(text: String, keepVerified: Boolean): ImportReport {
        val report = CommandImport.parse(text, keepVerified)
        if (report.accepted.isNotEmpty()) upsertAll(report.accepted)
        return report
    }
}

/** Local, offline store: commands.json + tests.jsonl in the app's private files directory. */
class JsonFileCommandRepository(private val dir: File) : CommandRepository {
    private val cmdFile = File(dir, "commands.json")
    private val testFile = File(dir, "tests.jsonl")
    private val lock = Mutex()

    private val _commands = MutableStateFlow(loadCommands())
    override val commands: StateFlow<Map<RemoteButton, IrCommand>> = _commands.asStateFlow()
    private val _tests = MutableStateFlow(loadTests())
    override val tests: StateFlow<List<TestRecord>> = _tests.asStateFlow()

    private fun loadCommands(): Map<RemoteButton, IrCommand> {
        val map = LinkedHashMap<RemoteButton, IrCommand>()
        CommandSeed.defaults().forEach { map[RemoteButton.valueOf(it.buttonName)] = it }
        runCatching {
            if (cmdFile.exists()) {
                val arr = JSONArray(cmdFile.readText())
                for (i in 0 until arr.length()) {
                    val c = CommandJson.fromJson(arr.getJSONObject(i))
                    RemoteButton.entries.firstOrNull { it.name == c.buttonName }?.let { map[it] = c }
                }
            }
        } // a corrupt file falls back to the (empty, unverified) seed instead of crashing
        return map
    }

    private fun loadTests(): List<TestRecord> = runCatching {
        if (!testFile.exists()) emptyList() else testFile.readLines().filter { it.isNotBlank() }.map {
            val o = JSONObject(it)
            TestRecord(
                o.getLong("t"), o.getString("button"), o.getString("candidate"), o.getBoolean("tx"),
                PhysicalResponse.valueOf(o.getString("response")), o.getBoolean("verified"),
            )
        }
    }.getOrDefault(emptyList())

    private fun writeAtomic(target: File, text: String) {
        val tmp = File(dir, target.name + ".tmp")
        tmp.writeText(text)
        if (!tmp.renameTo(target)) { target.writeText(text); tmp.delete() }
    }

    override suspend fun upsert(command: IrCommand) = upsertAll(listOf(command))

    override suspend fun upsertAll(list: List<IrCommand>) {
        if (list.isEmpty()) return
        lock.withLock {
            val updated = LinkedHashMap(_commands.value)
            for (c in list) {
                val button = RemoteButton.entries.firstOrNull { it.name == c.buttonName } ?: continue
                updated[button] = c
            }
            withContext(Dispatchers.IO) { writeAtomic(cmdFile, CommandJson.listToJson(updated.values)) }
            _commands.value = updated
        }
    }

    override suspend fun resetAll() {
        lock.withLock {
            withContext(Dispatchers.IO) { cmdFile.delete(); testFile.delete() }
            val fresh = LinkedHashMap<RemoteButton, IrCommand>()
            CommandSeed.defaults().forEach { fresh[RemoteButton.valueOf(it.buttonName)] = it }
            _commands.value = fresh
            _tests.value = emptyList()
        }
    }

    override suspend fun logTest(record: TestRecord) {
        lock.withLock {
            val line = JSONObject().apply {
                put("t", record.timestamp); put("button", record.button); put("candidate", record.candidate)
                put("tx", record.transmitted); put("response", record.response.name); put("verified", record.verified)
            }.toString()
            withContext(Dispatchers.IO) { testFile.appendText(line + "\n") }
            _tests.value = _tests.value + record
        }
    }

    override fun exportJson(): String = CommandJson.listToJson(_commands.value.values)

    override fun exportTestMatrixCsv(): String = buildString {
        appendLine("Button,Candidate Code,Transmitted,Physical Response,Verified")
        _tests.value.forEach { appendLine("${it.button},\"${it.candidate}\",${it.transmitted},${it.response},${it.verified}") }
    }
}
