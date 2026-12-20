package com.khatasync.domain

import com.khatasync.data.BillDocument
import com.khatasync.data.Direction
import com.khatasync.data.MatchSeverity
import com.khatasync.data.ReconciliationDiscrepancy
import com.khatasync.data.ReconciliationResult
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs

/**
 * Deterministic 3-Way Matcher (PO vs. Delivery Challan vs. GST Invoice)
 * paired with the Indian MSMED Act (Sections 15 & 16) payment clock, counted from
 * delivery (see [DueDateCalculator]), not from the invoice date.
 */
object ReconciliationEngine {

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

        // The clock starts at delivery (the challan date), not at the invoice date.
        fun parse(iso: String?): LocalDate? = iso?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val deliveryDate = parse(challan.issueDateIso) ?: parse(invoice.issueDateIso) ?: today
        val clock = DueDateCalculator.compute(
            deliveryDate = deliveryDate,
            writtenCreditDays = invoice.writtenCreditDays ?: po.writtenCreditDays,
            objectionRaised = parse(invoice.objectionRaisedIso),
            objectionResolved = parse(invoice.objectionResolvedIso),
            statuteApplies = invoice.msmedApplies
        )

        val daysElapsed = clock.acceptanceDate?.let { ChronoUnit.DAYS.between(it, today).coerceAtLeast(0L) } ?: 0L
        // While a written objection is open the clock is paused, so the full period remains.
        val daysRemaining = clock.payBy?.let { ChronoUnit.DAYS.between(today, it) } ?: clock.periodDays
        val daysOverdue = -daysRemaining

        // Section 16 interest: only for covered suppliers, from the day after pay-by (rate in [MsmedRules]).
        val isPaid = invoice.isPaid || invoice.paidOnIso != null
        val interestInr = if (!isPaid && clock.statuteApplies) {
            MsmedRules.interestInr(invoice.declaredTotalInr, daysOverdue)
        } else {
            0.0
        }

        val payable = if (discrepancies.isEmpty()) invoice.declaredTotalInr else DisputeDesk.acceptedAmountInr(po, challan, invoice)
        val payableTaxable = if (discrepancies.isEmpty()) {
            invoice.items.sumOf { it.quantity * it.unitPriceInr }
        } else {
            DisputeDesk.acceptedTaxableInr(po, challan, invoice)
        }

        val severity = when {
            discrepancies.isNotEmpty() -> MatchSeverity.DISCREPANCY
            !isPaid && daysRemaining <= 5 -> MatchSeverity.WARNING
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
            estimatedStatutoryInterestInr = interestInr,
            direction = invoice.direction,
            counterpartyName = if (invoice.direction == Direction.SALE) {
                invoice.buyerName ?: invoice.vendorName
            } else {
                invoice.vendorName
            },
            deliveryDateIso = deliveryDate.toString(),
            acceptanceDateIso = clock.acceptanceDate?.toString(),
            payByIso = clock.payBy?.toString(),
            clockBasis = clock.basis,
            invoiceDateIso = invoice.issueDateIso,
            isPaid = isPaid,
            paidOnIso = invoice.paidOnIso,
            statuteApplies = clock.statuteApplies,
            payableInr = round2(payable),
            disputedInr = round2(invoice.declaredTotalInr - payable),
            payableTaxableInr = round2(payableTaxable)
        )
    }

    private fun round2(x: Double): Double = Math.round(x * 100.0) / 100.0

    /**
     * SALE: the user is the supplier, so the message goes to the buyer and asks for payment.
     * PURCHASE: the user owes the vendor, so this is a note to the user to pay on time.
     * It never asks the vendor to pay.
     */
    fun draftWhatsappReminder(result: ReconciliationResult): String {
        val amount = "₹${"%.2f".format(result.invoiceTotalInr)}"
        val payBy = result.payByIso ?: "on hold (written objection open)"
        return when (result.direction) {
            Direction.SALE -> if (result.daysRemainingMsmed < 0) {
                "Namaste ${result.counterpartyName}, Invoice ${result.referenceKey} ($amount) " +
                    "was due on $payBy under the MSMED Act (${result.clockBasis}) and is overdue by " +
                    "${abs(result.daysRemainingMsmed)} days. " +
                    "Estimated statutory interest accrued: ₹${"%.2f".format(result.estimatedStatutoryInterestInr)}. " +
                    "Kindly clear payment at the earliest."
            } else {
                "Namaste ${result.counterpartyName}, gentle reminder: Invoice ${result.referenceKey} " +
                    "($amount) is due on $payBy (${result.daysRemainingMsmed} days left) " +
                    "under the MSMED Act payment rule. Thank you!"
            }
            Direction.PURCHASE -> if (result.daysRemainingMsmed < 0) {
                "Payment overdue: you owe ${result.vendorName} $amount for ${result.referenceKey}. " +
                    "MSMED pay-by date was $payBy (${result.clockBasis}), " +
                    "${abs(result.daysRemainingMsmed)} days ago. " +
                    "Estimated statutory interest you may owe: ₹${"%.2f".format(result.estimatedStatutoryInterestInr)}."
            } else {
                "Pay ${result.vendorName} $amount for ${result.referenceKey} by $payBy " +
                    "(${result.daysRemainingMsmed} days left, ${result.clockBasis}) to avoid MSMED interest."
            }
        }
    }
}
