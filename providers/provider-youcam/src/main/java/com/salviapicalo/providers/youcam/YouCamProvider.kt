package com.salviapicalo.providers.youcam

import com.salviapicalo.core.model.*
import com.salviapicalo.core.network.NetworkHelpers
import com.salviapicalo.core.network.SalviaHttpClientFactory
import com.salviapicalo.providers.contract.SalviaProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

class YouCamProvider : SalviaProvider {
    override val metadata = ProviderMetadata(
        id = "youcam",
        displayName = "YouCam API (Perfect Corp)",
        shortName = "YouCam",
        category = ProviderCategory.CLOUD_BASELINE,
        capabilities = setOf(GenerationMode.TRY_ON, GenerationMode.FACE_SWAP),
        authScheme = AuthScheme.BEARER_TOKEN,
        transport = TransportProtocol.TWO_STEP_UPLOAD_POLL,
        defaultBaseUrl = "https://yce-api-01.makeupar.com",
        requiresApiKey = true,
        requiresCustomBaseUrl = false,
        requiresPublicImageUrl = false,
        qualityTierScore = 0.94,
        freeTierSummaryEn = "500–1,000 free trial units via console",
        freeTierSummaryFa = "۵۰۰ تا ۱٬۰۰۰ واحد آزمایشی رایگان پس از ثبت‌نام",
        keyHelpUrl = "https://yce.makeupar.com",
        keyHintEn = "Bearer API Key from YouCam Console",
        keyHintFa = "کلید Bearer از پنل توسعه‌دهندگان YouCam"
    )

    override suspend fun generate(
        request: UnifiedGenerationRequest,
        onProgress: (ProgressEvent) -> Unit
    ): UnifiedGenerationResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        val apiKey = request.credentials.apiKey.trim()
        if (apiKey.isBlank()) {
            throw ProviderException(metadata.id, ProviderFailureKind.MISSING_API_KEY, "YouCam API key is missing.")
        }
        val baseUrl = NetworkHelpers.normalizeBaseUrl(request.credentials.baseUrl, metadata.defaultBaseUrl)
        val headers = mapOf("Authorization" to "Bearer $apiKey")
        val client = SalviaHttpClientFactory.shared

        onProgress(ProgressEvent(JobStage.UPLOADING, metadata.id, metadata.shortName, "Uploading source media"))
        val srcFileId = uploadFile(client, baseUrl, headers, request.personMedia)
        val refMedia = request.referenceMedia
            ?: throw ProviderException(metadata.id, ProviderFailureKind.INVALID_RESPONSE, "Reference photo is required.")
        val refFileId = uploadFile(client, baseUrl, headers, refMedia)

        onProgress(ProgressEvent(JobStage.QUEUED, metadata.id, metadata.shortName, "Creating task"))
        val taskPath = when (request.mode) {
            GenerationMode.TRY_ON -> "/s2s/v2.0/task/cloth"
            GenerationMode.FACE_SWAP -> "/s2s/v2.0/task/face-swap"
            else -> throw ProviderException(metadata.id, ProviderFailureKind.UNSUPPORTED_MODE, "Mode not supported by YouCam.")
        }
        val payload = when (request.mode) {
            GenerationMode.TRY_ON -> JSONObject().apply {
                put("src_file_id", srcFileId)
                put("ref_file_id", refFileId)
                put("garment_category", request.garmentCategory)
            }
            GenerationMode.FACE_SWAP -> JSONObject().apply {
                put("src_file_id", srcFileId)
                put("ref_file_ids", JSONArray().put(refFileId))
                put("face_mapping", JSONArray().put(JSONObject().put("index", request.targetFaceIndex).put("position", 0)))
            }
            else -> JSONObject()
        }

        val (createCode, createBody) = NetworkHelpers.executeJsonPost(
            client, "$baseUrl$taskPath", payload.toString(), headers, metadata.id
        )
        if (createCode !in 200..299) {
            throw NetworkHelpers.mapHttpException(metadata.id, createCode, createBody)
        }
        val taskId = JSONObject(createBody).optJSONObject("data")?.optString("task_id").orEmpty()
        if (taskId.isBlank()) {
            throw ProviderException(metadata.id, ProviderFailureKind.INVALID_RESPONSE, "YouCam returned no task_id.")
        }

