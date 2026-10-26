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

    @Test
    fun quotaIsAskedWithTheTokenAndKeptOnFailure() = runBlocking {
        saved = "abc.sig"
        server.enqueue(MockResponse.Builder().body("""{"day":"2026-10-26","used":8,"limit":10}""").build())
        server.enqueue(MockResponse.Builder().code(503).body("""{"error":{"code":"not_ready"}}""").build())
        val s = service()
        s.refreshQuota()
        assertEquals(Quota(8, 10), s.quota.value)
        val request = server.takeRequest()
        assertEquals("/v1/quota", request.url.encodedPath)
        assertEquals("Bearer abc.sig", request.headers["Authorization"])
        s.refreshQuota()
        assertEquals(Quota(8, 10), s.quota.value)
    }

    @Test
    fun quotaNeverRegistersAnInstall() = runBlocking {
        val s = service()
        s.refreshQuota()
        assertEquals(null, s.quota.value)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun quotaThresholds() {
        assertEquals(false, Quota(7, 10).nearlyUsed)
        assertEquals(true, Quota(8, 10).nearlyUsed)
        assertEquals(false, Quota(9, 10).usedUp)
        assertEquals(true, Quota(10, 10).usedUp)
        assertEquals(0, Quota(12, 10).left)
        assertEquals(false, Quota(0, 0).nearlyUsed)
    }
}
