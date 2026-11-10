package org.foyue.lotus.assistant

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AccountsTest {
    private val server = MockWebServer()
    private var kept: String? = null

    @Before
    fun start() = server.start()

    @After
    fun stop() = server.close()

    private fun accounts(): Pair<Accounts, AccountSession> {
        val session = AccountSession(server.hostName)
        val http = OkHttpClient.Builder().addInterceptor(session.interceptor).build()
        val service = LotusService(http, load = { "abc.sig" }, save = {}, baseUrl = server.url("/v1").toString(), io = Dispatchers.IO)
        return Accounts(http, service, session, load = { kept }, save = { kept = it }, offline = "offline", unavailable = "unavailable", io = Dispatchers.IO) to session
    }

    private fun ok(body: String) = MockResponse.Builder().body(body).build()

    @Test
    fun signingInKeepsTheSessionAndSendsItAfterwards() = runBlocking {
        val (a, _) = accounts()
        server.enqueue(ok("""{"session":"s1","account":{"email":"a@b.org","phone":null,"emailVerified":false}}"""))
        server.enqueue(ok("""{"used":0,"limit":30}"""))
        assertEquals(AccountResult.Done, a.login(" a@b.org ", "password1"))
        assertEquals("s1", kept)
        assertEquals(AccountInfo("a@b.org", null, false), a.account.value)

        val login = server.takeRequest()
        assertEquals("/v1/account/login", login.url.encodedPath)
        assertEquals("Bearer abc.sig", login.headers["Authorization"])
        assertNull(login.headers[AccountSession.HEADER])
        assertTrue(login.body!!.utf8().contains("\"login\":\"a@b.org\""))
        // The credits shown are now the account's.
        val quota = server.takeRequest()
        assertEquals("/v1/quota", quota.url.encodedPath)
        assertEquals("s1", quota.headers[AccountSession.HEADER])
    }

    @Test
    fun aRefusalIsInTheServicesWordsAndKeepsNothing() = runBlocking {
        val (a, session) = accounts()
        server.enqueue(MockResponse.Builder().code(401).body("""{"error":{"code":"wrong_password","message":"帳號或密碼不對"}}""").build())
        assertEquals(AccountResult.Refused("帳號或密碼不對"), a.login("a@b.org", "nope"))
        assertNull(kept)
        assertNull(session.token)
        assertNull(a.account.value)
    }

    @Test
    fun aServiceWithoutAccountsSaysSoPlainly() = runBlocking {
        val (a, _) = accounts()
        server.enqueue(MockResponse.Builder().code(404).body("""{"error":{"code":"not_found","message":"Not found"}}""").build())
        assertEquals(AccountResult.Refused("unavailable"), a.register("a@b.org", "password1"))
    }

    @Test
    fun aSessionTheServiceNoLongerKnowsIsForgotten() = runBlocking {
        kept = "old"
        val (a, session) = accounts()
        server.enqueue(MockResponse.Builder().code(401).body("""{"error":{"code":"signed_out","message":"請重新登入"}}""").build())
        a.restore()
        assertEquals("old", server.takeRequest().headers[AccountSession.HEADER])
        assertNull(kept)
        assertNull(session.token)
        assertNull(a.account.value)
    }

    @Test
    fun signingOutForgetsTheSession() = runBlocking {
        kept = "s1"
        val (a, session) = accounts()
        server.enqueue(ok("""{"account":{"email":null,"phone":"0912345678","emailVerified":false}}"""))
        a.restore()
        assertEquals("0912345678", a.account.value?.name)
        server.enqueue(ok("""{"ok":true}"""))
        server.enqueue(ok("""{"used":0,"limit":30}"""))
        a.logout()
        assertNull(kept)
        assertNull(session.token)
        assertNull(a.account.value)
    }
}
