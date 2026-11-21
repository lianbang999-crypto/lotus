package org.foyue.lotus.feature.pond

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/*
 * The 放生池: a pail of fish at the water's edge, and the water they are let go into. This is all that moves on
 * the page, in plain arithmetic at a fixed step with no clock read, so that it can be tested on the JVM; the
 * page only draws it (`PondCanvas`).
 *
 * The pond holds what swims in it, at most [PondStage.HOLDS]; let one more in and the one that has been there
 * longest goes out by the water gate at the top, to the river. What has been let go is counted only so that the
 * places further off open in turn (`Place.opensAt`); a day's pails and handfuls are the page's to give (`PondDay`).
 *
 * Everything is in dp, the page's own size.
 */

/**
 * What a creature is, which is how it is shaped and how it moves. [length] is nose to tail's root, in dp, at size 1;
 * [fleet] how fast it goes off at a fright, beside a koi's.
 */
enum class Kind(val cruise: Float, val length: Float, val fleet: Float = 1f, val eats: Boolean = true) {
    Koi(17f, 50f),
    Goldfish(11f, 34f, fleet = 0.7f),
    Stream(25f, 42f, fleet = 1.15f),
    Loach(14f, 54f, fleet = 1.15f),
    Turtle(8f, 40f, fleet = 0.45f),
    Snail(2.4f, 15f, fleet = 0f, eats = false),
    Sea(20f, 46f, fleet = 1.1f),
    SeaTurtle(9f, 62f, fleet = 0.5f);

    /** A turtle of either water, drawn with its shell and legs, not as a fish. */
    val shelled: Boolean get() = this == Turtle || this == SeaTurtle

    /** Drawn as a fish is, round a spine. */
    val finned: Boolean get() = !shelled && this != Snail

    /** Comes up to the surface now and then: a fish to mouth at it, a turtle to breathe; a loach and a snail keep to the bed. */
    val rises: Boolean get() = this != Snail && this != Loach
}

/**
 * The things of the pond that are exchanged once and for good (`/v1/unlock`): three sets of fish. Their ids never
 * change; the service prices each the same. The places are never sold: they open as fish are let go.
 */
object PondGoods {
    const val GOLDFISH = "fish_gold"
    const val KOI = "fish_koi"
    const val STREAM = "fish_stream"
    val FISH = listOf(GOLDFISH, KOI, STREAM)
    val ALL get() = FISH
}

/**
 * How a creature looks, in the mineral colours of the app's other pictures. Saved under [key], which never changes.
 * [set] is the set it comes in, null for those every pond has.
 */
enum class FishLook(val key: String, val kind: Kind = Kind.Koi, val set: String? = null) {
    Vermilion("r"),
    Kohaku("k"),
    Ink("i"),
    Gold("g"),
    Azure("a"),
    White("w"),
    Tricolour("t"),

    // What is let go most often, free with the pond.
    Turtle("tu", Kind.Turtle),
    Snail("sn", Kind.Snail),
    Loach("lo", Kind.Loach),

    // 金魚
    Ryukin("gr", Kind.Goldfish, PondGoods.GOLDFISH),
    Ranchu("go", Kind.Goldfish, PondGoods.GOLDFISH),
    Moor("gb", Kind.Goldfish, PondGoods.GOLDFISH),
    Calico("gc", Kind.Goldfish, PondGoods.GOLDFISH),

    // 錦鯉
    Tancho("kt", Kind.Koi, PondGoods.KOI),
    Showa("ks", Kind.Koi, PondGoods.KOI),
    Platinum("kp", Kind.Koi, PondGoods.KOI),
    Asagi("ka", Kind.Koi, PondGoods.KOI),

    // 溪魚
    Crucian("sc", Kind.Stream, PondGoods.STREAM),
    Bream("sb", Kind.Stream, PondGoods.STREAM),
    Barbel("ss", Kind.Stream, PondGoods.STREAM),
    Minnow("sm", Kind.Stream, PondGoods.STREAM),

    // The sea's, every pond's once the sea is open.
    SeaTurtle("st", Kind.SeaTurtle),
    Grouper("sg", Kind.Sea),
    BlackBream("sk", Kind.Sea),
    RedBream("sr", Kind.Sea);

    /** Of the sea, and let go only there; everything else only into fresh water. */
    val sea: Boolean get() = kind == Kind.Sea || kind == Kind.SeaTurtle

    companion object {
        fun of(key: String): FishLook? = entries.firstOrNull { it.key == key }
    }
}

/**
 * Where the water is. The small pond is every pond's; the others open in turn once [opensAt] creatures have been
 * let go, and are never sold. [flow] is how fast the water itself goes by, to the right, in dp a second. Saved
 * under [key], which never changes.
 */
enum class Place(val key: String, val opensAt: Int, val flow: Float = 0f) {
    Pond("pond", 0),
    Stream("stream", 30, flow = 9f),
    Lake("lake", 80),
    River("river", 150, flow = 6f),
    Sea("sea", 250),
    Jewel("jewel", 400);

    fun open(released: Int): Boolean = released >= opensAt

    /**
     * Whether a creature of [look] is let go here: the sea's only into the sea, and a goldfish, bred by people and
     * lost in the wild, only into a pond. Nothing into the 七寶池: that land has no 三惡趣, and its birds are 阿彌陀佛's
     * own making (阿彌陀經), so no creature is let go there (the user, 11-13); its pail stands empty on the steps.
     */
    fun holds(look: FishLook): Boolean = when (this) {
        Sea -> look.sea
        Pond -> !look.sea
        Jewel -> false
        else -> !look.sea && look.kind != Kind.Goldfish
    }

    /** Whether creatures are let go and kept here: everywhere but the 七寶池. */
    val keepsCreatures: Boolean get() = this != Jewel

    companion object {
        fun of(key: String?): Place = entries.firstOrNull { it.key == key } ?: Pond

        /** The next place still to open, if any, after [released] let go. */
        fun next(released: Int): Place? = entries.firstOrNull { !it.open(released) }
    }
}

/** The time of year, from the month alone. */
enum class Season {
    Spring, Summer, Autumn, Winter;

    companion object {
        fun of(month: Int): Season = when (month) {
            3, 4, 5 -> Spring
            6, 7, 8 -> Summer
            9, 10, 11 -> Autumn
            else -> Winter
        }
    }
}

/** A pinch of food on the water, there until eaten or soaked away. */
class Pellet(var x: Float, var y: Float, var age: Float) {
    val shown: Boolean get() = age >= 0f
}

/** What floats by and rests on the water: a petal falling at dawn or in spring, a fallen leaf in autumn. */
class Floater(var x: Float, var y: Float, val autumn: Boolean, val seed: Float) {
    var rot = seed * 6f
    var age = 0f

    /** 1 while it is still coming down from above, falling to nothing as it settles. */
    var fall = if (autumn) 0f else 1f
    val fade: Float get() = if (autumn) 1f else (1f - (age - PETAL_STAYS) / PETAL_FADES).coerceIn(0f, 1f)
}

/** Where a fish is. */
enum class Where { Pail, Carried, Air, Water, Leaving }

/**
 * One creature. [born] is the day it was let go (an epoch day on the phone's own calendar), or [UNBORN] while it waits
 * in the pail; from it the stage works out, each time the day is given, how it has grown ([growth]), how much at
 * home it is ([tame]: slow to start away, quick to come to a finger) and how far its colours have deepened ([ripe]).
 * None of it is ever said in words or numbers: it is only how the creature looks and moves.
 */
class Fish(val look: FishLook, val seed: Int, val size: Float, var born: Long = UNBORN) {
    val kind: Kind get() = look.kind

    /** From [YOUNG] when let go to 1 grown, over its first month. */
    var growth = YOUNG
        internal set

    /** 0 new to the water, 1 at home in it. */
    var tame = 0f
        internal set

    /** 0 as it came, 1 its colours deepened (a turtle's shell greening) over its first months. */
    var ripe = 0f
        internal set

    /** How deep it swims, 0 at the surface to 1 near the bed, and where it is heading in that. */
    var depth = 0.35f
        internal set
    internal var deepTo = 0.35f

    /** A moment of lingering after it meets the water: a turtle looks back at the pail before it goes. */
    internal var linger = 0f

    /** A pond turtle and the stone: 0 swimming, 1 making for the stone, 2 out on it in the sun. */
    var bask = 0
        internal set

    /** Where a snail last left a mark on the bed. */
    internal var markX = Float.NaN
    internal var markY = Float.NaN

    var where = Where.Pail
    var x = 0f
    var y = 0f

    /** Which way it faces, in radians: 0 to the right, a quarter turn down the page. */
    var heading = -HALF_PI
    var speed = 0f

    /** How hard it is turning, -1 to 1: the body curves with it. */
    var bend = 0f

    /** Where the tail is in its beat. */
    var phase = 0f

    /** How high over the water, while it is in the air. */
    var lift = 0f

    /** 1, falling to nothing as it goes out by the gate. */
    var fade = 1f

    internal var t = 0f
    internal var fromX = 0f
    internal var fromY = 0f
    internal var toX = 0f
    internal var toY = 0f
    internal var turn = 0f
    internal var think = 0f
    internal var dart = 0f
    internal var cruise = look.kind.cruise
    internal var entered = 0L

    /** Lying still for a while: a turtle resting, a loach on the bed, a snail going nowhere. */
    internal var rest = 0f

    /** A snail drawn into its shell, for a moment after a fright. */
    var tucked = 0f

    /** How long it is, nose to the root of the tail, as grown as it is. */
    val length: Float get() = kind.length * size * growth

    companion object {
        /** Not yet let go. */
        const val UNBORN = Long.MIN_VALUE

        /** How long a creature is when it is let go, beside its grown length. */
        const val YOUNG = 0.74f
    }
}

