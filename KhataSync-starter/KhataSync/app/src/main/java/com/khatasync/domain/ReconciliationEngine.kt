package com.khatasync.domain

import com.khatasync.data.BillDocument
import com.khatasync.data.MatchSeverity
import com.khatasync.data.ReconciliationDiscrepancy
import com.khatasync.data.ReconciliationResult
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.pow

/**
 * Deterministic 3-Way Matcher (PO vs. Delivery Challan vs. GST Invoice)
 * paired with the Indian MSMED Act (Sections 15 & 16) 45-Day Cashflow Shield.
 */
object ReconciliationEngine {

    private const val MSMED_MAX_CREDIT_DAYS = 45L
    // Section 16: Compound interest with monthly rests at 3x RBI Bank Rate (~6.75% -> ~20.25% p.a.)
    private const val STATUTORY_ANNUAL_RATE = 0.2025

    fun reconcileThreeWay(
        po: BillDocument,
        challan: BillDocument,
        invoice: BillDocument,
        today: LocalDate = LocalDate.now()
    ): ReconciliationResult {
        val discrepancies = mutableListOf<ReconciliationDiscrepancy>()

        val challanMap = challan.items.associateBy { it.skuOrName.lowercase().trim() }
        val poMap = po.items.associateBy { it.skuOrName.lowercase().trim() }

        invoice.items.forEach { invItem ->
            val key = invItem.skuOrName.lowercase().trim()
            val poItem = poMap[key]
            val chItem = challanMap[key]

            if (chItem != null && abs(invItem.quantity - chItem.quantity) > 0.001) {
                val qtyDiff = invItem.quantity - chItem.quantity
                discrepancies += ReconciliationDiscrepancy(
                    field = "Qty (${invItem.skuOrName})",
                    expected = "${chItem.quantity} received (Challan)",
                    actual = "${invItem.quantity} billed (Invoice)",
                    impactInr = qtyDiff * invItem.unitPriceInr
                )
            }

            if (poItem != null && abs(invItem.unitPriceInr - poItem.unitPriceInr) > 0.5) {
                val rateDiff = invItem.unitPriceInr - poItem.unitPriceInr
                discrepancies += ReconciliationDiscrepancy(
                    field = "Rate (${invItem.skuOrName})",
                    expected = "₹${poItem.unitPriceInr} (PO)",
                    actual = "₹${invItem.unitPriceInr} (Invoice)",
                    impactInr = rateDiff * invItem.quantity
                )
            }
        }

        val computedTotal = invoice.items.sumOf { it.lineTotalInr }
        if (abs(computedTotal - invoice.declaredTotalInr) > 2.0) {
            discrepancies += ReconciliationDiscrepancy(
                field = "Invoice Total Math",
                expected = "₹${"%.2f".format(computedTotal)}",
                actual = "₹${"%.2f".format(invoice.declaredTotalInr)}",
                impactInr = invoice.declaredTotalInr - computedTotal
            )
        }

        val issueDate = runCatching { LocalDate.parse(invoice.issueDateIso) }.getOrDefault(today)
        val daysElapsed = ChronoUnit.DAYS.between(issueDate, today).coerceAtLeast(0L)
        val daysRemaining = MSMED_MAX_CREDIT_DAYS - daysElapsed

        val interestInr = if (!invoice.isPaid && daysElapsed > MSMED_MAX_CREDIT_DAYS) {
            val overdueMonths = (daysElapsed - MSMED_MAX_CREDIT_DAYS) / 30.0
            val monthlyRate = STATUTORY_ANNUAL_RATE / 12.0
            invoice.declaredTotalInr * ((1.0 + monthlyRate).pow(overdueMonths) - 1.0)
        } else {
            0.0
        }

        val severity = when {
            discrepancies.isNotEmpty() -> MatchSeverity.DISCREPANCY
            !invoice.isPaid && daysRemaining <= 5 -> MatchSeverity.WARNING
            else -> MatchSeverity.MATCHED
        }

        return ReconciliationResult(
            referenceKey = "${po.documentNumber} / ${invoice.documentNumber}",
            vendorName = invoice.vendorName,
            severity = severity,
            discrepancies = discrepancies,
            invoiceTotalInr = invoice.declaredTotalInr,
            daysElapsed = daysElapsed,
            daysRemainingMsmed = daysRemaining,
            estimatedStatutoryInterestInr = interestInr
        )
    }

    fun draftWhatsappReminder(result: ReconciliationResult): String {
        return if (result.daysRemainingMsmed < 0) {
            "Namaste ${result.vendorName}, Invoice ${result.referenceKey} (₹${"%.2f".format(result.invoiceTotalInr)}) " +
                "is overdue by ${abs(result.daysRemainingMsmed)} days beyond the 45-day MSMED Act limit. " +
                "Estimated statutory interest accrued: ₹${"%.2f".format(result.estimatedStatutoryInterestInr)}. " +
                "Kindly clear payment at the earliest."
        } else {
            "Namaste ${result.vendorName}, gentle reminder: Invoice ${result.referenceKey} " +
                "(₹${"%.2f".format(result.invoiceTotalInr)}) is due in ${result.daysRemainingMsmed} days " +
                "under the 45-day MSMED payment cycle. Thank you!"
        }
    }
}
