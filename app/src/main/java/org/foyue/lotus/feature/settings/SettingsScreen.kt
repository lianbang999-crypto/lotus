package org.foyue.lotus.feature.settings

import org.foyue.lotus.update.UpdateState
import org.foyue.lotus.assistant.AccountInfo
import org.foyue.lotus.assistant.AccountResult
import org.foyue.lotus.assistant.Accounts
import org.foyue.lotus.data.AnswerLength
import org.foyue.lotus.data.SpeakingStyle
import org.foyue.lotus.ui.components.LotusIcons
import android.app.role.RoleManager
import android.content.Intent
import android.os.Build
import android.provider.Settings as SystemSettings
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import org.foyue.lotus.feature.journal.label
import org.foyue.lotus.core.FastDays
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import org.foyue.lotus.ui.components.LotusMenu
import org.foyue.lotus.ui.components.LotusMenuItem
import org.foyue.lotus.ui.components.menuPress
import org.foyue.lotus.ui.components.rememberMenuPress
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.ask.AskFailure
import org.foyue.lotus.assistant.OpenAiCompatModel
import org.foyue.lotus.assistant.Quota
import org.foyue.lotus.assistant.Shop
import org.foyue.lotus.assistant.FeedbackAbout
import org.foyue.lotus.BuildConfig
import org.foyue.lotus.assistant.ShopItem
import org.foyue.lotus.assistant.CreditLine
import org.foyue.lotus.assistant.creditLines
import org.foyue.lotus.data.CounterMode
import org.foyue.lotus.feature.nianfo.CounterCanvas
import org.foyue.lotus.feature.nianfo.CounterStage
import org.foyue.lotus.feature.nianfo.ExchangeDialog
import org.foyue.lotus.feature.nianfo.ExchangeState
import org.foyue.lotus.feature.nianfo.exchangeLotusNow
import kotlinx.coroutines.async
import org.foyue.lotus.assistant.Redeemed
import org.foyue.lotus.core.SecretStore
import org.foyue.lotus.data.ScriptMode
import org.foyue.lotus.feature.reader.label
import org.foyue.lotus.ui.components.Choice
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.TopBar
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.theme.Lotus
import android.app.TimePickerDialog
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Switch
import androidx.compose.ui.semantics.Role
import org.foyue.lotus.reminder.Briefing
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

/**
 * Where to sign up with SiliconFlow for a key of one's own: the project's invite link. After the
 * real-name check both the new user and the project get SiliconFlow's voucher; the project's pays
 * for everyone's free credits, and the screen says so.
 */
private const val SILICONFLOW_INVITE = "https://cloud.siliconflow.cn/i/qnzpj5VH"

class SettingsViewModel(private val c: AppContainer) : ViewModel() {
    /** A newer version on the site, if there is one, and how far its download has come. */
    val update: StateFlow<UpdateState> = c.updates.state

    fun installUpdate() {
        viewModelScope.launch { c.updates.update() }
    }

    /** 每日一覽's time, minutes past midnight, or null while it is off. */
    val briefingAt: StateFlow<Int?> = c.settings.briefingAt.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setBriefingAt(minutes: Int?) {
        viewModelScope.launch {
            c.settings.setBriefingAt(minutes)
            c.briefing.reschedule()
        }
    }

    val fastEveAt: StateFlow<Int?> = c.settings.fastEveAt.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setFastEveAt(minutes: Int?) {
        viewModelScope.launch {
            c.settings.setFastEveAt(minutes)
            c.briefing.reschedule()
        }
    }

    val modelKeySet: StateFlow<Boolean> = c.secrets.present
        .map { SecretStore.MODEL_KEY in it }
        .stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val model: StateFlow<String> = c.settings.assistantModel.stateIn(viewModelScope, SharingStarted.Eagerly, "")
    val baseUrl: StateFlow<String> = c.settings.assistantBaseUrl.stateIn(viewModelScope, SharingStarted.Eagerly, "")

