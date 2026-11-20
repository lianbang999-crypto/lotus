package org.foyue.lotus.sync

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.foyue.lotus.sync.Seal.hex
import org.foyue.lotus.sync.Seal.unhex
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.text.Normalizer

/** The phone's sealing gives the browser's bytes: `sync/vectors/seal.json`, written by `sync/seal.ts`. */
class SealTest {
    private val v: JsonObject = Json.parseToJsonElement(
        checkNotNull(javaClass.getResource("/seal.json")) { "sync/vectors/seal.json is not on the test classpath" }.readText(),
    ).jsonObject

    private fun JsonObject.s(key: String) = getValue(key).jsonPrimitive.content
    private fun obj(key: String) = v.getValue(key).jsonObject

    private fun assertUnopened(what: String, block: () -> Unit) {
        try {
            block()
            fail("$what opened")
        } catch (_: Seal.Unopened) {
        }
    }

    @Test
    fun aPasswordBecomesTheSameKeysAsInTheBrowser() {
        val kdf = obj("kdf")
        val master = Seal.masterKey(kdf.s("password"), kdf.s("salt"), kdf.getValue("iterations").jsonPrimitive.int)
        assertEquals(kdf.s("master"), hex(master))
        assertEquals(kdf.s("loginKey"), Seal.loginKey(master))
        assertEquals(kdf.s("wrapKey"), hex(Seal.wrapKey(master)))
        // Typed in another Unicode form, the same password.
        val decomposed = Normalizer.normalize(kdf.s("password"), Normalizer.Form.NFD)
        assertEquals(kdf.s("master"), hex(Seal.masterKey(decomposed, kdf.s("salt"), kdf.getValue("iterations").jsonPrimitive.int)))
    }

    @Test
    fun theDataKeyGivesTheSameKeysAndName() {
        val k = Seal.dataKeys(unhex(v.getValue("dataKey").jsonPrimitive.content))
        val keys = obj("keys")
        assertEquals(keys.s("row"), hex(k.row))
        assertEquals(keys.s("slot"), hex(k.slot))
        assertEquals(keys.s("file"), hex(k.file))
        assertEquals(keys.s("fileId"), hex(k.fileId))
        assertEquals(keys.s("keyId"), k.keyId)
    }

    @Test
    fun theDataKeySealedOpensWithItsOwnKeyOnly() {
        val dataKey = unhex(v.getValue("dataKey").jsonPrimitive.content)
        val wk = unhex(obj("kdf").s("wrapKey"))
        val wrap = obj("wrap")
        assertEquals(wrap.s("wrapped"), Seal.wrap(wk, dataKey, unhex(wrap.s("nonce"))))
        assertArrayEquals(dataKey, Seal.unwrap(wk, wrap.s("wrapped")))
        val recovery = obj("recovery")
        val rk = Seal.recoveryKey(unhex(recovery.s("bytes")))
        assertEquals(recovery.s("key"), hex(rk))
        assertEquals(recovery.s("rwrap"), Seal.wrap(rk, dataKey, unhex(recovery.s("nonce")), Seal.RWRAP_AAD))
        assertArrayEquals(dataKey, Seal.unwrap(rk, recovery.s("rwrap"), Seal.RWRAP_AAD))
        assertUnopened("the password's sealing with the recovery key") { Seal.unwrap(rk, wrap.s("wrapped")) }
        assertUnopened("the recovery sealing as a password's") { Seal.unwrap(wk, recovery.s("rwrap")) }
        assertUnopened("not base64url") { Seal.unwrap(wk, "not base64url!") }
    }

    @Test
    fun aRecoveryCodeReadsBackHoweverItIsTyped() {
        val recovery = obj("recovery")
        assertEquals(recovery.s("code"), Seal.recoveryCode(unhex(recovery.s("bytes"))))
        assertEquals(recovery.s("bytes"), hex(Seal.recoveryBytes(recovery.s("code"))!!))
        assertEquals(recovery.s("bytes"), hex(Seal.recoveryBytes(recovery.s("typed"))!!))
        assertNull(Seal.recoveryBytes(recovery.s("code").drop(1)))
        assertNull(Seal.recoveryBytes("U" + recovery.s("code").drop(1)))
        repeat(50) {
            val b = Seal.randomBytes(20)
            assertArrayEquals(b, Seal.recoveryBytes(Seal.recoveryCode(b)))
        }
    }

