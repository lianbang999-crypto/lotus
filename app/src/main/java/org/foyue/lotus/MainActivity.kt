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

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as LotusApp).container
        if (savedInstanceState == null) openDay.value = intent.getStringExtra(EXTRA_OPEN_DAY)
        setContent {
            LotusTheme {
                CompositionLocalProvider(
                    LocalAppContainer provides container,
                    LocalVolumeKeys provides volumeKeys,
                ) {
                    LotusRoot(onExit = ::finish, openDay = openDay.value, onDayOpened = { openDay.value = null })
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        intent.getStringExtra(EXTRA_OPEN_DAY)?.let { openDay.value = it }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        volumeKeys.dispatch(event) || super.dispatchKeyEvent(event)

    companion object {
        const val EXTRA_OPEN_DAY = "org.foyue.lotus.OPEN_DAY"
    }
}
