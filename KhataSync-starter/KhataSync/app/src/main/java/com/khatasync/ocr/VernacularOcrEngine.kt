package com.khatasync.ocr

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.tasks.await

data class OcrOutput(
    val combinedText: String,
    val latinText: String,
    val devanagariText: String,
    val latencyMs: Long
)

/**
 * 100% offline dual-script OCR engine using bundled ML Kit models.
 * Works cleanly in Airplane Mode with zero Play Services download calls.
 */
class VernacularOcrEngine {
    private val latinClient = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private val devanagariClient =
        TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())

    suspend fun extractText(bitmap: Bitmap, includeHindi: Boolean = true): OcrOutput {
        val startMs = System.currentTimeMillis()
        val image = InputImage.fromBitmap(bitmap, 0)

        val latinResult = latinClient.process(image).await().text.trim()
        val devanagariResult = if (includeHindi) {
            devanagariClient.process(image).await().text.trim()
        } else {
            ""
        }

        val merged = buildString {
            if (latinResult.isNotBlank()) appendLine(latinResult)
            if (devanagariResult.isNotBlank() && devanagariResult != latinResult) {
                appendLine("--- DEVANAGARI ---")
                appendLine(devanagariResult)
            }
        }.trim()

        return OcrOutput(
            combinedText = merged,
            latinText = latinResult,
            devanagariText = devanagariResult,
            latencyMs = System.currentTimeMillis() - startMs
        )
    }

    fun close() {
        latinClient.close()
        devanagariClient.close()
    }
}
