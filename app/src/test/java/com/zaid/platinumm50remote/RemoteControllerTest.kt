package com.zaid.platinumm50remote

import com.zaid.platinumm50remote.data.CommandSeed
import com.zaid.platinumm50remote.discovery.SweepEngine
import com.zaid.platinumm50remote.domain.RemoteButton
import com.zaid.platinumm50remote.domain.RemoteController
import com.zaid.platinumm50remote.domain.RemoteEvent
import com.zaid.platinumm50remote.transport.SendOutcome
import com.zaid.platinumm50remote.transport.TransportStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RemoteControllerTest {

    @Test fun buttonWithoutCodeIsBlockedAndNothingIsSent() = runTest {
        val t = FakeTransport()
        val c = RemoteController(this, FakeRepo(CommandSeed.defaults()), { t }, { testScheduler.currentTime })
        val events = mutableListOf<RemoteEvent>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { c.events.collect { events += it } }
        c.press(RemoteButton.POWER)
        advanceUntilIdle()
        assertTrue(t.sent.isEmpty())
        assertTrue(events.single() is RemoteEvent.Blocked)
        job.cancel()
    }

    @Test fun unusableTransportBlocks() = runTest {
        val t = FakeTransport(initial = TransportStatus.Disconnected)
        val c = RemoteController(this, FakeRepo(listOf(synthetic(RemoteButton.POWER))), { t }, { testScheduler.currentTime })
        val events = mutableListOf<RemoteEvent>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { c.events.collect { events += it } }
        c.press(RemoteButton.POWER)
        advanceUntilIdle()
        assertTrue(t.sent.isEmpty()); assertTrue(events.single() is RemoteEvent.Blocked)
        job.cancel()
    }

    @Test fun noTransportAtAllBlocks() = runTest {
        val c = RemoteController(this, FakeRepo(listOf(synthetic(RemoteButton.POWER))), { null }, { testScheduler.currentTime })
        val events = mutableListOf<RemoteEvent>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { c.events.collect { events += it } }
        c.press(RemoteButton.POWER)
        assertTrue(events.single() is RemoteEvent.Blocked)
        job.cancel()
    }

    @Test fun verifiedButtonIsSentOnce() = runTest {
        val t = FakeTransport()
        val c = RemoteController(this, FakeRepo(listOf(synthetic(RemoteButton.POWER))), { t }, { testScheduler.currentTime })
        c.press(RemoteButton.POWER); advanceUntilIdle(); c.release(RemoteButton.POWER)
        assertEquals(1, t.sent.size)
        assertEquals(0, t.repeats)
    }

    @Test fun unverifiedCandidateIsFlaggedInEvent() = runTest {
        val t = FakeTransport()
        val c = RemoteController(this, FakeRepo(listOf(synthetic(RemoteButton.MUTE, verified = false))), { t }, { testScheduler.currentTime })
        val events = mutableListOf<RemoteEvent>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { c.events.collect { events += it } }
        c.press(RemoteButton.MUTE); advanceUntilIdle()
        val e = events.single() as RemoteEvent.Sent
        assertFalse(e.verified)
        job.cancel()
    }

    @Test fun failedSendIsReportedNotHidden() = runTest {
        val t = FakeTransport(result = SendOutcome.Failed("boom"))
        val c = RemoteController(this, FakeRepo(listOf(synthetic(RemoteButton.POWER))), { t }, { testScheduler.currentTime })
        val events = mutableListOf<RemoteEvent>()
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { c.events.collect { events += it } }
        c.press(RemoteButton.POWER); advanceUntilIdle()
        assertTrue((events.single() as RemoteEvent.Sent).outcome is SendOutcome.Failed)
        job.cancel()
    }

    @Test fun duplicateTapWithinDebounceIsIgnored() = runTest {
        val t = FakeTransport()
        val c = RemoteController(this, FakeRepo(listOf(synthetic(RemoteButton.POWER))), { t }, { testScheduler.currentTime })
        c.press(RemoteButton.POWER); c.release(RemoteButton.POWER)
        c.press(RemoteButton.POWER); c.release(RemoteButton.POWER)   // same instant
        advanceUntilIdle()
        assertEquals(1, t.sent.size)
        advanceTimeBy(200)
        c.press(RemoteButton.POWER); advanceUntilIdle(); c.release(RemoteButton.POWER)
        assertEquals(2, t.sent.size)
    }

    @Test fun holdRepeatsUntilReleased() = runTest {
        val t = FakeTransport()
        val c = RemoteController(this, FakeRepo(listOf(synthetic(RemoteButton.VOL_UP, repeat = "NEC_STD"))), { t }, { testScheduler.currentTime })
        c.press(RemoteButton.VOL_UP)
        advanceTimeBy(1000)
        assertEquals(1, t.sent.size)
        assertTrue("expected several repeat frames, got ${t.repeats}", t.repeats >= 3)
        c.release(RemoteButton.VOL_UP)
        val atRelease = t.repeats
        advanceTimeBy(1000)
        assertEquals(atRelease, t.repeats)
    }

    @Test fun shortTapDoesNotRepeat() = runTest {
        val t = FakeTransport()
        val c = RemoteController(this, FakeRepo(listOf(synthetic(RemoteButton.VOL_UP, repeat = "NEC_STD"))), { t }, { testScheduler.currentTime })
        c.press(RemoteButton.VOL_UP)
        advanceTimeBy(100)
        c.release(RemoteButton.VOL_UP)
        advanceTimeBy(1000)
        assertEquals(1, t.sent.size); assertEquals(0, t.repeats)
    }

    @Test fun nonRepeatableButtonNeverRepeatsEvenIfPatternStored() = runTest {
        val t = FakeTransport()
        val c = RemoteController(this, FakeRepo(listOf(synthetic(RemoteButton.POWER, repeat = "NEC_STD"))), { t }, { testScheduler.currentTime })
        c.press(RemoteButton.POWER); advanceTimeBy(1000); c.release(RemoteButton.POWER)
        assertEquals(0, t.repeats)
    }

    @Test fun repeatableButtonWithoutVerifiedRepeatDoesNotRepeat() = runTest {
        val t = FakeTransport()
        val c = RemoteController(this, FakeRepo(listOf(synthetic(RemoteButton.VOL_UP, repeat = "NONE"))), { t }, { testScheduler.currentTime })
        c.press(RemoteButton.VOL_UP); advanceTimeBy(1000); c.release(RemoteButton.VOL_UP)
        assertEquals(0, t.repeats)
    }

    @Test fun bridgeTransportUsesNativeHoldAndAlwaysStops() = runTest {
        val t = FakeTransport(handlesHoldNatively = true)
        val c = RemoteController(this, FakeRepo(listOf(synthetic(RemoteButton.BASS_UP, repeat = "NEC_STD"))), { t }, { testScheduler.currentTime })
        c.press(RemoteButton.BASS_UP)
        advanceTimeBy(1000)
        assertEquals(1, t.holdStarts); assertEquals(0, t.repeats)
        c.release(RemoteButton.BASS_UP)
        advanceUntilIdle()
        assertEquals(1, t.holdStops)
    }

    // ---- sweep engine ----
    @Test fun sweepSendsCodesInOrder() = runTest {
        val t = FakeTransport()
        val s = SweepEngine(this, { t })
        s.start(0, 5, 100)
        advanceUntilIdle()
        assertEquals(6, t.sent.size)
        assertEquals(listOf(0, 1, 2, 3, 4, 5), t.sent.map { it.commandCode })
        assertTrue(t.sent.all { it.address == 0 && !it.verified })
        assertFalse(s.state.value.running)
    }

    @Test fun sweepCrossesAddressBoundaryAndKeepsBoundedHistory() = runTest {
        val t = FakeTransport()
        val s = SweepEngine(this, { t })
        s.start(250, 260, 10, historySize = 5)
        advanceUntilIdle()
        assertEquals(5, s.state.value.history.size)
        assertEquals(1, s.state.value.current!!.address); assertEquals(4, s.state.value.current!!.command)
    }

    @Test fun sweepStopsOnTransportFailure() = runTest {
        val t = FakeTransport(result = SendOutcome.Failed("lost"))
        val s = SweepEngine(this, { t })
        s.start(0, 10, 10)
        advanceUntilIdle()
        assertEquals(1, t.sent.size)
        assertTrue(s.state.value.message!!.startsWith("Stopped"))
    }

    @Test fun sweepUsesConfiguredCarrier() = runTest {
        val t = FakeTransport()
        SweepEngine(this, { t }).start(0, 2, 10, carrierHz = 36_000)
        advanceUntilIdle()
        assertEquals(listOf(36_000, 36_000, 36_000), t.sent.map { it.carrierFrequency })
    }

    @Test fun sweepRefusesWithoutTransport() = runTest {
        val s = SweepEngine(this, { null })
        s.start(0, 10, 10)
        advanceUntilIdle()
        assertFalse(s.state.value.running); assertNotNull(s.state.value.message)
    }

    @Test fun sweepCanBePausedAndNothingGetsVerified() = runTest {
        val t = FakeTransport()
        val s = SweepEngine(this, { t })
        s.start(0, 1000, 100)
        advanceTimeBy(350)
        s.stop()
        advanceUntilIdle()
        assertTrue(t.sent.size in 3..5)
        assertFalse(s.state.value.running)
    }
}
