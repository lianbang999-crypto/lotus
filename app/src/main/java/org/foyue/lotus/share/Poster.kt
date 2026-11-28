package org.foyue.lotus.share

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.foyue.lotus.R
import org.foyue.lotus.core.Clip
import org.foyue.lotus.feature.home.MonthPainting
import org.foyue.lotus.feature.listen.RoundCover
import org.foyue.lotus.feature.listen.recordDesign
import org.foyue.lotus.feature.reader.BookCover
import org.foyue.lotus.feature.reader.HeadingBreak
import org.foyue.lotus.feature.reader.ReadingBreak
import org.foyue.lotus.ui.TabIcon
import org.foyue.lotus.ui.lotus.LotusOnPoster
import org.foyue.lotus.ui.nav.Tab
import org.foyue.lotus.ui.theme.AppLook
import org.foyue.lotus.ui.theme.LocalLook
import org.foyue.lotus.ui.theme.LocalReadingFace
import org.foyue.lotus.ui.theme.Lotus
import org.foyue.lotus.ui.theme.ReadingFont
import org.foyue.lotus.ui.theme.paintWall
import java.time.LocalDate
import kotlin.math.floor

/*
 * A poster is a page made to be passed on: what the user chose to share, where it is from, and at its foot 蓮寶's mark
 * and a QR code that leads to the same thing (ShareLinks), on the site for anyone and in the app for whoever has it.
 * It is drawn by the app's own hand, on the app's own paper (素白's white, or 敦煌's wall), always light, as a picture
 * shared is seen on someone else's screen. Nothing is added to it: no count, no day in a row, no praise, no one's name,
 * and nothing of the journal, the diary, the 功過格 or 關於我 is ever on one.
 */

/** One poster: what it shows, and what its QR code leads to. [text] is offered beside it as words, where words fit. */
data class Poster(val body: PosterBody, val leads: Shared, val text: String? = null) {
    val link: String get() = ShareLinks.of(leads)
}

sealed interface PosterBody {
    /** A passage, in the lettering the reader chose to see, and where it is from. */
    data class Words(val words: String, val source: String) : PosterBody

    /** 今日一則: its day, said as the page says it, over the passage. */
    data class Daily(val day: LocalDate, val dayLine: String, val words: String, val source: String) : PosterBody

    /** 蓮寶's answer, with its sources and the line that it is AI's and may be wrong. */
    data class Answer(val words: String, val foot: String) : PosterBody

    data class Book(val collectionId: String, val title: String, val subtitle: String?, val setTitle: String?, val articles: Int) : PosterBody

    data class Series(val seriesId: String, val cat: String, val title: String, val recordings: Int, val recording: String?) : PosterBody

    /** 蓮寶 itself, and what it does. */
    data object App : PosterBody
}

/** As wide as a phone's picture is drawn: 360 to the poster's own dp, 1080 pixels. */
internal val POSTER_WIDTH = 360.dp
internal const val POSTER_PIXELS = 1080
private val POSTER_MIN_HEIGHT = 480.dp

/** How much of a passage or an answer stands on a poster; the rest is a scan away. */
internal const val POSTER_WORDS = 360
internal const val POSTER_ANSWER = 900

/** The page, drawn at [POSTER_WIDTH] under a density that makes it [POSTER_PIXELS] wide. */
@Composable
internal fun PosterPage(poster: Poster) {
    val dunhuang = LocalLook.current == AppLook.Dunhuang
    Column(
        Modifier
            .width(POSTER_WIDTH)
            .heightIn(min = POSTER_MIN_HEIGHT)
            .then(if (dunhuang) Modifier.drawBehind { paintWall(false, density) } else Modifier.background(Color.White))
            .padding(start = 30.dp, end = 30.dp, top = 34.dp, bottom = 24.dp),
        // What was shared stands in the middle of the room the foot leaves it.
        verticalArrangement = Arrangement.SpaceBetween,
    ) {
        Spacer(Modifier.height(0.dp))
        when (val b = poster.body) {
            is PosterBody.Words -> WordsBlock(b.words, b.source)
            is PosterBody.Daily -> DailyBlock(b)
            is PosterBody.Answer -> AnswerBlock(b)
            is PosterBody.Book -> BookBlock(b)
            is PosterBody.Series -> SeriesBlock(b)
            PosterBody.App -> AppBlock()
        }
        PosterFoot(poster)
    }
}

