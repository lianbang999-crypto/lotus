package org.foyue.lotus.feature.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.foyue.lotus.AppContainer
import org.foyue.lotus.assistant.AssistantEngine.Companion.calls
import org.foyue.lotus.assistant.Outcome
import org.foyue.lotus.assistant.Preview
import org.foyue.lotus.assistant.RecordTools
import org.foyue.lotus.data.AboutMe
import org.foyue.lotus.data.ChatMessage
import org.foyue.lotus.data.Memory
import org.foyue.lotus.data.MemoryChange

/**
 * One thing 蓮寶 did for the user lately, in any conversation: a record written by a card the user confirmed, or a
 * change to 關於我 it made itself. [undo] is offered only where taking it back cannot undo the user's own words.
 */
data class DoneRow(
    val key: String,
    val at: Long,
    /** A record's card; null for a change to 關於我. */
    val preview: Preview? = null,
    val change: MemoryChange? = null,
    /** The record a confirmed card made, when it is still as that card left it. */
    val made: String? = null,
    val canUndo: Boolean = false,
    /** Taken back here a moment ago: it stays, saying so, until the page closes. */
    val undone: Boolean = false,
)

private val json = Json { ignoreUnknownKeys = true }

/**
 * What 蓮寶's cards came to across every conversation since [since]: the confirmed writes to the journal, newest first.
 * 記住 and 忘了 are left out, as 關於我's own log tells them; so are cards that send words out (a web search).
 */
internal fun confirmedWrites(messages: List<ChatMessage>, since: Long): List<DoneRow> {
    val outcomes = messages.filter { it.toolCallId != null }.associateBy { it.toolCallId!! }
    return messages.filter { it.toolCallId == null }.flatMap { m ->
        m.calls().mapNotNull { s ->
            val p = s.preview ?: return@mapNotNull null
            if (p.action == Preview.Action.Send || s.call.name == RecordTools.REMEMBER || s.call.name == RecordTools.FORGET) return@mapNotNull null
            val outcome = outcomes[s.call.id] ?: return@mapNotNull null
            if (outcome.createdAt < since || Outcome.statusOf(outcome.text) != Outcome.DONE) return@mapNotNull null
            val made = if (p.action == Preview.Action.Create) {
                runCatching { (json.parseToJsonElement(outcome.text) as? JsonObject)?.get("id")?.jsonPrimitive?.content }.getOrNull()
            } else {
                null
            }
            DoneRow(key = "call:${s.call.id}", at = outcome.createdAt, preview = p, made = made)
        }
    }.sortedByDescending { it.at }
}

/** 蓮寶's own changes to 關於我, each offered back while it is still the last word on its memory. */
internal fun memoryRows(changes: List<MemoryChange>, memories: List<Memory>): List<DoneRow> =
    changes.map { DoneRow(key = "memory:${it.id}", at = it.at, change = it, canUndo = it.stillStands(memories)) }

/** What 蓮寶's page shows besides the cards waiting: 關於我 and what it did lately. */
@OptIn(ExperimentalCoroutinesApi::class)
class LotusDoneModel(private val c: AppContainer) : ViewModel() {
    private val undone = MutableStateFlow<Map<String, DoneRow>>(emptyMap())
    private val looked = MutableStateFlow(0)

    val memories: StateFlow<List<Memory>> = c.aboutMe.all().stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val recent: StateFlow<List<DoneRow>> = combine(
        // A week back from when the page opened, a little more than [AboutMe.RECENT_MS] reaches back while it stays open.
        c.database.chat().cardMessagesSince(c.time.now().toInstant().toEpochMilli() - AboutMe.RECENT_MS),
        c.aboutMe.recentByAssistant(SHOWN),
        c.aboutMe.all(),
        looked,
    ) { messages, changes, memories, _ -> Triple(messages, changes, memories) }
        .mapLatest { (messages, changes, memories) ->
            val since = c.time.now().toInstant().toEpochMilli() - AboutMe.RECENT_MS
            val records = c.database.records()
            val writes = confirmedWrites(messages, since).take(SHOWN).map { row ->
                // A record a card made is taken back only while it stands as the card left it: once the user has
                // changed it in the journal, or it is gone, it is theirs.
                val r = row.made?.let { records.get(it) }
                row.copy(canUndo = r != null && r.updatedAt <= row.at + SAME_WRITE_MS)
            }
            (writes + memoryRows(changes, memories)).sortedByDescending { it.at }.take(SHOWN)
        }
        .combine(undone) { rows, gone ->
            val kept = rows.filter { it.key !in gone }
            (kept + gone.values).sortedByDescending { it.at }.take(SHOWN)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun undo(row: DoneRow) {
        if (!row.canUndo || row.undone) return
        viewModelScope.launch {
            val change = row.change
            val made = row.made
            when {
                change != null -> c.aboutMe.undo(change)
                made != null -> {
                    val r = c.database.records().get(made) ?: return@launch
                    if (r.updatedAt > row.at + SAME_WRITE_MS) return@launch
                    c.agenda.delete(r)
                }
                else -> return@launch
            }
            undone.update { it + (row.key to row.copy(canUndo = false, undone = true)) }
            looked.update { it + 1 }
        }
    }

    private companion object {
        const val SHOWN = 10

        /** A record whose last change came this soon after its card's outcome is still the card's own writing. */
        const val SAME_WRITE_MS = 5_000L
    }
}
