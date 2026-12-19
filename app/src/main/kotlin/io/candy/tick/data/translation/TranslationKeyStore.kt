package io.candy.tick.data.translation

import io.candy.tick.core.data.SecretVault
import java.io.File
import kotlinx.coroutines.flow.StateFlow

/**
 * 翻译 API 密钥本机加密存储（收口委托至 `:core:data` 统一 [SecretVault]）：
 * 绝不明文落盘、不进 `app_state.json`、不随系统备份或订阅导出外泄。
 */
class TranslationKeyStore(
    private val vault: SecretVault,
) {
    constructor(noBackupDir: File) : this(SecretVault(noBackupDir))

    val hasKey: StateFlow<Boolean> = vault.observePresence(SecretVault.KEY_TRANSLATION_API_KEY)

    fun read(): String? = vault.read(SecretVault.KEY_TRANSLATION_API_KEY)

    fun write(apiKey: String?): Boolean = vault.write(SecretVault.KEY_TRANSLATION_API_KEY, apiKey)
}
