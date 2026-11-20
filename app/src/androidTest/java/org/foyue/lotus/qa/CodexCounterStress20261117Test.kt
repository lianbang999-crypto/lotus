package org.foyue.lotus.qa

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import org.foyue.lotus.core.TimeSource
import org.foyue.lotus.data.LotusDatabase
import org.foyue.lotus.feature.nianfo.RecitationCounter
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.time.ZonedDateTime

/** File-backed test DB only; no writes to the user's real practice history. */
@RunWith(AndroidJUnit4::class)
class CodexCounterStress20261117Test {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @Test fun tenThousandConcurrentOpsAndTwoThousandUndosSurviveReopen() = runBlocking {
        val name = "codex-stress-counter-20261117.db"
        context.deleteDatabase(name)
        var db = LotusDatabase.open(context, name)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        val time = TimeSource { ZonedDateTime.parse("2026-11-17T12:00:00Z") }
        try {
            val counter = RecitationCounter(db.recitation(), scope, time)
            val begin = System.nanoTime()
            coroutineScope {
                repeat(4) { worker -> launch(Dispatchers.Default) {
                    repeat(2_500) { counter.recite(if (worker % 2 == 0) "QA-load-A" else "QA-load-B") }
                } }
            }
            withTimeout(60_000) { counter.end() }
            var totals = db.recitation().dayByPractice("2026-11-17").first().associate { it.practice to it.total }
            assertEquals(5_000L, totals["QA-load-A"])
            assertEquals(5_000L, totals["QA-load-B"])
            repeat(2_000) { counter.undo("QA-load-A") }
            withTimeout(60_000) { counter.end() }
            assertFalse(counter.failed.value)
            db.close()
            db = LotusDatabase.open(context, name)
            totals = db.recitation().dayByPractice("2026-11-17").first().associate { it.practice to it.total }
            println("STRESS counter-load ms=${(System.nanoTime()-begin)/1_000_000} A=${totals["QA-load-A"]} B=${totals["QA-load-B"]}")
            assertEquals(3_000L, totals["QA-load-A"])
            assertEquals(5_000L, totals["QA-load-B"])
        } finally { scope.cancel(); db.close(); context.deleteDatabase(name) }
    }

    @Test fun queuedCountsKeepTheirDayAcrossMidnightAndRestartUndo() = runBlocking {
        val name = "codex-stress-midnight-20261117.db"
        context.deleteDatabase(name)
        val db = LotusDatabase.open(context, name)
        var now = ZonedDateTime.parse("2026-11-17T23:59:59-05:00[America/New_York]")
        val time = TimeSource { now }
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        try {
            val counter = RecitationCounter(db.recitation(), scope, time)
            repeat(500) { counter.recite("QA-midnight") }
            now = now.plusSeconds(2)
            repeat(500) { counter.recite("QA-midnight") }
            withTimeout(30_000) { counter.end() }
            assertEquals(500L, db.recitation().dayByPractice("2026-11-17").first().single().total)
            assertEquals(500L, db.recitation().dayByPractice("2026-11-18").first().single().total)
            val restarted = RecitationCounter(db.recitation(), scope, time)
            restarted.undo("QA-midnight")
            withTimeout(30_000) { restarted.end() }
            assertEquals(499L, db.recitation().dayByPractice("2026-11-18").first().single().total)
            assertEquals(500L, db.recitation().dayByPractice("2026-11-17").first().single().total)
            println("STRESS midnight previous=500 current=499 after restart-undo")
        } finally { scope.cancel(); db.close(); context.deleteDatabase(name) }
    }
}
