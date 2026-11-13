package org.foyue.lotus.feature.pond

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
    fun thePondHoldsOnlySoManyAndTheEldestGoesOutByTheGate() {
        val p = pond()
        val first = ArrayList<Fish>()
        repeat(PondStage.HOLDS + 4) { i ->
            p.fillPail(1)
            val f = p.release()!!
            if (i < 4) first += f
            p.run(1f)
        }
        assertEquals(PondStage.HOLDS, p.inWater)
        // The four longest there are on their way out, or gone; none of them is kept.
        assertTrue(first.none { it.where == Where.Water })
        p.run(120f)
        assertEquals(PondStage.HOLDS, p.fish.size)
        assertTrue(first.none { it in p.fish })
        assertEquals(PondStage.HOLDS, p.kept().split(',').size)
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
            }
            p.run(0.25f)
            for (f in p.fish) {
                if (f.where != Where.Water) continue
                assertTrue("x ${f.x}", f.x in 0f..p.width)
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
        assertEquals("r:12:100,k:7:125,t:400:85", p.kept())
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
        assertEquals("r:1:100,a:2:90", p.kept())
        p.restore(List(40) { "r:$it:100" }.joinToString(","))
        assertEquals(PondStage.HOLDS, p.inWater)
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
        for (f in p.fish) {
            assertTrue(f.x in 0f..411f)
            assertTrue(f.y in 0f..p.waterFoot)
        }
        assertEquals(4, p.leaves.size)
    }
}
