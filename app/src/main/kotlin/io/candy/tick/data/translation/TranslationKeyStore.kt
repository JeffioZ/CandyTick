package io.candy.tick.data.translation

import io.candy.tick.util.runQuietly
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
        when (val outcome = readEncryptedFromDisk()) {
            is ReadOutcome.Loaded -> {
                loaded = true
                cachedKey = outcome.key
                _hasKey.value = !outcome.key.isNullOrBlank()
                outcome.key
            }
            ReadOutcome.TransientFailure -> null
        }
    }

    fun write(apiKey: String?): Boolean = synchronized(lock) {
        val cleaned = apiKey?.trim()?.takeIf { it.isNotEmpty() }
        if (cleaned == null) {
            val deleted = runCatching { !file.exists() || file.delete() }.getOrDefault(false)
            if (deleted) {
                cachedKey = null
                loaded = true
                _hasKey.value = false
            }
            return deleted
        }
        var outcome = writeEncryptedToDisk(cleaned)
        if (outcome == WriteOutcome.CryptoFailure) {
            // 仅在 AndroidKeyStore 密钥/加密异常时删旧别名重建重试，避免磁盘满等 IO 失败误删既有密钥
            deleteKeyAlias()
            outcome = writeEncryptedToDisk(cleaned)
        }
        val ok = outcome == WriteOutcome.Success
        if (ok) {
            cachedKey = cleaned
            loaded = true
            _hasKey.value = true
        }
        ok
    }

    private sealed interface ReadOutcome {
        data class Loaded(val key: String?) : ReadOutcome
        data object TransientFailure : ReadOutcome
    }

    private fun readEncryptedFromDisk(): ReadOutcome {
        if (!file.isFile) return ReadOutcome.Loaded(null)
        return try {
            val bytes = file.readBytes()
            if (bytes.size <= IV_LENGTH) {
                runQuietly { file.delete() }
                return ReadOutcome.Loaded(null)
            }
            val key = getOrCreateKey() ?: return ReadOutcome.TransientFailure
            val iv = bytes.copyOfRange(0, IV_LENGTH)
            val cipherText = bytes.copyOfRange(IV_LENGTH, bytes.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            ReadOutcome.Loaded(String(cipher.doFinal(cipherText), Charsets.UTF_8).trim().takeIf { it.isNotEmpty() })
        } catch (e: Exception) {
            // 仅在明确的密文/密钥永久损坏异常时删文件并清理失效 Alias，避免锁屏/KeyStore 瞬断误删有效 API Key
            val permanentCorruption = e is javax.crypto.AEADBadTagException ||
                e is android.security.keystore.KeyPermanentlyInvalidatedException ||
                e is java.security.UnrecoverableKeyException ||
                e is java.security.InvalidKeyException ||
                e is javax.crypto.BadPaddingException ||
                e is javax.crypto.IllegalBlockSizeException
            if (permanentCorruption) {
                runQuietly { file.delete() }
                deleteKeyAlias()
                ReadOutcome.Loaded(null)
            } else {
                ReadOutcome.TransientFailure
            }
        }
    }

    private enum class WriteOutcome { Success, CryptoFailure, IoFailure }

    private fun writeEncryptedToDisk(plain: String): WriteOutcome {
        var tmp: File? = null
        return try {
            fun encryptOnce(): ByteArray? {
                val key = getOrCreateKey() ?: return null
                val cipher = Cipher.getInstance(TRANSFORMATION)
                cipher.init(Cipher.ENCRYPT_MODE, key)
                val iv = cipher.iv
                if (iv == null || iv.size != IV_LENGTH) return null
                val cipherText = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
                return ByteArray(iv.size + cipherText.size).also { out ->
                    System.arraycopy(iv, 0, out, 0, iv.size)
                    System.arraycopy(cipherText, 0, out, iv.size, cipherText.size)
                }
            }
            val payload = try {
                encryptOnce() ?: return WriteOutcome.CryptoFailure
            } catch (e: Exception) {
                val corruptedAlias = e is java.security.UnrecoverableKeyException ||
                    e is android.security.keystore.KeyPermanentlyInvalidatedException ||
                    e is java.security.InvalidKeyException
                if (!corruptedAlias) return WriteOutcome.CryptoFailure
                deleteKeyAlias()
                try {
                    encryptOnce() ?: return WriteOutcome.CryptoFailure
                } catch (_: Exception) {
                    return WriteOutcome.CryptoFailure
                }
            }
            file.parentFile?.mkdirs()
            tmp = File(file.parentFile, "$FILE_NAME.${System.nanoTime()}.tmp")
            tmp.writeBytes(payload)
            if (!tmp.renameTo(file)) {
                file.writeBytes(payload)
            }
            WriteOutcome.Success
        } catch (_: Exception) {
            WriteOutcome.IoFailure
        } finally {
            tmp?.let { if (it.exists()) runQuietly { it.delete() } }
        }
    }

    private fun deleteKeyAlias() {
        runQuietly {
            val ks = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
            if (ks.containsAlias(KEY_ALIAS)) ks.deleteEntry(KEY_ALIAS)
        }
    }

    private fun getOrCreateKey(): SecretKey? {
        val ks = try {
            KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        } catch (_: Exception) {
            return null
        }
        val existing = try {
            ks.getKey(KEY_ALIAS, null) as? SecretKey
        } catch (e: java.security.UnrecoverableKeyException) {
            throw e
        } catch (e: android.security.keystore.KeyPermanentlyInvalidatedException) {
            throw e
        } catch (e: java.security.InvalidKeyException) {
            throw e
        } catch (_: Exception) {
            return null
        }
        if (existing != null) return existing
        return runCatching {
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
        }.getOrNull()
    }

    private companion object {
        const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        const val KEY_ALIAS = "candytick_translation_api_key_v1"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val FILE_NAME = "translation_api_key.enc"
        const val IV_LENGTH = 12
        const val TAG_BITS = 128
    }
}
