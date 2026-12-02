package com.example.security

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Copies sensitive card fields with Android 13+ EXTRA_IS_SENSITIVE masking
 * and automatically clears the system clipboard after 30 seconds.
 */
class SecureClipboardManager(
    context: Context,
    private val scope: CoroutineScope
) {
    private val clipboardManager =
        context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager

    private val _remainingSeconds = MutableStateFlow<Int?>(null)
    val remainingSeconds: StateFlow<Int?> = _remainingSeconds.asStateFlow()

    private val _copiedFieldLabel = MutableStateFlow<String?>(null)
    val copiedFieldLabel: StateFlow<String?> = _copiedFieldLabel.asStateFlow()

    private var countdownJob: Job? = null
    private var lastCopiedValue: String? = null

    fun copySensitive(label: String, value: String, autoClearSeconds: Int = DEFAULT_CLEAR_SECONDS) {
        val clip = ClipData.newPlainText(label, value).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                description.extras = PersistableBundle().apply {
                    putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                }
            }
        }
        clipboardManager.setPrimaryClip(clip)
        lastCopiedValue = value
        _copiedFieldLabel.value = label

        countdownJob?.cancel()
        countdownJob = scope.launch {
            for (sec in autoClearSeconds downTo 1) {
                _remainingSeconds.value = sec
                delay(1_000L)
            }
            clearClipboardNow()
        }
    }

    fun clearClipboardNow() {
        countdownJob?.cancel()
        countdownJob = null
        val previousValue = lastCopiedValue
        lastCopiedValue = null
        _remainingSeconds.value = null
        _copiedFieldLabel.value = null

        try {
            val currentText = clipboardManager.primaryClip
                ?.takeIf { it.itemCount > 0 }
                ?.getItemAt(0)
                ?.text
                ?.toString()

            // Wipe if it still contains our copied secret (or unconditionally if null/unknown)
            if (previousValue == null || currentText == previousValue || currentText.isNullOrEmpty()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    clipboardManager.clearPrimaryClip()
                } else {
                    clipboardManager.setPrimaryClip(ClipData.newPlainText("", ""))
                }
            }
        } catch (_: Exception) {
            // Ignore platform clipboard access exceptions when in background
        }
    }

    companion object {
        const val DEFAULT_CLEAR_SECONDS = 30
    }
}
