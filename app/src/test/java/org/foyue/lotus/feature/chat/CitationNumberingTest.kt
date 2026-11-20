package org.foyue.lotus.feature.chat

import org.foyue.lotus.ask.Citation
import org.foyue.lotus.ask.original
import org.junit.Assert.assertEquals
import org.junit.Test

class CitationNumberingTest {
    private fun cite(n: Int) = Citation(n, "t$n", "印光大師文鈔", "")

    @Test
    fun sourcesNumberedByTheToolsAreTakenAsTheyStand() {
        assertEquals(listOf(3, 4), numbered(listOf(cite(3), cite(4)), listOf(cite(1), cite(2))).map { it.n })
    }

    @Test
    fun twoSourcesSharingOneNumberAreMovedPastWhatIsThere() {
        // A conversation from before the tools numbered on through a turn: a mark would point at either.
        assertEquals(listOf(3, 4), numbered(listOf(cite(1), cite(2)), listOf(cite(1), cite(2))).map { it.n })
        assertEquals(listOf(1), numbered(listOf(cite(1)), emptyList()).map { it.n })
    }

    @Test
    fun aCitationKeepsThe文言AndLeavesThe白話ToTheReader() {
        assertEquals("念佛之人，當孝養父母。", original("念佛之人，當孝養父母。（白话）念佛的人，應當孝養父母。"))
        assertEquals("敦倫盡分", original("敦倫盡分"))
        // A passage that stands in the 白話 column alone is still worth showing.
        assertEquals("念佛的人，應當孝養父母。", original("（白话）念佛的人，應當孝養父母。"))
    }
}

/** Where a turn's sources are shown, and how a citation is looked up in the books on the phone. */
class TurnEndTest {
    private fun said(id: String, text: String, fromUser: Boolean = false) = MessageUi(
        id = id,
        fromUser = fromUser,
        text = text,
        quote = null,
        citations = emptyList(),
        status = org.foyue.lotus.data.MessageStatus.Done,
        failure = null,
        failureText = null,
        faithful = null,
    )

    @Test
    fun theAnswerThatEndsTheTurnCarriesItsSources() {
        val list = turnEnds(
            listOf(
                said("u1", "念佛要怎麼起信", fromUser = true),
                said("a1", "我查一下"),
                said("a2", "依《文鈔》……"),
                said("u2", "那願呢", fromUser = true),
                // A final answer that also proposes a card still ends its turn.
                said("a3", "依《文鈔》……要我記下來嗎"),
            ),
        )
        assertEquals(listOf(false, false, true, false, true), list.map { it.turnEnd })
    }

    @Test
    fun anAnswerStillBeingWrittenEndsTheTurnMeanwhile() {
        val list = turnEnds(listOf(said("u1", "問", fromUser = true), said("a1", "依《文")))
        assertEquals(listOf(false, true), list.map { it.turnEnd })
        // Nothing said yet: no answer ends the turn.
        assertEquals(listOf(false, false), turnEnds(listOf(said("u1", "問", fromUser = true), said("a1", ""))).map { it.turnEnd })
    }

    @Test
    fun aCitationIsLookedUpByItsPassageThenByTheBooksOwnId() {
        val onPhone = Citation(1, "復高邵麟書", "印光大師文鈔", "", articleId = "a1", paragraph = 3, ref = "wc-7")
        assertEquals("a1#3", onPhone.key)
        // A book not downloaded yet: found again by the id its service uses, once it is.
        assertEquals("ref:wc-7", Citation(2, "復某居士書", "印光大師文鈔", "", ref = "wc-7").key)
        // A web page is not looked for in the books at all.
        assertEquals(null, Citation(3, "東林寺", "donglin.org", "", url = "https://donglin.org/a").key)
        assertEquals(null, Citation(4, "沒有線索", "印光大師文鈔", "").key)
    }
}
