<div align="center">

# SalviaPicalo
### AI Virtual Try-On, Face Swap & Style Editing Studio for Android

[![Release](https://img.shields.io/github/v/release/SaliSalvia/SalviaPicalo?label=Release&color=2da44e)](https://github.com/SaliSalvia/SalviaPicalo/releases)
[![Download APK](https://img.shields.io/badge/APK-Latest%20Release-1a7f37?logo=android&logoColor=white)](https://github.com/SaliSalvia/SalviaPicalo/releases/latest/download/SalviaPicalo-release.apk)
![Kotlin](https://img.shields.io/badge/Kotlin-Multi--module-7F52FF?logo=kotlin&logoColor=white)
![Compose](https://img.shields.io/badge/UI-Jetpack%20Compose-4285F4)
![License](https://img.shields.io/badge/License-MIT-0A7F5A)

Requires Android 7.0 (API 24)+. The download badge always points to the latest signed release APK.

</div>

---

A multi-module Android application for **AI Virtual Clothes Try-On**, **Face Swap**, and **Style Prompt Editing**, built with **Kotlin**, **Jetpack Compose (Material 3)**, **Room**, and **Android Keystore (AES-256-GCM)** encrypted BYOK key management.

## Highlights

- **Obsidian Salvia Studio UI**: dark-first aesthetic with emerald-mint accents, shimmer scanner overlay, and an interactive **Before/After drag comparison slider** with pinch-to-zoom
- **Dual-Mode Execution Router**:
  - *Auto Smart Router* — ranks eligible engines by quality tier, EMA latency (Room telemetry) and failure cooldowns, with automatic failover
  - *Hard Provider Lock* — pins execution to one user-selected API with zero fallback and actionable diagnostics
- **First-class bilingual localization**: instant in-app switch between **English (LTR, Plus Jakarta Sans)** and **Persian (RTL, Vazirmatn)** — no restart
- **Zero-waste media pipeline**: EXIF auto-orientation, adaptive resize, offline on-device face/exposure/sharpness pre-flight checks
- **Strict BYOK encrypted vault**: all API keys and self-hosted server URLs encrypted locally via Android Keystore (AES-256-GCM) — zero hardcoded keys

## Integrated providers (14 adapters)

- **Baseline cloud APIs:** YouCam (Perfect Corp S2S v2.0), Hugging Face Spaces via Gradio v5 REST + SSE (`yisol/IDM-VTON`, `CatVTON`, `Kolors`), LightX, RapidAPI Texel.Moda, Gemini API (BYOK), WaveSpeedAI v3
- **Extended cloud APIs:** Muapi.ai, Wiro AI (Qwen-Image-Edit), PixaryAI, Civitai Orchestration
- **Self-hosted GPU servers:** nvzhuang (GoFrame), ReActor (SD-WebUI), Open-Generative-AI, Open-Higgsfield (custom base URL)

> Cloud APIs requiring public HTTPS image URLs work through the optional **Temporary Media URL Bridge** (your own ImgBB key, 10-minute auto-expiry).

## Project structure

```
SalviaPicalo/
├── app/                  # Compose UI, ViewModel, screens, theme
├── core-model/           # Domain models, routing modes, provider contracts
├── core-security/        # Keystore AES-256-GCM vault & DataStore settings
├── core-media/           # EXIF fix, smart resize, pre-flight checks, export
├── core-network/         # OkHttp, Gradio SSE parser, polling, URL bridge
├── core-database/        # Room (history + provider telemetry)
├── providers/            # Isolated adapter modules — one per provider
└── gradle/libs.versions.toml
```

## Build

```bash
./gradlew assembleDebug
```

## Release cycle

The workflow in `.github/workflows/android-ci.yml` runs on every push, PR, manual dispatch and version tag (`v*`):

1. **Version gate** — tag must be exactly `v<versionName>` or the run stops
2. Unit tests run; debug APK uploaded as artifact
3. On tag (or with signing secrets): R8-optimized release, `apksigner` verification, `aapt` package/version checks
4. On tag: GitHub Release with generated notes + signed `SalviaPicalo-release.apk`

```bash
git checkout main && git pull
git tag v1.0.1
git push origin v1.0.1
```

Signing secrets (Settings → Secrets and variables → Actions): `RELEASE_KEYSTORE_BASE64`, `RELEASE_STORE_PASSWORD`, `RELEASE_KEY_PASSWORD`, `RELEASE_KEY_ALIAS` (optional, defaults to `salviapicalo`). A tag run without signing secrets fails on purpose.

## License

MIT — see [LICENSE](LICENSE).

---

<div dir="rtl">

# SalviaPicalo
### استودیوی پرو مجازی لباس، تعویض چهره و ویرایش استایل با هوش مصنوعی

اپلیکیشن **مالتی‌ماژول اندروید** برای **پرو مجازی لباس (Virtual Try-On)**، **تعویض چهره** و **ویرایش استایل با پرامپت**، ساخته‌شده با Kotlin، Jetpack Compose (Material 3)، Room و خزانه کلید رمزنگاری‌شده BYOK با Android Keystore (AES-256-GCM).

## نکات برجسته

- **رابط کاربری Obsidian Salvia Studio** با تم تیره، اسلایدر تعاملی مقایسه قبل/بعد و زوم دوانگشتی
- **مسیریاب اجرای دو حالته:** حالت هوشمند خودکار (رتبه‌بندی موتورها بر اساس کیفیت، تأخیر و خطا) یا قفل سخت‌گیرانه روی یک ارائه‌دهنده مشخص بدون فال‌بک
- **دوزبانه کامل:** تغییر لحظه‌ای انگلیسی (LTR) و فارسی (RTL) بدون ری‌استارت — فونت‌های Plus Jakarta Sans و Vazirmatn
- **خط لوله رسانه بدون اتلاف:** اصلاح EXIF، تغییر اندازه هوشمند و بررسی‌های آفلاین چهره/نور/وضوح روی دستگاه
- **خزانه امن BYOK:** همه کلیدهای API با AES-256-GCM رمزنگاری می‌شوند؛ هیچ کلیدی در کد نیست

## ارائه‌دهندگان (۱۴ ادپتر)

شامل YouCam، Hugging Face Spaces (IDM-VTON، CatVTON، Kolors)، LightX، RapidAPI، Gemini، WaveSpeedAI، Muapi، Wiro، PixaryAI، Civitai و سرورهای خودمیزبان GPU (nvzhuang، ReActor/SD-WebUI و...).

## ساخت

```bash
./gradlew assembleDebug
```

برای انتشار: پس از مرج روی main، تگ `v<versionName>` بزنید تا workflow تست کند، نسخه R8 را بسازد، با apksigner تأیید کند و GitHub Release منتشر کند.

## مجوز

MIT — فایل [LICENSE](LICENSE).

</div>
