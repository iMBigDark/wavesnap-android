package com.imbigdark.wavesnap.ml

import kotlin.math.max
import kotlin.math.min

/**
 * Pure Kotlin utilities for coordinate mapping between screen pixels,
 * scaled OCR bitmaps, and MediaPipe normalized [0f..1f] coordinates.
 */
object CoordinateMapper {

    data class IntRect(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
    ) {
        val width: Int get() = (right - left).coerceAtLeast(0)
        val height: Int get() = (bottom - top).coerceAtLeast(0)
        val isEmpty: Boolean get() = width <= 0 || height <= 0
    }

    fun toNormalized(x: Float, y: Float, width: Int, height: Int): Pair<Float, Float> {
        val nx = if (width > 0) (x / width.toFloat()).coerceIn(0f, 1f) else 0f
        val ny = if (height > 0) (y / height.toFloat()).coerceIn(0f, 1f) else 0f
        return nx to ny
    }

    fun scaleRect(
        rect: IntRect,
        srcWidth: Int,
        srcHeight: Int,
        dstWidth: Int,
        dstHeight: Int,
    ): IntRect {
        if (srcWidth <= 0 || srcHeight <= 0 || dstWidth <= 0 || dstHeight <= 0) {
            return IntRect(0, 0, 0, 0)
        }
        val sx = dstWidth.toFloat() / srcWidth.toFloat()
        val sy = dstHeight.toFloat() / srcHeight.toFloat()
        return IntRect(
            left = (rect.left * sx).toInt().coerceIn(0, dstWidth),
            top = (rect.top * sy).toInt().coerceIn(0, dstHeight),
            right = (rect.right * sx).toInt().coerceIn(0, dstWidth),
            bottom = (rect.bottom * sy).toInt().coerceIn(0, dstHeight),
        )
    }

    fun computeMaskBounds(
        confidences: FloatArray,
        width: Int,
        height: Int,
        threshold: Float = 0.5f,
    ): IntRect? {
        if (width <= 0 || height <= 0 || confidences.size < width * height) return null
        var minX = width
        var minY = height
        var maxX = -1
        var maxY = -1
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                val c = confidences[row + x]
                if (c.isFinite() && c > threshold) {
                    if (x < minX) minX = x
                    if (x > maxX) maxX = x
                    if (y < minY) minY = y
                    if (y > maxY) maxY = y
                }
            }
        }
        return if (maxX >= minX && maxY >= minY) {
            IntRect(minX, minY, maxX + 1, maxY + 1)
        } else {
            null
        }
    }

    fun iou(a: IntRect, b: IntRect): Float {
        if (a.isEmpty || b.isEmpty) return 0f
        val interLeft = max(a.left, b.left)
        val interTop = max(a.top, b.top)
        val interRight = min(a.right, b.right)
        val interBottom = min(a.bottom, b.bottom)
        val interW = (interRight - interLeft).coerceAtLeast(0)
        val interH = (interBottom - interTop).coerceAtLeast(0)
        val interArea = interW.toFloat() * interH.toFloat()
        if (interArea <= 0f) return 0f
        val areaA = a.width.toFloat() * a.height.toFloat()
        val areaB = b.width.toFloat() * b.height.toFloat()
        val union = areaA + areaB - interArea
        return if (union > 0f) interArea / union else 0f
    }
}
