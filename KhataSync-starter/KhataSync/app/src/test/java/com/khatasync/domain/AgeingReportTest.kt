package com.khatasync.domain

import com.khatasync.data.Direction
import com.khatasync.domain.AgeingReport.Bucket
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class AgeingReportTest {

    private val today = "2026-12-20"
    private val results = listOf(
        TestBills.sample(today), // pay by 6 Nov: 44 days late
        TestBills.clean("Shree Balaji Packaging", "B-2", "2026-08-01", today), // pay by 16 Aug: 126 days late
        TestBills.clean("Ganesh Traders", "G-1", "2026-12-15", today), // pay by 30 Dec: not due
        TestBills.clean("Ganesh Traders", "G-2", "2026-12-10", today) { it.copy(objectionRaisedIso = "2026-12-12") }, // on hold
        TestBills.clean("Ganesh Traders", "G-3", "2026-10-01", today) { it.copy(isPaid = true) }, // paid: left out
        TestBills.clean("Our Unit", "S-1", "2026-11-01", today) { it.copy(direction = Direction.SALE, buyerName = "Buyer") }
    )

    @Test
    fun buckets_countFromThePayByDate() {
        assertEquals(Bucket.LATE_31_60, AgeingReport.bucketFor(results[0], LocalDate.parse(today)))
        assertEquals(Bucket.LATE_90_PLUS, AgeingReport.bucketFor(results[1], LocalDate.parse(today)))
        assertEquals(Bucket.NOT_DUE, AgeingReport.bucketFor(results[2], LocalDate.parse(today)))
        assertEquals(Bucket.ON_HOLD, AgeingReport.bucketFor(results[3], LocalDate.parse(today)))
    }

    @Test
    fun payables_groupBySupplier_mostOverdueFirst_paidLeftOut() {
        val report = AgeingReport.build(results, Direction.PURCHASE, LocalDate.parse(today))
        assertEquals(listOf("Shree Balaji Packaging", "Ganesh Traders"), report.rows.map { it.counterparty })
        val balaji = report.rows[0]
        assertEquals(2, balaji.bills)
        assertEquals(4708.2, balaji.byBucketInr[Bucket.LATE_31_60]!!, 0.001) // payable, not the disputed invoice total
        assertEquals(1180.0, balaji.byBucketInr[Bucket.LATE_90_PLUS]!!, 0.001)
        assertTrue(balaji.interestInr > 0.0)
        assertEquals(2, report.rows[1].bills) // the paid bill isn't counted
        assertEquals(4708.2 + 1180.0 + 1180.0 + 1180.0, report.totalInr, 0.001)
    }

    @Test
    fun receivables_areSeparate() {
        val report = AgeingReport.build(results, Direction.SALE, LocalDate.parse(today))
        assertEquals(listOf("Buyer"), report.rows.map { it.counterparty })
        assertEquals(1180.0, report.totalsByBucketInr[Bucket.LATE_31_60]!!, 0.001)
    }

    @Test
    fun csv_hasOneRowPerCounterparty() {
        val csv = AgeingReport.toCsv(AgeingReport.build(results, Direction.PURCHASE, LocalDate.parse(today)))
        val lines = csv.lines()
        assertEquals(3, lines.size)
        assertTrue(lines[0].startsWith("Counterparty,Bills,On hold (objection open),Not due yet"))
        assertTrue(lines[1].startsWith("Shree Balaji Packaging,2,"))
    }
}
