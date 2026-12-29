package com.ivy.data.voice

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject

/**
 * The user's Gemini API key, encrypted with a key which never leaves the Android Keystore.
 * It's kept apart from the app's other preferences, so it's never part of a backup.
 */
class GeminiKeyStore @Inject constructor(
    @ApplicationContext context: Context
) {
    private val prefs = context.getSharedPreferences("voice_entry_secret", Context.MODE_PRIVATE)

    /** Categories and accounts used in this many months are offered first. */
    var activeMonths: Int
        get() = prefs.getInt(PREF_MONTHS, DEFAULT_MONTHS)
        set(value) = prefs.edit().putInt(PREF_MONTHS, value.coerceIn(1, MAX_MONTHS)).apply()

    /** How long a recording can still be cancelled before it's sent. */
    var cancelMillis: Int
        get() = prefs.getInt(PREF_CANCEL, DEFAULT_CANCEL_MILLIS)
        set(value) = prefs.edit()
            .putInt(PREF_CANCEL, value.coerceIn(MIN_CANCEL_MILLIS, MAX_CANCEL_MILLIS))
            .apply()

    fun hasKey(): Boolean = prefs.contains(PREF_KEY)

    fun save(apiKey: String) {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey())
        val encrypted = cipher.doFinal(apiKey.trim().toByteArray())
        prefs.edit().putString(PREF_KEY, "${encode(cipher.iv)}:${encode(encrypted)}").apply()
    }

    /** Null if there's no key or it can no longer be decrypted. */
    fun load(): String? {
        val stored = prefs.getString(PREF_KEY, null) ?: return null
        return runCatching {
            val (iv, encrypted) = stored.split(":").map { Base64.decode(it, Base64.NO_WRAP) }
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey(), GCMParameterSpec(TAG_BITS, iv))
            String(cipher.doFinal(encrypted))
        }.getOrNull()
    }

    fun remove() {
        prefs.edit().remove(PREF_KEY).apply()
    }

    private fun secretKey(): SecretKey {
        val keyStore = KeyStore.getInstance(PROVIDER).apply { load(null) }
        (keyStore.getKey(ALIAS, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build()
        )
        return generator.generateKey()
    }

    private fun encode(bytes: ByteArray): String = Base64.encodeToString(bytes, Base64.NO_WRAP)

    companion object {
        const val MAX_MONTHS = 600
        const val MIN_CANCEL_MILLIS = 500
        const val MAX_CANCEL_MILLIS = 5_000
        const val CANCEL_STEP_MILLIS = 500
        private const val DEFAULT_CANCEL_MILLIS = 2_000
        private const val PREF_CANCEL = "cancel_millis"
        private const val DEFAULT_MONTHS = 18
        private const val PREF_MONTHS = "active_months"
        private const val PREF_KEY = "gemini_api_key"
        private const val ALIAS = "ivy_voice_entry"
        private const val PROVIDER = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val TAG_BITS = 128
    }
}
