package org.foyue.lotus.feature.nianfo

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import org.foyue.lotus.R
import org.foyue.lotus.data.Record
import org.foyue.lotus.data.RecordType
import org.foyue.lotus.feature.journal.clock
import org.foyue.lotus.ui.theme.Lotus

/*
 * 功過格 as 大安法師 tells of it: a white bean for each good thought or deed, a black one for each
 * fault, so that the good grows and the faults lessen. The user's own, for themselves, as 印光大師
 * says it must be: off unless turned on in 設定, never read by 蓮寶, and nothing adds the beans up
 * across days, scores them or counts days in a row. A bean is a `Merit` or `Fault` record, private.
 * Today's are put down on [LedgerScreen]; an earlier day's are listed by the journal.
 */

/**
 * A bean as a small mark in a line: white or black in either theme, ringed so both show on any ground.
 * [named] where its colour is news that TalkBack should say, as in a list of the day's beans.
 */
@Composable
internal fun Bean(white: Boolean, size: Dp, modifier: Modifier = Modifier, named: Boolean = false) {
    // Ringed as the beans in the bowl are, so that either reads as a bean on paper, light or dark.
    val ring = stageTones().let { if (white) it.line else it.blackRing }
    val name = stringResource(if (white) R.string.ledger_white else R.string.ledger_black)
    Canvas(modifier.size(size).then(if (named) Modifier.semantics { contentDescription = name } else Modifier)) { smallBean(white, ring) }
}

/** Whether a 功過格 record is a white bean; anything else of the day's is a black one. */
internal val Record.white: Boolean get() = kind == RecordType.Merit

/** Whether this bean was put down on another day than the one it belongs to. */
internal fun Record.backfilled(zone: ZoneId = ZoneId.systemDefault()): Boolean =
    Instant.ofEpochMilli(createdAt).atZone(zone).toLocalDate().toString() != date

/** When a bean was put down; for one added afterwards that hour says nothing of the day, so it says only that. */
@Composable
internal fun Record.whenPut(): String {
    if (backfilled()) return stringResource(R.string.ledger_backfilled)
    val at = Instant.ofEpochMilli(createdAt).atZone(ZoneId.systemDefault()).toLocalTime()
    return clock(at.hour * 60 + at.minute)
}
