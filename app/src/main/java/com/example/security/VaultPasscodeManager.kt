package com.example.security

import android.content.Context
import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Hardware-encrypted fallback 6-digit Vault Passcode used ONLY when the device
 * has neither biometrics nor a system screen lock (PIN/pattern/password) configured.
 */
class VaultPasscodeManager(
    context: Context,
    private val cryptoManager: KeystoreCryptoManager
) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun hasPasscodeConfigured(): Boolean = prefs.contains(KEY_VERIFIER)

    fun setPasscode(pin: String) {
        require(pin.length == 6 && pin.all { it.isDigit() }) { "Passcode must be 6 digits" }
        val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
        val derived = deriveKey(pin.toCharArray(), salt)
        val payload = "${Base64.encodeToString(salt, Base64.NO_WRAP)}:${
            Base64.encodeToString(derived, Base64.NO_WRAP)
        }"
        val encrypted = cryptoManager.encrypt(payload, AAD_PASSCODE)
        prefs.edit().putString(KEY_VERIFIER, encrypted).apply()
    }

    fun verifyPasscode(pin: String): Boolean {
        val encrypted = prefs.getString(KEY_VERIFIER, null) ?: return false
        return try {
            val decrypted = cryptoManager.decrypt(encrypted, AAD_PASSCODE)
            val parts = decrypted.split(":")
            if (parts.size != 2) return false
            val salt = Base64.decode(parts[0], Base64.NO_WRAP)
            val expectedHash = Base64.decode(parts[1], Base64.NO_WRAP)
            val candidateHash = deriveKey(pin.toCharArray(), salt)
            MessageDigest.isEqual(expectedHash, candidateHash)
        } catch (_: Exception) {
            false
        }
    }

    private fun deriveKey(chars: CharArray, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(chars, salt, PBKDF2_ITERATIONS, HASH_BITS)
        return try {
            SecretKeyFactory.getInstance(PBKDF2_ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
            chars.fill('\u0000')
        }
    }

    companion object {
        private const val PREFS_NAME = "vaultcard_passcode_store"
        private const val KEY_VERIFIER = "enc_passcode_verifier"
        private const val AAD_PASSCODE = "vaultcard:v1:fallback_passcode"
        private const val PBKDF2_ALGORITHM = "PBKDF2WithHmacSHA256"
        private const val PBKDF2_ITERATIONS = 100_000
        private const val SALT_BYTES = 16
        private const val HASH_BITS = 256
    }
}
