package com.zaid.platinumm50remote

import com.zaid.platinumm50remote.data.CommandImport
import com.zaid.platinumm50remote.data.CommandJson
import com.zaid.platinumm50remote.data.CommandSeed
import com.zaid.platinumm50remote.data.JsonFileCommandRepository
import com.zaid.platinumm50remote.data.PhysicalResponse
import com.zaid.platinumm50remote.data.TestRecord
import com.zaid.platinumm50remote.domain.Confidence
import com.zaid.platinumm50remote.domain.RemoteButton
import kotlinx.coroutines.test.runTest
import org.json.JSONArray
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ImportExportTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun backup(vararg cmds: com.zaid.platinumm50remote.domain.IrCommand) = CommandJson.listToJson(cmds.toList())

    // ---- pure import parsing ----
    @Test fun restoreKeepsVerifiedFlags() {
        val r = CommandImport.parse(backup(synthetic(RemoteButton.POWER)), keepVerified = true)
        assertEquals(1, r.accepted.size); assertTrue(r.accepted[0].verified); assertEquals(1, r.claimedVerified)
    }

    @Test fun importAsCandidatesDowngradesVerification() {
        val r = CommandImport.parse(backup(synthetic(RemoteButton.POWER)), keepVerified = false)
        val c = r.accepted.single()
        assertFalse(c.verified); assertEquals(Confidence.CANDIDATE, c.confidence); assertTrue(c.notes.contains("re-test"))
        assertEquals(0x12, c.address)      // the signal itself is kept
        assertEquals(1, r.claimedVerified)
    }

    @Test fun malformedFilesAreRejectedWholesale() {
        assertTrue(CommandImport.parse("not json", true).accepted.isEmpty())
        assertTrue(CommandImport.parse("{\"a\":1}", true).rejected.isNotEmpty())    // object, not array
        assertTrue(CommandImport.parse("", true).accepted.isEmpty())
        assertTrue(CommandImport.parse("x".repeat(CommandImport.MAX_CHARS + 1), true).rejected.single().contains("too large"))
    }

    @Test fun invalidEntriesAreRejectedButValidOnesSurvive() {
        val good = CommandJson.toJson(synthetic(RemoteButton.POWER))
        val badRange = CommandJson.toJson(synthetic(RemoteButton.MUTE)).put("address", 999)
        val badButton = CommandJson.toJson(synthetic(RemoteButton.INPUT)).put("button_name", "TELEPORT")
        val missingId = org.json.JSONObject().put("button_name", "NEWS")
        val arr = JSONArray().put(good).put(badRange).put(badButton).put(missingId).put(42)
        val r = CommandImport.parse(arr.toString(), true)
        assertEquals(1, r.accepted.size); assertEquals("POWER", r.accepted[0].buttonName)
        assertEquals(4, r.rejected.size)
    }

    @Test fun forgedVerifiedWithoutCodeIsNotTrusted() {
        val forged = CommandJson.toJson(CommandSeed.defaults()[0]).put("verified", true).put("confidence", "USER_CONFIRMED")
        val r = CommandImport.parse(JSONArray().put(forged).toString(), true)
        assertFalse(r.accepted.single().verified)
    }

    @Test fun forgedVerifiedWithoutConfirmationIsNotTrusted() {
        val forged = CommandJson.toJson(synthetic(RemoteButton.POWER)).put("confidence", "CANDIDATE")
        assertFalse(CommandImport.parse(JSONArray().put(forged).toString(), true).accepted.single().verified)
    }

    // ---- real storage on disk ----
    @Test fun freshStorageIsAllUnverified() = runTest {
        val repo = JsonFileCommandRepository(tmp.newFolder())
        assertEquals(23, repo.commands.value.size)
        assertTrue(repo.commands.value.values.none { it.hasCode || it.verified })
    }

    @Test fun upsertSurvivesRestart() = runTest {
        val dir = tmp.newFolder()
        JsonFileCommandRepository(dir).upsert(synthetic(RemoteButton.VOL_UP, repeat = "NEC_STD"))
        val reopened = JsonFileCommandRepository(dir)
        val c = reopened.get(RemoteButton.VOL_UP)!!
        assertTrue(c.verified); assertEquals("NEC_STD", c.repeatPattern); assertEquals(0x34, c.commandCode)
        assertNull(reopened.get(RemoteButton.POWER)!!.protocol)
    }

    @Test fun corruptFileFallsBackToSafeSeed() = runTest {
        val dir = tmp.newFolder()
        java.io.File(dir, "commands.json").writeText("{{{ definitely not json")
        val repo = JsonFileCommandRepository(dir)
        assertEquals(23, repo.commands.value.size); assertEquals(0, repo.commands.value.values.count { it.verified })
    }

    @Test fun exportThenImportRoundTrip() = runTest {
        val a = JsonFileCommandRepository(tmp.newFolder())
        a.upsert(synthetic(RemoteButton.POWER)); a.upsert(synthetic(RemoteButton.MUTE, 0x01, 0x02, verified = false))
        val exported = a.exportJson()
        val b = JsonFileCommandRepository(tmp.newFolder())
        val report = b.importJson(exported, keepVerified = true)
        assertEquals(23, report.accepted.size); assertTrue(report.rejected.isEmpty())
        assertTrue(b.get(RemoteButton.POWER)!!.verified)
        assertFalse(b.get(RemoteButton.MUTE)!!.verified); assertEquals(0x02, b.get(RemoteButton.MUTE)!!.commandCode)
        assertEquals(a.commands.value, b.commands.value)
    }

    @Test fun importAsUnverifiedStoresDowngradedCommands() = runTest {
        val repo = JsonFileCommandRepository(tmp.newFolder())
        repo.importJson(backup(synthetic(RemoteButton.POWER)), keepVerified = false)
        assertFalse(repo.get(RemoteButton.POWER)!!.verified); assertTrue(repo.get(RemoteButton.POWER)!!.hasCode)
    }

    @Test fun rejectedImportChangesNothing() = runTest {
        val repo = JsonFileCommandRepository(tmp.newFolder())
        val before = repo.commands.value
        val r = repo.importJson("garbage", keepVerified = true)
        assertTrue(r.accepted.isEmpty()); assertEquals(before, repo.commands.value)
    }

    @Test fun resetRemovesEverything() = runTest {
        val dir = tmp.newFolder()
        val repo = JsonFileCommandRepository(dir)
        repo.upsert(synthetic(RemoteButton.POWER)); repo.logTest(TestRecord(1L, "POWER", "NEC A=12 C=34", true, PhysicalResponse.RESPONDED, true))
        repo.resetAll()
        assertTrue(repo.commands.value.values.none { it.hasCode }); assertTrue(repo.tests.value.isEmpty())
        val reopened = JsonFileCommandRepository(dir)
        assertTrue(reopened.commands.value.values.none { it.hasCode }); assertTrue(reopened.tests.value.isEmpty())
    }

    @Test fun testMatrixPersistsAndExportsAsCsv() = runTest {
        val dir = tmp.newFolder()
        val repo = JsonFileCommandRepository(dir)
        repo.logTest(TestRecord(1L, "POWER", "NEC A=12 C=34", true, PhysicalResponse.NO_RESPONSE, false))
        val csv = JsonFileCommandRepository(dir).exportTestMatrixCsv().lines()
        assertEquals("Button,Candidate Code,Transmitted,Physical Response,Verified", csv[0])
        assertEquals("POWER,\"NEC A=12 C=34\",true,NO_RESPONSE,false", csv[1])
    }
}
