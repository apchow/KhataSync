package com.khatasync.domain

import com.khatasync.data.BillDocument
import com.khatasync.data.ReconciliationResult
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Turns the matcher's mismatches into something the shop can act on:
 * the amount it actually owes, the last day to object in writing, and the
 * written objection and debit note it can send. KhataSync only drafts them.
 *
 * A written objection within 15 days of delivery moves the MSMED day of acceptance
 * (Section 2(b)), so raising it on time matters for both the pay-by date and Section 43B(h).
 */
object DisputeDesk {

    private fun key(name: String) = name.lowercase().trim()

    /** Received quantity at the lower of the ordered and challan rate, before GST. */
    fun acceptedTaxableInr(po: BillDocument?, challan: BillDocument?, invoice: BillDocument): Double {
        if (challan == null) return invoice.items.sumOf { it.quantity * it.unitPriceInr }
        val ordered = po?.items?.associateBy { key(it.skuOrName) } ?: emptyMap()
        return challan.items.sumOf { c ->
            val p = ordered[key(c.skuOrName)]
            val rate = if (p != null) minOf(c.unitPriceInr, p.unitPriceInr) else c.unitPriceInr
            c.quantity * rate
        }
    }

    /** What the shop should pay: received quantity at the ordered rate, with GST. */
    fun acceptedAmountInr(po: BillDocument?, challan: BillDocument?, invoice: BillDocument): Double {
        if (challan == null) return invoice.declaredTotalInr
        val ordered = po?.items?.associateBy { key(it.skuOrName) } ?: emptyMap()
        return challan.items.sumOf { c ->
            val p = ordered[key(c.skuOrName)]
            val rate = if (p != null) minOf(c.unitPriceInr, p.unitPriceInr) else c.unitPriceInr
            c.quantity * rate * (1.0 + c.gstPercent / 100.0)
        }
    }

    data class ObjectionWindow(
        val lastDay: LocalDate,
        val daysLeft: Long, // negative once the window has closed
        val isOpen: Boolean
    )

    /** The written objection must be made within 15 days of delivery to move the day of acceptance. */
    fun objectionWindow(deliveryDate: LocalDate, today: LocalDate): ObjectionWindow {
        val last = deliveryDate.plusDays(DueDateCalculator.OBJECTION_WINDOW_DAYS)
        val left = ChronoUnit.DAYS.between(today, last)
        return ObjectionWindow(lastDay = last, daysLeft = left, isOpen = left >= 0)
    }

    /** A dated written objection built only from the mismatch list. The shop sends it. */
    fun draftObjection(result: ReconciliationResult, supplierGstin: String?, today: LocalDate): String {
        val lines = mutableListOf(
            "To: ${result.vendorName}" + (supplierGstin?.let { " (GSTIN $it)" } ?: ""),
            "Date: $today",
            "Subject: Objection to ${result.referenceKey} for goods delivered on ${result.deliveryDateIso}",
            "",
            "We received the goods but can't accept this invoice as billed, for these reasons:"
        )
        result.discrepancies.forEach { d ->
            lines += "- ${d.field}: expected ${d.expected}, but ${d.actual} (₹${money(d.impactInr)})"
        }
        lines += ""
        lines += "Please send a credit note or a revised invoice for ₹${money(result.payableInr)}. " +
            "We will pay within the agreed period once this is resolved."
        lines += ""
        lines += "Regards"
        return lines.joinToString("\n")
    }

    data class DebitNoteLine(val description: String, val taxableInr: Double, val gstInr: Double) {
        val totalInr: Double get() = taxableInr + gstInr
    }

    /**
     * Debit note lines for the gap between the invoice and what was received at the ordered rate:
     * one line for short supply and one for the rate difference on what was received.
     */
    fun debitNoteLines(po: BillDocument?, challan: BillDocument?, invoice: BillDocument): List<DebitNoteLine> {
        val received = challan?.items?.associateBy { key(it.skuOrName) } ?: emptyMap()
        val ordered = po?.items?.associateBy { key(it.skuOrName) } ?: emptyMap()
        val out = mutableListOf<DebitNoteLine>()
        invoice.items.forEach { inv ->
            val gst = inv.gstPercent / 100.0
            val rcvQty = received[key(inv.skuOrName)]?.quantity ?: inv.quantity
            val shortQty = inv.quantity - rcvQty
            if (shortQty > 0.001) {
                val taxable = shortQty * inv.unitPriceInr
                out += DebitNoteLine("Short supply: ${fmt(shortQty)} × ${inv.skuOrName} at ₹${money(inv.unitPriceInr)}", taxable, taxable * gst)
            }
            val orderedRate = ordered[key(inv.skuOrName)]?.unitPriceInr
            if (orderedRate != null && inv.unitPriceInr - orderedRate > 0.5) {
                val qty = minOf(rcvQty, inv.quantity)
                val taxable = qty * (inv.unitPriceInr - orderedRate)
                out += DebitNoteLine(
                    "Rate difference: ₹${money(inv.unitPriceInr)} billed vs ₹${money(orderedRate)} ordered on ${fmt(qty)} × ${inv.skuOrName}",
                    taxable,
                    taxable * gst
                )
            }
        }
        return out
    }

    private fun money(x: Double) = String.format(java.util.Locale.US, "%,.2f", x)
    private fun fmt(x: Double) = if (x % 1.0 == 0.0) x.toLong().toString() else String.format(java.util.Locale.US, "%.2f", x)
}
