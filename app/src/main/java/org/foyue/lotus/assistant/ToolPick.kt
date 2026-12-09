package org.foyue.lotus.assistant

/**
 * Which tools go with a question, worked out on the phone with no model (docs/PERFORMANCE.md,
 * 聊天的延遲). Every round carries the whole tool list in its prefill — measured at about 7,500
 * characters of JSON beside 7,400 of instructions — and a question that needs one lookup sends
 * all of it twice. So the sets nothing in the question points at are left out.
 *
 * It is a cut, never a guess at what 蓮寶 may need: the journal and the books stay in every
 * question, because a word about 手帳 can come in the middle of a 請教 and a tool it was not
 * given is a tool it cannot look in — and 不妄語 would then have it answer from memory. Only
 * the sets a question plainly asks for are added: 聽 (the recordings), the web, and a count the
 * user said themselves. Each set is the same every time, so the model service's prefix cache
 * holds a few whole shapes rather than a new one per question.
 */
object ToolPick {
    /** 聽: a recording, a series, the player. ListenTools also keeps them while something plays, so 下一集 works. */
    private val LISTEN = Regex(
        "聽|听|播|錄音|录音|音頻|音频|講經|讲经|開示錄|开示录|唱誦|唱诵|佛號|佛号|" +
            "暫停|暂停|繼續|继续|下一集|上一集|定時|定时|關掉|关掉|音量|" +
            "listen|play|pause|resume|recording|audio|episode",
        RegexOption.IGNORE_CASE,
    )

    /** The web: what is going on outside the books and the phone. */
    private val WEB = Regex(
        "上網|上网|網路|网络|網上|网上|搜尋|搜寻|搜索|google|谷歌|百度|" +
            "法會|法会|活動|活动|報名|报名|地址|電話|电话|怎麼去|怎么去|開放時間|开放时间|門票|门票|" +
            "新聞|新闻|消息|天氣|天气|https?://|www\\.|" +
            "search|online|website|news|weather",
        RegexOption.IGNORE_CASE,
    )

    /**
     * A count the user says of their own 功課 (「剛念了五百聲」): it needs a number, so a question
     * with no figure in it anywhere cannot be one.
     */
    private val COUNT_WORD = Regex("念|誦|诵|拜|聲|声|遍|佛號|佛号|功課|功课|補記|补记|count|recit", RegexOption.IGNORE_CASE)
    private val NUMBER = Regex("[0-9]|[一二兩两三四五六七八九十百千萬万幾几半]")

    fun listen(latest: String): Boolean = LISTEN.containsMatchIn(latest)

    fun web(latest: String): Boolean = WEB.containsMatchIn(latest)

    fun count(latest: String): Boolean = COUNT_WORD.containsMatchIn(latest) && NUMBER.containsMatchIn(latest)

    /**
     * Whether the question is one of 請教 — a point of doctrine, a master, a book, a difficulty in
     * practice — so the books can be searched on the phone while the first round is still being
     * asked (`AssistantEngine.headStart`). Wrong here costs only a local search that goes unused.
     */
    private val ASKS = Regex(
        "怎麼辦|怎么办|為什麼|为什么|如何|怎麼修|怎么修|是不是|對不對|对不对|可以嗎|可以吗|" +
            "經|经典|佛法|法師|法师|大師|大师|印光|大安|文鈔|文钞|開示|开示|戒|懺悔|忏悔|" +
            "往生|極樂|极乐|西方|淨土|净土|念佛|持名|信願|信愿|發願|发愿|回向|迴向|" +
            "妄念|散亂|散乱|昏沉|業障|业障|因果|輪迴|轮回|超度|中陰|中阴|" +
            "what does|why|how should|teaching|sutra|master",
        RegexOption.IGNORE_CASE,
    )

    /** A question short enough to be a greeting is not a 請教, whatever words it shares with one. */
    private const val MIN_ASK_LENGTH = 4

    fun asksScripture(latest: String): Boolean = latest.length >= MIN_ASK_LENGTH && ASKS.containsMatchIn(latest)
}
