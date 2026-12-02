package com.example.scanner

import com.example.domain.CardNetwork
import com.example.domain.CardType
import com.example.domain.LuhnValidator
import com.example.domain.ScannedCardDraft

/**
 * Pure on-device OCR parser for ML Kit text lines across both Front and Back scans.
 * Supports single-sided cards (all details on front or all on back) and dual-sided cards,
 * automatically detecting Bank Name, Cardholder Name, Card Number (Luhn-validated),
 * Expiry, CVV, Network, and Debit vs Credit classification.
 */
object CardOcrParser {

    // Canonical bank mappings: keyword -> clean display name
    private val knownBankMap: List<Pair<String, String>> = listOf(
        "HDFC BANK" to "HDFC Bank",
        "HDFC" to "HDFC Bank",
        "ICICI BANK" to "ICICI Bank",
        "ICICI" to "ICICI Bank",
        "STATE BANK OF INDIA" to "State Bank of India",
        "SBI CARD" to "SBI Card",
        "SBI" to "SBI",
        "AXIS BANK" to "Axis Bank",
        "AXIS" to "Axis Bank",
        "KOTAK MAHINDRA" to "Kotak Mahindra Bank",
        "KOTAK" to "Kotak Bank",
        "INDUSIND" to "IndusInd Bank",
        "YES BANK" to "YES Bank",
        "IDFC FIRST" to "IDFC FIRST Bank",
        "IDFC" to "IDFC FIRST Bank",
        "FEDERAL BANK" to "Federal Bank",
        "RBL BANK" to "RBL Bank",
        "AU SMALL FINANCE" to "AU Small Finance Bank",
        "AU BANK" to "AU Small Finance Bank",
        "BANK OF BARODA" to "Bank of Baroda",
        "BOBCARD" to "BOBCARD",
        "CANARA BANK" to "Canara Bank",
        "PUNJAB NATIONAL" to "Punjab National Bank",
        "PNB" to "Punjab National Bank",
        "UNION BANK" to "Union Bank of India",
        "INDIAN BANK" to "Indian Bank",
        "BANK OF INDIA" to "Bank of India",
        "CENTRAL BANK" to "Central Bank of India",
        "BANDHAN BANK" to "Bandhan Bank",
        "KARUR VYSYA" to "Karur Vysya Bank",
        "SOUTH INDIAN BANK" to "South Indian Bank",
        "IDBI BANK" to "IDBI Bank",
        "UCO BANK" to "UCO Bank",
        "STANDARD CHARTERED" to "Standard Chartered",
        "HSBC" to "HSBC",
        "CITIBANK" to "Citibank",
        "CITI" to "Citibank",
        "ONECARD" to "OneCard",
        "SLICE" to "Slice",
        "JUPITER" to "Jupiter",
        "AMERICAN EXPRESS" to "American Express",
        "AMEX" to "American Express",
        "CHASE" to "Chase",
        "CAPITAL ONE" to "Capital One",
        "BANK OF AMERICA" to "Bank of America",
        "WELLS FARGO" to "Wells Fargo",
        "BARCLAYS" to "Barclays",
        "DISCOVER" to "Discover",
        "DBS" to "DBS Bank",
        "UOB" to "UOB",
        "OCBC" to "OCBC Bank",
        "REVOLUT" to "Revolut",
        "MONZO" to "Monzo",
        "SANTANDER" to "Santander",
        "LLOYDS" to "Lloyds Bank",
        "NATWEST" to "NatWest",
        "SCOTIABANK" to "Scotiabank",
        "TD BANK" to "TD Bank",
        "RBC" to "RBC",
        "COMMONWEALTH" to "CommBank",
        "WESTPAC" to "Westpac",
        "ANZ" to "ANZ",
        "NAB" to "NAB",
        "BBVA" to "BBVA"
    )

    private val creditIndicators = listOf(
        "CREDIT", "CREDIT CARD", "MILLENNIA", "REGALIA", "INFINIA", "DINERS", "SAPPHIRE",
        "VENTURE", "MAGNUS", "RUBYX", "CORAL", "EMERALDE", "SIMPLYCLICK", "SIMPLYSAVE",
        "AMAZON PAY", "FLIPKART", "CASHBACK", "REWARDS", "AMERICAN EXPRESS", "AMEX",
        "ONECARD", "QUICKSILVER", "FREEDOM UNLIMITED", "ACE CREDIT", "NEO CREDIT"
    )

