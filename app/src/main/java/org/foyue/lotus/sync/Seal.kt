package org.foyue.lotus.sync

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.SecureRandom
import java.text.Normalizer
import java.util.Base64
import java.util.zip.Deflater
import java.util.zip.Inflater
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The sealing every device shares (docs/SYNC.md, sync/README.md): how a password becomes keys, how the data key is
 * sealed, and how a row and a file are sealed and named. The same bytes as the reference, `sync/seal.ts`, which the
 * browser runs; `sync/vectors/seal.json` holds both to that (`SealTest`).
 *
 * Only the platform's own HMAC-SHA256 and AES-GCM: PBKDF2 and HKDF are written out here over HMAC, so a password is
 * UTF-8 whatever the phone's provider would make of its characters.
 */
object Seal {
    const val KDF_NAME = "pbkdf2-sha256"
    const val KDF_ITERATIONS = 600_000
    const val WRAP_AAD = "lotus/wrap/v1"
    const val RWRAP_AAD = "lotus/rwrap/v1"
    const val ROW_VERSION = 1
    const val RAW = 0
    const val DEFLATED = 1
    const val FILE_VERSION = 1
    const val FILE_LOG2 = 16

    /** No row is let to open into more than this, so a blob cannot be made to fill the phone. */
    private const val MAX_ROW_BYTES = 16 shl 20

    private val random = SecureRandom()
    private val url = Base64.getUrlEncoder().withoutPadding()
    private val unurl = Base64.getUrlDecoder()

    class Unopened(message: String, cause: Throwable? = null) : Exception(message, cause)

    // Bytes and text

    fun hex(bytes: ByteArray): String = buildString(bytes.size * 2) { bytes.forEach { append("%02x".format(it.toInt() and 0xff)) } }

