package com.khatasync.domain

import com.khatasync.data.BillDocument
import com.khatasync.data.DocumentType
import com.khatasync.data.LineItem
import com.khatasync.data.ReconciliationResult
import java.time.LocalDate

/** Builders shared by the tests. The default purchase is the one in sample-data/sample_bills.json. */
object TestBills {
    val po = BillDocument(
        id = "po-1",
        documentNumber = "PO-2026-104",
        type = DocumentType.PURCHASE_ORDER,
        vendorName = "Shree Balaji Packaging",
        vendorGstin = "29ABCDE1234F1Z5",
        issueDateIso = "2026-10-20",
        items = listOf(LineItem("Corrugated Boxes 12x12", 100.0, 42.0, 18.0)),
        declaredTotalInr = 4956.0
    )
    val challan = po.copy(
        id = "ch-1",
        documentNumber = "CH-882",
        type = DocumentType.DELIVERY_CHALLAN,
        issueDateIso = "2026-10-22",
        items = listOf(LineItem("Corrugated Boxes 12x12", 95.0, 42.0, 18.0)),
        declaredTotalInr = 4708.2
    )
    val invoice = po.copy(
        id = "inv-1",
        documentNumber = "INV-2026-991",
        type = DocumentType.GST_INVOICE,
        issueDateIso = "2026-10-24",
        items = listOf(LineItem("Corrugated Boxes 12x12", 100.0, 45.0, 18.0)),
        declaredTotalInr = 5310.0
    )

    fun sample(today: String, inv: BillDocument = invoice): ReconciliationResult =
        ReconciliationEngine.reconcileThreeWay(po, challan, inv, LocalDate.parse(today))

    /** A clean purchase (all three papers agree) of [qty] units at ₹100 + 18% GST. */
    fun clean(
        vendor: String,
        number: String,
        delivered: String,
        today: String,
        qty: Double = 10.0,
        transform: (BillDocument) -> BillDocument = { it }
    ): ReconciliationResult {
        val items = listOf(LineItem("Item", qty, 100.0, 18.0))
        val base = BillDocument(
            id = number,
            documentNumber = number,
            type = DocumentType.GST_INVOICE,
            vendorName = vendor,
            issueDateIso = delivered,
            items = items,
            declaredTotalInr = qty * 118.0
        )
        val p = base.copy(id = "po-$number", documentNumber = "PO-$number", type = DocumentType.PURCHASE_ORDER)
        val c = base.copy(id = "ch-$number", documentNumber = "CH-$number", type = DocumentType.DELIVERY_CHALLAN)
        return ReconciliationEngine.reconcileThreeWay(p, c, transform(base), LocalDate.parse(today))
    }
}
