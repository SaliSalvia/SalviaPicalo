package com.salviapicalo.core.network

import android.util.Base64
import com.salviapicalo.core.model.MediaUrlBridgeConfig
import com.salviapicalo.core.model.PreparedMedia
import com.salviapicalo.core.model.ProviderException
import com.salviapicalo.core.model.ProviderFailureKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.ConnectionPool
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

object SalviaHttpClientFactory {
    private val safeHeadersInterceptor = Interceptor { chain ->
        val req = chain.request().newBuilder()
            .header("User-Agent", "SalviaPicalo-Android/1.0")
            .build()
        chain.proceed(req)
    }

    val shared: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .protocols(listOf(Protocol.HTTP_2, Protocol.HTTP_1_1))
            .connectionPool(ConnectionPool(10, 5, TimeUnit.MINUTES))
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .retryOnConnectionFailure(true)
            .addInterceptor(safeHeadersInterceptor)
            .build()
    }

    val sseClient: OkHttpClient by lazy {
        shared.newBuilder()
            .readTimeout(180, TimeUnit.SECONDS)
            .build()
    }
}

object NetworkHelpers {
    val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    fun requireValidHttpUrl(rawUrl: String, providerId: String): String {
        val trimmed = rawUrl.trim()
        val parsed = trimmed.toHttpUrlOrNull()
        if (parsed == null || (parsed.scheme != "http" && parsed.scheme != "https")) {
            throw ProviderException(
                providerId,
                ProviderFailureKind.MISSING_BASE_URL,
                "Invalid URL '$trimmed'. Must start with http:// or https://."
            )
        }
        return trimmed
    }

    suspend fun downloadBytes(client: OkHttpClient, url: String, providerId: String): ByteArray =
        withContext(Dispatchers.IO) {
            if (url.startsWith("data:image")) {
                val base64Part = url.substringAfter(",")
                return@withContext decodeBase64Image(base64Part, providerId)
            }
            val validUrl = requireValidHttpUrl(url, providerId)
            val request = Request.Builder().url(validUrl).get().build()
            try {
                client.newCall(request).execute().use { response ->
                    if (!response.isSuccessful) {
                        throw mapHttpException(providerId, response.code, "Image download failed (HTTP ${response.code})")
                    }
                    response.body?.bytes()
                        ?: throw ProviderException(providerId, ProviderFailureKind.INVALID_RESPONSE, "Empty image response body")
                }
            } catch (e: ProviderException) {
                throw e
            } catch (e: SocketTimeoutException) {
                throw ProviderException(providerId, ProviderFailureKind.NETWORK_TIMEOUT, "Image download timed out", cause = e)
            } catch (e: IOException) {
                throw ProviderException(providerId, ProviderFailureKind.NETWORK_ERROR, e.message ?: "Network error", cause = e)
            }
        }

    fun decodeBase64Image(raw: String, providerId: String): ByteArray {
        val clean = if (raw.contains(",")) raw.substringAfter(",") else raw
        val bytes = runCatching { Base64.decode(clean.trim(), Base64.DEFAULT) }
            .getOrElse {
                throw ProviderException(providerId, ProviderFailureKind.INVALID_RESPONSE, "Invalid Base64 image output", cause = it)
            }
        if (bytes.isEmpty()) {
            throw ProviderException(providerId, ProviderFailureKind.INVALID_RESPONSE, "Decoded image bytes are empty.")
        }
        return bytes
    }

    fun mapHttpException(providerId: String, code: Int, bodySnippet: String): ProviderException {
        val sanitized = bodySnippet.replace("\n", " ").replace("\r", " ").trim()
        val lower = sanitized.lowercase()
        val kind = when {
            code == 401 || code == 403 -> ProviderFailureKind.UNAUTHORIZED
            code == 429 -> ProviderFailureKind.RATE_LIMITED
            code == 402 || lower.contains("insufficient") || lower.contains("quota") || lower.contains("credit") ->
                ProviderFailureKind.QUOTA_EXHAUSTED
            lower.contains("moderation") || lower.contains("safety") || lower.contains("blocked") || lower.contains("policy") ->
                ProviderFailureKind.MODERATION_BLOCKED
            code in 500..599 -> ProviderFailureKind.SERVER_ERROR
            else -> ProviderFailureKind.INVALID_RESPONSE
        }
        val cleanMsg = sanitized.take(220).ifBlank { "HTTP $code error" }
        return ProviderException(providerId, kind, cleanMsg, httpCode = code)
    }

