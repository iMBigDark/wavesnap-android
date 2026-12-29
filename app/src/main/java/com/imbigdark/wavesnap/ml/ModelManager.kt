package com.imbigdark.wavesnap.ml

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

enum class ModelKind {
    MAGIC_TOUCH_V2,
    PERSIAN_OCR_BEST,
    PERSIAN_OCR_FAST,
}

sealed class ModelDownloadState {
    data object Idle : ModelDownloadState()
    data class Downloading(val kind: ModelKind, val progress: Float, val bytesRead: Long, val totalBytes: Long) : ModelDownloadState()
    data class Ready(val kind: ModelKind) : ModelDownloadState()
    data class Error(val kind: ModelKind, val message: String) : ModelDownloadState()
}

data class ModelSpec(
    val kind: ModelKind,
    val assetPath: String,
    val localRelativePath: String,
    val urls: List<String>,
    val sha256: String,
    val expectedSizeBytes: Long,
)

/**
 * Manages lightweight on-device models:
 * - MagicTouch v2 INT8 (interactive_segmentation.task, ~30.5 MB)
 * - Persian-only Tesseract OCR model (tessdata/fas.traineddata: best 3.17 MB or fast 421 KB)
 *
 * Checks bundled assets first (when built with -PbundleModel=true), otherwise downloads
 * on demand into private app storage with SHA-256 verification.
 */
class ModelManager(private val context: Context) {

    private val _downloadState = MutableStateFlow<ModelDownloadState>(ModelDownloadState.Idle)
    val downloadState: StateFlow<ModelDownloadState> = _downloadState.asStateFlow()

    val magicTouchFile: File
        get() = File(context.filesDir, MAGIC_TOUCH_SPEC.localRelativePath)

    val tesseractDataRoot: File
        get() = File(context.filesDir, "tesseract")

    val persianTrainedDataFile: File
        get() = File(tesseractDataRoot, "tessdata/fas.traineddata")

    fun isMagicTouchBundled(): Boolean = assetExists(MAGIC_TOUCH_SPEC.assetPath)

    fun isMagicTouchReady(): Boolean =
        isMagicTouchBundled() || (magicTouchFile.exists() && magicTouchFile.length() > 0L)

    fun isPersianOcrReady(): Boolean =
        (persianTrainedDataFile.exists() && persianTrainedDataFile.length() > 0L) ||
            assetExists(PERSIAN_BEST_SPEC.assetPath)

    fun getMagicTouchLocalFile(): File? = magicTouchFile.takeIf { it.exists() && it.length() > 0L }

    fun getMagicTouchAssetPathIfBundled(): String? =
        MAGIC_TOUCH_SPEC.assetPath.takeIf { assetExists(it) }

    suspend fun ensurePersianAssetCopiedIfBundled(): Boolean = withContext(Dispatchers.IO) {
        if (persianTrainedDataFile.exists() && persianTrainedDataFile.length() > 0L) {
            return@withContext true
        }
        val assetPath = PERSIAN_BEST_SPEC.assetPath
        if (!assetExists(assetPath)) return@withContext false
        return@withContext runCatching {
            persianTrainedDataFile.parentFile?.mkdirs()
            context.assets.open(assetPath).use { input ->
                FileOutputStream(persianTrainedDataFile).use { output ->
                    input.copyTo(output)
                }
            }
            true
        }.getOrDefault(false)
    }

    suspend fun downloadMagicTouch(): Result<File> = downloadModel(MAGIC_TOUCH_SPEC)

    suspend fun downloadPersianOcr(useFast: Boolean): Result<File> {
        val spec = if (useFast) PERSIAN_FAST_SPEC else PERSIAN_BEST_SPEC
        return downloadModel(spec)
    }

    fun deleteDownloadedModels() {
        runCatching { magicTouchFile.delete() }
        runCatching { persianTrainedDataFile.delete() }
        _downloadState.value = ModelDownloadState.Idle
    }

    fun storageUsageBytes(): Long {
        val mt = if (magicTouchFile.exists()) magicTouchFile.length() else 0L
        val fa = if (persianTrainedDataFile.exists()) persianTrainedDataFile.length() else 0L
        return mt + fa
    }

