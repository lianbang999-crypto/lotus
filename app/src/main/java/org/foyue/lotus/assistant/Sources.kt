package org.foyue.lotus.assistant

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/**
 * The sources of one turn, numbered on through its tool calls.
 *
 * Every tool numbers what it found from 1, so a question answered from the books and then from the
 * web gave the model two [1]s and the chat showed one of them: a mark led to the wrong source. The
 * outcome is renumbered before the model ever sees it, so the number 蓮寶 writes is the number the
 * chat opens — in the sources it returns and in the words of the answer it relays.
 */
object TurnSources {
    /** How many sources an outcome carries. */
    fun count(outcome: String): Int = sources(parse(outcome)).size

    /** [outcome] with its sources, and the marks in its own words, numbered on from [from]. */
    fun renumber(outcome: String, from: Int): String {
        if (from <= 0) return outcome
        val o = parse(outcome) ?: return outcome
        val sources = sources(o)
        if (sources.isEmpty()) return outcome
        val moved = sources.map { s ->
            val n = s["n"]?.jsonPrimitive?.intOrNull ?: return@map s
            JsonObject(s + ("n" to JsonPrimitive(n + from)))
        }
        val known = sources.mapNotNull { it["n"]?.jsonPrimitive?.intOrNull }.toSet()
        val out = o.mapValues { (key, v) ->
            when {
                key == "sources" -> JsonArray(moved)
                // Only the words of a relayed answer carry marks of ours. A page's own text is left
                // untouched: a [1] standing in what someone else wrote is not a citation mark.
                key in PROSE && v is JsonPrimitive && v.isString -> JsonPrimitive(shift(v.content, known, from))
                else -> v
            }
        }
        return JsonObject(out).toString()
    }

    /** The citation marks of [text] that name a source of this outcome, moved on by [from]. */
    private fun shift(text: String, known: Set<Int>, from: Int): String =
        MARK.replace(text) { m ->
            val n = m.groupValues[1].toIntOrNull()
            if (n != null && n in known) "[${n + from}]" else m.value
        }

    private val MARK = Regex("\\[(\\d{1,2})]")

    /** The fields that hold an agent's own words, where a [n] is a mark it wrote. */
    private val PROSE = setOf("answer")

    private fun parse(outcome: String): JsonObject? =
        runCatching { Json.parseToJsonElement(outcome) as? JsonObject }.getOrNull()

    private fun sources(o: JsonObject?): List<JsonObject> =
        (o?.get("sources") as? JsonArray).orEmpty().mapNotNull { it as? JsonObject }
}
