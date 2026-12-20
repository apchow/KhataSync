package com.khatasync.data

import kotlinx.serialization.Serializable

@Serializable
enum class DocumentType {
    PURCHASE_ORDER,
    DELIVERY_CHALLAN,
    GST_INVOICE
}

/** Which side of the bill the user is on: PURCHASE = user is the buyer and owes the vendor; SALE = user is the supplier. */
@Serializable
enum class Direction {
    PURCHASE,
    SALE
}

/** Udyam category of the supplier. Sections 15 and 16 of the MSMED Act (and so Section 43B(h)) cover MICRO and SMALL only. */
@Serializable
enum class MsmeCategory {
    MICRO,
    SMALL,
    MEDIUM,
    NOT_REGISTERED,
    UNKNOWN
}

/** What the supplier does. A trading-only Udyam registration doesn't get the MSMED payment protection. */
@Serializable
enum class MsmeActivity {
    MANUFACTURING,
    SERVICES,
    TRADING_ONLY,
    UNKNOWN
}

@Serializable
data class LineItem(
    val skuOrName: String,
    val quantity: Double,
    val unitPriceInr: Double,
    val gstPercent: Double = 18.0
) {
    val lineTotalInr: Double
        get() = quantity * unitPriceInr * (1.0 + gstPercent / 100.0)
}

@Serializable
data class BillDocument(
    val id: String,
    val documentNumber: String,
    val type: DocumentType,
    val vendorName: String,
    val vendorGstin: String? = null,
    val issueDateIso: String, // YYYY-MM-DD
    val items: List<LineItem>,
    val declaredTotalInr: Double,
    val rawOcrText: String = "",
    val isPaid: Boolean = false,
    val direction: Direction = Direction.PURCHASE,
    val buyerName: String? = null, // counterparty on a SALE bill
    // MSMED Act s.15 inputs. null writtenCreditDays = no written agreement (15-day rule applies).
    val writtenCreditDays: Int? = null,
    val objectionRaisedIso: String? = null, // written objection on delivery (YYYY-MM-DD)
    val objectionResolvedIso: String? = null, // day the supplier removed the objection (YYYY-MM-DD)
    // Who the supplier is under the MSMED Act. UNKNOWN is treated as covered, so the app errs towards paying on time.
    val supplierCategory: MsmeCategory = MsmeCategory.UNKNOWN,
    val supplierActivity: MsmeActivity = MsmeActivity.UNKNOWN,
    val paidOnIso: String? = null // day the bill was paid (YYYY-MM-DD), if known
) {
    /** Sections 15 and 16 apply to micro and small suppliers that aren't trading-only. UNKNOWN counts as covered. */
    val msmedApplies: Boolean
        get() = supplierCategory in setOf(MsmeCategory.MICRO, MsmeCategory.SMALL, MsmeCategory.UNKNOWN) &&
            supplierActivity != MsmeActivity.TRADING_ONLY
}

@Serializable
enum class MatchSeverity {
    MATCHED,
    WARNING,
    DISCREPANCY
}

@Serializable
data class ReconciliationDiscrepancy(
    val field: String,
    val expected: String,
    val actual: String,
    val impactInr: Double
)

@Serializable
data class ReconciliationResult(
    val referenceKey: String,
    val vendorName: String,
    val severity: MatchSeverity,
    val discrepancies: List<ReconciliationDiscrepancy>,
    val invoiceTotalInr: Double,
    val daysElapsed: Long, // days since the day of acceptance
    val daysRemainingMsmed: Long, // days left until the pay-by date (negative = overdue)
    val estimatedStatutoryInterestInr: Double,
    val direction: Direction = Direction.PURCHASE,
    val counterpartyName: String = vendorName,
    val deliveryDateIso: String = "",
    val acceptanceDateIso: String? = null, // null while a written objection is open
    val payByIso: String? = null,
    val clockBasis: String = "",
    val invoiceDateIso: String = "",
    val isPaid: Boolean = false,
    val paidOnIso: String? = null,
    val statuteApplies: Boolean = true,
    val payableInr: Double = invoiceTotalInr, // received quantity at the ordered rate, with GST
    val disputedInr: Double = 0.0, // invoice total minus the payable amount
    val payableTaxableInr: Double = payableInr // payable amount before GST
)

@Serializable
data class TelemetrySnapshot(
    val thermalStatusLabel: String,
    val batteryTempCelsius: Float,
    val ocrLatencyMs: Long,
    val llmLatencyMs: Long,
    val activeBackend: String
)
