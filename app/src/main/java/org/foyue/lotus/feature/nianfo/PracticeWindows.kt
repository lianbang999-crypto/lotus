package org.foyue.lotus.feature.nianfo

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.NumberFormat
import kotlin.math.min
import org.foyue.lotus.R
import org.foyue.lotus.core.LocalInterfaceScript
import org.foyue.lotus.data.CounterMode
import org.foyue.lotus.data.PracticeUnit
import org.foyue.lotus.ui.nav.StageOrigin
import org.foyue.lotus.ui.theme.Lotus

/*
 * What the 功課 area's tiles share: the 功過格's empty vessel, its picture, nothing of what the day holds, for anyone
 * may be looking over a shoulder. The area itself is `PracticeArea.kt`.
 */

internal fun androidx.compose.ui.graphics.drawscope.DrawScope.paintEmptyVessel(vessel: Vessel, dark: Boolean) {
    val box = if (vessel == Vessel.Water) androidx.compose.ui.geometry.Rect(8f, 28f, 332f, 250f) else androidx.compose.ui.geometry.Rect(26f, 62f, 314f, 268f)
    val s = min(size.width / box.width, size.height / box.height)
    val tones = Tones(dark)
    withTransform({
        translate((size.width - box.width * s) / 2f, (size.height - box.height * s) / 2f)
        scale(s, s, Offset.Zero)
        translate(-box.left, -box.top)
    }) {
        if (vessel == Vessel.Water) paintPond(tones) else paintBowl(tones)
    }
}

/**
 * No 定課 yet: an empty 蒲團 with a censer beside it and one stick of incense, its smoke rising. A place set for sitting,
 * nobody on it, nothing asked; the line under it says what is not there. Painted in the 功過格's hand, and still.
 */
