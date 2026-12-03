package io.candy.tick.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * 翻译 API 密钥本机加密存储：
 * 使用系统 `AndroidKeyStore`（AES-256-GCM）加密后写入 `noBackupFilesDir/translation_api_key.enc`，
 * 绝不明文落盘、不进 `app_state.json`、不随系统备份或订阅导出外泄。
 * 若密文损坏或系统密钥失效，自动清理损坏文件并重建密钥自愈。
 */
class TranslationKeyStore(private val noBackupDir: File) {

    private val file = File(noBackupDir, FILE_NAME)
    private val lock = Any()

    @Volatile
    private var cachedKey: String? = null
    private var loaded = false

    private val _hasKey = MutableStateFlow(file.isFile && file.length() > IV_LENGTH)
    val hasKey: StateFlow<Boolean> = _hasKey.asStateFlow()

    fun read(): String? = synchronized(lock) {
        if (loaded) return cachedKey
        loaded = true
        val decrypted = readEncryptedFromDisk()
        cachedKey = decrypted
        _hasKey.value = !decrypted.isNullOrBlank()
        decrypted
    }

    fun write(apiKey: String?): Boolean = synchronized(lock) {
        val cleaned = apiKey?.trim()?.takeIf { it.isNotEmpty() }
        if (cleaned == null) {
            cachedKey = null
            loaded = true
            _hasKey.value = false
            return runCatching { !file.exists() || file.delete() }.getOrDefault(false)
        }
        var ok = writeEncryptedToDisk(cleaned)
        if (!ok) {
            // 若旧 AndroidKeyStore 密钥因系统安全策略失效，删旧别名重建后重试一次
            deleteKeyAlias()
            ok = writeEncryptedToDisk(cleaned)
        }
        if (ok) {
            cachedKey = cleaned
            loaded = true
            _hasKey.value = true
        }
        ok
    }

    private fun readEncryptedFromDisk(): String? {
        if (!file.isFile) return null
        return try {
            val bytes = file.readBytes()
            if (bytes.size <= IV_LENGTH) {
                runCatching { file.delete() }
                return null
            }
            val key = getOrCreateKey() ?: return null
            val iv = bytes.copyOfRange(0, IV_LENGTH)
            val cipherText = bytes.copyOfRange(IV_LENGTH, bytes.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            String(cipher.doFinal(cipherText), Charsets.UTF_8).trim().takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            // 密文或认证标签损坏时清理坏文件，防止下次启动仍误判 hasKey = true
            runCatching { file.delete() }
            null
        }
    }

    private fun writeEncryptedToDisk(plain: String): Boolean {
        var tmp: File? = null
        return try {
            val key = getOrCreateKey() ?: return false
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            if (iv == null || iv.size != IV_LENGTH) return false
            val cipherText = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            val payload = ByteArray(iv.size + cipherText.size)
            System.arraycopy(iv, 0, payload, 0, iv.size)
            System.arraycopy(cipherText, 0, payload, iv.size, cipherText.size)
            file.parentFile?.mkdirs()
            tmp = File(file.parentFile, "$FILE_NAME.${System.nanoTime()}.tmp")
            tmp.writeBytes(payload)
            if (!tmp.renameTo(file)) {
                file.writeBytes(payload)
            }
            true
        } catch (_: Exception) {
            false
        } finally {
            tmp?.let { if (it.exists()) runCatching { it.delete() } }
        }
    }

    private fun deleteKeyAlias() {
        runCatching {
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            if (ks.containsAlias(KEY_ALIAS)) ks.deleteEntry(KEY_ALIAS)
        }
    }

    private fun getOrCreateKey(): SecretKey? = runCatching {
        val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        (ks.getKey(KEY_ALIAS, null) as? SecretKey) ?: run {
            val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            gen.init(spec)
            gen.generateKey()
        }
    }.getOrNull()

    private companion object {
        const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        const val KEY_ALIAS = "candytick_translation_api_key_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val FILE_NAME = "translation_api_key.enc"
        const val IV_LENGTH = 12
        const val TAG_BITS = 128
    }
}
