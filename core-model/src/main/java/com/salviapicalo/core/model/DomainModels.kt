package com.salviapicalo.core.model

enum class GenerationMode(val storageKey: String) {
    TRY_ON("TRY_ON"),
    FACE_SWAP("FACE_SWAP"),
    STYLE_PROMPT("STYLE_PROMPT");

    companion object {
        fun fromKey(key: String?): GenerationMode =
            entries.firstOrNull { it.storageKey == key } ?: TRY_ON
    }
}

enum class ProviderCategory {
    CLOUD_BASELINE,
    CLOUD_EXTENDED,
    SELF_HOSTED
}

enum class AuthScheme {
    BEARER_TOKEN,
    X_API_KEY,
    X_RAPIDAPI_KEY,
    X_GOOG_API_KEY,
    OPTIONAL_BEARER,
    NONE_OR_CUSTOM
}

enum class TransportProtocol {
    TWO_STEP_UPLOAD_POLL,
    GRADIO_V5_SSE,
    PUBLIC_URL_JSON,
    MULTIPART_DIRECT,
    BASE64_JSON_SYNC,
    BASE64_JSON_POLL,
    CUSTOM_REST
}

sealed class RoutingMode {
    data object AutoSmart : RoutingMode()
    data class Locked(val providerId: String) : RoutingMode()

    val isLocked: Boolean get() = this is Locked
    val lockedProviderId: String? get() = (this as? Locked)?.providerId
}

enum class JobStage {
    IDLE,
    PRE_CHECKING,
    UPLOADING,
    QUEUED,
    RENDERING,
    FINALIZING,
    DONE,
    ERROR
}

enum class ImageQualityPreset(val maxEdgePx: Int, val jpegQuality: Int, val storageKey: String) {
    BALANCED_1024(1024, 90, "BALANCED_1024"),
    ULTRA_1536(1536, 92, "ULTRA_1536");

    companion object {
        fun fromKey(key: String?): ImageQualityPreset =
            entries.firstOrNull { it.storageKey == key } ?: BALANCED_1024
    }
}

enum class AppThemeMode(val storageKey: String) {
    DARK_STUDIO("DARK_STUDIO"),
    LIGHT("LIGHT"),
    SYSTEM("SYSTEM");

    companion object {
        fun fromKey(key: String?): AppThemeMode =
            entries.firstOrNull { it.storageKey == key } ?: DARK_STUDIO
    }
}

enum class AppLanguage(val tag: String, val isRtl: Boolean) {
    ENGLISH("en", false),
    PERSIAN("fa", true);

    companion object {
        fun fromTag(tag: String?): AppLanguage =
            entries.firstOrNull { it.tag == tag } ?: ENGLISH
    }
}

data class ProviderMetadata(
    val id: String,
    val displayName: String,
    val shortName: String,
    val category: ProviderCategory,
    val capabilities: Set<GenerationMode>,
    val authScheme: AuthScheme,
    val transport: TransportProtocol,
    val defaultBaseUrl: String,
    val requiresApiKey: Boolean,
    val requiresCustomBaseUrl: Boolean,
    val requiresPublicImageUrl: Boolean,
    val qualityTierScore: Double, // 0.0..1.0 used by AutoSmart Router
    val freeTierSummaryEn: String,
    val freeTierSummaryFa: String,
    val keyHelpUrl: String,
    val keyHintEn: String,
    val keyHintFa: String
)

data class ProviderCredentials(
    val apiKey: String = "",
    val baseUrl: String = "",
    val modelOrSpace: String = ""
)

data class MediaUrlBridgeConfig(
    val enabled: Boolean = false,
    val imgBbApiKey: String = ""
)

data class PreFlightReport(
    val passed: Boolean,
    val faceDetected: Boolean,
    val faceCount: Int,
    val widthPx: Int,
    val heightPx: Int,
    val brightnessScore: Float, // 0..1
    val sharpnessScore: Float,  // 0..1
    val warnings: List<PreFlightWarning> = emptyList()
)

