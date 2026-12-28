package id.azavern.backupcenter

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.StandardCopyOption
import java.security.KeyStore
import java.security.MessageDigest
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class AccountVault internal constructor(
    private val directory: () -> File,
    private val secretKey: (create: Boolean) -> SecretKey
) {
    constructor(context: Context) : this(context.applicationContext::getNoBackupFilesDir, ::keystoreKey)

    fun read(key: String): String? = vaultOperation {
        val bytes = try {
            Files.readAllBytes(record(key).toPath())
        } catch (_: NoSuchFileException) {
            return@vaultOperation null
        }
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey(false), GCMParameterSpec(128, bytes, 0, IV_SIZE))
        cipher.updateAAD(key.toByteArray())
        cipher.doFinal(bytes, IV_SIZE, bytes.size - IV_SIZE).decodeToString()
    }

    fun write(key: String, value: String) = vaultOperation {
        val destination = record(key)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey(true))
        cipher.updateAAD(key.toByteArray())
        val iv = cipher.iv
        check(iv.size == IV_SIZE)
        val encrypted = cipher.doFinal(value.toByteArray())
        val temp = File.createTempFile("vault-", ".tmp", directory())
        try {
            FileOutputStream(temp).use { stream ->
                stream.write(iv)
                stream.write(encrypted)
                stream.fd.sync()
            }
            Files.move(
                temp.toPath(), destination.toPath(),
                StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING
            )
        } finally {
            temp.delete()
        }
        Unit
    }

    fun erase(key: String) = vaultOperation {
        Files.deleteIfExists(record(key).toPath())
        Unit
    }

    private fun record(key: String): File {
        val hash = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
        return File(directory(), "vault-" + Base64.getUrlEncoder().withoutPadding().encodeToString(hash))
    }

    private inline fun <T> vaultOperation(block: () -> T): T = try {
        block()
    } catch (_: Exception) {
        throw Problem(R.string.account_vault_error)
    }

    private companion object {
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_SIZE = 12
        const val KEY_ALIAS = "backup-center.vault.v1"
        const val PROVIDER = "AndroidKeyStore"

        @Synchronized
        fun keystoreKey(create: Boolean): SecretKey {
            val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
            val current = store.getKey(KEY_ALIAS, null)
            if (current != null) return current as SecretKey
            check(create)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
            return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
                .apply { init(spec) }.generateKey()
        }
    }
}
