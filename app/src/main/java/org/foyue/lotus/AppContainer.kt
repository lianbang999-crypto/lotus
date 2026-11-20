package org.foyue.lotus

import org.foyue.lotus.R
import org.foyue.lotus.core.RecordingConsent
import org.foyue.lotus.core.Speaker
import org.foyue.lotus.core.CrashNote
import org.foyue.lotus.feature.reader.ReadAloud
import android.os.SystemClock

import org.foyue.lotus.ask.AskFailure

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
import org.foyue.lotus.assistant.Accounts
import org.foyue.lotus.assistant.AnswerNotice
import org.foyue.lotus.assistant.AssistantEngine
import org.foyue.lotus.assistant.AttachmentStore
import org.foyue.lotus.assistant.LotusService
import org.foyue.lotus.assistant.MemoryOrganizer
import org.foyue.lotus.assistant.ModelEndpoint
import org.foyue.lotus.assistant.OpenAiCompatModel
import org.foyue.lotus.assistant.Prompt
import org.foyue.lotus.assistant.RecordTools
import org.foyue.lotus.assistant.ListenTools
import org.foyue.lotus.assistant.ToolBox
import org.foyue.lotus.core.ChineseScript
import org.foyue.lotus.core.SecretStore
import org.foyue.lotus.core.TimeSource
import org.foyue.lotus.corpus.BookPacks
import org.foyue.lotus.corpus.CorpusStore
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
import org.foyue.lotus.update.installApk
import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/** Manual dependency graph. One instance per process, owned by [LotusApp]. */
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
    val pondSync: org.foyue.lotus.feature.pond.PondSync by lazy { org.foyue.lotus.feature.pond.PondSync(this) }
    val chatJump = org.foyue.lotus.feature.chat.ChatJump()
    val recordingConsent = RecordingConsent(settings.recordingAgreed) { settings.setRecordingAgreed(true) }
    val secrets = SecretStore(appContext)

    val counter: RecitationCounter by lazy { RecitationCounter(database.recitation(), appScope, time) }

    /** A sitting given a length, its bell rung whatever page is open. */
    val sittingTimer: SittingTimer by lazy { SittingTimer(appScope, ring = { ringBell(appContext, settings.counter.first().haptics) }) }

    /** Simplified/traditional tables for display and search; loaded on first use. */
    val script = ChineseScript(open = { appContext.assets.open(it) })

    /** Words held in code, lettered as the interface is (simplified on a phone that reads values-b+zh+Hans). */
    suspend fun interfaceScript() = script.forInterface(appContext.getString(R.string.interface_script) == "Hans")

    val reminders: Reminders by lazy { Reminders(appContext, database.records(), time) }
    val agenda: Agenda by lazy { Agenda(database, corpus, reminders, time, appScope, settings.counter) }
    val briefing: Briefing by lazy { Briefing(appContext, settings, agenda, time, ::interfaceScript) }
    val aboutMe: AboutMe by lazy { AboutMe(database.memories(), time) }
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

    /** The last time the app closed by itself, offered once at the next open and sent only if the user says so. */
    val crashes = CrashNote(java.io.File(appContext.filesDir, "last_crash.txt"))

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

    /** Tells a key of the user's own by its look and proves it at the service it belongs to. */
    val keyFinder: org.foyue.lotus.assistant.KeyFinder by lazy { org.foyue.lotus.assistant.KeyFinder(http) }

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
            .connectTimeout(15, TimeUnit.SECONDS)
            // Answers stream; a quiet minute means the service has stalled.
            .readTimeout(60, TimeUnit.SECONDS)
            .build()
    }

    /** 聽: what can be listened to, from foyue.org. */
    val listenCatalog: ListenCatalog by lazy { ListenCatalog(http, File(appContext.filesDir, "listen/catalog.json")) }

    /** The one player of the 聽 tab. */
    val listenPlayer: ListenPlayer by lazy {
        ListenPlayer(appContext, settings, script = { script.display(settings.script.first()) }, onPlaying = { speaker.stop() })
    }

    /** The 佛號 sung for the fish while the 放生池's pages are open; 聽 playing comes first. */
    val pondChant: org.foyue.lotus.feature.pond.PondChant by lazy {
        org.foyue.lotus.feature.pond.PondChant(appContext) { listenPlayer.state.value.playing }
    }

    /** New versions from the project's site, in the release build only. */
    val updates: Updates by lazy {
        Updates(
            http,
            BuildConfig.VERSION_CODE,
            enabled = !BuildConfig.DEBUG,
            dir = File(appContext.cacheDir, "updates"),
            install = { installApk(appContext, it) },
        )
    }

    /** Every agent: the ones the app ships with, and those the book index lists. */
    val agents: AgentRegistry by lazy { AgentRegistry() }

    private val clients = ConcurrentHashMap<Agent, AskClient>()

    /** The service behind a scripture agent, for its own chats and for 蓮寶 to consult; null for 蓮寶 or an agent no longer listed. */
    private fun scripture(agent: Agent): AskClient? {
        val info = agents.of(agent)
        val kind = info.service ?: return null
        return clients.getOrPut(agent) {
            when (kind) {
                // 文鈔 needs a key: the user's own if they set one, else the proxy asks with the project's.
                ServiceKind.Wenchao -> WenchaoAskClient(http, endpoint = {
                    val own = secrets.get(SecretStore.WENCHAO_KEY)?.takeIf { it.isNotBlank() }
                    when {
                        own != null -> "${info.baseUrl}/api/ai" to own
                        agent == Agent.Wenchao -> "${service.baseUrl}/ask/${agent.id}" to service.token()
                        else -> throw AskFailure(AskFailure.Kind.NeedsKey)
                    }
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
    val readAloud: ReadAloud by lazy { ReadAloud(speaker, appScope) { corpus.article(it) } }

    /** An optional account on the project's service, so credits follow the person, not the phone. */
    val accounts: Accounts by lazy {
        Accounts(
            http, service, accountSession, secrets,
            offline = appContext.getString(R.string.account_offline),
            unavailable = appContext.getString(R.string.account_unavailable),
            say = appContext::getString,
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
    val answerNotice: AnswerNotice by lazy { AnswerNotice(appContext, database.chat(), agents, appScope) }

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
     * (SiliconFlow's SenseVoice, its own free allowance, nothing kept), or straight to SiliconFlow
     * when the user's own key is for it.
     */
    suspend fun transcribe(wav: ByteArray): String {
        val own = secrets.get(SecretStore.MODEL_KEY)?.takeIf { it.isNotBlank() }
            ?.takeIf { settings.assistantBaseUrl.first().ifBlank { OpenAiCompatModel.SILICONFLOW }.trimEnd('/') == OpenAiCompatModel.SILICONFLOW }
        return service.transcribe(wav, own)
    }

    /**
     * Where 蓮寶's questions go (docs/PROMPTS.md): the project's service, which puts the
     * instructions together, paid with the project's key or passed on with the user's own to the
     * service it is for; straight to an address typed by hand, with [OwnPrompt]'s short words.
     */
    private suspend fun assistantEndpoint(): ModelEndpoint {
        val model = settings.assistantModel.first().ifBlank { OpenAiCompatModel.DEFAULT_MODEL }
        val own = secrets.get(SecretStore.MODEL_KEY)?.takeIf { it.isNotBlank() }
        val lotus = service.baseUrl.trimEnd('/') + "/lotus"
        if (own == null) return ModelEndpoint(lotus, model, service.token(), composes = true)
        val base = settings.assistantBaseUrl.first().ifBlank { OpenAiCompatModel.SILICONFLOW }.trim().trimEnd('/')
        if (!OpenAiCompatModel.passedOn(base)) return ModelEndpoint(base, model, own)
        return ModelEndpoint(
            lotus, model, service.token(), composes = true,
            headers = mapOf(OpenAiCompatModel.OWN_KEY_HEADER to own, OpenAiCompatModel.OWN_BASE_HEADER to base),
        )
    }

    /** 蓮寶's model, through [assistantEndpoint]. */
    val model: OpenAiCompatModel by lazy { OpenAiCompatModel(http, endpoint = ::assistantEndpoint) }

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
                    ),
                    // 聽: found, played and stopped on the user's word, as a hand on the player would.
                    ListenTools(listenCatalog, listenPlayer, settings.listenMemory, script::variants),
                ),
            ),
            systemPrompt = { latest ->
                val traditional = script.toTraditional()
                val known = aboutMe.forPrompt(latest) { traditional.convert(it) }
                Prompt.brief(
                    time.now(), agenda.popularTags(), agenda.categoriesNow().map { it.name }, known, agents.scripture, settings.speaking.first(),
                    simplified = appContext.getString(R.string.interface_script) == "Hans",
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
            enabled = { settings.memoryAuto.first() },
            scope = appScope,
            lastTidy = { settings.memoryTidiedAt.first() },
            markTidy = { settings.setMemoryTidiedAt(it) },
            now = { time.now().toInstant().toEpochMilli() },
        )
    }
}

val LocalAppContainer = staticCompositionLocalOf<AppContainer> { error("AppContainer not provided") }
