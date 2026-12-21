package com.salviapicalo.providers.gemini

import com.salviapicalo.core.model.*
import com.salviapicalo.core.network.NetworkHelpers
import com.salviapicalo.core.network.SalviaHttpClientFactory
import com.salviapicalo.providers.contract.SalviaProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject

class GeminiByokProvider : SalviaProvider {
    override val metadata = ProviderMetadata(
        id = "gemini_byok",
        displayName = "Gemini Image Studio (BYOK)",
        shortName = "Gemini BYOK",
        category = ProviderCategory.CLOUD_BASELINE,
        capabilities = setOf(GenerationMode.STYLE_PROMPT, GenerationMode.TRY_ON),
        authScheme = AuthScheme.X_GOOG_API_KEY,
        transport = TransportProtocol.BASE64_JSON_SYNC,
        defaultBaseUrl = "https://generativelanguage.googleapis.com",
        requiresApiKey = true,
        requiresCustomBaseUrl = false,
        requiresPublicImageUrl = false,
        qualityTierScore = 0.96,
        freeTierSummaryEn = "Use your own Google AI Studio API key (no card required)",
        freeTierSummaryFa = "با کلید شخصی Google AI Studio شما (BYOK رمزنگاری‌شده)",
        keyHelpUrl = "https://aistudio.google.com/apikey",
        keyHintEn = "Your personal Gemini API Key (AIza...)",
        keyHintFa = "کلید شخصی Gemini شما (AIza...)"
    )

    override suspend fun generate(
        request: UnifiedGenerationRequest,
        onProgress: (ProgressEvent) -> Unit
    ): UnifiedGenerationResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val apiKey = request.credentials.apiKey.trim()
        if (apiKey.isBlank()) {
            throw ProviderException(metadata.id, ProviderFailureKind.MISSING_API_KEY, "Gemini BYOK API key is missing.")
        }
        val baseUrl = NetworkHelpers.normalizeBaseUrl(request.credentials.baseUrl, metadata.defaultBaseUrl)
        val model = request.credentials.modelOrSpace.trim().ifBlank { "gemini-2.0-flash-exp-image-generation" }

        val parts = JSONArray().apply {
            val instruction = when (request.mode) {
                GenerationMode.TRY_ON -> buildString {
                    append("Edit the first photo of the person so they naturally wear the garment shown in the second photo. ")
                    append("Preserve the person's face, hair, body posture, lighting, and background faithfully. ")
                    if (request.prompt.isNotBlank()) append("Additional styling note: ${request.prompt}")
                }
                GenerationMode.STYLE_PROMPT -> buildString {
                    append("Apply this fashion/outfit styling edit to the person in the photo while preserving identity, pose, and natural lighting: ")
                    append(request.prompt.ifBlank { "Modern tailored sage-emerald wool blazer over clean white tee" })
                }
                else -> request.prompt
            }
            put(JSONObject().put("text", instruction))
            put(
                JSONObject().put(
                    "inlineData",
                    JSONObject()
                        .put("mimeType", request.personMedia.mimeType)
                        .put("data", request.personMedia.base64Raw)
                )
            )
            request.referenceMedia?.let { ref ->
                put(
                    JSONObject().put(
                        "inlineData",
                        JSONObject()
                            .put("mimeType", ref.mimeType)
                            .put("data", ref.base64Raw)
                    )
                )
            }
        }

        val payload = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", parts)))
            .put(
                "generationConfig",
                JSONObject().put("responseModalities", JSONArray().put("TEXT").put("IMAGE"))
            )

        onProgress(ProgressEvent(JobStage.RENDERING, metadata.id, metadata.shortName, "Generating with Gemini"))
        val (code, raw) = NetworkHelpers.executeJsonPost(
            SalviaHttpClientFactory.shared,
            "$baseUrl/v1beta/models/$model:generateContent",
            payload.toString(),
            mapOf("x-goog-api-key" to apiKey),
            metadata.id
        )
        if (code !in 200..299) {
            throw NetworkHelpers.mapHttpException(metadata.id, code, raw)
        }

        val json = JSONObject(raw)
        val candParts = json.optJSONArray("candidates")
            ?.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts")
            ?: throw ProviderException(metadata.id, ProviderFailureKind.MODERATION_BLOCKED, "No image candidate returned by Gemini.")

        var outBase64 = ""
        var outMime = "image/png"
        for (i in 0 until candParts.length()) {
            val inline = candParts.optJSONObject(i)?.optJSONObject("inlineData")
            if (inline != null && inline.optString("data").isNotBlank()) {
                outBase64 = inline.optString("data")
                outMime = inline.optString("mimeType", "image/png")
                break
            }
        }
        if (outBase64.isBlank()) {
            throw ProviderException(metadata.id, ProviderFailureKind.INVALID_RESPONSE, "Gemini returned text only without an image.")
        }

        onProgress(ProgressEvent(JobStage.FINALIZING, metadata.id, metadata.shortName, "Decoding image"))
        val bytes = NetworkHelpers.decodeBase64Image(outBase64, metadata.id)
        UnifiedGenerationResult(
            providerId = metadata.id,
            providerName = metadata.shortName,
            imageBytes = bytes,
            mimeType = outMime,
            latencyMs = System.currentTimeMillis() - start
        )
    }

    override suspend fun ping(credentials: ProviderCredentials): PingResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        if (credentials.apiKey.isBlank()) return@withContext PingResult(metadata.id, false, 0, "Missing API key")
        val baseUrl = NetworkHelpers.normalizeBaseUrl(credentials.baseUrl, metadata.defaultBaseUrl)
        runCatching {
            val req = Request.Builder()
                .url("$baseUrl/v1beta/models?pageSize=1")
                .header("x-goog-api-key", credentials.apiKey.trim())
                .get()
                .build()
            SalviaHttpClientFactory.shared.newCall(req).execute().use { resp ->
                PingResult(
                    metadata.id,
                    resp.isSuccessful,
                    System.currentTimeMillis() - start,
                    if (resp.isSuccessful) "Key verified" else "HTTP ${resp.code}",
                    resp.code
                )
            }
        }.getOrElse {
            PingResult(metadata.id, false, System.currentTimeMillis() - start, it.message ?: "Unreachable")
        }
    }
}