    /** Today's allowance on the project's service; null with a key of one's own, or before the first question. */
    val quota: StateFlow<Quota?> = combine(c.service.quota, modelKeySet) { q, own -> q.takeUnless { own } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    init {
        viewModelScope.launch { c.service.refreshQuota() }
    }

    fun saveModelKey(key: String, done: () -> Unit) {
        viewModelScope.launch {
            c.secrets.put(SecretStore.MODEL_KEY, key.trim())
            done()
        }
    }

    /** What the last redeem code did; null before one is tried. */
    val redeemed = MutableStateFlow<String?>(null)
    val redeeming = MutableStateFlow(false)

    fun redeem(code: String, done: () -> Unit) {
        if (code.isBlank() || redeeming.value) return
        redeeming.value = true
        viewModelScope.launch {
            redeemed.value = try {
                when (val r = c.service.redeem(code)) {
                    is Redeemed.Done -> {
                        done()
                        listOfNotNull(
                            r.credits.takeIf { it > 0 }?.let { c.appContext.getString(R.string.redeem_done_credits, it) },
                            r.months.takeIf { it > 0 }?.let { c.appContext.getString(R.string.redeem_done_months, it) },
                        ).joinToString("，")
                    }
                    // The service words it in traditional characters; a simplified interface reads it simplified.
                    is Redeemed.Refused -> r.message.takeIf { it.isNotBlank() }?.let(c.interfaceScript()::invoke) ?: c.appContext.getString(R.string.redeem_failed)
                }
            } catch (e: AskFailure) {
                c.appContext.getString(R.string.redeem_failed)
            } finally {
                redeeming.value = false
            }
        }
    }

    /** What the shop sells; null while it is being read or could not be. */
    val shop = MutableStateFlow<Shop?>(null)
    val shopFailed = MutableStateFlow(false)
    /** The pack whose payment page is being made. */
    val buying = MutableStateFlow<String?>(null)

    fun loadShop() {
        viewModelScope.launch {
            shopFailed.value = false
            shop.value = try { c.service.shop() } catch (e: AskFailure) { shopFailed.value = true; null }
            c.service.refreshQuota()
        }
    }

    /** Makes the payment page for [pack] and hands it to [open]; the credits come when it says it is paid. */
    fun buy(pack: String, open: (String) -> Unit) {
        if (buying.value != null) return
        buying.value = pack
        viewModelScope.launch {
            try {
                open(c.service.checkout(pack))
            } catch (e: AskFailure) {
                shopFailed.value = true
            } finally {
                buying.value = null
            }
        }
    }

    /** Whether the lotus is this phone's already. */
    val lotusOwned: StateFlow<Boolean> = c.settings.counter.map { it.lotusOwned }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val exchanging = MutableStateFlow<ExchangeState>(ExchangeState.Asking)

    fun resetExchange() {
        exchanging.value = ExchangeState.Asking
    }

    fun exchangeLotus(onDone: () -> Unit) {
        exchanging.value = ExchangeState.Working
        viewModelScope.launch {
            val went = c.appScope.async { exchangeLotusNow(c) }.await()
            exchanging.value = went
            if (went == ExchangeState.Done) onDone()
        }
    }

    /** Where credits came from and went, read when asked for; null until then or when it could not be. */
    val history = MutableStateFlow<List<CreditLine>?>(null)
    val historyFailed = MutableStateFlow(false)

    fun loadHistory() {
        viewModelScope.launch {
            historyFailed.value = false
            history.value = try { creditLines(c.service.history(), c.time.now().zone) } catch (e: AskFailure) { historyFailed.value = true; null }
        }
    }

    /** The last time the app closed by itself, if the user has not yet sent or put it away. */
    val crash: StateFlow<String?> = c.crashes.last

    /** What goes with a message, said on the page. */
    val about = FeedbackAbout(BuildConfig.VERSION_NAME, "Android ${Build.VERSION.RELEASE}", "${Build.MANUFACTURER} ${Build.MODEL}".trim())

    val feedbackSending = MutableStateFlow(false)
    /** Whether the last message went: null before one is sent. */
    val feedbackSent = MutableStateFlow<Boolean?>(null)

    fun sendFeedback(kind: String, text: String, contact: String, withLog: Boolean, done: () -> Unit) {
        if (feedbackSending.value) return
        feedbackSending.value = true
        feedbackSent.value = null
        viewModelScope.launch {
            val log = crash.value.takeIf { withLog && kind == "bug" }
            feedbackSent.value = try {
                c.service.feedback(kind, text, contact, log, about)
                if (log != null) c.crashes.clear()
                done()
                true
            } catch (e: AskFailure) {
                false
            } finally {
                feedbackSending.value = false
            }
        }
    }

    fun removeModelKey() {
        viewModelScope.launch { c.secrets.remove(SecretStore.MODEL_KEY) }
    }

    sealed interface Check {
        data object Idle : Check
        data object Running : Check

        /** [current] is false when the chosen model is not among those offered. */
        data class Ok(val models: List<String>, val current: Boolean) : Check
        data class Failed(val kind: AskFailure.Kind, val words: String?) : Check
    }

    private val _check = MutableStateFlow<Check>(Check.Idle)
    val check: StateFlow<Check> = _check.asStateFlow()

    /** Asks the service for its models: proves the key and address work, and offers a list to pick from. */
    fun testConnection() {
        _check.value = Check.Running
        viewModelScope.launch {
            _check.value = try {
                val models = c.model.listModels()
                val chosen = model.value.ifBlank { OpenAiCompatModel.DEFAULT_MODEL }
                Check.Ok(models, chosen in models)
            } catch (e: AskFailure) {
                Check.Failed(e.kind, e.message)
            } catch (e: Exception) {
                Check.Failed(AskFailure.Kind.Protocol, null)
            }
        }
    }

    fun saveEndpoint(model: String, baseUrl: String, done: () -> Unit) {
        viewModelScope.launch {
            c.settings.setAssistantModel(model)
            c.settings.setAssistantBaseUrl(baseUrl)
            done()
        }
    }



    val ledger: StateFlow<Boolean> = c.settings.ledger.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun setLedger(on: Boolean) {
        c.appScope.launch { c.settings.setLedger(on) }
    }

    /** Whether any bean or old reflection is still on the phone. */
    val anyLedger: StateFlow<Boolean> = c.agenda.anyLedger().stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun deleteLedger() {
        c.appScope.launch { c.agenda.deleteLedger() }
    }

    val script: StateFlow<ScriptMode> = c.settings.script.stateIn(viewModelScope, SharingStarted.Eagerly, ScriptMode.Source)

    fun setScript(mode: ScriptMode) {
        viewModelScope.launch { c.settings.setScript(mode) }
    }

    val account: StateFlow<AccountInfo?> get() = c.accounts.account

    private val _accountBusy = MutableStateFlow(false)
    val accountBusy: StateFlow<Boolean> = _accountBusy.asStateFlow()
    private val _accountSaid = MutableStateFlow<String?>(null)

    /** What the last account request came to, in the service's words, until the next one. */
    val accountSaid: StateFlow<String?> = _accountSaid.asStateFlow()

    /** Runs one account request at a time; [done] is said when it went through, and [after] runs. */
    fun account(done: String? = null, after: () -> Unit = {}, request: suspend Accounts.() -> AccountResult) {
        if (_accountBusy.value) return
        _accountBusy.value = true
        _accountSaid.value = null
        viewModelScope.launch {
            when (val r = c.accounts.request()) {
                AccountResult.Done -> { _accountSaid.value = done; after() }
                is AccountResult.Refused -> _accountSaid.value = c.interfaceScript()(r.message)
            }
            _accountBusy.value = false
        }
    }

    fun logout() = viewModelScope.launch { c.accounts.logout(); _accountSaid.value = null }

    val recordingAgreed: StateFlow<Boolean> = c.settings.recordingAgreed.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    fun setRecordingAgreed(on: Boolean) = viewModelScope.launch { c.settings.setRecordingAgreed(on) }

    val speaking: StateFlow<SpeakingStyle> = c.settings.speaking.stateIn(viewModelScope, SharingStarted.Eagerly, SpeakingStyle())
    fun setAnswerLength(length: AnswerLength) = viewModelScope.launch { c.settings.setAnswerLength(length) }
    fun setAnswerPoints(points: Boolean) = viewModelScope.launch { c.settings.setAnswerPoints(points) }

    // How the journal's month looks; set once, so here rather than in the journal's menu.
    val showDaily: StateFlow<Boolean> = c.settings.monthShowsDaily.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val lunar: StateFlow<Boolean> = c.settings.calendarLunar.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    val lunarEveryDay: StateFlow<Boolean> = c.settings.lunarEveryDay.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val fastDays: StateFlow<FastDays> = c.settings.fastDays.stateIn(viewModelScope, SharingStarted.Eagerly, FastDays.Default)

    fun setShowDaily(on: Boolean) {
        viewModelScope.launch { c.settings.setMonthShowsDaily(on) }
    }

    fun setLunar(on: Boolean) {
        viewModelScope.launch { c.settings.setCalendarLunar(on) }
    }

    fun setLunarEveryDay(on: Boolean) {
        viewModelScope.launch { c.settings.setLunarEveryDay(on) }
    }

    fun setFastDays(kind: FastDays) {
        viewModelScope.launch { c.settings.setFastDays(kind) }
    }

    val notificationsAllowed: Boolean get() = c.reminders.notificationsAllowed
    val exactReminders: Boolean get() = c.reminders.exact
}

/** The pages behind the settings list; each holds what used to be one long section. */
private enum class SettingsPage(@StringRes val title: Int) {
    Display(R.string.settings_display),
    Reminders(R.string.settings_reminders),
    Backup(R.string.backup_title),
    Assistant(R.string.settings_lotus),
    Account(R.string.account_title),
    Credits(R.string.shop_title),
    Feedback(R.string.feedback_title),
}

/**
 * Settings as Muse and Lifebear keep them: a short list of grouped rows, each
 * saying where it stands, with the fields behind a second page. Keys and model
 * addresses are never on the first page.
 */
@Composable
fun SettingsScreen(onBack: () -> Unit, onAboutMe: () -> Unit = {}, credits: Boolean = false, feedback: Boolean = false) {
    val vm = lotusViewModel { SettingsViewModel(it) }
    val direct = credits || feedback
    var page by rememberSaveable { mutableStateOf(if (credits) SettingsPage.Credits else if (feedback) SettingsPage.Feedback else null) }
    // Opened at a page, Back goes back to where it was opened from, not to the list.
    BackHandler(enabled = page != null && !direct) { page = null }
    // Permissions can change in system settings while we are away.
    var resumed by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumed++
        onPauseOrDispose {}
    }
    val notifications = remember(resumed) { vm.notificationsAllowed }
    val exact = remember(resumed) { vm.exactReminders || Build.VERSION.SDK_INT < Build.VERSION_CODES.S }