    private suspend fun downloadModel(spec: ModelSpec): Result<File> = withContext(Dispatchers.IO) {
        val destination = File(context.filesDir, spec.localRelativePath)
        destination.parentFile?.mkdirs()
        if (destination.exists() && destination.sha256Hex() == spec.sha256) {
            _downloadState.value = ModelDownloadState.Ready(spec.kind)
            return@withContext Result.success(destination)
        }

        val tmpFile = File(destination.parentFile, "${destination.name}.tmp")
        var lastError: Throwable? = null

        for (urlString in spec.urls) {
            var connection: HttpURLConnection? = null
            try {
                _downloadState.value = ModelDownloadState.Downloading(spec.kind, 0f, 0L, spec.expectedSizeBytes)
                connection = (URL(urlString).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20_000
                    readTimeout = 30_000
                    instanceFollowRedirects = true
                    requestMethod = "GET"
                }
                val code = connection.responseCode
                if (code !in 200..299) {
                    throw IllegalStateException("HTTP $code from $urlString")
                }
                val total = connection.contentLengthLong.takeIf { it > 0L } ?: spec.expectedSizeBytes
                var bytesRead = 0L
                val digest = MessageDigest.getInstance("SHA-256")
                val buffer = ByteArray(16 * 1024)

                connection.inputStream.use { input ->
                    FileOutputStream(tmpFile).use { output ->
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            digest.update(buffer, 0, read)
                            bytesRead += read
                            val progress = if (total > 0L) (bytesRead.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                            _downloadState.value = ModelDownloadState.Downloading(spec.kind, progress, bytesRead, total)
                        }
                    }
                }

                val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                if (!actualSha.equals(spec.sha256, ignoreCase = true)) {
                    throw IllegalStateException("SHA-256 mismatch for ${destination.name}")
                }
                if (destination.exists()) destination.delete()
                if (!tmpFile.renameTo(destination)) {
                    tmpFile.copyTo(destination, overwrite = true)
                    tmpFile.delete()
                }
                _downloadState.value = ModelDownloadState.Ready(spec.kind)
                Log.i("WaveSnapModel", "Ready: ${destination.absolutePath} (${destination.length()} bytes)")
                return@withContext Result.success(destination)
            } catch (e: Throwable) {
                lastError = e
                tmpFile.delete()
            } finally {
                connection?.disconnect()
            }
        }

        val err = lastError ?: IllegalStateException("Download failed")
        _downloadState.value = ModelDownloadState.Error(spec.kind, err.message ?: "Download failed")
        Result.failure(err)
    }

    private fun assetExists(path: String): Boolean {
        return try {
            context.assets.open(path).use { true }
        } catch (_: Throwable) {
            false
        }
    }

    private fun File.sha256Hex(): String {
        val digest = MessageDigest.getInstance("SHA-256")
        inputStream().use { input ->
            val buffer = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    companion object {
        val MAGIC_TOUCH_SPEC = ModelSpec(
            kind = ModelKind.MAGIC_TOUCH_V2,
            assetPath = "interactive_segmentation.task",
            localRelativePath = "models/interactive_segmentation.task",
            urls = listOf(
                "https://storage.googleapis.com/mediapipe-models/interactive_segmenter_v2/magic_touch/int8/1/interactive_segmentation.task",
                "https://huggingface.co/litert-community/MediaPipe-InteractiveSegmenter-MagicTouch/resolve/61de3ef0dcf18e1ad21636bb206439dff5cf516d/interactive_segmentation.task",
            ),
            sha256 = "38431bc66b883404e8397f74c3579404315b9b52b04a46c6346fe906a7309b03",
            expectedSizeBytes = 30_525_312L,
        )

        val PERSIAN_BEST_SPEC = ModelSpec(
            kind = ModelKind.PERSIAN_OCR_BEST,
            assetPath = "tessdata/fas.traineddata",
            localRelativePath = "tesseract/tessdata/fas.traineddata",
            urls = listOf(
                "https://raw.githubusercontent.com/tesseract-ocr/tessdata_best/main/fas.traineddata",
            ),
            sha256 = "99e420969b5ddd2cb135b416316a7ed417c59c4faf9e0d28941348f6448114df",
            expectedSizeBytes = 3_325_955L,
        )

        val PERSIAN_FAST_SPEC = ModelSpec(
            kind = ModelKind.PERSIAN_OCR_FAST,
            assetPath = "tessdata/fas.traineddata",
            localRelativePath = "tesseract/tessdata/fas.traineddata",
            urls = listOf(
                "https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/main/fas.traineddata",
            ),
            sha256 = "db1c0a91208aff00d3cf1ed2c1d23f76419afd5f024688b4f71adc3f2ce4a505",
            expectedSizeBytes = 431_500L,
        )
    }
}
