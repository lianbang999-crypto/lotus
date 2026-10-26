package org.foyue.lotus

import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import org.foyue.lotus.core.LocalVolumeKeys
import org.foyue.lotus.core.VolumeKeys
import org.foyue.lotus.ui.LotusRoot
import org.foyue.lotus.ui.theme.LotusTheme

class MainActivity : ComponentActivity() {
    private val volumeKeys = VolumeKeys()

    /** A journal day to open, from a tapped reminder; cleared once shown. */
    private val openDay = mutableStateOf<String?>(null)

    /** Text chosen or shared in another app, to ask 蓮寶 about; cleared once shown. */
    private val askText = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as LotusApp).container
        if (savedInstanceState == null) {
            openDay.value = intent.getStringExtra(EXTRA_OPEN_DAY)
            askText.value = askTextOf(intent)
        }
        setContent {
            LotusTheme {
                CompositionLocalProvider(
                    LocalAppContainer provides container,
                    LocalVolumeKeys provides volumeKeys,
                ) {
                    LotusRoot(
                        onExit = ::finish,
                        openDay = openDay.value,
                        onDayOpened = { openDay.value = null },
                        askText = askText.value,
                        onAskOpened = { askText.value = null },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_OPEN_DAY)?.let { openDay.value = it }
        askTextOf(intent)?.let { askText.value = it }
    }

    private fun askTextOf(intent: Intent): String? = sharedText(
        action = intent.action,
        type = intent.type,
        processText = intent.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT),
        sendText = intent.getCharSequenceExtra(Intent.EXTRA_TEXT),
    )

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        volumeKeys.dispatch(event) || super.dispatchKeyEvent(event)

    companion object {
        const val EXTRA_OPEN_DAY = "org.foyue.lotus.OPEN_DAY"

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
