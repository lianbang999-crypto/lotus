package org.foyue.lotus.assistant

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.time.LocalDate

/**
 * A door to one of the app's own pages, as an `open_page` call leaves it under the answer
 * (`RecordTools.OPEN`): the user taps it, or does not. 蓮寶 never moves the page itself — the
 * user is reading the answer, and taking the screen from them would be taking it.
 *
 * Which pages there are is a short closed list, and every door's words are written on the phone
 * from [Page], never by the model, so a door always says where it really goes.
 */
data class OpenPage(val page: Page, val date: LocalDate? = null) {
    enum class Page(val key: String) {
        /** The journal on a day, its drawer open. */
        JournalDay("journal_day"),
        Todos("todos"),
        Counter("counter"),
        PracticeRecords("practice_records"),

        /** 下載經書, where a book that is not on the phone is fetched. */
        Library("library"),
        AboutMe("about_me"),

        /** 聽, where the user picks a series for themselves (v7; before it was words only). */
        Listen("listen"),
    }

    companion object {
        val KEYS = Page.entries.map { it.key }

        /** The door an `open_page` call asks for; null when it names none that there is. */
        fun of(arguments: String): OpenPage? {
            val o = runCatching { Json.parseToJsonElement(arguments) as? JsonObject }.getOrNull() ?: return null
            fun str(k: String) = (o[k] as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf { it.isNotEmpty() }
            val page = Page.entries.firstOrNull { it.key == str("page") } ?: return null
            // A day belongs to the journal alone; anywhere else it says nothing, and a day
            // that is not a day is no reason to shut the door on today.
            val date = str("date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            return OpenPage(page, date.takeIf { page == Page.JournalDay })
        }
    }
}
