package org.foyue.lotus.ui

import org.foyue.lotus.ui.theme.ground
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import org.foyue.lotus.ui.nav.StageOrigin
import org.foyue.lotus.ui.nav.opensFromWindow
import org.foyue.lotus.ui.nav.opensInScene
import org.foyue.lotus.ui.nav.sceneOrigin
import androidx.compose.foundation.Image
import kotlinx.coroutines.flow.first
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.expandVertically
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.padding
import java.time.LocalDate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.activity.compose.BackHandler
import android.os.Build
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.core.SeekableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.annotation.StringRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import org.foyue.lotus.feature.chat.SidePanel
import org.foyue.lotus.ui.components.LocalShell
import org.foyue.lotus.ui.components.NotifyAsk
import org.foyue.lotus.ui.components.Shell
import kotlinx.coroutines.launch
import androidx.compose.ui.semantics.selected
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.PlainTooltip
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.Easing
import org.foyue.lotus.ui.nav.rises
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import org.foyue.lotus.ask.Agent
import org.foyue.lotus.ask.Quote
import org.foyue.lotus.assistant.AssistantDraft
import android.widget.Toast
import org.foyue.lotus.feature.journal.QuickAddSheet
import org.foyue.lotus.feature.journal.TodosScreen
import org.foyue.lotus.feature.journal.UndoButton
import org.foyue.lotus.feature.journal.UndoStep
import org.foyue.lotus.feature.journal.QuickSaved
import org.foyue.lotus.feature.journal.QuickHeld
import org.foyue.lotus.ui.components.LotusIcons
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import org.foyue.lotus.ui.nav.LocalTabReselected
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import org.foyue.lotus.LocalAppContainer
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.rememberUpdatedState
import org.foyue.lotus.R
import org.foyue.lotus.core.LocalInterfaceScript
import org.foyue.lotus.core.LocalScript
import org.foyue.lotus.core.ScriptDisplay
import org.foyue.lotus.core.Speaker
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.data.ScriptMode
import org.foyue.lotus.feature.chat.ChatScreen
import org.foyue.lotus.feature.home.HomeScreen
import org.foyue.lotus.feature.journal.CategoriesScreen
import org.foyue.lotus.feature.journal.DiaryEditorScreen
import org.foyue.lotus.feature.journal.ItemEditorScreen
import org.foyue.lotus.feature.journal.JournalScreen
import org.foyue.lotus.feature.journal.JournalSearchScreen
import org.foyue.lotus.feature.reader.LibraryScreen
import org.foyue.lotus.feature.journal.ReflectionScreen
import org.foyue.lotus.feature.nianfo.NianfoScreen
import org.foyue.lotus.feature.nianfo.PracticeRecordsScreen
import org.foyue.lotus.feature.nianfo.PracticeScreen
import org.foyue.lotus.feature.reader.BookScreen
import org.foyue.lotus.feature.reader.ReaderScreen
import org.foyue.lotus.feature.reader.SearchScreen
import org.foyue.lotus.feature.reader.ShelfScreen
import org.foyue.lotus.feature.settings.AboutMeScreen
import org.foyue.lotus.feature.pond.PondMapScreen
import org.foyue.lotus.feature.pond.PondMarketScreen
import org.foyue.lotus.feature.pond.PondScreen
import org.foyue.lotus.feature.shop.ShopScreen
import org.foyue.lotus.feature.settings.SettingsScreen
import org.foyue.lotus.ui.nav.NavEntry
import org.foyue.lotus.ui.nav.Navigator
import org.foyue.lotus.ui.nav.routeOf
import org.foyue.lotus.ui.nav.Route
import org.foyue.lotus.ui.nav.usageKeys
import org.foyue.lotus.feature.listen.ListenMeteredDialog
import org.foyue.lotus.feature.listen.ListenMiniBar
import org.foyue.lotus.feature.listen.ListenPlayerScreen
import org.foyue.lotus.feature.listen.ListenScreen
import org.foyue.lotus.feature.listen.ListenSeriesScreen
import org.foyue.lotus.ui.nav.Tab
import org.foyue.lotus.ui.theme.Lotus

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LotusRoot(
    onExit: () -> Unit,
    openDay: String? = null,
    onDayOpened: () -> Unit = {},
    openArticle: org.foyue.lotus.ArticleLink? = null,
    onArticleOpened: () -> Unit = {},
    openThread: Pair<String, String>? = null,
    onThreadOpened: () -> Unit = {},
    askText: String? = null,
    onAskOpened: () -> Unit = {},
    openCounter: Boolean = false,
    onCounterOpened: () -> Unit = {},
    openListen: Boolean = false,
    onListenOpened: () -> Unit = {},
    openShop: Boolean = false,
    onShopOpened: () -> Unit = {},
    openShared: org.foyue.lotus.share.Shared? = null,
    onSharedOpened: () -> Unit = {},
) {
    val nav: Navigator = viewModel()
    val saveable = rememberSaveableStateHolder()
    BackHandler { if (!nav.back()) onExit() }

    // Text brought from another app opens a new conversation with 蓮寶, ready to ask about it.
    LaunchedEffect(askText) {
        if (askText != null) {
            // Empty when called up as the phone's assistant: a fresh chat, the keyboard ready.
            nav.openFresh(Route.Chat(null, Agent.Lotus, shared = askText.ifEmpty { null }))
            onAskOpened()
        }
    }

    // Everything is lettered as the interface is (設定 › 顯示 › 語言): the corpus below, and the
    // words held in code with it. A book of the user's own keeps its letters; the reader says so.
    val container = LocalAppContainer.current
    val simplified = stringResource(R.string.interface_script) == "Hans"
    val scriptMode = if (simplified) ScriptMode.Simplified else ScriptMode.Traditional
    val script by produceState(ScriptDisplay.Source, scriptMode) { value = container.script.display(scriptMode) }
    val interfaceScript by produceState(ScriptDisplay.Source, simplified) { value = container.script.forInterface(simplified) }

    // Forget the saved UI state of screens that have been popped for good.
    val live = nav.liveKeys
    val known = remember { mutableSetOf<String>() }
    LaunchedEffect(live) {
        (known - live).forEach(saveable::removeState)
        known.retainAll(live)
        known.addAll(live)
    }

    val entry = nav.current
    // Back follows the finger (Android's predictive back): the page goes the way it would on a tap of Back, as far as
    // the finger has drawn it, with the page beneath it already there; let go it finishes, drawn back it returns.
    // Only between two pages of one tab; a page or sheet with a Back of its own keeps it.
    val pageSeek = remember { SeekableTransitionState(entry) }
    val pages = rememberTransition(pageSeek, label = "screen")
    LaunchedEffect(entry) { pageSeek.animateTo(entry) }
    // How the app is used (docs/INSIGHT.md): which page opened, and how long each tab is in sight; sent while
    // 幫助改進蓮寶 is on, when the app comes and goes.
    LaunchedEffect(entry.key) {
        entry.route.usageKeys().forEach { container.usage.count(it) }
        container.usage.showing(entry.route.tab.name.lowercase())
    }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    androidx.compose.runtime.DisposableEffect(lifecycle) {
        val watch = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_START -> {
                    container.usage.back()
                    container.usage.opened()
                    container.reportUsage()
                }
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> {
                    container.usage.away()
                    container.usage.save()
                    container.reportUsage()
                }
                else -> Unit
            }
        }
        lifecycle.addObserver(watch)
        onDispose { lifecycle.removeObserver(watch) }
    }
    val beneath = nav.beneath
    val backScope = rememberCoroutineScope()
    PredictiveBackHandler(enabled = beneath != null) { progress ->
        val under = beneath ?: return@PredictiveBackHandler
        val top = pageSeek.currentState
        try {
            progress.collect { pageSeek.seekTo(it.progress, targetState = under) }
            nav.back()
        } catch (e: kotlinx.coroutines.CancellationException) {
            backScope.launch { pageSeek.animateTo(top) }
            throw e
        }
    }
    var quickAdd by rememberSaveable { mutableStateOf(false) }
    // The day the sheet starts on: the journal's open or pressed day; null for today.
    var quickAddDay by rememberSaveable { mutableStateOf<String?>(null) }
    // And a title to start from: a sticker's name when 「記一筆」 is chosen on it.
    var quickAddTitle by rememberSaveable { mutableStateOf<String?>(null) }
    // Words typed into the sheet and left unsaved, waiting for the next time it opens.
    var quickDraft by rememberSaveable { mutableStateOf("") }
    // And what was chosen by hand with those words, while the app runs.
    var quickHeld by remember { mutableStateOf<QuickHeld?>(null) }
    // A time to start from, when an empty hour was tapped.
    var quickAddTime by rememberSaveable { mutableStateOf<Int?>(null) }
    // Opened from the list of what is not done: a to-do for no day.
    var quickAddUndated by rememberSaveable { mutableStateOf(false) }
    // A kind to start as, chosen on the sticker tray's head as Lifebear's 予定 and ToDo are.
    var quickAddKind by rememberSaveable { mutableStateOf<String?>(null) }
    val add: (LocalDate?, String?) -> Unit = { day, title -> quickAddDay = day?.toString(); quickAddTitle = title; quickAddTime = null; quickAddUndated = false; quickAddKind = null; quickAdd = true }
    val addAt: (LocalDate, Int) -> Unit = { day, minutes -> quickAddDay = day.toString(); quickAddTitle = null; quickAddTime = minutes; quickAddUndated = false; quickAddKind = null; quickAdd = true }
    val addUndated: () -> Unit = { quickAddDay = null; quickAddTitle = null; quickAddTime = null; quickAddUndated = true; quickAddKind = null; quickAdd = true }
    val addKind: (LocalDate, RecordType) -> Unit = { day, kind -> quickAddDay = day.toString(); quickAddTitle = null; quickAddTime = null; quickAddUndated = false; quickAddKind = kind.name; quickAdd = true }
    // What an editor just deleted, with its way back, over whatever page it returned to.
    var deleted by remember { mutableStateOf<UndoStep?>(null) }
    val appScope = LocalAppContainer.current.appScope
    val undoable: (String, suspend () -> Unit) -> Unit = { said, back ->
        deleted = UndoStep(said, shown = said) { appScope.launch { back() } }
    }
    // A day the journal should open in its drawer: one just added to, or one a link or reminder points at.
    var reveal by remember { mutableStateOf<LocalDate?>(null) }
    // What was just stored from the sheet, for the journal to show.
    var landing by remember { mutableStateOf<QuickSaved?>(null) }
    // A day is never a page of its own: it opens in the journal's drawer.
    val open: (Route) -> Unit = { route ->
        if (route is Route.JournalDay) {
            nav.openFresh(Route.Journal)
            reveal = LocalDate.parse(route.date)
        } else {
            nav.push(route)
        }
    }
    LaunchedEffect(openDay) {
        if (openDay != null) {
            open(Route.JournalDay(openDay))
            onDayOpened()
        }
    }
    // 齋日提醒's 開示: the article its line stands in, at that paragraph, on the 經書 tab so Back lands on the shelf.
    // Its 問蓮寶: the line taken to 蓮寶 as a quote, as 今日一則's 問 takes its passage.
    LaunchedEffect(openArticle) {
        if (openArticle != null) {
            val ask = openArticle.ask
            val article = if (ask != null) container.corpus.article(openArticle.articleId) else null
            if (ask != null && article != null) {
                val quote = Quote(article.id, article.sourceRef, openArticle.paragraph ?: 0, article.title, ask)
                nav.openFresh(Route.Chat(null, Agent.Lotus, quote))
            } else nav.openFresh(Route.Reader(openArticle.articleId, openArticle.paragraph))
            onArticleOpened()
        }
    }
    // A poster's QR code or a shared link: the passage, the book or the series it names, on its own tab. One from a
    // book not on this phone opens 下載經書, where it is taken; 蓮寶 itself is simply the app opening.
    LaunchedEffect(openShared) {
        when (val s = openShared ?: return@LaunchedEffect) {
            is org.foyue.lotus.share.Shared.Passage ->
                nav.openFresh(if (container.corpus.article(s.articleId) != null) Route.Reader(s.articleId, s.paragraph) else Route.Library)
            is org.foyue.lotus.share.Shared.Book ->
                nav.openFresh(if (container.corpus.book(s.bookId) != null) Route.Book(s.bookId) else Route.Library)
            is org.foyue.lotus.share.Shared.Series -> nav.openFresh(Route.ListenSeries(s.seriesId))
            org.foyue.lotus.share.Shared.App -> Unit
        }
        onSharedOpened()
    }
    // 齋日提醒 is on unasked, so before Android 13's notification question the app says in its own
    // words what will be reminded and when (`NotifyAsk`), and only 開啟通知 puts Android's question:
    // at a start after the first (never over 蓮寶's birth), only while the note is on and notifications
    // are off, and only once; 稍後 leaves it, and 設定 › 提醒 keeps the same words for later.
    var explainNotify by remember { mutableStateOf(false) }
    // A start, not a turn of the phone or a change of theme: those make the page again, and the question
    // then came up over whatever was being read.
    var startLooked by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        if (startLooked) return@LaunchedEffect
        startLooked = true
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return@LaunchedEffect
        val s = container.settings
        if (!s.born.first() || s.notifyAsked.first() || s.notifyExplained.first()) return@LaunchedEffect
        if (s.fastEveAt.first() == null) return@LaunchedEffect
        if (container.reminders.notificationsAllowed) return@LaunchedEffect
        s.setNotifyExplained()
        explainNotify = true
    }
    // The app icon's long press: the counter, on the 功課 page so Back lands there.
    LaunchedEffect(openCounter) {
        if (openCounter) {
            nav.openFresh(Route.Counter())
            onCounterOpened()
        }
    }
    // The playing note tapped: the whole player, on the 聽 tab so Back lands there.
    LaunchedEffect(openListen) {
        if (openListen) {
            nav.openFresh(Route.ListenPlayer)
            onListenOpened()
        }
    }
    // Back from paying on the site: 商店, where the credits are seen to come; if it is already up, it stays as it is.
    LaunchedEffect(openShop) {
        if (openShop) {
            if (nav.current.route !is Route.Shop) nav.push(Route.Shop(nav.tab))
            onShopOpened()
        }
    }
    // A tapped answer note: the main conversation is the 蓮寶 tab, any other opens as a side chat.
    LaunchedEffect(openThread) {
        if (openThread != null) {
            val (thread, agent) = openThread
            if (thread == container.settings.mainThread.first()) nav.select(Tab.Home)
            else nav.openFresh(Route.Chat(thread, Agent(agent)))
            onThreadOpened()
        }
    }
    val snackbar = remember { SnackbarHostState() }
    val context = LocalContext.current
    // Read through LocalResources, so what is said follows a change of locale or script.
    val resources = LocalResources.current
    // Reading aloud is asked for from many places; wherever it was, say why nothing is heard.
    LaunchedEffect(container) {
        container.speaker.trouble.collect { why ->
            val word = when (why) {
                Speaker.Trouble.NoVoice -> R.string.speech_unavailable
                Speaker.Trouble.Silent -> R.string.speech_silent
            }
            Toast.makeText(context, word, Toast.LENGTH_LONG).show()
        }
    }
    // 蓮寶's panel asked for from another tab: the 蓮寶 page opens with it.
    var lotusRequest by remember { mutableStateOf(false) }

    // The side panel, as in Muse: the page slides aside to show it beneath.
    var sideOpen by rememberSaveable { mutableStateOf(false) }
    val side = remember { Animatable(if (sideOpen) 1f else 0f) }
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val settle = { open: Boolean ->
        // The keyboard goes with the page: no words typed into a box the panel has put out of sight.
        if (open) {
            keyboard?.hide()
            focusManager.clearFocus(force = true)
        }
        sideOpen = open
        scope.launch { side.animateTo(if (open) 1f else 0f, tween(if (open) 250 else PAGE_MS, easing = PageEasing)) }
        Unit
    }
    BackHandler(sideOpen) { settle(false) }
    var tabBarHidden by remember { mutableStateOf(false) }
    val shell = remember {
        Shell(openSidePanel = { settle(true) }, openLotus = { nav.openFresh(Route.Home); lotusRequest = true }, hideTabBar = { tabBarHidden = it })
    }

    CompositionLocalProvider(LocalScript provides script, LocalInterfaceScript provides interfaceScript, LocalShell provides shell, LocalTabReselected provides nav.reselected) {
        // Before the first recording leaves the phone: who it goes to. Any screen's microphone waits on this.
        val consent = container.recordingConsent
        val consentAsked by consent.asking.collectAsStateWithLifecycle()
        // What 齋日提醒 will do, before Android's own question is put.
        if (explainNotify) NotifyAsk { explainNotify = false }
        if (consentAsked != null) {
            AlertDialog(
                onDismissRequest = { consent.answer(false) },
                title = { Text(stringResource(R.string.voice_consent_title)) },
                text = { Text(stringResource(R.string.voice_consent_text)) },
                confirmButton = { TextButton(onClick = { consent.answer(true) }) { Text(stringResource(R.string.voice_consent_yes)) } },
                dismissButton = { TextButton(onClick = { consent.answer(false) }) { Text(stringResource(R.string.voice_consent_no)) } },
            )
        }
        BoxWithConstraints(Modifier.fillMaxSize().ground(Lotus.colors.ground)) {
            val panelWidth = (maxWidth * 0.84f).coerceAtMost(360.dp)
            val panelPx = with(LocalDensity.current) { panelWidth.toPx() }
            if (side.value > 0f) {
                SidePanel(
                    current = entry.route,
                    onTab = { settle(false); nav.select(it) },
                    onOpen = { id, agent -> settle(false); nav.push(Route.Chat(id, agent, tab = nav.tab)) },
                    onSettings = { settle(false); nav.push(Route.Settings(nav.tab)) },
                    onShop = { settle(false); nav.push(Route.Shop(nav.tab)) },
                    onAboutMe = { settle(false); nav.push(Route.AboutMe(nav.tab)) },
                    modifier = Modifier
                        .width(panelWidth)
                        // It comes out from a little behind the page, not from the screen's edge.
                        .graphicsLayer { translationX = -(1f - side.value) * panelPx * 0.25f },
                )
            }
            val corner = 28.dp * side.value
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = side.value * panelPx
                        if (side.value > 0f) {
                            shape = RoundedCornerShape(corner)
                            clip = true
                            shadowElevation = 8.dp.toPx() * side.value
                        }
                    },
            ) {
                Column(Modifier.fillMaxSize().ground(MaterialTheme.colorScheme.background)) {
                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        pages.AnimatedContent(
                            transitionSpec = { pageMotion(initialState, targetState) },
                            contentKey = { it.key },
                        ) { e ->
                            saveable.SaveableStateProvider(e.key) {
                                CompositionLocalProvider(LocalViewModelStoreOwner provides e) {
                                    // A page that rises from the foot carries its own ground: the page it rises over
                                    // stays as it is (pageMotion holds it at full opacity), and the tabs going as the
                                    // editor comes had the journal lay itself out again, which showed through as a shudder.
                                    Box(if (e.route.rises) Modifier.fillMaxSize().ground(MaterialTheme.colorScheme.background) else Modifier) {
                                        Screen(
                                            e, nav, open, onAdd = add, onAddAt = addAt, onAddKind = addKind, onUndoable = undoable, onAddUndated = addUndated,
                                            adding = quickAddTime?.takeIf { quickAdd }?.let { t -> quickAddDay?.let { LocalDate.parse(it) to t } },
                                            lotusRequest = lotusRequest, onLotusOpened = { lotusRequest = false },
                                            reveal = reveal, onRevealed = { reveal = null },
                                            landing = landing, onLandingTaken = { landing = null },
                                            onReopen = { day, words -> quickDraft = words; quickHeld = null; add(day, null) },
                                            undoUp = deleted != null,
                                        )
                                    }
                                }
                            }
                        }
                        deleted?.let { step ->
                            UndoButton(
                                step,
                                onUndo = { step.revert(); deleted = null },
                                onGone = { if (deleted === step) deleted = null },
                                modifier = Modifier.align(Alignment.BottomEnd).padding(end = 12.dp, bottom = 12.dp),
                            )
                        }
                        // Above the composer where a page has one, so the note never hides where one types.
                        val composer = entry.route is Route.Home || entry.route is Route.Chat
                        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = if (composer) 76.dp else 8.dp))
                    }
                    // As in Muse, the keyboard comes up over the tabs and the box sits right on it: while it is up
                    // the tabs are not there (and come back at once, not growing, as it goes). Only the page's own:
                    // one raised over a sheet or a dialog (quick add) leaves the tabs and the page under it as they were.
                    if (!pageKeyboard()) AnimatedVisibility(
                        entry.route.showsTabBar && !tabBarHidden,
                        enter = expandVertically(tween(200), expandFrom = Alignment.Top),
                        exit = shrinkVertically(tween(160), shrinkTowards = Alignment.Top),
                    ) {
                        Column {
                            ListenMiniBar(onOpen = { nav.push(Route.ListenPlayer) })
                            TabBar(nav.tab, nav::tap)
                        }
                    }
                }
                ListenMeteredDialog()
                // While the panel is out the page only takes it back: a tap, or a swipe to the left.
                if (side.value > 0f) {
                    val closeLabel = stringResource(R.string.panel_side_close)
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.06f * side.value))
                            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { settle(false) }
                            // TalkBack names what a tap here does.
                            .semantics { contentDescription = closeLabel }
                            .draggable(
                                rememberDraggableState { dx -> scope.launch { side.snapTo((side.value + dx / panelPx).coerceIn(0f, 1f)) } },
                                Orientation.Horizontal,
                                onDragStopped = { v -> settle(v > 0f || (v == 0f && side.value > 0.6f)) },
                            ),
                    )
                }
            }
        }
        if (quickAdd) {
            QuickAddSheet(
                onOpen = nav::push,
                onDismiss = { quickAdd = false },
                initialDate = quickAddDay?.let(LocalDate::parse),
                initialTitle = quickAddTitle,
                initialTime = quickAddTime,
                initialUndated = quickAddUndated,
                initialKind = quickAddKind?.let(RecordType::valueOf),
                draft = quickDraft,
                onDraft = { quickDraft = it; if (it.isEmpty()) quickHeld = null },
                held = quickHeld,
                onHeld = { quickHeld = it },
                onAskLotus = { words ->
                    // The words go to 蓮寶's own conversation as they stand, and the 蓮寶 tab shows the answer and its cards.
                    container.appScope.launch {
                        val chat = container.database.chat()
                        val id = container.settings.mainThread.first().takeIf { it.isNotBlank() && chat.thread(it).first() != null }
                            ?: container.chat.newThread(Agent.Lotus, resources.getString(R.string.chat_main_title)).also { container.settings.setMainThread(it) }
                        container.assistant.send(id, words)
                    }
                    nav.select(Tab.Home)
                },
                onSaved = { saved ->
                    // Show where it went: in the journal it is on its day; anywhere else a short note names the day, with a way there.
                    val day = LocalDate.parse(saved.record.date)
                    when {
                        // The list it went to is in sight.
                        saved.record.undated && nav.current.route == Route.JournalTodos -> Unit
                        saved.record.undated && nav.current.route != Route.Journal -> scope.launch {
                            val result = snackbar.showSnackbar(
                                resources.getString(R.string.quick_saved, saved.dayName),
                                resources.getString(R.string.quick_saved_open),
                                duration = SnackbarDuration.Short,
                            )
                            if (result == SnackbarResult.ActionPerformed) open(Route.JournalTodos)
                        }
                        nav.current.route == Route.Journal -> landing = saved
                        else -> scope.launch {
                            val result = snackbar.showSnackbar(
                                resources.getString(R.string.quick_saved, saved.dayName),
                                resources.getString(R.string.quick_saved_open),
                                // A short word, as Lifebear's are; the day is a tap away in the journal anyway.
                                duration = SnackbarDuration.Short,
                            )
                            if (result == SnackbarResult.ActionPerformed) open(Route.JournalDay(day.toString()))
                        }
                    }
                },
            )
        }
    }
}

