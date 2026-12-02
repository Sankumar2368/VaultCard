package com.example.security

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.security.keystore.StrongBoxUnavailableException
import android.util.Base64
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware-backed AES-256-GCM encryption manager powered by Android Keystore.
 * Raw key material never leaves the device's secure hardware/TEE.
 * Every encryption operation generates a fresh random 12-byte GCM IV.
 */
class KeystoreCryptoManager(
    private val keyAlias: String = DEFAULT_KEY_ALIAS
) {
    private val keyStore: KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply {
        load(null)
    }

    @Synchronized
    private fun getOrCreateSecretKey(): SecretKey {
        val existingEntry = keyStore.getEntry(keyAlias, null) as? KeyStore.SecretKeyEntry
        if (existingEntry != null) {
            return existingEntry.secretKey
        }
        return generateKey(useStrongBox = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
    }

    private fun generateKey(useStrongBox: Boolean): SecretKey {
        val keyGenerator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_AES,
            ANDROID_KEYSTORE
        )
        val specBuilder = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(AES_KEY_SIZE_BITS)
            .setRandomizedEncryptionRequired(true)

        if (useStrongBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            specBuilder.setIsStrongBoxBacked(true)
        }

        return try {
            keyGenerator.init(specBuilder.build())
            keyGenerator.generateKey()
        } catch (e: Exception) {
            if (useStrongBox && Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                (e is StrongBoxUnavailableException || e.cause is StrongBoxUnavailableException)
            ) {
                // Gracefully fall back to TEE-backed Android Keystore when StrongBox chip is absent
                generateKey(useStrongBox = false)
            } else {
                throw e
            }
        }
    }

    /**
     * Encrypts [plaintext] using AES-256-GCM with optional [associatedData] for domain separation.
     * Output format: Base64( [1 byte ivLen] || [iv] || [ciphertext + 128-bit GCM auth tag] )
     */
    fun encrypt(plaintext: String, associatedData: String? = null): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateSecretKey())
        if (!associatedData.isNullOrEmpty()) {
            cipher.updateAAD(associatedData.toByteArray(StandardCharsets.UTF_8))
        }
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext.toByteArray(StandardCharsets.UTF_8))

        val combined = ByteArray(1 + iv.size + ciphertext.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(ciphertext, 0, combined, 1 + iv.size, ciphertext.size)
        return Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    /**
     * Decrypts a payload previously produced by [encrypt] and verifies its 128-bit GCM auth tag.
     */
    fun decrypt(encoded: String, associatedData: String? = null): String {
        if (encoded.isEmpty()) return ""
        val combined = Base64.decode(encoded, Base64.NO_WRAP)
        require(combined.size > 1 + GCM_IV_MIN_LENGTH) { "Corrupted ciphertext payload" }

        val ivLength = combined[0].toInt() and 0xFF
        require(ivLength in GCM_IV_MIN_LENGTH..32 && combined.size > 1 + ivLength) {
            "Invalid IV length in encrypted payload"
        }

        val iv = combined.copyOfRange(1, 1 + ivLength)
        val ciphertext = combined.copyOfRange(1 + ivLength, combined.size)

        val cipher = Cipher.getInstance(TRANSFORMATION)
        val gcmSpec = GCMParameterSpec(GCM_TAG_LENGTH_BITS, iv)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateSecretKey(), gcmSpec)
        if (!associatedData.isNullOrEmpty()) {
            cipher.updateAAD(associatedData.toByteArray(StandardCharsets.UTF_8))
        }
        val plaintextBytes = cipher.doFinal(ciphertext)
        return String(plaintextBytes, StandardCharsets.UTF_8)
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val DEFAULT_KEY_ALIAS = "vaultcard_aes256_gcm_master_key"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val AES_KEY_SIZE_BITS = 256
        private const val GCM_TAG_LENGTH_BITS = 128
        private const val GCM_IV_MIN_LENGTH = 12
    }
}
