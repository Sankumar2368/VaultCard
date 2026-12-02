package com.example.domain

enum class CardNetwork(val displayName: String, val expectedCvvLength: Int) {
    VISA("Visa", 3),
    MASTERCARD("Mastercard", 3),
    RUPAY("RuPay", 3),
    AMEX("Amex", 4),
    OTHER("Card", 3);

    companion object {
        fun fromStored(value: String): CardNetwork =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: OTHER

        fun detectFromNumber(rawNumber: String): CardNetwork {
            val digits = LuhnValidator.digitsOnly(rawNumber)
            if (digits.isEmpty()) return OTHER
            if (digits.startsWith("34") || digits.startsWith("37")) return AMEX
            if (digits.startsWith("4")) return VISA

            // RuPay BIN ranges (60, 6521, 6522, 81, 82, 508, 353, 356)
            val prefix2 = digits.take(2).toIntOrNull() ?: -1
            val prefix3 = digits.take(3).toIntOrNull() ?: -1
            val prefix4 = digits.take(4).toIntOrNull() ?: -1
            if (prefix2 == 60 || prefix2 == 81 || prefix2 == 82 ||
                prefix3 == 508 || prefix3 == 353 || prefix3 == 356 ||
                prefix4 == 6521 || prefix4 == 6522 || digits.startsWith("65")
            ) {
                return RUPAY
            }

            // Mastercard BIN ranges (51-55 and 2221-2720)
            if (prefix2 in 51..55 || prefix4 in 2221..2720) {
                return MASTERCARD
            }
            return OTHER
        }
    }
}

enum class CardType(val displayName: String) {
    CREDIT("Credit"),
    DEBIT("Debit");

    companion object {
        fun fromStored(value: String): CardType =
            entries.firstOrNull { it.name.equals(value, ignoreCase = true) } ?: CREDIT
    }
}

enum class CardGradientStyle(
    val id: String,
    val label: String,
    val startColor: Long,
    val midColor: Long,
    val endColor: Long,
    val shimmerColor: Long
) {
    OBSIDIAN_CARBON(
        id = "obsidian_carbon",
        label = "Obsidian",
        startColor = 0xFF141923,
        midColor = 0xFF1F2736,
        endColor = 0xFF0D1118,
        shimmerColor = 0xFFD4AF37
    ),
    MIDNIGHT_SAPPHIRE(
        id = "midnight_sapphire",
        label = "Sapphire",
        startColor = 0xFF0B1F44,
        midColor = 0xFF153B7A,
        endColor = 0xFF08142E,
        shimmerColor = 0xFF60A5FA
    ),
    EMERALD_RESERVE(
        id = "emerald_reserve",
        label = "Emerald",
        startColor = 0xFF062C27,
        midColor = 0xFF0E5A4F,
        endColor = 0xFF041C19,
        shimmerColor = 0xFF34D399
    ),
    CHAMPAGNE_BRONZE(
        id = "champagne_bronze",
        label = "Champagne",
        startColor = 0xFF3D2E14,
        midColor = 0xFF6B5022,
        endColor = 0xFF231A0A,
        shimmerColor = 0xFFF2D27A
    ),
    CRIMSON_VELVET(
        id = "crimson_velvet",
        label = "Crimson",
        startColor = 0xFF43111B,
        midColor = 0xFF7A1D31,
        endColor = 0xFF24080E,
        shimmerColor = 0xFFFDA4AF
    ),
    TITANIUM_SLATE(
        id = "titanium_slate",
        label = "Titanium",
        startColor = 0xFF28313E,
        midColor = 0xFF475569,
        endColor = 0xFF1E242E,
        shimmerColor = 0xFFCBD5E1
    ),
    AMETHYST_LUXE(
        id = "amethyst_luxe",
        label = "Amethyst",
        startColor = 0xFF271447,
        midColor = 0xFF4C2480,
        endColor = 0xFF150A28,
        shimmerColor = 0xFFC4B5FD
    ),
    OCEAN_ABYSS(
        id = "ocean_abyss",
        label = "Ocean",
        startColor = 0xFF0A2E3D,
        midColor = 0xFF115E78,
        endColor = 0xFF061B24,
        shimmerColor = 0xFF67E8F9
    );

    companion object {
        fun fromId(id: String): CardGradientStyle =
            entries.firstOrNull { it.id == id } ?: OBSIDIAN_CARBON
    }
}

