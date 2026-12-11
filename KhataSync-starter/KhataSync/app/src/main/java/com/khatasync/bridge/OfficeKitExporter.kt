package com.khatasync.bridge

import com.khatasync.data.ReconciliationResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

/**
 * Exports reconciled MSME batches to Tally/TReDS-compatible CSV and pushes JSON
 * snapshots over local USB (`adb reverse tcp:8765 tcp:8765`) or local LAN to the
 * laptop Office Kit Companion during Green Light mode.
 */
object OfficeKitExporter {

    private val json = Json { prettyPrint = true }

    fun toTallyCsv(results: List<ReconciliationResult>): String = buildString {
        appendLine("Reference,Vendor,Status,InvoiceTotalINR,DaysElapsed,DaysRemainingMSMED,StatutoryInterestINR,Discrepancies")
        results.forEach { r ->
            val issues = r.discrepancies.joinToString(" | ") { "${it.field}: ${it.expected} vs ${it.actual}" }
            appendLine(
                ""${r.referenceKey}","${r.vendorName}",${r.severity},${"%.2f".format(r.invoiceTotalInr)}," +
                    "${r.daysElapsed},${r.daysRemainingMsmed},${"%.2f".format(r.estimatedStatutoryInterestInr)},"$issues""
            )
        }
    }

    suspend fun pushToLocalCompanion(
        results: List<ReconciliationResult>,
        endpointUrl: String = "http://127.0.0.1:8765/sync"
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val payload = json.encodeToString(results)
            val conn = (URL(endpointUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 2500
                readTimeout = 2500
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
            }
            OutputStreamWriter(conn.outputStream).use { it.write(payload) }
            val code = conn.responseCode
            conn.disconnect()
            "Synced ${results.size} records (HTTP $code)"
        }
    }
}