    private val debitIndicators = listOf(
        "DEBIT", "DEBIT CARD", "ATM", "ATM CUM DEBIT", "GLOBAL DEBIT", "INTERNATIONAL DEBIT",
        "PLATINUM DEBIT", "CLASSIC DEBIT", "RUPAY DEBIT", "VISA DEBIT", "MASTERCARD DEBIT",
        "MAESTRO", "ELECTRON", "SAVINGS", "CHECKING", "PREPAID"
    )

    private val nonNameWords = setOf(
        "VISA", "MASTERCARD", "MASTER", "RUPAY", "AMEX", "AMERICAN", "EXPRESS", "DISCOVER",
        "DEBIT", "CREDIT", "CARD", "PLATINUM", "SIGNATURE", "INFINITE", "WORLD", "ELITE",
        "REWARDS", "MILLENNIA", "REGALIA", "INFINIA", "TITANIUM", "CLASSIC", "GOLD", "SILVER",
        "SELECT", "BUSINESS", "CORPORATE", "PREPAID", "INTERNATIONAL", "DOMESTIC", "GLOBAL",
        "VALID", "THRU", "FROM", "GOOD", "UNTIL", "EXPIRES", "EXPIRY", "MONTH", "YEAR",
        "MEMBER", "SINCE", "ELECTRONIC", "USE", "ONLY", "AUTHORIZED", "AUTHORISED", "BANK",
        "CONTACTLESS", "PRIORITY", "PRIVILEGE", "PREMIER", "WEALTH", "PRIVATE", "PRIME",
        "BLACK", "METAL", "SAPPHIRE", "RESERVE", "PREFERRED", "FREEDOM", "UNLIMITED",
        "VENTURE", "QUICKSILVER", "CASHBACK", "TRAVEL", "MILES", "POINTS", "PLUS", "PRO",
        "MAX", "ONE", "FIRST", "NFC", "CHIP", "PIN", "SECURITY", "CODE", "CVV", "CVC", "CID",
        "CSC", "CUSTOMER", "SERVICE", "HELPLINE", "TOLL", "FREE", "CALL", "INDIA", "USA",
        "UK", "LIMITED", "LTD", "INC", "PROPERTY", "FOUND", "RETURN", "PLEASE", "SIGNED",
        "NOT", "UNLESS", "ISSUED", "BY", "TERMS", "CONDITIONS", "APPLY", "MAGNETIC", "STRIPE",
        "SAVINGS", "CHECKING", "ATM", "CUM", "STATE", "NATIONAL", "SMALL", "FINANCE",
        "MAHINDRA", "CHARTERED", "STANDARD", "CARDHOLDER", "HOLDER", "NAME", "NUMBER", "DATE",
        "HDFC", "ICICI", "SBI", "AXIS", "KOTAK", "IDFC", "INDUSIND", "YES", "RBL", "PNB",
        "CHASE", "CITI", "CITIBANK", "HSBC", "BARCLAYS", "WELLS", "FARGO", "CAPITAL",
        "CORAL", "RUBYX", "EMERALDE", "MAGNUS", "SIMPLYCLICK", "SIMPLYSAVE", "AMAZON", "PAY",
        "FLIPKART", "SWIGGY", "TATA", "NEU", "HDFCBANK", "ICICIBANK", "AXISBANK"
    )

    private val titlePrefixes = setOf("MR", "MS", "MRS", "DR", "SH", "SMT", "SRI", "PROF")

    private val expiryRegex = Regex("""(?<!\d)(0[1-9]|1[0-2])\s*[/\-]\s*(\d{2}|\d{4})(?!\d)""")
    private val cvvLabeledRegex = Regex(
        """(?i)(?:CVV2?|CVC2?|CID|CSC|SECURITY\s*CODE|VERIFICATION)\s*[:#\-]?\s*([0-9OoIlSBZG]{3,4})"""
    )

    fun mergeFrontText(current: ScannedCardDraft, rawLines: List<String>): ScannedCardDraft {
        return mergeSideText(current = current, rawLines = rawLines, isBackSide = false)
    }

    fun mergeBackText(current: ScannedCardDraft, rawLines: List<String>): ScannedCardDraft {
        return mergeSideText(current = current, rawLines = rawLines, isBackSide = true)
    }

