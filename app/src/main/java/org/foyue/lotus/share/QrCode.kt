package org.foyue.lotus.share

/**
 * A QR code (ISO/IEC 18004) for the short links a poster carries, written here rather than brought in as a library:
 * byte mode only, versions 1 to 10 (up to 213 bytes at level M, three times what a link of ours needs), the smallest
 * version that holds the words at [Level.M], raised to a stronger level wherever that still fits the same version, as a
 * poster may be photographed off a screen or printed small. [dark] is read row by row; drawing it is the poster's.
 */
class QrCode private constructor(val size: Int, private val modules: BooleanArray) {

    fun dark(row: Int, col: Int): Boolean = modules[row * size + col]

    /** How much may be lost and still read: L 7%, M 15%, Q 25%, H 30%. [bits] is the level's mark in the format bits. */
    enum class Level(val bits: Int) { L(1), M(0), Q(3), H(2) }

    companion object {
        const val MAX_VERSION = 10

        /** [text] as UTF-8; null when it is longer than version 10 can hold. */
        fun of(text: String, least: Level = Level.M): QrCode? {
            val bytes = text.toByteArray(Charsets.UTF_8)
            val version = (1..MAX_VERSION).firstOrNull { bytes.size <= capacity(it, least) } ?: return null
            // As strong as the same size allows.
            val level = STRONGEST_FIRST.first { rank(it) >= rank(least) && bytes.size <= capacity(version, it) }
            return encode(bytes, version, level)
        }

        private val STRONGEST_FIRST = listOf(Level.H, Level.Q, Level.M, Level.L)
        private fun rank(l: Level): Int = when (l) { Level.L -> 0; Level.M -> 1; Level.Q -> 2; Level.H -> 3 }

        /** How many bytes version [v] holds at [level], in byte mode. */
        internal fun capacity(v: Int, level: Level): Int {
            val data = blocks(v, level).sumOf { it } * 8
            val count = if (v < 10) 8 else 16
            return (data - 4 - count) / 8
        }

        internal fun encode(bytes: ByteArray, v: Int, level: Level, forceMask: Int = -1): QrCode {
            val codewords = interleaved(dataCodewords(bytes, v, level), v, level)
            val size = v * 4 + 17
            val grid = Grid(size)
            grid.functionPatterns(v)
            grid.place(codewords)
            // The mask that leaves the fewest look-alike patterns, as the standard scores them.
            val mask = if (forceMask >= 0) forceMask else (0 until 8).minBy { m ->
                grid.applyMask(m)
                grid.format(level, m)
                grid.penalty().also { grid.applyMask(m) }
            }
            grid.applyMask(mask)
            grid.format(level, mask)
            return QrCode(size, grid.modules)
        }

        /** Mode, count, the bytes, the terminator and the padding, as the version's data codewords. */
        internal fun dataCodewords(bytes: ByteArray, v: Int, level: Level): ByteArray {
            val capacityBits = blocks(v, level).sum() * 8
            val bits = Bits()
            bits.add(0b0100, 4)
            bits.add(bytes.size, if (v < 10) 8 else 16)
            bytes.forEach { bits.add(it.toInt() and 0xFF, 8) }
            require(bits.length <= capacityBits) { "too long for version $v" }
            bits.add(0, minOf(4, capacityBits - bits.length))
            bits.add(0, (8 - bits.length % 8) % 8)
            var pad = 0xEC
            while (bits.length < capacityBits) {
                bits.add(pad, 8)
                pad = pad xor (0xEC xor 0x11)
            }
            return bits.bytes()
        }

        /** The data cut into its blocks, each with its error correction, interleaved as the symbol carries them. */
        internal fun interleaved(data: ByteArray, v: Int, level: Level): ByteArray {
            val sizes = blocks(v, level)
            val ecLength = EC_PER_BLOCK[level.ordinal][v - 1]
            val divisor = rsDivisor(ecLength)
            var at = 0
            val dataBlocks = sizes.map { n -> data.copyOfRange(at, at + n).also { at += n } }
            val ecBlocks = dataBlocks.map { rsRemainder(it, divisor) }
            val out = ArrayList<Byte>(data.size + ecLength * sizes.size)
            for (i in 0 until sizes.max()) dataBlocks.forEach { b -> if (i < b.size) out.add(b[i]) }
            for (i in 0 until ecLength) ecBlocks.forEach { out.add(it[i]) }
            return out.toByteArray()
        }

        /** The data codewords of each block of version [v] at [level], the shorter blocks first. */
        internal fun blocks(v: Int, level: Level): List<Int> {
            val (n1, d1, n2) = BLOCKS[level.ordinal][v - 1]
            return List(n1) { d1 } + List(n2) { d1 + 1 }
        }

        internal fun rsDivisor(degree: Int): IntArray {
            val result = IntArray(degree).also { it[degree - 1] = 1 }
            var root = 1
            repeat(degree) {
                for (j in result.indices) {
                    result[j] = gfMultiply(result[j], root)
                    if (j + 1 < result.size) result[j] = result[j] xor result[j + 1]
                }
                root = gfMultiply(root, 0x02)
            }
            return result
        }

        internal fun rsRemainder(data: ByteArray, divisor: IntArray): ByteArray {
            val result = IntArray(divisor.size)
            for (b in data) {
                val factor = (b.toInt() and 0xFF) xor result[0]
                System.arraycopy(result, 1, result, 0, result.size - 1)
                result[result.size - 1] = 0
                for (i in result.indices) result[i] = result[i] xor gfMultiply(divisor[i], factor)
            }
            return ByteArray(result.size) { result[it].toByte() }
        }

        private fun gfMultiply(x: Int, y: Int): Int {
            var z = 0
            for (i in 7 downTo 0) {
                z = (z shl 1) xor ((z ushr 7) * 0x11D)
                z = z xor (((y ushr i) and 1) * x)
            }
            return z
        }

        /** The 15 format bits: the level and the mask, with their BCH code and the standard's XOR. */
        internal fun formatBits(level: Level, mask: Int): Int {
            val data = level.bits shl 3 or mask
            var rem = data
            repeat(10) { rem = (rem shl 1) xor ((rem ushr 9) * 0x537) }
            return (data shl 10 or rem) xor 0x5412
        }

        /** The 18 version bits, from version 7 on. */
        internal fun versionBits(v: Int): Int {
            var rem = v
            repeat(12) { rem = (rem shl 1) xor ((rem ushr 11) * 0x1F25) }
            return v shl 12 or rem
        }

        internal fun alignmentCenters(v: Int): IntArray = ALIGN[v - 1]

        // Index by Level.ordinal (L, M, Q, H), then version - 1.
        private val EC_PER_BLOCK = arrayOf(
            intArrayOf(7, 10, 15, 20, 26, 18, 20, 24, 30, 18),
            intArrayOf(10, 16, 26, 18, 24, 16, 18, 22, 22, 26),
            intArrayOf(13, 22, 18, 26, 18, 24, 18, 22, 20, 24),
            intArrayOf(17, 28, 22, 16, 22, 28, 26, 26, 24, 28),
        )

        /** Blocks of the shorter length, that length, and blocks one codeword longer. */
        private val BLOCKS = arrayOf(
            arrayOf(t(1, 19, 0), t(1, 34, 0), t(1, 55, 0), t(1, 80, 0), t(1, 108, 0), t(2, 68, 0), t(2, 78, 0), t(2, 97, 0), t(2, 116, 0), t(2, 68, 2)),
            arrayOf(t(1, 16, 0), t(1, 28, 0), t(1, 44, 0), t(2, 32, 0), t(2, 43, 0), t(4, 27, 0), t(4, 31, 0), t(2, 38, 2), t(3, 36, 2), t(4, 43, 1)),
            arrayOf(t(1, 13, 0), t(1, 22, 0), t(2, 17, 0), t(2, 24, 0), t(2, 15, 2), t(4, 19, 0), t(2, 14, 4), t(4, 18, 2), t(4, 16, 4), t(6, 19, 2)),
            arrayOf(t(1, 9, 0), t(1, 16, 0), t(2, 13, 0), t(4, 9, 0), t(2, 11, 2), t(4, 15, 0), t(4, 13, 1), t(4, 14, 2), t(4, 12, 4), t(6, 15, 2)),
        )

        private val ALIGN = arrayOf(
            intArrayOf(), intArrayOf(6, 18), intArrayOf(6, 22), intArrayOf(6, 26), intArrayOf(6, 30),
            intArrayOf(6, 34), intArrayOf(6, 22, 38), intArrayOf(6, 24, 42), intArrayOf(6, 26, 46), intArrayOf(6, 28, 50),
        )

        private fun t(a: Int, b: Int, c: Int) = Triple(a, b, c)
    }

