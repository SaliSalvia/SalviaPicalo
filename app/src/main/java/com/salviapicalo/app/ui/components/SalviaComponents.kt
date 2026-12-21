package com.salviapicalo.app.ui.components

import android.content.Intent
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import com.salviapicalo.app.R
import com.salviapicalo.app.core.ReadinessState
import com.salviapicalo.app.ui.VaultProviderUiState
import com.salviapicalo.app.ui.theme.ChampagneGold
import com.salviapicalo.app.ui.theme.SalviaEmerald
import com.salviapicalo.app.ui.theme.SalviaMint
import com.salviapicalo.core.model.*
import java.io.File
import java.util.Locale

@Composable
fun SalviaShimmerScannerOverlay(
    stageLabel: String,
    activeProviderName: String?,
    isFailover: Boolean,
    modifier: Modifier = Modifier
) {
    val infinite = rememberInfiniteTransition(label = "scanner")
    val scanProgress by infinite.animateFloat(
        initialValue = -0.15f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "scanLine"
    )
    val pulse by infinite.animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background.copy(alpha = 0.84f)),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val y = size.height * scanProgress
            val bandHeight = size.height * 0.22f
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        SalviaMint.copy(alpha = 0.20f),
                        SalviaEmerald.copy(alpha = 0.08f),
                        Color.Transparent
                    ),
                    startY = y - bandHeight,
                    endY = y + bandHeight * 0.4f
                ),
                size = size
            )
            drawLine(
                brush = Brush.horizontalGradient(
                    listOf(Color.Transparent, SalviaMint, ChampagneGold, SalviaEmerald, Color.Transparent)
                ),
                start = Offset(0f, y),
                end = Offset(size.width, y),
                strokeWidth = 4f
            )
        }

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, SalviaMint.copy(alpha = 0.45f)),
            modifier = Modifier.padding(24.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator(
                    color = SalviaMint,
                    trackColor = MaterialTheme.colorScheme.outline,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(44.dp)
                )
                Text(
                    text = if (isFailover && !activeProviderName.isNullOrBlank()) {
                        stringResource(R.string.stage_failover, activeProviderName)
                    } else stageLabel,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = pulse)
                )
                if (!activeProviderName.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                    ) {
                        Text(
                            text = activeProviderName,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BeforeAfterComparisonView(
    beforePath: String,
    afterPath: String,
    modifier: Modifier = Modifier
) {
    var splitFraction by remember { mutableFloatStateOf(0.5f) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }

    // Keep physical LTR coordinate mapping inside the comparison frame even when UI is Persian RTL
    CompositionLocalProvider(
        androidx.compose.ui.platform.LocalLayoutDirection provides androidx.compose.ui.unit.LayoutDirection.Ltr
    ) {
        Box(
            modifier = modifier
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = {
                            scale = 1f
                            offset = Offset.Zero
                            splitFraction = 0.5f
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectTransformGestures { centroid, pan, zoom, _ ->
                        if (zoom != 1f || scale > 1.01f) {
                            val newScale = (scale * zoom).coerceIn(1f, 3.5f)
                            scale = newScale
                            offset = if (newScale > 1.01f) {
                                Offset(
                                    (offset.x + pan.x).coerceIn(-500f, 500f),
                                    (offset.y + pan.y).coerceIn(-500f, 500f)
                                )
                            } else Offset.Zero
                        } else if (pan.x != 0f) {
                            splitFraction = ((centroid.x) / size.width.toFloat()).coerceIn(0.04f, 0.96f)
                        }
                    }
                }
        ) {
            val imageModifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                }

            // After image (full background)
            AsyncImage(
                model = File(afterPath),
                contentDescription = stringResource(R.string.result_after),
                contentScale = ContentScale.Crop,
                modifier = imageModifier
            )

            // Before image clipped to left side of slider
            AsyncImage(
                model = File(beforePath),
                contentDescription = stringResource(R.string.result_before),
                contentScale = ContentScale.Crop,
                modifier = imageModifier.drawWithContent {
                    clipRect(right = size.width * splitFraction) {
                        this@drawWithContent.drawContent()
                    }
                }
            )

            // Divider hairline + handle with left/right chevrons
            Canvas(modifier = Modifier.fillMaxSize()) {
                val x = size.width * splitFraction
                val cy = size.height * 0.5f
                drawLine(
                    color = Color.White.copy(alpha = 0.92f),
                    start = Offset(x, 0f),
                    end = Offset(x, size.height),
                    strokeWidth = 3f
                )
                drawCircle(
                    color = Color(0xFF0A0D12).copy(alpha = 0.88f),
                    radius = 22.dp.toPx(),
                    center = Offset(x, cy)
                )
                drawCircle(
                    color = SalviaMint,
                    radius = 22.dp.toPx(),
                    center = Offset(x, cy),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx())
                )
                // Draw subtle left & right chevrons inside handle
                val d = 6.dp.toPx()
                val gap = 4.dp.toPx()
                drawLine(Color.White, Offset(x - gap, cy - d), Offset(x - gap - d, cy), strokeWidth = 2.2.dp.toPx())
                drawLine(Color.White, Offset(x - gap - d, cy), Offset(x - gap, cy + d), strokeWidth = 2.2.dp.toPx())
                drawLine(Color.White, Offset(x + gap, cy - d), Offset(x + gap + d, cy), strokeWidth = 2.2.dp.toPx())
                drawLine(Color.White, Offset(x + gap + d, cy), Offset(x + gap, cy + d), strokeWidth = 2.2.dp.toPx())
            }

            // Labels
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                OverlayBadge(text = stringResource(R.string.result_before))
                OverlayBadge(text = stringResource(R.string.result_after), accent = true)
            }
        }
    }
}