    /**
     * Parses ALL available fields on either side so both single-sided cards (all info on front
     * OR all info on back) and dual-sided cards are captured accurately.
     */
    private fun mergeSideText(
        current: ScannedCardDraft,
        rawLines: List<String>,
        isBackSide: Boolean
    ): ScannedCardDraft {
        val lines = rawLines.map { it.trim() }.filter { it.isNotEmpty() }
        if (lines.isEmpty()) return current

        var updated = current
        val joinedUpper = lines.joinToString(" ").uppercase()

        // 1. Detect Debit vs Credit accurately (explicit keywords override default)
        detectCardType(joinedUpper)?.let { detectedType ->
            updated = updated.copy(cardType = detectedType)
        }

        // 2. Extract Bank Name (works on both front and back, prefers canonical known bank)
        extractBankName(lines, allowHeaderFallback = !isBackSide)?.let { bank ->
            if (updated.bankName.isBlank() || isKnownCanonicalBank(bank)) {
                updated = updated.copy(bankName = bank)
            }
        }

        // 3. Extract Luhn-valid Card Number (front or back)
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

        // 4. Detect Network from explicit brand text if still OTHER
        if (updated.network == CardNetwork.OTHER) {
            detectNetworkFromText(joinedUpper)?.let { net ->
                updated = updated.copy(network = net)
            }
        }

        // 5. Extract Expiry Date (front or back)
        if (updated.expiryMonth.isBlank() || updated.expiryYear.isBlank()) {
            extractExpiry(lines)?.let { (mm, yy) ->
                updated = updated.copy(expiryMonth = mm, expiryYear = yy)
            }
        }

        // 6. Extract Cardholder Name (works on both front and back, upgrades shorter partial reads)
        extractCardholderName(lines, updated.bankName)?.let { holder ->
            if (updated.cardholderName.isBlank() || holder.length > updated.cardholderName.length) {
                updated = updated.copy(cardholderName = holder)
            }
        }

        // 7. Extract CVV (back side always extracts; front side extracts labeled CVV/CID or Amex 4-digit)
        val expectedLen = updated.network.expectedCvvLength
        if (updated.cvv.length != expectedLen) {
            extractCvv(
                lines = lines,
                existingPan = updated.cardNumber,
                network = updated.network,
                allowUnlabeledFallback = isBackSide
            )?.let { cvv ->
                updated = updated.copy(cvv = cvv)
            }
        }

        return updated
    }

    internal fun detectCardType(joinedUpper: String): CardType? {
        // Explicit "DEBIT" wins immediately for debit cards (even if they say "PLATINUM REWARDS DEBIT")
        if (debitIndicators.any { joinedUpper.contains(it) }) {
            return CardType.DEBIT
        }
        if (creditIndicators.any { joinedUpper.contains(it) }) {
            return CardType.CREDIT
        }
        return null
    }

