package org.foyue.lotus.share

import org.foyue.lotus.share.QrCode.Level
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class QrCodeTest {
    @Test
    fun errorCorrectionIsTheStandardsOwn() {
        // The worked example of the standard's 1-M symbol (HELLO WORLD): its data codewords give these ten.
        val data = intArrayOf(32, 91, 11, 120, 209, 114, 220, 77, 67, 64, 236, 17, 236, 17, 236, 17).map { it.toByte() }.toByteArray()
        val ec = QrCode.rsRemainder(data, QrCode.rsDivisor(10)).map { it.toInt() and 0xFF }
        assertEquals(listOf(196, 35, 39, 119, 235, 215, 231, 226, 93, 23), ec)
    }

    @Test
    fun formatAndVersionBitsAreTheStandardsTables() {
        assertEquals(0b111011111000100, QrCode.formatBits(Level.L, 0))
        assertEquals(0b101010000010010, QrCode.formatBits(Level.M, 0))
        assertEquals(0b011010101011111, QrCode.formatBits(Level.Q, 0))
        assertEquals(0b001011010001001, QrCode.formatBits(Level.H, 0))
        assertEquals(0b100000011001110, QrCode.formatBits(Level.M, 5))
        assertEquals(0x07C94, QrCode.versionBits(7))
        assertEquals(0x085BC, QrCode.versionBits(8))
        assertEquals(0x0A4D3, QrCode.versionBits(10))
    }

    @Test
    fun capacitiesInByteModeAreTheStandardsTable() {
        val table = mapOf(
            1 to listOf(17, 14, 11, 7), 2 to listOf(32, 26, 20, 14), 3 to listOf(53, 42, 32, 24), 4 to listOf(78, 62, 46, 34),
            5 to listOf(106, 84, 60, 44), 6 to listOf(134, 106, 74, 58), 7 to listOf(154, 122, 86, 64), 8 to listOf(192, 152, 108, 84),
            9 to listOf(230, 180, 130, 98), 10 to listOf(271, 213, 151, 119),
        )
        table.forEach { (v, caps) ->
            assertEquals("v$v", caps, listOf(Level.L, Level.M, Level.Q, Level.H).map { QrCode.capacity(v, it) })
        }
    }

    @Test
    fun everyVersionsCodewordsFillItsSymbolExactly() {
        for (v in 1..QrCode.MAX_VERSION) for (level in Level.entries) {
            val data = QrCode.dataCodewords(ByteArray(QrCode.capacity(v, level)) { 0x41 }, v, level)
            assertEquals(QrCode.blocks(v, level).sum(), data.size)
            // Every module not a pattern holds a bit: the codewords and up to seven left over, never fewer.
            val size = v * 4 + 17
            val all = QrCode.interleaved(data, v, level).size * 8
            val remainder = when (v) { 1 -> 0; in 2..6 -> 7; else -> 0 }
            assertEquals("v$v $level", dataModules(v, size), all + remainder)
        }
    }

    @Test
    fun aLinkIsSmallAndStrong() {
        val qr = QrCode.of(ShareLinks.of(Shared.Passage("jy-006", 3)))!!
        assertEquals(29, qr.size)
        val long = QrCode.of("x".repeat(213))!!
        assertEquals(57, long.size)
        assertNull(QrCode.of("x".repeat(272)))
    }

    @Test
    fun finderPatternsStandAtThreeCorners() {
        val qr = QrCode.of("https://lotus.foyue.org/?from=poster")!!
        for ((r, c) in listOf(0 to 0, 0 to qr.size - 7, qr.size - 7 to 0)) {
            for (i in 0 until 7) {
                assertTrue(qr.dark(r, c + i))
                assertTrue(qr.dark(r + 6, c + i))
                assertTrue(qr.dark(r + i, c))
            }
            assertTrue(qr.dark(r + 3, c + 3))
        }
        // The dark module beside the lower finder is always there.
        assertTrue(qr.dark(qr.size - 8, 8))
    }

    /** The symbols written out as rows of 0 and 1 under build/qr-dump, to be read by a real decoder (tools/share/qr_check.swift). */
    @Test
    fun dumpForADecoder() {
        val dir = File("build/qr-dump").apply { mkdirs() }
        val samples = listOf(
            ShareLinks.of(Shared.Passage("jy-006", 3)),
            ShareLinks.of(Shared.Passage("da-qa-0412")),
            ShareLinks.of(Shared.Book("jing-amtj")),
            ShareLinks.of(Shared.Series("wlsjy", 12)),
            ShareLinks.of(Shared.App),
            "南無阿彌陀佛 https://lotus.foyue.org/s?a=sb1-0123&p=45",
            "x".repeat(150),
            "y".repeat(213),
        )
        samples.forEachIndexed { i, text ->
            val qr = QrCode.of(text)!!
            val rows = (0 until qr.size).joinToString("\n") { r -> (0 until qr.size).joinToString("") { c -> if (qr.dark(r, c)) "1" else "0" } }
            File(dir, "qr$i.txt").writeText(text + "\n" + rows)
        }
    }

    /** The modules left for data once every pattern is drawn, worked out from the symbol's geometry alone. */
    private fun dataModules(v: Int, @Suppress("UNUSED_PARAMETER") size: Int): Int {
        var result = (16 * v + 128) * v + 64
        if (v >= 2) {
            val align = v / 7 + 2
            result -= (25 * align - 10) * align - 55
            if (v >= 7) result -= 36
        }
        return result
    }

    @Test
    fun theSameWordsMakeTheSameSymbol() {
        val text = "https://lotus.foyue.org/s?b=q600".toByteArray()
        val a = QrCode.encode(text, 3, Level.M, forceMask = 3)
        val b = QrCode.encode(text, 3, Level.M, forceMask = 3)
        assertArrayEquals(
            BooleanArray(a.size * a.size) { a.dark(it / a.size, it % a.size) },
            BooleanArray(b.size * b.size) { b.dark(it / b.size, it % b.size) },
        )
    }
}