    @Test
    fun slotsAreTheSameAsInTheBrowser() {
        val k = Seal.dataKeys(unhex(v.getValue("dataKey").jsonPrimitive.content))
        for (s in v.getValue("slots").jsonArray.map { it.jsonObject }) {
            assertEquals(s.s("slot"), Seal.slotOf(k.slot, s.s("table"), s.s("key")))
        }
    }

    @Test
    fun rowsSealToTheSameBytesAndOpenOnlyInTheirOwnSlot() {
        val k = Seal.dataKeys(unhex(v.getValue("dataKey").jsonPrimitive.content))
        val rows = v.getValue("rows").jsonArray.map { it.jsonObject }
        val slots = rows.map { it.s("slot") }
        for (r in rows) {
            val payload = r.s("payload").toByteArray()
            val how = r.getValue("how").jsonPrimitive.int
            // A deflated row need only open: two DEFLATE writers may choose differently.
            if (how == Seal.RAW) assertEquals(r.s("blob"), Seal.sealRow(k.row, r.s("slot"), payload, unhex(r.s("nonce")), how))
            assertArrayEquals(payload, Seal.openRow(k.row, r.s("slot"), r.s("blob")))
            assertUnopened("a row in another's slot") { Seal.openRow(k.row, slots.first { it != r.s("slot") }, r.s("blob")) }
            val bent = Seal.unb64url(r.s("blob")).also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }
            assertUnopened("a row changed by a bit") { Seal.openRow(k.row, r.s("slot"), Seal.b64url(bent)) }
            // What the phone seals, the phone opens, deflated or not.
            assertArrayEquals(payload, Seal.openRow(k.row, r.s("slot"), Seal.sealRow(k.row, r.s("slot"), payload, how = Seal.DEFLATED)))
            assertArrayEquals(payload, Seal.openRow(k.row, r.s("slot"), Seal.sealRowSmall(k.row, r.s("slot"), payload)))
        }
    }

    @Test
    fun filesAreNamedAndSealedAsInTheBrowserAndDoNotOpenCutOrReordered() {
        val k = Seal.dataKeys(unhex(v.getValue("dataKey").jsonPrimitive.content))
        val files = v.getValue("files").jsonArray.map { it.jsonObject }
        for (f in files) {
            val data = unhex(f.s("data"))
            assertEquals(f.s("name"), f.s("id"), Seal.fileIdOf(k.fileId, data.inputStream()))
            val sealed = Seal.sealFile(k.file, f.s("id"), data, unhex(f.s("prefix")), f.getValue("log2").jsonPrimitive.int)
            assertEquals(f.s("name"), f.s("sealed"), hex(sealed))
            assertArrayEquals(data, Seal.openFile(k.file, f.s("id"), unhex(f.s("sealed"))))
            assertUnopened("a file under another name") { Seal.openFile(k.file, "00".repeat(32), sealed) }
        }
        val many = unhex(files[0].s("sealed"))
        val chunk = 16 + 16
        assertUnopened("a file missing its last chunk") { Seal.openFile(k.file, files[0].s("id"), many.copyOf(many.size - (many.size - 9) % chunk)) }
        val swapped = many.copyOf().also {
            many.copyInto(it, 9, 9 + chunk, 9 + 2 * chunk)
            many.copyInto(it, 9 + chunk, 9, 9 + chunk)
        }
        assertUnopened("a file with two chunks swapped") { Seal.openFile(k.file, files[0].s("id"), swapped) }
        // A photo-sized file in 64 KiB chunks, there and back.
        val big = ByteArray(65536 * 3 + 11) { (it * 31 + 7).toByte() }
        val id = Seal.fileIdOf(k.fileId, big.inputStream())
        assertArrayEquals(big, Seal.openFile(k.file, id, Seal.sealFile(k.file, id, big)))
        assertTrue(Seal.sealFile(k.file, id, big).size == 9 + big.size + 4 * 16)
    }
}
