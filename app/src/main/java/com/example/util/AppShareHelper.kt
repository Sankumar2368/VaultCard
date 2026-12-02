package com.example.util

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.BuildConfig
import java.io.File

/**
 * Shares the installed read-only VaultCard APK offline via Bluetooth or WhatsApp
 * using Android's FileProvider (zero extra permissions required, zero user data exposed).
 */
object AppShareHelper {

    private const val WHATSAPP_PACKAGE = "com.whatsapp"
    private const val WHATSAPP_BUSINESS_PACKAGE = "com.whatsapp.w4b"
    private const val BLUETOOTH_PACKAGE = "com.android.bluetooth"
    private const val APK_MIME_TYPE = "application/vnd.android.package-archive"

    fun shareViaBluetooth(context: Context): String {
        val apkUri = prepareShareableApkUri(context)
            ?: return "Unable to prepare app package for sharing."

        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = APK_MIME_TYPE
            putExtra(Intent.EXTRA_STREAM, apkUri)
            putExtra(Intent.EXTRA_SUBJECT, "VaultCard v${BuildConfig.VERSION_NAME} (Offline Card Vault)")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            setPackage(BLUETOOTH_PACKAGE)
        }

        return try {
            context.startActivity(sendIntent)
            "Opening Bluetooth share…"
        } catch (_: Exception) {
            // Fall back to system share sheet (lets user pick Bluetooth on OEMs with custom BT package)
            val fallbackIntent = Intent(Intent.ACTION_SEND).apply {
                type = APK_MIME_TYPE
                putExtra(Intent.EXTRA_STREAM, apkUri)
                putExtra(Intent.EXTRA_SUBJECT, "VaultCard v${BuildConfig.VERSION_NAME}")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            try {
                context.startActivity(Intent.createChooser(fallbackIntent, "Share VaultCard via Bluetooth"))
                "Choose Bluetooth to share VaultCard"
            } catch (_: Exception) {
                "Bluetooth sharing is not available on this device."
            }
        }
    }

    fun shareViaWhatsApp(context: Context): String {
        val apkUri = prepareShareableApkUri(context)
        val shareCaption = "Try VaultCard v${BuildConfig.VERSION_NAME} — a 100% offline, hardware-encrypted credit & debit card vault with biometric lock and offline card scanner."

        val targetPackage = when {
            isPackageInstalled(context, WHATSAPP_PACKAGE) -> WHATSAPP_PACKAGE
            isPackageInstalled(context, WHATSAPP_BUSINESS_PACKAGE) -> WHATSAPP_BUSINESS_PACKAGE
            else -> null
        }

        val intent = Intent(Intent.ACTION_SEND).apply {
            if (apkUri != null) {
                type = APK_MIME_TYPE
                putExtra(Intent.EXTRA_STREAM, apkUri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            } else {
                type = "text/plain"
            }
            putExtra(Intent.EXTRA_TEXT, shareCaption)
            if (targetPackage != null) {
                setPackage(targetPackage)
            }
        }

        return try {
            if (targetPackage != null) {
                context.startActivity(intent)
                "Opening WhatsApp to share VaultCard…"
            } else {
                context.startActivity(Intent.createChooser(intent, "Share VaultCard"))
                "WhatsApp not found — opened Share Sheet"
            }
        } catch (_: Exception) {
            val chooser = Intent(Intent.ACTION_SEND).apply {
                type = if (apkUri != null) APK_MIME_TYPE else "text/plain"
                if (apkUri != null) {
                    putExtra(Intent.EXTRA_STREAM, apkUri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                putExtra(Intent.EXTRA_TEXT, shareCaption)
            }
            try {
                context.startActivity(Intent.createChooser(chooser, "Share VaultCard"))
                "Opened Share Sheet"
            } catch (_: Exception) {
                "Unable to launch share sheet on this device."
            }
        }
    }

    private fun prepareShareableApkUri(context: Context) = try {
        val sourceApkPath = context.applicationInfo.publicSourceDir ?: context.applicationInfo.sourceDir
        val sourceFile = File(sourceApkPath)
        if (!sourceFile.exists() || !sourceFile.canRead()) {
            null
        } else {
            val exportDir = File(context.cacheDir, "shared_apk").apply { mkdirs() }
            val exportFile = File(exportDir, "VaultCard-v${BuildConfig.VERSION_NAME}.apk")
            // Copy read-only base APK only if missing or size changed
            if (!exportFile.exists() || exportFile.length() != sourceFile.length()) {
                sourceFile.inputStream().use { input ->
                    exportFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
            }
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                exportFile
            )
        }
    } catch (_: Exception) {
        null
    }

    private fun isPackageInstalled(context: Context, packageName: String): Boolean {
        return try {
            context.packageManager.getPackageInfo(packageName, 0)
            true
        } catch (_: Exception) {
            false
        }
    }
}
