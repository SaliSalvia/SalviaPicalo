package com.salviapicalo.providers.selfhosted

import com.salviapicalo.core.model.*
import com.salviapicalo.core.network.NetworkHelpers
import com.salviapicalo.core.network.SalviaHttpClientFactory
import com.salviapicalo.providers.contract.SalviaProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

class NvzhuangProvider : SalviaProvider {
    override val metadata = ProviderMetadata(
        id = "nvzhuang",
        displayName = "nvzhuang (Self-Hosted GoFrame)",
        shortName = "nvzhuang",
        category = ProviderCategory.SELF_HOSTED,
        capabilities = setOf(GenerationMode.TRY_ON),
        authScheme = AuthScheme.NONE_OR_CUSTOM,
        transport = TransportProtocol.BASE64_JSON_SYNC,
        defaultBaseUrl = "http://192.168.1.100:8000",
        requiresApiKey = false,
        requiresCustomBaseUrl = true,
        requiresPublicImageUrl = false,
        qualityTierScore = 0.92,
        freeTierSummaryEn = "Free MIT self-hosted GoFrame backend (POST /tryon)",
        freeTierSummaryFa = "سرور محلی/رایگان متن‌باز MIT با GoFrame (مسیر POST /tryon)",
        keyHelpUrl = "https://github.com/paipiange/nvzhuang",
        keyHintEn = "Your self-hosted base URL + optional auth token",
        keyHintFa = "آدرس سرور شخصی (مثلاً http://IP:8000) + توکن اختیاری"
    )

    override suspend fun generate(
        request: UnifiedGenerationRequest,
        onProgress: (ProgressEvent) -> Unit
    ): UnifiedGenerationResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val baseUrl = request.credentials.baseUrl.trim().trimEnd('/')
        if (baseUrl.isBlank()) {
            throw ProviderException(metadata.id, ProviderFailureKind.MISSING_BASE_URL, "Enter your nvzhuang server URL in API Vault.")
        }
        val garment = request.referenceMedia
            ?: throw ProviderException(metadata.id, ProviderFailureKind.INVALID_RESPONSE, "Garment image is required.")

        val payload = JSONObject().apply {
            put("person_image", request.personMedia.dataUri)
            put("garment_image", garment.dataUri)
            put("prompt", request.prompt)
            if (request.credentials.modelOrSpace.isNotBlank()) put("model", request.credentials.modelOrSpace)
        }
        val headers = if (request.credentials.apiKey.isNotBlank()) {
            mapOf("Authorization" to "Bearer ${request.credentials.apiKey.trim()}")
        } else emptyMap()

        onProgress(ProgressEvent(JobStage.RENDERING, metadata.id, metadata.shortName, "Calling self-hosted nvzhuang"))
        val (code, raw) = NetworkHelpers.executeJsonPost(
            SalviaHttpClientFactory.shared, "$baseUrl/tryon", payload.toString(), headers, metadata.id
        )
        if (code !in 200..299) throw NetworkHelpers.mapHttpException(metadata.id, code, raw)
        val bytes = parseLocalResultBytes(raw, metadata.id)
        UnifiedGenerationResult(metadata.id, metadata.shortName, bytes, latencyMs = System.currentTimeMillis() - start)
    }

    override suspend fun ping(credentials: ProviderCredentials): PingResult =
        pingSimple(metadata.id, credentials.baseUrl, credentials.apiKey)
}

class ReActorWebUiProvider : SalviaProvider {
    override val metadata = ProviderMetadata(
        id = "reactor_webui",
        displayName = "ReActor (Self-Hosted SD-WebUI)",
        shortName = "ReActor",
        category = ProviderCategory.SELF_HOSTED,
        capabilities = setOf(GenerationMode.FACE_SWAP),
        authScheme = AuthScheme.NONE_OR_CUSTOM,
        transport = TransportProtocol.BASE64_JSON_SYNC,
        defaultBaseUrl = "http://192.168.1.100:7860",
        requiresApiKey = false,
        requiresCustomBaseUrl = true,
        requiresPublicImageUrl = false,
        qualityTierScore = 0.90,
        freeTierSummaryEn = "Free local GPU execution via /reactor/image",
        freeTierSummaryFa = "اجرای رایگان روی GPU شخصی از طریق /reactor/image",
        keyHelpUrl = "https://github.com/Gourieff/sd-webui-reactor",
        keyHintEn = "SD-WebUI base URL (e.g. http://192.168.x.x:7860)",
        keyHintFa = "آدرس SD-WebUI محلی (مثلاً http://192.168.x.x:7860)"
    )

    override suspend fun generate(
        request: UnifiedGenerationRequest,
        onProgress: (ProgressEvent) -> Unit
    ): UnifiedGenerationResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val baseUrl = request.credentials.baseUrl.trim().trimEnd('/')
        if (baseUrl.isBlank()) {
            throw ProviderException(metadata.id, ProviderFailureKind.MISSING_BASE_URL, "Enter your SD-WebUI server URL in API Vault.")
        }
        val refFace = request.referenceMedia
            ?: throw ProviderException(metadata.id, ProviderFailureKind.INVALID_RESPONSE, "Source face image is required.")

