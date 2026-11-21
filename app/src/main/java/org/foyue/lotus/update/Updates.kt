package org.foyue.lotus.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import org.foyue.lotus.LotusApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.security.MessageDigest

/** What `release.json` says of the newest APK on the site. */
@Serializable
data class Release(
    val versionCode: Int,
    val version: String,
    val url: String,
    val size: Long,
    val sha256: String,
    val minSdk: Int = 26,
    /** What this version fixes and makes better, a few short lines in 繁體 (`tools/release/notes.txt`). */
    val notes: List<String> = emptyList(),
)

/** Where an update stands, for the one row in 設定 that offers it. */
sealed interface UpdateState {
    data object None : UpdateState
    data class Available(val release: Release) : UpdateState
    /** [quiet]: fetched by itself on Wi-Fi, said nowhere but 設定 until it is ready to install. */
    data class Downloading(val release: Release, val progress: Float, val quiet: Boolean = false) : UpdateState
    /** Downloaded and checked; Android's installer has been asked, or can be asked again. */
    data class Ready(val release: Release, val file: File) : UpdateState
    /** [reason] is Android's word for an install it turned down; null when the download itself failed. */
    data class Failed(val release: Release, val reason: String? = null) : UpdateState
}

/** What a look at release.json found. */
enum class Checked { Latest, Newer, Unreachable }

/**
 * Updates from the project's own site, for the APK given out there (no store in between): the
 * newest release is read from [releaseUrl]; on a network that is not metered it is downloaded by
 * itself (the user, 11-21), and otherwise when the user taps 更新, whose size is then theirs to
 * spend; either way it is checked by size and SHA-256 and handed to Android's installer only on
 * the user's word, which asks again and keeps every bit of data, as the new APK is signed with the
 * same key. Ready, it is offered once with what it fixes (the 蓮寶 page), then stays a quiet line.
 */
