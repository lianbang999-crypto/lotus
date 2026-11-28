package org.foyue.lotus.share

import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.foyue.lotus.R
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.theme.AppLook
import org.foyue.lotus.ui.theme.LocalLook
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.LotusTheme
import java.io.File
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The poster as it will be passed on, and what can be done with it: handed to another app as a picture, kept in the
 * phone's photos (where 朋友圈 and the like take pictures from), sent as words where it has words, or its link copied.
 * Nothing is sent anywhere until one of those is tapped, and the sheet never asks to share.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PosterSheet(poster: Poster, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboard.current
    val layer = rememberGraphicsLayer()
    val look = LocalLook.current
    var said by remember { mutableStateOf<String?>(null) }
    var working by remember { mutableStateOf(false) }
    val saved = stringResource(R.string.poster_saved)
    val notSaved = stringResource(R.string.poster_not_saved)
    val copied = stringResource(R.string.poster_link_copied)
    val appName = stringResource(R.string.app_name)
    LaunchedEffect(said) {
        if (said != null) {
            delay(SAID_MS)
            said = null
        }
    }

    /** The picture, then [use] of it; one at a time, so two taps make one picture. */
    fun withPicture(use: suspend (Bitmap) -> Unit) {
        if (working) return
        working = true
        scope.launch {
            try {
                use(PosterPictures.of(layer))
            } finally {
                working = false
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Column(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val tall = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
            PosterPreview(
                poster,
                look,
                layer,
                Modifier.padding(horizontal = 40.dp).heightIn(max = tall * PREVIEW_SHARE),
            )
            // What was just done, in one quiet line that goes by itself.
            Text(
                said ?: " ",
                style = MaterialTheme.typography.bodySmall,
                color = Lotus.colors.inkFaint,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 10.dp, bottom = 4.dp),
            )
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
                ShareAction(LotusIcons.Share, stringResource(R.string.poster_share), primary = true) {
                    withPicture { PosterPictures.send(context, it) }
                }
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ShareAction(LotusIcons.Download, stringResource(R.string.poster_save)) {
                        withPicture { said = if (PosterPictures.keep(context, it)) saved else notSaved }
                    }
                }
                poster.text?.let { words ->
                    ShareAction(LotusIcons.Quote, stringResource(R.string.poster_share_words)) {
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, words)
                        context.startActivity(Intent.createChooser(send, null))
                    }
                }
                ShareAction(LotusIcons.Copy, stringResource(R.string.poster_copy_link)) {
                    scope.launch {
                        clipboard.setClipEntry(ClipEntry(ClipData.newPlainText(appName, poster.link)))
                        said = copied
                    }
                }
            }
        }
    }
}

/**
 * The poster laid out at its own size, [POSTER_PIXELS] wide whatever the phone's density and font scale, recorded into
 * [layer] as it is drawn (so the picture is exactly what is seen), and shown made smaller to fit.
 */
@Composable
private fun PosterPreview(poster: Poster, look: AppLook, layer: GraphicsLayer, modifier: Modifier) {
    val own = Density(POSTER_PIXELS / POSTER_WIDTH.value, fontScale = 1f)
    val what = stringResource(R.string.poster_preview)
    Layout(
        content = {
            CompositionLocalProvider(LocalDensity provides own) {
                // Always light: a picture passed on is seen on someone else's screen.
                LotusTheme(dark = false, look = look) {
                    Box(
                        Modifier.drawWithContent {
                            layer.record { this@drawWithContent.drawContent() }
                            drawLayer(layer)
                        },
                    ) { PosterPage(poster) }
                }
            }
        },
        modifier = modifier
            .shadow(3.dp, RoundedCornerShape(2.dp))
            .clip(RoundedCornerShape(2.dp))
            .semantics { contentDescription = what },
    ) { measurables, constraints ->
        val page = measurables.single().measure(Constraints(minWidth = POSTER_PIXELS, maxWidth = POSTER_PIXELS))
        val byWidth = constraints.maxWidth.toFloat() / page.width
        val byHeight = if (constraints.hasBoundedHeight) constraints.maxHeight.toFloat() / page.height else byWidth
        val s = min(byWidth, byHeight).coerceAtMost(1f)
        layout((page.width * s).roundToInt(), (page.height * s).roundToInt()) {
            page.placeWithLayer(0, 0) {
                scaleX = s
                scaleY = s
                transformOrigin = TransformOrigin(0f, 0f)
            }
        }
    }
}

/** One action in the row: a round button with its name under it, as the reader's sheets have them. */
@Composable
private fun RowScope.ShareAction(icon: ImageVector, label: String, primary: Boolean = false, onClick: () -> Unit) {
    Column(
        Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier.size(48.dp).clip(CircleShape).background(if (primary) Lotus.colors.accent else MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = if (primary) Lotus.colors.paper else Lotus.colors.ink, modifier = Modifier.size(22.dp))
        }
        Text(label, style = MaterialTheme.typography.labelMedium, color = Lotus.colors.inkSoft, textAlign = TextAlign.Center, maxLines = 2)
    }
}

private const val SAID_MS = 2_400L
/** How much of the screen's height the poster may take, leaving the actions in sight under it. */
private const val PREVIEW_SHARE = 0.62f

/** The picture made of a poster, and where it goes. */
internal object PosterPictures {
    suspend fun of(layer: GraphicsLayer): Bitmap {
        val image = layer.toImageBitmap().asAndroidBitmap()
        // A hardware bitmap cannot be written out; a copy in memory can.
        return if (image.config == Bitmap.Config.HARDWARE) image.copy(Bitmap.Config.ARGB_8888, false) else image
    }

    /** Handed to another app through the system's share sheet, from the app's cache. */
    suspend fun send(context: Context, bitmap: Bitmap) {
        val file = withContext(Dispatchers.IO) { write(context, bitmap) }
        val uri = FileProvider.getUriForFile(context, context.packageName + ".files", file)
        val send = Intent(Intent.ACTION_SEND)
            .setType("image/png")
            .putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        send.clipData = ClipData.newRawUri(null, uri)
        context.startActivity(Intent.createChooser(send, null))
    }

    /**
     * Each picture a file of its own, as another app may read it a while after it was handed over; those from an
     * earlier hour are cleared away as a new one is made.
     */
    private fun write(context: Context, bitmap: Bitmap): File {
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val now = System.currentTimeMillis()
        dir.listFiles { f -> f.name.startsWith("poster-") && now - f.lastModified() > KEEP_MS }?.forEach { it.delete() }
        return File(dir, "poster-$now.png").also { f -> f.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } }
    }

    /** Kept in the phone's photos, in a folder of the app's name; true once it is there. No permission is asked for. */
    suspend fun keep(context: Context, bitmap: Bitmap): Boolean =
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) false else withContext(Dispatchers.IO) { runCatching { keepQ(context, bitmap) }.getOrDefault(false) }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun keepQ(context: Context, bitmap: Bitmap): Boolean {
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, "lotus-${System.currentTimeMillis()}.png")
            put(MediaStore.Images.Media.MIME_TYPE, "image/png")
            put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + File.separator + context.getString(R.string.app_name))
            put(MediaStore.Images.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY), values) ?: return false
        val written = runCatching {
            resolver.openOutputStream(uri)?.use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) } ?: false
        }.getOrDefault(false)
        if (!written) {
            resolver.delete(uri, null, null)
            return false
        }
        values.clear()
        values.put(MediaStore.Images.Media.IS_PENDING, 0)
        resolver.update(uri, values, null, null)
        return true
    }

    private const val KEEP_MS = 60 * 60 * 1000L
}
