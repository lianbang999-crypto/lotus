package org.foyue.lotus

import org.foyue.lotus.R
import org.foyue.lotus.core.AppLocale
import org.foyue.lotus.core.LocalVoice
import org.foyue.lotus.core.RecordingConsent
import org.foyue.lotus.core.SherpaVoice
import org.foyue.lotus.core.VoicePack
import org.foyue.lotus.core.Speaker
import org.foyue.lotus.core.CrashNote
import org.foyue.lotus.feature.reader.ReadAloud
import android.os.SystemClock


import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.foyue.lotus.ask.Agent
import org.foyue.lotus.feature.listen.ListenCatalog
import org.foyue.lotus.feature.listen.ListenPlayer
import org.foyue.lotus.ask.AgentRegistry
import org.foyue.lotus.ask.AskClient
import org.foyue.lotus.ask.CitationResolver
import org.foyue.lotus.ask.FoyueAskClient
import org.foyue.lotus.ask.ServiceKind
import org.foyue.lotus.ask.WenchaoAskClient
import org.foyue.lotus.assistant.AccountSession
import org.foyue.lotus.core.ReachLog
import org.foyue.lotus.core.UsageLog
import org.foyue.lotus.assistant.Accounts
import org.foyue.lotus.assistant.AnswerNotice
import org.foyue.lotus.assistant.AssistantEngine
import org.foyue.lotus.assistant.AttachmentStore
import org.foyue.lotus.assistant.Living
import org.foyue.lotus.assistant.LocalAnswer
import org.foyue.lotus.assistant.LotusService
import org.foyue.lotus.assistant.MemoryOrganizer
import org.foyue.lotus.assistant.ModelEndpoint
import org.foyue.lotus.assistant.OpenAiCompatModel
import org.foyue.lotus.assistant.Prompt
import org.foyue.lotus.assistant.ToolPick
import org.foyue.lotus.assistant.RecordTools
import org.foyue.lotus.assistant.ListenTools
import org.foyue.lotus.assistant.ToolBox
import org.foyue.lotus.core.ChineseScript
import org.foyue.lotus.core.Clip
import org.foyue.lotus.core.SecretStore
import org.foyue.lotus.core.TimeSource
import org.foyue.lotus.corpus.BookPacks
import org.foyue.lotus.corpus.CorpusStore
import org.foyue.lotus.core.today
import org.foyue.lotus.data.ScriptMode
import org.foyue.lotus.data.AboutMe
import org.foyue.lotus.data.Backups
import org.foyue.lotus.data.LotusDatabase
import org.foyue.lotus.data.Settings
import org.foyue.lotus.feature.chat.ChatEngine
import org.foyue.lotus.feature.journal.Agenda
import org.foyue.lotus.feature.nianfo.RecitationCounter
import org.foyue.lotus.reminder.Briefing
import org.foyue.lotus.reminder.Reminders
import org.foyue.lotus.update.Updates
import org.foyue.lotus.feature.nianfo.SittingTimer
import org.foyue.lotus.feature.nianfo.ringBell
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** Manual dependency graph. One instance per process, owned by [LotusApp]. */
/** How long a fetch may stay quiet between two reads before it is given up. */
private const val FETCH_QUIET_SECONDS = 20

/** How many of the latest articles read 齋日提醒 looks at. */
private const val EVE_RECENT_READS = 5

class AppContainer(context: Context) {
    val appContext: Context = context.applicationContext
    val time: TimeSource = TimeSource.System

    /** For work that must finish even if the screen that started it goes away. */
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val corpus = CorpusStore(appContext)

    /** Books to download beyond those in the APK. */
    val books: BookPacks by lazy { BookPacks(http, corpus, appContext.cacheDir, onAgents = { agents.listed(it) }) }
    val database: LotusDatabase by lazy { LotusDatabase.open(appContext) }
    val settings = Settings(appContext)

    /** The one language choice (設定 › 顯示 › 語言), and the resources it letters everything with. */
    val locale = AppLocale(appContext)
    val pondSync: org.foyue.lotus.feature.pond.PondSync by lazy { org.foyue.lotus.feature.pond.PondSync(this) }
    val chatJump = org.foyue.lotus.feature.chat.ChatJump()
    val recordingConsent = RecordingConsent(settings.recordingAgreed) { settings.setRecordingAgreed(true) }

