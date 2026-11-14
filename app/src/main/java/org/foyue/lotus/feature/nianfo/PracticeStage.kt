package org.foyue.lotus.feature.nianfo

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import org.foyue.lotus.ui.BEAT_MS
import org.foyue.lotus.ui.Decelerate
import org.foyue.lotus.ui.beat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import org.foyue.lotus.ui.components.LotusMenu
import org.foyue.lotus.ui.components.LotusMenuItem
import org.foyue.lotus.ui.components.menuPress
import org.foyue.lotus.ui.components.rememberMenuPress
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.changedToDownIgnoreConsumed
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.hypot
import org.foyue.lotus.R
import org.foyue.lotus.ui.components.FloatingCircle
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.TipIconButton
import org.foyue.lotus.ui.theme.Lotus

/*
 * What the 念佛 and 功過格 pages share. Each is one picture to be touched, and all that is not the picture
 * keeps out of its way: back and a name above, the rest in one menu, and what can be taken back comes
 * up only when there is something to take back.
 */

/** One thing in a stage's menu, with its painted picture. */
internal class StageItem(
    val picture: StagePicture,
    val label: String,
    /** For something turned on or off: whether it is on. The menu stays up, and the picture goes pale when off. */
    val checked: Boolean? = null,
    val onClick: () -> Unit,
)

/** One of a few ways to show the page, at the head of its menu: the one in use marked, a quiet note after another's name. */
internal class StageChoice(val label: String, val chosen: Boolean, val note: String? = null, val onClick: () -> Unit)

/** Back, the page's name in the middle on a slip of paper, and one menu, all painted. */
@Composable
internal fun StageBar(
    onBack: () -> Unit,
    items: List<StageItem>,
    /** Which picture the page is told on, above the menu's other rows and apart from them by a brush line. */
    choices: List<StageChoice> = emptyList(),
    /** The one thing wanted often enough to stand beside the menu rather than in it. */
    action: StageItem? = null,
    /** With nothing for a menu, what stands on the right in its place (keeping its room when it is not there). */
    end: (@Composable () -> Unit)? = null,
    center: @Composable () -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    val tones = stageTones()
    Row(
        Modifier.fillMaxWidth().statusBarsPadding().heightIn(min = 64.dp).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        PaperButton(stringResource(R.string.back), onBack, picture = Back)
        // As wide as the one beside the menu, so that the name stays in the middle.
        if (action != null) Spacer(Modifier.size(52.dp))
        Box(Modifier.weight(1f).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) { center() }
        if (action != null) PaperButton(action.label, action.onClick, picture = action.picture)
        if (items.isEmpty() && choices.isEmpty()) {
            Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) { end?.invoke() }
            return@Row
        }
        val press = rememberMenuPress()
        Box(Modifier.menuPress(press) { open = true }) {
            PaperButton(stringResource(R.string.stage_more), { open = true }, picture = More)
            LotusMenu(expanded = open, onDismissRequest = { open = false }, press = press, paper = { paintPaper(tones, size) }) {
                choices.forEach { choice ->
                    LotusMenuItem(
                        text = { Text(choice.label) },
                        // The one in use wears the tick in the pictures' place, so the words stand in line with the rows below.
                        leadingIcon = { Box(Modifier.size(24.dp)) { if (choice.chosen) StageMark(Tick) } },
                        trailingIcon = choice.note?.let { { Text(it, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint) } },
                        onClick = {
                            open = false
                            choice.onClick()
                        },
                    )
                }
                if (choices.isNotEmpty()) {
                    Canvas(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp).height(4.dp)) {
                        brush(listOf(Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f + 0.6f)), 1.1f * density, tones.line, alpha = 0.45f, taper = 30f)
                    }
                }
                items.forEach { item ->
                    LotusMenuItem(
                        text = { Text(item.label) },
                        leadingIcon = { StageMark(item.picture, on = item.checked != false) },
                        onClick = {
                            // Something turned on or off leaves the menu up, for the other switch beside it.
                            if (item.checked == null) open = false
                            item.onClick()
                        },
                        checked = item.checked,
                        // The picture says on or off by itself: no tick is drawn beside it.
                        tick = {},
                    )
                }
            }
        }
    }
}

/**
 * The page's name on a slip of paper, with a brush stroke bent down after it: a tap opens what it holds (the 功課 to
 * recite, the day's beans). As the bar's buttons, it gives a little under the finger.
 */
