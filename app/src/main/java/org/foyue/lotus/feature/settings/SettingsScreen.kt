package org.foyue.lotus.feature.settings

import org.foyue.lotus.sync.Opening
import org.foyue.lotus.sync.SyncProblem
import org.foyue.lotus.sync.SyncStatus
import org.foyue.lotus.ui.theme.AppLook
import android.Manifest
import android.app.TimePickerDialog
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings as SystemSettings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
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
import org.foyue.lotus.BuildConfig
import org.foyue.lotus.R
import org.foyue.lotus.share.Poster
import org.foyue.lotus.share.PosterBody
import org.foyue.lotus.share.PosterSheet
import org.foyue.lotus.share.Shared
import org.foyue.lotus.ask.AskFailure
import org.foyue.lotus.assistant.AccountInfo
import org.foyue.lotus.assistant.AccountResult
import org.foyue.lotus.assistant.Accounts
import org.foyue.lotus.assistant.FeedbackAbout
import org.foyue.lotus.assistant.OpenAiCompatModel
import org.foyue.lotus.assistant.Quota
import org.foyue.lotus.core.FastDays
import org.foyue.lotus.core.SecretStore
import org.foyue.lotus.data.AnswerLength
import org.foyue.lotus.data.ScriptMode
import org.foyue.lotus.data.SpeakingStyle
import org.foyue.lotus.feature.journal.label
import org.foyue.lotus.feature.reader.label
import org.foyue.lotus.reminder.Briefing
import org.foyue.lotus.ui.components.Choice
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.LotusMenu
import org.foyue.lotus.ui.components.LotusMenuItem
import org.foyue.lotus.ui.components.TopBar
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.update.Checked
import org.foyue.lotus.update.UpdateState

/**
 * Where to sign up with SiliconFlow for a key of one's own: the project's invite link. After the
 * real-name check both the new user and the project get SiliconFlow's voucher; the project's pays
 * for everyone's free credits, and the screen says so.
 */

/** 蓮友園地: what others chose to show of what they wrote, and our answers, on the site. */
private const val COMMUNITY_URL = "https://lotus.foyue.org/community.html"

class SettingsViewModel(private val c: AppContainer) : ViewModel() {
    /** A newer version on the site, if there is one, and how far its download has come. */
    val update: StateFlow<UpdateState> = c.updates.state

    /** Whether this build looks for its own new versions: the site's release build; never Google Play's, nor a debug build. */
    val updatesItself: Boolean = c.updates.enabled

    fun installUpdate() {
        viewModelScope.launch { c.updates.update() }
    }

    private val _checking = MutableStateFlow(false)
    /** The version line was tapped and the site is being asked. */
    val checking: StateFlow<Boolean> = _checking.asStateFlow()
    private val _checked = MutableStateFlow<Checked?>(null)
    /** What the last tap on the version line found; nothing until it is tapped. */
    val checked: StateFlow<Checked?> = _checked.asStateFlow()

