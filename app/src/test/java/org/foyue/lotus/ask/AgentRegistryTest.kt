package org.foyue.lotus.ask

import android.content.ContextWrapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.foyue.lotus.assistant.Prompt
import org.foyue.lotus.corpus.BookPacks
import org.foyue.lotus.corpus.CorpusStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.time.ZoneId
import java.time.ZonedDateTime

class AgentRegistryTest {
    // Listing never touches the corpus; only installing a pack does.
    private fun corpus() = CorpusStore(ContextWrapper(null))

    private fun listed(id: String, service: String = "foyue", url: String = "https://example.org", collections: List<String> = listOf("lianchi")) =
        RemoteAgent(id, name = "蓮池大師文集", hint = "依蓮池大師著作作答", source = "《蓮池大師全集》", collections = collections, service = service, url = url)

    @Test
    fun shipsLotusAndTwoScriptureAgents() {
        val r = AgentRegistry()
        assertEquals(listOf(Agent.Lotus, Agent.Wenchao, Agent.Daan), r.all.value.map { it.agent })
        assertEquals(listOf(Agent.Wenchao, Agent.Daan), r.scripture.map { it.agent })
        assertEquals(Agent.Wenchao, r.forCollection("wenchao")?.agent)
        assertEquals(Agent.Daan, r.forCollection("daan")?.agent)
        assertEquals(Agent.Daan, r.forCollection("jing")?.agent)
        assertNull(r.forCollection("lianchi"))
    }

    @Test
    fun aListedAgentJoinsWithoutReplacingAShippedOne() {
        val r = AgentRegistry()
        r.listed(listOf(listed("lianchi"), listed("wenchao", collections = listOf("lianchi"))))
        assertEquals(listOf("baolian", "wenchao", "daan", "lianchi"), r.all.value.map { it.agent.id })
        assertEquals(ServiceKind.Wenchao, r.of(Agent.Wenchao).service)
        assertEquals(Label.Plain("蓮池大師文集"), r.of(Agent("lianchi")).name)
        assertEquals("https://example.org", r.of(Agent("lianchi")).baseUrl)
        assertEquals(Agent("lianchi"), r.forCollection("lianchi")?.agent)
    }

    @Test
    fun onlyKnownServicesOverHttpsAreTaken() {
        val r = AgentRegistry()
        r.listed(listOf(listed("a", service = "mystery"), listed("b", url = "http://example.org"), listed("c")))
        assertEquals(listOf("baolian", "wenchao", "daan", "c"), r.all.value.map { it.agent.id })
        // A later list replaces the earlier one.
        r.listed(emptyList())
        assertEquals(3, r.all.value.size)
    }

    @Test
    fun anAgentNoLongerListedKeepsItsIdAndHasNoService() {
        val gone = AgentRegistry().of(Agent("lianchi"))
        assertEquals(Label.Plain("lianchi"), gone.name)
        assertNull(gone.service)
    }

    @Test
    fun lotusInstructionsNameEveryScriptureAgent() {
        val r = AgentRegistry()
        r.listed(listOf(listed("lianchi")))
        // The service names them in 蓮寶's instructions as the app lists them (server/test/prompt.test.ts).
        val brief = Prompt.brief(ZonedDateTime.of(2026, 10, 26, 9, 0, 0, 0, ZoneId.of("Asia/Taipei")), emptyList(), scripture = r.scripture)
        assertEquals(listOf("wenchao" to "《印光大師文鈔》", "daan" to "大安法師文庫", "lianchi" to "《蓮池大師全集》"), brief.scripture)
    }

    @Test
    fun theBookIndexListsAgents() = runBlocking {
        MockWebServer().use { server ->
            server.start()
            server.enqueue(
                MockResponse.Builder().body(
                    """{"format":1,"books":[],"agents":[{"id":"lianchi","name":"蓮池大師文集","source":"《蓮池大師全集》","collections":["lianchi"],"service":"foyue","url":"https://example.org"}]}""",
                ).build(),
            )
            val dir = Files.createTempDirectory("packs").toFile()
            val r = AgentRegistry()
            val packs = BookPacks(
                OkHttpClient(),
                corpus(),
                cacheDir = dir,
                baseUrl = server.url("/v1/books").toString().trimEnd('/'),
                io = Dispatchers.IO,
                onAgents = r::listed,
            )
            assertEquals(emptyList<Any>(), packs.index())
            assertEquals(Agent("lianchi"), r.forCollection("lianchi")?.agent)

            // At the next start, the cached list names it again without the network.
            val again = AgentRegistry()
            BookPacks(OkHttpClient(), corpus(), cacheDir = dir, baseUrl = "https://unused.invalid", io = Dispatchers.IO, onAgents = again::listed)
                .loadAgents()
            assertEquals(Agent("lianchi"), again.forCollection("lianchi")?.agent)
        }
    }
}
