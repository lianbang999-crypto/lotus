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
}
