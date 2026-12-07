package org.foyue.lotus.feature.pond

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PondStageTest {
    private fun pond(seed: Int = 1) = PondStage(Random(seed)).apply { resize(360f, 760f) }

    private fun PondStage.run(seconds: Float) {
        var left = seconds
        while (left > 0f) {
            advance(1f / 60f)
            left -= 1f / 60f
        }
    }

    @Test
    fun aTapOnThePailLetsOneFishGoAndItComesToSwimInTheWater() {
        val p = pond()
        p.fillPail()
        assertEquals(PondStage.PAIL_HOLDS, p.inPail)
        assertEquals(Touched.Pail, p.tap(p.pailX, p.pailY))
        assertEquals(PondStage.PAIL_HOLDS - 1, p.inPail)
        // It is in the air first, and has met the water once it comes down.
        assertEquals(0, p.inWater)
        assertEquals(0, p.drainSplashes())
        p.run(1f)
        assertEquals(1, p.inWater)
        assertEquals(1, p.drainSplashes())
        assertTrue(p.takeChanged())
        assertFalse(p.takeChanged())
    }

    @Test
    fun anEmptyPailLetsNothingGo() {
        val p = pond()
        p.fillPail(2)
        assertNotNull(p.release())
        assertNotNull(p.release())
        assertNull(p.release())
        assertNull(p.carry(100f, 100f))
        p.run(1f)
        assertEquals(2, p.inWater)
        assertEquals(0, p.inPail)
    }

    @Test
    fun aFishCarriedOverTheWaterIsLetGoThereAndOverTheBankGoesBackInThePail() {
        val p = pond()
        p.fillPail(2)
        val one = p.carry(p.pailX, p.pailY)!!
        p.carryTo(one, 120f, 300f)
        assertTrue(p.carryEnd(one))
        assertEquals(Where.Water, one.where)
        assertEquals(120f, one.x, 0.01f)
        assertEquals(300f, one.y, 0.01f)

        val other = p.carry(p.pailX, p.pailY)!!
        p.carryTo(other, 200f, p.waterFoot + 30f)
        assertFalse(p.carryEnd(other))
        assertEquals(Where.Pail, other.where)
        assertEquals(1, p.inPail)
        assertEquals(1, p.inWater)
    }

    @Test
    fun onceTheWaterIsFullThoseLetGoAreGuestsWhoGoOnToTheWideWater() {
        val p = pond()
        val first = ArrayList<Fish>()
        repeat(Place.Pond.room + 3) { i ->
            p.fillPail(1)
            val f = p.release()!!
            if (i < 4) first += f
            p.run(1f)
        }
        // Those who came first live there still; the last three are guests.
        assertEquals(Place.Pond.room, p.living)
        assertEquals(3, p.guests)
        assertTrue(first.all { it.where == Where.Water && !it.guest })
        assertEquals(3, p.kept().split(',').count { it.endsWith(":g") })
        // A while, once round before the pail, out by the gate: they are gone, and those who live there stay.
        p.run(GUEST_STAYS * 1.2f + BOW_LONGEST + 40f)
        assertEquals(0, p.guests)
        assertEquals(Place.Pond.room, p.fish.size)
        assertTrue(first.all { it in p.fish })
        assertEquals(Place.Pond.room, p.kept().split(',').size)
        assertTrue(p.kept().split(',').none { it.endsWith(":g") })
        assertTrue(p.drainWentDown().isEmpty())
    }

    @Test
    fun noMoreThanSoManyGuestsAtOnceTheFirstGoingOnFirst() {
        val p = pond()
        p.setToday(100)
        p.restore(List(Place.Pond.room) { "r:$it:100:90" }.joinToString(","))
        repeat(MAX_GUESTS + 2) {
            p.fillPail(1)
            p.release()
            p.run(1f)
        }
        assertEquals(MAX_GUESTS, p.guests)
        assertEquals(Place.Pond.room, p.living)
    }

    /** Feeds where [f] is until it has eaten, or [tries] pinches have gone by. */
    private fun PondStage.feedTill(f: Fish, tries: Int = 12) {
        repeat(tries) {
            if (f.full > 0f) return
            feed(f.x + kotlin.math.cos(f.heading) * f.length * 0.6f, f.y + kotlin.math.sin(f.heading) * f.length * 0.6f)
            run(2f)
        }
    }

    @Test
    fun aGuestWhoEatsFromTheHandStaysAndTheEldestGoesOnDownstream() {
        val p = pond(4)
        p.setToday(100)
        p.restore(List(Place.Pond.room) { "r:$it:100:${60 + it}" }.joinToString(","))
        p.addToPail(FishLook.Vermilion)
        val guest = p.release()!!
        p.run(1f)
        assertTrue(guest.guest)
        p.feedTill(guest)
        assertTrue(guest.full > 0f)
        // It stays, and the one who had lived there longest goes on, round before the pail and down the water.
        assertFalse(guest.guest)
        assertTrue(p.stayedToday)
        assertTrue(p.drainStayed())
        assertFalse(p.drainStayed())
        assertEquals(listOf("r:0:100:60"), p.drainWentDown())
        assertEquals(Place.Pond.room, p.living)
        p.run(BOW_LONGEST + 30f)
        assertTrue(p.kept().split(',').none { it.startsWith("r:0:") })
        assertEquals(Place.Pond.room, p.kept().split(',').size)

        // One a day: the next guest fed today stays a guest.
        p.addToPail(FishLook.Vermilion)
        val next = p.release()!!
        p.run(1f)
        p.feedTill(next)
        assertTrue(next.full > 0f)
        assertTrue(next.guest)
        assertTrue(p.drainWentDown().isEmpty())
    }

    @Test
    fun aGoldfishKeepsToTheSmallPondAndAnotherGoesOnInsteadOfIt() {
        val p = pond(4)
        p.setToday(100)
        p.restore((listOf("gr:1:100:10", "go:2:100:11") + List(Place.Pond.room - 2) { "r:$it:100:${60 + it}" }).joinToString(","))
        p.addToPail(FishLook.Vermilion)
        val guest = p.release()!!
        p.run(1f)
        p.feedTill(guest)
        assertFalse(guest.guest)
        assertEquals(listOf("r:0:100:60"), p.drainWentDown())
    }

    @Test
    fun underRemoveAnimationsAGuestFedStaysAtOnce() {
        val p = pond()
        p.setToday(100)
        p.restore(List(Place.Pond.room) { "r:$it:100:90" }.joinToString(","))
        p.holdStill(true)
        p.addToPail(FishLook.Vermilion)
        val guest = p.release()!!
        assertTrue(guest.guest)
        p.feed(guest.x, guest.y)
        assertFalse(guest.guest)
        assertEquals(Place.Pond.room, p.living)
        assertEquals(1, p.drainWentDown().size)
    }

    @Test
    fun aGuestOfAnEarlierDayIsNotBroughtBackButOneOfTodaysIs() {
        val p = pond()
        p.setToday(100)
        p.restore("r:1:100:90,k:2:100:100:g,a:3:90:99:g")
        assertEquals(1, p.living)
        assertEquals(1, p.guests)
        assertEquals("r:1:100:90,k:2:100:100:g", p.kept())
    }

    @Test
    fun aSmallPictureOfAWaterShowsThoseWhoLiveThereNotItsGuests() {
        assertEquals("r:1:100:90,a:3:90:99", residentsOf("r:1:100:90,k:2:100:100:g,a:3:90:99,w:4:100:99", 2))
        assertEquals("", residentsOf("", 6))
    }

    @Test
    fun theEldestGoesDownTheWaterToTheNextOpenOneItCanLiveIn() {
        val all = { _: Place -> true }
        val waters = mapOf("pond" to "k:5:100:9", "stream" to "")
        // The stream open: it lives there now, with its own day, marked as come down so that it meets the user there.
        assertEquals("r:1:100:5:d", flowDown(waters, Place.Pond, "r:1:100:5", all)["stream"])
        // Nothing open below: out to the wide water, and no water changes.
        assertEquals(waters, flowDown(waters, Place.Pond, "r:1:100:5") { it == Place.Pond })
        // The stream closed but the lake open (opened before, as places may be): on past the stream to the lake.
        assertEquals("r:1:100:5:d", flowDown(waters, Place.Pond, "r:1:100:5") { it != Place.Stream }["lake"])
        // A goldfish can live nowhere below the small pond, and the sea's own go out to sea.
        assertEquals(waters, flowDown(waters, Place.Pond, "gr:1:100:5", all))
        assertEquals(waters, flowDown(waters, Place.Sea, "sg:1:100:5", all))
    }

    @Test
    fun aFullWaterBelowSendsItsOwnEldestOnInTurn() {
        val stream = List(Place.Stream.room) { "s$it" }.mapIndexed { i, _ -> "sc:$i:100:${20 + i}" } + "k:9:100:99:g"
        val waters = mapOf("pond" to "", "stream" to stream.joinToString(","), "lake" to "")
        val out = flowDown(waters, Place.Pond, "r:1:100:5") { true }
        val now = out["stream"]!!.split(',')
        assertEquals(Place.Stream.room + 1, now.size)
        assertTrue("r:1:100:5:d" in now)
        assertFalse("sc:0:100:20" in now)
        // Its guest is not counted among those who live there, nor sent on.
        assertTrue("k:9:100:99:g" in now)
        assertEquals("sc:0:100:20:d", out["lake"])
    }

    @Test
    fun aWaterJustOpenedIsGivenTheEldestAboveWhoCanLiveThere() {
        val waters = mapOf("pond" to "gr:1:100:1,r:2:100:2,k:3:100:3:g", "stream" to "")
        assertEquals("r:2:100:2" to Place.Pond, firstOf(waters, Place.Stream))
        val moved = movedOne(waters, "r:2:100:2", Place.Pond, Place.Stream)
        assertEquals("gr:1:100:1,k:3:100:3:g", moved["pond"])
        assertEquals("r:2:100:2:d", moved["stream"])
        // The stream empty, the lake's first comes from the pond above it.
        assertEquals("r:2:100:2" to Place.Pond, firstOf(waters, Place.Lake))
        // The sea and the 七寶池 open empty; with none above who can live there, nothing moves.
        assertNull(firstOf(waters, Place.Sea))
        assertNull(firstOf(waters, Place.Jewel))
        assertNull(firstOf(mapOf("pond" to "gr:1:100:1"), Place.Stream))
    }

    /** [n] at home in the water (a month in it), and one let go today. */
    private fun PondStage.atHome(n: Int) {
        setToday(100)
        restore((List(n) { "r:$it:100:70" } + "k:99:100:100").joinToString(","))
    }

    @Test
    fun thoseAtHomeComeToTheBankToMeetTheUserAndThenGoAbout() {
        val p = pond(2)
        p.atHome(6)
        p.run(2f)
        p.welcome()
        assertEquals(Doing.Welcome, p.together)
        val new = p.fish.first { it.seed == 99 }
        assertFalse(new in p.inLine)
        assertEquals(6, p.inLine.size)
        // At some moment all six lie near the bank before the pail.
        var gathered = false
        repeat((WELCOME_LONGEST * 2).toInt()) {
            p.run(0.5f)
            if (p.fish.filter { it.seed != 99 }.all { it.y > p.waterFoot - 200f && kotlin.math.abs(it.x - p.pailX) < 170f }) gathered = true
        }
        assertTrue(gathered)
        p.run(2f)
        assertEquals(Doing.None, p.together)
    }

    @Test
    fun theDaysFifteenLetGoTheyGoOnceRoundTheWater() {
        val p = pond(3)
        p.atHome(8)
        p.run(1f)
        p.circleRound()
        assertEquals(Doing.Round, p.together)
        // The one who has lived there longest is at the head of the line.
        assertEquals(0, p.inLine.first().seed)
        val lead = p.inLine.first()
        val cx = p.width / 2f
        val cy = p.waterFoot / 2f
        var was = kotlin.math.atan2(lead.y - cy, lead.x - cx)
        var turned = 0f
        var took = 0f
        while (p.together == Doing.Round && took < ROUND_LONGEST + 1f) {
            p.run(0.1f)
            took += 0.1f
            val a = kotlin.math.atan2(lead.y - cy, lead.x - cx)
            var d = a - was
            while (d > Math.PI) d -= (2 * Math.PI).toFloat()
            while (d < -Math.PI) d += (2 * Math.PI).toFloat()
            turned += d
            was = a
        }
        // Round once, and done well before it would have been given up.
        assertEquals(Doing.None, p.together)
        assertTrue("took $took", took < ROUND_LONGEST)
        assertTrue("turned $turned", kotlin.math.abs(turned) > 5f)
    }

    /** A finger drawn from ([x0], [y0]) to ([x1], [y1]) at [speed] dp a second, one move a frame. */
    private fun PondStage.draw(x0: Float, y0: Float, x1: Float, y1: Float, speed: Float) {
        val len = kotlin.math.hypot(x1 - x0, y1 - y0)
        val steps = (len / speed * 60f).toInt().coerceAtLeast(2)
        for (k in 0..steps) {
            stroke(x0 + (x1 - x0) * k / steps, y0 + (y1 - y0) * k / steps)
            advance(1f / 60f)
        }
    }

    @Test
    fun aSlowFingerIsFollowedByThoseAtHomeAndAQuickOneStirsTheWater() {
        val p = pond(5)
        p.atHome(4)
        for ((i, f) in p.fish.withIndex()) {
            f.x = 80f + i * 20f
            f.y = 300f
        }
        p.draw(70f, 330f, 290f, 330f, 70f)
        assertEquals(Doing.Follow, p.together)
        assertTrue(p.inLine.none { it.seed == 99 })
        val head = p.inLine.first()
        assertTrue("${head.x},${head.y}", kotlin.math.hypot(head.x - 290f, head.y - 330f) < 80f)
        p.strokeEnd()
        p.run(4f)
        assertEquals(Doing.None, p.together)

        // Quickly, no one follows.
        p.draw(70f, 330f, 290f, 330f, 700f)
        p.strokeEnd()
        assertEquals(Doing.None, p.together)
    }

    @Test
    fun aRingDrawnSlowlyHasThemGoRoundIt() {
        val p = pond(6)
        p.atHome(4)
        for ((i, f) in p.fish.withIndex()) {
            f.x = 230f + i * 8f
            f.y = 330f
        }
        val steps = 400
        for (k in 0..steps) {
            val a = 2.2f * Math.PI.toFloat() * k / steps
            p.stroke(180f + kotlin.math.cos(a) * 80f, 330f + kotlin.math.sin(a) * 80f)
            p.advance(1f / 60f)
        }
        p.strokeEnd()
        assertEquals(Doing.Round, p.together)
        p.run(ROUND_LONGEST + 1f)
        assertEquals(Doing.None, p.together)
    }

    @Test
    fun aFullFishLeavesWhatIsThrownAndGoesOffItAgainInTime() {
        val p = pond(7)
        p.setToday(100)
        p.restore("r:1:100:70")
        val f = p.fish.first()
        var tries = 0
        while (f.full < FULL_ENOUGH && tries++ < 20) {
            p.feed(f.x + kotlin.math.cos(f.heading) * f.length * 0.6f, f.y + kotlin.math.sin(f.heading) * f.length * 0.6f)
            p.run(3f)
        }
        assertTrue(f.full >= FULL_ENOUGH)
        p.pellets.clear()
        p.feed(f.x + 30f, f.y)
        val left = p.pellets.size
        p.run(5f)
        assertEquals(left, p.pellets.size)
        p.run(FULL_FADES)
        assertTrue(f.full < 0.1f)
    }

    @Test
    fun noFishEverLeavesTheWaterWhateverIsDoneToIt() {
        val p = pond(5)
        val random = Random(9)
        p.fillPail(12)
        repeat(12) { p.release() }
        repeat(600) { i ->
            when (i % 7) {
                0 -> p.tap(random.nextFloat() * p.width, random.nextFloat() * p.waterFoot)
                2 -> p.hold(random.nextFloat() * p.width, random.nextFloat() * p.waterFoot)
                4 -> p.holdEnd()
                5 -> p.stir(random.nextFloat() * p.width, random.nextFloat() * p.waterFoot)
                6 -> {
                    p.stroke(random.nextFloat() * p.width, random.nextFloat() * p.waterFoot)
                    if (random.nextFloat() < 0.3f) p.strokeEnd()
                }
            }
            p.run(0.25f)
            for (f in p.fish) {
                if (f.where != Where.Water) continue
                assertTrue("x ${f.x}", f.x in p.farLeft..p.farRight)
                assertTrue("y ${f.y}", f.y in 0f..p.waterFoot)
                assertFalse(f.x.isNaN() || f.y.isNaN() || f.heading.isNaN())
            }
        }
        assertEquals(12, p.inWater)
    }

    @Test
    fun aFingerRestingOnTheWaterBringsTheFishToIt() {
        val p = pond(3)
        p.restore("r:1:100,k:2:110,g:3:90,a:4:100,i:5:120,w:6:100")
        fun near() = p.fish.count { kotlin.math.hypot(it.x - 180f, it.y - 300f) < 90f }
        p.run(2f)
        p.hold(180f, 300f)
        p.run(25f)
        assertEquals(6, near())
        p.holdEnd()
        // A tap among them and they start away.
        p.tap(180f, 300f)
        p.run(1.2f)
        assertTrue(near() < 6)
    }

    @Test
    fun whatThePondKeepsComesBackAsItWas() {
        val p = pond()
        p.restore("r:12:100,k:7:125,t:400:85")
        assertEquals(3, p.inWater)
        assertEquals("r:12:100:-30,k:7:125:-30,t:400:85:-30", p.kept())
        assertEquals(listOf(FishLook.Vermilion, FishLook.Kohaku, FishLook.Tricolour), p.fish.map { it.look })
        // A trial keeps nothing: restoring nothing leaves an empty pond, and the pail is not the pond's.
        p.fillPail()
        p.restore("")
        assertEquals(0, p.inWater)
        assertEquals("", p.kept())
        assertEquals(PondStage.PAIL_HOLDS, p.inPail)
    }

    @Test
    fun whatCannotBeReadIsLeftOutAndNeverMoreThanThePondHolds() {
        val p = pond()
        p.restore("r:1:100,zz:1:100,k:x:100,g:1:9999,nonsense,,a:2:90")
        assertEquals("r:1:100:-30,a:2:90:-30", p.kept())
        p.restore(List(Place.Pond.room + 40) { "r:$it:100" }.joinToString(","))
        assertEquals(Place.Pond.room, p.living)
        // Of so many, no more than so many swim at once; the rest are out in the water, and kept all the same.
        assertEquals(PondStage.ACTIVE_MOST, p.inWater)
        assertEquals(Place.Pond.room, p.kept().split(',').size)
    }

    @Test
    fun withAnimationsRemovedAFishLetGoIsSimplyInTheWater() {
        val p = pond()
        p.holdStill(true)
        p.fillPail(1)
        p.tap(p.pailX, p.pailY)
        assertEquals(1, p.inWater)
        assertEquals(1, p.drainSplashes())
        assertTrue(p.ripples.isEmpty())
        val f = p.fish.single()
        val at = f.x to f.y
        p.advance(5f)
        assertEquals(at, f.x to f.y)
    }

    @Test
    fun aTapOnALeafRocksItAndItComesBackToRest() {
        val p = pond()
        val leaf = p.leaves.first()
        assertEquals(Touched.Leaf, p.tap(leaf.x, leaf.y))
        p.run(0.1f)
        assertTrue(leaf.rock != 0f)
        p.run(10f)
        assertEquals(0f, leaf.rock)
        assertEquals(Touched.Bank, p.tap(20f, p.waterFoot + 20f))
    }

    @Test
    fun aDragonflyRestsOnASummerReedFliesWhenItsReedIsTouchedAndComesBack() {
        val p = pond()
        p.setScene(Place.Pond, month = 7, hour = 12)
        val d = p.dragonfly!!
        assertEquals(0, d.perch)
        val reed = p.reeds[0]
        p.tap(reed.x, reed.y - 40f)
        assertEquals(-1, d.perch)
        p.run(1f)
        assertTrue(d.y < p.waterFoot)
        // Within the half minute it has darted about and settled on a reed again.
        var back = false
        repeat(60) {
            p.run(0.5f)
            if (d.perch >= 0) back = true
        }
        assertTrue(back)
        // None in winter, at night, or by the sea.
        p.setScene(Place.Pond, month = 1, hour = 12)
        assertNull(p.dragonfly)
        p.setScene(Place.Lake, month = 7, hour = 22)
        assertNull(p.dragonfly)
        p.setScene(Place.Sea, month = 7, hour = 12)
        assertNull(p.dragonfly)
    }

    @Test
    fun noCreatureIsLetGoIntoTheJewelPondAndItsPailStaysEmpty() {
        val p = pond()
        p.setScene(Place.Jewel, month = 7, hour = 12)
        assertTrue(FishLook.entries.none { Place.Jewel.holds(it) })
        p.fillPail()
        assertEquals(0, p.inPail)
        assertEquals(0, p.restorePail("r:1:100,k:2:100"))
        assertFalse(p.addToPail(FishLook.of("r")!!))
        // Flowers come down there at any hour.
        p.run(30f)
        assertTrue(p.floaters.any { !it.autumn })
        // Back by other water, the pail is filled as ever.
        p.setScene(Place.Pond, month = 7, hour = 12)
        p.fillPail()
        assertEquals(PondStage.PAIL_HOLDS, p.inPail)
    }

    @Test
    fun reedsStandAtTheShoreAndATouchRustlesThemBackToRest() {
        val p = pond()
        assertEquals(2, p.reeds.size)
        for (r in p.reeds) assertTrue(kotlin.math.abs(r.y - p.waterFoot) < 8f)
        val reed = p.reeds.first()
        assertEquals(Touched.Reed, p.tap(reed.x, reed.y - 40f))
        p.run(0.1f)
        assertTrue(reed.rock != 0f)
        p.run(12f)
        assertEquals(0f, reed.rock)
        // None by the sea, and none in the 七寶池.
        p.setScene(Place.Sea, month = 7, hour = 12)
        assertTrue(p.reeds.isEmpty())
        p.setScene(Place.Jewel, month = 7, hour = 12)
        assertTrue(p.reeds.isEmpty())
    }

    @Test
    fun nowAndThenOneComesUpToTheSurfaceButNotUnderRemovedAnimations() {
        val p = pond()
        p.restore("r:1:100,k:2:110,g:3:90")
        p.run(60f)
        assertTrue(p.risen >= 3)
        val still = pond()
        still.restore("r:1:100,k:2:110,g:3:90")
        still.holdStill(true)
        still.run(60f)
        assertEquals(0, still.risen)
        assertTrue(still.ripples.isEmpty())
        // A snail keeps to the bed.
        val snails = pond()
        snails.restore("sn:1:100,sn:2:100")
        assertEquals(2, snails.inWater)
        snails.run(60f)
        assertEquals(0, snails.risen)
    }

    @Test
    fun theSamePondDoesTheSameEveryTime() {
        fun once(): List<Float> {
            val p = pond(11)
            p.fillPail()
            repeat(5) { p.release(); p.run(0.7f) }
            p.tap(100f, 200f)
            p.run(8f)
            return p.fish.flatMap { listOf(it.x, it.y, it.heading) }
        }
        assertEquals(once(), once())
    }

    @Test
    fun aPageOfAnotherSizeKeepsItsFishInItsWater() {
        val p = PondStage(Random(2))
        p.restore("r:1:100,k:2:110,g:3:90")
        p.resize(411f, 890f, 190f)
        p.run(0.1f)
        for (f in p.fish) {
            assertTrue(f.x in p.farLeft..p.farRight)
            assertTrue(f.y in 0f..p.waterFoot)
        }
        assertEquals(4, p.leaves.size)
    }

    @Test
    fun foodOnTheWaterIsEatenAndNothingIsCounted() {
        val p = pond(4)
        p.setScene(Place.Pond, month = 7, hour = 12)
        p.restore("r:1:100,k:2:110,g:3:90,a:4:100")
        p.run(1f)
        p.feed(180f, 300f)
        val given = p.pellets.size
        assertEquals(PINCH, given)
        p.run(30f)
        assertTrue("left ${p.pellets.size} of $given", p.pellets.size < given)
        // Whatever is not eaten soaks away; no one goes hungry for want of it.
        p.run(60f)
        assertTrue(p.pellets.isEmpty())
        assertEquals(4, p.inWater)
    }

    /** One hungry creature of [look] set down [away] from one pellet at ([x], [y]), facing anywhere: whether it eats it within [within] seconds. */
    private fun eatsAt(place: Place, look: String, x: Float, y: Float, seed: Int, away: Float = 110f, within: Float = 40f): Boolean {
        val p = PondStage(Random(seed)).apply { resize(360f, 760f); setScene(place, 7, 12); setToday(200) }
        p.restore("$look:1:100:100")
        val f = p.fish.first()
        val a = Random(seed * 7 + 1).nextFloat() * 6.283f
        f.x = (x + kotlin.math.cos(a) * away).coerceIn(40f, 320f)
        f.y = (y + kotlin.math.sin(a) * away).coerceIn(60f, p.waterFoot - 40f)
        f.heading = Random(seed * 13 + 5).nextFloat() * 6.283f
        p.pellets.clear()
        p.pellets += Pellet(x, y, 0f)
        var t = 0f
        while (t < within && f.full == 0f) {
            p.advance(1f / 60f)
            t += 1f / 60f
        }
        return f.full > 0f
    }

    @Test
    fun foodByTheSidesTheBankOrTheStoneIsGoneRightUpToAndEaten() {
        // Food floats to the edges as well, and is let go anywhere a finger lifts: a hungry fish reaches it wherever it lies.
        val foot = pond().apply { setScene(Place.Pond, 7, 12) }.waterFoot
        val st = pond().apply { setScene(Place.Pond, 7, 12) }.stone!!
        val places = listOf(
            8f to 300f, 352f to 300f, 180f to foot - 16f, 40f to foot - 20f, 330f to foot - 12f, 180f to 40f,
            st.x to st.y + st.ry + 15f, st.x - st.rx - 15f to st.y, st.x + st.rx + 15f to st.y - 6f,
        )
        for ((x, y) in places) for (look in listOf("r", "gr", "lo", "tu")) for (seed in 1..6) {
            assertTrue("$look at $x,$y (seed $seed)", eatsAt(Place.Pond, look, x, y, seed))
        }
        for ((x, y) in listOf(8f to 200f, 352f to 420f, 180f to foot - 14f)) for (seed in 1..6) {
            assertTrue("sea turtle at $x,$y", eatsAt(Place.Sea, "st", x, y, seed))
        }
        // Running water carries food on downstream, and off the page at its far side; until then it is reached.
        for ((x, y) in listOf(8f to 200f, 60f to foot - 14f, 120f to 40f)) for (seed in 1..6) {
            assertTrue("stream fish at $x,$y", eatsAt(Place.River, "sc", x, y, seed))
        }
    }

    @Test
    fun foodUnderAFishsOwnBodyOrJustBesideItIsComeRoundToNotCircledForever() {
        for (seed in 1..12) {
            assertTrue("seed $seed beside", eatsAt(Place.Pond, "gr", 180f, 300f, seed, away = 12f, within = 12f))
            assertTrue("seed $seed under", eatsAt(Place.Pond, "r", 180f, 300f, seed, away = 4f, within = 12f))
        }
    }

    @Test
    fun foodLetGoOnTheStoneSlipsIntoTheWaterAndNoneLiesBeyondTheSides() {
        val p = pond(3)
        p.setScene(Place.Pond, 7, 12)
        val st = p.stone!!
        p.feed(st.x, st.y)
        p.feed(1f, 300f)
        p.feed(p.width - 1f, 300f)
        assertTrue(p.pellets.isNotEmpty())
        assertTrue(p.pellets.none { st.holds(it.x, it.y) })
        assertTrue(p.pellets.all { it.x >= 5f && it.x <= p.width - 5f })
        // Carried on the lean of the phone toward a side, it stays where a mouth reaches.
        repeat(60 * 8) {
            p.feel(-2.5f, 0f, 1f / 60f)
            p.advance(1f / 60f)
            assertTrue(p.pellets.all { it.x >= 5f && !st.holds(it.x, it.y) })
        }
    }

    @Test
    fun thoseMeetingTheUserAtTheBankLeaveOffToEatWhatIsThrown() {
        val p = pond(2)
        p.atHome(6)
        p.run(2f)
        p.welcome()
        assertEquals(Doing.Welcome, p.together)
        p.run(2f)
        p.toss()
        assertEquals(Doing.None, p.together)
        val before = p.pellets.size
        p.run(8f)
        assertTrue(p.pellets.size < before)
    }

    @Test
    fun aTurtleBaskingOnTheStoneComesOffForFoodNearIt() {
        val p = pond(4)
        p.setScene(Place.Pond, 7, 12)
        val st = p.stone!!
        p.restore("tu:1:100:100")
        val t = p.fish.first()
        t.x = st.x + st.rx + 30f
        t.y = st.y
        t.bask = 1
        var tries = 0
        while (t.bask != 2 && tries++ < 60 * 30) p.advance(1f / 60f)
        assertEquals(2, t.bask)
        p.feed(st.x, st.y + st.ry + 40f)
        p.run(1f)
        assertEquals(0, t.bask)
        p.run(20f)
        assertTrue(t.full > 0f)
    }

    @Test
    fun theWaterGoesOnPastTheScreenAndFishSwimOutOfSightAndBack() {
        val p = pond(5)
        p.setScene(Place.Pond, 7, 12)
        p.setToday(200)
        p.restore(List(100) { "r:$it:100:100" }.joinToString(","))
        p.run(0.1f)
        // A water of a hundred goes on past each side half as far again as the screen is wide.
        assertEquals(p.width * SIDE_MOST, p.side, 0.01f)
        val wentOut = HashSet<Int>()
        val cameBack = HashSet<Int>()
        repeat(240) {
            p.run(0.5f)
            for (f in p.fish) {
                if (f.where != Where.Water) continue
                assertTrue("x ${f.x}", f.x in p.farLeft..p.farRight)
                if (f.x < 0f || f.x > p.width) wentOut += f.seed else if (f.seed in wentOut) cameBack += f.seed
            }
        }
        assertTrue(wentOut.size > 20)
        assertTrue(cameBack.size > 10)
        // A few have only a little more water than the screen, so most are in sight.
        assertEquals(SIDE_FEWEST, sideFor(4), 0f)
    }

    @Test
    fun ofVeryManyOnlySoManySwimAtOnceAndTheRestComeAndGoUnseenNoneLost() {
        val p = pond(6)
        p.setScene(Place.Pond, 7, 12)
        p.setToday(200)
        val all = List(Place.Pond.room) { "r:$it:100:${it % 90}" }
        p.restore(all.joinToString(","))
        assertEquals(PondStage.ACTIVE_MOST, p.inWater)
        val first = p.fish.map { it.seed }.toSet()
        p.run(120f)
        assertEquals(PondStage.ACTIVE_MOST, p.inWater)
        assertNotEquals(first, p.fish.map { it.seed }.toSet())
        // Every one is still kept, in the order they came, whoever is swimming now.
        assertEquals(all, p.kept().split(','))
    }

    @Test
    fun foodOrAFingerBringsThoseOutOfSightBack() {
        val p = pond(7)
        p.setScene(Place.Pond, 7, 12)
        p.setToday(200)
        p.restore((1..40).joinToString(",") { "r:$it:100:100" })
        p.run(0.1f)
        val far = p.fish.filter { (it.x < -60f || it.x > p.width + 60f) && chance(it.seed, 23) < 0.7f }
        assertTrue(far.isNotEmpty())
        p.feed(p.width / 2f, p.waterFoot / 2f)
        p.run(8f)
        assertTrue(far.count { it.x in 0f..p.width } >= far.size / 2)
    }

    @Test
    fun aFrameBetweenTwoStepsIsDrawnBetweenThem() {
        val p = pond(8)
        p.setScene(Place.Pond, 7, 12)
        p.restore("r:1:100:100")
        p.run(1f)
        p.advance(1f / 240f)
        assertTrue(p.blend in 0f..1f)
        val f = p.fish.single()
        // Where it was a step ago is near where it is, never where it was put before it swam.
        assertTrue(kotlin.math.hypot(f.x - f.wasX, f.y - f.wasY) < 2f)
        // Its tail comes in line behind a straight swim, and bends as it turns.
        assertTrue(kotlin.math.abs(f.bend) <= 1f)
    }

    @Test
    fun aPinchIsAlwaysTheSameAndAFishEatsMostOfOneBeforeItIsFull() {
        val p = pond(6)
        p.setScene(Place.Pond, 7, 12)
        // No one in the water, or many hungry near: the same pinch either way.
        p.feed(180f, 300f)
        assertEquals(PINCH, p.pellets.size)
        p.pellets.clear()
        val q = pond(6)
        q.setScene(Place.Pond, 7, 12)
        q.restore((1..6).joinToString(",") { "r:$it:100" })
        for (g in q.fish) {
            g.x = 180f
            g.y = 300f
        }
        q.feed(180f, 300f)
        assertEquals(PINCH, q.pellets.size)
        // One hungry koi alone eats seven or eight before it is full, and leaves the rest.
        val r = pond(6)
        r.setScene(Place.Pond, 7, 12)
        r.setToday(200)
        r.restore("r:1:100:100")
        val f = r.fish.single()
        f.x = 160f
        f.y = 330f
        r.feed(180f, 300f)
        r.run(30f)
        val eaten = PINCH - r.pellets.size
        assertTrue("ate $eaten", eaten in 7..8)
        // (Full, and going off it again, slowly.)
        assertTrue(f.full > 0.85f)
    }

    @Test
    fun onceAFingertipRestsOnTheWaterAndThoseThatCanFollowItAndItIsNotShownAgain() {
        val p = pond(2)
        p.atHome(5)
        var told = 0
        p.onGuide = { told++ }
        p.guideWanted = true
        p.run(1f)
        assertFalse(p.guiding)
        var gathered = false
        var followed = false
        repeat(60 * 20) {
            p.advance(1f / 60f)
            if (p.guiding && p.fish.count { kotlin.math.hypot(it.x - p.guideX, it.y - p.guideY) < 90f } >= 2) gathered = true
            if (p.together == Doing.Follow) followed = true
        }
        assertEquals(1, told)
        assertTrue(gathered)
        assertTrue(followed)
        assertFalse(p.guiding)
        assertEquals(0f, p.guideShown)
        assertEquals(0, p.drainNibbles())
        // Not again.
        p.run(30f)
        assertEquals(1, told)
    }

    @Test
    fun aTouchEndsTheFingertipAndNothingShowsUnderRemovedAnimationsOrWithNoneToFollow() {
        val p = pond(2)
        p.atHome(5)
        p.guideWanted = true
        p.run(6f)
        assertTrue(p.guiding)
        p.touched()
        assertFalse(p.guiding)
        assertEquals(0f, p.guideShown)
        val still = pond(2)
        still.atHome(5)
        still.holdStill(true)
        still.guideWanted = true
        still.run(10f)
        assertFalse(still.guiding)
        // Only those new to the water, not yet fed from the hand: nothing to show.
        val newcomers = pond(2)
        newcomers.setToday(100)
        newcomers.restore("r:1:100:100,r:2:100:100")
        newcomers.guideWanted = true
        newcomers.run(10f)
        assertFalse(newcomers.guiding)
        // And a finger now and then keeps it waiting.
        val busy = pond(2)
        busy.atHome(5)
        busy.guideWanted = true
        repeat(5) {
            busy.run(3f)
            busy.touched()
        }
        assertFalse(busy.guiding)
    }

    @Test
    fun aTapOnTheJarThrowsAPinchOntoTheWater() {
        val p = pond()
        assertEquals(Touched.Jar, p.tap(p.jarX, p.jarY))
        assertTrue(p.pellets.isNotEmpty())
        assertTrue(p.pellets.all { it.y < p.waterFoot })
        // Food let go over the bank goes nowhere.
        val before = p.pellets.size
        p.feed(100f, p.waterFoot + 30f)
        assertEquals(before, p.pellets.size)
    }

    @Test
    fun thePailBringsOnlyWhatThisPhoneHas() {
        val p = pond(9)
        repeat(20) {
            p.fillPail()
            assertTrue(p.fish.filter { it.where == Where.Pail }.all { it.look.set == null })
        }
        p.setGoods(setOf(PondGoods.GOLDFISH))
        val seen = HashSet<String?>()
        repeat(30) {
            p.fillPail()
            p.fish.filter { it.where == Where.Pail }.forEach { seen += it.look.set }
        }
        assertEquals(setOf(null, PondGoods.GOLDFISH), seen)
    }

    @Test
    fun whatWasLetGoIsBroughtBackWhateverItIs() {
        // Each creature is bought on its own now, so every one let go stays, of any kind.
        val p = pond()
        p.restore("r:1:100,kt:2:100,sc:3:100,zz:4:100")
        assertEquals("r:1:100:-30,kt:2:100:-30,sc:3:100:-30", p.kept())
    }

    @Test
    fun aCreatureBoughtGoesIntoThePailOnlyForItsOwnWaterAndWhileThereIsRoom() {
        val p = pond(4)
        assertTrue(p.addToPail(FishLook.of("gr")!!))
        assertFalse(p.addToPail(FishLook.of("sg")!!))
        while (p.inPail < PondStage.PAIL_HOLDS) assertTrue(p.addToPail(FishLook.of("r")!!))
        assertFalse(p.addToPail(FishLook.of("k")!!))
    }

    @Test
    fun aSnailDrawsInAtAFrightAndATurtleIsSlowerToFlee() {
        val p = pond(2)
        p.restore("sn:1:100,tu:2:100,r:3:100")
        val snail = p.fish.first { it.kind == Kind.Snail }
        val turtle = p.fish.first { it.kind == Kind.Turtle }
        val koi = p.fish.first { it.kind == Kind.Koi }
        for (f in listOf(snail, turtle, koi)) {
            f.x = 180f
            f.y = 300f
        }
        val at = snail.x to snail.y
        p.tap(182f, 302f)
        assertTrue(snail.tucked > 0f)
        p.run(0.3f)
        assertTrue(kotlin.math.hypot(snail.x - at.first, snail.y - at.second) < 3f)
        assertTrue(koi.speed > turtle.speed)
    }

    @Test
    fun eachPlaceLaysOutItsOwnWaterAndTheSeasonItsFlowers() {
        val p = pond()
        p.setScene(Place.Pond, month = 7, hour = 12)
        assertEquals(2, p.leaves.count { it.bloom == 0 })
        p.setScene(Place.Pond, month = 1, hour = 12)
        assertTrue(p.leaves.none { it.bloom >= 0 })
        p.setScene(Place.Jewel, month = 1, hour = 12)
        assertEquals(listOf(1, 2, 3, 4), p.leaves.map { it.bloom })
        p.setScene(Place.River, month = 10, hour = 12)
        assertTrue(p.leaves.isEmpty())
        assertEquals(3, p.floaters.count { it.autumn })
    }

    @Test
    fun runningWaterCarriesWhatFloatsButNoFishLeavesIt() {
        val p = pond(6)
        p.setScene(Place.Stream, month = 7, hour = 12)
        p.restore("r:1:100,k:2:110,lo:3:100,tu:4:100")
        p.feed(60f, 300f)
        val x = p.pellets.map { it.x }.average()
        p.run(0.5f)
        assertTrue(p.pellets.isEmpty() || p.pellets.map { it.x }.average() > x)
        p.run(60f)
        for (f in p.fish) {
            assertTrue(f.x in p.farLeft..p.farRight)
            assertTrue(f.y in 0f..p.waterFoot)
        }
        assertEquals(4, p.inWater)
    }

    @Test
    fun petalsComeDownAtDawnAndGoAgain() {
        val p = pond(8)
        p.setScene(Place.Pond, month = 7, hour = 6)
        assertTrue(p.dawn)
        p.run(40f)
        assertTrue(p.floaters.any { !it.autumn })
        p.setScene(Place.Pond, month = 7, hour = 12)
        // At noon in summer none come; those that came fade and go.
        p.run(60f)
        assertTrue(p.floaters.none { !it.autumn })
    }

    @Test
    fun atNightTheFishGoSlower() {
        fun distance(hour: Int): Float {
            val p = PondStage(Random(3)).apply { resize(360f, 760f) }
            p.setScene(Place.Pond, month = 7, hour = hour)
            p.restore("r:1:100,k:2:100,g:3:100")
            var d = 0f
            repeat(600) {
                val before = p.fish.map { it.x to it.y }
                p.advance(1f / 60f)
                d += p.fish.zip(before).sumOf { (f, b) -> kotlin.math.hypot(f.x - b.first, f.y - b.second).toDouble() }.toFloat()
            }
            return d
        }
        assertTrue(distance(23) < distance(12) * 0.85f)
    }

    @Test
    fun aSetHadOrGivenHasItsFishKeptAndItsLooksInLaterPails() {
        val p = pond(5)
        p.setGoods(setOf(PondGoods.GOLDFISH))
        p.fillPail()
        // Kept once let go: written and read back, they are still there.
        repeat(PondStage.PAIL_HOLDS) { p.release() }
        p.run(4f)
        val saved = p.kept()
        val again = pond(6).apply { setGoods(setOf(PondGoods.GOLDFISH)); restore(saved) }
        assertEquals(saved.split(',').size, again.fish.count { it.where == Where.Water })
        // Its looks come in its pails, among the pond's own.
        val seen = HashSet<String?>()
        repeat(30) {
            p.fillPail()
            p.fish.filter { it.where == Where.Pail }.forEach { seen += it.look.set }
        }
        assertEquals(setOf(null, PondGoods.GOLDFISH), seen)
    }

    @Test
    fun theCreatureShownByEachPlaceOnTheMapLivesThereAndNeedsNoSet() {
        for (place in Place.entries) {
            // The 七寶池 shows none: no creature lives there.
            val who = heraldOf(place) ?: continue.also { assertEquals(Place.Jewel, place) }
            assertTrue(place.name, place.holds(who))
            assertNull(place.name, who.set)
        }
    }

    @Test
    fun eachCreatureIsLetGoOnlyIntoItsOwnWater() {
        val p = pond(4)
        p.setGoods(PondGoods.FISH.toSet())
        for (place in Place.entries) {
            p.setScene(place, month = 7, hour = 12)
            repeat(12) {
                p.fillPail()
                val pail = p.fish.filter { it.where == Where.Pail }
                assertTrue(place.name, pail.all { place.holds(it.look) })
            }
        }
        // A goldfish only into a pond; the sea's only into the sea.
        assertFalse(Place.River.holds(FishLook.Ryukin))
        assertFalse(Place.Jewel.holds(FishLook.Ryukin))
        assertFalse(Place.Pond.holds(FishLook.Grouper))
        assertTrue(Place.Sea.holds(FishLook.SeaTurtle))
        assertFalse(Place.Sea.holds(FishLook.Vermilion))
    }

    @Test
    fun aPailMovedToAnotherWaterKeepsItsNumberAndBecomesOfThatWater() {
        val p = pond(6)
        p.fillPail()
        p.release()
        assertEquals(PondStage.PAIL_HOLDS - 1, p.inPail)
        p.setScene(Place.Sea, month = 7, hour = 12)
        assertEquals(PondStage.PAIL_HOLDS - 1, p.inPail)
        assertTrue(p.fish.filter { it.where == Where.Pail }.all { it.look.sea })
    }

    @Test
    fun thePailIsKeptAsItWasNeitherEmptiedNorFilledAgain() {
        val p = pond(2)
        p.fillPail()
        p.release()
        val kept = p.pailKept()
        val q = pond(3)
        assertEquals(PondStage.PAIL_HOLDS - 1, q.restorePail(kept))
        assertEquals(kept, q.pailKept())
        // What cannot be read is another of the usual kind in its place, never fewer; what was bought stays as it is.
        assertEquals(3, q.restorePail("kt:1:100,zz:2:100,r:3:100"))
        val keys = q.fish.filter { it.where == Where.Pail }.map { it.look.key }
        assertEquals("kt", keys[0])
        assertEquals("r", keys[2])
        assertEquals(0, q.restorePail(""))
    }

    @Test
    fun whatIsLetGoIsCountedTowardThePlacesButNotWhatIsOnlyTried() {
        val p = pond()
        p.fillPail()
        repeat(PondStage.PAIL_HOLDS) { p.release() }
        p.run(1f)
        assertEquals(PondStage.PAIL_HOLDS, p.drainReleased())
        assertEquals(0, p.drainReleased())
    }

    @Test
    fun placesOpenInTurnAsTheWaterBeforeIsFull() {
        assertEquals(listOf(Place.Pond), Place.entries.filter { it.open(PondDay()) })
        assertEquals(Place.Stream, Place.next(PondDay()))
        assertEquals(Place.Lake, Place.next(PondDay(released = Place.Stream.at)))
        assertTrue(Place.entries.zipWithNext().all { (a, b) -> a.at < b.at })
        assertNull(Place.next(PondDay(released = Place.Jewel.at)))
        // 四十八願.
        assertEquals(48, Place.Jewel.days)
        // Opened before stays open, whatever the days.
        assertTrue(Place.River.open(PondDay(opened = 4)))
    }

    @Test
    fun everyCreatureIsToldOfOnceAndHasWaterToGoInto() {
        for (look in FishLook.entries) assertEquals(look.name, 1, Species.entries.count { look in it.looks })
        for (sp in Species.entries) assertTrue(sp.name, sp.places.isNotEmpty())
    }

    @Test
    fun anEmptyPailIsSetDownToRestOnlyOnceTodaysPailsAreUsed() {
        val p = pond()
        p.fillPail(1)
        p.daysPailsUsed = true
        // Still holding one, it stands.
        p.run(1f)
        assertEquals(0f, p.pailLean)
        p.tap(p.pailX, p.pailY)
        p.run(0.25f)
        assertTrue(p.pailLean > 0f && p.pailLean < 1f)
        p.run(0.5f)
        assertEquals(1f, p.pailLean)
        // A new day's pail brings it up again.
        p.daysPailsUsed = false
        p.run(0.3f)
        assertEquals(0f, p.pailLean)
    }

    @Test
    fun withTodaysPailsLeftOrByTheJewelPondThePailNeverRests() {
        val p = pond()
        p.run(1f)
        assertEquals(0f, p.pailLean)
        p.setScene(Place.Jewel, 7, 12)
        p.daysPailsUsed = true
        p.run(1f)
        assertEquals(0f, p.pailLean)
    }

    @Test
    fun underRemovedAnimationsThePailIsSimplyAtRest() {
        val p = pond()
        p.holdStill(true)
        p.daysPailsUsed = true
        assertEquals(1f, p.pailLean)
    }

    @Test
    fun theStallLeadsToTheMarketAndTheBoatToTheMapApartOnEveryPhone() {
        for (w in listOf(320f, 360f, 393f, 411f, 480f)) {
            val p = PondStage(Random(1)).apply { resize(w, 760f) }
            // Each is reached at its middle, and not the other.
            assertTrue(p.onStall(p.stallX, p.stallMiddleY))
            assertFalse(p.onBoat(p.stallX, p.stallMiddleY))
            assertTrue(p.onBoat(p.boatX, p.boatY))
            assertFalse(p.onStall(p.boatX, p.boatY))
            // The boat lies on the water, the stall stands on the bank.
            assertTrue(p.boatY < p.waterFoot)
            assertTrue(p.stallY > p.waterFoot)
            // At least a finger wide and tall each.
            assertTrue(2 * PondStage.STALL_REACH >= 48f && PondStage.STALL_TALL + 8f >= 48f)
            assertTrue(PondStage.BOAT_REACH_LEFT + PondStage.BOAT_REACH_RIGHT >= 48f && PondStage.BOAT_REACH_UP + PondStage.BOAT_REACH_DOWN >= 48f)
            // No point is both, nor the pail, and there is a little room between them.
            var y = 0f
            while (y < 760f) {
                var x = 0f
                while (x < w) {
                    assertFalse("$w: $x,$y", p.onStall(x, y) && p.onBoat(x, y))
                    assertFalse("$w: $x,$y", p.onBoat(x, y) && p.onPail(x, y))
                    x += 2f
                }
                y += 2f
            }
            assertTrue(p.stallY - PondStage.STALL_TALL - (p.boatY + PondStage.BOAT_REACH_DOWN) >= 6f)
            // Clear of the pail's rim and inside the page.
            assertFalse(p.onStall(p.pailX + PondStage.PAIL_RADIUS, p.pailY))
            assertTrue(p.boatX + PondStage.BOAT_REACH_RIGHT <= w + 4f)
        }
        // In a still picture with no bank, neither is there.
        val p = PondStage(Random(1)).apply { resize(360f, 760f, 0f) }
        assertFalse(p.onStall(p.stallX, p.stallMiddleY))
        assertFalse(p.onBoat(p.boatX, p.boatY))
    }

    @Test
    fun theBoatRidesTheWaterLeansWithThePhoneRocksWhenTheWaterIsRungByItAndLiesStillUnderRemovedAnimations() {
        val p = pond()
        var most = 0f
        repeat(600) { p.advance(1f / 60f); most = maxOf(most, kotlin.math.abs(p.boatTurn)) }
        assertTrue(most in 0.5f..2f)
        // Leaned to the right, it leans with the water.
        repeat(120) { p.feel(3f, 0f, 1f / 60f); p.advance(1f / 60f) }
        assertTrue(p.boatTurn > 1f)
        repeat(120) { p.feel(0f, 0f, 1f / 60f); p.advance(1f / 60f) }
        // A tap on the water near it rocks it.
        p.tap(p.boatX - 50f, p.boatY - 20f)
        assertTrue(p.boatNudge > 0f)
        p.holdStill(true)
        assertEquals(0f, p.boatTurn, 0f)
        assertEquals(0f, p.boatBob, 0f)
    }

    @Test
    fun aCreatureGrowsAndComesToBeAtHomeOverItsFirstMonthAndItsColoursDeepenSlower() {
        val (young, newTame, newRipe) = matured(0f)
        assertEquals(Fish.YOUNG, young, 0.001f)
        assertEquals(0f, newTame, 0.001f)
        assertEquals(0f, newRipe, 0.001f)
        val (week, weekTame, weekRipe) = matured(7f)
        assertTrue(week > Fish.YOUNG && week < 1f)
        assertTrue(weekTame > 0f && weekTame < 1f)
        assertEquals(0f, weekRipe, 0.001f)
        val (month, monthTame, monthRipe) = matured(30f)
        assertEquals(1f, month, 0.001f)
        assertEquals(1f, monthTame, 0.001f)
        assertTrue(monthRipe > 0f && monthRipe < 1f)
        assertEquals(1f, matured(80f).third, 0.001f)
    }

    @Test
    fun aFishLetGoIsKeptWithItsDayAndComesBackAsItsDaysHaveMadeIt() {
        val p = pond()
        p.setToday(20_000L)
        p.fillPail(1)
        assertEquals(Fish.YOUNG, p.fish.single().growth, 0.001f)
        p.release()
        p.run(1f)
        val kept = p.kept()
        assertTrue(kept, kept.endsWith(":20000"))

        // A fortnight on, the same fish is bigger and more at home.
        val later = pond()
        later.setToday(20_014L)
        later.restore(kept)
        val f = later.fish.single()
        assertTrue(f.growth > Fish.YOUNG && f.growth < 1f)
        assertTrue(f.tame > 0.5f)
        assertEquals(20_000L, f.born)
        assertTrue(later.kept().endsWith(":20000"))
    }

    @Test
    fun aFishKeptBeforeItsDayWasKeptComesBackGrown() {
        val p = pond()
        p.setToday(20_000L)
        p.restore("r:3:120,k:11:130")
        assertEquals(2, p.inWater)
        for (f in p.fish) {
            assertEquals(1f, f.growth, 0.001f)
            assertEquals(1f, f.tame, 0.001f)
        }
        assertTrue(p.kept().split(',').all { it.endsWith(":${20_000L - KEPT_BEFORE_DAYS}") })
    }

    @Test
    fun aFishStopsAtThePailsRimBeforeItGoesOver() {
        val p = pond()
        p.fillPail(1)
        val f = p.release()!!
        val x = f.x
        val y = f.y
        p.run(RIM_PAUSE * 0.6f)
        assertEquals(Where.Air, f.where)
        assertEquals(x, f.x, 0.001f)
        assertEquals(y, f.y, 0.001f)
        assertEquals(0f, f.lift, 0.001f)
        p.run(1f)
        assertEquals(Where.Water, f.where)
    }

    @Test
    fun aTurtleJustLetGoLooksBackAtThePailBeforeItSwimsOff() {
        val p = pond()
        assertTrue(p.addToPail(FishLook.Turtle))
        val t = p.release()!!
        p.run(RIM_PAUSE + 0.6f)
        assertEquals(Where.Water, t.where)
        // Within its moment it comes round to face the pail.
        var faced = false
        var left = TURTLE_LOOKS_BACK * 0.6f
        while (left > 0f) {
            p.advance(1f / 60f)
            left -= 1f / 60f
            val back = kotlin.math.atan2(p.pailY - t.y, p.pailX - t.x)
            if (kotlin.math.abs(angleTo(t.heading, back)) < 0.6f) faced = true
        }
        assertTrue(faced)
    }

    @Test
    fun oneAtHomeStartsAwayLessThanOneNewToTheWater() {
        fun dartOf(today: Long): Float {
            val p = pond()
            p.setToday(today)
            p.restore("r:3:100:20000")
            val f = p.fish.single()
            f.x = 180f
            f.y = 300f
            p.tap(200f, 300f)
            return f.speed
        }
        assertTrue(dartOf(20_040L) < dartOf(20_000L))
    }

    @Test
    fun oneGoingOnGoesRoundBeforeThePailAndStopsAtTheGateBeforeItGoesOut() {
        val p = pond()
        p.restore((0 until Place.Pond.room).joinToString(",") { "r:$it:100" })
        p.addToPail(FishLook.Vermilion)
        val leaving = p.release()!!
        p.run(1f)
        assertTrue(leaving.guest)
        // Its while in the water over.
        leaving.stays = 0.01f
        p.run(0.1f)
        assertEquals(Where.Leaving, leaving.where)
        var before = false
        var stopped = false
        var gone = false
        repeat(60 * 60) {
            p.advance(1f / 60f)
            if (leaving.y > p.waterFoot - 140f && kotlin.math.abs(leaving.x - p.pailX) < 90f) before = true
            if (leaving.speed < 4f && leaving.y < 80f) stopped = true
            if (leaving !in p.fish) {
                gone = true
                return@repeat
            }
        }
        assertTrue(before)
        assertTrue(stopped)
        assertTrue(gone)
        assertEquals(Place.Pond.room, p.living)
    }

    @Test
    fun thinIceLiesAtTheEdgesOfStillWaterOnlyOnAWintersMorning() {
        assertEquals(1f, iceAt(Place.Pond, Season.Winter, 6), 0f)
        assertTrue(iceAt(Place.Lake, Season.Winter, 8) in 0.01f..0.99f)
        assertEquals(0f, iceAt(Place.Pond, Season.Winter, 9), 0f)
        assertEquals(0f, iceAt(Place.River, Season.Winter, 6), 0f)
        assertEquals(0f, iceAt(Place.Sea, Season.Winter, 6), 0f)
        assertEquals(0f, iceAt(Place.Pond, Season.Spring, 6), 0f)

        val p = pond()
        p.setScene(Place.Pond, 1, 6)
        assertTrue(p.onIce(4f, 300f))
        assertFalse(p.onIce(180f, 300f))
        assertEquals(Touched.Ice, p.tap(4f, 300f))
        assertEquals(1, p.cracks.size)
        // It melts on the page as the morning goes on, and its cracks with it.
        p.run(ICE_MELTS + 1f)
        assertEquals(0f, p.ice, 0f)
        assertTrue(p.cracks.isEmpty())
        assertEquals(Touched.Water, p.tap(4f, 300f))
    }

    @Test
    fun aShowerComesNowAndThenButNeverInWinter() {
        val summer = pond(3)
        summer.setScene(Place.Pond, 7, 12)
        var rained = false
        repeat(60 * 600) {
            summer.advance(1f / 60f)
            if (summer.rain > 0.3f) rained = true
        }
        assertTrue(rained)
        assertTrue(summer.rain in 0f..1f)

        val winter = pond(3)
        winter.setScene(Place.Pond, 1, 12)
        repeat(60 * 600) {
            winter.advance(1f / 60f)
            assertEquals(0f, winter.rain, 0f)
        }
    }

    @Test
    fun firefliesComeOnlyOnASummerNightWhereThereAreReeds() {
        val p = pond()
        p.setScene(Place.Pond, 7, 21)
        assertTrue(p.fireflies.isNotEmpty())
        p.setScene(Place.Sea, 7, 21)
        assertTrue(p.fireflies.isEmpty())
        val day = pond()
        day.setScene(Place.Pond, 7, 12)
        assertTrue(day.fireflies.isEmpty())
    }

    @Test
    fun theWaterRunsTheWayThePhoneIsLeant() {
        fun drift(lean: Float): Float {
            val p = pond(5)
            p.restore("r:1:100")
            val f = p.fish.single()
            f.x = 180f
            f.y = 300f
            val x = f.x
            repeat(60 * 2) {
                p.feel(lean, 0f, 1f / 60f)
                p.advance(1f / 60f)
            }
            return f.x - x
        }
        assertTrue(drift(3f) > drift(-3f) + 4f)
    }

    @Test
    fun aFrogSitsOnALeafFromSpringToAutumnAndLeapsOffWhenTouchedAndComesBack() {
        val winter = pond()
        winter.setScene(Place.Pond, 1, 12)
        assertNull(winter.frog)

        val p = pond()
        p.setScene(Place.Pond, 5, 12)
        val f = p.frog!!
        assertEquals(FrogDoing.Sitting, f.doing)
        assertTrue(p.leaves[f.leaf].holds(f.x, f.y))
        assertEquals(Touched.Frog, p.tap(f.x, f.y))
        assertEquals(FrogDoing.Leaping, f.doing)
        p.run(FROG_LEAP + 0.1f)
        assertEquals(FrogDoing.Under, f.doing)
        assertEquals(1, p.drainSplashes())
        p.run(FROG_UNDER * 1.5f + 2f)
        assertEquals(FrogDoing.Sitting, f.doing)
        assertTrue(p.leaves[f.leaf].holds(f.x, f.y))
    }

    @Test
    fun underRemovedAnimationsAFrogTouchedIsSimplyOnAnotherLeaf() {
        val p = pond()
        p.setScene(Place.Pond, 5, 12)
        p.holdStill(true)
        val f = p.frog!!
        val was = f.leaf
        p.tap(f.x, f.y)
        assertEquals(FrogDoing.Sitting, f.doing)
        assertTrue(f.leaf != was)
    }

    @Test
    fun whatSwimsGoesRoundTheStone() {
        val p = pond(4)
        p.setScene(Place.Pond, 7, 12)
        val st = p.stone!!
        p.restore((0 until 12).joinToString(",") { "r:$it:100" } + ",sn:40:100,sn:41:100")
        repeat(60 * 90) {
            p.advance(1f / 60f)
            for (f in p.fish) if (f.where == Where.Water && f.bask == 0) assertFalse(st.holds(f.x, f.y, f.length * 0.4f))
        }
    }

    @Test
    fun aPondTurtleClimbsOntoTheStoneByDayAndSlidesOffWhenTouched() {
        val p = pond(6)
        p.setScene(Place.Pond, 7, 12)
        p.restore("tu:1:100")
        val t = p.fish.single()
        // Watched until it is out on the stone (at most ten minutes), and no longer: left, it would slide off again.
        var frames = 0
        while (t.bask != 2 && frames < 60 * 600) {
            p.advance(1f / 60f)
            frames++
        }
        assertEquals(2, t.bask)
        val st = p.stone!!
        assertTrue(st.holds(t.x, t.y))
        assertEquals(Touched.Stone, p.tap(st.x, st.y))
        assertEquals(0, t.bask)
        assertFalse(st.holds(t.x, t.y))
    }

    @Test
    fun noTurtleBasksAtNight() {
        val p = pond(6)
        p.setScene(Place.Pond, 7, 22)
        p.restore("tu:1:100")
        repeat(60 * 300) {
            p.advance(1f / 60f)
            assertEquals(0, p.fish.single().bask)
        }
    }

    @Test
    fun aDropRollsInItsLeafsCupAsThePhoneLeansAndStaysOnTheLeaf() {
        val p = pond()
        p.setScene(Place.Pond, 7, 12)
        val l = p.leaves.first { it.hasDrop }
        repeat(60 * 2) {
            p.feel(3f, 0f, 1f / 60f)
            p.advance(1f / 60f)
        }
        assertTrue(l.dropX > 0f)
        // A tap on the leaf throws it, but never off.
        p.tap(l.x - l.rx * 0.5f, l.y)
        repeat(60 * 3) {
            p.advance(1f / 60f)
            assertTrue(l.holds(l.x + l.dropX, l.y + l.dropY))
        }
    }

    @Test
    fun aSnailLeavesAFadingWayOverTheBed() {
        val p = pond(2)
        p.restore("sn:1:100")
        val s = p.fish.single()
        s.rest = 0f
        p.run(20f)
        assertTrue(p.marks.isNotEmpty())
        p.restore("")
        p.run(MARK_SECONDS + 1f)
        assertTrue(p.marks.isEmpty())
    }

    @Test
    fun oneAtHomeNibblesAtARestingFingerButOneNewToTheWaterDoesNot() {
        fun nibbled(today: Long): Int {
            val p = pond(8)
            p.setToday(today)
            p.restore("r:3:100:20000")
            val f = p.fish.single()
            f.x = 200f
            f.y = 300f
            p.hold(180f, 300f)
            var n = 0
            repeat(60 * 12) {
                p.hold(180f, 300f)
                p.advance(1f / 60f)
                n += p.drainNibbles()
            }
            return n
        }
        assertEquals(0, nibbled(20_000L))
        assertTrue(nibbled(20_060L) > 0)
    }

    @Test
    fun aDragonflyComesToHoverOverAFingerRestingOnTheWater() {
        val p = pond()
        p.setScene(Place.Pond, 7, 12)
        val d = p.dragonfly!!
        p.hold(180f, 300f)
        var near = false
        repeat(60 * 20) {
            p.hold(180f, 300f)
            p.advance(1f / 60f)
            if (kotlin.math.hypot(d.x - 198f, d.y - 266f) < 12f) near = true
        }
        assertTrue(near)
    }

    private fun seedOf(temper: Temper): Int = (0 until 500).first { temperOf(it) == temper }

    @Test
    fun thoseAtHomeTakeFoodFromTheHandAPelletAtATimeAndWhatIsLeftFallsOnLifting() {
        val p = pond(3)
        p.setScene(Place.Pond, 7, 12)
        p.setToday(100)
        val plain = seedOf(Temper.Plain)
        p.restore("r:$plain:100:60")
        val f = p.fish.single()
        f.x = 180f
        f.y = 320f
        assertTrue(p.handOpen(180f, 300f))
        val given = p.handLeft
        assertEquals(PINCH, given)
        assertTrue(p.pellets.isEmpty())
        p.run(4f)
        // It came up and took from the hand, each bite felt under the finger.
        assertTrue("left ${p.handLeft} of $given", p.handLeft < given)
        assertTrue(f.full > 0f)
        assertTrue(p.drainNibbles() > 0)
        // Lifted: what is still in the hand lies on the water there.
        val left = p.handLeft
        p.handEnd()
        assertEquals(0, p.handLeft)
        assertEquals(left, p.pellets.size)
    }

    @Test
    fun oneNewToTheWaterKeepsOffTheHandAndNoHandIsHeldOverTheBankOrUnderRemovedAnimations() {
        val p = pond(3)
        p.setScene(Place.Pond, 7, 12)
        p.setToday(100)
        p.restore("r:${seedOf(Temper.Plain)}:100:100")
        val f = p.fish.single()
        f.x = 180f
        f.y = 320f
        assertTrue(p.handOpen(180f, 300f))
        val given = p.handLeft
        p.run(8f)
        assertEquals(given, p.handLeft)
        p.handEnd()
        assertFalse(p.handOpen(180f, p.waterFoot + 20f))
        val still = pond(3)
        still.holdStill(true)
        assertFalse(still.handOpen(180f, 300f))
    }

    @Test
    fun eachHasANatureOfItsOwnFromItsSeedTheSameEachTimeItIsSeen() {
        val tempers = (0 until 500).map { temperOf(it) }
        assertEquals(Temper.entries.toSet(), tempers.toSet())
        // Most are plain; none of the others is rare or common enough to be a rank.
        assertTrue(tempers.count { it == Temper.Plain } > 100)
        for (t in Temper.entries) assertTrue(tempers.count { it == t } > 30)
        assertEquals(temperOf(42), Fish(FishLook.Vermilion, 42, 100f).temper)
        assertEquals(tempers, (0 until 500).map { temperOf(it) })
    }

    @Test
    fun aShyOneGoesNowAndThenToLieUnderALeaf() {
        val p = pond(5)
        p.setScene(Place.Pond, 7, 12)
        p.setToday(100)
        p.restore("r:${seedOf(Temper.Shy)}:100:60")
        assertTrue(p.leaves.isNotEmpty())
        val f = p.fish.single()
        var under = false
        repeat(60 * 240) {
            p.advance(1f / 60f)
            val l = p.leaves.getOrNull(f.hideLeaf)
            if (f.hide > 0f && l != null && kotlin.math.hypot(l.x - f.x, l.y - f.y) < kotlin.math.min(l.rx, l.ry)) under = true
        }
        assertTrue(under)
    }

    @Test
    fun aCuriousOneComesBackToLookAtWhatRangTheWater() {
        val p = pond(5)
        p.setScene(Place.Pond, 7, 12)
        p.setToday(100)
        p.restore("r:${seedOf(Temper.Curious)}:100:100")
        val f = p.fish.single()
        f.x = 180f
        f.y = 360f
        f.heading = 0f
        p.run(0.2f)
        val x = f.x + 40f
        val y = f.y
        p.tap(x, y)
        assertTrue(f.lookFor > 0f)
        var away = false
        var back = false
        repeat(60 * 10) {
            p.advance(1f / 60f)
            val d = kotlin.math.hypot(f.x - x, f.y - y)
            if (d > 70f) away = true
            if (away && d < f.length) back = true
        }
        assertTrue(away)
        assertTrue(back)
    }

    @Test
    fun oneGoingOnDownstreamBrushesAFingerRestingNearItsWayThenGoesOn() {
        val p = pond(4)
        p.setToday(100)
        p.restore(List(Place.Pond.room) { "r:$it:100:${60 + it}" }.joinToString(","))
        p.addToPail(FishLook.Vermilion)
        val guest = p.release()!!
        p.run(1f)
        p.feedTill(guest)
        assertEquals(listOf("r:0:100:60"), p.drainWentDown())
        val eldest = p.fish.first { it.seed == 0 && it.where == Where.Leaving }
        assertFalse(eldest.seenOff)
        // (Of so many, it may be anywhere in the water; this one is going by in sight.)
        eldest.x = p.width / 2f
        eldest.y = p.waterFoot / 2f
        val hx = eldest.x + kotlin.math.cos(eldest.heading) * 80f
        val hy = eldest.y + kotlin.math.sin(eldest.heading) * 80f
        p.hold(hx.coerceIn(20f, p.width - 20f), hy.coerceIn(80f, p.waterFoot - 40f))
        repeat(60 * 8) { if (!eldest.seenOff) p.advance(1f / 60f) }
        assertTrue(eldest.seenOff)
        p.holdEnd()
        p.run(BOW_LONGEST + 30f)
        assertTrue(p.kept().split(',').none { it.startsWith("r:0:") })
    }

    @Test
    fun oneComeDownFromAboveMeetsTheUserFirstAtTheNextWelcomeAndThenIsAtHome() {
        val p = pond(2)
        p.setToday(100)
        p.restore((listOf("r:1:100:99:d") + List(5) { "r:${10 + it}:100:60" }).joinToString(","))
        // Kept as come down until met, though new to the water.
        assertTrue(p.meets)
        assertTrue("r:1:100:99:d" in p.kept().split(','))
        p.run(1f)
        p.welcome()
        assertEquals(Doing.Welcome, p.together)
        val down = p.fish.first { it.seed == 1 }
        assertTrue(down in p.inLine)
        // It comes in to the middle of the fan, nearest the pail where the user stands.
        p.run(6f)
        val nearest = p.inLine.minBy { kotlin.math.hypot(it.x - p.pailX, it.y - p.waterFoot) }
        assertEquals(down, nearest)
        p.run(WELCOME_LONGEST + 4f)
        assertFalse(down.cameDown)
        assertFalse(p.meets)
        assertTrue("r:1:100:99" in p.kept().split(','))
    }

    @Test
    fun aFishSwimsInBurstsAndGlidesWithItsTailStillBetweenThem() {
        val p = pond(7)
        p.atHome(1)
        p.run(3f)
        val f = p.fish.first()
        var slowest = Float.MAX_VALUE
        var quickest = 0f
        var glided = false
        var worked = false
        repeat(60 * 40) {
            p.advance(1f / 60f)
            // Only while it is going about: at rest, frightened or basking it is another thing.
            if (f.rest > 0f || f.dart > 0f || f.bask != 0 || f.speed < 1f) return@repeat
            slowest = kotlin.math.min(slowest, f.speed)
            quickest = kotlin.math.max(quickest, f.speed)
            if (!f.beating && f.sweep < 0.4f) glided = true
            if (f.beating && f.sweep > 0.55f) worked = true
        }
        // Its speed is not one number held: it beats up to a speed and then coasts down from it.
        assertTrue("$slowest to $quickest", quickest > slowest * 1.3f)
        assertTrue("glided", glided)
        assertTrue("worked", worked)
    }

    @Test
    fun aFrightWhipsItRoundOverAFewStepsAndThenItCoastsDown() {
        val p = pond(11)
        p.atHome(1)
        p.run(3f)
        val f = p.fish.first()
        f.x = 180f
        f.y = 300f
        f.heading = 0f
        f.dart = 0f
        f.speed = f.cruise
        assertEquals(Touched.Water, p.tap(f.x + 24f, f.y))
        // It whips round over a few steps, never in one.
        var step = 0f
        var was = f.heading
        var turned = 0f
        repeat(36) {
            p.advance(1f / 60f)
            var d = f.heading - was
            while (d > Math.PI) d -= (2 * Math.PI).toFloat()
            while (d < -Math.PI) d += (2 * Math.PI).toFloat()
            step = kotlin.math.max(step, kotlin.math.abs(d))
            turned += d
            was = f.heading
        }
        assertTrue("step $step", step < 0.35f)
        assertTrue("turned $turned", kotlin.math.abs(turned) > 2f)
        // Away from the finger, and the tail works for it.
        assertTrue("heading ${f.heading}", kotlin.math.cos(f.heading) < -0.4f)
        val fled = f.speed
        assertTrue("fled $fled", fled > f.cruise * 1.5f)
        // Having fled, it glides to a stop rather than braking: slower, and the tail quiet.
        p.run(1.5f)
        assertTrue("${f.speed} after $fled", f.speed < fled * 0.8f)
    }

    @Test
    fun aLineOfThemFallsInAlongTheWayRoundAndThenKeepsItsRoom() {
        val p = pond(3)
        p.atHome(8)
        p.run(1f)
        p.circleRound()
        val line = p.inLine.toList()
        assertTrue("${line.size}", line.size >= 4)
        fun gaps() = (1 until line.size).map { i -> kotlin.math.hypot(line[i - 1].x - line[i].x, line[i - 1].y - line[i].y) }
        // Scattered over the water, they come in from wherever they were, so the line is long at first.
        p.run(1f)
        val scattered = gaps().max()
        // Once they have fallen in it keeps its room: each a body and its own gap behind the one ahead, no accordion.
        p.run(10f)
        var widest = 0f
        var closest = Float.MAX_VALUE
        var took = 0f
        while (took < 4f) {
            p.advance(1f / 60f)
            took += 1f / 60f
            if (p.together != Doing.Round) break
            for (d in gaps()) {
                widest = kotlin.math.max(widest, d)
                closest = kotlin.math.min(closest, d)
            }
        }
        assertTrue("widest $widest of $scattered", widest < 150f && widest < scattered)
        assertTrue("closest $closest", closest > 20f)
    }

    @Test
    fun oneLetGoIsComeOverToByAFewOfThoseAtHomeAndThenTheyGoAboutAgain() {
        val p = pond(2)
        p.atHome(6)
        p.run(3f)
        assertEquals(Doing.None, p.together)
        for ((i, f) in p.fish.withIndex()) {
            f.x = 120f + (i % 3) * 36f
            f.y = 250f + (i / 3) * 36f
        }
        p.fillPail(1)
        val one = p.carry(p.pailX, p.pailY)!!
        p.carryTo(one, 170f, 290f)
        assertTrue(p.carryEnd(one))
        val came = p.fish.filter { it !== one && it.lookFor > 0f }
        assertTrue("${came.size}", came.isNotEmpty())
        assertTrue("${came.size}", came.size <= 3)
        val was = came.map { kotlin.math.hypot(it.x - one.x, it.y - one.y) }
        // They come over to look at it.
        var near = false
        repeat(60 * 5) {
            p.advance(1f / 60f)
            if (came.withIndex().any { (i, f) -> kotlin.math.hypot(f.x - one.x, f.y - one.y) < was[i] - 20f }) near = true
        }
        assertTrue("came over", near)
        // And then go about again: nothing holds them there.
        p.run(8f)
        assertTrue(p.fish.none { it.lookFor > 0f })
    }
}