    /**
     * The voice pack, where the phone has been given one (設定 › 蓮寶; docs/VOICE-OFFLINE.md): a
     * recording made into words on the phone, so one can speak with no network and nothing is sent.
     */
    val localVoice: LocalVoice by lazy {
        SherpaVoice(VoicePack(http, File(appContext.filesDir, "voice"), appContext.cacheDir), appScope)
    }
    val secrets = SecretStore(appContext)

    val counter: RecitationCounter by lazy { RecitationCounter(database.recitation(), appScope, time) }

    /** A sitting given a length, its bell rung whatever page is open. */
    val sittingTimer: SittingTimer by lazy { SittingTimer(appScope, ring = { ringBell(appContext, settings.counter.first().haptics) }) }

    /** Simplified/traditional tables for display and search; loaded on first use. */
    val script = ChineseScript(open = { appContext.assets.open(it) })

    /** Whether the interface reads simplified characters, which the chosen language settles. */
    fun simplified(): Boolean = locale.strings().getString(R.string.interface_script) == "Hans"

    /** How scripture is lettered: the chosen language's script, since 照原書 is no longer a choice. */
    fun scriptMode(): ScriptMode = if (simplified()) ScriptMode.Simplified else ScriptMode.Traditional

    /** Words held in code, lettered as the interface is (simplified on a phone that reads values-b+zh+Hans). */
    suspend fun interfaceScript() = script.forInterface(simplified())

    val reminders: Reminders by lazy { Reminders(locale.strings(), database.records(), time) }
    val agenda: Agenda by lazy { Agenda(database, corpus, reminders, time, appScope, settings.counter) }
    val briefing: Briefing by lazy { Briefing(locale.strings(), settings, agenda, time, ::interfaceScript, corpus, scripture = { script.display(scriptMode()) }, kept = ::keptForEve) }
    /**
     * What 齋日提醒 may meet on the phone, in 簡體 so the lines' words are found in it: the user's own 功課,
     * today's 定課 that 蓮寶 may read, 關於我, the titles of what was read lately, and 放生 once the pond has
     * had a day. Read on the phone for choosing a line; nothing of it is sent. Never the 功過格 or a diary.
     */
    private suspend fun keptForEve(): String {
        val counter = settings.counter.first()
        val today = time.today()
        val routines = agenda.occurrences(today, today).first()
            .filter { org.foyue.lotus.feature.home.isPractice(it.item) && it.item.aiReadable }.map { it.item.title }
        val memories = database.memories().allNow().map { it.text }
        val read = database.reading().recent(EVE_RECENT_READS).first().map { it.articleId }
            .let { ids -> corpus.titles(ids).values.flatMap { (title, book) -> listOf(title, book) } }
        val pond = if (settings.pond.first().day.days > 0) listOf("放生") else emptyList()
        val words = (counter.own.map(counter::nameOf) + counter.name + routines + memories + read + pond).joinToString("\n")
        return script.display(ScriptMode.Simplified)(words)
    }

    val aboutMe: AboutMe by lazy { AboutMe(database.memories(), time) }
    /** The words left unsent in a conversation's box, on the phone only. */
    val chatDrafts: org.foyue.lotus.feature.chat.ChatDrafts by lazy {
        org.foyue.lotus.feature.chat.ChatDrafts(java.io.File(appContext.filesDir, "chat-drafts.json"))
    }

    /** Files attached in chats, on the phone only. */
    val attachments: AttachmentStore by lazy {
        AttachmentStore(appContext).also { store ->
            // A message a kept snapshot would bring back keeps its files too, or undoing a restore would lose them.
            appScope.launch(Dispatchers.IO) { store.prune(database.chat().userMessageIds().toSet() + backups.attachmentsKept()) }
        }
    }

    /** The photos of diaries and notes, on the phone only. */
    val photos: org.foyue.lotus.data.DiaryPhotos by lazy {
        org.foyue.lotus.data.DiaryPhotos(appContext).also { store ->
            // As with attachments: a page a kept snapshot would bring back keeps its photos.
            appScope.launch(Dispatchers.IO) { store.prune(database.records().ids().toSet() + backups.photosKept()) }
        }
    }

    /** The last time the app closed by itself: sent by itself while 幫助改進蓮寶 is on, and offered once at the next open. */
    val crashes = CrashNote(java.io.File(appContext.filesDir, "last_crash.txt"))

