package com.promptphotos.app

import com.promptphotos.app.security.IdText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Identity-number detection and masking (security/IdText). */
class IdTextTest {
    @Test fun aadhaarIsMaskedToLastFour() {
        val t = "Government of India\nRavi Kumar\nDOB: 01/01/1990\n1234 5678 9012\nAadhaar - Aam Aadmi ka Adhikar"
        assertTrue(IdText.isSensitive(t))
        val m = IdText.mask(t)
        assertTrue(m.contains("XXXX XXXX 9012"))
        assertFalse(m.contains("1234 5678"))
        assertTrue(m.contains("Ravi Kumar"))
    }

    @Test fun virtualIdIsMaskedWhole() {
        val m = IdText.mask("VID : 9111 2222 3333 4444")
        assertEquals("VID : XXXX XXXX XXXX 4444", m)
    }

    @Test fun panIsMasked() {
        val t = "INCOME TAX DEPARTMENT\nPermanent Account Number\nABCDE1234F"
        assertTrue(IdText.isSensitive(t))
        assertTrue(IdText.mask(t).contains("XXXXXX234F"))
    }

    @Test fun passportNeedsKeyword() {
        assertFalse(IdText.isSensitive("Invoice K1234567 total 500"))
        val t = "REPUBLIC OF INDIA Passport No. K1234567"
        assertTrue(IdText.isSensitive(t))
        assertTrue(IdText.mask(t).contains("XXXX4567"))
    }

    @Test fun voterIdAndLicence() {
        assertTrue(IdText.mask("Election Commission of India ABC1234567").contains("XXXXXX4567"))
        assertTrue(IdText.mask("Driving Licence KL-07 2015 0012345").contains("XX-XX XXXX XXX2345"))
    }

    @Test fun unpaddedAadhaarOnlyWithKeyword() {
        assertFalse(IdText.isSensitive("Order 123456789012 shipped"))
        assertTrue(IdText.isSensitive("Aadhaar no 123456789012"))
    }

    @Test fun ordinaryTextIsLeftAlone() {
        val t = "Total ₹1,250.00\nGSTIN paid on 12/03/2024\nThank you"
        assertFalse(IdText.isSensitive(t))
        assertEquals(t, IdText.mask(t))
        assertEquals("", IdText.mask(""))
    }
}
