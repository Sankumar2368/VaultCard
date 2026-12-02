package com.example

import com.example.domain.CardNetwork
import com.example.domain.CardType
import com.example.domain.LuhnValidator
import com.example.domain.ScannedCardDraft
import com.example.scanner.CardOcrParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultSecurityAndOcrTest {

    @Test
    fun luhnValidator_acceptsValidVisaMastercardAmexRupay() {
        assertTrue(LuhnValidator.isValid("4111 1111 1111 1111"))
        assertTrue(LuhnValidator.isValid("5500000000000004"))
        assertTrue(LuhnValidator.isValid("3782 822463 10005"))
        assertTrue(LuhnValidator.isValid("6074 8400 0000 0007"))
    }

    @Test
    fun luhnValidator_rejectsCorruptedOrShortNumbers() {
        assertFalse(LuhnValidator.isValid("4111 1111 1111 1112"))
        assertFalse(LuhnValidator.isValid("1234567890"))
        assertFalse(LuhnValidator.isValid("0000000000000000"))
    }

    @Test
    fun cardNetwork_detectsExpectedNetworksFromBin() {
        assertEquals(CardNetwork.VISA, CardNetwork.detectFromNumber("4111111111111111"))
        assertEquals(CardNetwork.MASTERCARD, CardNetwork.detectFromNumber("5500000000000004"))
        assertEquals(CardNetwork.AMEX, CardNetwork.detectFromNumber("378282246310005"))
        assertEquals(CardNetwork.RUPAY, CardNetwork.detectFromNumber("6074840000000007"))
    }

    @Test
    fun ocrParser_extractsTraditionalFrontAndBackCvv() {
        val frontLines = listOf(
            "HDFC BANK",
            "MILLENNIA CREDIT",
            "4111 1111 1111 1111",
            "VALID FROM 04/23  VALID THRU 04/29",
            "MR SANDEEP KUMAR",
            "VISA"
        )
        val backLines = listOf(
            "AUTHORIZED SIGNATURE",
            "CVV 842",
            "TOLL FREE 1800 202 6161"
        )

        val afterFront = CardOcrParser.mergeFrontText(ScannedCardDraft(), frontLines)
        val afterBack = CardOcrParser.mergeBackText(afterFront, backLines)

        assertTrue(afterBack.luhnValid)
        assertEquals("HDFC Bank", afterBack.bankName)
        assertEquals("4111111111111111", afterBack.cardNumber)
        assertEquals("04", afterBack.expiryMonth)
        assertEquals("29", afterBack.expiryYear)
        assertEquals("842", afterBack.cvv)
        assertEquals("SANDEEP KUMAR", afterBack.cardholderName)
        assertEquals(CardNetwork.VISA, afterBack.network)
        assertEquals(CardType.CREDIT, afterBack.cardType)
    }

    @Test
    fun ocrParser_extractsModernBackPrintedNumberExpiryAndCvv() {
        val frontLines = listOf(
            "AXIS BANK",
            "PLATINUM REWARDS DEBIT CARD",
            "PRIYA SHARMA"
        )
        val backLines = listOf(
            "6074 8400 0000 0007",
            "EXP 11/30",
            "CVC 519",
            "RuPay"
        )

        val afterFront = CardOcrParser.mergeFrontText(ScannedCardDraft(), frontLines)
        val afterBack = CardOcrParser.mergeBackText(afterFront, backLines)

        assertTrue(afterBack.luhnValid)
        assertEquals("Axis Bank", afterBack.bankName)
        assertEquals("6074840000000007", afterBack.cardNumber)
        assertEquals("11", afterBack.expiryMonth)
        assertEquals("30", afterBack.expiryYear)
        assertEquals("519", afterBack.cvv)
        assertEquals("PRIYA SHARMA", afterBack.cardholderName)
        assertEquals(CardNetwork.RUPAY, afterBack.network)
        assertEquals(CardType.DEBIT, afterBack.cardType)
    }

    @Test
    fun ocrParser_extractsSingleSidedBackOnlyCard() {
        val frontLines = listOf("ICICI BANK")
        val backLines = listOf(
            "ICICI BANK",
            "CORAL CREDIT CARD",
            "5500 0000 0000 0004",
            "VALID THRU 08/31",
            "CVV 317",
            "ANANYA VERMA"
        )

        val afterFront = CardOcrParser.mergeFrontText(ScannedCardDraft(), frontLines)
        val afterBack = CardOcrParser.mergeBackText(afterFront, backLines)

        assertTrue(afterBack.luhnValid)
        assertEquals("ICICI Bank", afterBack.bankName)
        assertEquals("5500000000000004", afterBack.cardNumber)
        assertEquals("08", afterBack.expiryMonth)
        assertEquals("31", afterBack.expiryYear)
        assertEquals("317", afterBack.cvv)
        assertEquals("ANANYA VERMA", afterBack.cardholderName)
        assertEquals(CardNetwork.MASTERCARD, afterBack.network)
        assertEquals(CardType.CREDIT, afterBack.cardType)
    }

    @Test
    fun cardMasking_masksAllDigitsExceptLast4() {
        assertEquals(
            "•••• •••• •••• 1111",
            LuhnValidator.formatMasked("4111111111111111", CardNetwork.VISA)
        )
        assertEquals(
            "•••• •••••• •0005",
            LuhnValidator.formatMasked("378282246310005", CardNetwork.AMEX)
        )
    }
}