    fun checkNow() {
        if (_checking.value) return
        _checking.value = true
        viewModelScope.launch {
            try {
                _checked.value = c.updates.check(force = true) ?: Checked.Latest
            } finally {
                _checking.value = false
            }
        }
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

    /** The last time the app closed by itself, if the user has not yet sent or put it away. */
    val crash: StateFlow<String?> = c.crashes.last

    /** What goes with a message, said on the page. */
    val about = FeedbackAbout(BuildConfig.VERSION_NAME, "Android ${Build.VERSION.RELEASE}", "${Build.MANUFACTURER} ${Build.MODEL}".trim())

    val feedbackSending = MutableStateFlow(false)
    /** Whether the last message went: null before one is sent. */
    val feedbackSent = MutableStateFlow<Boolean?>(null)

    fun sendFeedback(kind: String, text: String, contact: String, withLog: Boolean, open: Boolean, done: () -> Unit) {
        if (feedbackSending.value) return
        feedbackSending.value = true
        feedbackSent.value = null
        viewModelScope.launch {
            val log = crash.value.takeIf { withLog && kind == "bug" }
            feedbackSent.value = try {
                c.service.feedback(kind, text, contact, log, about, open && text.isNotBlank())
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

    val look: StateFlow<AppLook> = c.settings.appLook.map(AppLook::of).stateIn(viewModelScope, SharingStarted.Eagerly, AppLook.Plain)

    fun setLook(look: AppLook) {
        viewModelScope.launch { c.settings.setAppLook(look.key) }
    }

    val account: StateFlow<AccountInfo?> get() = c.accounts.account

    private val _accountBusy = MutableStateFlow(false)
    val accountBusy: StateFlow<Boolean> = _accountBusy.asStateFlow()
    private val _accountSaid = MutableStateFlow<String?>(null)

    /** What the last account request came to, in the service's words, until the next one. */
    val accountSaid: StateFlow<String?> = _accountSaid.asStateFlow()
    private val _accountAt = MutableStateFlow<AccountPart?>(null)

    /** Which part of the page the request running, or the last said, belongs to: its words stand under its button. */
    internal val accountAt: StateFlow<AccountPart?> = _accountAt.asStateFlow()
    private val _codeSentAt = MutableStateFlow(0L)

    /** When a code last went to an email, so the button waits the minute the service does before another. */
    val codeSentAt: StateFlow<Long> = _codeSentAt.asStateFlow()

    /**
     * Runs one account request at a time, for [at]; [done] is said when it went through, under [doneAt] (the part that
     * is on the page by then), and [after] runs. [code]: a code went to an email when it went through.
     */
    internal fun account(
        at: AccountPart,
        done: String? = null,
        doneAt: AccountPart = at,
        code: Boolean = false,
        after: () -> Unit = {},
        request: suspend Accounts.() -> AccountResult,
    ) {
        if (_accountBusy.value) return
        _accountBusy.value = true
        _accountSaid.value = null
        _accountAt.value = at
        viewModelScope.launch {
            when (val r = c.accounts.request()) {
                AccountResult.Done -> {
                    _accountSaid.value = done
                    _accountAt.value = doneAt
                    if (code) _codeSentAt.value = System.currentTimeMillis()
                    // Signed in: sync looks at once whether it is still this account's, and goes on if it is.
                    if (at == AccountPart.Enter || at == AccountPart.Reset) c.sync.request(0)
                    after()
                }
                // Signed up by email: the code for binding it has gone, and binding is what the page shows next.
                is AccountResult.Mailed -> {
                    _accountSaid.value = c.appContext.getString(R.string.account_mailed, r.email)
                    _accountAt.value = AccountPart.Bind
                    _codeSentAt.value = System.currentTimeMillis()
                    after()
                }
                is AccountResult.Refused -> _accountSaid.value = c.interfaceScript()(r.message)
            }
            _accountBusy.value = false
        }
    }

    fun logout() = viewModelScope.launch {
        c.accounts.logout()
        _syncStep.value = SyncStep.Idle
        _accountSaid.value = c.appContext.getString(R.string.account_signed_out_said)
        _accountAt.value = AccountPart.Enter
    }

    /** The account deleted on the service; sync here is let go with it, and this phone's own data stays. */
    fun deleteAccount(password: String, after: () -> Unit) = account(
        AccountPart.Delete,
        done = c.appContext.getString(R.string.account_deleted),
        doneAt = AccountPart.Enter,
        after = after,
    ) {
        delete(password).also {
            if (it == AccountResult.Done) {
                c.sync.accountGone()
                _syncStep.value = SyncStep.Idle
            }
        }
    }

    /** Sync as it stands, and where turning it on has got to (docs/SYNC.md). */
    val sync: StateFlow<SyncStatus> get() = c.sync.status
    private val _syncStep = MutableStateFlow<SyncStep>(SyncStep.Idle)
    internal val syncStep: StateFlow<SyncStep> = _syncStep.asStateFlow()

    /**
     * The switch turned on: first what sync means, in a few plain lines, and, when this phone's rows came from another
     * account's sync, that they would go into this one.
     */
    fun syncAsk() = viewModelScope.launch {
        _accountSaid.value = null
        _accountAt.value = AccountPart.Sync
        _syncStep.value = SyncStep.Explain(other = c.sync.heldForAnother())
    }

    fun syncBack() {
        _accountSaid.value = null
        _syncStep.value = SyncStep.Idle
    }

    fun syncOff() = viewModelScope.launch {
        c.sync.pause()
        _syncStep.value = SyncStep.Idle
    }

    /** Photos and files sent and fetched on mobile data too; Wi-Fi only until turned on. */
    val syncFilesOnMobile: StateFlow<Boolean> = c.settings.syncFilesOnMobile.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    fun setSyncFilesOnMobile(on: Boolean) = viewModelScope.launch {
        c.settings.setSyncFilesOnMobile(on)
        if (on) c.sync.request(0)
    }

    fun syncStart() = opening { c.sync.open() }

    /** The account's password, so this phone has the key it makes; then on as far as it goes. */
    fun syncPassword(password: String) = opening {
        when (val r = c.accounts.confirm(password)) {
            AccountResult.Done, is AccountResult.Mailed -> if (c.sync.status.value.on) Opening.Started.also { c.sync.request(0) } else c.sync.open()
            is AccountResult.Refused -> Opening.Failed(SyncProblem.Failed, r.message)
        }
    }

    fun syncCodeKept() = opening { c.sync.keepCode() }

    fun syncRecover(code: String) = opening {
        c.sync.recover(code).let { if (it == Opening.Recovery) Opening.Failed(SyncProblem.Recovery, c.appContext.getString(R.string.sync_wrong_code)) else it }
    }

    /** Deletes the vault; [startOver], this phone's data then begins a new one. */
    fun syncErase(startOver: Boolean) = opening {
        val r = c.sync.erase()
        when {
            r != Opening.Started -> r
            startOver -> c.sync.open()
            else -> r.also { _accountSaid.value = c.appContext.getString(R.string.sync_erased) }
        }
    }

    private fun opening(step: suspend () -> Opening) {
        if (_accountBusy.value) return
        _accountBusy.value = true
        _accountSaid.value = null
        _accountAt.value = AccountPart.Sync
        viewModelScope.launch {
            when (val r = step()) {
                Opening.Started -> _syncStep.value = SyncStep.Idle
                Opening.Password -> _syncStep.value = SyncStep.Password
                Opening.Recovery -> _syncStep.value = SyncStep.Recovery
                is Opening.NewCode -> _syncStep.value = SyncStep.Code(r.code)
                is Opening.Failed -> _accountSaid.value = r.message?.let { c.interfaceScript()(it) } ?: c.appContext.getString(problemText(r.problem))
            }
            _accountBusy.value = false
        }
    }

    val recordingAgreed: StateFlow<Boolean> = c.settings.recordingAgreed.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    fun setRecordingAgreed(on: Boolean) = viewModelScope.launch { c.settings.setRecordingAgreed(on) }

    /** 幫助改進蓮寶 (docs/INSIGHT.md): how the app is used and its crashes go to the project while on. */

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
    Feedback(R.string.feedback_title),
}

/**
 * Settings as Muse and Lifebear keep them: a short list of grouped rows, each
 * saying where it stands, with the fields behind a second page. Keys and model
 * addresses are never on the first page.
 */
@Composable
fun SettingsScreen(onBack: () -> Unit, onAboutMe: () -> Unit = {}, onShop: () -> Unit = {}, feedback: Boolean = false) {
    val vm = lotusViewModel { SettingsViewModel(it) }
    val direct = feedback
    var page by rememberSaveable { mutableStateOf(if (feedback) SettingsPage.Feedback else null) }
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
                    null -> SettingsList(vm, notifications, onOpen = { page = it }, onAboutMe = onAboutMe, onShop = onShop)
                    SettingsPage.Display -> DisplayPage(vm)
                    SettingsPage.Reminders -> RemindersPage(notifications, exact, vm)
                    SettingsPage.Backup -> BackupSection()
                    SettingsPage.Assistant -> AssistantPage(vm)
                    SettingsPage.Account -> AccountPage(vm)
                    SettingsPage.Feedback -> FeedbackPage(vm)
                }
            }
        }
    }
}

