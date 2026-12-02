package com.example.security

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.example.domain.AuthPreference

/**
 * Wraps AndroidX BiometricPrompt supporting individual Fingerprint Lock, Face Lock,
 * Combined Biometric + Device PIN, Device PIN Only, and Vault 6-Digit PIN modes.
 */
class BiometricAuthManager(private val context: Context) {

    fun isSystemAuthAvailable(preference: AuthPreference = AuthPreference.BIOMETRIC_OR_PIN): Boolean {
        if (preference == AuthPreference.VAULT_PIN) return false
        val biometricManager = BiometricManager.from(context)
        val authenticators = allowedAuthenticators(preference)
        val result = biometricManager.canAuthenticate(authenticators)
        if (result == BiometricManager.BIOMETRIC_SUCCESS) return true

        if (preference != AuthPreference.FINGERPRINT && preference != AuthPreference.FACE_LOCK) {
            val keyguardManager = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
            return keyguardManager?.isDeviceSecure == true
        }
        return false
    }

    fun authenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        preference: AuthPreference = AuthPreference.BIOMETRIC_OR_PIN,
        onPromptLaunched: () -> Unit = {},
        onSuccess: (authMethod: String) -> Unit,
        onCancelledOrError: (errorMessage: String?) -> Unit,
        onFallbackPinRequired: () -> Unit
    ) {
        if (preference == AuthPreference.VAULT_PIN || !isSystemAuthAvailable(preference)) {
            onFallbackPinRequired()
            return
        }

        val executor = ContextCompat.getMainExecutor(activity)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                super.onAuthenticationSucceeded(result)
                val method = when (result.authenticationType) {
                    BiometricPrompt.AUTHENTICATION_RESULT_TYPE_BIOMETRIC -> when (preference) {
                        AuthPreference.FINGERPRINT -> "Fingerprint"
                        AuthPreference.FACE_LOCK -> "Face Lock"
                        else -> "Biometric"
                    }
                    BiometricPrompt.AUTHENTICATION_RESULT_TYPE_DEVICE_CREDENTIAL -> "Device PIN / Credential"
                    else -> when (preference) {
                        AuthPreference.FINGERPRINT -> "Fingerprint"
                        AuthPreference.FACE_LOCK -> "Face Lock"
                        AuthPreference.DEVICE_PIN_ONLY -> "Device PIN / Credential"
                        else -> "Biometric / Device Credential"
                    }
                }
                onSuccess(method)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                super.onAuthenticationError(errorCode, errString)
                val isUserCancel = errorCode == BiometricPrompt.ERROR_USER_CANCELED ||
                    errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                    errorCode == BiometricPrompt.ERROR_CANCELED
                if (errorCode == BiometricPrompt.ERROR_NO_BIOMETRICS ||
                    errorCode == BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL ||
                    errorCode == BiometricPrompt.ERROR_HW_NOT_PRESENT
                ) {
                    onFallbackPinRequired()
                } else {
                    onCancelledOrError(if (isUserCancel) null else errString.toString())
                }
            }

            override fun onAuthenticationFailed() {
                super.onAuthenticationFailed()
                // BiometricPrompt stays open for retries
            }
        }

        val authenticators = allowedAuthenticators(preference)
        val effectiveSubtitle = when (preference) {
            AuthPreference.FINGERPRINT -> "$subtitle · Use Fingerprint"
            AuthPreference.FACE_LOCK -> "$subtitle · Use Face Lock"
            else -> subtitle
        }

        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(effectiveSubtitle)
            .setAllowedAuthenticators(authenticators)
            .setConfirmationRequired(preference == AuthPreference.FACE_LOCK)

        // AndroidX BiometricPrompt requires negative button ONLY when DEVICE_CREDENTIAL is not set
        if ((authenticators and DEVICE_CREDENTIAL) == 0) {
            builder.setNegativeButtonText("Cancel")
        }

        onPromptLaunched()
        try {
            BiometricPrompt(activity, executor, callback).authenticate(builder.build())
        } catch (_: Exception) {
            onFallbackPinRequired()
        }
    }

    private fun allowedAuthenticators(preference: AuthPreference): Int {
        return when (preference) {
            // Fingerprint uses Class 3 strong biometric sensor
            AuthPreference.FINGERPRINT -> BIOMETRIC_STRONG
            // Face Lock uses BIOMETRIC_WEAK so both Class 3 3D Face and Class 2 Face Unlock work smoothly
            AuthPreference.FACE_LOCK -> BIOMETRIC_WEAK
            AuthPreference.DEVICE_PIN_ONLY -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    DEVICE_CREDENTIAL
                } else {
                    BIOMETRIC_WEAK or DEVICE_CREDENTIAL
                }
            }
            AuthPreference.BIOMETRIC_OR_PIN, AuthPreference.VAULT_PIN -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    BIOMETRIC_STRONG or DEVICE_CREDENTIAL
                } else {
                    BIOMETRIC_WEAK or DEVICE_CREDENTIAL
                }
            }
        }
    }
}