    AnimatedContent(
        targetState = page,
        transitionSpec = {
            // As every page moves: in from the right, out to it, 200 ms decelerating.
            val move = tween<IntOffset>(200, easing = { t -> 1f - (1f - t) * (1f - t) * (1f - t) })
            if (targetState != null) {
                slideInHorizontally(move) { it } togetherWith (slideOutHorizontally(move) { -it / 12 } + fadeOut(tween(200), 0.6f))
            } else {
                (slideInHorizontally(move) { -it / 12 } + fadeIn(tween(200), 0.6f)) togetherWith slideOutHorizontally(move) { it }
            }.apply { targetContentZIndex = if (targetState != null) 1f else -1f }
        },
        label = "settingsPage",
    ) { p ->
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).imePadding()) {
            TopBar(stringResource(p?.title ?: R.string.settings_title), onBack = if (p == null || direct) onBack else ({ page = null }))
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(if (p == null) 0.dp else 14.dp),
            ) {
                when (p) {
                    null -> SettingsList(vm, notifications, onOpen = { page = it }, onAboutMe = onAboutMe)
                    SettingsPage.Display -> DisplayPage(vm)
                    SettingsPage.Reminders -> RemindersPage(notifications, exact, vm)
                    SettingsPage.Backup -> BackupSection()
                    SettingsPage.Assistant -> AssistantPage(vm)
                    SettingsPage.Account -> AccountPage(vm)
                    SettingsPage.Credits -> ShopPage(vm)
                    SettingsPage.Feedback -> FeedbackPage(vm)
                }
            }
        }
    }
}

