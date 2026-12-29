package com.imbigdark.wavesnap.ml

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

/**
 * Coordinates Persian-only Tesseract OCR (`fas.traineddata`) with an optional lightweight
 * unbundled ML Kit Latin pass (~260 KB) strictly to keep `https://` URLs and English emails
 * accurate on mixed Persian/English screenshots.
 */
class TextAndLinkAnalyzer(private val modelManager: ModelManager) {

    private val ocrExecutor = Executors.newSingleThreadExecutor()
    private val persianEngine = PersianOcrEngine(modelManager)
    private val latinRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    suspend fun analyze(
        bitmap: Bitmap,
        enableLatinLinkAssist: Boolean,
    ): List<DetectedTextLine> {
        val persianLines = withContext(Dispatchers.IO) {
            runCatching {
                val future = ocrExecutor.submit<List<DetectedTextLine>> {
                    modelManager.let {
                        if (persianEngine.ensureInitialized()) {
                            persianEngine.recognize(bitmap)
                        } else {
                            emptyList()
                        }
                    }
                }
                future.get()
            }.getOrDefault(emptyList())
        }

        if (!enableLatinLinkAssist) return persianLines

        val latinLines = try {
            val result = latinRecognizer.process(InputImage.fromBitmap(bitmap, 0)).await()
            result.textBlocks.flatMap { block ->
                block.lines.mapNotNull { line ->
                    val box = line.boundingBox ?: return@mapNotNull null
                    val text = line.text.trim()
                    if (text.isEmpty()) return@mapNotNull null
                    val links = LinkExtractor.extract(text)
                    DetectedTextLine(
                        text = text,
                        bounds = CoordinateMapper.IntRect(box.left, box.top, box.right, box.bottom),
                        isRtl = false,
                        links = links,
                    )
                }
            }
        } catch (_: Throwable) {
            emptyList()
        }

        return mergeLines(persianLines, latinLines)
    }

    private fun mergeLines(
        persian: List<DetectedTextLine>,
        latin: List<DetectedTextLine>,
    ): List<DetectedTextLine> {
        if (persian.isEmpty()) return latin
        if (latin.isEmpty()) return persian

        val merged = persian.toMutableList()
        for (lat in latin) {
            val overlapIndex = merged.indexOfFirst { CoordinateMapper.iou(it.bounds, lat.bounds) > 0.35f }
            if (overlapIndex == -1) {
                merged.add(lat)
            } else {
                // Keep Persian text as primary, but enrich with URLs/emails detected by Latin assist.
                val existing = merged[overlapIndex]
                if (existing.links.isEmpty() && lat.links.isNotEmpty()) {
                    merged[overlapIndex] = existing.copy(links = lat.links)
                }
            }
        }
        return merged
    }

    fun close() {
        ocrExecutor.execute { persianEngine.close() }
        ocrExecutor.shutdown()
        runCatching { latinRecognizer.close() }
    }
}
