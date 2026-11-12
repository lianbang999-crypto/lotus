package org.foyue.lotus.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShopTest {
    @Test
    fun theShopIsReadAsTheServiceSaysAndNothingMalformedIsGuessed() {
        val s = parseShop("""{"open":true,"products":[{"id":"credits-500","credits":500,"amount":1000,"currency":"cny"},{"id":"x","credits":0,"amount":5},{"credits":9}],"items":[{"id":"lotus","price":450},{"id":"bad"}]}""")
        assertTrue(s.open)
        assertEquals(listOf(ShopItem("lotus", 450)), s.items)
        assertEquals(listOf("credits-500"), s.packs.map { it.id })
        assertEquals("¥10", s.packs[0].price)
        assertEquals("¥12.5", Pack("p", 1, 1250, "cny").price)
    }

    @Test
    fun aSmallPackSaysItIsPaidByWeChatPayAlone() {
        val s = parseShop("""{"open":true,"products":[{"id":"credits-300","credits":300,"amount":600,"currency":"cny","methods":["wechat"]},{"id":"credits-1500","credits":1500,"amount":3000,"currency":"cny"}]}""")
        assertEquals(listOf(true, false), s.packs.map { it.wechatOnly })
        assertEquals("¥6", s.packs[0].price)
    }

    @Test
    fun aShopWithNothingToSellOrNotSetUpIsClosed() {
        assertFalse(parseShop("""{"open":true,"products":[]}""").open)
        assertFalse(parseShop("""{"open":false,"products":[{"id":"a","credits":5,"amount":100,"currency":"cny"}]}""").open)
        assertFalse(parseShop("not json").open)
    }
}

class CreditLinesTest {
    private val zone = java.time.ZoneId.of("Asia/Taipei")
    private fun at(day: Int, hour: Int) = java.time.ZonedDateTime.of(2026, 11, day, hour, 0, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun aDayOfQuestionsIsOneLineAndEverythingElseStandsAlone() {
        val lines = creditLines(
            listOf(
                CreditLine(at(7, 9), -3, "question"),
                CreditLine(at(7, 10), -2, "scripture"),
                CreditLine(at(7, 11), 3, "refund"),
                CreditLine(at(7, 12), 500, "purchase"),
                CreditLine(at(7, 13), -3, "question"),
                CreditLine(at(6, 20), -3, "question"),
                CreditLine(at(6, 21), -450, "unlock"),
            ),
            zone,
        )
        assertEquals(listOf("asking" to -3, "purchase" to 500, "asking" to -2, "unlock" to -450, "asking" to -3), lines.map { it.kind to it.delta })
    }

    @Test
    fun aDayWhoseQuestionsWereAllPaidBackShowsNothing() {
        assertEquals(emptyList<CreditLine>(), creditLines(listOf(CreditLine(at(7, 9), -3, "question"), CreditLine(at(7, 9), 3, "refund")), zone))
    }
}

class LotusOwnedTest {
    @Test
    fun theLotusShowsOnlyWhereItIsOwned() {
        val s = org.foyue.lotus.data.CounterSettings(mode = org.foyue.lotus.data.CounterMode.Lotus)
        assertEquals(org.foyue.lotus.data.CounterMode.Mala, s.shownMode)
        assertEquals(org.foyue.lotus.data.CounterMode.Lotus, s.copy(lotusOwned = true).shownMode)
        assertEquals(org.foyue.lotus.data.CounterMode.Fish, s.copy(mode = org.foyue.lotus.data.CounterMode.Fish).shownMode)
    }
}
