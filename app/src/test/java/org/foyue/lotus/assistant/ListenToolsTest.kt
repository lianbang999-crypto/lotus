package org.foyue.lotus.assistant

import org.foyue.lotus.feature.listen.ListenEpisode
import org.foyue.lotus.feature.listen.ListenSeries
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ListenToolsTest {
    private fun series(id: String, title: String, cat: String) = ListenSeries(id, title, cat, 0, "b", listOf(ListenEpisode("第1讲", "$id/1.mp3")))

    private val all = listOf(
        series("amtj", "《佛说阿弥陀经》", "讲经"),
        series("jy", "佛说阿弥陀经要解", "讲经"),
        series("fohao", "东林佛号", "课诵"),
        series("ygds", "印光大师故事", "传记"),
    )

    @Test
    fun aNameFindsItsSeriesInEitherScriptWithTheExactOneFirst() {
        // As the app hands it over: the words as typed and in both scripts.
        val found = matchSeries(all, listOf("佛說阿彌陀經", "佛说阿弥陀经"))
        assertEquals(listOf("amtj", "jy"), found.map { it.id })
        assertEquals(listOf("fohao"), matchSeries(all, listOf("佛號", "佛号")).map { it.id })
        // Book marks and spaces in what was asked do not stand in the way.
        assertEquals("amtj", matchSeries(all, listOf("《佛说阿弥陀经》 ")).first().id)
    }

    @Test
    fun aKindKeepsOnlyItsOwn() {
        assertEquals(listOf("ygds"), matchSeries(all, emptyList(), listOf("传记")).map { it.id })
        assertEquals(listOf("amtj", "jy"), matchSeries(all, listOf("阿弥陀"), listOf("讲经")).map { it.id })
    }

    @Test
    fun nothingAskedIsEverythingAndNothingFoundIsNothing() {
        assertEquals(all, matchSeries(all, emptyList()))
        assertTrue(matchSeries(all, listOf("地藏经")).isEmpty())
    }
}