@Composable
private fun SettingsList(vm: SettingsViewModel, notifications: Boolean, onOpen: (SettingsPage) -> Unit, onAboutMe: () -> Unit, onShop: () -> Unit) {
    val script by vm.script.collectAsStateWithLifecycle()
    val modelKeySet by vm.modelKeySet.collectAsStateWithLifecycle()
    val quota by vm.quota.collectAsStateWithLifecycle()
    val ledger by vm.ledger.collectAsStateWithLifecycle()

    // A newer version, only when there is one: one quiet row, nothing else asks.
    val update by vm.update.collectAsStateWithLifecycle()
    UpdateRow(update, vm::installUpdate)

    // As in Muse, how much is left comes first.
    UsageCard(quota, modelKeySet, Modifier.padding(top = 8.dp, bottom = 8.dp)) { if (modelKeySet) onOpen(SettingsPage.Assistant) else onShop() }

    SettingRow(stringResource(R.string.settings_display), value = stringResource(script.label())) { onOpen(SettingsPage.Display) }
    Hairline()
    // Said only when reminders could not reach the user at all; nothing presses them to turn anything on.
    SettingRow(
        stringResource(R.string.settings_reminders),
        value = if (notifications) null else stringResource(R.string.settings_reminders_fix),
    ) { onOpen(SettingsPage.Reminders) }
    Hairline()
    // The 功過格 is put on the 功課 page, or away, on that page itself (from its painted ＋), not here.
    // How many questions are left is the card's at the top; the row only leads on.
    SettingRow(stringResource(R.string.settings_lotus)) { onOpen(SettingsPage.Assistant) }
    Hairline()
    // 商店 is a section of its own (`feature/shop`); this row only leads there, saying what is held.
    SettingRow(stringResource(R.string.shop_title), value = quota?.let { stringResource(R.string.shop_have_short, it.total) }, onClick = onShop)
    Hairline()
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
    Hairline()
    // 蓮寶 itself as a poster, for whoever the user would pass it to; nothing here asks them to, or counts it.
    var poster by remember { mutableStateOf<Poster?>(null) }
    SettingRow(stringResource(R.string.share_app)) { poster = Poster(PosterBody.App, Shared.App) }
    poster?.let { PosterSheet(it, onDismiss = { poster = null }) }

    val checking by vm.checking.collectAsStateWithLifecycle()
    val checked by vm.checked.collectAsStateWithLifecycle()
    VersionLine(update, checking, checked, looks = vm.updatesItself, onCheck = vm::checkNow, onUpdate = vm::installUpdate)
}