    /** How the app is used, counted on the phone by day (docs/INSIGHT.md); [reportUsage] sends it. */
    val usage: UsageLog by lazy { UsageLog(File(appContext.filesDir, "usage.json"), { java.time.LocalDate.now().toString() }) }
    private val reporting = java.util.concurrent.atomic.AtomicBoolean(false)

    /**
     * During the beta, always: a crash not yet sent goes now, and the kept days of use (with the counts read from the
     * database: records made by kind, questions by agent, each day's whole recitation) at most every few hours.
     * Never what a record, a conversation or the 功過格 holds. A failure is simply tried at the next chance.
     */
    fun reportUsage(force: Boolean = false) {
        if (!reporting.compareAndSet(false, true)) return
        appScope.launch(Dispatchers.IO) {
            try {
                val about = org.foyue.lotus.assistant.FeedbackAbout(
                    BuildConfig.VERSION_NAME, "Android ${android.os.Build.VERSION.RELEASE}",
                    "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".trim(),
                )
                crashes.unsent()?.let { trace -> runCatching { service.crash(trace, about) }.onSuccess { crashes.markSent() } }
                val now = System.currentTimeMillis()
                if (!force && now - settings.usageSentAt.first() < USAGE_EVERY_MS) return@launch
                usage.save()
                val days = usage.snapshot().mapValues { it.value.toMutableMap() }.toMutableMap()
                val recited = mutableMapOf<String, Int>()
                val first = java.time.LocalDate.now().minusDays(UsageLog.DAYS.toLong() - 1)
                val from = first.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
                val db = database.openHelper.readableDatabase
                fun read(sql: String, vararg args: Any, each: (String, String, Int) -> Unit) {
                    db.query(sql, args).use { c -> while (c.moveToNext()) each(c.getString(0), c.getString(1), c.getInt(2)) }
                }
                // Records made, by kind; the 功過格's beans and reflections are left out, as they are the user's own.
                read(
                    "SELECT date(createdAt / 1000, 'unixepoch', 'localtime'), type, COUNT(*) FROM record " +
                        "WHERE createdAt >= ? AND type NOT IN ('merit', 'fault', 'reflection') GROUP BY 1, 2", from,
                ) { day, type, n -> days.getOrPut(day) { mutableMapOf() }["made:$type"] = n }
                read(
                    "SELECT date(m.createdAt / 1000, 'unixepoch', 'localtime'), t.agent, COUNT(*) FROM chat_message m " +
                        "JOIN chat_thread t ON t.id = m.threadId WHERE m.fromUser = 1 AND m.createdAt >= ? GROUP BY 1, 2", from,
                ) { day, agent, n -> UsageLog.keyOf("asked", agent)?.let { days.getOrPut(day) { mutableMapOf() }[it] = n } }
                read("SELECT day, '', SUM(count) FROM recitation_session WHERE day >= ? GROUP BY day", first.toString()) { day, _, n ->
                    if (n > 0) recited[day] = n
                }
                service.usage(days, recited, usageProps(about))
                settings.setUsageSentAt(now)
            } catch (_: Exception) {
                // Tried again at the next open or leaving.
            } finally {
                reporting.set(false)
            }
        }
    }

    /** A report of use goes at most this often; a crash goes at once. */
    private val USAGE_EVERY_MS = 4 * 3600_000L

    /** The phone and how the app is set on it: what the admin page's shares are made of. */
    private suspend fun usageProps(about: org.foyue.lotus.assistant.FeedbackAbout): Map<String, String> {
        val res = appContext.resources
        val config = res.configuration
        val reader = settings.reader.first()
        return buildMap {
            put("version", about.version)
            put("android", android.os.Build.VERSION.SDK_INT.toString())
            put("brand", android.os.Build.MANUFACTURER.take(40))
            put("model", android.os.Build.MODEL.take(60))
            put("locale", config.locales[0].toLanguageTag())
            put("interface", locale.strings().getString(R.string.interface_script))
            put("fontScale", "%.2f".format(java.util.Locale.ROOT, config.fontScale))
            put("screenDp", "${config.screenWidthDp}x${config.screenHeightDp}")
            put("dark", ((config.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES).toString())
            put("look", settings.appLook.first())
            put("language", locale.language.value.name)
            put("journalView", settings.journalView.first())
            put("practiceModules", settings.practiceModules.first().joinToString("+"))
            put("reader.font", reader.font.name)
            put("reader.paper", reader.paper.name)
            put("reader.mode", reader.mode.name)
            put("reader.size", reader.fontSize.toString())
            put("signedIn", accounts.signedIn.toString())
            // Where this copy came from: the site's APK or Google Play's, and the app that installed it (a browser,
            // WeChat, a store), the channel the project wants to know; a package's name, nothing of the person.
            put("store", BuildConfig.STORE)
            installerOf()?.let { put("installer", it.take(80)) }
        }
    }

    private fun installerOf(): String? = runCatching {
        val pm = appContext.packageManager
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            pm.getInstallSourceInfo(appContext.packageName).let { it.initiatingPackageName ?: it.installingPackageName }
        } else {
            @Suppress("DEPRECATION") // The only way to ask before Android 11.
            pm.getInstallerPackageName(appContext.packageName)
        }
    }.getOrNull()

