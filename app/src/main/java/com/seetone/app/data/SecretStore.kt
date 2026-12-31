package com.seetone.app.data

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
 * Lightweight secret storage backed by AndroidKeyStore AES-256-GCM.
 * Used for SMB passwords.
 */
object SecretStore {

    private const val PREFS_NAME = "seetone_secrets"
    private const val KEY_ALIAS = "seetone_master_aes_key"
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_LENGTH = 12
    private const val TAG_BITS = 128

    fun saveSmbPassword(context: Context, folderId: String, password: String) {
        if (password.isEmpty()) {
            deleteSecret(context, "smb_pw_$folderId")
        } else {
            putSecret(context, "smb_pw_$folderId", password)
        }
    }

    fun getSmbPassword(context: Context, folderId: String): String {
        return getSecret(context, "smb_pw_$folderId") ?: ""
    }

    fun deleteSmbPassword(context: Context, folderId: String) {
        deleteSecret(context, "smb_pw_$folderId")
    }

    private fun hostKey(host: String): String = host.trim().lowercase()

    fun saveSmbHostPassword(context: Context, host: String, password: String) {
        val key = "smb_host_pw_${hostKey(host)}"
        if (password.isEmpty()) {
            deleteSecret(context, key)
        } else {
            putSecret(context, key, password)
        }
    }

    fun getSmbHostPassword(context: Context, host: String): String {
        return getSecret(context, "smb_host_pw_${hostKey(host)}") ?: ""
    }

    private fun putSecret(context: Context, key: String, plaintext: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val encrypted = runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
            val iv = cipher.iv
            val cipherBytes = cipher.doFinal(plaintext.toByteArray(Charsets.UTF_8))
            val combined = ByteArray(iv.size + cipherBytes.size)
            System.arraycopy(iv, 0, combined, 0, iv.size)
            System.arraycopy(cipherBytes, 0, combined, iv.size, cipherBytes.size)
            Base64.encodeToString(combined, Base64.NO_WRAP)
        }.getOrNull() ?: return
        prefs.edit().putString(key, encrypted).apply()
    }

    private fun getSecret(context: Context, key: String): String? {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val encoded = prefs.getString(key, null) ?: return null
        return runCatching {
            val combined = Base64.decode(encoded, Base64.NO_WRAP)
            if (combined.size <= IV_LENGTH) return@runCatching null
            val iv = combined.copyOfRange(0, IV_LENGTH)
            val cipherBytes = combined.copyOfRange(IV_LENGTH, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_BITS, iv))
            String(cipher.doFinal(cipherBytes), Charsets.UTF_8)
        }.getOrNull()
    }

    private fun deleteSecret(context: Context, key: String) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(key)
            .apply()
    }

    @Synchronized
    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
        if (existing != null) return existing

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
}
