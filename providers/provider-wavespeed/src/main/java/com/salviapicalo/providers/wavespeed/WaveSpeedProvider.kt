package com.salviapicalo.providers.wavespeed

import com.salviapicalo.core.model.*
import com.salviapicalo.core.network.NetworkHelpers
import com.salviapicalo.core.network.SalviaHttpClientFactory
import com.salviapicalo.providers.contract.SalviaProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject

class WaveSpeedProvider : SalviaProvider {
    override val metadata = ProviderMetadata(
        id = "wavespeed",
        displayName = "WaveSpeedAI Face Swap",
        shortName = "WaveSpeed",
        category = ProviderCategory.CLOUD_BASELINE,
        capabilities = setOf(GenerationMode.FACE_SWAP),
        authScheme = AuthScheme.BEARER_TOKEN,
        transport = TransportProtocol.PUBLIC_URL_JSON,
        defaultBaseUrl = "https://api.wavespeed.ai",
        requiresApiKey = true,
        requiresCustomBaseUrl = false,
        requiresPublicImageUrl = true,
        qualityTierScore = 0.91,
        freeTierSummaryEn = "Starter credits on signup (~$0.01/image after)",
        freeTierSummaryFa = "اعتبار اولیه رایگان (بعد از آن حدود ۰.۰۱ دلار هر تصویر)",
        keyHelpUrl = "https://wavespeed.ai",
        keyHintEn = "Bearer API key from WaveSpeedAI",
        keyHintFa = "کلید Bearer از پنل WaveSpeedAI"
    )

    override suspend fun generate(
        request: UnifiedGenerationRequest,
        onProgress: (ProgressEvent) -> Unit
    ): UnifiedGenerationResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val apiKey = request.credentials.apiKey.trim()
        if (apiKey.isBlank()) {
            throw ProviderException(metadata.id, ProviderFailureKind.MISSING_API_KEY, "WaveSpeedAI API key is missing.")
        }
        val refMedia = request.referenceMedia
            ?: throw ProviderException(metadata.id, ProviderFailureKind.INVALID_RESPONSE, "Source face image is required.")
        val baseUrl = NetworkHelpers.normalizeBaseUrl(request.credentials.baseUrl, metadata.defaultBaseUrl)
        val client = SalviaHttpClientFactory.shared

        onProgress(ProgressEvent(JobStage.UPLOADING, metadata.id, metadata.shortName, "Preparing image URLs"))
        val targetUrl = NetworkHelpers.uploadToPublicBridge(client, request.personMedia, request.urlBridgeConfig, metadata.id)
        val faceUrl = NetworkHelpers.uploadToPublicBridge(client, refMedia, request.urlBridgeConfig, metadata.id)

        val payload = JSONObject()
            .put("image", targetUrl)
            .put("face_image", faceUrl)
            .put("target_index", request.targetFaceIndex)
            .put("target_gender", "all")

        onProgress(ProgressEvent(JobStage.QUEUED, metadata.id, metadata.shortName, "Submitting prediction"))
        val headers = mapOf("Authorization" to "Bearer $apiKey")
        val (code, raw) = NetworkHelpers.executeJsonPost(
            client, "$baseUrl/api/v3/wavespeed-ai/image-face-swap", payload.toString(), headers, metadata.id
        )
        if (code !in 200..299) throw NetworkHelpers.mapHttpException(metadata.id, code, raw)
        val data = JSONObject(raw).optJSONObject("data") ?: JSONObject(raw)
        val predictionId = data.optString("id").ifBlank { data.optString("prediction_id") }
        val immediate = data.optJSONArray("outputs")?.optString(0).orEmpty()

        val resultUrl = if (immediate.isNotBlank()) {
            immediate
        } else if (predictionId.isNotBlank()) {
            onProgress(ProgressEvent(JobStage.RENDERING, metadata.id, metadata.shortName, "Rendering"))
            NetworkHelpers.pollWithBackoff(metadata.id) {
                val pollReq = Request.Builder()
                    .url("$baseUrl/api/v3/predictions/$predictionId/result")
                    .header("Authorization", "Bearer $apiKey")
                    .get()
                    .build()
                client.newCall(pollReq).execute().use { resp ->
                    val pRaw = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) throw NetworkHelpers.mapHttpException(metadata.id, resp.code, pRaw)
                    val pData = JSONObject(pRaw).optJSONObject("data") ?: JSONObject(pRaw)
                    when (pData.optString("status").lowercase()) {
                        "completed", "succeeded" -> pData.optJSONArray("outputs")?.optString(0)?.takeIf { it.isNotBlank() }
                        "failed", "error" -> throw ProviderException(
                            metadata.id, ProviderFailureKind.SERVER_ERROR, pData.optString("error", "WaveSpeedAI failed.")
                        )
                        else -> null
                    }
                }
            }
        } else {
            throw ProviderException(metadata.id, ProviderFailureKind.INVALID_RESPONSE, "No prediction ID returned.")
        }

        onProgress(ProgressEvent(JobStage.FINALIZING, metadata.id, metadata.shortName, "Downloading output"))
        val bytes = NetworkHelpers.downloadBytes(client, resultUrl, metadata.id)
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
            val req = Request.Builder().url("$baseUrl/api/v3/balance")
                .header("Authorization", "Bearer ${credentials.apiKey.trim()}")
                .get()
                .build()
            SalviaHttpClientFactory.shared.newCall(req).execute().use { resp ->
                PingResult(metadata.id, resp.code != 401 && resp.code != 403, System.currentTimeMillis() - start, "HTTP ${resp.code}", resp.code)
            }
        }.getOrElse {
            PingResult(metadata.id, false, System.currentTimeMillis() - start, it.message ?: "Unreachable")
        }
    }
}
