package org.foyue.lotus.update

import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest

class UpdatesTest {
    @get:Rule
    val tmp = TemporaryFolder()
    private val server = MockWebServer()
    private val apk = ByteArray(200_000) { (it * 31).toByte() }
    private val sha = MessageDigest.getInstance("SHA-256").digest(apk).joinToString("") { "%02x".format(it) }
    private val installed = mutableListOf<File>()
    private var clock = 1_000_000L

    @Before
    fun start() = server.start()

    @After
    fun stop() = server.close()

    private fun updates(
        current: Int = 1, enabled: Boolean = true, sdk: Int = 35, dir: File = tmp.root,
        wifi: Boolean = false, aside: Int = 0,
    ) = Updates(
        OkHttpClient(), current, enabled, dir, install = { installed += it }, sdk = sdk,
        unmetered = { wifi }, setAside = { aside },
        releaseUrl = server.url("/v1/app/release.json").toString(), now = { clock },
    )

    private fun release(code: Int = 2, size: Long = apk.size.toLong(), sha256: String = sha, minSdk: Int = 26) =
        """{"versionCode":$code,"version":"0.$code.0","url":"${server.url("/v1/app/lotus-0.$code.0.apk")}","size":$size,"sha256":"$sha256","minSdk":$minSdk}"""

    private fun ok(body: String) = MockResponse.Builder().body(body).build()
    private fun apkResponse(bytes: ByteArray = apk) = MockResponse.Builder().body(okio.Buffer().write(bytes)).build()

    @Test
    fun aNewerReleaseIsOfferedAndAnOlderOrSameIsNot() = runBlocking {
        server.enqueue(ok(release(code = 2)))
        val u = updates(current = 1)
        u.check()
        assertEquals(2, (u.state.value as UpdateState.Available).release.versionCode)

        server.enqueue(ok(release(code = 2)))
        val same = updates(current = 2)
        same.check()
        assertEquals(UpdateState.None, same.state.value)
    }

    @Test
    fun aCheckSaysWhatItFound() = runBlocking {
        server.enqueue(ok(release(code = 2)))
        assertEquals(Checked.Newer, updates(current = 1).check(force = true))
        server.enqueue(ok(release(code = 2)))
        assertEquals(Checked.Latest, updates(current = 2).check(force = true))
        server.enqueue(MockResponse.Builder().code(500).build())
        assertEquals(Checked.Unreachable, updates().check(force = true))
        // Not looked at all: debug builds, or asked again too soon without force.
        assertEquals(null, updates(enabled = false).check(force = true))
        val u = updates(current = 2)
        server.enqueue(ok(release(code = 2)))
        u.check()
        assertEquals(null, u.check())
    }

    @Test
    fun onWifiANewReleaseComesDownByItselfAndWaitsToBeInstalled() = runBlocking {
        server.enqueue(ok(release(code = 2).replace("}", ""","notes":["修正一處"]}""")))
        server.enqueue(apkResponse())
        val u = updates(current = 1, wifi = true)
        u.check()
        val ready = u.state.value as UpdateState.Ready
        assertEquals(listOf("修正一處"), ready.release.notes)
        // Downloaded, never installed by itself: only the user's 安裝 hands it over.
        assertTrue(installed.isEmpty())
        u.update()
        assertEquals(1, installed.size)
    }

    @Test
    fun onMobileDataOrPutAsideNothingComesDownByItself() = runBlocking {
        server.enqueue(ok(release(code = 2)))
        val data = updates(current = 1, wifi = false)
        data.check()
        assertTrue(data.state.value is UpdateState.Available)

        server.enqueue(ok(release(code = 2)))
        val aside = updates(current = 1, wifi = true, aside = 2)
        aside.check()
        assertTrue(aside.state.value is UpdateState.Available)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun aQuietDownloadThatFailsSaysNothingAndIsStillOffered() = runBlocking {
        server.enqueue(ok(release(code = 2)))
        server.enqueue(MockResponse.Builder().code(500).build())
        val u = updates(current = 1, wifi = true)
        u.check()
        assertTrue(u.state.value is UpdateState.Available)
    }

    @Test
    fun aPhoneTooOldForTheReleaseIsNotOffered() {
        val r = Release(5, "0.5.0", "u", 1, "x", minSdk = 30)
        assertFalse(Updates.newer(r, current = 1, sdk = 29))
        assertTrue(Updates.newer(r, current = 1, sdk = 30))
    }

    @Test
    fun debugBuildsNeverAsk() = runBlocking {
        updates(enabled = false).check(force = true)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun theSiteIsAskedAtMostEverySixHoursUnlessForced() = runBlocking {
        val u = updates()
        server.enqueue(ok(release()))
        u.check()
        clock += 60 * 60 * 1000L
        u.check()
        assertEquals(1, server.requestCount)
        server.enqueue(ok(release()))
        u.check(force = true)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun aFailedCheckIsQuiet() = runBlocking {
        server.enqueue(MockResponse.Builder().code(500).build())
        val u = updates()
        u.check()
        assertEquals(UpdateState.None, u.state.value)
        server.enqueue(ok("not json"))
        u.check(force = true)
        assertEquals(UpdateState.None, u.state.value)
    }

    @Test
    fun updatingDownloadsChecksThenHandsTheApkOver() = runBlocking {
        server.enqueue(ok(release()))
        server.enqueue(apkResponse())
        val u = updates()
        u.check()
        u.update()
        val ready = u.state.value as UpdateState.Ready
        assertTrue(apk.contentEquals(ready.file.readBytes()))
        assertEquals(listOf(ready.file), installed)
        assertEquals("/v1/app/release.json", server.takeRequest().url.encodedPath)
        assertEquals("/v1/app/lotus-0.2.0.apk", server.takeRequest().url.encodedPath)

        // 安裝 again uses the file already checked, without downloading it twice.
        u.update()
        assertEquals(2, server.requestCount)
        assertEquals(2, installed.size)
    }

    @Test
    fun aDownloadThatDoesNotMatchIsThrownAwayAndOffersARetry() = runBlocking {
        val bad = apk.copyOf().also { it[10] = (it[10] + 1).toByte() }
        server.enqueue(ok(release()))
        server.enqueue(apkResponse(bad))
        val u = updates()
        u.check()
        u.update()
        assertTrue(u.state.value is UpdateState.Failed)
        assertTrue(installed.isEmpty())
        assertTrue(tmp.root.listFiles().orEmpty().isEmpty())

        // 重試 downloads again, and this time it matches.
        server.enqueue(apkResponse())
        u.update()
        assertTrue(u.state.value is UpdateState.Ready)
        assertEquals(1, installed.size)
    }

    @Test
    fun aShortDownloadIsRefused() = runBlocking {
        server.enqueue(ok(release()))
        server.enqueue(apkResponse(apk.copyOf(1000)))
        val u = updates()
        u.check()
        u.update()
        assertTrue(u.state.value is UpdateState.Failed)
        assertTrue(installed.isEmpty())
    }

    @Test
    fun onceInstalledTheLeftoverApkIsCleared() = runBlocking {
        val dir = File(tmp.root, "updates").apply { mkdirs() }
        File(dir, "lotus-2.apk").writeBytes(apk)
        server.enqueue(ok(release(code = 2)))
        updates(current = 2, dir = dir).check()
        assertFalse(dir.exists())
    }
}