        onProgress(ProgressEvent(JobStage.RENDERING, metadata.id, metadata.shortName, "Rendering"))
        val resultUrl = NetworkHelpers.pollWithBackoff(metadata.id) {
            val pollReq = Request.Builder()
                .url("$baseUrl$taskPath/$taskId")
                .header("Authorization", "Bearer $apiKey")
                .get()
                .build()
            client.newCall(pollReq).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) throw NetworkHelpers.mapHttpException(metadata.id, resp.code, raw)
                val data = JSONObject(raw).optJSONObject("data")
                when (data?.optString("task_status")?.lowercase()) {
                    "success" -> {
                        val results = data.optJSONObject("results")
                        results?.optString("url")?.takeIf { it.isNotBlank() }
                            ?: results?.optJSONArray("output")?.optString(0)?.takeIf { it.isNotBlank() }
                            ?: throw ProviderException(metadata.id, ProviderFailureKind.INVALID_RESPONSE, "Missing output URL.")
                    }
                    "error", "failed" -> {
                        throw ProviderException(
                            metadata.id,
                            ProviderFailureKind.INVALID_RESPONSE,
                            data.optString("error", "YouCam task failed.")
                        )
                    }
                    else -> null
                }
            }
        }

        onProgress(ProgressEvent(JobStage.FINALIZING, metadata.id, metadata.shortName, "Downloading result"))
        val bytes = NetworkHelpers.downloadBytes(client, resultUrl, metadata.id)
        UnifiedGenerationResult(
            providerId = metadata.id,
            providerName = metadata.shortName,
            imageBytes = bytes,
            latencyMs = System.currentTimeMillis() - start
        )
    }

    private fun uploadFile(
        client: okhttp3.OkHttpClient,
        baseUrl: String,
        headers: Map<String, String>,
        media: PreparedMedia
    ): String {
        val body = JSONObject().put(
            "files",
            JSONArray().put(
                JSONObject()
                    .put("content_type", media.mimeType)
                    .put("file_name", media.fileName)
                    .put("file_size", media.bytes.size)
            )
        )
        val (code, raw) = NetworkHelpers.executeJsonPost(
            client, "$baseUrl/s2s/v2.0/file", body.toString(), headers, metadata.id
        )
        if (code !in 200..299) throw NetworkHelpers.mapHttpException(metadata.id, code, raw)
        val first = JSONObject(raw).optJSONObject("data")?.optJSONArray("files")?.optJSONObject(0)
            ?: throw ProviderException(metadata.id, ProviderFailureKind.INVALID_RESPONSE, "Invalid file upload ticket.")
        val fileId = first.optString("file_id")
        val putUrl = first.optJSONArray("requests")?.optJSONObject(0)?.optString("url")
            ?: first.optJSONObject("requests")?.optString("url").orEmpty()
        if (fileId.isBlank() || putUrl.isBlank()) {
            throw ProviderException(metadata.id, ProviderFailureKind.INVALID_RESPONSE, "Incomplete presigned upload URL.")
        }
        val putReq = Request.Builder()
            .url(putUrl)
            .put(media.bytes.toRequestBody(media.mimeType.toMediaType()))
            .build()
        client.newCall(putReq).execute().use { resp ->
            if (!resp.isSuccessful) throw NetworkHelpers.mapHttpException(metadata.id, resp.code, "Presigned PUT failed.")
        }
        return fileId
    }

    override suspend fun ping(credentials: ProviderCredentials): PingResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        if (credentials.apiKey.isBlank()) {
            return@withContext PingResult(metadata.id, false, 0, "Missing API key")
        }
        val baseUrl = NetworkHelpers.normalizeBaseUrl(credentials.baseUrl, metadata.defaultBaseUrl)
        runCatching {
            val req = Request.Builder()
                .url("$baseUrl/s2s/v2.0/file")
                .header("Authorization", "Bearer ${credentials.apiKey.trim()}")
                .get()
                .build()
            SalviaHttpClientFactory.shared.newCall(req).execute().use { resp ->
                val ms = System.currentTimeMillis() - start
                val reachable = resp.code != 401 && resp.code != 403
                PingResult(metadata.id, reachable, ms, "HTTP ${resp.code}", resp.code)
            }
        }.getOrElse {
            PingResult(metadata.id, false, System.currentTimeMillis() - start, it.message ?: "Unreachable")
        }
    }
}