@Composable
private fun WordsBlock(words: String, source: String) {
    val c = Lotus.colors
    val rule = c.inkFaint.copy(alpha = 0.4f)
    Column(Modifier.fillMaxWidth()) {
        Text(
            words,
            style = TextStyle(
                fontFamily = LocalReadingFace.current,
                fontSize = 19.sp,
                lineHeight = 34.sp,
                textAlign = TextAlign.Justify,
                lineBreak = ReadingBreak,
            ),
            color = c.ink,
            // Scripture wears the one thin grey rule it wears in the app, not a colour of its own.
            modifier = Modifier
                .fillMaxWidth()
                .drawBehind { drawRect(rule, Offset.Zero, Size(1.dp.toPx(), size.height)) }
                .padding(start = 16.dp),
        )
        Text(
            source,
            style = TextStyle(fontFamily = ReadingFont, fontSize = 13.sp, lineHeight = 20.sp, textAlign = TextAlign.End, lineBreak = HeadingBreak),
            color = c.inkSoft,
            modifier = Modifier.fillMaxWidth().padding(top = 18.dp),
        )
    }
}

@Composable
private fun DailyBlock(b: PosterBody.Daily) {
    val c = Lotus.colors
    Column(Modifier.fillMaxWidth()) {
        if (LocalLook.current == AppLook.Dunhuang) {
            MonthPainting(b.day, stringResource(R.string.home_daily))
            Text(b.dayLine, style = MaterialTheme.typography.bodySmall.copy(fontFamily = ReadingFont), color = c.inkFaint)
        } else {
            LotusOnPoster(palms = false, modifier = Modifier.size(170.dp, 136.dp).align(Alignment.CenterHorizontally))
            Text(
                stringResource(R.string.home_daily) + "　" + b.dayLine,
                style = MaterialTheme.typography.labelLarge,
                color = c.inkFaint,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
        }
        Spacer(Modifier.height(26.dp))
        WordsBlock(b.words, b.source)
    }
}

@Composable
private fun AnswerBlock(b: PosterBody.Answer) {
    val c = Lotus.colors
    Column(Modifier.fillMaxWidth()) {
        Text(
            b.words,
            style = TextStyle(fontFamily = ReadingFont, fontSize = 16.sp, lineHeight = 28.sp, lineBreak = ReadingBreak),
            color = c.ink,
        )
        Text(
            b.foot,
            style = MaterialTheme.typography.bodySmall.copy(lineHeight = 19.sp),
            color = c.inkFaint,
            modifier = Modifier.padding(top = 20.dp),
        )
    }
}

@Composable
private fun BookBlock(b: PosterBody.Book) {
    val c = Lotus.colors
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.width(148.dp).shadow(6.dp, RoundedCornerShape(2.dp))) { BookCover(b.collectionId, b.title) }
        Text(
            b.title,
            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = ReadingFont, lineBreak = HeadingBreak),
            color = c.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 26.dp),
        )
        b.subtitle?.takeIf { it.isNotBlank() }?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = c.inkSoft, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
        }
        val line = listOfNotNull(b.setTitle, stringResource(R.string.poster_articles, b.articles)).joinToString(" · ")
        Text(line, style = MaterialTheme.typography.bodySmall, color = c.inkFaint, modifier = Modifier.padding(top = 10.dp))
    }
}

@Composable
private fun SeriesBlock(b: PosterBody.Series) {
    val c = Lotus.colors
    val design = remember(b) { recordDesign(b.seriesId, b.cat, b.recordings) }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        RoundCover(design, 212.dp)
        Text(
            b.title,
            style = MaterialTheme.typography.headlineSmall.copy(fontFamily = ReadingFont, lineBreak = HeadingBreak),
            color = c.ink,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 26.dp),
        )
        val line = listOfNotNull(b.cat.takeIf { it.isNotBlank() }, stringResource(R.string.poster_recordings, b.recordings)).joinToString(" · ")
        Text(line, style = MaterialTheme.typography.bodySmall, color = c.inkFaint, modifier = Modifier.padding(top = 8.dp))
        b.recording?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = c.inkSoft, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 14.dp))
        }
    }
}

/** What 蓮寶 is, as the site says it: five pages, each one line, no claim beyond what it does. */
@Composable
private fun AppBlock() {
    val c = Lotus.colors
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        LotusOnPoster(palms = true, modifier = Modifier.size(220.dp, 176.dp))
        Text(
            stringResource(R.string.app_name),
            style = TextStyle(fontFamily = ReadingFont, fontSize = 30.sp, lineHeight = 38.sp, fontWeight = FontWeight.SemiBold),
            color = c.ink,
            modifier = Modifier.padding(top = 6.dp),
        )
        Text(
            stringResource(R.string.poster_app_line),
            style = TextStyle(fontFamily = ReadingFont, fontSize = 15.sp, lineHeight = 24.sp, textAlign = TextAlign.Center, lineBreak = HeadingBreak),
            color = c.inkSoft,
            modifier = Modifier.padding(top = 8.dp),
        )
        Column(Modifier.padding(top = 26.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            listOf(
                Tab.Home to R.string.poster_app_lotus,
                Tab.Nianfo to R.string.poster_app_practice,
                Tab.Journal to R.string.poster_app_journal,
                Tab.Read to R.string.poster_app_read,
                Tab.Listen to R.string.poster_app_listen,
            ).forEach { (tab, line) -> AbilityRow(tab, stringResource(line)) }
        }
    }
}