    suspend fun uploadToPublicBridge(
        client: OkHttpClient,
        media: PreparedMedia,
        bridge: MediaUrlBridgeConfig,
        providerId: String
    ): String = withContext(Dispatchers.IO) {
        if (!bridge.enabled || bridge.imgBbApiKey.isBlank()) {
            throw ProviderException(
                providerId,
                ProviderFailureKind.MISSING_URL_BRIDGE,
                "This provider requires public HTTPS image URLs. Enable the Temporary Media URL Bridge (ImgBB key) in API Vault."
            )
        }
        // Pass API key in POST form body rather than URL query string so it never leaks into logs/proxies
        val formBody = FormBody.Builder()
            .add("key", bridge.imgBbApiKey.trim())
            .add("expiration", "600")
            .add("image", media.base64Raw)
            .add("name", media.fileName)
            .build()
        val request = Request.Builder()
            .url("https://api.imgbb.com/1/upload")
            .post(formBody)
            .build()
        try {
            client.newCall(request).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw mapHttpException(providerId, resp.code, "Media URL Bridge upload failed: $raw")
                }
                val json = runCatching { JSONObject(raw) }.getOrNull()
                    ?: throw ProviderException(providerId, ProviderFailureKind.INVALID_RESPONSE, "Bridge returned invalid JSON.")
                val publicUrl = json.optJSONObject("data")?.optString("url").orEmpty()
                if (publicUrl.isBlank()) {
                    throw ProviderException(providerId, ProviderFailureKind.INVALID_RESPONSE, "Bridge returned no public URL.")
                }
                publicUrl
            }
        } catch (e: ProviderException) {
            throw e
        } catch (e: SocketTimeoutException) {
            throw ProviderException(providerId, ProviderFailureKind.NETWORK_TIMEOUT, "Media URL Bridge upload timed out.", cause = e)
        } catch (e: IOException) {
            throw ProviderException(providerId, ProviderFailureKind.NETWORK_ERROR, "Media URL Bridge error: ${e.message}", cause = e)
        }
    }

    suspend fun <T> pollWithBackoff(
        providerId: String,
        maxAttempts: Int = 36,
        initialDelayMs: Long = 1800L,
        maxDelayMs: Long = 5000L,
        block: suspend (attempt: Int) -> T?
    ): T {
        var currentDelay = initialDelayMs
        for (attempt in 1..maxAttempts) {
            val result = block(attempt)
            if (result != null) return result
            delay(currentDelay)
            currentDelay = (currentDelay * 1.15).toLong().coerceAtMost(maxDelayMs)
        }
        throw ProviderException(
            providerId,
            ProviderFailureKind.NETWORK_TIMEOUT,
            "Task polling timed out after $maxAttempts checks."
        )
    }

    fun normalizeBaseUrl(raw: String, fallback: String): String {
        val candidate = raw.trim().ifBlank { fallback.trim() }
        return candidate.trimEnd('/')
    }

    fun executeJsonPost(
        client: OkHttpClient,
        url: String,
        jsonBody: String,
        headers: Map<String, String>,
        providerId: String
    ): Pair<Int, String> {
        val validUrl = requireValidHttpUrl(url, providerId)
        val builder = Request.Builder()
            .url(validUrl)
            .post(jsonBody.toRequestBody(JSON_MEDIA))
        headers.forEach { (k, v) -> if (v.isNotBlank()) builder.header(k, v) }
        try {
            client.newCall(builder.build()).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                return response.code to bodyStr
            }
        } catch (e: SocketTimeoutException) {
            throw ProviderException(providerId, ProviderFailureKind.NETWORK_TIMEOUT, "Request timed out", cause = e)
        } catch (e: IOException) {
            throw ProviderException(providerId, ProviderFailureKind.NETWORK_ERROR, e.message ?: "Network error", cause = e)
        }
    }
}

sealed interface GradioSseEvent {
    data class Generating(val rawJson: String) : GradioSseEvent
    data class Complete(val dataArray: JSONArray) : GradioSseEvent
    data class Error(val message: String) : GradioSseEvent
    data object Heartbeat : GradioSseEvent
}

object GradioSseParser {
    fun readStream(
        response: Response,
        onEvent: (GradioSseEvent) -> Unit
    ) {
        val stream = response.body?.byteStream() ?: return
        readTextStream(BufferedReader(InputStreamReader(stream, Charsets.UTF_8)), onEvent)
    }

    /** Testable pure-stream parser for Gradio v4/v5 SSE protocol. */
    fun readTextStream(
        reader: BufferedReader,
        onEvent: (GradioSseEvent) -> Unit
    ) {
        reader.use { br ->
            var currentEvent = ""
            val dataBuffer = StringBuilder()
            while (true) {
                val line = br.readLine() ?: break
                when {
                    line.startsWith("event:") -> {
                        currentEvent = line.removePrefix("event:").trim()
                    }
                    line.startsWith("data:") -> {
                        if (dataBuffer.isNotEmpty()) dataBuffer.append('\n')
                        dataBuffer.append(line.removePrefix("data:").trim())
                    }
                    line.isBlank() -> {
                        if (currentEvent.isNotEmpty() || dataBuffer.isNotEmpty()) {
                            val shouldStop = dispatchEvent(currentEvent, dataBuffer.toString(), onEvent)
                            if (shouldStop) return
                            currentEvent = ""
                            dataBuffer.setLength(0)
                        }
                    }
                }
            }
            // Flush trailing event if stream closed without blank separator
            if (currentEvent.isNotEmpty() || dataBuffer.isNotEmpty()) {
                dispatchEvent(currentEvent, dataBuffer.toString(), onEvent)
            }
        }
    }

    private fun dispatchEvent(
        eventName: String,
        payload: String,
        onEvent: (GradioSseEvent) -> Unit
    ): Boolean = when (eventName) {
        "complete" -> {
            val arr = runCatching { JSONArray(payload) }.getOrNull()
            if (arr != null) onEvent(GradioSseEvent.Complete(arr))
            else onEvent(GradioSseEvent.Error("Malformed complete payload"))
            true
        }
        "generating" -> {
            onEvent(GradioSseEvent.Generating(payload))
            false
        }
        "error" -> {
            onEvent(GradioSseEvent.Error(payload.ifBlank { "Gradio execution error" }))
            true
        }
        "heartbeat" -> {
            onEvent(GradioSseEvent.Heartbeat)
            false
        }
        else -> false
    }
}
