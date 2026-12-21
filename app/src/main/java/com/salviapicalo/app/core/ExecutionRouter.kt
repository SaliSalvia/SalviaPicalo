package com.salviapicalo.app.core

import com.salviapicalo.core.database.ProviderTelemetryRepository
import com.salviapicalo.core.model.*
import com.salviapicalo.core.security.EncryptedVaultRepository
import com.salviapicalo.providers.contract.ProviderRegistry
import com.salviapicalo.providers.contract.SalviaProvider
import kotlin.math.min

sealed interface RouterExecutionResult {
    data class Success(val result: UnifiedGenerationResult) : RouterExecutionResult
    data class Failure(
        val isLockedMode: Boolean,
        val providerId: String,
        val providerName: String,
        val kind: ProviderFailureKind,
        val message: String,
        val attemptedProviders: List<String>
    ) : RouterExecutionResult
}

class ExecutionRouter(
    private val registry: ProviderRegistry,
    private val vault: EncryptedVaultRepository,
    private val telemetry: ProviderTelemetryRepository
) {
    suspend fun isProviderConfigured(provider: SalviaProvider): Boolean {
        val m = provider.metadata
        val creds = vault.getCredentials(m.id)
        val bridge = vault.getUrlBridgeConfig()
        val hasKey = !m.requiresApiKey || creds.apiKey.isNotBlank()
        val hasUrl = !m.requiresCustomBaseUrl || creds.baseUrl.isNotBlank()
        val hasBridge = !m.requiresPublicImageUrl || (bridge.enabled && bridge.imgBbApiKey.isNotBlank())
        return hasKey && hasUrl && hasBridge
    }

    fun readinessBadge(provider: SalviaProvider): ReadinessState {
        val m = provider.metadata
        val creds = vault.getCredentials(m.id)
        val bridge = vault.getUrlBridgeConfig()
        if (m.requiresCustomBaseUrl && creds.baseUrl.isBlank()) return ReadinessState.NEEDS_URL
        if (m.requiresApiKey && creds.apiKey.isBlank()) return ReadinessState.NEEDS_KEY
        if (m.requiresPublicImageUrl && (!bridge.enabled || bridge.imgBbApiKey.isBlank())) return ReadinessState.NEEDS_BRIDGE
        return ReadinessState.READY
    }

    suspend fun execute(
        mode: GenerationMode,
        routingMode: RoutingMode,
        personMedia: PreparedMedia,
        referenceMedia: PreparedMedia?,
        prompt: String,
        garmentCategory: String,
        onProgress: (ProgressEvent) -> Unit
    ): RouterExecutionResult {
        val bridge = vault.getUrlBridgeConfig()

        return when (routingMode) {
            is RoutingMode.Locked -> executeLocked(
                providerId = routingMode.providerId,
                mode = mode,
                personMedia = personMedia,
                referenceMedia = referenceMedia,
                prompt = prompt,
                garmentCategory = garmentCategory,
                bridge = bridge,
                onProgress = onProgress
            )
            RoutingMode.AutoSmart -> executeAutoSmart(
                mode = mode,
                personMedia = personMedia,
                referenceMedia = referenceMedia,
                prompt = prompt,
                garmentCategory = garmentCategory,
                bridge = bridge,
                onProgress = onProgress
            )
        }
    }

    private suspend fun executeLocked(
        providerId: String,
        mode: GenerationMode,
        personMedia: PreparedMedia,
        referenceMedia: PreparedMedia?,
        prompt: String,
        garmentCategory: String,
        bridge: MediaUrlBridgeConfig,
        onProgress: (ProgressEvent) -> Unit
    ): RouterExecutionResult {
        val provider = registry.get(providerId)
            ?: return RouterExecutionResult.Failure(
                isLockedMode = true,
                providerId = providerId,
                providerName = providerId,
                kind = ProviderFailureKind.UNSUPPORTED_MODE,
                message = "Locked provider not found in registry.",
                attemptedProviders = listOf(providerId)
            )
        val m = provider.metadata
        if (mode !in m.capabilities) {
            return RouterExecutionResult.Failure(
                isLockedMode = true,
                providerId = m.id,
                providerName = m.displayName,
                kind = ProviderFailureKind.UNSUPPORTED_MODE,
                message = "${m.shortName} does not support ${mode.name.replace('_', ' ')}. Switch engine or mode.",
                attemptedProviders = listOf(m.id)
            )
        }
        val creds = vault.getCredentials(m.id)
        if (m.requiresCustomBaseUrl && creds.baseUrl.isBlank()) {
            return RouterExecutionResult.Failure(
                isLockedMode = true,
                providerId = m.id,
                providerName = m.displayName,
                kind = ProviderFailureKind.MISSING_BASE_URL,
                message = "Locked on ${m.shortName} — server Base URL is not configured yet.",
                attemptedProviders = listOf(m.id)
            )
        }
        if (m.requiresApiKey && creds.apiKey.isBlank()) {
            return RouterExecutionResult.Failure(
                isLockedMode = true,
                providerId = m.id,
                providerName = m.displayName,
                kind = ProviderFailureKind.MISSING_API_KEY,
                message = "Locked on ${m.shortName} — API key missing in API Vault.",
                attemptedProviders = listOf(m.id)
            )
        }
        if (m.requiresPublicImageUrl && (!bridge.enabled || bridge.imgBbApiKey.isBlank())) {
            return RouterExecutionResult.Failure(
                isLockedMode = true,
                providerId = m.id,
                providerName = m.displayName,
                kind = ProviderFailureKind.MISSING_URL_BRIDGE,
                message = "Locked on ${m.shortName} — enable the Temporary Media URL Bridge (ImgBB key) in API Vault.",
                attemptedProviders = listOf(m.id)
            )
        }

        // Strict Lock Mode: NEVER failover to any other provider
        val req = UnifiedGenerationRequest(
            mode = mode,
            personMedia = personMedia,
            referenceMedia = referenceMedia,
            prompt = prompt,
            garmentCategory = garmentCategory,
            credentials = creds,
            urlBridgeConfig = bridge
        )
        return try {
            val result = provider.generate(req, onProgress)
            telemetry.recordSuccess(m.id, result.latencyMs)
            RouterExecutionResult.Success(result)
        } catch (e: ProviderException) {
            telemetry.recordFailure(m.id, if (e.kind == ProviderFailureKind.RATE_LIMITED) 120_000L else 60_000L)
            RouterExecutionResult.Failure(
                isLockedMode = true,
                providerId = m.id,
                providerName = m.displayName,
                kind = e.kind,
                message = e.message,
                attemptedProviders = listOf(m.id)
            )
        } catch (e: Exception) {
            telemetry.recordFailure(m.id)
            RouterExecutionResult.Failure(
                isLockedMode = true,
                providerId = m.id,
                providerName = m.displayName,
                kind = ProviderFailureKind.NETWORK_ERROR,
                message = e.message ?: "Unexpected error from ${m.shortName}.",
                attemptedProviders = listOf(m.id)
            )
        }
    }

    private suspend fun executeAutoSmart(
        mode: GenerationMode,
        personMedia: PreparedMedia,
        referenceMedia: PreparedMedia?,
        prompt: String,
        garmentCategory: String,
        bridge: MediaUrlBridgeConfig,
        onProgress: (ProgressEvent) -> Unit
    ): RouterExecutionResult {
        val now = System.currentTimeMillis()
        val capable = registry.byCapability(mode)
        val eligible = capable.filter { isProviderConfigured(it) }

        if (eligible.isEmpty()) {
            val firstSuggested = capable.firstOrNull()
            return RouterExecutionResult.Failure(
                isLockedMode = false,
                providerId = firstSuggested?.metadata?.id.orEmpty(),
                providerName = firstSuggested?.metadata?.displayName ?: "No Provider",
                kind = ProviderFailureKind.MISSING_API_KEY,
                message = "No engine is configured for this mode yet. Add an API key in API Vault or enable HF Gradio (free tier).",
                attemptedProviders = emptyList()
            )
        }

        // Rank by Quality Tier + EMA Latency score + non-cooldown bonus
        val scored = eligible.map { provider ->
            val snap = telemetry.getSnapshot(provider.metadata.id)
            val onCooldown = (snap?.cooldownUntilMs ?: 0L) > now
            val emaMs = snap?.emaLatencyMs?.takeIf { it > 0.0 } ?: 7500.0
            val speedScore = (1.0 - min(emaMs, 25_000.0) / 25_000.0).coerceIn(0.0, 1.0)
            val cooldownPenalty = if (onCooldown) -0.6 else 0.0
            val reliabilityBonus = if ((snap?.successCount ?: 0) > (snap?.failureCount ?: 0)) 0.08 else 0.0
            val totalScore = (provider.metadata.qualityTierScore * 0.6) + (speedScore * 0.4) + reliabilityBonus + cooldownPenalty
            provider to totalScore
        }.sortedByDescending { it.second }.map { it.first }

        val attempted = mutableListOf<String>()
        var lastException: ProviderException? = null

        for ((index, provider) in scored.withIndex()) {
            val m = provider.metadata
            attempted.add(m.id)
            if (index > 0) {
                onProgress(
                    ProgressEvent(
                        stage = JobStage.QUEUED,
                        activeProviderId = m.id,
                        activeProviderName = m.shortName,
                        detailMessage = m.shortName,
                        isFailoverAttempt = true
                    )
                )
            }
            val req = UnifiedGenerationRequest(
                mode = mode,
                personMedia = personMedia,
                referenceMedia = referenceMedia,
                prompt = prompt,
                garmentCategory = garmentCategory,
                credentials = vault.getCredentials(m.id),
                urlBridgeConfig = bridge
            )
            try {
                val res = provider.generate(req, onProgress)
                telemetry.recordSuccess(m.id, res.latencyMs)
                return RouterExecutionResult.Success(res)
            } catch (e: ProviderException) {
                lastException = e
                telemetry.recordFailure(m.id)
                // Only silently failover on retryable/rate-limit/transient issues or unauthorized/quota
                if (e.kind == ProviderFailureKind.MODERATION_BLOCKED) {
                    return RouterExecutionResult.Failure(
                        isLockedMode = false,
                        providerId = m.id,
                        providerName = m.displayName,
                        kind = e.kind,
                        message = e.message,
                        attemptedProviders = attempted
                    )
                }
            } catch (e: Exception) {
                lastException = ProviderException(m.id, ProviderFailureKind.NETWORK_ERROR, e.message ?: "Error", cause = e)
                telemetry.recordFailure(m.id)
            }
        }

        val failedId = lastException?.providerId ?: scored.last().metadata.id
        val failedName = registry.get(failedId)?.metadata?.displayName ?: failedId
        return RouterExecutionResult.Failure(
            isLockedMode = false,
            providerId = failedId,
            providerName = failedName,
            kind = lastException?.kind ?: ProviderFailureKind.NETWORK_ERROR,
            message = lastException?.message ?: "All eligible engines failed.",
            attemptedProviders = attempted
        )
    }
}

enum class ReadinessState {
    READY,
    NEEDS_KEY,
    NEEDS_URL,
    NEEDS_BRIDGE
}
