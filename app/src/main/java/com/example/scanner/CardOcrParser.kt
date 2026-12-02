package com.example.scanner

import com.example.domain.CardNetwork
import com.example.domain.CardType
import com.example.domain.LuhnValidator
import com.example.domain.ScannedCardDraft

/**
 * Pure on-device heuristic parser that extracts card metadata from ML Kit OCR text lines
 * across two passes (Front and Back) and validates card numbers via the Luhn algorithm.
 */
object CardOcrParser {

    private val knownBankKeywords = listOf(
        "HDFC", "ICICI", "SBI", "STATE BANK", "AXIS", "KOTAK", "INDUSIND", "YES BANK",
        "IDFC", "FEDERAL BANK", "RBL", "CANARA", "BANK OF BARODA", "PNB", "UNION BANK",
        "CHASE", "CITI", "CITIBANK", "WELLS FARGO", "BANK OF AMERICA", "CAPITAL ONE",
        "AMERICAN EXPRESS", "AMEX", "DISCOVER", "HSBC", "BARCLAYS", "STANDARD CHARTERED",
        "SANTANDER", "LLOYDS", "NATWEST", "MONZO", "REVOLUT", "DBS", "UOB", "OCBC",
        "RBC", "SCOTIABANK", "TD BANK", "ANZ", "WESTPAC", "COMMONWEALTH", "NAB", "ING", "BBVA"
    )

    private val nonNameWords = setOf(
        "VISA", "MASTERCARD", "MASTER", "RUPAY", "AMEX", "AMERICAN", "EXPRESS", "DISCOVER",
        "DEBIT", "CREDIT", "CARD", "PLATINUM", "SIGNATURE", "INFINITE", "WORLD", "ELITE",
        "REWARDS", "MILLENNIA", "REGALIA", "INFINIA", "TITANIUM", "CLASSIC", "GOLD", "SILVER",
        "SELECT", "BUSINESS", "CORPORATE", "PREPAID", "INTERNATIONAL", "DOMESTIC", "GLOBAL",
        "VALID", "THRU", "FROM", "GOOD", "UNTIL", "EXPIRES", "EXPIRY", "MONTH", "YEAR",
        "MEMBER", "SINCE", "ELECTRONIC", "USE", "ONLY", "AUTHORIZED", "BANK", "CONTACTLESS",
        "PRIORITY", "PRIVILEGE", "PREMIER", "WEALTH", "PRIVATE", "PRIME", "BLACK", "METAL",
        "SAPPHIRE", "RESERVE", "PREFERRED", "FREEDOM", "UNLIMITED", "VENTURE", "QUICKSILVER",
        "CASHBACK", "TRAVEL", "MILES", "POINTS", "PLUS", "PRO", "MAX", "ONE", "FIRST", "NFC",
        "CHIP", "PIN", "SECURITY", "CODE", "CVV", "CVC", "CID", "CSC", "CUSTOMER", "SERVICE",
        "HELPLINE", "TOLL", "FREE", "CALL", "INDIA", "USA", "UK", "LIMITED", "LTD", "INC"
    )

    private val expiryRegex = Regex("""(?<!\d)(0[1-9]|1[0-2])\s*[/\-]\s*(\d{2}|\d{4})(?!\d)""")
    private val cvvLabeledRegex = Regex(
        """(?i)(?:CVV2?|CVC2?|CID|CSC|SECURITY\s*CODE|VERIFICATION)\s*[:#\-]?\s*([0-9OoIlSBZG]{3,4})"""
    )

    fun mergeFrontText(current: ScannedCardDraft, rawLines: List<String>): ScannedCardDraft {
        val lines = rawLines.map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return current

        var updated = current

        // 1. Detect Credit vs Debit
        val joinedUpper = lines.joinToString(" ").uppercase()
        if (joinedUpper.contains("DEBIT")) {
            updated = updated.copy(cardType = CardType.DEBIT)
        } else if (joinedUpper.contains("CREDIT")) {
            updated = updated.copy(cardType = CardType.CREDIT)
        }

        // 2. Extract Bank Name (prefer known banks, else upper-area clean line)
        if (updated.bankName.isBlank()) {
            extractBankName(lines)?.let { bank ->
                updated = updated.copy(bankName = bank)
            }
        }

        // 3. Extract Luhn-valid Card Number (if printed on front)
        if (!updated.luhnValid) {
            extractValidCardNumber(lines)?.let { validPan ->
                val detectedNetwork = CardNetwork.detectFromNumber(validPan)
                updated = updated.copy(
                    cardNumber = validPan,
                    network = if (detectedNetwork != CardNetwork.OTHER) detectedNetwork else updated.network,
                    luhnValid = true
                )
            }
        }

        // 4. Detect network from explicit brand text if still OTHER
        if (updated.network == CardNetwork.OTHER) {
            detectNetworkFromText(joinedUpper)?.let { net ->
                updated = updated.copy(network = net)
            }
        }

        // 5. Extract Expiry Date (if printed on front)
        if (updated.expiryMonth.isBlank() || updated.expiryYear.isBlank()) {
            extractExpiry(lines)?.let { (mm, yy) ->
                updated = updated.copy(expiryMonth = mm, expiryYear = yy)
            }
        }

        // 6. Extract Cardholder Name
        if (updated.cardholderName.isBlank()) {
            extractCardholderName(lines, updated.bankName)?.let { holder ->
                updated = updated.copy(cardholderName = holder)
            }
        }

        return updated
    }