@Composable
internal fun EmptyRoutine(text: String, modifier: Modifier = Modifier) {
    val dark = Lotus.colors.paper.luminance() < 0.5f
    Column(
        modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(Modifier.size(width = 168.dp, height = 110.dp).clearAndSetSemantics {}) { paintEmptyCushion(dark) }
        androidx.compose.foundation.layout.Spacer(Modifier.height(12.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            color = Lotus.colors.inkFaint,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
    }
}

internal fun androidx.compose.ui.graphics.drawscope.DrawScope.paintEmptyCushion(dark: Boolean) {
    val box = androidx.compose.ui.geometry.Rect(30f, 4f, 330f, 200f)
    val s = min(size.width / box.width, size.height / box.height)
    val t = Tones(dark)
    withTransform({
        translate((size.width - box.width * s) / 2f, (size.height - box.height * s) / 2f)
        scale(s, s, Offset.Zero)
        translate(-box.left, -box.top)
    }) {
        paintCushion(t)
        paintCenser(t)
    }
}

private const val HALF_TURN = 3.1416f

/** A round 蒲團 of soft cloth, seen a little from above: a domed top gathered at its middle over a full, rounded side. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.paintCushion(t: Tones) {
    val cx = 150f
    wash(oval(cx + 12f, 190f, 112f, 14f, wob = 1f, p = 2f), t.footShadow, 0.16f * t.footShadowStrength)
    wash(oval(cx + 4f, 188f, 88f, 9f, wob = 1f, p = 4f), t.footShadowNear, 0.22f * t.footShadowStrength)
    val body = oval(cx, 128f, 96f, 30f, HALF_TURN, 2 * HALF_TURN, 40) +
        curve(Offset(246f, 128f), Offset(248.5f, 142f), Offset(248f, 159f), Offset(236f, 166f), 14) +
        oval(cx, 164f, 86f, 24f, 0f, HALF_TURN, 40) +
        curve(Offset(64f, 166f), Offset(52f, 159f), Offset(51.5f, 142f), Offset(54f, 128f), 14)
    inside(body) {
        wash(body, t.clay(0xFFCFAE76))
        translate(-8f, -5f) { wash(body, t.clay(0xFFDABC86)) }
        wash(oval(cx + 8f, 180f, 100f, 24f, n = 60, wob = 1.5f, p = 3f), t.clay(0xFFBF9862), 0.55f)
        brush(curve(Offset(56f, 136f), Offset(53f, 148f), Offset(58f, 160f), Offset(72f, 167f)), 3.6f, t.shine, alpha = 0.5f, taper = 4f)
    }
    brush(body, 2.8f, t.line, closed = true, phase = 0.6f, breath = 6f)
    // The top panel, its seam, and the cloth gathered to a tuft at its middle.
    val face = oval(cx, 128f, 96f, 30f, n = 100, wob = 0.5f, p = 3f)
    wash(face, t.clay(0xFFE6CD9C))
    inside(face) {
        wash(oval(cx + 8f, 134f, 78f, 22f, n = 60, wob = 1.2f, p = 2f), t.clay(0xFFDDC08C), 0.7f)
        wash(oval(cx - 26f, 118f, 46f, 10f, n = 40, wob = 1f, p = 5f), t.clay(0xFFF2E3C2), 0.85f)
        val mx = cx + 4f
        val my = 130f
        for (i in 0 until 7) {
            val a = 2 * HALF_TURN * i / 7f + 0.4f
            val far = 20f + 6f * kotlin.math.sin(i * 1.7f)
            val crease = List(9) { k ->
                val r = 7f + (far - 7f) * k / 8f
                val turn = a + 0.18f * k / 8f
                Offset(mx + r * kotlin.math.cos(turn), my + r * 0.31f * kotlin.math.sin(turn))
            }
            brush(crease, 1.2f, t.line, alpha = 0.22f, phase = i.toFloat(), taper = 2.5f)
        }
        wash(oval(mx, my, 5f, 2f, n = 20), t.clay(0xFFC3A06C))
    }
    brush(face, 2.3f, t.line, closed = true, alpha = 0.92f, phase = 2f, breath = 6f)
    brush(oval(cx, 128f, 90f, 26f, 3.5f, 4.4f, 20), 2.2f, t.shine, alpha = 0.7f, taper = 5f)
}

/** A small celadon censer on three feet, one stick in its ash, and the smoke going up as smoke does, unhurried. */
private fun androidx.compose.ui.graphics.drawscope.DrawScope.paintCenser(t: Tones) {
    val cx = 288f
    val rim = 150f
    withTransform({ scale(1.3f, 1.3f, Offset(cx, rim + 33f)) }) { censer(t, cx, rim) }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.censer(t: Tones, cx: Float, rim: Float) {
    wash(oval(cx + 6f, rim + 32f, 30f, 5f, wob = 0.6f, p = 1f), t.footShadow, 0.2f * t.footShadowStrength)
    for (dx in listOf(-13f, 13f, 0f)) {
        val foot = if (dx == 0f) rim + 33f else rim + 30f
        brush(listOf(Offset(cx + dx * 0.8f, rim + 20f), Offset(cx + dx, foot)), 3f, t.line, alpha = 0.9f, taper = 2f)
    }
    val bowl = curve(Offset(cx - 22f, rim), Offset(cx - 23f, rim + 16f), Offset(cx - 12f, rim + 24f), Offset(cx, rim + 24f), 16) +
        curve(Offset(cx, rim + 24f), Offset(cx + 12f, rim + 24f), Offset(cx + 23f, rim + 16f), Offset(cx + 22f, rim), 16)
    inside(bowl) {
        wash(bowl, t.clay(0xFFAFCAB9))
        translate(-6f, -2f) { wash(bowl, t.clay(0xFFC2D8CA)) }
    }
    brush(bowl, 2.4f, t.line, phase = 1f, taper = 40f)
    val mouth = oval(cx, rim, 22f, 6f, n = 50, wob = 0.3f, p = 1f)
    wash(mouth, t.clay(0xFFD9D3C6))
    wash(oval(cx + 1f, rim + 1f, 16f, 3.6f, n = 30), t.clay(0xFFECE7DC))
    brush(mouth, 2f, t.line, closed = true, phase = 2f)
    // The stick and its ember.
    brush(listOf(Offset(cx + 1f, rim + 1f), Offset(cx + 2f, rim - 22f), Offset(cx + 3f, rim - 44f)), 1.8f, t.line, taper = 1.4f)
    wash(oval(cx + 3f, rim - 45f, 1.8f, 2.2f, n = 12), t.clay(0xFFB8563A))
    val smoke = curve(Offset(cx + 3f, rim - 49f), Offset(cx + 11f, rim - 62f), Offset(cx - 9f, rim - 72f), Offset(cx - 2f, rim - 86f), 24) +
        curve(Offset(cx - 2f, rim - 86f), Offset(cx + 4f, rim - 94f), Offset(cx - 10f, rim - 100f), Offset(cx - 15f, rim - 104f), 18).drop(1)
    brush(smoke.take(26), 1.7f, t.line, alpha = 0.38f, phase = 3f, taper = 2.5f)
    brush(smoke.drop(24), 1.5f, t.line, alpha = 0.2f, phase = 4f, taper = 3f)
}
