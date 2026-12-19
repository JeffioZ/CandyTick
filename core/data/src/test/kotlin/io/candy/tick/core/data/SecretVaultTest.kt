package io.candy.tick.core.data

import java.io.File
import java.io.IOException
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecretVaultTest {

    private class FakeCipherBackend(
        var failTransientDecrypt: Boolean = false,
        var failPermanentDecrypt: Boolean = false,
    ) : SecretVault.CipherBackend {
        var deletedAliases = mutableListOf<String>()

        override fun encrypt(alias: String, plain: ByteArray): ByteArray {
            val iv = ByteArray(SecretVault.IV_LENGTH) { 0x11 }
            val cipher = ByteArray(plain.size) { i -> (plain[i].toInt() xor 0x5A).toByte() }
            return SecretVault.MAGIC + iv + cipher
        }

        override fun decrypt(alias: String, iv: ByteArray, cipherText: ByteArray): ByteArray {
            if (failTransientDecrypt) throw IOException("Transient keystore lock")
            if (failPermanentDecrypt) throw IllegalStateException("Permanent corruption")
            return ByteArray(cipherText.size) { i -> (cipherText[i].toInt() xor 0x5A).toByte() }
        }

        override fun deleteAlias(alias: String) {
            deletedAliases += alias
        }

        override fun isPermanentCorruption(error: Throwable): Boolean = error is IllegalStateException
    }

    @Test
    fun writeReadAndClearRoundTrip() {
        val dir = Files.createTempDirectory("secret_vault_test").toFile()
        try {
            val backend = FakeCipherBackend()
            val vault = SecretVault(File(dir, "secrets"), backend)
            assertFalse(vault.observePresence(SecretVault.KEY_GITHUB_TOKEN).value)
            assertNull(vault.read(SecretVault.KEY_GITHUB_TOKEN))

            assertTrue(vault.write(SecretVault.KEY_GITHUB_TOKEN, "ghp_test_token_123"))
            assertTrue(vault.observePresence(SecretVault.KEY_GITHUB_TOKEN).value)

            val freshVault = SecretVault(File(dir, "secrets"), backend)
            assertTrue(freshVault.observePresence(SecretVault.KEY_GITHUB_TOKEN).value)
            assertEquals("ghp_test_token_123", freshVault.read(SecretVault.KEY_GITHUB_TOKEN))

            assertTrue(freshVault.clear(SecretVault.KEY_GITHUB_TOKEN))
            assertFalse(freshVault.observePresence(SecretVault.KEY_GITHUB_TOKEN).value)
            assertNull(freshVault.read(SecretVault.KEY_GITHUB_TOKEN))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun transientFailurePreservesEncryptedFile() {
        val dir = Files.createTempDirectory("secret_vault_transient").toFile()
        try {
            val backend = FakeCipherBackend()
            val writer = SecretVault(File(dir, "secrets"), backend)
            assertTrue(writer.write("k1", "secret-val"))

            backend.failTransientDecrypt = true
            val reader = SecretVault(File(dir, "secrets"), backend)
            assertNull(reader.read("k1"))
            assertTrue(backend.deletedAliases.isEmpty())

            backend.failTransientDecrypt = false
            assertEquals("secret-val", reader.read("k1"))
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun permanentCorruptionSelfHealsAndDeletesAlias() {
        val dir = Files.createTempDirectory("secret_vault_corrupt").toFile()
        try {
            val backend = FakeCipherBackend()
            val writer = SecretVault(File(dir, "secrets"), backend)
            assertTrue(writer.write("k1", "secret-val"))

            backend.failPermanentDecrypt = true
            val reader = SecretVault(File(dir, "secrets"), backend)
            assertNull(reader.read("k1"))
            assertFalse(reader.observePresence("k1").value)
            assertEquals(1, backend.deletedAliases.size)
        } finally {
            dir.deleteRecursively()
        }
    }
}
