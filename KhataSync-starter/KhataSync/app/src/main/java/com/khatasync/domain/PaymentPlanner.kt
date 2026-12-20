package com.khatasync.domain

import com.khatasync.data.Direction
import com.khatasync.data.ReconciliationResult
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Which supplier bills to pay first when cash is short.
 *
 * Every rupee figure comes from the matcher and the clock, and the order is plain rules
 * a shop owner can check:
 *  1. Late bills to covered suppliers whose Section 43B(h) deduction is still saveable before 31 March.
 *  2. Other late bills to covered suppliers (Section 16 interest keeps compounding), oldest first.
 *  3. Bills that fall due within the planning window, earliest pay-by date first.
 *  4. Everything else, earliest pay-by date first.
 * Within the same rank, covered (micro and small) suppliers come before others.
 * Only the payable amount is planned, never the disputed part, and a bill on hold for an objection is skipped.
 */
object PaymentPlanner {

    enum class Reason(val label: String) {
        SAVE_43BH("Late, and paying before 31 March keeps the tax deduction"),
        STOP_INTEREST("Late, and MSMED interest is adding up"),
        DUE_SOON("Falls due soon"),
        LATER("Not urgent")
    }

    data class PlannedPayment(
        val referenceKey: String,
        val payee: String,
        val payBy: LocalDate,
        val amountInr: Double,
        val fullAmountInr: Double,
        val reason: Reason,
        val interestAvoidedInr: Double // interest that would build over the window if this part stayed unpaid
    ) {
        val isPartial: Boolean get() = amountInr + 0.005 < fullAmountInr
    }

    data class Plan(
        val cashAvailableInr: Double,
        val payments: List<PlannedPayment>,
        val unfunded: List<PlannedPayment>, // what the cash couldn't cover, in the same order
        val cashLeftInr: Double,
        val interestAvoidedInr: Double,
        val deductionProtectedInr: Double, // taxable value whose 43B(h) deduction stays in the year of purchase
        val shortfallInr: Double, // cash still needed to clear every bill that is late or due in the window
        val skippedOnHold: List<String>
    )

    /**
     * @param windowDays bills with a pay-by date within this many days count as due soon.
     * @param allowPartial pay part of a bill when the cash doesn't cover all of it.
     */
    fun plan(
        results: List<ReconciliationResult>,
        cashAvailableInr: Double,
        today: LocalDate,
        windowDays: Long = 7,
        allowPartial: Boolean = true
    ): Plan {
        val open = results.filter { it.direction == Direction.PURCHASE && !it.isPaid && it.payableInr > 0.0 }
        val onHold = open.filter { it.payByIso == null }.map { it.referenceKey }

        data class Candidate(
            val r: ReconciliationResult,
            val payBy: LocalDate,
            val reason: Reason,
            val tax: Section43BhCalculator.Status
        )

        val candidates = open.mapNotNull { r ->
            val payBy = r.payByIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return@mapNotNull null
            val late = today.isAfter(payBy)
            val tax = Section43BhCalculator.assess(r, today)
            val reason = when {
                late && r.statuteApplies && tax.status == Section43BhCalculator.Status.LATE_PAY_BEFORE_YEAR_END -> Reason.SAVE_43BH
                late && r.statuteApplies -> Reason.STOP_INTEREST
                ChronoUnit.DAYS.between(today, payBy) <= windowDays -> Reason.DUE_SOON
                else -> Reason.LATER
            }
            Candidate(r, payBy, reason, tax.status)
        }.sortedWith(
            compareBy<Candidate> { it.reason.ordinal }
                .thenBy { if (it.r.statuteApplies) 0 else 1 }
                .thenBy { it.payBy }
                .thenByDescending { it.r.payableInr }
        )

        var cash = cashAvailableInr.coerceAtLeast(0.0)
        val paid = mutableListOf<PlannedPayment>()
        val unfunded = mutableListOf<PlannedPayment>()
        var deductionProtected = 0.0

        candidates.forEach { c ->
            val full = c.r.payableInr
            val pay = when {
                cash + 0.005 >= full -> full
                allowPartial -> cash
                else -> 0.0
            }
            val horizonEnd = maxOf(today, c.payBy).plusDays(windowDays)
            val lateDaysAtHorizon = if (c.r.statuteApplies) ChronoUnit.DAYS.between(c.payBy, horizonEnd) else 0L
            val lateDaysNow = if (c.r.statuteApplies) ChronoUnit.DAYS.between(c.payBy, today) else 0L
            fun avoided(amount: Double) = round2(
                MsmedRules.interestInr(amount, lateDaysAtHorizon) - MsmedRules.interestInr(amount, lateDaysNow)
            )
            if (pay > 0.005) {
                paid += PlannedPayment(c.r.referenceKey, c.r.counterpartyName, c.payBy, round2(pay), full, c.reason, avoided(pay))
                cash -= pay
                if (c.tax in KEEPS_DEDUCTION) {
                    deductionProtected += c.r.payableTaxableInr * (pay / full)
                }
            }
            val rest = full - pay
            if (rest > 0.005) {
                unfunded += PlannedPayment(c.r.referenceKey, c.r.counterpartyName, c.payBy, round2(rest), full, c.reason, avoided(rest))
            }
        }

        val shortfall = unfunded.filter { it.reason != Reason.LATER }.sumOf { it.amountInr }
        return Plan(
            cashAvailableInr = cashAvailableInr,
            payments = paid,
            unfunded = unfunded,
            cashLeftInr = round2(cash),
            interestAvoidedInr = round2(paid.sumOf { it.interestAvoidedInr }),
            deductionProtectedInr = round2(deductionProtected),
            shortfallInr = round2(shortfall),
            skippedOnHold = onHold
        )
    }

    /** Paying today keeps the expense in the year of purchase for bills in these states. */
    private val KEEPS_DEDUCTION = setOf(
        Section43BhCalculator.Status.ON_TRACK,
        Section43BhCalculator.Status.DUE_BEFORE_YEAR_END,
        Section43BhCalculator.Status.LATE_PAY_BEFORE_YEAR_END
    )

    private fun round2(x: Double) = Math.round(x * 100.0) / 100.0
}
