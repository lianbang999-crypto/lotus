package org.foyue.lotus.feature.shop

import org.foyue.lotus.assistant.parseShop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GoodsTest {
    @Test
    fun theLotusStandsAtTheServicesPriceOnceListedAndWhatIsHadStaysInSight() {
        assertTrue(goodsOf(null, lotusOwned = false).isEmpty())
        val shop = parseShop("""{"open":true,"products":[],"items":[{"id":"lotus","price":450},{"id":"later","price":9}]}""")
        assertEquals(listOf(Triple(LOTUS, 450, false)), goodsOf(shop, false).map { Triple(it.id, it.price, it.owned) })
        // Had, it is shown though the shop could not be read.
        assertEquals(listOf(Triple(LOTUS, null, true)), goodsOf(null, true).map { Triple(it.id, it.price, it.owned) })
    }

    @Test
    fun thePondsGoodsAreAlwaysInSightToBeTriedAndPricedOnlyByTheService() {
        val none = pondGoodsOf(null, emptySet())
        assertEquals(org.foyue.lotus.feature.pond.PondGoods.ALL, none.map { it.id })
        assertTrue(none.all { it.price == null && !it.owned })
        val shop = parseShop("""{"open":true,"products":[],"items":[{"id":"fish_koi","price":300},{"id":"place_jewel","price":300}]}""")
        val listed = pondGoodsOf(shop, setOf("fish_stream")).associateBy { it.id }
        assertEquals(300, listed.getValue("fish_koi").price)
        assertTrue(listed.getValue("fish_stream").owned)
        assertEquals(null, listed.getValue("fish_gold").price)
        // A place is never sold, whatever an older service lists: places open as fish are let go.
        assertTrue("place_jewel" !in listed)
    }
}
