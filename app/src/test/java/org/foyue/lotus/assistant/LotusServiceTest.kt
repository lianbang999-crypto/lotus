package org.foyue.lotus.assistant

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.foyue.lotus.ask.AskFailure
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class LotusServiceTest {
    private val server = MockWebServer()
    private var saved: String? = null

    @Before
    fun start() = server.start()

    @After
    fun stop() = server.close()

    private fun service() = LotusService(
        OkHttpClient(),
        load = { saved },
        save = { saved = it },
        baseUrl = server.url("/v1").toString(),
        io = Dispatchers.IO,
    )

    @Test
    fun registersOnceThenKeepsTheToken() = runBlocking {
        server.enqueue(MockResponse.Builder().body("""{"token":"abc.sig"}""").build())
        val s = service()
        assertEquals("abc.sig", s.token())
        assertEquals("abc.sig", s.token())
        assertEquals("abc.sig", saved)
        assertEquals(1, server.requestCount)
        assertEquals("/v1/install", server.takeRequest().url.encodedPath)
    }

    @Test
    fun aRefusalKeepsTheServicesWords() = runBlocking {
        server.enqueue(MockResponse.Builder().code(429).body("""{"error":{"message":"這個網絡今天新開的裝置太多了","code":"too_many_installs"}}""").build())
        try {
            service().token()
            fail("expected a refusal")
        } catch (e: AskFailure) {
            assertEquals(AskFailure.Kind.RateLimited, e.kind)
            assertEquals("這個網絡今天新開的裝置太多了", e.message)
        }
        assertEquals(null, saved)
    }
}
