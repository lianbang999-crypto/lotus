package org.foyue.lotus.ui.components

import org.foyue.lotus.ui.lotus.LotusAtRest
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.Image
import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import org.foyue.lotus.AppContainer
import org.foyue.lotus.LocalAppContainer
import org.foyue.lotus.R
import org.foyue.lotus.ui.theme.Lotus

/** A ViewModel scoped to the current navigation entry, built from the app's dependencies. */
@Composable
inline fun <reified VM : ViewModel> lotusViewModel(
    key: String? = null,
    crossinline create: (AppContainer) -> VM,
): VM {
    val container = LocalAppContainer.current
    return viewModel(key = key) { create(container) }
}

@Composable
fun TopBar(
    title: String,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    /** An editor that rose from the foot closes with ✕, as Lifebear's do; a page that came in from the side goes back. */
    close: Boolean = false,
    /** Where the title leads, when it is itself a way on (the reader's title opens the book's 目錄). */
    onTitle: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    // As in Muse: no bar, a floating circle to go back and the title beside it.
    Row(
        modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .heightIn(min = 64.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null && close) {
            // An editor's ✕ is a plain mark on the page, as Lifebear's: nothing floats over a sheet of paper being written on.
            IconButton(onClick = onBack) { Icon(LotusIcons.Close, contentDescription = stringResource(R.string.close), modifier = Modifier.size(24.dp)) }
            Spacer(Modifier.width(8.dp))
        } else if (onBack != null) {
            FloatingCircle(onClick = onBack) {
                Icon(LotusIcons.ArrowLeft, contentDescription = stringResource(R.string.back), modifier = Modifier.size(22.dp))
            }
            Spacer(Modifier.width(12.dp))
        } else {
            Box(Modifier.padding(start = 8.dp))
        }
        if (onTitle == null) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        } else {
            // A title that leads on wears a small chevron, as a row of the settings list does.
            Row(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button, onClick = onTitle)
                    .padding(horizontal = 6.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (title.isNotBlank()) {
                    Icon(
                        LotusIcons.ChevronDown,
                        contentDescription = null,
                        tint = Lotus.colors.inkFaint,
                        modifier = Modifier.padding(start = 2.dp).size(16.dp),
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, content = actions)
    }
}

/** A thin vertical rule along the left edge, used to set translation apart from the original. */
fun Modifier.drawLeftRule(color: Color, width: Dp = 2.dp): Modifier = drawBehind {
    drawRect(color, size = Size(width.toPx(), size.height))
}

/**
 * A white circle floating over the page (Muse's back and side buttons): 48dp to touch,
 * with a soft shadow instead of a bar.
 */
@Composable
fun FloatingCircle(onClick: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    // As the tabs: it gives a little the moment the finger lands.
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val still = rememberAnimationsOff()
    val give by animateFloatAsState(if (pressed && !still) 0.92f else 1f, spring(stiffness = Spring.StiffnessMedium), label = "circlePress")
    Box(
        modifier
            .size(48.dp)
            .graphicsLayer {
                scaleX = give
                scaleY = give
            }
            .padding(2.dp)
            .shadow(2.dp, CircleShape)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable(interactionSource = press, indication = null, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { content() }
}

@Composable
fun Hairline(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(0.5.dp).background(Lotus.colors.hairline))
}

@Composable
fun SectionHeader(title: String, subtitle: String? = null, modifier: Modifier = Modifier) {
    Column(modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = Lotus.colors.ink)
        if (!subtitle.isNullOrBlank()) {
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
        }
    }
}

@Composable
fun Loading(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CircularProgressIndicator(strokeWidth = 2.dp, color = Lotus.colors.accent)
            Text(stringResource(R.string.loading), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkFaint)
        }
    }
}

/**
 * An empty page or list: 蓮寶 at rest on its flower over a line saying what is not there yet. It is the one child of the
 * bars and of its own page, not a picture of another hand; with [still] it sits with its legs crossed. The words carry
 * the meaning; the child is silent.
 */
@Composable
fun Spot(text: String, modifier: Modifier = Modifier, still: Boolean = false) {
    Column(
        modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        LotusAtRest(Modifier.size(width = 112.dp, height = 104.dp).clearAndSetSemantics {}, still = still)
        Spacer(Modifier.height(12.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkFaint, textAlign = TextAlign.Center)
    }
}

@Composable
fun Message(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, style = MaterialTheme.typography.bodyLarge, color = Lotus.colors.inkFaint)
    }
}

/** One option in a row of choices: Material's filter chip, in the lotus colours (48dp touch target). */
@Composable
fun Choice(
    label: String,
    selected: Boolean,
    selectedColor: Color = Lotus.colors.accentSoft,
    /** A choice this phone cannot offer stands there, quietly, rather than going missing. */
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        enabled = enabled,
        label = { Text(label, style = MaterialTheme.typography.labelLarge) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = selectedColor,
            selectedLabelColor = Lotus.colors.ink,
            labelColor = Lotus.colors.inkSoft,
            disabledLabelColor = Lotus.colors.iconFaint,
        ),
    )
}
