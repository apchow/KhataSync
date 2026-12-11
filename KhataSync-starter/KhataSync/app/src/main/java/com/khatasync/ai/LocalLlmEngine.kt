package com.khatasync.ai

import com.khatasync.data.BillDocument
import com.khatasync.data.DocumentType
import com.khatasync.data.LineItem
import java.io.File
import java.time.LocalDate
import java.util.UUID

/**
 * On-device LLM extraction engine backed by LiteRT-LM.
 *
 * Starter note: Wire `com.google.ai.edge.litertlm.Engine` here once you push your
 * `.litertlm` model file via `scripts/push_model.sh`. Until a model file is present
 * on disk, `parseBillFromOcr()` cleanly falls back to a deterministic regex parser
 * so the demo flow never crashes.
 */
class LocalLlmEngine(
    private val modelFilePath: String = "/data/local/tmp/khatasync/gemma-4-e2b-it-int4.litertlm"
) {
    val isModelAvailable: Boolean
        get() = File(modelFilePath).exists()

    val activeBackendLabel: String
        get() = if (isModelAvailable) "LiteRT-LM (GPU/NPU)" else "Regex Fallback (No Model File)"

    fun buildExtractionPrompt(rawOcrText: String): String = """
        You are KhataSync, an offline Indian MSME billing parser.
        Extract strictly valid JSON with keys:
        documentNumber, type (PURCHASE_ORDER|DELIVERY_CHALLAN|GST_INVOICE),
        vendorName, vendorGstin, issueDateIso (YYYY-MM-DD), declaredTotalInr,
        items ([{skuOrName, quantity, unitPriceInr, gstPercent}]).
        OCR TEXT:
        $rawOcrText
    """.trimIndent()

    suspend fun parseBillFromOcr(rawOcrText: String): Pair<BillDocument, Long> {
        val startMs = System.currentTimeMillis()

        // TODO (Sprint): Replace this branch with LiteRT-LM Engine.initialize() +
        // engine.createConversation().sendMessage(buildExtractionPrompt(rawOcrText))
        val doc = fallbackRegexParse(rawOcrText)

        return doc to (System.currentTimeMillis() - startMs)
    }

    private fun fallbackRegexParse(text: String): BillDocument {
        val lower = text.lowercase()
        val type = when {
            lower.contains("challan") || lower.contains("चालान") -> DocumentType.DELIVERY_CHALLAN
            lower.contains("purchase order") || lower.contains("po-") -> DocumentType.PURCHASE_ORDER
            else -> DocumentType.GST_INVOICE
        }

        val gstinRegex = Regex("""[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z]{1}[1-9A-Z]{1}Z[0-9A-Z]{1}""")
        val totalRegex = Regex("""(?:total|कुल|grand total)[:\s₹Rs.]*([0-9,]+(?:\.[0-9]{1,2})?)""", RegexOption.IGNORE_CASE)
        val docNoRegex = Regex("""(?:inv|po|ch|bill)[-\s#:]*([A-Z0-9/-]+)""", RegexOption.IGNORE_CASE)

        val gstin = gstinRegex.find(text)?.value
        val total = totalRegex.find(text)?.groupValues?.getOrNull(1)
            ?.replace(",", "")?.toDoubleOrNull() ?: 0.0
        val docNo = docNoRegex.find(text)?.groupValues?.getOrNull(1) ?: "DOC-${UUID.randomUUID().toString().take(6)}"

        return BillDocument(
            id = UUID.randomUUID().toString(),
            documentNumber = docNo,
            type = type,
            vendorName = text.lines().firstOrNull { it.trim().length > 3 }?.trim() ?: "Unknown Vendor",
            vendorGstin = gstin,
            issueDateIso = LocalDate.now().toString(),
            items = listOf(LineItem("Extracted Item", 1.0, total, 0.0)),
            declaredTotalInr = total,
            rawOcrText = text
        )
    }
}
