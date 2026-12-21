package com.salviapicalo.providers.rapidapi

import com.salviapicalo.core.model.*
import com.salviapicalo.core.network.NetworkHelpers
import com.salviapicalo.core.network.SalviaHttpClientFactory
import com.salviapicalo.providers.contract.SalviaProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

class RapidApiTryOnProvider : SalviaProvider {
    override val metadata = ProviderMetadata(
        id = "rapidapi_vton",
        displayName = "RapidAPI Texel.Moda VTON-D",
        shortName = "Texel VTON",
        category = ProviderCategory.CLOUD_BASELINE,
        capabilities = setOf(GenerationMode.TRY_ON),
        authScheme = AuthScheme.X_RAPIDAPI_KEY,
        transport = TransportProtocol.MULTIPART_DIRECT,
        defaultBaseUrl = "https://try-on-diffusion.p.rapidapi.com",
        requiresApiKey = true,
        requiresCustomBaseUrl = false,
        requiresPublicImageUrl = false,
        qualityTierScore = 0.88,
        freeTierSummaryEn = "100 free requests/month on BASIC plan",
        freeTierSummaryFa = "۱۰۰ درخواست رایگان در ماه روی پلن BASIC",
        keyHelpUrl = "https://rapidapi.com/texelmoda-texelmoda-apis/api/try-on-diffusion",
        keyHintEn = "X-RapidAPI-Key from RapidAPI Hub",
        keyHintFa = "کلید X-RapidAPI-Key از RapidAPI"
    )

    override suspend fun generate(
        request: UnifiedGenerationRequest,
        onProgress: (ProgressEvent) -> Unit
    ): UnifiedGenerationResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val apiKey = request.credentials.apiKey.trim()
        if (apiKey.isBlank()) {
            throw ProviderException(metadata.id, ProviderFailureKind.MISSING_API_KEY, "RapidAPI key is missing.")
        }
        val garmentMedia = request.referenceMedia
            ?: throw ProviderException(metadata.id, ProviderFailureKind.INVALID_RESPONSE, "Garment image is required.")
        val baseUrl = NetworkHelpers.normalizeBaseUrl(request.credentials.baseUrl, metadata.defaultBaseUrl)

        onProgress(ProgressEvent(JobStage.UPLOADING, metadata.id, metadata.shortName, "Uploading multipart images"))
        val multipart = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "avatar_image",
                request.personMedia.fileName,
                request.personMedia.bytes.toRequestBody(request.personMedia.mimeType.toMediaType())
            )
            .addFormDataPart(
                "clothing_image",
                garmentMedia.fileName,
                garmentMedia.bytes.toRequestBody(garmentMedia.mimeType.toMediaType())
            )
            .build()

        val httpReq = Request.Builder()
            .url("$baseUrl/try-on-file")
            .header("x-rapidapi-key", apiKey)
            .header("x-rapidapi-host", "try-on-diffusion.p.rapidapi.com")
            .post(multipart)
            .build()

        onProgress(ProgressEvent(JobStage.RENDERING, metadata.id, metadata.shortName, "Running VTON-D diffusion"))
        SalviaHttpClientFactory.shared.newCall(httpReq).execute().use { resp ->
            if (!resp.isSuccessful) {
                val errBody = resp.body?.string().orEmpty()
                throw NetworkHelpers.mapHttpException(metadata.id, resp.code, errBody)
            }
            val bytes = resp.body?.bytes()
                ?: throw ProviderException(metadata.id, ProviderFailureKind.INVALID_RESPONSE, "Empty image response.")
            UnifiedGenerationResult(
                providerId = metadata.id,
                providerName = metadata.shortName,
                imageBytes = bytes,
                mimeType = resp.header("Content-Type") ?: "image/jpeg",
                latencyMs = System.currentTimeMillis() - start
            )
        }
    }

    override suspend fun ping(credentials: ProviderCredentials): PingResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        if (credentials.apiKey.isBlank()) return@withContext PingResult(metadata.id, false, 0, "Missing API key")
        val baseUrl = NetworkHelpers.normalizeBaseUrl(credentials.baseUrl, metadata.defaultBaseUrl)
        runCatching {
            val req = Request.Builder()
                .url("$baseUrl/")
                .header("x-rapidapi-key", credentials.apiKey.trim())
                .header("x-rapidapi-host", "try-on-diffusion.p.rapidapi.com")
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
