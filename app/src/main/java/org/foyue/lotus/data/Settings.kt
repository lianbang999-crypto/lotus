package org.foyue.lotus.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.foyue.lotus.core.FastDays
import java.util.Locale

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore("settings")

enum class ReadingMode { Original, Paired, Translation }

/** Where a series was left: which recording, and how far in. */
@Serializable
data class ListenPlace(val key: String, val at: Long = 0)

/**
 * What 聽 remembers. Places, and which recordings were heard to their end (a pale mark on each, by series):
 * no totals, no time listened, nothing counted.
 */
@Serializable
data class ListenMemory(
    val last: String? = null,
    val speed: Float = 1f,
    val places: Map<String, ListenPlace> = emptyMap(),
    val heard: Map<String, Set<String>> = emptyMap(),
) {
    fun heard(series: String, key: String): Boolean = heard[series]?.contains(key) == true

    fun write(): String = listenJson.encodeToString(serializer(), this)

    companion object {
        /** A copy that cannot be read is no memory, not a fault: the next place starts it again. */
        fun read(text: String): ListenMemory = runCatching { listenJson.decodeFromString(serializer(), text) }.getOrDefault(ListenMemory())
    }
}

private val listenJson = Json { ignoreUnknownKeys = true }

/** How scripture is lettered on screen. [Source] shows each text in the script it was published in. */
enum class ScriptMode {
    Source,
    Traditional,
    Simplified;

    companion object {
        /** Until the user chooses, what the interface is in: simplified on a mainland-style phone, traditional on all others. */
        fun defaultFor(locale: Locale): ScriptMode = when {
            // A phone in another language gets the Traditional interface, the default strings, so the scripture matches it.
            locale.language != "zh" -> Traditional
            locale.script == "Hant" || locale.country in setOf("TW", "HK", "MO") -> Traditional
            else -> Simplified
        }
    }
}

/** How much 蓮寶 says in an answer. */
enum class AnswerLength { Short, Usual, Long }

/** 說話方式: how long 蓮寶's answers are, and whether they come as points. Its identity never changes. */
data class SpeakingStyle(val length: AnswerLength = AnswerLength.Usual, val points: Boolean = false)

/**
 * The reading page's ground: the app's white, a warm paper tone for long reading, or night, which
 * is dark whatever the phone's own theme says, as reading at night is the reader's own choice.
 */
enum class ReaderPaper { White, Paper, Night }

/** The page's side margin: narrow for a small phone or large type, wide for a calm page. */
enum class ReaderMargin(val dp: Int) { Narrow(16), Usual(26), Wide(40) }

/** The letters the text is set in: the phone's 宋體, its 黑體, or a 楷體 where the phone has one. */
enum class ReaderFont { Song, Sans, Kai }

/** The ink: the page's own black, a softer grey, or a warm brown, as an old block print. */
enum class ReaderInk { Ink, Soft, Sepia }

data class ReaderSettings(
    val fontSize: Int = 19,
    val lineSpacing: Float = 1.75f,
    val mode: ReadingMode = ReadingMode.Paired,
    val paper: ReaderPaper = ReaderPaper.White,
    val margin: ReaderMargin = ReaderMargin.Usual,
    val font: ReaderFont = ReaderFont.Song,
    val ink: ReaderInk = ReaderInk.Ink,
    /** 讀誦's own size, kept apart so reciting large does not make every page large. */
    val reciteSize: Int = 23,
    /** How fast 朗讀 reads, as a share of the voice's own pace. */
    val speakRate: Float = 1f,
) {
    companion object {
        const val MIN_FONT = 15
        const val MAX_FONT = 30
        /** 讀誦 is read at arm's length, so it goes larger than a page read close. */
        const val MAX_RECITE = 40
        const val MIN_RATE = 0.6f
        const val MAX_RATE = 1.6f
    }
}

/**
 * A place the reader asked to keep in a book: an article and the paragraph at the top of the page,
 * with its title and opening words to know it by. Kept in settings, so it goes with a backup and
 * is never a record in the journal.
 */
@Serializable
data class Bookmark(val articleId: String, val paragraph: Int, val title: String, val words: String, val at: Long)

internal val bookmarkJson = Json { ignoreUnknownKeys = true }

/** Bookmarks as kept: a JSON list, the newest first; anything unreadable is taken as none. */
internal fun readBookmarks(text: String?): List<Bookmark> =
    text?.let { runCatching { bookmarkJson.decodeFromString<List<Bookmark>>(it) }.getOrNull() }.orEmpty()

/** [list] with a bookmark at [b]'s place taken away if there was one there, or [b] added first if not. */
fun toggled(list: List<Bookmark>, b: Bookmark): List<Bookmark> =
    if (list.any { it.articleId == b.articleId && it.paragraph == b.paragraph }) list.filterNot { it.articleId == b.articleId && it.paragraph == b.paragraph }
    else listOf(b) + list

/**
 * The 放生池 as kept on the phone. [owned] is what of it was exchanged (`PondGoods`: sets of fish), [place] where its
 * water is (`Place.key`), [fish] what swims in each place (`PondStage.kept`, by `Place.key`), [pail] what waits in
 * the pail (`PondStage.pailKept`), and [day] the day's free pails and handfuls with what was bought (`PondDay`).
 */
data class PondSettings(
    val fish: Map<String, String> = emptyMap(),
    val pail: String = "",
    val day: org.foyue.lotus.feature.pond.PondDay = org.foyue.lotus.feature.pond.PondDay(),
    /** How many places had been seen open on the map: one opened since lifts its mist there once. */
    val seenOpen: Int = 1,
    /** Sets of fish whose one free pail was given, while sets were sold: their looks still come in a pail. */
    val gifted: Set<String> = emptySet(),
    /** Whether the pond has once shown, by itself, that a fish goes from the pail and the jar can be touched. */
    val shown: Boolean = false,
    val sound: Boolean = false,
    /** Which name is sung for the fish while the sound is on (`Chant.key`, never renamed). */
    val chant: String = "amituofo",
    val owned: Set<String> = emptySet(),
    val place: String = "pond",
)

/**
 * What a 功課 is counted in: 聲 for a name recited, 遍 for a sutra or mantra read through, 拜 for prostrations,
 * or a word of the user's own (支香, 部, 卷…; the user, 11-21), kept beside it as `own:<word>` ([ownKey]).
 */
enum class PracticeUnit(val key: String) {
    Sheng("sheng"), Bian("bian"), Bai("bai"), Own("own");

    companion object {
        fun of(key: String?): PracticeUnit =
            if (key?.startsWith(OWN_PREFIX) == true) Own else entries.firstOrNull { it.key == key && it != Own } ?: Sheng

        private const val OWN_PREFIX = "own:"

        /** The longest word a unit of one's own may be, in characters. */
        const val MAX_WORD = 4

        /** The word of a unit of one's own as kept, or null if [key] is not one. */
        fun wordOf(key: String?): String? = key?.takeIf { it.startsWith(OWN_PREFIX) }?.removePrefix(OWN_PREFIX)?.takeIf { it.isNotEmpty() }

        /** A word typed for a unit, made ready to keep: no spaces or marks that would break the store, not too long. */
        fun cleanWord(text: String): String? {
            val cps = text.codePoints().toArray().filter { !Character.isWhitespace(it) && !Character.isISOControl(it) }.take(MAX_WORD)
            return cps.joinToString("") { String(Character.toChars(it)) }.takeIf { it.isNotEmpty() }
        }

        /** How a unit of one's own is kept: its word after `own:`. */
        fun ownKey(word: String): String = OWN_PREFIX + word

        /** A first guess from the name, which the user can change as they add it. */
        fun guess(name: String): PracticeUnit = when {
            Regex("拜|禮").containsMatchIn(name) -> Bai
            Regex("經|经|咒|懺|忏|文|偈|論|论|讚|赞|疏|鈔|钞|品").containsMatchIn(name) -> Bian
            else -> Sheng
        }
    }
}

