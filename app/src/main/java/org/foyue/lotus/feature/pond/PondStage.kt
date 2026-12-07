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
 * Each water has room for its [Place.room] who live in it. Until it is full, all that are let go stay; once it is,
 * the rest are guests, who swim a while, go once round before the pail and out by the gate to the wide water, and
 * only the first of a day to come to the user's hand stays, the one who has lived there longest going on downstream
 * to make room (`flowDown`). Those at home come to meet the user, follow a slow finger and go round the water once a
 * day (`Doing`). What has been let go is counted only so that the places further off open in turn, each as the water
 * before it is full (`Place.at`); a day's pails and handfuls are the page's to give (`PondDay`). The water goes on past
 * the screen's sides ([PondStage.side]): what swims there is out of sight, and comes back.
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
 * Where the water is. The small pond is every pond's; each of the others opens as the water before it is full (the
 * user, 11-28: 「魚池的升級按放魚的數量…放滿後再升級」): at [at] let go, all told, bought or given alike, the [room] of
 * every water before it. [days] and [legacyAt] are what opened one before (by days of letting go, 11-21, and by
 * creatures let go before that), kept only so that nothing once open closes. [flow] is how fast the water itself goes
 * by, to the right, in dp a second. Saved under [key], which never changes.
 */
enum class Place(val key: String, val days: Int, val legacyAt: Int, val room: Int, val flow: Float = 0f) {
    Pond("pond", 0, 0, 360),
    Stream("stream", 3, 30, 600, flow = 9f),
    Lake("lake", 8, 80, 900),
    River("river", 15, 150, 1200, flow = 6f),
    Sea("sea", 24, 250, 1800),
    // 四十八願: no creature is let go there, so it keeps no room, and it opens as the sea is full.
    Jewel("jewel", 48, 400, 0);

    /** How many let go, all told, open it: the room of every water before it. */
    val at: Int get() = entries.subList(0, ordinal).sumOf { it.room }

    /** Whether it is open, as the pond stands: by how many have been let go, or opened before. */
    fun open(d: PondDay): Boolean = ordinal < d.openCount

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

        /** The next place still to open, if any, as the pond stands. */
        fun next(d: PondDay): Place? = entries.firstOrNull { !it.open(d) }

        /** How many places [days] of letting go opened, as they did from 11-21 to 11-28. */
        fun openBy(days: Int): Int = entries.count { days >= it.days }

        /** How many places [released], all told, open. */
        fun openByFish(released: Int): Int = entries.count { released >= it.at }

        /**
         * The way the water runs, each place to the one below it (小池 → 河 → 湖 → 江): where one that has lived
         * longest goes on to when a newer one stays. The sea is a water of its own, and the 七寶池 keeps none.
         */
        fun below(p: Place): Place? = when (p) {
            Pond -> Stream
            Stream -> Lake
            Lake -> River
            else -> null
        }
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

    /** Its nature, from its seed: the same each time it is seen. */
    val temper: Temper = temperOf(seed)

    /** Come down from a water above and not yet met here by the user: at the next welcome it comes first, and turns. */
    var cameDown = false
        internal set

    /** Going on downstream to make room; and whether it has brushed the user's resting finger on its way. */
    internal var goingDown = false
    internal var seenOff = false

    /** A shy one lying under a leaf: which, and how much longer. */
    internal var hideLeaf = -1
    internal var hide = 0f

    /** A curious one going to look at something: where, and how much longer it keeps at it. */
    internal var lookX = 0f
    internal var lookY = 0f
    internal var lookFor = 0f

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

    /**
     * How hard the tail is working now, 0 to 1: a fish swims in bursts and then glides, so this is near 1 while it
     * beats and falls away as it coasts with its body all but straight. The drawing takes the sweep of the tail from
     * it ([PondCreatures] `FishShape.set`), so a gliding fish is seen to be gliding.
     */
    var sweep = 1f
        internal set

    /** Whether the tail is working this moment: it begins a burst when it has slowed, and coasts when it has speed. */
    internal var beating = false

    /**
     * The pace it was last given, which is what it is making for rather than what it is going this moment: swimming in
     * bursts, its speed is always a little over or under it. One behind it in a line keeps this, so that two of them
     * going the same pace hold their room (keeping its momentary speed, a line slowly stretched out).
     */
    internal var paced = 0f

    /** How far back along the way the line follows this one keeps, its own room and the bodies before it counted in. */
    internal var lineBack = 0f

    /** How high over the water, while it is in the air. */
    var lift = 0f

    /**
     * Where it was at the step before the last, so that a frame falling between two steps draws it between them
     * ([PondStage.blend]): at 90 Hz a frame holds one step or two in turn, and drawn at the last step alone it judders.
     */
    var wasX = 0f
        internal set
    var wasY = 0f
        internal set
    var wasHeading = -HALF_PI
        internal set
    var wasPhase = 0f
        internal set
    var wasBend = 0f
        internal set
    var wasSweep = 1f
        internal set

    /**
     * Which way its tail end points: it follows the head as a chain's last link follows the first, quicker the faster
     * it swims, so a turn runs back along the body and a straight swim draws it out again ([bend] comes from it).
     */
    internal var tailHeading = -HALF_PI

    /** How fast it is turning now, eased toward what it wants, so that no turn starts or stops all at once. */
    internal var turnRate = 0f

    /** The swimming fish at its place in the stage's neighbour grid, linked to the next in the same cell. */
    internal var cellNext: Fish? = null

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

    /**
     * Let go into water already full of those who live there, it swims a while ([stays], seconds) and goes on to the
     * wide water; the first of a day to come to the user's hand stays instead (`bond`).
     */
    var guest = false
        internal set
    internal var stays = 0f

    /** Seconds still to swim on from food that was behind it, so as to come back round to it. */
    internal var comeRound = 0f

    /** Which way round the stone it is sliding (1 or -1), and for how much longer it keeps to that way. */
    internal var slideWay = 1f
    internal var slideFor = 0f

    /** 0 hungry to 1 full: three or four pellets fill it, and it goes off them again over about twenty minutes. */
    var full = 0f
        internal set

    /** Seconds since it last ate from the user's hand: for a minute or two after, it is bold enough to follow a finger. */
    internal var fedAgo = FED_LONG_AGO

    /** A small turn on the spot, seconds left of it: the moment it stays. */
    internal var twirl = 0f
    internal var twirlWay = 1f

    /** Going round once before the pail on its way out: the turn still to go, and which way, and how long it has been at it. */
    internal var bow = 0f
    internal var bowWay = 1f
    internal var bowAt = Float.NaN
    internal var bowFor = 0f

    /** Whether it has come to its place among those meeting the user at the bank. */
    internal var arrived = false

    /** Which way it whips round at a fright: a startled fish turns with its whole body, over a moment, not at once. */
    internal var dartTo = Float.NaN

    /** Seconds left of coasting down from a burst: having fled, it glides to a stop rather than braking. */
    internal var glideFor = 0f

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

/** Long enough ago that it is no longer bold from having eaten. */
internal const val FED_LONG_AGO = 1e6f

/** How a guest is marked in what `kept` writes: `look:seed:size:day:g`. */
internal const val GUEST_MARK = "g"

/**
 * How one who came down from a water above is marked, until the user has first met it in its new water:
 * `look:seed:size:day:d`. An older app reads it as one who lives there, as it is.
 */
internal const val DOWN_MARK = "d"

/** [entry] as one who came down into a water: its look, seed, size and day, marked [DOWN_MARK]. */
internal fun cameDown(entry: String): String = entry.split(':').take(4).joinToString(":") + ":$DOWN_MARK"

/**
 * How a creature is by nature, from its seed, never said: only seen in how it goes about. A bold one comes nearer and
 * sooner (the first to meet the user, the first to eat from the hand); a shy one keeps further off and likes to lie
 * under a leaf; a curious one comes back to look at what rang the water, and goes to see what floats; an easy one
 * lingers on the bed. Most are plain.
 */
enum class Temper { Plain, Bold, Shy, Curious, Easy }

internal fun temperOf(seed: Int): Temper = when ((chance(seed, 11) * 10f).toInt()) {
    0, 1 -> Temper.Bold
    2, 3 -> Temper.Shy
    4, 5 -> Temper.Curious
    6 -> Temper.Easy
    else -> Temper.Plain
}

/**
 * Those who live in a water as [PondStage.kept] wrote it, guests left out, the [most] who have lived there longest
 * first: what a small picture of that water shows.
 */
fun residentsOf(saved: String, most: Int): String = saved.split(',')
    .filter { it.isNotBlank() && it.split(':').getOrNull(4) != GUEST_MARK }
    .take(most)
    .joinToString(",")

/**
 * One who had lived longest in [from] gone on downstream ([elder], as `kept` writes it): into the next open water below
 * that it can live in, with its own day, as the newest there. Where that water is already full of those who live
 * there, its own eldest (one that is not a goldfish, which keeps to the small pond) goes on down in turn; below the
 * last open water it is out in the wide water and not seen again. [waters] is each place's fish by its key; what
 * comes back is the same with the moves made. The sea is a water of its own: from it, the eldest goes out to sea.
 */
fun flowDown(waters: Map<String, String>, from: Place, elder: String, open: (Place) -> Boolean): Map<String, String> {
    val out = waters.toMutableMap()
    var moving = elder.split(':').take(4).joinToString(":")
    var at = from
    while (true) {
        val look = FishLook.of(moving.substringBefore(':')) ?: break
        var to = Place.below(at)
        while (to != null && !(open(to) && to.holds(look))) to = Place.below(to)
        if (to == null) break
        val list = out[to.key].orEmpty().split(',').filter { it.isNotBlank() }.toMutableList()
        val living = list.filter { it.split(':').getOrNull(4) != GUEST_MARK }
        list += cameDown(moving)
        if (living.size < to.room) {
            out[to.key] = list.joinToString(",")
            break
        }
        val eldest = living.firstOrNull { FishLook.of(it.substringBefore(':'))?.kind != Kind.Goldfish } ?: living.first()
        list.remove(eldest)
        out[to.key] = list.joinToString(",")
        moving = eldest.split(':').take(4).joinToString(":")
        at = to
    }
    return out
}

/**
 * A water just opened ([to]), with no one in it yet: the one who has lived longest in the water just above it (or
 * above that) and can live here, as `kept` wrote it, and the water it comes from; null when no one above can live
 * there. It goes over first, so that the user is met there by a fish they know (`movedOne`). The sea and the 七寶池
 * open empty.
 */
fun firstOf(waters: Map<String, String>, to: Place): Pair<String, Place>? {
    if (to == Place.Pond || to == Place.Sea || !to.keepsCreatures) return null
    var from = Place.entries.firstOrNull { Place.below(it) == to } ?: return null
    while (true) {
        val one = waters[from.key].orEmpty().split(',').firstOrNull { part ->
            part.isNotBlank() && part.split(':').getOrNull(4) != GUEST_MARK && FishLook.of(part.substringBefore(':'))?.let(to::holds) == true
        }
        if (one != null) return one to from
        from = Place.entries.firstOrNull { Place.below(it) == from } ?: return null
    }
}

/** [waters] with [entry] gone from [from] and come into [to], the first there. */
fun movedOne(waters: Map<String, String>, entry: String, from: Place, to: Place): Map<String, String> {
    val out = waters.toMutableMap()
    out[from.key] = (waters[from.key].orEmpty().split(',').filter { it.isNotBlank() } - entry).joinToString(",")
    out[to.key] = (listOf(cameDown(entry)) + waters[to.key].orEmpty().split(',').filter { it.isNotBlank() }).joinToString(",")
    return out
}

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

    /** 0 quiet, rising to 1 through one call, its cheeks swelling and going down; and how long until the next. */
    var croak = 0f
        internal set
    internal var croakIn = 2f
}

/** A mark a snail leaves on the bed as it creeps, fading after a while. */
class Mark(val x: Float, val y: Float) {
    var age = 0f
        internal set
}

/** What a tap met. */
enum class Touched { Pail, Jar, Frog, Stone, Leaf, Reed, Ice, Water, Bank }

/** What by the water leads elsewhere: the market's stall, and the boat to the other waters. */
enum class OnBank { Stall, Boat }

/**
 * What the fish do together, now and then: come to the bank before the pail in an arc as the user comes back
 * ([Welcome]), go round the water one behind another ([Round]: once a day as the day's fifteen are let go, or round a
 * ring a finger drew), or fall in behind a finger drawn slowly through the water ([Follow]). Only ever swum: nothing
 * is said, counted or given.
 */
