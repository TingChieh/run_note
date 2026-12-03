package com.tingchieh.runnote.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private class JvmAesGcmCipherEngine(
    private val secretKey: SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey(),
) : AeadCipherEngine {
    private val random = SecureRandom()

    override fun encrypt(plaintext: ByteArray): ByteArray {
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance(AndroidKeyStoreCipherEngine.TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
        return AndroidKeyStoreCipherEngine.packCiphertext(iv, cipher.doFinal(plaintext))
    }

    override fun decrypt(ciphertext: ByteArray): ByteArray {
        val (iv, payload) = AndroidKeyStoreCipherEngine.unpackCiphertext(ciphertext)
        val cipher = Cipher.getInstance(AndroidKeyStoreCipherEngine.TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
        return cipher.doFinal(payload)
    }
}

class KeystoreTokenStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private fun sampleSession() = StoredAuthSession(
        serverUrl = "https://run.example.test",
        accessToken = "access-secret-token-xyz",
        accessExpiresAt = "2026-12-02T14:00:00Z",
        refreshToken = "refresh-secret-token-abc",
        refreshExpiresAt = "2027-03-02T14:00:00Z",
        user = MobileUser(
            id = "00000000-0000-0000-0000-000000000001",
            email = "runner@example.test",
            username = "runner1",
            displayName = "Runner One",
        ),
    )

    @Test
    fun encryptsTokensAtRestAndRoundTripsCleanly() {
        val vaultFile = File(tempFolder.root, "vault.bin")
        val store = KeystoreTokenStore(vaultFile, JvmAesGcmCipherEngine())

        assertNull(store.readSession())
        val expected = sampleSession()
        store.saveSession(expected)

        assertTrue(vaultFile.exists())
        val rawOnDisk = vaultFile.readBytes().decodeToString()
        assertFalse("Access token must not appear in plaintext on disk", rawOnDisk.contains(expected.accessToken))
        assertFalse("Refresh token must not appear in plaintext on disk", rawOnDisk.contains(expected.refreshToken))
        assertFalse("Email must not appear in plaintext on disk", rawOnDisk.contains(expected.user.email))

        assertEquals(expected, store.readSession())
        assertEquals(expected.serverUrl, store.readLastServerUrl())
    }

    @Test
    fun clearSessionRemovesTokensButPreservesLastServerUrl() {
        val vaultFile = File(tempFolder.root, "vault.bin")
        val store = KeystoreTokenStore(vaultFile, JvmAesGcmCipherEngine())

        store.saveSession(sampleSession())
        store.clearSession()

        assertNull(store.readSession())
        assertEquals("https://run.example.test", store.readLastServerUrl())
    }

    @Test
    fun corruptedCiphertextFailsClosedAndDeletesVault() {
        val vaultFile = File(tempFolder.root, "vault.bin")
        val engine = JvmAesGcmCipherEngine()
        val store = KeystoreTokenStore(vaultFile, engine)
        store.saveSession(sampleSession())

        val bytes = vaultFile.readBytes()
        bytes[bytes.lastIndex] = (bytes[bytes.lastIndex].toInt() xor 0xFF).toByte()
        vaultFile.writeBytes(bytes)

        assertNull(store.readSession())
        assertFalse("Corrupted vault must be removed", vaultFile.exists())
    }

    @Test(expected = SecureStorageException::class)
    fun failingCipherThrowsInsteadOfFallingBackToPlaintext() {
        val vaultFile = File(tempFolder.root, "vault.bin")
        val brokenEngine = object : AeadCipherEngine {
            override fun encrypt(plaintext: ByteArray): ByteArray {
                throw GeneralSecurityException("Keystore unavailable")
            }

            override fun decrypt(ciphertext: ByteArray): ByteArray {
                throw GeneralSecurityException("Keystore unavailable")
            }
        }
        val store = KeystoreTokenStore(vaultFile, brokenEngine)
        try {
            store.saveSession(sampleSession())
        } finally {
            assertFalse("No plaintext file may be written on cipher failure", vaultFile.exists())
        }
    }
}
