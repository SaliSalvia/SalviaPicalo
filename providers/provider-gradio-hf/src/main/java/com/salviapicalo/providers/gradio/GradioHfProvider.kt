package com.salviapicalo.providers.gradio

import com.salviapicalo.core.model.*
import com.salviapicalo.core.network.GradioSseEvent
import com.salviapicalo.core.network.GradioSseParser
import com.salviapicalo.core.network.NetworkHelpers
import com.salviapicalo.core.network.SalviaHttpClientFactory
import com.salviapicalo.providers.contract.SalviaProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class GradioHfProvider : SalviaProvider {
    override val metadata = ProviderMetadata(
        id = "gradio_hf",
        displayName = "HF Spaces (IDM-VTON / CatVTON)",
        shortName = "HF Gradio",
        category = ProviderCategory.CLOUD_BASELINE,
        capabilities = setOf(GenerationMode.TRY_ON),
        authScheme = AuthScheme.OPTIONAL_BEARER,
        transport = TransportProtocol.GRADIO_V5_SSE,
        defaultBaseUrl = "https://yisol-idm-vton.hf.space",
        requiresApiKey = false,
        requiresCustomBaseUrl = false,
        requiresPublicImageUrl = false,
        qualityTierScore = 0.89,
        freeTierSummaryEn = "Free ZeroGPU daily quota (optional hf_ token boosts queue)",
        freeTierSummaryFa = "رایگان با سهمیه روزانه ZeroGPU (توکن hf_ اختیاری)",
        keyHelpUrl = "https://huggingface.co/settings/tokens",
        keyHintEn = "Optional Hugging Face token (hf_...)",
        keyHintFa = "توکن اختیاری Hugging Face (hf_...)"
    )

    override suspend fun generate(
        request: UnifiedGenerationRequest,
        onProgress: (ProgressEvent) -> Unit
    ): UnifiedGenerationResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val baseUrl = NetworkHelpers.normalizeBaseUrl(request.credentials.baseUrl, metadata.defaultBaseUrl)
        val token = request.credentials.apiKey.trim()
        val client = SalviaHttpClientFactory.sseClient
        val authHeaders = if (token.isNotBlank()) {
            mapOf("Authorization" to "Bearer $token", "X-HF-Authorization" to "Bearer $token")
        } else emptyMap()

        val garmentMedia = request.referenceMedia
            ?: throw ProviderException(metadata.id, ProviderFailureKind.INVALID_RESPONSE, "Garment image is required.")

        onProgress(ProgressEvent(JobStage.UPLOADING, metadata.id, metadata.shortName, "Uploading to Space"))
        val personPath = uploadGradioFile(client, baseUrl, authHeaders, request.personMedia)
        val garmentPath = uploadGradioFile(client, baseUrl, authHeaders, garmentMedia)

        val apiName = request.credentials.modelOrSpace.trim().ifBlank { "tryon" }
        val payload = JSONObject().put(
            "data",
            JSONArray().apply {
                put(JSONObject().put("background", fileDataObj(personPath)).put("layers", JSONArray()).put("composite", JSONObject.NULL))
                put(fileDataObj(garmentPath))
                put(request.prompt.ifBlank { "natural realistic garment fit" })
                put(true)  // auto_mask
                put(true)  // auto_crop
                put(28)    // denoise_steps
                put(42)    // seed
            }
        )

        onProgress(ProgressEvent(JobStage.QUEUED, metadata.id, metadata.shortName, "Joining Gradio SSE queue"))
        val (callCode, callRaw) = NetworkHelpers.executeJsonPost(
            client, "$baseUrl/gradio_api/call/$apiName", payload.toString(), authHeaders, metadata.id
        )
        if (callCode !in 200..299) {
            throw NetworkHelpers.mapHttpException(metadata.id, callCode, callRaw)
        }
        val eventId = JSONObject(callRaw).optString("event_id")
        if (eventId.isBlank()) {
            throw ProviderException(metadata.id, ProviderFailureKind.INVALID_RESPONSE, "No Gradio event_id returned.")
        }

        val sseReqBuilder = Request.Builder()
            .url("$baseUrl/gradio_api/call/$apiName/$eventId")
            .header("Accept", "text/event-stream")
            .get()
        authHeaders.forEach { (k, v) -> sseReqBuilder.header(k, v) }

        var outputUrl = ""
        var sseError: String? = null
        client.newCall(sseReqBuilder.build()).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw NetworkHelpers.mapHttpException(metadata.id, resp.code, "Gradio SSE stream failed.")
            }
            GradioSseParser.readStream(resp) { ev ->
                when (ev) {
                    is GradioSseEvent.Generating -> onProgress(
                        ProgressEvent(JobStage.RENDERING, metadata.id, metadata.shortName, "Diffusion rendering")
                    )
                    is GradioSseEvent.Complete -> {
                        val first = ev.dataArray.opt(0)
                        outputUrl = when (first) {
                            is JSONObject -> {
                                val u = first.optString("url")
                                when {
                                    u.startsWith("http") -> u
                                    u.startsWith("/") -> "$baseUrl$u"
                                    else -> {
                                        val p = first.optString("path")
                                        if (p.isNotBlank()) "$baseUrl/gradio_api/file=$p" else ""
                                    }
                                }
                            }
                            is String -> when {
                                first.startsWith("http") || first.startsWith("data:image") -> first
                                first.startsWith("/") -> "$baseUrl$first"
                                else -> ""
                            }
                            else -> ""
                        }
                    }
                    is GradioSseEvent.Error -> sseError = ev.message
                    GradioSseEvent.Heartbeat -> Unit
                }
            }
        }
        val err = sseError
        if (err != null) {
            throw ProviderException(metadata.id, ProviderFailureKind.SERVER_ERROR, err)
        }
        if (outputUrl.isBlank()) {
            throw ProviderException(metadata.id, ProviderFailureKind.INVALID_RESPONSE, "Gradio returned empty image output.")
        }

        onProgress(ProgressEvent(JobStage.FINALIZING, metadata.id, metadata.shortName, "Downloading output"))
        val bytes = NetworkHelpers.downloadBytes(client, outputUrl, metadata.id)
        UnifiedGenerationResult(
            providerId = metadata.id,
            providerName = metadata.shortName,
            imageBytes = bytes,
            latencyMs = System.currentTimeMillis() - start
        )
    }

    private fun uploadGradioFile(
        client: okhttp3.OkHttpClient,
        baseUrl: String,
        headers: Map<String, String>,
        media: PreparedMedia
    ): String {
        val validUrl = NetworkHelpers.requireValidHttpUrl("$baseUrl/gradio_api/upload", metadata.id)
        val body = MultipartBody.Builder()
            .setType(MultipartBody.FORM)
            .addFormDataPart(
                "files",
                media.fileName,
                media.bytes.toRequestBody(media.mimeType.toMediaType())
            )
            .build()
        val reqBuilder = Request.Builder().url(validUrl).post(body)
        headers.forEach { (k, v) -> reqBuilder.header(k, v) }
        return try {
            client.newCall(reqBuilder.build()).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw NetworkHelpers.mapHttpException(metadata.id, resp.code, raw)
                val arr = runCatching { JSONArray(raw) }.getOrNull()
                    ?: throw ProviderException(metadata.id, ProviderFailureKind.INVALID_RESPONSE, "Invalid upload JSON.")
                val first = arr.opt(0)
                when (first) {
                    is JSONObject -> first.optString("path")
                    is String -> first
                    else -> ""
                }.ifBlank {
                    throw ProviderException(metadata.id, ProviderFailureKind.INVALID_RESPONSE, "Upload returned no path.")
                }
            }
        } catch (e: ProviderException) {
            throw e
        } catch (e: java.io.IOException) {
            throw ProviderException(metadata.id, ProviderFailureKind.NETWORK_ERROR, e.message ?: "Upload failed", cause = e)
        }
    }

    private fun fileDataObj(path: String): JSONObject =
        JSONObject()
            .put("path", path)
            .put("meta", JSONObject().put("_type", "gradio.FileData"))

    override suspend fun ping(credentials: ProviderCredentials): PingResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val baseUrl = NetworkHelpers.normalizeBaseUrl(credentials.baseUrl, metadata.defaultBaseUrl)
        runCatching {
            val req = Request.Builder().url("$baseUrl/config").get().build()
            SalviaHttpClientFactory.shared.newCall(req).execute().use { resp ->
                PingResult(
                    metadata.id,
                    resp.isSuccessful,
                    System.currentTimeMillis() - start,
                    if (resp.isSuccessful) "Space online" else "HTTP ${resp.code}",
                    resp.code
                )
            }
        }.getOrElse {
            PingResult(metadata.id, false, System.currentTimeMillis() - start, it.message ?: "Unreachable")
        }
    }
}
