package org.foyue.lotus.core

import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.test.runCurrent
import org.foyue.lotus.ask.AskFailure
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class EarTest {
    private class FakePhone(var hasIt: Boolean = true) : PhoneEar {
        var heard: ((Listener.Heard) -> Unit)? = null
        var stops = 0
        var cancels = 0
        override val available get() = hasIt
        override fun listen(onLevel: (Float) -> Unit, onHeard: (Listener.Heard) -> Unit) { heard = onHeard }
        override fun stop() { stops++ }
        override fun cancel() { cancels++; heard = null }
    }

    /** A phone carrying the voice pack, or not. */
    private class FakeLocal(override var here: Boolean) : LocalVoice {
        var takes = 0
        var said: String? = "念佛"
        override val stand: StateFlow<LocalVoice.Stand> = MutableStateFlow(LocalVoice.Stand.None)
        override suspend fun words(wav: ByteArray): String? {
            takes++
            return said
        }
        override suspend fun look() = Unit
        override suspend fun fetch() = Unit
        override suspend fun remove() = Unit
    }

    private val test = TestScope(StandardTestDispatcher())
    private val phone = FakePhone()
    private val got = mutableListOf<Ear.Heard>()
    private var recordings = 0
    private var take: suspend (() -> Boolean) -> Recorder.Take = { Recorder.Take.Wav(ByteArray(4)) }
    private var words: suspend (ByteArray) -> String = { "念佛" }
    private var agreed: suspend () -> Boolean = { true }

    private val local = FakeLocal(here = false)

    private val ear = Ear(
        phone,
        { _, stopped, _ -> recordings++; take(stopped) },
        test,
        { words(it) },
        { agreed() },
        local,
    )

    @Before
    fun fresh() {
        Ear.phoneHears = null
    }

    private fun listen() = ear.listen { got += it }

    @Test
    fun whatThePhoneHearsComesStraightThrough() {
        listen()
        phone.heard!!(Listener.Heard.Partial("念"))
        phone.heard!!(Listener.Heard.Final("念佛"))
        assertEquals(listOf(Ear.Heard.Partial("念"), Ear.Heard.Final("念佛")), got)
        assertEquals(0, recordings)
    }

    @Test
    fun whenThePhoneFailsTheUserIsToldToSayItAgainAndItIsRecorded() {
        listen()
        phone.heard!!(Listener.Heard.Failed)
        test.runCurrent()
        assertEquals(listOf(Ear.Heard.Again, Ear.Heard.Working, Ear.Heard.Final("念佛")), got)
        assertEquals(1, recordings)
    }

    @Test
    fun aPhoneKnownNotToListenGoesStraightToTheRecordingWithNothingToSayAgain() {
        Ear.phoneHears = false
        listen()
        test.runCurrent()
        assertEquals(listOf(Ear.Heard.Working, Ear.Heard.Final("念佛")), got)
    }

    @Test
    fun nothingIsRecordedWithoutAYes() {
        phone.hasIt = false
        agreed = { false }
        listen()
        test.runCurrent()
        assertEquals(listOf<Ear.Heard>(Ear.Heard.Declined), got)
        assertEquals(0, recordings)
    }

    @Test
    fun aStopBeforeTheRecordingHasBegunIsNotLost() {
        phone.hasIt = false
        val answer = CompletableDeferred<Boolean>()
        agreed = { answer.await() }
        var stoppedSeen = false
        take = { stopped -> stoppedSeen = stopped(); Recorder.Take.Silent }
        listen()
        test.runCurrent()
        ear.stop()
        answer.complete(true)
        test.runCurrent()
        assertTrue(stoppedSeen)
        assertEquals(0, phone.stops)
        assertEquals(listOf<Ear.Heard>(Ear.Heard.Final("")), got)
    }

    @Test
    fun aStopReachesOnlyItsOwnTake() {
        phone.hasIt = false
        val seen = mutableListOf<() -> Boolean>()
        take = { stopped -> seen += stopped; awaitCancellation() }
        listen()
        test.runCurrent()
        ear.stop()
        listen()
        test.runCurrent()
        assertTrue(seen[0]())
        assertFalse(seen[1]())
    }

    @Test
    fun cancellingLeavesNoWordsToCome() {
        phone.hasIt = false
        words = { awaitCancellation() }
        listen()
        test.runCurrent()
        assertEquals(listOf<Ear.Heard>(Ear.Heard.Working), got)
        ear.cancel()
        test.runCurrent()
        assertEquals(1, got.size)
    }

    @Test
    fun wordsThatNeverComeEndTheTake() {
        phone.hasIt = false
        words = { awaitCancellation() }
        listen()
        test.advanceTimeBy(Ear.WORDS_MS + 1)
        test.runCurrent()
        assertEquals(listOf(Ear.Heard.Working, Ear.Heard.Failed(offline = false)), got)
    }

    @Test
    fun noNetworkIsSaidAsSuch() {
        phone.hasIt = false
        words = { throw AskFailure(AskFailure.Kind.Network, "down", IOException()) }
        listen()
        test.runCurrent()
        assertEquals(Ear.Heard.Failed(offline = true), got.last())
    }

    @Test
    fun withThePackHereTheTakeIsMadeIntoWordsOnThePhoneAndNothingIsSent() {
        phone.hasIt = false
        local.here = true
        var sent = 0
        words = { sent++; "送出去的" }
        var asked = 0
        agreed = { asked++; true }
        listen()
        test.runCurrent()
        assertEquals(listOf(Ear.Heard.Working, Ear.Heard.Final("念佛")), got)
        assertEquals(1, local.takes)
        assertEquals(0, sent)
        // The question is about a recording leaving the phone, and this one did not.
        assertEquals(0, asked)
    }

    @Test
    fun aPackThatCannotReadTheTakeEndsItRatherThanSendingWhatWasNotAgreedTo() {
        phone.hasIt = false
        local.here = true
        local.said = null
        var sent = 0
        words = { sent++; "送出去的" }
        listen()
        test.runCurrent()
        assertEquals(Ear.Heard.Failed(offline = false), got.last())
        assertEquals(0, sent)
    }

    @Test
    fun thePhonesOwnRecognizerStillComesBeforeThePack() {
        local.here = true
        listen()
        phone.heard!!(Listener.Heard.Final("手機聽到的"))
        test.runCurrent()
        assertEquals(listOf<Ear.Heard>(Ear.Heard.Final("手機聽到的")), got)
        assertEquals(0, local.takes)
        assertEquals(0, recordings)
    }
}