    fun mergeBackText(current: ScannedCardDraft, rawLines: List<String>): ScannedCardDraft {
        val lines = rawLines.map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return current

        var updated = current
        val joinedUpper = lines.joinToString(" ").uppercase()

        // 1. Extract Card Number if printed on back (common on modern flat/vertical cards)
        if (!updated.luhnValid) {
            extractValidCardNumber(lines)?.let { validPan ->
                val detectedNetwork = CardNetwork.detectFromNumber(validPan)
                updated = updated.copy(
                    cardNumber = validPan,
                    network = if (detectedNetwork != CardNetwork.OTHER) detectedNetwork else updated.network,
                    luhnValid = true
                )
            }
        }

        // 2. Network hint if still unknown
        if (updated.network == CardNetwork.OTHER) {
            detectNetworkFromText(joinedUpper)?.let { net ->
                updated = updated.copy(network = net)
            }
        }

        // 3. Extract Expiry if printed on back
        if (updated.expiryMonth.isBlank() || updated.expiryYear.isBlank()) {
            extractExpiry(lines)?.let { (mm, yy) ->
                updated = updated.copy(expiryMonth = mm, expiryYear = yy)
            }
        }

        // 4. Extract CVV (3 digits for Visa/MC/RuPay, 4 digits for Amex)
        val expectedLen = updated.network.expectedCvvLength
        if (updated.cvv.length != expectedLen) {
            extractCvv(lines, updated.cardNumber, updated.network)?.let { cvv ->
                updated = updated.copy(cvv = cvv)
            }
        }

        return updated
    }

    internal fun extractValidCardNumber(lines: List<String>): String? {
        val candidates = mutableListOf<String>()

        // Pass A: Single lines (handles "4532 8910 3421 1234" or "4532891034211234")
        for (line in lines) {
            val cleaned = fixOcrDigits(line)
            val onlyDigits = cleaned.filter { it.isDigit() }
            if (onlyDigits.length in 15..19) {
                candidates.add(onlyDigits)
            }
            // Extract contiguous digit/space groups of length 15-19
            Regex("""(?:\d[\s\-]?){15,19}""").findAll(cleaned).forEach { m ->
                val d = m.value.filter { it.isDigit() }
                if (d.length in 15..19) candidates.add(d)
            }
        }

        // Pass B: Combine consecutive 4-digit or 8-digit lines (handles stacked vertical cards)
        val digitLines = lines.map { fixOcrDigits(it).filter { c -> c.isDigit() } }
            .filter { it.length in 4..8 }
        for (i in digitLines.indices) {
            val sb = StringBuilder()
            for (j in i until minOf(i + 4, digitLines.size)) {
                sb.append(digitLines[j])
                if (sb.length in 15..16) {
                    candidates.add(sb.toString())
                }
            }
        }

        // Strictly validate candidates with Luhn algorithm (prefer 16-digit or 15-digit Amex)
        return candidates
            .distinct()
            .filter { LuhnValidator.isValid(it) }
            .sortedByDescending { if (it.length == 16 || it.length == 15) 1 else 0 }
            .firstOrNull()
    }

    internal fun extractExpiry(lines: List<String>): Pair<String, String>? {
        val matches = mutableListOf<Triple<String, String, Int>>() // month, year2, score
        for (line in lines) {
            val fixed = fixOcrDigitsInDateContext(line)
            val upper = line.uppercase()
            val isThruHint = upper.contains("THRU") || upper.contains("EXP") ||
                upper.contains("UNTIL") || upper.contains("END")
            val isFromHint = upper.contains("FROM") || upper.contains("SINCE") || upper.contains("ISSUE")

            expiryRegex.findAll(fixed).forEach { match ->
                val mm = match.groupValues[1]
                val rawYy = match.groupValues[2]
                val yy = rawYy.takeLast(2)
                val yyInt = yy.toIntOrNull() ?: return@forEach
                // Reasonable expiry years (24..45)
                if (yyInt in 24..45) {
                    var score = yyInt
                    if (isThruHint) score += 100
                    if (isFromHint) score -= 50
                    matches.add(Triple(mm, yy, score))
                }
            }
        }
        return matches.maxByOrNull { it.third }?.let { it.first to it.second }
    }