/** A smooth step from 0 to 1 as [x] goes from 0 to 1. */
internal fun smooth(x: Float): Float {
    val t = x.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/**
 * What [days] in the water have made of a creature: its growth, how at home it is, how far its colours have deepened.
 * Grown in about a month, at home in about three weeks, its colours deepening from the second week over two months.
 */
internal fun matured(days: Float): Triple<Float, Float, Float> = Triple(
    Fish.YOUNG + (1f - Fish.YOUNG) * smooth(days / GROW_DAYS),
    smooth(days / TAME_DAYS),
    smooth((days - 7f) / RIPE_DAYS),
)

internal const val GROW_DAYS = 30f
internal const val TAME_DAYS = 21f
internal const val RIPE_DAYS = 60f

/** A creature kept before the day it was let go was kept (11-14): taken as a month in the water, grown and at home. */
internal const val KEPT_BEFORE_DAYS = 30L

/** A ring on the water. [age] below nothing is one still to come. */
class Ripple(val x: Float, val y: Float, val reach: Float, var age: Float) {
    val shown: Boolean get() = age >= 0f
    val progress: Float get() = (age / RIPPLE_SECONDS).coerceIn(0f, 1f)
}

/**
 * A lotus leaf lying on the water; fish pass under it. [bloom] is the flower standing by it: -1 none, 0 the pond's
 * pink, 1 to 4 the 阿彌陀經's 青 黃 赤 白.
 */
class Leaf(val x: Float, val y: Float, val rx: Float, val ry: Float, val turned: Float, val seed: Float, val bloom: Int = -1) {
    /** How far it is tipped by a touch, coming back to rest by itself. */
    var rock = 0f
    internal var rockSpeed = 0f

    /** Whether a drop of water lies in its cup, and where from its middle: a touch on the leaf or the phone's lean rolls it. */
    var hasDrop = false
        internal set
    var dropX = 0f
        internal set
    var dropY = 0f
        internal set
    internal var dropVx = 0f
    internal var dropVy = 0f

    fun holds(px: Float, py: Float): Boolean {
        val dx = (px - x) / rx
        val dy = (py - y) / ry
        return dx * dx + dy * dy <= 1f
    }
}

/**
 * A clump of reeds standing in the shallows at the water's edge, its foot at ([x], [y]): it sways a little of itself,
 * and rustles when touched. [lean] is the way it leans, -1 left to 1 right; [size] how tall it stands.
 */
class Reed(val x: Float, val y: Float, val seed: Int, val size: Float, val lean: Float) {
    /** How far it is shaken by a touch, coming back to rest by itself. */
    var rock = 0f
    internal var rockSpeed = 0f

    fun holds(px: Float, py: Float): Boolean = abs(px - x) <= REED_REACH * size && py in y - REED_TALL * size..y + 8f
}

/**
 * A dragonfly of a summer's day (小荷才露尖尖角，早有蜻蜓立上頭): it rests on a reed's tip, darts out over the water,
 * hovers, darts again, and comes back to a reed; a touch on its reed sends it off. [perch] is its reed, or -1 aloft.
 */
class Dragonfly(var x: Float, var y: Float) {
    var perch = -1
        internal set

    /** Which way its head points, in radians. */
    var heading = 0f
        internal set
    internal var tx = x
    internal var ty = y
    internal var landing = -1
    internal var hover = 0f
    internal var aloft = 0f
    internal var stay = 0f
    internal var rest = 0f
}

/** A firefly of a summer night by the reeds, its light coming and going. */
class Firefly(var x: Float, var y: Float, val seed: Float) {
    internal var vx = 0f
    internal var vy = 0f

    /** Where it keeps near: a reed's foot. */
    internal var homeX = x
    internal var homeY = y
}

/** Where a tap cracked the thin ice of a winter's morning; it stays until the ice is gone. */
class Crack(val x: Float, val y: Float, val seed: Int) {
    /** 0 as it cracks, growing to 1 a moment after. */
    var age = 0f
        internal set
}

/**
 * A flat stone standing out of the water near the far side, warm in the sun, where a pond turtle climbs out to bask.
 * Everything that swims goes round it.
 */
class Stone(val x: Float, val y: Float, val rx: Float, val ry: Float) {
    fun holds(px: Float, py: Float, pad: Float = 0f): Boolean {
        val dx = (px - x) / (rx + pad)
        val dy = (py - y) / (ry + pad)
        return dx * dx + dy * dy <= 1f
    }
}

/** Where the stone stands in [place], if it has one: by a pond, a lake or a great river, clear of its far bank. */
internal fun stoneOf(place: Place, w: Float, foot: Float): Stone? = when (place) {
    // Below the page's bar, so that it never stands in the bar's row as a third round thing beside back and the sound.
    Place.Pond -> Stone(w * 0.38f, (foot * 0.11f).coerceAtLeast(STONE_BELOW_BAR).coerceAtMost(foot * 0.3f), 27f, 19f)
    Place.Lake -> Stone(w * 0.55f, foot * 0.22f, 28f, 20f)
    Place.River -> Stone(w * 0.3f, foot * 0.25f, 30f, 21f)
    else -> null
}

/** How far down the page a stone lies at least: clear of the bar (back and the sound) at the top. */
private const val STONE_BELOW_BAR = 156f

/** What the frog is doing: sitting on its leaf, in the air, under the water, or climbing back onto a leaf. */
enum class FrogDoing { Sitting, Leaping, Under, Climbing }

/**
 * A frog of a pond or a lake, from spring to autumn, sitting on a lotus leaf. Touched, or the water rung near it, it
 * leaps off into the water with a plop and is gone a while, then climbs back onto a leaf, perhaps another.
 */
class Frog(var x: Float, var y: Float) {
    var doing = FrogDoing.Sitting
        internal set
    var leaf = -1
        internal set

    /** Which way it faces, in radians. */
    var heading = 0f
        internal set

    /** How high over the water, while it leaps; and 0 to 1 as it comes up onto a leaf. */
    var lift = 0f
        internal set
    var shown = 1f
        internal set
    internal var t = 0f
    internal var fromX = 0f
    internal var fromY = 0f
    internal var toX = 0f
    internal var toY = 0f
    internal var wait = 0f
    internal var turnTo = 0f
}

/** A mark a snail leaves on the bed as it creeps, fading after a while. */
class Mark(val x: Float, val y: Float) {
    var age = 0f
        internal set
}

/** What a tap met. */
enum class Touched { Pail, Jar, Frog, Stone, Leaf, Reed, Ice, Water, Bank }

class PondStage(private val random: Random = Random.Default) {
    var width = 360f
        private set
    var height = 720f
        private set

    /** The earth at the foot of the page, where the pail stands. */
    var bank = BANK
        private set

    val fish = ArrayList<Fish>()
    val ripples = ArrayList<Ripple>()
    val pellets = ArrayList<Pellet>()
    val floaters = ArrayList<Floater>()
    var leaves: List<Leaf> = emptyList()
        private set

    /** The reeds at the water's edge, at either side of the shore: by a pond, a lake, a stream or a river, never by the sea or the 七寶池. */
    var reeds: List<Reed> = emptyList()
        private set

    /** The dragonfly of summer days by the reeds, or none. */
    var dragonfly: Dragonfly? = null
        private set
    private val flyRandom = Random(11)

    /** Where the water is; the page is laid out again when it changes. */
    var place = Place.Pond
        private set
    var season = Season.Summer
        private set

    /** Night and dawn, from the hour the page was given: fish go slower at night, and petals fall at dawn. */
    var night = false
        private set
    var dawn = false
        private set

    /** A shower passing over, 0 none to 1 at its heaviest: now and then, never in winter or in the 七寶池. */
    var rain = 0f
        private set
    private var rainTo = 0f
    private var nextWeather = 25f + random.nextFloat() * 60f
    private var drops = 0f

    /** The fireflies of a summer night by the reeds, or none. */
    var fireflies: List<Firefly> = emptyList()
        private set

    /** Thin ice at the edges of a pond or lake on a winter's morning, 1 at first light, melting as the sun gets up. */
    var ice = 0f
        private set
    val cracks = ArrayList<Crack>()
    private var sceneHour = -1

    /** The stone a turtle basks on, where the water has one. */
    var stone: Stone? = null
        private set

    /** The frog on a lotus leaf, where there is one. */
    var frog: Frog? = null
        private set

    /** What snails have left on the bed, fading. */
    val marks = ArrayList<Mark>()

    /** Late in the day, for the evening's colour on the water. */
    var dusk = false
        private set

    /** Fish nibbling at a finger resting on the water, since last asked: each a small touch under it. */
    private var nibbles = 0
    fun drainNibbles(): Int = nibbles.also { nibbles = 0 }

    /** How long the finger has rested on the water. */
    private var holdFor = 0f

    /** How the phone leans now, as a pull on the water, smoothed: the way it runs downhill. */
    var tiltX = 0f
        private set
    var tiltY = 0f
        private set
    private val tiltPull: Float get() = hypot(tiltX, tiltY) / TILT_FULL
    private var shaken = 0f

    /**
     * The phone's lean and movement, from the accelerometer as a change from how it is usually held (downhill to the
     * right and down the page, in m/s²): the water leans, what swims turns with it, what floats drifts; a shake rings it.
     */
    fun feel(downhillX: Float, downhillY: Float, dt: Float) {
        if (still) return
        val k = min(1f, dt * 5f)
        tiltX += (downhillX - tiltX) * k
        tiltY += (downhillY - tiltY) * k
        if (shaken > 0f) shaken -= dt
        if (hypot(downhillX, downhillY) > SHAKE && shaken <= 0f) {
            shaken = SHAKE_REST
            repeat(3) { ring(MARGIN + random.nextFloat() * (width - 2 * MARGIN), TOP + random.nextFloat() * (waterFoot - TOP - FOOT_MARGIN), 30f) }
            startle(width / 2f, waterFoot / 2f, max(width, waterFoot), 0.5f)
        }
    }

    /** Creatures let go that this pond keeps, since last asked: they count toward the places further off. */
    private var released = 0

    /** Today, an epoch day on the phone's calendar: what each creature's days in the water are counted to. */
    var today = 0L
        private set

    /** Today as the page opens (or as midnight passes on it): every creature as its days have made it. */
    fun setToday(day: Long) {
        today = day
        for (f in fish) mature(f)
    }

    private fun mature(f: Fish) {
        val days = if (f.born == Fish.UNBORN) 0f else (today - f.born).coerceAtLeast(0L).toFloat()
        val (growth, tame, ripe) = matured(days)
        f.growth = growth
        f.tame = tame
        f.ripe = ripe
    }

    /**
     * The sets of fish this phone has, whose looks come in its pails mixed with the rest. No set is sold any more
     * (each creature is bought on its own, 11-13); this is what was had or given while they were, which a pail still
     * brings. A set's look is otherwise only met where it is bought, one at a time, at the market.
     */
    var owned: Set<String> = emptySet()
        private set

    /** Whether today's pails are all used; an empty pail then is turned over on the bank to rest (`pailLean`). */
    var daysPailsUsed = false

    /** 0 standing, 1 at rest: it is turned over in half a second once it is empty with today's pails used. */
    private var pailRest = 0f
    private val pailResting: Boolean get() = daysPailsUsed && inPail == 0 && place.keepsCreatures
    val pailLean: Float get() = if (still) (if (pailResting) 1f else 0f) else pailRest

    /** The jar rocking a moment, 1 falling to nothing: a hint that it can be touched. */
    var jarNudge = 0f
        private set

    fun nudgeJar() {
        if (!still) jarNudge = 1f
    }

    /** The signpost rocking a moment on its foot, 1 falling to nothing: on the first opening of all, that it can be touched. */
    var signNudge = 0f
        private set

    fun nudgeSign() {
        if (!still) signNudge = 1f
    }

    /**
     * The market's board swinging a moment on its nail, 1 falling to nothing: once, as today's given pails are done,
     * so that the way to more is seen in the picture. It asks nothing and is not repeated.
     */
    var awningNudge = 0f
        private set

    fun nudgeAwning() {
        if (!still) awningNudge = 1f
    }

    /** The pail nodding a moment, 1 falling to nothing: once, after the first pail of all is let go, that it can be held. */
    var pailNudge = 0f
        private set

    fun nudgePail() {
        if (!still) pailNudge = 1f
    }

    /** Seconds gone by on the stage, for what only sways. */
    var time = 0f
        private set

    /** Where the water ends and the bank begins. */
    val waterFoot: Float get() = height - bank
    val pailX: Float get() = width / 2f
    val pailY: Float get() = waterFoot + PAIL_DROP

    /** The jar of food on the bank, to the left of the pail. */
    val jarX: Float get() = width * 0.17f
    val jarY: Float get() = waterFoot + PAIL_DROP + 6f

    /** The signpost on the bank, to the right of the pail, its foot here: a tap opens the map of places. */
    val signX: Float get() = width * 0.84f
    val signY: Float get() = waterFoot + PAIL_DROP + 18f

    /** Fish still waiting in the pail. */
    val inPail: Int get() = fish.count { it.where == Where.Pail }

    /** Fish that live in the water now (one on its way out by the gate no longer does). */
    val inWater: Int get() = fish.count { it.where == Where.Water }

    private var still = false
    private var left = 0f
    private var entered = 0L
    private var splashes = 0
    private var changed = false
    private var holding = false
    private var holdX = 0f
    private var holdY = 0f
    private var holdBeat = 0f
    private var nextPetal = 4f
    private var nextRise = RISE_EVERY * 0.5f

    /** The page's size. Leaves lie where they always lie on a page of that size, and nothing is left outside it. */
    fun resize(width: Float, height: Float, bank: Float = BANK) {
        if (width <= 0f || height <= 0f) return
        if (width == this.width && height == this.height && bank == this.bank && leaves.isNotEmpty()) return
        // Fish put in before the page's size was known keep their place in the water, in proportion.
        val wide = width / this.width
        val deep = (height - bank) / waterFoot
        for (f in fish) if (f.where == Where.Water) {
            f.x *= wide
            f.y *= deep
        }
        this.width = width
        this.height = height
        this.bank = bank
        layOut()
        for (f in fish) if (f.where == Where.Water) keepInside(f)
    }

    /** Where the water is, and the time of year and day: the leaves and what floats are laid out again. */
    fun setScene(place: Place, month: Int, hour: Int) {
        val season = Season.of(month)
        val wasNight = night
        night = hour >= 19 || hour < 5
        dawn = hour in 5..6
        dusk = hour in 17..18
        if (hour != sceneHour || place != this.place || season != this.season) {
            sceneHour = hour
            ice = iceAt(place, season, hour)
            if (ice == 0f) cracks.clear()
        }
        // Night and day bring their own (the dragonfly by day, fireflies by night), so a change of either lays out again.
        if (place == this.place && season == this.season && night == wasNight && leaves.isNotEmpty()) return
        val moved = place != this.place
        this.place = place
        this.season = season
        layOut()
        // What waits in the pail is of the water it is to go into; as many as there were.
        if (moved && inPail > 0 && fish.any { it.where == Where.Pail && !place.holds(it.look) }) fillPail(inPail)
        for (f in fish) if (f.where == Where.Water) keepInside(f)
    }

    /** The sets of fish this phone has or was given, whose looks its pails bring along with the pond's own. */
    fun setGoods(owned: Set<String>) {
        if (owned != this.owned) changed = true
        this.owned = owned
    }

    private fun layOut() {
        val w = width
        val foot = waterFoot
        // Flowers by the season: more in summer, none in winter.
        val first = if (season == Season.Winter) -1 else 0
        val more = season == Season.Summer
        leaves = when (place) {
            Place.Pond -> listOf(
                Leaf(w * 0.17f, foot * 0.27f, 46f, 40f, 0.5f, 1f, first),
                Leaf(w * 0.85f, foot * 0.4f, 38f, 33f, 2.5f, 2f, if (more) 0 else -1),
                Leaf(w * 0.2f, foot * 0.66f, 34f, 29f, 4.1f, 3f),
                Leaf(w * 0.8f, foot * 0.79f, 42f, 36f, 5.4f, 4f),
            )
            Place.Lake -> listOf(
                Leaf(w * 0.12f, foot * 0.32f, 30f, 26f, 0.5f, 1f, first),
                Leaf(w * 0.26f, foot * 0.38f, 24f, 21f, 3.2f, 2f),
                Leaf(w * 0.09f, foot * 0.46f, 22f, 19f, 1.6f, 3f),
                Leaf(w * 0.88f, foot * 0.6f, 32f, 27f, 5.1f, 4f, if (more) 0 else -1),
                Leaf(w * 0.75f, foot * 0.67f, 24f, 20f, 2.2f, 5f),
                Leaf(w * 0.9f, foot * 0.74f, 20f, 17f, 4.4f, 6f),
            )
            Place.Jewel -> listOf(
                // The 阿彌陀經's lotuses, 青 黃 赤 白, as large as cartwheels; in every season, as there are no seasons there.
                Leaf(w * 0.2f, foot * 0.28f, 50f, 43f, 0.5f, 1f, 1),
                Leaf(w * 0.82f, foot * 0.42f, 46f, 40f, 2.5f, 2f, 2),
                Leaf(w * 0.22f, foot * 0.67f, 44f, 38f, 4.1f, 3f, 3),
                Leaf(w * 0.8f, foot * 0.8f, 48f, 41f, 5.4f, 4f, 4),
            )
            Place.Stream, Place.River, Place.Sea -> emptyList()
        }
        // A drop of water in the cup of every other leaf.
        leaves.forEachIndexed { i, l ->
            l.hasDrop = i % 2 == 0
            l.dropX = l.rx * 0.12f * (if (i % 4 == 0) 1f else -1f)
            l.dropY = -l.ry * 0.1f
        }
        stone = stoneOf(place, w, foot)
        marks.clear()
        // Where the water meets the shore, at both ends, standing in the shallows; low and short-bladed by a stream.
        reeds = when (place) {
            Place.Sea, Place.Jewel -> emptyList()
            Place.Stream -> listOf(Reed(w * 0.07f, foot + 3f, 1, 0.62f, 1f), Reed(w * 0.93f, foot + 2f, 2, 0.58f, -1f))
            else -> listOf(Reed(w * 0.065f, foot + 4f, 1, 1f, 1f), Reed(w * 0.94f, foot + 3f, 2, 0.86f, -1f))
        }
        // From spring to autumn a frog sits on a leaf with no flower and no drop on it.
        val frogLeaf = when (place) {
            Place.Pond -> 3
            Place.Lake -> 1
            else -> -1
        }
        frog = if (season != Season.Winter && frogLeaf in leaves.indices) Frog(0f, 0f).also { sitOn(it, frogLeaf) } else null
        // By day in summer a dragonfly rests on the first reed.
        dragonfly = if (season == Season.Summer && !night && reeds.isNotEmpty()) {
            Dragonfly(reedTipX(0), reedTipY(0)).also { settle(it, 0) }
        } else {
            null
        }
        // On a summer night, fireflies among the reeds and over the near water.
        fireflies = if (season == Season.Summer && night && reeds.isNotEmpty()) {
            List(FIREFLIES) { i ->
                val r = reeds[i % reeds.size]
                val x = r.x + (r.lean * 30f) + (flyRandom.nextFloat() - 0.5f) * 70f
                val y = r.y - 20f - flyRandom.nextFloat() * 90f
                // Each keeps to its own place by the reeds, some out over the near water.
                Firefly(x, y, flyRandom.nextFloat()).also {
                    it.homeX = r.x + r.lean * (20f + flyRandom.nextFloat() * 90f)
                    it.homeY = r.y - 25f - flyRandom.nextFloat() * 110f
                }
            }
        } else {
            emptyList()
        }
        floaters.clear()
        if (season == Season.Autumn && place != Place.Jewel && place != Place.Sea) {
            repeat(3) { i -> floaters += Floater(w * (0.25f + 0.25f * i), foot * (0.2f + 0.27f * i), autumn = true, seed = i + 1f) }
        }
    }

    /** Where a dragonfly rests on reed [i], at rest (the drawing turns it with the reed's sway). */
    fun reedTipX(i: Int): Float = reeds[i].let { it.x + it.lean * REED_TIP_OUT * it.size }
    fun reedTipY(i: Int): Float = reeds[i].let { it.y - REED_TALL * it.size * REED_TIP_UP }

    private fun settle(d: Dragonfly, i: Int) {
        d.perch = i
        d.landing = -1
        d.rest = DRAGONFLY_REST * (0.6f + flyRandom.nextFloat())
        // Resting, it faces out over the water.
        d.heading = if (reeds[i].x < width / 2f) -0.12f else PI.toFloat() + 0.12f
    }

    private fun takeOff(d: Dragonfly) {
        d.perch = -1
        d.aloft = 0f
        d.stay = 5f + flyRandom.nextFloat() * 8f
        d.hover = 0f
        aim(d)
    }

    /** The frog sitting on leaf [i], a little off its middle, facing out over the water. */
    private fun sitOn(f: Frog, i: Int) {
        val l = leaves[i]
        f.leaf = i
        f.doing = FrogDoing.Sitting
        f.x = l.x - l.rx * 0.12f
        f.y = l.y + l.ry * 0.12f
        f.heading = atan2(waterFoot * 0.5f - f.y, width / 2f - f.x) + (flyRandom.nextFloat() - 0.5f) * 0.8f
        f.turnTo = f.heading
        f.wait = FROG_SHIFTS * (0.6f + flyRandom.nextFloat() * 0.8f)
        f.lift = 0f
        f.shown = 1f
    }

    /** Off its leaf and into the water, away from ([fromX], [fromY]). */
    private fun leap(f: Frog, fromX: Float, fromY: Float) {
        if (f.doing != FrogDoing.Sitting && f.doing != FrogDoing.Climbing) return
        // Under "remove animations" it is simply on another leaf.
        if (still) {
            val others = leaves.indices.filter { it != f.leaf && !leaves[it].hasDrop }.ifEmpty { leaves.indices.toList() }
            sitOn(f, others[flyRandom.nextInt(others.size)])
            return
        }
        val away = if (hypot(f.x - fromX, f.y - fromY) < 1f) f.heading else atan2(f.y - fromY, f.x - fromX)
        val a = away + (flyRandom.nextFloat() - 0.5f) * 0.7f
        val reach = 70f + flyRandom.nextFloat() * 40f
        f.fromX = f.x
        f.fromY = f.y
        f.toX = (f.x + cos(a) * reach).coerceIn(MARGIN, width - MARGIN)
        f.toY = (f.y + sin(a) * reach).coerceIn(TOP, waterFoot - FOOT_MARGIN)
        f.heading = atan2(f.toY - f.y, f.toX - f.x)
        f.doing = FrogDoing.Leaping
        f.leaf = -1
        f.t = 0f
        f.shown = 1f
    }

    private fun hop(f: Frog, h: Float) {
        when (f.doing) {
            FrogDoing.Sitting -> {
                // Now and then it shifts round a little where it sits.
                f.wait -= h
                if (f.wait <= 0f) {
                    f.wait = FROG_SHIFTS * (0.6f + flyRandom.nextFloat() * 0.8f)
                    f.turnTo = f.heading + (flyRandom.nextFloat() - 0.5f) * 0.9f
                }
                f.heading += angleTo(f.heading, f.turnTo) * min(1f, 3f * h)
            }
            FrogDoing.Leaping -> {
                f.t += h / FROG_LEAP
                val t = min(f.t, 1f)
                f.x = f.fromX + (f.toX - f.fromX) * t
                f.y = f.fromY + (f.toY - f.fromY) * t
                f.lift = 4f * FROG_HIGH * t * (1f - t)
                if (f.t >= 1f) {
                    f.doing = FrogDoing.Under
                    f.lift = 0f
                    f.shown = 0f
                    f.wait = FROG_UNDER * (0.6f + flyRandom.nextFloat() * 0.8f)
                    ring(f.x, f.y, 40f)
                    if (!still) ripples += Ripple(f.x, f.y, 24f, -0.15f)
                    splashes++
                    startle(f.x, f.y, FRIGHT_REACH * 0.5f, 0.5f)
                }
            }
            FrogDoing.Under -> {
                f.wait -= h
                if (f.wait <= 0f && leaves.isNotEmpty()) {
                    // Up at the edge of a leaf with no drop on it, and onto it.
                    val choices = leaves.indices.filter { !leaves[it].hasDrop }.ifEmpty { leaves.indices.toList() }
                    val i = choices[flyRandom.nextInt(choices.size)]
                    val l = leaves[i]
                    val a = atan2(waterFoot * 0.5f - l.y, width / 2f - l.x)
                    f.fromX = l.x + cos(a) * l.rx * 1.1f
                    f.fromY = l.y + sin(a) * l.ry * 1.1f
                    f.leaf = i
                    f.doing = FrogDoing.Climbing
                    f.t = 0f
                    f.x = f.fromX
                    f.y = f.fromY
                    f.heading = a + PI.toFloat()
                    ring(f.fromX, f.fromY, 18f)
                }
            }
            FrogDoing.Climbing -> {
                f.t += h / FROG_CLIMB
                val l = leaves.getOrNull(f.leaf) ?: return
                val t = min(f.t, 1f)
                f.x = f.fromX + (l.x - l.rx * 0.12f - f.fromX) * t
                f.y = f.fromY + (l.y + l.ry * 0.12f - f.fromY) * t
                f.shown = t
                if (f.t >= 1f) sitOn(f, f.leaf)
            }
        }
    }

    /** Where it darts next: somewhere near over the water, or, once it has flown a while, back to a reed. */
    private fun aim(d: Dragonfly) {
        // A finger resting on the water a while: it comes and hovers over it, as one hovers over a still hand.
        if (holding && holdFor > DRAGONFLY_COMES) {
            d.tx = (holdX + 18f).coerceIn(width * 0.08f, width * 0.92f)
            d.ty = (holdY - 34f).coerceIn(TOP, waterFoot - 10f)
            d.landing = -1
            d.aloft = 0f
            return
        }
        if (d.aloft >= d.stay && reeds.isNotEmpty()) {
            val i = flyRandom.nextInt(reeds.size)
            d.tx = reedTipX(i)
            d.ty = reedTipY(i)
            d.landing = i
            return
        }
        val a = flyRandom.nextFloat() * TAU
        val reach = 60f + flyRandom.nextFloat() * 90f
        d.tx = (d.x + cos(a) * reach).coerceIn(width * 0.12f, width * 0.88f)
        d.ty = (d.y + sin(a) * reach).coerceIn(waterFoot * 0.12f, waterFoot * 0.8f)
    }

    private fun fly(d: Dragonfly, h: Float) {
        if (d.perch >= 0) {
            d.rest -= h
            if (d.rest <= 0f || (holding && holdFor > DRAGONFLY_COMES)) takeOff(d)
            return
        }
        d.aloft += h
        if (d.hover > 0f) {
            d.hover -= h
            if (d.hover <= 0f) aim(d)
            return
        }
        val dx = d.tx - d.x
        val dy = d.ty - d.y
        val far = sqrt(dx * dx + dy * dy)
        val go = DRAGONFLY_SPEED * h
        if (far <= go) {
            d.x = d.tx
            d.y = d.ty
            if (d.landing >= 0) settle(d, d.landing) else d.hover = if (holding && holdFor > DRAGONFLY_COMES) 1.5f + flyRandom.nextFloat() * 2f else 0.3f + flyRandom.nextFloat() * 1.1f
        } else {
            d.x += dx / far * go
            d.y += dy / far * go
            d.heading = atan2(dy, dx)
        }
    }

    /** Under "remove animations" nothing swims or flies: a fish let go is simply in the water. */
    fun holdStill(on: Boolean) {
        still = on
        if (on) {
            ripples.clear()
            pellets.clear()
            floaters.removeAll { !it.autumn }
            for (f in fish.toList()) {
                when (f.where) {
                    Where.Air -> land(f, f.toX, f.toY)
                    Where.Leaving -> fish.remove(f)
                    else -> Unit
                }
            }
        }
    }

    /**
     * A pail of [n], each its own colour and size: the pond's own fish, now and then a turtle, a snail or a loach,
     * and the sets this phone has. What was in it before is gone.
     */
    fun fillPail(n: Int = PAIL_HOLDS) {
        fish.removeAll { it.where == Where.Pail }
        val pool = pool()
        // Water that keeps no creature (the 七寶池) fills no pail.
        if (!place.keepsCreatures || pool.isEmpty()) return
        repeat(n) { fish += newFish(pool[random.nextInt(pool.size)]) }
    }

    /**
     * One creature of [look], chosen and bought at the market, into the pail if it has room and this water holds it:
     * whether it went in. Its size is its own, as any pail's are.
     */
    fun addToPail(look: FishLook): Boolean {
        if (inPail >= PAIL_HOLDS || !place.holds(look)) return false
        fish += newFish(look)
        return true
    }

    /** The pail emptied, as when a pail given only to try a set is taken back. */
    fun emptyPail() {
        fish.removeAll { it.where == Where.Pail }
    }

    /** What a pail is filled from here, each look as often as it comes. */
    private fun pool(): List<FishLook> {
        return buildList {
            for (look in FishLook.entries) {
                if (!place.holds(look)) continue
                val weight = when {
                    look.set != null -> if (look.set in owned) 3 else 0
                    look.kind == Kind.Koi || look.kind == Kind.Sea -> 3
                    look.kind == Kind.SeaTurtle -> 1
                    else -> 2
                }
                repeat(weight) { add(look) }
            }
        }
    }

    private fun newFish(look: FishLook): Fish {
        val size = if (look.kind == Kind.Koi) 0.8f + random.nextFloat() * 0.45f else 0.85f + random.nextFloat() * 0.3f
        return Fish(look, random.nextInt(1000), size)
    }

    /** What waits in the pail, to be kept so that closing the page neither empties it nor fills it again. */
    fun pailKept(): String = fish.filter { it.where == Where.Pail }.joinToString(",") { "${it.look.key}:${it.seed}:${kotlin.math.round(it.size * 100).toInt()}" }

    /**
     * The pail as [pailKept] wrote it. One that is not of this water, or not this phone's, is another of the pail's
     * usual kind in its place, so a pail is never more or less than it was. How many are in it.
     */
    fun restorePail(saved: String): Int {
        fish.removeAll { it.where == Where.Pail }
        if (saved.isBlank() || !place.keepsCreatures) return 0
        val pool = pool()
        if (pool.isEmpty()) return 0
        for (part in saved.split(',').take(PAIL_HOLDS)) {
            val bits = part.split(':')
            val look = FishLook.of(bits.getOrNull(0) ?: "")?.takeIf { place.holds(it) }
            val seed = bits.getOrNull(1)?.toIntOrNull()
            val size = bits.getOrNull(2)?.toIntOrNull()?.takeIf { it in 50..160 }
            fish += if (look != null && seed != null && size != null) Fish(look, seed, size / 100f) else newFish(pool[random.nextInt(pool.size)])
        }
        return inPail
    }

    /** The fish the pond was keeping, as [kept] wrote them; anything unreadable is left out. */
    fun restore(saved: String) {
        fish.removeAll { it.where != Where.Pail }
        for (part in saved.split(',')) {
            if (inWater >= HOLDS) break
            val bits = part.split(':')
            if (bits.size !in 3..4) continue
            val look = FishLook.of(bits[0])?.takeIf { place.holds(it) } ?: continue
            val seed = bits[1].toIntOrNull() ?: continue
            val size = bits[2].toIntOrNull()?.takeIf { it in 50..160 } ?: continue
            // Kept before the day was kept with it: a month in the water.
            val born = bits.getOrNull(3)?.toLongOrNull() ?: (today - KEPT_BEFORE_DAYS)
            val f = Fish(look, seed, size / 100f, born)
            mature(f)
            f.where = Where.Water
            f.depth = 0.2f + chance(seed, 7) * 0.6f
            f.deepTo = f.depth
            f.x = MARGIN + random.nextFloat() * max(1f, width - 2 * MARGIN)
            f.y = TOP + random.nextFloat() * max(1f, waterFoot - FOOT_MARGIN - TOP)
            f.heading = random.nextFloat() * TAU
            f.cruise = f.kind.cruise * (0.7f + random.nextFloat() * 0.6f)
            f.speed = f.cruise
            f.phase = random.nextFloat() * TAU
            f.entered = ++entered
            fish += f
        }
        changed = false
    }

    /** The fish living in the water, oldest first, each with the day it was let go; never how many were ever let go. */
    fun kept(): String = fish
        .filter { it.where == Where.Water || it.where == Where.Air }
        .sortedBy { if (it.where == Where.Air) Long.MAX_VALUE else it.entered }
        .joinToString(",") { "${it.look.key}:${it.seed}:${kotlin.math.round(it.size * 100).toInt()}:${if (it.born == Fish.UNBORN) today else it.born}" }

    /** Creatures let go and kept since this was last asked, toward the places further off; one only tried is not. */
    fun drainReleased(): Int = released.also { released = 0 }

    /** Whether the water's fish have changed since this was last asked. */
    fun takeChanged(): Boolean = changed.also { changed = false }

    /** How many fish have met the water since this was last asked, for a sound and a touch under the finger. */
    fun drainSplashes(): Int = splashes.also { splashes = 0 }

    fun onPail(x: Float, y: Float): Boolean = hypot(x - pailX, y - pailY) <= PAIL_RADIUS + 10f

    fun onJar(x: Float, y: Float): Boolean = hypot(x - jarX, y - jarY) <= JAR_RADIUS + 12f

    fun onSign(x: Float, y: Float): Boolean = bank > 0f && abs(x - signX) <= 28f && y in signY - 70f..signY + 8f

    /** The signpost's lower board, which points to the market (the upper and the post go to the map). */
    fun onSignToMarket(x: Float, y: Float): Boolean = onSign(x, y) && y in signY - SIGN_LOWER_TOP..signY - SIGN_LOWER_FOOT

    /** Where on the signpost each board is, for what opens out of it. */
    val mapBoardY: Float get() = signY - 53f
    val marketBoardY: Float get() = signY - 33f

    /** A pinch of food from the jar, thrown a little way out onto the water. */
    fun toss() {
        feed(
            (jarX + 30f + random.nextFloat() * 70f).coerceIn(MARGIN, width - MARGIN),
            waterFoot - 50f - random.nextFloat() * 70f,
        )
    }

    /** A pinch of food let go at ([x], [y]): the fish near come to it. Nothing is counted, and no one is ever hungry. */
    fun feed(x: Float, y: Float) {
        if (y >= waterFoot - 8f) return
        val k = 6 + random.nextInt(3)
        repeat(k) { i ->
            if (pellets.size >= MAX_PELLETS) pellets.removeAt(0)
            val a = random.nextFloat() * TAU
            val r = 4f + random.nextFloat() * 18f
            // One after another, as a pinch falls.
            pellets += Pellet(x + cos(a) * r, y + sin(a) * r, if (still) 0f else -i * 0.05f)
        }
        ring(x, y, 24f)
    }

    /** A tap at ([x], [y]): the pail lets one fish go, a leaf rocks, the water rings and the fish near start away. */
    fun tap(x: Float, y: Float): Touched {
        if (onPail(x, y)) {
            release()
            return Touched.Pail
        }
        if (onJar(x, y)) {
            toss()
            return Touched.Jar
        }
        val reed = reeds.firstOrNull { it.holds(x, y) }
        if (reed != null) {
            reed.rockSpeed += REED_KICK * (if (x < reed.x) 1f else -1f)
            dragonfly?.let { d -> if (d.perch >= 0 && reeds.getOrNull(d.perch) === reed) takeOff(d) }
            if (y < waterFoot) ring(reed.x, reed.y - 6f, 26f)
            return Touched.Reed
        }
        if (y >= waterFoot) return Touched.Bank
        frog?.let { f ->
            if ((f.doing == FrogDoing.Sitting || f.doing == FrogDoing.Climbing) && hypot(x - f.x, y - f.y) < FROG_REACH) {
                leaves.getOrNull(f.leaf)?.let { it.rockSpeed += ROCK_KICK * 0.6f }
                leap(f, x, y)
                return Touched.Frog
            }
        }
        stone?.let { st ->
            if (st.holds(x, y, 6f)) {
                // A turtle out on it slides back into the water.
                fish.firstOrNull { it.bask == 2 }?.let { slideOff(it) }
                ring(x, y, 18f)
                return Touched.Stone
            }
        }
        if (onIce(x, y)) {
            if (cracks.size >= MAX_CRACKS) cracks.removeAt(0)
            cracks += Crack(x, y, random.nextInt(1000))
            startle(x, y, FRIGHT_REACH * 0.6f, 0.4f)
            return Touched.Ice
        }
        val leaf = leaves.lastOrNull { it.holds(x, y) }
        if (leaf != null) {
            leaf.rockSpeed += ROCK_KICK
            // Its drop is thrown the other way from the finger, and rolls back.
            if (leaf.hasDrop) {
                val a = atan2(leaf.y + leaf.dropY - y, leaf.x + leaf.dropX - x)
                leaf.dropVx += cos(a) * DROP_KICK
                leaf.dropVy += sin(a) * DROP_KICK
            }
            // The frog sitting on it leaps off.
            frog?.let { f -> if (f.leaf == leaves.indexOf(leaf) && f.doing == FrogDoing.Sitting) leap(f, x, y) }
            ring(x, y, 34f)
            return Touched.Leaf
        }
        ring(x, y, 46f)
        startle(x, y, FRIGHT_REACH, 1f)
        return Touched.Water
    }

    /** One fish out of the pail, over its rim and into the water just beyond. Null from an empty pail. */
    fun release(): Fish? {
        val f = fish.firstOrNull { it.where == Where.Pail } ?: return null
        val toX = (pailX + (random.nextFloat() * 2f - 1f) * LEAP_SPREAD).coerceIn(MARGIN, width - MARGIN)
        val toY = waterFoot - 44f - random.nextFloat() * 56f
        if (still) {
            land(f, toX, toY)
            return f
        }
        f.where = Where.Air
        f.fromX = pailX
        f.fromY = pailY - PAIL_RADIUS * 0.5f
        f.toX = toX
        f.toY = toY
        f.x = f.fromX
        f.y = f.fromY
        // It stops at the pail's rim a moment, facing the water, before it goes over.
        f.t = -RIM_PAUSE / LEAP_SECONDS
        f.heading = atan2(toY - f.fromY, toX - f.fromX)
        return f
    }

    /** A fish lifted out of the pail to be carried to where the finger lets it go. Null from an empty pail. */
    fun carry(x: Float, y: Float): Fish? {
        val f = fish.firstOrNull { it.where == Where.Pail } ?: return null
        f.where = Where.Carried
        f.x = x
        f.y = y
        f.heading = -HALF_PI
        return f
    }

    fun carryTo(f: Fish, x: Float, y: Float) {
        if (f.where != Where.Carried) return
        val dx = x - f.x
        val dy = y - f.y
        if (hypot(dx, dy) > 1.5f) f.heading = turnToward(f.heading, atan2(dy, dx), 0.35f)
        f.x = x
        f.y = y
    }

    /** The finger lets go: over the water the fish is in it; over the bank it is back in the pail. Whether it went in. */
    fun carryEnd(f: Fish): Boolean {
        if (f.where != Where.Carried) return false
        if (f.y < waterFoot - 12f) {
            land(f, f.x.coerceIn(MARGIN, width - MARGIN), max(f.y, TOP))
            return true
        }
        f.where = Where.Pail
        return false
    }

    /**
     * The creature a finger has landed on in the water, if any: the nearest whose body it is within. Only for saying
     * what kind it is; nothing of it is counted, and a creature on the stone or on its way out is left alone.
     */
    fun fishAt(x: Float, y: Float): Fish? = fish
        .filter { it.where == Where.Water && it.bask != 2 }
        .minByOrNull { hypot(x - it.x, y - it.y) }
        ?.takeIf { hypot(x - it.x, y - it.y) <= max(it.length * 0.6f, TOUCH_REACH) }

    /** A finger resting on the water: the fish come to it, as carp come to a hand. */
    fun hold(x: Float, y: Float) {
        if (y >= waterFoot) return
        if (!holding) {
            holdBeat = 0f
            holdFor = 0f
            ring(x, y, 30f)
        }
        holding = true
        holdX = x
        holdY = y
    }

    fun holdEnd() {
        holding = false
    }

    /** A finger drawn through the water leaves small rings, and the fish it passes close to move off. */
    fun stir(x: Float, y: Float) {
        if (y >= waterFoot) return
        ring(x, y, 22f)
        startle(x, y, FRIGHT_REACH * 0.5f, 0.5f)
    }

    fun advance(seconds: Float) {
        if (still) return
        left += min(seconds, 0.1f)
        while (left >= STEP) {
            step(STEP)
            left -= STEP
        }
    }

    private fun step(h: Float) {
        time += h
        if (jarNudge > 0f) jarNudge = max(0f, jarNudge - h * 0.9f)
        if (signNudge > 0f) signNudge = max(0f, signNudge - h * 0.8f)
        if (awningNudge > 0f) awningNudge = max(0f, awningNudge - h * 0.55f)
        if (pailNudge > 0f) pailNudge = max(0f, pailNudge - h * 0.9f)
        pailRest = if (pailResting) min(1f, pailRest + h * PAIL_REST_RATE) else max(0f, pailRest - h * PAIL_REST_RATE * 2f)
        if (ripples.isNotEmpty()) {
            for (r in ripples) r.age += h
            ripples.removeAll { it.age >= RIPPLE_SECONDS }
        }
        for (l in leaves) {
            if (l.rock == 0f && l.rockSpeed == 0f) continue
            l.rockSpeed += (-ROCK_STIFF * l.rock - ROCK_DAMP * l.rockSpeed) * h
            l.rock += l.rockSpeed * h
            if (abs(l.rock) < 0.001f && abs(l.rockSpeed) < 0.01f) {
                l.rock = 0f
                l.rockSpeed = 0f
            }
        }
        for (r in reeds) {
            if (r.rock == 0f && r.rockSpeed == 0f) continue
            r.rockSpeed += (-REED_STIFF * r.rock - REED_DAMP * r.rockSpeed) * h
            r.rock += r.rockSpeed * h
            if (abs(r.rock) < 0.001f && abs(r.rockSpeed) < 0.01f) {
                r.rock = 0f
                r.rockSpeed = 0f
            }
        }
        rise(h)
        dragonfly?.let { fly(it, h) }
        weather(h)
        for (fl in fireflies) glow(fl, h)
        frog?.let { hop(it, h) }
        for (l in leaves) if (l.hasDrop) roll(l, h)
        if (marks.isNotEmpty()) {
            for (m in marks) m.age += h
            marks.removeAll { it.age >= MARK_SECONDS }
        }
        if (holding) holdFor += h
        if (ice > 0f) {
            ice = max(0f, ice - h / ICE_MELTS)
            for (c in cracks) if (c.age < 1f) c.age = min(1f, c.age + h / CRACK_SECONDS)
            if (ice == 0f) cracks.clear()
        }
        val flow = place.flow + tiltX * TILT_DRIFT * 0.6f
        val sink = tiltY * TILT_DRIFT * 0.6f
        if (pellets.isNotEmpty()) {
            for (p in pellets) {
                p.age += h
                p.x += flow * h
                p.y = (p.y + sink * h).coerceIn(TOP, waterFoot - FOOT_MARGIN * 0.5f)
            }
            pellets.removeAll { it.age >= PELLET_SECONDS || it.x > width + 10f }
        }
        drift(h, flow)
        if (holding) {
            holdBeat += h
            if (holdBeat >= HOLD_RING_EVERY) {
                holdBeat = 0f
                ring(holdX, holdY, 26f)
            }
        }
        var i = 0
        while (i < fish.size) {
            val f = fish[i]
            when (f.where) {
                Where.Pail -> Unit
                Where.Carried -> f.phase += 14f * h
                Where.Air -> fly(f, h)
                Where.Water -> swim(f, h)
                Where.Leaving -> if (leave(f, h)) {
                    fish.removeAt(i)
                    continue
                }
            }
            i++
        }
    }

    /**
     * Now and then one that swims comes up under the surface, and a small ring spreads from its mouth; a turtle puts
     * its head up to breathe. Nothing is asked of anyone: the water is simply alive.
     */
    private fun rise(h: Float) {
        nextRise -= h
        if (nextRise > 0f) return
        val often = when {
            night -> 1.6f
            season == Season.Winter -> 2.2f
            season == Season.Summer -> 0.8f
            else -> 1f
        } * (1f - 0.65f * rain)
        nextRise = RISE_EVERY * (0.6f + random.nextFloat() * 0.9f) * often
        // Only one near enough the top comes up to it.
        val swimming = fish.count { it.where == Where.Water && it.kind.rises && it.rest <= 0f && it.dart <= 0f && it.depth < RISES_FROM }
        if (swimming == 0) return
        var k = random.nextInt(swimming)
        val f = fish.first { it.where == Where.Water && it.kind.rises && it.rest <= 0f && it.dart <= 0f && it.depth < RISES_FROM && k-- == 0 }
        f.deepTo = 0f
        val nose = f.length * (if (f.kind.shelled) 0.62f else 0.5f)
        val x = f.x + cos(f.heading) * nose
        val y = f.y + sin(f.heading) * nose
        ring(x, y, RISE_REACH)
        if (!still) ripples += Ripple(x, y, RISE_REACH * 0.6f, -0.35f)
        risen++
    }

    /**
     * Now and then a shower comes over and goes: its drops ring the water all over, the fish come up to look. It
     * comes softly and goes softly. Never in winter, and never in the 七寶池, where flowers come down instead.
     */
    private fun weather(h: Float) {
        nextWeather -= h
        if (nextWeather <= 0f) {
            if (rainTo > 0f) {
                rainTo = 0f
                nextWeather = 150f + random.nextFloat() * 240f
            } else if (place != Place.Jewel && season != Season.Winter && random.nextFloat() < SHOWER_CHANCE) {
                rainTo = 0.45f + random.nextFloat() * 0.55f
                nextWeather = 25f + random.nextFloat() * 35f
            } else {
                nextWeather = 90f + random.nextFloat() * 180f
            }
        }
        if (place == Place.Jewel || season == Season.Winter) rainTo = 0f
        rain += (rainTo - rain).coerceIn(-h / RAIN_COMES, h / RAIN_COMES)
        if (rain <= 0f) return
        drops += rain * RAIN_DROPS * h
        while (drops >= 1f) {
            drops -= 1f
            if (ripples.size >= MAX_RIPPLES - 6) continue
            ripples += Ripple(MARGIN * 0.5f + random.nextFloat() * (width - MARGIN), random.nextFloat() * (waterFoot - 6f), 6f + random.nextFloat() * 8f, 0f)
        }
    }

    /** A firefly wandering near its reed, slowly. */
    private fun glow(f: Firefly, h: Float) {
        f.vx += ((flyRandom.nextFloat() - 0.5f) * 40f + (f.homeX - f.x) * 0.25f) * h
        f.vy += ((flyRandom.nextFloat() - 0.5f) * 40f + (f.homeY - f.y) * 0.25f) * h
        f.vx *= 1f - min(1f, 0.9f * h)
        f.vy *= 1f - min(1f, 0.9f * h)
        f.x += f.vx * h
        f.y += f.vy * h
    }

    /** Whether ([x], [y]) is on the ice at the water's edges. */
    fun onIce(x: Float, y: Float): Boolean {
        if (ice <= 0f || y >= waterFoot) return false
        return x < iceReach(y, 0) || width - x < iceReach(y, 1) || waterFoot - y < iceReach(x, 2)
    }

    /** How far the ice reaches in from one edge ([side]: left, right, the bank) at [along] that edge. */
    fun iceReach(along: Float, side: Int): Float =
        ICE_REACH * ice * (0.7f + 0.3f * sin(along * 0.045f + side * 2.1f) + 0.12f * sin(along * 0.13f + side))

    /** How many times one has come up to the surface: for tests. */
    internal var risen = 0
        private set

    /** Petals come down now and then at dawn, and in spring; autumn's leaves go round and round. */
    private fun drift(h: Float, flow: Float) {
        // In the 七寶池 they come down at every hour (晝夜六時，雨天曼陀羅華).
        val jewel = place == Place.Jewel
        val petals = jewel || dawn || season == Season.Spring
        if (petals) {
            nextPetal -= h
            if (nextPetal <= 0f) {
                nextPetal = if (dawn || jewel) 5f + random.nextFloat() * 7f else 12f + random.nextFloat() * 12f
                if (floaters.count { !it.autumn } < MAX_PETALS) {
                    floaters += Floater(MARGIN + random.nextFloat() * (width - 2 * MARGIN), TOP + random.nextFloat() * (waterFoot - TOP - 60f), autumn = false, seed = random.nextFloat())
                }
            }
        }
        if (floaters.isEmpty()) return
        for (f in floaters) {
            f.age += h
            if (f.fall > 0f) {
                f.fall = max(0f, f.fall - h / PETAL_FALL)
                f.rot += h * 2f
                if (f.fall == 0f) ring(f.x, f.y, 14f)
                continue
            }
            // Turning slowly where it lies, carried by whatever the water does.
            f.rot += h * 0.08f
            f.x += (flow * 0.6f + sin(time * 0.2f + f.seed * 5f) * 1.5f) * h
            f.y += cos(time * 0.17f + f.seed * 3f) * 1.2f * h
            if (f.x > width + 20f) f.x = -20f
        }
        floaters.removeAll { !it.autumn && it.fade <= 0f }
    }

    private fun fly(f: Fish, h: Float) {
        f.t += h / LEAP_SECONDS
        if (f.t < 0f) {
            // At the rim, its tail moving slowly.
            f.x = f.fromX
            f.y = f.fromY
            f.lift = 0f
            f.phase += 5f * h
            f.bend = sin(f.phase) * 0.25f
            return
        }
        val t = min(f.t, 1f)
        f.x = f.fromX + (f.toX - f.fromX) * t
        f.y = f.fromY + (f.toY - f.fromY) * t
        f.lift = 4f * LEAP_HEIGHT * t * (1f - t)
        f.phase += 18f * h
        f.bend = sin(f.phase) * 0.5f
        if (f.t >= 1f) land(f, f.toX, f.toY)
    }

    private fun land(f: Fish, x: Float, y: Float) {
        f.where = Where.Water
        f.x = x
        f.y = y
        f.lift = 0f
        f.fade = 1f
        f.heading = -HALF_PI + (random.nextFloat() * 2f - 1f) * 0.7f
        f.cruise = f.kind.cruise * (0.7f + random.nextFloat() * 0.6f)
        f.speed = if (still) f.cruise else min(ENTER_SPEED, f.kind.cruise * 7f)
        f.rest = 0f
        f.think = 0.6f
        f.turn = 0f
        f.entered = ++entered
        // Its first day in the water.
        if (f.born == Fish.UNBORN) f.born = today
        mature(f)
        f.depth = 0.1f
        f.deepTo = 0.5f
        // A turtle stops a moment and looks back at the pail before it goes.
        f.linger = if (f.kind.shelled && !still) TURTLE_LOOKS_BACK else 0f
        splashes++
        changed = true
        released++
        if (!still) {
            ring(x, y, 52f)
            ripples += Ripple(x, y, 34f, -0.16f)
        }
        // The pond holds so many; the one longest there goes out to the river.
        while (inWater > HOLDS) {
            val eldest = fish.filter { it.where == Where.Water }.minByOrNull { it.entered } ?: break
            if (still) {
                fish.remove(eldest)
            } else {
                eldest.where = Where.Leaving
                eldest.t = -1f
                eldest.rest = 0f
                eldest.linger = 0f
            }
        }
    }

    private fun swim(f: Fish, h: Float) {
        val kind = f.kind
        // Out on the stone in the sun: it lies still until the sun goes, the rain comes, or it has had enough.
        if (f.bask == 2) {
            f.rest -= h
            f.phase += 0.3f * h
            f.depth = 0f
            f.deepTo = 0f
            if (f.rest <= 0f || night || rain > 0.2f) slideOff(f)
            return
        }
        f.think -= h
        if (f.tucked > 0f) f.tucked = max(0f, f.tucked - h)
        if (f.rest > 0f) f.rest -= h
        if (f.think <= 0f) {
            f.turn = (random.nextFloat() * 2f - 1f) * WANDER
            f.think = 0.8f + random.nextFloat() * 2.2f
            f.cruise = kind.cruise * (0.7f + random.nextFloat() * 0.6f)
            // Some lie still now and then.
            val (chance, longest) = when (kind) {
                Kind.Turtle, Kind.SeaTurtle -> 0.35f to 4f
                Kind.Snail -> 0.5f to 6f
                Kind.Loach -> 0.3f to 3f
                Kind.Goldfish -> 0.1f to 2f
                else -> 0f to 0f
            }
            if (random.nextFloat() < chance) f.rest = longest * (0.5f + random.nextFloat() * 0.5f)
            // A pond turtle in the sun now and then makes for the stone, if no other is on it.
            if (kind == Kind.Turtle && f.bask == 0 && canBask(f) && random.nextFloat() < BASK_CHANCE) f.bask = 1
            // Up and down as it likes: in winter keeping low, where the water is warmest; rain brings them up to look.
            f.deepTo = when {
                kind == Kind.Snail || kind == Kind.Loach -> 1f
                season == Season.Winter -> 0.7f + random.nextFloat() * 0.3f
                rain > 0.3f -> random.nextFloat() * 0.35f
                else -> 0.15f + random.nextFloat() * 0.65f
            }
        }
        var want = f.turn
        var pace = if (night) f.cruise * NIGHT_PACE else f.cruise
        if (season == Season.Winter) pace *= WINTER_PACE
        // In winter they keep together in the deep middle of the water, going slowly round there.
        if (season == Season.Winter && kind != Kind.Snail && f.rest <= 0f) {
            val wx = width * 0.5f
            val wy = waterFoot * 0.55f
            if (hypot(wx - f.x, wy - f.y) > WINTER_HUDDLE) want += angleTo(f.heading, atan2(wy - f.y, wx - f.x)) * 0.9f
        }
        var limit = if (kind == Kind.Snail || kind.shelled) MAX_TURN * 0.5f else MAX_TURN

        // Food on the water: the nearest within reach, and a mouthful once the head is at it.
        var eating = false
        if (kind.eats && pellets.isNotEmpty() && f.dart <= 0f) {
            val hx = f.x + cos(f.heading) * f.length * 0.45f
            val hy = f.y + sin(f.heading) * f.length * 0.45f
            var best: Pellet? = null
            var near = FOOD_REACH
            for (p in pellets) {
                if (!p.shown) continue
                val d = hypot(p.x - hx, p.y - hy)
                if (d < near) {
                    near = d
                    best = p
                }
            }
            if (best != null) {
                eating = true
                f.rest = 0f
                f.deepTo = 0f
                if (near < MOUTH) {
                    pellets.remove(best)
                    ring(best.x, best.y, 14f)
                } else {
                    want = angleTo(f.heading, atan2(best.y - hy, best.x - hx)) * 2.6f
                    pace = max(pace, kind.cruise * if (kind.shelled) 1.6f else 2.2f)
                    limit = MAX_TURN * 1.6f
                }
            }
        }
        if (f.rest > 0f && !eating) {
            pace = 0f
            want = 0f
        }

        // Making for the stone; and close enough, it climbs out onto it.
        val st = stone
        if (f.bask == 1) {
            if (st == null || !canBask(f)) {
                f.bask = 0
            } else {
                f.rest = 0f
                want = angleTo(f.heading, atan2(st.y - f.y, st.x - f.x)) * 2f
                pace = f.cruise
                if (st.holds(f.x, f.y, f.length * 0.2f)) {
                    climbOut(f, st)
                    return
                }
            }
        }

        // The pond's edges: what lies ahead is looked at, and it turns back toward the middle in good time.
        val aheadX = f.x + cos(f.heading) * LOOK_AHEAD
        val aheadY = f.y + sin(f.heading) * LOOK_AHEAD
        val bottom = waterFoot - FOOT_MARGIN
        // (Making for the stone, which stands near the far side, it is not turned back from that side.)
        if (f.bask != 1 && (aheadX < MARGIN || aheadX > width - MARGIN || aheadY < TOP || aheadY > bottom)) {
            want = angleTo(f.heading, atan2((TOP + bottom) / 2f - f.y, width / 2f - f.x)) * 2.4f
        }
        // The stone stands out of the water: what swims goes round it.
        if (st != null && f.bask != 1 && st.holds(aheadX * 0.5f + f.x * 0.5f, aheadY * 0.5f + f.y * 0.5f, STONE_ROOM)) {
            want = angleTo(f.heading, atan2(f.y - st.y, f.x - st.x)) * 2.6f
        }

        // A finger resting on the water: come near, then slow and face it. A snail has its own business.
        // One new to the water keeps a little off and comes slowly; one at home comes close, and quickly.
        if (holding && f.dart <= 0f && !eating && kind != Kind.Snail) {
            val d = hypot(holdX - f.x, holdY - f.y)
            if (d < GATHER_REACH * (0.7f + 0.3f * f.tame)) {
                val to = angleTo(f.heading, atan2(holdY - f.y, holdX - f.x))
                f.deepTo = 0.1f
                if (d > GATHER_RING * (1.7f - 0.7f * f.tame)) {
                    want = to * 2.2f
                    pace = f.kind.cruise * (1.1f + 0.6f * f.tame) * (if (season == Season.Winter) WINTER_PACE else 1f)
                } else {
                    want = to * 1.2f
                    pace = 1.5f
                }
            }
        }

        // Room between one and the next: it turns away, and where they have come too close it is eased aside,
        // so that fish gathered at a finger lie round it and not on one another.
        var asideX = 0f
        var asideY = 0f
        // A snail keeps to the bed, under whatever swims over it, and makes no room nor is made room for.
        if (kind != Kind.Snail) for (o in fish) {
            if (o === f || o.where != Where.Water || o.kind == Kind.Snail) continue
            val dx = f.x - o.x
            val dy = f.y - o.y
            val d = hypot(dx, dy)
            if (d < APART && d > 0.01f) {
                val near = 1f - d / APART
                want += angleTo(f.heading, atan2(dy, dx)) * near * 1.6f
                asideX += dx / d * near
                asideY += dy / d * near
            }
        }

        if (f.dart > 0f) {
            f.dart -= h
            pace = max(pace, DART_SPEED * kind.fleet * (f.dart / DART_SECONDS).coerceIn(0f, 1f))
            limit = MAX_TURN * 2.5f
        }

        // Just let go, a turtle stops, turns its head back to the pail a moment, then turns away and swims off.
        if (f.linger > 0f) {
            f.linger -= h
            val back = atan2(pailY - f.y, pailX - f.x)
            val looking = f.linger > TURTLE_LOOKS_BACK * 0.45f
            want = angleTo(f.heading, if (looking) back else back + PI.toFloat()) * 1.4f
            pace = if (looking) 1f else f.cruise * 0.6f
            limit = MAX_TURN * (if (looking) 1.2f else 0.6f)
        }

        // The phone leant: the water runs a little that way, and what swims turns with it.
        if (tiltPull > TILT_FELT && f.rest <= 0f && kind != Kind.Snail) {
            want += angleTo(f.heading, atan2(tiltY, tiltX)) * min(1f, tiltPull) * 0.5f
        }

        val turning = want.coerceIn(-limit, limit)
        f.heading = wrap(f.heading + turning * h)
        f.bend += (turning / MAX_TURN - f.bend).coerceIn(-1f, 1f) * min(1f, 6f * h)
        f.bend = f.bend.coerceIn(-1f, 1f)
        f.speed += (pace - f.speed) * min(1f, (if (pace > f.speed) 5f else 1.6f) * h)
        // What lies on the bed is not carried, what swims is a little, and by the water's lean as the phone is tipped.
        val carried = if (f.rest > 0f || kind == Kind.Snail) 0f else place.flow * 0.5f
        val leant = if (f.rest > 0f || kind == Kind.Snail) 0f else TILT_DRIFT
        f.x += (cos(f.heading) * f.speed + asideX * ASIDE + carried + tiltX * leant) * h
        f.y += (sin(f.heading) * f.speed + asideY * ASIDE + tiltY * leant) * h
        f.depth += (f.deepTo - f.depth).coerceIn(-DEPTH_RATE * h, DEPTH_RATE * h)
        f.phase += (if (f.rest > 0f && !eating) 0.6f else 2.4f + f.speed * 0.13f) * h
        // Never in the stone, whatever has pushed it there.
        // (Kept off it by its own size, so that nothing lies over its rim.)
        val room = 4f + f.length * 0.45f
        if (st != null && f.bask == 0 && st.holds(f.x, f.y, room)) {
            val a = atan2(f.y - st.y, f.x - st.x)
            f.x = st.x + cos(a) * (st.rx + room + 1f)
            f.y = st.y + sin(a) * (st.ry + room + 1f)
        }
        // A snail's way over the bed stays a while.
        if (kind == Kind.Snail && !still) {
            if (f.markX.isNaN() || hypot(f.x - f.markX, f.y - f.markY) > MARK_EVERY) {
                f.markX = f.x
                f.markY = f.y
                if (marks.size >= MAX_MARKS) marks.removeAt(0)
                marks += Mark(f.x, f.y)
            }
        }
        // At a finger resting on the water, one at home nibbles at it now and then.
        if (holding && kind.finned && f.tame > 0.3f && f.dart <= 0f) {
            val nose = f.length * 0.5f
            if (hypot(f.x + cos(f.heading) * nose - holdX, f.y + sin(f.heading) * nose - holdY) < NIBBLE_REACH && random.nextFloat() < NIBBLE_RATE * h * f.tame) {
                nibbles++
                ring(holdX + (random.nextFloat() - 0.5f) * 10f, holdY + (random.nextFloat() - 0.5f) * 10f, 9f)
            }
        }
        keepInside(f)
    }

    /** Whether a pond turtle may make for the stone now: by day, dry, not in winter, and no other turtle on it or making for it. */
    private fun canBask(f: Fish): Boolean =
        stone != null && !night && rain < 0.1f && season != Season.Winter && fish.none { it !== f && it.bask != 0 && it.where == Where.Water }

    private fun climbOut(f: Fish, st: Stone) {
        f.bask = 2
        ring(f.x, f.y, 22f)
        f.x = st.x + (if (f.x < st.x) -1f else 1f) * st.rx * 0.15f
        f.y = st.y - st.ry * 0.1f
        f.speed = 0f
        f.rest = BASK_SECONDS * (0.6f + random.nextFloat() * 0.8f)
        f.linger = 0f
        f.deepTo = 0f
    }

    /** Off the stone and back into the water, with a ring where it goes in. */
    private fun slideOff(f: Fish) {
        val st = stone ?: return
        f.bask = 0
        val a = atan2(waterFoot * 0.5f - st.y, width / 2f - st.x) + (random.nextFloat() - 0.5f) * 1.2f
        f.heading = a
        f.x = st.x + cos(a) * (st.rx + 8f)
        f.y = st.y + sin(a) * (st.ry + 8f)
        f.speed = f.kind.cruise * 3f
        f.dart = DART_SECONDS * 0.6f
        f.rest = 0f
        f.deepTo = 0.6f
        f.think = 1.5f
        ring(f.x, f.y, 30f)
        splashes++
    }

    /**
     * A drop in a leaf's cup: the leaf's cup brings it back to the middle, a tap throws it, the phone's lean rolls it,
     * and at the rim it is turned back.
     */
    private fun roll(l: Leaf, h: Float) {
        l.dropVx += (-DROP_CUP * l.dropX + tiltX * DROP_ROLL - DROP_DAMP * l.dropVx) * h
        l.dropVy += (-DROP_CUP * l.dropY + tiltY * DROP_ROLL - DROP_DAMP * l.dropVy) * h
        l.dropX += l.dropVx * h
        l.dropY += l.dropVy * h
        val ex = l.dropX / (l.rx * DROP_REACH)
        val ey = l.dropY / (l.ry * DROP_REACH)
        val out = sqrt(ex * ex + ey * ey)
        if (out > 1f) {
            l.dropX /= out
            l.dropY /= out
            l.dropVx *= -0.35f
            l.dropVy *= -0.35f
        }
    }

    /**
     * Out by the gate at the top, to the river: it swims up to the gate's mouth, stops there, turns a moment back
     * toward the pond, then turns and goes out. Nothing is said of it. Whether it has gone.
     */
    private fun leave(f: Fish, h: Float): Boolean {
        val gateX = width * GATE
        val mouthY = TOP + 6f
        // [t] is the moment at the gate: below nothing on the way to it, then counting up while it stops there.
        if (f.t < 0f && hypot(gateX - f.x, mouthY - f.y) < GATE_MOUTH) f.t = 0f
        val pausing = f.t >= 0f && f.t < GATE_PAUSE
        if (f.t >= 0f) f.t += h
        val aim = when {
            !pausing && f.t >= GATE_PAUSE -> atan2(-GATE_BEYOND - f.y, gateX - f.x)
            pausing && f.t < GATE_PAUSE * 0.6f -> HALF_PI
            pausing -> -HALF_PI
            else -> atan2(mouthY - f.y, gateX - f.x)
        }
        val to = angleTo(f.heading, aim)
        val turning = (to * 2.4f).coerceIn(-MAX_TURN, MAX_TURN) * (if (pausing) 0.55f else 1f)
        f.heading = wrap(f.heading + turning * h)
        f.bend += (turning / MAX_TURN - f.bend) * min(1f, 6f * h)
        val pace = if (pausing) 2f else max(f.cruise * (if (f.t >= 0f) 2f else 1.3f), 14f)
        f.speed += (pace - f.speed) * min(1f, 2f * h)
        f.x += cos(f.heading) * f.speed * h
        f.y += sin(f.heading) * f.speed * h
        f.phase += ((if (pausing) 1.2f else 2.4f) + f.speed * 0.13f) * h
        f.deepTo = 0.2f
        f.depth += (f.deepTo - f.depth).coerceIn(-DEPTH_RATE * h, DEPTH_RATE * h)
        // It fades only as it goes out past the gate's mouth, not while it stops there.
        f.fade = if (f.t < GATE_PAUSE) 1f else ((f.y + f.length) / (mouthY + f.length)).coerceIn(0f, 1f)
        return f.y < -f.length
    }

    private fun keepInside(f: Fish) {
        f.x = f.x.coerceIn(EDGE, max(EDGE, width - EDGE))
        f.y = f.y.coerceIn(EDGE, max(EDGE, waterFoot - FOOT_MARGIN * 0.6f))
    }

    private fun startle(x: Float, y: Float, reach: Float, strength: Float) {
        frog?.let { fr -> if (fr.doing == FrogDoing.Sitting && strength >= 0.9f && hypot(fr.x - x, fr.y - y) < reach * 0.6f) leap(fr, x, y) }
        for (f in fish) {
            if (f.where != Where.Water) continue
            if (f.bask == 2) {
                if (hypot(f.x - x, f.y - y) < reach * 0.8f) slideOff(f)
                continue
            }
            val d = hypot(f.x - x, f.y - y)
            // One at home in the water starts away from less, and less far.
            val near = reach * (1f - 0.5f * f.tame)
            if (d >= near) continue
            // A snail goes into its shell and stays where it is.
            if (f.kind == Kind.Snail) {
                f.tucked = 2.5f
                f.rest = max(f.rest, 2.5f)
                continue
            }
            f.rest = 0f
            f.linger = 0f
            val calm = 1f - 0.45f * f.tame
            f.dart = DART_SECONDS * strength * calm
            f.heading = turnToward(f.heading, atan2(f.y - y, f.x - x), 0.8f)
            f.speed = max(f.speed, (DART_SPEED * (1f - d / near) + 40f) * strength * calm * f.kind.fleet)
            f.deepTo = 0.8f
            f.think = 0.5f
        }
    }

    private fun ring(x: Float, y: Float, reach: Float) {
        if (still) return
        if (ripples.size >= MAX_RIPPLES) ripples.removeAt(0)
        ripples += Ripple(x, y, reach, 0f)
    }

    companion object {
        /** What the pond holds; one more, and the one longest there goes out to the river. */
        const val HOLDS = 16

        /** What a pail brings. */
        const val PAIL_HOLDS = 5

        const val BANK = 150f
        /** How quickly an emptied pail is set down at rest (a whole lean in half a second). */
        const val PAIL_REST_RATE = 2f
        const val SIGN_LOWER_TOP = 43f
        const val SIGN_LOWER_FOOT = 20f
        const val PAIL_RADIUS = 44f
        const val PAIL_DROP = 66f
        const val JAR_RADIUS = 20f

        /** Where along the top the water gate is. */
        const val GATE = 0.7f
    }
}

internal const val RIPPLE_SECONDS = 1.5f
private const val STEP = 1f / 120f
private const val TAU = (2 * PI).toFloat()
private const val HALF_PI = (PI / 2).toFloat()
private const val ENTER_SPEED = 120f
private const val DART_SPEED = 170f
private const val DART_SECONDS = 0.9f
private const val MAX_TURN = 2.2f
private const val WANDER = 0.7f
private const val LOOK_AHEAD = 46f
private const val MARGIN = 30f
private const val EDGE = 14f
private const val TOP = 34f
private const val FOOT_MARGIN = 30f
private const val APART = 34f
private const val ASIDE = 26f
/** How near a finger must land to a creature to have landed on it. */
private const val TOUCH_REACH = 22f
private const val FRIGHT_REACH = 120f
private const val GATHER_REACH = 280f
private const val GATHER_RING = 44f
private const val HOLD_RING_EVERY = 1.4f
private const val LEAP_SECONDS = 0.55f
private const val LEAP_HEIGHT = 46f
private const val LEAP_SPREAD = 84f
private const val GATE_BEYOND = 80f
private const val FADE_OVER = 70f
private const val ROCK_KICK = 5f
private const val ROCK_STIFF = 60f
private const val ROCK_DAMP = 5f
private const val MAX_RIPPLES = 40
private const val RISE_EVERY = 7f
private const val RISE_REACH = 15f
private const val REED_REACH = 26f
private const val REED_TALL = 104f
private const val REED_TIP_OUT = 16f
private const val REED_TIP_UP = 0.98f
private const val DRAGONFLY_SPEED = 240f
private const val DRAGONFLY_REST = 22f
private const val REED_KICK = 3.2f
private const val REED_STIFF = 34f
private const val REED_DAMP = 3.2f
private const val MAX_PELLETS = 40
private const val PELLET_SECONDS = 40f
private const val FOOD_REACH = 200f
private const val MOUTH = 8f
private const val NIGHT_PACE = 0.6f
private const val MAX_PETALS = 6
private const val PETAL_FALL = 1.6f
internal const val PETAL_STAYS = 26f

/** How long a turtle just let go stops and looks back at the pail. */
internal const val TURTLE_LOOKS_BACK = 2.2f
/** How long a fish stops at the pail's rim, and at the water gate on its way out. */
internal const val RIM_PAUSE = 0.32f
internal const val GATE_PAUSE = 1.8f
private const val GATE_MOUTH = 22f
private const val WINTER_PACE = 0.55f
private const val WINTER_HUDDLE = 70f
/** How far up and down it goes a second, of the whole depth; and how near the top one must be to come up to it. */
private const val DEPTH_RATE = 0.22f
private const val RISES_FROM = 0.5f
/** The phone's lean, in m/s² from how it is usually held: felt past [TILT_FELT] of [TILT_FULL]; how far the water runs. */
internal const val TILT_FULL = 3f
private const val TILT_FELT = 0.12f
private const val TILT_DRIFT = 4f
private const val SHAKE = 9f
private const val SHAKE_REST = 1.5f
private const val FIREFLIES = 7
private const val MAX_CRACKS = 8
/** The ice melts in a quarter of an hour on the page; a crack spreads in a moment. */
internal const val ICE_MELTS = 900f
private const val FROG_SHIFTS = 9f
internal const val FROG_LEAP = 0.5f
private const val FROG_HIGH = 26f
internal const val FROG_UNDER = 20f
private const val FROG_CLIMB = 0.9f
private const val FROG_REACH = 22f
private const val BASK_CHANCE = 0.05f
internal const val BASK_SECONDS = 60f
private const val STONE_ROOM = 10f
private const val DROP_KICK = 70f
private const val DROP_CUP = 6f
private const val DROP_DAMP = 2.2f
private const val DROP_ROLL = 22f
private const val DROP_REACH = 0.55f
internal const val MARK_SECONDS = 45f
private const val MARK_EVERY = 4f
private const val MAX_MARKS = 160
private const val NIBBLE_REACH = 16f
private const val NIBBLE_RATE = 0.9f
internal const val DRAGONFLY_COMES = 3f
private const val CRACK_SECONDS = 0.35f
internal const val ICE_REACH = 46f
/** How often a pause in the weather turns to a shower; how slowly one comes and goes; drops a second at its heaviest. */
private const val SHOWER_CHANCE = 0.3f
private const val RAIN_COMES = 6f
private const val RAIN_DROPS = 16f

/**
 * The thin ice at the edges of still water on a winter's morning: whole at first light, thinning as the sun gets up,
 * gone by nine. Running water and the sea do not freeze, and the 七寶池 has no winter.
 */
internal fun iceAt(place: Place, season: Season, hour: Int): Float = when {
    season != Season.Winter || (place != Place.Pond && place != Place.Lake) -> 0f
    hour < 7 -> 1f
    hour == 7 -> 0.75f
    hour == 8 -> 0.45f
    else -> 0f
}
internal const val PETAL_FADES = 4f

/** The shortest way round from [from] to [to], between a half turn left and a half turn right. */
internal fun angleTo(from: Float, to: Float): Float = wrap(to - from)

private fun wrap(a: Float): Float {
    var r = a % TAU
    if (r > PI) r -= TAU
    if (r < -PI) r += TAU
    return r
}

private fun turnToward(from: Float, to: Float, share: Float): Float = wrap(from + angleTo(from, to) * share)
