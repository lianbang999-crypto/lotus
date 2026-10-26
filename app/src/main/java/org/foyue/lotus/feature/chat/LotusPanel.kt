package org.foyue.lotus.feature.chat

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.NotificationsNone
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import org.foyue.lotus.R
import org.foyue.lotus.assistant.Preview
import org.foyue.lotus.data.Virtue
import org.foyue.lotus.feature.journal.Occurrence
import org.foyue.lotus.feature.journal.clock
import org.foyue.lotus.feature.journal.labels
import org.foyue.lotus.feature.journal.shortDate
import org.foyue.lotus.ui.components.Hairline
import org.foyue.lotus.ui.components.LotusAvatar
import org.foyue.lotus.ui.components.LotusIcons
import org.foyue.lotus.ui.components.LotusMood
import org.foyue.lotus.ui.theme.Lotus

private enum class PanelTab { Pending, Upcoming, Recent }

/**
 * What 蓮寶 is doing for you, apart from the conversation: changes waiting for
 * your yes, what is coming up, and what was already done here. Opened from the avatar.
 */
@OptIn(ExperimentalMaterial3Api::class)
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
    onDismiss: () -> Unit,
) {
    val pending = calls.filter { it.state == CallState.Pending }
    val done = calls.filter { it.state == CallState.Done && it.preview != null }.reversed()
    var tab by rememberSaveable { mutableStateOf(if (pending.isNotEmpty()) PanelTab.Pending else PanelTab.Upcoming) }
    var rules by rememberSaveable { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.background,
    ) {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 16.dp)) {
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                val mood = when {
                    pending.isNotEmpty() -> LotusMood.Waiting
                    working -> LotusMood.Working
                    else -> LotusMood.Idle
                }
                LotusAvatar(mood, Modifier.size(84.dp), disc = true)
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.agent_lotus), style = MaterialTheme.typography.titleLarge)
                Text(
                    when {
                        pending.isNotEmpty() -> stringResource(R.string.panel_status_pending, pending.size)
                        working -> stringResource(R.string.panel_status_working)
                        else -> stringResource(R.string.panel_status_idle)
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = Lotus.colors.inkFaint,
                )
                // What is running can be stopped from here, as from the input.
                if (working) {
                    OutlinedButton(onClick = onStop, modifier = Modifier.padding(top = 8.dp).heightIn(min = 48.dp)) {
                        Icon(Icons.Outlined.Stop, null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text(stringResource(R.string.chat_stop))
                    }
                }
            }
            Row(
                Modifier
                    .padding(horizontal = 16.dp, vertical = 16.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(Lotus.colors.accentSoft)
                    .padding(4.dp)
                    .selectableGroup(),
            ) {
                Segment(stringResource(R.string.panel_pending) + if (pending.isNotEmpty()) " ${pending.size}" else "", tab == PanelTab.Pending) { tab = PanelTab.Pending }
                Segment(stringResource(R.string.panel_upcoming), tab == PanelTab.Upcoming) { tab = PanelTab.Upcoming }
                Segment(stringResource(R.string.panel_recent), tab == PanelTab.Recent) { tab = PanelTab.Recent }
            }
            Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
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
                                    icon = { Icon(Icons.Outlined.NotificationsNone, null, tint = Lotus.colors.inkSoft, modifier = Modifier.size(20.dp)) },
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
                                    icon = { Icon(Icons.Outlined.CheckCircle, null, tint = Lotus.colors.good, modifier = Modifier.size(20.dp)) },
                                    title = p.title.ifBlank { p.body.lineSequence().firstOrNull().orEmpty() },
                                    subtitle = stringResource(doneLabel(p.action)) + (p.date?.let { " · " + shortDate(java.time.LocalDate.parse(it)) } ?: ""),
                                ) { p.date?.let(onOpenDay) }
                            }
                        }
                    }
                }
                Row(Modifier.padding(top = 8.dp).fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Tile(
                        icon = { Icon(Icons.Outlined.PersonOutline, null, modifier = Modifier.size(20.dp)) },
                        title = stringResource(R.string.about_me),
                        text = stringResource(R.string.about_me_summary),
                        ground = Lotus.colors.lotusSoft,
                        onClick = onAboutMe,
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                    Tile(
                        icon = { Icon(LotusIcons.Lotus, null, tint = Lotus.colors.lotus, modifier = Modifier.size(20.dp)) },
                        title = stringResource(R.string.panel_rules_title),
                        text = stringResource(if (rules) R.string.panel_rules_hide else R.string.panel_rules),
                        ground = Lotus.colors.quiet,
                        onClick = { rules = !rules },
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                    )
                }
                if (rules) Rules()
            }
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.Segment(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .weight(1f)
            .heightIn(min = 40.dp)
            .then(if (selected) Modifier.shadow(1.dp, RoundedCornerShape(18.dp)) else Modifier)
            .clip(RoundedCornerShape(18.dp))
            .background(if (selected) MaterialTheme.colorScheme.surfaceContainerHigh else Color.Transparent)
            .selectable(selected = selected, role = Role.Tab, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
            color = if (selected) Lotus.colors.ink else Lotus.colors.inkSoft,
        )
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
private fun Tile(icon: @Composable () -> Unit, title: String, text: String, ground: Color, onClick: (() -> Unit)?, modifier: Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(ground)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        icon()
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(text, style = MaterialTheme.typography.bodySmall, color = Lotus.colors.inkSoft)
    }
}

/** 蓮寶's rules: the ten wholesome deeds, each with what keeping it means here. */
@Composable
private fun Rules() {
    Column(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Text(
            stringResource(R.string.panel_rules_intro),
            style = MaterialTheme.typography.bodyMedium,
            color = Lotus.colors.inkSoft,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        Virtue.entries.forEach { v ->
            Column(Modifier.fillMaxWidth().padding(vertical = 10.dp)) {
                Text(stringResource(v.labels().first), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(v.rule()), style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkSoft)
            }
            Hairline()
        }
    }
}

private fun Virtue.rule(): Int = when (this) {
    Virtue.NoKilling -> R.string.rule_no_killing
    Virtue.NoStealing -> R.string.rule_no_stealing
    Virtue.NoSexualMisconduct -> R.string.rule_no_sexual
    Virtue.NoLying -> R.string.rule_no_lying
    Virtue.NoDivisiveSpeech -> R.string.rule_no_divisive
    Virtue.NoHarshSpeech -> R.string.rule_no_harsh
    Virtue.NoIdleTalk -> R.string.rule_no_idle
    Virtue.NoGreed -> R.string.rule_no_greed
    Virtue.NoAnger -> R.string.rule_no_anger
    Virtue.NoWrongView -> R.string.rule_no_wrong_view
}

@Composable
private fun Empty(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = Lotus.colors.inkFaint, modifier = Modifier.padding(vertical = 16.dp))
}

private fun doneLabel(action: Preview.Action): Int = when (action) {
    Preview.Action.Create -> R.string.tool_done_create
    Preview.Action.Update -> R.string.tool_done_update
    Preview.Action.Delete -> R.string.tool_done_delete
    Preview.Action.MarkDone, Preview.Action.MarkUndone -> R.string.tool_done_mark
}