/** What a name is counted on: a string of beads, a lotus or a wooden fish. Saved under [key], which never changes. */
enum class CounterMode(val key: String) {
    Mala("mala"), Lotus("lotus"), Fish("fish");

    companion object {
        fun of(key: String?): CounterMode = entries.firstOrNull { it.key == key } ?: Mala
    }
}

data class CounterSettings(
    /** The 功課 being counted (a name recited, a sutra, a mantra…), by its [PracticeId]. */
    val practice: String = PracticeId.of(DEFAULT_PHRASE),
    /**
     * The goal from before goals were kept per 功課; it belongs to the one chosen then (see [Settings.settleGoals]).
     * 0 where none was set then, so the 功課 takes its unit's [defaultGoal].
     */
    val dailyGoal: Int = 0,
    val volumeKeys: Boolean = true,
    val haptics: Boolean = true,
    /** How many 聲 a tap counts, for those who tap once a string or ten: [STEPS] are offered, any up to [MAX_STEP] typed. */
    val step: Int = 1,
    /** 一字一下: each word of the name a tap, and one 聲 when the whole name is said (the user, 11-19). Names only. */
    val byWord: Boolean = false,
    /** 功課 the user added, in the order added, by id. */
    val own: List<String> = emptyList(),
    /** Each 功課's name as it is written on the screen, by id; a built-in's own name is kept in code. */
    val names: Map<String, String> = emptyMap(),
    /** Each 功課's unit by id, kept even after one is removed so its past counts still read right. Missing is 聲. */
    val units: Map<String, PracticeUnit> = emptyMap(),
    /** The word of each 功課 counted in a unit of the user's own ([PracticeUnit.Own]), by id. */
    val unitWords: Map<String, String> = emptyMap(),
    /** Each 功課's daily goal by id; 0 is none, missing is its unit's [defaultGoal]. Null until goals were first kept per 功課. */
    val goals: Map<String, Int>? = null,
    /** What every 功課 is counted on, a name, a sutra or a bow alike. */
    val mode: CounterMode = CounterMode.Mala,
    /** A sound to each tap on a picture, off until asked for, as the page may be used in company. */
    val sound: Boolean = false,
    val soundVolume: Float = 0.6f,
    /** Whether the lotus is this phone's: exchanged for credits, or chosen while it was free. */
    val lotusOwned: Boolean = false,
) {
    /** What is on the page: the lotus only where it is owned, as a backup can bring the choice to a phone that has not. */
    val shownMode: CounterMode get() = if (mode == CounterMode.Lotus && !lotusOwned) CounterMode.Mala else mode

    /**
     * What the picker offers, by id: the three every practitioner knows, then the user's own. One
     * chosen from an earlier, longer list (大勢至, 地藏…) stays, as if the user had added it.
     */
    val choices: List<String> get() = (PRACTICES + own + practice).distinct()

    /** A 功課's name as it is shown: what the user wrote, or, for the three, the name held in code. */
    fun nameOf(p: String): String = names[p] ?: PracticeId.knownName(p) ?: p

    /** The name of the 功課 being counted. */
    val name: String get() = nameOf(practice)

    /** What a tap counts on the 功課 chosen: a sutra or a bow is always one. */
    val tapCounts: Int get() = if (unit == PracticeUnit.Sheng && !byWord) step else 1

    /** How many taps make one 聲: one, or with 一字一下 one to each word of the name. */
    val tapsPerCount: Int get() = if (unit == PracticeUnit.Sheng && byWord) wordsOf(name).size.coerceAtLeast(1) else 1

    /** The ones the user may remove: everything but the three. */
    fun isOwn(p: String): Boolean = p !in PRACTICES

    fun unitOf(p: String): PracticeUnit = units[p] ?: PracticeUnit.Sheng

    /** The word of a unit of the user's own for this 功課, null for 聲, 遍 and 拜. */
    fun unitWordOf(p: String): String? = unitWords[p]?.takeIf { unitOf(p) == PracticeUnit.Own }

    /** The goal set for this 功課 by hand: 0 for none, null where none was ever chosen. */
    private fun chosenGoal(p: String): Int? = goals?.get(p) ?: dailyGoal.takeIf { goals == null && p == practice && it > 0 }

    /** The day's goal: what the user chose, else what fits its unit (108 聲 to begin with, as the user asked, 11-19). */
    fun goalOf(p: String): Int = chosenGoal(p) ?: defaultGoal(unitOf(p))

    /** Whether the user gave this 功課 a goal of their own, so that it stands among the 功課 in use. */
    fun goalChosen(p: String): Boolean = (chosenGoal(p) ?: 0) > 0

    val unit: PracticeUnit get() = unitOf(practice)
    val goal: Int get() = goalOf(practice)

    companion object {
        val STEPS = listOf(1, 10)

        /** The words of a name as they are tapped, one each: its characters, without spaces or marks. */
        fun wordsOf(phrase: String): List<String> =
            phrase.codePoints().toArray().filter { Character.isLetterOrDigit(it) }.map { String(Character.toChars(it)) }
        const val MAX_STEP = 9_999

        /** A goal until the user sets one: a string of beads for a name or a bow, one reading of a sutra. */
        fun defaultGoal(unit: PracticeUnit): Int = when (unit) {
            PracticeUnit.Sheng, PracticeUnit.Bai -> 108
            PracticeUnit.Bian -> 1
            // Nothing can be told of a unit of one's own, so it has no goal until one is chosen.
            PracticeUnit.Own -> 0
        }
        const val DEFAULT_PHRASE = "南無阿彌陀佛"
        val PHRASES = listOf("阿彌陀佛", "南無阿彌陀佛", "南無觀世音菩薩")

        /** The three every practitioner knows, by id, in the order the picker offers them. */
        val PRACTICES = PHRASES.map(PracticeId::of)
        const val MAX_LENGTH = 24
        const val MAX_OWN = 12

        /** A name as typed, made ready to keep: one line, trimmed, not too long; null if nothing is left. */
        fun clean(text: String): String? =
            text.replace(Regex("\\s+"), " ").trim().take(MAX_LENGTH).takeIf { it.isNotEmpty() }

        internal fun pairs(text: String?): Map<String, String> =
            text?.split('\n')?.mapNotNull { line -> line.split('\t').takeIf { it.size == 2 }?.let { it[0] to it[1] } }?.toMap().orEmpty()

        internal fun joinPairs(map: Map<String, Any>): String = map.entries.joinToString("\n") { "${it.key}\t${it.value}" }
    }
}

class Settings(context: Context) {
    private val store = context.applicationContext.settingsStore

    val script: Flow<ScriptMode> = store.data
        .map { p -> p[SCRIPT]?.let { runCatching { ScriptMode.valueOf(it) }.getOrNull() } ?: ScriptMode.defaultFor(Locale.getDefault()) }
        .distinctUntilChanged()

    /** Where 蓮寶's model lives. Blank means the default (SiliconFlow and its default model). */

    /** 說話方式, set once in 設定 › 蓮寶助手. */
    val speaking: Flow<SpeakingStyle> = store.data.map { p ->
        SpeakingStyle(
            length = p[ANSWER_LENGTH]?.let { runCatching { AnswerLength.valueOf(it) }.getOrNull() } ?: AnswerLength.Usual,
            points = p[ANSWER_POINTS] ?: false,
        )
    }.distinctUntilChanged()

    /**
     * The settings an account's devices share through sync (docs/SYNC.md), as they are held (String, Int, Long, Float
     * or Boolean). Every other key belongs to this phone alone; a new key is this phone's unless added to [SHARED].
     */
    suspend fun shared(): Map<String, Any> {
        val p = store.data.first()
        return SHARED.keys.mapNotNull { k -> p[k]?.let { k.name to it } }.toMap()
    }

    /** The names of the keys sync shares, as the vault knows them. */
    val sharedNames: List<String> get() = SHARED.keys.map { it.name }

