package com.example.security

import android.content.Context
import android.content.SharedPreferences

/**
 * Encrypted secret storage backed by Android Keystore AES-256-GCM.
 * Isolates all sensitive runtime configuration (Apps Script URL, Bearer Secret Token,
 * Google Sheet Sync URL, PIN hashes, and session state) away from plaintext files or APK code.
 */
class SecureKeystoreVault(context: Context) {
    private val prefs: SharedPreferences = context.applicationContext
        .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun putSecret(key: String, value: String) {
        val clean = value.trim()
        if (clean.isEmpty()) {
            prefs.edit().remove(key).apply()
        } else {
            val encrypted = KeystoreCryptoManager.encryptLocal(clean)
            prefs.edit().putString(key, encrypted).apply()
        }
    }

    fun getSecret(key: String): String {
        val stored = prefs.getString(key, null) ?: return ""
        return KeystoreCryptoManager.decryptLocal(stored)
    }

    fun putInt(key: String, value: Int) {
        prefs.edit().putInt(key, value).apply()
    }

    fun getInt(key: String, default: Int = 0): Int = prefs.getInt(key, default)

    fun putLong(key: String, value: Long) {
        prefs.edit().putLong(key, value).apply()
    }

    fun getLong(key: String, default: Long = 0L): Long = prefs.getLong(key, default)

    fun putBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }

    fun getBoolean(key: String, default: Boolean = false): Boolean = prefs.getBoolean(key, default)

    fun contains(key: String): Boolean = prefs.contains(key)

    fun clearKey(key: String) {
        prefs.edit().remove(key).apply()
    }

    companion object {
        private const val PREFS_NAME = "riskpulse_keystore_vault"

        const val KEY_APPS_SCRIPT_URL = "apps_script_url"
        const val KEY_BRIDGE_BEARER_TOKEN = "bridge_bearer_token"
        const val KEY_GOOGLE_SHEET_URL = "google_sheet_url"
        const val KEY_PIN_HASH = "pin_hash"
        const val KEY_PIN_SALT = "pin_salt"
        const val KEY_BIOMETRIC_ENABLED = "biometric_enabled"
        const val KEY_FAILED_PIN_COUNT = "failed_pin_count"
        const val KEY_LOCKOUT_UNTIL_MS = "lockout_until_ms"
        const val KEY_DEFAULT_ROLE = "default_role"
    }
}
