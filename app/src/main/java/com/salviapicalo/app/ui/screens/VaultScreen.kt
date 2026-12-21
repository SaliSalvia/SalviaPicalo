package com.salviapicalo.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.salviapicalo.app.R
import com.salviapicalo.app.ui.VaultProviderUiState
import com.salviapicalo.app.ui.components.ReadinessChip
import com.salviapicalo.app.ui.components.formatLatency
import com.salviapicalo.app.ui.theme.ChampagneGold
import com.salviapicalo.app.ui.theme.SalviaEmerald
import com.salviapicalo.app.ui.theme.SalviaMint
import com.salviapicalo.core.model.*
import com.salviapicalo.core.security.UserSettings

@Composable
fun VaultScreen(
    settings: UserSettings,
    providers: List<VaultProviderUiState>,
    bridgeConfig: MediaUrlBridgeConfig,
    focusProviderId: String?,
    onConsumeFocus: () -> Unit,
    onLanguageChange: (AppLanguage) -> Unit,
    onThemeChange: (AppThemeMode) -> Unit,
    onQualityChange: (ImageQualityPreset) -> Unit,
    onSaveCredentials: (String, ProviderCredentials) -> Unit,
    onClearCredentials: (String) -> Unit,
    onSaveBridge: (MediaUrlBridgeConfig) -> Unit,
    onPingProvider: (String) -> Unit,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val listState = rememberLazyListState()
    var expandedId by remember { mutableStateOf<String?>(null) }
    val bridgeSavedToast = stringResource(R.string.vault_bridge_saved_toast)

    val baseline = remember(providers) { providers.filter { it.metadata.category == ProviderCategory.CLOUD_BASELINE } }
    val extended = remember(providers) { providers.filter { it.metadata.category == ProviderCategory.CLOUD_EXTENDED } }
    val selfHosted = remember(providers) { providers.filter { it.metadata.category == ProviderCategory.SELF_HOSTED } }

    // Scroll straight to the focused provider card when jumped from Studio diagnostic card
    LaunchedEffect(focusProviderId, providers) {
        if (!focusProviderId.isNullOrBlank() && providers.isNotEmpty()) {
            expandedId = focusProviderId
            val targetIndex = computeVaultListIndex(focusProviderId, baseline, extended, selfHosted)
            if (targetIndex >= 0) {
                listState.animateScrollToItem(targetIndex)
            }
            onConsumeFocus()
        }
    }

    LazyColumn(
        state = listState,
        modifier = modifier
            .fillMaxSize()
            .widthIn(max = 720.dp)
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = stringResource(R.string.vault_title),
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    text = stringResource(R.string.vault_subtitle),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Studio Preferences Card (Language LTR/RTL, Theme, Resolution)
        item {
            StudioPreferencesCard(
                settings = settings,
                onLanguageChange = onLanguageChange,
                onThemeChange = onThemeChange,
                onQualityChange = onQualityChange
            )
        }

        // Temporary Media URL Bridge Card
        item {
            UrlBridgeCard(
                config = bridgeConfig,
                onSave = {
                    onSaveBridge(it)
                    onNotify(bridgeSavedToast)
                }
            )
        }

        item { SectionTitle(stringResource(R.string.vault_section_baseline)) }
        items(baseline, key = { it.metadata.id }) { state ->
            val savedMsg = stringResource(R.string.vault_saved_toast, state.metadata.shortName)
            ProviderVaultCard(
                state = state,
                language = settings.language,
                expanded = expandedId == state.metadata.id,
                onToggle = { expandedId = if (expandedId == state.metadata.id) null else state.metadata.id },
                onSave = { creds ->
                    onSaveCredentials(state.metadata.id, creds)
                    onNotify(savedMsg)
                },
                onClear = { onClearCredentials(state.metadata.id) },
                onPing = { onPingProvider(state.metadata.id) }
            )
        }

        item { SectionTitle(stringResource(R.string.vault_section_extended)) }
        items(extended, key = { it.metadata.id }) { state ->
            val savedMsg = stringResource(R.string.vault_saved_toast, state.metadata.shortName)
            ProviderVaultCard(
                state = state,
                language = settings.language,
                expanded = expandedId == state.metadata.id,
                onToggle = { expandedId = if (expandedId == state.metadata.id) null else state.metadata.id },
                onSave = { creds ->
                    onSaveCredentials(state.metadata.id, creds)
                    onNotify(savedMsg)
                },
                onClear = { onClearCredentials(state.metadata.id) },
                onPing = { onPingProvider(state.metadata.id) }
            )
        }

        item { SectionTitle(stringResource(R.string.vault_section_selfhosted)) }
        items(selfHosted, key = { it.metadata.id }) { state ->
            val savedMsg = stringResource(R.string.vault_saved_toast, state.metadata.shortName)
            ProviderVaultCard(
                state = state,
                language = settings.language,
                expanded = expandedId == state.metadata.id,
                onToggle = { expandedId = if (expandedId == state.metadata.id) null else state.metadata.id },
                onSave = { creds ->
                    onSaveCredentials(state.metadata.id, creds)
                    onNotify(savedMsg)
                },
                onClear = { onClearCredentials(state.metadata.id) },
                onPing = { onPingProvider(state.metadata.id) }
            )
        }

        // Responsible AI & Privacy Note
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = SalviaMint)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = stringResource(R.string.vault_about_title),
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = stringResource(R.string.vault_about_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(16.dp)) }
    }
}

