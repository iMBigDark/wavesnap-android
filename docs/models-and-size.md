# Models & APK Size Optimization

## Size Strategy

| Component | Strategy | APK Overhead (`arm64-v8a`) |
| --- | --- | --- |
| **MediaPipe `tasks-vision:1.5.0`** | Native runtime (`arm64-v8a` filter) | Bundled runtime |
| **MagicTouch v2 INT8 (`interactive_segmentation.task`)** | On-demand download into `filesDir` (optional `-PbundleModel=true`) | 0 MB default / **30.5 MB** when bundled |
| **Tesseract4Android `4.9.0`** (`Tesseract 5.5.1`) | Native runtime (`arm64-v8a` filter) | ~3–4 MB |
| **Persian OCR (`tessdata/fas.traineddata`)** | Persian only, no other language packs | 0 MB default / **3.17 MB** (`best`) or **421 KB** (`fast`) |
| **ML Kit Barcode Scanning (Unbundled)** | Downloaded by Google Play Services | ~200 KB |
| **ML Kit Text Recognition Latin (Unbundled)** | Optional link/URL assist via Play Services | ~260 KB |

## Verified Model Checksums (SHA-256)

- **MagicTouch v2 INT8** (`30,525,312` bytes)
  - URL: `https://storage.googleapis.com/mediapipe-models/interactive_segmenter_v2/magic_touch/int8/1/interactive_segmentation.task`
  - Fallback mirror: Hugging Face LiteRT Community
  - SHA-256: `38431bc66b883404e8397f74c3579404315b9b52b04a46c6346fe906a7309b03`
- **Persian OCR — `tessdata_best/fas.traineddata`** (`3,325,955` bytes)
  - URL: `https://raw.githubusercontent.com/tesseract-ocr/tessdata_best/main/fas.traineddata`
  - SHA-256: `99e420969b5ddd2cb135b416316a7ed417c59c4faf9e0d28941348f6448114df`
- **Persian OCR — `tessdata_fast/fas.traineddata`** (`431,500` bytes)
  - URL: `https://raw.githubusercontent.com/tesseract-ocr/tessdata_fast/main/fas.traineddata`
  - SHA-256: `db1c0a91208aff00d3cf1ed2c1d23f76419afd5f024688b4f71adc3f2ce4a505`

## Why Tesseract (`fas`) for Persian OCR?

- Google ML Kit on-device Text Recognition v2 supports only Latin, Chinese, Devanagari, Japanese, and Korean scripts (not Persian/Arabic).
- `PP-OCRv5-LiteRT`'s dictionary contains **0** Persian characters.
- Modern Hugging Face Persian OCR VLMs (e.g., Qwen3-VL-2B) are multiple gigabytes and unsuitable for a compact Android app.
- Tesseract 5.5.1 with `fas.traineddata` is the smallest, verified offline Persian OCR option available on Android.

## Note on TensorFlow Lite

MediaPipe `tasks-vision` executes MagicTouch v2 internally on LiteRT / TensorFlow Lite. A separate standalone `tensorflow-lite` dependency is intentionally omitted to avoid duplicating native runtime binaries and bloating the APK.