/**
 * The version on the phone, quiet at the list's foot. The app looks at the site by itself; a tap
 * here looks now, and says what it found on the line under it. A newer one found is offered right
 * here as well as in the row at the top, as the top is out of sight down here.
 */
@Composable
private fun VersionLine(update: UpdateState, checking: Boolean, checked: Checked?, looks: Boolean, onCheck: () -> Unit, onUpdate: () -> Unit) {
    val said = when {
        update is UpdateState.Downloading -> stringResource(R.string.update_downloading, (update.progress * 100).toInt())
        update is UpdateState.Ready -> stringResource(R.string.update_install)
        update is UpdateState.Failed -> stringResource(if (update.reason != null) R.string.update_install_retry else R.string.update_retry)
        update is UpdateState.Available && checked != null ->
            stringResource(R.string.update_title, update.release.version) + " · " + stringResource(R.string.update_action)
        checking -> stringResource(R.string.update_checking)
        checked == Checked.Latest -> stringResource(R.string.update_latest)
        checked == Checked.Unreachable -> stringResource(R.string.update_unreachable)
        else -> null
    }
    val offering = update !is UpdateState.None && (checked != null || update !is UpdateState.Available)
    Column(
        Modifier.fillMaxWidth().padding(top = 24.dp).heightIn(min = 48.dp)
            // A build that never looks (Google Play's, a debug build) only says its version: a tap there would say
            // 已是最新版本 without having looked.
            .then(
                if (!looks) Modifier else Modifier.clickable(role = Role.Button) {
                    when {
                        update is UpdateState.Downloading -> Unit
                        offering -> onUpdate()
                        else -> onCheck()
                    }
                },
            )
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(stringResource(R.string.settings_version, BuildConfig.VERSION_NAME), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
        if (said != null) {
            Text(
                said,
                style = MaterialTheme.typography.bodySmall,
                color = if (update is UpdateState.Failed || (checked == Checked.Unreachable && !offering)) Lotus.colors.fault else Lotus.colors.inkSoft,
                modifier = Modifier.padding(top = 2.dp).semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite },
            )
        }
    }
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

/** A note at a time of the user's choosing (每日一覽, 齋日提醒): on or off, and when. 每日一覽 is off until turned on, 齋日提醒 on until turned off. */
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
 * The credits there are, one kind, and how many questions they still make. With a key of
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
                Text(quota.total.toString(), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
            }
        }
        if (ownKey || quota == null) {
            Text(stringResource(R.string.settings_usage_own_key), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft, modifier = Modifier.padding(top = 4.dp))
            return@Column
        }
        Text(
            if (quota.usedUp) stringResource(R.string.settings_usage_done) else stringResource(R.string.settings_usage_left, quota.left),
            style = MaterialTheme.typography.bodySmall,
            color = Lotus.colors.inkFaint,
            modifier = Modifier.padding(top = 6.dp),
        )
        if (quota.memberLeft > 0) {
            Text(
                stringResource(R.string.settings_usage_member, quota.memberLeft),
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
        // The download failed, or Android turned the install down; either way, 重試, and its own word under it.
        is UpdateState.Failed -> state.release to stringResource(if (state.reason != null) R.string.update_install_retry else R.string.update_retry)
    }
    SettingRow(
        stringResource(R.string.update_title, release.version),
        value = value,
        subtitle = (state as? UpdateState.Failed)?.reason ?: stringResource(R.string.update_hint),
        warn = state is UpdateState.Failed,
        onClick = { if (state !is UpdateState.Downloading) onUpdate() },
    )
    Hairline()
}