@Composable
private fun OverlayBadge(text: String, accent: Boolean = false) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (accent) SalviaMint.copy(alpha = 0.92f) else Color(0xAA0A0D12)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = if (accent) Color(0xFF042F2E) else Color.White,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun ResultComparisonDialog(
    record: GenerationRecordModel,
    onDismiss: () -> Unit,
    onSaveToGallery: () -> Unit,
    onDelete: (() -> Unit)? = null
) {
    val context = LocalContext.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
                .statusBarsPadding()
                .navigationBarsPadding(),
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.result_title),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "${record.providerName} • ${formatLatency(record.latencyMs)}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (onDelete != null) {
                            IconButton(
                                onClick = onDelete,
                                modifier = Modifier.testTag("dialog_delete_button")
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = stringResource(R.string.gallery_delete),
                                    tint = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("dialog_close_button")
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.result_close))
                        }
                    }
                }

                // AI Disclosure badges
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = stringResource(R.string.result_ai_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                    if (record.isSandboxMock) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = stringResource(R.string.result_sandbox_badge),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                BeforeAfterComparisonView(
                    beforePath = record.beforeImagePath,
                    afterPath = record.afterImagePath,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )

                Text(
                    text = stringResource(R.string.result_drag_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            runCatching {
                                val file = File(record.afterImagePath)
                                val uri = FileProvider.getUriForFile(
                                    context,
                                    "${context.packageName}.fileprovider",
                                    file
                                )
                                val share = Intent(Intent.ACTION_SEND).apply {
                                    type = "image/jpeg"
                                    putExtra(Intent.EXTRA_STREAM, uri)
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                context.startActivity(Intent.createChooser(share, null))
                            }
                        },
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("result_share_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.result_share))
                    }

                    Button(
                        onClick = onSaveToGallery,
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                            .testTag("result_save_button"),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SalviaMint,
                            contentColor = Color(0xFF042F2E)
                        )
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(stringResource(R.string.result_save))
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EngineSelectorBottomSheet(
    activeMode: GenerationMode,
    routingMode: RoutingMode,
    providers: List<VaultProviderUiState>,
    language: AppLanguage,
    onSelectRouting: (RoutingMode) -> Unit,
    onOpenVaultForProvider: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val capable = remember(providers, activeMode) {
        providers.filter { activeMode in it.metadata.capabilities }
    }
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        dragHandle = { BottomSheetDefaults.DragHandle() }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.router_sheet_title),
                style = MaterialTheme.typography.headlineSmall
            )

            // Auto Smart Router option
            val isAuto = routingMode is RoutingMode.AutoSmart
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (isAuto) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                else MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(
                    width = if (isAuto) 1.5.dp else 1.dp,
                    color = if (isAuto) SalviaMint else MaterialTheme.colorScheme.outline
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelectRouting(RoutingMode.AutoSmart) }
                    .testTag("select_auto_router")
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(SalviaMint, SalviaEmerald))),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Bolt, contentDescription = null, tint = Color(0xFF042F2E))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.router_auto_title),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = stringResource(R.string.router_auto_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (isAuto) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = SalviaMint)
                    }
                }
            }

            Text(
                text = stringResource(R.string.router_lock_section),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp)
            )

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(capable, key = { it.metadata.id }) { state ->
                    val lockedHere = routingMode.lockedProviderId == state.metadata.id
                    val m = state.metadata
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (lockedHere) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                        else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        border = BorderStroke(
                            if (lockedHere) 1.5.dp else 1.dp,
                            if (lockedHere) ChampagneGold else MaterialTheme.colorScheme.outline
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectRouting(RoutingMode.Locked(m.id)) }
                            .testTag("lock_provider_${m.id}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (lockedHere) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                                contentDescription = null,
                                tint = if (lockedHere) ChampagneGold else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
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
                            ReadinessChip(
                                state = state.readiness,
                                onClick = {
                                    if (state.readiness != ReadinessState.READY) {
                                        onDismiss()
                                        onOpenVaultForProvider(m.id)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ReadinessChip(state: ReadinessState, onClick: (() -> Unit)? = null) {
    val (labelRes, bg, fg) = when (state) {
        ReadinessState.READY -> Triple(R.string.router_badge_ready, SalviaEmerald.copy(alpha = 0.2f), SalviaMint)
        ReadinessState.NEEDS_KEY -> Triple(R.string.router_badge_needs_key, ChampagneGold.copy(alpha = 0.18f), ChampagneGold)
        ReadinessState.NEEDS_URL -> Triple(R.string.router_badge_needs_url, MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
        ReadinessState.NEEDS_BRIDGE -> Triple(R.string.router_badge_needs_bridge, ChampagneGold.copy(alpha = 0.18f), ChampagneGold)
    }
    Surface(
        shape = RoundedCornerShape(50),
        color = bg,
        modifier = if (onClick != null && state != ReadinessState.READY) {
            Modifier
                .minimumInteractiveComponentSize()
                .clickable(onClick = onClick)
        } else Modifier
    ) {
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

fun formatLatency(ms: Long): String {
    return if (ms < 1000L) "${ms}ms"
    else String.format(Locale.US, "%.1fs", ms / 1000.0)
}
