package com.ai.tinymodels.data.repository

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Chat backups may include the database. This *additional* browsing metadata
 * must not be readable without its original installation's key. No plaintext
 * fallback: a missing key costs the activity card, never the conversation.
 */
@Singleton
class ChatActivityCipher internal constructor(private val key: (Boolean) -> SecretKey) {
    @Inject constructor() : this(::activityKey)

    fun seal(chatId: String, json: String?): String? {
        if (json == null) return null
        return try {
            val bytes = json.toByteArray()
            require(bytes.size <= MAX_BYTES)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key(true))
            check(cipher.iv.size == IV_BYTES)
            cipher.updateAAD(chatId.toByteArray())
            Base64.getEncoder().encodeToString(cipher.iv + cipher.doFinal(bytes))
        } catch (_: Exception) {
            null
        }
    }

    fun open(chatId: String, stored: String?): String? {
        if (stored.isNullOrEmpty() || stored.length > MAX_BYTES * 2) return null
        return try {
            val bytes = Base64.getDecoder().decode(stored)
            require(bytes.size in (IV_BYTES + 16)..(IV_BYTES + 16 + MAX_BYTES))
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key(false), GCMParameterSpec(128, bytes, 0, IV_BYTES))
            cipher.updateAAD(chatId.toByteArray())
            String(cipher.doFinal(bytes, IV_BYTES, bytes.size - IV_BYTES), Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    private companion object {
        const val IV_BYTES = 12
        const val MAX_BYTES = 192 * 1024
    }
}

private const val PROVIDER = "AndroidKeyStore"
private const val ALIAS = "com.ai.tinymodels.chat_activity.v1"

@Synchronized
private fun activityKey(create: Boolean): SecretKey {
    val store = KeyStore.getInstance(PROVIDER).apply { load(null) }
    (store.getKey(ALIAS, null) as? SecretKey)?.let { return it }
    check(create)
    val spec = KeyGenParameterSpec.Builder(
        ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
    ).setKeySize(256)
        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
        .setRandomizedEncryptionRequired(true)
        .build()
    return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        .apply { init(spec) }
        .generateKey()
}
