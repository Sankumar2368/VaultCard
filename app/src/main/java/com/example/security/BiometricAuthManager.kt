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

/**
 * Wraps AndroidX BiometricPrompt using BIOMETRIC_STRONG or DEVICE_CREDENTIAL
 * (fingerprint, 3D face unlock, and device PIN/pattern/password fallback).
 */
class BiometricAuthManager(private val context: Context) {

    fun isSystemAuthAvailable(): Boolean {
        val biometricManager = BiometricManager.from(context)
        val authenticators = allowedAuthenticators()
        val result = biometricManager.canAuthenticate(authenticators)
        if (result == BiometricManager.BIOMETRIC_SUCCESS) return true

        // On some older Android devices, check KeyguardManager directly for device credential
        val keyguardManager = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        return keyguardManager?.isDeviceSecure == true
    }

    fun authenticate(
        activity: FragmentActivity,
        title: String,
        subtitle: String,
        onPromptLaunched: () -> Unit = {},
        onSuccess: (authMethod: String) -> Unit,
        onCancelledOrError: (errorMessage: String?) -> Unit,
        onFallbackPinRequired: () -> Unit
    ) {
        if (!isSystemAuthAvailable()) {
            onFallbackPinRequired()
            return
        }

        val executor = ContextCompat.getMainExecutor(activity)
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                super.onAuthenticationSucceeded(result)
                val method = when (result.authenticationType) {
                    BiometricPrompt.AUTHENTICATION_RESULT_TYPE_BIOMETRIC -> "Biometric"
                    BiometricPrompt.AUTHENTICATION_RESULT_TYPE_DEVICE_CREDENTIAL -> "Device Credential"
                    else -> "Biometric / Device Credential"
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
                // BiometricPrompt stays open and allows retry automatically
            }
        }

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)
            .setAllowedAuthenticators(allowedAuthenticators())
            .setConfirmationRequired(false)
            .build()

        onPromptLaunched()
        try {
            BiometricPrompt(activity, executor, callback).authenticate(promptInfo)
        } catch (_: Exception) {
            onFallbackPinRequired()
        }
    }

    private fun allowedAuthenticators(): Int {
        // Android 11+ (API 30) supports BIOMETRIC_STRONG | DEVICE_CREDENTIAL directly.
        // API 24-29 requires BIOMETRIC_WEAK | DEVICE_CREDENTIAL in androidx.biometric:1.1.0.
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            BIOMETRIC_STRONG or DEVICE_CREDENTIAL
        } else {
            BIOMETRIC_WEAK or DEVICE_CREDENTIAL
        }
    }
}
