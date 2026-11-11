package org.foyue.lotus.feature.chat

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.foyue.lotus.R
import org.foyue.lotus.assistant.Attachment
import org.foyue.lotus.assistant.AttachmentKind
import org.foyue.lotus.assistant.AttachmentStore
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.TipIconButton
import org.foyue.lotus.ui.theme.Lotus

/** Where the 「＋」 takes a file from. */
enum class AttachFrom { Photos, Camera, Files }

/**
 * The 「＋」's three ways in, as Muse has them: the system's photo picker (no permission asked),
 * the camera app, and the system's file picker for a PDF, a text file or a Word document. [onPicked] gets what came back.
 */
@Composable
fun rememberAttach(camera: File, onPicked: (List<Uri>) -> Unit): (AttachFrom) -> Unit {
    val context = LocalContext.current
    val photos = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(AttachmentStore.MAX_PER_MESSAGE)) { onPicked(it) }
    val shot = remember(camera) { FileProvider.getUriForFile(context, context.packageName + ".files", camera) }
    val take = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken -> if (taken) onPicked(listOf(shot)) }
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { onPicked(it) }
    return { from ->
        runCatching {
            when (from) {
                AttachFrom.Photos -> photos.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                AttachFrom.Camera -> take.launch(shot)
                AttachFrom.Files -> files.launch(arrayOf("application/pdf", "text/*", "image/*", org.foyue.lotus.corpus.Docx.MIME))
            }
        }
    }
}

/** What waits to go with the next message, each with its own ×. */
@Composable
fun AttachmentStrip(list: List<Attachment>, onRemove: (Attachment) -> Unit, modifier: Modifier = Modifier) {
  Column(modifier) {
    CutNotes(list, Modifier.padding(bottom = 6.dp))
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        list.forEach { a ->
            Box {
                AttachmentTile(a, 64.dp)
                // Tip wraps the button, so the corner is set on a box around it.
                Box(Modifier.align(Alignment.TopEnd).padding(4.dp).size(28.dp).clip(CircleShape).background(Lotus.colors.paper.copy(alpha = 0.9f))) {
                    TipIconButton(
                        LotusIcons.Close,
                        stringResource(R.string.chat_attach_remove, a.name),
                        onClick = { onRemove(a) },
                        modifier = Modifier.size(28.dp),
                        tint = Lotus.colors.ink,
                    )
                }
            }
        }
    }
  }
}

/** What a sent message brought, above its words. */
@Composable
fun AttachedRow(list: List<Attachment>, modifier: Modifier = Modifier) {
    Column(modifier.widthIn(max = 320.dp), horizontalAlignment = Alignment.End) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            list.forEach { AttachmentTile(it, 96.dp) }
        }
        CutNotes(list, Modifier.padding(top = 4.dp))
    }
}

/**
 * Said plainly wherever a file stands of which only the beginning is here, before it is sent and after:
 * the user must not think 蓮寶 has read the whole of it.
 */
@Composable
private fun CutNotes(list: List<Attachment>, modifier: Modifier = Modifier) {
    val cut = list.filter { it.cut }
    if (cut.isEmpty()) return
    Column(modifier) {
        cut.forEach { a ->
            Text(
                when (a.kind) {
                    AttachmentKind.Text -> stringResource(R.string.chat_attach_cut_text, a.name, AttachmentStore.MAX_TEXT)
                    AttachmentKind.Image -> stringResource(R.string.chat_attach_cut_pdf, AttachmentStore.MAX_PDF_PAGES)
                },
                style = MaterialTheme.typography.bodySmall,
                color = Lotus.colors.inkSoft,
            )
        }
    }
}

/** A picture as a small square; a text file as its name on a grey card. */
@Composable
private fun AttachmentTile(a: Attachment, size: Dp) {
    val shape = RoundedCornerShape(12.dp)
    when (a.kind) {
        AttachmentKind.Image -> {
            val picture by produceState<ImageBitmap?>(null, a.file) { value = thumbnail(a.file, size.value.toInt() * 3) }
            Box(Modifier.size(size).clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh)) {
                picture?.let { Image(it, a.name, contentScale = ContentScale.Crop, modifier = Modifier.size(size)) }
            }
        }
        AttachmentKind.Text -> Row(
            Modifier.size(width = size * 2, height = size).clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(LotusIcons.FileText, null, tint = Lotus.colors.inkSoft, modifier = Modifier.size(20.dp))
            Text(
                a.name,
                style = MaterialTheme.typography.bodySmall,
                color = Lotus.colors.inkSoft,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
    }
}

/** A picture read small, off the main thread. */
private suspend fun thumbnail(file: File, px: Int): ImageBitmap? = withContext(Dispatchers.IO) {
    runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= px) sample *= 2
        BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
    }.getOrNull()
}
