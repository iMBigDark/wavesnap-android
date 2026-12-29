package com.imbigdark.wavesnap.ui.overlay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.imbigdark.wavesnap.data.UserSettings
import com.imbigdark.wavesnap.ml.BarcodeQrAnalyzer
import com.imbigdark.wavesnap.ml.BrushKind
import com.imbigdark.wavesnap.ml.ModelManager
import com.imbigdark.wavesnap.ml.SubjectSegmenter
import com.imbigdark.wavesnap.ml.TextAndLinkAnalyzer
import com.imbigdark.wavesnap.ml.UserStroke
import com.imbigdark.wavesnap.share.StickerExporter
import com.imbigdark.wavesnap.ui.theme.WaveSnapTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

/**
 * Displays the interactive Compose overlay directly inside TYPE_ACCESSIBILITY_OVERLAY
 * (no SYSTEM_ALERT_WINDOW permission required).
 */
class OverlayController(
    private val context: Context,
    private val modelManager: ModelManager,
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val segmenterExecutor = Executors.newSingleThreadExecutor()

    private val subjectSegmenter = SubjectSegmenter(context, modelManager)
    private val textAndLinkAnalyzer = TextAndLinkAnalyzer(modelManager)
    private val barcodeQrAnalyzer = BarcodeQrAnalyzer()

    private var composeView: ComposeView? = null
    private var lifecycleOwner: OverlayLifecycleOwner? = null
    private var analysisJob: Job? = null
    private var strokes = mutableListOf<UserStroke>()
    private var uiState by mutableStateOf<OverlayUiState?>(null)

    val isShowing: Boolean
        get() = composeView != null

    fun show(screenshot: Bitmap, settings: UserSettings) {
        dismiss()
        strokes.clear()
        uiState = OverlayUiState(
            screenshot = screenshot,
            settings = settings,
            isAnalyzingText = true,
            statusHint = "Analyzing screen…",
        )

        val owner = OverlayLifecycleOwner().also { it.moveToResumed() }
        lifecycleOwner = owner

        val view = ComposeView(context).apply {
            setViewTreeLifecycleOwner(owner)
            setViewTreeSavedStateRegistryOwner(owner)
            setContent {
                val current = uiState ?: return@setContent
                WaveSnapTheme {
                    SelectionOverlayContent(
                        state = current,
                        onTapPoint = { nx, ny -> handleSubjectTap(nx, ny) },
                        onToggleBrushKind = {
                            val next = if (current.brushKind == BrushKind.POSITIVE) BrushKind.NEGATIVE else BrushKind.POSITIVE
                            uiState = current.copy(brushKind = next)
                        },
                        onClearSubject = {
                            strokes.clear()
                            uiState = uiState?.copy(subjectResult = null, statusHint = "Tap any object or text")
                        },
                        onShareSubject = { bmp ->
                            StickerExporter.shareSticker(context, bmp)
                            dismiss()
                        },
                        onSaveSticker = { bmp -> StickerExporter.saveStickerToMediaStore(context, bmp) },
                        onCopySticker = { bmp -> StickerExporter.copyStickerToClipboard(context, bmp) },
                        onDragSticker = { bmp ->
                            val targetView = composeView ?: return@SelectionOverlayContent
                            val started = StickerExporter.startStickerDrag(targetView, bmp)
                            if (started) dismiss()
                        },
                        onSelectTextLines = { lines -> uiState = uiState?.copy(selectedTextLines = lines) },
                        onSelectCode = { code -> uiState = uiState?.copy(selectedCode = code) },
                        onCopyText = { text -> StickerExporter.copyText(context, text) },
                        onShareText = { text ->
                            StickerExporter.shareText(context, text)
                            dismiss()
                        },
                        onOpenUri = { uri ->
                            StickerExporter.openUri(context, uri)
                            dismiss()
                        },
                        onClose = { dismiss() },
                    )
                }
            }
        }

        val layoutParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        composeView = view
        windowManager.addView(view, layoutParams)
        runBackgroundAnalysis(screenshot, settings)
    }

    private fun runBackgroundAnalysis(screenshot: Bitmap, settings: UserSettings) {
        analysisJob?.cancel()
        analysisJob = scope.launch {
            // Copy bundled Persian asset if present
            modelManager.ensurePersianAssetCopiedIfBundled()

            // Launch MagicTouch encoder, Persian OCR + link assist, and QR scanner in parallel
            val segJob = launch {
                val (ready, errMsg) = withContext(Dispatchers.IO) {
                    runCatching {
                        segmenterExecutor.submit<Pair<Boolean, String?>> {
                            val initOk = subjectSegmenter.ensureInitialized(settings.delegate)
                            if (!initOk) return@submit false to subjectSegmenter.lastError
                            val boundOk = subjectSegmenter.bindImage(screenshot)
                            boundOk to subjectSegmenter.lastError
                        }.get()
                    }.getOrElse { false to "${it.javaClass.simpleName}: ${it.message}" }
                }
                val hint = when {
                    ready -> "Tap object · Hold text to select"
                    errMsg == "MODEL_MISSING" -> "Download MagicTouch in app to lift objects"
                    errMsg != null -> "MagicTouch error: $errMsg"
                    else -> "MagicTouch unavailable"
                }
                uiState = uiState?.copy(
                    isSegmenterReady = ready,
                    statusHint = hint,
                )
            }

            val textJob = launch {
                val lines = textAndLinkAnalyzer.analyze(screenshot, settings.enableLatinLinkAssist)
                uiState = uiState?.copy(
                    textLines = lines,
                    isAnalyzingText = false,
                )
            }

            val qrJob = launch {
                val codes = barcodeQrAnalyzer.analyze(screenshot)
                uiState = uiState?.copy(codes = codes)
            }

            segJob.join()
            textJob.join()
            qrJob.join()
        }
    }

    private fun handleSubjectTap(normX: Float, normY: Float) {
        val current = uiState ?: return
        if (!current.isSegmenterReady) {
            val err = subjectSegmenter.lastError
            val msg = when {
                err == "MODEL_MISSING" -> "Download MagicTouch v2 in WaveSnap settings to lift objects"
                err != null -> "MagicTouch error: $err"
                else -> "MagicTouch is still loading…"
            }
            uiState = current.copy(statusHint = msg)
            return
        }
        val stroke = UserStroke(kind = current.brushKind, normalizedPoints = listOf(normX to normY))
        strokes.add(stroke)
        val snapshot = strokes.toList()
        uiState = current.copy(isSegmenting = true, statusHint = null)

        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    segmenterExecutor.submit<com.imbigdark.wavesnap.ml.SubjectResult?> {
                        subjectSegmenter.segment(snapshot)
                    }.get()
                }.getOrNull()
            }
            uiState = uiState?.copy(
                isSegmenting = false,
                subjectResult = result ?: uiState?.subjectResult,
                statusHint = if (result == null) "No subject detected — try another spot" else null,
            )
        }
    }

    fun dismiss() {
        analysisJob?.cancel()
        analysisJob = null
        strokes.clear()
        val view = composeView
        composeView = null
        if (view != null) {
            runCatching { windowManager.removeView(view) }
        }
        lifecycleOwner?.destroy()
        lifecycleOwner = null
        uiState = null
    }

    fun release() {
        dismiss()
        segmenterExecutor.execute { subjectSegmenter.close() }
        segmenterExecutor.shutdown()
        textAndLinkAnalyzer.close()
        barcodeQrAnalyzer.close()
        scope.cancel()
    }

    private class OverlayLifecycleOwner : LifecycleOwner, SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val savedStateController = SavedStateRegistryController.create(this)

        init {
            savedStateController.performAttach()
            savedStateController.performRestore(null)
            registry.currentState = Lifecycle.State.CREATED
        }

        override val lifecycle: Lifecycle
            get() = registry

        override val savedStateRegistry: SavedStateRegistry
            get() = savedStateController.savedStateRegistry

        fun moveToResumed() {
            registry.currentState = Lifecycle.State.RESUMED
        }

        fun destroy() {
            registry.currentState = Lifecycle.State.DESTROYED
        }
    }
}