enum class PreFlightWarning {
    LOW_RESOLUTION,
    TOO_DARK,
    TOO_BRIGHT,
    BLURRY_IMAGE,
    NO_FACE_DETECTED,
    MULTIPLE_FACES,
    EXTREME_ASPECT_RATIO
}

data class PreparedMedia(
    val bytes: ByteArray,
    val mimeType: String,
    val widthPx: Int,
    val heightPx: Int,
    val base64Raw: String,
    val fileName: String
) {
    val dataUri: String get() = "data:$mimeType;base64,$base64Raw"
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is PreparedMedia) return false
        return fileName == other.fileName && widthPx == other.widthPx && heightPx == other.heightPx && bytes.contentEquals(other.bytes)
    }
    override fun hashCode(): Int = fileName.hashCode() * 31 + bytes.contentHashCode()
}

data class UnifiedGenerationRequest(
    val mode: GenerationMode,
    val personMedia: PreparedMedia,
    val referenceMedia: PreparedMedia?,
    val prompt: String,
    val garmentCategory: String = "upper_body",
    val targetFaceIndex: Int = 0,
    val credentials: ProviderCredentials,
    val urlBridgeConfig: MediaUrlBridgeConfig
)

data class UnifiedGenerationResult(
    val providerId: String,
    val providerName: String,
    val imageBytes: ByteArray,
    val mimeType: String = "image/jpeg",
    val latencyMs: Long,
    val isSandboxMock: Boolean = false,
    val metadataNote: String = ""
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is UnifiedGenerationResult) return false
        return providerId == other.providerId && latencyMs == other.latencyMs && imageBytes.contentEquals(other.imageBytes)
    }
    override fun hashCode(): Int = providerId.hashCode() * 31 + imageBytes.contentHashCode()
}

enum class ProviderFailureKind {
    MISSING_API_KEY,
    MISSING_BASE_URL,
    MISSING_URL_BRIDGE,
    MODERATION_BLOCKED,
    RATE_LIMITED,
    QUOTA_EXHAUSTED,
    UNAUTHORIZED,
    NETWORK_TIMEOUT,
    NETWORK_ERROR,
    SERVER_ERROR,
    INVALID_RESPONSE,
    UNSUPPORTED_MODE
}

class ProviderException(
    val providerId: String,
    val kind: ProviderFailureKind,
    override val message: String,
    val httpCode: Int? = null,
    override val cause: Throwable? = null
) : Exception(message, cause) {
    val isRetryableForFailover: Boolean
        get() = kind == ProviderFailureKind.RATE_LIMITED ||
            kind == ProviderFailureKind.NETWORK_TIMEOUT ||
            kind == ProviderFailureKind.SERVER_ERROR ||
            kind == ProviderFailureKind.QUOTA_EXHAUSTED
}

data class PingResult(
    val providerId: String,
    val reachable: Boolean,
    val latencyMs: Long,
    val detail: String,
    val httpCode: Int? = null
)

data class ProviderHealthSnapshot(
    val providerId: String,
    val emaLatencyMs: Double,
    val successCount: Int,
    val failureCount: Int,
    val cooldownUntilMs: Long,
    val lastPingOk: Boolean?,
    val lastPingMs: Long?
)

data class GenerationRecordModel(
    val id: Long = 0,
    val mode: GenerationMode,
    val beforeImagePath: String,
    val afterImagePath: String,
    val providerId: String,
    val providerName: String,
    val latencyMs: Long,
    val prompt: String,
    val isAiGenerated: Boolean = true,
    val isSandboxMock: Boolean = false,
    val createdAtMs: Long = System.currentTimeMillis()
)

data class ProgressEvent(
    val stage: JobStage,
    val activeProviderId: String? = null,
    val activeProviderName: String? = null,
    val detailMessage: String = "",
    val progressFraction: Float? = null,
    val isFailoverAttempt: Boolean = false
)
