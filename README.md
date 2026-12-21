# SalviaPicalo

[![Download APK](https://img.shields.io/badge/APK-SalviaPicalo-1a7f37?logo=android&logoColor=white)](https://github.com/SaliSalvia/SalviaPicalo/releases/latest/download/SalviaPicalo-release.apk)

The download button always points to the latest signed release APK. Requires Android 7.0 (API 24) or newer.

A multi-module Android app for **AI Virtual Clothes Try-On**, **Face Swap**, and **Style Prompt Editing**, built with **Kotlin**, **Jetpack Compose (Material 3)**, **Room**, and **Android Keystore (AES-256-GCM)** encrypted BYOK key management.

## Highlights

- **Obsidian Salvia Studio UI**: Dark-first aesthetic (`#0A0D12`) with emerald-mint accents (`#2DD4BF` → `#10B981`), subtle champagne badges (`#F3D2A2`), adaptive Light/System mode, shimmer scanner overlay, and interactive **Before/After drag comparison slider** with pinch-to-zoom.
- **Dual-Mode Execution Router**:
  - **Auto Smart Router**: Ranks eligible engines by quality tier, EMA latency (from Room telemetry), and failure cooldowns with automatic failover.
  - **Hard Provider Lock**: Pins execution strictly to one user-selected API with **zero fallback** and actionable diagnostics.
- **First-Class Bilingual Localization**: Instant in-app switch between **English (LTR, Plus Jakarta Sans)** and **Persian (RTL, Vazirmatn)** with no app restart.
- **Zero-Waste Media Pipeline**: EXIF auto-orientation, adaptive resize (`1024px` / `1536px` JPEG), and offline on-device face/exposure/sharpness pre-flight checks.
- **Strict BYOK Encrypted Vault**: All API keys and self-hosted server URLs are encrypted locally via Android Keystore (`AES-256-GCM`) — zero hardcoded keys.

## Integrated Providers (14 Adapters)

### Baseline Cloud APIs
- YouCam API (Perfect Corp S2S v2.0 — 2-step upload + task polling)
- Hugging Face Spaces via Gradio v5 REST + SSE (`yisol/IDM-VTON`, `CatVTON`, `Kolors`)
- LightX API (v1/v2 with Temporary Media URL Bridge)
- RapidAPI Texel.Moda Virtual Try-On Diffusion (direct multipart)
- Gemini API (BYOK `generateContent`)
- WaveSpeedAI v3 Face Swap (async prediction polling)

### Extended Cloud APIs
- Muapi.ai (`ai-image-face-swap`, sandbox & live keys)
- Wiro AI (`Qwen-Image-Edit`)
- PixaryAI REST Platform
- Civitai Orchestration API (standard recipe flow)

### Self-Hosted GPU Servers
- nvzhuang (GoFrame `POST /tryon`)
- ReActor (SD-WebUI `POST /reactor/image`)
- Open-Generative-AI (custom base URL)
- Open-Higgsfield (custom base URL)

> **Note**: Cloud APIs that require public HTTPS image URLs (Muapi, LightX, WaveSpeed) work with the optional **Temporary Media URL Bridge** in API Vault using your own ImgBB key (10-minute auto-expiry).

## Project Structure

```
SalviaPicalo/
├── app/                          # Android application module (com.salviapicalo.app)
│   ├── build.gradle.kts
│   ├── proguard-rules.pro
│   └── src/
│       ├── main/
│       │   ├── AndroidManifest.xml
│       │   ├── java/com/salviapicalo/app/
│       │   │   ├── MainActivity.kt
│       │   │   ├── SalviaPicaloApp.kt
│       │   │   ├── core/         # AppContainer, ExecutionRouter, LocaleHelper
│       │   │   └── ui/           # ViewModel, screens, components, theme
│       │   └── res/              # drawable, font, mipmap, values, xml
│       ├── test/                 # JVM unit tests
│       └── androidTest/          # Instrumented tests
├── core-model/                   # Domain models, routing modes, provider contracts
├── core-security/                # Keystore AES-256-GCM vault & DataStore settings
├── core-media/                   # EXIF fix, smart resize, pre-flight checks, export
├── core-network/                 # OkHttp client, Gradio SSE parser, polling, URL bridge
├── core-database/                # Room database (history + provider telemetry)
├── providers/                    # Isolated adapter modules, one per provider
│   ├── provider-api-contract/
│   ├── provider-youcam/
│   ├── provider-gradio-hf/
│   ├── provider-lightx/
│   ├── provider-rapidapi/
│   ├── provider-gemini/
│   ├── provider-wavespeed/
│   ├── provider-muapi/
│   ├── provider-cloud-ext/
│   └── provider-selfhosted/
├── gradle/libs.versions.toml     # Central dependency versions
├── build.gradle.kts              # Root build configuration
└── settings.gradle.kts           # Module includes and repositories
```

## Build

```bash
./gradlew assembleDebug
```

## Release Cycle

The workflow in `.github/workflows/android-ci.yml` runs on every push, pull request, manual dispatch, and version tag (`v*`):

1. **Version gate:** it reads `versionCode` and `versionName` from `app/build.gradle.kts`. On a tag, the tag must be exactly `v<versionName>`, or the run stops before building.
2. Unit tests run and the debug APK is uploaded as the `SalviaPicalo-APK` artifact.
3. On a tag (or when signing secrets exist), it builds the R8-optimized release, verifies the signature with `apksigner`, checks the package name and version in the APK with `aapt`, and uploads `SalviaPicalo-release.apk`.
4. On a tag, the `publish-release` job creates a GitHub Release named `SalviaPicalo vX.Y.Z` with generated release notes and attaches the signed APK.

### Release steps

1. Bump `versionCode` and `versionName` in `app/build.gradle.kts` and merge to `main` after CI passes.
2. Add the signing secrets once (see below).
3. Tag the release and push the tag:

   ```bash
   git checkout main && git pull
   git tag v1.0.0
   git push origin v1.0.0
   ```

4. The workflow builds, signs, verifies, and publishes the release. The download link at the top of this README always fetches the latest APK.

### Signing secrets (CI)

Set these in **Settings → Secrets and variables → Actions**, or with the `gh` CLI:

- `RELEASE_KEYSTORE_BASE64`: base64 output of the keystore file
- `RELEASE_STORE_PASSWORD`: keystore password
- `RELEASE_KEY_PASSWORD`: key password
- `RELEASE_KEY_ALIAS` (optional): key alias, defaults to `salviapicalo`

A tag run without signing secrets fails on purpose; no debug-signed APK is published as a release.

### Local / Termux build (Signed)

The release build is optimized with R8 code shrinking and resource shrinking. Signing keys are never committed; Gradle reads them from `keystore.properties` in the project root or from environment variables.

1. Create your own upload key (run once, keep the `.jks` file and passwords safe):

   ```bash
   keytool -genkeypair -v -keystore salviapicalo-release.jks -alias salviapicalo \
     -keyalg RSA -keysize 2048 -validity 10000
   ```

2. Either create `keystore.properties` in the project root:

   ```properties
   storeFile=/absolute/path/to/salviapicalo-release.jks
   storePassword=YOUR_STORE_PASSWORD
   keyAlias=salviapicalo
   keyPassword=YOUR_KEY_PASSWORD
   ```

   or pass environment variables (in Termux, `$HOME` is the Termux home directory):

   ```bash
   export RELEASE_STORE_FILE="$HOME/salviapicalo-release.jks"
   export RELEASE_STORE_PASSWORD="YOUR_STORE_PASSWORD"
   export RELEASE_KEY_ALIAS="salviapicalo"
   export RELEASE_KEY_PASSWORD="YOUR_KEY_PASSWORD"
   ```

3. Build the release APK:

   ```bash
   ./gradlew assembleRelease
   ```

   Output: `app/build/outputs/apk/release/app-release.apk`.

4. Verify the signature:

   ```bash
   apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk
   ```