enum class Doing { None, Welcome, Round, Follow }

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

    /** Which of the 七十二候 today is (`Hou`), -1 while not known; and what of it this water shows, if anything. */
    var hou = -1
        private set
    val sign: Sign? get() = Sign.of(hou)?.takeIf { it.shows(place) }

    /** The sign seen first since the page opened, for the page to name its 候 (once a day); drained as it is read. */
    private var signSeen: Sign? = null
    private var signNoted = false
    fun drainSign(): Sign? = signSeen.also { signSeen = null }
    private fun seen(s: Sign) {
        if (signNoted) return
        signNoted = true
        signSeen = s
    }

    /** What the 候 brings onto the water: swallows, a skein of geese in its reflection, duckweed, a spring's bubbles, a rainbow. */
    val swallows = ArrayList<Swallow>()
    var skein: Skein? = null
        private set
    val duckweed = ArrayList<Frond>()
    val bubbles = ArrayList<Bubble>()
    var rainbow = 0f
        private set
    private var rainbowFor = 0f
    private var nextBird = 0f
    private var nextSkein = 0f
    private var nextBubble = 0f
    private var nextLeaf = 0f
    private val signRandom = Random(29)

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

    /**
     * Whether one has stayed in this water today: once the water is full, one guest a day stays, the first to come to
     * the user's hand. Given by the page from what it kept, and set here when one stays.
     */
    var stayedToday = false
    private var stayedNow = false

    /** Whether one stayed since this was last asked, for the page to keep that today's has. */
    fun drainStayed(): Boolean = stayedNow.also { stayedNow = false }

    /** Those who had lived longest here gone on downstream since last asked, each as [kept] writes it. */
    private val wentDown = ArrayList<String>()
    fun drainWentDown(): List<String> = ArrayList(wentDown).also { wentDown.clear() }

    /** Those who live in the water, guests left out, those out in the rest of it included. */
    val living: Int get() = homes()

    /** Guests in the water now, for a test to read. */
    val guests: Int get() = fish.count { it.where == Where.Water && it.guest }

    /** What the fish are doing together, if anything (`Doing`), and since when; who is in it, in order. */
    private var doing = Doing.None
    private var doingFor = 0f
    private val line = ArrayList<Fish>()
    private var arrivedAt = -1f

    /** The way round, for [Doing.Round]: an oval, the leader's angle on it, which way, and how far it has gone. */
    private var roundX = 0f
    private var roundY = 0f
    private var roundRx = 0f
    private var roundRy = 0f
    private var roundA = 0f
    private var roundWay = 1f
    private var roundGone = 0f
    private var roundPace = ROUND_SPEED

    /** The room each in a line keeps behind the one ahead of it, whatever they are doing together. */
    private var chainGap = ROUND_GAP

    /** How fast the finger leading them is going now, as the stage's own time reckons it. */
    private var ledPace = 0f

    /** A finger leading through the water: where it has been, oldest first, and how its way has turned. */
    private val trail = FloatArray(TRAIL_MOST * 2)
    private var trailN = 0
    private var leading = false
    private var ledOff = 0f
    private var looped = false
    private var loopTurn = 0f
    private var loopWas = Float.NaN
    private var loopMinX = 0f
    private var loopMaxX = 0f
    private var loopMinY = 0f
    private var loopMaxY = 0f
    private var joinBeat = 0f

    /** The finger's last place and how fast it goes, from the stage's own time, so a slow stroke leads and a quick one stirs. */
    private var strokeOn = false
    private var strokeX = 0f
    private var strokeY = 0f
    private var strokeT = 0f
    private var strokeFast = false
    private var strokeKnown = false
    private var wakeX = 0f
    private var wakeY = 0f

    /** What the fish are doing together, for a test to read. */
    val together: Doing get() = doing

    /** Who is in it, for a test to read. */
    val inLine: List<Fish> get() = line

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

    /**
     * The boat rocking a little harder a moment, 1 falling to nothing: on the first opening of all, that it can be
     * touched, and as a ring on the water reaches it.
     */
    var boatNudge = 0f
        private set

    fun nudgeBoat() {
        if (!still) boatNudge = 1f
    }

    /**
     * How the moored boat lies on the water now, in degrees: a slow rock of its own, leaning with the phone's lean, and
     * rocking harder a moment when nudged. Nothing at all under "remove animations".
     */
    val boatTurn: Float
        get() = if (still) 0f else sin(time * 0.8f) * 1.3f + (tiltX / TILT_FULL).coerceIn(-1f, 1f) * 3f +
            sin(time * 6f) * 5f * boatNudge * boatNudge

    /** How far it rides up and down on the water, in the stage's units. */
    val boatBob: Float get() = if (still) 0f else sin(time * 1.1f + 0.6f) * 0.9f

    /**
     * The market's stall swaying a moment on its feet, its awning stirring, 1 falling to nothing: on the first opening
     * of all, that it can be touched; and once as today's given pails are done, so that the way to more is seen in the
     * picture. It asks nothing and is not repeated.
     */
    var stallNudge = 0f
        private set

    fun nudgeStall() {
        if (!still) stallNudge = 1f
    }

    /** The stall or the boat while a finger is down on it: it gives a little, as a button does. */
    var pressing: OnBank? = null

    /**
     * Once ever (the user, 11-27: what the fish do with a finger was seen by no one): with no words, a pale fingertip
     * rests on the water at a quiet moment, the fish come to it, then it draws slowly away and those that follow fall in
     * behind, and it lifts. The page sets [guideWanted] while it has not been shown, and is told by [onGuide] as it
     * begins; it begins only once some can follow (at home, or just fed from the hand) and nothing has been touched a
     * while, and a touch ends it at once. Nothing is counted and no fish is bonded by it.
     */
    var guideWanted = false
    var onGuide: (() -> Unit)? = null

    /** Where the guiding fingertip is, and how much of it is seen (0 while there is none). */
    var guideX = 0f
        private set
    var guideY = 0f
        private set
    var guideShown = 0f
        private set
    private var guideT = -1f
    private var guideFromX = 0f
    private var guideFromY = 0f
    private var guideWay = 1f
    private var idleFor = 0f
    val guiding: Boolean get() = guideT >= 0f

    /** A finger has come down on the page: what was shown stops, and the quiet starts again. */
    fun touched() {
        idleFor = 0f
        if (guideT >= 0f) {
            holdEnd()
            strokeEnd()
            guideT = -1f
            guideShown = 0f
        }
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

    /**
     * The market's stall on the bank, to the right of the pail, its feet here: a tap walks to the market. A thing of
     * its own, on the bank, apart from the boat on the water, so that a finger meant for one never lands on the other.
     */
    val stallX: Float get() = width * 0.77f
    val stallY: Float get() = waterFoot + PAIL_DROP + 28f

    /**
     * A small boat moored at the water's right edge, its middle here at its waterline, tied to a stake on the bank: a
     * tap on it opens the map of the other waters, as a boat is how one goes on to them (the user, 11-28, after a
     * signpost's board was too small a thing to read as a way on).
     */
    val boatX: Float get() = width * 0.78f
    val boatY: Float get() = waterFoot - BOAT_ABOVE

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
            ice = iceAt(place, season, hour, hou)
            if (ice == 0f) cracks.clear()
            if (ice > 0f && sign == Sign.Thaw) crackUp()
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

    /**
     * Today's 候 ([org.foyue.lotus.core.Hou.of]), so that the water shows what is seen on water in it. The page gives
     * it at its opening and when the day turns; the same 候 again changes nothing.
     */
    fun setHou(h: Int) {
        if (h == hou) return
        hou = h
        signNoted = false
        if (sceneHour >= 0) {
            ice = iceAt(place, season, sceneHour, hou)
            if (ice == 0f) cracks.clear()
            if (ice > 0f && sign == Sign.Thaw) crackUp()
        }
        if (leaves.isNotEmpty()) layOut()
    }

    /** The east wind's thaw: the edges' ice already cracking when it is first seen. */
    private fun crackUp() {
        if (cracks.isNotEmpty()) return
        repeat(THAW_CRACKS) { k ->
            val side = k % 3
            val along = 0.15f + 0.7f * signRandom.nextFloat()
            val (x, y) = when (side) {
                0 -> iceReach(along * waterFoot, 0) * 0.5f to along * waterFoot
                1 -> width - iceReach(along * waterFoot, 1) * 0.5f to along * waterFoot
                else -> along * width to waterFoot - iceReach(along * width, 2) * 0.5f
            }
            cracks += Crack(x, y, signRandom.nextInt(1000)).also { it.age = 1f }
        }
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
            List(if (hou == Sign.Fireflies.hou) FIREFLIES_MANY else FIREFLIES) { i ->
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
        layOutSigns()
    }

    /** What the 候 brings onto this water, laid out afresh: duckweed where the wind has left it, and the first of the rest soon. */
    private fun layOutSigns() {
        swallows.clear()
        skein = null
        bubbles.clear()
        rainbow = 0f
        rainbowFor = 0f
        duckweed.clear()
        nextBird = BIRD_FIRST * (0.7f + 0.6f * signRandom.nextFloat())
        nextSkein = SKEIN_FIRST * (0.7f + 0.6f * signRandom.nextFloat())
        nextBubble = 1.5f
        nextLeaf = 3f
        if (place != Place.Pond && place != Place.Lake) return
        val n = duckweedIn(hou)
        if (n == 0) return
        // Duckweed gathers where the wind leaves it: in drifts along the sides and about the leaves.
        val drifts = listOf(
            MARGIN + 6f to waterFoot * (0.3f + 0.4f * signRandom.nextFloat()),
            width - MARGIN - 6f to waterFoot * (0.2f + 0.5f * signRandom.nextFloat()),
        ) + leaves.map { it.x to it.y }
        repeat(n) { k ->
            val (cx, cy) = drifts[k % drifts.size]
            val a = signRandom.nextFloat() * TAU
            val r = 6f + signRandom.nextFloat() * (if (k % drifts.size < 2) 46f else 70f)
            val x = (cx + cos(a) * r).coerceIn(MARGIN * 0.4f, width - MARGIN * 0.4f)
            val y = (cy + sin(a) * r * 0.8f).coerceIn(TOP + 10f, waterFoot - 10f)
            duckweed += Frond(x, y, 0.8f + signRandom.nextFloat() * 0.5f, signRandom.nextFloat() * TAU, 2 + signRandom.nextInt(2))
        }
    }

    /**
     * What the 候 brings, moving: swallows skimming over and dipping to drink; a skein of geese whose reflection
     * crosses the water; duckweed pushed by what swims and by a finger; bubbles from the spring on the bed; a rainbow
     * after a shower; autumn's leaves coming down. None of it is counted, and nothing is asked.
     */
    private fun signs(h: Float) {
        val s = sign
        if (s == Sign.Swallow || s == Sign.SwallowsGo) {
            if (!night && rain < 0.2f && !still && swallows.isEmpty()) {
                nextBird -= h
                if (nextBird <= 0f) {
                    if (s == Sign.Swallow) {
                        swallows += swallowIn(dips = true, k = 0)
                        nextBird = SWALLOW_AGAIN * (0.6f + 0.8f * signRandom.nextFloat())
                    } else {
                        repeat(3) { swallows += swallowIn(dips = false, k = it) }
                        nextBird = SWALLOWS_AGAIN * (0.6f + 0.8f * signRandom.nextFloat())
                    }
                    seen(s)
                }
            }
        }
        if (swallows.isNotEmpty()) {
            for (b in swallows) flySwallow(b, h)
            swallows.removeAll { it.age > SWALLOW_LONGEST || (it.age > 1f && (it.x < -80f || it.x > width + 80f || it.y < -80f || it.y > waterFoot + 60f)) }
        }
        if (s != null && s.geese && skein == null && !night && rain < 0.3f && !still) {
            nextSkein -= h
            if (nextSkein <= 0f) {
                val north = s.northward
                val heading = (if (north) -PI.toFloat() / 2f else PI.toFloat() / 2f) + (signRandom.nextFloat() - 0.5f) * 0.3f
                skein = Skein(width * (0.3f + 0.4f * signRandom.nextFloat()), if (north) waterFoot + 90f else -150f, heading, 5 + signRandom.nextInt(5))
                nextSkein = SKEIN_AGAIN * (0.7f + 0.6f * signRandom.nextFloat())
                seen(s)
            }
        }
        skein?.let { k ->
            k.x += cos(k.heading) * GEESE_SPEED * h
            k.y += sin(k.heading) * GEESE_SPEED * h
            k.wing += h * 2.3f
            if (k.y < -220f || k.y > waterFoot + 220f) skein = null
        }
        if (duckweed.isNotEmpty()) {
            if (s == Sign.Duckweed) seen(s)
            driftWeed(h)
        }
        if (s == Sign.Spring && !still) {
            nextBubble -= h
            if (nextBubble <= 0f) {
                val sx = width * SPRING_X
                val sy = waterFoot * SPRING_Y
                repeat(1 + signRandom.nextInt(3)) { bubbles += Bubble(sx + (signRandom.nextFloat() - 0.5f) * 10f, sy + (signRandom.nextFloat() - 0.5f) * 8f, 1.6f + signRandom.nextFloat() * 1.8f).also { b -> b.t = -it * 0.25f } }
                nextBubble = 1.4f + signRandom.nextFloat() * 2.8f
                seen(s)
            }
        }
        if (bubbles.isNotEmpty()) {
            for (b in bubbles) {
                val was = b.t
                b.t += h / BUBBLE_RISES
                if (was < 1f && b.t >= 1f) ring(b.x, b.y, 7f)
            }
            bubbles.removeAll { it.t >= 1f }
        }
        // A rainbow after the shower, by day, in its own 候: coming as the rain stops, standing a while, then fading.
        if (rainbowFor > 0f && rain < 0.15f) {
            rainbow = min(1f, rainbow + h / RAINBOW_COMES)
            rainbowFor -= h
            if (rainbow > 0.3f) seen(Sign.Rainbow)
        } else if (rainbowFor <= 0f && rainbow > 0f) {
            rainbow = max(0f, rainbow - h / RAINBOW_FADES)
        }
        if (s == Sign.LeavesFall && !still) {
            nextLeaf -= h
            if (nextLeaf <= 0f && floaters.count { it.autumn } < LEAVES_MOST) {
                floaters += Floater(MARGIN + signRandom.nextFloat() * (width - 2 * MARGIN), TOP + signRandom.nextFloat() * (waterFoot - TOP - 60f), autumn = true, seed = signRandom.nextFloat() * 5f).also { it.fall = 1f }
                nextLeaf = LEAF_AGAIN * (0.6f + 0.8f * signRandom.nextFloat())
                seen(s)
            }
        }
        when (s) {
            Sign.ThickIce, Sign.Thaw, Sign.UnderIce, Sign.FirstIce -> if (ice > 0f) seen(s)
            Sign.Fireflies -> if (fireflies.isNotEmpty()) seen(s)
            Sign.Showers -> if (rain > 0.3f) seen(s)
            else -> Unit
        }
    }

    /** A swallow coming in over the water: [dips] to drink once mid-way; [k] its place in a flock leaving for the south. */
    private fun swallowIn(dips: Boolean, k: Int): Swallow {
        if (!dips) {
            // Leaving for the south: from the top of the page down, a little apart, one after another.
            val x = width * (0.25f + 0.5f * signRandom.nextFloat()) + k * 34f
            return Swallow(x, -40f - k * 38f, PI.toFloat() / 2f + (signRandom.nextFloat() - 0.5f) * 0.5f, dips = false).also {
                it.turn = (signRandom.nextFloat() - 0.5f) * 0.3f
                it.wing = k * 1.7f
            }
        }
        val left = signRandom.nextBoolean()
        val y = waterFoot * (0.15f + 0.45f * signRandom.nextFloat())
        val heading = (if (left) 0f else PI.toFloat()) + (signRandom.nextFloat() - 0.5f) * 0.5f
        return Swallow(if (left) -40f else width + 40f, y, heading, dips = true).also { it.turn = (signRandom.nextFloat() - 0.5f) * 0.6f }
    }

    private fun flySwallow(b: Swallow, h: Float) {
        b.age += h
        b.heading += b.turn * h
        b.speed += (SWALLOW_SPEED - b.speed) * min(1f, 0.8f * h)
        b.turn *= 1f - min(1f, 0.4f * h)
        b.x += cos(b.heading) * b.speed * h
        b.y += sin(b.heading) * b.speed * h
        // Wings beating in bursts, then a glide, as a swallow flies.
        b.wing += h * (if (sin(b.age * 2.2f) > -0.2f) SWALLOW_BEAT else 2f)
        if (b.dips && !b.dipped && b.dipT < 0f && b.x > width * 0.3f && b.x < width * 0.7f && b.y < waterFoot - 30f) b.dipT = 0f
        if (b.dipT >= 0f) {
            val was = b.dipT
            b.dipT += h / SWALLOW_DIP
            b.height = 1f - sin(PI.toFloat() * min(1f, b.dipT))
            // Its bill touching the water, as it drinks in flight: a small ring, and the fish near start away.
            if (was < 0.5f && b.dipT >= 0.5f) {
                ring(b.x + cos(b.heading) * 6f, b.y + sin(b.heading) * 6f, 22f)
                startle(b.x, b.y, FRIGHT_REACH * 0.45f, 0.3f)
            }
            if (b.dipT >= 1f) {
                b.dipT = -1f
                b.dipped = true
                b.height = 1f
            }
        }
    }

    /** Duckweed floating: carried a little by the air and the water's lean, pushed aside by what swims near the top and by a finger. */
    private fun driftWeed(h: Float) {
        val flow = place.flow + tiltX * TILT_DRIFT * 0.4f
        val sink = tiltY * TILT_DRIFT * 0.4f
        val finger = holding || strokeOn
        val fx = if (holding) holdX else strokeX
        val fy = if (holding) holdY else strokeY
        for (d in duckweed) {
            for (f in fish) {
                if (f.where != Where.Water || f.depth > 0.55f || f.kind == Kind.Snail || f.kind == Kind.Loach) continue
                val dx = d.x - f.x
                val dy = d.y - f.y
                val reach = f.length * 0.5f + 5f
                if (abs(dx) > reach || abs(dy) > reach) continue
                val dist = hypot(dx, dy)
                if (dist >= reach || dist < 0.01f) continue
                val push = (reach - dist) / reach * (WEED_PUSH + f.speed * 0.6f) * (1f - f.depth)
                d.vx += dx / dist * push * h * 6f
                d.vy += dy / dist * push * h * 6f
            }
            if (finger) {
                val dx = d.x - fx
                val dy = d.y - fy
                val dist = hypot(dx, dy)
                if (dist < WEED_FINGER && dist > 0.01f) {
                    val push = (WEED_FINGER - dist) / WEED_FINGER * WEED_PUSH * 3f
                    d.vx += dx / dist * push * h * 6f
                    d.vy += dy / dist * push * h * 6f
                }
            }
            d.vx += (flow * 0.5f + sin(time * 0.13f + d.size * 7f) * 0.5f) * h
            d.vy += (sink * 0.5f + cos(time * 0.11f + d.rot) * 0.4f) * h
            d.vx *= 1f - min(1f, 1.5f * h)
            d.vy *= 1f - min(1f, 1.5f * h)
            d.x += d.vx * h
            d.y += d.vy * h
            d.rot += d.vx * 0.006f * h
            if (d.x < 5f) { d.x = 5f; d.vx = abs(d.vx) * 0.3f }
            if (d.x > width - 5f) { d.x = width - 5f; d.vx = -abs(d.vx) * 0.3f }
            if (d.y < TOP) { d.y = TOP; d.vy = abs(d.vy) * 0.3f }
            if (d.y > waterFoot - 7f) { d.y = waterFoot - 7f; d.vy = -abs(d.vy) * 0.3f }
            stone?.let { st ->
                if (st.holds(d.x, d.y, 4f)) {
                    val a = atan2((d.y - st.y) / st.ry, (d.x - st.x) / st.rx)
                    d.x = st.x + cos(a) * (st.rx + 5f)
                    d.y = st.y + sin(a) * (st.ry + 5f)
                }
            }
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
                // From 螻蟈鳴 through the summer it calls now and then, its cheeks swelling; most in its own 候.
                if (croaksIn(hou) && !still) {
                    if (f.croak > 0f) {
                        f.croak += h / CROAK_SECONDS
                        if (f.croak >= 1f) f.croak = 0f
                    } else {
                        f.croakIn -= h
                        if (f.croakIn <= 0f) {
                            f.croak = 0.001f
                            f.croakIn = (if (hou == Sign.Croak.hou) 3f else 7f) * (1f + flyRandom.nextFloat())
                            ring(f.x + cos(f.heading) * 6f, f.y + sin(f.heading) * 6f, 14f)
                            if (hou == Sign.Croak.hou) seen(Sign.Croak)
                        }
                    }
                }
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
            endTogether()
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

    /**
     * The fish the water was keeping, as [kept] wrote them; anything unreadable is left out. A guest of an earlier day
     * has gone on by now and is not brought back; one of today's swims a little while more. Past [ACTIVE_MOST] who live
     * there, those who have lived there longest after the first [ELDERS] are out in the rest of the water ([away]),
     * kept as they were written, and come and go in place of those swimming out of sight (`turnAbout`).
     */
    fun restore(saved: String) {
        fish.removeAll { it.where != Where.Pail }
        away.clear()
        endTogether()
        val homes = ArrayList<List<String>>()
        val visiting = ArrayList<List<String>>()
        for (part in saved.split(',')) {
            val bits = part.split(':')
            if (bits.size !in 3..5) continue
            FishLook.of(bits[0])?.takeIf { place.holds(it) } ?: continue
            bits[1].toIntOrNull() ?: continue
            bits[2].toIntOrNull()?.takeIf { it in 50..160 } ?: continue
            // Kept before the day was kept with it: a month in the water.
            val born = bits.getOrNull(3)?.toLongOrNull() ?: (today - KEPT_BEFORE_DAYS)
            if (bits.getOrNull(4) == GUEST_MARK) {
                if (born >= today && visiting.size < MAX_GUESTS) visiting += bits
            } else if (homes.size < place.room) {
                homes += bits
            }
        }
        side = width * sideFor(homes.size)
        val n = homes.size
        for ((k, bits) in homes.withIndex()) {
            val order = ++entered
            if (n <= ACTIVE_MOST || k < ELDERS || k >= n - (ACTIVE_MOST - ELDERS)) {
                fish += fishOf(bits, order)
            } else {
                away += Away(order, bits.take(3).joinToString(":") + ":" + (bits.getOrNull(3) ?: (today - KEPT_BEFORE_DAYS)), bits.getOrNull(4) == DOWN_MARK)
            }
        }
        for (bits in visiting) fish += fishOf(bits, ++entered).also {
            it.guest = true
            it.stays = GUEST_AGAIN * (0.6f + random.nextFloat() * 0.8f)
        }
        changed = false
    }

    /** One creature as [kept] wrote it ([bits], already found good), swimming somewhere in the water. */
    private fun fishOf(bits: List<String>, order: Long): Fish {
        val seed = bits[1].toInt()
        val born = bits.getOrNull(3)?.toLongOrNull() ?: (today - KEPT_BEFORE_DAYS)
        val f = Fish(FishLook.of(bits[0])!!, seed, bits[2].toInt() / 100f, born)
        f.cameDown = bits.getOrNull(4) == DOWN_MARK
        mature(f)
        f.where = Where.Water
        f.depth = 0.2f + chance(seed, 7) * 0.6f
        f.deepTo = f.depth
        f.x = farLeft + MARGIN + random.nextFloat() * max(1f, farRight - farLeft - 2 * MARGIN)
        f.y = TOP + random.nextFloat() * max(1f, waterFoot - FOOT_MARGIN - TOP)
        f.heading = random.nextFloat() * TAU
        f.cruise = f.kind.cruise * (0.7f + random.nextFloat() * 0.6f)
        f.speed = f.cruise
        f.phase = random.nextFloat() * TAU
        f.entered = order
        placed(f)
        return f
    }

    /**
     * One who lives in the water and is out in the rest of it, past the screen's sides, beyond the [ACTIVE_MOST] who
     * swim: only as [kept] writes it ([entry]: look, seed, size, day), in its place among the others ([entered]).
     */
    private class Away(val entered: Long, val entry: String, val down: Boolean)

    private val away = ArrayList<Away>()

    /**
     * Now and then one swimming out of sight past the screen's side goes on into the rest of the water and one from
     * there comes back in its place, so that every one of very many is seen in time, while no more than [ACTIVE_MOST]
     * cost anything a step.
     */
    private fun turnAbout(h: Float) {
        if (away.isEmpty()) return
        turnIn -= h
        if (turnIn > 0f) return
        turnIn = TURN_ABOUT_EVERY
        val from = random.nextInt(max(1, fish.size))
        for (k in fish.indices) {
            val i = (from + k) % fish.size
            val f = fish[i]
            if (f.where != Where.Water || f.guest || f.bask != 0 || f.goingDown || line.contains(f)) continue
            val reach = f.length * 1.3f + 20f
            if (f.x > -reach && f.x < width + reach) continue
            val a = away.removeAt(random.nextInt(away.size))
            away += Away(f.entered, entryOf(f), f.cameDown)
            val bits = a.entry.split(':') + (if (a.down) listOf(DOWN_MARK) else emptyList())
            val g = fishOf(bits, a.entered)
            g.x = f.x
            g.y = f.y
            g.heading = f.heading
            placed(g)
            fish[i] = g
            return
        }
    }

    private var turnIn = TURN_ABOUT_EVERY

    /** Those who live here, swimming or out in the rest of the water, [except] one. */
    private fun homes(except: Fish? = null): Int = fish.count { it !== except && it.where == Where.Water && !it.guest } + away.size

    /**
     * The fish in the water, those who have been there longest first, each with the day it was let go and a guest
     * marked as one ([GUEST_MARK]); never how many were ever let go.
     */
    fun kept(): String {
        val rows = ArrayList<Pair<Long, String>>(fish.size + away.size)
        val full = homes() >= place.room
        for (f in fish) {
            if (f.where != Where.Water && f.where != Where.Air) continue
            // One still in the air over water already full is a guest, as it will be when it lands.
            val mark = when {
                f.guest || (f.where == Where.Air && full) -> ":$GUEST_MARK"
                f.cameDown -> ":$DOWN_MARK"
                else -> ""
            }
            rows += (if (f.where == Where.Air) Long.MAX_VALUE else f.entered) to entryOf(f) + mark
        }
        for (a in away) rows += a.entered to a.entry + (if (a.down) ":$DOWN_MARK" else "")
        rows.sortBy { it.first }
        return rows.joinToString(",") { it.second }
    }

    /** Whether one who came down from above is here and not yet met: the page has them come to meet the user. */
    val meets: Boolean get() = fish.any { it.cameDown && it.where == Where.Water } || away.any { it.down }

    private fun entryOf(f: Fish): String =
        "${f.look.key}:${f.seed}:${kotlin.math.round(f.size * 100).toInt()}:${if (f.born == Fish.UNBORN) today else f.born}"

    /** Creatures let go and kept since this was last asked, toward the places further off; one only tried is not. */
    fun drainReleased(): Int = released.also { released = 0 }

    /** Whether the water's fish have changed since this was last asked. */
    fun takeChanged(): Boolean = changed.also { changed = false }

    /** How many fish have met the water since this was last asked, for a sound and a touch under the finger. */
    fun drainSplashes(): Int = splashes.also { splashes = 0 }

    fun onPail(x: Float, y: Float): Boolean = hypot(x - pailX, y - pailY) <= PAIL_RADIUS + 10f

    fun onJar(x: Float, y: Float): Boolean = hypot(x - jarX, y - jarY) <= JAR_RADIUS + 12f

    /** The stall, awning to feet, with room round it for a finger. */
    fun onStall(x: Float, y: Float): Boolean = bank > 0f && abs(x - stallX) <= STALL_REACH && y in stallY - STALL_TALL..stallY + 8f

    /** The boat, bow to stake, with room round it for a finger; only while the bank is there. */
    fun onBoat(x: Float, y: Float): Boolean =
        bank > 0f && x in boatX - BOAT_REACH_LEFT..boatX + BOAT_REACH_RIGHT && y in boatY - BOAT_REACH_UP..boatY + BOAT_REACH_DOWN

    /** The middle of the stall, for what opens out of it. */
    val stallMiddleY: Float get() = stallY - STALL_TALL / 2f

    /**
     * The one [kept] wrote as [entry] goes on out of this water, seen to go round before the pail and out by the gate:
     * to be the first of a water just opened below. Whether it was here.
     */
    fun sendOn(entry: String): Boolean {
        val f = fish.firstOrNull { it.where == Where.Water && !it.guest && entryOf(it) == entry }
        if (f == null) {
            // Out of sight in the rest of the water, it simply goes on from there.
            val a = away.firstOrNull { it.entry == entry } ?: return false
            away.remove(a)
            changed = true
            return true
        }
        goOn(f)
        return true
    }

    /** A pinch of food from the jar, thrown a little way out onto the water. */
    fun toss() {
        feed(
            (jarX + 30f + random.nextFloat() * 70f).coerceIn(MARGIN, width - MARGIN),
            waterFoot - 50f - random.nextFloat() * 70f,
        )
    }

    /**
     * A pinch of food let go at ([x], [y]): the fish near come to it. Nothing is counted, and no one is ever hungry.
     * Those meeting the user at the bank leave off to eat, as the food is what the user came with.
     */
    fun feed(x: Float, y: Float) {
        if (y >= waterFoot - 8f) return
        if (doing == Doing.Welcome) endTogether()
        // Nothing swims under "remove animations": the guest nearest the food has it, and may stay.
        if (still) {
            fish.filter { it.where == Where.Water && it.guest && it.kind.eats }.minByOrNull { hypot(it.x - x, it.y - y) }?.let { f ->
                f.full = min(1f, f.full + FULL_BITE)
                f.fedAgo = 0f
                bond(f)
            }
            return
        }
        drop(x, y, pinchFor(x, y))
    }

    /**
     * How many pellets a pinch holds: always the same (the user, 11-28: 「魚食固定不要把魚的數量來定」), so that with
     * many fish they crowd and jostle for it, and another pinch is the hand's own choice.
     */
    @Suppress("UNUSED_PARAMETER")
    private fun pinchFor(x: Float, y: Float): Int = PINCH

    /** [k] pellets let go at ([x], [y]), falling one after another. */
    private fun drop(x: Float, y: Float, k: Int) {
        repeat(k) { i ->
            if (pellets.size >= MAX_PELLETS) pellets.removeAt(0)
            val a = random.nextFloat() * TAU
            val r = 4f + random.nextFloat() * 18f
            // One after another, as a pinch falls; never past the water's sides, nor dry on the stone.
            val p = Pellet((x + cos(a) * r).coerceIn(FOOD_EDGE, max(FOOD_EDGE, width - FOOD_EDGE)), y + sin(a) * r, if (still) 0f else -i * 0.05f)
            offStone(p)
            pellets += p
        }
        ring(x, y, 24f)
    }

    /**
     * Food held on a fingertip resting on the water (the user, 11-27: 「在手心喂食」): what is left of the pinch, and
     * where. It is a resting finger as well, so all come towards it; those bold enough (at home some while, or bold by
     * nature and just fed) come right up and take it a pellet at a time, each felt under the finger, while one new to
     * the water keeps a little off. Nothing is counted; eating from the hand is eating, as the guest who does it stays.
     */
    var handLeft = 0
        private set
    var handX = 0f
        private set
    var handY = 0f
        private set

    /** A pinch carried from the jar and held still over the water at ([x], [y]): whether it is now held there. */
    fun handOpen(x: Float, y: Float): Boolean {
        if (still || y >= waterFoot - 8f) return false
        if (doing == Doing.Welcome) endTogether()
        handLeft = pinchFor(x, y)
        handTo(x, y)
        ring(handX, handY, 18f)
        return true
    }

    /** The hand moved, its food with it, kept over the water. */
    fun handTo(x: Float, y: Float) {
        handX = x.coerceIn(FOOD_EDGE, max(FOOD_EDGE, width - FOOD_EDGE))
        handY = y.coerceIn(TOP, waterFoot - 10f)
        hold(handX, handY)
    }

    /** The hand lifted: whatever is left in it is let go there on the water. */
    fun handEnd() {
        holdEnd()
        if (handLeft > 0) drop(handX, handY, handLeft)
        handLeft = 0
    }

    /** Food that falls on the stone, or is carried onto it, slips off into the water at its foot, where a mouth reaches. */
    private fun offStone(p: Pellet) {
        val st = stone ?: return
        if (!st.holds(p.x, p.y, FOOD_OFF_STONE)) return
        val a = atan2((p.y - st.y) / (st.ry + FOOD_OFF_STONE), (p.x - st.x) / (st.rx + FOOD_OFF_STONE))
        p.x = st.x + cos(a) * (st.rx + FOOD_OFF_STONE + 0.5f)
        p.y = st.y + sin(a) * (st.ry + FOOD_OFF_STONE + 0.5f)
    }

    /** A tap at ([x], [y]): the pail lets one fish go, a leaf rocks, the water rings and the fish near start away. */
    fun tap(x: Float, y: Float): Touched {
        for (b in swallows) {
            if (hypot(b.x - x, b.y - y) < SWALLOW_SHIES) {
                b.turn = if (angleTo(b.heading, atan2(y - b.y, x - b.x)) > 0f) -2.4f else 2.4f
                b.speed = SWALLOW_SPEED * 1.4f
            }
        }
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

    /**
     * The day's first opening, or the user back after hours away: those at home in the water come to the bank before
     * the pail and lie there in an arc, facing the user, a few seconds, then go about again. Whoever is not yet at home
     * goes on as it was. Nothing is said.
     */
    fun welcome() {
        if (still || !place.keepsCreatures) return
        // (Of very many, those nearest the pail come, and any come down from above.)
        val come = fish.filter { it.where == Where.Water && !it.guest && it.kind != Kind.Snail && it.bask != 2 && (it.tame >= WELCOME_TAME || it.cameDown) }
            .sortedBy { if (it.cameDown) -1f else hypot(it.x - pailX, it.y - pailY) }
            .take(WELCOME_MOST)
        if (come.isEmpty()) return
        endTogether()
        // No one is given a place to be: each comes in to the fan of water before the pail, keeping its own side of
        // it, and settles where it finds room (`aimAt`), the room they keep from one another laying them out in rows
        // as the fan fills. One come down from the water above keeps to the middle, nearest the pail where the user
        // stands: it knows them, so it comes in first and the rest make room.
        val order = come.sortedWith(compareBy({ if (it.cameDown) 0 else 1 }, { hypot(it.x - pailX, it.y - waterFoot) }))
        for (f in order) f.arrived = false
        begin(Doing.Welcome, order)
    }

    /**
     * The day's fifteen let go: the water's fish fall in one behind another, the one who has lived there longest at
     * their head, and go once round the water, then about again. Once a day; the page says when.
     */
    fun circleRound() {
        if (still || !place.keepsCreatures) return
        // (Of very many, the eldest of those in sight or near it.)
        val all = fish.filter { it.where == Where.Water && it.kind != Kind.Snail && it.bask != 2 && it.x > -ROUND_NEAR && it.x < width + ROUND_NEAR }
            .sortedBy { it.entered }
            .take(ROUND_MOST)
        if (all.size < 2) return
        val st = stone
        val top = max(TOP + 30f, if (st != null) st.y + st.ry + 34f else 0f)
        val bottom = waterFoot - FOOT_MARGIN - 30f
        if (bottom - top < 80f) return
        val lead = all.first()
        val rx = width * 0.32f
        roundOn(width / 2f, (top + bottom) / 2f, rx, min((bottom - top) / 2f, rx * ROUND_TALL), lead.x, lead.y, lead.heading)
        begin(Doing.Round, all)
    }

    /** The way round: an oval, the leader starting where it is on it and going the way it faces. */
    private fun roundOn(cx: Float, cy: Float, rx: Float, ry: Float, fromX: Float, fromY: Float, heading: Float) {
        roundX = cx
        roundY = cy
        roundRx = rx
        roundRy = ry
        roundA = atan2((fromY - cy) / ry, (fromX - cx) / rx)
        // Which way round it already faces: anticlockwise on the page or not.
        val tx = -sin(roundA) * rx
        val ty = cos(roundA) * ry
        roundWay = if (cos(heading) * tx + sin(heading) * ty >= 0f) 1f else -1f
        roundGone = 0f
    }

    private fun begin(what: Doing, who: List<Fish>) {
        endTogether()
        line.clear()
        line.addAll(who)
        doing = what
        doingFor = 0f
        arrivedAt = -1f
        // The slowest sets the pace of a round, hurrying a little, so that none falls out of it; and however many there
        // are, they fill at most three quarters of the way round, so that the line never closes on itself.
        roundPace = ((who.minOfOrNull { it.kind.cruise } ?: ROUND_SPEED) * 3.2f).coerceIn(ROUND_SLOWEST, ROUND_SPEED)
        // The room each keeps behind the one ahead of it, counting its own body in: going round, however many there
        // are, the line fills at most three quarters of the way round, so that it never closes on itself.
        val way = TAU * sqrt((roundRx * roundRx + roundRy * roundRy) / 2f)
        val bodies = who.map { it.length }.average().toFloat() * 0.5f
        chainGap = if (what == Doing.Round) (ROUND_FILLS * way / who.size.coerceAtLeast(1) - bodies).coerceIn(CHAIN_LEAST, ROUND_GAP) else FOLLOW_GAP
        // How far back along that way each of them keeps: the room it leaves, with the bodies before it counted in.
        // They follow the way itself and not one another's noses: each aiming at a point behind the one ahead, along
        // the way that one happened to be facing, the line cut every corner wide and the room between them never
        // closed (measured 12-06: a round settled at two bodies apart and swung like an accordion).
        var back = 0f
        for ((i, f) in who.withIndex()) {
            if (i > 0) back += chainGap + (who[i - 1].length + f.length) * 0.5f
            f.lineBack = back
        }
        for (f in who) {
            f.rest = 0f
            f.linger = 0f
        }
    }

    /** What they were doing together is over: each goes about its own way again, a little quickly at first. */
    private fun endTogether() {
        if (doing == Doing.None) return
        for (f in line) {
            if (f.where != Where.Water) continue
            f.think = 0.2f + random.nextFloat() * 0.5f
            f.turn = (random.nextFloat() * 2f - 1f) * WANDER * 2f
        }
        line.clear()
        doing = Doing.None
        leading = false
        trailN = 0
    }

    private fun together(h: Float) {
        if (doing == Doing.None) return
        doingFor += h
        line.removeAll { it.where != Where.Water }
        if (line.isEmpty()) {
            endTogether()
            return
        }
        when (doing) {
            Doing.Welcome -> {
                if (arrivedAt < 0f && line.all { it.arrived }) arrivedAt = doingFor
                if ((arrivedAt >= 0f && doingFor - arrivedAt > WELCOME_HOLD) || doingFor > WELCOME_LONGEST) endTogether()
            }
            Doing.Round -> {
                val r = sqrt((roundRx * roundRx + roundRy * roundRy) / 2f)
                // Slowly at first, while they find their places behind one another.
                val da = roundPace * (0.15f + 0.85f * smooth(doingFor / ROUND_GATHER)) / r * h
                roundA += roundWay * da
                roundGone += da
                // Once round for the one at the head, and a little on, so that those behind come round with it.
                if (roundGone > TAU + ROUND_ON || doingFor > ROUND_LONGEST) endTogether()
            }
            Doing.Follow -> {
                // A few more fall in as the finger passes them.
                if (leading) {
                    joinBeat += h
                    if (joinBeat >= JOIN_EVERY && line.size < FOLLOW_MOST && trailN > 0) {
                        joinBeat = 0f
                        val hx = trail[(trailN - 1) * 2]
                        val hy = trail[(trailN - 1) * 2 + 1]
                        fish.firstOrNull { it.where == Where.Water && it !in line && follows(it) && hypot(it.x - hx, it.y - hy) < FOLLOW_JOIN }?.let { line += it }
                    }
                }
                if (!leading && doingFor - ledOff > FOLLOW_AFTER) endTogether()
            }
            Doing.None -> Unit
        }
    }

    /**
     * What the [i]th in the line is making for now, into [aimX] and [aimY], and how fast that is itself going, into
     * [aimPace]. One behind another, each keeps to the water just behind the one ahead of it (`behind`) rather than to
     * a place worked out for it, so that a line of them holds together by swimming: it stretches when the one ahead
     * hurries and closes up when it slows, as a line of carp behind a hand does.
     */
    private var aimX = 0f
    private var aimY = 0f
    private var aimPace = 0f

    /** How much faster than what it follows it may swim to close a gap: a line closes steadily, it does not lurch. */
    private var aimCatch = Float.MAX_VALUE

    private fun aimAt(i: Int) {
        when (doing) {
            Doing.Welcome -> {
                // The fan of water before the pail: it comes in along the way it already lies from the pail, keeping
                // its own side, and stops at the fan's own distance; the rows further out as the fan fills. Those
                // nearest came in first, so they are the inner row, and the room they keep from one another spreads
                // them along it.
                val f = line[i]
                val cy = waterFoot + WELCOME_BANK
                val mid = -HALF_PI
                // Above the bank only, and not along it: the fan's own spread, with the one come down in its middle.
                val a = if (f.cameDown) mid else atan2(f.y - cy, f.x - pailX)
                    .coerceIn(-PI.toFloat() + WELCOME_SPREAD, -WELCOME_SPREAD)
                // One come down from the water above comes in closer than the fan: right up before the user.
                val r = if (f.cameDown) WELCOME_RADIUS * WELCOME_KNOWN else WELCOME_RADIUS + (i / WELCOME_ROW) * WELCOME_ROW_GAP
                aimX = (pailX + cos(a) * r).coerceIn(MARGIN, max(MARGIN, width - MARGIN))
                aimY = (cy + sin(a) * r).coerceIn(TOP + 20f, max(TOP + 20f, waterFoot - FOOT_MARGIN - 8f))
                aimPace = 0f
                aimCatch = Float.MAX_VALUE
            }
            Doing.Round -> {
                // The way round itself, which goes on at its own pace: the one at the head where it has got to, and
                // each of the others its own room back along the same oval, so the line keeps to the way.
                val r = sqrt((roundRx * roundRx + roundRy * roundRy) / 2f)
                val a = roundA - roundWay * line[i].lineBack / max(r, 1f)
                aimX = roundX + cos(a) * roundRx
                aimY = roundY + sin(a) * roundRy
                aimPace = roundPace
                aimCatch = if (i == 0) Float.MAX_VALUE else CHAIN_CATCH
            }
            Doing.Follow -> {
                // So far back along where the finger has been, at the pace the finger is going; where it has not been
                // that far yet, the ones at the end of the line follow the one ahead of them until it has.
                aimPace = ledPace
                aimCatch = if (i == 0) Float.MAX_VALUE else CHAIN_CATCH
                if (!backAlong(FOLLOW_NEAR + line[i].lineBack) && i > 0) behind(i)
            }
            Doing.None -> Unit
        }
    }

    /**
     * The water so far back along where the finger has been; false where the finger has not been that far, the aim
     * then standing at the oldest of its way.
     */
    private fun backAlong(from: Float): Boolean {
        if (trailN <= 0) return false
        var back = from
        var k = trailN - 1
        aimX = trail[k * 2]
        aimY = trail[k * 2 + 1]
        while (k > 0) {
            val px = trail[(k - 1) * 2]
            val py = trail[(k - 1) * 2 + 1]
            val seg = hypot(aimX - px, aimY - py)
            if (seg >= back) {
                aimX += (px - aimX) * back / seg
                aimY += (py - aimY) * back / seg
                return true
            }
            back -= seg
            aimX = px
            aimY = py
            k--
        }
        return false
    }

    /** The water just behind the one ahead of it in the line, and the pace that one is going. */
    private fun behind(i: Int) {
        val ahead = line[i - 1]
        val back = ahead.length * 0.5f + chainGap
        aimX = ahead.x - cos(ahead.heading) * back
        aimY = ahead.y - sin(ahead.heading) * back
        aimPace = if (ahead.paced > 0f) ahead.paced else ahead.speed
        aimCatch = CHAIN_CATCH
    }

    /** Whether [f] follows a finger: at home in the water, or bold for a while after eating from the hand. */
    private fun follows(f: Fish): Boolean =
        f.kind != Kind.Snail && f.bask != 2 && (f.tame >= FOLLOW_TAME || f.fedAgo < FED_FOLLOWS)

    private fun boldOf(f: Fish): Float {
        val base = max(f.tame, if (f.fedAgo < FED_FOLLOWS) FED_BOLD else 0f)
        val nature = when (f.temper) {
            Temper.Bold -> TEMPER_SWAY
            Temper.Shy -> -TEMPER_SWAY
            else -> 0f
        }
        return (base + nature).coerceIn(0f, 1f)
    }

    /**
     * A finger drawn through the water, at each move. Drawn slowly, those at home in the water (and any just fed from
     * the hand) fall in behind it one after another, and a whole ring drawn has them go round it once; drawn quickly, it
     * leaves a wake and those it passes close to start away, as it always did. How fast is reckoned on the stage's own
     * time, so nothing here reads a clock.
     */
    fun stroke(x: Float, y: Float) {
        if (y >= waterFoot) return
        if (!strokeOn) {
            strokeOn = true
            strokeKnown = false
            strokeFast = false
            strokeX = x
            strokeY = y
            strokeT = time
            ledPace = 0f
            wakeX = x
            wakeY = y
            looped = false
            return
        }
        val dt = time - strokeT
        if (dt >= SPEED_SAMPLE) {
            val went = hypot(x - strokeX, y - strokeY) / dt
            strokeFast = went > LEAD_FASTEST
            strokeKnown = true
            // How fast it is drawn: the one at the head of the line swims at that pace and so keeps its distance
            // behind it, instead of being pulled along by how far behind it has fallen.
            ledPace += (went - ledPace) * 0.5f
            strokeX = x
            strokeY = y
            strokeT = time
        }
        if (hypot(x - wakeX, y - wakeY) > WAKE_EVERY) {
            wakeX = x
            wakeY = y
            if (strokeFast) {
                stir(x, y)
            } else {
                ring(x, y, 15f)
            }
        }
        if (strokeFast) {
            // Quickly: those following scatter as the rest do.
            if (doing == Doing.Follow) endTogether()
            return
        }
        if (strokeKnown) lead(x, y)
    }

    fun strokeEnd() {
        strokeOn = false
        ledPace = 0f
        if (doing == Doing.Follow && leading) {
            leading = false
            ledOff = doingFor
        }
    }

    private fun lead(x: Float, y: Float) {
        if (still || looped || doing == Doing.Round) return
        if (doing != Doing.Follow) {
            val near = fish.filter { it.where == Where.Water && follows(it) && hypot(it.x - x, it.y - y) < FOLLOW_REACH }
                .sortedBy { hypot(it.x - x, it.y - y) }
                .take(FOLLOW_MOST)
            if (near.isEmpty()) return
            begin(Doing.Follow, near)
            trailN = 0
            loopTurn = 0f
            loopWas = Float.NaN
            loopMinX = x
            loopMaxX = x
            loopMinY = y
            loopMaxY = y
            joinBeat = 0f
            push(x, y)
        }
        leading = true
        if (trailN > 0) {
            val lx = trail[(trailN - 1) * 2]
            val ly = trail[(trailN - 1) * 2 + 1]
            if (hypot(x - lx, y - ly) < TRAIL_STEP) return
            val a = atan2(y - ly, x - lx)
            if (!loopWas.isNaN()) loopTurn += wrap(a - loopWas)
            loopWas = a
        }
        push(x, y)
        loopMinX = min(loopMinX, x)
        loopMaxX = max(loopMaxX, x)
        loopMinY = min(loopMinY, y)
        loopMaxY = max(loopMaxY, y)
        // A whole ring drawn: they go round it once, the way it was drawn, and the finger leads no more this time.
        if (abs(loopTurn) >= LOOP_TURN && loopMaxX - loopMinX > LOOP_SIZE && loopMaxY - loopMinY > LOOP_SIZE) {
            looped = true
            val who = ArrayList(line)
            val cx = (loopMinX + loopMaxX) / 2f
            val cy = (loopMinY + loopMaxY) / 2f
            val rx = ((loopMaxX - loopMinX) / 2f).coerceIn(LOOP_SIZE / 2f, width * 0.42f)
            val ry = ((loopMaxY - loopMinY) / 2f).coerceIn(LOOP_SIZE / 2f, (waterFoot - TOP) * 0.42f)
            val first = who.first()
            roundOn(cx.coerceIn(MARGIN + rx, max(MARGIN + rx, width - MARGIN - rx)), cy.coerceIn(TOP + ry, max(TOP + ry, waterFoot - FOOT_MARGIN - ry)), rx, ry, first.x, first.y, first.heading)
            // The way the ring was drawn.
            roundWay = if (loopTurn > 0f) 1f else -1f
            begin(Doing.Round, who)
        }
    }

    private fun push(x: Float, y: Float) {
        if (trailN == TRAIL_MOST) {
            System.arraycopy(trail, 2, trail, 0, (TRAIL_MOST - 1) * 2)
            trailN--
        }
        trail[trailN * 2] = x
        trail[trailN * 2 + 1] = y
        trailN++
    }

    /**
     * How far the frame being drawn lies between the last two steps, 0 to 1: what is drawn is drawn there (`wasX` …),
     * so that motion is even whatever the screen's rate.
     */
    val blend: Float get() = if (still) 1f else (left / STEP).coerceIn(0f, 1f)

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
        for (f in fish) {
            f.wasX = f.x
            f.wasY = f.y
            f.wasHeading = f.heading
            f.wasPhase = f.phase
            f.wasBend = f.bend
            f.wasSweep = f.sweep
        }
        if (jarNudge > 0f) jarNudge = max(0f, jarNudge - h * 0.9f)
        if (boatNudge > 0f) boatNudge = max(0f, boatNudge - h * 0.7f)
        if (stallNudge > 0f) stallNudge = max(0f, stallNudge - h * 0.55f)
        guide(h)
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
        signs(h)
        for (fl in fireflies) glow(fl, h)
        frog?.let { hop(it, h) }
        for (l in leaves) if (l.hasDrop) roll(l, h)
        if (marks.isNotEmpty()) {
            for (m in marks) m.age += h
            marks.removeAll { it.age >= MARK_SECONDS }
        }
        if (holding) holdFor += h
        if (ice > 0f && sign != Sign.ThickIce) {
            ice = max(0f, ice - h / (if (sign == Sign.Thaw) ICE_MELTS * 0.5f else ICE_MELTS))
            for (c in cracks) if (c.age < 1f) c.age = min(1f, c.age + h / CRACK_SECONDS)
            if (ice == 0f) cracks.clear()
        }
        val flow = place.flow + tiltX * TILT_DRIFT * 0.6f
        val sink = tiltY * TILT_DRIFT * 0.6f
        if (pellets.isNotEmpty()) {
            // Running water carries what floats off the page; still water keeps it where a mouth can reach.
            val farthest = if (place.flow > 0f) Float.MAX_VALUE else max(FOOD_EDGE, width - FOOD_EDGE)
            for (p in pellets) {
                p.age += h
                p.x = (p.x + flow * h).coerceIn(FOOD_EDGE, farthest)
                p.y = (p.y + sink * h).coerceIn(TOP, waterFoot - FOOT_MARGIN * 0.5f)
                offStone(p)
            }
            pellets.removeAll { it.age >= PELLET_SECONDS || it.x > width + 2f }
        }
        drift(h, flow)
        if (holding) {
            holdBeat += h
            if (holdBeat >= HOLD_RING_EVERY) {
                holdBeat = 0f
                ring(holdX, holdY, 26f)
            }
        }
        together(h)
        turnAbout(h)
        layGrid()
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
    /** The fingertip shown once: resting, drawn slowly away, lifted. See [guideWanted]. */
    private fun guide(h: Float) {
        if (still) return
        idleFor += h
        if (guideT < 0f) {
            if (!guideWanted || idleFor < GUIDE_IDLE || doing != Doing.None || holding || strokeOn || bank <= 0f) return
            val who = fish.filter { it.where == Where.Water && follows(it) }
            if (who.size < GUIDE_FEWEST) return
            // Among those that can follow, kept clear of the sides, the bank and the bar, with room to draw away.
            val left = MARGIN + 50f
            val right = max(left, width - MARGIN - 50f)
            val top = TOP + 90f
            val foot = max(top, waterFoot - 150f)
            guideFromX = who.map { it.x }.average().toFloat().coerceIn(left, right)
            guideFromY = who.map { it.y }.average().toFloat().coerceIn(top, foot)
            // Drawn toward the wider side of the water.
            guideWay = if (guideFromX < width / 2f) 1f else -1f
            guideX = guideFromX
            guideY = guideFromY
            guideT = 0f
            guideWanted = false
            onGuide?.invoke()
        }
        guideT += h
        val drawn = guideT - GUIDE_REST
        when {
            guideT < GUIDE_REST -> {
                hold(guideX, guideY)
                guideShown = min(1f, guideT / GUIDE_FADE)
            }
            drawn < GUIDE_DRAW -> {
                if (holding) holdEnd()
                val u = drawn / GUIDE_DRAW
                val e = u * u * (3f - 2f * u)
                val reach = min(GUIDE_LENGTH, width - 2f * MARGIN - 80f)
                guideX = (guideFromX + guideWay * reach * e).coerceIn(MARGIN, width - MARGIN)
                guideY = guideFromY - sin(e * PI.toFloat()) * GUIDE_BOW
                guideShown = 1f
                stroke(guideX, guideY)
            }
            drawn < GUIDE_DRAW + GUIDE_FADE -> {
                if (strokeOn) strokeEnd()
                guideShown = 1f - (drawn - GUIDE_DRAW) / GUIDE_FADE
            }
            else -> {
                guideT = -1f
                guideShown = 0f
            }
        }
    }

    private fun weather(h: Float) {
        nextWeather -= h
        if (nextWeather <= 0f) {
            val wet = sign == Sign.Showers || sign == Sign.Rainbow
            if (rainTo > 0f) {
                rainTo = 0f
                nextWeather = if (wet) 60f + random.nextFloat() * 90f else 150f + random.nextFloat() * 240f
                if (sign == Sign.Rainbow && !night && !dusk) rainbowFor = RAINBOW_STAYS
            } else if (place != Place.Jewel && season != Season.Winter && random.nextFloat() < (if (wet) SHOWER_CHANCE * 2.5f else SHOWER_CHANCE)) {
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
        val peach = sign == Sign.Peach
        if (petals) {
            nextPetal -= h
            if (nextPetal <= 0f) {
                nextPetal = if (dawn || jewel || peach) 5f + random.nextFloat() * 7f else 12f + random.nextFloat() * 12f
                if (floaters.count { !it.autumn } < (if (peach) MAX_PETALS + 4 else MAX_PETALS)) {
                    if (peach) seen(Sign.Peach)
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
        f.tailHeading = f.heading
        f.turnRate = 0f
        // A turtle stops a moment and looks back at the pail before it goes.
        f.linger = if (f.kind.shelled && !still) TURTLE_LOOKS_BACK else 0f
        splashes++
        changed = true
        released++
        if (!still) {
            ring(x, y, 52f)
            ripples += Ripple(x, y, 34f, -0.16f)
            // One let go is met: a few of those who live here and are near enough come over to look at the newcomer
            // and then go about again, as fish in a pond do (nothing is counted or said of it).
            if (doing == Doing.None) {
                var met = 0
                for (o in fish) {
                    if (met >= MEET_MOST) break
                    if (o === f || o.where != Where.Water || o.kind == Kind.Snail || o.bask != 0) continue
                    if (o.temper == Temper.Shy || o.lookFor > 0f || o.dart > 0f) continue
                    if (hypot(o.x - x, o.y - y) > MEET_REACH || boldOf(o) < MEET_BOLD) continue
                    o.lookX = x
                    o.lookY = y
                    o.lookFor = MEET_LOOKS
                    met++
                }
            }
        }
        // Water already full of those who live there: it is a guest, swims a while and goes on to the wide water.
        if (homes(except = f) >= place.room) {
            f.guest = true
            f.stays = GUEST_STAYS * (0.85f + random.nextFloat() * 0.3f)
            // So many guests at once, and the first of them goes on first.
            val guests = fish.filter { it.where == Where.Water && it.guest }
            if (guests.size > MAX_GUESTS) guests.minByOrNull { it.entered }?.let { goOn(it) }
        } else {
            f.guest = false
        }
    }

    /**
     * Off out of this water: once round before the pail, where the user stands, then out by the gate with a look back.
     * [down]: one who had lived here longest, going on downstream to make room (the page carries it to the water below).
     */
    private fun goOn(f: Fish, down: Boolean = false) {
        changed = true
        if (down) wentDown += entryOf(f)
        f.goingDown = down
        f.seenOff = false
        line.remove(f)
        if (still) {
            fish.remove(f)
            return
        }
        if (f.bask == 2) slideOff(f)
        f.where = Where.Leaving
        f.bask = 0
        f.t = -1f
        f.rest = 0f
        f.linger = 0f
        f.twirl = 0f
        // A snail cannot go round; it simply makes its slow way out.
        f.bow = if (f.kind == Kind.Snail) 0f else TAU
        f.bowWay = if (f.x < pailX) -1f else 1f
        f.bowAt = Float.NaN
        f.bowFor = 0f
    }

    /**
     * A guest has come to the user's hand (eaten what was thrown, or nibbled the resting finger): the first of a day to
     * do so stays, with a small turn on the spot, and the one who has lived here longest goes on downstream to make
     * room. A goldfish keeps to the small pond, so another goes first; with none but goldfish to go, no one stays.
     */
    private fun bond(f: Fish) {
        if (!f.guest || stayedToday || f.where != Where.Water) return
        // The eldest, swimming or out in the rest of the water, who is not a goldfish.
        var eldest: Fish? = null
        var eldestAway: Away? = null
        if (homes(except = f) >= place.room) {
            eldest = fish.filter { it !== f && it.where == Where.Water && !it.guest && it.kind != Kind.Goldfish }.minByOrNull { it.entered }
            eldestAway = away.filter { FishLook.of(it.entry.substringBefore(':'))?.kind != Kind.Goldfish }.minByOrNull { it.entered }
            if (eldestAway != null && eldest != null && eldest.entered < eldestAway.entered) eldestAway = null
            if (eldestAway != null) eldest = null
            if (eldest == null && eldestAway == null) return
        }
        f.guest = false
        f.stays = 0f
        stayedToday = true
        stayedNow = true
        changed = true
        f.twirl = TWIRL_SECONDS
        f.twirlWay = if (random.nextBoolean()) 1f else -1f
        ring(f.x, f.y, 20f)
        eldest?.let { goOn(it, down = true) }
        // Out of sight, it goes on downstream from where it is.
        eldestAway?.let {
            away.remove(it)
            wentDown += it.entry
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
            // Food come down near it brings it off the stone too.
            val food = f.full < FULL_ENOUGH && pellets.any { it.shown && hypot(it.x - f.x, it.y - f.y) < BASK_SEES_FOOD }
            if (f.rest <= 0f || night || rain > 0.2f || food) slideOff(f)
            return
        }
        if (f.full > 0f) f.full = max(0f, f.full - h / FULL_FADES)
        if (f.fedAgo < FED_LONG_AGO) f.fedAgo += h
        val ahead = if (doing != Doing.None) line.indexOf(f) else -1
        // How readily it comes to the user: as at home as its days have made it, or bold for a while after eating.
        val bold = boldOf(f)
        // A guest's while in the water runs on, except while the fish are doing something together.
        if (f.guest && ahead < 0) {
            f.stays -= h
            if (f.stays <= 0f) {
                goOn(f)
                return
            }
        }
        f.think -= h
        if (f.tucked > 0f) f.tucked = max(0f, f.tucked - h)
        if (f.glideFor > 0f) f.glideFor = max(0f, f.glideFor - h)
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
            // Its nature: a shy one goes to lie under a leaf now and then; a curious one to look at what floats near.
            if (f.temper == Temper.Shy && f.hide <= 0f && leaves.isNotEmpty() && random.nextFloat() < SHY_HIDES) {
                f.hideLeaf = leaves.indices.minBy { hypot(leaves[it].x - f.x, leaves[it].y - f.y) }
                f.hide = HIDE_SECONDS * (0.6f + random.nextFloat() * 0.8f)
            }
            if (f.temper == Temper.Curious && f.lookFor <= 0f && floaters.isNotEmpty() && random.nextFloat() < CURIOUS_WANDERS) {
                floaters.minByOrNull { hypot(it.x - f.x, it.y - f.y) }?.takeIf { hypot(it.x - f.x, it.y - f.y) < CURIOUS_SEES }?.let {
                    f.lookX = it.x
                    f.lookY = it.y
                    f.lookFor = CURIOUS_LOOKS
                }
            }
            // A pond turtle in the sun now and then makes for the stone, if no other is on it.
            if (kind == Kind.Turtle && f.bask == 0 && canBask(f) && random.nextFloat() < BASK_CHANCE) f.bask = 1
            // Up and down as it likes: in winter keeping low, where the water is warmest; rain brings them up to look.
            f.deepTo = when {
                kind == Kind.Snail || kind == Kind.Loach -> 1f
                season == Season.Winter -> 0.7f + random.nextFloat() * 0.3f
                rain > 0.3f -> random.nextFloat() * 0.35f
                else -> 0.15f + random.nextFloat() * 0.65f
            }
            // 魚陟負冰: the water warming, they come up from the deep to just under the last of the ice.
            if (sign == Sign.UnderIce && kind != Kind.Snail && kind != Kind.Loach) f.deepTo = random.nextFloat() * 0.2f
            // An easy one goes slower, and now and then lingers on the bed.
            if (f.temper == Temper.Easy && kind != Kind.Snail) {
                f.cruise *= EASY_PACE
                if (f.rest <= 0f && random.nextFloat() < EASY_RESTS) {
                    f.rest = EASY_REST_SECONDS * (0.6f + random.nextFloat() * 0.8f)
                    f.deepTo = 0.85f
                }
            }
        }
        var want = f.turn
        var pace = if (night) f.cruise * NIGHT_PACE else f.cruise
        if (season == Season.Winter) pace *= WINTER_PACE
        // Full, it goes about a little lazily.
        pace *= 1f - FULL_SLOWS * f.full
        // In winter they keep together in the deep middle of the water, going slowly round there.
        if (season == Season.Winter && kind != Kind.Snail && f.rest <= 0f) {
            val wx = width * 0.5f
            val wy = waterFoot * 0.55f
            if (hypot(wx - f.x, wy - f.y) > WINTER_HUDDLE) want += angleTo(f.heading, atan2(wy - f.y, wx - f.x)) * 0.9f
        }
        var limit = if (kind == Kind.Snail || kind.shelled) MAX_TURN * 0.5f else MAX_TURN
        // A shy one making for its leaf, and lying under it a while.
        if (f.hide > 0f) {
            f.hide -= h
            val l = leaves.getOrNull(f.hideLeaf)
            if (l == null) {
                f.hide = 0f
            } else {
                f.rest = 0f
                if (hypot(l.x - f.x, l.y - f.y) > min(l.rx, l.ry) * 0.45f) {
                    want = angleTo(f.heading, atan2(l.y - f.y, l.x - f.x)) * 1.8f
                } else {
                    want *= 0.3f
                    pace = min(pace, 2.5f)
                }
            }
        }

        // Food on the water: the nearest within reach, and a mouthful once the head is at it.
        var eating = false
        // Food lying by the stone: it is gone right up to, not round.
        var byStone = false
        // Slowing quickly onto food close beside it, or swimming on from food behind it, minding the sides meanwhile;
        // and which way the food lies from its head.
        var braking = false
        var comingRound = false
        var foodWay = Float.NaN
        if (kind.eats && pellets.isNotEmpty() && f.dart <= 0f && f.full < FULL_ENOUGH && ahead < 0) {
            val hx = f.x + cos(f.heading) * f.length * 0.45f
            val hy = f.y + sin(f.heading) * f.length * 0.45f
            var best: Pellet? = null
            // Out of sight in the rest of the water, most come back for food however far it lies, at their own pace.
            var near = if (outOfSight(f) && comesBack(f)) Float.MAX_VALUE else FOOD_REACH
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
                // A turtle making for the stone would sooner eat.
                if (f.bask == 1) f.bask = 0
                byStone = stone?.holds(best.x, best.y, FOOD_BY_STONE) == true
                foodWay = atan2(best.y - hy, best.x - hx)
                if (near < MOUTH) {
                    pellets.remove(best)
                    ring(best.x, best.y, 14f)
                    f.full = min(1f, f.full + FULL_BITE)
                    f.fedAgo = 0f
                    bond(f)
                } else if (near > FOOD_REACH) {
                    want = angleTo(f.heading, atan2(best.y - hy, best.x - hx)) * 1.6f
                    pace = max(pace, kind.cruise * 1.5f)
                } else {
                    val off = angleTo(f.heading, atan2(best.y - hy, best.x - hx))
                    want = off * 2.6f
                    pace = max(pace, kind.cruise * if (kind.shelled) 1.6f else 2.2f)
                    limit = MAX_TURN * 1.6f
                    // Under its own body, behind its head, it swims on a little to come back round to it (turning on
                    // the spot would only swing its head round it); close by and off to one side, it slows to turn onto
                    // it. Either way it does not go round and round it.
                    val underBody = hypot(best.x - f.x, best.y - f.y) < f.length * 0.45f
                    if (f.comeRound <= 0f && underBody && cos(off) < FOOD_BEHIND) f.comeRound = COME_ROUND_SECONDS
                    if (f.comeRound > 0f) {
                        f.comeRound -= h
                        want = 0f
                        limit = MAX_TURN
                        comingRound = true
                    } else if (near < FOOD_SLOWS_IN) {
                        pace *= FOOD_SLOWEST + (1f - FOOD_SLOWEST) * max(0f, cos(off))
                        braking = true
                    }
                }
            }
        }
        // Food held on a fingertip: those bold enough come right up and take it, a pellet at a time.
        if (!eating && handLeft > 0 && kind.eats && f.full < FULL_ENOUGH && f.dart <= 0f && ahead < 0 && bold >= HAND_BOLD) {
            val hx = f.x + cos(f.heading) * f.length * 0.45f
            val hy = f.y + sin(f.heading) * f.length * 0.45f
            val d = hypot(handX - hx, handY - hy)
            val way = atan2(handY - hy, handX - hx)
            eating = true
            foodWay = way
            f.rest = 0f
            f.hide = 0f
            f.deepTo = 0.05f
            limit = MAX_TURN * 1.6f
            if (d < MOUTH + 6f) {
                want = angleTo(f.heading, way) * 1.2f
                pace = 1f
                braking = true
                if (f.fedAgo >= HAND_BITE_GAP) {
                    handLeft--
                    f.full = min(1f, f.full + FULL_BITE)
                    f.fedAgo = 0f
                    nibbles++
                    ring(handX, handY, 9f)
                    bond(f)
                }
            } else {
                want = angleTo(f.heading, way) * 2.4f
                pace = (d * 0.8f).coerceIn(3f, max(kind.cruise * 1.4f, 10f))
                braking = d < FOOD_SLOWS_IN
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
        // (Making for the stone, which stands near the far side, it is not turned back from that side; nor one making
        // for its place among the others, which is always in the water; nor one going after food, which floats to the
        // edges and the bank as well, and is gone right up to there: the water's own sides keep it in.)
        if (f.bask != 1 && ahead < 0 && (!eating || comingRound) && (aheadX < farLeft + MARGIN || aheadX > farRight - MARGIN || aheadY < TOP || aheadY > bottom)) {
            want = angleTo(f.heading, atan2((TOP + bottom) / 2f - f.y, width / 2f - f.x)) * 2.4f
        }
        // The stone stands out of the water: what swims goes round it, unless what it is after lies by it.
        if (st != null && f.bask != 1 && !byStone && st.holds(aheadX * 0.5f + f.x * 0.5f, aheadY * 0.5f + f.y * 0.5f, STONE_ROOM)) {
            want = angleTo(f.heading, atan2(f.y - st.y, f.x - st.x)) * 2.6f
        }

        // A finger resting on the water: come near, then slow and face it. A snail has its own business.
        // One new to the water keeps a little off and comes slowly; one at home comes close, and quickly.
        if (holding && f.dart <= 0f && !eating && kind != Kind.Snail && ahead < 0) {
            val d = hypot(holdX - f.x, holdY - f.y)
            if (outOfSight(f) && comesBack(f) && d >= GATHER_REACH) {
                // Out of sight, it comes back toward the finger slowly, and is let do the rest once in sight.
                want = angleTo(f.heading, atan2(holdY - f.y, holdX - f.x)) * 1.4f
                pace = max(pace, kind.cruise * 1.2f)
            } else if (d < GATHER_REACH * (0.7f + 0.3f * bold)) {
                val to = angleTo(f.heading, atan2(holdY - f.y, holdX - f.x))
                f.deepTo = 0.1f
                if (d > GATHER_RING * (1.7f - 0.7f * bold)) {
                    want = to * 2.2f
                    pace = f.kind.cruise * (1.1f + 0.6f * bold) * (if (season == Season.Winter) WINTER_PACE else 1f)
                } else {
                    want = to * 1.2f
                    pace = 1.5f
                }
            }
        }

        // A curious one going to look at what rang the water, or floats near; nosing at it once there.
        if (f.lookFor > 0f) {
            // Its curiosity is counted from when its fright is over, not from the ring.
            if (f.dart <= 0f) f.lookFor -= h
            if (f.dart <= 0f && !eating && !holding && ahead < 0 && f.bask == 0) {
                val hx = f.x + cos(f.heading) * f.length * 0.45f
                val hy = f.y + sin(f.heading) * f.length * 0.45f
                if (hypot(f.lookX - hx, f.lookY - hy) < MOUTH + 4f) {
                    ring(hx, hy, 8f)
                    f.lookFor = 0f
                } else {
                    f.rest = 0f
                    want = angleTo(f.heading, atan2(f.lookY - hy, f.lookX - hx)) * 2f
                    pace = max(pace, kind.cruise * 1.3f)
                }
            }
        }

        // Room between one and the next: it turns away, and where they have come too close it is eased aside,
        // so that fish gathered at a finger lie round it and not on one another.
        var asideX = 0f
        var asideY = 0f
        // A snail keeps to the bed, under whatever swims over it, and makes no room nor is made room for.
        // (Only those in the cells round it are looked at, so that a water of hundreds costs what a few do.)
        if (kind != Kind.Snail && gridCols > 0) {
            val gx = ((f.x - gridLeft) / CELL).toInt().coerceIn(0, gridCols - 1)
            val gy = (f.y / CELL).toInt().coerceIn(0, gridRows - 1)
            for (cy in max(0, gy - 1)..min(gridRows - 1, gy + 1)) for (cx in max(0, gx - 1)..min(gridCols - 1, gx + 1)) {
                var o = grid[cy * gridCols + cx]
                while (o != null) {
                    if (o !== f && o.where == Where.Water) {
                        val dx = f.x - o.x
                        val dy = f.y - o.y
                        val d = hypot(dx, dy)
                        val apart = if (ahead >= 0 && line.contains(o)) APART * LINE_APART else APART
                        if (d < apart && d > 0.01f) {
                            val near = 1f - d / apart
                            want += angleTo(f.heading, atan2(dy, dx)) * near * 1.6f
                            asideX += dx / d * near
                            asideY += dy / d * near
                        }
                    }
                    o = o.cellNext
                }
            }
        }

        if (f.dart > 0f) {
            f.dart -= h
            pace = max(pace, DART_SPEED * kind.fleet * (f.dart / DART_SECONDS).coerceIn(0f, 1f))
            limit = MAX_TURN * 2.5f
            // The first of the fright is the turn away: it is made with the body, as quickly as a body can, and the
            // tail's own beat carries it off from there.
            if (!f.dartTo.isNaN()) {
                val off = angleTo(f.heading, f.dartTo)
                if (abs(off) < FLICK_DONE) f.dartTo = Float.NaN
                else {
                    want = off * 8f
                    limit = FLICK_TURN
                }
            }
        }

        // What the fish are doing together comes before the wandering, the food and the finger: the water it is making
        // for now (`aimAt`), which for all but the one at the head is just behind the one ahead of it.
        if (ahead >= 0 && f.dart <= 0f && f.bask == 0) {
            aimAt(ahead)
            val dx = aimX - f.x
            val dy = aimY - f.y
            val d = hypot(dx, dy)
            f.rest = 0f
            f.deepTo = 0.12f
            limit = MAX_TURN * 1.6f
            // (A bold one, and one who knows the user from the water above, comes a little quicker.)
            val keen = if (f.temper == Temper.Bold || f.cameDown) 1.2f else 1f
            val most = (if (doing == Doing.Follow) max(kind.cruise * FOLLOW_SPRINT, FOLLOW_FASTEST) else max(kind.cruise * LINE_SPRINT, LINE_FASTEST)) * keen
            want = angleTo(f.heading, atan2(dy, dx)) * (if (ahead == 0) 2.6f else 2.1f)
            // It keeps the pace of what it follows and makes up what it is behind, rather than being pulled along to
            // a place: so the line stretches and closes as they swim, and none of them ever flies.
            val closing = (d - CHAIN_SLACK) * CHAIN_CLOSES - (f.speed - aimPace) * CHAIN_DAMPS
            pace = (aimPace * CHAIN_KEEPS + min(closing, aimCatch)).coerceIn(0f, most)
            if (doing == Doing.Welcome && d < WELCOME_NEAR) {
                // Come into the fan: it turns to face the user at the bank and lies there, moving only a little.
                if (!f.arrived) {
                    f.arrived = true
                    ring(f.x + cos(f.heading) * f.length * 0.5f, f.y + sin(f.heading) * f.length * 0.5f, 10f)
                    // Met again in its new water: a small turn on the spot, felt as the lightest touch; once.
                    if (f.cameDown) {
                        f.cameDown = false
                        f.twirl = TWIRL_SECONDS
                        f.twirlWay = if (f.x < pailX) 1f else -1f
                        nibbles++
                        changed = true
                    }
                }
                want = angleTo(f.heading, atan2(pailY - f.y, pailX - f.x)) * 1.6f
                pace = min(pace, 2.5f)
            }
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

        // The moment it stays: one small turn on the spot.
        if (f.twirl > 0f) {
            f.twirl -= h
            want = f.twirlWay * TAU / TWIRL_SECONDS
            limit = TAU
            pace = max(kind.cruise, 20f)
        }

        val turning = want.coerceIn(-limit, limit)
        // Eased: a turn comes on and lets go over a moment, quicker in a fright or a twirl.
        val ease = if (f.dart > 0f || f.twirl > 0f) TURN_EASE_QUICK else TURN_EASE
        f.turnRate += (turning - f.turnRate) * min(1f, ease * h)
        f.heading = wrap(f.heading + f.turnRate * h)
        trail(f, h)
        // A hard turn costs a fish some of its speed: it comes out of the turn slower and takes it up again.
        if (kind.finned) pace *= 1f - TURN_COSTS * (abs(f.turnRate) / MAX_TURN).coerceAtMost(1f)
        drive(f, pace, braking, eating, h)
        // What lies on the bed is not carried, what swims is a little, and by the water's lean as the phone is tipped.
        val carried = if (f.rest > 0f || kind == Kind.Snail) 0f else place.flow * 0.5f
        val leant = if (f.rest > 0f || kind == Kind.Snail) 0f else TILT_DRIFT
        f.x += (cos(f.heading) * f.speed + asideX * ASIDE + carried + tiltX * leant) * h
        f.y += (sin(f.heading) * f.speed + asideY * ASIDE + tiltY * leant) * h
        // Up and down eased, so that a rise or a dive comes to its depth rather than stopping at it.
        f.depth += ((f.deepTo - f.depth) * DEPTH_EASE * h).coerceIn(-DEPTH_RATE * h, DEPTH_RATE * h)
        // Never in the stone, whatever has pushed it there.
        // (Kept off it by its own size, so that nothing lies over its rim.)
        val room = 4f + f.length * 0.45f
        if (st != null && f.bask == 0 && st.holds(f.x, f.y, room)) {
            // Out to the nearest of the stone's own outline, grown by its size.
            val across = st.rx + room + 1f
            val down = st.ry + room + 1f
            val a = atan2((f.y - st.y) / down, (f.x - st.x) / across)
            f.x = st.x + cos(a) * across
            f.y = st.y + sin(a) * down
            // Pressed against it (after food on its far side, say), it slides along its side the way round that leads
            // to the food (or the way it was facing), rather than pushing on into it where it stands.
            // It keeps to the way round it chose for a while, so that food straight behind the stone does not have it
            // turn back and forth where it is.
            val out = atan2(sin(a) * across, cos(a) * down)
            if (cos(f.heading - out) < 0f) {
                if (f.slideFor <= 0f) f.slideWay = if (sin((if (foodWay.isNaN()) f.heading else foodWay) - out) >= 0f) 1f else -1f
                f.slideFor = SLIDE_KEEPS
                f.heading = wrap(out + f.slideWay * HALF_PI)
            }
        }
        if (f.slideFor > 0f) f.slideFor -= h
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
        // (So does one that has just eaten from the hand, however new to the water.)
        if (holding && guideT < 0f && kind.finned && bold > 0.3f && f.dart <= 0f) {
            val nose = f.length * 0.5f
            if (hypot(f.x + cos(f.heading) * nose - holdX, f.y + sin(f.heading) * nose - holdY) < NIBBLE_REACH && random.nextFloat() < NIBBLE_RATE * h * bold) {
                nibbles++
                ring(holdX + (random.nextFloat() - 0.5f) * 10f, holdY + (random.nextFloat() - 0.5f) * 10f, 9f)
                bond(f)
            }
        }
        keepInside(f)
    }

    /**
     * How it comes by its speed, and what its tail is doing: a fish swims in bursts and glides (the user, 12-06:
     * 「動畫…要更自然」). It beats its tail to take up speed, goes a little past what it wanted, then holds the tail
     * nearly still and coasts as the water slows it, and beats again once it has slowed. [PondCreatures] takes the
     * sweep of the tail from [Fish.sweep], so that a gliding fish is seen to be gliding and a hurrying one to be
     * working. A turtle or a snail is not a fish: it goes on at one pace, paddling or creeping as it always did.
     */
    private fun drive(f: Fish, pace: Float, braking: Boolean, eating: Boolean, h: Float) {
        f.paced = pace
        if (!f.kind.finned) {
            f.sweep = 1f
            f.beating = pace > 0.01f
            f.speed += (pace - f.speed) * min(1f, (if (pace > f.speed || braking) 5f else 1.6f) * h)
            f.phase += (if (f.rest > 0f && !eating) 0.6f else 2.4f + f.speed * 0.13f) * h
            return
        }
        when {
            // Held where it is by its fins alone: it comes to rest and the tail stops.
            pace <= 0.01f -> {
                f.beating = false
                f.speed += (0f - f.speed) * min(1f, 3f * h)
            }
            // Slowing onto food, or holding at a fingertip: the fins stop it, the tail does not drive it.
            braking -> {
                f.beating = false
                f.speed += (pace - f.speed) * min(1f, 5f * h)
            }
            // Going much faster than it now wants to: it spreads its fins and stops itself, rather than drifting on.
            // (Having fled, it coasts down from its burst instead, as a fish does: the fright carries it on a while.)
            f.speed > pace * BRAKE_OVER && f.glideFor <= 0f -> {
                f.beating = false
                f.speed += (pace - f.speed) * min(1f, BRAKE_RATE * h)
            }
            else -> {
                if (f.beating) {
                    if (f.speed >= pace) f.beating = false
                } else if (f.speed < pace * BURST_FROM) {
                    f.beating = true
                }
                if (f.beating) f.speed += (pace * BURST_OVER - f.speed) * min(1f, TAKE_UP * h)
                else f.speed -= f.speed * GLIDE_DRAG * h
            }
        }
        // The sweep of the tail: full while it works, and more again while it is far behind what it wants or in a
        // fright; a breath of it while it glides, so that the body lies all but straight.
        val sweep = when {
            !f.beating -> GLIDE_SWEEP
            f.dart > 0f -> 1f
            else -> (0.62f + 0.38f * ((pace - f.speed) / max(pace, 1f)).coerceIn(0f, 1f))
        }
        f.sweep += (sweep - f.sweep) * min(1f, SWEEP_EASE * h)
        // The beat itself: a quick stroke while the tail works, a slow ripple while it glides.
        f.phase += (if (f.rest > 0f && !eating) 0.6f else BEAT_IDLE + (BEAT_RATE + f.speed * BEAT_BY_SPEED) * f.sweep) * h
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
        // Going on downstream, with the user's finger resting on the water near its way: it comes to the finger and
        // brushes it once (felt under it), then goes on as it would (the user, 11-27: 送行).
        if (f.goingDown && !f.seenOff && holding && guideT < 0f && f.kind != Kind.Snail) {
            val hx = f.x + cos(f.heading) * f.length * 0.45f
            val hy = f.y + sin(f.heading) * f.length * 0.45f
            val d = hypot(holdX - hx, holdY - hy)
            if (d < NIBBLE_REACH + 4f) {
                f.seenOff = true
                nibbles++
                ring(holdX, holdY, 12f)
            } else if (d < SEE_OFF_REACH) {
                val turning = (angleTo(f.heading, atan2(holdY - hy, holdX - hx)) * 2.6f).coerceIn(-MAX_TURN * 1.6f, MAX_TURN * 1.6f)
                f.heading = wrap(f.heading + turning * h)
                trail(f, h)
                val pace = (d * 0.9f).coerceIn(4f, max(f.cruise * 1.3f, 16f))
                f.speed += (pace - f.speed) * min(1f, 4f * h)
                f.x += cos(f.heading) * f.speed * h
                f.y += sin(f.heading) * f.speed * h
                f.phase += (2.4f + f.speed * 0.13f) * h
                f.deepTo = 0.1f
                f.depth += (f.deepTo - f.depth).coerceIn(-DEPTH_RATE * h, DEPTH_RATE * h)
                f.fade = 1f
                keepInside(f)
                return false
            }
        }
        // First once round before the pail, where the user stands: a ring of the water there, gone round as a thank-you
        // is, with nothing said.
        if (f.bow > 0f) {
            f.bowFor += h
            val cx = pailX
            val cy = waterFoot - BOW_OUT
            val a = atan2(f.y - cy, f.x - cx)
            if (hypot(f.x - cx, f.y - cy) < BOW_RADIUS * 1.7f) {
                if (!f.bowAt.isNaN()) f.bow -= abs(wrap(a - f.bowAt))
                f.bowAt = a
            }
            if (f.bow <= 0f || f.bowFor > BOW_LONGEST) {
                f.bow = 0f
            } else {
                val ax = cx + cos(a + f.bowWay * BOW_LEAD) * BOW_RADIUS
                val ay = cy + sin(a + f.bowWay * BOW_LEAD) * BOW_RADIUS
                val turning = (angleTo(f.heading, atan2(ay - f.y, ax - f.x)) * 2.6f).coerceIn(-MAX_TURN * 1.4f, MAX_TURN * 1.4f)
                f.heading = wrap(f.heading + turning * h)
                trail(f, h)
                val pace = max(f.cruise * 1.3f, 16f)
                f.speed += (pace - f.speed) * min(1f, 2f * h)
                f.x += cos(f.heading) * f.speed * h
                f.y += sin(f.heading) * f.speed * h
                f.phase += (2.4f + f.speed * 0.13f) * h
                f.deepTo = 0.12f
                f.depth += (f.deepTo - f.depth).coerceIn(-DEPTH_RATE * h, DEPTH_RATE * h)
                f.fade = 1f
                keepInside(f)
                return false
            }
        }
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
        trail(f, h)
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

    /**
     * The body after the head: the tail end turns toward where the head points as a chain's last link follows the
     * first, the sooner the faster it swims, so a turn runs back along it, a fright bends it at once (the head goes,
     * the tail is still where it was) and a straight swim draws it out again.
     */
    private fun trail(f: Fish, h: Float) {
        val follows = TAIL_FOLLOWS + f.speed / max(8f, f.length * 0.55f)
        f.tailHeading = wrap(f.tailHeading + angleTo(f.tailHeading, f.heading) * min(1f, follows * h))
        val to = (angleTo(f.tailHeading, f.heading) / BEND_ANGLE).coerceIn(-1f, 1f)
        f.bend += (to - f.bend) * min(1f, 12f * h)
    }

    /**
     * Every swimming one into its cell of the grid (each cell [CELL] wide, the width of the room one keeps from the next),
     * across the whole water, the part past the screen's sides included; snails are left out, as they make no room.
     */
    private fun layGrid() {
        var n = 0
        for (f in fish) if (f.where == Where.Water && !f.guest) n++
        homesInWater = n
        side = width * sideFor(n + away.size)
        gridLeft = -side - CELL
        val cols = ((width + 2f * side + 2f * CELL) / CELL).toInt() + 1
        val rows = (max(waterFoot, 1f) / CELL).toInt() + 2
        if (cols * rows != grid.size) grid = arrayOfNulls(cols * rows) else grid.fill(null)
        gridCols = cols
        gridRows = rows
        for (f in fish) {
            f.cellNext = null
            if (f.where != Where.Water || f.kind == Kind.Snail) continue
            val c = ((f.y / CELL).toInt().coerceIn(0, rows - 1)) * cols + ((f.x - gridLeft) / CELL).toInt().coerceIn(0, cols - 1)
            f.cellNext = grid[c]
            grid[c] = f
        }
    }

    private var grid = arrayOfNulls<Fish>(0)
    private var gridCols = 0
    private var gridRows = 0
    private var gridLeft = 0f
    private var homesInWater = 0

    /**
     * How far the water goes on past each side of the screen (the user, 11-28: 「魚也可以遊到屏幕外，還有從屏幕外遊回來」):
     * a little for a few, so that one now and then swims out of sight and back, and half as far again as the screen is
     * wide for a water of very many, so that those in sight are never packed and some are always out in the rest of it.
     */
    var side = 0f
        private set

    /** Where the water ends, left and right, the part past the screen included. */
    val farLeft: Float get() = -side
    val farRight: Float get() = width + side

    /** Past the screen's side, out in the rest of the water. */
    private fun outOfSight(f: Fish): Boolean = f.x < 0f || f.x > width

    /** Whether one out of sight comes back for food or a finger: most do, the same ones each time. */
    private fun comesBack(f: Fish): Boolean = chance(f.seed, 23) < COMES_BACK

    /** Where it is now is where it was a step ago as well, as when it is put somewhere rather than swimming there. */
    private fun placed(f: Fish) {
        f.wasX = f.x
        f.wasY = f.y
        f.wasHeading = f.heading
        f.wasPhase = f.phase
        f.wasBend = f.bend
        f.wasSweep = f.sweep
        f.tailHeading = f.heading
        f.turnRate = 0f
    }

    private fun keepInside(f: Fish) {
        f.x = f.x.coerceIn(farLeft + EDGE, max(farLeft + EDGE, farRight - EDGE))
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
            val nature = when (f.temper) {
                Temper.Shy -> 1.25f
                Temper.Bold -> 0.85f
                else -> 1f
            }
            val near = reach * (1f - 0.5f * f.tame) * nature
            if (d >= near) continue
            // A curious one comes back, once its fright is over, to look at what it was.
            if (f.temper == Temper.Curious && f.kind != Kind.Snail) {
                f.lookX = x
                f.lookY = y
                f.lookFor = CURIOUS_LOOKS
            }
            f.hide = 0f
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
            // It whips round away from it with its whole body and goes (a fish's C-start), over a moment rather than
            // facing the other way between one step and the next.
            f.dartTo = atan2(f.y - y, f.x - x)
            f.speed = max(f.speed, (DART_SPEED * (1f - d / near) + 40f) * strength * calm * f.kind.fleet)
            f.glideFor = DART_GLIDE
            f.beating = true
            f.sweep = 1f
            f.deepTo = 0.8f
            f.think = 0.5f
        }
    }

    private fun ring(x: Float, y: Float, reach: Float) {
        if (still) return
        if (ripples.size >= MAX_RIPPLES) ripples.removeAt(0)
        ripples += Ripple(x, y, reach, 0f)
        // A ring reaching the boat rocks it a little.
        val d = hypot(x - boatX, y - boatY)
        if (bank > 0f && d < reach + BOAT_FELT) boatNudge = max(boatNudge, 0.55f * (1f - d / (reach + BOAT_FELT)))
    }

    companion object {
        /**
         * At most so many swim at once; past that those who have lived there longest after the first [ELDERS] are out
         * in the rest of the water, and come and go in place of those out of sight.
         */
        const val ACTIVE_MOST = 150
        const val ELDERS = 16

        /** What a pail brings. */
        const val PAIL_HOLDS = 5

        const val BANK = 150f
        /** How quickly an emptied pail is set down at rest (a whole lean in half a second). */
        const val PAIL_REST_RATE = 2f
        /** How far a finger may land from the stall's middle, and above its feet. */
        const val STALL_REACH = 32f
        const val STALL_TALL = 60f
        /** The boat's middle over the water's foot, and how far round it a finger reaches it (its stake on the bank too). */
        const val BOAT_ABOVE = 22f
        const val BOAT_REACH_LEFT = 44f
        const val BOAT_REACH_RIGHT = 54f
        const val BOAT_REACH_UP = 24f
        const val BOAT_REACH_DOWN = 32f
        private const val BOAT_FELT = 30f
        const val PAIL_RADIUS = 44f
        const val PAIL_DROP = 66f
        const val JAR_RADIUS = 20f

        /** Where along the top the water gate is. */
        const val GATE = 0.7f
    }
}

internal const val RIPPLE_SECONDS = 1.5f

/** Guests: how long one swims before it goes on, how long one of today's brought back swims, how many at once. */
internal const val GUEST_STAYS = 90f
internal const val GUEST_AGAIN = 45f
internal const val MAX_GUESTS = 8

/** How often one out of sight goes on into the rest of the water and another comes back, in seconds. */
private const val TURN_ABOUT_EVERY = 2.5f

/** The small turn of one that stays. */
internal const val TWIRL_SECONDS = 1.6f

/** Going round before the pail on the way out: how far out from the bank, how wide, how far ahead it looks, at most how long. */
private const val BOW_OUT = 72f
private const val BOW_RADIUS = 38f
private const val BOW_LEAD = 0.8f
internal const val BOW_LONGEST = 16f

/** Full (eight pellets or so fill a fish; the user, 11-28: 「食量可以再增加」): what a pellet fills, from when it eats no more, how long it takes to go off it, how much it slows a fish. */
internal const val FULL_BITE = 0.12f
internal const val FULL_ENOUGH = 0.95f
internal const val FULL_FADES = 1200f
private const val FULL_SLOWS = 0.3f

/** For how long after eating from the hand a fish new to the water follows a finger, and how bold that makes it. */
internal const val FED_FOLLOWS = 120f
private const val FED_BOLD = 0.5f

/** The welcome: how at home one is that comes, the arc's size and rows, how long they lie there, at most how long. */
internal const val WELCOME_TAME = 0.35f
private const val WELCOME_RADIUS = 104f
private const val WELCOME_ROW = 8
private const val WELCOME_ROW_GAP = 46f
private const val WELCOME_SPREAD = 0.42f
private const val WELCOME_BANK = 8f
private const val WELCOME_HOLD = 3.5f
internal const val WELCOME_LONGEST = 16f

/** How near the fan one must have come to be there, where it turns and faces the user. */
private const val WELCOME_NEAR = 22f

/** How far out one come down from the water above stops, beside the fan's own distance: nearer, before the user. */
private const val WELCOME_KNOWN = 0.6f

/**
 * A line of them, one behind another: each keeps the pace of the one it follows ([CHAIN_KEEPS] of it) and makes up
 * what it is behind at [CHAIN_CLOSES] a second, leaving [CHAIN_SLACK] of room so that it settles rather than nosing
 * the one ahead; and none of them ever goes faster than [LINE_SPRINT] of its own cruising, or [LINE_FASTEST].
 */
private const val CHAIN_KEEPS = 1f
private const val CHAIN_CLOSES = 1.3f
private const val CHAIN_SLACK = 3f

/**
 * How much of its closing it gives back for already going faster than what it follows: without it the line swings
 * like an accordion, each one overshooting the room it was making up and falling back again.
 */
private const val CHAIN_DAMPS = 1.1f

/** How much faster than the one ahead of it one may swim while it closes a gap, and the least room it keeps. */
private const val CHAIN_CATCH = 26f
private const val CHAIN_LEAST = 12f
private const val LINE_SPRINT = 3.4f
private const val LINE_FASTEST = 52f

/** Following a finger it may go faster still, as a carp keeping up with a hand does, but no faster. */
private const val FOLLOW_SPRINT = 5f
private const val FOLLOW_FASTEST = 92f

/** Those in a line keep this much less apart than others do. */
private const val LINE_APART = 0.45f

/**
 * Going round: how fast at most and at least, the room between one and the next at most, how much of the way round the
 * line fills at most, how tall the way is beside its width, how far on the head goes past once round, how long they take
 * to fall in, at most how long.
 */
private const val ROUND_SPEED = 40f
private const val ROUND_SLOWEST = 30f
private const val ROUND_GAP = 40f
private const val ROUND_FILLS = 0.75f
private const val ROUND_TALL = 1.25f
private const val ROUND_ON = 0.8f
private const val ROUND_GATHER = 3f
internal const val ROUND_LONGEST = 60f

/** Following a finger. */
internal const val FOLLOW_TAME = 0.2f
private const val FOLLOW_REACH = 240f
private const val FOLLOW_JOIN = 90f
private const val FOLLOW_MOST = 8
private const val FOLLOW_NEAR = 16f
private const val FOLLOW_GAP = 34f
private const val FOLLOW_AFTER = 2.5f
private const val JOIN_EVERY = 0.3f
private const val TRAIL_MOST = 64
private const val TRAIL_STEP = 8f

/** A finger faster than this through the water stirs it; slower, it leads. Reckoned over this long. */
internal const val LEAD_FASTEST = 260f
private const val SPEED_SAMPLE = 0.05f
private const val WAKE_EVERY = 26f

/** A ring drawn: turned this far round, and at least this wide and tall. */
private const val LOOP_TURN = 5.7f
private const val LOOP_SIZE = 70f
private const val STEP = 1f / 120f
private const val TAU = (2 * PI).toFloat()
private const val HALF_PI = (PI / 2).toFloat()
private const val ENTER_SPEED = 120f
private const val DART_SPEED = 170f
private const val DART_SECONDS = 0.9f

/** How long a fish coasts down from a fright's burst before it holds itself back again. */
private const val DART_GLIDE = 2.5f
private const val MAX_TURN = 2.2f

/** The turn away at a fright: as fast as a body turns, and over once it is within this of the way it wants to go. */
private const val FLICK_TURN = 17f
private const val FLICK_DONE = 0.12f

/**
 * Swimming in bursts and gliding (the user, 12-06: 「要更自然」): it begins a burst once it has fallen to [BURST_FROM]
 * of the speed it wants, takes it up toward [BURST_OVER] of it at [TAKE_UP] a second, and coasts at [GLIDE_DRAG] a
 * second while the tail rests. One burst and one glide come to about a second and a half, and its speed over them
 * all is a little under what it wanted, as a fish's is.
 */
private const val BURST_FROM = 0.85f
private const val BURST_OVER = 1.18f
private const val TAKE_UP = 1f
private const val GLIDE_DRAG = 0.22f

/** Going this much faster than it wants to, it does not wait for the water: it brakes, at [BRAKE_RATE] a second. */
private const val BRAKE_OVER = 1.3f
private const val BRAKE_RATE = 2.2f

/** How much of its stroke a gliding fish keeps, how quickly the sweep of the tail changes, and the beat's own rate. */
private const val GLIDE_SWEEP = 0.14f
private const val SWEEP_EASE = 5f
private const val BEAT_IDLE = 0.6f
private const val BEAT_RATE = 3.4f
private const val BEAT_BY_SPEED = 0.17f

/** How much of its speed a fish loses in its hardest turn. */
private const val TURN_COSTS = 0.3f
/** How quickly a turn comes on and lets go, a second; and in a fright or a twirl. */
private const val TURN_EASE = 7f
private const val TURN_EASE_QUICK = 30f
/** How quickly a tail comes in line of itself, a second, beside what swimming does; how far round it is at its most bent. */
private const val TAIL_FOLLOWS = 0.6f
private const val BEND_ANGLE = 0.75f
private const val WANDER = 0.7f
private const val LOOK_AHEAD = 46f
private const val MARGIN = 30f
private const val EDGE = 14f
private const val TOP = 34f
private const val FOOT_MARGIN = 30f
private const val APART = 34f
/** The grid's cells, as wide as the room one keeps from the next. */
private const val CELL = APART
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
/**
 * The fingertip shown once: after so long with nothing touched, once so many can follow; resting, then drawn slowly
 * (well under [LEAD_FASTEST]) so far, bowing a little, over so long; coming and going over a fade.
 */
private const val GUIDE_IDLE = 5f
private const val GUIDE_FEWEST = 2
internal const val GUIDE_REST = 3.2f
internal const val GUIDE_DRAW = 5f
private const val GUIDE_FADE = 0.5f
private const val GUIDE_LENGTH = 180f
private const val GUIDE_BOW = 36f

/** How far a bold or shy nature moves how readily one comes to the user. */
private const val TEMPER_SWAY = 0.15f

/**
 * How ready to come one must be to eat from a fingertip: past what eating thrown food alone gives one new to the water
 * (`FED_BOLD`), so it is a thing of days, sooner for a bold one; and how often one takes a pellet from it.
 */
internal const val HAND_BOLD = 0.6f
private const val HAND_BITE_GAP = 0.7f

/** A shy one: how often it goes to a leaf, and for how long. */
private const val SHY_HIDES = 0.25f
private const val HIDE_SECONDS = 9f

/** A curious one: how often it goes to see what floats, how far it notices it, and how long it keeps at looking. */
private const val CURIOUS_WANDERS = 0.2f
private const val CURIOUS_SEES = 220f
private const val CURIOUS_LOOKS = 6f

/** An easy one: how much slower it goes, how often it lingers on the bed, and for how long. */
private const val EASY_PACE = 0.8f
private const val EASY_RESTS = 0.2f
private const val EASY_REST_SECONDS = 4f

/**
 * One just let go is met: at most so many of those at home come over to look at it, from this far off, if they are at
 * least this ready to come to the user, and for this long. Nothing is counted, nothing is said.
 */
private const val MEET_MOST = 3
private const val MEET_REACH = 200f
private const val MEET_BOLD = 0.3f
private const val MEET_LOOKS = 5f

/** How near its way a resting finger must be for one going downstream to come and brush it. */
private const val SEE_OFF_REACH = 170f

/** A pinch, always so many pellets. */
internal const val PINCH = 8

/** How far off a fish notices food on the water (most of a phone's pond, so that a pinch is seldom left alone). */
private const val FOOD_REACH = 260f

/** How many of those out of sight come back for food or a resting finger. */
private const val COMES_BACK = 0.7f

/** The welcome and going round, of very many: at most so many, and from so far past the screen's side. */
private const val WELCOME_MOST = 24
private const val ROUND_MOST = 28
private const val ROUND_NEAR = 80f

/**
 * Food is kept this far inside the water's sides, where even a small fish's mouth reaches with its body at the side;
 * and slips off the stone to this far out from it, where a mouth reaches round the stone's foot.
 */
private const val FOOD_EDGE = 6f
private const val FOOD_OFF_STONE = 14f

/** Food this near the stone is gone right up to, not round. */
private const val FOOD_BY_STONE = 22f

/** Within this of food, a fish slows to turn onto it, to this share of its speed with the food beside or behind it. */
private const val FOOD_SLOWS_IN = 48f
private const val FOOD_SLOWEST = 0.2f

/** Food further round than this behind its head (as the cosine of the angle off it) it swims on from, to come back to. */
private const val FOOD_BEHIND = -0.3f
private const val COME_ROUND_SECONDS = 0.7f

/** How long a fish keeps going round the stone the way it chose, after it last pressed against it. */
private const val SLIDE_KEEPS = 1.2f

/** How near food must come down to a turtle basking on the stone to bring it off. */
private const val BASK_SEES_FOOD = 130f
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
/** How a rise or a dive eases into its depth, rather than stopping at it. */
private const val DEPTH_EASE = 3f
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

/** The 候's signs: how soon and how often the birds come, how the geese go, a rainbow's while, the spring, the leaves. */
private const val BIRD_FIRST = 9f
private const val SWALLOW_AGAIN = 26f
private const val SWALLOWS_AGAIN = 55f
private const val SWALLOW_LONGEST = 14f
private const val SWALLOW_BEAT = 16f
private const val SWALLOW_DIP = 0.8f
private const val SWALLOW_SHIES = 46f
private const val SKEIN_FIRST = 12f
private const val SKEIN_AGAIN = 130f
internal const val GEESE_SPEED = 32f
internal const val GEESE_GAP = 24f
private const val RAINBOW_COMES = 6f
private const val RAINBOW_STAYS = 55f
private const val RAINBOW_FADES = 14f
private const val BUBBLE_RISES = 1.3f
internal const val SPRING_X = 0.62f
internal const val SPRING_Y = 0.6f
private const val LEAVES_MOST = 9
private const val LEAF_AGAIN = 14f
private const val WEED_PUSH = 10f
private const val WEED_FINGER = 34f
private const val CROAK_SECONDS = 0.9f
private const val THAW_CRACKS = 6
private const val FIREFLIES_MANY = 18
private const val RAIN_COMES = 6f
private const val RAIN_DROPS = 16f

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

/**
 * How far past each side of the screen the water goes, beside the screen's width, for a water of [n] who live in it:
 * [SIDE_FEWEST] for a few, growing from [SIDE_FROM] to [SIDE_MOST] by [SIDE_FULL]: about three dozen are then in sight.
 */
internal fun sideFor(n: Int): Float = SIDE_FEWEST + (SIDE_MOST - SIDE_FEWEST) * ((n - SIDE_FROM) / (SIDE_FULL - SIDE_FROM).toFloat()).coerceIn(0f, 1f)

internal const val SIDE_FEWEST = 0.22f
internal const val SIDE_MOST = 1.5f
internal const val SIDE_FROM = 24
internal const val SIDE_FULL = 96
