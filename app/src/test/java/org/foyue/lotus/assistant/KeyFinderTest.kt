package org.foyue.lotus.assistant

import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyFinderTest {
    private fun ids(key: String) = KeyFinder.candidatesOf(key).map { it.id }

    @Test
    fun aKeyIsToldByItsLook() {
        assertEquals(listOf("openrouter"), ids("sk-or-v1-" + "a".repeat(64)))
        assertEquals(listOf("anthropic"), ids("sk-ant-api03-" + "x".repeat(80)))
        assertEquals(listOf("gemini"), ids("AIzaSy" + "B".repeat(33)))
        assertEquals(listOf("groq"), ids("gsk_" + "c".repeat(52)))
        assertEquals(listOf("xai"), ids("xai-" + "d".repeat(80)))
        assertEquals(listOf("openai"), ids("sk-proj-" + "e".repeat(100)))
        assertEquals(listOf("siliconflow"), ids("sk-" + "abcdefghijkl".repeat(4)))
        assertEquals(listOf("deepseek", "qwen"), ids("sk-" + "0123456789abcdef".repeat(2)))
        assertEquals(listOf("moonshot", "openai"), ids("sk-" + "AbC123xyZ789".repeat(4)))
        // Spaces from copying do not matter; a look that fits nothing is not guessed at.
        assertEquals(listOf("openrouter"), ids("  sk-or-v1-abc \n"))
        assertTrue(ids("hello").isEmpty())
        assertTrue(ids("sk-short").isEmpty())
    }

    @Test
    fun theLatestPreferredModelIsTaken() {
        val sf = KeyFinder.SiliconFlow
        assertEquals(
            "deepseek-ai/DeepSeek-V4.1-Flash",
            KeyFinder.pickModel(sf, listOf("Qwen/Qwen3-8B", "deepseek-ai/DeepSeek-V3", "deepseek-ai/DeepSeek-V3.2", "deepseek-ai/DeepSeek-V4.1-Flash", "Pro/deepseek-ai/DeepSeek-V9")),
        )
        assertEquals(sf.fallback, KeyFinder.pickModel(sf, emptyList()))
        assertEquals("gpt-5.2-mini", KeyFinder.pickModel(KeyFinder.OpenAI, listOf("gpt-4o-mini", "gpt-5-mini", "gpt-5.2-mini", "gpt-5.2")))
        assertEquals("gpt-4o-mini", KeyFinder.pickModel(KeyFinder.OpenAI, listOf("gpt-4o", "gpt-4o-mini")))
        assertEquals("gemini-2.5-flash", KeyFinder.pickModel(KeyFinder.Gemini, listOf("models/gemini-2.0-flash", "models/gemini-2.5-flash", "models/gemini-2.5-pro")))
        assertEquals("claude-sonnet-10-1", KeyFinder.pickModel(KeyFinder.Anthropic, listOf("claude-sonnet-4-5", "claude-sonnet-10-1", "claude-haiku-4-5")))
    }

    @Test
    fun aKeyIsShownOnlyByItsEnds() {
        assertEquals("sk-or-…wxyz", KeyFinder.masked("sk-or-v1-0123456789wxyz"))
        assertEquals("sk-…wxyz", KeyFinder.masked("sk-abcdefghijklmnopwxyz"))
        assertEquals("AIza…wxyz", KeyFinder.masked("AIzaSyBBBBBBBBBBwxyz"))
        assertEquals("…", KeyFinder.masked("short"))
    }

    @Test
    fun theServiceAnAddressIs() {
        assertEquals("siliconflow", KeyFinder.providerOf("")?.id)
        assertEquals("deepseek", KeyFinder.providerOf("https://api.deepseek.com/v1/")?.id)
        assertEquals(null, KeyFinder.providerOf("https://example.org/v1"))
    }

    @Test
    fun aKeyGoesToTheNextLikelyServiceOnlyWhenRefused() = runBlocking {
        MockWebServer().use { first ->
            MockWebServer().use { second ->
                first.start()
                second.start()
                first.enqueue(MockResponse.Builder().code(401).body("{}").build())
                second.enqueue(MockResponse.Builder().code(200).body("""{"data":[{"id":"qwen-plus"},{"id":"qwen-max"}]}""").build())
                val a = KeyFinder.DeepSeek.copy(baseUrl = first.url("/v1").toString().trimEnd('/'))
                val b = KeyFinder.Qwen.copy(baseUrl = second.url("/v1").toString().trimEnd('/'))
                val finder = KeyFinder(OkHttpClient())
                // Named, a key goes only there.
                val found = finder.find("sk-0123", only = a)
                assertEquals(KeyFinder.Found.Refused(a), found)
                assertEquals(1, first.requestCount)
                assertEquals(0, second.requestCount)
                val ok = finder.find("sk-0123", only = b)
                assertEquals(KeyFinder.Found.Ok(b, "qwen-plus"), ok)
                assertEquals("Bearer sk-0123", second.takeRequest().headers["Authorization"])
            }
        }
    }

    @Test
    fun anEmptyPurseIsSaidAsSuch() = runBlocking {
        MockWebServer().use { s ->
            s.start()
            s.enqueue(MockResponse.Builder().code(402).body("{}").build())
            val p = KeyFinder.SiliconFlow.copy(baseUrl = s.url("/v1").toString().trimEnd('/'))
            assertEquals(KeyFinder.Found.NoBalance(p), KeyFinder(OkHttpClient()).find("sk-x", only = p))
        }
    }
}