        val payload = JSONObject().apply {
            put("source_image", refFace.dataUri)
            put("target_image", request.personMedia.dataUri)
            put("source_faces_index", JSONArray().put(0))
            put("face_index", JSONArray().put(request.targetFaceIndex))
            put("upscaler", "None")
            put("scale", 1)
            put("face_restorer", "CodeFormer")
            put("restorer_visibility", 0.85)
            put("model", request.credentials.modelOrSpace.ifBlank { "inswapper_128.onnx" })
            put("save_to_file", false)
            put("mask_face", true)
        }
        val headers = if (request.credentials.apiKey.isNotBlank()) {
            mapOf("Authorization" to "Bearer ${request.credentials.apiKey.trim()}")
        } else emptyMap()

        onProgress(ProgressEvent(JobStage.RENDERING, metadata.id, metadata.shortName, "Running ReActor locally"))
        val (code, raw) = NetworkHelpers.executeJsonPost(
            SalviaHttpClientFactory.shared, "$baseUrl/reactor/image", payload.toString(), headers, metadata.id
        )
        if (code !in 200..299) throw NetworkHelpers.mapHttpException(metadata.id, code, raw)
        val bytes = parseLocalResultBytes(raw, metadata.id)
        UnifiedGenerationResult(metadata.id, metadata.shortName, bytes, latencyMs = System.currentTimeMillis() - start)
    }

    override suspend fun ping(credentials: ProviderCredentials): PingResult =
        pingSimple(metadata.id, credentials.baseUrl, credentials.apiKey, "/sdapi/v1/options")
}

class OpenGenerativeAiProvider : SalviaProvider {
    override val metadata = ProviderMetadata(
        id = "open_gen_ai",
        displayName = "Open-Generative-AI (Self-Hosted)",
        shortName = "OpenGenAI",
        category = ProviderCategory.SELF_HOSTED,
        capabilities = setOf(GenerationMode.FACE_SWAP, GenerationMode.TRY_ON, GenerationMode.STYLE_PROMPT),
        authScheme = AuthScheme.X_API_KEY,
        transport = TransportProtocol.CUSTOM_REST,
        defaultBaseUrl = "http://192.168.1.100:3000/api",
        requiresApiKey = false,
        requiresCustomBaseUrl = true,
        requiresPublicImageUrl = false,
        qualityTierScore = 0.86,
        freeTierSummaryEn = "Free MIT multi-model studio wrapper (Muapi or Self-Host)",
        freeTierSummaryFa = "استودیوی متن‌باز MIT (قابل اتصال به سرور شخصی یا Muapi)",
        keyHelpUrl = "https://github.com",
        keyHintEn = "Custom Base URL + optional x-api-key",
        keyHintFa = "آدرس سرور شخصی + کلید اختیاری x-api-key"
    )

    override suspend fun generate(
        request: UnifiedGenerationRequest,
        onProgress: (ProgressEvent) -> Unit
    ): UnifiedGenerationResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val baseUrl = request.credentials.baseUrl.trim().trimEnd('/')
        if (baseUrl.isBlank()) {
            throw ProviderException(metadata.id, ProviderFailureKind.MISSING_BASE_URL, "Enter your Open-Generative-AI server URL.")
        }
        val path = when (request.mode) {
            GenerationMode.FACE_SWAP -> "/face-swap"
            GenerationMode.TRY_ON -> "/try-on"
            GenerationMode.STYLE_PROMPT -> "/edit"
        }
        val payload = JSONObject().apply {
            put("image", request.personMedia.dataUri)
            request.referenceMedia?.let { put("reference_image", it.dataUri) }
            if (request.prompt.isNotBlank()) put("prompt", request.prompt)
        }
        val headers = if (request.credentials.apiKey.isNotBlank()) {
            mapOf("x-api-key" to request.credentials.apiKey.trim())
        } else emptyMap()

        onProgress(ProgressEvent(JobStage.RENDERING, metadata.id, metadata.shortName, "Calling Open-Generative-AI"))
        val (code, raw) = NetworkHelpers.executeJsonPost(
            SalviaHttpClientFactory.shared, "$baseUrl$path", payload.toString(), headers, metadata.id
        )
        if (code !in 200..299) throw NetworkHelpers.mapHttpException(metadata.id, code, raw)
        val bytes = parseLocalResultBytes(raw, metadata.id)
        UnifiedGenerationResult(metadata.id, metadata.shortName, bytes, latencyMs = System.currentTimeMillis() - start)
    }

    override suspend fun ping(credentials: ProviderCredentials): PingResult =
        pingSimple(metadata.id, credentials.baseUrl, credentials.apiKey)
}

