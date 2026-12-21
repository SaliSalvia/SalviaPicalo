package com.salviapicalo.app.ui

import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.salviapicalo.app.R
import com.salviapicalo.app.core.AppContainer
import com.salviapicalo.app.core.ReadinessState
import com.salviapicalo.app.core.RouterExecutionResult
import com.salviapicalo.core.model.*
import com.salviapicalo.core.security.UserSettings
import com.salviapicalo.providers.contract.SalviaProvider
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

enum class AppTab { STUDIO, GALLERY, VAULT }

data class SelectedImageSlot(
    val uri: Uri? = null,
    @DrawableRes val drawableRes: Int? = null,
    val report: PreFlightReport? = null,
    val isAnalyzing: Boolean = false
) {
    val hasImage: Boolean get() = uri != null || drawableRes != null
}

data class ActiveGenerationUi(
    val isRunning: Boolean = false,
    val progress: ProgressEvent = ProgressEvent(JobStage.IDLE),
    val resultRecord: GenerationRecordModel? = null,
    val errorState: RouterExecutionResult.Failure? = null,
    val validationErrorRes: Int? = null
)

data class VaultProviderUiState(
    val metadata: ProviderMetadata,
    val credentials: ProviderCredentials,
    val readiness: ReadinessState,
    val telemetry: ProviderHealthSnapshot?,
    val isPinging: Boolean = false,
    val pingResult: PingResult? = null
)

