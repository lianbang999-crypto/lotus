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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.foyue.lotus.R
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.ReadingFont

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
    content: @Composable () -> Unit,
) {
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

    val reply = { onReply(replyQuote(plain())) }
    val copy = { scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("message", plain()))) }; Unit }
    val share = {
        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, shared())
        context.startActivity(Intent.createChooser(send, null))
    }
    val picture = pictured?.let { words -> { scope.launch { words().let { (body, foot) -> AnswerPicture.share(context, body, foot) } }; Unit } }

    Box(
        modifier
            .onSizeChanged { height = it.height }
            .then(
                if (!enabled) Modifier else Modifier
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
                            CustomAccessibilityAction(copyLabel) { copy(); true },
                            CustomAccessibilityAction(selectLabel) { selecting = true; true },
                            CustomAccessibilityAction(shareLabel) { share(); true },
                        ) + listOfNotNull(picture?.let { p -> CustomAccessibilityAction(pictureLabel) { p(); true } })
                    },
            ),
    ) {
        content()
        DropdownMenu(shape = RoundedCornerShape(16.dp), containerColor = MaterialTheme.colorScheme.surfaceContainerHigh, shadowElevation = 8.dp, tonalElevation = 0.dp, expanded = menu, onDismissRequest = { menu = false }, offset = at) {
            Action(replyLabel, LotusIcons.Reply) { menu = false; reply() }
            Action(copyLabel, LotusIcons.Copy) { menu = false; copy() }
            Action(selectLabel, LotusIcons.SelectAll) { menu = false; selecting = true }
            Action(shareLabel, LotusIcons.Share) { menu = false; share() }
            picture?.let { p -> Action(pictureLabel, LotusIcons.Photo) { menu = false; p() } }
        }
    }
    if (selecting) SelectSheet(plain(), onDismiss = { selecting = false })
}

@Composable
private fun Action(label: String, icon: ImageVector, onClick: () -> Unit) {
    DropdownMenuItem(
        text = { Text(label) },
        leadingIcon = { Icon(icon, null, tint = Lotus.colors.inkSoft) },
        onClick = onClick,
    )
}

/** The whole message, free to select any part of it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectSheet(text: String, onDismiss: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = MaterialTheme.colorScheme.surfaceContainerLowest) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.chat_select_hint), style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
            SelectionContainer {
                Text(text, style = TextStyle(fontFamily = ReadingFont, fontSize = 17.sp, lineHeight = 29.sp, color = Lotus.colors.ink))
            }
        }
    }
}
