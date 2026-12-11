package com.nexusforge.ide

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import java.io.File
import java.io.FileNotFoundException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** One GitHub credential, local to this installation. Never exported or backed up. */
internal class GitHubTokenStore(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "github-token-v1"))

    private fun keyStore() = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    fun read(): String? = synchronized(lock) {
        val input = try { file.openRead() } catch (missing: FileNotFoundException) {
            if (file.baseFile.exists()) throw missing
            return@synchronized null
        }
        val blob = input.use {
            check(it.channel.size() in (1L + IV_BYTES + 16)..(1L + IV_BYTES + 16 + 512)) {
                "Invalid encrypted credential"
            }
            it.readBytes()
        }
        check(blob[0] == VERSION) { "Invalid encrypted credential" }
        val key = keyStore().getKey(ALIAS, null) as? SecretKey ?: error("Credential key unavailable")
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, blob, 1, IV_BYTES))
        val decrypted = cipher.doFinal(blob, 1 + IV_BYTES, blob.size - 1 - IV_BYTES)
        try {
            String(decrypted, Charsets.UTF_8).also { check(valid(it)) { "Invalid credential" } }
        } finally {
            decrypted.fill(0)
        }
    }

    @android.annotation.TargetApi(23)
    fun save(token: String) = synchronized(lock) {
        require(valid(token)) { "Invalid credential" }
        val store = keyStore()
        val key = store.getKey(ALIAS, null) as? SecretKey
            ?: KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
                init(KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .setRandomizedEncryptionRequired(true)
                    .build())
                generateKey()
            }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key)
        check(cipher.iv.size == IV_BYTES) { "Unexpected credential encryption parameters" }
        val plain = token.toByteArray(Charsets.UTF_8)
        val encrypted = try { cipher.doFinal(plain) } finally { plain.fill(0) }
        val output = file.startWrite()
        try {
            output.write(VERSION.toInt())
            output.write(cipher.iv)
            output.write(encrypted)
            file.finishWrite(output)
        } catch (e: Exception) {
            file.failWrite(output)
            throw e
        }
        check(read() == token) { "Credential could not be verified after writing" }
    }

    fun clear() = synchronized(lock) {
        val store = keyStore()
        if (store.containsAlias(ALIAS)) store.deleteEntry(ALIAS)
        file.delete()
        check(!store.containsAlias(ALIAS) && !file.baseFile.exists()) { "Credential could not be removed" }
    }

    companion object {
        private const val ALIAS = "termux.dot.github-token.v1"
        private const val VERSION: Byte = 1
        private const val IV_BYTES = 12
        private val tokenShape = Regex("[A-Za-z0-9_-]{16,512}")
        private val lock = Any()

        fun valid(value: String) = tokenShape.matches(value)
    }
}
