package com.imbigdark.wavesnap.ml

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.ParcelFileDescriptor
import android.util.Log
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.framework.image.ByteBufferExtractor
import com.google.mediapipe.tasks.components.containers.NormalizedKeypoint
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.interactivesegmenter.InteractiveSegmenter
import com.google.mediapipe.tasks.vision.interactivesegmenter.InteractiveSegmenterOptions
import com.google.mediapipe.tasks.vision.interactivesegmenter.Stroke
import com.imbigdark.wavesnap.data.ComputeDelegate
import java.io.File
import java.io.FileInputStream
import java.nio.MappedByteBuffer
import java.nio.channels.FileChannel
import kotlin.math.max
import kotlin.math.min

enum class BrushKind {
    POSITIVE,
    NEGATIVE,
}

data class UserStroke(
    val kind: BrushKind,
    val normalizedPoints: List<Pair<Float, Float>>,
)

data class SubjectResult(
    val maskOverlayBitmap: Bitmap,
    val cutoutBitmap: Bitmap,
    val boundsNormLeft: Float,
    val boundsNormTop: Float,
    val boundsNormRight: Float,
    val boundsNormBottom: Float,
    val inferenceMs: Long,
)

/**
 * Wraps MediaPipe Interactive Segmenter v2 (MagicTouch INT8) using the stateful API:
 * - setImage(bitmap) once per captured screenshot (runs ~28.3 MB encoder)
 * - segment(strokes) per tap/refinement (runs ~2.3 MB decoder rapidly)
 *
 * All calls must execute on a single dedicated background executor.
 */
