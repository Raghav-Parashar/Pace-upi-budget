package com.rags.pace.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpiTest {
    @Test
    fun parsesAShopQrWithoutAmount() {
        val link = Upi.parse("upi://pay?pa=paradise@okaxis&pn=Paradise%20Biryani&cu=INR")
        assertNotNull(link)
        assertEquals("paradise@okaxis", link!!.payeeId)
        assertEquals("Paradise Biryani", link.displayName)
        assertNull(link.amountPaise)
        assertTrue(link.canCarryAmount)
        assertEquals("upi://pay?pa=paradise@okaxis&pn=Paradise%20Biryani&cu=INR&am=433.00", link.payUri(43_300))
    }

    @Test
    fun addsCurrencyWhenTheQrHasNone() {
        val link = Upi.parse("upi://pay?pa=friend@oksbi")!!
        assertEquals("friend@oksbi", link.displayName)
        assertEquals("upi://pay?pa=friend@oksbi&am=216.50&cu=INR", link.payUri(21_650))
    }

    @Test
    fun keepsFixedAmountAndSignedCodesUntouched() {
        val fixed = Upi.parse("upi://pay?pa=shop@ybl&pn=Shop&am=120&cu=INR")!!
        assertEquals(12_000L, fixed.amountPaise)
        assertEquals(fixed.raw, fixed.payUri(99_900))

        val signed = Upi.parse("upi://pay?pa=shop@ybl&pn=Shop&mc=5812&sign=MEUCIQ")!!
        assertFalse(signed.canCarryAmount)
        assertEquals(signed.raw, signed.payUri(43_300))
    }

    @Test
    fun rejectsOtherQrCodes() {
        assertNull(Upi.parse("https://example.com/menu"))
        assertNull(Upi.parse("upi://pay?pn=NoAddress"))
    }

    @Test
    fun readsPaymentResponses() {
        val ok = Upi.parseResponse("txnId=AXI123&responseCode=00&Status=SUCCESS&txnRef=T1&ApprovalRefNo=634512345678")
        assertEquals(UpiStatus.SUCCESS, ok.status)
        assertEquals("634512345678", ok.ref)

        val failed = Upi.parseResponse("txnId=undefined&Status=FAILURE&txnRef=T1")
        assertEquals(UpiStatus.FAILURE, failed.status)
        assertEquals("T1", failed.ref)

        assertEquals(UpiStatus.UNKNOWN, Upi.parseResponse(null).status)
        assertEquals(UpiStatus.PENDING, Upi.parseResponse("Status=SUBMITTED").status)
    }
}
