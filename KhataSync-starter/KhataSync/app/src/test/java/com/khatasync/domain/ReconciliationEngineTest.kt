package com.khatasync.domain

import com.khatasync.data.BillDocument
import com.khatasync.data.Direction
import com.khatasync.data.DocumentType
import com.khatasync.data.LineItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Uses the same bills as sample-data/sample_bills.json. */
class ReconciliationEngineTest {

    private val po = BillDocument(
        id = "po-1",
        documentNumber = "PO-2026-104",
        type = DocumentType.PURCHASE_ORDER,
        vendorName = "Shree Balaji Packaging",
        vendorGstin = "29ABCDE1234F1Z5",
        issueDateIso = "2026-10-20",
        items = listOf(LineItem("Corrugated Boxes 12x12", 100.0, 42.0, 18.0)),
        declaredTotalInr = 4956.0
    )
    private val challan = po.copy(
        id = "ch-1",
        documentNumber = "CH-882",
        type = DocumentType.DELIVERY_CHALLAN,
        issueDateIso = "2026-10-22",
        items = listOf(LineItem("Corrugated Boxes 12x12", 95.0, 42.0, 18.0)),
        declaredTotalInr = 4708.2
    )
    private val invoice = po.copy(
        id = "inv-1",
        documentNumber = "INV-2026-991",
        type = DocumentType.GST_INVOICE,
        issueDateIso = "2026-10-24",
        items = listOf(LineItem("Corrugated Boxes 12x12", 100.0, 45.0, 18.0)),
        declaredTotalInr = 5310.0
    )

    private fun run(inv: BillDocument = invoice, p: BillDocument = po, today: String = "2026-11-01") =
        ReconciliationEngine.reconcileThreeWay(p, challan, inv, LocalDate.parse(today))

    @Test
    fun sampleBills_clockStartsAtDeliveryNotInvoiceDate() {
        val r = run()
        assertEquals("2026-10-22", r.deliveryDateIso)
        assertEquals("2026-10-22", r.acceptanceDateIso)
        assertEquals("2026-11-06", r.payByIso) // not 2026-12-08 (invoice date + 45)
        assertEquals(5L, r.daysRemainingMsmed)
        assertEquals(10L, r.daysElapsed)
    }

    @Test
    fun writtenAgreementOnPo_isCappedAt45DaysFromDelivery() {
        val r = run(p = po.copy(writtenCreditDays = 60))
        assertEquals("2026-12-06", r.payByIso)
    }

    @Test
    fun objectionOnInvoice_movesAcceptance() {
        val r = run(inv = invoice.copy(objectionRaisedIso = "2026-10-25", objectionResolvedIso = "2026-10-30"))
        assertEquals("2026-10-30", r.acceptanceDateIso)
        assertEquals("2026-11-14", r.payByIso)
    }

    @Test
    fun interest_startsTheDayAfterPayBy() {
        assertEquals(0.0, run(today = "2026-11-06").estimatedStatutoryInterestInr, 0.0)
        assertTrue(run(today = "2026-11-07").estimatedStatutoryInterestInr > 0.0)
        assertTrue(run(inv = invoice.copy(isPaid = true), today = "2026-12-20").estimatedStatutoryInterestInr == 0.0)
    }

    @Test
    fun purchaseReminder_neverAsksTheVendorToPay() {
        listOf("2026-11-01", "2026-12-20").forEach { day ->
            val r = run(today = day)
            assertEquals(Direction.PURCHASE, r.direction)
            val msg = ReconciliationEngine.draftWhatsappReminder(r)
            assertFalse(msg.startsWith("Namaste Shree Balaji Packaging"))
            assertFalse(msg.contains("Kindly clear payment"))
            assertTrue(msg.contains("2026-11-06"))
            assertTrue(msg.contains("owe") || msg.startsWith("Pay Shree Balaji Packaging"))
        }
    }

    @Test
    fun saleReminder_asksTheBuyerToPay() {
        val sale = invoice.copy(
            direction = Direction.SALE,
            vendorName = "Our Unit",
            buyerName = "Bigger Buyer Pvt Ltd"
        )
        val r = run(inv = sale, today = "2026-11-26")
        assertEquals("Bigger Buyer Pvt Ltd", r.counterpartyName)
        val msg = ReconciliationEngine.draftWhatsappReminder(r)
        assertTrue(msg.startsWith("Namaste Bigger Buyer Pvt Ltd"))
        assertTrue(msg.contains("overdue by 20 days"))
        assertTrue(msg.contains("Kindly clear payment"))
    }
}