@Composable
private fun AbilityRow(tab: Tab, line: String) {
    val c = Lotus.colors
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(24.dp)) { TabIcon(tab, chosen = true, on = c.ink, off = c.ink, give = { 1f }) }
        Text(line, style = MaterialTheme.typography.bodyMedium.copy(lineHeight = 20.sp), color = c.inkSoft, modifier = Modifier.padding(start = 12.dp))
    }
}

/** 蓮寶's mark and name on the left, the QR code on the right with what it leads to under it. */
@Composable
private fun PosterFoot(poster: Poster) {
    val c = Lotus.colors
    Column(Modifier.fillMaxWidth().padding(top = 30.dp)) {
        Box(Modifier.fillMaxWidth().height(0.5.dp).background(c.inkFaint.copy(alpha = 0.35f)))
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            // The adaptive icon's mark is two thirds of its picture: drawn larger, in a box the mark's own size.
            Box(Modifier.size(42.dp), contentAlignment = Alignment.Center) {
                Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.requiredSize(70.dp))
            }
            // 蓮寶's own poster has its name large already: its foot gives where it is, for whoever cannot scan.
            val own = poster.body == PosterBody.App
            Column(Modifier.weight(1f).padding(start = 8.dp)) {
                Text(
                    if (own) SITE_NAME else stringResource(R.string.app_name),
                    style = TextStyle(fontFamily = ReadingFont, fontSize = if (own) 15.sp else 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
                    color = c.ink,
                )
                Text(stringResource(if (own) R.string.poster_site_line else R.string.poster_foot_line), style = MaterialTheme.typography.bodySmall, color = c.inkFaint)
            }
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                QrSquare(poster.link, Modifier.size(86.dp))
                Text(
                    stringResource(scanLine(poster.body)),
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Normal),
                    color = c.inkFaint,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

private fun scanLine(body: PosterBody): Int = when (body) {
    is PosterBody.Words, is PosterBody.Daily -> R.string.poster_scan_read
    is PosterBody.Book -> R.string.poster_scan_book
    is PosterBody.Series -> R.string.poster_scan_listen
    is PosterBody.Answer, PosterBody.App -> R.string.poster_scan_app
}

/** Near black on white whatever the paper, with the standard's quiet zone of four, each module whole pixels. */
@Composable
private fun QrSquare(link: String, modifier: Modifier) {
    val qr = remember(link) { QrCode.of(link) } ?: return
    Canvas(modifier.clearAndSetSemantics {}) {
        val n = qr.size + 2 * QUIET
        val m = floor(size.minDimension / n)
        val side = m * n
        val left = floor((size.width - side) / 2)
        val top = floor((size.height - side) / 2)
        drawRoundRect(Color.White, Offset(left, top), Size(side, side), CornerRadius(m * 1.5f))
        val path = Path()
        for (r in 0 until qr.size) for (col in 0 until qr.size) {
            if (qr.dark(r, col)) path.addRect(androidx.compose.ui.geometry.Rect(left + (col + QUIET) * m, top + (r + QUIET) * m, left + (col + QUIET + 1) * m, top + (r + QUIET + 1) * m))
        }
        drawPath(path, QR_INK)
    }
}

private const val QUIET = 4
private const val SITE_NAME = "lotus.foyue.org"
private val QR_INK = Color(0xFF1A1714)

/** The collection a book of the user's own is kept in: its words are on no site, so its poster leads to 蓮寶 alone. */
private const val OWN_BOOKS = "mine"

/**
 * A passage's poster: [words] as the reader sees them (cut where a poster still reads, the whole a scan away), where
 * they are from, and its QR code leading to the article at [paragraph]. Its words are offered too, whole, with the link.
 */
fun passagePoster(
    articleId: String,
    paragraph: Int?,
    collectionId: String,
    words: String,
    book: String,
    article: String,
    day: Pair<LocalDate, String>? = null,
): Poster {
    val shown = if (Clip.over(words, POSTER_WORDS)) Clip.to(words, POSTER_WORDS).trimEnd() + "…" else words
    val source = "《$book》〈$article〉"
    val leads = if (collectionId == OWN_BOOKS) Shared.App else Shared.Passage(articleId, paragraph)
    val body = day?.let { (d, line) -> PosterBody.Daily(d, line, shown, source) } ?: PosterBody.Words(shown, source)
    val text = buildString {
        append(words).append("\n——").append(book).append("·").append(article)
        if (leads is Shared.Passage) append("\n").append(ShareLinks.of(leads))
    }
    return Poster(body, leads, text)
}
