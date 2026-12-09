package org.foyue.lotus.data

/**
 * The words that mean the same thing when 關於我 is searched for a question ([MemoryRank]).
 * Which memories bear on a question is worked out on the phone by the words they share, so
 * 「媽媽住在台中」 was found by 「媽媽好些沒有」 and missed by 「我母親怎麼樣」 — the same person,
 * another word. Both sides of the comparison are put through [canonical] first, so one spelling
 * stands for the group.
 *
 * It rewrites nothing that is kept, shown or sent: only the copy the ranking counts words in.
 * The groups are kept to what 蓮寶 is actually asked about — family, the body, practice, work,
 * the words for feeling unwell — because a wrong grouping would quietly pull up the wrong memory,
 * and 不妄語 has it answer on what the user really said.
 */
object MemoryWords {
    private val GROUPS: List<Pair<String, List<String>>> = listOf(
        // Family. 媽/爸 alone are left out: 媽祖, 爸爸的朋友 and the like would be caught by them.
        "母親" to listOf("媽媽", "我媽", "老媽", "家母", "母親", "娘"),
        "父親" to listOf("爸爸", "我爸", "老爸", "家父", "父親", "爹"),
        "丈夫" to listOf("老公", "先生", "丈夫", "我先生"),
        "妻子" to listOf("老婆", "太太", "妻子", "內人"),
        "孩子" to listOf("小孩", "孩子", "兒子", "女兒", "寶寶"),
        "祖母" to listOf("奶奶", "外婆", "祖母", "外祖母"),
        "祖父" to listOf("爺爺", "外公", "祖父", "外祖父"),
        // The body and sleep: the words people reach for when something is wrong.
        "失眠" to listOf("失眠", "睡不好", "睡不着", "睡不著", "睡不安", "淺眠"),
        "身體不好" to listOf("身體不好", "身體不適", "不舒服", "生病", "病了"),
        "住院" to listOf("住院", "入院", "開刀", "手術"),
        "高血壓" to listOf("高血壓", "血壓高"),
        // Practice.
        "念佛" to listOf("念佛", "持名", "稱名", "念彌陀", "念阿彌陀佛"),
        "早課" to listOf("早課", "晨課"),
        "晚課" to listOf("晚課", "暮課"),
        "吃素" to listOf("吃素", "素食", "持齋", "齋戒"),
        "共修" to listOf("共修", "法會", "佛七", "打佛七"),
        // 心裡亂 is left out on purpose: it is a feeling, and 妄念 is a term of practice. Taking one
        // for the other would pull up 功課 memories when the user only said they were upset.
        "妄念" to listOf("妄念", "雜念", "散亂"),
        // Work and the day.
        "工作" to listOf("工作", "上班", "公司", "職場"),
        "加班" to listOf("加班", "趕工"),
        "考試" to listOf("考試", "大考", "升學"),
    )

    /** Each spelling to the one that stands for its group, longest first so 我媽 beats 媽. */
    private val TO_CANONICAL: List<Pair<String, String>> =
        GROUPS.flatMap { (head, words) -> words.map { it to head } }
            .sortedByDescending { it.first.length }

    /**
     * [text] with each group's words written as the one that stands for the group. Used on both
     * sides of a comparison, never on anything kept or sent.
     */
    fun canonical(text: String): String {
        if (text.isEmpty()) return text
        var out = text
        for ((word, head) in TO_CANONICAL) {
            if (word != head && out.contains(word)) out = out.replace(word, head)
        }
        return out
    }
}
