package com.sonususac.app.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.sonususac.app.audio.AudioMetadataTags
import com.sonususac.app.audio.ChannelOption
import com.sonususac.app.audio.ContainerFormat
import com.sonususac.app.audio.ConversionPhase
import com.sonususac.app.audio.EncodingCatalog
import com.sonususac.app.audio.EncodingSettings
import com.sonususac.app.audio.LoudnessTarget
import com.sonususac.app.audio.SampleRateOption
import com.sonususac.app.audio.TargetFormat
import com.sonususac.app.audio.XheAacEngine
import java.util.Locale
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConverterScreen(viewModel: ConverterViewModel) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    var showAboutDialog by remember { mutableStateOf(false) }
    var showStudioSheet by remember { mutableStateOf(false) }
    var editingTagsItemId by remember { mutableStateOf<String?>(null) }

    val mediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            uris.forEach { uri ->
                try {
                    context.contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: Exception) {
                }
            }
            viewModel.addAudioUris(uris)
        }
    }

    // Smooth horizontal slide transition between Main Screen and MediaInfo Screen
    AnimatedContent(
        targetState = state.activeMediaInfoPage,
        transitionSpec = {
            if (targetState != null) {
                (slideInHorizontally(initialOffsetX = { it / 2 }) + fadeIn(tween(220))) togetherWith
                    (slideOutHorizontally(targetOffsetX = { -it / 4 }) + fadeOut(tween(180)))
            } else {
                (slideInHorizontally(initialOffsetX = { -it / 4 }) + fadeIn(tween(220))) togetherWith
                    (slideOutHorizontally(targetOffsetX = { it / 2 }) + fadeOut(tween(180)))
            }
        },
        label = "screen_transition"
    ) { mediaInfoPage ->
        if (mediaInfoPage != null) {
            MediaInfoScreen(
                pageState = mediaInfoPage,
                onBack = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.closeMediaInfo()
                }
            )
            return@AnimatedContent
        }

        val readyCount = state.queue.count { it.status == JobStatus.READY || it.status == JobStatus.ERROR }
        val reencodeCount = state.queue.count { it.needsReencode(state.settings) }
        val colors = MaterialTheme.colorScheme

        Scaffold(
            containerColor = colors.surface,
            bottomBar = {
                FloatingDockedToolbar(
                    isRunning = state.isBatchRunning,
                    readyCount = readyCount,
                    reencodeCount = reencodeCount,
                    onAddMedia = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        mediaPicker.launch(arrayOf("audio/*", "video/*", "application/ogg", "*/*"))
                    },
                    onConvertOrReencode = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.convertOrReencodeAll()
                    },
                    onCancel = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        viewModel.cancelActiveConversion()
                    }
                )
            }
        ) { innerPadding ->
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .statusBarsPadding(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 1. Expressive Top Header
                item(key = "header") {
                    ExpressiveTopHeader(
                        activeFormatLabel = state.settings.format.shortLabel,
                        onAboutClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            showAboutDialog = true
                        }
                    )
                }

                // 2. Swipe-to-Dismiss Status Banner
                if (!state.statusBanner.isNullOrBlank()) {
                    item(key = "status_banner_${state.statusBannerId}") {
                        key(state.statusBannerId) {
                            SwipeableStatusBanner(
                                message = state.statusBanner!!,
                                onDismiss = {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    viewModel.dismissStatusBanner()
                                }
                            )
                        }
                    }
                }

                // 3. Compact Studio Preset Summary Card (taps open Bottom Sheet)
                item(key = "studio_summary") {
                    CompactStudioSummaryCard(
                        settings = state.settings,
                        onOpenStudio = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            showStudioSheet = true
                        },
                        onQuickSelectFormat = { fmt ->
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            viewModel.selectFormat(fmt)
                        }
                    )
                }

                // 4. Queue Header
                if (state.queue.isNotEmpty()) {
                    item(key = "queue_header") {
                        Text(
                            text = "Media Queue (${state.queue.size})",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                }

                // 5. Queue List
                if (state.queue.isEmpty()) {
                    item(key = "empty_queue") {
                        EmptyQueueCard(
                            onPickMedia = {
                                mediaPicker.launch(arrayOf("audio/*", "video/*", "application/ogg", "*/*"))
                            }
                        )
                    }
                } else {
                    items(state.queue, key = { it.id }) { item ->
                        CompactExpandableQueueCard(
                            item = item,
                            settings = state.settings,
                            activePlaybackKey = state.activePlaybackKey,
                            isPlaybackPaused = state.isPlaybackPaused,
                            isBatchRunning = state.isBatchRunning,
                            onToggleExpand = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.toggleItemExpanded(item.id)
                            },
                            onPlayInput = { viewModel.togglePlayInput(item.id) },
                            onPlayOutput = { viewModel.togglePlayOutput(item.id) },
                            onToggleAbCompare = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.toggleAbCompare(item.id)
                            },
                            onStopPlayback = { viewModel.stopPlayback() },
                            onSeekInput = { pos -> viewModel.seekInput(item.id, pos) },
                            onSeekOutput = { pos -> viewModel.seekOutput(item.id, pos) },
                            onOpenInputMediaInfo = { viewModel.openInputMediaInfo(item.id) },
                            onOpenOutputMediaInfo = { viewModel.openOutputMediaInfo(item.id) },
                            onSelectAudioTrack = { order ->
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                viewModel.selectAudioTrack(item.id, order)
                            },
                            onOpenTagEditor = { editingTagsItemId = item.id },
                            onConvert = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                viewModel.convertSingle(item.id)
                            },
                            onExtractAudio = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                viewModel.extractSingle(item.id)
                            },
                            onCancel = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                viewModel.cancelActiveConversion()
                            },
                            onSave = {
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                viewModel.saveItemToMusic(item.id)
                            },
                            onShare = {
                                viewModel.shareIntentFor(item.id)?.let { intent ->
                                    context.startActivity(Intent.createChooser(intent, "Share output"))
                                }
                            },
                            onRemove = { viewModel.removeItem(item.id) }
                        )
                    }
                }
            }
        }
    }

    // Collapsible Studio Settings Modal Bottom Sheet
    if (showStudioSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showStudioSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
        ) {
            EncodingStudioSheetContent(
                settings = state.settings,
                bitrateInputText = state.bitrateInputText,
                androidXheSupported = viewModel.androidXheAacCapability.isSupported,
                onSelectFormat = { fmt ->
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.selectFormat(fmt)
                },
                onSelectXheEngine = { eng ->
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    viewModel.selectXheAacEngine(eng)
                },
                onSelectPreset = { code -> viewModel.selectPresetCode(code) },
                onUpdateBitrateText = { viewModel.updateManualBitrateText(it) },
                onSelectSampleRate = { viewModel.selectSampleRate(it) },
                onSelectChannels = { viewModel.selectChannels(it) },
                onSelectContainer = { viewModel.selectContainer(it) },
                onSelectLoudness = { viewModel.selectLoudnessTarget(it) },
                onToggleTrimSilence = { viewModel.toggleTrimSilence() },
                onTogglePreserveMetadata = { viewModel.togglePreserveMetadata() },
                onDone = { showStudioSheet = false }
            )
        }
    }

    // Metadata Tags & Cover Art Editor Dialog
    val tagItem = editingTagsItemId?.let { id -> state.queue.firstOrNull { it.id == id } }
    if (tagItem != null) {
        MetadataTagEditorDialog(
            initialTags = tagItem.metadataTags,
            filename = tagItem.displayName,
            onDismiss = { editingTagsItemId = null },
            onSave = { updated ->
                viewModel.updateItemTags(tagItem.id, updated)
                editingTagsItemId = null
            }
        )
    }

    // About Encoders Dialog
    if (showAboutDialog) {
        AboutEncodersDialog(
            versions = viewModel.encoderVersions,
            onDismiss = { showAboutDialog = false }
        )
    }
}

