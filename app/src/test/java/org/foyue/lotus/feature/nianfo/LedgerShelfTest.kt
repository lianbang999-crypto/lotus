package org.foyue.lotus.feature.nianfo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerShelfTest {
    @Test
    fun aMonthThatFitsIsPouredOutWhole() {
        assertEquals(40 to 12, heapShares(40, 12))
        assertEquals(0 to 3, heapShares(0, 3))
    }

    @Test
    fun aFullerMonthKeepsItsTrueProportion() {
        val (w, b) = heapShares(300, 100)
        assertEquals(66, w + b)
        assertEquals(0.75f, w / 66f, 0.02f)
    }

    @Test
    fun aColourThatIsThereIsNeverLostToRounding() {
        val (w, b) = heapShares(1000, 1)
        assertTrue(b >= 1)
        assertEquals(66, w + b)
        assertEquals(0 to 66, heapShares(0, 500))
    }
}