/**
 * Lifebear's page rhythm (its navigate_* animations): everything in 200 ms on a decelerating curve.
 * Forward, the new page slides in from the right while the old one fades; back, the top page slides
 * out to the right over the one beneath; an editor rises from the foot and sinks again. Changing tabs
 * is instant, as in Lifebear, and so is moving to the next article.
 */
private fun pageMotion(from: NavEntry, to: NavEntry): ContentTransform {
    val sameTab = from.route.tab == to.route.tab
    return when {
        !sameTab || to.depth == from.depth -> EnterTransition.None togetherWith ExitTransition.None
        // A 功課 page grows out of its window as a solid sheet, over a page that stays: faded in over the whole beat, the
        // window's picture and the page's own showed through each other at two sizes, a double image.
        from.route is Route.Nianfo && to.route.opensFromWindow ->
            (scaleIn(tween(PAGE_MS + 60, easing = PageEasing), WINDOW_SCALE, StageOrigin.value) + fadeIn(tween(SOLID_MS))) togetherWith
                fadeOut(tween(PAGE_MS), targetAlpha = 1f)
        // Back, it goes into its window whole and only fades at the last, as it reaches it.
        to.route is Route.Nianfo && from.route.opensFromWindow ->
            EnterTransition.None togetherWith
                (scaleOut(tween(PAGE_MS, easing = PageEasing), WINDOW_SCALE, StageOrigin.value) + fadeOut(tween(SOLID_MS, delayMillis = PAGE_MS - SOLID_MS)))
        // The 放生池's market and map open out of the pail, the jar, the boat or the stall, over the pond, which stays.
        to.depth > from.depth && to.route.opensInScene ->
            (scaleIn(tween(BREATH_MS, easing = PageEasing), SCENE_SCALE, to.route.sceneOrigin) + fadeIn(tween(BREATH_MS))) togetherWith
                fadeOut(tween(BREATH_MS), targetAlpha = 1f)
        to.depth < from.depth && from.route.opensInScene ->
            EnterTransition.None togetherWith
                (scaleOut(tween(BREATH_MS, easing = PageEasing), SCENE_SCALE, from.route.sceneOrigin) + fadeOut(tween(BREATH_MS)))
        // As Lifebear's (its navigate_* animations): an editor rises over a page that stays as it is; a page comes in
        // from the right while the one under it only fades, out quickly going in and back slowly coming out.
        to.depth > from.depth && to.route.rises ->
            slideInVertically(tween(PAGE_MS, easing = PageEasing)) { it } togetherWith fadeOut(tween(PAGE_MS), targetAlpha = 1f)
        to.depth > from.depth ->
            slideInHorizontally(tween(PAGE_MS, easing = PageEasing)) { it } togetherWith fadeOut(tween(PAGE_MS, easing = FadeAway))
        from.route.rises ->
            EnterTransition.None togetherWith slideOutVertically(tween(PAGE_MS, easing = PageEasing)) { it }
        else ->
            fadeIn(tween(PAGE_MS, easing = FadeBack)) togetherWith slideOutHorizontally(tween(PAGE_MS, easing = PageEasing)) { it }
    }.apply { targetContentZIndex = if (to.depth >= from.depth) 1f else -1f }
}

