package com.imbigdark.wavesnap.capture

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.Display
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import android.widget.Toast
import androidx.annotation.RequiresApi
import com.imbigdark.wavesnap.WaveSnapApp
import com.imbigdark.wavesnap.data.UserSettings
import com.imbigdark.wavesnap.ui.overlay.OverlayController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

class ScreenCaptureService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val chordDetector = VolumeChordDetector()

    private var currentSettings = UserSettings()
    private var pendingTimeoutRunnable: Runnable? = null
    private var overlayController: OverlayController? = null
    private var isCapturing = false

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this

        val info = serviceInfo
        info.flags = info.flags or AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS
        serviceInfo = info

        val app = application as WaveSnapApp
        overlayController = OverlayController(this, app.modelManager)

        serviceScope.launch {
            app.preferences.settings.collectLatest { settings ->
                currentSettings = settings
                chordDetector.setChordWindowMs(settings.chordWindowMs.toLong())
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // Minimal service: we only react to volume key chords, not accessibility event streams.
    }

    override fun onInterrupt() {
        cancelPendingHold()
        chordDetector.reset()
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (!currentSettings.triggerEnabled) {
            return super.onKeyEvent(event)
        }
        val keyCode = event.keyCode
        if (keyCode != KeyEvent.KEYCODE_VOLUME_UP && keyCode != KeyEvent.KEYCODE_VOLUME_DOWN) {
            return super.onKeyEvent(event)
        }

        // If the overlay is already open, let volume keys dismiss or adjust normally.
        if (overlayController?.isShowing == true) {
            return super.onKeyEvent(event)
        }

        val decision = when (event.action) {
            KeyEvent.ACTION_DOWN -> chordDetector.onKeyDown(
                keyCode = keyCode,
                eventTimeMs = event.eventTime,
                isRepeat = event.repeatCount > 0,
            )
            KeyEvent.ACTION_UP -> chordDetector.onKeyUp(keyCode)
            else -> return super.onKeyEvent(event)
        }

        return when (decision) {
            VolumeChordDetector.Decision.PassThrough -> super.onKeyEvent(event)
            VolumeChordDetector.Decision.Consume -> true
            is VolumeChordDetector.Decision.Hold -> {
                scheduleHoldTimeout(decision.keyCode, decision.timeoutMs)
                true
            }
            is VolumeChordDetector.Decision.EmitSingleVolume -> {
                cancelPendingHold()
                adjustSingleVolumeStep(decision.keyCode)
                true
            }
            VolumeChordDetector.Decision.TriggerChord -> {
                cancelPendingHold()
                triggerCapture()
                true
            }
        }
    }

    private fun scheduleHoldTimeout(keyCode: Int, timeoutMs: Long) {
        cancelPendingHold()
        val runnable = Runnable {
            pendingTimeoutRunnable = null
            if (chordDetector.onHoldTimeout(keyCode) is VolumeChordDetector.Decision.EmitSingleVolume) {
                adjustSingleVolumeStep(keyCode)
            }
        }
        pendingTimeoutRunnable = runnable
        mainHandler.postDelayed(runnable, timeoutMs)
    }

    private fun cancelPendingHold() {
        pendingTimeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingTimeoutRunnable = null
    }

    private fun adjustSingleVolumeStep(keyCode: Int) {
        val audioManager = getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return
        val direction = if (keyCode == KeyEvent.KEYCODE_VOLUME_UP) {
            AudioManager.ADJUST_RAISE
        } else {
            AudioManager.ADJUST_LOWER
        }
        audioManager.adjustSuggestedStreamVolume(
            direction,
            AudioManager.USE_DEFAULT_STREAM_TYPE,
            AudioManager.FLAG_SHOW_UI,
        )
    }

    fun triggerCapture() {
        if (isCapturing || overlayController?.isShowing == true) return
        isCapturing = true
        if (currentSettings.hapticEnabled) performClickHaptic()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            captureWithAccessibilityApi()
        } else {
            isCapturing = false
            MediaProjectionPermissionActivity.launch(this)
        }
    }

    fun showCapturedBitmap(bitmap: Bitmap) {
        isCapturing = false
        overlayController?.show(bitmap, currentSettings)
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun captureWithAccessibilityApi() {
        takeScreenshot(
            Display.DEFAULT_DISPLAY,
            mainExecutor,
            object : TakeScreenshotCallback {
                override fun onSuccess(result: ScreenshotResult) {
                    val hardwareBuffer = result.hardwareBuffer
                    val colorSpace = result.colorSpace
                    val softwareBitmap = try {
                        val wrapped = Bitmap.wrapHardwareBuffer(hardwareBuffer, colorSpace)
                        val copy = wrapped?.copy(Bitmap.Config.ARGB_8888, false)
                        wrapped?.recycle()
                        copy
                    } catch (e: Throwable) {
                        null
                    } finally {
                        hardwareBuffer.close()
                    }

                    if (softwareBitmap != null) {
                        showCapturedBitmap(softwareBitmap)
                    } else {
                        isCapturing = false
                        showToast("Could not decode screen image.")
                    }
                }

                override fun onFailure(errorCode: Int) {
                    isCapturing = false
                    val message = when (errorCode) {
                        ERROR_TAKE_SCREENSHOT_SECURE_WINDOW ->
                            "This screen is protected and cannot be captured."
                        ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT ->
                            "Please wait a moment before capturing again."
                        else ->
                            "Screen capture failed (code $errorCode)."
                    }
                    showToast(message)
                }
            },
        )
    }

    private fun performClickHaptic() {
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                vibrator.vibrate(VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(25L)
            }
        } catch (_: Throwable) {
        }
    }

    private fun showToast(text: String) {
        mainHandler.post {
            Toast.makeText(applicationContext, text, Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroy() {
        cancelPendingHold()
        overlayController?.release()
        overlayController = null
        serviceScope.cancel()
        if (instance === this) instance = null
        super.onDestroy()
    }

    companion object {
        @Volatile
        var instance: ScreenCaptureService? = null
            private set

        val isRunning: Boolean
            get() = instance != null
    }
}
