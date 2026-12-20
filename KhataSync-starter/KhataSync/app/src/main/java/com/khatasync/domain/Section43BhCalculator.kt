package com.khatasync.domain

import com.khatasync.data.Direction
import com.khatasync.data.ReconciliationResult
import java.time.LocalDate
import java.time.MonthDay

/**
 * Income Tax Act Section 43B(h): a sum the buyer owes a micro or small enterprise and doesn't pay
 * within the MSMED Section 15 time limit is deducted only in the year it is actually paid.
 *
 * So the real question for a buyer is not "is this bill late?" but "will it still be unpaid and
 * late on 31 March?". A late bill paid before the year ends still counts in that year; one that is
 * unpaid on 31 March moves the expense into a later year and raises this year's taxable profit.
 *
 * Estimates to help plan payments, not tax advice. Confirm with a CA.
 */
object Section43BhCalculator {

    enum class Status {
        /** A sale, a supplier the Act doesn't cover, or the clock is on hold for a written objection. */
        NOT_APPLICABLE,
        /** Paid by the pay-by date: deductible in the year of purchase. */
        PAID_ON_TIME,
        /** Paid late but within the same financial year: still deductible in that year. */
        PAID_LATE_SAME_YEAR,
        /** Paid late in a later financial year: deductible only in the year of payment. */
        PAID_LATE_DEFERRED,
        /** Unpaid, and the pay-by date is after 31 March and not yet passed: pay by that date to keep the deduction. */
        ON_TRACK,
        /** Unpaid, pay-by date not passed yet, and it falls on or before 31 March. */
        DUE_BEFORE_YEAR_END,
        /** Unpaid and late, but the year hasn't ended: paying before 31 March keeps the deduction. */
        LATE_PAY_BEFORE_YEAR_END,
        /** Unpaid and late, with no way left to pay inside the year of purchase: the expense moves to the year of payment. */
        DEFERRED
    }

    data class Assessment(
        val status: Status,
        val financialYear: String, // e.g. "2026-27"
        val yearEnd: LocalDate,
        val payBy: LocalDate?,
        val deductionAtRiskInr: Double, // taxable value whose deduction would move years
        val estimatedTaxImpactInr: Double?, // only when the caller gives a tax rate
        val actBy: LocalDate?, // the last day to pay to keep the deduction in the year of purchase
        val note: String
    ) {
        val atRisk: Boolean get() = status in setOf(Status.DUE_BEFORE_YEAR_END, Status.LATE_PAY_BEFORE_YEAR_END)
    }

    private val YEAR_END: MonthDay = MonthDay.of(3, 31)

    /** Indian financial year ending 31 March that contains [date]. */
    fun yearEndFor(date: LocalDate): LocalDate {
        val endThisYear = YEAR_END.atYear(date.year)
        return if (date.isAfter(endThisYear)) YEAR_END.atYear(date.year + 1) else endThisYear
    }

    fun financialYearLabel(yearEnd: LocalDate): String =
        "${yearEnd.year - 1}-${(yearEnd.year % 100).toString().padStart(2, '0')}"

