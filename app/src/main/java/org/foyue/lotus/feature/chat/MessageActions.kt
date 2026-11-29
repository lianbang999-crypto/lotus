package org.foyue.lotus.feature.chat

import org.foyue.lotus.ui.components.LotusIcons
import androidx.compose.foundation.shape.RoundedCornerShape
import android.content.ClipData
import android.content.Intent
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import org.foyue.lotus.ui.components.LotusMenu
import org.foyue.lotus.ui.components.LotusMenuItem
import org.foyue.lotus.ui.components.menuPress
import org.foyue.lotus.ui.components.rememberMenuPress
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.foyue.lotus.R
import org.foyue.lotus.core.Clip
import org.foyue.lotus.share.POSTER_ANSWER
import org.foyue.lotus.share.Poster
import org.foyue.lotus.share.PosterBody
import org.foyue.lotus.share.PosterSheet
import org.foyue.lotus.share.Shared
import org.foyue.lotus.ui.theme.Lotus

/** How a replied-to message starts the input: its opening words, quoted, then a new line. */
fun replyQuote(text: String, max: Int = 60): String {
    val flat = text.replace(Regex("\\s+"), " ").trim()
    return "「" + (if (flat.length > max) flat.take(max) + "…" else flat) + "」\n"
}

/**
 * Long press on a message, as in Muse: reply, copy, select, share, in a small menu where the
 * finger is. TalkBack users find the same four among the message's actions. [plain] is the
 * message as plain text; [shared] is what goes to another app (an answer says where it came from).
 * An answer also gives [pictured]: its words and, apart, its sources and who gave it, to share as a picture.
 */
