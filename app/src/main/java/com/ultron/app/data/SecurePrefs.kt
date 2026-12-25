package com.ultron.app.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey

/**
 * Encrypted key/value storage for secrets.
 *
 * Values are encrypted with AES-256-GCM and file names are encrypted with AES-256-SIV.
 * The master key lives in the Android Keystore and never leaves the device.
 * API keys are stored here. They are never written to logs or plain SharedPreferences.
 */
class SecurePrefs(context: Context) {

    private val appContext = context.applicationContext

    // Created on first use because Keystore access does disk I/O.
    private val prefs: SharedPreferences by lazy { createPrefs() }

    private fun createPrefs(): SharedPreferences {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            appContext,
            PREFS_FILE,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    }

    /** Saves a secret. An empty or blank value removes the stored secret. */
    fun putSecret(name: String, value: String) {
        val trimmed = value.trim()
        if (trimmed.isEmpty()) {
            removeSecret(name)
            return
        }
        prefs.edit().putString(name, trimmed).apply()
    }

    /** Returns the secret, or an empty string when it is missing or cannot be decrypted. */
    fun getSecret(name: String): String {
        return runCatching { prefs.getString(name, null) }.getOrNull().orEmpty()
    }

    fun hasSecret(name: String): Boolean = getSecret(name).isNotBlank()

    fun removeSecret(name: String) {
        runCatching { prefs.edit().remove(name).apply() }
    }

    companion object {
        private const val PREFS_FILE = "ultron_secure_prefs"
    }
}
