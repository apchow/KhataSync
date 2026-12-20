package com.khatasync.domain

import com.khatasync.data.MsmeActivity
import com.khatasync.data.MsmeCategory
import com.khatasync.domain.PaymentPlanner.Reason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PaymentPlannerTest {

    private val today = "2026-12-20"
    private val late = TestBills.sample(today) // late MSE bill, payable 4,708.20
    private val dueSoon = TestBills.clean("Ganesh Traders", "G-1", "2026-12-09", today, qty = 20.0) // pay by 24 Dec, 2,360
    private val later = TestBills.clean("Ganesh Traders", "G-2", "2026-12-18", today) { it.copy(writtenCreditDays = 45) } // pay by 1 Feb, 1,180
    private val traderLate = TestBills.clean("Wholesale Mart", "T-1", "2026-11-01", today, qty = 5.0) {
        it.copy(supplierCategory = MsmeCategory.SMALL, supplierActivity = MsmeActivity.TRADING_ONLY)
    } // late, but not covered by the Act: 590
    private val onHold = TestBills.clean("Ganesh Traders", "G-3", "2026-12-10", today) { it.copy(objectionRaisedIso = "2026-12-12") }

    private val all = listOf(later, traderLate, dueSoon, onHold, late)

    @Test
    fun ordersByRule_andPaysPartOfTheNextBill() {
        val plan = PaymentPlanner.plan(all, 6000.0, LocalDate.parse(today))
        assertEquals(listOf("PO-2026-104 / INV-2026-991", "PO-G-1 / G-1"), plan.payments.map { it.referenceKey })
        assertEquals(Reason.SAVE_43BH, plan.payments[0].reason)
        assertEquals(4708.2, plan.payments[0].amountInr, 0.001)
        assertTrue(plan.payments[1].isPartial)
        assertEquals(1291.8, plan.payments[1].amountInr, 0.001)
        assertEquals(0.0, plan.cashLeftInr, 0.001)
        // What is left: rest of the due-soon bill, the late trader bill, then the later bill.
        assertEquals(listOf("PO-G-1 / G-1", "PO-T-1 / T-1", "PO-G-2 / G-2"), plan.unfunded.map { it.referenceKey })
        assertEquals(1068.2 + 590.0, plan.shortfallInr, 0.001)
        assertEquals(listOf("PO-G-3 / G-3"), plan.skippedOnHold)
        assertTrue(plan.interestAvoidedInr > 0.0)
        assertEquals(3990.0 + 1291.8 / 1.18, plan.deductionProtectedInr, 0.01)
    }

    @Test
    fun withoutPartialPayments_skipsToTheNextBillThatFits() {
        val plan = PaymentPlanner.plan(all, 6000.0, LocalDate.parse(today), allowPartial = false)
        assertEquals(listOf("PO-2026-104 / INV-2026-991", "PO-T-1 / T-1"), plan.payments.map { it.referenceKey })
        assertEquals(701.8, plan.cashLeftInr, 0.001)
    }

    @Test
    fun enoughCash_paysEverythingOpen() {
        val plan = PaymentPlanner.plan(all, 20000.0, LocalDate.parse(today))
        assertEquals(4, plan.payments.size)
        assertTrue(plan.unfunded.isEmpty())
        assertEquals(0.0, plan.shortfallInr, 0.001)
        assertEquals(20000.0 - 4708.2 - 2360.0 - 1180.0 - 590.0, plan.cashLeftInr, 0.001)
    }

    @Test
    fun nonCoveredSupplier_neverEarnsInterest() {
        assertEquals(0.0, traderLate.estimatedStatutoryInterestInr, 0.0)
        assertTrue(!traderLate.statuteApplies)
    }
}