    /** Puts what another device of the account set; null takes the key away. A value of another kind is passed over. */
    suspend fun putShared(values: Map<String, Any?>) {
        if (values.isEmpty()) return
        store.edit { p ->
            for ((name, v) in values) {
                val (key, kind) = SHARED.entries.firstOrNull { it.key.name == name } ?: continue
                @Suppress("UNCHECKED_CAST")
                when {
                    v == null -> p.remove(key)
                    kind.isInstance(v) -> p[key as Preferences.Key<Any>] = v
                }
            }
        }
    }

    suspend fun setAnswerLength(length: AnswerLength) = store.edit { it[ANSWER_LENGTH] = length.name }
    suspend fun setAnswerPoints(points: Boolean) = store.edit { it[ANSWER_POINTS] = points }

    /** The day (yyyy-MM-dd) the user last put away the "allowance nearly used" line in chat. */
    val quotaNoticeDismissed: Flow<String> = store.data.map { it[QUOTA_NOTICE].orEmpty() }.distinctUntilChanged()

    suspend fun dismissQuotaNotice(day: String) = store.edit { it[QUOTA_NOTICE] = day }

    /** The day 蓮寶 last greeted the user, palms together; once a day is enough. */
    val greetedOn: Flow<String> = store.data.map { it[GREETED].orEmpty() }.distinctUntilChanged()

    suspend fun greeted(day: String) = store.edit { it[GREETED] = day }

    /** The newest version the user put aside on the 蓮寶 page: its line is not shown again (設定 still offers it). */
    val updateSetAside: Flow<Int> = store.data.map { it[UPDATE_ASIDE] ?: 0 }.distinctUntilChanged()

    suspend fun setUpdateAside(versionCode: Int) = store.edit { it[UPDATE_ASIDE] = versionCode }

    /** The newest version whose 安裝 was asked about once (a downloaded update is offered once, then stays a line). */
    val updateOffered: Flow<Int> = store.data.map { it[UPDATE_OFFERED] ?: 0 }.distinctUntilChanged()

    suspend fun setUpdateOffered(versionCode: Int) = store.edit { it[UPDATE_OFFERED] = versionCode }

    /** 蓮寶's one long conversation (Muse's main chat), the 蓮寶 tab itself; blank until the first word. */
    val mainThread: Flow<String> = store.data.map { it[MAIN_THREAD].orEmpty() }.distinctUntilChanged()

    suspend fun setMainThread(id: String) = store.edit { it[MAIN_THREAD] = id }

    /** Whether 蓮寶 has been born on this phone: the lotus birth plays once, on the first open. */
    val born: Flow<Boolean> = store.data.map { it[BORN] ?: false }.distinctUntilChanged()

    suspend fun markBorn() = store.edit { it[BORN] = true }

    /** App 鎖: opening 蓮寶 asks for the phone's own fingerprint, face or screen lock. Off unless the user turns it on. */


    /**
     * The one switch over what 蓮寶 knows of the user (設定 › 蓮寶助手, 讓蓮寶了解我; on unless turned off,
     * the user, 2026-12-09). On, it reads the journal, the diary and the 功課 as the user's own search
     * does, carries 關於我 and the week's 實況 in its instructions, and keeps 關於我 up to date in the
     * background. Off, it reads no record of theirs, is sent neither 關於我 nor 實況, and keeps nothing
     * new; what was kept stays on the phone, so turning it back on finds it there. It replaced the
     * switch on every diary page and 關於我's 由蓮寶整理: one switch, as Claude keeps one.
     */
    val knowsMe: Flow<Boolean> = store.data.map { it[KNOWS_ME] ?: it[MEMORY_AUTO] ?: true }.distinctUntilChanged()

    suspend fun setKnowsMe(on: Boolean) = store.edit { it[KNOWS_ME] = on }

    /** Whether a recording may go out to be made into words where the phone cannot listen itself. Asked once, at the first need; off until then. */
    val recordingAgreed: Flow<Boolean> = store.data.map { it[RECORDING_AGREED] ?: false }.distinctUntilChanged()

    suspend fun setRecordingAgreed(on: Boolean) = store.edit { it[RECORDING_AGREED] = on }

    /** When the last report of how the app is used was taken by the service (ms), so it is sent a few times a day at most. */
    val usageSentAt: Flow<Long> = store.data.map { it[USAGE_SENT_AT] ?: 0L }.distinctUntilChanged()

    suspend fun setUsageSentAt(at: Long) = store.edit { it[USAGE_SENT_AT] = at }

    /**
     * Sync sends and fetches photos and files on mobile data too, not only on Wi-Fi. This phone's own (its network is),
     * off until the user turns it on; a diary page being opened fetches its photos on any network all the same.
     */
    val syncFilesOnMobile: Flow<Boolean> = store.data.map { it[SYNC_FILES_MOBILE] ?: false }.distinctUntilChanged()

    suspend fun setSyncFilesOnMobile(on: Boolean) = store.edit { it[SYNC_FILES_MOBILE] = on }

    /** 功過格: the 功課 page keeps today's 白豆 and 黑豆. Off unless the user turns it on; 蓮寶 never asks. */
    val ledger: Flow<Boolean> = store.data.map { it[LEDGER] ?: false }.distinctUntilChanged()

    suspend fun setLedger(on: Boolean) = store.edit { it[LEDGER] = on }

    /**
     * The 功課 page's modules in sight, by their keys (`PracticeModule.key`), in order: chosen on the page itself.
     * Until chosen, the counter and the 放生池, and the 功過格 if it was turned on in 設定 before.
     */
    val practiceModules: Flow<List<String>> = store.data.map { p ->
        p[PRACTICE_MODULES]?.split(',')?.filter { it.isNotBlank() } ?: (listOf("counter", "pond") + listOfNotNull("ledger".takeIf { p[LEDGER] == true }))
    }.distinctUntilChanged()

    /** A module put on the page (at its end) or away; the 功過格's own switch follows it. */
    suspend fun setPracticeModule(key: String, on: Boolean) = store.edit { p ->
        val now = p[PRACTICE_MODULES]?.split(',')?.filter { it.isNotBlank() } ?: (listOf("counter", "pond") + listOfNotNull("ledger".takeIf { p[LEDGER] == true }))
        val next = if (on) (now - key) + key else now - key
        p[PRACTICE_MODULES] = next.joinToString(",")
        if (key == "ledger") p[LEDGER] = on
    }

    /** What holds the 功過格's beans (`Vessel.key`): the user turns between the two on its page, and it stays. */
    /** A sound when a bean lands, off until asked for, as the page may be used in company. */
    val ledgerSound: Flow<Boolean> = store.data.map { it[LEDGER_SOUND] ?: false }.distinctUntilChanged()

    /** The 放生池: the fish its water holds (`PondStage.kept`), and whether a fish meeting the water is heard and felt. */
    val pond: Flow<PondSettings> = store.data.map { p ->
        PondSettings(
            fish = p.asMap().entries.mapNotNull { (k, v) ->
                when {
                    k.name == POND_FISH.name -> "pond" to (v as? String).orEmpty()
                    k.name.startsWith(POND_FISH_IN) -> k.name.removePrefix(POND_FISH_IN) to (v as? String).orEmpty()
                    else -> null
                }
            }.toMap(),
            pail = p[POND_PAIL].orEmpty(),
            seenOpen = p[POND_SEEN] ?: 1,
            gifted = p[POND_GIFTED]?.split(',')?.filter { it.isNotBlank() }?.toSet().orEmpty(),
            shown = p[POND_SHOWN] ?: false,
            day = pondDayIn(p),
            owned = p[POND_OWNED]?.split(',')?.filter { it.isNotBlank() }?.toSet().orEmpty(),
            place = p[POND_PLACE] ?: "pond",
            sound = p[POND_SOUND] ?: false,
            chant = p[POND_CHANT] ?: "amituofo",
        )
    }.distinctUntilChanged()

