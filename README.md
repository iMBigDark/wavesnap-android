# WaveSnap

اپلیکیشن اندروید سبک و متن‌باز برای کپچر آنی صفحه با فشردن همزمان دکمه‌های **Volume Up + Volume Down**:

- **افکت موج نوری سبک (Light Wave Ripple)** بدون شلوغ‌کردن صفحه
- **جداسازی سوژه شبیه گالری آیفون (Lift Subject)** با مدل **MediaPipe MagicTouch v2 (INT8)**
- **Drag & Drop، Share (Android Sharesheet)، کپی و ذخیره استیکر شفاف (PNG در MediaStore)**
- **OCR آفلاین فارسی (فقط فارسی)** با **Tesseract4Android `4.9.0`** (`tesseract 5.5.1` + `fas.traineddata`)
- **تشخیص خودکار QR کد و بارکد** با **ML Kit Barcode Scanning (Unbundled)**
- **استخراج خودکار لینک، ایمیل و شماره تلفن** (با پشتیبانی از ارقام فارسی و انگلیسی)
- **دکمه بستن کوچک و کم‌مزاحمت (`×`)** با موقعیت و شفافیت قابل تنظیم در **Jetpack DataStore**
- **بیلد خودکار با GitHub Actions** و دانلود آسان APK از طریق **GitHub CLI (`gh`)**

---

## دانلود و بیلد با GitHub CLI (`gh`)

```bash
# بررسی آخرین اجرای بیلد
gh run list --repo iMBigDark/wavesnap-android

# دانلود APKهای بیلدشده
gh run download --repo iMBigDark/wavesnap-android -n wavesnap-release-apk

# اجرای دستی بیلد همراه با باندل مدل‌ها داخل APK (آفلاین از لحظه اول)
gh workflow run android-build.yml --repo iMBigDark/wavesnap-android -f bundle_model=true
```

---

## ساختار مستندات

- [docs/architecture.md](docs/architecture.md) — معماری سیستم و جریان اجرای سرویس Accessibility و Overlay
- [docs/models-and-size.md](docs/models-and-size.md) — مدل‌های سبک، هش‌های SHA-256، دلیل انتخاب OCR فقط فارسی و بهینه‌سازی حجم APK
- [docs/permissions-and-privacy.md](docs/permissions-and-privacy.md) — مجوزها، محدودیت‌های `FLAG_SECURE` و پردازش محلی روی دستگاه
- [docs/references.md](docs/references.md) — لینک‌های رسمی Android و Machine Learning استفاده‌شده در پروژه