    fun unhex(s: String): ByteArray {
        require(s.length % 2 == 0 && s.all { it in '0'..'9' || it in 'a'..'f' }) { "not hex" }
        return ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    fun b64url(bytes: ByteArray): String = url.encodeToString(bytes)

    fun unb64url(s: String): ByteArray {
        require(s.all { it.isLetterOrDigit() && it.code < 128 || it == '-' || it == '_' }) { "not base64url" }
        return unurl.decode(s)
    }

    fun randomBytes(n: Int): ByteArray = ByteArray(n).also(random::nextBytes)

    // Keys

    fun hmac(key: ByteArray, data: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key, "HmacSHA256"))
            doFinal(data)
        }

    /** PBKDF2-HMAC-SHA256 of the password, NFC and UTF-8, with the account's salt: 32 bytes. */
    fun masterKey(password: String, saltHex: String, iterations: Int): ByteArray {
        val secret = Normalizer.normalize(password, Normalizer.Form.NFC).toByteArray(Charsets.UTF_8)
        require(secret.isNotEmpty()) { "empty password" }
        require(iterations >= 1) { "iterations" }
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(secret, "HmacSHA256")) }
        mac.update(unhex(saltHex))
        mac.update(byteArrayOf(0, 0, 0, 1))
        val u = mac.doFinal()
        val t = u.copyOf()
        repeat(iterations - 1) {
            mac.update(u)
            mac.doFinal(u, 0)
            for (i in t.indices) t[i] = (t[i].toInt() xor u[i].toInt()).toByte()
        }
        return t
    }

    /** HKDF-SHA256 with no salt (32 zero bytes, as the RFC reads none) and [info] in UTF-8: 32 bytes. */
    fun hkdf(ikm: ByteArray, info: String): ByteArray {
        val prk = hmac(ByteArray(32), ikm)
        return hmac(prk, info.toByteArray(Charsets.UTF_8) + 1)
    }

    /** What is sent to sign in, in place of the password: 64 hex. */
    fun loginKey(master: ByteArray): String = hex(hkdf(master, "lotus/login"))

    /** What seals the data key; never leaves the device. */
    fun wrapKey(master: ByteArray): ByteArray = hkdf(master, "lotus/wrap")

    /** The keys made from the vault's data key, each for one thing, and the data key's name. */
    class DataKeys(val row: ByteArray, val slot: ByteArray, val file: ByteArray, val fileId: ByteArray, val keyId: String)

    fun dataKeys(dataKey: ByteArray): DataKeys = DataKeys(
        row = hkdf(dataKey, "lotus/row"),
        slot = hkdf(dataKey, "lotus/slot"),
        file = hkdf(dataKey, "lotus/file"),
        fileId = hkdf(dataKey, "lotus/file-id"),
        keyId = b64url(hmac(dataKey, "lotus/key-id".toByteArray())).take(22),
    )

    // AES-256-GCM: what is sealed is nonce (12) || ciphertext || tag (16).

    fun seal(key: ByteArray, nonce: ByteArray, plain: ByteArray, aad: ByteArray): ByteArray {
        require(nonce.size == 12) { "nonce" }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        cipher.updateAAD(aad)
        return nonce + cipher.doFinal(plain)
    }

    /** What [sealed] holds; [Unopened] when it was not sealed with [key] for [aad], or was changed since. */
    fun open(key: ByteArray, sealed: ByteArray, aad: ByteArray): ByteArray {
        if (sealed.size < 28) throw Unopened("short")
        return try {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, sealed, 0, 12))
            cipher.updateAAD(aad)
            cipher.doFinal(sealed, 12, sealed.size - 12)
        } catch (e: java.security.GeneralSecurityException) {
            throw Unopened("does not open", e)
        }
    }

    /** The data key sealed with the password's [key] (or, with [RWRAP_AAD], the recovery code's): base64url. */
    fun wrap(key: ByteArray, dataKey: ByteArray, nonce: ByteArray = randomBytes(12), aad: String = WRAP_AAD): String =
        b64url(seal(key, nonce, dataKey, aad.toByteArray()))

    fun unwrap(key: ByteArray, wrapped: String, aad: String = WRAP_AAD): ByteArray {
        val bytes = try {
            unb64url(wrapped)
        } catch (e: IllegalArgumentException) {
            throw Unopened("not base64url", e)
        }
        return open(key, bytes, aad.toByteArray()).also { if (it.size != 32) throw Unopened("not a data key") }
    }

    // The recovery code: 20 random bytes in Crockford's base32, 32 characters, shown in eight groups of four.

    private const val CROCKFORD = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"

    fun recoveryCode(bytes: ByteArray): String {
        require(bytes.size == 20) { "20 bytes" }
        val out = StringBuilder()
        var bits = 0
        var value = 0
        for (b in bytes) {
            value = (value shl 8) or (b.toInt() and 0xff)
            bits += 8
            while (bits >= 5) {
                out.append(CROCKFORD[(value ushr (bits - 5)) and 31])
                bits -= 5
            }
            value = value and ((1 shl bits) - 1)
        }
        return out.chunked(4).joinToString("-")
    }

    /** The bytes of a recovery code as typed: any case, spaces and dashes, O for 0, I and L for 1; null when it is not one. */
    fun recoveryBytes(typed: String): ByteArray? {
        val s = typed.uppercase().filterNot { it.isWhitespace() || it == '-' }.replace('O', '0').replace('I', '1').replace('L', '1')
        if (s.length != 32) return null
        val out = ByteArray(20)
        var bits = 0
        var value = 0
        var at = 0
        for (c in s) {
            val v = CROCKFORD.indexOf(c)
            if (v < 0) return null
            value = ((value shl 5) or v) and 0xffff
            bits += 5
            if (bits >= 8) {
                out[at++] = (value ushr (bits - 8)).toByte()
                bits -= 8
            }
        }
        return out
    }

    fun recoveryKey(bytes: ByteArray): ByteArray = hkdf(bytes, "lotus/recovery")

    // Rows

    /** Where a row lies in the vault: HMAC of its table and key, joined by U+001F, as 43 base64url. */
    fun slotOf(slotKey: ByteArray, table: String, key: String): String =
        b64url(hmac(slotKey, "$table\u001f$key".toByteArray(Charsets.UTF_8)))

    private fun rowAad(slot: String) = "lotus/row/v1|$slot".toByteArray()

    /**
     * A row's bytes (its JSON, UTF-8) sealed for [slot]: base64url of 0x01 || nonce || GCM(row key, [how] || bytes).
     * The slot is in what is authenticated, so the service cannot move one row's blob to another's place.
     */
    fun sealRow(rowKey: ByteArray, slot: String, payload: ByteArray, nonce: ByteArray = randomBytes(12), how: Int = RAW): String {
        val body = if (how == DEFLATED) deflate(payload) else payload
        return b64url(byteArrayOf(ROW_VERSION.toByte()) + seal(rowKey, nonce, byteArrayOf(how.toByte()) + body, rowAad(slot)))
    }

    /** Raw DEFLATE when it makes the row smaller by a tenth or more, as it is otherwise. */
    fun sealRowSmall(rowKey: ByteArray, slot: String, payload: ByteArray): String {
        val deflated = deflate(payload)
        return if (deflated.size * 10 <= payload.size * 9) {
            b64url(byteArrayOf(ROW_VERSION.toByte()) + seal(rowKey, randomBytes(12), byteArrayOf(DEFLATED.toByte()) + deflated, rowAad(slot)))
        } else {
            sealRow(rowKey, slot, payload)
        }
    }

    fun openRow(rowKey: ByteArray, slot: String, blob: String): ByteArray {
        val bytes = try {
            unb64url(blob)
        } catch (e: IllegalArgumentException) {
            throw Unopened("not base64url", e)
        }
        if (bytes.isEmpty() || bytes[0].toInt() != ROW_VERSION) throw Unopened("row version")
        val plain = open(rowKey, bytes.copyOfRange(1, bytes.size), rowAad(slot))
        return when (plain.firstOrNull()?.toInt()) {
            RAW -> plain.copyOfRange(1, plain.size)
            DEFLATED -> inflate(plain.copyOfRange(1, plain.size))
            else -> throw Unopened("row encoding")
        }
    }

    private fun deflate(bytes: ByteArray): ByteArray {
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true)
        try {
            deflater.setInput(bytes)
            deflater.finish()
            val out = ByteArrayOutputStream(bytes.size / 2 + 64)
            val buffer = ByteArray(8192)
            while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer))
            return out.toByteArray()
        } finally {
            deflater.end()
        }
    }

    private fun inflate(bytes: ByteArray): ByteArray {
        val inflater = Inflater(true)
        try {
            // With no zlib wrapper the inflater may want one byte past the end to know it is done.
            inflater.setInput(bytes + 0)
            val out = ByteArrayOutputStream(bytes.size * 3)
            val buffer = ByteArray(8192)
            while (!inflater.finished()) {
                val n = inflater.inflate(buffer)
                if (n == 0 && (inflater.needsInput() || inflater.needsDictionary())) throw Unopened("cut short")
                out.write(buffer, 0, n)
                if (out.size() > MAX_ROW_BYTES) throw Unopened("too large")
            }
            return out.toByteArray()
        } catch (e: java.util.zip.DataFormatException) {
            throw Unopened("not deflate", e)
        } finally {
            inflater.end()
        }
    }

    // Files: sealed in chunks of 2^log2 bytes (64 KiB in use), each with its own nonce, the last marked as last, so a
    // file cut short or reordered does not open (the STREAM construction). Read and written as streams: a photo is
    // never held whole.

    /** A file's name in the vault: HMAC of its bytes with the file-id key, 64 hex; the same photo has the same name. */
    fun fileIdOf(fileIdKey: ByteArray, input: InputStream): String {
        val mac = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(fileIdKey, "HmacSHA256")) }
        val buffer = ByteArray(1 shl 16)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            mac.update(buffer, 0, n)
        }
        return hex(mac.doFinal())
    }

    private fun fileNonce(prefix: ByteArray, index: Int, last: Boolean): ByteArray =
        ByteBuffer.allocate(12).put(prefix).putInt(index).put(if (last) 1 else 0).array()

    private fun fileAad(id: String) = "lotus/file/v1|$id".toByteArray()

    /** Reads up to [buffer]'s size, filling it unless the stream ends first; the count read. */
    private fun InputStream.fill(buffer: ByteArray): Int {
        var at = 0
        while (at < buffer.size) {
            val n = read(buffer, at, buffer.size - at)
            if (n < 0) break
            at += n
        }
        return at
    }

    /** 0x01 || log2 || prefix (7) || each chunk sealed (its bytes and a 16-byte tag), for the file named [id]. */
    fun sealFile(fileKey: ByteArray, id: String, input: InputStream, out: OutputStream, prefix: ByteArray = randomBytes(7), log2: Int = FILE_LOG2) {
        require(prefix.size == 7 && log2 in 4..24) { "file header" }
        out.write(byteArrayOf(FILE_VERSION.toByte(), log2.toByte()))
        out.write(prefix)
        val aad = fileAad(id)
        var chunk = ByteArray(1 shl log2)
        var n = input.fill(chunk)
        var index = 0
        while (true) {
            // One chunk ahead, so the last is known to be last.
            val next = ByteArray(1 shl log2)
            val m = if (n == chunk.size) input.fill(next) else 0
            val last = m == 0
            val sealed = seal(fileKey, fileNonce(prefix, index, last), chunk.copyOf(n), aad)
            out.write(sealed, 12, sealed.size - 12)
            if (last) break
            chunk = next
            n = m
            index++
        }
    }

    fun openFile(fileKey: ByteArray, id: String, input: InputStream, out: OutputStream) {
        val header = ByteArray(9)
        if (input.fill(header) != 9 || header[0].toInt() != FILE_VERSION || header[1].toInt() !in 4..24) throw Unopened("file header")
        val full = (1 shl header[1].toInt()) + 16
        val prefix = header.copyOfRange(2, 9)
        val aad = fileAad(id)
        var chunk = ByteArray(full)
        var n = input.fill(chunk)
        if (n < 16) throw Unopened("cut short")
        var index = 0
        while (true) {
            val next = ByteArray(full)
            val m = if (n == full) input.fill(next) else 0
            val last = m == 0
            out.write(open(fileKey, fileNonce(prefix, index, last) + chunk.copyOf(n), aad))
            if (last) break
            if (m < 16) throw Unopened("cut short")
            chunk = next
            n = m
            index++
        }
    }

    fun sealFile(fileKey: ByteArray, id: String, bytes: ByteArray, prefix: ByteArray = randomBytes(7), log2: Int = FILE_LOG2): ByteArray =
        ByteArrayOutputStream().also { sealFile(fileKey, id, ByteArrayInputStream(bytes), it, prefix, log2) }.toByteArray()

    fun openFile(fileKey: ByteArray, id: String, sealed: ByteArray): ByteArray =
        ByteArrayOutputStream().also { openFile(fileKey, id, ByteArrayInputStream(sealed), it) }.toByteArray()

    /** How long [size] bytes are once sealed: the header, and a tag to each chunk (an empty file is one empty chunk). */
    fun sealedSize(size: Long, log2: Int = FILE_LOG2): Long {
        val chunk = 1L shl log2
        val chunks = if (size == 0L) 1 else (size + chunk - 1) / chunk
        return 9 + size + 16 * chunks
    }
}