    /** What swims in [place] (`Place.key`); the small pond keeps its first key, as it always has. */
    suspend fun setPondFish(place: String, fish: String) = store.edit {
        if (place == "pond") it[POND_FISH] = fish else it[stringPreferencesKey(POND_FISH_IN + place)] = fish
    }

    /**
     * Several waters' fish changed together, as one write: one who had lived longest gone on downstream (`flowDown`),
     * or the first of a water just opened (`firstOf`). [change] is given every water's fish by its place's key.
     */
    suspend fun movePondFish(change: (Map<String, String>) -> Map<String, String>) = store.edit { p ->
        val now = p.asMap().entries.mapNotNull { (k, v) ->
            when {
                k.name == POND_FISH.name -> "pond" to (v as? String).orEmpty()
                k.name.startsWith(POND_FISH_IN) -> k.name.removePrefix(POND_FISH_IN) to (v as? String).orEmpty()
                else -> null
            }
        }.toMap()
        for ((place, fish) in change(now)) {
            if (now[place] == fish) continue
            if (place == "pond") p[POND_FISH] = fish else p[stringPreferencesKey(POND_FISH_IN + place)] = fish
        }
    }

    /** The waters in which one stayed on [day] (an epoch day): once a water is full, one a day stays. */
    suspend fun pondStayed(day: Long): Set<String> {
        val kept = store.data.first()[POND_STAYED].orEmpty()
        if (kept.substringBefore(':').toLongOrNull() != day) return emptySet()
        return kept.substringAfter(':', "").split(',').filter { it.isNotBlank() }.toSet()
    }

    suspend fun setPondStayed(day: Long, place: String) = store.edit { p ->
        val kept = p[POND_STAYED].orEmpty()
        val today = if (kept.substringBefore(':').toLongOrNull() == day) kept.substringAfter(':', "").split(',').filter { it.isNotBlank() }.toSet() else emptySet()
        p[POND_STAYED] = "$day:" + (today + place).joinToString(",")
    }

    /** When the pond was last opened (epoch milliseconds, 0 never), set to [now] as it is read: for the welcome. */
    suspend fun pondOpenedNow(now: Long): Long {
        var was = 0L
        store.edit { p ->
            was = p[POND_LAST_OPEN] ?: 0L
            p[POND_LAST_OPEN] = now
        }
        return was
    }

    suspend fun setPondPail(pail: String) = store.edit { it[POND_PAIL] = pail }
    suspend fun setPondSeen(open: Int) = store.edit { it[POND_SEEN] = open }
    suspend fun setPondShown() = store.edit { it[POND_SHOWN] = true }

    /** Whether the market has been opened before: the first time, one basin is tapped by itself, so it is seen to open. */
    val pondMarketShown: Flow<Boolean> = store.data.map { it[POND_MARKET_SHOWN] ?: false }.distinctUntilChanged()
    suspend fun setPondMarketShown() = store.edit { it[POND_MARKET_SHOWN] = true }

    /** Whether the pail has nodded once, after the first pail of all was let go, to say that it can be held. */
    /** Whether the counter's censer has shown its three sticks once by itself. */
    val censerShown: Flow<Boolean> = store.data.map { it[CENSER_SHOWN] ?: false }.distinctUntilChanged()
    suspend fun setCenserShown() = store.edit { it[CENSER_SHOWN] = true }

    val pondHoldShown: Flow<Boolean> = store.data.map { it[POND_HOLD_SHOWN] ?: false }.distinctUntilChanged()
    suspend fun setPondHoldShown() = store.edit { it[POND_HOLD_SHOWN] = true }

    /** Whether the pond has once shown, with no words, a fingertip on the water that the fish come to and follow. */
    val pondGuideShown: Flow<Boolean> = store.data.map { it[POND_GUIDE_SHOWN] ?: false }.distinctUntilChanged()
    suspend fun setPondGuideShown() = store.edit { it[POND_GUIDE_SHOWN] = true }

    /** The day and 候 whose sign the pond last named ("epochDay:hou"), so that it is named once a day and no more. */
    val pondHouSaid: Flow<String> = store.data.map { it[POND_HOU_SAID] ?: "" }.distinctUntilChanged()
    suspend fun setPondHouSaid(key: String) = store.edit { it[POND_HOU_SAID] = key }

    /** A set's one free pail given. */
    /** An op that will not be sent after all: a purchase that could not reach the service is not made later behind the user's back. */
    suspend fun dropPondOp(id: String) = store.edit {
        it[POND_PENDING] = org.foyue.lotus.feature.pond.encodeOps(org.foyue.lotus.feature.pond.decodeOps(it[POND_PENDING].orEmpty()).filter { op -> op.id != id })
    }

    /**
     * The day's pails and handfuls changed by [change], read and written at once so that nothing is lost between two
     * touches, with [add] put among the ops waiting to be sent to the service in the same write; what it came to, or
     * null where [change] gave nothing (none left), and then nothing is added.
     */
    suspend fun changePondDay(
        change: (org.foyue.lotus.feature.pond.PondDay) -> org.foyue.lotus.feature.pond.PondDay?,
        add: org.foyue.lotus.feature.pond.PondOp? = null,
    ): org.foyue.lotus.feature.pond.PondDay? {
        var result: org.foyue.lotus.feature.pond.PondDay? = null
        store.edit {
            val now = change(pondDayIn(it)) ?: return@edit
            putPondDay(it, now)
            if (add != null) it[POND_PENDING] = org.foyue.lotus.feature.pond.encodeOps(org.foyue.lotus.feature.pond.decodeOps(it[POND_PENDING].orEmpty()) + add)
            result = now
        }
        return result
    }

    /** The pond's ops not yet answered by the service, oldest first. */
    suspend fun pondPending(): List<org.foyue.lotus.feature.pond.PondOp> = org.foyue.lotus.feature.pond.decodeOps(store.data.first()[POND_PENDING].orEmpty())

    /** The prices the service last said at the pond, so the market shows them before it has answered again. */
    suspend fun pondPrices(): String = store.data.first()[POND_PRICES].orEmpty()

    suspend fun setPondPrices(text: String) = store.edit { if (it[POND_PRICES] != text) it[POND_PRICES] = text }

    /** Whether it has been said once that a long press on the sound chooses the other name. */
    val pondChantTold: Flow<Boolean> = store.data.map { it[POND_CHANT_TOLD] ?: false }

    suspend fun setPondChantTold() = store.edit { it[POND_CHANT_TOLD] = true }

    /**
     * The service's word for the pond: [state] as it keeps it, the ops it answered ([answered]) no longer waiting,
     * and those still waiting done again over it, so the phone shows what the service will come to.
     */
    suspend fun settlePond(state: org.foyue.lotus.feature.pond.PondDay, answered: Set<String>) = store.edit {
        val left = org.foyue.lotus.feature.pond.decodeOps(it[POND_PENDING].orEmpty()).filter { op -> op.id !in answered }
        // Days and places only ever grow: a service that has not counted them yet does not take them away.
        // (Measured after what still waits is laid over it, as this phone's own count already holds that.)
        putPondDay(it, pondDayIn(it).heard(org.foyue.lotus.feature.pond.applyPending(state, left)))
        it[POND_PENDING] = org.foyue.lotus.feature.pond.encodeOps(left)
    }

    private fun pondDayIn(p: Preferences) = org.foyue.lotus.feature.pond.PondDay(
        day = p[POND_DAY].orEmpty(),
        pails = p[POND_PAILS] ?: 0,
        feeds = p[POND_FEEDS] ?: 0,
        boughtPails = p[POND_BOUGHT_PAILS] ?: 0,
        boughtFood = p[POND_BOUGHT_FOOD] ?: 0,
        released = p[POND_RELEASED] ?: 0,
        waiting = p[POND_WAITING]?.split(',')?.filter { it.isNotBlank() }.orEmpty(),
        countedToday = p[POND_COUNTED_TODAY] ?: 0,
        fishToday = p[POND_FISH_TODAY] ?: 0,
        foodToday = p[POND_FOOD_TODAY] ?: 0,
        days = p[POND_DAYS] ?: 0,
        opened = p[POND_OPENED] ?: 1,
    ).let { org.foyue.lotus.feature.pond.PondDay.withDays(it, hadDays = p[POND_DAYS] != null) }

