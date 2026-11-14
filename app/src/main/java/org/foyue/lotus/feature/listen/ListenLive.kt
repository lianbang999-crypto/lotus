package org.foyue.lotus.feature.listen

/*
 * 晝夜六時: one channel that is always on. It is not an event being sent out as it happens; it is the
 * catalog's own recordings laid end to end on a timetable that follows the clock, worked out on the phone,
 * so that whoever tunes in at the same moment hears the same thing, and nobody has to choose. The day is
 * China's, cut into the six watches of four hours each that the sutras count a day and night by:
 *
 *   晨朝 6–10 and 初夜 18–22   the sutra lectures, one long series taken up where the last watch left it
 *   日中 10–14                 stories, lives and the read-aloud books
 *   日沒 14–18                 questions, talks and verses (and any kind the catalog adds later)
 *   中夜 22–2 and 後夜 2–6      the Buddha's name and the chanted sutras, through the night
 *
 * Nothing is kept of it: no place, no time listened, and it never moves the place a series was left at.
 */

/** Where the channel is at some moment: the [watch] (0 晨朝 … 5 後夜), and how far into which recording. */
data class LiveSpot(val watch: Int, val series: ListenSeries, val index: Int, val offsetMs: Long) {
    val episode: ListenEpisode get() = series.episodes[index]
}

/** The watch an hour of the day (0–23) falls in: 0 晨朝 from six, then every four hours, to 5 後夜 from two. */
fun watchOf(hour: Int): Int = ((hour + 18) % 24) / 4

private const val HOUR = 3_600_000L
private const val DAY = 24 * HOUR
private const val CHINA = 8 * HOUR
private const val WATCH = 4 * HOUR

/** A watch of the timetable: when it begins (epoch ms), and what is on — at its start, or now for the one on. */
data class Timed(val from: Long, val spot: LiveSpot)

/** China's day at [epochMs]: the channel's day, whatever the phone's own clock says, as its watches are. */
fun chinaDay(epochMs: Long): java.time.LocalDate = java.time.LocalDate.ofEpochDay(Math.floorDiv(epochMs + CHINA, DAY))

/** The hour of China's day at [epochMs]. */
fun chinaHour(epochMs: Long): Int = (Math.floorMod(epochMs + CHINA, DAY) / HOUR).toInt()

private enum class Lane(val hours: List<IntRange>) {
    Sutra(listOf(6 until 10, 18 until 22)),
    Tales(listOf(10 until 14)),
    Talks(listOf(14 until 18)),
    Chant(listOf(0 until 6, 22 until 24)),
    ;

    /** How much of each day is this lane's. */
    val daily: Long = hours.sumOf { (it.last + 1 - it.first) * HOUR }

    /** How much of today's share has gone by [msOfDay], or null while another lane is on. */
    fun gone(msOfDay: Long): Long? {
        var before = 0L
        for (span in hours) {
            val from = span.first * HOUR
            val to = (span.last + 1) * HOUR
            if (msOfDay in from until to) return before + (msOfDay - from)
            before += to - from
        }
        return null
    }
}

private fun laneOfWatch(watch: Int): Lane = Lane.entries.first { lane -> lane.hours.any { span -> span.any { watchOf(it) == watch } } }

/** Whether two watches play from the same tape, as 中夜 and 後夜 do: going from one to the other changes nothing. */
fun sameLane(a: Int, b: Int): Boolean = laneOfWatch(a) == laneOfWatch(b)

private fun laneOf(cat: String): Lane = when (cat) {
    "讲经", "講經" -> Lane.Sutra
    "故事", "传记", "傳記", "有声书", "有聲書" -> Lane.Tales
    "课诵", "課誦" -> Lane.Chant
    else -> Lane.Talks
}

