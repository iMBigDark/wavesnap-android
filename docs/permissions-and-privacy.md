# Permissions & Privacy

## On-Device Processing
- Captured screenshots stay in memory while the overlay is open and are never uploaded to any server.
- AI inference (MagicTouch v2 segmentation, Tesseract Persian OCR, ML Kit Barcode/QR, optional ML Kit Latin link assist) runs locally on the device.

## Permissions Used
- `BIND_ACCESSIBILITY_SERVICE`: Detects the simultaneous `Volume Up + Volume Down` chord, captures the screen (API 30+), and displays `TYPE_ACCESSIBILITY_OVERLAY`.
- `INTERNET`: Used solely to download the verified MagicTouch v2 and `fas.traineddata` models on demand.
- `VIBRATE`: Optional short click feedback when a capture triggers.
- `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_MEDIA_PROJECTION`: Used only for the Android 9–10 fallback capture flow.
- `WRITE_EXTERNAL_STORAGE` (`maxSdkVersion="28"`): Only for legacy sticker saving on Android 9. Android 10+ uses scoped `MediaStore` with `IS_PENDING`.

## Known Platform Limits
- Apps that set `FLAG_SECURE` (banking apps, password managers, DRM video players) block screenshots on non-rooted Android devices. WaveSnap reports this cleanly without crashing.
- Holding both volume keys for ~3 seconds activates Android's built-in Accessibility shortcut if configured; WaveSnap listens for a quick simultaneous press (default `180 ms` chord window).
