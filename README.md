# SalviaPicalo

A multi-module Android studio app for **AI Virtual Clothes Try-On**, **Face Swap**, and **Style Prompt Editing**, built with **Kotlin**, **Jetpack Compose (Material 3)**, **Room**, and **Android Keystore (AES-256-GCM)** encrypted BYOK key management.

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
- Gemini Image Studio (BYOK `generateContent`)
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

- `:app` — Compose UI, Obsidian Salvia theme, Navigation, ViewModel, Dual-Mode `ExecutionRouter`
- `:core-model` — Domain models, `RoutingMode`, capabilities, pre-flight & result contracts
- `:core-security` — Android Keystore AES-256-GCM vault & DataStore settings
- `:core-media` — EXIF fix, smart resize, offline face/lighting check, MediaStore export
- `:core-network` — OkHttp HTTP/2 pool, Gradio v5 SSE parser, exponential backoff poller, URL Bridge
- `:core-database` — Room DB for creation history and provider EMA latency telemetry
- `:providers/*` — Isolated adapter modules for every cloud and self-hosted provider
