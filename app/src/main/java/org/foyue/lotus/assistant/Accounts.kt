package org.foyue.lotus.assistant

import org.foyue.lotus.ask.LenientJson
import org.foyue.lotus.ask.AskFailure
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException

/** Who is signed in, as the service tells it; never a password. */
data class AccountInfo(val email: String?, val phone: String?, val emailVerified: Boolean) {
    /** What the account is called on screen: its email, else its phone number. */
    val name: String get() = email ?: phone.orEmpty()
}

/** How an account request went: done, or refused in the service's own words. */
sealed interface AccountResult {
    data object Done : AccountResult
    data class Refused(val message: String) : AccountResult
}

/**
 * The signed-in session, read by [interceptor] on every request to the project's service, so
 * the credits spent are the account's. Null while signed out: then they are the install's.
 */
class AccountSession(private val serviceHost: String) {
    @Volatile var token: String? = null

    val interceptor = Interceptor { chain ->
        val request = chain.request()
        val t = token
        chain.proceed(if (t != null && request.url.host == serviceHost) request.newBuilder().header(HEADER, t).build() else request)
    }

    companion object {
        const val HEADER = "X-Lotus-Account"
    }
}

/**
 * An account on the project's service (`server/`, docs/ACCOUNTS.md): optional, so credits bought
 * on one phone are not lost with it. A phone number or email and a password; a lost password comes
 * back only through a bound email. The session is kept with the app's other secrets, never in a
 * backup; the password is sent once and never kept.
 */
class Accounts(
    private val http: OkHttpClient,
    private val service: LotusService,
    private val session: AccountSession,
    private val load: suspend () -> String?,
    private val save: suspend (String?) -> Unit,
    /** Said when the service cannot be reached, and when it does not answer for accounts. */
    private val offline: String,
    private val unavailable: String,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val _account = MutableStateFlow<AccountInfo?>(null)

    /** The signed-in account, or null; known after [restore] or a sign-in. */
    val account: StateFlow<AccountInfo?> = _account.asStateFlow()

    /** Takes up the kept session, and asks the service who it belongs to. */
    suspend fun restore() {
        val token = load()?.takeIf { it.isNotBlank() } ?: return
        session.token = token
        when (val r = call("me", JsonObject(emptyMap()))) {
            is Reply.Ok -> _account.value = r.account
            is Reply.No -> if (r.signedOut) forget()
        }
    }

    suspend fun register(login: String, password: String) = signIn("register", login, password)

    suspend fun login(login: String, password: String) = signIn("login", login, password)

    suspend fun logout() {
        runCatching { call("logout", JsonObject(emptyMap())) }
        forget()
        service.refreshQuota()
    }

    /** A six-digit code to [email]: to bind it ([reset] false) or to set a new password. */
    suspend fun sendCode(email: String, reset: Boolean): AccountResult =
        call("email/code", buildJsonObject { put("email", email.trim()); put("purpose", if (reset) "reset" else "verify") }).result()

    suspend fun bindEmail(email: String, code: String): AccountResult =
        call("email/verify", buildJsonObject { put("email", email.trim()); put("code", code.trim()) }).also(::take).result()

    suspend fun resetPassword(email: String, code: String, password: String): AccountResult =
        call("password/reset", buildJsonObject { put("email", email.trim()); put("code", code.trim()); put("password", password) })
            .also { keep(it) }.result()

    suspend fun changePassword(old: String, password: String): AccountResult =
        call("password/change", buildJsonObject { put("old", old); put("password", password) }).also { keep(it) }.result()

    private suspend fun signIn(path: String, login: String, password: String): AccountResult =
        call(path, buildJsonObject { put("login", login.trim()); put("password", password) }).also { keep(it) }.result()

    /** A reply that signs in: its session is kept, and the credits shown become the account's. */
    private suspend fun keep(r: Reply) {
        if (r !is Reply.Ok || r.session == null) return
        save(r.session)
        session.token = r.session
        take(r)
        service.refreshQuota()
    }

    private fun take(r: Reply) {
        if (r is Reply.Ok && r.account != null) _account.value = r.account
    }

    private suspend fun forget() {
        session.token = null
        save(null)
        _account.value = null
    }

    private sealed interface Reply {
        data class Ok(val session: String?, val account: AccountInfo?) : Reply
        data class No(val message: String, val signedOut: Boolean) : Reply
    }

    private fun Reply.result(): AccountResult = when (this) {
        is Reply.Ok -> AccountResult.Done
        is Reply.No -> AccountResult.Refused(message)
    }

    /** A POST to `/v1/account/[path]` as this install (and the session, by [AccountSession]). */
    private suspend fun call(path: String, body: JsonObject): Reply {
        val install = try {
            service.token()
        } catch (e: AskFailure) {
            return Reply.No(offline, signedOut = false)
        }
        return withContext(io) {
            val request = Request.Builder()
                .url(service.baseUrl.trimEnd('/') + "/account/" + path)
                .header("Authorization", "Bearer $install")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
            try {
                http.newCall(request).execute().use(::reply)
            } catch (e: IOException) {
                Reply.No(offline, signedOut = false)
            }
        }
    }

    private fun reply(r: Response): Reply {
        val o = runCatching { LenientJson.parseToJsonElement(r.body.string()) as? JsonObject }.getOrNull()
        if (r.isSuccessful) {
            return Reply.Ok((o?.get("session") as? JsonPrimitive)?.content, (o?.get("account") as? JsonObject)?.let(::accountOf))
        }
        val error = o?.get("error") as? JsonObject
        val code = (error?.get("code") as? JsonPrimitive)?.content
        val message = (error?.get("message") as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() } ?: unavailable
        return Reply.No(if (r.code == 404) unavailable else message, signedOut = code == "signed_out")
    }

    private fun accountOf(o: JsonObject): AccountInfo? {
        fun text(k: String) = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
        val email = text("email")
        val phone = text("phone")
        if (email == null && phone == null) return null
        return AccountInfo(email, phone, (o["emailVerified"] as? JsonPrimitive)?.booleanOrNull == true)
    }
}
