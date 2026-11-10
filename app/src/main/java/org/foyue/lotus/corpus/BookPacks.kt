package org.foyue.lotus.corpus

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import org.foyue.lotus.ask.RemoteAgent
import java.io.File
import java.io.IOException
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import kotlin.coroutines.coroutineContext

/** One downloadable book, as listed in the packs' `index.json` (tools/corpus/make_packs.py). */
@Serializable
data class RemoteBook(
    val id: String,
    val collection: String,
    val title: String,
    val subtitle: String = "",
    val sort: Int = 0,
    val articles: Int,
    val version: String,
    val file: String,
    /** Compressed, as downloaded. */
    val bytes: Long,
    /** Uncompressed, as checked by [sha256]. */
    val size: Long,
    val sha256: String,
)

@Serializable
private data class PackIndex(val format: Int, val books: List<RemoteBook>, val agents: List<RemoteAgent> = emptyList())

/**
 * The books beyond those in the APK: the list of them from the project's
 * service, and downloading one into the [corpus]. A pack is checked against the
 * size and SHA-256 the list gives before it touches the corpus. The same list
 * names the scripture agents beyond those the app ships with; each time it is
 * read they go to [onAgents].
 */
class BookPacks(
    private val http: OkHttpClient,
    private val corpus: CorpusStore,
    private val cacheDir: File,
    private val baseUrl: String = BASE_URL,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val onAgents: (List<RemoteAgent>) -> Unit = {},
) {
    private val _progress = MutableStateFlow<Map<String, Float>>(emptyMap())

    /** Books being downloaded, with how far along each is (0–1). */
    val progress: StateFlow<Map<String, Float>> = _progress.asStateFlow()

    private val indexFile get() = File(cacheDir, "books-index.json")

    /**
     * The downloadable books. Fetched fresh when the network allows, otherwise
     * the last list seen; null when there has never been one.
     */
    suspend fun index(): List<RemoteBook>? = withContext(io) {
        val fresh = runCatching {
            http.newCall(Request.Builder().url("$baseUrl/index.json").build()).execute().use { r ->
                if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                r.body.string()
            }
        }.getOrNull()?.let { text -> parse(text)?.also { indexFile.writeText(text) } }
        (fresh ?: cached())?.books
    }

    /** The agents from the last list seen, without going to the network; for app start. */
    suspend fun loadAgents() {
        withContext(io) { cached() }
    }

    private fun cached(): PackIndex? = indexFile.takeIf { it.exists() }?.let { parse(it.readText()) }

    private fun parse(text: String): PackIndex? =
        runCatching { json.decodeFromString<PackIndex>(text) }.getOrNull()?.takeIf { it.format == FORMAT }
            ?.also { onAgents(it.agents) }

    /** Downloads [book], checks it and merges it into the corpus. Throws when any step fails. */
    suspend fun install(book: RemoteBook) {
        _progress.update { it + (book.id to 0f) }
        try {
            val file = withContext(io) { download(book) }
            corpus.addPack(file, book.id)
        } finally {
            _progress.update { it - book.id }
        }
    }

    private suspend fun download(book: RemoteBook): File {
        val target = File(corpus.packDir, "${book.id}.db")
        val part = File(corpus.packDir, "${book.id}.db.part")
        val request = Request.Builder().url("$baseUrl/${book.file}").build()
        try {
            fetch(request, book, part)
        } catch (e: Throwable) {
            part.delete()
            throw e
        }
        if (!part.renameTo(target)) {
            target.delete()
            check(part.renameTo(target)) { "Could not keep pack" }
        }
        return target
    }

    private suspend fun fetch(request: Request, book: RemoteBook, part: File) {
        http.newCall(request).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            val sha = MessageDigest.getInstance("SHA-256")
            var read = 0L
            val counted = object : java.io.FilterInputStream(r.body.byteStream()) {
                override fun read(b: ByteArray, off: Int, len: Int): Int =
                    super.read(b, off, len).also { n -> if (n > 0) read += n }
            }
            DigestInputStream(GZIPInputStream(counted), sha).use { input ->
                part.outputStream().use { out ->
                    val buffer = ByteArray(1 shl 16)
                    var written = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        written += n
                        if (written > book.size) throw IOException("Pack larger than listed")
                        out.write(buffer, 0, n)
                        _progress.update { it + (book.id to (read.toFloat() / book.bytes).coerceIn(0f, 1f)) }
                    }
                }
            }
            val digest = sha.digest().joinToString("") { "%02x".format(it) }
            if (part.length() != book.size || digest != book.sha256) throw IOException("Pack does not match its listing")
        }
    }

    companion object {
        /** The packs live beside the model proxy (server/), public and cacheable. */
        const val BASE_URL = "https://lotus-api.foyue.org/v1/books"
        private const val FORMAT = 1
        private val json = Json { ignoreUnknownKeys = true }
    }
}
