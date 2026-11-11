package org.foyue.lotus.feature.reader

/**
 * 讀誦: which of the user's own 功課 counted in 遍 an article finishes, if any, so that its end
 * can offer 記一遍. Nothing is counted unless the user taps it.
 *
 * A 功課 matches when its name, with the words titles carry and names leave out (佛說, 菩薩, the
 * scripture a chapter comes from), stands inside the article's title the same way: 「阿彌陀經」
 * in 佛說阿彌陀經, 「普賢行願品」 in 大方廣佛華嚴經普賢菩薩行願品; not 「無量壽經」 in
 * 觀無量壽佛經. A sutra in more than one article (無量壽經 卷上, 卷下) is finished by the last of
 * them, so the offer comes only where the next article's title does not match too.
 *
 * [practices] are the user's own 功課 counted in 遍; [same] puts every name and title into one
 * script, since a title may be in either.
 */
fun recitedPractice(title: String, nextTitle: String?, practices: List<String>, same: (String) -> String = { it }): String? {
    val here = core(same(title))
    val next = nextTitle?.let { core(same(it)) }
    return practices.firstOrNull { p ->
        val name = core(same(p))
        name.length >= 2 && name in here && (next == null || name !in next)
    }
}

private val LEFT_OUT = listOf("大方广佛华严经", "大方廣佛華嚴經", "大佛顶首楞严经", "大佛頂首楞嚴經", "佛说", "佛說", "菩萨", "菩薩")

private fun core(s: String): String =
    LEFT_OUT.fold(s.filterNot { it.isWhitespace() || it == '《' || it == '》' }) { t, w -> t.replace(w, "") }
