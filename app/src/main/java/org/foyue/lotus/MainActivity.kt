package org.foyue.lotus

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import org.foyue.lotus.core.LocalVolumeKeys
import org.foyue.lotus.core.VolumeKeys
import org.foyue.lotus.ui.LotusRoot
import org.foyue.lotus.ui.theme.LotusTheme

class MainActivity : ComponentActivity() {
    private val volumeKeys = VolumeKeys()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val container = (application as LotusApp).container
        setContent {
            LotusTheme {
                CompositionLocalProvider(
                    LocalAppContainer provides container,
                    LocalVolumeKeys provides volumeKeys,
                ) {
                    LotusRoot(onExit = ::finish)
                }
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        volumeKeys.dispatch(event) || super.dispatchKeyEvent(event)
}