    internal fun extractValidCardNumber(lines: List<String>): String? {
        val candidates = mutableListOf<String>()

        // Pass A: Single lines ("4532 8910 3421 1234" or "4532891034211234")
        for (line in lines) {
            val cleaned = fixOcrDigits(line)
            val onlyDigits = cleaned.filter { it.isDigit() }
            if (onlyDigits.length in 15..19) {
                candidates.add(onlyDigits)
            }
            Regex("""(?:\d[\s\-]?){15,19}""").findAll(cleaned).forEach { m ->
                val d = m.value.filter { it.isDigit() }
                if (d.length in 15..19) candidates.add(d)
            }
        }

        // Pass B: Combine consecutive 4-digit or 8-digit lines (stacked vertical cards)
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
                upper.contains("UNTIL") || upper.contains("END") || upper.contains("GOOD")
            val isFromHint = upper.contains("FROM") || upper.contains("SINCE") || upper.contains("ISSUE")

            expiryRegex.findAll(fixed).forEach { match ->
                val mm = match.groupValues[1]
                val rawYy = match.groupValues[2]
                val yy = rawYy.takeLast(2)
                val yyInt = yy.toIntOrNull() ?: return@forEach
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

    internal fun extractCvv(
        lines: List<String>,
        existingPan: String,
        network: CardNetwork,
        allowUnlabeledFallback: Boolean = true
    ): String? {
        val expectedLength = if (network == CardNetwork.AMEX) 4 else 3
        val panDigits = LuhnValidator.digitsOnly(existingPan)

        // Priority 1: Explicitly labeled CVV/CVC/CID/CSC/Security Code
        val fullText = lines.joinToString(" ")
        cvvLabeledRegex.find(fullText)?.let { match ->
            val digits = fixOcrDigits(match.groupValues[1]).filter { it.isDigit() }
            if (digits.length == 3 || digits.length == 4) {
                return digits
            }
        }

        // Priority 2: Label on one line, 3-4 digits on the next line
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

        if (!allowUnlabeledFallback) return null

        // Priority 3: Isolated 3-digit (or 4-digit for Amex) token on the back not part of PAN/phone
        val phonePrefixes = setOf("1800", "800", "888", "877", "866", "855", "844", "911", "000")
        for (line in lines) {
            val upper = line.uppercase()
            if (upper.contains("CALL") || upper.contains("TOLL") || upper.contains("HTTP") ||
                upper.contains("WWW") || upper.contains("BOX") || upper.contains("TEL") ||
                upper.contains("1800") || upper.contains("1-800") || upper.contains("HELPLINE")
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

    internal fun extractBankName(lines: List<String>, allowHeaderFallback: Boolean = true): String? {
        for (line in lines) {
            val upper = line.uppercase()
            for ((keyword, canonicalName) in knownBankMap) {
                if (upper.contains(keyword)) {
                    return canonicalName
                }
            }
        }
        // Any line explicitly containing "BANK"
        lines.firstOrNull { line ->
            val upper = line.uppercase()
            upper.contains("BANK") && !upper.contains("PROPERTY") && !upper.contains("RETURN") &&
                !upper.contains("WWW") && !upper.contains("CALL")
        }?.let { line ->
            val clean = line.replace(Regex("""[^A-Za-z &.\-]"""), "").trim()
            if (clean.length in 4..32) {
                return clean.split(Regex("""\s+"""))
                    .filter { it.isNotBlank() }
                    .joinToString(" ") { w ->
                        if (w.length <= 3 && w.all { it.isUpperCase() }) w
                        else w.lowercase().replaceFirstChar { it.uppercase() }
                    }
            }
        }
        // Optional header fallback on Front top lines (e.g., boutique bank not in dictionary)
        if (allowHeaderFallback) {
            for (line in lines.take(2)) {
                if (line.any { it.isDigit() }) continue
                val clean = line.replace(Regex("""[^A-Za-z &.\-]"""), "").trim()
                val words = clean.split(Regex("""\s+""")).filter { it.isNotBlank() }
                if (clean.length in 4..26 && words.size in 1..3 &&
                    words.none { it.uppercase() in nonNameWords }
                ) {
                    return clean
                }
            }
        }
        return null
    }

    private fun isKnownCanonicalBank(name: String): Boolean =
        knownBankMap.any { it.second.equals(name, ignoreCase = true) }

    internal fun extractCardholderName(lines: List<String>, detectedBank: String): String? {
        val bankWords = detectedBank.uppercase().split(Regex("""\s+""")).filter { it.length > 2 }.toSet()

        // Evaluate bottom-up because cardholder names are typically in the lower region
        for (line in lines.asReversed()) {
            if (line.any { it.isDigit() }) continue
            val clean = line.replace(Regex("""[^A-Za-z .'\-]"""), "").trim()
            if (clean.length !in 4..32) continue

            val rawWords = clean.split(Regex("""\s+""")).filter { it.isNotBlank() }
            val words = if (rawWords.size >= 2 && rawWords.first().trimEnd('.').uppercase() in titlePrefixes) {
                rawWords.drop(1)
            } else {
                rawWords
            }

            if (words.size !in 2..4) continue
            val upperWords = words.map { it.trimEnd('.').uppercase() }
            if (upperWords.any { it in nonNameWords }) continue
            if (bankWords.isNotEmpty() && upperWords.any { it in bankWords }) continue
            // Ensure at least one word is 3+ characters (avoid noise like "A B")
            if (upperWords.none { it.length >= 3 }) continue
            if (words.all { word -> word.all { it.isLetter() || it == '.' || it == '-' || it == '\'' } }) {
                return upperWords.joinToString(" ")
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
        return line.replace(Regex("""[0-9OoIlSBZG]{2}\s*[/\-]\s*[0-9OoIlSBZG]{2,4}""")) { match ->
            fixOcrDigits(match.value)
        }
    }
}