@Composable
private fun DisplayPage(vm: SettingsViewModel) {
    // The look of the whole app, set once here: 素白 as it was made, or 敦煌.
    val look by vm.look.collectAsStateWithLifecycle()
    Text(stringResource(R.string.settings_look), style = MaterialTheme.typography.titleMedium)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        AppLook.entries.forEach { l -> Choice(stringResource(l.label()), look == l) { vm.setLook(l) } }
    }
    Text(stringResource(R.string.settings_look_hint), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)

    // The interface's own letters are the phone's word, and from Android 13 on the phone lets each
    // app have its own (系統設定 › 應用程式 › 蓮寶 › 語言). Below that there is nothing here to change,
    // so nothing is offered; the scripture's 繁簡 below is the app's own and is always there.
    val context = LocalContext.current
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        SettingRow(
            stringResource(R.string.settings_interface_language),
            subtitle = stringResource(R.string.settings_interface_language_hint),
        ) {
            runCatching {
                context.startActivity(Intent(SystemSettings.ACTION_APP_LOCALE_SETTINGS, "package:${context.packageName}".toUri()))
            }.onFailure { context.startActivity(Intent(SystemSettings.ACTION_SETTINGS)) }
        }
    }

    val script by vm.script.collectAsStateWithLifecycle()
    Text(stringResource(R.string.settings_script), style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 24.dp))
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

@StringRes
private fun AppLook.label(): Int = when (this) {
    AppLook.Plain -> R.string.look_plain
    AppLook.Dunhuang -> R.string.look_dunhuang
}

@Composable
internal fun SwitchRow(title: String, subtitle: String?, on: Boolean, onChange: (Boolean) -> Unit) {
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
    // A key is for the few who have one, so its fields stay folded until asked for; a redeem code is in 商店.
    Hairline()
    var own by rememberSaveable { mutableStateOf(false) }
    FoldRow(stringResource(R.string.settings_lotus_own_key), own, if (modelKeySet) stringResource(R.string.settings_key_saved_short) else null) { own = !own }
    if (!own) return
    // Pasted, recognised and proved at once; the address and model are worked out from it.
    OwnKeyPanel(lotusViewModel(key = "own-key") { OwnKeyViewModel(it) }, Modifier.padding(bottom = 8.dp))
    if (!modelKeySet) return
    // For those who know their service: another address or model, by hand.
    var advanced by rememberSaveable { mutableStateOf(false) }
    FoldRow(stringResource(R.string.own_key_advanced), advanced) { advanced = !advanced }
    if (advanced) EndpointEditor(vm)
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
    // A wish or a thought is opened to 蓮友園地 unless its writer says not; a problem stays with us unless they say so.
    var open by rememberSaveable { mutableStateOf(kind != "bug") }
    var openTouched by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    // What others wished and what we answered, on the site.
    SettingRow(stringResource(R.string.community_title), subtitle = stringResource(R.string.community_hint)) {
        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, COMMUNITY_URL.toUri())) }
    }
    Hairline()
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
        listOf("wish" to R.string.feedback_wish, "idea" to R.string.feedback_idea, "bug" to R.string.feedback_bug, "other" to R.string.feedback_other).forEach { (k, label) ->
            Choice(stringResource(label), kind == k) {
                kind = k
                if (!openTouched) open = k != "bug"
            }
        }
    }
    OutlinedTextField(
        value = text,
        onValueChange = { text = it.take(4000) },
        placeholder = {
            Text(stringResource(when (kind) { "bug" -> R.string.feedback_bug_hint; "idea" -> R.string.feedback_idea_hint; "wish" -> R.string.feedback_wish_hint; else -> R.string.feedback_other_hint }))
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
    SwitchRow(stringResource(R.string.feedback_open), stringResource(R.string.feedback_open_hint), open) { open = it; openTouched = true }
    Text(stringResource(R.string.feedback_goes_with, vm.about.line), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
    val canSend = !sending && (text.isNotBlank() || (kind == "bug" && log != null && withLog))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        FilledTonalButton(onClick = { vm.sendFeedback(kind, text, contact, withLog, open) { text = "" } }, enabled = canSend) {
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
internal fun FoldRow(title: String, open: Boolean, value: String? = null, onClick: () -> Unit) {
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