@Composable
fun MessageActions(
    enabled: Boolean,
    plain: () -> String,
    shared: () -> String,
    onReply: (String) -> Unit,
    modifier: Modifier = Modifier,
    pictured: (() -> Pair<String, String>)? = null,
    /** Takes the message back, after asking once; none while it is still being written. */
    onDelete: (() -> Unit)? = null,
    /** An answer's own: read it aloud (or stop, while [speaking]) and keep it as a reading note, for any answer, not only the newest. */
    onReadAloud: (() -> Unit)? = null,
    speaking: Boolean = false,
    onSaveNote: (() -> Unit)? = null,
    /** The user's own newest line, taken up again into the box to be put right and asked again. */
    onEdit: (() -> Unit)? = null,
    /**
     * An answer's own: sends it to the project as wrong or not fit to say, with a line of the user's if they write one;
     * true once the service has it. Asked of any app whose words AI writes, and useful whatever store it came from.
     */
    onReport: (suspend (note: String) -> Boolean)? = null,
    content: @Composable () -> Unit,
) {
    var confirm by remember { mutableStateOf(false) }
    var reporting by remember { mutableStateOf(false) }
    val reportLabel = stringResource(R.string.chat_report)
    val deleteLabel = stringResource(R.string.chat_message_delete)
    var menu by remember { mutableStateOf(false) }
    var at by remember { mutableStateOf(DpOffset.Zero) }
    var height by remember { mutableStateOf(0) }
    var selecting by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val clipboard = LocalClipboard.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val replyLabel = stringResource(R.string.chat_reply)
    val copyLabel = stringResource(R.string.copy)
    val selectLabel = stringResource(R.string.chat_select)
    val shareLabel = stringResource(R.string.share)
    val pictureLabel = stringResource(R.string.chat_share_picture)
    val readLabel = stringResource(if (speaking) R.string.chat_stop_reading else R.string.chat_read_aloud)
    val noteLabel = stringResource(R.string.chat_save_note)
    val editLabel = stringResource(R.string.chat_edit)

    val reply = { onReply(replyQuote(plain())) }
    val copy = { scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("message", plain()))) }; Unit }
    val share = {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, shared())
        context.startActivity(Intent.createChooser(send, null))
    }
    // As a picture: the answer on a poster, its QR code leading to 蓮寶 itself, as a conversation is no one else's to open.
    var poster by remember { mutableStateOf<Poster?>(null) }
    val picture = pictured?.let { words ->
        {
            val (body, foot) = words()
            val cut = if (Clip.over(body, POSTER_ANSWER)) Clip.to(body, POSTER_ANSWER).trimEnd() + "…" else body
            poster = Poster(PosterBody.Answer(cut, foot), Shared.App, text = shared())
        }
    }

    val press = rememberMenuPress()
    Box(
        modifier
            .onSizeChanged { height = it.height }
            .then(
                if (!enabled) Modifier else Modifier
                    .menuPress(press)
                    .pointerInput(Unit) {
                        detectTapGestures(onLongPress = { p ->
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            // The menu hangs below the message; lift it to where the finger is.
                            at = with(density) { DpOffset(p.x.toDp(), (p.y - height).toDp()) }
                            menu = true
                        })
                    }
                    .semantics {
                        customActions = listOf(
                            CustomAccessibilityAction(replyLabel) { reply(); true },
                        ) + listOfNotNull(
                            onEdit?.let { e -> CustomAccessibilityAction(editLabel) { e(); true } },
                        ) + listOf(
                            CustomAccessibilityAction(copyLabel) { copy(); true },
                        ) + listOfNotNull(
                            onReadAloud?.let { r -> CustomAccessibilityAction(readLabel) { r(); true } },
                        ) + listOf(
                            CustomAccessibilityAction(selectLabel) { selecting = true; true },
                            CustomAccessibilityAction(shareLabel) { share(); true },
                        ) + listOfNotNull(
                            picture?.let { p -> CustomAccessibilityAction(pictureLabel) { p(); true } },
                            onSaveNote?.let { n -> CustomAccessibilityAction(noteLabel) { n(); true } },
                            onReport?.let { CustomAccessibilityAction(reportLabel) { reporting = true; true } },
                            onDelete?.let { CustomAccessibilityAction(deleteLabel) { confirm = true; true } },
                        )
                    },
            ),
    ) {
        content()
        LotusMenu(expanded = menu, onDismissRequest = { menu = false }, offset = at, press = press) {
            Action(replyLabel, LotusIcons.Reply) { menu = false; reply() }
            onEdit?.let { e -> Action(editLabel, LotusIcons.Pencil) { menu = false; e() } }
            Action(copyLabel, LotusIcons.Copy) { menu = false; copy() }
            onReadAloud?.let { r -> Action(readLabel, if (speaking) LotusIcons.StopFilled else LotusIcons.Volume) { menu = false; r() } }
            Action(selectLabel, LotusIcons.SelectAll) { menu = false; selecting = true }
            Action(shareLabel, LotusIcons.Share) { menu = false; share() }
            picture?.let { p -> Action(pictureLabel, LotusIcons.Photo) { menu = false; p() } }
            onSaveNote?.let { n -> Action(noteLabel, LotusIcons.Bookmark) { menu = false; n() } }
            if (onReport != null) Action(reportLabel, LotusIcons.Alert) { menu = false; reporting = true }
            if (onDelete != null) Action(deleteLabel, LotusIcons.Trash) { menu = false; confirm = true }
        }
    }
    if (selecting) SelectSheet(plain(), onDismiss = { selecting = false })
    poster?.let { PosterSheet(it, onDismiss = { poster = null }) }
    if (reporting && onReport != null) ReportDialog(onReport, onDismiss = { reporting = false })
    if (confirm && onDelete != null) {
        // What was said is the user's own: it goes when they say so, and twice, as it cannot come back.
        AlertDialog(
            onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.chat_message_delete_title)) },
            text = { Text(stringResource(R.string.chat_message_delete_text)) },
            confirmButton = { TextButton(onClick = { confirm = false; onDelete() }) { Text(stringResource(R.string.delete), color = Lotus.colors.fault) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

/**
 * 回報: what goes is said before anything is sent (the answer's words, the line written here, and the app's version,
 * Android's and the phone's model), it is never shown in 蓮友園地, and the line is the user's to leave empty.
 */
@Composable
private fun ReportDialog(send: suspend (String) -> Boolean, onDismiss: () -> Unit) {
    var note by remember { mutableStateOf("") }
    var state by remember { mutableStateOf(ReportState.Writing) }
    val scope = rememberCoroutineScope()
    AlertDialog(
        onDismissRequest = { if (state != ReportState.Sending) onDismiss() },
        title = { Text(stringResource(R.string.chat_report_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state == ReportState.Sent) {
                    Text(stringResource(R.string.chat_report_sent))
                } else {
                    Text(stringResource(R.string.chat_report_text))
                    OutlinedTextField(
                        value = note,
                        onValueChange = { note = it.take(REPORT_NOTE_MAX) },
                        placeholder = { Text(stringResource(R.string.chat_report_hint)) },
                        enabled = state != ReportState.Sending,
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (state == ReportState.Failed) {
                        Text(stringResource(R.string.chat_report_failed), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.fault)
                    }
                }
            }
        },
        confirmButton = {
            if (state == ReportState.Sent) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.close)) }
            } else {
                TextButton(
                    enabled = state != ReportState.Sending,
                    onClick = {
                        state = ReportState.Sending
                        scope.launch { state = if (send(note)) ReportState.Sent else ReportState.Failed }
                    },
                ) { Text(stringResource(if (state == ReportState.Sending) R.string.chat_report_sending else R.string.chat_report_send)) }
            }
        },
        dismissButton = {
            if (state != ReportState.Sent) TextButton(onClick = onDismiss, enabled = state != ReportState.Sending) { Text(stringResource(R.string.cancel)) }
        },
    )
}

private enum class ReportState { Writing, Sending, Sent, Failed }

/** How long the user's line beside a reported answer may be. */
private const val REPORT_NOTE_MAX = 500

@Composable
private fun Action(label: String, icon: ImageVector, onClick: () -> Unit) {
    LotusMenuItem(label, icon, onClick)
}

/** The whole message, free to select any part of it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectSheet(text: String, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.chat_select_hint), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
            SelectionContainer {
                Text(text, style = MaterialTheme.typography.bodyLarge.copy(lineHeight = 26.sp, color = Lotus.colors.ink))
            }
        }
    }
}
