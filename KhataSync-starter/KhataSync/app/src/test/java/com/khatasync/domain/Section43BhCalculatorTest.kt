package com.khatasync.domain

import com.khatasync.data.Direction
import com.khatasync.data.MsmeActivity
import com.khatasync.data.MsmeCategory
import com.khatasync.domain.Section43BhCalculator.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Sample purchase: delivered 22 Oct 2026, pay by 6 Nov 2026, invoice in FY 2026-27. */
class Section43BhCalculatorTest {

    private fun assess(today: String, paidOn: String? = null, taxRate: Double? = null): Section43BhCalculator.Assessment {
        val r = TestBills.sample(today, TestBills.invoice.copy(paidOnIso = paidOn))
        return Section43BhCalculator.assess(r, LocalDate.parse(today), taxRate)
    }

    @Test
    fun financialYearRunsAprilToMarch() {
        assertEquals(LocalDate.parse("2027-03-31"), Section43BhCalculator.yearEndFor(LocalDate.parse("2026-10-24")))
        assertEquals(LocalDate.parse("2026-03-31"), Section43BhCalculator.yearEndFor(LocalDate.parse("2026-03-31")))
        assertEquals(LocalDate.parse("2027-03-31"), Section43BhCalculator.yearEndFor(LocalDate.parse("2026-04-01")))
        assertEquals("2026-27", Section43BhCalculator.financialYearLabel(LocalDate.parse("2027-03-31")))
    }

    @Test
    fun beforePayBy_dueBeforeYearEnd() {
        val a = assess("2026-11-01")
        assertEquals(Status.DUE_BEFORE_YEAR_END, a.status)
        assertTrue(a.atRisk)
        assertEquals(3990.0, a.deductionAtRiskInr, 0.001) // taxable value of what is owed, not the invoice
        assertEquals(LocalDate.parse("2027-03-31"), a.actBy)
        assertNull(a.estimatedTaxImpactInr)
    }

    @Test
    fun lateButBeforeYearEnd_canStillBeSaved() {
        val a = assess("2026-12-20", taxRate = 0.25)
        assertEquals(Status.LATE_PAY_BEFORE_YEAR_END, a.status)
        assertTrue(a.atRisk)
        assertEquals(997.5, a.estimatedTaxImpactInr!!, 0.001)
    }

    @Test
    fun unpaidAfterYearEnd_isDeferred() {
        val a = assess("2027-04-02")
        assertEquals(Status.DEFERRED, a.status)
        assertFalse(a.atRisk)
        assertEquals("2026-27", a.financialYear)
    }

    @Test
    fun paidDates_decideTheDeductionYear() {
        assertEquals(Status.PAID_ON_TIME, assess("2026-12-20", paidOn = "2026-11-05").status)
        assertEquals(Status.PAID_LATE_SAME_YEAR, assess("2027-02-01", paidOn = "2027-01-10").status)
        val deferred = assess("2027-05-01", paidOn = "2027-04-15")
        assertEquals(Status.PAID_LATE_DEFERRED, deferred.status)
        assertTrue(deferred.note.contains("FY 2027-28"))
    }

    @Test
    fun payByAfterYearEnd_onTrackUntilPayBy() {
        // Delivered 20 Mar 2027 with 30-day written terms: pay by 19 Apr 2027, after the year ends.
        val onTrack = TestBills.clean("Ganesh Traders", "G-2", "2027-03-20", "2027-03-25") { it.copy(writtenCreditDays = 30) }
        val a = Section43BhCalculator.assess(onTrack, LocalDate.parse("2027-03-25"))
        assertEquals(Status.ON_TRACK, a.status)
        assertEquals(LocalDate.parse("2027-04-19"), a.actBy)
        val late = TestBills.clean("Ganesh Traders", "G-2", "2027-03-20", "2027-04-25") { it.copy(writtenCreditDays = 30) }
        assertEquals(Status.DEFERRED, Section43BhCalculator.assess(late, LocalDate.parse("2027-04-25")).status)
    }

    @Test
    fun notApplicable_forSalesTradersMediumAndOnHold() {
        val sale = TestBills.clean("Our Unit", "S-1", "2026-11-01", "2026-12-20") { it.copy(direction = Direction.SALE, buyerName = "Buyer") }
        assertEquals(Status.NOT_APPLICABLE, Section43BhCalculator.assess(sale, LocalDate.parse("2026-12-20")).status)

        val trader = TestBills.clean("Wholesale Mart", "T-1", "2026-11-01", "2026-12-20") {
            it.copy(supplierCategory = MsmeCategory.MICRO, supplierActivity = MsmeActivity.TRADING_ONLY)
        }
        assertEquals(Status.NOT_APPLICABLE, Section43BhCalculator.assess(trader, LocalDate.parse("2026-12-20")).status)

        val medium = TestBills.clean("Big Mill", "M-1", "2026-11-01", "2026-12-20") { it.copy(supplierCategory = MsmeCategory.MEDIUM) }
        assertEquals(Status.NOT_APPLICABLE, Section43BhCalculator.assess(medium, LocalDate.parse("2026-12-20")).status)

        val onHold = TestBills.sample("2026-11-01", TestBills.invoice.copy(objectionRaisedIso = "2026-10-25"))
        assertEquals(Status.NOT_APPLICABLE, Section43BhCalculator.assess(onHold, LocalDate.parse("2026-11-01")).status)
    }

    @Test
    fun yearEndSummary_addsUpBillsStillAtRisk() {
        val today = "2026-12-20"
        val results = listOf(
            TestBills.sample(today), // late, taxable 3,990
            TestBills.clean("Ganesh Traders", "G-3", "2026-12-15", today), // due 30 Dec, taxable 1,000
            TestBills.clean("Ganesh Traders", "G-4", "2026-11-01", today) { it.copy(paidOnIso = "2026-11-10") } // paid
        )
        val s = Section43BhCalculator.yearEndSummary(results, LocalDate.parse(today))
        assertEquals("2026-27", s.financialYear)
        assertEquals(2, s.billsAtRisk)
        assertEquals(4990.0, s.deductionAtRiskInr, 0.001)
    }
}
