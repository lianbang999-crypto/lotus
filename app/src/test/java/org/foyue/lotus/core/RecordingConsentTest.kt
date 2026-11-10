package org.foyue.lotus.core

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class RecordingConsentTest {
    private val agreed = MutableStateFlow(false)
    private val consent = RecordingConsent(agreed) { agreed.value = true }

    @Test
    fun aYesIsAskedOnceAndKept() = runTest {
        val a = async { consent.allowed() }
        runCurrent()
        assertNotNull(consent.asking.value)
        consent.answer(true)
        assertTrue(a.await())
        assertNull(consent.asking.value)
        assertTrue(consent.allowed())
        assertNull(consent.asking.value)
    }

    @Test
    fun aNoEndsThatTakeOnlyAndIsNotKept() = runTest {
        val a = async { consent.allowed() }
        runCurrent()
        consent.answer(false)
        assertFalse(a.await())
        assertEquals(false, agreed.value)
        val again = async { consent.allowed() }
        runCurrent()
        assertNotNull(consent.asking.value)
        again.cancel()
    }

    @Test
    fun aTakeGivenUpTakesTheQuestionWithIt() = runTest {
        val a = async { consent.allowed() }
        runCurrent()
        a.cancel()
        runCurrent()
        assertNull(consent.asking.value)
    }
}
