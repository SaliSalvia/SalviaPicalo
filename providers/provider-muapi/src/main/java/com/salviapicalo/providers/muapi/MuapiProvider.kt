package com.salviapicalo.providers.muapi

import com.salviapicalo.core.model.*
import com.salviapicalo.core.network.NetworkHelpers
import com.salviapicalo.core.network.SalviaHttpClientFactory
import com.salviapicalo.providers.contract.SalviaProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject

class MuapiProvider : SalviaProvider {
    override val metadata = ProviderMetadata(
        id = "muapi",
        displayName = "Muapi.ai Face Swap",
        shortName = "Muapi",
        category = ProviderCategory.CLOUD_EXTENDED,
        capabilities = setOf(GenerationMode.FACE_SWAP),
        authScheme = AuthScheme.X_API_KEY,
        transport = TransportProtocol.PUBLIC_URL_JSON,
        defaultBaseUrl = "https://api.muapi.ai/api/v1",
        requiresApiKey = true,
        requiresCustomBaseUrl = false,
        requiresPublicImageUrl = true,
        qualityTierScore = 0.90,
        freeTierSummaryEn = "Free sandbox key (is_test:true); ~$0.02/image live",
        freeTierSummaryFa = "کلید سندباکس رایگان برای تست (۰.۰۲ دلار در هر تصویر واقعی)",
        keyHelpUrl = "https://dev.muapi.ai",
        keyHintEn = "x-api-key from Muapi Dashboard",
        keyHintFa = "کلید x-api-key از داشبورد Muapi"
    )

    override suspend fun generate(
        request: UnifiedGenerationRequest,
        onProgress: (ProgressEvent) -> Unit
    ): UnifiedGenerationResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val apiKey = request.credentials.apiKey.trim()
        if (apiKey.isBlank()) {
            throw ProviderException(metadata.id, ProviderFailureKind.MISSING_API_KEY, "Muapi API key is missing.")
        }
        val refMedia = request.referenceMedia
            ?: throw ProviderException(metadata.id, ProviderFailureKind.INVALID_RESPONSE, "Source face image is required.")
        val baseUrl = NetworkHelpers.normalizeBaseUrl(request.credentials.baseUrl, metadata.defaultBaseUrl)
        val client = SalviaHttpClientFactory.shared

        onProgress(ProgressEvent(JobStage.UPLOADING, metadata.id, metadata.shortName, "Preparing public image URLs"))
        val targetUrl = NetworkHelpers.uploadToPublicBridge(client, request.personMedia, request.urlBridgeConfig, metadata.id)
        val swapUrl = NetworkHelpers.uploadToPublicBridge(client, refMedia, request.urlBridgeConfig, metadata.id)

        val payload = JSONObject()
            .put("image_url", targetUrl)
            .put("swap_url", swapUrl)
            .put("target_index", request.targetFaceIndex)

        onProgress(ProgressEvent(JobStage.QUEUED, metadata.id, metadata.shortName, "Submitting job to Muapi"))
        val headers = mapOf("x-api-key" to apiKey)
        val (code, raw) = NetworkHelpers.executeJsonPost(
            client, "$baseUrl/ai-image-face-swap", payload.toString(), headers, metadata.id
        )
        if (code !in 200..299) throw NetworkHelpers.mapHttpException(metadata.id, code, raw)
        val obj = JSONObject(raw)
        val requestId = obj.optString("request_id").ifBlank { obj.optJSONObject("data")?.optString("request_id").orEmpty() }
        val directOut = obj.optJSONArray("outputs")?.optString(0).orEmpty()
            .ifBlank { obj.optString("output") }

        val outputUrl = if (directOut.isNotBlank()) {
            directOut
        } else if (requestId.isNotBlank()) {
            onProgress(ProgressEvent(JobStage.RENDERING, metadata.id, metadata.shortName, "Processing face swap"))
            NetworkHelpers.pollWithBackoff(metadata.id) {
                val pollReq = Request.Builder()
                    .url("$baseUrl/predictions/$requestId/result")
                    .header("x-api-key", apiKey)
                    .get()
                    .build()
                client.newCall(pollReq).execute().use { resp ->
                    val pRaw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) throw NetworkHelpers.mapHttpException(metadata.id, resp.code, pRaw)
                    val pObj = JSONObject(pRaw)
                    when (pObj.optString("status").lowercase()) {
                        "completed", "succeeded", "success" ->
                            pObj.optJSONArray("outputs")?.optString(0)?.takeIf { it.isNotBlank() }
                                ?: pObj.optString("output").takeIf { it.isNotBlank() }
                        "failed", "error" -> throw ProviderException(
                            metadata.id, ProviderFailureKind.SERVER_ERROR, pObj.optString("error", "Muapi task failed.")
                        )
                        else -> null
                    }
                }
            }
        } else {
            throw ProviderException(metadata.id, ProviderFailureKind.INVALID_RESPONSE, "Muapi returned no request_id.")
        }

        onProgress(ProgressEvent(JobStage.FINALIZING, metadata.id, metadata.shortName, "Downloading output"))
        val bytes = NetworkHelpers.downloadBytes(client, outputUrl, metadata.id)
        val isMock = obj.optBoolean("is_test", false)
        UnifiedGenerationResult(
            providerId = metadata.id,
            providerName = metadata.shortName,
            imageBytes = bytes,
            latencyMs = System.currentTimeMillis() - start,
            isSandboxMock = isMock
        )
    }

    override suspend fun ping(credentials: ProviderCredentials): PingResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        if (credentials.apiKey.isBlank()) return@withContext PingResult(metadata.id, false, 0, "Missing API key")
        val baseUrl = NetworkHelpers.normalizeBaseUrl(credentials.baseUrl, metadata.defaultBaseUrl)
        runCatching {
            val req = Request.Builder()
                .url("$baseUrl/predictions/ping-check/result")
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
