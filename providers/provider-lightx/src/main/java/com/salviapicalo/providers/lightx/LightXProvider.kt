package com.salviapicalo.providers.lightx

import com.salviapicalo.core.model.*
import com.salviapicalo.core.network.NetworkHelpers
import com.salviapicalo.core.network.SalviaHttpClientFactory
import com.salviapicalo.providers.contract.SalviaProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject

class LightXProvider : SalviaProvider {
    override val metadata = ProviderMetadata(
        id = "lightx",
        displayName = "LightX API",
        shortName = "LightX",
        category = ProviderCategory.CLOUD_BASELINE,
        capabilities = setOf(GenerationMode.TRY_ON, GenerationMode.FACE_SWAP, GenerationMode.STYLE_PROMPT),
        authScheme = AuthScheme.X_API_KEY,
        transport = TransportProtocol.PUBLIC_URL_JSON,
        defaultBaseUrl = "https://api.lightxeditor.com",
        requiresApiKey = true,
        requiresCustomBaseUrl = false,
        requiresPublicImageUrl = true,
        qualityTierScore = 0.87,
        freeTierSummaryEn = "Free starter credits on signup (needs URL Bridge)",
        freeTierSummaryFa = "اعتبار اولیه رایگان (نیازمند فعال‌سازی URL Bridge)",
        keyHelpUrl = "https://www.lightxeditor.com/api/",
        keyHintEn = "x-api-key from LightX Developer Portal",
        keyHintFa = "کلید x-api-key از پرتال توسعه‌دهندگان LightX"
    )

    override suspend fun generate(
        request: UnifiedGenerationRequest,
        onProgress: (ProgressEvent) -> Unit
    ): UnifiedGenerationResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val apiKey = request.credentials.apiKey.trim()
        if (apiKey.isBlank()) {
            throw ProviderException(metadata.id, ProviderFailureKind.MISSING_API_KEY, "LightX API key is missing.")
        }
        val baseUrl = NetworkHelpers.normalizeBaseUrl(request.credentials.baseUrl, metadata.defaultBaseUrl)
        val client = SalviaHttpClientFactory.shared

        onProgress(ProgressEvent(JobStage.UPLOADING, metadata.id, metadata.shortName, "Preparing public image URLs"))
        val imageUrl = NetworkHelpers.uploadToPublicBridge(client, request.personMedia, request.urlBridgeConfig, metadata.id)
        val refUrl = if (request.mode != GenerationMode.STYLE_PROMPT && request.referenceMedia != null) {
            NetworkHelpers.uploadToPublicBridge(client, request.referenceMedia!!, request.urlBridgeConfig, metadata.id)
        } else ""

        val (endpoint, payload) = when (request.mode) {
            GenerationMode.FACE_SWAP -> "/external/api/v1/face-swap" to JSONObject()
                .put("imageUrl", imageUrl)
                .put("styleImageUrl", refUrl)
            GenerationMode.TRY_ON -> "/external/api/v2/aivirtualtryon" to JSONObject()
                .put("imageUrl", imageUrl)
                .put("styleImageUrl", refUrl)
            GenerationMode.STYLE_PROMPT -> "/external/api/v1/outfit" to JSONObject()
                .put("imageUrl", imageUrl)
                .put("textPrompt", request.prompt.ifBlank { "tailored modern studio blazer" })
        }

        onProgress(ProgressEvent(JobStage.QUEUED, metadata.id, metadata.shortName, "Submitting job"))
        val headers = mapOf("x-api-key" to apiKey)
        val (code, raw) = NetworkHelpers.executeJsonPost(
            client, "$baseUrl$endpoint", payload.toString(), headers, metadata.id
        )
        if (code !in 200..299) throw NetworkHelpers.mapHttpException(metadata.id, code, raw)
        val bodyObj = JSONObject(raw).optJSONObject("body")
        val orderId = bodyObj?.optString("orderId").orEmpty()
        val immediateUrl = bodyObj?.optString("output").orEmpty()

        val finalUrl = if (immediateUrl.isNotBlank()) {
            immediateUrl
        } else if (orderId.isNotBlank()) {
            onProgress(ProgressEvent(JobStage.RENDERING, metadata.id, metadata.shortName, "Rendering"))
            NetworkHelpers.pollWithBackoff(metadata.id) {
                val (pCode, pRaw) = NetworkHelpers.executeJsonPost(
                    client,
                    "$baseUrl/external/api/v1/order-status",
                    JSONObject().put("orderId", orderId).toString(),
                    headers,
                    metadata.id
                )
                if (pCode !in 200..299) throw NetworkHelpers.mapHttpException(metadata.id, pCode, pRaw)
                val b = JSONObject(pRaw).optJSONObject("body")
                when (b?.optString("status")?.lowercase()) {
                    "active" -> b.optString("output").takeIf { it.isNotBlank() }
                    "failed" -> throw ProviderException(metadata.id, ProviderFailureKind.SERVER_ERROR, "LightX order failed.")
                    else -> null
                }
            }
        } else {
            throw ProviderException(metadata.id, ProviderFailureKind.INVALID_RESPONSE, "No orderId or output returned.")
        }

        onProgress(ProgressEvent(JobStage.FINALIZING, metadata.id, metadata.shortName, "Downloading result"))
        val bytes = NetworkHelpers.downloadBytes(client, finalUrl, metadata.id)
        UnifiedGenerationResult(
            providerId = metadata.id,
            providerName = metadata.shortName,
            imageBytes = bytes,
            latencyMs = System.currentTimeMillis() - start
        )
    }

    override suspend fun ping(credentials: ProviderCredentials): PingResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        if (credentials.apiKey.isBlank()) return@withContext PingResult(metadata.id, false, 0, "Missing API key")
        val baseUrl = NetworkHelpers.normalizeBaseUrl(credentials.baseUrl, metadata.defaultBaseUrl)
        runCatching {
            val req = Request.Builder().url("$baseUrl/external/api/v1/order-status")
                .header("x-api-key", credentials.apiKey.trim())
                .get()
                .build()
            SalviaHttpClientFactory.shared.newCall(req).execute().use { resp ->
                val ok = resp.code != 401 && resp.code != 403
                PingResult(metadata.id, ok, System.currentTimeMillis() - start, "HTTP ${resp.code}", resp.code)
            }
        }.getOrElse {
            PingResult(metadata.id, false, System.currentTimeMillis() - start, it.message ?: "Unreachable")
        }
    }
}
