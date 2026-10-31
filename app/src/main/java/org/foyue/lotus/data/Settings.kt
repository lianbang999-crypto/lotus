package org.foyue.lotus.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import org.foyue.lotus.core.FastDays
import java.util.Locale

private val Context.settingsStore: DataStore<Preferences> by preferencesDataStore("settings")

enum class ReadingMode { Original, Paired, Translation }

/** How scripture is lettered on screen. [Source] shows each text in the script it was published in. */
enum class ScriptMode {
    Source,
    Traditional,
    Simplified;

    companion object {
        /** Until the user chooses: traditional for Taiwan, Hong Kong and Macau, simplified for other Chinese. */
        fun defaultFor(locale: Locale): ScriptMode = when {
            locale.language != "zh" -> Source
            locale.script == "Hant" || locale.country in setOf("TW", "HK", "MO") -> Traditional
            else -> Simplified
        }
    }
}

/** The reading page's ground: the app's white, or a warm paper tone for long reading. */
enum class ReaderPaper { White, Paper }

data class ReaderSettings(
    val fontSize: Int = 19,
    val lineSpacing: Float = 1.75f,
    val mode: ReadingMode = ReadingMode.Paired,
    val paper: ReaderPaper = ReaderPaper.White,
) {
    companion object {
        const val MIN_FONT = 15
        const val MAX_FONT = 30
    }
}

data class CounterSettings(
    val phrase: String = DEFAULT_PHRASE,
    val dailyGoal: Int = 1000,
    val volumeKeys: Boolean = true,
    val haptics: Boolean = true,
    /** Phrases the user added, in the order added. */
    val own: List<String> = emptyList(),
) {
    /**
     * What the picker offers: the three every practitioner knows, then the user's own. A phrase
     * chosen from an earlier, longer list (大勢至, 地藏…) stays, as if the user had added it.
     */
    val choices: List<String> get() = (PHRASES + own + phrase).distinct()

    /** The ones the user may remove: everything but the three. */
    fun isOwn(p: String): Boolean = p !in PHRASES

    companion object {
        const val DEFAULT_PHRASE = "南無阿彌陀佛"
        val PHRASES = listOf("阿彌陀佛", "南無阿彌陀佛", "南無觀世音菩薩")
        const val MAX_LENGTH = 24
        const val MAX_OWN = 12

        /** A phrase as typed, made ready to keep: one line, trimmed, not too long; null if nothing is left. */
        fun clean(text: String): String? =
            text.replace(Regex("\\s+"), " ").trim().take(MAX_LENGTH).takeIf { it.isNotEmpty() }
    }
}

class Settings(context: Context) {
    private val store = context.applicationContext.settingsStore

    val script: Flow<ScriptMode> = store.data
        .map { p -> p[SCRIPT]?.let { runCatching { ScriptMode.valueOf(it) }.getOrNull() } ?: ScriptMode.defaultFor(Locale.getDefault()) }
        .distinctUntilChanged()

    /** Where 蓮寶's model lives. Blank means the default (SiliconFlow and its default model). */
    val assistantBaseUrl: Flow<String> = store.data.map { it[ASSISTANT_URL].orEmpty() }.distinctUntilChanged()
    val assistantModel: Flow<String> = store.data.map { it[ASSISTANT_MODEL].orEmpty() }.distinctUntilChanged()

    /** The day (yyyy-MM-dd) the user last put away the "allowance nearly used" line in chat. */
    val quotaNoticeDismissed: Flow<String> = store.data.map { it[QUOTA_NOTICE].orEmpty() }.distinctUntilChanged()

    suspend fun dismissQuotaNotice(day: String) = store.edit { it[QUOTA_NOTICE] = day }

    /** The day 蓮寶 last greeted the user, palms together; once a day is enough. */
    val greetedOn: Flow<String> = store.data.map { it[GREETED].orEmpty() }.distinctUntilChanged()

    suspend fun greeted(day: String) = store.edit { it[GREETED] = day }

    /** 蓮寶's one long conversation (Muse's main chat), the 蓮寶 tab itself; blank until the first word. */
    val mainThread: Flow<String> = store.data.map { it[MAIN_THREAD].orEmpty() }.distinctUntilChanged()

