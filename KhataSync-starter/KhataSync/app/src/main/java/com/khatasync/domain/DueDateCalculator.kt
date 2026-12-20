package com.khatasync.domain

import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * MSMED Act 2006 payment clock (Sections 2(b), 15 and 16).
 *
 * - The clock starts on the day of acceptance: the day goods are delivered, or, if the
 *   buyer objects in writing within 15 days of delivery, the day the supplier removes
 *   the objection. It is not the invoice date.
 * - No written agreement: pay before the appointed day (the day after 15 days from acceptance).
 * - Written agreement: pay by the agreed day, capped at 45 days from acceptance.
 * - Section 16 interest runs from the day after the pay-by date.
 *
 * "15 days from acceptance" excludes the acceptance day itself (General Clauses Act s.9),
 * so delivery on 22 Oct gives pay-by 6 Nov and interest from 7 Nov. Confirm with a CA.
 */
object DueDateCalculator {

    const val NO_AGREEMENT_DAYS = 15L
    const val MAX_AGREED_DAYS = 45L
    const val OBJECTION_WINDOW_DAYS = 15L

    data class PaymentClock(
        val deliveryDate: LocalDate,
        val acceptanceDate: LocalDate?, // null while a timely objection is unresolved (clock paused)
        val payBy: LocalDate?,
        val appointedDay: LocalDate?, // interest runs from here
        val periodDays: Long,
        val basis: String,
        val statuteApplies: Boolean = true
    ) {
        val isPaused: Boolean get() = acceptanceDate == null
    }

    fun compute(
        deliveryDate: LocalDate,
        writtenCreditDays: Int? = null,
        objectionRaised: LocalDate? = null,
        objectionResolved: LocalDate? = null,
        statuteApplies: Boolean = true
    ): PaymentClock {
        if (!statuteApplies) {
            // Outside the MSMED Act only the agreed terms matter, and they aren't capped at 45 days.
            val period = (writtenCreditDays?.toLong() ?: NO_AGREEMENT_DAYS).coerceAtLeast(0L)
            val basis = "MSMED clock doesn't apply to this supplier; " + if (writtenCreditDays != null) {
                "agreed terms of $period days from delivery"
            } else {
                "no agreed terms found, so $period days from delivery is assumed"
            }
            val payBy = deliveryDate.plusDays(period)
            return PaymentClock(
                deliveryDate = deliveryDate,
                acceptanceDate = deliveryDate,
                payBy = payBy,
                appointedDay = null,
                periodDays = period,
                basis = basis,
                statuteApplies = false
            )
        }
        val periodDays: Long
        val termsBasis: String
        if (writtenCreditDays == null) {
            periodDays = NO_AGREEMENT_DAYS
            termsBasis = "no written agreement: $NO_AGREEMENT_DAYS days from acceptance"
        } else {
            periodDays = writtenCreditDays.toLong().coerceIn(0L, MAX_AGREED_DAYS)
            termsBasis = if (writtenCreditDays > MAX_AGREED_DAYS) {
                "written agreement of $writtenCreditDays days, capped at $MAX_AGREED_DAYS days from acceptance"
            } else {
                "written agreement: $periodDays days from acceptance"
            }
        }

        val timelyObjection = objectionRaised != null &&
            ChronoUnit.DAYS.between(deliveryDate, objectionRaised) <= OBJECTION_WINDOW_DAYS
        val acceptance: LocalDate? = when {
            !timelyObjection -> deliveryDate
            objectionResolved == null -> null
            else -> maxOf(objectionResolved, deliveryDate)
        }

        val basis = when {
            acceptance == null -> "$termsBasis; paused until the written objection is resolved"
            timelyObjection -> "$termsBasis; accepted on objection removal"
            else -> "$termsBasis; accepted on delivery"
        }

        val payBy = acceptance?.plusDays(periodDays)
        return PaymentClock(
            deliveryDate = deliveryDate,
            acceptanceDate = acceptance,
            payBy = payBy,
            appointedDay = payBy?.plusDays(1),
            periodDays = periodDays,
            basis = basis
        )
    }
}
