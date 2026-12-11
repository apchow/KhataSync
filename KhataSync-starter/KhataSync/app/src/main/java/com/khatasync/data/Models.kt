package com.khatasync.data

import kotlinx.serialization.Serializable

@Serializable
enum class DocumentType {
    PURCHASE_ORDER,
    DELIVERY_CHALLAN,
    GST_INVOICE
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
    val isPaid: Boolean = false
)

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
    val daysElapsed: Long,
    val daysRemainingMsmed: Long,
    val estimatedStatutoryInterestInr: Double
)

@Serializable
data class TelemetrySnapshot(
    val thermalStatusLabel: String,
    val batteryTempCelsius: Float,
    val ocrLatencyMs: Long,
    val llmLatencyMs: Long,
    val activeBackend: String
)
