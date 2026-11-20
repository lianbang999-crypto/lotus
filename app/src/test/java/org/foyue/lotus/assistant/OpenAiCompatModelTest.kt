package org.foyue.lotus.assistant

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.foyue.lotus.ask.AskFailure
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class OpenAiCompatModelTest {
    private val server = MockWebServer()
    private val http = OkHttpClient()

    @Before
    fun start() = server.start()

    @After
    fun stop() = server.close()

    private fun model(key: String? = "sk-test") = OpenAiCompatModel(
        http,
        endpoint = { ModelEndpoint(server.url("/v1").toString(), "test-model", key) },
        io = Dispatchers.IO,
    )

    private fun sse(vararg events: String) = MockResponse.Builder()
        .addHeader("Content-Type", "text/event-stream")
        .body(events.joinToString("") { "data: $it\n\n" } + "data: [DONE]\n\n")
        .build()

    private val tool = ToolSpec("create_record", "新增", buildJsonObject { put("type", "object") })

    @Test
    fun streamsTextThenTheWholeTurn() = runBlocking {
        server.enqueue(
            sse(
                """{"choices":[{"delta":{"role":"assistant","content":"阿彌"}}]}""",
                """{"choices":[{"delta":{"content":"陀佛"}}]}""",
                """{"choices":[{"delta":{},"finish_reason":"stop"}]}""",
            ),
        )
        val events = model().chat(listOf(LlmMessage.User("你好")), emptyList(), null).toList()
        assertEquals(listOf("阿彌", "陀佛"), events.filterIsInstance<LlmEvent.Text>().map { it.delta })
        assertEquals(LlmMessage.Assistant("阿彌陀佛"), (events.last() as LlmEvent.Done).message)

        val request = server.takeRequest()
        assertEquals("/v1/chat/completions", request.url.encodedPath)
        assertEquals("Bearer sk-test", request.headers["Authorization"])
        val body = Json.parseToJsonElement(request.body!!.utf8()).jsonObject
        assertEquals("test-model", body["model"]!!.jsonPrimitive.content)
        assertEquals("true", body["stream"]!!.jsonPrimitive.content)
    }

    @Test
    fun putsToolCallFragmentsBackTogether() = runBlocking {
        server.enqueue(
            sse(
                """{"choices":[{"delta":{"tool_calls":[{"index":0,"id":"call_a","type":"function","function":{"name":"create_record","arguments":""}}]}}]}""",
                """{"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"{\"type\":\"todo\","}}]}}]}""",
                """{"choices":[{"delta":{"tool_calls":[{"index":1,"id":"call_b","function":{"name":"query_records","arguments":"{}"}}]}}]}""",
                """{"choices":[{"delta":{"tool_calls":[{"index":0,"function":{"arguments":"\"title\":\"早課\"}"}}]}}]}""",
                """{"choices":[{"delta":{},"finish_reason":"tool_calls"}]}""",
            ),
        )
        val done = model().chat(listOf(LlmMessage.User("記一下")), listOf(tool), null).toList().last() as LlmEvent.Done
        assertEquals(
            listOf(
                ToolCall("call_a", "create_record", """{"type":"todo","title":"早課"}"""),
                ToolCall("call_b", "query_records", "{}"),
            ),
            done.message.calls,
        )
        val body = Json.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject
        val fn = body["tools"]!!.jsonArray.single().jsonObject["function"]!!.jsonObject
        assertEquals("create_record", fn["name"]!!.jsonPrimitive.content)
    }

    @Test
    fun sendsToolRoundsInTheShapeTheApiExpects() = runBlocking {
        server.enqueue(sse("""{"choices":[{"delta":{"content":"好"}}]}"""))
        val history = listOf(
            LlmMessage.System("規則"),
            LlmMessage.User("記一下"),
            LlmMessage.Assistant("", listOf(ToolCall("call_a", "create_record", "{}"))),
            LlmMessage.Tool("call_a", """{"status":"done"}"""),
        )
        model().chat(history, listOf(tool), null).toList()
        val messages = Json.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject["messages"]!!.jsonArray
        assertEquals(listOf("system", "user", "assistant", "tool"), messages.map { it.jsonObject["role"]!!.jsonPrimitive.content })
        val assistant = messages[2].jsonObject
        assertEquals(JsonNull, assistant["content"])
        assertEquals("call_a", assistant["tool_calls"]!!.jsonArray.single().jsonObject["id"]!!.jsonPrimitive.content)
        assertEquals("call_a", messages[3].jsonObject["tool_call_id"]!!.jsonPrimitive.content)
    }

    @Test
    fun theProjectsServiceIsSentWhatIsTrueNowAndNoInstructions() = runBlocking {
        server.enqueue(sse("""{"choices":[{"delta":{"content":"好"}}]}"""))
        val composing = OpenAiCompatModel(
            http,
            endpoint = {
                ModelEndpoint(
                    server.url("/v1/lotus").toString(), "test-model", "install-token", composes = true,
                    headers = mapOf(OpenAiCompatModel.OWN_KEY_HEADER to "sk-own", OpenAiCompatModel.OWN_BASE_HEADER to "https://api.deepseek.com/v1"),
                )
            },
            io = Dispatchers.IO,
        )
        composing.chat(listOf(LlmMessage.Brief(PromptBrief(today = "2026-11-20")), LlmMessage.User("你好")), emptyList(), null).toList()
        val request = server.takeRequest()
        assertEquals("/v1/lotus/chat/completions", request.url.encodedPath)
        assertEquals("sk-own", request.headers[OpenAiCompatModel.OWN_KEY_HEADER])
        assertEquals("Bearer install-token", request.headers["Authorization"])
        val body = Json.parseToJsonElement(request.body!!.utf8()).jsonObject
        assertEquals(listOf("user"), body["messages"]!!.jsonArray.map { it.jsonObject["role"]!!.jsonPrimitive.content })
        assertEquals("2026-11-20", body["lotus"]!!.jsonObject["today"]!!.jsonPrimitive.content)
    }

    @Test
    fun aTypedAddressIsGivenTheShortWordsInstead() = runBlocking {
        server.enqueue(sse("""{"choices":[{"delta":{"content":"好"}}]}"""))
        model().chat(listOf(LlmMessage.Brief(PromptBrief(today = "2026-11-20")), LlmMessage.User("你好")), emptyList(), null).toList()
        val body = Json.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject
        val messages = body["messages"]!!.jsonArray
        assertEquals("system", messages[0].jsonObject["role"]!!.jsonPrimitive.content)
        assertEquals(true, messages[0].jsonObject["content"]!!.jsonPrimitive.content.contains("守則是十善"))
        assertEquals(null, body["lotus"])
    }

    @Test
    fun aPictureWithAnOwnSiliconFlowKeyPassedOnGoesToTheModelThatSees() {
        val e = ModelEndpoint("https://lotus-api.foyue.org/v1/lotus", "deepseek-ai/DeepSeek-V3", "t", composes = true,
            headers = mapOf(OpenAiCompatModel.OWN_BASE_HEADER to OpenAiCompatModel.SILICONFLOW))
        assertEquals(OpenAiCompatModel.VISION_MODEL, OpenAiCompatModel.modelFor(e, listOf(LlmMessage.User("看", listOf("data:image/png;base64,AA")))))
        assertEquals("deepseek-ai/DeepSeek-V3", OpenAiCompatModel.modelFor(e.copy(headers = emptyMap()), listOf(LlmMessage.User("看", listOf("data:x")))))
    }

    @Test
    fun aMistypedAddressIsAnErrorNotACrash() = runBlocking {
        val bad = OpenAiCompatModel(http, endpoint = { ModelEndpoint("次長陳：localhost", "m", "sk") }, io = Dispatchers.IO)
        try {
            bad.listModels()
            fail("expected a failure")
        } catch (e: AskFailure) {
            assertEquals(AskFailure.Kind.Protocol, e.kind)
        }
        try {
            bad.chat(listOf(LlmMessage.User("hi")), emptyList(), null).toList()
            fail("expected a failure")
        } catch (e: AskFailure) {
            assertEquals(AskFailure.Kind.Protocol, e.kind)
        }
        assertEquals(false, OpenAiCompatModel.isValidBaseUrl("api.siliconflow.cn/v1"))
        assertEquals(true, OpenAiCompatModel.isValidBaseUrl("https://api.siliconflow.cn/v1"))
    }

    @Test
    fun listsTheChatModels() = runBlocking {
        server.enqueue(MockResponse.Builder().body("""{"data":[{"id":"Qwen/Qwen3-32B"},{"id":"Pro/zai-org/GLM-5.1"}]}""").build())
        assertEquals(listOf("Pro/zai-org/GLM-5.1", "Qwen/Qwen3-32B"), model().listModels())
        val request = server.takeRequest()
        assertEquals("/v1/models", request.url.encodedPath)
        assertEquals("chat", request.url.queryParameter("sub_type"))
    }

    @Test
    fun noKeyFailsBeforeAnyRequest() = runBlocking {
        try {
            model(key = " ").chat(listOf(LlmMessage.User("hi")), emptyList(), null).toList()
            fail("expected a failure")
        } catch (e: AskFailure) {
            assertEquals(AskFailure.Kind.NeedsKey, e.kind)
        }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun aRefusedKeyKeepsTheServiceWords() = runBlocking {
        server.enqueue(MockResponse.Builder().code(401).body("""{"error":{"message":"Invalid token"}}""").build())
        try {
            model().chat(listOf(LlmMessage.User("hi")), emptyList(), null).toList()
            fail("expected a failure")
        } catch (e: AskFailure) {
            assertEquals(AskFailure.Kind.Unauthorized, e.kind)
            assertEquals("Invalid token", e.message)
        }
    }

    @Test
    fun anErrorInsideTheStreamIsReported() = runBlocking {
        server.enqueue(sse("""{"error":{"message":"overloaded"}}"""))
        try {
            model().chat(listOf(LlmMessage.User("hi")), emptyList(), null).toList()
            fail("expected a failure")
        } catch (e: AskFailure) {
            assertEquals(AskFailure.Kind.Unavailable, e.kind)
        }
    }
}
