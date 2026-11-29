package org.foyue.lotus.feature.pond

import java.time.LocalDate
import kotlin.random.Random
import org.foyue.lotus.core.Hou
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pond keeping the 七十二候: the right 候 for a day, and each sign shown on the water in its own. */
class PondSignsTest {
    private fun pond(month: Int, hour: Int, hou: Int, place: Place = Place.Pond, seed: Int = 3) =
        PondStage(Random(seed)).apply {
            resize(360f, 760f)
            setScene(place, month, hour)
            setHou(hou)
        }

    private fun PondStage.run(seconds: Float, each: PondStage.() -> Unit = {}) {
        var left = seconds
        while (left > 0f) {
            advance(1f / 60f)
            each()
            left -= 1f / 60f
        }
    }

    @Test
    fun eachDayFallsInItsOwnHouAsTheTermsHaveThem() {
        assertEquals(72, Hou.NAMES.size)
        assertEquals(72, Hou.NAMES.toSet().size)
        // 春分 2026 falls on 20 March: its first, 玄鳥至, until the 24th.
        assertEquals("玄鳥至", Hou.NAMES[Hou.of(LocalDate.of(2026, 3, 21))])
        assertEquals("雷乃發聲", Hou.NAMES[Hou.of(LocalDate.of(2026, 3, 25))])
        // 小雪 on 22 November: the 28th is its second.
        assertEquals("天氣上升地氣下降", Hou.NAMES[Hou.of(LocalDate.of(2026, 11, 28))])
        // Before 小寒 a new year is still in last year's 冬至, at its last.
        assertEquals("水泉動", Hou.NAMES[Hou.of(LocalDate.of(2026, 1, 3))])
        assertEquals("雁北鄉", Hou.NAMES[Hou.of(LocalDate.of(2026, 1, 6))])
        assertEquals("春分", Hou.termOf(15))
        assertEquals(0, Hou.placeIn(15))
        // Through a year every 候 comes, in order, each lasting four to seven days.
        val seen = IntArray(72)
        var day = LocalDate.of(2026, 1, 5)
        var last = Hou.of(day)
        while (day.year == 2026) {
            val h = Hou.of(day)
            assertTrue("$day $last -> $h", h == last || h == (last + 1) % 72)
            seen[h]++
            last = h
            day = day.plusDays(1)
        }
        for (i in 1 until 71) assertTrue("${Hou.NAMES[i]} ${seen[i]}", seen[i] in 4..7)
    }

    @Test
    fun eachSignIsTheHouThatNamesWhatItShows() {
        val names = mapOf(
            Sign.GeeseNorth to "雁北鄉", Sign.ThickIce to "水澤腹堅", Sign.Thaw to "東風解凍", Sign.UnderIce to "魚陟負冰",
            Sign.GeeseHome to "候雁北", Sign.Peach to "桃始華", Sign.Swallow to "玄鳥至", Sign.Rainbow to "虹始見",
            Sign.Duckweed to "萍始生", Sign.Croak to "螻蟈鳴", Sign.Fireflies to "腐草為螢", Sign.Showers to "大雨時行",
            Sign.GeeseCome to "鴻雁來", Sign.SwallowsGo to "玄鳥歸", Sign.GeeseGuests to "鴻雁來賓", Sign.LeavesFall to "草木黃落",
            Sign.FirstIce to "水始冰", Sign.Spring to "水泉動",
        )
        assertEquals(Sign.entries.toSet(), names.keys)
        for ((s, name) in names) assertEquals(name, Hou.NAMES[s.hou])
        // None of hunting or killing is ever a sign.
        for (h in listOf("獺祭魚", "鷹乃祭鳥", "豺乃祭獸", "鷹始摯", "征鳥厲疾")) assertNull(Sign.of(Hou.NAMES.indexOf(h)))
        // The 七寶池 has no seasons.
        assertTrue(Sign.entries.none { it.shows(Place.Jewel) })
    }

    @Test
    fun theIceComesWithItsHouThinFirstThickestAtTheYearsColdestAndRunningWaterNeverFreezes() {
        assertEquals(0f, iceAt(Place.Pond, Season.Autumn, 6, Sign.FirstIce.hou - 1), 0f)
        val first = iceAt(Place.Pond, Season.Autumn, 6, Sign.FirstIce.hou)
        assertTrue(first in 0.3f..0.7f)
        assertEquals(0f, iceAt(Place.Pond, Season.Autumn, 10, Sign.FirstIce.hou), 0f)
        assertEquals(1f, iceAt(Place.Pond, Season.Winter, 6, 70), 0f)
        // At 水澤腹堅 it lasts the day.
        assertTrue(iceAt(Place.Lake, Season.Winter, 13, Sign.ThickIce.hou) > 0.5f)
        assertEquals(0f, iceAt(Place.River, Season.Winter, 6, 70), 0f)
        assertEquals(0f, iceAt(Place.Pond, Season.Spring, 6, Sign.Duckweed.hou), 0f)
        // At the thickest the open page's ice does not melt away; at the thaw it is cracked already.
        val thick = pond(1, 13, Sign.ThickIce.hou)
        val was = thick.ice
        thick.run(20f)
        assertEquals(was, thick.ice, 0f)
        val thaw = pond(2, 6, Sign.Thaw.hou)
        assertTrue(thaw.ice > 0f)
        assertTrue(thaw.cracks.isNotEmpty())
        assertEquals(Sign.Thaw, thaw.drainSign().also { thaw.run(0.1f) } ?: thaw.drainSign())
    }

