package org.foyue.lotus.assistant

import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.foyue.lotus.ask.AskFailure
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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
    fun aTranscriptionGivenUpOnDropsTheRequest() = runBlocking {
        saved = "abc.sig"
        server.enqueue(MockResponse.Builder().bodyDelay(30, TimeUnit.SECONDS).body("""{"text":"late"}""").build())
        val http = OkHttpClient()
        val s = LotusService(http, load = { saved }, save = { saved = it }, baseUrl = server.url("/v1").toString(), io = Dispatchers.IO)
        val job = launch(Dispatchers.IO) { s.transcribe(ByteArray(64)) }
        server.takeRequest()
        withTimeout(5_000) { job.cancelAndJoin() }
        // OkHttp lets go of the call as soon as it is cancelled, without waiting for the reply.
        withTimeout(5_000) { while (http.dispatcher.runningCallsCount() > 0) delay(20) }
        assertEquals(0, http.dispatcher.runningCallsCount())
    }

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

    @Test
    fun boughtCreditsKeepTheFreeOnesFromRunningOut() {
        val q = Quota(10, 10, paid = 25, memberLeft = 2)
        assertEquals(25, q.left)
        assertEquals(false, q.usedUp)
        // Nothing to warn about while bought credits remain.
        assertEquals(false, Quota(9, 10, paid = 5).nearlyUsed)
        assertEquals(2, Quota(10, 10, paid = 5, price = 2).left)
    }

    @Test
    fun aRedeemCodeAddsCreditsAndRefreshesTheBalance() = runBlocking {
        saved = "abc.sig"
        server.enqueue(MockResponse.Builder().body("""{"credits":300,"months":0}""").build())
        server.enqueue(MockResponse.Builder().body("""{"used":2,"limit":10,"paid":300,"memberLeft":0,"prices":{"question":1}}""").build())
        val s = service()
        assertEquals(Redeemed.Done(300, 0), s.redeem(" abcd-efgh-jkmn-pqrs "))
        val request = server.takeRequest()
        assertEquals("/v1/redeem", request.url.encodedPath)
        assertEquals("Bearer abc.sig", request.headers["Authorization"])
        assertEquals(Quota(2, 10, paid = 300), s.quota.value)
    }

    @Test
    fun aRefusedCodeKeepsTheServicesOwnNameForIt() = runBlocking {
        saved = "abc.sig"
        server.enqueue(MockResponse.Builder().code(400).body("""{"error":{"message":"這個兌換碼已經用過了。","code":"used"}}""").build())
        server.enqueue(MockResponse.Builder().body("""{"used":0,"limit":10}""").build())
        // The shop says it in the app's own words by the code; the service's own are kept for one it does not know.
        assertEquals(Redeemed.Refused("這個兌換碼已經用過了。", "used"), service().redeem("ABCD-EFGH-JKMN-PQRS"))
    }

    @Test
    fun anUnlockAsksForItsFeatureAndReadsTheBalanceAgain() = runBlocking {
        saved = "abc.sig"
        server.enqueue(MockResponse.Builder().body("""{"charged":450,"paid":50,"unlocks":["lotus"]}""").build())
        server.enqueue(MockResponse.Builder().body("""{"used":0,"limit":30,"paid":50,"unlocks":["lotus"],"unlockPrices":{"lotus":450}}""").build())
        val s = service()
        assertEquals(Unlocked.Done, s.unlock("lotus"))
        val request = server.takeRequest()
        assertEquals("/v1/unlock", request.url.encodedPath)
        assertEquals("Bearer abc.sig", request.headers["Authorization"])
        assertEquals("""{"feature":"lotus"}""", request.body!!.utf8())
        assertEquals(setOf("lotus"), s.quota.value?.unlocks)
        assertEquals(450, s.quota.value?.lotusPrice)
    }

    @Test
    fun tooFewBoughtCreditsIsSaidAndNotAFailure() = runBlocking {
        saved = "abc.sig"
        server.enqueue(MockResponse.Builder().code(402).body("""{"error":{"message":"積分不夠","code":"not_enough"}}""").build())
        server.enqueue(MockResponse.Builder().body("""{"used":0,"limit":30}""").build())
        val s = service()
        assertEquals(Unlocked.NotEnough, s.unlock("lotus"))
        // A service that says nothing of unlocks leaves what the phone knows alone.
        assertEquals(null, s.quota.value?.unlocks)
    }

    @Test
    fun aServiceThatCannotUnlockIsAFailureNotAPayment() = runBlocking {
        saved = "abc.sig"
        server.enqueue(MockResponse.Builder().code(404).body("""{"error":{"message":"Not found","code":"not_found"}}""").build())
        val failed = runCatching { service().unlock("lotus") }.exceptionOrNull()
        assertTrue(failed is AskFailure)
    }

    @Test
    fun creditsReadInYuanAtTheFixedRate() {
        val q = Quota(0, 30, paid = 600, price = 3, perYuan = 50)
        assertEquals("12", q.yuan(600))
        assertEquals("0.06", q.yuan(3))
        assertEquals(210, q.left)
        assertEquals(null, Quota(0, 30).yuan(600))
    }

    @Test
    fun aWebSearchSendsOnlyTheWordsAndReadsTheResults() = runBlocking {
        saved = "abc.sig"
        server.enqueue(MockResponse.Builder().body("""{"query":"法會","results":[
            {"title":"週末法會","url":"https://example.org/a","snippet":"週六上午","site":"例寺","date":"2026-10-30"},
            {"title":"沒有網址","url":"","snippet":"x","site":"","date":null}]}""").build())
        server.enqueue(MockResponse.Builder().body("""{"used":4,"limit":30,"prices":{"question":3,"search":4}}""").build())
        val s = service()
        assertEquals(listOf(WebResult("週末法會", "https://example.org/a", "週六上午", "例寺", "2026-10-30")), s.search("法會", "oneWeek"))
        val request = server.takeRequest()
        assertEquals("/v1/web/search", request.url.encodedPath)
        assertEquals("Bearer abc.sig", request.headers["Authorization"])
        assertEquals("""{"query":"法會","freshness":"oneWeek"}""", request.body!!.utf8())
        assertEquals(4, s.quota.value!!.used)
    }

    @Test
    fun aPageThatCannotBeReadSaysWhyInTheServicesWords() = runBlocking {
        saved = "abc.sig"
        server.enqueue(MockResponse.Builder().body("""{"url":"https://example.org/a","title":"標題","text":"正文","cut":true}""").build())
        server.enqueue(MockResponse.Builder().code(400).body("""{"error":{"message":"只能讀公開的網頁","code":"bad_request"}}""").build())
        val s = service()
        assertEquals(WebPage("https://example.org/a", "標題", "正文", cut = true), s.read("https://example.org/a"))
        try {
            s.read("http://10.0.0.1/")
            fail("expected a refusal")
        } catch (e: AskFailure) {
            assertEquals("只能讀公開的網頁", e.message)
        }
    }
}
