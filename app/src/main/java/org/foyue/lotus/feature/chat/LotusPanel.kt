package org.foyue.lotus.feature.chat

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.zIndex
import org.foyue.lotus.ui.components.FloatingCircle
import org.foyue.lotus.ui.components.LotusFigureButton
import org.foyue.lotus.ui.components.LotusSlotBelow
import org.foyue.lotus.ui.components.TabBarHeight
import org.foyue.lotus.ui.components.TabBarSide
import org.foyue.lotus.ui.components.TabBarTop
import org.foyue.lotus.ui.components.Tip
import org.foyue.lotus.ui.components.lotusSlot
import org.foyue.lotus.ui.lotus.LotusWindow
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.foyue.lotus.R
import org.foyue.lotus.assistant.Preview
import org.foyue.lotus.feature.journal.Occurrence
import org.foyue.lotus.feature.journal.clock
import org.foyue.lotus.feature.journal.shortDate
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.LotusMood
import org.foyue.lotus.ui.theme.Lotus

private enum class PanelTab { Pending, Upcoming, Recent }

/**
 * 蓮寶's own page, as Muse's profile: opened by a tap on 蓮寶 in any bar, it stands where it stood, with its name and
 * what it is doing under it, then one row of icons (waiting for your yes, coming up, done here, 關於我) over what that
 * holds. A tap on 蓮寶 here opens its page to play with and dress, as Muse's pencil does its look.
 */