    @Test
    fun aSwallowSkimsDownToDrinkOnceByDayAndTheHouIsNamedOnceNeverAtNight() {
        val p = pond(3, 10, Sign.Swallow.hou)
        var touched = false
        var came = false
        var named: Sign? = null
        p.run(60f) {
            if (swallows.isNotEmpty()) came = true
            if (swallows.any { it.height < 0.05f }) touched = true
            drainSign()?.let { named = it }
        }
        assertTrue(came)
        assertTrue(touched)
        assertEquals(Sign.Swallow, named)
        assertNull(p.drainSign())
        val night = pond(3, 22, Sign.Swallow.hou)
        night.run(60f) { assertTrue(swallows.isEmpty()) }
    }

    @Test
    fun swallowsLeavingForTheSouthGoDownThePageTogetherAndDoNotDip() {
        val p = pond(9, 10, Sign.SwallowsGo.hou)
        var most = 0
        p.run(40f) {
            most = maxOf(most, swallows.size)
            for (b in swallows) assertEquals(1f, b.height, 0f)
            for (b in swallows) assertTrue(kotlin.math.sin(b.heading) > 0.5f)
        }
        assertEquals(3, most)
    }

    @Test
    fun geeseGoingHomeCrossTheWaterNorthAndThoseComingForTheWinterSouth() {
        val home = pond(2, 10, Sign.GeeseHome.hou)
        var y0 = Float.NaN
        var went = false
        home.run(40f) {
            skein?.let { k ->
                if (y0.isNaN()) y0 = k.y
                if (k.y < y0 - 200f) went = true
            }
        }
        assertTrue(went)
        val come = pond(9, 10, Sign.GeeseCome.hou)
        var first = Float.NaN
        var south = false
        come.run(40f) {
            skein?.let { k ->
                if (first.isNaN()) first = k.y
                if (k.y > first + 200f) south = true
            }
        }
        assertTrue(south)
        // At sea they are seen too; in the 七寶池 never.
        val sea = pond(9, 10, Sign.GeeseCome.hou, Place.Sea)
        var seen = false
        sea.run(40f) { if (skein != null) seen = true }
        assertTrue(seen)
    }

    @Test
    fun duckweedSpreadsThroughTheSummerOnStillWaterAndIsPushedAsideByAFinger() {
        assertEquals(0, duckweedIn(Sign.Duckweed.hou - 1))
        assertTrue(duckweedIn(Sign.Duckweed.hou) in 1..10)
        assertTrue(duckweedIn(39) > duckweedIn(Sign.Duckweed.hou) * 3)
        assertTrue(duckweedIn(50) in 1 until duckweedIn(39))
        assertEquals(0, duckweedIn(Sign.LeavesFall.hou))
        val p = pond(7, 12, 33)
        assertEquals(duckweedIn(33), p.duckweed.size)
        assertTrue(pond(7, 12, 33, Place.River).duckweed.isEmpty())
        // A finger resting among it parts it.
        val d = p.duckweed.first()
        val x0 = d.x
        val y0 = d.y
        p.hold(x0 + 4f, y0)
        p.run(2f)
        assertTrue(kotlin.math.hypot(d.x - x0, d.y - y0) > 10f)
        p.holdEnd()
        // It is never carried off the water.
        p.run(60f)
        assertTrue(p.duckweed.all { it.x in 0f..p.width && it.y in 0f..p.waterFoot })
    }

    @Test
    fun aFrogCallsInItsHouItsCheeksSwellingAndNotInWinter() {
        val p = pond(5, 10, Sign.Croak.hou)
        assertNotNull(p.frog)
        var called = false
        var named: Sign? = null
        p.run(15f) {
            if ((frog?.croak ?: 0f) > 0f) called = true
            drainSign()?.let { named = it }
        }
        assertTrue(called)
        assertEquals(Sign.Croak, named)
        val autumn = pond(10, 10, 55)
        autumn.run(20f) { assertEquals(0f, frog?.croak ?: 0f, 0f) }
    }

    @Test
    fun aRainbowLiesOnTheWaterAfterAShowerInItsOwnHou() {
        val p = pond(4, 13, Sign.Rainbow.hou)
        var rained = false
        var bow = false
        p.run(600f) {
            if (rain > 0.3f) rained = true
            if (rainbow > 0.5f) bow = true
        }
        assertTrue(rained)
        assertTrue(bow)
        // Another 候, no rainbow however it rains.
        val other = pond(4, 13, Sign.Rainbow.hou + 2)
        other.run(600f) { assertEquals(0f, rainbow, 0f) }
    }

    @Test
    fun theSpringOnTheBedSendsUpBubblesThatBreakAtTheTop() {
        val p = pond(12, 10, Sign.Spring.hou)
        var bubbled = false
        p.run(8f) { if (bubbles.isNotEmpty()) bubbled = true }
        assertTrue(bubbled)
        assertTrue(p.bubbles.all { kotlin.math.abs(it.x - p.width * SPRING_X) < 12f })
        assertTrue(pond(12, 10, Sign.Spring.hou, Place.River).run { run(8f); bubbles.isEmpty() })
    }

    @Test
    fun underRemovedAnimationsNothingFliesOrRisesButTheDuckweedStillLies() {
        val p = pond(3, 10, Sign.Swallow.hou)
        p.holdStill(true)
        p.run(60f)
        assertTrue(p.swallows.isEmpty())
        val w = pond(7, 12, 33)
        w.holdStill(true)
        assertFalse(w.duckweed.isEmpty())
    }
}
