package org.foyue.lotus.core

import java.io.File
import java.io.IOException
import java.security.DigestInputStream
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request

/** One file of the voice pack, as `voice.json` lists it (tools/voice/make_voice_pack.py). */
@Serializable
data class VoiceFile(
    /** What it is called once it is in place; a plain name, no folders. */
    val name: String,
    /** What it is called on the project's side; its name carries the version. */
    val file: String,
    /** Compressed, as downloaded. */
    val bytes: Long,
    /** Uncompressed, as checked by [sha256]. */
    val size: Long,
    val sha256: String,
) {
    /** A name that could lead out of the pack's own folder is not one we will write to. */
    internal val plain: Boolean get() = name.isNotEmpty() && !name.contains('/') && !name.contains('\\') && name != "." && name != ".."
}

/** The voice model there is to download, as `voice.json` names it. */
@Serializable
data class VoiceModel(
    /** Names this model and this version of it; the folder it is kept in. */
    val id: String,
    /** What it is, for 設定 to say: "SenseVoice". */
    val name: String,
    val files: List<VoiceFile>,
) {
    /** The whole download. */
    val bytes: Long get() = files.sumOf { it.bytes }

    /** What it takes up on the phone. */
    val size: Long get() = files.sumOf { it.size }

    internal val plain: Boolean
        get() = id.isNotEmpty() && id.all { it.isLetterOrDigit() || it == '-' } && files.isNotEmpty() && files.all { it.plain }
}

@Serializable
private data class VoiceIndex(val format: Int, val model: VoiceModel)

/**
 * The voice model the phone can be given, so that a recording is made into words where it was made
 * (docs/VOICE-OFFLINE.md). It is the book packs' road: a list from the project's service, each file
 * checked against the size and SHA-256 that list gives before anything is put in place, and a
 * name that carries the version so a published file never changes.
 *
 * It is free and asked for in 設定; nothing presses it on anyone, and the phone it is not on goes
 * on as before. Nothing here knows what the model is for: that is [SherpaVoice].
 */
class VoicePack(
    private val http: OkHttpClient,
    /** Where models are kept: a folder per model id, with [DONE] written once every file is in it. */
    private val dir: File,
    private val cacheDir: File,
    private val baseUrl: String = BASE_URL,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val _progress = MutableStateFlow<Float?>(null)

    /** How far the download has come (0–1), or null when none is running. */
    val progress: StateFlow<Float?> = _progress.asStateFlow()

    private val indexFile get() = File(cacheDir, "voice-index.json")

    /**
     * The model there is to download: fetched fresh when the network allows, otherwise the last
     * list seen; null when there has never been one.
     */
    suspend fun index(): VoiceModel? = withContext(io) {
        val fresh = runCatching {
            http.newCall(Request.Builder().url("$baseUrl/voice.json").build()).execute().use { r ->
                if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                r.body.string()
            }
        }.getOrNull()?.let { text -> parse(text)?.also { runCatching { indexFile.writeText(text) } } }
        fresh ?: indexFile.takeIf { it.exists() }?.let { parse(it.readText()) }
    }

    private fun parse(text: String): VoiceModel? =
        runCatching { json.decodeFromString<VoiceIndex>(text) }.getOrNull()
            ?.takeIf { it.format == FORMAT && it.model.plain }?.model

    /** The folder of the model in place, whichever it is, or null when there is none. */
    fun placed(): File? = dir.listFiles()?.firstOrNull { File(it, DONE).exists() }

    /** Whether [model] itself is the one in place. */
    fun here(model: VoiceModel): Boolean = File(File(dir, model.id), DONE).exists()

    /**
     * Downloads every file of [model], checks each one, and puts the lot in place at once: until
     * the last has come down and matched, nothing is in place and nothing is lost by stopping.
     * An older model is taken off only once the new one is there. Throws when any step fails.
     */
    suspend fun install(model: VoiceModel) {
        _progress.value = 0f
        try {
            withContext(io) {
                val home = File(dir, model.id)
                val coming = File(dir, "${model.id}.part")
                coming.deleteRecursively()
                check(coming.mkdirs()) { "Could not make room for the voice model" }
                try {
                    // A model that does not fit is said so before the first byte, not after 100 MB of them.
                    val room = dir.also { it.mkdirs() }.usableSpace
                    if (room in 1..<(model.size + SPARE)) throw IOException("Not enough room for the voice model")
                    var had = 0L
                    for (file in model.files) {
                        fetch(file, File(coming, file.name), had, model.bytes)
                        had += file.bytes
                    }
                    home.deleteRecursively()
                    check(coming.renameTo(home)) { "Could not keep the voice model" }
                    // Whatever was here before this one goes, now that this one is whole.
                    dir.listFiles()?.forEach { if (it != home) it.deleteRecursively() }
                    File(home, DONE).writeText(model.id)
                } catch (e: Throwable) {
                    coming.deleteRecursively()
                    throw e
                }
            }
        } finally {
            _progress.value = null
        }
    }

    private suspend fun fetch(file: VoiceFile, target: File, had: Long, whole: Long) {
        val request = Request.Builder().url("$baseUrl/${file.file}").build()
        http.newCall(request).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            val sha = MessageDigest.getInstance("SHA-256")
            var read = 0L
            val counted = object : java.io.FilterInputStream(r.body.byteStream()) {
                override fun read(b: ByteArray, off: Int, len: Int): Int =
                    super.read(b, off, len).also { n -> if (n > 0) read += n }
            }
            DigestInputStream(GZIPInputStream(counted), sha).use { input ->
                target.outputStream().use { out ->
                    val buffer = ByteArray(1 shl 16)
                    var written = 0L
                    while (true) {
                        coroutineContext.ensureActive()
                        val n = input.read(buffer)
                        if (n < 0) break
                        written += n
                        if (written > file.size) throw IOException("Voice model file larger than listed")
                        out.write(buffer, 0, n)
                        _progress.value = ((had + read).toFloat() / whole).coerceIn(0f, 1f)
                    }
                }
            }
            val digest = sha.digest().joinToString("") { "%02x".format(it) }
            if (target.length() != file.size || digest != file.sha256) {
                throw IOException("Voice model file does not match its listing")
            }
        }
    }

    /** Takes every model off the phone. */
    suspend fun remove() {
        withContext(io) { dir.deleteRecursively() }
    }

    companion object {
        /** Beside the book packs, on the same service, public and cacheable. */
        const val BASE_URL = "https://lotus-api.foyue.org/v1/voice"

        /** Written in a model's folder once every one of its files is there and has matched. */
        internal const val DONE = "done"

        /** Room left over and above the model, so the phone is not filled to its last byte. */
        private const val SPARE = 64L * 1024 * 1024

        private const val FORMAT = 1
        private val json = Json { ignoreUnknownKeys = true }
    }
}