    /**
     * @param taxRate the business's marginal income-tax rate (0.0 to 1.0), if known. Leave null to show
     *   only the deduction at risk, since the tax effect depends on the business's own rate.
     */
    fun assess(result: ReconciliationResult, today: LocalDate, taxRate: Double? = null): Assessment {
        // The expense is booked in the year of the invoice.
        val bookedOn = parse(result.invoiceDateIso) ?: parse(result.deliveryDateIso) ?: today
        val yearEnd = yearEndFor(bookedOn)
        val fy = financialYearLabel(yearEnd)
        val payBy = parse(result.payByIso)
        val amount = result.payableTaxableInr

        fun out(status: Status, atRisk: Double, actBy: LocalDate?, note: String) = Assessment(
            status = status,
            financialYear = fy,
            yearEnd = yearEnd,
            payBy = payBy,
            deductionAtRiskInr = atRisk,
            estimatedTaxImpactInr = taxRate?.let { round2(atRisk * it.coerceIn(0.0, 1.0)) },
            actBy = actBy,
            note = note
        )

        if (result.direction == Direction.SALE || !result.statuteApplies) {
            return out(Status.NOT_APPLICABLE, 0.0, null,
                if (result.direction == Direction.SALE) "Section 43B(h) is the buyer's concern, not the supplier's."
                else "The supplier isn't a micro or small enterprise covered by the MSMED Act, so 43B(h) doesn't apply.")
        }
        if (payBy == null) {
            return out(Status.NOT_APPLICABLE, 0.0, null,
                "The payment clock is on hold until the written objection is resolved.")
        }

        val paidOn = parse(result.paidOnIso)
        if (result.isPaid || paidOn != null) {
            val day = paidOn ?: return out(Status.PAID_ON_TIME, 0.0, null,
                "Marked paid without a date. Record the payment date to confirm the deduction year.")
            return when {
                !day.isAfter(payBy) -> out(Status.PAID_ON_TIME, 0.0, null,
                    "Paid by $payBy, so the expense counts in FY $fy.")
                !day.isAfter(yearEnd) -> out(Status.PAID_LATE_SAME_YEAR, 0.0, null,
                    "Paid after $payBy but within FY $fy, so the expense still counts in FY $fy.")
                else -> out(Status.PAID_LATE_DEFERRED, amount, null,
                    "Paid on $day, after $payBy and after the year ended, so the expense counts in FY ${financialYearLabel(yearEndFor(day))}, not FY $fy.")
            }
        }

        return when {
            payBy.isAfter(yearEnd) && !today.isAfter(payBy) -> out(Status.ON_TRACK, amount, payBy,
                "Pay by $payBy to keep ₹${money(amount)} of expense in FY $fy.")
            payBy.isAfter(yearEnd) -> out(Status.DEFERRED, amount, null,
                "Not paid by $payBy, so ₹${money(amount)} of expense counts only in the year it is paid.")
            !today.isAfter(payBy) -> out(Status.DUE_BEFORE_YEAR_END, amount, yearEnd,
                "Pay by $payBy to avoid interest. If it is still unpaid on $yearEnd, ₹${money(amount)} of expense moves out of FY $fy.")
            !today.isAfter(yearEnd) -> out(Status.LATE_PAY_BEFORE_YEAR_END, amount, yearEnd,
                "Already late. Paying by $yearEnd keeps ₹${money(amount)} of expense in FY $fy.")
            else -> out(Status.DEFERRED, amount, null,
                "Unpaid after $yearEnd, so ₹${money(amount)} of expense counts only in the year it is paid.")
        }
    }

    /** Year-end view for a CA: everything still unpaid that would move out of [yearEnd]'s financial year. */
    data class YearEndSummary(
        val financialYear: String,
        val yearEnd: LocalDate,
        val billsAtRisk: Int,
        val deductionAtRiskInr: Double,
        val alreadyDeferredInr: Double
    )

    fun yearEndSummary(results: List<ReconciliationResult>, today: LocalDate, yearEnd: LocalDate = yearEndFor(today)): YearEndSummary {
        val assessed = results.map { assess(it, today) }.filter { it.yearEnd == yearEnd }
        val risky = assessed.filter { it.atRisk }
        return YearEndSummary(
            financialYear = financialYearLabel(yearEnd),
            yearEnd = yearEnd,
            billsAtRisk = risky.size,
            deductionAtRiskInr = round2(risky.sumOf { it.deductionAtRiskInr }),
            alreadyDeferredInr = round2(
                assessed.filter { it.status == Status.DEFERRED || it.status == Status.PAID_LATE_DEFERRED }
                    .sumOf { it.deductionAtRiskInr }
            )
        )
    }

    private fun parse(iso: String?): LocalDate? = iso?.takeIf { it.isNotBlank() }?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
    private fun round2(x: Double) = Math.round(x * 100.0) / 100.0
    private fun money(x: Double) = String.format(java.util.Locale.US, "%,.2f", x)
}
