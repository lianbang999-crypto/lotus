package org.foyue.lotus.assistant

import org.foyue.lotus.R
import org.foyue.lotus.ask.LenientJson
import org.foyue.lotus.ask.AskFailure
import org.foyue.lotus.core.SecretStore
import org.foyue.lotus.core.Secrets
import org.foyue.lotus.sync.Seal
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
import kotlinx.serialization.json.intOrNull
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

/** How an account request went: done, done with a code sent to [Mailed.email], or refused in the service's own words. */
sealed interface AccountResult {
    data object Done : AccountResult
    data class Mailed(val email: String) : AccountResult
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

/** How a password is stretched into keys on the phone (docs/SYNC.md): the account's salt and rounds. */
data class LoginKdf(val iterations: Int, val salt: String) {
    fun json() = buildJsonObject {
        put("name", Seal.KDF_NAME)
        put("iterations", iterations)
        put("salt", salt)
    }
}

/** The service's rule for a password, on the phone, as the service no longer sees it: a string's id, or null. */
object PasswordRule {
    const val MIN = 8
    const val MAX = 128

    fun problem(p: String): Int? = when {
        p.length < MIN -> R.string.account_password_short
        p.length > MAX -> R.string.account_password_long
        p.all { it in '0'..'9' } || p.codePoints().distinct().count() < 4 -> R.string.account_password_simple
        else -> null
    }
}

/**
 * An account on the project's service (`server/`, docs/ACCOUNTS.md): optional, so credits bought
 * on one phone are not lost with it. A phone number or email and a password; a lost password comes
 * back only through a bound email. The session is kept with the app's other secrets, never in a
 * backup.
 *
 * The password never leaves the phone (login keys, docs/SYNC.md): it is stretched here with the account's salt into a
 * key that proves it to the service and another that seals sync's data key, which is kept ([SecretStore.SYNC_WRAP])
 * so that turning sync on asks for nothing more. An account from before moves on at its next sign-in; a service that
 * does not know login keys yet (prelogin unknown) is signed in to as before.
 */
class Accounts(
    private val http: OkHttpClient,
    private val service: LotusService,
    private val session: AccountSession,
    private val secrets: Secrets,
    /** Said when the service cannot be reached, and when it does not answer for accounts. */
    private val offline: String,
    private val unavailable: String,
    /** A string of the app's, by its id. */
    private val say: (Int) -> String,
    /** A string of the app's with one value filled in; only a suspended account's reason needs it. */
    private val sayWith: (Int, String) -> String = { id, _ -> say(id) },
    /**
     * Sync's data key, to be sealed with a new password as it is set: the one this phone holds for the account named, or
     * the vault's opened with [old], the key the password being changed made. Null when neither is had.
     */
    private val dataKey: suspend (login: String, old: ByteArray?) -> ByteArray? = { _, _ -> null },
    private val iterations: Int = Seal.KDF_ITERATIONS,
    private val minIterations: Int = Seal.KDF_ITERATIONS,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val work: CoroutineDispatcher = Dispatchers.Default,
) {
    private val _account = MutableStateFlow<AccountInfo?>(null)

    /** The signed-in account, or null; known after [restore] or a sign-in. */
    val account: StateFlow<AccountInfo?> = _account.asStateFlow()

    /** Whether a session is held, known before the service has said whose it is. */
    val signedIn: Boolean get() = session.token != null

    /** Takes up the kept session, and asks the service who it belongs to. */
    suspend fun restore() {
        val token = secrets.get(SecretStore.ACCOUNT_SESSION)?.takeIf { it.isNotBlank() } ?: return
        session.token = token
        when (val r = call("me", JsonObject(emptyMap()))) {
            is Reply.Ok -> _account.value = r.account
            is Reply.No -> if (r.code == "signed_out") forget()
        }
    }

    /** The key the present password made on this phone to seal sync's data key, if it was signed in to here. */
    suspend fun wrapKey(): ByteArray? = secrets.get(SecretStore.SYNC_WRAP)?.let { runCatching { Seal.unhex(it) }.getOrNull() }

    suspend fun register(login: String, password: String): AccountResult {
        PasswordRule.problem(password)?.let { return AccountResult.Refused(say(it)) }
        val name = login.trim()
        return when (val pre = prelogin(name)) {
            is Pre.No -> pre.reply.result()
            Pre.Before -> signIn("register", buildJsonObject { put("login", name); put("password", password) }, null)
            else -> {
                val kdf = freshKdf()
                val made = made(password, kdf)
                signIn("register", buildJsonObject { put("login", name); put("key", made.login); put("kdf", kdf.json()) }, made.wrap)
            }
        }
    }

    suspend fun login(login: String, password: String): AccountResult {
        val name = login.trim()
        return when (val pre = prelogin(name)) {
            is Pre.No -> pre.reply.result()
            Pre.Before -> signIn("login", buildJsonObject { put("login", name); put("password", password) }, null)
            // An account from before login keys: the password once more, with the key it moves on to.
            Pre.Legacy -> {
                val kdf = freshKdf()
                val made = made(password, kdf)
                signIn("login", buildJsonObject { put("login", name); put("password", password); put("key", made.login); put("kdf", kdf.json()) }, made.wrap)
            }
            is Pre.Keyed -> {
                val made = made(password, pre.kdf)
                signIn("login", buildJsonObject { put("login", name); put("key", made.login) }, made.wrap)
            }
        }
    }

    /** Signs in again as the account that is signed in, so this phone has the keys its password makes (for sync). */
    suspend fun confirm(password: String): AccountResult {
        val name = _account.value?.name ?: return AccountResult.Refused(unavailable)
        return login(name, password)
    }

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

    /**
     * A new password through the email's code. A phone that holds sync's data key for this account seals it with the
     * new password as it goes; otherwise the vault stays sealed with the old one, for the recovery code to open.
     */
    suspend fun resetPassword(email: String, code: String, password: String): AccountResult {
        PasswordRule.problem(password)?.let { return AccountResult.Refused(say(it)) }
        val mail = email.trim()
        return when (val pre = prelogin(mail)) {
            is Pre.No -> pre.reply.result()
            Pre.Before -> call("password/reset", buildJsonObject { put("email", mail); put("code", code.trim()); put("password", password) })
                .also { keep(it, null) }.result()
            else -> {
                val kdf = freshKdf()
                val made = made(password, kdf)
                val data = dataKey(mail.lowercase(), null)
                call("password/reset", buildJsonObject {
                    put("email", mail)
                    put("code", code.trim())
                    put("key", made.login)
                    put("kdf", kdf.json())
                    if (data != null) put("wrap", Seal.wrap(made.wrap, data))
                }).also { keep(it, made.wrap) }.result()
            }
        }
    }

    /** A new password while the old one is known; sync's data key, held or opened with the old one, is sealed again. */
    suspend fun changePassword(old: String, password: String): AccountResult {
        PasswordRule.problem(password)?.let { return AccountResult.Refused(say(it)) }
        val name = _account.value?.name ?: return AccountResult.Refused(unavailable)
        return when (val pre = prelogin(name)) {
            is Pre.No -> pre.reply.result()
            Pre.Before -> call("password/change", buildJsonObject { put("old", old); put("password", password) }).also { keep(it, null) }.result()
            Pre.Legacy -> {
                val kdf = freshKdf()
                val made = made(password, kdf)
                call("password/change", buildJsonObject { put("old", old); put("key", made.login); put("kdf", kdf.json()) })
                    .also { keep(it, made.wrap) }.result()
            }
            is Pre.Keyed -> {
                val was = made(old, pre.kdf)
                val kdf = freshKdf()
                val made = made(password, kdf)
                val data = dataKey(name.lowercase(), was.wrap)
                call("password/change", buildJsonObject {
                    put("oldKey", was.login)
                    put("key", made.login)
                    put("kdf", kdf.json())
                    if (data != null) put("wrap", Seal.wrap(made.wrap, data))
                }).also { keep(it, made.wrap) }.result()
            }
        }
    }

    /** A reply that signs in; one to a sign-up by email says whether the service sent its code. */
    private suspend fun signIn(path: String, body: JsonObject, wrap: ByteArray?): AccountResult {
        val r = call(path, body).also { keep(it, wrap) }
        val mailed = r is Reply.Ok && (r.body?.get("mailed") as? JsonPrimitive)?.booleanOrNull == true
        val email = (body["login"] as? JsonPrimitive)?.content
        return if (mailed && email != null) AccountResult.Mailed(email) else r.result(email?.contains('@') == true)
    }

    /**
     * The account deleted on the service, with the vault and the credits it holds, proven once more by its password;
     * then signed out here. This phone's own data stays. The vault's files may take the service more than one request.
     */
    suspend fun delete(password: String): AccountResult {
        val name = _account.value?.name ?: return AccountResult.Refused(unavailable)
        val body = when (val pre = prelogin(name)) {
            is Pre.No -> return pre.reply.result()
            Pre.Before, Pre.Legacy -> buildJsonObject { put("password", password) }
            is Pre.Keyed -> buildJsonObject { put("key", made(password, pre.kdf).login) }
        }
        repeat(DELETE_ROUNDS) {
            when (val r = call("delete", body)) {
                is Reply.No -> return r.result()
                is Reply.Ok -> if ((r.body?.get("done") as? JsonPrimitive)?.booleanOrNull == true) {
                    forget()
                    service.refreshQuota()
                    return AccountResult.Done
                }
            }
        }
        return AccountResult.Refused(unavailable)
    }

    /** A reply that signs in: its session is kept, and the credits shown become the account's. */
    private suspend fun keep(r: Reply, wrap: ByteArray?) {
        if (r !is Reply.Ok || r.session == null) return
        secrets.set(SecretStore.ACCOUNT_SESSION, r.session)
        // Signed in with the password itself (a service before login keys) leaves no key that would open sync.
        secrets.set(SecretStore.SYNC_WRAP, wrap?.let(Seal::hex))
        session.token = r.session
        take(r)
        service.refreshQuota()
    }

    private fun take(r: Reply) {
        if (r is Reply.Ok && r.account != null) _account.value = r.account
    }

    /** Signed out: the session and the password's key go. Sync's data key stays, to seal it again after a new password. */
    private suspend fun forget() {
        session.token = null
        secrets.set(SecretStore.ACCOUNT_SESSION, null)
        secrets.set(SecretStore.SYNC_WRAP, null)
        _account.value = null
    }

    private sealed interface Pre {
        /** The service does not know login keys yet: the password goes as before. */
        data object Before : Pre
        data object Legacy : Pre
        data class Keyed(val kdf: LoginKdf) : Pre
        data class No(val reply: Reply.No) : Pre
    }

    private suspend fun prelogin(login: String): Pre = when (val r = call("prelogin", buildJsonObject { put("login", login) })) {
        is Reply.No -> if (r.status == 404) Pre.Before else Pre.No(r)
        is Reply.Ok -> {
            val body = r.body
            if ((body?.get("legacy") as? JsonPrimitive)?.booleanOrNull == true) {
                Pre.Legacy
            } else {
                // A salt or rounds that would make the key weak are not used, whoever says so.
                (body?.get("kdf") as? JsonObject)?.let(::kdfOf)?.let { Pre.Keyed(it) } ?: Pre.No(Reply.No(unavailable, null, 0, "prelogin"))
            }
        }
    }

    private fun kdfOf(o: JsonObject): LoginKdf? {
        val name = (o["name"] as? JsonPrimitive)?.content
        val rounds = (o["iterations"] as? JsonPrimitive)?.intOrNull
        val salt = (o["salt"] as? JsonPrimitive)?.content
        if (name != Seal.KDF_NAME || rounds == null || rounds < minIterations || rounds > MAX_ITERATIONS) return null
        if (salt == null || !SALT.matches(salt)) return null
        return LoginKdf(rounds, salt)
    }

    private fun freshKdf() = LoginKdf(iterations, Seal.hex(Seal.randomBytes(16)))

    private class Made(val login: String, val wrap: ByteArray)

    /** The password stretched (most of a second on a phone), off the main thread. */
    private suspend fun made(password: String, kdf: LoginKdf): Made = withContext(work) {
        val master = Seal.masterKey(password, kdf.salt, kdf.iterations)
        try {
            Made(Seal.loginKey(master), Seal.wrapKey(master))
        } finally {
            master.fill(0)
        }
    }

    private sealed interface Reply {
        data class Ok(val session: String?, val account: AccountInfo?, val body: JsonObject?) : Reply
        /**
         * [path] is the request this refused: one code is worded differently from one request to the next
         * ("wrong_password" is the account's at login and the old one at a change). [reason] is why a
         * suspended account was suspended, written by hand for that one account.
         */
        data class No(val message: String, val code: String?, val status: Int, val path: String = "", val reason: String? = null) : Reply
    }

    /** [email] : whether the name being registered is an email, for the one code that is worded by it. */
    private fun Reply.result(email: Boolean = false): AccountResult = when (this) {
        is Reply.Ok -> AccountResult.Done
        is Reply.No -> AccountResult.Refused(said(email) ?: message)
    }

    /**
     * What a refusal says, in the app's own words. The service writes its messages in 繁體 alone, so an English
     * interface read Chinese and a 簡體 one read 繁體 until it was turned; the `code` beside them is what the app
     * goes by. Null keeps the service's words, which is better than saying nothing: a code this version does not
     * know, a password the service judged (only an app before login keys asks it to; this one judges it in
     * [PasswordRule]), and a suspended account whose reason did not come separately.
     */
    private fun Reply.No.said(email: Boolean): String? = when (code) {
        "bad_login" -> say(if (path == "login") R.string.account_err_bad_login_password else R.string.account_err_bad_login)
        "bad_email" -> say(R.string.account_err_bad_email)
        "bad_key", "bad_keys" -> say(R.string.account_err_update_app)
        "taken" -> say(
            when {
                path == "email/verify" -> R.string.account_err_email_taken
                email -> R.string.account_err_email_registered
                else -> R.string.account_err_phone_registered
            },
        )
        "too_many_tries" -> say(R.string.account_err_too_many_tries)
        "update_app" -> say(
            when (path) {
                "delete" -> R.string.account_err_update_to_delete
                "password/change" -> R.string.account_err_update_to_change
                else -> R.string.account_err_update_to_sign_in
            },
        )
        "wrong_password" -> say(
            when (path) {
                "login" -> R.string.account_err_wrong_login
                "password/change" -> R.string.account_err_wrong_old_password
                else -> R.string.account_err_wrong_password
            },
        )
        "wrong_code" -> say(R.string.account_err_wrong_code)
        "needs_wrap" -> say(R.string.account_err_needs_wrap)
        "signed_out" -> say(if (path == "delete" || path == "me") R.string.account_err_signed_out else R.string.account_err_sign_in_first)
        "too_soon" -> say(R.string.account_err_mail_too_soon)
        "too_many" -> say(R.string.account_err_mail_too_many)
        "mail_failed" -> say(R.string.account_err_mail_failed)
        "not_ready" -> say(R.string.account_err_mail_not_ready)
        "disabled" -> reason?.let { sayWith(R.string.account_err_disabled, it) }
        else -> null
    }

    /** A POST to `/v1/account/[path]` as this install (and the session, by [AccountSession]). */
    private suspend fun call(path: String, body: JsonObject): Reply {
        val install = try {
            service.token()
        } catch (e: AskFailure) {
            return Reply.No(offline, null, 0, path)
        }
        return withContext(io) {
            val request = Request.Builder()
                .url(service.baseUrl.trimEnd('/') + "/account/" + path)
                .header("Authorization", "Bearer $install")
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
            try {
                http.newCall(request).execute().use { reply(path, it) }
            } catch (e: IOException) {
                Reply.No(offline, null, 0, path)
            }
        }
    }

    private fun reply(path: String, r: Response): Reply {
        val o = runCatching { LenientJson.parseToJsonElement(r.body.string()) as? JsonObject }.getOrNull()
        if (r.isSuccessful) {
            return Reply.Ok((o?.get("session") as? JsonPrimitive)?.content, (o?.get("account") as? JsonObject)?.let(::accountOf), o)
        }
        val error = o?.get("error") as? JsonObject
        val code = (error?.get("code") as? JsonPrimitive)?.content
        val message = (error?.get("message") as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() } ?: unavailable
        val reason = (error?.get("reason") as? JsonPrimitive)?.content?.takeIf { it.isNotBlank() }
        return Reply.No(if (r.code == 404) unavailable else message, code, r.code, path, reason)
    }

    private fun accountOf(o: JsonObject): AccountInfo? {
        fun text(k: String) = (o[k] as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.isNotBlank() }
        val email = text("email")
        val phone = text("phone")
        if (email == null && phone == null) return null
        return AccountInfo(email, phone, (o["emailVerified"] as? JsonPrimitive)?.booleanOrNull == true)
    }

    private companion object {
        const val MAX_ITERATIONS = 10_000_000
        const val DELETE_ROUNDS = 10
        val SALT = Regex("^[0-9a-f]{32}$")
    }
}
