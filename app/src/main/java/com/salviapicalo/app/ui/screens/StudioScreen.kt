package com.salviapicalo.app.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.salviapicalo.app.R
import com.salviapicalo.app.core.RouterExecutionResult
import com.salviapicalo.app.ui.ActiveGenerationUi
import com.salviapicalo.app.ui.SelectedImageSlot
import com.salviapicalo.app.ui.VaultProviderUiState
import com.salviapicalo.app.ui.components.ResultComparisonDialog
import com.salviapicalo.app.ui.components.SalviaShimmerScannerOverlay
import com.salviapicalo.app.ui.theme.ChampagneGold
import com.salviapicalo.app.ui.theme.SalviaEmerald
import com.salviapicalo.app.ui.theme.SalviaMint
import com.salviapicalo.core.model.*
import com.salviapicalo.core.security.UserSettings
import java.io.File

@Composable
fun StudioScreen(
    activeMode: GenerationMode,
    personSlot: SelectedImageSlot,
    referenceSlot: SelectedImageSlot,
    promptText: String,
    garmentCategory: String,
    settings: UserSettings,
    generationUi: ActiveGenerationUi,
    vaultProviders: List<VaultProviderUiState>,
    onSelectMode: (GenerationMode) -> Unit,
    onPersonPicked: (android.net.Uri?, Int?) -> Unit,
    onReferencePicked: (android.net.Uri?, Int?) -> Unit,
    onClearPerson: () -> Unit,
    onClearReference: () -> Unit,
    onLoadSamples: () -> Unit,
    onPromptChange: (String) -> Unit,
    onGarmentCategoryChange: (String) -> Unit,
    onConsentChange: (Boolean) -> Unit,
    onOpenEngineSheet: () -> Unit,
    onGenerate: () -> Unit,
    onSwitchToAuto: () -> Unit,
    onOpenVaultForProvider: (String) -> Unit,
    onDismissResult: () -> Unit,
    onSaveResult: (GenerationRecordModel) -> Unit,
    createCameraFile: () -> File,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var pendingCameraSlot by remember { mutableStateOf<Int?>(null) } // 0=person, 1=ref
    var pendingCameraUri by remember { mutableStateOf<android.net.Uri?>(null) }

    val personPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onPersonPicked(uri, null)
    }
    val refPicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) onReferencePicked(uri, null)
    }

    val takePictureLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            if (pendingCameraSlot == 0) onPersonPicked(uri, null)
            else onReferencePicked(uri, null)
        }
        pendingCameraSlot = null
    }

    val launchCameraFor: (Int) -> Unit = { slot ->
        val file = createCameraFile()
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        pendingCameraSlot = slot
        pendingCameraUri = uri
        takePictureLauncher.launch(uri)
    }

    val cameraDeniedMsg = stringResource(R.string.vault_camera_denied)
    val cameraPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val slot = pendingCameraSlot ?: return@rememberLauncherForActivityResult
        if (granted) launchCameraFor(slot)
        else {
            pendingCameraSlot = null
            onNotify(cameraDeniedMsg)
        }
    }

    val requestCamera: (Int) -> Unit = { slot ->
        pendingCameraSlot = slot
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) {
            launchCameraFor(slot)
        } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    LaunchedEffect(generationUi.resultRecord) {
        if (generationUi.resultRecord != null) {
            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }

    val lockedProviderName = remember(settings.routingMode, vaultProviders) {
        val id = settings.routingMode.lockedProviderId
        if (id == null) null else vaultProviders.firstOrNull { it.metadata.id == id }?.metadata?.shortName ?: id
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .align(Alignment.TopCenter)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Top Studio Brand Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Brush.linearGradient(listOf(SalviaMint.copy(alpha = 0.2f), SalviaEmerald.copy(alpha = 0.1f)))),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            tint = SalviaMint,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineSmall
                        )
                        Text(
                            text = stringResource(R.string.app_tagline),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                TextButton(
                    onClick = onLoadSamples,
                    modifier = Modifier.testTag("load_samples_button")
                ) {
                    Icon(Icons.Rounded.Style, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(R.string.studio_pick_sample))
                }
            }

            // Segmented Mode Pill
            ModeSegmentedPill(
                activeMode = activeMode,
                onSelectMode = onSelectMode
            )

            // Dual Image Dropzones (balanced sizing across Try-On, Face Swap & Style Prompt)
            if (activeMode == GenerationMode.STYLE_PROMPT) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    StudioImageCard(
                        label = stringResource(R.string.studio_person_slot),
                        slot = personSlot,
                        onGalleryClick = {
                            personPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        onCameraClick = { requestCamera(0) },
                        onClear = onClearPerson,
                        testTag = "person_photo_card",
                        modifier = Modifier
                            .widthIn(max = 260.dp)
                            .fillMaxWidth()
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StudioImageCard(
                        label = stringResource(R.string.studio_person_slot),
                        slot = personSlot,
                        onGalleryClick = {
                            personPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        onCameraClick = { requestCamera(0) },
                        onClear = onClearPerson,
                        testTag = "person_photo_card",
                        modifier = Modifier.weight(1f)
                    )
                    StudioImageCard(
                        label = stringResource(
                            if (activeMode == GenerationMode.FACE_SWAP) R.string.studio_face_slot
                            else R.string.studio_garment_slot
                        ),
                        slot = referenceSlot,
                        onGalleryClick = {
                            refPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                        },
                        onCameraClick = { requestCamera(1) },
                        onClear = onClearReference,
                        testTag = "reference_photo_card",
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Garment category selector (for Try-On) with FlowRow wrapping for compact widths
            AnimatedVisibility(visible = activeMode == GenerationMode.TRY_ON) {
                @OptIn(ExperimentalLayoutApi::class)
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.studio_garment_category),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    listOf(
                        "upper_body" to R.string.cat_upper_body,
                        "lower_body" to R.string.cat_lower_body,
                        "dresses" to R.string.cat_dresses
                    ).forEach { (key, res) ->
                        FilterChip(
                            selected = garmentCategory == key,
                            onClick = { onGarmentCategoryChange(key) },
                            label = { Text(stringResource(res)) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                    }
                }
            }

            // Prompt input (required focus for Style Prompt, optional for Try-On)
            AnimatedVisibility(visible = activeMode != GenerationMode.FACE_SWAP) {
                OutlinedTextField(
                    value = promptText,
                    onValueChange = onPromptChange,
                    label = { Text(stringResource(R.string.studio_prompt_label)) },
                    placeholder = {
                        Text(
                            stringResource(
                                if (activeMode == GenerationMode.STYLE_PROMPT) R.string.studio_prompt_hint_style
                                else R.string.studio_prompt_hint_tryon
                            )
                        )
                    },
                    minLines = if (activeMode == GenerationMode.STYLE_PROMPT) 3 else 1,
                    maxLines = 4,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("style_prompt_input")
                )
            }

            // Consent Toggle (Google Play Responsible AI compliance)
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onConsentChange(!settings.userConsentAccepted) }
                    .testTag("consent_row")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Checkbox(
                        checked = settings.userConsentAccepted,
                        onCheckedChange = onConsentChange,
                        colors = CheckboxDefaults.colors(checkedColor = SalviaMint),
                        modifier = Modifier.testTag("consent_checkbox")
                    )
                    Text(
                        text = stringResource(R.string.studio_consent_label),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            // Validation or Provider Diagnostic Error Card
            generationUi.validationErrorRes?.let { errRes ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                        Text(
                            text = stringResource(errRes),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            generationUi.errorState?.let { err ->
                DiagnosticErrorCard(
                    error = err,
                    onOpenVault = {
                        if (err.providerId.isNotBlank()) onOpenVaultForProvider(err.providerId)
                        else onOpenEngineSheet()
                    },
                    onSwitchAuto = onSwitchToAuto,
                    onDismiss = onDismissResult
                )
            }

            // Prominent Dual-Mode Engine Pill
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(
                    width = 1.dp,
                    color = if (settings.routingMode.isLocked) ChampagneGold.copy(alpha = 0.65f)
                    else SalviaMint.copy(alpha = 0.55f)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 50.dp)
                    .clickable(onClick = onOpenEngineSheet)
                    .testTag("engine_selector_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (settings.routingMode.isLocked) Icons.Rounded.Lock else Icons.Rounded.Bolt,
                            contentDescription = null,
                            tint = if (settings.routingMode.isLocked) ChampagneGold else SalviaMint,
                            modifier = Modifier.size(20.dp)
                        )
                        Text(
                            text = if (lockedProviderName != null) {
                                stringResource(R.string.studio_engine_locked, lockedProviderName)
                            } else {
                                stringResource(R.string.studio_engine_auto)
                            },
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.studio_engine_tap_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Icon(
                            Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Primary Gradient Generate CTA
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        Brush.horizontalGradient(listOf(SalviaMint, SalviaEmerald))
                    )
                    .clickable(enabled = !generationUi.isRunning, onClick = onGenerate)
                    .testTag("generate_cta_button"),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (generationUi.isRunning) Icons.Rounded.HourglassTop else Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = Color(0xFF042F2E)
                    )
                    Text(
                        text = stringResource(
                            if (generationUi.isRunning) R.string.studio_generating else R.string.studio_generate_cta
                        ),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF042F2E)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
        }

        // Live Shimmer Scanner Overlay
        AnimatedVisibility(
            visible = generationUi.isRunning,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            val stageRes = when (generationUi.progress.stage) {
                JobStage.PRE_CHECKING -> R.string.stage_precheck
                JobStage.UPLOADING -> R.string.stage_uploading
                JobStage.QUEUED -> R.string.stage_queued
                JobStage.RENDERING -> R.string.stage_rendering
                JobStage.FINALIZING -> R.string.stage_finalizing
                else -> R.string.studio_generating
            }
            SalviaShimmerScannerOverlay(
                stageLabel = stringResource(stageRes),
                activeProviderName = generationUi.progress.activeProviderName,
                isFailover = generationUi.progress.isFailoverAttempt
            )
        }

        // Immediate Result Comparison Modal
        generationUi.resultRecord?.let { record ->
            ResultComparisonDialog(
                record = record,
                onDismiss = onDismissResult,
                onSaveToGallery = { onSaveResult(record) }
            )
        }
    }
}

@Composable
private fun ModeSegmentedPill(
    activeMode: GenerationMode,
    onSelectMode: (GenerationMode) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(
                Triple(GenerationMode.TRY_ON, R.string.mode_try_on, Icons.Rounded.Checkroom),
                Triple(GenerationMode.FACE_SWAP, R.string.mode_face_swap, Icons.Rounded.FaceRetouchingNatural),
                Triple(GenerationMode.STYLE_PROMPT, R.string.mode_style_prompt, Icons.Rounded.AutoFixHigh)
            ).forEach { (mode, labelRes, icon) ->
                val selected = activeMode == mode
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) MaterialTheme.colorScheme.primaryContainer
                    else Color.Transparent,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .clickable { onSelectMode(mode) }
                        .testTag("mode_tab_${mode.storageKey}")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            icon,
                            contentDescription = null,
                            tint = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(5.dp))
                        Text(
                            text = stringResource(labelRes),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioImageCard(
    label: String,
    slot: SelectedImageSlot,
    onGalleryClick: () -> Unit,
    onCameraClick: () -> Unit,
    onClear: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (slot.hasImage) SalviaMint.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outline
        ),
        modifier = modifier
            .aspectRatio(0.76f)
            .testTag(testTag)
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            when {
                slot.uri != null -> {
                    AsyncImage(
                        model = slot.uri,
                        contentDescription = label,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(onClick = onGalleryClick)
                    )
                }
                slot.drawableRes != null -> {
                    androidx.compose.foundation.Image(
                        painter = painterResource(slot.drawableRes),
                        contentDescription = label,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(onClick = onGalleryClick)
                    )
                }
                else -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(onClick = onGalleryClick)
                            .padding(12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Rounded.AddPhotoAlternate,
                                contentDescription = label,
                                tint = SalviaMint,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = stringResource(R.string.studio_drop_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Bottom quick action bar (Gallery + Camera)
            if (!slot.hasImage) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilledTonalIconButton(
                        onClick = onGalleryClick,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            Icons.Rounded.PhotoLibrary,
                            contentDescription = stringResource(R.string.studio_pick_gallery),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    FilledTonalIconButton(
                        onClick = onCameraClick,
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            Icons.Rounded.CameraAlt,
                            contentDescription = stringResource(R.string.studio_pick_camera),
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            } else {
                // Clear button (48dp touch target)
                IconButton(
                    onClick = onClear,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .background(Color(0x990A0D12), CircleShape)
                ) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.vault_clear_key),
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                }

                // Pre-flight quality badge
                if (slot.isAnalyzing) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color(0xCC0A0D12),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            CircularProgressIndicator(
                                color = SalviaMint,
                                strokeWidth = 1.5.dp,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = stringResource(R.string.preflight_checking),
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                } else slot.report?.let { report ->
                    val firstWarn = report.warnings.firstOrNull()
                    val warnText = when (firstWarn) {
                        PreFlightWarning.LOW_RESOLUTION -> stringResource(R.string.preflight_low_res)
                        PreFlightWarning.TOO_DARK -> stringResource(R.string.preflight_too_dark)
                        PreFlightWarning.TOO_BRIGHT -> stringResource(R.string.preflight_too_bright)
                        PreFlightWarning.BLURRY_IMAGE -> stringResource(R.string.preflight_blurry)
                        PreFlightWarning.NO_FACE_DETECTED -> stringResource(R.string.preflight_no_face)
                        PreFlightWarning.MULTIPLE_FACES -> stringResource(R.string.preflight_multi_face)
                        PreFlightWarning.EXTREME_ASPECT_RATIO -> stringResource(R.string.preflight_aspect)
                        null -> null
                    }
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = if (report.passed) Color(0xCC064E3B) else Color(0xCC78350F),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = if (report.passed) Icons.Rounded.Verified else Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = if (report.passed) SalviaMint else ChampagneGold,
                                modifier = Modifier.size(12.dp)
                            )
                            Text(
                                text = when {
                                    report.passed && report.faceDetected -> stringResource(R.string.preflight_ready_face)
                                    report.passed -> stringResource(R.string.preflight_ready)
                                    warnText != null -> stringResource(R.string.preflight_warning, warnText)
                                    else -> stringResource(R.string.preflight_ready)
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DiagnosticErrorCard(
    error: RouterExecutionResult.Failure,
    onOpenVault: () -> Unit,
    onSwitchAuto: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("diagnostic_error_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (error.isLockedMode) Icons.Rounded.Lock else Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error
                )
                Text(
                    text = stringResource(
                        if (error.isLockedMode) R.string.error_locked_title else R.string.error_auto_title
                    ),
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            Text(
                text = error.message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (error.kind == ProviderFailureKind.MISSING_API_KEY ||
                    error.kind == ProviderFailureKind.MISSING_BASE_URL ||
                    error.kind == ProviderFailureKind.MISSING_URL_BRIDGE ||
                    error.kind == ProviderFailureKind.UNAUTHORIZED
                ) {
                    TextButton(onClick = onOpenVault) {
                        Text(stringResource(R.string.error_open_vault), color = SalviaMint)
                    }
                }
                if (error.isLockedMode) {
                    TextButton(onClick = onSwitchAuto) {
                        Text(stringResource(R.string.error_switch_auto), color = ChampagneGold)
                    }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.error_dismiss))
                }
            }
        }
    }
}