@Composable
private fun SettingsList(vm: SettingsViewModel, notifications: Boolean, onOpen: (SettingsPage) -> Unit, onAboutMe: () -> Unit) {
    val script by vm.script.collectAsStateWithLifecycle()
    val modelKeySet by vm.modelKeySet.collectAsStateWithLifecycle()
    val quota by vm.quota.collectAsStateWithLifecycle()
    val ledger by vm.ledger.collectAsStateWithLifecycle()

    // A newer version, only when there is one: one quiet row, nothing else asks.
    val update by vm.update.collectAsStateWithLifecycle()
    UpdateRow(update, vm::installUpdate)

    // As in Muse, how much is left comes first.
    UsageCard(quota, modelKeySet, Modifier.padding(top = 8.dp, bottom = 8.dp)) { onOpen(if (modelKeySet) SettingsPage.Assistant else SettingsPage.Credits) }

    SettingRow(stringResource(R.string.settings_display), value = stringResource(script.label())) { onOpen(SettingsPage.Display) }
    Hairline()
    // Said only when reminders could not reach the user at all; nothing presses them to turn anything on.
    SettingRow(
        stringResource(R.string.settings_reminders),
        value = if (notifications) null else stringResource(R.string.settings_reminders_fix),
    ) { onOpen(SettingsPage.Reminders) }
    Hairline()
    // The user's own, set once here: nothing elsewhere offers it.
    SwitchRow(stringResource(R.string.settings_ledger), stringResource(R.string.settings_ledger_hint), ledger, vm::setLedger)
    // Turned off, what it kept stays, and can then be let go of for good; while in use nothing here asks it.
    val anyLedger by vm.anyLedger.collectAsStateWithLifecycle()
    var erasing by rememberSaveable { mutableStateOf(false) }
    if (!ledger && anyLedger) {
        Text(
            stringResource(R.string.settings_ledger_delete),
            style = MaterialTheme.typography.bodyLarge,
            color = Lotus.colors.fault,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clickable(role = Role.Button) { erasing = true }
                .padding(vertical = 12.dp),
        )
    }
    if (erasing) {
        AlertDialog(
            onDismissRequest = { erasing = false },
            title = { Text(stringResource(R.string.settings_ledger_delete_title)) },
            text = { Text(stringResource(R.string.settings_ledger_delete_text)) },
            confirmButton = {
                TextButton(onClick = {
                    erasing = false
                    vm.deleteLedger()
                }) { Text(stringResource(R.string.delete), color = Lotus.colors.fault) }
            },
            dismissButton = { TextButton(onClick = { erasing = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }

    Hairline()
    // How many questions are left is the card's at the top; the row only leads on.
    SettingRow(stringResource(R.string.settings_lotus)) { onOpen(SettingsPage.Assistant) }
    Hairline()
    // Where credits are, bought or redeemed; with a key of one's own there are none to have.
    if (!modelKeySet) {
        SettingRow(stringResource(R.string.shop_title), value = quota?.paid?.takeIf { it > 0 }?.let { stringResource(R.string.shop_have_short, it) }) { onOpen(SettingsPage.Credits) }
        Hairline()
    }
    // What 蓮寶 keeps in mind of the user, as Muse keeps its memory among its settings.
    SettingRow(stringResource(R.string.about_me), onClick = onAboutMe)
    Hairline()
    val account by vm.account.collectAsStateWithLifecycle()
    SettingRow(stringResource(R.string.account_title), value = account?.name ?: stringResource(R.string.account_signed_out)) { onOpen(SettingsPage.Account) }
    Hairline()
    SettingRow(stringResource(R.string.backup_title)) { onOpen(SettingsPage.Backup) }
    Hairline()
    // A problem, a wish or a thought, to those who make 蓮寶.
    SettingRow(stringResource(R.string.feedback_title)) { onOpen(SettingsPage.Feedback) }
}

/**
 * 蓮寶 as the phone's assistant. An app cannot make itself that, so the row opens the
 * system's default apps, and says so once 蓮寶 holds the place.
 */
@Composable
private fun AssistantRoleRow() {
    val context = LocalContext.current
    var resumed by remember { mutableStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumed++
        onPauseOrDispose {}
    }
    val held = remember(resumed) {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
            context.getSystemService(RoleManager::class.java)?.isRoleHeld(RoleManager.ROLE_ASSISTANT) == true
    }
    SettingRow(
        stringResource(R.string.settings_assistant_role),
        value = if (held) stringResource(R.string.settings_assistant_role_on) else null,
        subtitle = if (held) null else stringResource(R.string.settings_assistant_role_hint),
    ) {
        runCatching { context.startActivity(Intent(SystemSettings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }
            .onFailure { context.startActivity(Intent(SystemSettings.ACTION_SETTINGS)) }
    }
}

/** A note at a time of the user's choosing (每日一覽, 齋日提醒): on or off, and when. Off unless the user turns it on. */
@Composable
private fun TimedNoteRow(title: Int, on: Int, off: Int, default: Int, at: Int?, onChange: (Int?) -> Unit) {
    val context = LocalContext.current
    val clock = at?.let { "%02d:%02d".format(it / 60, it % 60) }
    // Turning it on is the moment to ask for notifications, as saving a reminder does.
    val askPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = at != null, role = Role.Switch) { checked ->
                onChange(if (checked) default else null)
                val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
                if (checked && !allowed) askPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.bodyLarge)
            Text(
                if (clock != null) stringResource(on, clock) else stringResource(off),
                style = MaterialTheme.typography.bodySmall,
                color = Lotus.colors.inkFaint,
            )
        }
        Switch(checked = at != null, onCheckedChange = null)
    }
    if (at != null && clock != null) {
        TextButton(onClick = { TimePickerDialog(context, { _, h, m -> onChange(h * 60 + m) }, at / 60, at % 60, true).show() }) {
            Text(stringResource(R.string.settings_briefing_time, clock), color = Lotus.colors.accent)
        }
    }
}

/**
 * Today's free questions: how many are used, a thin bar, when they come back. With a key of
 * one's own there is no count to show. Nothing here urges anyone to ask more or to pay.
 */
@Composable
internal fun UsageCard(quota: Quota?, ownKey: Boolean, modifier: Modifier = Modifier, onClick: (() -> Unit)? = null) {
    if (quota == null && !ownKey) return
    val shape = RoundedCornerShape(16.dp)
    Column(
        modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(R.string.settings_usage_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            if (!ownKey && quota != null) {
                Text(stringResource(R.string.settings_usage_count, quota.used, quota.limit), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
            }
        }
        if (ownKey || quota == null) {
            Text(stringResource(R.string.settings_usage_own_key), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft, modifier = Modifier.padding(top = 4.dp))
            return@Column
        }
        val f = if (quota.limit > 0) (quota.used.toFloat() / quota.limit).coerceIn(0f, 1f) else 0f
        Box(
            Modifier
                .padding(vertical = 10.dp)
                .fillMaxWidth()
                .height(4.dp)
                .clip(CircleShape)
                .background(Lotus.colors.hairline)
                .semantics { progressBarRangeInfo = ProgressBarRangeInfo(f, 0f..1f) },
        ) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(f).clip(CircleShape).background(Lotus.colors.accent))
        }
        Text(
            if (quota.usedUp) stringResource(R.string.settings_usage_done) else stringResource(R.string.settings_usage_left, quota.left),
            style = MaterialTheme.typography.bodySmall,
            color = Lotus.colors.inkFaint,
        )
        if (quota.paid > 0 || quota.memberLeft > 0) {
            Text(
                listOfNotNull(
                    quota.paid.takeIf { it > 0 }?.let { p -> stringResource(R.string.settings_usage_paid, p) },
                    quota.memberLeft.takeIf { it > 0 }?.let { stringResource(R.string.settings_usage_member, it) },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = Lotus.colors.inkSoft,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        // What each thing takes, in credits only; what a credit costs is said where credits are bought, when there is such a place.
        if (quota.price > 0) {
            Text(
                stringResource(R.string.settings_usage_prices, quota.price, quota.scripturePrice),
                style = MaterialTheme.typography.bodySmall,
                color = Lotus.colors.inkFaint,
                modifier = Modifier.padding(top = 6.dp),
            )
            if (quota.searchPrice > 0) {
                Text(
                    stringResource(R.string.settings_usage_search_price, quota.searchPrice),
                    style = MaterialTheme.typography.bodySmall,
                    color = Lotus.colors.inkFaint,
                )
            }
        }
    }
}

/** One line of the list: what it is, where it stands, and an arrow to its page. */
@Composable
private fun SettingRow(title: String, value: String? = null, subtitle: String? = null, warn: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
        }
        if (value != null) {
            Text(value, style = MaterialTheme.typography.bodyMedium, color = if (warn) Lotus.colors.fault else Lotus.colors.inkSoft, modifier = Modifier.padding(start = 12.dp))
        }
        Icon(LotusIcons.ChevronRight, null, tint = Lotus.colors.inkFaint, modifier = Modifier.padding(start = 4.dp))
    }
}

/** 新版本 0.2.0 · 更新; while it downloads, how far; if it failed, 重試. */
@Composable
private fun UpdateRow(state: UpdateState, onUpdate: () -> Unit) {
    val (release, value) = when (state) {
        UpdateState.None -> return
        is UpdateState.Available -> state.release to stringResource(R.string.update_action)
        is UpdateState.Downloading -> state.release to stringResource(R.string.update_downloading, (state.progress * 100).toInt())
        is UpdateState.Ready -> state.release to stringResource(R.string.update_install)
        is UpdateState.Failed -> state.release to stringResource(R.string.update_retry)
    }
    SettingRow(
        stringResource(R.string.update_title, release.version),
        value = value,
        subtitle = stringResource(R.string.update_hint),
        warn = state is UpdateState.Failed,
        onClick = { if (state !is UpdateState.Downloading) onUpdate() },
    )
    Hairline()
}

@Composable
private fun DisplayPage(vm: SettingsViewModel) {
    val script by vm.script.collectAsStateWithLifecycle()
    Text(stringResource(R.string.settings_script), style = MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ScriptMode.entries.forEach { m -> Choice(stringResource(m.label()), script == m) { vm.setScript(m) } }
    }
    Text(stringResource(R.string.settings_script_hint), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)

    val showDaily by vm.showDaily.collectAsStateWithLifecycle()
    val lunar by vm.lunar.collectAsStateWithLifecycle()
    val lunarEveryDay by vm.lunarEveryDay.collectAsStateWithLifecycle()
    val fastDays by vm.fastDays.collectAsStateWithLifecycle()
    Text(stringResource(R.string.tab_journal), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 24.dp))
    SwitchRow(stringResource(R.string.journal_show_daily), null, showDaily) { vm.setShowDaily(it) }
    SwitchRow(stringResource(R.string.journal_lunar), null, lunar) { vm.setLunar(it) }
    if (lunar) {
        SwitchRow(stringResource(R.string.journal_lunar_every_day), stringResource(R.string.journal_lunar_every_day_hint), lunarEveryDay) { vm.setLunarEveryDay(it) }
        Text(stringResource(R.string.fast_days), style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FastDays.entries.forEach { k -> Choice(stringResource(k.label()), fastDays == k) { vm.setFastDays(k) } }
        }
    }
}

@Composable
private fun SwitchRow(title: String, subtitle: String?, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(value = on, role = Role.Switch, onValueChange = onChange).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
        }
        Switch(checked = on, onCheckedChange = null)
    }
}

