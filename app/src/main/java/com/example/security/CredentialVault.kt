package com.example.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Encrypts server passwords, domain secrets, and SSH key passphrases using an
 * Android Keystore-backed AES-256-GCM key. Never writes plaintext secrets to disk.
 */
class CredentialVault(context: Context) {
    private val prefs = context.getSharedPreferences("rusk_credentials", Context.MODE_PRIVATE)

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null)
        if (existing is SecretKey) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }

    fun storeSecret(credentialKey: String, secret: String): Boolean {
        if (secret.isEmpty()) {
            deleteSecret(credentialKey)
            return true
        }
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val encrypted = cipher.doFinal(secret.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + encrypted.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
            val encoded = Base64.encodeToString(combined, Base64.NO_WRAP)
            prefs.edit().putString(credentialKey, encoded).apply()
            true
        }.getOrElse {
            DiagnosticLogger.error("CredentialVault", "Failed to encrypt credential for key=$credentialKey")
            false
        }
    }

    fun readSecret(credentialKey: String): String? {
        val encoded = prefs.getString(credentialKey, null) ?: return null
        return runCatching {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size <= GCM_IV_LENGTH) return null
            val iv = combined.copyOfRange(0, GCM_IV_LENGTH)
            val cipherText = combined.copyOfRange(GCM_IV_LENGTH, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(GCM_TAG_BITS, iv))
            String(cipher.doFinal(cipherText), Charsets.UTF_8)
        }.getOrElse {
            DiagnosticLogger.error("CredentialVault", "Failed to decrypt credential for key=$credentialKey")
            null
        }
    }

    fun deleteSecret(credentialKey: String) {
        prefs.edit().remove(credentialKey).apply()
    }

    fun clearAll() {
        prefs.edit().clear().apply()
    }

    fun savedKeyCount(): Int = prefs.all.size

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val KEY_ALIAS = "rusk_credential_master_key_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_IV_LENGTH = 12
        private const val GCM_TAG_BITS = 128

        fun passwordKey(connectionId: String) = "conn_pw_$connectionId"
        fun sshKeyKey(connectionId: String) = "conn_ssh_key_$connectionId"
        fun sshPassphraseKey(connectionId: String) = "conn_ssh_pp_$connectionId"
    }
}
