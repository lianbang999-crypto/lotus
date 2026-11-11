package org.foyue.lotus.feature.journal

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.layout.height
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import java.io.File
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.foyue.lotus.R
import org.foyue.lotus.data.DiaryPhotos
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.TipIconButton
import org.foyue.lotus.ui.theme.Lotus

/** [file] drawn at about [side] across (with [cover], its shorter side, for a square), read off the main thread; null until it is ready or when it cannot be read. */
@Composable
private fun rememberPicture(file: File, side: Dp, cover: Boolean = false): ImageBitmap? {
    val px = with(LocalDensity.current) { side.toPx() }.roundToInt().coerceAtLeast(64)
    val picture by produceState<ImageBitmap?>(null, file, px, cover) {
        value = withContext(Dispatchers.IO) { DiaryPhotos.picture(file, px, cover)?.asImageBitmap() }
    }
    return picture
}

/** The first photo of page [recordId], small and square, for its row in the day; nothing when it has none. */
@Composable
internal fun FirstPhoto(recordId: String, side: Dp, modifier: Modifier = Modifier) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val first by produceState<File?>(null, recordId) {
        value = withContext(Dispatchers.IO) { DiaryPhotos(context).of(recordId).firstOrNull() }
    }
    val f = first ?: return
    Box(modifier.size(side).clip(RoundedCornerShape(6.dp)).background(Lotus.colors.quiet)) {
        rememberPicture(f, side, cover = true)?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
    }
}

/** The page's photos under its words, three to a row, each a square cut from the middle; a tap opens it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PhotoRow(photos: List<File>, onOpen: (Int) -> Unit, modifier: Modifier = Modifier) {
    if (photos.isEmpty()) return
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val gap = 6.dp
        val side = (maxWidth - gap * 2) / 3
        FlowRow(horizontalArrangement = Arrangement.spacedBy(gap), verticalArrangement = Arrangement.spacedBy(gap)) {
            photos.forEachIndexed { i, f ->
                val label = stringResource(R.string.diary_photo, i + 1)
                Box(
                    Modifier
                        .size(side)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Lotus.colors.quiet)
                        .clickable(role = Role.Image, onClickLabel = label) { onOpen(i) },
                ) {
                    rememberPicture(f, side, cover = true)?.let { Image(it, label, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                }
            }
        }
    }
}

/**
 * One photo over the whole screen, on black as photos are looked at, a finger across for the next. ✕ closes it;
 * the bin takes it off the page (kept off only once the page is saved).
 */
@Composable
internal fun PhotoViewer(photos: List<File>, start: Int, onRemove: (File) -> Unit, onDismiss: () -> Unit) {
    if (photos.isEmpty()) return
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val pager = rememberPagerState(start.coerceIn(0, photos.lastIndex)) { photos.size }
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            HorizontalPager(pager, Modifier.fillMaxSize(), key = { photos[it].name }) { i ->
                BoxWithConstraints(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    rememberPicture(photos[i], maxOf(maxWidth, maxHeight))?.let {
                        Image(it, stringResource(R.string.diary_photo, i + 1), Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
                    }
                }
            }
            // A soft dark band under the controls, so they show over a white photo too.
            Box(Modifier.fillMaxWidth().height(120.dp).background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.45f), Color.Transparent))))
            if (photos.size > 1) Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(96.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f)))),
            )
            Row(
                Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 4.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TipIconButton(LotusIcons.Close, stringResource(R.string.close), onDismiss, tint = Color.White)
                Box(Modifier.weight(1f))
                TipIconButton(LotusIcons.Trash, stringResource(R.string.diary_photo_remove), tint = Color.White, onClick = {
                    photos.getOrNull(pager.currentPage)?.let(onRemove)
                    if (photos.size <= 1) onDismiss()
                })
            }
            if (photos.size > 1) {
                Text(
                    "${pager.currentPage + 1} / ${photos.size}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 16.dp),
                )
            }
        }
    }
}
