package org.foyue.lotus.core

import android.app.LocaleManager
import android.content.Context
import android.content.ContextWrapper
import android.content.res.AssetManager
import android.content.res.Resources
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

/**
 * The one choice the app has over letters (docs/LANGUAGE.md): it settles the interface, the script
 * scripture is shown in, and the language 蓮寶 falls back to. [System] follows the phone, which is
 * what it is until the user chooses otherwise.
 */
enum class AppLanguage(
    /** The tag as `res/xml/locales_config.xml` lists it, so the phone's own language page agrees with ours. */
    val tag: String?,
) {
    System(null),
    Traditional("zh-Hant"),
    Simplified("zh-Hans"),
    English("en");

    companion object {
        /** The language a stored or system tag stands for; anything unknown follows the phone. */
        fun of(tag: String?): AppLanguage {
            if (tag.isNullOrBlank()) return System
            val locale = Locale.forLanguageTag(tag)
            return when {
                locale.language == "en" -> English
                locale.language != "zh" -> System
                locale.script == "Hans" -> Simplified
                locale.script == "Hant" -> Traditional
                locale.country in setOf("TW", "HK", "MO") -> Traditional
                locale.country.isEmpty() -> System
                else -> Simplified
            }
        }
    }
}

/**
 * Where the chosen language is kept and how it is made to count.
 *
 * On Android 13 and later the phone keeps it for us (the per-app language the system settings also
 * show), so the system is the one record of it and a change there and a change here are the same
 * thing. Below 13 there is no such store, so it is kept in a small preferences file of its own —
 * not in [org.foyue.lotus.data.Settings], because resources are loaded long before a suspending
 * read could answer — and every context that loads strings is wrapped in [wrap].
 */
class AppLocale(context: Context) {
    private val app = context.applicationContext
    private val _language = MutableStateFlow(read())

    /** The language in force, as the user chose it (設定 › 顯示 › 語言) or as the system has it. */
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    /** The chosen language's resources, remade when the choice changes. */
    @Volatile private var lettered: Context? = null

    /**
     * One context for everything that reads strings off a screen — notifications, the widget, what
     * is sent to 蓮寶. It may be held for as long as the app lives: its resources are looked up
     * afresh, so a notification posted after the language changed is in the new language.
     */
    private val strings: Context = object : ContextWrapper(app) {
        override fun getResources(): Resources = letteredContext().resources
        override fun getAssets(): AssetManager = letteredContext().assets
    }

    private fun letteredContext(): Context = lettered ?: wrap(app).also { lettered = it }

    fun set(language: AppLanguage) {
        if (language == _language.value) return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // The system recreates whatever is open and remembers the choice itself.
            app.getSystemService(LocaleManager::class.java)?.applicationLocales =
                language.tag?.let { LocaleList.forLanguageTags(it) } ?: LocaleList.getEmptyLocaleList()
        } else {
            store(app).edit { language.tag?.let { putString(KEY, it) } ?: remove(KEY) }
            lettered = null
            applyDefault(app)
        }
        _language.value = language
    }

    /** The context to read strings from off a screen: notifications, the widget, what is sent to 蓮寶. */
    fun strings(): Context = strings

    private fun read(): AppLanguage =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            AppLanguage.of(app.getSystemService(LocaleManager::class.java)?.applicationLocales?.toLanguageTags()?.substringBefore(','))
        } else {
            AppLanguage.of(store(app).getString(KEY, null))
        }

    companion object {
        private const val FILE = "locale"
        private const val KEY = "language"

        /**
         * The file the choice is kept in below Android 13, read off [context] itself.
         *
         * Never off `context.applicationContext`: the first thing to ask for it is
         * `LotusApp.attachBaseContext`, and there the Application does not exist yet, so
         * `getApplicationContext()` is null and reading the file would take the app down before
         * anything of ours runs (0.3.11 did, on Android 12 and below). Any context of the app's
         * reads the same file, as they all share the package's data folder.
         */
        private fun store(context: Context) =
            context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

        /**
         * The same context below Android 13, with the chosen language's resources. On 13 and later
         * the system has already done it, and on either the phone's own language is left alone.
         *
         * This runs before the app has a crash handler or a single screen, so nothing it meets is
         * worth dying for: anything unexpected leaves the context as the phone handed it over.
         */
        fun wrap(context: Context): Context {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return context
            return runCatching {
                val tag = store(context).getString(KEY, null) ?: return context
                val locale = Locale.forLanguageTag(tag)
                val config = Configuration(context.resources.configuration).apply {
                    setLocales(LocaleList(locale))
                    setLayoutDirection(locale)
                }
                context.createConfigurationContext(config)
            }.getOrDefault(context)
        }

        /**
         * Dates, numbers and anything else formatted without a locale of its own follow the choice
         * too. Called as the process starts and again when the choice changes; on 13 and later the
         * system has already set it. As in [wrap], nothing here is worth the app for.
         */
        fun applyDefault(context: Context) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return
            runCatching {
                val tag = store(context).getString(KEY, null)
                // Nothing chosen: the phone's own language, read now rather than remembered, so a
                // change in the system settings while the app runs is not held off by a stale copy.
                // An empty list on a phone that has not said yet: its own default is left alone.
                val phone = Resources.getSystem().configuration.locales.takeIf { !it.isEmpty }?.get(0)
                (tag?.let(Locale::forLanguageTag) ?: phone)?.let(Locale::setDefault)
            }
        }
    }
}
