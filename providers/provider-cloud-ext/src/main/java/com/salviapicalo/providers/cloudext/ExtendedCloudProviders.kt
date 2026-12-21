package com.salviapicalo.providers.cloudext

import com.salviapicalo.core.model.*
import com.salviapicalo.core.network.NetworkHelpers
import com.salviapicalo.core.network.SalviaHttpClientFactory
import com.salviapicalo.providers.contract.SalviaProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

class WiroAiProvider : SalviaProvider {
    override val metadata = ProviderMetadata(
        id = "wiro_ai",
        displayName = "Wiro AI (Qwen Image Edit)",
        shortName = "Wiro Qwen",
        category = ProviderCategory.CLOUD_EXTENDED,
        capabilities = setOf(GenerationMode.STYLE_PROMPT, GenerationMode.TRY_ON),
        authScheme = AuthScheme.X_API_KEY,
        transport = TransportProtocol.BASE64_JSON_POLL,
        defaultBaseUrl = "https://api.wiro.ai/v1/Run/qwen/Qwen-Image-Edit",
        requiresApiKey = true,
        requiresCustomBaseUrl = false,
        requiresPublicImageUrl = false,
        qualityTierScore = 0.85,
        freeTierSummaryEn = "Pay-per-call REST image editing (BYOK)",
        freeTierSummaryFa = "پرداخت به‌ازای هر درخواست با کلید شخصی Wiro",
        keyHelpUrl = "https://wiro.ai",
        keyHintEn = "x-api-key from Wiro Dashboard",
        keyHintFa = "کلید x-api-key از داشبورد Wiro AI"
    )

    override suspend fun generate(
        request: UnifiedGenerationRequest,
        onProgress: (ProgressEvent) -> Unit
    ): UnifiedGenerationResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val apiKey = request.credentials.apiKey.trim()
        if (apiKey.isBlank()) {
            throw ProviderException(metadata.id, ProviderFailureKind.MISSING_API_KEY, "Wiro AI API key is missing.")
        }
        val endpoint = NetworkHelpers.normalizeBaseUrl(request.credentials.baseUrl, metadata.defaultBaseUrl)
        val payload = JSONObject().apply {
            put("prompt", request.prompt.ifBlank { "Update the outfit cleanly while preserving identity and natural lighting." })
            put("image", request.personMedia.dataUri)
            request.referenceMedia?.let { put("reference_image", it.dataUri) }
        }

        onProgress(ProgressEvent(JobStage.RENDERING, metadata.id, metadata.shortName, "Running Wiro Qwen edit"))
        val (code, raw) = NetworkHelpers.executeJsonPost(
            SalviaHttpClientFactory.shared,
            endpoint,
            payload.toString(),
            mapOf("x-api-key" to apiKey),
            metadata.id
        )
        if (code !in 200..299) throw NetworkHelpers.mapHttpException(metadata.id, code, raw)
        val json = JSONObject(raw)
        val socketToken = json.optString("socketaccesstoken")
        val taskId = json.optString("taskid")
        val directUrl = json.optJSONArray("outputs")?.optString(0).orEmpty()
            .ifBlank { json.optString("url") }
        val base64 = json.optString("image")

        val bytes = when {
            base64.isNotBlank() -> NetworkHelpers.decodeBase64Image(base64, metadata.id)
            directUrl.isNotBlank() -> NetworkHelpers.downloadBytes(SalviaHttpClientFactory.shared, directUrl, metadata.id)
            taskId.isNotBlank() -> {
                val polledUrl = NetworkHelpers.pollWithBackoff(metadata.id) {
                    val req = Request.Builder()
                        .url("https://api.wiro.ai/v1/Task/Detail")
                        .header("x-api-key", apiKey)
                        .post(okhttp3.FormBody.Builder().add("taskid", taskId).build())
                        .build()
                    SalviaHttpClientFactory.shared.newCall(req).execute().use { resp ->
                        val pRaw = resp.body?.string().orEmpty()
                        if (!resp.isSuccessful) throw NetworkHelpers.mapHttpException(metadata.id, resp.code, pRaw)
                        val task = JSONObject(pRaw).optJSONArray("tasklist")?.optJSONObject(0)
                        val status = task?.optString("status").orEmpty()
                        if (status.contains("end", ignoreCase = true) || status.contains("complete", ignoreCase = true)) {
                            task?.optJSONArray("outputs")?.optJSONObject(0)?.optString("url")?.takeIf { it.isNotBlank() }
                        } else if (status.contains("fail", ignoreCase = true) || status.contains("cancel", ignoreCase = true)) {
                            throw ProviderException(metadata.id, ProviderFailureKind.SERVER_ERROR, "Wiro task failed.")
                        } else null
                    }
                }
                NetworkHelpers.downloadBytes(SalviaHttpClientFactory.shared, polledUrl, metadata.id)
            }
            socketToken.isNotBlank() -> throw ProviderException(
                metadata.id, ProviderFailureKind.INVALID_RESPONSE, "Wiro returned async socket token without task URL."
            )
            else -> throw ProviderException(metadata.id, ProviderFailureKind.INVALID_RESPONSE, "No image returned by Wiro AI.")
        }

