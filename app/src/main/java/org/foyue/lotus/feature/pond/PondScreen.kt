package org.foyue.lotus.feature.pond

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.core.TapSound
import org.foyue.lotus.data.PondSettings
import org.foyue.lotus.feature.nianfo.StageBar
import org.foyue.lotus.feature.nianfo.StageItem
import org.foyue.lotus.feature.nianfo.VowSheet
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.components.rememberAnimationsOff
import org.foyue.lotus.ui.theme.Lotus

class PondViewModel(private val c: AppContainer) : ViewModel() {
    /** The pond itself, kept here so that turning the phone neither empties the pail nor fills it again. */
    val stage = PondStage()

    /** Null until read, so that the pond opens with its fish in it and not empty for a moment. */
    val settings: StateFlow<PondSettings?> = c.settings.pond.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _ready = MutableStateFlow(false)
    val ready: StateFlow<Boolean> = _ready

    init {
        viewModelScope.launch {
            // The fish the pond was keeping, then a pail of new ones.
            stage.restore(c.settings.pond.first().fish)
            stage.fillPail()
            _ready.value = true
        }
    }

    /** The fish now in the water, kept for the next time the pond is opened. */
    fun keep(fish: String) {
        c.appScope.launch { c.settings.setPondFish(fish) }
    }

    fun setSound(on: Boolean) = viewModelScope.launch { c.settings.setPondSound(on) }
    fun setHaptics(on: Boolean) = viewModelScope.launch { c.settings.setPondHaptics(on) }
}

/**
 * The 放生池: a pail of fish at the water's edge. The page is the picture, with no words on it and nothing counted:
 * a fish let go swims off among the others, and the pond holds only so many, the eldest going out to the river.
 * It says nothing of merit. 念佛 and 回向, which go with letting a life go, are in the menu for whoever wants them.
 * It is free, and keeps the fish in its water from one opening to the next.
 */
@Composable
fun PondScreen(onBack: () -> Unit, onOpenArticle: (String) -> Unit, onOpenCounter: () -> Unit) {
    val vm = lotusViewModel { PondViewModel(it) }
    val settings by vm.settings.collectAsStateWithLifecycle()
    val ready by vm.ready.collectAsStateWithLifecycle()
    val still = rememberAnimationsOff()
    val context = LocalContext.current
    val s = settings
    val soundOn = s?.sound == true
    val hapticsOn = s?.haptics != false
    // Only once it is asked for, so nothing is loaded for anyone else: a drop on the water.
    val sound = remember(soundOn) { if (soundOn) TapSound(context, R.raw.drop) else null }
    DisposableEffect(sound) { onDispose { sound?.release() } }
    var dedicating by rememberSaveable { mutableStateOf(false) }

    Box(Modifier.fillMaxSize().background(Lotus.colors.paper)) {
        val foot = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        if (ready && s != null) {
            PondCanvas(
                stage = vm.stage,
                animate = !still,
                bank = PondStage.BANK.dp + foot,
                label = stringResource(R.string.pond_title),
                releaseLabel = stringResource(R.string.pond_release),
                modifier = Modifier.fillMaxSize(),
                haptics = hapticsOn,
                onSplash = { sound?.play(SPLASH_VOLUME) },
                onChanged = vm::keep,
            )
        }
        StageBar(
            onBack = onBack,
            items = listOf(
                StageItem(LotusIcons.Mala, stringResource(R.string.ledger_recite), onClick = onOpenCounter),
                StageItem(LotusIcons.Lotus, stringResource(R.string.ledger_dedicate)) { dedicating = true },
                StageItem(LotusIcons.Volume, stringResource(R.string.nianfo_sound), checked = soundOn, iconOff = LotusIcons.VolumeOff) { vm.setSound(!soundOn) },
                StageItem(LotusIcons.Vibrate, stringResource(R.string.nianfo_haptics), checked = hapticsOn, iconOff = LotusIcons.VibrateOff) { vm.setHaptics(!hapticsOn) },
            ),
            center = { Text(stringResource(R.string.pond_title), style = MaterialTheme.typography.titleMedium) },
        )
    }
    if (dedicating) VowSheet(onOpenArticle = onOpenArticle, onDismiss = { dedicating = false })
}

private const val SPLASH_VOLUME = 0.6f
