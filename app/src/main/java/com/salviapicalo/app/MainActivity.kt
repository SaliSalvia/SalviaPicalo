package com.salviapicalo.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Collections
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.salviapicalo.app.core.LocalizedContent
import com.salviapicalo.app.ui.AppTab
import com.salviapicalo.app.ui.SalviaViewModel
import com.salviapicalo.app.ui.components.EngineSelectorBottomSheet
import com.salviapicalo.app.ui.screens.GalleryScreen
import com.salviapicalo.app.ui.screens.StudioScreen
import com.salviapicalo.app.ui.screens.VaultScreen
import com.salviapicalo.app.ui.theme.SalviaPicaloTheme
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val appContainer = (application as SalviaPicaloApp).container
        setContent {
            val viewModel: SalviaViewModel = viewModel(factory = SalviaViewModel.Factory(appContainer))
            val settings by viewModel.settings.collectAsStateWithLifecycle()

            LocalizedContent(language = settings.language) {
                SalviaPicaloTheme(
                    themeMode = settings.themeMode,
                    language = settings.language
                ) {
                    SalviaPicaloRoot(viewModel = viewModel)
                }
            }
        }
    }
}

@Composable
private fun SalviaPicaloRoot(viewModel: SalviaViewModel) {
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val activeMode by viewModel.activeMode.collectAsStateWithLifecycle()
    val personSlot by viewModel.personSlot.collectAsStateWithLifecycle()
    val referenceSlot by viewModel.referenceSlot.collectAsStateWithLifecycle()
    val promptText by viewModel.promptText.collectAsStateWithLifecycle()
    val garmentCategory by viewModel.garmentCategory.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val generationUi by viewModel.generationUi.collectAsStateWithLifecycle()
    val historyRecords by viewModel.historyRecords.collectAsStateWithLifecycle()
    val galleryFilter by viewModel.galleryFilter.collectAsStateWithLifecycle()
    val compareRecord by viewModel.selectedCompareRecord.collectAsStateWithLifecycle()
    val vaultProviders by viewModel.vaultProviders.collectAsStateWithLifecycle()
    val urlBridge by viewModel.urlBridgeConfig.collectAsStateWithLifecycle()
    val showEngineSheet by viewModel.showEngineSheet.collectAsStateWithLifecycle()
    val focusVaultProviderId by viewModel.focusVaultProviderId.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val savedToast = stringResource(R.string.result_saved_toast)
    val saveFailedToast = stringResource(R.string.result_save_failed)

    // Handle back button gracefully from secondary tabs back to Studio
    BackHandler(enabled = selectedTab != AppTab.STUDIO) {
        viewModel.selectTab(AppTab.STUDIO)
    }

    val navItems = listOf(
        Triple(AppTab.STUDIO, R.string.nav_studio, Icons.Rounded.AutoAwesome to Icons.Outlined.AutoAwesome),
        Triple(AppTab.GALLERY, R.string.nav_gallery, Icons.Rounded.Collections to Icons.Outlined.Collections),
        Triple(AppTab.VAULT, R.string.nav_vault, Icons.Rounded.Key to Icons.Outlined.Key)
    )

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 700.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            contentWindowInsets = WindowInsets.safeDrawing,
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp
                    ) {
                        navItems.forEach { (tab, labelRes, icons) ->
                            val selected = selectedTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) icons.first else icons.second,
                                        contentDescription = stringResource(labelRes)
                                    )
                                },
                                label = { Text(stringResource(labelRes)) },
                                modifier = Modifier.testTag("nav_tab_${tab.name}")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxHeight()
                    ) {
                        Spacer(Modifier.height(16.dp))
                        navItems.forEach { (tab, labelRes, icons) ->
                            val selected = selectedTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) icons.first else icons.second,
                                        contentDescription = stringResource(labelRes)
                                    )
                                },
                                label = { Text(stringResource(labelRes)) },
                                modifier = Modifier.testTag("rail_tab_${tab.name}")
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    when (selectedTab) {
                        AppTab.STUDIO -> StudioScreen(
                            activeMode = activeMode,
                            personSlot = personSlot,
                            referenceSlot = referenceSlot,
                            promptText = promptText,
                            garmentCategory = garmentCategory,
                            settings = settings,
                            generationUi = generationUi,
                            vaultProviders = vaultProviders,
                            onSelectMode = viewModel::selectMode,
                            onPersonPicked = viewModel::setPersonImage,
                            onReferencePicked = viewModel::setReferenceImage,
                            onClearPerson = viewModel::clearPersonImage,
                            onClearReference = viewModel::clearReferenceImage,
                            onLoadSamples = viewModel::loadSamplePair,
                            onPromptChange = viewModel::setPromptText,
                            onGarmentCategoryChange = viewModel::setGarmentCategory,
                            onConsentChange = viewModel::setConsentAccepted,
                            onOpenEngineSheet = { viewModel.setShowEngineSheet(true) },
                            onGenerate = viewModel::runGeneration,
                            onSwitchToAuto = {
                                viewModel.setRoutingMode(com.salviapicalo.core.model.RoutingMode.AutoSmart)
                                viewModel.clearResultOverlay()
                            },
                            onOpenVaultForProvider = viewModel::openVaultForProvider,
                            onDismissResult = viewModel::clearResultOverlay,
                            onSaveResult = { rec ->
                                scope.launch {
                                    viewModel.exportToGallery(rec)
                                        .onSuccess { snackbarHostState.showSnackbar(savedToast) }
                                        .onFailure { snackbarHostState.showSnackbar(saveFailedToast) }
                                }
                            },
                            createCameraFile = viewModel::createCameraOutputFile,
                            onNotify = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                        )

                        AppTab.GALLERY -> GalleryScreen(
                            records = historyRecords,
                            activeFilter = galleryFilter,
                            selectedRecord = compareRecord,
                            onSelectFilter = viewModel::setGalleryFilter,
                            onOpenRecord = viewModel::openCompareModal,
                            onCloseRecord = { viewModel.openCompareModal(null) },
                            onSaveRecord = { rec ->
                                scope.launch {
                                    viewModel.exportToGallery(rec)
                                        .onSuccess { snackbarHostState.showSnackbar(savedToast) }
                                        .onFailure { snackbarHostState.showSnackbar(saveFailedToast) }
                                }
                            },
                            onDeleteRecord = viewModel::deleteRecord
                        )

                        AppTab.VAULT -> VaultScreen(
                            settings = settings,
                            providers = vaultProviders,
                            bridgeConfig = urlBridge,
                            focusProviderId = focusVaultProviderId,
                            onConsumeFocus = viewModel::consumeVaultFocus,
                            onLanguageChange = viewModel::setLanguage,
                            onThemeChange = viewModel::setThemeMode,
                            onQualityChange = viewModel::setQualityPreset,
                            onSaveCredentials = viewModel::saveProviderCredentials,
                            onClearCredentials = viewModel::clearProviderCredentials,
                            onSaveBridge = viewModel::saveUrlBridgeConfig,
                            onPingProvider = viewModel::testProviderPing,
                            onNotify = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                        )
                    }
                }
            }
        }

        if (showEngineSheet) {
            EngineSelectorBottomSheet(
                activeMode = activeMode,
                routingMode = settings.routingMode,
                providers = vaultProviders,
                language = settings.language,
                onSelectRouting = viewModel::setRoutingMode,
                onOpenVaultForProvider = viewModel::openVaultForProvider,
                onDismiss = { viewModel.setShowEngineSheet(false) }
            )
        }
    }
}