/** How small a place of the 放生池 is as it opens out of what was touched. */
private const val SCENE_SCALE = 0.3f

/** How quickly a page out of a window is solid, and how late it fades going back into it. */
private const val SOLID_MS = 70

/** How small a page is as it starts out of a window on the 功課 tab. */
private const val WINDOW_SCALE = 0.4f

/** Android's short animation time, which Lifebear uses for every page: the app's one beat (`Rhythm.kt`). */
private const val PAGE_MS = BEAT_MS

/** Lifebear's decelerate_cubic. */
private val PageEasing = Decelerate

/** Lifebear's decelerate and accelerate interpolators, with which the page under another fades out and back. */
private val FadeAway = Easing { t -> 1f - (1f - t) * (1f - t) }
private val FadeBack = Easing { t -> t * t }

private val Route.showsTabBar: Boolean
    get() = this is Route.Home || this is Route.Shelf || this is Route.Book || this is Route.Nianfo ||
        this is Route.Journal || this is Route.Listen || this is Route.ListenSeries

@Composable
private fun Screen(
    entry: NavEntry,
    nav: Navigator,
    /** Opens a route; a day opens in the journal's drawer. */
    open: (Route) -> Unit,
    onAdd: (LocalDate?, String?) -> Unit,
    onAddAt: (LocalDate, Int) -> Unit,
    onAddKind: (LocalDate, RecordType) -> Unit,
    onUndoable: (String, suspend () -> Unit) -> Unit,
    onAddUndated: () -> Unit,
    adding: Pair<LocalDate, Int>?,
    lotusRequest: Boolean,
    onLotusOpened: () -> Unit,
    reveal: LocalDate?,
    onRevealed: () -> Unit,
    landing: QuickSaved?,
    onLandingTaken: () -> Unit,
    onReopen: (LocalDate, String) -> Unit,
    /** An editor's ↶ is up over the page, which wears the same mark as the journal's way back to today. */
    undoUp: Boolean,
) {
    when (val r = entry.route) {
        Route.Home -> HomeScreen(
            onOpen = open,
            onSelectTab = nav::select,
            onEditDraft = { nav.push(draftRoute(it, Tab.Home)) },
            openPanel = lotusRequest,
            onPanelOpened = onLotusOpened,
        )
        Route.Shelf -> ShelfScreen(onOpen = open)
        is Route.Book -> BookScreen(r.bookId, onOpen = open, onBack = { nav.back() })
        is Route.Reader -> ReaderScreen(
            articleId = r.articleId,
            jumpTo = r.paragraph,
            recite = r.recite,
            paired = r.paired,
            onBack = { nav.back() },
            onOpenArticle = { nav.replace(Route.Reader(it, tab = r.tab)) },
            onOpenPassage = { id, p -> nav.replace(Route.Reader(id, p, tab = r.tab)) },
            onRecite = { id, on -> nav.replace(Route.Reader(id, tab = r.tab, recite = on)) },
            onAsk = { quote, agent -> nav.push(Route.Chat(null, agent, quote, tab = r.tab)) },
        )
        is Route.Chat -> {
        val thisDay = LocalAppContainer.current.time.now().toLocalDate()
        ChatScreen(
            threadId = r.threadId,
            agent = r.agent,
            quote = r.quote,
            shared = r.shared,
            onBack = { nav.back() },
            // A citation opens the article at its passage, 文白對照 where the article has a 白話.
            onOpenSource = { id, p -> nav.push(Route.Reader(id, p, tab = r.tab, paired = true)) },
            onLibrary = { open(Route.Library) },
            onSettings = { nav.push(Route.Settings(r.tab)) },
            onShop = { nav.push(Route.Shop(r.tab)) },
            onAboutMe = { nav.push(Route.AboutMe(r.tab)) },
            onOpenDay = { open(Route.JournalDay(it)) },
            onOpenPage = { door -> open(routeOf(door, r.tab, thisDay)) },
            onEditDraft = { nav.push(draftRoute(it, r.tab)) },
        )
        }
        is Route.Settings -> SettingsScreen(onBack = { nav.back() }, onAboutMe = { nav.push(Route.AboutMe(r.tab)) }, onShop = { nav.push(Route.Shop(r.tab)) }, feedback = r.feedback)
        is Route.Shop -> ShopScreen(onBack = { nav.back() }, onPond = { nav.push(Route.Pond(r.tab)) }, onMarket = if (r.market) ({ nav.back() }) else null)
        is Route.Pond -> PondScreen(
            onBack = { nav.back() },
            onOpenArticle = { nav.push(Route.Reader(it, tab = r.tab)) },
            onOpenCounter = { nav.push(Route.Counter(tab = r.tab)) },
            onMarket = { nav.push(Route.PondMarket(r.tab)) },
            onMap = { nav.push(Route.PondMap(r.tab)) },
        )
        // A pail bought, or a set's pail given, goes straight back to the pond, past the map if the market was opened from there.
        is Route.PondMarket -> PondMarketScreen(onBack = { nav.back() }, onShop = { nav.push(Route.Shop(r.tab, market = true)) }, onPond = {
            if (nav.current.route is Route.PondMarket) {
                nav.back()
                if (nav.current.route is Route.PondMap) nav.back()
            }
        })
        is Route.PondMap -> PondMapScreen(
            onBack = { nav.back() },
            onMarket = { nav.push(Route.PondMarket(r.tab)) },
            onOpenArticle = { nav.push(Route.Reader(it, tab = r.tab)) },
        )
        is Route.AboutMe -> AboutMeScreen(onBack = { nav.back() }, onOpenThread = { nav.push(Route.Chat(it, Agent.Lotus, tab = r.tab)) })
        Route.Search -> SearchScreen(onOpen = open, onBack = { nav.back() })
        Route.Nianfo -> PracticeScreen(onOpen = open)
        is Route.Counter -> NianfoScreen(
            onBack = { nav.back() },
            onOpenArticle = { nav.push(Route.Reader(it, tab = r.tab)) },
            onCredits = { nav.push(Route.Shop(r.tab)) },
        )
        is Route.PracticeRecords -> PracticeRecordsScreen(r.month, onOpen = open, onBack = { nav.back() })
        Route.Journal -> JournalScreen(
            onOpen = open,
            onSelectTab = nav::select,
            onAdd = onAdd,
            onAddAt = onAddAt,
            onAddKind = onAddKind,
            reveal = reveal,
            onRevealed = onRevealed,
            landing = landing,
            onLandingTaken = onLandingTaken,
            onReopen = onReopen,
            adding = adding,
            undoUp = undoUp,
        )
        // Opened through [open], which shows the day in the journal instead.
        is Route.JournalDay -> Unit
        Route.Listen -> ListenScreen(onOpen = open)
        is Route.ListenSeries -> ListenSeriesScreen(r.seriesId, onBack = { nav.back() })
        Route.ListenPlayer -> ListenPlayerScreen(onBack = { nav.back() }, onOpen = open)
        is Route.JournalItem -> ItemEditorScreen(
            r.itemId,
            r.date,
            onDone = { nav.back() },
            draft = r.draft,
            preset = r.preset,
            onUndoable = onUndoable,
        )
        is Route.Reflection -> ReflectionScreen(
            r.date,
            onBack = { nav.back() },
            onOpenArticle = { nav.push(Route.Reader(it, tab = r.tab)) },
            onOpenCounter = { nav.push(Route.Counter(tab = r.tab)) },
            // From its window on the 功課 tab it opens to be added to; from the journal or a search, to be read.
            lookUp = r.tab != Tab.Nianfo,
        )
        is Route.Diary -> DiaryEditorScreen(r.recordId, r.date, onDone = { nav.back() }, draft = r.draft, note = r.note, text = r.text)
        Route.Library -> LibraryScreen(onOpen = open, onBack = { nav.back() })
        Route.Categories -> CategoriesScreen(onBack = { nav.back() })
        Route.JournalSearch -> JournalSearchScreen(onOpen = open, onBack = { nav.back() })
        Route.JournalTodos -> TodosScreen(onOpen = open, onBack = { nav.back() }, onAdd = onAddUndated)
    }
}

