package com.khatasync.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DisputeDeskTest {

    @Test
    fun payableIsReceivedQuantityAtOrderedRate() {
        val r = TestBills.sample("2026-11-01")
        assertEquals(4708.2, r.payableInr, 0.001) // 95 x ₹42 + 18% GST
        assertEquals(3990.0, r.payableTaxableInr, 0.001)
        assertEquals(601.8, r.disputedInr, 0.001)
    }

    @Test
    fun cleanBill_payableIsTheInvoiceTotal() {
        val r = TestBills.clean("Ganesh Traders", "G-1", "2026-11-01", "2026-11-02")
        assertTrue(r.discrepancies.isEmpty())
        assertEquals(1180.0, r.payableInr, 0.001)
        assertEquals(1000.0, r.payableTaxableInr, 0.001)
        assertEquals(0.0, r.disputedInr, 0.001)
    }

    @Test
    fun debitNoteCoversExactlyTheDisputedAmount() {
        val lines = DisputeDesk.debitNoteLines(TestBills.po, TestBills.challan, TestBills.invoice)
        assertEquals(2, lines.size)
        assertEquals(225.0, lines[0].taxableInr, 0.001) // 5 boxes short at ₹45
        assertEquals(285.0, lines[1].taxableInr, 0.001) // ₹3 over the ordered rate on 95 boxes
        assertTrue(lines[0].description.startsWith("Short supply: 5"))
        assertEquals(601.8, lines.sumOf { it.totalInr }, 0.001)
    }

    @Test
    fun objectionWindow_isFifteenDaysFromDelivery() {
        val delivery = LocalDate.parse("2026-10-22")
        val open = DisputeDesk.objectionWindow(delivery, LocalDate.parse("2026-11-01"))
        assertEquals(LocalDate.parse("2026-11-06"), open.lastDay)
        assertEquals(5L, open.daysLeft)
        assertTrue(open.isOpen)
        assertFalse(DisputeDesk.objectionWindow(delivery, LocalDate.parse("2026-11-07")).isOpen)
    }

    @Test
    fun objectionDraft_listsEachMismatchAndTheAmountToPay() {
        val r = TestBills.sample("2026-11-01")
        val text = DisputeDesk.draftObjection(r, "29ABCDE1234F1Z5", LocalDate.parse("2026-11-01"))
        assertTrue(text.startsWith("To: Shree Balaji Packaging (GSTIN 29ABCDE1234F1Z5)"))
        assertTrue(text.contains("Qty (Corrugated Boxes 12x12)"))
        assertTrue(text.contains("Rate (Corrugated Boxes 12x12)"))
        assertTrue(text.contains("₹4,708.20"))
    }
}
