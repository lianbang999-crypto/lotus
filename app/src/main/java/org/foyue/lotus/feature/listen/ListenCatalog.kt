package org.foyue.lotus.feature.listen

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File

/** One recording; [dur] is in seconds, [size] in bytes. */
@Serializable
data class ListenEpisode(val title: String, val key: String, val dur: Long = 0, val size: Long = 0)

/** One series of the catalog: 《佛说阿弥陀经》, 净土百问 and so on, in the source's script. */
@Serializable
data class ListenSeries(
    val id: String,
    val title: String,
    val cat: String = "",
    val totalDur: Long = 0,
    val bucket: String,
    val episodes: List<ListenEpisode> = emptyList(),
)

@Serializable
private data class CatalogFile(val series: List<ListenSeries> = emptyList())

private val json = Json { ignoreUnknownKeys = true }

private const val CATALOG_URL = "https://foyue.org/catalog.json"
private const val AUDIO_BASE = "https://foyue.org/audio/"

/** Where a recording is, each part of its name encoded on its own. */
fun audioUrl(bucket: String, key: String): String =
    AUDIO_BASE.toHttpUrl().newBuilder().addPathSegment(bucket).addPathSegments(key).build().toString()

/** The series that can be played, as the catalog lists them. */
internal fun parseCatalog(text: String): List<ListenSeries> =
    json.decodeFromString<CatalogFile>(text).series.filter { it.id.isNotBlank() && it.bucket.isNotBlank() && it.episodes.isNotEmpty() }

/**
 * What can be listened to: foyue.org's catalog, read once a run when the 聽 tab is first opened,
 * and the last copy kept on the phone so the list is there at once and off the network.
 */
class ListenCatalog(
    private val http: OkHttpClient,
    private val file: File,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val _series = MutableStateFlow<List<ListenSeries>?>(null)

    /** Null until there is something to show. */
    val series: StateFlow<List<ListenSeries>?> = _series.asStateFlow()

    private val _failed = MutableStateFlow(false)

    /** Nothing kept, and the network did not answer. */
    val failed: StateFlow<Boolean> = _failed.asStateFlow()

    private val mutex = Mutex()
    private var fresh = false

    suspend fun load(): Unit = mutex.withLock {
        if (_series.value == null) {
            _series.value = withContext(io) {
                runCatching { if (file.exists()) parseCatalog(file.readText()).takeIf { it.isNotEmpty() } else null }.getOrNull()
            }
        }
        if (fresh) return
        _failed.value = false
        val text = withContext(io) {
            runCatching {
                http.newCall(Request.Builder().url(CATALOG_URL).build()).execute().use { r ->
                    check(r.isSuccessful) { "catalog ${r.code}" }
                    r.body.string()
                }
            }.getOrNull()
        }
        val read = text?.let { runCatching { parseCatalog(it) }.getOrNull() }?.takeIf { it.isNotEmpty() }
        if (read == null) {
            _failed.value = _series.value == null
            return
        }
        withContext(io) {
            runCatching {
                file.parentFile?.mkdirs()
                val tmp = File(file.path + ".tmp")
                tmp.writeText(text)
                check(tmp.renameTo(file)) { "catalog not kept" }
            }
        }
        fresh = true
        _series.value = read
    }
}
