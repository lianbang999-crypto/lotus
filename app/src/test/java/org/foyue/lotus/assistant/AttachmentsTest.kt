package org.foyue.lotus.assistant

import java.io.File
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.foyue.lotus.assistant.AssistantEngine.Companion.toLlm
import org.foyue.lotus.assistant.OpenAiCompatModel.Companion.toJson
import org.foyue.lotus.data.ChatMessage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class AttachmentsTest {
    @get:Rule val tmp = TemporaryFolder()

    /** Message id → its files, as the store keeps them. */
    private class Fake(val files: Map<String, List<Attachment>>) : AttachmentSource {
        override fun of(id: String) = files[id].orEmpty()
        override fun keep(id: String, staged: List<Attachment>) = Unit
    }

    private fun picture(name: String) = Attachment(tmp.newFile("$name.jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }, AttachmentKind.Image, name)

    private fun user(id: String, text: String) = ChatMessage(id, "t", fromUser = true, text = text, createdAt = 0)

    @Test
    fun aPictureGoesAsAnImagePartBesideTheWords() {
        val o = LlmMessage.User("這是什麼字？", listOf("data:image/jpeg;base64,AQID")).toJson()
        val parts = o["content"]!!.jsonArray
        assertEquals("text", parts[0].jsonObject["type"]!!.jsonPrimitive.content)
        assertEquals("data:image/jpeg;base64,AQID", parts[1].jsonObject["image_url"]!!.jsonObject["url"]!!.jsonPrimitive.content)
        // Words alone stay a plain string, as every model takes them.
        assertEquals("你好", LlmMessage.User("你好").toJson()["content"]!!.jsonPrimitive.content)
    }

    @Test
    fun onlyTheNewestPicturesAreSentAndAFilesWordsGoAlong() {
        val text = Attachment(tmp.newFile("note.txt").apply { writeText("早課：大悲咒") }, AttachmentKind.Text, "note.txt")
        val old = (1..AssistantEngine.MAX_PICTURES).map { picture("old$it") }
        val store = Fake(mapOf("a" to old, "b" to listOf(picture("new"), text)))
        val sent = listOf(user("a", "看看"), user("b", "")).toLlm(store).map { it as LlmMessage.User }
        assertEquals(1, sent[1].images.size)
        assertTrue(sent[1].text.contains("早課：大悲咒"))
        // A message whose pictures begin within the limit goes whole; the service keeps the newest six.
        assertEquals(AssistantEngine.MAX_PICTURES, sent[0].images.size)
        assertTrue(sent[0].text.endsWith("看看"))
    }

    @Test
    fun picturesPastTheLimitGoAsAWordOnly() {
        val store = Fake(mapOf("a" to listOf(picture("old")), "b" to (1..AssistantEngine.MAX_PICTURES).map { picture("n$it") }))
        val sent = listOf(user("a", "第一張"), user("b", "這些呢")).toLlm(store).map { it as LlmMessage.User }
        assertEquals(emptyList<String>(), sent[0].images)
        assertTrue(sent[0].text.contains("〔附上的圖片：old"))
    }

    @Test
    fun ownKeyOnSiliconFlowSwitchesToTheModelThatSees() {
        val pictured = listOf(LlmMessage.User("看", listOf("data:x")))
        val own = ModelEndpoint(OpenAiCompatModel.SILICONFLOW, "deepseek-ai/DeepSeek-V3", "k")
        assertEquals(OpenAiCompatModel.VISION_MODEL, OpenAiCompatModel.modelFor(own, pictured))
        assertEquals("deepseek-ai/DeepSeek-V3", OpenAiCompatModel.modelFor(own, listOf(LlmMessage.User("看"))))
        assertEquals("gpt-x", OpenAiCompatModel.modelFor(ModelEndpoint("https://other.example/v1", "gpt-x", "k"), pictured))
    }

    @Test
    fun aKeptFileIsReadBackByItsName() {
        val a = AttachmentStore.read(File(tmp.root, "00-收據 · 1.jpg"))!!
        assertEquals(AttachmentKind.Image, a.kind)
        assertEquals("收據 · 1", a.name)
    }
}
