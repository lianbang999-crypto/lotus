package org.foyue.lotus

import org.foyue.lotus.ask.Agent
import android.app.KeyguardManager
import android.content.Intent
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import org.foyue.lotus.core.AppLock
import org.foyue.lotus.ui.LockScreen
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
import androidx.compose.runtime.staticCompositionLocalOf
import org.foyue.lotus.core.LocalVolumeKeys
import org.foyue.lotus.core.VolumeKeys
import org.foyue.lotus.ui.LotusRoot
import org.foyue.lotus.ui.theme.LotusTheme

/** Called by the first page once it has something to show, so the launch screen may go. */
val LocalLaunchReady = staticCompositionLocalOf<() -> Unit> { {} }

class MainActivity : ComponentActivity() {
    private val volumeKeys = VolumeKeys()

    /** The first page is ready to be seen. */
    @Volatile private var ready = false

    /** A journal day to open, from a tapped reminder; cleared once shown. */
    private val openDay = mutableStateOf<String?>(null)

    /** A conversation whose answer note was tapped: thread id and agent id; cleared once shown. */
    private val openThread = mutableStateOf<Pair<String, String>?>(null)

    /** Text chosen or shared in another app, to ask 蓮寶 about; cleared once shown. */
    private val askText = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as LotusApp).container
        holdLaunchScreen()
        // With App 鎖 on, the recent-apps view shows no picture of the journal.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            lifecycleScope.launch { container.settings.appLock.collect { setRecentsScreenshotEnabled(!it) } }
        }
        if (savedInstanceState == null) {
            openDay.value = intent.getStringExtra(EXTRA_OPEN_DAY)
            openThread.value = threadOf(intent)
            askText.value = askTextOf(intent)
        }
        setContent {
            LotusTheme {
                CompositionLocalProvider(
                    LocalAppContainer provides container,
                    LocalVolumeKeys provides volumeKeys,
                    LocalLaunchReady provides { ready = true },
                ) {
                    // Locked, the app is not composed at all; what reminders or other apps handed over waits.
                    when (container.appLock.state.collectAsState().value) {
                        AppLock.State.Unknown -> Unit
                        AppLock.State.Locked -> LockScreen(onUnlock = ::askOwner)
                        AppLock.State.Open -> LotusRoot(
                            onExit = ::finish,
                            openDay = openDay.value,
                            onDayOpened = { openDay.value = null },
                            openThread = openThread.value,
                            onThreadOpened = { openThread.value = null },
                            askText = askText.value,
                            onAskOpened = { askText.value = null },
                        )
                    }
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

    /** The screen lock asked for on phones older than Android 10, which have no prompt that also takes it. */
    private val confirmCredential = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == RESULT_OK) (application as LotusApp).container.appLock.unlock()
    }

    /**
     * Asks the phone whether this is its owner: fingerprint or face, or the screen lock instead.
     * A phone whose screen lock was taken away cannot say, so 蓮寶 opens rather than shutting its owner out.
     */
    private fun askOwner() {
        val lock = (application as LotusApp).container.appLock
        val keyguard = getSystemService(KeyguardManager::class.java)
        if (keyguard == null || !keyguard.isDeviceSecure) {
            lock.unlock()
            return
        }
        val title = getString(R.string.lock_prompt)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val prompt = BiometricPrompt.Builder(this).setTitle(title).apply {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
                } else {
                    @Suppress("DEPRECATION")
                    setDeviceCredentialAllowed(true)
                }
            }.build()
            prompt.authenticate(CancellationSignal(), mainExecutor, object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = lock.unlock()
            })
        } else {
            @Suppress("DEPRECATION")
            keyguard.createConfirmDeviceCredentialIntent(title, null)?.let(confirmCredential::launch) ?: lock.unlock()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_OPEN_DAY)?.let { openDay.value = it }
        threadOf(intent)?.let { openThread.value = it }
        askTextOf(intent)?.let { askText.value = it }
    }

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

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        volumeKeys.dispatch(event) || super.dispatchKeyEvent(event)

    companion object {
        const val EXTRA_OPEN_DAY = "org.foyue.lotus.OPEN_DAY"
        const val EXTRA_OPEN_THREAD = "org.foyue.lotus.OPEN_THREAD"
        const val EXTRA_OPEN_AGENT = "org.foyue.lotus.OPEN_AGENT"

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
