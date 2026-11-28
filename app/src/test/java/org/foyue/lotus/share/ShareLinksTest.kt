package org.foyue.lotus.share

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShareLinksTest {
    @Test
    fun eachKindIsOneShortLink() {
        assertEquals("https://lotus.foyue.org/s?a=jy-006&p=3", ShareLinks.of(Shared.Passage("jy-006", 3)))
        assertEquals("https://lotus.foyue.org/s?a=jy-006", ShareLinks.of(Shared.Passage("jy-006")))
        assertEquals("https://lotus.foyue.org/s?b=q600", ShareLinks.of(Shared.Book("q600")))
        assertEquals("https://lotus.foyue.org/s?l=wlsjy&r=4", ShareLinks.of(Shared.Series("wlsjy", 4)))
        assertEquals("https://lotus.foyue.org/?from=poster", ShareLinks.of(Shared.App))
    }

    @Test
    fun whatIsMadeIsReadBack() {
        listOf(Shared.Passage("jing-amtj-01", 0), Shared.Passage("da-qa-0412"), Shared.Book("sb1"), Shared.Series("live"), Shared.Series("xyxz", 9))
            .forEach { assertEquals(it, ShareLinks.parse(ShareLinks.of(it))) }
    }

    @Test
    fun theSitesWayIntoTheAppIsReadToo() {
        assertEquals(Shared.Passage("jy-006", 3), ShareLinks.parse("lotus://s?a=jy-006&p=3"))
        assertEquals(Shared.Book("q600"), ShareLinks.parse("lotus://s?b=q600"))
        assertEquals(Shared.Passage("jy-006"), ShareLinks.parse("https://lotus.foyue.org/s/?a=jy-006"))
        assertEquals(Shared.Passage("jy-006"), ShareLinks.parse("http://LOTUS.foyue.org/s.html?a=jy-006&from=wechat"))
    }

    @Test
    fun nothingElseIsTakenForALink() {
        assertNull(ShareLinks.parse(null))
        assertNull(ShareLinks.parse(""))
        assertNull(ShareLinks.parse("lotus://paid"))
        assertNull(ShareLinks.parse("https://lotus.foyue.org/?from=poster"))
        assertNull(ShareLinks.parse("https://lotus.foyue.org.evil.example/s?a=jy-006"))
        assertNull(ShareLinks.parse("https://evil.example/s?a=jy-006"))
        assertNull(ShareLinks.parse("https://lotus.foyue.org/shop?a=jy-006"))
        assertNull(ShareLinks.parse("https://lotus.foyue.org/s?a=../../etc"))
        assertNull(ShareLinks.parse("https://lotus.foyue.org/s?a=%E8%93%AE"))
        assertNull(ShareLinks.parse("https://lotus.foyue.org/s"))
        // A paragraph that is not a number is no paragraph; the article still opens.
        assertEquals(Shared.Passage("jy-006"), ShareLinks.parse("https://lotus.foyue.org/s?a=jy-006&p=x"))
        assertEquals(Shared.Passage("jy-006"), ShareLinks.parse("https://lotus.foyue.org/s?a=jy-006&p=-1"))
    }
}