@Composable
private fun ExpressiveTopHeader(
    activeFormatLabel: String,
    onAboutClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = colors.primaryContainer,
                modifier = Modifier.size(44.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.GraphicEq,
                        contentDescription = null,
                        tint = colors.onPrimaryContainer,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
            Text(
                text = "Sonus Encoder",
                style = MaterialTheme.typography.headlineSmall,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Surface(
                shape = CircleShape,
                color = colors.secondaryContainer
            ) {
                Text(
                    text = activeFormatLabel,
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
            FilledTonalIconButton(
                onClick = onAboutClick,
                modifier = Modifier.size(36.dp),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = colors.surfaceContainerHighest,
                    contentColor = colors.onSurfaceVariant
                )
            ) {
                Icon(Icons.Rounded.Info, contentDescription = "About encoders", modifier = Modifier.size(18.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SwipeableStatusBanner(
    message: String,
    onDismiss: () -> Unit
) {
    val semantic = LocalSonusSemanticColors.current
    val colors = MaterialTheme.colorScheme
    val isError = message.contains("failed", ignoreCase = true) ||
        message.contains("error", ignoreCase = true) ||
        message.contains("no longer", ignoreCase = true)

    val dismissState = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value == SwipeToDismissBoxValue.StartToEnd || value == SwipeToDismissBoxValue.EndToStart) {
                onDismiss()
                true
            } else {
                false
            }
        }
    )

    SwipeToDismissBox(
        state = dismissState,
        backgroundContent = {},
        content = {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (isError) colors.errorContainer else semantic.successContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = if (isError) colors.onErrorContainer else semantic.onSuccessContainer,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = if (isError) colors.onErrorContainer else semantic.onSuccessContainer,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(24.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Dismiss",
                            tint = if (isError) colors.onErrorContainer else semantic.onSuccessContainer,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    )
}

@Composable
private fun CompactStudioSummaryCard(
    settings: EncodingSettings,
    onOpenStudio: () -> Unit,
    onQuickSelectFormat: (TargetFormat) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val refCh = settings.channels.count ?: 2
    val targetKbps = EncodingCatalog.resolveTargetBitrateKbps(settings, refCh)
    val summaryText = when (settings.format) {
        TargetFormat.FLAC -> "FLAC Lossless · ${settings.sampleRate.label} · ${settings.channels.label} · .flac"
        else -> {
            val eng = if (EncodingCatalog.isAndroidNativeXheAac(settings)) "Android Native" else settings.format.shortLabel
            "$eng · $targetKbps kbps · ${settings.channels.label} · .${settings.container.extension}"
        }
    }
    val dspBadges = buildList {
        if (settings.loudnessTarget != LoudnessTarget.OFF) add(settings.loudnessTarget.shortLabel)
        if (settings.trimSilence) add("Silence Trim")
        if (settings.preserveMetadata) add("Keep Tags")
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = colors.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Active Output Profile",
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.primary
                    )
                    Text(
                        text = summaryText,
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (dspBadges.isNotEmpty()) {
                        Text(
                            text = dspBadges.joinToString(" · "),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                FilledTonalButton(
                    onClick = onOpenStudio,
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
                    shape = CircleShape
                ) {
                    Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Studio", style = MaterialTheme.typography.labelMedium)
                }
            }

            // Quick single-row scrollable codec chips (6 pure codecs — Extract Stream is kept separate!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                TargetFormat.entries.forEach { fmt ->
                    val selected = settings.format == fmt
                    val bg by animateColorAsState(
                        if (selected) colors.primary else colors.surfaceContainerHighest,
                        SonusMotion.ColorExpressive,
                        label = "fmt_bg"
                    )
                    val fg by animateColorAsState(
                        if (selected) colors.onPrimary else colors.onSurface,
                        SonusMotion.ColorExpressive,
                        label = "fmt_fg"
                    )
                    Surface(
                        shape = CircleShape,
                        color = bg,
                        modifier = Modifier.clickable { onQuickSelectFormat(fmt) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (selected) {
                                Icon(Icons.Rounded.Check, contentDescription = null, tint = fg, modifier = Modifier.size(13.dp))
                            }
                            Text(fmt.shortLabel, style = MaterialTheme.typography.labelMedium, color = fg)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyQueueCard(onPickMedia: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = colors.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onPickMedia)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 34.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = CircleShape,
                color = colors.primaryContainer,
                modifier = Modifier.size(52.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Rounded.AudioFile,
                        contentDescription = null,
                        tint = colors.onPrimaryContainer,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("Tap to load audio or video files", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                "MP4, MKV, MOV, TS, FLAC, WAV, Dolby AC-3/E-AC-3/TrueHD, DTS, MP3",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun CompactExpandableQueueCard(
    item: AudioQueueItem,
    settings: EncodingSettings,
    activePlaybackKey: String?,
    isPlaybackPaused: Boolean,
    isBatchRunning: Boolean,
    onToggleExpand: () -> Unit,
    onPlayInput: () -> Unit,
    onPlayOutput: () -> Unit,
    onToggleAbCompare: () -> Unit,
    onStopPlayback: () -> Unit,
    onSeekInput: (Long) -> Unit,
    onSeekOutput: (Long) -> Unit,
    onOpenInputMediaInfo: () -> Unit,
    onOpenOutputMediaInfo: () -> Unit,
    onSelectAudioTrack: (Int) -> Unit,
    onOpenTagEditor: () -> Unit,
    onConvert: () -> Unit,
    onExtractAudio: () -> Unit,
    onCancel: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit,
    onRemove: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val semantic = LocalSonusSemanticColors.current
    val isProcessing = item.status == JobStatus.PROCESSING
    val isInputPlaying = activePlaybackKey == "${item.id}:input" && !isPlaybackPaused
    val isOutputPlaying = activePlaybackKey == "${item.id}:output" && !isPlaybackPaused
    val isInputActive = activePlaybackKey == "${item.id}:input"
    val isOutputActive = activePlaybackKey == "${item.id}:output"

    val savingsPct = item.output?.let { out ->
        if (out.inputSizeBytes > 0L) {
            (((out.inputSizeBytes - out.outputSizeBytes) * 100.0) / out.inputSizeBytes).roundToInt()
        } else null
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = colors.surfaceContainerLow,
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(SonusMotion.ExpandExpressive)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // Compact 2-line Header Row (always visible; shows Input -> Output size when done)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onToggleExpand() },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.displayName,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val out = item.output
                    val subtitle = buildString {
                        append(formatBytes(item.sizeBytes))
                        if (out != null && item.status == JobStatus.COMPLETED) {
                            append(" → ")
                            append(formatBytes(out.outputSizeBytes))
                            if (savingsPct != null && savingsPct > 0) {
                                append(" (-$savingsPct%)")
                            }
                        } else {
                            append(" · ")
                            append(item.stageLabel)
                        }
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (item.status == JobStatus.COMPLETED) semantic.success else colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                // Quick Play button right on collapsed card
                FilledTonalIconButton(
                    onClick = { if (item.output != null) onPlayOutput() else onPlayInput() },
                    modifier = Modifier.size(34.dp)
                ) {
                    Icon(
                        imageVector = if (isOutputPlaying || isInputPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = "Quick Play",
                        modifier = Modifier.size(18.dp)
                    )
                }

                IconButton(onClick = onOpenInputMediaInfo, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.Info, contentDescription = "MediaInfo", modifier = Modifier.size(18.dp))
                }

                IconButton(onClick = onToggleExpand, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = if (item.isExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = if (item.isExpanded) "Collapse" else "Expand",
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Live Progress Section (visible whenever processing, even if collapsed)
            if (isProcessing) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (item.isExtractingTask) {
                            WavyProgressRow(
                                label = "Extracting Audio Stream (Lossless)",
                                percent = item.decodePercent,
                                isActive = item.decodePercent < 100,
                                isComplete = item.decodePercent >= 100
                            )
                        } else {
                            WavyProgressRow(
                                label = "Decoding Source Audio",
                                percent = item.decodePercent,
                                isActive = item.phase == ConversionPhase.DECODING,
                                isComplete = item.decodePercent >= 100
                            )
                            WavyProgressRow(
                                label = if (item.phase == ConversionPhase.PROCESSING_DSP) {
                                    "Applying DSP (Loudness / Silence Trim)"
                                } else {
                                    "Encoding ${item.activeFormatLabel ?: settings.format.shortLabel}"
                                },
                                percent = item.encodePercent,
                                isActive = item.phase == ConversionPhase.ENCODING || item.phase == ConversionPhase.PROCESSING_DSP,
                                isComplete = item.encodePercent >= 100
                            )
                        }

                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = onCancel) {
                                Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Cancel")
                            }
                        }
                    }
                }
            }

            if (item.status == JobStatus.ERROR && !item.errorMessage.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = item.errorMessage,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onErrorContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            // Expanded Details Section
            AnimatedVisibility(visible = item.isExpanded) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    // Multi-Track Audio Stream Picker (for multi-audio videos)
                    if (item.audioTracks.size > 1) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "Audio Track (${item.audioTracks.size} streams)",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                item.audioTracks.forEach { track ->
                                    val selected = item.processingOptions.selectedAudioStreamOrder == track.streamOrder
                                    Surface(
                                        shape = CircleShape,
                                        color = if (selected) colors.primaryContainer else colors.surfaceContainerHighest,
                                        modifier = Modifier.clickable { onSelectAudioTrack(track.streamOrder) }
                                    ) {
                                        Text(
                                            text = track.displayLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (selected) colors.onPrimaryContainer else colors.onSurface,
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Interactive Waveform Scrubber for Input
                    WaveformPlaybackBar(
                        label = "Input (A)",
                        peaks = item.waveformPeaks,
                        isActive = isInputActive,
                        isPlaying = isInputPlaying,
                        positionMs = item.inputPositionMs,
                        durationMs = item.inputDurationMs,
                        onTogglePlay = onPlayInput,
                        onStop = onStopPlayback,
                        onSeek = onSeekInput,
                        onOpenMediaInfo = onOpenInputMediaInfo
                    )

                    // Quick Tools Row: Tags | Standalone Extract Stream (for videos) | Remove
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalButton(
                            onClick = onOpenTagEditor,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            shape = CircleShape
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(5.dp))
                            Text(
                                if (item.metadataTags.hasAnyTag) "Edit Tags" else "Tags",
                                style = MaterialTheme.typography.labelMedium
                            )
                        }

                        if (item.isVideo) {
                            FilledTonalButton(
                                onClick = onExtractAudio,
                                enabled = !isBatchRunning,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                shape = CircleShape,
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = colors.secondaryContainer,
                                    contentColor = colors.onSecondaryContainer
                                )
                            ) {
                                Icon(Icons.Rounded.LibraryMusic, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(5.dp))
                                Text("Extract Stream", style = MaterialTheme.typography.labelMedium)
                            }
                        }

                        Spacer(Modifier.weight(1f))

                        IconButton(
                            onClick = onRemove,
                            enabled = !isProcessing,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "Remove",
                                tint = colors.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    // Primary Convert CTA
                    if (item.status == JobStatus.READY || item.status == JobStatus.ERROR) {
                        Button(
                            onClick = onConvert,
                            enabled = !isBatchRunning,
                            shape = CircleShape,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Convert to ${settings.format.shortLabel}")
                        }
                    }

                    // Completed Output Card with Compact A/B Toggle, Output Size, Waveform, Animated Save, Share, Re-encode
                    val out = item.output
                    if (item.status == JobStatus.COMPLETED && out != null) {
                        val abContainerColor by animateColorAsState(
                            targetValue = when {
                                isOutputActive -> colors.primary
                                isInputActive -> colors.tertiary
                                else -> colors.surfaceContainerHighest
                            },
                            animationSpec = SonusMotion.ColorExpressive,
                            label = "ab_bg"
                        )
                        val abContentColor by animateColorAsState(
                            targetValue = when {
                                isOutputActive -> colors.onPrimary
                                isInputActive -> colors.onTertiary
                                else -> colors.onSurfaceVariant
                            },
                            animationSpec = SonusMotion.ColorExpressive,
                            label = "ab_fg"
                        )

                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = colors.surfaceContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = out.outputFilename,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        val sizeAndSpec = buildString {
                                            append(formatBytes(out.outputSizeBytes))
                                            if (savingsPct != null && savingsPct > 0) {
                                                append(" (-$savingsPct%)")
                                            }
                                            append(" · ")
                                            append(out.encoderEngineLabel)
                                            if (out.resolvedSampleRateHz > 0) {
                                                append(" · ${out.resolvedSampleRateHz / 1000.0} kHz")
                                            }
                                            if (out.resolvedChannels > 0) {
                                                append(" · ${out.resolvedChannels}ch")
                                            }
                                        }
                                        Text(
                                            text = sizeAndSpec,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    // Compact color-shifting A/B toggle button
                                    Surface(
                                        shape = CircleShape,
                                        color = abContainerColor,
                                        modifier = Modifier
                                            .height(30.dp)
                                            .clickable(onClick = onToggleAbCompare)
                                    ) {
                                        Box(
                                            contentAlignment = Alignment.Center,
                                            modifier = Modifier.padding(horizontal = 11.dp)
                                        ) {
                                            Text(
                                                text = "A/B",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Bold,
                                                color = abContentColor
                                            )
                                        }
                                    }
                                }

                                if (out.exhaleStats.averageBitrateKbps != null || out.exhaleStats.integratedLoudnessLufs != null) {
                                    val statsLine = buildList {
                                        out.exhaleStats.averageBitrateKbps?.let { add(String.format(Locale.US, "Avg %.1f kbps", it)) }
                                        out.exhaleStats.integratedLoudnessLufs?.let { add(String.format(Locale.US, "%.1f LUFS", it)) }
                                        out.exhaleStats.samplePeakDbfs?.let { add(String.format(Locale.US, "Peak %.1f dBFS", it)) }
                                    }.joinToString(" · ")
                                    Text(
                                        text = statsLine,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = colors.onSurfaceVariant
                                    )
                                }

                                if (!item.savedLocation.isNullOrBlank()) {
                                    Text(
                                        text = "Saved to ${item.savedLocation}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = semantic.success
                                    )
                                }

                                WaveformPlaybackBar(
                                    label = "Output (B)",
                                    peaks = out.waveformPeaks.ifEmpty { item.waveformPeaks },
                                    isActive = isOutputActive,
                                    isPlaying = isOutputPlaying,
                                    positionMs = item.outputPositionMs,
                                    durationMs = item.outputDurationMs.takeIf { it > 0L } ?: item.inputDurationMs,
                                    onTogglePlay = onPlayOutput,
                                    onStop = onStopPlayback,
                                    onSeek = onSeekOutput,
                                    onOpenMediaInfo = onOpenOutputMediaInfo
                                )

                                // Action Row: Animated Save/Saving/Saved | Share | Re-encode
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    ProgressSaveButton(
                                        saveProgressPercent = item.saveProgressPercent,
                                        isSaved = !item.savedLocation.isNullOrBlank(),
                                        onClick = onSave
                                    )

                                    FilledTonalButton(
                                        onClick = onShare,
                                        shape = CircleShape,
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text("Share", style = MaterialTheme.typography.labelMedium)
                                    }

                                    FilledTonalButton(
                                        onClick = onConvert,
                                        enabled = !isBatchRunning,
                                        shape = CircleShape,
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(5.dp))
                                        Text("Re-encode", style = MaterialTheme.typography.labelMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Save button with live animated background progress fill:
 * Idle -> "Save" | In-progress -> "Saving XX%" with horizontal progress fill | Done -> "Saved"
 */
@Composable
private fun ProgressSaveButton(
    saveProgressPercent: Int?,
    isSaved: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val semantic = LocalSonusSemanticColors.current
    val isSaving = saveProgressPercent != null
    val progressFrac by animateFloatAsState(
        targetValue = (saveProgressPercent ?: 0).coerceIn(0, 100) / 100f,
        animationSpec = SonusMotion.ProgressSpring,
        label = "save_progress_frac"
    )
    val baseBg by animateColorAsState(
        targetValue = when {
            isSaving -> colors.primaryContainer
            isSaved -> semantic.successContainer
            else -> colors.primary
        },
        animationSpec = SonusMotion.ColorExpressive,
        label = "save_base_bg"
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            isSaving -> colors.onPrimaryContainer
            isSaved -> semantic.onSuccessContainer
            else -> colors.onPrimary
        },
        animationSpec = SonusMotion.ColorExpressive,
        label = "save_fg"
    )

    val progressFillColor = colors.primary.copy(alpha = 0.35f)
    Surface(
        shape = CircleShape,
        color = baseBg,
        modifier = Modifier
            .height(38.dp)
            .clip(CircleShape)
            .clickable(enabled = !isSaving, onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            if (isSaving) {
                Canvas(modifier = Modifier.matchParentSize()) {
                    drawRect(
                        color = progressFillColor,
                        size = Size(size.width * progressFrac.coerceAtLeast(0.06f), size.height)
                    )
                }
            }
            Row(
                modifier = Modifier
                    .padding(horizontal = 15.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = if (isSaved && !isSaving) Icons.Rounded.Check else Icons.Rounded.Download,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = when {
                        isSaving -> "Saving ${saveProgressPercent}%"
                        isSaved -> "Saved"
                        else -> "Save"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = contentColor,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun WaveformPlaybackBar(
    label: String,
    peaks: List<Float>,
    isActive: Boolean,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    onTogglePlay: () -> Unit,
    onStop: () -> Unit,
    onSeek: (Long) -> Unit,
    onOpenMediaInfo: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val safeDur = durationMs.coerceAtLeast(1000L)
    val progress = (positionMs.toFloat() / safeDur.toFloat()).coerceIn(0f, 1f)
    val bars = remember(peaks) {
        if (peaks.isNotEmpty()) peaks else List(36) { i -> 0.3f + ((i * 37) % 70) / 100f }
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.surfaceContainerHighest,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalIconButton(
                onClick = onTogglePlay,
                modifier = Modifier.size(34.dp),
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = if (isPlaying) colors.primary else colors.primaryContainer,
                    contentColor = if (isPlaying) colors.onPrimary else colors.onPrimaryContainer
                )
            ) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = "Play or pause $label",
                    modifier = Modifier.size(18.dp)
                )
            }

            if (isActive) {
                IconButton(onClick = onStop, modifier = Modifier.size(30.dp)) {
                    Icon(Icons.Rounded.Stop, contentDescription = "Stop", modifier = Modifier.size(16.dp))
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(label, style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant)
                    Text(
                        "${formatDuration(positionMs)} / ${formatDuration(safeDur)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant
                    )
                }

                // Interactive Amplitude Waveform Scrubber (tap or drag anywhere)
                val activeColor = colors.primary
                val inactiveColor = colors.onSurfaceVariant.copy(alpha = 0.28f)
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(24.dp)
                        .pointerInput(safeDur) {
                            detectTapGestures { offset ->
                                val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                onSeek((frac * safeDur).toLong())
                            }
                        }
                        .pointerInput(safeDur) {
                            detectHorizontalDragGestures { change, _ ->
                                change.consume()
                                val frac = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                onSeek((frac * safeDur).toLong())
                            }
                        }
                ) {
                    val count = bars.size
                    val gap = 2.dp.toPx()
                    val barW = ((size.width - gap * (count - 1)) / count).coerceAtLeast(2f)
                    val centerY = size.height / 2f
                    for (i in 0 until count) {
                        val barFrac = i.toFloat() / count.toFloat()
                        val h = (bars[i].coerceIn(0.18f, 1f) * size.height).coerceAtLeast(4f)
                        val x = i * (barW + gap)
                        drawRoundRect(
                            color = if (barFrac <= progress) activeColor else inactiveColor,
                            topLeft = Offset(x, centerY - h / 2f),
                            size = Size(barW, h),
                            cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                        )
                    }
                }
            }

            Surface(
                shape = CircleShape,
                color = colors.tertiaryContainer,
                modifier = Modifier.clickable(onClick = onOpenMediaInfo)
            ) {
                Text(
                    text = "Info",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.onTertiaryContainer,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EncodingStudioSheetContent(
    settings: EncodingSettings,
    bitrateInputText: String,
    androidXheSupported: Boolean,
    onSelectFormat: (TargetFormat) -> Unit,
    onSelectXheEngine: (XheAacEngine) -> Unit,
    onSelectPreset: (String) -> Unit,
    onUpdateBitrateText: (String) -> Unit,
    onSelectSampleRate: (SampleRateOption) -> Unit,
    onSelectChannels: (ChannelOption) -> Unit,
    onSelectContainer: (ContainerFormat) -> Unit,
    onSelectLoudness: (LoudnessTarget) -> Unit,
    onToggleTrimSilence: () -> Unit,
    onTogglePreserveMetadata: () -> Unit,
    onDone: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val isLossless = settings.format.isLossless
    val presets = EncodingCatalog.presetsFor(settings)
    val allowedRates = EncodingCatalog.sampleRatesFor(settings)
    val allowedChannels = EncodingCatalog.channelsFor(settings)
    val allowedContainers = EncodingCatalog.containersFor(settings.format)
    val refCh = settings.channels.count ?: 2

    // Compute channel-scaled chip bitrates and deduplicate identical effective values
    val scaledPresetChips = remember(presets, refCh, settings.format, settings.xheAacEngine) {
        val seen = HashSet<Int>()
        presets.mapNotNull { preset ->
            val effectiveKbps = EncodingCatalog.effectiveBitrateKbps(
                preset.stereoKbps,
                refCh,
                settings.format,
                settings.xheAacEngine
            )
            if (seen.add(effectiveKbps)) preset to effectiveKbps else null
        }
    }
    val selectedEffectiveKbps = EncodingCatalog.resolveTargetBitrateKbps(settings, refCh)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(bottom = 28.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Encoding Studio", style = MaterialTheme.typography.titleLarge)
            Button(
                onClick = onDone,
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
            ) {
                Text("Done", style = MaterialTheme.typography.labelMedium)
            }
        }

        // Target Codec Selector (6 codecs; Extract Stream is separate on video cards)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Target Codec", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                TargetFormat.entries.forEach { fmt ->
                    val sel = settings.format == fmt
                    Surface(
                        shape = CircleShape,
                        color = if (sel) colors.primary else colors.surfaceContainerHighest,
                        modifier = Modifier.clickable { onSelectFormat(fmt) }
                    ) {
                        Text(
                            fmt.shortLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (sel) colors.onPrimary else colors.onSurface,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }
            Text(settings.format.description, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
        }

        // xHE-AAC Engine Switcher
        if (settings.format == TargetFormat.XHE_AAC) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("xHE-AAC Encoder Engine", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    XheAacEngine.entries.forEach { eng ->
                        val sel = settings.xheAacEngine == eng
                        Surface(
                            shape = CircleShape,
                            color = if (sel) colors.secondaryContainer else colors.surfaceContainerHighest,
                            modifier = Modifier
                                .weight(1f)
                                .clickable { onSelectXheEngine(eng) }
                        ) {
                            Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(vertical = 9.dp)) {
                                Text(
                                    eng.shortLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (sel) colors.onSecondaryContainer else colors.onSurface
                                )
                            }
                        }
                    }
                }
                Text(
                    if (EncodingCatalog.isAndroidNativeXheAac(settings)) {
                        if (androidXheSupported) {
                            "Android MediaCodec xHE-AAC available · 12–400 kbps, 44.1 / 48 kHz, Mono or Stereo."
                        } else {
                            "Android 15+ native xHE-AAC encoder not detected on this device; exhale v1.2.2 works universally."
                        }
                    } else {
                        "Embedded C++17 exhale v1.2.2 eSBR encoder · Works on all Android 8+ devices, supports Mono & Stereo."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
        }

        // Channels (placed before Bitrate so changing Mono/Stereo/5.1 immediately shows updated bitrate chips below!)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Channels", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
            val maxStereoOnly = settings.format == TargetFormat.XHE_AAC || settings.format == TargetFormat.MP3
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                allowedChannels.forEach { ch ->
                    val sel = settings.channels == ch
                    val chipLabel = if (ch == ChannelOption.AUTO && maxStereoOnly) {
                        "Auto (Max Stereo)"
                    } else {
                        ch.label
                    }
                    Surface(
                        shape = CircleShape,
                        color = if (sel) colors.primaryContainer else colors.surfaceContainerHighest,
                        modifier = Modifier.clickable { onSelectChannels(ch) }
                    ) {
                        Text(
                            chipLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (sel) colors.onPrimaryContainer else colors.onSurface,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }
            }
            if (settings.format == TargetFormat.XHE_AAC && settings.xheAacEngine == XheAacEngine.EXHALE) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.secondaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = colors.onSecondaryContainer,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            "Exhale v1.2.2 cannot encode multichannel audio with eSBR. Please use USAC for 5.1 encoding.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSecondaryContainer
                        )
                    }
                }
            }
        }

        // Channel-Aware Bitrate Controls (for lossy formats)
        if (!isLossless) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Target Bitrate", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                        val range = EncodingCatalog.bitrateRangeFor(settings.format, refCh, settings.xheAacEngine)
                        Text(
                            "${settings.channels.label} range: ${range.first}–${range.last} kbps",
                            style = MaterialTheme.typography.labelSmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                    if (EncodingCatalog.supportsCustomBitrate(settings)) {
                        OutlinedTextField(
                            value = bitrateInputText,
                            onValueChange = onUpdateBitrateText,
                            suffix = { Text("kbps") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.width(126.dp)
                        )
                    } else {
                        Text(
                            "$selectedEffectiveKbps kbps",
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.primary
                        )
                    }
                }

                // Channel-reactive bitrate preset chips!
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    scaledPresetChips.forEach { (preset, effectiveKbps) ->
                        val sel = settings.customBitrateKbps == null &&
                            (settings.presetCode == preset.code || selectedEffectiveKbps == effectiveKbps)
                        Surface(
                            shape = CircleShape,
                            color = if (sel) colors.primary else colors.surfaceContainerHighest,
                            modifier = Modifier.clickable { onSelectPreset(preset.code) }
                        ) {
                            Text(
                                text = "${effectiveKbps}k",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (sel) colors.onPrimary else colors.onSurface,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                }

                Text(
                    EncodingCatalog.explainBitrate(settings, refCh),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
        }

        // Sample Rate
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Sample Rate", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                allowedRates.forEach { sr ->
                    val sel = settings.sampleRate == sr
                    Surface(
                        shape = CircleShape,
                        color = if (sel) colors.primaryContainer else colors.surfaceContainerHighest,
                        modifier = Modifier.clickable { onSelectSampleRate(sr) }
                    ) {
                        Text(
                            sr.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (sel) colors.onPrimaryContainer else colors.onSurface,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }

        // Container
        if (allowedContainers.size > 1) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Container", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    allowedContainers.forEach { cont ->
                        val sel = settings.container == cont
                        Surface(
                            shape = CircleShape,
                            color = if (sel) colors.secondaryContainer else colors.surfaceContainerHighest,
                            modifier = Modifier.clickable { onSelectContainer(cont) }
                        ) {
                            Text(
                                ".${cont.extension}",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (sel) colors.onSecondaryContainer else colors.onSurface,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }
        }

        HorizontalDivider(color = colors.outlineVariant.copy(alpha = 0.4f))

        // Loudness Normalization (EBU R128 / LUFS)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Loudness Normalization (EBU R128)", style = MaterialTheme.typography.labelLarge, color = colors.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                LoudnessTarget.entries.forEach { target ->
                    val sel = settings.loudnessTarget == target
                    Surface(
                        shape = CircleShape,
                        color = if (sel) colors.tertiaryContainer else colors.surfaceContainerHighest,
                        modifier = Modifier.clickable { onSelectLoudness(target) }
                    ) {
                        Text(
                            target.shortLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (sel) colors.onTertiaryContainer else colors.onSurface,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        )
                    }
                }
            }
        }

        // Silence Trim & Preserve Metadata Toggles
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Trim Leading & Trailing Silence", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Removes dead air below -50 dBFS with 40ms safety padding",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
            Switch(checked = settings.trimSilence, onCheckedChange = { onToggleTrimSilence() })
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Preserve Metadata & Cover Art", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Copies Title, Artist, Album, Year, Genre & Cover Art to .m4a / .mp3 / .flac outputs",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
            Switch(checked = settings.preserveMetadata, onCheckedChange = { onTogglePreserveMetadata() })
        }
    }
}

@Composable
private fun MetadataTagEditorDialog(
    initialTags: AudioMetadataTags,
    filename: String,
    onDismiss: () -> Unit,
    onSave: (AudioMetadataTags) -> Unit
) {
    var title by remember(initialTags) { mutableStateOf(initialTags.title) }
    var artist by remember(initialTags) { mutableStateOf(initialTags.artist) }
    var album by remember(initialTags) { mutableStateOf(initialTags.album) }
    var year by remember(initialTags) { mutableStateOf(initialTags.year) }
    var genre by remember(initialTags) { mutableStateOf(initialTags.genre) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Metadata Tags") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = filename + if (initialTags.hasCoverArt) " · Embedded cover art preserved" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = artist, onValueChange = { artist = it }, label = { Text("Artist") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(value = album, onValueChange = { album = it }, label = { Text("Album") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = year, onValueChange = { year = it }, label = { Text("Year") }, singleLine = true, modifier = Modifier.weight(1f))
                    OutlinedTextField(value = genre, onValueChange = { genre = it }, label = { Text("Genre") }, singleLine = true, modifier = Modifier.weight(1f))
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        initialTags.copy(
                            title = title.trim(),
                            artist = artist.trim(),
                            album = album.trim(),
                            year = year.trim(),
                            genre = genre.trim()
                        )
                    )
                }
            ) {
                Text("Save Tags")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun FloatingDockedToolbar(
    isRunning: Boolean,
    readyCount: Int,
    reencodeCount: Int,
    onAddMedia: () -> Unit,
    onConvertOrReencode: () -> Unit,
    onCancel: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val isReencodeAction = readyCount == 0 && reencodeCount > 0
    val actionEnabled = readyCount > 0 || reencodeCount > 0

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = CircleShape,
            color = colors.surfaceContainerHigh,
            shadowElevation = 8.dp
        ) {
            Row(
                modifier = Modifier.padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(
                    onClick = onAddMedia,
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Add Media")
                }

                if (isRunning) {
                    Button(
                        onClick = onCancel,
                        shape = CircleShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.error,
                            contentColor = colors.onError
                        ),
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Cancel")
                    }
                } else {
                    Button(
                        onClick = onConvertOrReencode,
                        enabled = actionEnabled,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp)
                    ) {
                        Icon(
                            imageVector = if (isReencodeAction) Icons.Rounded.Refresh else Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            when {
                                readyCount > 1 -> "Convert ($readyCount)"
                                readyCount == 1 -> "Convert"
                                reencodeCount > 1 -> "Re-encode ($reencodeCount)"
                                reencodeCount == 1 -> "Re-encode"
                                else -> "Convert"
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WavyProgressRow(
    label: String,
    percent: Int,
    isActive: Boolean,
    isComplete: Boolean
) {
    val colors = MaterialTheme.colorScheme
    val semantic = LocalSonusSemanticColors.current
    val clamped = percent.coerceIn(0, 100)
    val animatedFraction by animateFloatAsState(clamped / 100f, SonusMotion.ProgressSpring, label = "wavy_frac")
    val isWaving = isActive && clamped in 1..99
    val phase = if (isWaving) {
        val transition = rememberInfiniteTransition(label = "wave")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart),
            label = "wave_phase"
        ).value
    } else 0f

    val activeColor = when {
        isComplete -> semantic.success
        isActive -> colors.primary
        else -> colors.outlineVariant
    }

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = colors.onSurface)
            Text("$clamped%", style = MaterialTheme.typography.labelSmall, color = activeColor)
        }
        Canvas(modifier = Modifier.fillMaxWidth().height(12.dp)) {
            val cy = size.height / 2f
            val activeEnd = size.width * animatedFraction
            drawLine(
                color = colors.surfaceContainerHighest,
                start = Offset(0f, cy),
                end = Offset(size.width, cy),
                strokeWidth = 3.5.dp.toPx(),
                cap = StrokeCap.Round
            )
            if (activeEnd > 2f) {
                val path = Path()
                if (!isWaving) {
                    path.moveTo(0f, cy)
                    path.lineTo(activeEnd, cy)
                } else {
                    val wl = 22.dp.toPx()
                    val amp = 2.5.dp.toPx()
                    var x = 0f
                    var first = true
                    while (x <= activeEnd) {
                        val y = cy + sin((x / wl) * 2f * PI.toFloat() - phase) * amp
                        if (first) {
                            path.moveTo(x, y)
                            first = false
                        } else {
                            path.lineTo(x, y)
                        }
                        x += 4f
                    }
                }
                drawPath(
                    path = path,
                    color = activeColor,
                    style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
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
    val nativeXheSubtitle = if (versions.androidXheAacCapability.isSupported) {
        "HE-AAC v2 (SBR+PS), FLAC & Native xHE-AAC (${versions.androidXheAacCapability.codecName})"
    } else {
        "HE-AAC v2 (SBR+PS) & FLAC · Native xHE-AAC needs Android 15+"
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.primaryContainer,
                    modifier = Modifier.size(40.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            tint = colors.onPrimaryContainer,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Column {
                    Text(
                        "Sonus Encoder",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                    )
                    Text(
                        "v1.1 · On-Device Studio · arm64-v8a",
                        style = MaterialTheme.typography.labelSmall,
                        color = colors.onSurfaceVariant
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "100% offline audio & video-stream encoding studio with lossless stream extraction and native MediaInfo inspection.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )

                AboutSectionHeader("Audio Encoders")
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        AboutLibraryRow(
                            name = "exhale v1.2.2",
                            releaseDate = "Dec 20, 2025",
                            role = "xHE-AAC (eSBR) & MPEG-D USAC",
                            runtimeVersion = versions.exhaleVersion
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            color = colors.outlineVariant.copy(alpha = 0.45f)
                        )
                        AboutLibraryRow(
                            name = "libopus 1.6.1",
                            releaseDate = "Jan 14, 2026",
                            role = "Opus VBR (RFC 6716 / 7845)",
                            runtimeVersion = versions.opusVersion
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            color = colors.outlineVariant.copy(alpha = 0.45f)
                        )
                        AboutLibraryRow(
                            name = "LAME 4.0",
                            releaseDate = "Jul 11, 2026",
                            role = "MPEG-1/2 Layer III MP3 CBR",
                            runtimeVersion = versions.lameVersion
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            color = colors.outlineVariant.copy(alpha = 0.45f)
                        )
                        AboutLibraryRow(
                            name = "Android MediaCodec",
                            releaseDate = "Oct 2024",
                            role = nativeXheSubtitle
                        )
                    }
                }

                AboutSectionHeader("Decoders & Inspection")
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        AboutLibraryRow(
                            name = "AndroidX Media3 1.9.0",
                            releaseDate = "Dec 17, 2025",
                            role = "ExoPlayer Playback & Container Demuxers"
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            color = colors.outlineVariant.copy(alpha = 0.45f)
                        )
                        AboutLibraryRow(
                            name = "Jellyfin FFmpeg 1.9.0+1",
                            releaseDate = "Dec 29, 2025",
                            role = "Dolby AC-3/E-AC-3, DTS, TrueHD & FLAC Decode",
                            runtimeVersion = versions.ffmpegVersion
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            color = colors.outlineVariant.copy(alpha = 0.45f)
                        )
                        AboutLibraryRow(
                            name = "MediaInfoLib v26.10",
                            releaseDate = "Oct 6, 2026",
                            role = "Container & Bitstream Metadata Inspector",
                            runtimeVersion = versions.mediaInfoVersion
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(horizontal = 12.dp),
                            color = colors.outlineVariant.copy(alpha = 0.45f)
                        )
                        AboutLibraryRow(
                            name = "ZenLib v0.4.41",
                            releaseDate = "Apr 5, 2023",
                            role = "MediaInfo Core Utility Library"
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = onDismiss, shape = CircleShape) { Text("Close") }
        }
    )
}

@Composable
private fun AboutSectionHeader(title: String) {
    Text(
        text = title.uppercase(Locale.US),
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 4.dp)
    )
}

@Composable
private fun AboutLibraryRow(
    name: String,
    releaseDate: String,
    role: String,
    runtimeVersion: String? = null
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = name,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = colors.surfaceContainerHighest
            ) {
                Text(
                    text = releaseDate,
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                )
            }
        }
        Text(
            text = role,
            style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant
        )
        if (!runtimeVersion.isNullOrBlank()) {
            Text(
                text = runtimeVersion,
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                color = colors.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val hrs = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hrs > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format(Locale.US, "%d:%02d", mins, secs)
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    return String.format(Locale.US, "%.2f MB", kb / 1024.0)
}
