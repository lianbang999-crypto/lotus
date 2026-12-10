package org.foyue.lotus.ui.nav

import org.foyue.lotus.core.UsageLog

/**
 * What a page is counted as when it opens (docs/INSIGHT.md): its kind, and for a book, a series or an agent which one,
 * since those say what is read, heard and asked of. Never what is on the page: no record, day or words.
 */
fun Route.usageKeys(): List<String> {
    val page = when (this) {
        Route.Home -> "home"
        Route.Shelf -> "shelf"
        is Route.Book -> "book"
        Route.Search -> "search"
        Route.Nianfo -> "practice"
        is Route.Counter -> "counter"
        is Route.PracticeRecords -> "practice_records"
        Route.Journal -> "journal"
        is Route.JournalDay -> "journal_day"
        is Route.JournalItem -> "journal_item"
        is Route.Reflection -> "ledger"
        is Route.Diary -> if (note) "note" else "diary"
        Route.Library -> "library"
        Route.Categories -> "categories"
        Route.JournalSearch -> "journal_search"
        Route.JournalTodos -> "todos"
        Route.Listen -> "listen"
        is Route.ListenSeries -> "listen_series"
        Route.ListenPlayer -> "listen_player"
        is Route.Reader -> if (recite) "recite" else "reader"
        is Route.Chat -> "chat"
        is Route.Settings -> if (feedback) "feedback" else "settings"
        is Route.Shop -> "shop"
        is Route.Pond -> "pond"
        is Route.PondMarket -> "pond_market"
        is Route.PondMap -> "pond_map"
        is Route.AboutMe -> "about_me"
    }
    val which = when (this) {
        is Route.Book -> UsageLog.keyOf("book", bookId)
        is Route.Reader -> UsageLog.keyOf("article", articleId)
        is Route.ListenSeries -> UsageLog.keyOf("series", seriesId)
        is Route.Chat -> UsageLog.keyOf("agent", agent.id)
        else -> null
    }
    return listOfNotNull("open:$page", which)
}
