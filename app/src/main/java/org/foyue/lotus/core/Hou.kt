package org.foyue.lotus.core

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * The 七十二候: each of the 二十四節氣 parted into three, about five days each, and named after what is seen in
 * that while (東風解凍, 玄鳥至, 萍始生 …), as the 逸周書's 時訓解 and the 禮記's 月令 name them and 吳澄's
 * 月令七十二候集解 explains them. A 候 begins on its term's day ([SolarTerms]) and every five days after; the third
 * runs on to the next term, as a term is fourteen to sixteen days long.
 */
object Hou {
    /** All seventy-two, three to a term, in the order of [SolarTerms.NAMES]: from 小寒's first. */
    val NAMES = listOf(
        "雁北鄉", "鵲始巢", "雉始雊", // 小寒
        "雞始乳", "征鳥厲疾", "水澤腹堅", // 大寒
        "東風解凍", "蟄蟲始振", "魚陟負冰", // 立春
        "獺祭魚", "候雁北", "草木萌動", // 雨水
        "桃始華", "倉庚鳴", "鷹化為鳩", // 驚蟄
        "玄鳥至", "雷乃發聲", "始電", // 春分
        "桐始華", "田鼠化為鴽", "虹始見", // 清明
        "萍始生", "鳴鳩拂其羽", "戴勝降于桑", // 穀雨
        "螻蟈鳴", "蚯蚓出", "王瓜生", // 立夏
        "苦菜秀", "靡草死", "麥秋至", // 小滿
        "螳螂生", "鵙始鳴", "反舌無聲", // 芒種
        "鹿角解", "蜩始鳴", "半夏生", // 夏至
        "溫風至", "蟋蟀居壁", "鷹始摯", // 小暑
        "腐草為螢", "土潤溽暑", "大雨時行", // 大暑
        "涼風至", "白露降", "寒蟬鳴", // 立秋
        "鷹乃祭鳥", "天地始肅", "禾乃登", // 處暑
        "鴻雁來", "玄鳥歸", "群鳥養羞", // 白露
        "雷始收聲", "蟄蟲坯戶", "水始涸", // 秋分
        "鴻雁來賓", "雀入大水為蛤", "菊有黃華", // 寒露
        "豺乃祭獸", "草木黃落", "蟄蟲咸俯", // 霜降
        "水始冰", "地始凍", "雉入大水為蜃", // 立冬
        "虹藏不見", "天氣上升地氣下降", "閉塞而成冬", // 小雪
        "鶡鴠不鳴", "虎始交", "荔挺出", // 大雪
        "蚯蚓結", "麋角解", "水泉動", // 冬至
    )

    /** Which of the seventy-two [day] falls in, 0 (小寒's first) to 71, or -1 outside the table of terms. */
    fun of(day: LocalDate): Int {
        val year = SolarTerms.days(day.year) ?: return -1
        var term = -1
        for (k in 0 until 24) {
            if (!LocalDate.of(day.year, k / 2 + 1, year[k]).isAfter(day)) term = k
        }
        val start = if (term >= 0) {
            LocalDate.of(day.year, term / 2 + 1, year[term])
        } else {
            // Before this year's 小寒: still in last year's 冬至.
            val last = SolarTerms.days(day.year - 1) ?: return -1
            term = 23
            LocalDate.of(day.year - 1, 12, last[23])
        }
        val into = ChronoUnit.DAYS.between(start, day).toInt()
        return term * 3 + (into / 5).coerceAtMost(2)
    }

    /** The term [hou] falls in. */
    fun termOf(hou: Int): String = SolarTerms.NAMES[hou / 3]

    /** 0, 1 or 2: the term's first, second or third 候 (初候, 二候, 三候). */
    fun placeIn(hou: Int): Int = hou % 3
}