@Composable
private fun RemindersPage(notifications: Boolean, exact: Boolean, vm: SettingsViewModel) {
    val context = LocalContext.current
    val briefingAt by vm.briefingAt.collectAsStateWithLifecycle()
    TimedNoteRow(R.string.settings_briefing, R.string.settings_briefing_on, R.string.settings_briefing_off, Briefing.DEFAULT_AT, briefingAt, vm::setBriefingAt)
    val fastEveAt by vm.fastEveAt.collectAsStateWithLifecycle()
    TimedNoteRow(R.string.settings_fast_eve, R.string.settings_fast_eve_on, R.string.settings_fast_eve_off, Briefing.DEFAULT_EVE_AT, fastEveAt, vm::setFastEveAt)
    // What the system holds back, only while it does; each row opens the place to change it.
    if (!notifications || !exact) Hairline(Modifier.padding(vertical = 8.dp))
    if (!notifications) {
        SettingRow(stringResource(R.string.settings_notifications), subtitle = stringResource(R.string.settings_notifications_off)) {
            context.startActivity(
                Intent(SystemSettings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(SystemSettings.EXTRA_APP_PACKAGE, context.packageName),
            )
        }
    }
    if (!exact && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        SettingRow(stringResource(R.string.settings_exact), subtitle = stringResource(R.string.settings_exact_off)) {
            context.startActivity(Intent(SystemSettings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, "package:${context.packageName}".toUri()))
        }
    }
}

@Composable
private fun AssistantPage(vm: SettingsViewModel) {
    val context = LocalContext.current
    val modelKeySet by vm.modelKeySet.collectAsStateWithLifecycle()
    // 說話方式: how long, and whether as points; who 蓮寶 is stays as it is.
    val speaking by vm.speaking.collectAsStateWithLifecycle()
    Text(stringResource(R.string.settings_speaking), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AnswerLength.entries.forEach { l -> Choice(stringResource(l.label()), speaking.length == l) { vm.setAnswerLength(l) } }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Choice(stringResource(R.string.speaking_prose), !speaking.points) { vm.setAnswerPoints(false) }
        Choice(stringResource(R.string.speaking_points), speaking.points) { vm.setAnswerPoints(true) }
    }
    Hairline(Modifier.padding(vertical = 8.dp))
    val recordingAgreed by vm.recordingAgreed.collectAsStateWithLifecycle()
    SwitchRow(stringResource(R.string.settings_recording), stringResource(R.string.settings_recording_hint), recordingAgreed) { vm.setRecordingAgreed(it) }
    Hairline()
    AssistantRoleRow()
    // A key is for the few who have one, so its fields stay folded until asked for; a redeem code is in 積分.
    Hairline()
    var own by rememberSaveable { mutableStateOf(false) }
    FoldRow(stringResource(R.string.settings_lotus_own_key), own, if (modelKeySet) stringResource(R.string.settings_key_saved_short) else null) { own = !own }
    if (!own) return
    KeyRow(stringResource(R.string.settings_model_key), modelKeySet)
    Text(stringResource(R.string.settings_model_hint), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
    if (!modelKeySet) {
        TextButton(onClick = { context.startActivity(Intent(Intent.ACTION_VIEW, SILICONFLOW_INVITE.toUri())) }) {
            Text(stringResource(R.string.settings_get_key), color = Lotus.colors.accent)
        }
        Text(stringResource(R.string.settings_invite_note), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
    }
    KeyEditor(stringResource(R.string.settings_key_input), isSet = modelKeySet, onSave = vm::saveModelKey, onRemove = vm::removeModelKey)
    Hairline(Modifier.padding(vertical = 8.dp))
    EndpointEditor(vm)
}

/**
 * 積分, as Lifebear keeps its coins: what is held at the top, then what credits are exchanged for (each drawn as
 * it is, its price on a button), then the packs, then a redeem code and where credits went. Every pack is the
 * same rate, so none is marked better, and nothing here says to buy or is put up for a while only.
 * Paying is on the payment page in the browser (Waffo's); the credits come when it says it is paid, read again on return.
 */
@Composable
private fun ShopPage(vm: SettingsViewModel) {
    val context = LocalContext.current
    val quota by vm.quota.collectAsStateWithLifecycle()
    val shop by vm.shop.collectAsStateWithLifecycle()
    val failed by vm.shopFailed.collectAsStateWithLifecycle()
    val buying by vm.buying.collectAsStateWithLifecycle()
    val lotusOwned by vm.lotusOwned.collectAsStateWithLifecycle()
    LifecycleResumeEffect(Unit) {
        vm.loadShop()
        onPauseOrDispose {}
    }
    Column(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(stringResource(R.string.shop_have), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
        Text("${quota?.paid ?: 0}", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 4.dp))
        quota?.let { q ->
            Text(
                listOfNotNull(
                    stringResource(R.string.shop_free_today, q.freeLeft),
                    q.memberLeft.takeIf { it > 0 }?.let { stringResource(R.string.settings_usage_member, it) },
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = Lotus.colors.inkFaint,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }

    // What credits are exchanged for: only what this app knows how to draw, each once and for good.
    val s = shop
    val items = s?.items.orEmpty().filter { it.id in SHOP_ITEMS }
    if (items.isNotEmpty()) {
        ShopHeading(stringResource(R.string.shop_items))
        var asking by remember { mutableStateOf<ShopItem?>(null) }
        items.forEach { item ->
            val owned = item.id == "lotus" && lotusOwned
            ItemRow(item, owned) { vm.resetExchange(); asking = item }
        }
        asking?.let { item ->
            val state by vm.exchanging.collectAsStateWithLifecycle()
            ExchangeDialog(
                state = state,
                price = item.price,
                paid = quota?.paid,
                onExchange = { vm.exchangeLotus { asking = null } },
                onCredits = null,
                onDismiss = { asking = null },
            )
        }
    }

    ShopHeading(stringResource(R.string.shop_packs))
    when {
        s != null && s.open -> s.packs.forEachIndexed { i, pack ->
            if (i > 0) Hairline()
            Row(Modifier.fillMaxWidth().heightIn(min = 64.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.shop_pack, pack.credits), style = MaterialTheme.typography.titleMedium)
                    if (pack.wechatOnly) {
                        Text(stringResource(R.string.shop_pack_wechat_only), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
                    }
                }
                OutlinedButton(
                    onClick = { vm.buy(pack.id) { url -> context.startActivity(Intent(Intent.ACTION_VIEW, url.toUri())) } },
                    enabled = buying == null,
                ) { Text(if (buying == pack.id) "…" else pack.price) }
            }
        }
        s != null -> Text(stringResource(R.string.shop_closed), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
        failed -> Text(stringResource(R.string.shop_failed), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
        else -> Box(Modifier.fillMaxWidth().height(64.dp))
    }
    Hairline(Modifier.padding(top = 8.dp))
    var redeeming by rememberSaveable { mutableStateOf(false) }
    FoldRow(stringResource(R.string.redeem_label), redeeming) { redeeming = !redeeming }
    if (redeeming) RedeemRow(vm)
    Hairline()
    var showHistory by rememberSaveable { mutableStateOf(false) }
    FoldRow(stringResource(R.string.shop_history), showHistory) {
        showHistory = !showHistory
        if (showHistory) vm.loadHistory()
    }
    if (showHistory) HistoryList(vm)
    Hairline()
    Text(stringResource(R.string.shop_note), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint, modifier = Modifier.padding(top = 8.dp))
}

/** What the app can draw for the shop; an id the service lists that is not here waits for an app that can. */
private val SHOP_ITEMS = setOf("lotus")

@Composable
private fun ShopHeading(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge, color = Lotus.colors.inkSoft, modifier = Modifier.padding(top = 20.dp))
}

/** One thing to exchange: itself as it is drawn, its name and what it is, and its price or that it is had. */
@Composable
private fun ItemRow(item: ShopItem, owned: Boolean, onExchange: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(88.dp).clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceContainerLow),
            contentAlignment = Alignment.Center,
        ) {
            // The counter's own lotus, still, with flowers already open, so what is had is what is seen.
            val still = remember { CounterStage().also { it.setCount(LOTUS_PREVIEW) } }
            CounterCanvas(still, CounterMode.Lotus, animate = false, modifier = Modifier.fillMaxSize().padding(6.dp))
        }
        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
            Text(stringResource(R.string.shop_item_lotus), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.shop_item_lotus_hint), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
        }
        if (owned) {
            Text(stringResource(R.string.shop_owned), style = MaterialTheme.typography.labelLarge, color = Lotus.colors.inkSoft)
        } else {
            OutlinedButton(onClick = onExchange) { Text(stringResource(R.string.shop_price, item.price)) }
        }
    }
}

/** How many 聲 the preview has counted: two flowers open and a third on its way. */
private const val LOTUS_PREVIEW = 108 * 2 + 60

/** Where credits came from and went, newest first; a day's questions are one line. */
@Composable
private fun HistoryList(vm: SettingsViewModel) {
    val lines by vm.history.collectAsStateWithLifecycle()
    val failed by vm.historyFailed.collectAsStateWithLifecycle()
    val l = lines
    when {
        failed -> Text(stringResource(R.string.shop_failed), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkSoft)
        l == null -> Box(Modifier.fillMaxWidth().height(40.dp))
        l.isEmpty() -> Text(stringResource(R.string.shop_history_none), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
        else -> Column {
            val zone = remember { java.time.ZoneId.systemDefault() }
            l.forEach { line ->
                val day = java.time.Instant.ofEpochMilli(line.at).atZone(zone).toLocalDate()
                Row(Modifier.fillMaxWidth().heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(R.string.journal_date, day.monthValue, day.dayOfMonth), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint, modifier = Modifier.width(64.dp))
                    Text(stringResource(kindLabel(line.kind, line.delta)), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    Text(if (line.delta > 0) "+${line.delta}" else "${line.delta}", style = MaterialTheme.typography.bodyMedium, color = if (line.delta > 0) Lotus.colors.ink else Lotus.colors.inkSoft)
                }
            }
        }
    }
}

private fun kindLabel(kind: String, delta: Int): Int = when (kind) {
    "purchase" -> R.string.shop_kind_purchase
    "redeem" -> R.string.shop_kind_redeem
    "unlock" -> R.string.shop_kind_unlock
    "paid_back" -> R.string.shop_kind_paid_back
    "member" -> R.string.shop_kind_member
    "moved" -> if (delta > 0) R.string.shop_kind_moved_in else R.string.shop_kind_moved_out
    "asking" -> R.string.shop_kind_asking
    else -> R.string.shop_kind_other
}

/**
 * 意見回饋: what kind, the words, a way to answer if the user likes, and plainly what goes with it. After a crash its
 * record can go too, seen first; nothing is sent until 送出.
 */
@Composable
private fun FeedbackPage(vm: SettingsViewModel) {
    val crash by vm.crash.collectAsStateWithLifecycle()
    val sending by vm.feedbackSending.collectAsStateWithLifecycle()
    val sent by vm.feedbackSent.collectAsStateWithLifecycle()
    var kind by rememberSaveable { mutableStateOf(if (crash != null) "bug" else "idea") }
    var text by rememberSaveable { mutableStateOf("") }
    var contact by rememberSaveable { mutableStateOf("") }
    var withLog by rememberSaveable { mutableStateOf(true) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
        listOf("bug" to R.string.feedback_bug, "idea" to R.string.feedback_idea, "other" to R.string.feedback_other).forEach { (k, label) ->
            Choice(stringResource(label), kind == k) { kind = k }
        }
    }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it.take(4000) },
        placeholder = {
            Text(stringResource(when (kind) { "bug" -> R.string.feedback_bug_hint; "idea" -> R.string.feedback_idea_hint; else -> R.string.feedback_other_hint }))
        },
        minLines = 5,
        modifier = Modifier.fillMaxWidth(),
    )
    val log = crash
    if (kind == "bug" && log != null) {
        SwitchRow(stringResource(R.string.feedback_with_log), stringResource(R.string.feedback_with_log_hint), withLog) { withLog = it }
        var seeing by rememberSaveable { mutableStateOf(false) }
        FoldRow(stringResource(R.string.feedback_see_log), seeing) { seeing = !seeing }
        if (seeing) {
            Text(
                log,
                style = MaterialTheme.typography.bodySmall.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
                color = Lotus.colors.inkSoft,
                modifier = Modifier.fillMaxWidth().heightIn(max = 240.dp).verticalScroll(rememberScrollState()),
            )
        }
    }
    OutlinedTextField(
        value = contact,
        onValueChange = { contact = it.take(200) },
        label = { Text(stringResource(R.string.feedback_contact)) },
        supportingText = { Text(stringResource(R.string.feedback_contact_hint)) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
        modifier = Modifier.fillMaxWidth(),
    )
    Text(stringResource(R.string.feedback_goes_with, vm.about.line), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
    val canSend = !sending && (text.isNotBlank() || (kind == "bug" && log != null && withLog))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        FilledTonalButton(onClick = { vm.sendFeedback(kind, text, contact, withLog) { text = "" } }, enabled = canSend) {
            Text(stringResource(R.string.feedback_send))
        }
    }
    sent?.let {
        Text(
            stringResource(if (it) R.string.feedback_thanks else R.string.feedback_failed),
            style = MaterialTheme.typography.bodyMedium,
            color = if (it) Lotus.colors.inkSoft else Lotus.colors.fault,
            modifier = Modifier.semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite },
        )
    }
}

/** A row that opens what lies under it in place. */
@Composable
private fun FoldRow(title: String, open: Boolean, value: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
        if (value != null) Text(value, style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
        Icon(if (open) LotusIcons.ChevronDown else LotusIcons.ChevronRight, null, tint = Lotus.colors.inkFaint, modifier = Modifier.padding(start = 4.dp))
    }
}

private fun AnswerLength.label(): Int = when (this) {
    AnswerLength.Short -> R.string.speaking_short
    AnswerLength.Usual -> R.string.speaking_usual
    AnswerLength.Long -> R.string.speaking_long
}

/** A redeem code adds credits or a membership to this phone; what it did is said in words. */
@Composable
private fun RedeemRow(vm: SettingsViewModel) {
    var code by remember { mutableStateOf("") }
    val result by vm.redeemed.collectAsStateWithLifecycle()
    val busy by vm.redeeming.collectAsStateWithLifecycle()
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = code,
            onValueChange = { code = it.uppercase().take(24) },
            label = { Text(stringResource(R.string.redeem_label)) },
            placeholder = { Text("XXXX-XXXX-XXXX-XXXX") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
            modifier = Modifier.weight(1f),
        )
        FilledTonalButton(onClick = { vm.redeem(code) { code = "" } }, enabled = code.isNotBlank() && !busy) {
            Text(stringResource(R.string.redeem_action))
        }
    }
    result?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkSoft, modifier = Modifier.padding(top = 4.dp)) }
}