data class PaymentCard(
    val id: Long = 0L,
    val nickname: String,
    val bankName: String,
    val cardholderName: String,
    val cardNumber: String,
    val expiryMonth: String,
    val expiryYear: String,
    val cvv: String,
    val cardType: CardType,
    val network: CardNetwork,
    val gradientId: String,
    val notes: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
) {
    val digits: String get() = LuhnValidator.digitsOnly(cardNumber)
    val last4: String get() = if (digits.length >= 4) digits.takeLast(4) else digits.padStart(4, '•')
    val maskedNumber: String get() = LuhnValidator.formatMasked(digits, network)
    val formattedFullNumber: String get() = LuhnValidator.formatFull(digits, network)
    val formattedExpiry: String
        get() = if (expiryMonth.isNotBlank() && expiryYear.isNotBlank()) {
            "${expiryMonth.padStart(2, '0')}/${expiryYear.takeLast(2).padStart(2, '0')}"
        } else {
            "••/••"
        }
    val displayTitle: String
        get() = nickname.ifBlank { bankName.ifBlank { "${network.displayName} ${cardType.displayName}" } }
    val auditLabel: String
        get() = "$displayTitle •••• $last4"
    val gradientStyle: CardGradientStyle
        get() = CardGradientStyle.fromId(gradientId)
}

enum class AuditActionType(val displayLabel: String) {
    CARD_ADDED("Card Added"),
    DETAILS_VIEWED("Details Viewed"),
    NUMBER_COPIED("Card Number Copied"),
    CVV_COPIED("CVV Copied"),
    CARD_EDITED("Card Edited"),
    CARD_DELETED("Card Deleted");

    companion object {
        fun fromStored(value: String): AuditActionType =
            entries.firstOrNull { it.name == value } ?: DETAILS_VIEWED
    }
}

data class AuditLogEntry(
    val id: Long = 0L,
    val cardLabel: String,
    val actionType: AuditActionType,
    val authMethod: String,
    val timestampMillis: Long
)

data class ScannedCardDraft(
    val bankName: String = "",
    val cardholderName: String = "",
    val cardNumber: String = "",
    val expiryMonth: String = "",
    val expiryYear: String = "",
    val cvv: String = "",
    val cardType: CardType = CardType.CREDIT,
    val network: CardNetwork = CardNetwork.OTHER,
    val luhnValid: Boolean = false
)

enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    DARK("Dark"),
    LIGHT("Light");

    companion object {
        fun fromStored(value: String?): ThemeMode =
            entries.firstOrNull { it.name == value } ?: DARK
    }
}

enum class AuthPreference(
    val title: String,
    val subtitle: String
) {
    FINGERPRINT(
        title = "Fingerprint Lock",
        subtitle = "Authenticate specifically using your device Fingerprint sensor"
    ),
    FACE_LOCK(
        title = "Face Lock",
        subtitle = "Authenticate using your device Face Unlock sensor"
    ),
    BIOMETRIC_OR_PIN(
        title = "Fingerprint / Face + PIN",
        subtitle = "Auto biometric unlock with device PIN/pattern fallback"
    ),
    DEVICE_PIN_ONLY(
        title = "Device PIN / Pattern / Password",
        subtitle = "Skip biometrics and unlock with device screen lock"
    ),
    VAULT_PIN(
        title = "Vault 6-Digit PIN",
        subtitle = "App-only hardware-encrypted 6-digit passcode"
    );

    companion object {
        fun fromStored(value: String?): AuthPreference =
            entries.firstOrNull { it.name == value } ?: BIOMETRIC_OR_PIN
    }
}


