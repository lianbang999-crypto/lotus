package org.foyue.lotus.feature.home

import org.foyue.lotus.data.DefaultCategories
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.data.Repeat

/** The 修行 category the app seeds; a daily to-do filed under it is a 定課. */
val PRACTICE_CATEGORY: String = DefaultCategories.all.first { it.name == "修行" }.id

/**
 * Whether [r] is one of the user's 定課 (daily practice): a to-do that repeats every day,
 * filed under 修行. Made in the editor or proposed by 蓮寶 and confirmed; nothing else is
 * needed, so reminders, done marks and the journal all work for it as they do for any to-do.
 * Today's is done or not; nothing counts the days in a row.
 */
fun isPractice(r: Record): Boolean =
    r.kind == RecordType.Todo && r.repeat == Repeat.Daily && r.category == PRACTICE_CATEGORY
