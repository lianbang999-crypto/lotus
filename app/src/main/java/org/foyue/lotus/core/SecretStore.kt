package org.foyue.lotus.core

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Where small secrets are kept: [SecretStore] on the phone, a map in a test. */
interface Secrets {
    suspend fun get(name: String): String?

    /** Keeps [value] under [name], or takes it away when null. */
    suspend fun set(name: String, value: String?)
}

/**
 * Small secrets the user types in (service access keys), encrypted with a key that
 * never leaves the Android Keystore. Stored outside backups; never logged.
 */
class SecretStore(context: Context) : Secrets {
    private val dir = File(context.noBackupFilesDir, "secrets").apply { mkdirs() }
    private val _present = MutableStateFlow(names())

    /** Names of the secrets currently stored, for UI that only needs "set / not set". */
    val present: StateFlow<Set<String>> = _present.asStateFlow()

    override suspend fun set(name: String, value: String?) {
        if (value == null) remove(name) else put(name, value)
    }

    override suspend fun get(name: String): String? = withContext(Dispatchers.IO) {
        val f = file(name)
        if (!f.exists()) return@withContext null
        runCatching {
            val bytes = f.readBytes()
            val cipher = Cipher.getInstance(TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes, 0, IV))
            String(cipher.doFinal(bytes, IV, bytes.size - IV), Charsets.UTF_8)
        }.getOrNull()
    }

    suspend fun put(name: String, value: String) = withContext(Dispatchers.IO) {
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, key())
        val sealed = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val tmp = File(dir, "$name.tmp")
        tmp.writeBytes(sealed)
        check(tmp.renameTo(file(name))) { "Could not store secret" }
        _present.value = names()
    }

    suspend fun remove(name: String) = withContext(Dispatchers.IO) {
        file(name).delete()
        _present.value = names()
    }

    private fun file(name: String): File {
        require(name.matches(Regex("[a-z0-9_.-]+"))) { "Bad secret name" }
        return File(dir, "$name.bin")
    }

    private fun names(): Set<String> =
        dir.listFiles { f -> f.name.endsWith(".bin") }.orEmpty().mapTo(HashSet()) { it.name.removeSuffix(".bin") }

    private fun key(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.let { return it.secretKey }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return gen.generateKey()
    }

    companion object {
        /**
         * A key of the user's own for 文鈔, from before keys of one's own were taken out
         * (2026-12-08). As [MODEL_KEY], the name stays only to be deleted; 文鈔 is asked
         * through the project's service, which holds that key.
         */
        const val WENCHAO_KEY = "wenchao_api_key"

        /**
         * A key of the user's own for 蓮寶's model, from before that was taken out (2026-12-08).
         * The name stays only so that one still lying on a phone is deleted at the next start
         * ([LotusApp]); nothing writes it any more.
         */
        const val MODEL_KEY = "model_api_key"

        /** Every key of the user's own the app no longer keeps, deleted by [forgetOwnKeys]. */
        val OWN_KEYS = listOf(MODEL_KEY, WENCHAO_KEY)
        /** This install's token for the project's model service (assistant/LotusService). */
        const val INSTALL_TOKEN = "lotus_install_token"
        /** The signed-in account's session on that service (assistant/Accounts); absent while signed out. */
        const val ACCOUNT_SESSION = "lotus_account_session"
        /** What the account's password makes on this phone to seal sync's data key (docs/SYNC.md); kept with the session. */
        const val SYNC_WRAP = "lotus_sync_wrap"
        /** Sync's data key itself, once this phone has opened the vault; gone when the account signs out. */
        const val SYNC_DATA = "lotus_sync_data"
        private const val ALIAS = "lotus.secrets.v1"
        private const val TRANSFORM = "AES/GCM/NoPadding"
        private const val IV = 12
    }
}

/**
 * Deletes any key of the user's own left on this phone by a version that let them type one
 * (2026-12-08). Nothing reads them any more, so an upgrade needs no word from the user: the
 * questions go through the project's service from the next one on, and the keys simply go.
 */
suspend fun forgetOwnKeys(secrets: Secrets) {
    SecretStore.OWN_KEYS.forEach { name -> if (secrets.get(name) != null) secrets.set(name, null) }
}
