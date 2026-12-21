package com.salviapicalo.app.core

import android.content.Context
import com.salviapicalo.core.database.ProviderTelemetryRepository
import com.salviapicalo.core.database.SalviaDatabase
import com.salviapicalo.core.database.SalviaHistoryRepository
import com.salviapicalo.core.media.MediaPipeline
import com.salviapicalo.core.security.AppSettingsRepository
import com.salviapicalo.core.security.EncryptedVaultRepository
import com.salviapicalo.providers.cloudext.CivitaiOrchestrationProvider
import com.salviapicalo.providers.cloudext.PixaryAiProvider
import com.salviapicalo.providers.cloudext.WiroAiProvider
import com.salviapicalo.providers.contract.ProviderRegistry
import com.salviapicalo.providers.gemini.GeminiByokProvider
import com.salviapicalo.providers.gradio.GradioHfProvider
import com.salviapicalo.providers.lightx.LightXProvider
import com.salviapicalo.providers.muapi.MuapiProvider
import com.salviapicalo.providers.rapidapi.RapidApiTryOnProvider
import com.salviapicalo.providers.selfhosted.NvzhuangProvider
import com.salviapicalo.providers.selfhosted.OpenGenerativeAiProvider
import com.salviapicalo.providers.selfhosted.OpenHiggsfieldProvider
import com.salviapicalo.providers.selfhosted.ReActorWebUiProvider
import com.salviapicalo.providers.wavespeed.WaveSpeedProvider
import com.salviapicalo.providers.youcam.YouCamProvider

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val database: SalviaDatabase = SalviaDatabase.getInstance(appContext)
    val historyRepository: SalviaHistoryRepository = SalviaHistoryRepository(database.generationDao())
    val telemetryRepository: ProviderTelemetryRepository = ProviderTelemetryRepository(database.telemetryDao())
    val vaultRepository: EncryptedVaultRepository = EncryptedVaultRepository(appContext)
    val settingsRepository: AppSettingsRepository = AppSettingsRepository(appContext)
    val mediaPipeline: MediaPipeline = MediaPipeline(appContext)

    val providerRegistry: ProviderRegistry = ProviderRegistry(
        listOf(
            // Baseline Cloud APIs
            YouCamProvider(),
            GradioHfProvider(),
            LightXProvider(),
            RapidApiTryOnProvider(),
            GeminiByokProvider(),
            WaveSpeedProvider(),
            // Extended Cloud APIs (Message 2)
            MuapiProvider(),
            WiroAiProvider(),
            PixaryAiProvider(),
            CivitaiOrchestrationProvider(),
            // Self-Hosted GPU Servers (Message 2)
            NvzhuangProvider(),
            ReActorWebUiProvider(),
            OpenGenerativeAiProvider(),
            OpenHiggsfieldProvider()
        )
    )

    val executionRouter: ExecutionRouter = ExecutionRouter(
        registry = providerRegistry,
        vault = vaultRepository,
        telemetry = telemetryRepository
    )
}
