package org.foyue.lotus.sync

/**
 * A hybrid logical clock (docs/SYNC.md): 13 digits of milliseconds, 6 of a counter and the device's 16 hex, so two as
 * strings order as the vault orders them, and no two devices write the same one. Each change this phone sends is later
 * than everything it has written or seen, so a phone whose clock is slow still wins over what it has already read.
 */
class Hlc(val ms: Long, val counter: Int, val device: String) : Comparable<Hlc> {
    override fun toString(): String = "%013d-%06d-%s".format(ms, counter, device)

    override fun compareTo(other: Hlc): Int = toString().compareTo(other.toString())

    override fun equals(other: Any?): Boolean = other is Hlc && toString() == other.toString()

    override fun hashCode(): Int = toString().hashCode()

    companion object {
        private val FORM = Regex("^(\\d{13})-(\\d{6})-([0-9a-f]{16})$")
        const val MAX_COUNTER = 999_999

        fun of(text: String): Hlc? {
            val m = FORM.matchEntire(text) ?: return null
            return Hlc(m.groupValues[1].toLong(), m.groupValues[2].toInt(), m.groupValues[3])
        }

        /** The milliseconds of a clock as text, or 0 when it is not one. */
        fun msOf(text: String): Long = of(text)?.ms ?: 0
    }
}

/** This phone's clock: [last] is the latest it has written or seen. */
class HlcClock(private val device: String, last: String?) {
    var last: Hlc? = last?.let(Hlc::of)
        private set

    /** A clock later than every one before it, at [now] if the phone's own time is ahead of them. */
    fun next(now: Long): Hlc {
        val l = last
        val made = when {
            l == null || now > l.ms -> Hlc(now, 0, device)
            l.counter < Hlc.MAX_COUNTER -> Hlc(l.ms, l.counter + 1, device)
            else -> Hlc(l.ms + 1, 0, device)
        }
        last = made
        return made
    }

    /** Takes in a clock from another device, so the next one this phone writes is later. */
    fun seen(other: String) {
        val o = Hlc.of(other) ?: return
        val l = last
        if (l == null || o.ms > l.ms || (o.ms == l.ms && o.counter > l.counter)) last = Hlc(o.ms, o.counter, device)
    }
}