        UnifiedGenerationResult(metadata.id, metadata.shortName, bytes, latencyMs = System.currentTimeMillis() - start)
    }

    override suspend fun ping(credentials: ProviderCredentials): PingResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        if (credentials.apiKey.isBlank()) return@withContext PingResult(metadata.id, false, 0, "Missing API key")
        val endpoint = NetworkHelpers.normalizeBaseUrl(credentials.baseUrl, metadata.defaultBaseUrl)
        runCatching {
            val req = Request.Builder().url(endpoint).header("x-api-key", credentials.apiKey.trim()).get().build()
            SalviaHttpClientFactory.shared.newCall(req).execute().use { resp ->
                PingResult(metadata.id, resp.code != 401 && resp.code != 403, System.currentTimeMillis() - start, "HTTP ${resp.code}", resp.code)
            }
        }.getOrElse {
            PingResult(metadata.id, false, System.currentTimeMillis() - start, it.message ?: "Unreachable")
        }
    }
}

class PixaryAiProvider : SalviaProvider {
    override val metadata = ProviderMetadata(
        id = "pixary_ai",
        displayName = "PixaryAI Platform (REST)",
        shortName = "PixaryAI",
        category = ProviderCategory.CLOUD_EXTENDED,
        capabilities = setOf(GenerationMode.TRY_ON, GenerationMode.FACE_SWAP, GenerationMode.STYLE_PROMPT),
        authScheme = AuthScheme.X_API_KEY,
        transport = TransportProtocol.CUSTOM_REST,
        defaultBaseUrl = "https://api.pixaryai.com/v1",
        requiresApiKey = true,
        requiresCustomBaseUrl = false,
        requiresPublicImageUrl = false,
        qualityTierScore = 0.82,
        freeTierSummaryEn = "Credit-based REST platform (verify live API endpoint)",
        freeTierSummaryFa = "سرویس اعتباری ابری (آدرس API قابل تنظیم توسط کاربر)",
        keyHelpUrl = "https://pixaryai.com",
        keyHintEn = "API Key + optional custom endpoint override",
        keyHintFa = "کلید API + آدرس سرور دلخواه در صورت نیاز"
    )

    override suspend fun generate(
        request: UnifiedGenerationRequest,
        onProgress: (ProgressEvent) -> Unit
    ): UnifiedGenerationResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val apiKey = request.credentials.apiKey.trim()
        if (apiKey.isBlank()) {
            throw ProviderException(metadata.id, ProviderFailureKind.MISSING_API_KEY, "PixaryAI API key is missing.")
        }
        val baseUrl = NetworkHelpers.normalizeBaseUrl(request.credentials.baseUrl, metadata.defaultBaseUrl)
        val path = when (request.mode) {
            GenerationMode.TRY_ON -> "/try-on"
            GenerationMode.FACE_SWAP -> "/face-swap"
            GenerationMode.STYLE_PROMPT -> "/edit"
        }
        val payload = JSONObject().apply {
            put("image", request.personMedia.dataUri)
            request.referenceMedia?.let { put("reference_image", it.dataUri) }
            if (request.prompt.isNotBlank()) put("prompt", request.prompt)
        }
        onProgress(ProgressEvent(JobStage.RENDERING, metadata.id, metadata.shortName, "Calling PixaryAI"))
        val (code, raw) = NetworkHelpers.executeJsonPost(
            SalviaHttpClientFactory.shared,
            "$baseUrl$path",
            payload.toString(),
            mapOf("x-api-key" to apiKey, "Authorization" to "Bearer $apiKey"),
            metadata.id
        )
        if (code !in 200..299) throw NetworkHelpers.mapHttpException(metadata.id, code, raw)
        val bytes = extractImageBytes(raw, metadata.id)
        UnifiedGenerationResult(metadata.id, metadata.shortName, bytes, latencyMs = System.currentTimeMillis() - start)
    }

    override suspend fun ping(credentials: ProviderCredentials): PingResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        if (credentials.apiKey.isBlank()) return@withContext PingResult(metadata.id, false, 0, "Missing API key")
        val baseUrl = NetworkHelpers.normalizeBaseUrl(credentials.baseUrl, metadata.defaultBaseUrl)
        runCatching {
            val req = Request.Builder().url(baseUrl).header("x-api-key", credentials.apiKey.trim()).get().build()
            SalviaHttpClientFactory.shared.newCall(req).execute().use { resp ->
                PingResult(metadata.id, resp.code != 401 && resp.code != 403 && resp.code != 404, System.currentTimeMillis() - start, "HTTP ${resp.code}", resp.code)
            }
        }.getOrElse {
            PingResult(metadata.id, false, System.currentTimeMillis() - start, it.message ?: "Unreachable")
        }
    }
}

