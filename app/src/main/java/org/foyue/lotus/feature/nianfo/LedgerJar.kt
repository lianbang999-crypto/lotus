package org.foyue.lotus.feature.nianfo

import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.floor
import kotlin.math.min
import kotlin.math.roundToInt
import org.foyue.lotus.data.Record

/*
 * The 琉璃甕: the days gone by, one see-through jar a month, the oldest at its foot. Glass, one of the
 * seven treasures, because a jar of clay would show nothing of the days in it. There is no number anywhere: a
 * jar is as full as its beans make it, and a month ends whether or not it is. Full says nothing.
 */

/** A bean as the jar knows it. */
internal class JarBean(val id: String, val white: Boolean, val date: String, val words: String)

internal fun Record.toJarBean() = JarBean(id, white, date, title)

/** A place in the jar and the bean shown there. */
internal class JarSlot(val x: Float, val y: Float, val rot: Float, var bean: JarBean) {
    var gone = false
}

/** The jar's shape in its own units, about 104 high and centred; and the places beans lie in it, foot first. */
internal object JarShape {
    const val TOP = -52f
    const val BOTTOM = 52f
    const val BEAN = 4.1f

    private val OUTLINE = listOf(
        -52f to 15.5f, -48f to 12.5f, -41f to 12f, -32f to 17f, -20f to 31f,
        -6f to 41f, 10f to 44.5f, 26f to 40f, 42f to 30f, 52f to 25.5f,
    )

    /** Half the jar's width at [y]: a curve through the outline's points, with no flats at them. */
    fun halfWidth(y: Float): Float {
        val t = OUTLINE
        if (y <= t.first().first) return t.first().second
        if (y >= t.last().first) return t.last().second
        var i = 1
        while (y > t[i].first) i++
        val (y1, w1) = t[i - 1]
        val (y2, w2) = t[i]
        val (y0, w0) = t[maxOf(0, i - 2)]
        val (y3, w3) = t[minOf(t.size - 1, i + 1)]
        val h = y2 - y1
        val u = (y - y1) / h
        val m1 = (w2 - w0) / (y2 - y0) * h
        val m2 = (w3 - w1) / (y3 - y1) * h
        val u2 = u * u
        val u3 = u2 * u
        return (2 * u3 - 3 * u2 + 1) * w1 + (u3 - 2 * u2 + u) * m1 + (-2 * u3 + 3 * u2) * w2 + (u3 - u2) * m2
    }

    /**
     * Foot first, and each layer from its middle out, one side then the other, as beans dropped into a jar
     * gather: a few lie in the middle of its floor, not in a corner of it.
     */
    private val PLACES: List<Pair<Float, Float>> = buildList {
        var y = 47f
        var row = 0
        while (y > -20f) {
            val half = halfWidth(y) - 6.4f
            val xs = ArrayList<Float>()
            var x = -half + if (row % 2 == 1) 3.8f else 0f
            while (x <= half) {
                xs += x
                x += 7.6f
            }
            val flip = if (row % 2 == 0) 1f else -1f
            for (at in xs.sortedWith(compareBy({ kotlin.math.abs(it) }, { it * flip }))) {
                add(at to y + (mix(size) - 0.5f) * 1.1f)
            }
            y -= 5.1f
            row++
        }
    }

    val capacity: Int get() = PLACES.size

    /**
     * One place to a bean until the jar is full, so that what is seen is what is there; past that, a month of
     * very many beans stays full, and each place shows one of them in its turn, oldest at the foot.
     */
    fun slots(beans: List<JarBean>): List<JarSlot> {
        val n = beans.size
        val k = min(n, capacity)
        return List(k) { i ->
            val (x, y) = PLACES[i]
            JarSlot(x, y, mix(i + 40) * 6.283f, beans[floor((i + 0.5f) / k * n).toInt().coerceAtMost(n - 1)])
        }
    }

    /** How many of each colour a look into the bowl shows: all of them while they fit, else in their true proportion. */
    fun shares(beans: List<JarBean>): Pair<Int, Int> {
        val n = beans.size
        val white = beans.count { it.white }
        if (n <= POURED) return white to n - white
        val shown = (POURED.toFloat() * white / n).roundToInt()
        return shown to POURED - shown
    }

    private const val POURED = 58
}

/** Where a day's records lie: in the bowl, in the month's jar, or in the bowl still, yesterday's, about to be poured in. */
internal data class LedgerView(val bowl: List<Record>, val jar: List<Record>, val toPour: List<Record>)

/**
 * Today's bowl holds what has been put down since it was last poured ([pouredAt]). The first time the page is
 * opened on a new day, the most recent day's beans not yet poured wait in the bowl to go in. An [earlier] day
 * being added to is its own bowl, and has no jar. Everything else of [month] is in the jar.
 */
internal fun ledgerView(
    all: List<Record>,
    today: LocalDate,
    pouredAt: Long,
    seen: LocalDate?,
    earlier: LocalDate?,
    month: YearMonth,
): LedgerView {
    if (earlier != null) return LedgerView(all.filter { it.date == earlier.toString() }, emptyList(), emptyList())
    val day = today.toString()
    val lastDay = seen?.takeIf { it.isBefore(today) }?.let { from ->
        all.filter { it.date < day && it.date >= from.toString() && it.createdAt > pouredAt }.maxOfOrNull { it.date }
    }
    val toPour = if (lastDay == null) emptyList() else all.filter { it.date == lastDay && it.createdAt > pouredAt }
    val pending = toPour.mapTo(HashSet()) { it.id }
    val inMonth = month.toString()
    return LedgerView(
        bowl = all.filter { it.date == day && it.createdAt > pouredAt },
        jar = all.filter {
            it.date.startsWith(inMonth) && it.id !in pending && (it.date < day || (it.date == day && it.createdAt <= pouredAt))
        },
        toPour = toPour,
    )
}
