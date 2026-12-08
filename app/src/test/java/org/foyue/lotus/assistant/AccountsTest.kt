package org.foyue.lotus.assistant

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import okhttp3.OkHttpClient
import org.foyue.lotus.R
import org.foyue.lotus.core.SecretStore
import org.foyue.lotus.core.Secrets
import org.foyue.lotus.sync.Seal
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class AccountsTest {
    private val server = MockWebServer()
    private val kept = HashMap<String, String>()
    private val secrets = object : Secrets {
        override suspend fun get(name: String) = kept[name]
        override suspend fun set(name: String, value: String?) {
            if (value == null) kept.remove(name) else kept[name] = value
        }
    }
    private var dataKey: ByteArray? = null
    private val salt = "00112233445566778899aabbccddeeff"

    @Before
    fun start() = server.start()

    @After
    fun stop() = server.close()

    private fun accounts(): Pair<Accounts, AccountSession> {
        val session = AccountSession(server.hostName)
        val http = OkHttpClient.Builder().addInterceptor(session.interceptor).build()
        val service = LotusService(http, load = { "abc.sig" }, save = {}, baseUrl = server.url("/v1").toString(), io = Dispatchers.IO)
        // Few rounds, so the tests are quick; the app asks for at least 600,000.
        return Accounts(
            http, service, session, secrets, offline = "offline", unavailable = "unavailable", say = { "say:$it" },
            sayWith = { id, value -> "say:$id($value)" },
            dataKey = { _, _ -> dataKey }, iterations = 1000, minIterations = 1000, io = Dispatchers.IO, work = Dispatchers.IO,
        ) to session
    }

    private fun ok(body: String) = MockResponse.Builder().body(body).build()
    private fun keyed(rounds: Int = 1000) = ok("""{"legacy":false,"kdf":{"name":"pbkdf2-sha256","iterations":$rounds,"salt":"$salt"}}""")
    private val signedIn = """{"session":"s1","account":{"email":"a@b.org","phone":null,"emailVerified":false}}"""
    private fun RecordedRequest.json(): JsonObject = Json.parseToJsonElement(body!!.utf8()).jsonObject
    private fun JsonObject.text(k: String) = (this[k] as? JsonPrimitive)?.content

    @Test
    fun signingInSendsAKeyNeverThePasswordAndKeepsTheSession() = runBlocking {
        val (a, _) = accounts()
        server.enqueue(keyed())
        server.enqueue(ok(signedIn))
        server.enqueue(ok("""{"used":0,"limit":30}"""))
        assertEquals(AccountResult.Done, a.login(" a@b.org ", "password1"))
        assertEquals("s1", kept[SecretStore.ACCOUNT_SESSION])
        assertEquals(AccountInfo("a@b.org", null, false), a.account.value)

        val pre = server.takeRequest()
        assertEquals("/v1/account/prelogin", pre.url.encodedPath)
        assertEquals("a@b.org", pre.json().text("login"))
        val login = server.takeRequest()
        assertEquals("/v1/account/login", login.url.encodedPath)
        assertEquals("Bearer abc.sig", login.headers["Authorization"])
        assertNull(login.headers[AccountSession.HEADER])
        val master = Seal.masterKey("password1", salt, 1000)
        assertEquals(Seal.loginKey(master), login.json().text("key"))
        assertFalse(login.body!!.utf8().contains("password1"))
        // The key that seals sync's data key stays on the phone.
        assertArrayEquals(Seal.wrapKey(master), a.wrapKey())
        val quota = server.takeRequest()
        assertEquals("/v1/quota", quota.url.encodedPath)
        assertEquals("s1", quota.headers[AccountSession.HEADER])
    }

    @Test
    fun anAccountFromBeforeMovesOnWithItsPasswordOnceMore() = runBlocking {
        val (a, _) = accounts()
        server.enqueue(ok("""{"legacy":true,"kdf":null}"""))
        server.enqueue(ok(signedIn))
        server.enqueue(ok("""{"used":0,"limit":30}"""))
        assertEquals(AccountResult.Done, a.login("a@b.org", "password1"))
        server.takeRequest()
        val login = server.takeRequest().json()
        assertEquals("password1", login.text("password"))
        val kdf = login["kdf"]!!.jsonObject
        assertEquals("pbkdf2-sha256", kdf.text("name"))
        assertEquals(1000, kdf.text("iterations")!!.toInt())
        val master = Seal.masterKey("password1", kdf.text("salt")!!, 1000)
        assertEquals(Seal.loginKey(master), login.text("key"))
        assertArrayEquals(Seal.wrapKey(master), a.wrapKey())
    }

    @Test
    fun aServiceBeforeLoginKeysIsSignedInToAsBefore() = runBlocking {
        val (a, _) = accounts()
        server.enqueue(MockResponse.Builder().code(404).body("""{"error":{"code":"not_found","message":"Not found"}}""").build())
        server.enqueue(ok(signedIn))
        server.enqueue(ok("""{"used":0,"limit":30}"""))
        assertEquals(AccountResult.Done, a.login("a@b.org", "password1"))
        server.takeRequest()
        val login = server.takeRequest().json()
        assertEquals("password1", login.text("password"))
        assertNull(login["key"])
        assertNull(a.wrapKey())
    }

    @Test
    fun aRefusalIsSaidInTheAppsOwnWordsAndKeepsNothing() = runBlocking {
        val (a, session) = accounts()
        server.enqueue(keyed())
        server.enqueue(MockResponse.Builder().code(401).body("""{"error":{"code":"wrong_password","message":"帳號或密碼不對"}}""").build())
        assertEquals(AccountResult.Refused("say:${R.string.account_err_wrong_login}"), a.login("a@b.org", "nope-nope"))
        assertTrue(kept.isEmpty())
        assertNull(session.token)
        assertNull(a.account.value)
    }

    @Test
    fun aWeakPasswordIsSaidOnThePhoneAndNothingIsSent() = runBlocking {
        val (a, _) = accounts()
        assertEquals(AccountResult.Refused("say:${R.string.account_password_short}"), a.register("a@b.org", "abc123"))
        assertEquals(AccountResult.Refused("say:${R.string.account_password_simple}"), a.register("a@b.org", "12345678901"))
        assertEquals(AccountResult.Refused("say:${R.string.account_password_simple}"), a.register("a@b.org", "abababab"))
        assertEquals(0, server.requestCount)
    }

    @Test
    fun aSaltOrRoundsThatWouldMakeTheKeyWeakAreNotUsed() = runBlocking {
        val (a, _) = accounts()
        server.enqueue(keyed(rounds = 10))
        assertEquals(AccountResult.Refused("unavailable"), a.login("a@b.org", "password1"))
        assertEquals(1, server.requestCount)
    }

    @Test
    fun registeringMakesASaltOfItsOwn() = runBlocking {
        val (a, _) = accounts()
        server.enqueue(keyed())
        server.enqueue(ok(signedIn))
        server.enqueue(ok("""{"used":0,"limit":30}"""))
        assertEquals(AccountResult.Done, a.register("a@b.org", "password1"))
        server.takeRequest()
        val body = server.takeRequest().json()
        val kdf = body["kdf"]!!.jsonObject
        assertTrue(Regex("^[0-9a-f]{32}$").matches(kdf.text("salt")!!))
        assertTrue(kdf.text("salt") != salt)
        assertEquals(Seal.loginKey(Seal.masterKey("password1", kdf.text("salt")!!, 1000)), body.text("key"))
        assertNull(body["password"])
    }

    @Test
    fun aNewPasswordSealsSyncsKeyAgain() = runBlocking {
        kept[SecretStore.ACCOUNT_SESSION] = "s1"
        val (a, _) = accounts()
        server.enqueue(ok("""{"account":{"email":"a@b.org","phone":null,"emailVerified":true}}"""))
        a.restore()
        server.takeRequest()
        val data = ByteArray(32) { it.toByte() }
        dataKey = data
        server.enqueue(keyed())
        server.enqueue(ok("""{"session":"s2","account":{"email":"a@b.org","phone":null,"emailVerified":true}}"""))
        server.enqueue(ok("""{"used":0,"limit":30}"""))
        assertEquals(AccountResult.Done, a.changePassword("password1", "another-one"))
        server.takeRequest()
        val change = server.takeRequest()
        assertEquals("/v1/account/password/change", change.url.encodedPath)
        val body = change.json()
        assertEquals(Seal.loginKey(Seal.masterKey("password1", salt, 1000)), body.text("oldKey"))
        val kdf = body["kdf"]!!.jsonObject
        val fresh = Seal.wrapKey(Seal.masterKey("another-one", kdf.text("salt")!!, 1000))
        assertArrayEquals(data, Seal.unwrap(fresh, body.text("wrap")!!))
        assertArrayEquals(fresh, a.wrapKey())
        assertEquals("s2", kept[SecretStore.ACCOUNT_SESSION])
    }

    @Test
    fun aSessionTheServiceNoLongerKnowsIsForgottenButSyncsKeyStays() = runBlocking {
        kept[SecretStore.ACCOUNT_SESSION] = "old"
        kept[SecretStore.SYNC_WRAP] = "aa"
        kept[SecretStore.SYNC_DATA] = "bb"
        val (a, session) = accounts()
        server.enqueue(MockResponse.Builder().code(401).body("""{"error":{"code":"signed_out","message":"請重新登入"}}""").build())
        a.restore()
        assertEquals("old", server.takeRequest().headers[AccountSession.HEADER])
        assertNull(kept[SecretStore.ACCOUNT_SESSION])
        assertNull(kept[SecretStore.SYNC_WRAP])
        // Kept, so that after a new password set by email this phone can seal it again.
        assertEquals("bb", kept[SecretStore.SYNC_DATA])
        assertNull(session.token)
        assertNull(a.account.value)
    }

    @Test
    fun signingOutForgetsTheSession() = runBlocking {
        kept[SecretStore.ACCOUNT_SESSION] = "s1"
        val (a, session) = accounts()
        server.enqueue(ok("""{"account":{"email":null,"phone":"0912345678","emailVerified":false}}"""))
        a.restore()
        assertEquals("0912345678", a.account.value?.name)
        server.enqueue(ok("""{"ok":true}"""))
        server.enqueue(ok("""{"used":0,"limit":30}"""))
        a.logout()
        assertNull(kept[SecretStore.ACCOUNT_SESSION])
        assertNull(session.token)
        assertNull(a.account.value)
    }

    @Test
    fun aSignUpByEmailSaysTheCodeWentOnlyWhenTheServiceSentIt() = runBlocking {
        val (a, _) = accounts()
        server.enqueue(keyed())
        server.enqueue(ok(signedIn.dropLast(1) + ""","mailed":true}"""))
        server.enqueue(ok("""{"used":0,"limit":30}"""))
        assertEquals(AccountResult.Mailed("a@b.org"), a.register(" a@b.org", "password1"))
        server.enqueue(ok("""{"ok":true}"""))
        server.enqueue(ok("""{"used":0,"limit":30}"""))
        a.logout()
        repeat(5) { server.takeRequest() }
        server.enqueue(keyed())
        server.enqueue(ok(signedIn.dropLast(1) + ""","mailed":false}"""))
        server.enqueue(ok("""{"used":0,"limit":30}"""))
        assertEquals(AccountResult.Done, a.register("a@b.org", "password1"))
    }

    @Test
    fun deletingTheAccountProvesThePasswordAsksUntilTheVaultIsEmptyAndSignsOut() = runBlocking {
        kept[SecretStore.ACCOUNT_SESSION] = "s1"
        kept[SecretStore.SYNC_WRAP] = "aa"
        val (a, session) = accounts()
        server.enqueue(ok("""{"account":{"email":"a@b.org","phone":null,"emailVerified":true}}"""))
        a.restore()
        server.takeRequest()
        server.enqueue(keyed())
        server.enqueue(MockResponse.Builder().code(202).body("""{"done":false}""").build())
        server.enqueue(ok("""{"done":true}"""))
        server.enqueue(ok("""{"used":0,"limit":30}"""))
        assertEquals(AccountResult.Done, a.delete("password1"))
        server.takeRequest()
        val first = server.takeRequest()
        assertEquals("/v1/account/delete", first.url.encodedPath)
        assertEquals("s1", first.headers[AccountSession.HEADER])
        assertEquals(Seal.loginKey(Seal.masterKey("password1", salt, 1000)), first.json().text("key"))
        assertFalse(first.body!!.utf8().contains("password1"))
        assertEquals("/v1/account/delete", server.takeRequest().url.encodedPath)
        assertNull(kept[SecretStore.ACCOUNT_SESSION])
        assertNull(kept[SecretStore.SYNC_WRAP])
        assertNull(session.token)
        assertNull(a.account.value)
    }

    @Test
    fun aWrongPasswordDeletesNothingAndStaysSignedIn() = runBlocking {
        kept[SecretStore.ACCOUNT_SESSION] = "s1"
        val (a, _) = accounts()
        server.enqueue(ok("""{"account":{"email":"a@b.org","phone":null,"emailVerified":true}}"""))
        a.restore()
        server.enqueue(keyed())
        server.enqueue(MockResponse.Builder().code(401).body("""{"error":{"code":"wrong_password","message":"密碼不對"}}""").build())
        assertEquals(AccountResult.Refused("say:${R.string.account_err_wrong_password}"), a.delete("password2"))
        assertEquals("s1", kept[SecretStore.ACCOUNT_SESSION])
        assertEquals("a@b.org", a.account.value?.name)
    }

    private fun no(status: Int, code: String, message: String, reason: String? = null): MockResponse {
        val said = if (reason == null) "" else ",\"reason\":\"" + reason + "\""
        return MockResponse.Builder().code(status).body("""{"error":{"code":"$code","message":"$message"$said}}""").build()
    }

    @Test
    fun aNameAlreadyRegisteredIsSaidByWhatItIs() = runBlocking {
        val (a, _) = accounts()
        server.enqueue(keyed())
        server.enqueue(no(409, "taken", "這個郵箱已經註冊過了，請直接登入。"))
        assertEquals(AccountResult.Refused("say:${R.string.account_err_email_registered}"), a.register("a@b.org", "password1"))

        server.enqueue(keyed())
        server.enqueue(no(409, "taken", "這個手機號已經註冊過了，請直接登入。"))
        assertEquals(AccountResult.Refused("say:${R.string.account_err_phone_registered}"), a.register("13800138000", "password1"))
    }

    /** Better the service's words than silence: a code added to the service after this version still says something. */
    @Test
    fun aCodeThisVersionDoesNotKnowKeepsTheServicesWords() = runBlocking {
        val (a, _) = accounts()
        server.enqueue(keyed())
        server.enqueue(no(400, "some_later_code", "服務說了一句新的話"))
        assertEquals(AccountResult.Refused("服務說了一句新的話"), a.login("a@b.org", "password1"))
    }

    /** A suspended account: the line is the app's, and only the reason, written by hand for that account, is the service's. */
    @Test
    fun aSuspendedAccountKeepsOnlyItsReason() = runBlocking {
        val (a, _) = accounts()
        server.enqueue(keyed())
        server.enqueue(no(403, "disabled", "這個帳號已停用：刷兌換碼。", reason = "刷兌換碼"))
        assertEquals(AccountResult.Refused("say:${R.string.account_err_disabled}(刷兌換碼)"), a.login("a@b.org", "password1"))
    }
}
