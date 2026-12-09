package org.foyue.lotus.core

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A phone upgrading from a version that let the user type a key of their own: the keys go at the
 * next start and nothing else is asked of them, as every question goes through the service now.
 */
class OwnKeysTest {
    private val kept = HashMap<String, String>()
    private val secrets = object : Secrets {
        override suspend fun get(name: String): String? = kept[name]
        override suspend fun set(name: String, value: String?) {
            if (value == null) kept.remove(name) else kept[name] = value
        }
    }

    @Test
    fun bothKeysOfOnesOwnAreForgotten() = runTest {
        kept[SecretStore.MODEL_KEY] = "sk-the-user's-own"
        kept[SecretStore.WENCHAO_KEY] = "wenchao-key"
        forgetOwnKeys(secrets)
        assertNull(kept[SecretStore.MODEL_KEY])
        assertNull(kept[SecretStore.WENCHAO_KEY])
    }

    @Test
    fun whatTheAppItselfKeepsIsLeftAlone() = runTest {
        kept[SecretStore.INSTALL_TOKEN] = "install"
        kept[SecretStore.ACCOUNT_SESSION] = "session"
        kept[SecretStore.SYNC_DATA] = "data"
        kept[SecretStore.SYNC_WRAP] = "wrap"
        kept[SecretStore.MODEL_KEY] = "sk-own"
        forgetOwnKeys(secrets)
        // The install's token and the account's session stay, so the phone neither signs in again
        // nor loses sync: the questions simply go through the service from now on.
        assertEquals(setOf(SecretStore.INSTALL_TOKEN, SecretStore.ACCOUNT_SESSION, SecretStore.SYNC_DATA, SecretStore.SYNC_WRAP), kept.keys)
    }

    @Test
    fun aPhoneThatNeverHadOneIsUntouched() = runTest {
        forgetOwnKeys(secrets)
        assertTrue(kept.isEmpty())
        assertTrue(SecretStore.OWN_KEYS.none { it in setOf(SecretStore.INSTALL_TOKEN, SecretStore.ACCOUNT_SESSION) })
    }
}
