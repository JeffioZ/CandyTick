package io.candy.tick.core.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import io.candy.tick.core.common.runSafely
import java.io.File
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.InvalidKeyException
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import java.util.concurrent.ConcurrentHashMap
import javax.crypto.AEADBadTagException
import javax.crypto.BadPaddingException
import javax.crypto.Cipher
import javax.crypto.IllegalBlockSizeException
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * L3 统一敏感凭证加密库（`noBackupFilesDir/secrets/`）：
 * 以一套经过严格异常分类的 AndroidKeyStore AES-256-GCM 引擎统一托管所有平台令牌与 AI API 密钥，
 * 永不进系统备份、永不进订阅导出、生产环境绝不静默降级明文落盘。
 */
class SecretVault internal constructor(
    private val secretsDir: File,
    private val cipherBackend: CipherBackend,
) {
    constructor(noBackupFilesDir: File) : this(
        secretsDir = File(noBackupFilesDir, "secrets"),
        cipherBackend = AndroidKeyStoreCipherBackend,
    )

    internal interface CipherBackend {
        fun encrypt(alias: String, plain: ByteArray): ByteArray?
        fun decrypt(alias: String, iv: ByteArray, cipherText: ByteArray): ByteArray
        fun deleteAlias(alias: String)
        fun isPermanentCorruption(error: Throwable): Boolean
    }

    sealed interface ReadResult {
        data class Found(val value: String) : ReadResult
        data object Absent : ReadResult
        data object TransientError : ReadResult
        data object Corrupted : ReadResult
    }

    private val lock = Any()
    private val cache = ConcurrentHashMap<String, String?>()
    private val loadedKeys = ConcurrentHashMap.newKeySet<String>()
    private val presenceFlows = ConcurrentHashMap<String, MutableStateFlow<Boolean>>()

    fun observePresence(keyId: String): StateFlow<Boolean> =
        presenceFlowFor(keyId).asStateFlow()

    fun read(keyId: String): String? = (readResult(keyId) as? ReadResult.Found)?.value

    fun readResult(keyId: String): ReadResult = synchronized(lock) {
        if (loadedKeys.contains(keyId)) {
            val cached = cache[keyId]
            return if (cached != null) ReadResult.Found(cached) else ReadResult.Absent
        }
        val file = fileFor(keyId)
        if (!file.isFile) {
            cache.remove(keyId)
            loadedKeys.add(keyId)
            presenceFlowFor(keyId).value = false
            return ReadResult.Absent
        }
        val raw = try {
            Files.readAllBytes(file.toPath())
        } catch (_: IOException) {
            return ReadResult.TransientError
        }
        if (raw.size <= MAGIC.size + IV_LENGTH) {
            runSafely { file.delete() }
            cache.remove(keyId)
            loadedKeys.add(keyId)
            presenceFlowFor(keyId).value = false
            return ReadResult.Corrupted
        }
        val magicOk = MAGIC.indices.all { raw[it] == MAGIC[it] }
        if (!magicOk) {
            runSafely { file.delete() }
            cache.remove(keyId)
            loadedKeys.add(keyId)
            presenceFlowFor(keyId).value = false
            return ReadResult.Corrupted
        }
        val ivStart = MAGIC.size
        val cipherStart = ivStart + IV_LENGTH
        val iv = raw.copyOfRange(ivStart, cipherStart)
        val cipherText = raw.copyOfRange(cipherStart, raw.size)
        return try {
            val decrypted = cipherBackend.decrypt(aliasFor(keyId), iv, cipherText)
            val plain = try {
                String(decrypted, Charsets.UTF_8).trim().takeIf { it.isNotEmpty() }
            } finally {
                decrypted.fill(0)
            }
            if (plain != null) cache[keyId] = plain else cache.remove(keyId)
            loadedKeys.add(keyId)
            presenceFlowFor(keyId).value = plain != null
            if (plain != null) ReadResult.Found(plain) else ReadResult.Absent
        } catch (e: Exception) {
            if (cipherBackend.isPermanentCorruption(e)) {
                runSafely { file.delete() }
                cipherBackend.deleteAlias(aliasFor(keyId))
                cache.remove(keyId)
                loadedKeys.add(keyId)
                presenceFlowFor(keyId).value = false
                ReadResult.Corrupted
            } else {
                // 锁屏/KeyStore 瞬断时不删除有效密文，等待下次重试
                ReadResult.TransientError
            }
        }
    }

    fun write(keyId: String, secret: String?): Boolean = synchronized(lock) {
        val cleaned = secret?.trim()?.takeIf { it.isNotEmpty() }
        val file = fileFor(keyId)
        if (cleaned == null) {
            val deleted = runSafely { !file.exists() || file.delete() } ?: false
            if (deleted) {
                cache.remove(keyId)
                loadedKeys.add(keyId)
                presenceFlowFor(keyId).value = false
            }
            return deleted
        }
        val alias = aliasFor(keyId)
        val plainBytes = cleaned.toByteArray(Charsets.UTF_8)
        val encoded = try {
            cipherBackend.encrypt(alias, plainBytes) ?: run {
                cipherBackend.deleteAlias(alias)
                cipherBackend.encrypt(alias, plainBytes)
            }
        } finally {
            plainBytes.fill(0)
        } ?: return false

        val ok = atomicWriteBytes(file, encoded)
        if (ok) {
            cache[keyId] = cleaned
            loadedKeys.add(keyId)
            presenceFlowFor(keyId).value = true
        }
        ok
    }

    fun clear(keyId: String): Boolean = write(keyId, null)

    private fun presenceFlowFor(keyId: String): MutableStateFlow<Boolean> =
        presenceFlows.computeIfAbsent(keyId) {
            val f = fileFor(keyId)
            MutableStateFlow(f.isFile && f.length() > (MAGIC.size + IV_LENGTH + GCM_TAG_BYTES))
        }

    private fun fileFor(keyId: String): File {
        val safe = keyId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        return File(secretsDir, "$safe.enc")
    }

    private fun aliasFor(keyId: String): String =
        "candytick_secret_v2_${keyId.replace(Regex("[^a-zA-Z0-9_]"), "_")}"

    private fun atomicWriteBytes(destination: File, data: ByteArray): Boolean {
        val parent = destination.parentFile ?: return false
        if (!parent.exists() && !parent.mkdirs()) return false
        val tmp = File(parent, "${destination.name}.tmp")
        return try {
            tmp.outputStream().use { out ->
                out.write(data)
                out.fd.sync()
            }
            try {
                Files.move(
                    tmp.toPath(),
                    destination.toPath(),
                    StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE,
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(tmp.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            true
        } catch (_: IOException) {
            runSafely { tmp.delete() }
            false
        }
    }

    internal object AndroidKeyStoreCipherBackend : CipherBackend {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val TAG_BITS = 128

        override fun encrypt(alias: String, plain: ByteArray): ByteArray? = try {
            val key = getOrCreateKey(alias) ?: return null
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            if (iv == null || iv.size != IV_LENGTH) return null
            val cipherText = cipher.doFinal(plain)
            ByteArray(MAGIC.size + iv.size + cipherText.size).also { out ->
                System.arraycopy(MAGIC, 0, out, 0, MAGIC.size)
                System.arraycopy(iv, 0, out, MAGIC.size, iv.size)
                System.arraycopy(cipherText, 0, out, MAGIC.size + iv.size, cipherText.size)
            }
        } catch (_: Exception) {
            null
        }

        override fun decrypt(alias: String, iv: ByteArray, cipherText: ByteArray): ByteArray {
            if (cipherText.size <= GCM_TAG_BYTES) {
                throw AEADBadTagException("Truncated AES-GCM payload")
            }
            val key = getExistingKey(alias)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            return cipher.doFinal(cipherText)
        }

        override fun deleteAlias(alias: String) {
            runSafely {
                val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
                if (ks.containsAlias(alias)) ks.deleteEntry(alias)
            }
        }

        override fun isPermanentCorruption(error: Throwable): Boolean =
            error is AEADBadTagException ||
                error is KeyPermanentlyInvalidatedException ||
                error is UnrecoverableKeyException ||
                error is InvalidKeyException ||
                error is BadPaddingException ||
                error is IllegalBlockSizeException

        private fun getExistingKey(alias: String): SecretKey {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = ks.getEntry(alias, null) as? KeyStore.SecretKeyEntry
                ?: throw UnrecoverableKeyException("KeyStore alias missing: $alias")
            return existing.secretKey
        }

        private fun getOrCreateKey(alias: String): SecretKey? = try {
            val ks = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = ks.getEntry(alias, null) as? KeyStore.SecretKeyEntry
            if (existing != null) return existing.secretKey
            val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            val spec = KeyGenParameterSpec.Builder(
                alias,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            generator.init(spec)
            generator.generateKey()
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        const val KEY_GITHUB_TOKEN = "provider_github_token"
        const val KEY_TRANSLATION_API_KEY = "llm_translation_api_key"
        internal const val IV_LENGTH = 12
        internal const val GCM_TAG_BYTES = 16
        internal val MAGIC = byteArrayOf('C'.code.toByte(), 'T'.code.toByte(), 'V'.code.toByte(), '2'.code.toByte())
    }
}
