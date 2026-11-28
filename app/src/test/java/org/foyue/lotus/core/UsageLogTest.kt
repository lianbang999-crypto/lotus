package org.foyue.lotus.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class UsageLogTest {
    @get:Rule val dir = TemporaryFolder()

    @Test
    fun countsByDayKeepTwoWeeksAndComeBackFromTheFile() {
        var day = "2026-11-01"
        val file = dir.newFile("usage.json")
        val log = UsageLog(file, { day })
        log.count("open:journal")
        log.count("open:journal", 2)
        log.count("Not A Key")
        for (d in 2..20) {
            day = "2026-11-%02d".format(d)
            log.count("open:home")
        }
        log.save()
        val back = UsageLog(file, { day }).snapshot()
        assertEquals(UsageLog.DAYS, back.size)
        assertNull(back["2026-11-01"])
        assertEquals(mapOf("open:home" to 1), back["2026-11-20"])
    }

    @Test
    fun anOpeningIsCountedWithTheHourItCameAt() {
        var hour = 7
        val log = UsageLog(dir.newFile("h.json"), { "2026-11-20" }, hour = { hour })
        log.opened()
        log.opened()
        hour = 21
        log.opened()
        assertEquals(mapOf("app.open" to 3, "hour:07" to 2, "hour:21" to 1), log.snapshot()["2026-11-20"])
    }

    @Test
    fun timeInSightIsCountedPerTabAndNotWhileAway() {
        var now = 0L
        val log = UsageLog(dir.newFile("u.json"), { "2026-11-20" }, { now })
        log.showing("home")
        now = 30_000
        log.showing("journal")
        now = 40_000
        log.away()
        now = 900_000
        log.back()
        now = 905_000
        log.showing("home")
        val day = log.snapshot().getValue("2026-11-20")
        assertEquals(30, day["secs:home"])
        assertEquals(15, day["secs:journal"])
    }

    @Test
    fun anIdBecomesAKeyOnlyWhenTheServiceCanHoldIt() {
        assertEquals("book:jing-01", UsageLog.keyOf("book", "JING-01"))
        assertNull(UsageLog.keyOf("book", "我的書"))
        assertTrue(UsageLog.KEY.matches("asked:baolian"))
    }
}