@Composable
internal fun StageSlip(onClickLabel: String, onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val tones = stageTones()
    val touch = remember { MutableInteractionSource() }
    val pressed by touch.collectIsPressedAsState()
    val give by animateFloatAsState(if (pressed) 0.96f else 1f, beat(), label = "give")
    Row(
        modifier
            .graphicsLayer {
                scaleX = give
                scaleY = give
            }
            .drawBehind { paintPaper(tones, size, radius = size.height / 2f) }
            .clip(CircleShape)
            .clickable(interactionSource = touch, indication = null, role = Role.Button, onClickLabel = onClickLabel, onClick = onClick)
            .heightIn(min = 44.dp)
            .padding(start = 16.dp, end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        content()
        StageMark(Downward, size = 20.dp)
    }
}

/** Taking back, there only for a little while after something was done. It keeps its room so that nothing moves when it goes. */
@Composable
internal fun StageUndo(visible: Boolean, label: String, animate: Boolean, onClick: () -> Unit) {
    Box(Modifier.size(52.dp), contentAlignment = Alignment.Center) {
        AnimatedVisibility(
            visible,
            enter = fadeIn(tween(if (animate) 160 else 0)) + scaleIn(tween(if (animate) BEAT_MS else 0, easing = Decelerate), initialScale = 0.8f),
            exit = fadeOut(tween(if (animate) 280 else 0)),
        ) {
            PaperButton(label, onClick, size = 48.dp, picture = TakeBack)
        }
    }
}

/** What a finger on the counting page turned out to mean. */
internal enum class PageMove { None, Pulled }

/**
 * Every finger on the counting page on its own, so that two thumbs in turn count every tap and none waits for the
 * other to lift. A thumb that wanders during a long sitting still counts, and so does one drawn sideways, as a
 * thumb passes a bead: a finger only means something else once it has clearly gone up, half of [far]; let go there
 * it counts nothing and nothing happens, and at [far] it has ended the sitting. Plain arithmetic, so that the
 * exactness of the count can be tested.
 */
internal class PageTouch(private val far: Float, private val outsideReach: Float) {
    private class Finger(val x: Float, val y: Float) {
        var meant = false
        var done = false
    }

    private val fingers = HashMap<Long, Finger>()

    fun down(id: Long, x: Float, y: Float) {
        fingers[id] = Finger(x, y)
    }

    fun move(id: Long, x: Float, y: Float): PageMove {
        val f = fingers[id] ?: return PageMove.None
        if (f.done) return PageMove.None
        val up = f.y - y
        val side = x - f.x
        if (up >= far / 2f && abs(side) < up) f.meant = true
        return (if (up > far && abs(side) < up) PageMove.Pulled else PageMove.None).also { if (it != PageMove.None) f.done = true }
    }

    /** How far a lone finger has drawn the page up, 0 to 1; nothing for the first quarter, which a wandering thumb may take. */
    fun pull(id: Long, x: Float, y: Float): Float {
        val f = fingers[id] ?: return 0f
        if (f.done || fingers.size > 1) return 0f
        val up = f.y - y
        if (abs(x - f.x) >= up) return 0f
        return ((up - far / 4f) / (far * 3f / 4f)).coerceIn(0f, 1f)
    }

    /** The finger is off the glass at (x, y). Whether that was a tap. */
    fun up(id: Long, x: Float, y: Float, outside: Boolean): Boolean {
        val f = fingers.remove(id) ?: return false
        if (f.done || f.meant) return false
        return !outside || hypot(x - f.x, y - f.y) < outsideReach
    }

    /** Android has taken the touch back, for a system gesture say: it was no tap. */
    fun cancel() = fingers.clear()
}

/** The counting page's touch: [onPull] follows a finger being drawn up, so that one can see where it is going. */
internal fun Modifier.countingPage(
    pullDistance: Dp,
    onTap: () -> Unit,
    onPull: (Float) -> Unit,
    onPulled: () -> Unit,
): Modifier = pointerInput(Unit) {
    val touch = PageTouch(pullDistance.toPx(), 40.dp.toPx())
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            // Compose's own word for a touch taken away looks like a lift; only it comes with no real event behind it.
            if (event.motionEvent == null) {
                touch.cancel()
                onPull(0f)
                continue
            }
            for (change in event.changes) {
                val id = change.id.value
                val at = change.position
                when {
                    change.changedToDownIgnoreConsumed() -> touch.down(id, at.x, at.y)
                    change.changedToUpIgnoreConsumed() -> {
                        onPull(0f)
                        val outside = at.x < 0f || at.y < 0f || at.x > size.width || at.y > size.height
                        if (touch.up(id, at.x, at.y, outside)) onTap()
                    }
                    change.pressed -> {
                        when (touch.move(id, at.x, at.y)) {
                            PageMove.Pulled -> onPulled()
                            PageMove.None -> Unit
                        }
                        onPull(touch.pull(id, at.x, at.y))
                    }
                }
            }
        }
    }
}