class SubjectSegmenter(
    private val context: Context,
    private val modelManager: ModelManager,
) {
    private var segmenter: InteractiveSegmenter? = null
    private var activeBitmap: Bitmap? = null
    private var activeDelegate: ComputeDelegate = ComputeDelegate.CPU
    private var modelBuffer: MappedByteBuffer? = null
    private var modelPfd: ParcelFileDescriptor? = null

    @Volatile
    var lastError: String? = null
        private set

    val isReady: Boolean
        get() = segmenter != null

    fun ensureInitialized(preferredDelegate: ComputeDelegate): Boolean {
        if (segmenter != null && activeDelegate == preferredDelegate) {
            lastError = null
            return true
        }
        close()
        lastError = null

        val bundledAsset = modelManager.getMagicTouchAssetPathIfBundled()
        val localFile = modelManager.getMagicTouchLocalFile()
        if (bundledAsset == null && localFile == null) {
            lastError = "MODEL_MISSING"
            Log.w(TAG, "MagicTouch model not found (no asset and no local file at ${modelManager.magicTouchFile.absolutePath})")
            return false
        }

        val delegatesToTry = if (preferredDelegate == ComputeDelegate.GPU) {
            listOf(ComputeDelegate.GPU, ComputeDelegate.CPU)
        } else {
            listOf(ComputeDelegate.CPU)
        }

        for (delegate in delegatesToTry) {
            val mpDelegate = if (delegate == ComputeDelegate.GPU) Delegate.GPU else Delegate.CPU
            if (bundledAsset != null) {
                if (tryCreate("asset:$bundledAsset", mpDelegate) { it.setModelAssetPath(bundledAsset) }) {
                    activeDelegate = delegate
                    return true
                }
            } else if (localFile != null) {
                Log.i(TAG, "Loading MagicTouch from ${localFile.absolutePath} (${localFile.length()} bytes) delegate=$delegate")

                // Strategy 1: Zero-copy FileDescriptor (works cleanly with MediaPipe tasks-vision 1.5.0)
                if (tryCreateWithFd(localFile, mpDelegate)) {
                    activeDelegate = delegate
                    return true
                }

                // Strategy 2: Absolute filesystem path
                if (tryCreate("path:${localFile.absolutePath}", mpDelegate) {
                        it.setModelAssetPath(localFile.absolutePath)
                    }
                ) {
                    activeDelegate = delegate
                    return true
                }

                // Strategy 3: MappedByteBuffer held alive until close()
                if (tryCreateWithMappedBuffer(localFile, mpDelegate)) {
                    activeDelegate = delegate
                    return true
                }
            }
        }
        return false
    }

    private fun tryCreateWithFd(file: File, delegate: Delegate): Boolean {
        var pfd: ParcelFileDescriptor? = null
        return try {
            pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val fd = pfd.fd
            val ok = tryCreate("fd:$fd", delegate) { it.setModelAssetFileDescriptor(fd) }
            if (ok) {
                modelPfd = pfd
                true
            } else {
                pfd.close()
                false
            }
        } catch (t: Throwable) {
            runCatching { pfd?.close() }
            lastError = "${t.javaClass.simpleName}: ${t.message}"
            Log.e(TAG, "Failed opening FD for ${file.absolutePath}", t)
            false
        }
    }

    private fun tryCreateWithMappedBuffer(file: File, delegate: Delegate): Boolean {
        return try {
            val buffer = FileInputStream(file).use { stream ->
                stream.channel.map(FileChannel.MapMode.READ_ONLY, 0L, file.length())
            }
            buffer.rewind()
            val ok = tryCreate("mmap:${file.length()}", delegate) { it.setModelAssetBuffer(buffer) }
            if (ok) {
                modelBuffer = buffer
                true
            } else {
                false
            }
        } catch (t: Throwable) {
            lastError = "${t.javaClass.simpleName}: ${t.message}"
            Log.e(TAG, "Failed mapping buffer for ${file.absolutePath}", t)
            false
        }
    }

    private fun tryCreate(
        label: String,
        delegate: Delegate,
        configureModel: (BaseOptions.Builder) -> Unit,
    ): Boolean {
        return try {
            val baseBuilder = BaseOptions.builder().setDelegate(delegate)
            configureModel(baseBuilder)
            val options = InteractiveSegmenterOptions.builder()
                .setBaseOptions(baseBuilder.build())
                .build()
            segmenter = InteractiveSegmenter.createFromOptions(context, options)
            lastError = null
            Log.i(TAG, "InteractiveSegmenter initialized via $label (delegate=$delegate)")
            true
        } catch (t: Throwable) {
            segmenter = null
            lastError = "${t.javaClass.simpleName}: ${t.message}"
            Log.e(TAG, "InteractiveSegmenter init failed via $label (delegate=$delegate)", t)
            false
        }
    }

    fun bindImage(bitmap: Bitmap): Boolean {
        val seg = segmenter ?: return false
        val argb = if (bitmap.config == Bitmap.Config.ARGB_8888) {
            bitmap
        } else {
            bitmap.copy(Bitmap.Config.ARGB_8888, false)
        }
        return try {
            val mpImage = BitmapImageBuilder(argb).build()
            seg.setImage(mpImage)
            activeBitmap = argb
            lastError = null
            Log.i(TAG, "Bound screenshot ${argb.width}x${argb.height} to MagicTouch")
            true
        } catch (t: Throwable) {
            lastError = "${t.javaClass.simpleName}: ${t.message}"
            Log.e(TAG, "Failed to bind screenshot to MagicTouch", t)
            false
        }
    }

    fun segment(strokes: List<UserStroke>): SubjectResult? {
        val seg = segmenter ?: return null
        val srcBitmap = activeBitmap ?: return null
        if (strokes.isEmpty()) return null

        val mpStrokes = strokes.mapNotNull { s ->
            if (s.normalizedPoints.isEmpty()) return@mapNotNull null
            val mode = when (s.kind) {
                BrushKind.POSITIVE -> Stroke.BrushMode.POSITIVE
                BrushKind.NEGATIVE -> Stroke.BrushMode.NEGATIVE
            }
            val keypoints = s.normalizedPoints.map { (x, y) ->
                NormalizedKeypoint.create(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
            }
            Stroke.builder()
                .setBrushMode(mode)
                .setPoints(keypoints)
                .setCompleted(true)
                .build()
        }
        if (mpStrokes.isEmpty()) return null

        return try {
            val startMs = System.currentTimeMillis()
            val resultImage = seg.segment(mpStrokes)
            val elapsedMs = System.currentTimeMillis() - startMs

            val maskW = resultImage.width
            val maskH = resultImage.height
            val floatBuf = ByteBufferExtractor.extract(resultImage).asFloatBuffer()
            val pixelCount = maskW * maskH
            if (pixelCount <= 0) return null

            val channels = (floatBuf.capacity() / pixelCount).coerceAtLeast(1)
            val confidences = FloatArray(pixelCount)
            val overlayPixels = IntArray(pixelCount)

            val glowColor = Color.argb(120, 56, 189, 248) // Soft cyan tint
            for (i in 0 until pixelCount) {
                val raw = floatBuf.get(i * channels)
                val c = if (raw.isFinite()) raw else 0f
                confidences[i] = c
                overlayPixels[i] = if (c > 0.5f) glowColor else Color.TRANSPARENT
            }

            val bounds = CoordinateMapper.computeMaskBounds(confidences, maskW, maskH, 0.5f)
                ?: return null

            val overlayMask = Bitmap.createBitmap(overlayPixels, maskW, maskH, Bitmap.Config.ARGB_8888)
            val cutout = buildFeatheredCutout(srcBitmap, confidences, maskW, maskH, bounds)

            Log.i(TAG, "Segmented subject in ${elapsedMs}ms (${maskW}x${maskH}, ch=$channels)")
            SubjectResult(
                maskOverlayBitmap = overlayMask,
                cutoutBitmap = cutout,
                boundsNormLeft = bounds.left.toFloat() / maskW.toFloat(),
                boundsNormTop = bounds.top.toFloat() / maskH.toFloat(),
                boundsNormRight = bounds.right.toFloat() / maskW.toFloat(),
                boundsNormBottom = bounds.bottom.toFloat() / maskH.toFloat(),
                inferenceMs = elapsedMs,
            )
        } catch (t: Throwable) {
            lastError = "${t.javaClass.simpleName}: ${t.message}"
            Log.e(TAG, "Segmentation failed", t)
            null
        }
    }

    private fun buildFeatheredCutout(
        source: Bitmap,
        confidences: FloatArray,
        maskW: Int,
        maskH: Int,
        maskBounds: CoordinateMapper.IntRect,
    ): Bitmap {
        val dstRect = CoordinateMapper.scaleRect(maskBounds, maskW, maskH, source.width, source.height)
        val pad = 4
        val left = max(0, dstRect.left - pad)
        val top = max(0, dstRect.top - pad)
        val right = min(source.width, dstRect.right + pad)
        val bottom = min(source.height, dstRect.bottom + pad)
        val cropW = (right - left).coerceAtLeast(1)
        val cropH = (bottom - top).coerceAtLeast(1)

        val srcPixels = IntArray(cropW * cropH)
        source.getPixels(srcPixels, 0, cropW, left, top, cropW, cropH)

        val outPixels = IntArray(cropW * cropH)
        for (y in 0 until cropH) {
            val my = (((top + y).toFloat() / source.height.toFloat()) * maskH)
                .toInt()
                .coerceIn(0, maskH - 1)
            val mRow = my * maskW
            val pRow = y * cropW
            for (x in 0 until cropW) {
                val mx = (((left + x).toFloat() / source.width.toFloat()) * maskW)
                    .toInt()
                    .coerceIn(0, maskW - 1)
                val conf = confidences[mRow + mx]
                // Smooth alpha ramp between 0.35 and 0.65 for clean anti-aliased sticker edges
                val alphaFactor = ((conf - 0.35f) / 0.30f).coerceIn(0f, 1f)
                val color = srcPixels[pRow + x]
                val a = (alphaFactor * Color.alpha(color)).toInt().coerceIn(0, 255)
                outPixels[pRow + x] = Color.argb(
                    a,
                    Color.red(color),
                    Color.green(color),
                    Color.blue(color),
                )
            }
        }
        return Bitmap.createBitmap(outPixels, cropW, cropH, Bitmap.Config.ARGB_8888)
    }

    fun close() {
        runCatching { segmenter?.close() }
        segmenter = null
        activeBitmap = null
        runCatching { modelPfd?.close() }
        modelPfd = null
        modelBuffer = null
    }

    companion object {
        private const val TAG = "WaveSnapSeg"
    }
}
