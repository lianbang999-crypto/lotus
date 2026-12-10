package org.foyue.lotus.core

import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import okio.Buffer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class VoicePackTest {
    @get:Rule val folder = TemporaryFolder()

    private val server = MockWebServer()
    private val http = OkHttpClient()
    private lateinit var dir: File
    private lateinit var cache: File

    @Before
    fun start() {
        server.start()
        dir = folder.newFolder("voice")
        cache = folder.newFolder("cache")
    }

    @After
    fun stop() = server.close()

    private fun pack() = VoicePack(http, dir, cache, server.url("/v1/voice").toString().trimEnd('/'), Dispatchers.Unconfined)

    private val model = "the model, such as it is".toByteArray()
    private val tokens = "一\n二\n".toByteArray()

    private fun sha(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private fun gzip(bytes: ByteArray): ByteArray = ByteArrayOutputStream().also { out ->
        GZIPOutputStream(out).use { it.write(bytes) }
    }.toByteArray()

    private fun body(bytes: ByteArray) = MockResponse.Builder().body(Buffer().write(bytes)).build()

    private fun listing(
        modelSha: String = sha(model),
        name: String = "model.int8.onnx",
        size: Long = model.size.toLong(),
    ) = """
        {"format":1,"model":{"id":"sense-voice-test","name":"SenseVoice","files":[
          {"name":"$name","file":"sense-voice-test-0123456789abcdef.onnx.gz","bytes":${gzip(model).size},"size":$size,"sha256":"$modelSha"},
          {"name":"tokens.txt","file":"sense-voice-test-fedcba9876543210.tokens.gz","bytes":${gzip(tokens).size},"size":${tokens.size},"sha256":"${sha(tokens)}"}
        ]}}
    """.trimIndent()

    private fun served() {
        server.enqueue(body(gzip(model)))
        server.enqueue(body(gzip(tokens)))
    }

    @Test
    fun whatTheListNamesComesDownAndIsPutInPlaceWhole() = runBlocking {
        server.enqueue(MockResponse.Builder().body(listing()).build())
        val packs = pack()
        val listed = packs.index()!!
        assertEquals("sense-voice-test", listed.id)
        assertEquals((model.size + tokens.size).toLong(), listed.size)
        served()
        packs.install(listed)
        assertTrue(packs.here(listed))
        val home = packs.placed()!!
        assertArrayEqualsBytes(model, File(home, "model.int8.onnx").readBytes())
        assertArrayEqualsBytes(tokens, File(home, "tokens.txt").readBytes())
    }

    @Test
    fun aFileThatDoesNotMatchItsListingIsNotKept() = runBlocking {
        server.enqueue(MockResponse.Builder().body(listing(modelSha = "00".repeat(32))).build())
        val packs = pack()
        val listed = packs.index()!!
        served()
        runCatching { packs.install(listed) }.let { assertTrue("the install should have failed", it.isFailure) }
        assertNull(packs.placed())
        assertFalse(packs.here(listed))
        // Not even half of it is left behind.
        assertEquals(emptyList<String>(), dir.listFiles()?.map { it.name }?.sorted() ?: emptyList<String>())
    }

    @Test
    fun aListingThatWouldWriteOutsideItsOwnFolderIsNoListing() = runBlocking {
        server.enqueue(MockResponse.Builder().body(listing(name = "../model.int8.onnx")).build())
        assertNull(pack().index())
    }

    @Test
    fun aListThatCannotBeHadIsTheLastOneSeen() = runBlocking {
        server.enqueue(MockResponse.Builder().body(listing()).build())
        assertEquals("sense-voice-test", pack().index()!!.id)
        server.enqueue(MockResponse.Builder().code(503).build())
        assertEquals("sense-voice-test", pack().index()!!.id)
    }

    @Test
    fun removingTakesTheWholeLot() = runBlocking {
        server.enqueue(MockResponse.Builder().body(listing()).build())
        val packs = pack()
        val listed = packs.index()!!
        served()
        packs.install(listed)
        packs.remove()
        assertNull(packs.placed())
    }

    @Test
    fun theWordsOfATakeAreReadFromItsDataChunk() {
        val pcm = ByteArray(8) { if (it % 2 == 0) 0 else 0x40 }
        val samples = SherpaVoice.samplesOf(Recorder.wav(pcm))!!
        assertEquals(4, samples.size)
        assertEquals(0.5f, samples[0], 1e-6f)
    }

    @Test
    fun anythingThatIsNotAWavIsNoTake() {
        assertNull(SherpaVoice.samplesOf(ByteArray(8)))
        assertNull(SherpaVoice.samplesOf(ByteArray(64)))
    }

    private fun assertArrayEqualsBytes(a: ByteArray, b: ByteArray) =
        assertEquals(a.toList(), b.toList())
}
