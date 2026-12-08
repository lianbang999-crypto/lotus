package org.foyue.lotus.feature.journal

import org.foyue.lotus.ui.components.LotusIcons
import android.util.Log
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.drop
import java.io.File
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.input.ImeAction
import kotlinx.coroutines.CancellationException
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import java.time.LocalDate
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.core.today
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.foyue.lotus.AppContainer
import org.foyue.lotus.R
import org.foyue.lotus.assistant.AssistantDraft
import org.foyue.lotus.core.Clip
import org.foyue.lotus.data.DiaryPhotos
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import org.foyue.lotus.ui.components.LotusMenu
import org.foyue.lotus.ui.components.LotusMenuItem
import org.foyue.lotus.ui.components.Tip
import org.foyue.lotus.ui.components.menuPress
import org.foyue.lotus.ui.components.rememberMenuPress
import org.foyue.lotus.data.Record
import android.net.Uri
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.TopBar
import org.foyue.lotus.ui.components.lotusViewModel
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.ReadingFont

/** A page as it stands, watched together so that a draft keeps the day as well as the words. */
private data class Written(val title: String, val body: String, val photos: List<File>, val date: LocalDate)

/** How long the hand rests before the words are kept as a draft. */
private const val DRAFT_PAUSE_MS = 800L