private fun computeVaultListIndex(
    providerId: String,
    baseline: List<VaultProviderUiState>,
    extended: List<VaultProviderUiState>,
    selfHosted: List<VaultProviderUiState>
): Int {
    // Fixed items before sections: header (0), preferences (1), url bridge (2), baseline header (3)
    var index = 4
    val basePos = baseline.indexOfFirst { it.metadata.id == providerId }
    if (basePos >= 0) return index + basePos
    index += baseline.size + 1 // + extended header
    val extPos = extended.indexOfFirst { it.metadata.id == providerId }
    if (extPos >= 0) return index + extPos
    index += extended.size + 1 // + selfhosted header
    val selfPos = selfHosted.indexOfFirst { it.metadata.id == providerId }
    if (selfPos >= 0) return index + selfPos
    return -1
}

@Composable
private fun SectionTitle(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = SalviaMint,
        modifier = Modifier.padding(top = 6.dp)
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StudioPreferencesCard(
    settings: UserSettings,
    onLanguageChange: (AppLanguage) -> Unit,
    onThemeChange: (AppThemeMode) -> Unit,
    onQualityChange: (ImageQualityPreset) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(stringResource(R.string.vault_section_prefs), style = MaterialTheme.typography.titleMedium)

            // Instant Bilingual Language Switcher (FlowRow prevents clipping on narrow screens)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.vault_language), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = settings.language == AppLanguage.ENGLISH,
                        onClick = { onLanguageChange(AppLanguage.ENGLISH) },
                        label = { Text(stringResource(R.string.vault_lang_en)) },
                        leadingIcon = { Icon(Icons.Rounded.Translate, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("lang_chip_en")
                    )
                    FilterChip(
                        selected = settings.language == AppLanguage.PERSIAN,
                        onClick = { onLanguageChange(AppLanguage.PERSIAN) },
                        label = { Text(stringResource(R.string.vault_lang_fa)) },
                        leadingIcon = { Icon(Icons.Rounded.Translate, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.testTag("lang_chip_fa")
                    )
                }
            }

            // Theme Mode
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.vault_theme), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        AppThemeMode.DARK_STUDIO to R.string.vault_theme_dark,
                        AppThemeMode.LIGHT to R.string.vault_theme_light,
                        AppThemeMode.SYSTEM to R.string.vault_theme_system
                    ).forEach { (mode, res) ->
                        FilterChip(
                            selected = settings.themeMode == mode,
                            onClick = { onThemeChange(mode) },
                            label = { Text(stringResource(res)) }
                        )
                    }
                }
            }

            // Upload Resolution Preset
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(R.string.vault_quality), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        ImageQualityPreset.BALANCED_1024 to R.string.vault_quality_balanced,
                        ImageQualityPreset.ULTRA_1536 to R.string.vault_quality_ultra
                    ).forEach { (preset, res) ->
                        FilterChip(
                            selected = settings.qualityPreset == preset,
                            onClick = { onQualityChange(preset) },
                            label = { Text(stringResource(res)) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UrlBridgeCard(
    config: MediaUrlBridgeConfig,
    onSave: (MediaUrlBridgeConfig) -> Unit
) {
    var enabled by remember(config.enabled) { mutableStateOf(config.enabled) }
    var key by remember(config.imgBbApiKey) { mutableStateOf(config.imgBbApiKey) }
    var reveal by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, if (enabled) SalviaMint.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(stringResource(R.string.vault_bridge_title), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.vault_bridge_desc),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = enabled,
                    onCheckedChange = {
                        enabled = it
                        onSave(MediaUrlBridgeConfig(enabled = it, imgBbApiKey = key))
                    },
                    modifier = Modifier.testTag("bridge_enable_switch")
                )
            }
            AnimatedVisibility(visible = enabled) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = key,
                        onValueChange = { key = it },
                        label = { Text(stringResource(R.string.vault_bridge_key_label)) },
                        singleLine = true,
                        visualTransformation = if (reveal) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { reveal = !reveal }) {
                                Icon(
                                    if (reveal) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = null
                                )
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    )
                    Button(
                        onClick = { onSave(MediaUrlBridgeConfig(enabled = enabled, imgBbApiKey = key)) },
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = SalviaMint, contentColor = Color(0xFF042F2E)),
                        modifier = Modifier.height(52.dp)
                    ) {
                        Text(stringResource(R.string.vault_save_key))
                    }
                }
            }
        }
    }
}