/**
 * Whether the keyboard is up for this window's own page. A sheet or a dialog with a box (quick add) is a window
 * of its own, yet the keyboard it raises is seen here too: taken as the page's, the tabs went and came back with
 * every keyboard of the sheet, and the whole month under it was laid out again each time, which is what was felt
 * as the journal catching when an event or a to-do was added. So the keyboard counts as the page's only when it
 * came up while this window had the focus, and stays so until it goes.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun pageKeyboard(): Boolean {
    val up = WindowInsets.isImeVisible
    val window = LocalWindowInfo.current
    // Worked out as the keyboard comes or goes, in the same frame; the focus is looked at then, not followed.
    val seen = remember { KeyboardSeen() }
    if (up != seen.up) {
        seen.up = up
        seen.ours = up && Snapshot.withoutReadObservation { window.isWindowFocused }
    }
    return up && seen.ours
}

private class KeyboardSeen(var up: Boolean = false, var ours: Boolean = false)

/**
 * Four icons and no words, as in Muse: 蓮寶 (a speech bubble), 功課 (a mala), 手帳 (a calendar page)
 * and 閱讀 (the open 經冊). The one in view is solid in ink, the others a grey line. Each says its name to TalkBack and shows it on a long press. Adding anything moved to
 * the 「＋」 in the composer and the journal header.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun TabBar(selected: Tab, onSelect: (Tab) -> Unit) {
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .navigationBarsPadding()
                .height(56.dp)
                // As in Muse, the icons gather in from the edges.
                .padding(horizontal = 32.dp)
                .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (tab in TabOrder) {
                val look = tab.look()
                val on = tab == selected
                val onNow = rememberUpdatedState(on)
                val onSelectNow = rememberUpdatedState(onSelect)
                val landed = remember { mutableStateOf(false) }
                val label = stringResource(look.label)
                val tip = rememberTooltipState()
                val scope = rememberCoroutineScope()
                // As Muse's: felt the moment the finger lands, the icon giving a little under it, no ripple over the bar.
                val press = remember { MutableInteractionSource() }
                val pressed by press.collectIsPressedAsState()
                val give by animateFloatAsState(if (pressed) TAB_PRESSED else 1f, spring(stiffness = Spring.StiffnessMedium), label = "tabPress")
                val haptic = LocalHapticFeedback.current
                LaunchedEffect(pressed) { if (pressed) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    TooltipBox(
                        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
                        tooltip = { PlainTooltip { Text(label) } },
                        state = tip,
                        enableUserInput = false,
                    ) {
                        Box(
                            Modifier
                                .fillMaxSize()
                                // Another tab opens as the finger lands, as nothing waits on its lifting. The tap that
                                // follows is that same touch, so it does not also count as a second tap on the tab.
                                .pointerInput(tab) {
                                    awaitEachGesture {
                                        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                        landed.value = !onNow.value
                                        if (landed.value) onSelectNow.value(tab)
                                    }
                                }
                                .combinedClickable(
                                    interactionSource = press,
                                    indication = null,
                                    role = Role.Tab,
                                    onLongClick = {
                                        landed.value = false
                                        scope.launch { tip.show() }
                                    },
                                    onClick = {
                                        if (landed.value) landed.value = false else onSelect(tab)
                                    },
                                )
                                .semantics { contentDescription = label; this.selected = on },
                            contentAlignment = Alignment.Center,
                        ) {
                            // As Muse's: the chosen tab solid in ink, the others the same mark in a lighter grey line.
                            TabIcon(tab, on, Lotus.colors.ink, Lotus.colors.iconFaint, give = { give })
                        }
                    }
                }
            }
        }
    }
}

private const val TAB_PRESSED = 0.86f

/** The bar's order, and the side panel's: the conversation first, then what 蓮寶 keeps for you. */
internal val TabOrder = listOf(Tab.Home, Tab.Nianfo, Tab.Journal, Tab.Read, Tab.Listen)

/** A tab's name; its mark is `TabIcon`. */
internal class TabLook(@StringRes val label: Int)

internal fun Tab.look(): TabLook = when (this) {
    Tab.Home -> TabLook(R.string.tab_home)
    Tab.Read -> TabLook(R.string.tab_read)
    Tab.Nianfo -> TabLook(R.string.tab_practice)
    Tab.Journal -> TabLook(R.string.tab_journal)
    Tab.Listen -> TabLook(R.string.tab_listen)
}

/** Where a change 蓮寶 proposed is opened to be adjusted: the diary or note editor, or the item editor. */
private fun draftRoute(d: AssistantDraft, tab: Tab): Route {
    val date = d.preview.date ?: java.time.LocalDate.now().toString()
    return when (RecordType.of(d.preview.type.orEmpty())) {
        RecordType.Diary, RecordType.Note -> Route.Diary(d.preview.id, date, d, note = d.preview.type == RecordType.Note.id, tab = tab)
        else -> Route.JournalItem(d.preview.id, date, d, tab = tab)
    }
}
