package org.foyue.lotus.feature.listen

import org.junit.Assert.assertEquals
import org.junit.Test

class ListenCacheTest {
    private val mb = 1_048_576L

    @Test
    fun aTenthOfWhatIsFreeWithinBounds() {
        assertEquals(300 * mb, listenCacheBytes(64_000 * mb))
        assertEquals(200 * mb, listenCacheBytes(2_000 * mb))
        assertEquals(32 * mb, listenCacheBytes(100 * mb))
        assertEquals(32 * mb, listenCacheBytes(0))
    }

    @Test
    fun onlyWhatIsNotKeptIsStillToCome() {
        assertEquals(30 * mb, stillToCome(30 * mb, 0))
        assertEquals(10 * mb, stillToCome(30 * mb, 20 * mb))
        assertEquals(0, stillToCome(30 * mb, 30 * mb))
        assertEquals(0, stillToCome(30 * mb, 31 * mb))
    }

    @Test
    fun anUnknownSizeSaysNothingOfWhatIsLeft() {
        assertEquals(0, stillToCome(0, 5 * mb))
    }
}
