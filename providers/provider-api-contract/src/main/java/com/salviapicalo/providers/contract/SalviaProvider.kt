package com.salviapicalo.providers.contract

import com.salviapicalo.core.model.PingResult
import com.salviapicalo.core.model.ProgressEvent
import com.salviapicalo.core.model.ProviderCredentials
import com.salviapicalo.core.model.ProviderMetadata
import com.salviapicalo.core.model.UnifiedGenerationRequest
import com.salviapicalo.core.model.UnifiedGenerationResult

interface SalviaProvider {
    val metadata: ProviderMetadata

    suspend fun generate(
        request: UnifiedGenerationRequest,
        onProgress: (ProgressEvent) -> Unit
    ): UnifiedGenerationResult

    suspend fun ping(credentials: ProviderCredentials): PingResult
}

class ProviderRegistry(
    providers: List<SalviaProvider>
) {
    private val map: LinkedHashMap<String, SalviaProvider> = LinkedHashMap()

    init {
        providers.forEach { map[it.metadata.id] = it }
    }

    fun all(): List<SalviaProvider> = map.values.toList()

    fun get(id: String): SalviaProvider? = map[id]

    fun byCapability(mode: com.salviapicalo.core.model.GenerationMode): List<SalviaProvider> =
        map.values.filter { mode in it.metadata.capabilities }
}
