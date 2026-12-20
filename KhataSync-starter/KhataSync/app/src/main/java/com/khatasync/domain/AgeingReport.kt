package com.khatasync.domain

import com.khatasync.data.Direction
import com.khatasync.data.ReconciliationResult
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Ageing of unpaid bills by days past their pay-by date, per supplier (payables) or per buyer
 * (receivables). Uses each bill's payable amount, so disputed rupees aren't counted as owed.
 */
object AgeingReport {

    enum class Bucket(val label: String) {
        ON_HOLD("On hold (objection open)"),
        NOT_DUE("Not due yet"),
        LATE_1_30("1-30 days late"),
        LATE_31_60("31-60 days late"),
        LATE_61_90("61-90 days late"),
        LATE_90_PLUS("Over 90 days late")
    }

    fun bucketFor(result: ReconciliationResult, today: LocalDate): Bucket {
        val payBy = result.payByIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return Bucket.ON_HOLD
        val late = ChronoUnit.DAYS.between(payBy, today)
        return when {
            late <= 0 -> Bucket.NOT_DUE
            late <= 30 -> Bucket.LATE_1_30
            late <= 60 -> Bucket.LATE_31_60
            late <= 90 -> Bucket.LATE_61_90
            else -> Bucket.LATE_90_PLUS
        }
    }

    data class Row(
        val counterparty: String,
        val bills: Int,
        val byBucketInr: Map<Bucket, Double>,
        val totalInr: Double,
        val interestInr: Double, // statutory interest so far on the late bills
        val oldestBucket: Bucket
    )

    data class Report(
        val direction: Direction,
        val asOf: LocalDate,
        val rows: List<Row>, // most overdue first
        val totalsByBucketInr: Map<Bucket, Double>,
        val totalInr: Double,
        val interestInr: Double
    )

    fun build(results: List<ReconciliationResult>, direction: Direction, today: LocalDate): Report {
        val open = results.filter { it.direction == direction && !it.isPaid }
        val rows = open.groupBy { it.counterpartyName }.map { (name, bills) ->
            val buckets = Bucket.values().associateWith { b ->
                round2(bills.filter { bucketFor(it, today) == b }.sumOf { it.payableInr })
            }
            Row(
                counterparty = name,
                bills = bills.size,
                byBucketInr = buckets,
                totalInr = round2(bills.sumOf { it.payableInr }),
                interestInr = round2(bills.sumOf { it.estimatedStatutoryInterestInr }),
                oldestBucket = bills.map { bucketFor(it, today) }.maxByOrNull { it.ordinal } ?: Bucket.NOT_DUE
            )
        }.sortedWith(compareByDescending<Row> { it.oldestBucket.ordinal }.thenByDescending { it.totalInr })

        val totals = Bucket.values().associateWith { b -> round2(rows.sumOf { it.byBucketInr[b] ?: 0.0 }) }
        return Report(
            direction = direction,
            asOf = today,
            rows = rows,
            totalsByBucketInr = totals,
            totalInr = round2(rows.sumOf { it.totalInr }),
            interestInr = round2(rows.sumOf { it.interestInr })
        )
    }

    /** CSV for a CA or a spreadsheet: one row per counterparty, one column per bucket. */
    fun toCsv(report: Report): String {
        val header = listOf("Counterparty", "Bills") + Bucket.values().map { it.label } + listOf("Total INR", "Interest INR")
        val lines = mutableListOf(header.joinToString(",") { csv(it) })
        report.rows.forEach { r ->
            lines += (listOf(csv(r.counterparty), r.bills.toString()) +
                Bucket.values().map { num(r.byBucketInr[it] ?: 0.0) } +
                listOf(num(r.totalInr), num(r.interestInr))).joinToString(",")
        }
        return lines.joinToString("\n")
    }

    private fun csv(s: String) = if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
    private fun num(x: Double) = String.format(java.util.Locale.US, "%.2f", x)
    private fun round2(x: Double) = Math.round(x * 100.0) / 100.0
}
