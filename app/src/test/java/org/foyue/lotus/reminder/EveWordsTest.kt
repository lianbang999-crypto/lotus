package org.foyue.lotus.reminder

import java.io.File
import java.time.LocalDate
import org.foyue.lotus.core.FastDays
import org.foyue.lotus.core.HolyDays
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EveWordsTest {
    private val year = (0L until 730L).map { LocalDate.of(2026, 1, 1).plusDays(it) }
    private fun holy(prefix: String) = year.first { HolyDays.on(it)?.name?.startsWith(prefix) == true }

    @Test
    fun theListIsReadLineByLine() {
        val refs = parseEveList("# a comment\n\n齋|q600-402|0|念佛之人，当吃长素。|吃素, 素食\nnot a line\n觀世音|q600-305|x|须知\n聖|jx-091|0| \n地藏|da-qa-007|2|如果\n")
        assertEquals(
            listOf(EveRef("齋", "q600-402", 0, "念佛之人，当吃长素。", listOf("吃素", "素食")), EveRef("地藏", "da-qa-007", 2, "如果")),
            refs,
        )
    }

    @Test
    fun aHolyDayReadsItsOwnFirstThenTheFastDaysThenAnyHolyDays() {
        val kinds = setOf(EVE_FAST, EVE_HOLY, "觀世音", "地藏", "阿彌陀佛")
        assertEquals(listOf("觀世音", EVE_HOLY), eveKinds(holy("觀世音菩薩成道"), FastDays.Ten, kinds))
        // 地藏菩薩聖誕 is on the 30th (or the 29th of a short month), a fast day as well.
        assertEquals(listOf("地藏", EVE_FAST, EVE_HOLY), eveKinds(holy("地藏"), FastDays.Ten, kinds))
        assertEquals(listOf(EVE_HOLY), eveKinds(holy("文殊"), FastDays.Six, kinds))
        val fastOnly = year.first { HolyDays.isFastDay(it, FastDays.Six) && HolyDays.on(it) == null }
        assertEquals(listOf(EVE_FAST), eveKinds(fastOnly, FastDays.Six, kinds))
        val plain = year.first { !HolyDays.isFastDay(it, FastDays.Ten) && HolyDays.on(it) == null }
        assertEquals(emptyList<String>(), eveKinds(plain, FastDays.Ten, kinds))
    }

    /** Reads [evenings] evenings of [kind] from [refs], keeping the cycle as the app does. */
    private fun evenings(refs: List<EveRef>, kind: String, evenings: Int, likes: (EveRef) -> Boolean = { false }): List<Int> {
        var read = emptySet<String>()
        return (0 until evenings).map {
            val pick = pickEve(refs, listOf(kind), { read }, { true }, likes)!!
            assertEquals(kind, pick.kind)
            read = pick.read
            pick.ref.paragraph
        }
    }

    @Test
    fun eachLineComesOnceBeforeAnyComesAgain() {
        val refs = (0 until 5).map { EveRef(EVE_FAST, "a", it, "w$it") }
        assertEquals(listOf(0, 1, 2, 3, 4, 0, 1, 2, 3, 4), evenings(refs, EVE_FAST, 10))
    }

    @Test
    fun whatSpeaksToTheUserComesFirstInEachCycleAndNoneIsLeftOut() {
        val refs = (0 until 5).map { EveRef(EVE_FAST, "a", it, "w$it", if (it == 3) listOf("地藏") else if (it == 1) listOf("吃素") else emptyList()) }
        val kept = "念地藏经\n我在学吃素"
        assertEquals(listOf(1, 3, 0, 2, 4, 1, 3, 0, 2, 4), evenings(refs, EVE_FAST, 10) { speaksTo(it, kept) })
        assertTrue(speaksTo(refs[3], kept))
        assertTrue(!speaksTo(refs[0], kept))
    }

    @Test
    fun aLineNotOnThePhoneGivesWayToTheNextAndThenToTheNextKind() {
        val refs = listOf(EveRef("地藏", "gone", 0, "x"), EveRef("地藏", "here", 1, "y"), EveRef(EVE_FAST, "fast", 0, "z"))
        val here = pickEve(refs, listOf("地藏", EVE_FAST), { emptySet() }, { it.articleId != "gone" })!!
        assertEquals("here", here.ref.articleId)
        val fallback = pickEve(refs, listOf("地藏", EVE_FAST), { emptySet() }, { it.articleId == "fast" })!!
        assertEquals(EVE_FAST, fallback.kind)
        assertNull(pickEve(refs, listOf("地藏", EVE_FAST), { emptySet() }, { false }))
        assertNull(pickEve(refs, emptyList(), { emptySet() }, { true }))
    }

    @Test
    fun aLineTakenOutOfTheListLeavesTheCycleAsItWas() {
        val refs = (0 until 3).map { EveRef(EVE_FAST, "a", it, "w$it") }
        val read = setOf(refs[0].key, "gone#9#1")
        val pick = pickEve(refs, listOf(EVE_FAST), { read }, { true })!!
        assertEquals(1, pick.ref.paragraph)
        assertEquals(setOf(refs[0].key, refs[1].key), pick.read)
    }

    @Test
    fun theAppsListNamesOnlyDaysThereAre() {
        val refs = parseEveList(File("src/main/assets/daily/eve.txt").readText())
        assertTrue("several lines for the fast days", refs.count { it.kind == EVE_FAST } >= 10)
        assertTrue("lines for any holy day", refs.any { it.kind == EVE_HOLY })
        val names = year.mapNotNull { HolyDays.on(it)?.name }.toSet()
        for (kind in refs.map { it.kind }.toSet() - setOf(EVE_FAST, EVE_HOLY)) {
            assertTrue("$kind begins a holy day's name", names.any { it.startsWith(kind) })
        }
        assertEquals("no line twice in a kind", refs.size, refs.map { Triple(it.kind, it.articleId, it.words) }.toSet().size)
        assertTrue("a line reads in a notification", refs.all { it.words.length <= 90 })
        assertTrue("lines say what they speak to", refs.count { it.about.isNotEmpty() } >= 15)
    }
}