class Updates(
    private val http: OkHttpClient,
    private val currentVersion: Int,
    /** Off in debug builds, which are another app (`.dev`) the site does not give out. */
    private val enabled: Boolean,
    private val dir: File,
    /** Hands a checked APK to Android's installer ([installApk] on a phone). */
    private val install: (File) -> Unit,
    private val sdk: Int = Build.VERSION.SDK_INT,
    /** Whether the network now costs the user nothing by the byte (Wi-Fi), so a release may come down by itself. */
    private val unmetered: () -> Boolean = { false },
    /** The version the user put aside (✕), which is never fetched by itself. */
    private val setAside: suspend () -> Int = { 0 },
    private val releaseUrl: String = RELEASE_URL,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.None)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    private val mutex = Mutex()
    private var checkedAt = 0L

    /**
     * Reads release.json, at most every few hours unless [force]; quiet on any failure. Says what it
     * found, for the version line in 設定, which asks with [force] when tapped; null when it did not look.
     */
    suspend fun check(force: Boolean = false): Checked? {
        if (!enabled) return null
        val found = mutex.withLock {
            val at = now()
            if (!force && checkedAt != 0L && at - checkedAt < CHECK_EVERY_MS) return null
            checkedAt = at
            val release = try {
                fetch()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            } ?: return Checked.Unreachable
            if (_state.value is UpdateState.None || _state.value is UpdateState.Available) {
                _state.value = if (newer(release, currentVersion, sdk)) UpdateState.Available(release) else UpdateState.None
            }
            if (_state.value is UpdateState.None) Checked.Latest else Checked.Newer
        }
        // An APK left from an update now installed is no longer needed.
        if (_state.value is UpdateState.None) withContext(Dispatchers.IO) { dir.deleteRecursively() }
        fetchQuietly()
        return found
    }

    /**
     * On Wi-Fi, a release found and not put aside comes down by itself, so that it is there to install
     * when the user says so. A failure says nothing: the row still offers 更新 and the next look tries again.
     */
    private suspend fun fetchQuietly() {
        val release = (_state.value as? UpdateState.Available)?.release ?: return
        if (!unmetered() || release.versionCode <= setAside()) return
        _state.value = UpdateState.Downloading(release, 0f, quiet = true)
        val file = try {
            download(release) { p -> _state.value = UpdateState.Downloading(release, p, quiet = true) }
        } catch (e: CancellationException) {
            _state.value = UpdateState.Available(release)
            throw e
        } catch (e: Exception) {
            _state.value = UpdateState.Available(release)
            return
        }
        _state.value = UpdateState.Ready(release, file)
    }

    private suspend fun fetch(): Release? = withContext(Dispatchers.IO) {
        http.newCall(Request.Builder().url(releaseUrl).header("Cache-Control", "no-cache").build()).execute().use { r ->
            if (!r.isSuccessful) return@use null
            json.decodeFromString<Release>(r.body.string())
        }
    }

    /** Downloads the release the row offers, checks it, then asks Android to install it. */
    suspend fun update() {
        val release = when (val s = _state.value) {
            is UpdateState.Available -> s.release
            is UpdateState.Failed -> s.release
            is UpdateState.Ready -> return handOver(s.release, s.file)
            else -> return
        }
        val file = try {
            download(release) { p -> _state.value = UpdateState.Downloading(release, p) }
        } catch (e: CancellationException) {
            _state.value = UpdateState.Available(release)
            throw e
        } catch (e: Exception) {
            _state.value = UpdateState.Failed(release)
            return
        }
        _state.value = UpdateState.Ready(release, file)
        handOver(release, file)
    }

    /**
     * Android's answer about the install ([InstallReceiver]). An install the user turned down, or
     * that Android refused, leaves the row saying so rather than still offering 安裝; a success
     * needs no word, as the app is being replaced.
     */
    fun installAnswered(ok: Boolean, reason: String?) {
        if (ok) return
        (_state.value as? UpdateState.Ready)?.let { _state.value = UpdateState.Failed(it.release, reason?.takeIf(String::isNotBlank)) }
    }

    private suspend fun handOver(release: Release, file: File) {
        try {
            withContext(Dispatchers.IO) { install(file) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _state.value = UpdateState.Failed(release)
        }
    }

    /** The APK on the phone, its size and SHA-256 those release.json names, or an exception. */
    internal suspend fun download(release: Release, onProgress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        dir.mkdirs()
        val file = File(dir, "lotus-${release.versionCode}.apk")
        if (file.length() == release.size && sha256(file) == release.sha256.lowercase()) return@withContext file
        val part = File(dir, file.name + ".part")
        http.newCall(Request.Builder().url(release.url).build()).execute().use { r ->
            if (!r.isSuccessful) throw IllegalStateException("HTTP ${r.code}")
            val digest = MessageDigest.getInstance("SHA-256")
            var read = 0L
            var shown = -1
            r.body.byteStream().use { input ->
                part.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        digest.update(buf, 0, n)
                        read += n
                        val pct = (read * 100 / release.size.coerceAtLeast(1)).toInt()
                        if (pct != shown) { shown = pct; onProgress((read.toFloat() / release.size).coerceIn(0f, 1f)) }
                    }
                }
            }
            val hex = digest.digest().joinToString("") { "%02x".format(it) }
            if (read != release.size || hex != release.sha256.lowercase()) {
                part.delete()
                throw IllegalStateException("The download does not match release.json")
            }
        }
        file.delete()
        part.renameTo(file)
        file
    }

    companion object {
        const val RELEASE_URL = "https://lotus-api.foyue.org/v1/app/release.json"
        private const val CHECK_EVERY_MS = 6 * 60 * 60 * 1000L
        private val json = Json { ignoreUnknownKeys = true }

        /** Whether [release] is newer than the installed [current] and this phone can run it. */
        fun newer(release: Release, current: Int, sdk: Int): Boolean = release.versionCode > current && sdk >= release.minSdk

        internal fun sha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buf = ByteArray(64 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    digest.update(buf, 0, n)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}

/** Hands the APK to Android's installer, which asks the user before anything changes. */
fun installApk(context: Context, file: File) {
    val installer = context.packageManager.packageInstaller
    val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
        setAppPackageName(context.packageName)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
    }
    val id = installer.createSession(params)
    installer.openSession(id).use { session ->
        session.openWrite("lotus.apk", 0, file.length()).use { out -> file.inputStream().use { it.copyTo(out) }; session.fsync(out) }
        val status = PendingIntent.getBroadcast(
            context, id, Intent(context, InstallReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        session.commit(status.intentSender)
    }
}

/**
 * Android's answer about an install: when it needs the user's yes, its own screen is shown; when it
 * turned the install down, or the user did, the row in 設定 is told, so it stops offering 安裝 for
 * something that did not happen.
 */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            @Suppress("DEPRECATION")
            val confirm = (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) else intent.getParcelableExtra(Intent.EXTRA_INTENT))
                ?: return
            context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return
        }
        val updates = (context.applicationContext as? LotusApp)?.container?.updates ?: return
        updates.installAnswered(status == PackageInstaller.STATUS_SUCCESS, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
    }
}