@OptIn(FlowPreview::class)
class DiaryEditorViewModel(
    private val c: AppContainer,
    private val recordId: String?,
    val day: LocalDate,
    private val draft: AssistantDraft? = null,
    note: Boolean = false,
    /** Words to start a new page with (from quick add). */
    private val text: String? = null,
) : ViewModel() {
    /** A diary entry, or a free reading note: the same editor serves both. */
    val type: RecordType = if (note || draft?.preview?.type == RecordType.Note.id) RecordType.Note else RecordType.Diary

    private var original: Record? = null

    var loaded by mutableStateOf(recordId == null)
        private set
    var missing by mutableStateOf(false)
        private set
    var saving by mutableStateOf(false)
        private set

    /** The last save or delete did not reach the database; what was written is still here to try again. */
    var failed by mutableStateOf(false)
        private set

    var title by mutableStateOf("")
    var body by mutableStateOf("")

    /** The page's photos in order: its own, and those picked here and not yet saved ([DiaryPhotos]). */
    var photos by mutableStateOf<List<File>>(emptyList())
        private set

    /** A photo could not be read, or the page holds as many as it can; said under the photos until the next pick. */
    var photoNote by mutableStateOf<Int?>(null)
        private set

    /** Photos still being copied in. A save waits for these, so a big one picked just before it is not left behind. */
    private val staging = mutableListOf<Job>()

    /** True once the page holds as many words as it can; said under the words, so nothing is lost in silence. */
    var bodyFull by mutableStateOf(false)
        private set

    /** Keeps the page's words, at most [MAX_BODY] of them, and says so when that is as many as it holds. */
    fun write(text: String) {
        bodyFull = Clip.over(text, MAX_BODY)
        body = Clip.to(text, MAX_BODY)
    }
    var tags by mutableStateOf<List<String>>(emptyList())
    var suggestions by mutableStateOf<List<String>>(emptyList())

    /** Diaries start private: the assistant reads one only when the writer allows it. */
    var aiReadable by mutableStateOf(!type.privateByDefault)

    /** The page's day, as Lifebear's diary has it in its title with ▾: chosen again there, and the page moves to it when saved. */
    var date by mutableStateOf(draft?.preview?.date?.let(LocalDate::parse) ?: day)

    val isNew: Boolean get() = recordId == null
    val fromAssistant: Boolean get() = draft != null
    /** A page of words, or of photos alone. */
    private val hasContent: Boolean get() = body.isNotBlank() || photos.isNotEmpty()
    val canSave: Boolean get() = loaded && !saving && hasContent

    private var opened: List<Any?>? = null
    private fun snapshot(): List<Any?> = listOf(title.trim(), body.trim(), tags, aiReadable, photos.map { it.name }, date)

    /** Written and not saved: leaving asks first, as a page of one's own words is not lost to a Back. */
    val dirty: Boolean get() = loaded && !saving && hasContent && opened?.let { it != snapshot() } == true

    /** The page's words as they are written, kept on the phone until saved or let go ([DiaryDrafts]); not for 蓮寶's cards. */
    private val drafts = DiaryDrafts(File(c.appContext.filesDir, "diary-draft.json"))
    private val draftKey = DiaryDraft.keyOf(recordId, day.toString(), type.id)
    private var startTitle = ""
    private var startBody = ""
    private var startPhotos = emptyList<File>()
    private var startDate = day

    /** Saved, deleted or let go: no draft is kept after that, though a pause in typing was still being waited out. */
    @Volatile private var settled = false

    /** What was written here last time and not saved, brought back; 不用 puts the page as it was. */
    var restored by mutableStateOf(false)
        private set

    private fun bringBack() {
        startTitle = title
        startBody = body
        startPhotos = photos
        startDate = date
        if (draft != null) return
        drafts.read(draftKey)?.takeIf {
            it.title != title || it.body != body || it.photos != photos.map(File::getName) ||
                (it.day != null && it.day != date.toString())
        }?.let {
            title = it.title
            body = it.body
            // A photo the page had, or one picked last time and still waiting; any gone since is simply not there.
            photos = it.photos.mapNotNull { name -> startPhotos.firstOrNull { f -> f.name == name } ?: c.photos.staged(name) }
            // The day the title was set to, so that saving the words brought back does not put them
            // on the day the page opens on; an older draft kept none and keeps that day.
            it.day?.let { d -> runCatching { LocalDate.parse(d) }.getOrNull()?.let { parsed -> date = parsed } }
            restored = true
        }
    }

    /** The page as it was before the words kept from last time were brought back. */
    fun dropRestored() {
        title = startTitle
        body = startBody
        photos = startPhotos
        date = startDate
        restored = false
        drafts.clear(draftKey)
    }

    /** Keeps the words as they now stand, a moment after the hand stops; nothing kept once they are as they were. */
    private fun keepDrafts() {
        if (draft != null) return
        viewModelScope.launch {
            // The day is watched along with the words: a page moved to another day and then lost
            // would otherwise come back on the day it was opened on.
            snapshotFlow { Written(title, body, photos, date) }
                .drop(1)
                .debounce(DRAFT_PAUSE_MS)
                .collect { (t, b, p, d) ->
                    if (settled) return@collect
                    withContext(Dispatchers.IO) {
                        val empty = b.isBlank() && p.isEmpty()
                        if (empty || (t == startTitle && b == startBody && p == startPhotos && d == startDate)) drafts.clear(draftKey)
                        else drafts.write(DiaryDraft(draftKey, t, b, p.map(File::getName), d.toString()))
                    }
                }
        }
    }

    /** Let go without saving: the draft goes too, and the photos picked here with it. */
    fun discard() {
        settled = true
        val picked = photos.filter(::isStaged)
        viewModelScope.launch(Dispatchers.IO + NonCancellable) {
            drafts.clear(draftKey)
            picked.forEach(File::delete)
        }
    }

    private fun isStaged(f: File) = f.parentFile?.name == DiaryPhotos.STAGED

    /** Copies what was picked, as it is, onto the page after the photos it has. */
    fun addPhotos(uris: List<Uri>) {
        if (uris.isEmpty()) return
        photoNote = null
        stage {
            val room = DiaryPhotos.MAX_PER_PAGE - photos.size
            val taken = withContext(Dispatchers.IO) { uris.take(room.coerceAtLeast(0)).mapNotNull { c.photos.stage(c.appContext, it) } }
            photos = photos + taken
            photoNote = when {
                uris.size > room -> R.string.diary_photo_full
                taken.size < uris.size -> R.string.diary_photo_unreadable
                else -> null
            }
        }
    }

    /** The camera's photo, written at [shot]. */
    fun addShot(shot: File) {
        if (photos.size >= DiaryPhotos.MAX_PER_PAGE) { photoNote = R.string.diary_photo_full; return }
        stage {
            val f = withContext(Dispatchers.IO) { c.photos.stageShot(shot) }
            if (f != null) photos = photos + f
        }
    }

    /** Runs the copying of picked photos, remembered while it runs so a save can wait for it. */
    private fun stage(work: suspend () -> Unit) {
        lateinit var job: Job
        job = viewModelScope.launch {
            try {
                work()
            } finally {
                staging.remove(job)
            }
        }
        if (job.isActive) staging += job
    }

    /** Takes [photo] off the page; a page's own goes from the phone only when the page is saved without it. */
    fun removePhoto(photo: File) {
        photos = photos - photo
        photoNote = null
        if (isStaged(photo) && photo !in startPhotos) viewModelScope.launch(Dispatchers.IO) { photo.delete() }
    }

    init {
        viewModelScope.launch { suggestions = c.agenda.popularTags() }
        if (recordId != null) {
            viewModelScope.launch {
                val r = c.agenda.get(recordId)?.takeIf { it.kind == type }
                if (r == null) {
                    missing = true
                } else {
                    original = r
                    title = r.title
                    body = r.body
                    aiReadable = r.aiReadable
                    date = LocalDate.parse(r.date)
                    tags = c.agenda.tags(r.id)
                    photos = withContext(Dispatchers.IO) { c.photos.of(r.id) }
                }
                draft?.let(::apply)
                opened = snapshot()
                bringBack()
                loaded = true
                keepDrafts()
                if (r != null) fetchPhotos(r.id)
            }
        } else {
            draft?.let(::apply)
            opened = snapshot()
            bringBack()
            // Words brought from quick add, unless last time's unsaved page is already here; kept as a draft at once.
            if (!restored && draft == null && !text.isNullOrBlank()) {
                body = text
                viewModelScope.launch(Dispatchers.IO) { drafts.write(DiaryDraft(draftKey, title, text, day = date.toString())) }
            }
            keepDrafts()
        }
    }

    /** Photos another phone put on this page and this one has not yet: fetched now, on any network, and shown as they come. */
    private suspend fun fetchPhotos(id: String) {
        if (c.sync.fetchFor("photo", id) == 0) return
        val here = (photos + startPhotos).map { it.name }.toSet()
        val came = withContext(Dispatchers.IO) { c.photos.of(id) }.filter { it.name !in here }
        if (came.isEmpty() || settled) return
        val clean = opened == snapshot()
        val own = (photos.filterNot(::isStaged) + came).sortedBy { it.name }
        photos = own + photos.filter(::isStaged)
        startPhotos = (startPhotos + came).sortedBy { it.name }
        // As if the page had opened with them: their coming is no change of the user's to ask about on Back.
        if (clean) opened = snapshot()
    }

    private fun apply(d: AssistantDraft) {
        title = d.preview.title
        body = d.preview.body
        tags = d.preview.tags
        aiReadable = d.preview.aiReadable
    }

    fun save(onSaved: () -> Unit) {
        if (!canSave) return
        saving = true
        failed = false
        val record = (original ?: c.agenda.create(type, date)).copy(
            title = title.trim(),
            body = body.trim(),
            aiReadable = aiReadable,
            date = date.toString(),
        )
        val tagList = tags
        viewModelScope.launch {
            try {
                // A photo picked a moment ago may still be copying; the page waits for it rather
                // than saving without it.
                staging.toList().joinAll()
                val kept = photos
                withContext(NonCancellable) {
                    c.agenda.save(record, tagList)
                    // The record first, then its photos under it: a photo is never kept for a page that is not.
                    withContext(Dispatchers.IO) { c.photos.keep(record.id, kept, known = startPhotos) }
                    settled = true
                    withContext(Dispatchers.IO) { drafts.clear(draftKey) }
                }
                draft?.let { c.assistant.resolveEdited(it.threadId, it.callId, record, tagList) }
                onSaved()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("DiaryEditor", "Could not save", e)
                failed = true
            } finally {
                saving = false
            }
        }
    }

    fun delete(onDeleted: () -> Unit) {
        val record = original ?: return
        failed = false
        viewModelScope.launch {
            try {
                withContext(NonCancellable) {
                    c.agenda.delete(record)
                    settled = true
                    withContext(Dispatchers.IO) { drafts.clear(draftKey) }
                }
                onDeleted()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e("DiaryEditor", "Could not delete", e)
                failed = true
            }
        }
    }

    companion object {
        /** As many words as one page holds; a longer text pasted in is cut here, and the page says so. */
        const val MAX_BODY = 20_000
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DiaryEditorScreen(recordId: String?, date: String, onDone: () -> Unit, draft: AssistantDraft? = null, note: Boolean = false, text: String? = null) {
    val vm = lotusViewModel(key = "diary-$recordId-$date-${draft?.callId}-$note") {
        DiaryEditorViewModel(it, recordId, LocalDate.parse(date), draft, note, text)
    }
    var confirmDelete by remember { mutableStateOf(false) }
    var tagsOpen by remember { mutableStateOf(false) }
    var askLeave by remember { mutableStateOf(false) }
    val leave = { if (vm.dirty) askLeave = true else onDone() }
    BackHandler(enabled = vm.dirty) { askLeave = true }
    // A new page is ready to be written on; the heading is left for whoever wants one.
    val bodyFocus = remember { FocusRequester() }
    if (vm.isNew && !vm.fromAssistant) LaunchedEffect(Unit) { bodyFocus.requestFocus() }

    // Photos, as Lifebear's pages have them: from the system's picker (no permission asked) or the camera app.
    val context = LocalContext.current
    val camera = remember { File(context.cacheDir, "camera").apply { mkdirs() }.let { File(it, "diary.jpg") } }
    val shot = remember { FileProvider.getUriForFile(context, context.packageName + ".files", camera) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(DiaryPhotos.MAX_PER_PAGE)) { vm.addPhotos(it) }
    val take = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken -> if (taken) vm.addShot(camera) }
    var photoMenu by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<Int?>(null) }
    val press = rememberMenuPress()

    Column(Modifier.fillMaxSize().imePadding()) {
        val heading = if (vm.type == RecordType.Note) R.string.note_title else R.string.diary_title
        var pickDay by remember { mutableStateOf(false) }
        if (pickDay) {
            DateDialog(vm.date, onPick = { vm.date = it; pickDay = false }, onDismiss = { pickDay = false }, latest = LocalAppContainer.current.time.today())
        }
        TopBar(stringResource(heading, shortDate(vm.date)), onBack = leave, close = true, onTitle = { pickDay = true }.takeIf { vm.loaded && !vm.missing }) {
            if (vm.loaded && !vm.missing) Box {
                val label = stringResource(R.string.diary_photo_add)
                Tip(label) {
                    IconButton(onClick = { photoMenu = true }, modifier = Modifier.menuPress(press) { photoMenu = true }) {
                        Icon(LotusIcons.Photo, label)
                    }
                }
                LotusMenu(expanded = photoMenu, onDismissRequest = { photoMenu = false }, press = press) {
                    LotusMenuItem(stringResource(R.string.chat_attach_photos), LotusIcons.Photo, onClick = {
                        photoMenu = false
                        runCatching { pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
                    })
                    LotusMenuItem(stringResource(R.string.chat_attach_camera), LotusIcons.Camera, onClick = {
                        photoMenu = false
                        runCatching { take.launch(shot) }
                    })
                }
            }
            SavePill(enabled = vm.canSave, onClick = { vm.save(onDone) })
        }
        if (vm.missing) {
            Faint(stringResource(R.string.not_found), Modifier.padding(16.dp))
            return@Column
        }
        if (vm.restored) {
            // Brought back from last time, said once in a quiet line; 不用 lets it go.
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.diary_restored),
                    style = MaterialTheme.typography.bodySmall,
                    color = Lotus.colors.inkFaint,
                    modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite },
                )
                TextButton(onClick = vm::dropRestored) { Text(stringResource(R.string.diary_restored_drop), color = Lotus.colors.inkSoft) }
            }
        }
        if (vm.failed) {
            Text(
                stringResource(R.string.quick_save_failed),
                style = MaterialTheme.typography.bodySmall,
                color = Lotus.colors.fault,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            // Like writing on paper: no boxes, the reading serif, room to breathe.
            Plain(
                value = vm.title,
                onChange = { vm.title = it.take(200) },
                hint = stringResource(R.string.diary_heading),
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = ReadingFont, fontWeight = FontWeight.SemiBold),
                singleLine = true,
                // The heading's return goes on to the page.
                onNext = { bodyFocus.requestFocus() },
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp),
            )
            Plain(
                value = vm.body,
                onChange = vm::write,
                hint = stringResource(R.string.diary_hint),
                style = MaterialTheme.typography.bodyLarge.copy(fontFamily = ReadingFont, lineHeight = 30.sp),
                singleLine = false,
                modifier = Modifier.heightIn(min = if (vm.photos.isEmpty()) 240.dp else 120.dp).padding(horizontal = 20.dp, vertical = 16.dp).focusRequester(bodyFocus),
            )
            if (vm.bodyFull) {
                Text(
                    stringResource(R.string.diary_body_full),
                    style = MaterialTheme.typography.bodySmall,
                    color = Lotus.colors.inkFaint,
                    modifier = Modifier.padding(horizontal = 20.dp).semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            PhotoRow(vm.photos, onOpen = { viewing = it }, modifier = Modifier.padding(horizontal = 20.dp))
            vm.photoNote?.let {
                Text(
                    stringResource(it),
                    style = MaterialTheme.typography.bodySmall,
                    color = Lotus.colors.inkFaint,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
                )
            }
            Spacer(Modifier.height(16.dp))
        }
        // At the foot of the page, and out of the way while the keyboard is up.
        if (!WindowInsets.isImeVisible) {
            Hairline()
            // Tags show only where an entry already has some (蓮寶 may add them); categories and dates do the sorting.
            if (vm.tags.isNotEmpty()) {
                EditorRow(LotusIcons.Hash, vm.tags.joinToString("  ") { "#$it" }, set = true) { tagsOpen = true }
            }
            Box(Modifier.padding(horizontal = 16.dp)) { AiReadableRow(vm.aiReadable, onChange = { vm.aiReadable = it }) }
            Hairline()
            if (!vm.isNew && !vm.fromAssistant) {
                Text(
                    stringResource(R.string.item_delete),
                    style = MaterialTheme.typography.bodyLarge,
                    color = Lotus.colors.fault,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 56.dp)
                        .clickable(role = Role.Button) { confirmDelete = true }
                        .padding(16.dp),
                )
            }
            Spacer(Modifier.navigationBarsPadding().height(8.dp))
        }
    }

    viewing?.let { start ->
        PhotoViewer(vm.photos, start, onRemove = vm::removePhoto, onDismiss = { viewing = null })
    }
    if (tagsOpen) {
        EditorBottomSheet(stringResource(R.string.record_tags), onDismiss = { tagsOpen = false }) {
            Box(Modifier.padding(horizontal = 16.dp)) { TagField(vm.tags, vm.suggestions, onChange = { vm.tags = it }) }
        }
    }
    if (askLeave) {
        AlertDialog(
            onDismissRequest = { askLeave = false },
            title = { Text(stringResource(R.string.item_leave_title)) },
            confirmButton = { TextButton(onClick = { askLeave = false; vm.save(onDone) }) { Text(stringResource(R.string.item_save)) } },
            dismissButton = { TextButton(onClick = { askLeave = false; vm.discard(); onDone() }) { Text(stringResource(R.string.item_leave_discard), color = Lotus.colors.fault) } },
        )
    }
    if (confirmDelete) {
        DeleteDialog(
            repeats = false,
            day = vm.day,
            onDelete = { confirmDelete = false; vm.delete(onDone) },
            onDismiss = { confirmDelete = false },
            title = R.string.diary_delete_title,
        )
    }
}

/** A borderless text field with a grey prompt, for writing rather than filling in. */
@Composable
private fun Plain(value: String, onChange: (String) -> Unit, hint: String, style: TextStyle, singleLine: Boolean, modifier: Modifier, onNext: (() -> Unit)? = null) {
    BasicTextField(
        value = value,
        onValueChange = onChange,
        textStyle = style.copy(color = Lotus.colors.ink),
        cursorBrush = SolidColor(Lotus.colors.accent),
        singleLine = singleLine,
        keyboardOptions = if (onNext != null) KeyboardOptions(imeAction = ImeAction.Next) else KeyboardOptions.Default,
        keyboardActions = KeyboardActions(onNext = { onNext?.invoke() }),
        modifier = modifier.fillMaxWidth().semantics { contentDescription = hint },
        decorationBox = { inner ->
            Box {
                if (value.isEmpty()) Text(hint, style = style, color = Lotus.colors.inkFaint)
                inner()
            }
        },
    )
}