@Composable
fun LotusPanel(
    calls: List<CallUi>,
    upcoming: List<Occurrence>,
    working: Boolean,
    onRespond: (callId: String, accept: Boolean) -> Unit,
    onAcceptAll: () -> Unit,
    onStop: () -> Unit,
    onEdit: (CallUi) -> Unit,
    onOpenDay: (String) -> Unit,
    onAboutMe: () -> Unit,
    onLotusPage: () -> Unit,
    onDismiss: () -> Unit,
) {
    val pending = calls.filter { it.state == CallState.Pending }
    val done = calls.filter { it.state == CallState.Done && it.preview != null && it.preview.action != Preview.Action.Send }.reversed()
    var tab by rememberSaveable { mutableStateOf(if (pending.isNotEmpty()) PanelTab.Pending else PanelTab.Upcoming) }
    val mood = when {
        pending.isNotEmpty() -> LotusMood.Waiting
        working -> LotusMood.Working
        else -> LotusMood.Idle
    }

    LotusWindow(onDismiss = onDismiss) {
        BackHandler(onBack = onDismiss)
        Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding()) {
            // The bar as it was: ✕ where ≡ stood, 蓮寶 in its own place, so nothing seems to move.
            Box(Modifier.fillMaxWidth().height(TabBarHeight).zIndex(1f)) {
                FloatingCircle(onClick = onDismiss, Modifier.align(Alignment.TopStart).padding(start = TabBarSide, top = TabBarTop)) {
                    Icon(LotusIcons.Close, stringResource(R.string.close), modifier = Modifier.size(24.dp))
                }
                LotusFigureButton(
                    mood, 0, onLotusPage, null,
                    Modifier.align(Alignment.TopCenter).lotusSlot(),
                    label = stringResource(R.string.lotus_page_open),
                )
            }
            Column(
                Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp),
            ) {
                Column(Modifier.fillMaxWidth().padding(top = LotusSlotBelow + 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(R.string.agent_lotus), style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold))
                    Text(
                        when {
                            pending.isNotEmpty() -> stringResource(R.string.panel_status_pending, pending.size)
                            working -> stringResource(R.string.panel_status_working)
                            else -> stringResource(R.string.panel_status_idle)
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = Lotus.colors.inkFaint,
                    )
                    // What is running can be stopped from here, as from the input.
                    if (working) {
                        FilledTonalButton(onClick = onStop, modifier = Modifier.padding(top = 8.dp).heightIn(min = 48.dp)) {
                            Icon(LotusIcons.StopFilled, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.size(6.dp))
                            Text(stringResource(R.string.chat_stop))
                        }
                    }
                }
                // One row of icons, as Muse's; each names itself to TalkBack and on a long press.
                Row(
                    Modifier
                        .padding(horizontal = 16.dp, vertical = 16.dp)
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(28.dp))
                        .border(1.dp, Lotus.colors.hairline, RoundedCornerShape(28.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLowest)
                        .padding(4.dp)
                        .selectableGroup(),
                ) {
                    Segment(LotusIcons.ClipboardList, stringResource(R.string.panel_pending), pending.size, tab == PanelTab.Pending) { tab = PanelTab.Pending }
                    Segment(LotusIcons.Bell, stringResource(R.string.panel_upcoming), 0, tab == PanelTab.Upcoming) { tab = PanelTab.Upcoming }
                    Segment(LotusIcons.History, stringResource(R.string.panel_recent), 0, tab == PanelTab.Recent) { tab = PanelTab.Recent }
                    Segment(LotusIcons.User, stringResource(R.string.about_me), 0, false, onAboutMe)
                }
                Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        stringResource(
                            when (tab) {
                                PanelTab.Pending -> R.string.panel_pending
                                PanelTab.Upcoming -> R.string.panel_upcoming
                                PanelTab.Recent -> R.string.panel_recent
                            },
                        ),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    )
                    when (tab) {
                        PanelTab.Pending -> if (pending.isEmpty()) {
                            Empty(stringResource(R.string.panel_nothing_pending))
                        } else {
                            // Every card stays in view above the one yes; each can still be changed or declined on its own.
                            if (pending.size > 1) {
                                Button(
                                    onClick = onAcceptAll,
                                    colors = ButtonDefaults.buttonColors(containerColor = Lotus.colors.accent, contentColor = Lotus.colors.paper),
                                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                                ) { Text(stringResource(R.string.panel_accept_all, pending.size)) }
                            }
                            pending.forEach { call ->
                                ToolCard(call, onRespond = { onRespond(call.id, it) }, onOpenDay = onOpenDay, onEdit = { onEdit(call) })
                            }
                        }
                        PanelTab.Upcoming -> if (upcoming.isEmpty()) {
                            Empty(stringResource(R.string.panel_nothing_upcoming))
                        } else {
                            Column {
                                upcoming.take(10).forEach { o ->
                                    PanelRow(
                                        icon = { Icon(LotusIcons.Bell, null, tint = Lotus.colors.inkSoft, modifier = Modifier.size(20.dp)) },
                                        title = o.item.title,
                                        subtitle = shortDate(o.day) + " " + (o.item.time?.let(::clock) ?: ""),
                                    ) { onOpenDay(o.day.toString()) }
                                }
                            }
                        }
                        PanelTab.Recent -> if (done.isEmpty()) {
                            Empty(stringResource(R.string.panel_nothing_recent))
                        } else {
                            Column {
                                done.take(10).forEach { call ->
                                    val p = call.preview!!
                                    PanelRow(
                                        icon = { Icon(LotusIcons.CircleCheck, null, tint = Lotus.colors.inkSoft, modifier = Modifier.size(20.dp)) },
                                        title = p.title.ifBlank { p.body.lineSequence().firstOrNull().orEmpty() },
                                        subtitle = stringResource(doneLabel(p.action)) + (p.date?.let { " · " + shortDate(java.time.LocalDate.parse(it)) } ?: ""),
                                    ) { p.date?.let(onOpenDay) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Segment(icon: ImageVector, label: String, count: Int, selected: Boolean, onClick: () -> Unit) {
    val said = if (count > 0) "$label $count" else label
    Box(Modifier.weight(1f)) {
        Tip(said) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(if (selected) Lotus.colors.accentSoft else Color.Transparent)
                    .selectable(selected = selected, role = Role.Tab, onClick = onClick)
                    .semantics { contentDescription = said },
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon, null, tint = if (selected) Lotus.colors.ink else Lotus.colors.inkSoft, modifier = Modifier.size(22.dp))
                    // How many wait for a yes, beside its icon; nothing when none.
                    if (count > 0) {
                        Text(
                            count.toString(),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = Lotus.colors.ink,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PanelRow(icon: @Composable () -> Unit, title: String, subtitle: String, onClick: () -> Unit) {
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            icon()
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkFaint)
            }
        }
        Hairline()
    }
}

@Composable
private fun Empty(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkFaint, modifier = Modifier.padding(vertical = 16.dp))
}

private fun doneLabel(action: Preview.Action): Int = when (action) {
    Preview.Action.Create -> R.string.tool_done_create
    Preview.Action.Update -> R.string.tool_done_update
    Preview.Action.Delete -> R.string.tool_done_delete
    Preview.Action.MarkDone, Preview.Action.MarkUndone, Preview.Action.Send -> R.string.tool_done_mark
}