class SalviaViewModel(
    private val container: AppContainer
) : ViewModel() {

    private val _selectedTab = MutableStateFlow(AppTab.STUDIO)
    val selectedTab: StateFlow<AppTab> = _selectedTab.asStateFlow()

    private val _activeMode = MutableStateFlow(GenerationMode.TRY_ON)
    val activeMode: StateFlow<GenerationMode> = _activeMode.asStateFlow()

    private val _personSlot = MutableStateFlow(SelectedImageSlot())
    val personSlot: StateFlow<SelectedImageSlot> = _personSlot.asStateFlow()

    private val _referenceSlot = MutableStateFlow(SelectedImageSlot())
    val referenceSlot: StateFlow<SelectedImageSlot> = _referenceSlot.asStateFlow()

    private val _promptText = MutableStateFlow("")
    val promptText: StateFlow<String> = _promptText.asStateFlow()

    private val _garmentCategory = MutableStateFlow("upper_body")
    val garmentCategory: StateFlow<String> = _garmentCategory.asStateFlow()

    private val _galleryFilter = MutableStateFlow<GenerationMode?>(null)
    val galleryFilter: StateFlow<GenerationMode?> = _galleryFilter.asStateFlow()

    private val _generationUi = MutableStateFlow(ActiveGenerationUi())
    val generationUi: StateFlow<ActiveGenerationUi> = _generationUi.asStateFlow()

    private val _selectedCompareRecord = MutableStateFlow<GenerationRecordModel?>(null)
    val selectedCompareRecord: StateFlow<GenerationRecordModel?> = _selectedCompareRecord.asStateFlow()

    private val _showEngineSheet = MutableStateFlow(false)
    val showEngineSheet: StateFlow<Boolean> = _showEngineSheet.asStateFlow()

    private val _focusVaultProviderId = MutableStateFlow<String?>(null)
    val focusVaultProviderId: StateFlow<String?> = _focusVaultProviderId.asStateFlow()

    private val _pingStates = MutableStateFlow<Map<String, Pair<Boolean, PingResult?>>>(emptyMap())

    val settings: StateFlow<UserSettings> = container.settingsRepository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserSettings())

    val historyRecords: StateFlow<List<GenerationRecordModel>> = combine(
        container.historyRepository.allRecords,
        _galleryFilter
    ) { records, filter ->
        if (filter == null) records else records.filter { it.mode == filter }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val vaultProviders: StateFlow<List<VaultProviderUiState>> = combine(
        container.vaultRepository.vaultVersion,
        container.telemetryRepository.allSnapshots,
        _pingStates
    ) { _, telemetryMap, pings ->
        container.providerRegistry.all().map { provider ->
            val id = provider.metadata.id
            val pingInfo = pings[id]
            VaultProviderUiState(
                metadata = provider.metadata,
                credentials = container.vaultRepository.getCredentials(id),
                readiness = container.executionRouter.readinessBadge(provider),
                telemetry = telemetryMap[id],
                isPinging = pingInfo?.first ?: false,
                pingResult = pingInfo?.second
            )
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val urlBridgeConfig: StateFlow<MediaUrlBridgeConfig> = container.vaultRepository.vaultVersion
        .map { container.vaultRepository.getUrlBridgeConfig() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), container.vaultRepository.getUrlBridgeConfig())

    fun allProviders(): List<SalviaProvider> = container.providerRegistry.all()

    fun selectTab(tab: AppTab) {
        _selectedTab.value = tab
    }

    fun selectMode(mode: GenerationMode) {
        _activeMode.value = mode
        _generationUi.update { it.copy(validationErrorRes = null, errorState = null) }
    }

    fun setPromptText(text: String) {
        _promptText.value = text
    }

    fun setGarmentCategory(category: String) {
        _garmentCategory.value = category
    }

    fun setGalleryFilter(filter: GenerationMode?) {
        _galleryFilter.value = filter
    }

    fun setShowEngineSheet(show: Boolean) {
        _showEngineSheet.value = show
    }

    fun openCompareModal(record: GenerationRecordModel?) {
        _selectedCompareRecord.value = record
    }

    fun clearResultOverlay() {
        _generationUi.update { it.copy(resultRecord = null, errorState = null, validationErrorRes = null) }
    }

    fun openVaultForProvider(providerId: String) {
        _focusVaultProviderId.value = providerId
        _generationUi.update { it.copy(errorState = null) }
        _selectedTab.value = AppTab.VAULT
    }

    fun consumeVaultFocus() {
        _focusVaultProviderId.value = null
    }

    fun setPersonImage(uri: Uri? = null, @DrawableRes drawableRes: Int? = null) {
        _personSlot.value = SelectedImageSlot(uri = uri, drawableRes = drawableRes, isAnalyzing = true)
        _generationUi.update { it.copy(validationErrorRes = null) }
        viewModelScope.launch {
            val report = container.mediaPipeline.analyzePreFlight(uri, drawableRes, requireFaceCheck = true)
            _personSlot.update { it.copy(report = report, isAnalyzing = false) }
        }
    }

    fun setReferenceImage(uri: Uri? = null, @DrawableRes drawableRes: Int? = null) {
        val isFaceMode = _activeMode.value == GenerationMode.FACE_SWAP
        _referenceSlot.value = SelectedImageSlot(uri = uri, drawableRes = drawableRes, isAnalyzing = true)
        _generationUi.update { it.copy(validationErrorRes = null) }
        viewModelScope.launch {
            val report = container.mediaPipeline.analyzePreFlight(uri, drawableRes, requireFaceCheck = isFaceMode)
            _referenceSlot.update { it.copy(report = report, isAnalyzing = false) }
        }
    }

    fun loadSamplePair() {
        setPersonImage(drawableRes = R.drawable.img_sample_person)
        if (_activeMode.value == GenerationMode.FACE_SWAP) {
            setReferenceImage(drawableRes = R.drawable.img_sample_face_ref)
        } else {
            setReferenceImage(drawableRes = R.drawable.img_sample_garment)
        }
    }

    fun clearPersonImage() {
        _personSlot.value = SelectedImageSlot()
    }

    fun clearReferenceImage() {
        _referenceSlot.value = SelectedImageSlot()
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch { container.settingsRepository.setLanguage(language) }
    }

    fun setThemeMode(mode: AppThemeMode) {
        viewModelScope.launch { container.settingsRepository.setThemeMode(mode) }
    }

    fun setQualityPreset(preset: ImageQualityPreset) {
        viewModelScope.launch { container.settingsRepository.setQualityPreset(preset) }
    }

    fun setRoutingMode(mode: RoutingMode) {
        viewModelScope.launch { container.settingsRepository.setRoutingMode(mode) }
        _showEngineSheet.value = false
    }

    fun setConsentAccepted(accepted: Boolean) {
        viewModelScope.launch { container.settingsRepository.setConsentAccepted(accepted) }
        if (accepted) _generationUi.update { it.copy(validationErrorRes = null) }
    }

    fun saveProviderCredentials(providerId: String, credentials: ProviderCredentials) {
        container.vaultRepository.saveCredentials(providerId, credentials)
    }

    fun clearProviderCredentials(providerId: String) {
        container.vaultRepository.clearCredentials(providerId)
        _pingStates.update { it - providerId }
    }

    fun saveUrlBridgeConfig(config: MediaUrlBridgeConfig) {
        container.vaultRepository.saveUrlBridgeConfig(config)
    }

    fun testProviderPing(providerId: String) {
        val provider = container.providerRegistry.get(providerId) ?: return
        _pingStates.update { it + (providerId to (true to null)) }
        viewModelScope.launch {
            val creds = container.vaultRepository.getCredentials(providerId)
            val result = runCatching { provider.ping(creds) }.getOrElse {
                PingResult(providerId, false, 0L, it.message ?: "Invalid server URL")
            }
            container.telemetryRepository.recordPing(providerId, result.reachable, result.latencyMs)
            _pingStates.update { it + (providerId to (false to result)) }
        }
    }

    fun createCameraOutputFile() = container.mediaPipeline.createCameraOutputFile()

    fun runGeneration() {
        val currentSettings = settings.value
        val mode = _activeMode.value
        val person = _personSlot.value
        val ref = _referenceSlot.value

        if (!currentSettings.userConsentAccepted) {
            _generationUi.update { it.copy(validationErrorRes = R.string.error_consent_required) }
            return
        }
        if (!person.hasImage) {
            _generationUi.update { it.copy(validationErrorRes = R.string.error_missing_person) }
            return
        }
        if (mode != GenerationMode.STYLE_PROMPT && !ref.hasImage) {
            _generationUi.update { it.copy(validationErrorRes = R.string.error_missing_ref) }
            return
        }

        _generationUi.value = ActiveGenerationUi(
            isRunning = true,
            progress = ProgressEvent(JobStage.PRE_CHECKING)
        )

        viewModelScope.launch {
            try {
                val preset = currentSettings.qualityPreset
                val personPrepared = container.mediaPipeline.prepareForUpload(
                    uri = person.uri,
                    drawableRes = person.drawableRes,
                    preset = preset,
                    fileNamePrefix = "person"
                )
                val refPrepared = if (ref.hasImage && mode != GenerationMode.STYLE_PROMPT) {
                    container.mediaPipeline.prepareForUpload(
                        uri = ref.uri,
                        drawableRes = ref.drawableRes,
                        preset = preset,
                        fileNamePrefix = if (mode == GenerationMode.FACE_SWAP) "face" else "garment"
                    )
                } else null

                val outcome = container.executionRouter.execute(
                    mode = mode,
                    routingMode = currentSettings.routingMode,
                    personMedia = personPrepared,
                    referenceMedia = refPrepared,
                    prompt = _promptText.value.trim(),
                    garmentCategory = _garmentCategory.value,
                    onProgress = { ev ->
                        _generationUi.update { it.copy(progress = ev) }
                    }
                )

                when (outcome) {
                    is RouterExecutionResult.Success -> {
                        val beforePath = container.mediaPipeline.copySourceToAppStorage(
                            uri = person.uri,
                            drawableRes = person.drawableRes,
                            prefix = "before"
                        )
                        val ext = if (outcome.result.mimeType.contains("png")) "png" else "jpg"
                        val afterPath = container.mediaPipeline.saveBytesToAppStorage(
                            bytes = outcome.result.imageBytes,
                            prefix = "after_${outcome.result.providerId}",
                            ext = ext
                        )
                        val record = GenerationRecordModel(
                            mode = mode,
                            beforeImagePath = beforePath,
                            afterImagePath = afterPath,
                            providerId = outcome.result.providerId,
                            providerName = outcome.result.providerName,
                            latencyMs = outcome.result.latencyMs,
                            prompt = _promptText.value.trim(),
                            isAiGenerated = true,
                            isSandboxMock = outcome.result.isSandboxMock
                        )
                        val insertedId = container.historyRepository.insert(record)
                        _generationUi.value = ActiveGenerationUi(
                            isRunning = false,
                            progress = ProgressEvent(JobStage.DONE),
                            resultRecord = record.copy(id = insertedId)
                        )
                    }
                    is RouterExecutionResult.Failure -> {
                        _generationUi.value = ActiveGenerationUi(
                            isRunning = false,
                            progress = ProgressEvent(JobStage.ERROR),
                            errorState = outcome
                        )
                    }
                }
            } catch (e: Exception) {
                _generationUi.value = ActiveGenerationUi(
                    isRunning = false,
                    progress = ProgressEvent(JobStage.ERROR),
                    errorState = RouterExecutionResult.Failure(
                        isLockedMode = currentSettings.routingMode.isLocked,
                        providerId = currentSettings.routingMode.lockedProviderId.orEmpty(),
                        providerName = "Studio Pipeline",
                        kind = ProviderFailureKind.INVALID_RESPONSE,
                        message = e.message ?: "Image preparation failed.",
                        attemptedProviders = emptyList()
                    )
                )
            }
        }
    }

    fun deleteRecord(id: Long) {
        viewModelScope.launch {
            val existing = container.historyRepository.getById(id)
            container.historyRepository.deleteById(id)
            if (existing != null) {
                kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                    runCatching { java.io.File(existing.beforeImagePath).delete() }
                    runCatching { java.io.File(existing.afterImagePath).delete() }
                }
            }
        }
    }

    suspend fun exportToGallery(record: GenerationRecordModel): Result<Uri> {
        return container.mediaPipeline.exportToDeviceGallery(
            filePath = record.afterImagePath,
            displayName = "SalviaPicalo_${record.providerId}_${record.createdAtMs}"
        )
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SalviaViewModel(container) as T
        }
    }
}
