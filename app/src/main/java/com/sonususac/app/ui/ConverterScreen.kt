package com.sonususac.app.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SaveAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FabPosition
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonususac.app.audio.ChannelOption
import com.sonususac.app.audio.ContainerFormat
import com.sonususac.app.audio.ConversionPhase
import com.sonususac.app.audio.EncodingCatalog
import com.sonususac.app.audio.EncodingSettings
import com.sonususac.app.audio.SampleRateOption
import com.sonususac.app.audio.TargetFormat
import java.util.Locale
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

@Composable
fun ConverterScreen(viewModel: ConverterViewModel) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    var showAboutDialog by remember { mutableStateOf(false) }

    val filePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.addAudioUris(uris)
        }
    }

    val openAudioPicker = {
        filePicker.launch(
            arrayOf(
                "audio/*",
                "audio/mpeg",
                "audio/flac",
                "audio/x-flac",
                "audio/wav",
                "audio/x-wav",
                "audio/ogg",
                "audio/mp4"
            )
        )
    }

    val actionableCount = state.queue.count {
        it.status == JobStatus.READY || it.status == JobStatus.ERROR
    }

    if (showAboutDialog) {
        AboutEncodersDialog(
            versions = viewModel.encoderVersions,
            onDismiss = { showAboutDialog = false }
        )
    }

    Scaffold(
        containerColor = colors.surface,
        topBar = {
            ExpressiveTopHeader(
                formatBadge = state.settings.format.shortLabel,
                onOpenAbout = { showAboutDialog = true }
            )
        },
        floatingActionButtonPosition = FabPosition.Center,
        floatingActionButton = {
            ExpressiveFloatingToolbar(
                actionableCount = actionableCount,
                isBatchRunning = state.isBatchRunning,
                onAddAudio = openAudioPicker,
                onConvertAll = viewModel::convertAllReady
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = innerPadding.calculateTopPadding()),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 6.dp,
                bottom = 120.dp
            ),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (state.statusBanner != null) {
                item(key = "banner_${state.statusBannerId}") {
                    SwipeableStatusBanner(
                        bannerId = state.statusBannerId,
                        message = state.statusBanner ?: "",
                        onDismiss = viewModel::dismissStatusBanner
                    )
                }
            }

            // Expressive Encoding Settings Surface
            item {
                EncodingSettingsCard(
                    settings = state.settings,
                    bitrateInputText = state.bitrateInputText,
                    disabled = state.isBatchRunning,
                    onSelectFormat = viewModel::selectFormat,
                    onSelectPreset = viewModel::selectPresetCode,
                    onBitrateTextChanged = viewModel::updateManualBitrateText,
                    onSelectSampleRate = viewModel::selectSampleRate,
                    onSelectChannels = viewModel::selectChannels,
                    onSelectContainer = viewModel::selectContainer,
                    onReset = viewModel::resetSettings
                )
            }

            // Expressive Queue Section Header
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Conversion Queue",
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.onSurface
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Surface(
                            color = colors.secondaryContainer,
                            shape = CircleShape
                        ) {
                            Text(
                                text = "${state.queue.size}",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                            )
                        }
                    }
                    if (state.isBatchRunning) {
                        Surface(
                            color = colors.primaryContainer,
                            shape = CircleShape
                        ) {
                            Text(
                                text = "Encoding",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            if (state.queue.isEmpty()) {
                item {
                    Surface(
                        color = colors.surfaceContainerLow,
                        shape = RoundedCornerShape(28.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(28.dp))
                            .clickable(onClick = openAudioPicker)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp, horizontal = 24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Surface(
                                color = colors.primaryContainer,
                                shape = RoundedCornerShape(20.dp),
                                modifier = Modifier.size(60.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.AudioFile,
                                        contentDescription = null,
                                        tint = colors.onPrimaryContainer,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = "Tap to load audio files",
                                style = MaterialTheme.typography.titleMedium,
                                color = colors.onSurface
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Supports MP3, FLAC, WAV, OGG, Opus, and M4A. Decodes via MediaCodec and encodes 100% offline with native exhale v1.2.2 + libopus 1.6.1.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }
                }
            } else {
                items(state.queue, key = { it.id }) { item ->
                    val isPlayingInput = state.activePlaybackKey == "${item.id}:input"
                    val isPlayingOutput = state.activePlaybackKey == "${item.id}:output"
                    QueueItemCard(
                        item = item,
                        disabled = state.isBatchRunning,
                        isPlayingInput = isPlayingInput,
                        isPlayingOutput = isPlayingOutput,
                        onConvert = { viewModel.convertSingle(item.id) },
                        onRemove = { viewModel.removeItem(item.id) },
                        onTogglePlayInput = { viewModel.togglePlayInput(item.id) },
                        onTogglePlayOutput = { viewModel.togglePlayOutput(item.id) },
                        onSave = { viewModel.saveItemToMusic(item.id) },
                        onShare = {
                            viewModel.shareIntentFor(item.id)?.let { shareIntent ->
                                context.startActivity(
                                    Intent.createChooser(shareIntent, "Share encoded audio")
                                )
                            }
                        }
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableStatusBanner(
    bannerId: Long,
    message: String,
    onDismiss: () -> Unit
) {
    val semantic = LocalSonusSemanticColors.current
    key(bannerId) {
        val dismissState = rememberSwipeToDismissBoxState(
            confirmValueChange = { value ->
                if (value != SwipeToDismissBoxValue.Settled) {
                    onDismiss()
                    true
                } else {
                    false
                }
            }
        )

        SwipeToDismissBox(
            state = dismissState,
            enableDismissFromStartToEnd = true,
            enableDismissFromEndToStart = true,
            backgroundContent = {
                Box(modifier = Modifier.fillMaxSize())
            }
        ) {
            Surface(
                color = semantic.successContainer,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = semantic.success,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = semantic.onSuccessContainer,
                        modifier = Modifier.weight(1f),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Dismiss message",
                            tint = semantic.onSuccessContainer,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ExpressiveTopHeader(
    formatBadge: String,
    onOpenAbout: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = colors.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                Surface(
                    color = colors.primaryContainer,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.size(42.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = colors.onPrimaryContainer,
                            modifier = Modifier.size(23.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = "Sonus Encoder",
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = colors.tertiaryContainer,
                    shape = CircleShape
                ) {
                    Text(
                        text = formatBadge,
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.onTertiaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
                FilledTonalIconButton(
                    onClick = onOpenAbout,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = colors.surfaceContainerHighest,
                        contentColor = colors.onSurfaceVariant
                    ),
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = "About encoder versions",
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AboutEncodersDialog(
    versions: EncoderVersionInfo,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = colors.surfaceContainerHigh,
        icon = {
            Surface(
                color = colors.primaryContainer,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.size(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = colors.onPrimaryContainer,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        },
        title = {
            Text(
                text = "About Sonus Encoder",
                style = MaterialTheme.typography.headlineSmall,
                color = colors.onSurface
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "100% on-device native audio encoding engine built with C++11 NDK.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )

                AboutCodecCard(
                    title = "xHE-AAC v3 (eSBR)",
                    version = versions.exhaleVersion,
                    detail = "ISO/IEC 23003-3 Extended HE-AAC v3 with eSBR · Codec ID mp4a.40.42 (AOT 42) · .m4a / .mp4"
                )
                AboutCodecCard(
                    title = "MPEG-D USAC",
                    version = versions.exhaleVersion,
                    detail = "ISO/IEC 23003-3 full-bandwidth USAC core (no SBR) · Codec ID mp4a.40.42 (AOT 42) · .m4a / .mp4"
                )
                AboutCodecCard(
                    title = "Opus",
                    version = versions.opusVersion,
                    detail = "RFC 6716 / RFC 7845 hybrid SILK + CELT · VBR Complexity 10 (6–510 kbps) · .opus / .ogg"
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                shape = CircleShape
            ) {
                Text("Close", style = MaterialTheme.typography.labelLarge)
            }
        }
    )
}

@Composable
private fun AboutCodecCard(
    title: String,
    version: String,
    detail: String
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = colors.surfaceContainerLow,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface
            )
            Text(
                text = version,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = colors.primary
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
        }
    }
}

/**
 * Material 3 Expressive floating docked toolbar containing tactile pill actions
 * for picking audio and triggering batch conversion.
 */
@Composable
private fun ExpressiveFloatingToolbar(
    actionableCount: Int,
    isBatchRunning: Boolean,
    onAddAudio: () -> Unit,
    onConvertAll: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = colors.surfaceContainerHighest,
        shape = CircleShape,
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
        modifier = Modifier
            .navigationBarsPadding()
            .padding(horizontal = 16.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilledTonalButton(
                onClick = onAddAudio,
                enabled = !isBatchRunning,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = colors.secondaryContainer,
                    contentColor = colors.onSecondaryContainer
                )
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = "Add audio files",
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Add Audio",
                    style = MaterialTheme.typography.labelLarge
                )
            }

            Button(
                onClick = onConvertAll,
                enabled = actionableCount > 0 && !isBatchRunning,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary,
                    disabledContainerColor = colors.surfaceContainerHigh,
                    disabledContentColor = colors.onSurfaceVariant
                )
            ) {
                if (isBatchRunning) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = colors.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Encoding...",
                        style = MaterialTheme.typography.labelLarge
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (actionableCount > 0) "Convert ($actionableCount)" else "Convert",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EncodingSettingsCard(
    settings: EncodingSettings,
    bitrateInputText: String,
    disabled: Boolean,
    onSelectFormat: (TargetFormat) -> Unit,
    onSelectPreset: (String) -> Unit,
    onBitrateTextChanged: (String) -> Unit,
    onSelectSampleRate: (SampleRateOption) -> Unit,
    onSelectChannels: (ChannelOption) -> Unit,
    onSelectContainer: (ContainerFormat) -> Unit,
    onReset: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val presets = EncodingCatalog.presetsFor(settings.format)
    val activePreset = EncodingCatalog.presetForCode(settings.format, settings.presetCode)
    val activeIndex = presets.indexOfFirst { it.code == activePreset.code }.coerceAtLeast(0)
    val refChannels = settings.channels.count ?: 2
    val minKbps = if (settings.format == TargetFormat.OPUS) {
        EncodingCatalog.OPUS_MIN_KBPS
    } else {
        EncodingCatalog.effectiveBitrateKbps(presets.first().stereoKbps, refChannels, settings.format)
    }
    val maxKbps = if (settings.format == TargetFormat.OPUS) {
        EncodingCatalog.OPUS_MAX_KBPS
    } else {
        EncodingCatalog.effectiveBitrateKbps(presets.last().stereoKbps, refChannels, settings.format)
    }
    val allowedSampleRates = EncodingCatalog.sampleRatesFor(settings.format)
    val allowedContainers = EncodingCatalog.containersFor(settings.format)
    val effectiveTargetKbps = EncodingCatalog.resolveTargetBitrateKbps(settings, refChannels)
    val bitrateExplanation = EncodingCatalog.explainBitrate(settings, refChannels)
    var showBitrateGuide by remember { mutableStateOf(false) }

    val chevronRotation by animateFloatAsState(
        targetValue = if (showBitrateGuide) 180f else 0f,
        animationSpec = SonusMotion.RotationExpressive,
        label = "bitrate_guide_chevron"
    )

    Surface(
        color = colors.surfaceContainerLow,
        shape = RoundedCornerShape(28.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = colors.secondaryContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Tune,
                                contentDescription = null,
                                tint = colors.onSecondaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Encoding Studio",
                        style = MaterialTheme.typography.titleLarge,
                        color = colors.onSurface
                    )
                }
                TextButton(
                    onClick = onReset,
                    enabled = !disabled,
                    shape = CircleShape
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Reset settings",
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Reset", style = MaterialTheme.typography.labelMedium)
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Material 3 Expressive Connected Button Group for Target Format
            Text(
                text = "Target Codec",
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface
            )
            Spacer(modifier = Modifier.height(8.dp))
            ExpressiveConnectedGroup(
                items = TargetFormat.entries,
                selectedIndex = TargetFormat.entries.indexOf(settings.format).coerceAtLeast(0),
                labelFor = { it.shortLabel },
                enabled = !disabled,
                onSelect = onSelectFormat
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = settings.format.description,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )

            Spacer(modifier = Modifier.height(18.dp))

            // Target Bitrate Section (manual pill input + tactile slider + morphing presets)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Target Bitrate",
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.onSurface
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (settings.format == TargetFormat.OPUS) {
                            "libopus 1.6.1 VBR ($minKbps–$maxKbps kbps)"
                        } else {
                            "Preset ${activePreset.code.uppercase(Locale.US)} ($minKbps–$maxKbps kbps)"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = bitrateInputText,
                        onValueChange = onBitrateTextChanged,
                        enabled = !disabled,
                        singleLine = true,
                        shape = RoundedCornerShape(18.dp),
                        textStyle = MaterialTheme.typography.labelLarge.copy(
                            fontFamily = FontFamily.Monospace
                        ),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedContainerColor = colors.surfaceContainerLowest,
                            unfocusedContainerColor = colors.surfaceContainerLowest,
                            focusedBorderColor = colors.primary,
                            unfocusedBorderColor = colors.outlineVariant
                        ),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.width(92.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "kbps",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant
                    )
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            Slider(
                value = activeIndex.toFloat(),
                onValueChange = { idx ->
                    val clamped = idx.roundToInt().coerceIn(0, presets.lastIndex)
                    onSelectPreset(presets[clamped].code)
                },
                valueRange = 0f..presets.lastIndex.toFloat(),
                steps = (presets.size - 2).coerceAtLeast(0),
                enabled = !disabled,
                colors = SliderDefaults.colors(
                    thumbColor = colors.primary,
                    activeTrackColor = colors.primary,
                    inactiveTrackColor = colors.surfaceContainerHighest,
                    activeTickColor = colors.onPrimary.copy(alpha = 0.6f),
                    inactiveTickColor = colors.onSurfaceVariant.copy(alpha = 0.35f)
                )
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                presets.forEach { preset ->
                    val selected = settings.customBitrateKbps == null && preset.code == activePreset.code
                    val eff = EncodingCatalog.effectiveBitrateKbps(preset.stereoKbps, refChannels, settings.format)
                    ExpressiveMorphTile(
                        label = "${eff}k",
                        selected = selected,
                        enabled = !disabled,
                        usePrimaryFill = true,
                        onClick = { onSelectPreset(preset.code) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Expressive Bitrate Explanation & Spring-Expandable Bitrate Guide
            Surface(
                color = colors.surfaceContainer,
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text(
                        text = bitrateExplanation,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = colors.onSurface
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(CircleShape)
                            .background(colors.secondaryContainer.copy(alpha = 0.7f))
                            .clickable { showBitrateGuide = !showBitrateGuide }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (showBitrateGuide) {
                                "Hide ${settings.format.shortLabel} Bitrate Guide"
                            } else {
                                "Explore all ${settings.format.shortLabel} bitrate tiers"
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSecondaryContainer
                        )
                        Icon(
                            imageVector = Icons.Rounded.ExpandMore,
                            contentDescription = null,
                            tint = colors.onSecondaryContainer,
                            modifier = Modifier
                                .size(18.dp)
                                .graphicsLayer { rotationZ = chevronRotation }
                        )
                    }

                    AnimatedVisibility(
                        visible = showBitrateGuide,
                        enter = expandVertically(animationSpec = SonusMotion.ExpandExpressive) + fadeIn(),
                        exit = shrinkVertically(animationSpec = SonusMotion.ExpandExpressive) + fadeOut()
                    ) {
                        Column(
                            modifier = Modifier.padding(top = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            presets.forEach { preset ->
                                val isCurrent = settings.customBitrateKbps == null && preset.code == activePreset.code
                                val eff = EncodingCatalog.effectiveBitrateKbps(
                                    preset.stereoKbps,
                                    refChannels,
                                    settings.format
                                )
                                val rowBg by animateColorAsState(
                                    targetValue = if (isCurrent) colors.primaryContainer else Color.Transparent,
                                    animationSpec = SonusMotion.ColorExpressive,
                                    label = "guide_row_bg"
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(rowBg)
                                        .clickable(enabled = !disabled) { onSelectPreset(preset.code) }
                                        .padding(horizontal = 10.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Text(
                                        text = "${eff}k",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = if (isCurrent) colors.onPrimaryContainer else colors.primary,
                                        modifier = Modifier.width(44.dp)
                                    )
                                    Text(
                                        text = preset.profileNote,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (isCurrent) colors.onPrimaryContainer else colors.onSurfaceVariant,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Sample Rate
            Text(
                text = "Sample Rate",
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface
            )
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                allowedSampleRates.forEach { opt ->
                    val label = if (opt == SampleRateOption.AUTO && settings.format == TargetFormat.OPUS) {
                        "Auto (48 kHz)"
                    } else if (opt == SampleRateOption.AUTO) {
                        "Auto (Match Source)"
                    } else {
                        opt.label
                    }
                    ExpressiveMorphTile(
                        label = label,
                        selected = settings.sampleRate == opt,
                        enabled = !disabled,
                        usePrimaryFill = false,
                        onClick = { onSelectSampleRate(opt) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Channel Configuration
            Text(
                text = "Channel Configuration",
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface
            )
            Spacer(modifier = Modifier.height(8.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ChannelOption.entries.forEach { opt ->
                    ExpressiveMorphTile(
                        label = opt.label,
                        selected = settings.channels == opt,
                        enabled = !disabled,
                        usePrimaryFill = false,
                        onClick = { onSelectChannels(opt) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Output Container (Connected Group)
            Text(
                text = "Output Container",
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface
            )
            Spacer(modifier = Modifier.height(8.dp))
            ExpressiveConnectedGroup(
                items = allowedContainers,
                selectedIndex = allowedContainers.indexOf(settings.container).coerceAtLeast(0),
                labelFor = { ".${it.extension.uppercase(Locale.US)}" },
                enabled = !disabled,
                onSelect = onSelectContainer
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Expressive Output Specification Tonal Strip
            Surface(
                color = colors.tertiaryContainer.copy(alpha = 0.55f),
                shape = RoundedCornerShape(20.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SpecReadoutRow(
                        label = "Codec ID",
                        value = if (settings.format == TargetFormat.OPUS) {
                            "opus (libopus 1.6.1)"
                        } else {
                            "mp4a.40.42 (AOT 42)"
                        }
                    )
                    HorizontalDivider(color = colors.onTertiaryContainer.copy(alpha = 0.12f))
                    SpecReadoutRow(
                        label = "Effective Target",
                        value = if (settings.format == TargetFormat.OPUS) {
                            "$effectiveTargetKbps kbps · VBR C10"
                        } else {
                            "$effectiveTargetKbps kbps · Preset ${activePreset.code.uppercase(Locale.US)}"
                        }
                    )
                    HorizontalDivider(color = colors.onTertiaryContainer.copy(alpha = 0.12f))
                    SpecReadoutRow(
                        label = "Resampling",
                        value = "${
                            if (settings.sampleRate == SampleRateOption.AUTO && settings.format == TargetFormat.OPUS) {
                                "Auto (48 kHz)"
                            } else if (settings.sampleRate == SampleRateOption.AUTO) {
                                "Match Source"
                            } else {
                                settings.sampleRate.label
                            }
                        } · ${settings.channels.label}"
                    )
                }
            }
        }
    }
}

/**
 * Material 3 Expressive Connected Button Group: outer edges use generous pill radii,
 * inner edges use tight 6.dp seams, and the active item spring-morphs into a full pill.
 */
@Composable
private fun <T> ExpressiveConnectedGroup(
    items: List<T>,
    selectedIndex: Int,
    labelFor: (T) -> String,
    enabled: Boolean,
    onSelect: (T) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        items.forEachIndexed { index, item ->
            val selected = index == selectedIndex
            val isFirst = index == 0
            val isLast = index == items.lastIndex

            val startRadius by animateDpAsState(
                targetValue = if (selected || isFirst) 24.dp else 6.dp,
                animationSpec = SonusMotion.SpatialExpressive,
                label = "connected_start_$index"
            )
            val endRadius by animateDpAsState(
                targetValue = if (selected || isLast) 24.dp else 6.dp,
                animationSpec = SonusMotion.SpatialExpressive,
                label = "connected_end_$index"
            )
            val containerColor by animateColorAsState(
                targetValue = if (selected) colors.primary else colors.surfaceContainerHighest,
                animationSpec = SonusMotion.ColorExpressive,
                label = "connected_bg_$index"
            )
            val contentColor by animateColorAsState(
                targetValue = if (selected) colors.onPrimary else colors.onSurface,
                animationSpec = SonusMotion.ColorExpressive,
                label = "connected_fg_$index"
            )

            val shape = RoundedCornerShape(
                topStart = startRadius,
                bottomStart = startRadius,
                topEnd = endRadius,
                bottomEnd = endRadius
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(shape)
                    .background(containerColor)
                    .clickable(enabled = enabled) { onSelect(item) }
                    .padding(vertical = 12.dp, horizontal = 6.dp),
                contentAlignment = Alignment.Center
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    if (selected) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = contentColor,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                    }
                    Text(
                        text = labelFor(item),
                        style = MaterialTheme.typography.labelMedium,
                        fontSize = 12.sp,
                        color = contentColor,
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Material 3 Expressive Morphing Selection Tile: smoothly morphs corner radius
 * from 14.dp rounded rectangle to 24.dp pill via spring physics when selected.
 */
@Composable
private fun ExpressiveMorphTile(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    usePrimaryFill: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val cornerRadius by animateDpAsState(
        targetValue = if (selected) 24.dp else 14.dp,
        animationSpec = SonusMotion.SpatialFast,
        label = "morph_tile_radius"
    )
    val bgColor by animateColorAsState(
        targetValue = when {
            selected && usePrimaryFill -> colors.primary
            selected -> colors.secondaryContainer
            else -> colors.surfaceContainerHighest
        },
        animationSpec = SonusMotion.ColorExpressive,
        label = "morph_tile_bg"
    )
    val fgColor by animateColorAsState(
        targetValue = when {
            selected && usePrimaryFill -> colors.onPrimary
            selected -> colors.onSecondaryContainer
            else -> colors.onSurface
        },
        animationSpec = SonusMotion.ColorExpressive,
        label = "morph_tile_fg"
    )

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(bgColor)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (selected) {
                Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    tint = fgColor,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = fgColor
            )
        }
    }
}

@Composable
private fun SpecReadoutRow(label: String, value: String) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = colors.onTertiaryContainer.copy(alpha = 0.8f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = colors.onTertiaryContainer
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QueueItemCard(
    item: AudioQueueItem,
    disabled: Boolean,
    isPlayingInput: Boolean,
    isPlayingOutput: Boolean,
    onConvert: () -> Unit,
    onRemove: () -> Unit,
    onTogglePlayInput: () -> Unit,
    onTogglePlayOutput: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val semantic = LocalSonusSemanticColors.current

    Surface(
        color = colors.surfaceContainerLow,
        shape = RoundedCornerShape(26.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.displayName,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "${formatBytes(item.sizeBytes)} · ${item.stageLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                FilledTonalIconButton(
                    onClick = onRemove,
                    enabled = !disabled,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = colors.surfaceContainerHighest,
                        contentColor = colors.onSurfaceVariant
                    ),
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Remove ${item.displayName}",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            // Live Moving Material 3 Expressive Wavy Progress Bars (Decoding + Encoding)
            if (item.status == JobStatus.PROCESSING) {
                val formatName = item.activeFormatLabel ?: "Audio"
                val decodeDone = item.decodePercent >= 100 ||
                    item.phase == ConversionPhase.ENCODING ||
                    item.phase == ConversionPhase.INSPECTING
                val encodeDone = item.encodePercent >= 100 ||
                    item.phase == ConversionPhase.INSPECTING

                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    color = colors.surfaceContainer,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        StageProgressRow(
                            label = if (decodeDone) "Decoded PCM" else "Decoding Audio",
                            percent = if (decodeDone) 100 else item.decodePercent.coerceIn(0, 100),
                            isActive = item.phase == ConversionPhase.DECODING,
                            isComplete = decodeDone
                        )
                        StageProgressRow(
                            label = when {
                                item.phase == ConversionPhase.DECODING -> "Encoding $formatName (Queued)"
                                item.phase == ConversionPhase.INSPECTING -> "Verifying Bitstream"
                                else -> "Encoding $formatName"
                            },
                            percent = if (encodeDone) 100 else item.encodePercent.coerceIn(0, 100),
                            isActive = item.phase == ConversionPhase.ENCODING || item.phase == ConversionPhase.INSPECTING,
                            isComplete = encodeDone
                        )
                    }
                }
            }

            if (item.status == JobStatus.ERROR && item.errorMessage != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = colors.errorContainer,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = colors.onErrorContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = item.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onErrorContainer
                        )
                    }
                }
            }

            if (item.status == JobStatus.READY || item.status == JobStatus.ERROR) {
                Spacer(modifier = Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onConvert,
                        enabled = !disabled,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primary,
                            contentColor = colors.onPrimary
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Bolt,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (item.status == JobStatus.ERROR) "Retry" else "Convert",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    PlaybackPillButton(
                        label = if (isPlayingInput) "Stop Input" else "Play Input",
                        isPlaying = isPlayingInput,
                        onClick = onTogglePlayInput
                    )
                }
            }

            if (item.status == JobStatus.COMPLETED && item.output != null) {
                val out = item.output
                val savingsPct = if (out.inputSizeBytes > 0) {
                    ((1.0 - out.outputSizeBytes.toDouble() / out.inputSizeBytes.toDouble()) * 100.0)
                        .roundToInt()
                } else {
                    0
                }

                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    color = colors.surfaceContainer,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = null,
                                    tint = semantic.success,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = out.outputFilename,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = colors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.width(8.dp))
                            Surface(
                                color = semantic.successContainer,
                                shape = CircleShape
                            ) {
                                Text(
                                    text = "${formatBytes(out.outputSizeBytes)} · ${if (savingsPct >= 0) "-$savingsPct%" else "+${-savingsPct}%"}",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = semantic.onSuccessContainer,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                                )
                            }
                        }

                        Text(
                            text = buildString {
                                append("Codec: ${out.inspection.codecString}")
                                if (out.inspection.isUsacVerified) {
                                    append(" (AOT 42 verified)")
                                } else if (out.inspection.isOpusVerified) {
                                    append(" (${out.inspection.opusVendor ?: "libopus 1.6.1"} verified)")
                                }
                                append(" · ${out.resolvedSampleRateHz / 1000.0} kHz · ${out.resolvedChannels}ch")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant
                        )

                        val metrics = buildList {
                            out.exhaleStats.averageBitrateKbps?.let {
                                add(String.format(Locale.US, "Avg %.1f kbps", it))
                            }
                            out.exhaleStats.integratedLoudnessLufs?.let {
                                add(String.format(Locale.US, "%.1f LUFS", it))
                            }
                            out.exhaleStats.samplePeakDbfs?.let {
                                add(String.format(Locale.US, "Peak %.1f dBFS", it))
                            }
                        }
                        if (metrics.isNotEmpty()) {
                            Text(
                                text = metrics.joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }
                }

                // Input vs Output A/B Playback Row
                Spacer(modifier = Modifier.height(12.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PlaybackPillButton(
                        label = if (isPlayingInput) "Stop Input" else "Play Input",
                        isPlaying = isPlayingInput,
                        onClick = onTogglePlayInput
                    )
                    PlaybackPillButton(
                        label = if (isPlayingOutput) "Stop Output" else "Play Output",
                        isPlaying = isPlayingOutput,
                        onClick = onTogglePlayOutput
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onSave,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primary,
                            contentColor = colors.onPrimary
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SaveAlt,
                            contentDescription = "Save to Music",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (item.savedLocation != null) "Saved" else "Save to Music",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    FilledTonalButton(
                        onClick = onShare,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 10.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = colors.secondaryContainer,
                            contentColor = colors.onSecondaryContainer
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = "Share file",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Share",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaybackPillButton(
    label: String,
    isPlaying: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val containerColor by animateColorAsState(
        targetValue = if (isPlaying) colors.tertiaryContainer else colors.surfaceContainerHighest,
        animationSpec = SonusMotion.ColorExpressive,
        label = "playback_pill_bg"
    )
    val contentColor by animateColorAsState(
        targetValue = if (isPlaying) colors.onTertiaryContainer else colors.onSurface,
        animationSpec = SonusMotion.ColorExpressive,
        label = "playback_pill_fg"
    )
    FilledTonalButton(
        onClick = onClick,
        shape = CircleShape,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        colors = ButtonDefaults.filledTonalButtonColors(
            containerColor = containerColor,
            contentColor = contentColor
        )
    ) {
        Icon(
            imageVector = if (isPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
            contentDescription = label,
            modifier = Modifier.size(17.dp)
        )
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge
        )
    }
}

@Composable
private fun StageProgressRow(
    label: String,
    percent: Int,
    isActive: Boolean,
    isComplete: Boolean
) {
    val colors = MaterialTheme.colorScheme
    val semantic = LocalSonusSemanticColors.current
    val clamped = percent.coerceIn(0, 100)
    val animatedProgress by animateFloatAsState(
        targetValue = clamped / 100f,
        animationSpec = SonusMotion.ProgressSpring,
        label = "stage_progress_$label"
    )
    val activeColor by animateColorAsState(
        targetValue = when {
            isComplete -> semantic.success
            isActive -> colors.primary
            else -> colors.outlineVariant
        },
        animationSpec = SonusMotion.ColorExpressive,
        label = "stage_color_$label"
    )

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f)
            ) {
                if (isComplete) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = semantic.success,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (isActive || isComplete) colors.onSurface else colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "$clamped%",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = when {
                    isComplete -> semantic.success
                    isActive -> colors.primary
                    else -> colors.onSurfaceVariant
                }
            )
        }
        ExpressiveWavyProgressIndicator(
            progress = animatedProgress,
            isWaving = isActive && clamped in 1..99,
            activeColor = activeColor,
            trackColor = colors.surfaceContainerHighest,
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
        )
    }
}

/**
 * Material 3 Expressive Wavy Linear Progress Indicator:
 * Renders an animated sinusoidal active wave while encoding/decoding, smoothly
 * flattens on completion, with M3 Expressive track gap and end stop-indicator dot.
 */
@Composable
private fun ExpressiveWavyProgressIndicator(
    progress: Float,
    isWaving: Boolean,
    activeColor: Color,
    trackColor: Color,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "expressive_wave")
    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1050, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )
    val waveAmplitudeFactor by animateFloatAsState(
        targetValue = if (isWaving) 1f else 0f,
        animationSpec = SonusMotion.ProgressSpring,
        label = "wave_amplitude"
    )

    Canvas(modifier = modifier) {
        val clamped = progress.coerceIn(0f, 1f)
        val strokePx = 4.dp.toPx()
        val halfStroke = strokePx / 2f
        val centerY = size.height / 2f
        val usableWidth = (size.width - strokePx).coerceAtLeast(1f)
        val activeEndX = halfStroke + usableWidth * clamped
        val gapPx = 7.dp.toPx()
        val inactiveStartX = if (clamped > 0.005f) activeEndX + gapPx else halfStroke
        val trackEndX = size.width - halfStroke

        // 1. Inactive rounded track
        if (inactiveStartX < trackEndX) {
            drawLine(
                color = trackColor,
                start = Offset(inactiveStartX, centerY),
                end = Offset(trackEndX, centerY),
                strokeWidth = strokePx,
                cap = StrokeCap.Round
            )
        }

        // 2. M3 Expressive stop indicator dot at track end when incomplete
        if (clamped < 0.985f) {
            drawCircle(
                color = activeColor,
                radius = strokePx * 0.45f,
                center = Offset(trackEndX, centerY)
            )
        }

        // 3. Active sinusoidal wave (or crisp straight line at 100% / idle)
        if (clamped > 0.005f) {
            val amplitudePx = 2.8.dp.toPx() * waveAmplitudeFactor
            val wavelengthPx = 22.dp.toPx()
            if (amplitudePx < 0.15f) {
                drawLine(
                    color = activeColor,
                    start = Offset(halfStroke, centerY),
                    end = Offset(activeEndX, centerY),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round
                )
            } else {
                val path = Path()
                val stepPx = 2.5f
                var x = halfStroke
                var started = false
                while (x <= activeEndX) {
                    val angle = ((x - halfStroke) / wavelengthPx) * (2.0 * PI).toFloat() - wavePhase
                    // Smooth taper near the leading edge so stroke cap stays clean
                    val edgeDist = (activeEndX - x).coerceAtLeast(0f)
                    val taper = (edgeDist / (wavelengthPx * 0.35f)).coerceIn(0f, 1f)
                    val y = centerY + sin(angle.toDouble()).toFloat() * amplitudePx * taper
                    if (!started) {
                        path.moveTo(x, y)
                        started = true
                    } else {
                        path.lineTo(x, y)
                    }
                    x += stepPx
                }
                path.lineTo(activeEndX, centerY)
                drawPath(
                    path = path,
                    color = activeColor,
                    style = Stroke(
                        width = strokePx,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round
                    )
                )
            }
        }
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
    return String.format(Locale.US, "%.2f MB", kb / 1024.0)
}
