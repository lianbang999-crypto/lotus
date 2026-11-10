package org.foyue.lotus.ui.lotus

/**
 * One lotus: root to tip. The nine echo the sutra's nine grades only in the eye of whoever knows them: they have
 * plain keys and no names on the screen, nobody is told which is which, and all are free for good, as
 * a higher grade's colour must be neither bought nor earned. [seven] gives each petal one of the seven treasures.
 */
internal class Bloom(
    val key: String,
    val root: Int, val mid: Int, val tip: Int, val edge: Int, val vein: Int, val glow: Int,
    val seven: Boolean = false,
)

private fun c(hex: Long) = hex.toInt()

internal val BLOOMS = listOf(
    Bloom("red", c(0xFFF9EAD6), c(0xFFFDEEE3), c(0xFFF6AAA8), c(0xFFEE8F90), c(0xFFD98A86), c(0xFFFFE6DC)),
    Bloom("diamond", c(0xFFFFFFFF), c(0xFFF8F9FC), c(0xFFE6E8F3), c(0xFFCFCAF0), c(0xFFAAB0CC), c(0xFFF4F2FF)),
    Bloom("violet", c(0xFFFFF7E2), c(0xFFFBE6C9), c(0xFFDCAECB), c(0xFFC48FC0), c(0xFFB0749F), c(0xFFFFE7C2)),
    Bloom("gold", c(0xFFFFFBEE), c(0xFFFDF0C8), c(0xFFF4D78F), c(0xFFE6BA5C), c(0xFFCF9D3B), c(0xFFFFF0BD)),
    Bloom("white", c(0xFFFFFFFF), c(0xFFFCFBF8), c(0xFFF1EEE6), c(0xFFD9D4C7), c(0xFFB9B4A4), c(0xFFFFF5D8)),
    Bloom("seven", c(0xFFFBF3E6), c(0xFFFFFFFF), c(0xFFFFFFFF), c(0xFFC9C0D3), c(0xFFA79FB2), c(0xFFFFF3E0), seven = true),
    Bloom("blue", c(0xFFFCFEFF), c(0xFFE6F4F9), c(0xFFA8D6EA), c(0xFF78B9D8), c(0xFF5C9FC0), c(0xFFDCF4FF)),
    Bloom("yellow", c(0xFFFFFEF6), c(0xFFFEF9DC), c(0xFFF6EBA9), c(0xFFE2D27C), c(0xFFC9B95A), c(0xFFFFF9CF)),
    Bloom("sun", c(0xFFFFF6CC), c(0xFFFFD488), c(0xFFF27F50), c(0xFFE25B3A), c(0xFFC8532E), c(0xFFFFDF94)),
)

/** The seven treasures, soft and strong: gold, silver, 琉璃, 玻瓈, 硨磲, 赤珠, 瑪瑙. */
internal val SEVEN = listOf(
    c(0xFFFFF6DC) to c(0xFFF5D27C), c(0xFFFBFCFE) to c(0xFFC5CCD8), c(0xFFEEF4FF) to c(0xFF86A6E6), c(0xFFFFFFFF) to c(0xFFDBE9F1),
    c(0xFFFFFDF6) to c(0xFFECE3CD), c(0xFFFFF0EE) to c(0xFFEE8D92), c(0xFFFFF1E6) to c(0xFFEE9A60),
)

/** What is woven or sewn onto a bib. */
internal enum class BibWork { Plain, Pearls, Scroll, Rosette, GoldLotus }

/** How a bib comes to be worn. */
internal enum class BibKind {
    /** Everyone's, for good. */
    Free,

    /** Only on its own day, for everyone; gone again the day after. */
    Holy,
}

/** One 肚兜. [key] is stored, so it never changes. */
internal class Bib(val key: String, val cloth: Int, val kind: BibKind, val work: BibWork = BibWork.Plain, val workColor: Int = c(0xFFEFC468))

internal val BIBS = listOf(
    Bib("cinnabar", c(0xFFDB6258), BibKind.Free),
    Bib("azurite", c(0xFF4C78B4), BibKind.Free),
    Bib("malachite", c(0xFF4E9C84), BibKind.Free),
    Bib("lotus", c(0xFFEDA9A2), BibKind.Free),
    Bib("pearls", c(0xFFD5574C), BibKind.Free, BibWork.Pearls),
    Bib("scroll", c(0xFF2F8A78), BibKind.Free, BibWork.Scroll),
    Bib("rosette", c(0xFF3D63A8), BibKind.Free, BibWork.Rosette),
    Bib("bath", c(0xFFF2D9A0), BibKind.Holy, BibWork.GoldLotus, c(0xFFC98F2E)),
    Bib("amitabha", c(0xFFB9362E), BibKind.Holy, BibWork.GoldLotus),
    Bib("guanyin", c(0xFFF7F4EE), BibKind.Holy, BibWork.GoldLotus, c(0xFFD2A85A)),
    Bib("rejoice", c(0xFFEFB9B4), BibKind.Holy, BibWork.Rosette),
)

/** The bib that belongs to this lunar day, if any: nothing to collect, it comes and goes with the day. */
internal fun holyBibOf(lunarMonth: Int, lunarDay: Int): String? = when (lunarMonth to lunarDay) {
    4 to 8 -> "bath" // 浴佛節
    11 to 17 -> "amitabha" // 阿彌陀佛聖誕
    2 to 19, 6 to 19, 9 to 19 -> "guanyin" // 觀世音菩薩聖誕、成道、出家
    7 to 15 -> "rejoice" // 佛歡喜日
    else -> null
}

/** What can be worn and shown today, in the order a finger across the bib goes through them. */
internal fun bibsFor(holy: String?): List<Bib> =
    BIBS.filter { it.kind != BibKind.Holy || it.key == holy }.sortedBy { if (it.key == holy) 0 else 1 }

/** What 蓮寶 wears, by its stored keys. */
data class LotusLook(val bloom: String = BLOOMS.first().key, val bib: String = BIBS.first().key)

internal fun bloomOf(key: String) = BLOOMS.firstOrNull { it.key == key } ?: BLOOMS.first()
internal fun bibOf(key: String) = BIBS.firstOrNull { it.key == key } ?: BIBS.first()

/**
 * How much the flower is drawn in by the hour: wide open by day, closing through the evening, half shut through
 * the night, opening again at dawn, as a real lotus does. Nothing is done about it and nothing depends on it.
 */
internal fun nightCloseOf(minuteOfDay: Int): Float {
    val h = minuteOfDay / 60f
    return when {
        h < 4.5f -> 1f
        h < 6.5f -> 1f - (h - 4.5f) / 2f
        h < 18f -> 0f
        h < 22f -> (h - 18f) / 4f
        else -> 1f
    }
}

/** 常以清旦: the hours a morning's flowers fall most often. */
internal fun isClearDawn(minuteOfDay: Int) = minuteOfDay in (5 * 60)..(9 * 60)