    suspend fun setMainThread(id: String) = store.edit { it[MAIN_THREAD] = id }

    /** Whether 蓮寶 has been born on this phone: the lotus birth plays once, on the first open. */
    val born: Flow<Boolean> = store.data.map { it[BORN] ?: false }.distinctUntilChanged()

    suspend fun markBorn() = store.edit { it[BORN] = true }

    /** App 鎖: opening 蓮寶 asks for the phone's own fingerprint, face or screen lock. Off unless the user turns it on. */
    val appLock: Flow<Boolean> = store.data.map { it[APP_LOCK] ?: false }.distinctUntilChanged()

    suspend fun setAppLock(on: Boolean) = store.edit { it[APP_LOCK] = on }

    /** Whether 蓮寶 keeps 關於我 up to date from the user's own words in the background. On unless turned off. */
    val memoryAuto: Flow<Boolean> = store.data.map { it[MEMORY_AUTO] ?: true }.distinctUntilChanged()

    suspend fun setMemoryAuto(on: Boolean) = store.edit { it[MEMORY_AUTO] = on }

    /** When 蓮寶 last tidied what it kept in 關於我 (ms); 0 before the first time. */
    val memoryTidiedAt: Flow<Long> = store.data.map { it[MEMORY_TIDIED] ?: 0L }.distinctUntilChanged()

    suspend fun setMemoryTidiedAt(at: Long) = store.edit { it[MEMORY_TIDIED] = at }

    /** 每日一覽: minutes past midnight for the day's quiet note, or null while it is off (the default). */
    val briefingAt: Flow<Int?> = store.data.map { it[BRIEFING] }.distinctUntilChanged()

    suspend fun setBriefingAt(minutes: Int?) = store.edit { if (minutes == null) it.remove(BRIEFING) else it[BRIEFING] = minutes }

    /** 齋日提醒: minutes past midnight the evening before a fast or holy day, or null while it is off (the default). */
    val fastEveAt: Flow<Int?> = store.data.map { it[FAST_EVE] }.distinctUntilChanged()

    suspend fun setFastEveAt(minutes: Int?) = store.edit { if (minutes == null) it.remove(FAST_EVE) else it[FAST_EVE] = minutes }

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

    /** Whether the month view shows items that repeat every day (morning practice and the like). */
    val monthShowsDaily: Flow<Boolean> = store.data.map { it[MONTH_DAILY] ?: true }.distinctUntilChanged()

    /** Whether the reflection page also keeps a traditional list of good deeds and faults. */

    val reader: Flow<ReaderSettings> = store.data.map { p ->
        ReaderSettings(
            fontSize = p[FONT] ?: ReaderSettings().fontSize,
            lineSpacing = p[SPACING] ?: ReaderSettings().lineSpacing,
            mode = p[MODE]?.let { runCatching { ReadingMode.valueOf(it) }.getOrNull() } ?: ReaderSettings().mode,
            paper = p[PAPER]?.let { runCatching { ReaderPaper.valueOf(it) }.getOrNull() } ?: ReaderSettings().paper,
        )
    }.distinctUntilChanged()

    val counter: Flow<CounterSettings> = store.data.map { p ->
        CounterSettings(
            phrase = p[PHRASE] ?: CounterSettings.DEFAULT_PHRASE,
            dailyGoal = p[GOAL] ?: CounterSettings().dailyGoal,
            volumeKeys = p[VOLUME_KEYS] ?: true,
            haptics = p[HAPTICS] ?: true,
            own = p[PHRASES_OWN]?.split('\n')?.filter { it.isNotBlank() }.orEmpty(),
        )
    }.distinctUntilChanged()

    suspend fun setFontSize(size: Int) = store.edit {
        it[FONT] = size.coerceIn(ReaderSettings.MIN_FONT, ReaderSettings.MAX_FONT)
    }