    private class Bits {
        private val bits = ArrayList<Boolean>()
        val length get() = bits.size
        fun add(value: Int, count: Int) { for (i in count - 1 downTo 0) bits.add(((value ushr i) and 1) == 1) }
        fun bytes(): ByteArray = ByteArray(bits.size / 8) { i ->
            var b = 0
            for (j in 0 until 8) b = b shl 1 or if (bits[i * 8 + j]) 1 else 0
            b.toByte()
        }
    }

    /** The symbol being made: its modules, and which of them are the patterns no data or mask touches. */
    private class Grid(val size: Int) {
        val modules = BooleanArray(size * size)
        val fixed = BooleanArray(size * size)

        fun set(row: Int, col: Int, dark: Boolean) {
            modules[row * size + col] = dark
            fixed[row * size + col] = true
        }

        fun functionPatterns(v: Int) {
            for (i in 0 until size) {
                set(6, i, i % 2 == 0)
                set(i, 6, i % 2 == 0)
            }
            finder(3, 3)
            finder(3, size - 4)
            finder(size - 4, 3)
            val centers = alignmentCenters(v)
            val last = centers.size - 1
            for (i in centers.indices) for (j in centers.indices) {
                if (i == 0 && j == 0 || i == 0 && j == last || i == last && j == 0) continue
                for (dr in -2..2) for (dc in -2..2) set(centers[i] + dr, centers[j] + dc, maxOf(kotlin.math.abs(dr), kotlin.math.abs(dc)) != 1)
            }
            // Reserved now, written once the mask is chosen.
            format(Level.L, 0)
            if (v >= 7) {
                val bits = versionBits(v)
                for (i in 0 until 18) {
                    val dark = ((bits ushr i) and 1) == 1
                    val a = size - 11 + i % 3
                    val b = i / 3
                    set(b, a, dark)
                    set(a, b, dark)
                }
            }
        }

