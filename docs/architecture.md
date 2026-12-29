# Architecture

## High-Level Flow

1. **`ScreenCaptureService` (`AccessibilityService`)**:
   - Uses `FLAG_REQUEST_FILTER_KEY_EVENTS` to observe `KEYCODE_VOLUME_UP` and `KEYCODE_VOLUME_DOWN`.
   - Delegates key timing to the pure-Kotlin state machine `VolumeChordDetector` so single volume clicks still adjust audio normally via `AudioManager.adjustSuggestedStreamVolume`.
   - On **Android 11+ (API 30+)** captures the display using `AccessibilityService.takeScreenshot(...)`, converts the `HardwareBuffer` into a software `ARGB_8888` `Bitmap`, and closes the buffer immediately.
   - On **Android 9–10 (API 28–29)** falls back to `MediaProjectionPermissionActivity` + `MediaProjectionService`.

2. **`OverlayController` (`TYPE_ACCESSIBILITY_OVERLAY`)**:
   - Renders a full-screen edge-to-edge **Jetpack Compose** view without requiring `SYSTEM_ALERT_WINDOW`.
   - Displays `WaveRippleOverlay` (a lightweight Canvas ripple + hairline glowing border).
   - Launches three analysis pipelines concurrently:
     - **Object lifting**: `SubjectSegmenter` runs the MagicTouch v2 encoder once (`setImage`). Every tap/refinement stroke runs only the small decoder (`segment(strokes)`).
     - **Persian OCR & links**: `TextAndLinkAnalyzer` executes `PersianOcrEngine` (Tesseract `fas` only) on a dedicated single-threaded executor, optionally merging URLs/emails from unbundled ML Kit Latin assist.
     - **QR / Barcode**: `BarcodeQrAnalyzer` (unbundled ML Kit) detects QR codes and barcodes with direct `Open / Copy / Share` pills.

3. **`StickerExporter`**:
   - **MediaStore**: Saves transparent PNG stickers to `Pictures/WaveSnap/Stickers`.
   - **Sharesheet**: Shares PNG via `FileProvider` (`Intent.ACTION_SEND`).
   - **Clipboard**: Copies PNG URI or plain RTL/LTR text.
   - **Drag-and-drop**: Calls `View.startDragAndDrop` with `DRAG_FLAG_GLOBAL | DRAG_FLAG_GLOBAL_URI_READ` and dismisses the overlay immediately so the drag shadow can land in another window.