    suspend fun setLineSpacing(spacing: Float) = store.edit { it[SPACING] = spacing.coerceIn(1.4f, 2.2f) }
    suspend fun setReadingMode(mode: ReadingMode) = store.edit { it[MODE] = mode.name }
    suspend fun setReaderPaper(paper: ReaderPaper) = store.edit { it[PAPER] = paper.name }
    suspend fun setPhrase(phrase: String) = store.edit { it[PHRASE] = phrase }

    /** Adds a phrase of the user's own and chooses it; one already offered is simply chosen. */
    suspend fun addPhrase(text: String) {
        val phrase = CounterSettings.clean(text) ?: return
        store.edit {
            val own = it[PHRASES_OWN]?.split('\n')?.filter(String::isNotBlank).orEmpty()
            if (phrase !in CounterSettings.PHRASES && phrase !in own) {
                it[PHRASES_OWN] = (own + phrase).takeLast(CounterSettings.MAX_OWN).joinToString("\n")
            }
            it[PHRASE] = phrase
        }
    }

    /** Removes one of the user's phrases; if it was the one chosen, 南無阿彌陀佛 is chosen again. Counts made with it stay. */
    suspend fun removePhrase(phrase: String) {
        if (phrase in CounterSettings.PHRASES) return
        store.edit {
            val own = it[PHRASES_OWN]?.split('\n')?.filter(String::isNotBlank).orEmpty()
            it[PHRASES_OWN] = (own - phrase).joinToString("\n")
            if (it[PHRASE] == phrase) it[PHRASE] = CounterSettings.DEFAULT_PHRASE
        }
    }
    suspend fun setDailyGoal(goal: Int) = store.edit { it[GOAL] = goal.coerceIn(0, 1_000_000) }
    suspend fun setVolumeKeys(on: Boolean) = store.edit { it[VOLUME_KEYS] = on }
    suspend fun setHaptics(on: Boolean) = store.edit { it[HAPTICS] = on }
    suspend fun setScript(mode: ScriptMode) = store.edit { it[SCRIPT] = mode.name }
    suspend fun setMonthShowsDaily(on: Boolean) = store.edit { it[MONTH_DAILY] = on }
    suspend fun setAssistantBaseUrl(url: String) = store.edit { it[ASSISTANT_URL] = url.trim() }
    suspend fun setAssistantModel(model: String) = store.edit { it[ASSISTANT_MODEL] = model.trim() }

    private companion object {
        val FONT = intPreferencesKey("reader.font")
        val SPACING = floatPreferencesKey("reader.spacing")
        val MODE = stringPreferencesKey("reader.mode")
        val PAPER = stringPreferencesKey("reader.paper")
        val PHRASE = stringPreferencesKey("counter.phrase")
        val PHRASES_OWN = stringPreferencesKey("counter.phrases")
        val GOAL = intPreferencesKey("counter.goal")
        val VOLUME_KEYS = booleanPreferencesKey("counter.volumeKeys")
        val HAPTICS = booleanPreferencesKey("counter.haptics")
        val SCRIPT = stringPreferencesKey("display.script")
        val MONTH_DAILY = booleanPreferencesKey("journal.monthDaily")
        val ASSISTANT_URL = stringPreferencesKey("assistant.baseUrl")
        val ASSISTANT_MODEL = stringPreferencesKey("assistant.model")
        val QUOTA_NOTICE = stringPreferencesKey("assistant.quota_notice_dismissed")
        val GREETED = stringPreferencesKey("assistant.greeted_on")
        val BORN = booleanPreferencesKey("assistant.born")
        val APP_LOCK = booleanPreferencesKey("privacy.appLock")
        val MEMORY_AUTO = booleanPreferencesKey("assistant.memoryAuto")
        val MEMORY_TIDIED = longPreferencesKey("assistant.memoryTidiedAt")
        val MAIN_THREAD = stringPreferencesKey("assistant.main_thread")
        val BRIEFING = intPreferencesKey("assistant.briefing_at")
        val LUNAR = booleanPreferencesKey("journal.lunar")
        val LUNAR_DAILY = booleanPreferencesKey("journal.lunarDaily")
        val FAST = stringPreferencesKey("journal.fastDays")
        val FAST_EVE = intPreferencesKey("journal.fastEveAt")
    }
}