class CivitaiOrchestrationProvider : SalviaProvider {
    override val metadata = ProviderMetadata(
        id = "civitai_orch",
        displayName = "Civitai Orchestration API",
        shortName = "Civitai",
        category = ProviderCategory.CLOUD_EXTENDED,
        capabilities = setOf(GenerationMode.STYLE_PROMPT),
        authScheme = AuthScheme.BEARER_TOKEN,
        transport = TransportProtocol.BASE64_JSON_SYNC,
        defaultBaseUrl = "https://orchestration.civitai.com/v2/consumer/recipes",
        requiresApiKey = true,
        requiresCustomBaseUrl = false,
        requiresPublicImageUrl = false,
        qualityTierScore = 0.80,
        freeTierSummaryEn = "Uses your Civitai Buzz credits (standard safe recipe flow)",
        freeTierSummaryFa = "مبتنی بر اعتبار Buzz حساب Civitai (جریان استاندارد)",
        keyHelpUrl = "https://civitai.com/user/account",
        keyHintEn = "Bearer API Token from Civitai Account",
        keyHintFa = "توکن Bearer از تنظیمات حساب Civitai"
    )

    override suspend fun generate(
        request: UnifiedGenerationRequest,
        onProgress: (ProgressEvent) -> Unit
    ): UnifiedGenerationResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val apiKey = request.credentials.apiKey.trim()
        if (apiKey.isBlank()) {
            throw ProviderException(metadata.id, ProviderFailureKind.MISSING_API_KEY, "Civitai token is missing.")
        }
        val baseUrl = NetworkHelpers.normalizeBaseUrl(request.credentials.baseUrl, metadata.defaultBaseUrl)
        val payload = JSONObject().apply {
            put("prompt", request.prompt.ifBlank { "Editorial studio fashion portrait wearing sage wool blazer" })
            put("image", request.personMedia.dataUri)
        }
        onProgress(ProgressEvent(JobStage.RENDERING, metadata.id, metadata.shortName, "Calling Civitai Orchestration"))
        val (code, raw) = NetworkHelpers.executeJsonPost(
            SalviaHttpClientFactory.shared,
            "$baseUrl/chatCompletion",
            payload.toString(),
            mapOf("Authorization" to "Bearer $apiKey"),
            metadata.id
        )
        if (code !in 200..299) throw NetworkHelpers.mapHttpException(metadata.id, code, raw)
        val bytes = extractImageBytes(raw, metadata.id)
        UnifiedGenerationResult(metadata.id, metadata.shortName, bytes, latencyMs = System.currentTimeMillis() - start)
    }

    override suspend fun ping(credentials: ProviderCredentials): PingResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        if (credentials.apiKey.isBlank()) return@withContext PingResult(metadata.id, false, 0, "Missing API key")
        val baseUrl = NetworkHelpers.normalizeBaseUrl(credentials.baseUrl, metadata.defaultBaseUrl)
        runCatching {
            val req = Request.Builder().url(baseUrl).header("Authorization", "Bearer ${credentials.apiKey.trim()}").get().build()
            SalviaHttpClientFactory.shared.newCall(req).execute().use { resp ->
                PingResult(metadata.id, resp.code != 401 && resp.code != 403, System.currentTimeMillis() - start, "HTTP ${resp.code}", resp.code)
            }
        }.getOrElse {
            PingResult(metadata.id, false, System.currentTimeMillis() - start, it.message ?: "Unreachable")
        }
    }
}

internal suspend fun extractImageBytes(rawJson: String, providerId: String): ByteArray {
    val json = runCatching { JSONObject(rawJson) }.getOrNull()
        ?: throw ProviderException(providerId, ProviderFailureKind.INVALID_RESPONSE, "Unexpected non-JSON response.")
    val base64 = json.optString("image").ifBlank {
        json.optJSONArray("images")?.optString(0).orEmpty()
    }.ifBlank {
        json.optString("result_base64")
    }
    if (base64.startsWith("http")) {
        return NetworkHelpers.downloadBytes(SalviaHttpClientFactory.shared, base64, providerId)
    }
    if (base64.isNotBlank()) {
        return NetworkHelpers.decodeBase64Image(base64, providerId)
    }
    val url = json.optString("url")
        .ifBlank { json.optString("output_url") }
        .ifBlank { json.optJSONArray("outputs")?.optString(0).orEmpty() }
    if (url.isNotBlank()) {
        return NetworkHelpers.downloadBytes(SalviaHttpClientFactory.shared, url, providerId)
    }
    throw ProviderException(providerId, ProviderFailureKind.INVALID_RESPONSE, "No image URL or Base64 field found.")
}
