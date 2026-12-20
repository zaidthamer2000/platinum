package com.zaid.platinumm50remote.data

import com.zaid.platinumm50remote.domain.Confidence
import com.zaid.platinumm50remote.domain.IrCommand
import com.zaid.platinumm50remote.domain.RemoteButton
import com.zaid.platinumm50remote.domain.CommandValidator
import org.json.JSONArray

data class ImportReport(
    val accepted: List<IrCommand>,
    val rejected: List<String>,
    /** How many accepted entries claim `verified` in the file (before any downgrade). */
    val claimedVerified: Int = 0,
)

/**
 * Parses and validates a command database file.
 * keepVerified = true  → restore of a backup: `verified` flags from the file are kept (only if the entry is internally consistent).
 * keepVerified = false → everything is imported as an unverified candidate that must be re-tested.
 */
object CommandImport {
    const val MAX_CHARS = 1_000_000

    fun parse(text: String, keepVerified: Boolean): ImportReport {
        if (text.length > MAX_CHARS) return ImportReport(emptyList(), listOf("File is too large to be a command database"))
        val arr = try {
            JSONArray(text)
        } catch (e: Exception) {
            return ImportReport(emptyList(), listOf("Not a valid command database (a JSON array was expected)"))
        }
        val accepted = ArrayList<IrCommand>()
        val rejected = ArrayList<String>()
        var claimed = 0
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i)
            if (o == null) { rejected.add("Entry ${i + 1}: not an object"); continue }
            var c = try {
                CommandJson.fromJson(o)
            } catch (e: Exception) {
                rejected.add("Entry ${i + 1}: missing or malformed fields"); continue
            }
            if (RemoteButton.entries.none { it.name == c.buttonName }) {
                rejected.add("Entry ${i + 1}: unknown button '${c.buttonName}'"); continue
            }
            val problems = CommandValidator.validate(c)
            if (problems.isNotEmpty()) {
                rejected.add("${c.buttonName}: ${problems.joinToString("; ")}"); continue
            }
            if (c.verified) claimed++
            if (!keepVerified && c.verified) {
                c = c.copy(
                    verified = false,
                    confidence = Confidence.CANDIDATE,
                    notes = (c.notes + " [imported – re-test required]").trim(),
                )
            }
            accepted.add(c)
        }
        return ImportReport(accepted, rejected, claimed)
    }
}