    private fun putPondDay(p: MutablePreferences, d: org.foyue.lotus.feature.pond.PondDay) {
        p[POND_DAY] = d.day
        p[POND_PAILS] = d.pails
        p[POND_FEEDS] = d.feeds
        p[POND_BOUGHT_PAILS] = d.boughtPails
        p[POND_BOUGHT_FOOD] = d.boughtFood
        p[POND_RELEASED] = d.released
        p[POND_WAITING] = d.waiting.joinToString(",")
        p[POND_COUNTED_TODAY] = d.countedToday
        p[POND_FISH_TODAY] = d.fishToday
        p[POND_FOOD_TODAY] = d.foodToday
        p[POND_DAYS] = d.days
        p[POND_OPENED] = d.openCount
    }

    /** What of the pond was exchanged; the service's word brings it back on another phone of the account. */
    suspend fun addPondOwned(ids: Collection<String>) = store.edit {
        val had = it[POND_OWNED]?.split(',')?.filter { s -> s.isNotBlank() }?.toSet().orEmpty()
        val now = had + ids
        if (now != had) it[POND_OWNED] = now.sorted().joinToString(",")
    }

    suspend fun setPondPlace(key: String) = store.edit { it[POND_PLACE] = key }
    suspend fun setPondSound(on: Boolean) = store.edit { it[POND_SOUND] = on }

    /** The other name chosen, which turns the sound on with it. */
    suspend fun setPondChant(key: String) = store.edit {
        it[POND_CHANT] = key
        it[POND_SOUND] = true
    }

    /** Whether touching the 功過格's page answers under the finger. */
    val ledgerHaptics: Flow<Boolean> = store.data.map { it[LEDGER_HAPTICS] ?: true }.distinctUntilChanged()

    val ledgerVessel: Flow<String?> = store.data.map { it[LEDGER_VESSEL] }.distinctUntilChanged()

    suspend fun setLedgerVessel(key: String) = store.edit { it[LEDGER_VESSEL] = key }

    /** When today's bowl was last poured into the jar: what was put down before that lies in the jar. */
    val ledgerPouredAt: Flow<Long> = store.data.map { it[LEDGER_POURED] ?: 0L }.distinctUntilChanged()

    /** The bowl was poured at [at], on [day]. */
    suspend fun setLedgerPoured(at: Long, day: String) = store.edit {
        it[LEDGER_POURED] = at
        it[LEDGER_SEEN] = day
    }

    /** The day the 功過格 was last opened on, as yyyy-MM-dd, so that a new day's first opening pours yesterday's bowl. */
    val ledgerSeen: Flow<String?> = store.data.map { it[LEDGER_SEEN] }.distinctUntilChanged()

    suspend fun setLedgerSeen(day: String) = store.edit { it[LEDGER_SEEN] = day }

    /** The 功過格's one line of the user's own vow. Theirs alone: shown on that page and sent nowhere; 蓮寶 never reads it. */
    val ledgerVow: Flow<String> = store.data.map { it[LEDGER_VOW].orEmpty() }.distinctUntilChanged()

    suspend fun setLedgerVow(line: String) = store.edit { if (line.isEmpty()) it.remove(LEDGER_VOW) else it[LEDGER_VOW] = line }

    /** What 蓮寶 wears, by the keys in `ui/lotus/LotusLook`: the lotus's and the bib's; null for the first of each. */
    val lotusLook: Flow<Pair<String?, String?>> = store.data.map { it[LOTUS_BLOOM] to it[LOTUS_BIB] }.distinctUntilChanged()

    suspend fun setLotusLook(bloom: String, bib: String) = store.edit {
        it[LOTUS_BLOOM] = bloom
        it[LOTUS_BIB] = bib
    }

    /** Whether the journal's categories were brought to 修行 and 生活 (`DefaultCategories.tidy`). */
    val categoriesTidied: Flow<Boolean> = store.data.map { it[CATEGORIES_TIDIED] ?: false }.distinctUntilChanged()

    suspend fun setCategoriesTidied() = store.edit { it[CATEGORIES_TIDIED] = true }

    /** When 蓮寶 last tidied what it kept in 關於我 (ms); 0 before the first time. */
    val memoryTidiedAt: Flow<Long> = store.data.map { it[MEMORY_TIDIED] ?: 0L }.distinctUntilChanged()

    suspend fun setMemoryTidiedAt(at: Long) = store.edit { it[MEMORY_TIDIED] = at }

    /** 每日一覽: minutes past midnight for the day's quiet note, or null while it is off (the default). */
    val briefingAt: Flow<Int?> = store.data.map { it[BRIEFING] }.distinctUntilChanged()

    suspend fun setBriefingAt(minutes: Int?) = store.edit { if (minutes == null) it.remove(BRIEFING) else it[BRIEFING] = minutes }

    /**
     * 齋日提醒: minutes past midnight the evening before a fast or holy day, or null once the user turns it off.
     * On at [FAST_EVE_DEFAULT] until then (the user, 11-26: 「這些節日默認桌面提醒用戶」); off is kept as
     * [FAST_EVE_OFF], since no value at all means it was never chosen.
     */
    val fastEveAt: Flow<Int?> = store.data.map { fastEveOf(it[FAST_EVE]) }.distinctUntilChanged()

    suspend fun setFastEveAt(minutes: Int?) = store.edit { it[FAST_EVE] = minutes ?: FAST_EVE_OFF }

    /** Whether Android 13's notification question was put once on its own, for the notes that are on unasked. */
    val notifyAsked: Flow<Boolean> = store.data.map { it[NOTIFY_ASKED] ?: false }.distinctUntilChanged()

    suspend fun setNotifyAsked() = store.edit { it[NOTIFY_ASKED] = true }

    /** Whether what 齋日提醒 will do has been said once before Android's question (`NotifyAsk`). */
    val notifyExplained: Flow<Boolean> = store.data.map { it[NOTIFY_EXPLAINED] ?: false }.distinctUntilChanged()

    suspend fun setNotifyExplained() = store.edit { it[NOTIFY_EXPLAINED] = true }

    /** 齋日提醒's lines of one kind (齋, 觀世音, …) read in this cycle, so each comes once before any comes again. */
    suspend fun eveRead(kind: String): Set<String> = store.data.first()[stringSetPreferencesKey("eve.read.$kind")].orEmpty()

    suspend fun setEveRead(kind: String, read: Set<String>) = store.edit { it[stringSetPreferencesKey("eve.read.$kind")] = read }

    /** Whether the calendar shows lunar dates and the buddhas' and bodhisattvas' days (on unless turned off). */
    val calendarLunar: Flow<Boolean> = store.data.map { it[LUNAR] ?: true }.distinctUntilChanged()

    suspend fun setCalendarLunar(on: Boolean) = store.edit { it[LUNAR] = on }

    /** Whether every day of the month shows its lunar day, or only 初一, 十五, fast days and holy days (the default). */
    val lunarEveryDay: Flow<Boolean> = store.data.map { it[LUNAR_DAILY] ?: false }.distinctUntilChanged()

    suspend fun setLunarEveryDay(on: Boolean) = store.edit { it[LUNAR_DAILY] = on }

    /** Which fast days (齋日) the calendar marks; the ten unless the user chooses otherwise. */
    val fastDays: Flow<FastDays> =
        store.data.map { p -> p[FAST]?.let { runCatching { FastDays.valueOf(it) }.getOrNull() } ?: FastDays.Default }.distinctUntilChanged()

    suspend fun setFastDays(kind: FastDays) = store.edit { it[FAST] = kind.name }