@Composable
private fun ProviderVaultCard(
    state: VaultProviderUiState,
    language: AppLanguage,
    expanded: Boolean,
    onToggle: () -> Unit,
    onSave: (ProviderCredentials) -> Unit,
    onClear: () -> Unit,
    onPing: () -> Unit
) {
    val m = state.metadata
    val uriHandler = LocalUriHandler.current
    var apiKey by remember(state.credentials.apiKey) { mutableStateOf(state.credentials.apiKey) }
    var baseUrl by remember(state.credentials.baseUrl) { mutableStateOf(state.credentials.baseUrl) }
    var model by remember(state.credentials.modelOrSpace) { mutableStateOf(state.credentials.modelOrSpace) }
    var reveal by remember { mutableStateOf(false) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (expanded) SalviaMint.copy(alpha = 0.55f) else MaterialTheme.colorScheme.outline
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("vault_provider_${m.id}")
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onToggle)
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = when (m.category) {
                        ProviderCategory.SELF_HOSTED -> Icons.Rounded.Dns
                        ProviderCategory.CLOUD_EXTENDED -> Icons.Rounded.Hub
                        ProviderCategory.CLOUD_BASELINE -> Icons.Rounded.CloudQueue
                    },
                    contentDescription = null,
                    tint = SalviaMint,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = m.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (language == AppLanguage.PERSIAN) m.freeTierSummaryFa else m.freeTierSummaryEn,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                ReadinessChip(state = state.readiness)
                Icon(
                    if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                        .padding(bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (language == AppLanguage.PERSIAN) m.keyHintFa else m.keyHintEn,
                            style = MaterialTheme.typography.labelSmall,
                            color = ChampagneGold,
                            modifier = Modifier.weight(1f)
                        )
                        if (m.keyHelpUrl.startsWith("http")) {
                            TextButton(
                                onClick = { runCatching { uriHandler.openUri(m.keyHelpUrl) } },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Text(stringResource(R.string.vault_open_guide), style = MaterialTheme.typography.labelSmall)
                                Spacer(Modifier.width(4.dp))
                                Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp))
                            }
                        }
                    }

                    state.telemetry?.let { snap ->
                        if (snap.successCount > 0 || snap.failureCount > 0) {
                            Text(
                                text = stringResource(
                                    R.string.vault_telemetry_stats,
                                    formatLatency(snap.emaLatencyMs.toLong()),
                                    snap.successCount,
                                    snap.failureCount
                                ),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    OutlinedTextField(
                        value = apiKey,
                        onValueChange = { apiKey = it },
                        label = { Text(stringResource(R.string.vault_api_key_label)) },
                        singleLine = true,
                        visualTransformation = if (reveal) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(onClick = { reveal = !reveal }) {
                                Icon(
                                    if (reveal) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = null
                                )
                            }
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("key_input_${m.id}")
                    )

                    OutlinedTextField(
                        value = baseUrl,
                        onValueChange = { baseUrl = it },
                        label = { Text(stringResource(R.string.vault_base_url_label)) },
                        placeholder = { Text(m.defaultBaseUrl) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("url_input_${m.id}")
                    )

                    OutlinedTextField(
                        value = model,
                        onValueChange = { model = it },
                        label = { Text(stringResource(R.string.vault_model_label)) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )

                    state.pingResult?.let { ping ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = if (ping.reachable) SalviaEmerald.copy(alpha = 0.16f)
                            else MaterialTheme.colorScheme.error.copy(alpha = 0.14f)
                        ) {
                            Text(
                                text = if (ping.reachable) stringResource(R.string.vault_ping_ok, ping.latencyMs)
                                else stringResource(R.string.vault_ping_fail, ping.detail),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (ping.reachable) SalviaMint else MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }

                    @OptIn(ExperimentalLayoutApi::class)
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        itemVerticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { onSave(ProviderCredentials(apiKey, baseUrl, model)) },
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = SalviaMint, contentColor = Color(0xFF042F2E)),
                            modifier = Modifier.testTag("save_provider_${m.id}")
                        ) {
                            Text(stringResource(R.string.vault_save_key))
                        }
                        OutlinedButton(
                            onClick = {
                                onSave(ProviderCredentials(apiKey, baseUrl, model))
                                onPing()
                            },
                            enabled = !state.isPinging,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("ping_provider_${m.id}")
                        ) {
                            if (state.isPinging) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Text(stringResource(R.string.vault_test_ping))
                            }
                        }
                        TextButton(onClick = {
                            apiKey = ""
                            baseUrl = ""
                            model = ""
                            onClear()
                        }) {
                            Text(stringResource(R.string.vault_clear_key), color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }
    }
}
