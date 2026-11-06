package org.foyue.lotus.feature.nianfo

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import java.time.Instant
import java.time.ZoneId
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.core.dates
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.feature.journal.clock
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.TipIconButton
import org.foyue.lotus.ui.components.TopBar
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.components.rememberAnimationsOff
import org.foyue.lotus.ui.theme.Lotus

/**
 * Today's beans in their bowl or pond. The day shown follows the date, so a page left open over
 * midnight is empty in the morning. A bean is in the air the moment it is let go and written at the same
 * time; if the write fails it never lands and the page says so.
 */
class LedgerViewModel(private val c: AppContainer) : ViewModel() {
    internal val stage = LedgerStage()

    @OptIn(ExperimentalCoroutinesApi::class)
    val deeds: StateFlow<List<Record>> = c.time.dates()
        .flatMapLatest { c.agenda.deeds(it) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** Null until 設定 has been read, so a page never opens on the wrong one and turns. */
    val vessel: StateFlow<Vessel?> = c.settings.ledgerVessel
        .map<String?, Vessel?> { Vessel.of(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun turnTo(v: Vessel) {
        c.appScope.launch { c.settings.setLedgerVessel(v.key) }
    }

    internal fun put(white: Boolean, from: Offset, to: Offset?, floor: Offset?, onKept: (Record) -> Unit, onFailed: () -> Unit) {
        val day = c.time.now().toLocalDate()
        val bean = c.agenda.create(if (white) RecordType.Merit else RecordType.Fault, day)
        val where = floor ?: stage.landingOf(bean.id)
        stage.launch(bean.id, white, from, to, where.x, where.y)
        viewModelScope.launch {
            try {
                // The write belongs to the app, so leaving the page does not stop it.
                c.appScope.async { c.agenda.save(bean) }.await()
                onKept(bean)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                stage.cancel(bean.id)
                onFailed()
            }
        }
    }

    fun setWords(id: String, words: String) {
        c.appScope.launch {
            val bean = c.agenda.get(id) ?: return@launch
            val line = words.trim().take(200)
            if (bean.title != line) c.agenda.save(bean.copy(title = line))
        }
    }

    fun remove(bean: Record) {
        // Its place is kept, so that a bean taken back by 撤銷 returns to where it lay.
        stage.pile.beans.firstOrNull { it.id == bean.id }?.let { LedgerStage.rests[it.id] = stage.pile.restOf(it) }
        stage.takeOut(bean.id)
        c.appScope.launch { c.agenda.delete(bean) }
    }

    fun restore(bean: Record) {
        c.appScope.launch { c.agenda.save(bean) }
    }

    override fun onCleared() {
        stage.pile.beans.forEach { LedgerStage.rests[it.id] = stage.pile.restOf(it) }
    }
}

/** The line under the bowl: empty, or what can be done with the bean just put down or just touched. */
private sealed interface Under {
    data object Nothing : Under
    data class JustPut(val id: String, val white: Boolean) : Under
    data class Touched(val id: String) : Under
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LedgerScreen(
    onBack: () -> Unit,
    onOpenArticle: (String) -> Unit,
    animate: Boolean = !rememberAnimationsOff(),
) {
    val vm = lotusViewModel { LedgerViewModel(it) }
    val stage = vm.stage
    val deeds by vm.deeds.collectAsStateWithLifecycle()
    val vessel by vm.vessel.collectAsStateWithLifecycle()
    var under by remember { mutableStateOf<Under>(Under.Nothing) }
    var writingId by rememberSaveable { mutableStateOf<String?>(null) }
    var writing by rememberSaveable { mutableStateOf("") }
    var listing by rememberSaveable { mutableStateOf(false) }
    var dedicating by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    LaunchedEffect(vessel) { vessel?.let(stage::setVessel) }
    LaunchedEffect(deeds) { stage.sync(deeds, LedgerStage.rests) }
    // What it offers is not pressed on anyone: it goes by itself.
    LaunchedEffect(under) {
        if (under is Under.JustPut) {
            delay(7_000)
            under = Under.Nothing
        }
    }

    fun write(bean: Record) {
        writing = bean.title
        writingId = bean.id
        under = Under.Nothing
    }

    fun doneWriting() {
        writingId?.let { vm.setWords(it, writing) }
        writingId = null
    }

    fun remove(bean: Record) {
        vm.remove(bean)
        under = Under.Nothing
        scope.launch {
            val result = snackbar.showSnackbar(
                context.getString(if (bean.white) R.string.ledger_taken_white else R.string.ledger_taken_black),
                context.getString(R.string.ledger_undo),
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) vm.restore(bean)
        }
    }

    BackHandler(enabled = writingId != null) { doneWriting() }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().imePadding()) {
            TopBar(
                stringResource(R.string.journal_section_reflection),
                onBack = {
                    doneWriting()
                    onBack()
                },
            ) {
                val water = vessel == Vessel.Water
                TipIconButton(
                    if (water) LotusIcons.Bowl else LotusIcons.Ripple,
                    stringResource(if (water) R.string.ledger_to_bowl else R.string.ledger_to_water),
                    onClick = { vm.turnTo(if (water) Vessel.Bowl else Vessel.Water) },
                    tint = Lotus.colors.inkSoft,
                )
                TipIconButton(
                    LotusIcons.ListLines,
                    stringResource(R.string.ledger_today),
                    onClick = {
                        doneWriting()
                        listing = true
                    },
                    tint = Lotus.colors.inkSoft,
                )
            }
            if (vessel != null) {
                LedgerCanvas(
                    stage = stage,
                    animate = animate,
                    onPut = { white, from, to, floor ->
                        doneWriting()
                        vm.put(
                            white, from, to, floor,
                            onKept = { under = Under.JustPut(it.id, white) },
                            onFailed = {
                                under = Under.Nothing
                                scope.launch { snackbar.showSnackbar(context.getString(R.string.ledger_put_failed)) }
                            },
                        )
                    },
                    onTouched = { bean ->
                        doneWriting()
                        under = bean?.let { Under.Touched(it.id) } ?: Under.Nothing
                    },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            val writingNow = writingId
            Box(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .heightIn(min = 72.dp)
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (writingNow != null) {
                    WordsField(writing, { writing = it.take(200) }, ::doneWriting)
                } else {
                    AnimatedContent(
                        under,
                        transitionSpec = {
                            if (animate) fadeIn(tween(240)) togetherWith fadeOut(tween(160)) else fadeIn(tween(0)) togetherWith fadeOut(tween(0))
                        },
                        label = "under",
                    ) { u ->
                        when (u) {
                            Under.Nothing -> Spacer(Modifier.fillMaxWidth().height(48.dp))
                            is Under.JustPut -> JustPutRow(
                                white = u.white,
                                sayIt = !animate,
                                onWords = {
                                    deeds.firstOrNull { it.id == u.id }?.let(::write)
                                },
                                onDedicate = {
                                    under = Under.Nothing
                                    dedicating = true
                                },
                            )
                            is Under.Touched -> deeds.firstOrNull { it.id == u.id }?.let { bean ->
                                BeanRow(bean, onWords = { write(bean) }, onRemove = { remove(bean) })
                            } ?: Spacer(Modifier.fillMaxWidth().height(48.dp))
                        }
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 72.dp))
    }

    if (listing) {
        ModalBottomSheet(onDismissRequest = { listing = false }, containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
            if (deeds.isEmpty()) {
                Text(
                    stringResource(R.string.ledger_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = Lotus.colors.inkFaint,
                    modifier = Modifier.fillMaxWidth().padding(24.dp),
                )
            } else {
                LazyColumn(Modifier.fillMaxWidth().padding(horizontal = 20.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp)) {
                    // The newest first: it is the one a line is most often wanted for.
                    items(deeds.sortedByDescending { it.createdAt }, key = { it.id }) { bean ->
                        BeanRow(
                            bean,
                            onWords = {
                                listing = false
                                write(bean)
                            },
                            onRemove = {
                                // The sheet would cover what offers 撤銷, and the bowl shows it leave.
                                listing = false
                                remove(bean)
                            },
                        )
                    }
                }
            }
        }
    }

    if (dedicating) {
        VowSheet(
            onOpenArticle = {
                dedicating = false
                onOpenArticle(it)
            },
            onDismiss = { dedicating = false },
        )
    }
}

/** What follows a bean just put down: a line if the user likes, and for a white one 回向. Both go by themselves. */
@Composable
private fun JustPutRow(white: Boolean, sayIt: Boolean, onWords: () -> Unit, onDedicate: () -> Unit) {
    val said = stringResource(if (white) R.string.ledger_put_white else R.string.ledger_put_black)
    Row(
        Modifier
            .fillMaxWidth()
            .semantics {
                liveRegion = LiveRegionMode.Polite
                // Where the words are on the page they speak for themselves; said twice they would be read twice.
                if (!sayIt) contentDescription = said
            },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // With nothing moving on the page, the words are what say it is down.
        if (sayIt) {
            Text(said, style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkFaint)
            Spacer(Modifier.width(8.dp))
        }
        TextButton(onClick = onWords) { Text(stringResource(R.string.ledger_add_words), color = Lotus.colors.inkSoft) }
        if (white) {
            TextButton(onClick = onDedicate) { Text(stringResource(R.string.ledger_dedicate), color = Lotus.colors.inkSoft) }
        }
    }
}

/** One bean: its line, or when it was put down; a tap writes, and it can be taken back. */
@Composable
private fun BeanRow(bean: Record, onWords: () -> Unit, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).heightIn(min = 48.dp).clickable(onClick = onWords).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Bean(bean.white, 14.dp, named = true)
            Spacer(Modifier.width(12.dp))
            Text(
                bean.title.ifBlank {
                    val at = Instant.ofEpochMilli(bean.createdAt).atZone(ZoneId.systemDefault()).toLocalTime()
                    stringResource(R.string.ledger_time_and_words, clock(at.hour * 60 + at.minute), stringResource(R.string.ledger_add_words))
                },
                style = MaterialTheme.typography.bodyMedium,
                color = if (bean.title.isBlank()) Lotus.colors.inkFaint else Lotus.colors.ink,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
        TextButton(onClick = onRemove) { Text(stringResource(R.string.ledger_remove), color = Lotus.colors.inkSoft) }
    }
}

@Composable
private fun WordsField(value: String, onChange: (String) -> Unit, onDone: () -> Unit) {
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(
            value = value,
            onValueChange = {
                // A line, as the box says: Enter on a keyboard that has one finishes it, and a pasted break is a space.
                if (it.endsWith('\n')) {
                    onChange(it.trimEnd('\n').replace('\n', ' '))
                    onDone()
                } else {
                    onChange(it.replace('\n', ' '))
                }
            },
            placeholder = { Text(stringResource(R.string.ledger_words_hint)) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            modifier = Modifier.weight(1f).focusRequester(focus),
        )
        TipIconButton(LotusIcons.Check, stringResource(R.string.ledger_words_done), onClick = onDone)
    }
}
