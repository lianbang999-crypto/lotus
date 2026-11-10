package org.foyue.lotus.core

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** Runs against the real bundled tables (app/src/main/assets/script). */
class ChineseScriptTest {
    private val script = ChineseScript(open = { File("src/main/assets", it).inputStream() })

    private suspend fun t(s: String) = script.toTraditional().convert(s)
    private suspend fun s(s: String) = script.toSimplified().convert(s)

    @Test
    fun simplifiedToTraditionalUsesContext() = runTest {
        assertEquals("南無阿彌陀佛", t("南无阿弥陀佛"))
        assertEquals("信願念佛，求生西方。", t("信愿念佛，求生西方。"))
        assertEquals("以後", t("以后"))
        assertEquals("皇后", t("皇后"))
        assertEquals("頭髮", t("头发"))
        assertEquals("發願", t("发愿"))
    }

    @Test
    fun traditionalUsesTaiwanStandardCharacters() = runTest {
        assertEquals("為", t("为"))
        assertEquals("這裡", t("这里"))
        assertEquals("眾生", t("众生"))
    }

    @Test
    fun buddhistUsageIsKept() = runTest {
        assertEquals("貪瞋癡", t("贪瞋痴"))
        // OpenCC writes the colloquial 唸佛 / 默唸; the texts mean 念.
        assertEquals("念佛", t("念佛"))
        assertEquals("默念佛號", t("默念佛号"))
        assertEquals("念經", t("念经"))
        assertEquals("布施", t("布施"))
        assertEquals("回向偈", t("回向偈"))
        // 云 "says" after the one who says it, though no stop follows.
        assertEquals("彼云法界，則包括無遺。汝云大千", t("彼云法界，则包括无遗。汝云大千"))
        assertEquals("佛經云", t("佛经云"))
        assertEquals("白雲浮雲", t("白云浮云"))
        assertEquals("回向西方", t("回向西方"))
        // A book's volumes, not 捲上 "to roll up".
        assertEquals("卷上 · 書", t("卷上 · 书"))
        assertEquals("卷下 · 記", t("卷下 · 记"))
        // 咸 "all" is not 鹹 "salty", yet salt stays salt.
        assertEquals("此語舉世咸知，此道舉世咸昧", t("此语举世咸知，此道举世咸昧"))
        assertEquals("咸皆得度", t("咸皆得度"))
        assertEquals("絕無鹹水", t("绝无咸水"))
        assertEquals("水皆鹹苦", t("水皆咸苦"))
        assertEquals("異鹹淡劣味", t("异咸淡劣味"))
    }

    @Test
    fun yunBeforeAQuotationIsSaysNotCloud() = runTest {
        assertEquals("經云：", t("经云："))
        assertEquals("古德云，", t("古德云，"))
        assertEquals("菩薩云：「我不敢輕於汝等」", t("菩萨云：「我不敢轻于汝等」"))
        assertEquals("云何", t("云何"))
        // Clouds stay clouds.
        assertEquals("烏雲", t("乌云"))
        assertEquals("雲棲", t("云栖"))
        assertEquals("浮雲，", t("浮云，"))
    }

    @Test
    fun traditionalToSimplified() = runTest {
        assertEquals("南无阿弥陀佛", s("南無阿彌陀佛"))
        assertEquals("净土", s("淨土"))
        assertEquals("为", s("為"))
    }

    @Test
    fun textOutsideTheTablesPassesThrough() = runTest {
        assertEquals("abc 123 。", t("abc 123 。"))
        // A supplementary-plane character is not split.
        assertEquals("𠀀", t("𠀀"))
        assertEquals("", t(""))
    }

    @Test
    fun searchVariantsCoverBothScripts() = runTest {
        assertEquals(listOf("净土", "淨土"), script.variants(" 净土 "))
        assertEquals(listOf("淨土", "净土"), script.variants("淨土"))
        assertEquals(listOf("abc"), script.variants("abc"))
        assertEquals(emptyList<String>(), script.variants("  "))
    }

    @Test
    fun sourceDisplayLeavesTextAlone() {
        assertEquals("南无阿弥陀佛", ScriptDisplay.Source("南无阿弥陀佛"))
    }
}