    internal fun extractCvv(lines: List<String>, existingPan: String, network: CardNetwork): String? {
        val expectedLength = if (network == CardNetwork.AMEX) 4 else 3
        val panDigits = LuhnValidator.digitsOnly(existingPan)

        // Priority 1: Explicitly labeled CVV/CVC/CID/Security Code
        val fullText = lines.joinToString(" ")
        cvvLabeledRegex.find(fullText)?.let { match ->
            val digits = fixOcrDigits(match.groupValues[1]).filter { it.isDigit() }
            if (digits.length == 3 || digits.length == 4) {
                return digits
            }
        }

        // Priority 2: Label on one line, 3-4 digits on the immediately following line
        for (i in 0 until lines.size - 1) {
            val upper = lines[i].uppercase()
            if (upper.contains("CVV") || upper.contains("CVC") || upper.contains("CID") ||
                upper.contains("CSC") || upper.contains("SECURITY")
            ) {
                val nextDigits = fixOcrDigits(lines[i + 1]).filter { it.isDigit() }
                if (nextDigits.length == 3 || nextDigits.length == 4) {
                    return nextDigits
                }
            }
        }

        // Priority 3: Isolated 3-digit (or 4-digit for Amex) token not part of PAN, date, or phone number
        val phonePrefixes = setOf("1800", "800", "888", "877", "866", "855", "844", "911", "000")
        for (line in lines) {
            val upper = line.uppercase()
            // Skip lines that clearly contain phone numbers, websites, or addresses
            if (upper.contains("CALL") || upper.contains("TOLL") || upper.contains("HTTP") ||
                upper.contains("WWW") || upper.contains("BOX") || upper.contains("TEL") ||
                upper.contains("1800") || upper.contains("1-800")
            ) continue

            val tokens = line.split(Regex("""[\s,;:|]+"""))
            for (token in tokens) {
                if (token.contains("/") || token.contains("-")) continue
                val cleaned = fixOcrDigits(token)
                if (cleaned.all { it.isDigit() } && cleaned.length == expectedLength) {
                    if (cleaned in phonePrefixes) continue
                    if (panDigits.isNotEmpty() && panDigits.contains(cleaned)) continue
                    return cleaned
                }
            }
        }
        return null
    }

    internal fun extractBankName(lines: List<String>): String? {
        for (line in lines) {
            val upper = line.uppercase()
            for (keyword in knownBankKeywords) {
                if (upper.contains(keyword)) {
                    val clean = line.replace(Regex("""[^A-Za-z0-9 &.\-]"""), "").trim()
                    if (clean.length in 3..32) {
                        return clean.split(" ")
                            .filter { it.isNotBlank() }
                            .joinToString(" ") { word ->
                                if (word.length <= 4 && word.all { it.isUpperCase() }) word
                                else word.lowercase().replaceFirstChar { it.uppercase() }
                            }
                    }
                }
            }
        }
        // Fallback: line containing "BANK"
        lines.firstOrNull { it.uppercase().contains("BANK") }?.let { line ->
            val clean = line.replace(Regex("""[^A-Za-z &.\-]"""), "").trim()
            if (clean.length in 4..32) return clean
        }
        return null
    }

    internal fun extractCardholderName(lines: List<String>, detectedBank: String): String? {
        val bankUpper = detectedBank.uppercase()
        // Evaluate bottom-up since cardholder name is usually near the bottom of the front
        for (line in lines.asReversed()) {
            if (line.any { it.isDigit() }) continue
            val clean = line.replace(Regex("""[^A-Za-z .'\-]"""), "").trim()
            if (clean.length !in 5..30) continue
            if (bankUpper.isNotBlank() && clean.uppercase().contains(bankUpper)) continue

            val words = clean.split(Regex("""\s+""")).filter { it.isNotBlank() }
            if (words.size !in 2..4) continue
            if (words.any { it.uppercase() in nonNameWords }) continue
            if (words.all { word -> word.all { it.isLetter() || it == '.' || it == '-' || it == '\'' } }) {
                return words.joinToString(" ") { it.uppercase() }
            }
        }
        return null
    }

    private fun detectNetworkFromText(joinedUpper: String): CardNetwork? = when {
        joinedUpper.contains("RUPAY") -> CardNetwork.RUPAY
        joinedUpper.contains("AMERICAN EXPRESS") || joinedUpper.contains("AMEX") -> CardNetwork.AMEX
        joinedUpper.contains("MASTERCARD") || joinedUpper.contains("MASTER CARD") -> CardNetwork.MASTERCARD
        joinedUpper.contains("VISA") -> CardNetwork.VISA
        else -> null
    }

    private fun fixOcrDigits(input: String): String {
        val sb = StringBuilder(input.length)
        for (c in input) {
            sb.append(
                when (c) {
                    'O', 'o', 'Q', 'D' -> '0'
                    'I', 'l', '|' -> '1'
                    'S', 's' -> '5'
                    'B' -> '8'
                    'Z', 'z' -> '2'
                    'G' -> '6'
                    else -> c
                }
            )
        }
        return sb.toString()
    }

    private fun fixOcrDigitsInDateContext(line: String): String {
        // Only normalize around slash/dash date separators so words remain intact
        return line.replace(Regex("""[0-9OoIlSBZG]{2}\s*[/\-]\s*[0-9OoIlSBZG]{2,4}""")) { match ->
            fixOcrDigits(match.value)
        }
    }
}
