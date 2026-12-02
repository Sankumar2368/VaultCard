package com.example.domain

/**
 * Validates and formats credit/debit card numbers using the ISO/IEC 7812 Luhn algorithm.
 */
object LuhnValidator {

    fun digitsOnly(input: String): String = input.filter { it.isDigit() }

    /**
     * Returns true if [rawNumber] contains 13 to 19 digits and passes the Luhn mod-10 checksum.
     */
    fun isValid(rawNumber: String): Boolean {
        val digits = digitsOnly(rawNumber)
        if (digits.length !in 13..19) return false
        if (digits.all { it == '0' }) return false

        var sum = 0
        var shouldDouble = false
        for (i in digits.length - 1 downTo 0) {
            var digit = digits[i] - '0'
            if (shouldDouble) {
                digit *= 2
                if (digit > 9) digit -= 9
            }
            sum += digit
            shouldDouble = !shouldDouble
        }
        return sum % 10 == 0
    }

    /**
     * Formats full card number digits for display (4-6-5 for Amex, 4-4-4-4 for other networks).
     */
    fun formatFull(rawNumber: String, network: CardNetwork): String {
        val digits = digitsOnly(rawNumber)
        if (digits.isEmpty()) return ""
        return if (network == CardNetwork.AMEX && digits.length <= 15) {
            buildString {
                digits.forEachIndexed { index, ch ->
                    if (index == 4 || index == 10) append(' ')
                    append(ch)
                }
            }
        } else {
            digits.chunked(4).joinToString(" ")
        }
    }

    /**
     * Masks all digits except the last 4, preserving realistic card spacing.
     */
    fun formatMasked(rawNumber: String, network: CardNetwork): String {
        val digits = digitsOnly(rawNumber)
        val last4 = if (digits.length >= 4) digits.takeLast(4) else digits.padStart(4, '•')
        return if (network == CardNetwork.AMEX) {
            "•••• •••••• •$last4"
        } else {
            "•••• •••• •••• $last4"
        }
    }
}
