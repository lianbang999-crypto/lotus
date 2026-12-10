package org.foyue.lotus

import android.annotation.SuppressLint
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import org.foyue.lotus.ui.theme.AppLook
import org.foyue.lotus.ask.Agent
import android.content.Context
import android.content.Intent
import android.content.pm.ShortcutInfo
import android.content.pm.ShortcutManager
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import org.foyue.lotus.core.AppLocale
import org.foyue.lotus.core.LocalVolumeKeys
import org.foyue.lotus.core.VolumeKeys
import org.foyue.lotus.share.ShareLinks
import org.foyue.lotus.share.Shared
import org.foyue.lotus.ui.LotusRoot
import org.foyue.lotus.ui.theme.LotusTheme

/** Called by the first page once it has something to show, so the launch screen may go. */
val LocalLaunchReady = staticCompositionLocalOf<() -> Unit> { {} }

class MainActivity : ComponentActivity() {
    private val volumeKeys = VolumeKeys()

    /** The pages are in the chosen language (設定 › 顯示 › 語言); below Android 13 nothing else would do it. */
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(AppLocale.wrap(newBase))
    }

    /** The first page is ready to be seen. */
    @Volatile private var ready = false

    /** A journal day to open, from a tapped reminder; cleared once shown. */
    private val openDay = mutableStateOf<String?>(null)

    /** An article to read, from 齋日提醒's 開示; cleared once shown. */
    private val openArticle = mutableStateOf<ArticleLink?>(null)

    /** A conversation whose answer note was tapped: thread id and agent id; cleared once shown. */
    private val openThread = mutableStateOf<Pair<String, String>?>(null)

    /** Text chosen or shared in another app, to ask 蓮寶 about; cleared once shown. */
    private val askText = mutableStateOf<String?>(null)

    /** The long press on the app's icon asked for the counter; cleared once shown. */
    private val openCounter = mutableStateOf(false)

    /** The playing note was tapped: the player; cleared once shown. */
    private val openListen = mutableStateOf(false)

    /** 回到蓮寶 on the site's page after paying: 商店; cleared once shown. */
    private val openShop = mutableStateOf(false)

    /** A poster's QR code or a shared link: what it leads to, opened here; cleared once shown. */
    private val openShared = mutableStateOf<Shared?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as LotusApp).container
        holdLaunchScreen()
        if (savedInstanceState == null) {
            openDay.value = intent.getStringExtra(EXTRA_OPEN_DAY)
            openArticle.value = articleOf(intent)
            openThread.value = threadOf(intent)
            askText.value = askTextOf(intent)
            openCounter.value = intent.getBooleanExtra(EXTRA_OPEN_COUNTER, false)
            openListen.value = intent.getBooleanExtra(EXTRA_OPEN_LISTEN, false)
            openShop.value = paidLink(intent)
            openShared.value = sharedLink(intent)
        }
        // A call to the system that need not hold up the first frame.
        container.appScope.launch { publishShortcut(applicationContext) }
        setContent {
            // The look chosen in 設定 › 顯示; read before the first frame, so a 敦煌 phone never opens white. Read once:
            // as an initial value it would otherwise be read again, blocking, whenever this recomposes.
            val firstLook = remember { runBlocking { container.settings.appLook.first() } }
            val lookKey by container.settings.appLook.collectAsState(initial = firstLook)
            LotusTheme(look = AppLook.of(lookKey)) {
                CompositionLocalProvider(
                    LocalAppContainer provides container,
                    LocalVolumeKeys provides volumeKeys,
                    LocalLaunchReady provides { ready = true },
                ) {
                    LotusRoot(
                        onExit = ::finish,
                        openDay = openDay.value,
                        onDayOpened = { openDay.value = null },
                        openArticle = openArticle.value,
                        onArticleOpened = { openArticle.value = null },
                        openThread = openThread.value,
                        onThreadOpened = { openThread.value = null },
                        askText = askText.value,
                        onAskOpened = { askText.value = null },
                        openCounter = openCounter.value,
                        onCounterOpened = { openCounter.value = false },
                        openListen = openListen.value,
                        onListenOpened = { openListen.value = false },
                        openShop = openShop.value,
                        onShopOpened = { openShop.value = false },
                        openShared = openShared.value,
                        onSharedOpened = { openShared.value = null },
                    )
                }
            }
        }
    }

    /**
     * As in Muse, the launch screen stays until the first page can be drawn whole, then
     * fades into it: no blank page in between. It never waits longer than [HOLD_MAX_MS].
     */
    private fun holdLaunchScreen() {
        val from = SystemClock.uptimeMillis()
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                val go = ready || SystemClock.uptimeMillis() - from > HOLD_MAX_MS
                if (go) content.viewTreeObserver.removeOnPreDrawListener(this)
                return go
            }
        })
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            splashScreen.setOnExitAnimationListener { view ->
                view.animate().alpha(0f).setDuration(LAUNCH_FADE_MS).withEndAction { view.remove() }.start()
            }
        }
    }

    private fun articleOf(intent: Intent): ArticleLink? = intent.getStringExtra(EXTRA_OPEN_ARTICLE)?.let { id ->
        ArticleLink(id, intent.getIntExtra(EXTRA_OPEN_PARAGRAPH, -1).takeIf { it >= 0 }, intent.getStringExtra(EXTRA_ASK_WORDS))
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_OPEN_DAY)?.let { openDay.value = it }
        articleOf(intent)?.let { openArticle.value = it }
        threadOf(intent)?.let { openThread.value = it }
        askTextOf(intent)?.let { askText.value = it }
        if (intent.getBooleanExtra(EXTRA_OPEN_COUNTER, false)) openCounter.value = true
        if (intent.getBooleanExtra(EXTRA_OPEN_LISTEN, false)) openListen.value = true
        if (paidLink(intent)) openShop.value = true
        sharedLink(intent)?.let { openShared.value = it }
    }

    /** lotus.foyue.org/s?… from a poster or a link, or the site's lotus://s?…; anything else is no link of ours. */
    private fun sharedLink(intent: Intent): Shared? =
        if (intent.action == Intent.ACTION_VIEW) ShareLinks.parse(intent.dataString) else null

    /** lotus://paid, the site's way back after a payment. */
    private fun paidLink(intent: Intent): Boolean =
        intent.action == Intent.ACTION_VIEW && intent.data?.scheme == "lotus" && intent.data?.host == "paid"

    private fun threadOf(intent: Intent): Pair<String, String>? {
        val thread = intent.getStringExtra(EXTRA_OPEN_THREAD) ?: return null
        return thread to (intent.getStringExtra(EXTRA_OPEN_AGENT) ?: Agent.Lotus.id)
    }

    /** What to ask 蓮寶 about; empty when it was called up as the phone's assistant, with nothing yet to ask. */
    private fun askTextOf(intent: Intent): String? = if (intent.action == Intent.ACTION_ASSIST) "" else sharedText(
        action = intent.action,
        type = intent.type,
        processText = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT),
        sendText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT),
    )

    // Overriding an Activity's own dispatch, as any Activity may; androidx marks ComponentActivity's
    // override as its own library's, which lint reads as a call across libraries.
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        volumeKeys.dispatch(event) || super.dispatchKeyEvent(event)

    companion object {
        /** One entry on the long press of the app's icon, straight to the counter. A launcher may refuse it; nothing rests on it. */
        fun publishShortcut(app: android.content.Context) {
            runCatching {
                val open = Intent(Intent.ACTION_VIEW, null, app, MainActivity::class.java).putExtra(EXTRA_OPEN_COUNTER, true)
                val counter = ShortcutInfo.Builder(app, SHORTCUT_COUNTER)
                    .setShortLabel(app.getString(R.string.shortcut_counter))
                    .setIcon(Icon.createWithResource(app, R.drawable.ic_shortcut_counter))
                    .setIntent(open)
                    .build()
                app.getSystemService(ShortcutManager::class.java)?.dynamicShortcuts = listOf(counter)
            }
        }

        const val EXTRA_OPEN_DAY = "org.foyue.lotus.OPEN_DAY"
        const val EXTRA_OPEN_ARTICLE = "org.foyue.lotus.OPEN_ARTICLE"
        /** The paragraph of [EXTRA_OPEN_ARTICLE] to open at, when there is one. */
        const val EXTRA_OPEN_PARAGRAPH = "org.foyue.lotus.OPEN_PARAGRAPH"
        /** Words of [EXTRA_OPEN_ARTICLE] to take to 蓮寶 as a quote, instead of opening the reader. */
        const val EXTRA_ASK_WORDS = "org.foyue.lotus.ASK_WORDS"
        const val EXTRA_OPEN_THREAD = "org.foyue.lotus.OPEN_THREAD"
        const val EXTRA_OPEN_AGENT = "org.foyue.lotus.OPEN_AGENT"
        const val EXTRA_OPEN_COUNTER = "org.foyue.lotus.OPEN_COUNTER"
        const val EXTRA_OPEN_LISTEN = "org.foyue.lotus.OPEN_LISTEN"
        private const val SHORTCUT_COUNTER = "counter"

        private const val HOLD_MAX_MS = 1_000L
        private const val LAUNCH_FADE_MS = 220L

        /** As much as a question can carry; a longer selection is cut, never refused. */
        const val MAX_ASK_TEXT = 2_000

        /**
         * The text another app hands over: chosen in its selection menu (PROCESS_TEXT) or
         * shared as plain text (SEND). Blank text is nothing to ask about.
         */
        fun sharedText(action: String?, type: String?, processText: CharSequence?, sendText: CharSequence?): String? {
            val text = when (action) {
                Intent.ACTION_PROCESS_TEXT -> processText
                Intent.ACTION_SEND -> sendText.takeIf { type == null || type.startsWith("text/") }
                else -> null
            }
            return text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.take(MAX_ASK_TEXT)
        }
    }
}

/** An article to open from a notification: at [paragraph] in the reader, or, with [ask], its words taken to 蓮寶. */
data class ArticleLink(val articleId: String, val paragraph: Int? = null, val ask: String? = null)
