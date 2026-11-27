package org.foyue.lotus.feature.shop

import org.foyue.lotus.assistant.parseShop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OffersTest {
    private val site = parseShop(
        """{"open":true,"products":[{"id":"credits-300","credits":300,"amount":600,"currency":"cny","methods":["wechat"]},{"id":"credits-1500","credits":1500,"amount":3000,"currency":"cny"}]}""",
    )
    private val play = parseShop(
        """{"open":true,"buyer":"b0","products":[{"id":"credits-300","credits":300,"amount":600,"currency":"cny","play":"credits_300"},{"id":"credits-1500","credits":1500,"amount":3000,"currency":"cny","play":"credits_1500"},{"id":"credits-5000","credits":5000,"amount":10000,"currency":"cny"}]}""",
    )

    @Test
    fun theSitesBuildShowsEveryPackAtTheServicesPrice() {
        assertEquals(listOf("credits-300" to "¥6", "credits-1500" to "¥30"), offersOf(site, null).map { it.pack.id to it.price })
    }

    @Test
    fun googlePlaysBuildShowsOnlyWhatPlaySellsAtPlaysOwnPrice() {
        val prices = mapOf("credits_1500" to "NT$140", "credits_300" to "NT$28", "credits_9" to "NT$1")
        assertEquals(listOf("credits-300" to "NT$28", "credits-1500" to "NT$140"), offersOf(play, prices).map { it.pack.id to it.price })
        // Before Play answers, or where it sells none of them: nothing to buy, never the service's ¥ price instead.
        assertTrue(offersOf(play, emptyMap()).isEmpty())
        assertTrue(offersOf(site, prices).isEmpty())
        assertTrue(offersOf(null, prices).isEmpty())
    }
}
