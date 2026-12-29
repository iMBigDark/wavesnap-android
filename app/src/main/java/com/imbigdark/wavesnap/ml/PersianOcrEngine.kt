package com.imbigdark.wavesnap.ml

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import kotlin.math.roundToInt

data class DetectedTextLine(
    val text: String,
    val bounds: CoordinateMapper.IntRect,
    val isRtl: Boolean,
    val links: List<LinkExtractor.ExtractedLink>,
)

/**
 * Lightweight Persian-only OCR engine powered by Tesseract 5.5.1 (Tesseract4Android 4.9.0)
 * using exclusively `tessdata/fas.traineddata`. No other Tesseract language packs are loaded.
 *
 * Not thread-safe internally: call from a single background executor.
 */
class PersianOcrEngine(private val modelManager: ModelManager) {

    private var tess: TessBaseAPI? = null

    fun ensureInitialized(): Boolean {
        if (tess != null) return true
        val trainedData: File = modelManager.persianTrainedDataFile
        if (!trainedData.exists() || trainedData.length() == 0L) {
            return false
        }
        return try {
            val api = TessBaseAPI()
            val rootPath = modelManager.tesseractDataRoot.absolutePath
            val ok = api.init(rootPath, "fas", TessBaseAPI.OEM_LSTM_ONLY)
            if (!ok) {
                api.recycle()
                return false
            }
            api.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
            tess = api
            true
        } catch (_: Throwable) {
            tess = null
            false
        }
    }

    fun recognize(source: Bitmap): List<DetectedTextLine> {
        val api = tess ?: return emptyList()
        val maxWidth = 1280
        val scale = if (source.width > maxWidth) maxWidth.toFloat() / source.width.toFloat() else 1f
        val targetW = (source.width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (source.height * scale).roundToInt().coerceAtLeast(1)

        val prepared = preprocessForOcr(source, targetW, targetH)
        return try {
            api.setImage(prepared)
            // Trigger recognition before iterating layout results
            val fullText = api.utF8Text
            if (fullText.isNullOrBlank()) return emptyList()

            val iterator = api.resultIterator ?: return emptyList()
            val lines = mutableListOf<DetectedTextLine>()
            iterator.begin()
            do {
                val rawLine = iterator.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE)
                val confidence = iterator.confidence(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE)
                val box = iterator.getBoundingRect(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE)
                if (!rawLine.isNullOrBlank() && confidence >= 45f && box != null) {
                    val normalized = PersianTextNormalizer.normalize(rawLine)
                    if (normalized.isNotEmpty()) {
                        val mappedBox = CoordinateMapper.scaleRect(
                            rect = CoordinateMapper.IntRect(box.left, box.top, box.right, box.bottom),
                            srcWidth = targetW,
                            srcHeight = targetH,
                            dstWidth = source.width,
                            dstHeight = source.height,
                        )
                        if (!mappedBox.isEmpty) {
                            lines.add(
                                DetectedTextLine(
                                    text = normalized,
                                    bounds = mappedBox,
                                    isRtl = PersianTextNormalizer.containsPersian(normalized),
                                    links = LinkExtractor.extract(normalized),
                                ),
                            )
                        }
                    }
                }
            } while (iterator.next(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE))
            lines
        } catch (_: Throwable) {
            emptyList()
        } finally {
            api.clear()
            prepared.recycle()
        }
    }

    private fun preprocessForOcr(source: Bitmap, targetW: Int, targetH: Int): Bitmap {
        val scaled = if (source.width != targetW || source.height != targetH) {
            Bitmap.createScaledBitmap(source, targetW, targetH, true)
        } else {
            source
        }
        val out = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val cm = ColorMatrix().apply {
            setSaturation(0f) // Grayscale reduces chromatic background noise
        }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(cm)
        }
        canvas.drawBitmap(scaled, 0f, 0f, paint)
        if (scaled !== source) scaled.recycle()
        return out
    }

    fun close() {
        runCatching { tess?.recycle() }
        tess = null
    }
}
