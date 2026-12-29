package com.imbigdark.wavesnap.ml

import android.graphics.Bitmap
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import kotlinx.coroutines.tasks.await

data class DetectedCode(
    val displayValue: String,
    val rawValue: String,
    val launchUri: String?,
    val label: String,
    val bounds: CoordinateMapper.IntRect,
)

/**
 * Unbundled ML Kit Barcode & QR Scanner (~200 KB APK overhead via Play Services).
 */
class BarcodeQrAnalyzer {

    private val scanner by lazy {
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS)
            .build()
        BarcodeScanning.getClient(options)
    }

    suspend fun analyze(bitmap: Bitmap): List<DetectedCode> {
        return try {
            val image = InputImage.fromBitmap(bitmap, 0)
            val barcodes = scanner.process(image).await()
            barcodes.mapNotNull { code ->
                val raw = code.rawValue?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val box = code.boundingBox ?: return@mapNotNull null
                val (label, launchUri) = when (code.valueType) {
                    Barcode.TYPE_URL -> "URL" to (code.url?.url ?: raw)
                    Barcode.TYPE_EMAIL -> "Email" to ("mailto:${code.email?.address ?: raw}")
                    Barcode.TYPE_PHONE -> "Phone" to ("tel:${code.phone?.number ?: raw}")
                    Barcode.TYPE_WIFI -> "Wi-Fi" to null
                    Barcode.TYPE_SMS -> "SMS" to ("smsto:${code.sms?.phoneNumber.orEmpty()}")
                    else -> {
                        val extracted = LinkExtractor.extract(raw).firstOrNull()
                        (if (code.format == Barcode.FORMAT_QR_CODE) "QR" else "Barcode") to extracted?.launchUri
                    }
                }
                DetectedCode(
                    displayValue = code.displayValue?.takeIf { it.isNotBlank() } ?: raw,
                    rawValue = raw,
                    launchUri = launchUri,
                    label = label,
                    bounds = CoordinateMapper.IntRect(box.left, box.top, box.right, box.bottom),
                )
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun close() {
        runCatching { scanner.close() }
    }
}