    val backups: Backups by lazy { Backups(appContext, { database }, { time.now().toInstant().toEpochMilli() }) }

    /** The signed-in account's session, added to every request to the project's service. */
    private val serviceHost = LotusService.BASE_URL.toHttpUrl().host
    private val accountSession = AccountSession(serviceHost)

    /** The times the service could not be reached (docs/PROMPTS.md); counts only. */
    private val reachLog by lazy { ReachLog(File(appContext.filesDir, "reach.txt")) { java.time.LocalDate.now().toString() } }
    private val telling = java.util.concurrent.atomic.AtomicBoolean(false)

    /** The kind of network the phone is on, or null with none: offline is no failure of the service's. */
    private fun networkKind(): String? {
        val cm = appContext.getSystemService(android.net.ConnectivityManager::class.java) ?: return null
        val caps = cm.getNetworkCapabilities(cm.activeNetwork ?: return null) ?: return null
        if (!caps.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET)) return null
        return when {
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) -> "mobile"
            else -> "other"
        }
    }

    /** Once the service has answered, what was counted while it could not be reached goes to it, once. */
    private fun tellReach() {
        if (!reachLog.waiting() || !telling.compareAndSet(false, true)) return
        appScope.launch {
            val days = reachLog.take()
            try {
                service.reach(days)
            } catch (e: Exception) {
                reachLog.putBack(days)
            } finally {
                telling.set(false)
            }
        }
    }

    private val http: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .addInterceptor(accountSession.interceptor)
            // The app's version, to the project's service alone, so its numbers can say which versions are in use;
            // and the times it could not be reached, told once it can be.
            .addInterceptor { chain ->
                val r = chain.request()
                if (r.url.host != serviceHost) return@addInterceptor chain.proceed(r)
                val response = try {
                    chain.proceed(r.newBuilder().header("x-lotus-version", BuildConfig.VERSION_NAME).build())
                } catch (e: java.io.IOException) {
                    if (ReachLog.unreached(e)) networkKind()?.let(reachLog::missed)
                    throw e
                }
                if (!r.url.encodedPath.endsWith("/reach")) tellReach()
                response
            }
            // What is fetched (credits, the 聽 catalog, a new version, a pull of sync) is answered at once or not at all, so
            // twenty quiet seconds end it rather than a minute of 載入中. The wait is between two reads, never the whole,
            // so a download as long as an APK is not cut while it comes. Questions are sent, never fetched, and keep
            // their minute, as a model may think a while before its first word.
            .addInterceptor { chain ->
                val r = chain.request()
                if (r.method == "GET") chain.withReadTimeout(FETCH_QUIET_SECONDS, TimeUnit.SECONDS).proceed(r) else chain.proceed(r)
            }
            .connectTimeout(15, TimeUnit.SECONDS)
            // Answers stream; a quiet minute means the service has stalled.
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    /** 聽: what can be listened to, from foyue.org. */
    val listenCatalog: ListenCatalog by lazy { ListenCatalog(http, File(appContext.filesDir, "listen/catalog.json")) }

    /** The one player of the 聽 tab. */
    val listenPlayer: ListenPlayer by lazy {
        ListenPlayer(appContext, settings, script = { script.display(scriptMode()) }, onPlaying = { speaker.stop() })
    }

    /** The 佛號 sung for the fish while the 放生池's pages are open; 聽 playing comes first. */
    val pondChant: org.foyue.lotus.feature.pond.PondChant by lazy {
        org.foyue.lotus.feature.pond.PondChant(appContext) { listenPlayer.state.value.playing }
    }

    /** New versions from the project's site, in the site's release build only: Google Play updates its own. */
    val updates: Updates by lazy {
        Updates(
            http,
            BuildConfig.VERSION_CODE,
            enabled = !BuildConfig.DEBUG && org.foyue.lotus.store.Flavor.UPDATES_ITSELF,
            dir = File(appContext.cacheDir, "updates"),
            install = { org.foyue.lotus.store.Flavor.install(appContext, it) },
            unmetered = { appContext.getSystemService(android.net.ConnectivityManager::class.java)?.isActiveNetworkMetered == false },
            setAside = { settings.updateSetAside.first() },
        )
    }

    /** Google Play's billing, in Google Play's build; null in the site's, which pays on Waffo's page (docs/PLAY.md). */
    val billing: org.foyue.lotus.store.StoreBilling? by lazy { org.foyue.lotus.store.Flavor.billing(this) }

    /** Every agent: the ones the app ships with, and those the book index lists. */
    val agents: AgentRegistry by lazy { AgentRegistry() }

    private val clients = ConcurrentHashMap<Agent, AskClient>()

    /** The service behind a scripture agent, for its own chats and for 蓮寶 to consult; null for 蓮寶 or an agent no longer listed. */
    private fun scripture(agent: Agent): AskClient? {
        val info = agents.of(agent)
        val kind = info.service ?: return null
        return clients.getOrPut(agent) {
            when (kind) {
                // 文鈔 needs a key, and it is the project's: the question goes through the service's own
                // door, which holds it. A key of the user's own was taken out (2026-12-08), and one left
                // on a phone by an older version is not read but deleted ([forgetOwnKeys]), so a phone
                // that asked with its own key goes on asking here with nothing asked of the user.
                ServiceKind.Wenchao -> WenchaoAskClient(http, endpoint = {
                    "${service.baseUrl}/ask/${agent.id}" to service.token()
                })
                // 大安 is open, but asked through the proxy so that its questions are counted in credits too.
                ServiceKind.Foyue -> FoyueAskClient(http, baseUrl = info.baseUrl, proxy = if (agent == Agent.Daan) {
                    { "${service.baseUrl}/ask/${agent.id}" to service.token() }
                } else null)
            }
        }
    }

    /** Reads answers aloud with the phone's own voice. */
    val speaker: Speaker by lazy {
        // A recording 蓮寶 has just started goes under its voice; any other stops for it.
        Speaker(appContext) { listenPlayer.speakOver() }.also { s ->
            appScope.launch { s.speaking.collect { if (it == null) listenPlayer.spoken() } }
            // The pace the reader set: it holds for every reading, not only the one it was changed on.
            appScope.launch { settings.reader.map { it.speakRate }.distinctUntilChanged().collect(s::setRate) }
        }
    }

    /** Reading a whole article aloud in the reader, carried on into the next one. */
    val readAloud: ReadAloud by lazy {
        ReadAloud(speaker, appScope) { corpus.article(it) }.also { org.foyue.lotus.feature.reader.ReadAloudService.follow(appContext, it, appScope) }
    }

    /** An optional account on the project's service, so credits follow the person, not the phone. */
    val accounts: Accounts by lazy {
        Accounts(
            http, service, accountSession, secrets,
            offline = appContext.getString(R.string.account_offline),
            unavailable = appContext.getString(R.string.account_unavailable),
            say = appContext::getString,
            sayWith = { id, value -> appContext.getString(id, value) },
            dataKey = { login, old -> sync.dataKeyFor(login, old) },
        )
    }

    /** Encrypted sync of the user's rows and shared settings through the account's vault (docs/SYNC.md). */
    val sync: org.foyue.lotus.sync.SyncEngine by lazy {
        org.foyue.lotus.sync.SyncEngine(
            database = database,
            vault = org.foyue.lotus.sync.ServiceVault(http, service.baseUrl, install = { service.token() }),
            secrets = secrets,
            sharedNames = settings.sharedNames,
            sharedSettings = settings::shared,
            putSettings = settings::putShared,
            signedIn = { accounts.signedIn },
            accountNames = { accounts.account.value?.let { listOfNotNull(it.email, it.phone) } },
            wrapKey = accounts::wrapKey,
            device = { org.foyue.lotus.data.SyncDevice.id(appContext) },
            dir = org.foyue.lotus.data.SyncDevice.dir(appContext),
            scope = appScope,
            changed = { tables -> if ("record" in tables) runCatching { reminders.rescheduleAll() } },
            shelves = listOf(
                org.foyue.lotus.sync.FolderShelf("photo", java.io.File(appContext.filesDir, org.foyue.lotus.data.DiaryPhotos.FOLDER), org.foyue.lotus.data.DiaryPhotos.NAME) { id ->
                    exists("SELECT 1 FROM record WHERE id = ?", id)
                },
                org.foyue.lotus.sync.FolderShelf("attachment", java.io.File(appContext.filesDir, "attachments"), org.foyue.lotus.sync.FolderShelf.ATTACHED) { id ->
                    exists("SELECT 1 FROM chat_message WHERE id = ?", id)
                },
                org.foyue.lotus.sync.OwnBookShelf({ corpus.packDir }, corpus),
            ),
            mayTransfer = {
                val metered = appContext.getSystemService(android.net.ConnectivityManager::class.java)?.isActiveNetworkMetered != false
                !metered || settings.syncFilesOnMobile.first()
            },
        )
    }

    private fun exists(sql: String, id: String): Boolean =
        database.openHelper.readableDatabase.query(sql, arrayOf(id)).use { it.moveToFirst() }

    /** A note when an answer is ready while the app is off the screen; `LotusApp` tells it which. */
    val answerNotice: AnswerNotice by lazy { AnswerNotice(locale.strings(), database.chat(), agents, appScope) }

    val chat: ChatEngine by lazy {
        ChatEngine(
            dao = database.chat(),
            clients = ::scripture,
            resolver = CitationResolver(corpus),
            scope = appScope,
            time = time,
            onDone = { answerNotice.settled(it) },
        )
    }

    /** The project's model service, with a daily allowance per install. */
    val service: LotusService by lazy {
        LotusService(
            http,
            load = { secrets.get(SecretStore.INSTALL_TOKEN) },
            save = { secrets.put(SecretStore.INSTALL_TOKEN, it) },
        )
    }

    /**
     * A recording made into words, for [org.foyue.lotus.core.Ear]: through the project's service
     * (SiliconFlow's SenseVoice, its own free allowance, nothing kept).
     */
    suspend fun transcribe(wav: ByteArray): String = service.transcribe(wav)

    /**
     * Where 蓮寶's questions go (docs/PROMPTS.md): the project's service, which holds the key that
     * pays for the model and puts the instructions together from the brief. There is nowhere else:
     * the words are not in the app, so a question has to go through the door that has them.
     */
    private suspend fun assistantEndpoint(): ModelEndpoint =
        ModelEndpoint(service.baseUrl.trimEnd('/') + "/lotus", OpenAiCompatModel.DEFAULT_MODEL, service.token())

    /**
     * 蓮寶's model, through [assistantEndpoint]. Each round's time to its first word and to its last is
     * counted in buckets, which is how the chat's own speed is measured at all (docs/PERFORMANCE.md).
     */
    val model: OpenAiCompatModel by lazy {
        OpenAiCompatModel(
            http,
            endpoint = ::assistantEndpoint,
            timed = { kind, first, last, wroteNothing -> usage.round(kind, first, last, tools = wroteNothing) },
        )
    }

    /**
     * The passages the phone's own search already found for a 請教 ([PromptBrief.found]): three at
     * most, each a pointer 蓮寶 can read with `read_passage`, so the round that would have gone on
     * `search_corpus` is saved. Nothing for any other kind of question, and nothing when the search
     * finds nothing — an empty section would only be noise.
     */
    private suspend fun passagesFor(latest: String): List<String> {
        if (!ToolPick.asksScripture(latest)) return emptyList()
        val hits = runCatching {
            corpus.search(latest, FOUND_LIMIT, variants = script.variants(latest), titleLimit = 1, withOwn = false)
        }.getOrDefault(emptyList())
        return hits.filter { it.paragraph != null }.take(FOUND_LINES).map { h ->
            "〈${h.articleTitle}〉《${h.bookTitle}》 articleId=${h.articleId} paragraph=${h.paragraph} — " +
                Clip.to(h.snippet.replace(Regex("\\s+"), " ").trim(), FOUND_EXCERPT)
        }
    }

    /** The questions the phone answers by itself, with no model (docs/PERFORMANCE.md 聊天的延遲). */
    private val localAnswer: LocalAnswer by lazy {
        LocalAnswer(agenda, database, settings.counter, time) { id, args -> appContext.getString(id, *args.toTypedArray()) }
    }

    /** 實況: what the phone itself knows of the user, for every brief (docs/AGENT.md 記憶). */
    val living: Living by lazy { Living(agenda, database, corpus, settings.counter, time) }

    val assistant: AssistantEngine by lazy {
        AssistantEngine(
            dao = database.chat(),
            model = model,
            tools = ToolBox(
                listOf(
                    RecordTools(
                        agenda, database, agents, ::scripture, CitationResolver(corpus), time,
                        searchBooks = { text, limit -> corpus.search(text, limit, variants = script.variants(text), titleLimit = 2, withOwn = false) },
                        // A passage read word for word, to be quoted or read out; a book of the user's
                        // own is left out of 蓮寶's reach, as it is left out of its search.
                        readArticle = { id -> corpus.article(id)?.takeIf { it.book.collectionId != CorpusStore.OWN } },
                        // Through the project's service, whoever's model answers: the search key is the project's.
                        web = service,
                        counter = settings.counter,
                        // The one writer of counts, so a count 蓮寶 is told goes in exactly as a tap does.
                        counts = counter,
                        variants = script::variants,
                        // 讓蓮寶了解我: off, it is given no tool that reads the user's records.
                        knowsMe = { settings.knowsMe.first() },
                    ),
                    // 聽: found, played and stopped on the user's word, as a hand on the player would.
                    ListenTools(listenCatalog, listenPlayer, settings.listenMemory, script::variants),
                ),
            ),
            systemPrompt = { latest ->
                // 讓蓮寶了解我 settles both of these at once: off, 蓮寶 is sent neither what it was
                // told about the user nor what the phone knows of them.
                val knows = settings.knowsMe.first()
                val traditional = script.toTraditional()
                val known = if (knows) aboutMe.forPrompt(latest) { traditional.convert(it) } else emptyList()
                // A 請教 is helped by how the user practises and what they read, and only cluttered
                // by how many to-dos are left; every other question wants the whole 實況.
                val asking = ToolPick.asksScripture(latest)
                val much = if (asking) Living.Much.Practice else Living.Much.All
                Prompt.brief(
                    time.now(), agenda.popularTags(), agenda.categoriesNow().map { it.name }, known, agents.scripture, settings.speaking.first(),
                    living = if (knows) living.lines(much) else emptyList(),
                    // A 請教 would have spent its first round on search_corpus; the phone's own search
                    // takes milliseconds, so it is done here and the round is saved.
                    found = passagesFor(latest),
                    asking = asking,
                    simplified = simplified(),
                    english = locale.strings().getString(R.string.interface_language) == "en",
                )
            },
            scope = appScope,
            time = time,
            onAnswered = memoryOrganizer::afterAnswer,
            // Greetings and thanks, on the service's small model and its own free allowance.
            small = OpenAiCompatModel(
                http,
                endpoint = ::assistantEndpoint,
                headers = mapOf(OpenAiCompatModel.PURPOSE_HEADER to "chat"),
            ),
            attachments = attachments,
            onSettled = { thread, waiting -> answerNotice.settled(thread, waiting) },
            // 「這週有什麼事？」「這個月念了多少佛？」: the answer is already here, so no request is made.
            answeredHere = { text -> localAnswer.of(text) },
        )
    }

    /**
     * Keeps 關於我 from the user's own words. Through the project's service it is counted
     * apart from the user's questions, on a small free model the service picks; with the
     * user's own key it uses their model.
     */
    val memoryOrganizer: MemoryOrganizer by lazy {
        MemoryOrganizer(
            chats = database.chat(),
            aboutMe = aboutMe,
            model = OpenAiCompatModel(
                http,
                endpoint = ::assistantEndpoint,
                headers = mapOf(OpenAiCompatModel.PURPOSE_HEADER to "memory"),
            ),
            enabled = { settings.knowsMe.first() },
            // For the weekly tidy only: a memory that says no more than the phone already shows goes.
            living = { living.lines() },
            scope = appScope,
            lastTidy = { settings.memoryTidiedAt.first() },
            markTidy = { settings.setMemoryTidiedAt(it) },
            now = { time.now().toInstant().toEpochMilli() },
        )
    }

    private companion object {
        /** How wide the phone's own search goes before a 請教, and how much of it is passed on. */
        const val FOUND_LIMIT = 6
        const val FOUND_LINES = 3
        const val FOUND_EXCERPT = 90
    }
}

val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer not provided") }