        private fun finder(row: Int, col: Int) {
            for (dr in -4..4) for (dc in -4..4) {
                val r = row + dr
                val c = col + dc
                if (r !in 0 until size || c !in 0 until size) continue
                val d = maxOf(kotlin.math.abs(dr), kotlin.math.abs(dc))
                set(r, c, d != 2 && d != 4)
            }
        }

        fun format(level: Level, mask: Int) {
            val bits = formatBits(level, mask)
            fun bit(i: Int) = ((bits ushr i) and 1) == 1
            for (i in 0..5) set(i, 8, bit(i))
            set(7, 8, bit(6))
            set(8, 8, bit(7))
            set(8, 7, bit(8))
            for (i in 9 until 15) set(8, 14 - i, bit(i))
            for (i in 0 until 8) set(8, size - 1 - i, bit(i))
            for (i in 8 until 15) set(size - 15 + i, 8, bit(i))
            set(size - 8, 8, true)
        }

        /** The codewords up and down the columns in pairs, from the bottom right, stepping over the timing column. */
        fun place(data: ByteArray) {
            var i = 0
            var right = size - 1
            while (right >= 1) {
                if (right == 6) right = 5
                for (vert in 0 until size) for (j in 0..1) {
                    val col = right - j
                    val upward = ((right + 1) and 2) == 0
                    val row = if (upward) size - 1 - vert else vert
                    if (!fixed[row * size + col] && i < data.size * 8) {
                        modules[row * size + col] = ((data[i ushr 3].toInt() ushr (7 - (i and 7))) and 1) == 1
                        i++
                    }
                }
                right -= 2
            }
        }

        /** Masking twice undoes it. */
        fun applyMask(mask: Int) {
            for (r in 0 until size) for (c in 0 until size) {
                if (fixed[r * size + c]) continue
                val flip = when (mask) {
                    0 -> (r + c) % 2 == 0
                    1 -> r % 2 == 0
                    2 -> c % 3 == 0
                    3 -> (r + c) % 3 == 0
                    4 -> (r / 2 + c / 3) % 2 == 0
                    5 -> r * c % 2 + r * c % 3 == 0
                    6 -> (r * c % 2 + r * c % 3) % 2 == 0
                    else -> ((r + c) % 2 + r * c % 3) % 2 == 0
                }
                if (flip) modules[r * size + c] = !modules[r * size + c]
            }
        }

        private fun at(r: Int, c: Int) = modules[r * size + c]

        fun penalty(): Int {
            var score = 0
            // Runs of five or more alike, along rows and columns.
            for (horizontal in listOf(true, false)) for (a in 0 until size) {
                var run = 1
                for (b in 1 until size) {
                    val same = if (horizontal) at(a, b) == at(a, b - 1) else at(b, a) == at(b - 1, a)
                    if (same) run++ else { if (run >= 5) score += run - 2; run = 1 }
                }
                if (run >= 5) score += run - 2
            }
            // Two-by-two blocks alike.
            for (r in 0 until size - 1) for (c in 0 until size - 1) {
                val d = at(r, c)
                if (d == at(r, c + 1) && d == at(r + 1, c) && d == at(r + 1, c + 1)) score += 3
            }
            // What looks like a finder: 1011101 with four light on one side.
            fun light(r: Int, c: Int) = r !in 0 until size || c !in 0 until size || !at(r, c)
            for (r in 0 until size) for (c in 0 until size) {
                for (horizontal in listOf(true, false)) {
                    fun d(k: Int) = if (horizontal) !light(r, c + k) else !light(r + k, c)
                    if (d(0) && !d(1) && d(2) && d(3) && d(4) && !d(5) && d(6)) {
                        val before = (1..4).all { !d(-it) }
                        val after = (7..10).all { !d(it) }
                        if (before || after) score += 40
                    }
                }
            }
            // How far the dark share is from half, in steps of five per cent.
            val darkCount = modules.count { it }
            score += kotlin.math.abs(darkCount * 2 - modules.size) * 10 / modules.size * 10
            return score
        }
    }
}
