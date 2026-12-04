package com.tingchieh.runnote.auth

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface AeadCipherEngine {
    fun encrypt(plaintext: ByteArray): ByteArray
    fun decrypt(ciphertext: ByteArray): ByteArray
}

/**
 * Hardware-backed Android Keystore AES-256-GCM AEAD engine.
 * Wire format: [formatVersion:1][ivLength:1][iv:N][ciphertext+gcmTag].
 */
class AndroidKeyStoreCipherEngine(
    private val keyAlias: String = DEFAULT_KEY_ALIAS,
) : AeadCipherEngine {

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(AES_KEY_BITS)
            .setRandomizedEncryptionRequired(true)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    override fun encrypt(plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        val iv = cipher.iv
        require(iv.isNotEmpty() && iv.size <= 0xFF) { "Invalid GCM IV length" }
        val encrypted = cipher.doFinal(plaintext)
        return packCiphertext(iv, encrypted)
    }

    override fun decrypt(ciphertext: ByteArray): ByteArray {
        val (iv, payload) = unpackCiphertext(ciphertext)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(payload)
    }

    companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val DEFAULT_KEY_ALIAS = "runnote_mobile_auth_aes256_gcm_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val AES_KEY_BITS = 256
        const val GCM_TAG_BITS = 128
        const val FORMAT_VERSION: Byte = 1

        fun packCiphertext(iv: ByteArray, encrypted: ByteArray): ByteArray {
            val out = ByteArray(2 + iv.size + encrypted.size)
            out[0] = FORMAT_VERSION
            out[1] = iv.size.toByte()
            System.arraycopy(iv, 0, out, 2, iv.size)
            System.arraycopy(encrypted, 0, out, 2 + iv.size, encrypted.size)
            return out
        }

        fun unpackCiphertext(raw: ByteArray): Pair<ByteArray, ByteArray> {
            if (raw.size < 3 || raw[0] != FORMAT_VERSION) {
                throw GeneralSecurityException("Unsupported encrypted vault format")
            }
            val ivLen = raw[1].toInt() and 0xFF
            if (ivLen == 0 || raw.size <= 2 + ivLen) {
                throw GeneralSecurityException("Corrupted encrypted vault payload")
            }
            val iv = raw.copyOfRange(2, 2 + ivLen)
            val payload = raw.copyOfRange(2 + ivLen, raw.size)
            return iv to payload
        }
    }
}

@Serializable
private data class EncryptedVaultRecord(
    val lastServerUrl: String? = null,
    val session: StoredAuthSession? = null,
)

/**
 * Stores mobile Bearer tokens inside an Android Keystore AES-256-GCM encrypted file
 * under [Context.getNoBackupFilesDir].
 *
 * Never uses plaintext SharedPreferences and fails closed if Keystore decryption fails.
 */
class KeystoreTokenStore(
    private val vaultFile: File,
    private val cipherEngine: AeadCipherEngine,
) : TokenStore {

    constructor(context: Context) : this(
        vaultFile = File(context.applicationContext.noBackupFilesDir, VAULT_FILE_NAME),
        cipherEngine = AndroidKeyStoreCipherEngine(),
    )

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Synchronized
    override fun readSession(): StoredAuthSession? = readRecord().session

    @Synchronized
    override fun saveSession(session: StoredAuthSession) {
        val current = readRecord()
        writeRecord(
            current.copy(
                lastServerUrl = session.serverUrl,
                session = session,
            ),
        )
    }

    @Synchronized
    override fun clearSession() {
        val current = readRecord()
        if (current.lastServerUrl.isNullOrBlank()) {
            deleteVaultQuietly()
            return
        }
        try {
            writeRecord(EncryptedVaultRecord(lastServerUrl = current.lastServerUrl, session = null))
        } catch (_: SecureStorageException) {
            deleteVaultQuietly()
        }
    }

    @Synchronized
    override fun clearAll() {
        deleteVaultQuietly()
        if (vaultFile.exists()) throw SecureStorageException("无法清除本机安全存储", IOException("vault not deleted"))
    }

    @Synchronized
    override fun readLastServerUrl(): String? = readRecord().lastServerUrl

    @Synchronized
    override fun saveLastServerUrl(serverUrl: String) {
        val current = readRecord()
        writeRecord(current.copy(lastServerUrl = serverUrl))
    }

    private fun readRecord(): EncryptedVaultRecord {
        if (!vaultFile.exists()) return EncryptedVaultRecord()
        return try {
            val raw = vaultFile.readBytes()
            if (raw.isEmpty()) return EncryptedVaultRecord()
            val plaintext = cipherEngine.decrypt(raw)
            json.decodeFromString(EncryptedVaultRecord.serializer(), plaintext.decodeToString())
        } catch (_: Exception) {
            // Fail closed on key invalidation or file corruption: wipe unrecoverable vault.
            deleteVaultQuietly()
            EncryptedVaultRecord()
        }
    }

    private fun writeRecord(record: EncryptedVaultRecord) {
        try {
            vaultFile.parentFile?.mkdirs()
            val serialized = json.encodeToString(EncryptedVaultRecord.serializer(), record)
            val encrypted = cipherEngine.encrypt(serialized.encodeToByteArray())
            val tmpFile = File(vaultFile.parentFile, "${vaultFile.name}.tmp")
            tmpFile.writeBytes(encrypted)
            if (!tmpFile.renameTo(vaultFile)) {
                vaultFile.writeBytes(encrypted)
                tmpFile.delete()
            }
        } catch (ex: GeneralSecurityException) {
            throw SecureStorageException("无法加密保存登录凭据", ex)
        } catch (ex: IOException) {
            throw SecureStorageException("无法写入本机安全存储", ex)
        } catch (ex: RuntimeException) {
            throw SecureStorageException("本机安全存储不可用", ex)
        }
    }

    private fun deleteVaultQuietly() {
        runCatching { vaultFile.delete() }
        runCatching { File(vaultFile.parentFile, "${vaultFile.name}.tmp").delete() }
    }

    companion object {
        const val VAULT_FILE_NAME = "runnote_mobile_auth.vault"
    }
}
