package org.foyue.lotus.feature.journal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class DiaryDraftTest {
    @get:Rule
    val dir = TemporaryFolder()

    @Test
    fun aDraftComesBackOnlyToItsOwnPage() {
        val drafts = DiaryDrafts(dir.root.resolve("d.json"))
        val key = DiaryDraft.keyOf(null, "2026-11-11", "diary")
        drafts.write(DiaryDraft(key, "", "今天念佛一千聲\n第二行"))
        assertEquals("今天念佛一千聲\n第二行", drafts.read(key)?.body)
        assertNull(drafts.read(DiaryDraft.keyOf(null, "2026-11-12", "diary")))
        assertNull(drafts.read(DiaryDraft.keyOf("r1", "2026-11-11", "diary")))
    }

    @Test
    fun clearingAnotherPageLeavesTheDraft() {
        val drafts = DiaryDrafts(dir.root.resolve("d.json"))
        drafts.write(DiaryDraft("r1", "t", "words"))
        drafts.clear("r2")
        assertEquals("words", drafts.read("r1")?.body)
        drafts.clear("r1")
        assertNull(drafts.read("r1"))
    }

    @Test
    fun aDraftKeepsTheDayItsTitleWasSetTo() {
        val file = dir.root.resolve("d.json")
        val drafts = DiaryDrafts(file)
        // Opened on 11/30, the title moved to 11/29: the day goes with the words.
        val key = DiaryDraft.keyOf(null, "2026-11-30", "diary")
        drafts.write(DiaryDraft(key, "", "今天念佛一千聲", day = "2026-11-29"))
        assertEquals("2026-11-29", drafts.read(key)?.day)
        // An older draft kept no day, and its page keeps the day it opens on.
        file.writeText("""{"key":"$key","title":"","body":"今天念佛一千聲"}""")
        assertEquals("今天念佛一千聲", drafts.read(key)?.body)
        assertNull(drafts.read(key)?.day)
    }

    @Test
    fun anEmptyOrBrokenFileIsNoDraft() {
        val file = dir.root.resolve("d.json")
        val drafts = DiaryDrafts(file)
        assertNull(drafts.read("r1"))
        file.writeText("{not json")
        assertNull(drafts.read("r1"))
        drafts.write(DiaryDraft("r1", "t", "  "))
        assertNull(drafts.read("r1"))
    }

    @Test
    fun aDraftOfPhotosAloneIsKeptAndAnOlderDraftHasNone() {
        val file = dir.root.resolve("d.json")
        val drafts = DiaryDrafts(file)
        drafts.write(DiaryDraft("r1", "", "", listOf("1762800000000-0a1b2c3d.jpg")))
        assertEquals(listOf("1762800000000-0a1b2c3d.jpg"), drafts.read("r1")?.photos)
        file.writeText("""{"key":"r1","title":"","body":"words"}""")
        assertEquals(emptyList<String>(), drafts.read("r1")?.photos)
    }
}