/** One lane's recordings end to end. */
private class Tape(val items: List<Pair<ListenSeries, Int>>) {
    /** Where each begins, and at the end how long it all is. */
    val starts = LongArray(items.size + 1).also { s ->
        items.forEachIndexed { i, (series, index) -> s[i + 1] = s[i] + series.episodes[index].dur * 1_000 }
    }
    val total: Long get() = starts[items.size]

    /** The recording playing at [at] along the tape. */
    fun find(at: Long): Int {
        var low = 0
        var high = items.size - 1
        while (low < high) {
            val mid = (low + high + 1) / 2
            if (starts[mid] <= at) low = mid else high = mid - 1
        }
        return low
    }
}

private fun tapeOf(series: List<ListenSeries>) =
    Tape(series.flatMap { s -> s.episodes.indices.filter { s.episodes[it].dur > 0 }.map { s to it } })

/** The timetable over a catalog. The same catalog gives the same timetable on every phone. */
class LiveSchedule(series: List<ListenSeries>) {
    private val everything = tapeOf(series)
    private val tapes: Map<Lane, Tape> = Lane.entries.associateWith { lane ->
        // A lane the catalog has nothing for plays from everything, rather than fall silent.
        tapeOf(series.filter { laneOf(it.cat) == lane }).takeIf { it.total > 0 } ?: everything
    }

    /** Whether there is anything to send out at all. */
    val empty: Boolean get() = everything.total <= 0

    private class Placed(val tape: Tape, val i: Int, val into: Long)

    private fun place(epochMs: Long): Placed? {
        if (empty) return null
        val local = epochMs + CHINA
        val msOfDay = Math.floorMod(local, DAY)
        val lane = Lane.entries.first { it.gone(msOfDay) != null }
        val tape = tapes.getValue(lane)
        // The lane's tape runs only while the lane is on, so each day takes it up where the last left it.
        val along = Math.floorMod(Math.floorDiv(local, DAY) * lane.daily + lane.gone(msOfDay)!!, tape.total)
        val i = tape.find(along)
        return Placed(tape, i, along - tape.starts[i])
    }

    /** What is on at [epochMs], or null when the catalog holds nothing that can be played. */
    fun at(epochMs: Long): LiveSpot? {
        val p = place(epochMs) ?: return null
        val (series, index) = p.tape.items[p.i]
        return LiveSpot(watchOf(chinaHour(epochMs)), series, index, p.into)
    }

    /** What is on at [epochMs] and the [more] recordings that follow it in that watch's lane. */
    fun from(epochMs: Long, more: Int): List<LiveSpot> {
        val p = place(epochMs) ?: return emptyList()
        val first = at(epochMs) ?: return emptyList()
        return listOf(first) + following(p.tape, p.i, first.watch, more)
    }

    /** The [more] recordings that come after [spot] in its watch's lane, each from its start. */
    fun after(spot: LiveSpot, more: Int): List<LiveSpot> {
        val tape = tapes.getValue(laneOfWatch(spot.watch))
        val i = tape.items.indexOfFirst { (series, index) -> series.id == spot.series.id && index == spot.index }
        return if (i < 0) emptyList() else following(tape, i, spot.watch, more)
    }

    /**
     * The day ahead from [epochMs]: the watch that is on, with what is on now, then the five that follow, each with
     * what it opens on and when it begins. Empty when the catalog holds nothing that can be played.
     */
    fun ahead(epochMs: Long): List<Timed> {
        val now = at(epochMs) ?: return emptyList()
        val local = epochMs + CHINA
        // Every watch begins two hours past a multiple of four, on China's clock.
        val begun = epochMs - Math.floorMod(local - 2 * HOUR, WATCH)
        return listOf(Timed(begun, now)) + (1..5).mapNotNull { k ->
            val from = begun + k * WATCH
            at(from)?.let { Timed(from, it) }
        }
    }

    private fun following(tape: Tape, i: Int, watch: Int, more: Int): List<LiveSpot> = (1..more).map { step ->
        val (series, index) = tape.items[(i + step) % tape.items.size]
        LiveSpot(watch, series, index, 0)
    }
}