    /** 聽: where each series was left, the last one listened to, and the speed. */
    val listenMemory: Flow<ListenMemory> =
        store.data.map { p -> p[LISTEN]?.let { ListenMemory.read(it) } ?: ListenMemory() }.distinctUntilChanged()

    suspend fun setListenPlace(series: String, key: String, at: Long) = store.edit { p ->
        val now = p[LISTEN]?.let { ListenMemory.read(it) } ?: ListenMemory()
        p[LISTEN] = now.copy(last = series, places = now.places + (series to ListenPlace(key, at))).write()
    }

    /** The recording [key] of [series] was heard to its end. */
    suspend fun setListenHeard(series: String, key: String) = store.edit { p ->
        val now = p[LISTEN]?.let { ListenMemory.read(it) } ?: ListenMemory()
        if (now.heard(series, key)) return@edit
        p[LISTEN] = now.copy(heard = now.heard + (series to (now.heard[series].orEmpty() + key))).write()
    }

    suspend fun setListenSpeed(speed: Float) = store.edit { p ->
        val now = p[LISTEN]?.let { ListenMemory.read(it) } ?: ListenMemory()
        p[LISTEN] = now.copy(speed = speed).write()
    }

    /** 聽's look (`ListenLook`'s key): 敦煌 until the user chooses another. */
    /** The app's look (`AppLook.key`): 素白 until the user chooses 敦煌 in 設定 › 顯示. */
    val appLook: Flow<String> = store.data.map { it[APP_LOOK] ?: "plain" }.distinctUntilChanged()

    suspend fun setAppLook(key: String) = store.edit { it[APP_LOOK] = key }

    /** The journal's view when last left (`JournalView`); it opens there again, on today. */
    val journalView: Flow<String> = store.data.map { it[JOURNAL_VIEW] ?: "month" }.distinctUntilChanged()

    suspend fun setJournalView(view: String) = store.edit { it[JOURNAL_VIEW] = view }

    /** Whether the month view shows items that repeat every day (morning practice and the like). */
    val monthShowsDaily: Flow<Boolean> = store.data.map { it[MONTH_DAILY] ?: false }.distinctUntilChanged()

    /** Whether the reflection page also keeps a traditional list of good deeds and faults. */

    val reader: Flow<ReaderSettings> = store.data.map { p ->
        ReaderSettings(
            fontSize = p[FONT] ?: ReaderSettings().fontSize,
            lineSpacing = p[SPACING] ?: ReaderSettings().lineSpacing,
            mode = p[MODE]?.let { runCatching { ReadingMode.valueOf(it) }.getOrNull() } ?: ReaderSettings().mode,
            paper = p[PAPER]?.let { runCatching { ReaderPaper.valueOf(it) }.getOrNull() } ?: ReaderSettings().paper,
            margin = p[MARGIN]?.let { runCatching { ReaderMargin.valueOf(it) }.getOrNull() } ?: ReaderSettings().margin,
            font = p[READER_FONT]?.let { runCatching { ReaderFont.valueOf(it) }.getOrNull() } ?: ReaderSettings().font,
            ink = p[READER_INK]?.let { runCatching { ReaderInk.valueOf(it) }.getOrNull() } ?: ReaderSettings().ink,
            reciteSize = p[RECITE_FONT] ?: ReaderSettings().reciteSize,
            speakRate = p[SPEAK_RATE] ?: ReaderSettings().speakRate,
        )
    }.distinctUntilChanged()

    /** The reader's bookmarks in every book, the newest first. */
    val bookmarks: Flow<List<Bookmark>> = store.data.map { readBookmarks(it[BOOKMARKS]) }.distinctUntilChanged()

    /** Puts a bookmark at [b]'s place, or takes away the one already there. */
    suspend fun toggleBookmark(b: Bookmark) = store.edit { p ->
        p[BOOKMARKS] = bookmarkJson.encodeToString(toggled(readBookmarks(p[BOOKMARKS]), b))
    }

    suspend fun removeBookmark(b: Bookmark) = store.edit { p ->
        p[BOOKMARKS] = bookmarkJson.encodeToString(readBookmarks(p[BOOKMARKS]).filterNot { it.articleId == b.articleId && it.paragraph == b.paragraph })
    }

    val counter: Flow<CounterSettings> = store.data.map { p ->
        // Before the 功課 had ids of their own these keys held the names themselves. An entry that is not
        // an id is read as the name it was written under and takes that name's id, so a phone that has not
        // yet written anything since reads every unit, goal and count exactly where it left them.
        val names = CounterSettings.pairs(p[NAMES]).toMutableMap()
        fun idOf(text: String): String =
            if (PracticeId.isId(text)) text else PracticeId.of(text).also { names.putIfAbsent(it, text) }
        CounterSettings(
            practice = idOf(p[PHRASE] ?: CounterSettings.DEFAULT_PHRASE),
            dailyGoal = p[GOAL] ?: CounterSettings().dailyGoal,
            volumeKeys = p[VOLUME_KEYS] ?: true,
            haptics = p[HAPTICS] ?: true,
            step = p[STEP]?.takeIf { it in 1..CounterSettings.MAX_STEP } ?: 1,
            byWord = p[BY_WORD] ?: false,
            own = p[PHRASES_OWN]?.split('\n')?.filter { it.isNotBlank() }?.map(::idOf)?.distinct().orEmpty(),
            units = CounterSettings.pairs(p[UNITS]).mapKeys { idOf(it.key) }.mapValues { PracticeUnit.of(it.value) },
            unitWords = CounterSettings.pairs(p[UNITS]).mapKeys { idOf(it.key) }.mapNotNull { (k, v) -> PracticeUnit.wordOf(v)?.let { k to it } }.toMap(),
            goals = p[GOALS]?.let { g -> CounterSettings.pairs(g).mapKeys { idOf(it.key) }.mapValues { it.value.toIntOrNull() ?: 0 } },
            mode = CounterMode.of(p[COUNTER_MODE]),
            sound = p[COUNTER_SOUND] ?: false,
            soundVolume = p[COUNTER_SOUND_VOLUME] ?: 0.6f,
            lotusOwned = p[LOTUS_UNLOCKED] ?: false,
            // Last, so it holds every name the lines above read out of an older store.
            names = names.toMap(),
        )
    }.distinctUntilChanged()

    /** The lotus is this phone's; the service is asked again whenever it is reached, so this only follows it. */
    suspend fun setLotusOwned(on: Boolean) = store.edit { it[LOTUS_UNLOCKED] = on }

    /**
     * Once, on the first open after the lotus came to the shop: whoever had chosen it while it was free keeps it,
     * as it was given for good then.
     */
    suspend fun keepLotusGivenFree() = store.edit {
        if (it[LOTUS_KEPT] == null) {
            if (CounterMode.of(it[COUNTER_MODE]) == CounterMode.Lotus) it[LOTUS_UNLOCKED] = true
            it[LOTUS_KEPT] = true
        }
    }

    suspend fun setFontSize(size: Int) = store.edit {
        it[FONT] = size.coerceIn(ReaderSettings.MIN_FONT, ReaderSettings.MAX_FONT)
    }

    /** 讀誦's size, which is its own: the page it is read on is held further off. */
    suspend fun setReciteSize(size: Int) = store.edit {
        it[RECITE_FONT] = size.coerceIn(ReaderSettings.MIN_FONT, ReaderSettings.MAX_RECITE)
    }

    suspend fun setLineSpacing(spacing: Float) = store.edit { it[SPACING] = spacing.coerceIn(1.4f, 2.2f) }
    suspend fun setReadingMode(mode: ReadingMode) = store.edit { it[MODE] = mode.name }
    suspend fun setReaderPaper(paper: ReaderPaper) = store.edit { it[PAPER] = paper.name }
    suspend fun setReaderMargin(margin: ReaderMargin) = store.edit { it[MARGIN] = margin.name }
    suspend fun setReaderFont(font: ReaderFont) = store.edit { it[READER_FONT] = font.name }
    suspend fun setReaderInk(ink: ReaderInk) = store.edit { it[READER_INK] = ink.name }