class OpenHiggsfieldProvider : SalviaProvider {
    override val metadata = ProviderMetadata(
        id = "open_higgsfield",
        displayName = "Open-Higgsfield (Self-Hosted)",
        shortName = "Higgsfield",
        category = ProviderCategory.SELF_HOSTED,
        capabilities = setOf(GenerationMode.FACE_SWAP),
        authScheme = AuthScheme.NONE_OR_CUSTOM,
        transport = TransportProtocol.CUSTOM_REST,
        defaultBaseUrl = "http://192.168.1.100:8080/api",
        requiresApiKey = false,
        requiresCustomBaseUrl = true,
        requiresPublicImageUrl = false,
        qualityTierScore = 0.84,
        freeTierSummaryEn = "Free MIT local/GPU inference server",
        freeTierSummaryFa = "سرور استنتاج محلی رایگان MIT روی GPU شخصی",
        keyHelpUrl = "https://github.com/synvia-corp/Open-Higgsfield",
        keyHintEn = "Self-hosted server base URL",
        keyHintFa = "آدرس پایه سرور Open-Higgsfield شما"
    )

    override suspend fun generate(
        request: UnifiedGenerationRequest,
        onProgress: (ProgressEvent) -> Unit
    ): UnifiedGenerationResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val baseUrl = request.credentials.baseUrl.trim().trimEnd('/')
        if (baseUrl.isBlank()) {
            throw ProviderException(metadata.id, ProviderFailureKind.MISSING_BASE_URL, "Enter your Open-Higgsfield server URL.")
        }
        val refFace = request.referenceMedia
            ?: throw ProviderException(metadata.id, ProviderFailureKind.INVALID_RESPONSE, "Source face image is required.")
        val payload = JSONObject()
            .put("target_image", request.personMedia.dataUri)
            .put("source_face", refFace.dataUri)
        val headers = if (request.credentials.apiKey.isNotBlank()) {
            mapOf("Authorization" to "Bearer ${request.credentials.apiKey.trim()}")
        } else emptyMap()

        onProgress(ProgressEvent(JobStage.RENDERING, metadata.id, metadata.shortName, "Calling Open-Higgsfield"))
        val (code, raw) = NetworkHelpers.executeJsonPost(
            SalviaHttpClientFactory.shared, "$baseUrl/face-swap", payload.toString(), headers, metadata.id
        )
        if (code !in 200..299) throw NetworkHelpers.mapHttpException(metadata.id, code, raw)
        val bytes = parseLocalResultBytes(raw, metadata.id)
        UnifiedGenerationResult(metadata.id, metadata.shortName, bytes, latencyMs = System.currentTimeMillis() - start)
    }

    override suspend fun ping(credentials: ProviderCredentials): PingResult =
        pingSimple(metadata.id, credentials.baseUrl, credentials.apiKey)
}

private suspend fun parseLocalResultBytes(raw: String, providerId: String): ByteArray {
    val json = runCatching { JSONObject(raw) }.getOrNull()
        ?: throw ProviderException(providerId, ProviderFailureKind.INVALID_RESPONSE, "Invalid JSON response from server.")
    val base64 = json.optString("image")
        .ifBlank { json.optString("result") }
        .ifBlank { json.optJSONArray("images")?.optString(0).orEmpty() }
    if (base64.startsWith("http")) {
        return NetworkHelpers.downloadBytes(SalviaHttpClientFactory.shared, base64, providerId)
    }
    if (base64.isNotBlank()) {
        return NetworkHelpers.decodeBase64Image(base64, providerId)
    }
    val url = json.optString("url").ifBlank { json.optString("output_url") }
    if (url.isNotBlank()) {
        return NetworkHelpers.downloadBytes(SalviaHttpClientFactory.shared, url, providerId)
    }
    throw ProviderException(providerId, ProviderFailureKind.INVALID_RESPONSE, "Server response contained no image data.")
}

private suspend fun pingSimple(
    providerId: String,
    rawBaseUrl: String,
    apiKey: String,
    healthPath: String = ""
): PingResult = withContext(Dispatchers.IO) {
    val start = System.currentTimeMillis()
    val baseUrl = rawBaseUrl.trim().trimEnd('/')
    if (baseUrl.isBlank()) return@withContext PingResult(providerId, false, 0, "Missing server URL")
    runCatching {
        val builder = Request.Builder().url("$baseUrl$healthPath").get()
        if (apiKey.isNotBlank()) builder.header("Authorization", "Bearer ${apiKey.trim()}")
        SalviaHttpClientFactory.shared.newCall(builder.build()).execute().use { resp ->
            PingResult(providerId, resp.code in 200..405, System.currentTimeMillis() - start, "HTTP ${resp.code}", resp.code)
        }
    }.getOrElse {
        PingResult(providerId, false, System.currentTimeMillis() - start, it.message ?: "Unreachable")
    }
}
