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
 * Wraps AndroidX BiometricPrompt using BIOMETRIC_STRONG / DEVICE_CREDENTIAL
 * and honors the user's selected AuthPreference (Fingerprint/Face, Device PIN, or Vault PIN).
 */
class BiometricAuthManager(private val context: Context) {

    fun isSystemAuthAvailable(preference: AuthPreference = AuthPreference.BIOMETRIC_OR_PIN): Boolean {
        if (preference == AuthPreference.VAULT_PIN) return false
        val biometricManager = BiometricManager.from(context)
        val authenticators = allowedAuthenticators(preference)
        val result = biometricManager.canAuthenticate(authenticators)
        if (result == BiometricManager.BIOMETRIC_SUCCESS) return true

        if (preference != AuthPreference.BIOMETRIC_ONLY) {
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
                    BiometricPrompt.AUTHENTICATION_RESULT_TYPE_BIOMETRIC -> "Biometric (Fingerprint / Face)"
                    BiometricPrompt.AUTHENTICATION_RESULT_TYPE_DEVICE_CREDENTIAL -> "Device PIN / Credential"
                    else -> when (preference) {
                        AuthPreference.DEVICE_PIN_ONLY -> "Device PIN / Credential"
                        AuthPreference.BIOMETRIC_ONLY -> "Biometric (Fingerprint / Face)"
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
                // BiometricPrompt remains active for retries
            }
        }

        val authenticators = allowedAuthenticators(preference)
        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(authenticators)
            .setConfirmationRequired(false)

        // AndroidX BiometricPrompt requires negative button ONLY when DEVICE_CREDENTIAL is NOT included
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
            AuthPreference.BIOMETRIC_ONLY -> BIOMETRIC_STRONG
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