    suspend fun setSpeakRate(rate: Float) = store.edit {
        it[SPEAK_RATE] = rate.coerceIn(ReaderSettings.MIN_RATE, ReaderSettings.MAX_RATE)
    }
    /** Chooses the 功課 to count, by id. */
    suspend fun setPractice(practice: String) = store.edit { it[PHRASE] = practice }

    /**
     * Adds a 功課 of the user's own, counted in [unit], and chooses it; one already offered is simply chosen.
     *
     * A 功課 keeps the unit it was first counted in. Its id is worked out from the name it is written
     * down under, so one taken away and written again finds its old number; were the unit written over,
     * 16 聲 counted before would be read as 16 遍 after, and a count must say what it counted.
     */
    suspend fun addPractice(text: String, unit: PracticeUnit = PracticeUnit.guess(text), word: String? = null) {
        val name = CounterSettings.clean(text) ?: return
        // A unit of one's own is kept with its word; with no word there is nothing to read the count in, so it is 聲.
        val ownWord = word?.let(PracticeUnit::cleanWord)
        val key = if (unit == PracticeUnit.Own) ownWord?.let(PracticeUnit::ownKey) ?: PracticeUnit.Sheng.key else unit.key
        val id = PracticeId.of(name)
        store.edit {
            it.settlePractices()
            val own = it[PHRASES_OWN]?.split('\n')?.filter(String::isNotBlank).orEmpty()
            if (id !in CounterSettings.PRACTICES && id !in own) {
                it[PHRASES_OWN] = (own + id).takeLast(CounterSettings.MAX_OWN).joinToString("\n")
                val units = CounterSettings.pairs(it[UNITS])
                if (id !in units) it[UNITS] = CounterSettings.joinPairs(units + (id to key))
            }
            if (id !in CounterSettings.PRACTICES) {
                it[NAMES] = CounterSettings.joinPairs(CounterSettings.pairs(it[NAMES]) + (id to name))
            }
            it[PHRASE] = id
        }
    }

    /** Writes a 功課's name otherwise; its id, and so every count it holds, stays as it was. */
    suspend fun renamePractice(practice: String, text: String) {
        val name = CounterSettings.clean(text) ?: return
        if (practice in CounterSettings.PRACTICES) return
        store.edit {
            it.settlePractices()
            it[NAMES] = CounterSettings.joinPairs(CounterSettings.pairs(it[NAMES]) + (practice to name))
        }
    }

    /**
     * Gives the goal kept before goals were per 功課 to the one chosen then, once; after that each
     * 功課 keeps its own. Called where goals are shown, so it has happened before one is changed.
     */
    suspend fun settleGoals() = store.edit {
        it.settlePractices()
        if (it[GOALS] == null) {
            val practice = it[PHRASE] ?: PracticeId.of(CounterSettings.DEFAULT_PHRASE)
            val goal = it[GOAL] ?: CounterSettings().dailyGoal
            it[GOALS] = CounterSettings.joinPairs(if (goal > 0) mapOf(practice to goal) else emptyMap())
        }
    }

    /**
     * Writes what the store holds under the 功課's own ids, once, keeping every name, unit and goal;
     * done before anything here is written, so a name and its id are never both left standing.
     */
    private fun MutablePreferences.settlePractices() {
        val names = CounterSettings.pairs(this[NAMES]).toMutableMap()
        var changed = false
        fun idOf(text: String): String {
            if (PracticeId.isId(text)) return text
            changed = true
            return PracticeId.of(text).also { names.putIfAbsent(it, text) }
        }
        val own = this[PHRASES_OWN]?.split('\n')?.filter(String::isNotBlank)?.map(::idOf)?.distinct()
        val units = CounterSettings.pairs(this[UNITS]).mapKeys { idOf(it.key) }
        val goals = this[GOALS]?.let { g -> CounterSettings.pairs(g).mapKeys { idOf(it.key) } }
        val chosen = this[PHRASE]?.let(::idOf)
        if (!changed) return
        if (own != null) this[PHRASES_OWN] = own.joinToString("\n")
        this[UNITS] = CounterSettings.joinPairs(units)
        if (goals != null) this[GOALS] = CounterSettings.joinPairs(goals)
        if (chosen != null) this[PHRASE] = chosen
        this[NAMES] = CounterSettings.joinPairs(names)
    }

    /** The daily goal of one 功課; 0 is none, and is kept, as a missing one is its unit's default. */
    suspend fun setGoal(practice: String, goal: Int) = store.edit {
        it.settlePractices()
        val goals = CounterSettings.pairs(it[GOALS]) + (practice to goal.coerceIn(0, 1_000_000).toString())
        it[GOALS] = CounterSettings.joinPairs(goals)
    }

    suspend fun setCounterMode(mode: CounterMode) = store.edit { it[COUNTER_MODE] = mode.key }
    suspend fun setLedgerSound(on: Boolean) = store.edit { it[LEDGER_SOUND] = on }
    suspend fun setLedgerHaptics(on: Boolean) = store.edit { it[LEDGER_HAPTICS] = on }
    suspend fun setCounterSound(on: Boolean) = store.edit { it[COUNTER_SOUND] = on }
    suspend fun setCounterSoundVolume(volume: Float) = store.edit { it[COUNTER_SOUND_VOLUME] = volume.coerceIn(0f, 1f) }

    /** Removes one of the user's own 功課; if it was the one chosen, 南無阿彌陀佛 is chosen again. Counts made with it stay. */
    suspend fun removePractice(practice: String) {
        if (practice in CounterSettings.PRACTICES) return
        store.edit {
            it.settlePractices()
            val own = it[PHRASES_OWN]?.split('\n')?.filter(String::isNotBlank).orEmpty()
            it[PHRASES_OWN] = (own - practice).joinToString("\n")
            if (it[PHRASE] == practice) it[PHRASE] = PracticeId.of(CounterSettings.DEFAULT_PHRASE)
        }
    }
    suspend fun setVolumeKeys(on: Boolean) = store.edit { it[VOLUME_KEYS] = on }
    suspend fun setHaptics(on: Boolean) = store.edit { it[HAPTICS] = on }
    suspend fun setStep(step: Int) = store.edit {
        it[STEP] = step.coerceIn(1, CounterSettings.MAX_STEP)
        it[BY_WORD] = false
    }
    suspend fun setByWord() = store.edit { it[BY_WORD] = true }
    suspend fun setScript(mode: ScriptMode) = store.edit { it[SCRIPT] = mode.name }
    suspend fun setMonthShowsDaily(on: Boolean) = store.edit { it[MONTH_DAILY] = on }

