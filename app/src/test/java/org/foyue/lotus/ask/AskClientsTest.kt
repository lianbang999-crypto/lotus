package org.foyue.lotus.ask

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class AskClientsTest {
    private val server = MockWebServer()
    private val http = OkHttpClient()

    @Before
    fun start() = server.start()

    @After
    fun stop() = server.close()

    private fun base() = server.url("/").toString().trimEnd('/')

    @Test
    fun foyueStreamsSourcesThenTextThenVerdict() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .addHeader("Content-Type", "text/event-stream")
                .body(
                    "event: sources\ndata: [{\"n\":1,\"title\":\"念佛号时，总是有妄念进来\",\"series\":\"学佛问答\",\"path\":\"qa/181.txt\",\"kind\":\"问答\",\"x\":\"首先要看到妄念\"}]\n\n" +
                        "event: delta\ndata: {\"text\":\"妄念\"}\n\n" +
                        ": keep-alive\n\n" +
                        "event: delta\ndata: {\"text\":\"不怕[1]\"}\n\n" +
                        "event: done\ndata: {\"verify\":{\"faithful\":true},\"topScore\":0.9}\n\n",
                )
                .build(),
        )
        val events = FoyueAskClient(http, base(), Dispatchers.IO).ask(AskRequest("念佛妄念多怎么办")).toList()

        val sources = (events[0] as AskEvent.Sources).sources
        assertEquals(RawSource(1, "qa/181.txt", "念佛号时，总是有妄念进来", "学佛问答", "首先要看到妄念"), sources.single())
        assertEquals("妄念不怕[1]", events.filterIsInstance<AskEvent.Delta>().joinToString("") { it.text })
        assertEquals(AskEvent.Done(true), events.last())

        val body = Json.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject
        assertEquals("念佛妄念多怎么办", body["q"]!!.jsonPrimitive.content)
    }

    @Test
    fun foyueFoldsAQuoteIntoItsSingleQuestion() {
        val q = FoyueAskClient.question(
            AskRequest("如何落实？", quote = Quote("da-s01-01", "s01/01.txt", 3, "第一讲", "信愿念佛，求生西方")),
        )
        assertEquals("关于《第一讲》这段开示：“信愿念佛，求生西方”。如何落实？", q)
    }

    @Test
    fun wenchaoSendsKeyAndArticleAndReadsNdjson() = runBlocking {
        server.enqueue(
            MockResponse.Builder()
                .addHeader("Content-Type", "application/x-ndjson")
                .body(
                    "{\"type\":\"meta\",\"passages\":[{\"n\":1,\"aid\":\"jx-002\",\"title\":\"复蔡契诚居士书三\",\"text\":\"敦伦尽分\\n（白话）敦笃伦常\",\"volName\":\"白话精选读本\"}]}\n" +
                        "{\"type\":\"delta\",\"text\":\"答\"}\n" +
                        "{\"type\":\"done\",\"verify\":{\"faithful\":false}}\n",
                )
                .build(),
        )
        val quote = Quote("jx-002", "jx-002", 0, "复蔡契诚居士书三", "敦伦尽分")
        val events = WenchaoAskClient(http, endpoint = { "${base()}/api/ai" to "k-123" }, io = Dispatchers.IO)
            .ask(AskRequest("这是什么意思", listOf(Turn(true, "前问"), Turn(false, "前答")), quote))
            .toList()

        assertEquals("jx-002", (events[0] as AskEvent.Sources).sources.single().sourceRef)
        assertEquals(AskEvent.Done(false), events.last())

        val request = server.takeRequest()
        assertEquals("Bearer k-123", request.headers["Authorization"])
        val body = Json.parseToJsonElement(request.body!!.utf8()).jsonObject
        assertEquals("jx-002", body["articleId"]!!.jsonPrimitive.content)
        val messages = body["messages"]!!.jsonArray
        assertEquals(3, messages.size)
        assertTrue(messages.last().jsonObject["content"]!!.jsonPrimitive.content.contains("敦伦尽分"))
    }

    @Test
    fun wenchaoWithNowhereToAskFailsBeforeAnyRequest() = runBlocking {
        try {
            WenchaoAskClient(http, endpoint = { throw AskFailure(AskFailure.Kind.NeedsKey) }, io = Dispatchers.IO).ask(AskRequest("问")).toList()
            fail("expected NeedsKey")
        } catch (e: AskFailure) {
            assertEquals(AskFailure.Kind.NeedsKey, e.kind)
        }
        assertEquals(0, server.requestCount)
    }

    private val oneAnswer = "event: sources\ndata: []\n\nevent: delta\ndata: {\"text\":\"答\"}\n\nevent: done\ndata: {}\n\n"

    @Test
    fun daanIsAskedThroughTheServiceWithTheInstallToken() = runBlocking {
        server.enqueue(MockResponse.Builder().addHeader("Content-Type", "text/event-stream").body(oneAnswer).build())
        val client = FoyueAskClient(http, "https://unused.invalid", Dispatchers.IO, proxy = { "${base()}/v1/ask/daan" to "tok" })
        val events = client.ask(AskRequest("念佛")).toList()

        assertEquals("答", events.filterIsInstance<AskEvent.Delta>().single().text)
        val r = server.takeRequest()
        assertEquals("/v1/ask/daan", r.url.encodedPath)
        assertEquals("Bearer tok", r.headers["Authorization"])
        assertEquals(1, server.requestCount)
    }

    @Test
    fun anOlderServiceWithoutTheDoorIsPassedByForFoyueItself() = runBlocking {
        server.enqueue(MockResponse.Builder().code(404).body("{\"error\":{\"code\":\"not_found\",\"message\":\"Not found\"}}").build())
        server.enqueue(MockResponse.Builder().addHeader("Content-Type", "text/event-stream").body(oneAnswer).build())
        val client = FoyueAskClient(http, base(), Dispatchers.IO, proxy = { "${base()}/v1/ask/daan" to "tok" })
        val events = client.ask(AskRequest("念佛")).toList()

        assertEquals("答", events.filterIsInstance<AskEvent.Delta>().single().text)
        assertEquals("/v1/ask/daan", server.takeRequest().url.encodedPath)
        val direct = server.takeRequest()
        assertEquals("/api/ask", direct.url.encodedPath)
        assertNull(direct.headers["Authorization"])
    }

    @Test
    fun creditsRunOutAreSaidNotGoneAround() = runBlocking {
        server.enqueue(MockResponse.Builder().code(429).body("{\"error\":{\"message\":\"今天的免費積分用完了\"}}").build())
        try {
            FoyueAskClient(http, base(), Dispatchers.IO, proxy = { "${base()}/v1/ask/daan" to "tok" }).ask(AskRequest("念佛")).toList()
            fail("expected RateLimited")
        } catch (e: AskFailure) {
            assertEquals(AskFailure.Kind.RateLimited, e.kind)
        }
        assertEquals(1, server.requestCount)
    }

    @Test
    fun refusalsKeepTheServicesOwnWords() = runBlocking {
        server.enqueue(MockResponse.Builder().code(429).body("{\"reply\":\"今日提问已达上限，请明日再来。\"}").build())
        try {
            FoyueAskClient(http, base(), Dispatchers.IO).ask(AskRequest("问题")).toList()
            fail("expected RateLimited")
        } catch (e: AskFailure) {
            assertEquals(AskFailure.Kind.RateLimited, e.kind)
            assertEquals("今日提问已达上限，请明日再来。", e.message)
        }
    }

    @Test
    fun serverErrorsAreUnavailableWithoutLeakingHtml() = runBlocking {
        server.enqueue(MockResponse.Builder().code(502).body("<html>bad gateway</html>").build())
        try {
            FoyueAskClient(http, base(), Dispatchers.IO).ask(AskRequest("问题")).toList()
            fail("expected Unavailable")
        } catch (e: AskFailure) {
            assertEquals(AskFailure.Kind.Unavailable, e.kind)
            assertNull(e.message)
        }
    }
}
