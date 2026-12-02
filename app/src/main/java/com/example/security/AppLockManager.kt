package com.example.security

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.Build
import android.os.CancellationSignal
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

enum class UserRole(val label: String) {
    ADVISOR_ADMIN("Advisor Admin"),
    FIELD_REP("Field Rep")
}

sealed interface PinCheckResult {
    data object Success : PinCheckResult
    data class Invalid(val remainingAttempts: Int) : PinCheckResult
    data class LockedOut(val secondsRemaining: Long) : PinCheckResult
}

/**
 * Manages mandatory app launch authentication (PBKDF2 salted PIN + Android BiometricPrompt)
 * and role-based access control protecting Settings, Webhook Credentials, and Master Exports.
 */
class AppLockManager(private val vault: SecureKeystoreVault) {

    fun isPinConfigured(): Boolean =
        vault.contains(SecureKeystoreVault.KEY_PIN_HASH) &&
            vault.contains(SecureKeystoreVault.KEY_PIN_SALT)

    fun isBiometricEnabled(): Boolean =
        vault.getBoolean(SecureKeystoreVault.KEY_BIOMETRIC_ENABLED, true)

    fun setBiometricEnabled(enabled: Boolean) {
        vault.putBoolean(SecureKeystoreVault.KEY_BIOMETRIC_ENABLED, enabled)
    }

    fun getSavedRole(): UserRole {
        val raw = vault.getSecret(SecureKeystoreVault.KEY_DEFAULT_ROLE)
        return UserRole.entries.firstOrNull { it.name == raw } ?: UserRole.ADVISOR_ADMIN
    }

    fun setSavedRole(role: UserRole) {
        vault.putSecret(SecureKeystoreVault.KEY_DEFAULT_ROLE, role.name)
    }

    fun configurePin(pin: String): Result<Unit> {
        val trimmed = pin.trim()
        if (trimmed.length !in 4..8 || !trimmed.all { it.isDigit() }) {
            return Result.failure(IllegalArgumentException("PIN must be 4 to 8 digits."))
        }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = hashPin(trimmed, salt)
        vault.putSecret(SecureKeystoreVault.KEY_PIN_SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
        vault.putSecret(SecureKeystoreVault.KEY_PIN_HASH, Base64.encodeToString(hash, Base64.NO_WRAP))
        vault.putInt(SecureKeystoreVault.KEY_FAILED_PIN_COUNT, 0)
        vault.putLong(SecureKeystoreVault.KEY_LOCKOUT_UNTIL_MS, 0L)
        return Result.success(Unit)
    }

    fun verifyPin(pin: String): PinCheckResult {
        val now = System.currentTimeMillis()
        val lockoutUntil = vault.getLong(SecureKeystoreVault.KEY_LOCKOUT_UNTIL_MS, 0L)
        if (lockoutUntil > now) {
            val sec = ((lockoutUntil - now) / 1000L).coerceAtLeast(1L)
            return PinCheckResult.LockedOut(sec)
        }

        val saltB64 = vault.getSecret(SecureKeystoreVault.KEY_PIN_SALT)
        val hashB64 = vault.getSecret(SecureKeystoreVault.KEY_PIN_HASH)
        if (saltB64.isEmpty() || hashB64.isEmpty()) {
            return PinCheckResult.Invalid(MAX_ATTEMPTS)
        }

        val salt = Base64.decode(saltB64, Base64.NO_WRAP)
        val expected = Base64.decode(hashB64, Base64.NO_WRAP)
        val candidate = hashPin(pin.trim(), salt)

        return if (MessageDigest.isEqual(expected, candidate)) {
            vault.putInt(SecureKeystoreVault.KEY_FAILED_PIN_COUNT, 0)
            vault.putLong(SecureKeystoreVault.KEY_LOCKOUT_UNTIL_MS, 0L)
            PinCheckResult.Success
        } else {
            val failed = vault.getInt(SecureKeystoreVault.KEY_FAILED_PIN_COUNT, 0) + 1
            if (failed >= MAX_ATTEMPTS) {
                vault.putInt(SecureKeystoreVault.KEY_FAILED_PIN_COUNT, 0)
                vault.putLong(SecureKeystoreVault.KEY_LOCKOUT_UNTIL_MS, now + LOCKOUT_DURATION_MS)
                PinCheckResult.LockedOut(LOCKOUT_DURATION_MS / 1000L)
            } else {
                vault.putInt(SecureKeystoreVault.KEY_FAILED_PIN_COUNT, failed)
                PinCheckResult.Invalid(MAX_ATTEMPTS - failed)
            }
        }
    }

    fun canUseBiometric(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return false
        val bm = context.getSystemService(BiometricManager::class.java) ?: return false
        return bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG) ==
            BiometricManager.BIOMETRIC_SUCCESS
    }

    fun promptBiometric(
        context: Context,
        title: String,
        subtitle: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            onError("Biometric unlock requires Android 9+.")
            return
        }
        val executor = context.mainExecutor
        val cancelSignal = CancellationSignal()
        val prompt = BiometricPrompt.Builder(context)
            .setTitle(title)
            .setSubtitle(subtitle)
            .setNegativeButton("Use PIN", executor) { _, _ ->
                onError("Use PIN instead.")
            }
            .build()

        prompt.authenticate(
            cancelSignal,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                    onError(errString?.toString() ?: "Biometric authentication cancelled.")
                }

                override fun onAuthenticationFailed() {
                    onError("Biometric not recognized. Try again or enter PIN.")
                }
            }
        )
    }

    private fun hashPin(pin: String, salt: ByteArray): ByteArray {
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val spec = PBEKeySpec(pin.toCharArray(), salt, 65_536, 256)
        return factory.generateSecret(spec).encoded
    }

    companion object {
        private const val MAX_ATTEMPTS = 5
        private const val LOCKOUT_DURATION_MS = 30_000L
    }
}