    private companion object {
        val FONT = intPreferencesKey("reader.font")
        val SPACING = floatPreferencesKey("reader.spacing")
        val MODE = stringPreferencesKey("reader.mode")
        val PAPER = stringPreferencesKey("reader.paper")
        val MARGIN = stringPreferencesKey("reader.margin")
        val READER_FONT = stringPreferencesKey("reader.typeface")
        val READER_INK = stringPreferencesKey("reader.ink")
        val RECITE_FONT = intPreferencesKey("reader.recite.font")
        val SPEAK_RATE = floatPreferencesKey("reader.speak.rate")
        val BOOKMARKS = stringPreferencesKey("reader.bookmarks")
        val PHRASE = stringPreferencesKey("counter.phrase")
        val PHRASES_OWN = stringPreferencesKey("counter.phrases")
        /** Each 功課's name by id; the key is new with the ids, so an older phone's names come from the list itself. */
        val NAMES = stringPreferencesKey("counter.names")
        val GOAL = intPreferencesKey("counter.goal")
        val GOALS = stringPreferencesKey("counter.goals")
        val UNITS = stringPreferencesKey("counter.units")
        val COUNTER_MODE = stringPreferencesKey("counter.mode")
        // The name from before the lotus was free for a while, so a phone that exchanged it then still has it.
        val LOTUS_UNLOCKED = booleanPreferencesKey("counter.lotusUnlocked")
        val LOTUS_KEPT = booleanPreferencesKey("counter.lotusKept")
        val COUNTER_SOUND = booleanPreferencesKey("counter.sound")
        val POND_FISH = stringPreferencesKey("pond.fish")
        /** Followed by a place's key: what swims there, for every place but the small pond. */
        const val POND_FISH_IN = "pond.fish."

        /** The keys sync shares, with the kind each holds; names never change, as the vault keeps them. */
        val SHARED: Map<Preferences.Key<*>, kotlin.reflect.KClass<*>> by lazy {
            mapOf(
                PHRASES_OWN to String::class, NAMES to String::class, UNITS to String::class, GOALS to String::class,
                PRACTICE_MODULES to String::class, LEDGER to Boolean::class, LEDGER_VOW to String::class,
                LEDGER_POURED to Long::class, LEDGER_SEEN to String::class,
                FAST to String::class, LUNAR to Boolean::class, LUNAR_DAILY to Boolean::class,
                ANSWER_LENGTH to String::class, ANSWER_POINTS to Boolean::class,
                // MEMORY_AUTO is shared still, so a phone that has not been updated keeps taking the
                // old key from the account; KNOWS_ME is the one the app reads (the user, 2026-12-09).
                MEMORY_AUTO to Boolean::class, KNOWS_ME to Boolean::class,
                MAIN_THREAD to String::class, LOTUS_BIB to String::class, LOTUS_BLOOM to String::class,
                LISTEN to String::class, BOOKMARKS to String::class,
            )
        }
        val POND_PAIL = stringPreferencesKey("pond.pail")
        val POND_SEEN = intPreferencesKey("pond.seen_open")
        val POND_GIFTED = stringPreferencesKey("pond.gifted")
        /** Creatures bought at the market and not yet in the pail, by their looks' keys. */
        val POND_WAITING = stringPreferencesKey("pond.waiting")
        val POND_COUNTED_TODAY = intPreferencesKey("pond.counted_today")
        val POND_FISH_TODAY = intPreferencesKey("pond.fish_today")
        val POND_FOOD_TODAY = intPreferencesKey("pond.food_today")
        val POND_SHOWN = booleanPreferencesKey("pond.shown")
        val POND_MARKET_SHOWN = booleanPreferencesKey("pond.market_shown")
        val POND_HOLD_SHOWN = booleanPreferencesKey("pond.hold_shown")
        val POND_GUIDE_SHOWN = booleanPreferencesKey("pond.guide_shown")
        val POND_HOU_SAID = stringPreferencesKey("pond.hou_said")

        /** "epochDay:place,place": the waters in which one stayed that day. */
        val POND_STAYED = stringPreferencesKey("pond.stayed")
        val POND_LAST_OPEN = longPreferencesKey("pond.last_open")
        val CENSER_SHOWN = booleanPreferencesKey("counter.censer_shown")
        /** The pond's ops not yet answered by the service (`PondSync`), as "id:kind:n,…". */
        val POND_PENDING = stringPreferencesKey("pond.pending")
        val POND_PRICES = stringPreferencesKey("pond.prices")
        val POND_CHANT_TOLD = booleanPreferencesKey("pond.chant_told")
        val POND_DAY = stringPreferencesKey("pond.day")
        val POND_DAYS = intPreferencesKey("pond.days")
        val POND_OPENED = intPreferencesKey("pond.opened")
        val POND_PAILS = intPreferencesKey("pond.pails")
        val POND_FEEDS = intPreferencesKey("pond.feeds")
        val POND_BOUGHT_PAILS = intPreferencesKey("pond.bought_pails")
        val POND_BOUGHT_FOOD = intPreferencesKey("pond.bought_food")
        val POND_RELEASED = intPreferencesKey("pond.released")
        val POND_OWNED = stringPreferencesKey("pond.owned")
        val POND_PLACE = stringPreferencesKey("pond.place")
        val POND_SOUND = booleanPreferencesKey("pond.sound")
        val POND_CHANT = stringPreferencesKey("pond.chant")
        val LEDGER_SOUND = booleanPreferencesKey("ledger.sound")
        val LEDGER_HAPTICS = booleanPreferencesKey("ledger.haptics")
        val COUNTER_SOUND_VOLUME = floatPreferencesKey("counter.soundVolume")
        val VOLUME_KEYS = booleanPreferencesKey("counter.volumeKeys")
        val HAPTICS = booleanPreferencesKey("counter.haptics")
        val STEP = intPreferencesKey("counter.step")
        val BY_WORD = booleanPreferencesKey("counter.by_word")
        val SCRIPT = stringPreferencesKey("display.script")
        val MONTH_DAILY = booleanPreferencesKey("journal.monthDaily")
        val JOURNAL_VIEW = stringPreferencesKey("journal.view")
        val ANSWER_LENGTH = stringPreferencesKey("assistant.answerLength")
        val ANSWER_POINTS = booleanPreferencesKey("assistant.answerPoints")
        val QUOTA_NOTICE = stringPreferencesKey("assistant.quota_notice_dismissed")
        val GREETED = stringPreferencesKey("assistant.greeted_on")
        val UPDATE_ASIDE = intPreferencesKey("update.set_aside")
        val UPDATE_OFFERED = intPreferencesKey("update.offered")
        val BORN = booleanPreferencesKey("assistant.born")
        /** The switch before 讓蓮寶了解我; read once as its starting value, for a phone that had turned it off. */
        val MEMORY_AUTO = booleanPreferencesKey("assistant.memoryAuto")
        val KNOWS_ME = booleanPreferencesKey("assistant.knowsMe")
        val RECORDING_AGREED = booleanPreferencesKey("voice.recordingAgreed")
        val USAGE_SENT_AT = longPreferencesKey("insight.sentAt")
        val SYNC_FILES_MOBILE = booleanPreferencesKey("sync.filesOnMobile")
        val LEDGER = booleanPreferencesKey("practice.ledger")
        val PRACTICE_MODULES = stringPreferencesKey("practice.modules")
        val LEDGER_VESSEL = stringPreferencesKey("practice.ledger.vessel")
        val LEDGER_VOW = stringPreferencesKey("practice.ledger.vow")
        val LOTUS_BLOOM = stringPreferencesKey("lotus.bloom")
        val LOTUS_BIB = stringPreferencesKey("lotus.bib")
        val LEDGER_POURED = longPreferencesKey("practice.ledger.pouredAt")
        val LEDGER_SEEN = stringPreferencesKey("practice.ledger.seen")
        val CATEGORIES_TIDIED = booleanPreferencesKey("journal.categoriesTidied")
        val MEMORY_TIDIED = longPreferencesKey("assistant.memoryTidiedAt")
        val MAIN_THREAD = stringPreferencesKey("assistant.main_thread")
        val BRIEFING = intPreferencesKey("assistant.briefing_at")
        val LUNAR = booleanPreferencesKey("journal.lunar")
        val LUNAR_DAILY = booleanPreferencesKey("journal.lunarDaily")
        val FAST = stringPreferencesKey("journal.fastDays")
        val LISTEN = stringPreferencesKey("listen.memory")
        val APP_LOOK = stringPreferencesKey("app.look")
        val FAST_EVE = intPreferencesKey("journal.fastEveAt")
        val NOTIFY_ASKED = booleanPreferencesKey("notify.asked")
        val NOTIFY_EXPLAINED = booleanPreferencesKey("notify.explained")
    }
}

/** 20:00, when 齋日提醒 comes until the user chooses another time. */
const val FAST_EVE_DEFAULT = 20 * 60

/** What 齋日提醒 turned off is stored as. */
const val FAST_EVE_OFF = -1

/** 齋日提醒's time from what is stored: nothing is the default, [FAST_EVE_OFF] is off. */
fun fastEveOf(stored: Int?): Int? = when (stored) {
    null -> FAST_EVE_DEFAULT
    FAST_EVE_OFF -> null
    else -> stored
}