@Composable
private fun KeyRow(title: String, isSet: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Text(
            stringResource(if (isSet) R.string.settings_key_set else R.string.settings_key_unset),
            color = if (isSet) Lotus.colors.good else Lotus.colors.inkFaint,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

/** A key field that never shows the stored key: it only replaces or removes it. */
@Composable
private fun KeyEditor(label: String, isSet: Boolean, onSave: (String, () -> Unit) -> Unit, onRemove: () -> Unit) {
    var input by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = input,
        onValueChange = { input = it; saved = false },
        label = { Text(label) },
        singleLine = true,
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = Modifier.fillMaxWidth(),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        FilledTonalButton(onClick = { onSave(input) { input = ""; saved = true } }, enabled = input.isNotBlank()) {
            Text(stringResource(R.string.settings_key_save))
        }
        if (isSet) {
            TextButton(onClick = onRemove) { Text(stringResource(R.string.settings_key_remove), color = Lotus.colors.fault) }
        }
        if (saved) Text(stringResource(R.string.settings_key_saved), color = Lotus.colors.good, style = MaterialTheme.typography.bodySmall)
    }
}

/** Which model, at which OpenAI-compatible address; blank keeps the defaults. */
@Composable
private fun EndpointEditor(vm: SettingsViewModel) {
    val model by vm.model.collectAsStateWithLifecycle()
    val baseUrl by vm.baseUrl.collectAsStateWithLifecycle()
    var modelInput by remember(model) { mutableStateOf(model) }
    var urlInput by remember(baseUrl) { mutableStateOf(baseUrl) }
    var saved by remember { mutableStateOf(false) }
    OutlinedTextField(
        value = modelInput,
        onValueChange = { modelInput = it; saved = false },
        label = { Text(stringResource(R.string.settings_model_name)) },
        placeholder = { Text(OpenAiCompatModel.DEFAULT_MODEL) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
    val urlValid = urlInput.isBlank() || OpenAiCompatModel.isValidBaseUrl(urlInput)
    OutlinedTextField(
        value = urlInput,
        onValueChange = { urlInput = it; saved = false },
        label = { Text(stringResource(R.string.settings_model_url)) },
        placeholder = { Text(OpenAiCompatModel.SILICONFLOW) },
        isError = !urlValid,
        supportingText = if (urlValid) null else ({ Text(stringResource(R.string.settings_model_url_invalid)) }),
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        modifier = Modifier.fillMaxWidth(),
    )
    val check by vm.check.collectAsStateWithLifecycle()
    var picking by remember { mutableStateOf(false) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        FilledTonalButton(
            onClick = { vm.saveEndpoint(modelInput, urlInput) { saved = true } },
            enabled = urlValid && (modelInput.trim() != model || urlInput.trim() != baseUrl),
        ) { Text(stringResource(R.string.settings_model_save)) }
        TextButton(onClick = vm::testConnection, enabled = check != SettingsViewModel.Check.Running) {
            Text(stringResource(R.string.settings_model_test), color = Lotus.colors.accent)
        }
        if (saved) Text(stringResource(R.string.settings_key_saved_short), color = Lotus.colors.good, style = MaterialTheme.typography.bodySmall)
    }
    when (val c = check) {
        SettingsViewModel.Check.Idle -> Unit
        SettingsViewModel.Check.Running -> Text(stringResource(R.string.settings_model_testing), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
        is SettingsViewModel.Check.Failed -> Text(
            stringResource(
                when (c.kind) {
                    AskFailure.Kind.NeedsKey -> R.string.settings_model_need_key
                    AskFailure.Kind.Unauthorized -> R.string.settings_model_bad_key
                    AskFailure.Kind.Network -> R.string.chat_err_network
                    else -> R.string.settings_model_failed
                },
            ) + (c.words?.let { "（$it）" } ?: ""),
            style = MaterialTheme.typography.bodySmall,
            color = Lotus.colors.fault,
        )
        is SettingsViewModel.Check.Ok -> Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(if (c.current) R.string.settings_model_ok else R.string.settings_model_missing, c.models.size),
                style = MaterialTheme.typography.bodySmall,
                color = if (c.current) Lotus.colors.good else Lotus.colors.fault,
            )
            Box {
                TextButton(onClick = { picking = true }) { Text(stringResource(R.string.settings_model_pick), color = Lotus.colors.accent) }
                LotusMenu(expanded = picking, onDismissRequest = { picking = false }) {
                    c.models.forEach { id ->
                        LotusMenuItem(text = { Text(id, style = MaterialTheme.typography.bodyMedium) }, onClick = {
                            modelInput = id
                            saved = false
                            picking = false
                        })
                    }
                }
            }
        }
    }
}
