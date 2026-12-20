package com.khatasync.domain

/**
 * Rule values in one place, so a change in the law or the bank rate is a one-line update.
 * Keep in step with paytm-credit/paytmkhata/rules.json.
 */
object MsmedRules {
    /** RBI Bank Rate 6.25% after the MPC decision of December 2026 (repo 6.00%). Update when RBI changes it. */
    const val RBI_BANK_RATE = 0.0625

    /** Section 16: compound interest with monthly rests at three times the RBI Bank Rate. */
    const val INTEREST_MULTIPLE_OF_BANK_RATE = 3.0

    const val STATUTORY_ANNUAL_RATE = RBI_BANK_RATE * INTEREST_MULTIPLE_OF_BANK_RATE

    /** Statutory interest on [amountInr] for [daysOverdue] days past the pay-by date. Zero when not overdue. */
    fun interestInr(amountInr: Double, daysOverdue: Long): Double {
        if (daysOverdue <= 0 || amountInr <= 0.0) return 0.0
        val months = daysOverdue / 30.0
        return amountInr * (Math.pow(1.0 + STATUTORY_ANNUAL_RATE / 12.0, months) - 1.0)
    }
}
