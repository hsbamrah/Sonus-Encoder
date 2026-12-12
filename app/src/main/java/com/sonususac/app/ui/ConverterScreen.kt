package com.sonususac.app.ui

import android.Manifest
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.mimeTypes
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.sonususac.app.audio.AudioMetadataTags
import com.sonususac.app.audio.ChannelOption
import com.sonususac.app.audio.ConversionPhase
import com.sonususac.app.audio.EncodingCatalog
import com.sonususac.app.audio.EncodingSettings
import com.sonususac.app.audio.ExhaleIndepPeriod
import com.sonususac.app.audio.HeAacProfileOption
import com.sonususac.app.audio.MediaCodecBitrateMode
import com.sonususac.app.audio.Mp3LowpassOption
import com.sonususac.app.audio.Mp3RateMode
import com.sonususac.app.audio.Mp3StereoMode
import com.sonususac.app.audio.OpusApplication
import com.sonususac.app.audio.OpusBandwidth
import com.sonususac.app.audio.OpusFrameDuration
import com.sonususac.app.audio.OpusRateMode
import com.sonususac.app.audio.OpusSignalHint
import com.sonususac.app.audio.SampleRateOption
import com.sonususac.app.audio.TargetFormat
import com.sonususac.app.audio.XheAacEngine
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

private enum class SonusNavTab(
    val label: String,
    val icon: ImageVector
) {
    ENCODE("Encode", Icons.Rounded.GraphicEq),
    OUTPUT("Output", Icons.Rounded.LibraryMusic),
    EXTRACT("Extract", Icons.Rounded.ContentCut),
    COMPARE("Compare", Icons.Rounded.Headphones),
    SETTINGS("Settings", Icons.Rounded.Settings)
}

private data class LibraryCredit(
    val name: String,
    val version: String,
    val releaseDate: String,
    val role: String
)

private data class ChangelogRelease(
    val version: String,
    val date: String,
    val headline: String,
    val highlights: List<String>
)

private val SONUS_CHANGELOG = listOf(
    ChangelogRelease(
        version = "v1.6.0",
        date = "Dec 11, 2026",
        headline = "Full Advanced Codec Controls, Smooth Scrolling & Lifecycle Polish",
        highlights = listOf(
            "Added collapsible Advanced Options across all 6 codecs: full libopus 1.6.1 controls (VBR/CVBR/CBR, Audio/VoIP/Low-Delay, Music/Voice signal, Complexity 0–10, 2.5–60 ms frames, Max Bandwidth, DTX & VorbisComment cover art), LAME 4.0 MP3 (CBR/VBR V0–V9/ABR, Stereo mode, Algorithm Quality, Lowpass & ID3v2 cover art), exhale Noise Filling & Sync Frame interval, Android xHE-AAC bitrate mode & loudness metadata, HE-AAC v2/v1/AAC-LC profile, and FLAC compression levels 0–8.",
            "Eliminated scrolling jitter by pausing idle 120Hz canvas loops, reusing drawing paths, and composing only the active pager tab while preserving per-tab scroll position.",
            "Updated status-bar Live Updates icon to crisp plain percentage text without a surrounding box.",
            "Made the bottom Encode button background fill track 0–100% individually for Decoding and Encoding.",
            "Automatically cancels active tasks and clears foreground notifications when closing the app completely."
        )
    ),
    ChangelogRelease(
        version = "v1.5",
        date = "Dec 10, 2026",
        headline = "5-Tab Navigation, Merged Encode, Atom Inspector & Playback/Extraction Fixes",
        highlights = listOf(
            "Fixed Input playback across mono, stereo, surround, and 4K MKV/MP4 files (added 1ch/2ch identity mixing matrices, disabled video renderers, and added URI fallback).",
            "Merged Media + Format onto one clean single-file Encode page with an Encoding Done popup featuring one-tap Re-encode.",
            "5 focused bottom navigation destinations: Encode, Output, Extract, Compare, and Settings with full Android Back Gesture navigation.",
            "Added streaming zero-OOM Atom Inspector (ISO BMFF boxes, AOT 42 ESDS, Ogg Opus pages, FLAC, Dolby, Matroska) right alongside MediaInfo.",
            "Accelerated lossless audio extraction 5x–20x via native C++ MediaExtractor packet copy and fixed fast-running seconds on laced MKV streams."
        )
    ),
    ChangelogRelease(
        version = "v1.4",
        date = "Dec 10, 2026",
        headline = "Soft Expressive M3E Architecture",
        highlights = listOf(
            "Soft Expressive M3E grouped cards (22dp outer / 8dp inner) with calm tonal hierarchy.",
            "Dedicated Extract and full-screen Compare A/B listening decks."
        )
    ),
    ChangelogRelease(
        version = "v1.3",
        date = "Dec 10, 2026",
        headline = "Seamless A/B, Dolby Seek & USAC 5.1 Fixes",
        highlights = listOf(
            "Dual lockstep-synchronized ExoPlayers for instant zero-gap A/B switching.",
            "Frame-aligned AC-3 / E-AC-3 syncframe seeking and ITU-R BS.775 5.1 USAC playback.",
            "Unified Settings hub with Light/Dark/System themes, Dynamic Color, 4 palettes, Changelog, and About."
        )
    ),
    ChangelogRelease(
        version = "v1.2",
        date = "Dec 10, 2026",
        headline = "Material 3 Expressive & Android 17 Live Updates",
        highlights = listOf(
            "Material 3 Expressive wavy scrubbing bars and Android 16/17 Live Updates progress notifications.",
            "Removed 24 kHz and 32 kHz from AAC and USAC encoders."
        )
    ),
    ChangelogRelease(
        version = "v1.1",
        date = "Dec 9, 2026",
        headline = "LAME 4.0, DRC Bypass & arm64-v8a Focus",
        highlights = listOf(
            "Upgraded MP3 encoder to LAME 4.0, disabled MPEG-D DRC attenuation, instant cache purge on delete, and arm64-v8a-only builds."
        )
    ),
    ChangelogRelease(
        version = "v1.0",
        date = "Dec 8, 2026",
        headline = "Initial Release",
        highlights = listOf(
            "On-device Android Jetpack Compose audio converter with exhale v1.2.2, libopus 1.6.1, MediaInfoLib v26.10, and A/B playback."
        )
    )
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ConverterScreen(
    viewModel: ConverterViewModel
) {
    val uiState by viewModel.uiState.collectAsState()
    val context = LocalContext.current
    val view = LocalView.current
    val colors = MaterialTheme.colorScheme
    val coroutineScope = rememberCoroutineScope()

    var activeTab by rememberSaveable { mutableStateOf(SonusNavTab.ENCODE) }
    val tabHistory = remember { mutableStateListOf<SonusNavTab>() }
    var editingTagsItemId by remember { mutableStateOf<String?>(null) }
    var pendingCoverArtItemId by remember { mutableStateOf<String?>(null) }
    var isDragHovering by remember { mutableStateOf(false) }

    val encodeListState = rememberLazyListState()
    val outputListState = rememberLazyListState()
    val extractListState = rememberLazyListState()
    val compareListState = rememberLazyListState()
    val settingsListState = rememberLazyListState()
    val pagerState = rememberPagerState(
        initialPage = activeTab.ordinal,
        pageCount = { SonusNavTab.entries.size }
    )

    // Keep all 5 tabs warm in HorizontalPager for instant, stutter-free rapid switching
    LaunchedEffect(activeTab) {
        val targetPage = activeTab.ordinal
        if (pagerState.currentPage != targetPage) {
            if (kotlin.math.abs(pagerState.currentPage - targetPage) <= 1) {
                pagerState.animateScrollToPage(
                    page = targetPage,
                    animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing)
                )
            } else {
                pagerState.scrollToPage(targetPage)
            }
        }
    }

    fun navigateToTab(target: SonusNavTab) {
        if (target == activeTab) return
        tabHistory.remove(target)
        tabHistory.add(activeTab)
        if (tabHistory.size > 12) tabHistory.removeAt(0)
        activeTab = target
    }

    fun launchReencodeFormatSettings() {
        navigateToTab(SonusNavTab.ENCODE)
        coroutineScope.launch {
            // Index 1 is the Format Settings header when an item is loaded
            encodeListState.animateScrollToItem(index = 1)
        }
    }

    // Automatically launch the finished file in the Output page once encoding completes
    LaunchedEffect(uiState.completedOutputEventId) {
        if (uiState.completedOutputEventId > 0L) {
            navigateToTab(SonusNavTab.OUTPUT)
        }
    }

    // Native Android Back Gesture navigation hierarchy
    BackHandler(
        enabled = editingTagsItemId != null ||
            tabHistory.isNotEmpty() ||
            activeTab != SonusNavTab.ENCODE
    ) {
        when {
            editingTagsItemId != null -> {
                SonusHaptics.tick(view)
                editingTagsItemId = null
            }
            tabHistory.isNotEmpty() -> {
                SonusHaptics.tick(view)
                activeTab = tabHistory.removeAt(tabHistory.lastIndex)
            }
            activeTab != SonusNavTab.ENCODE -> {
                SonusHaptics.tick(view)
                activeTab = SonusNavTab.ENCODE
            }
        }
    }

    // Single-file picker for clean one-file-at-a-time workflow
    val singleMediaPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.addAudioUris(listOf(uri))
        }
    }

    val coverArtPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val targetId = pendingCoverArtItemId
        pendingCoverArtItemId = null
        if (uri != null && targetId != null) {
            viewModel.updateItemCoverArt(targetId, uri)
        }
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    fun ensureNotificationPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    val dragTarget = remember {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) {
                isDragHovering = true
            }

            override fun onExited(event: DragAndDropEvent) {
                isDragHovering = false
            }

            override fun onEnded(event: DragAndDropEvent) {
                isDragHovering = false
            }

            override fun onDrop(event: DragAndDropEvent): Boolean {
                isDragHovering = false
                val clipData: ClipData = event.toAndroidDragEvent().clipData ?: return false
                for (i in 0 until clipData.itemCount) {
                    val uri = clipData.getItemAt(i)?.uri
                    if (uri != null) {
                        viewModel.addAudioUris(listOf(uri), fromShare = true)
                        return true
                    }
                }
                return false
            }
        }
    }

    // Full-screen MediaInfo & Atom Inspector overlay (with Android Predictive Back)
    val mediaInfoPage = uiState.activeMediaInfoPage
    if (mediaInfoPage != null) {
        MediaInfoScreen(
            pageState = mediaInfoPage,
            onBack = { viewModel.closeMediaInfo() },
            atomInspectionEnabled = uiState.atomInspectionEnabled
        )
        return
    }

    val activeItem = uiState.activeItem
    val hasOutput = activeItem?.output != null

    val topTitle = when (activeTab) {
        SonusNavTab.ENCODE -> "Sonus Encoder"
        SonusNavTab.OUTPUT -> "Output"
        SonusNavTab.EXTRACT -> "Extract"
        SonusNavTab.COMPARE -> "Compare A/B"
        SonusNavTab.SETTINGS -> "Settings"
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.surface)
            .dragAndDropTarget(
                shouldStartDragAndDrop = { event ->
                    event.mimeTypes().any {
                        it.startsWith("audio/") || it.startsWith("video/") || it == "*/*"
                    }
                },
                target = dragTarget
            )
    ) {
        val isWide = maxWidth >= 600.dp

        Row(modifier = Modifier.fillMaxSize()) {
            if (isWide) {
                NavigationRail(
                    containerColor = colors.surfaceContainerLow,
                    modifier = Modifier.fillMaxHeight()
                ) {
                    Spacer(Modifier.height(12.dp))
                    SonusNavTab.entries.forEach { tab ->
                        NavigationRailItem(
                            selected = activeTab == tab,
                            onClick = {
                                SonusHaptics.tick(view)
                                navigateToTab(tab)
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                        )
                    }
                }
            }

            Scaffold(
                containerColor = colors.surface,
                topBar = {
                    TopAppBar(
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = colors.surface,
                            scrolledContainerColor = colors.surfaceContainerLow
                        ),
                        title = {
                            Text(
                                text = topTitle,
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        actions = {
                            if (activeTab == SonusNavTab.ENCODE || activeTab == SonusNavTab.EXTRACT) {
                                FilledTonalIconButton(
                                    onClick = {
                                        SonusHaptics.tick(view)
                                        singleMediaPicker.launch(
                                            if (activeTab == SonusNavTab.EXTRACT) {
                                                arrayOf("video/*", "audio/*", "*/*")
                                            } else {
                                                arrayOf("audio/*", "video/*", "application/ogg", "*/*")
                                            }
                                        )
                                    },
                                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                                        containerColor = colors.primaryContainer,
                                        contentColor = colors.onPrimaryContainer
                                    ),
                                    modifier = Modifier.padding(end = 10.dp)
                                ) {
                                    Icon(
                                        imageVector = if (activeItem != null) Icons.Rounded.SwapHoriz else Icons.Rounded.FolderOpen,
                                        contentDescription = if (activeItem != null) "Change media file" else "Pick media file"
                                    )
                                }
                            }
                        }
                    )
                },
                bottomBar = {
                    if (!isWide) {
                        NavigationBar(
                            containerColor = colors.surfaceContainerLow,
                            tonalElevation = 0.dp
                        ) {
                            SonusNavTab.entries.forEach { tab ->
                                NavigationBarItem(
                                    selected = activeTab == tab,
                                    onClick = {
                                        SonusHaptics.tick(view)
                                        navigateToTab(tab)
                                    },
                                    icon = { Icon(tab.icon, contentDescription = tab.label) },
                                    label = {
                                        Text(
                                            text = tab.label,
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                )
                            }
                        }
                    }
                },
                modifier = Modifier.weight(1f)
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    // Neat inline error card shown only when an error actually occurs (no bottom toast popups)
                    androidx.compose.animation.AnimatedVisibility(
                        visible = uiState.statusBanner != null,
                        enter = fadeIn(tween(160)),
                        exit = fadeOut(tween(140))
                    ) {
                        uiState.statusBanner?.let { errorText ->
                            Surface(
                                color = colors.errorContainer,
                                contentColor = colors.onErrorContainer,
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.ErrorOutline,
                                        contentDescription = null,
                                        tint = colors.onErrorContainer,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Text(
                                        text = errorText,
                                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                        color = colors.onErrorContainer,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 3,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    IconButton(
                                        onClick = { viewModel.dismissStatusBanner() },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Dismiss error",
                                            tint = colors.onErrorContainer,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    HorizontalPager(
                        state = pagerState,
                        userScrollEnabled = false,
                        beyondViewportPageCount = 0,
                        key = { it },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                    ) { pageIndex ->
                        when (SonusNavTab.entries[pageIndex]) {
                            SonusNavTab.ENCODE -> EncodeMergedTabContent(
                                uiState = uiState,
                                item = activeItem,
                                listState = encodeListState,
                                viewModel = viewModel,
                                onPickMedia = {
                                    singleMediaPicker.launch(arrayOf("audio/*", "video/*", "application/ogg", "*/*"))
                                },
                                onEditTags = { editingTagsItemId = it },
                                onStartEncode = { id ->
                                    ensureNotificationPermission()
                                    viewModel.convertSingle(id)
                                },
                                onOpenOutputTab = { navigateToTab(SonusNavTab.OUTPUT) },
                                onOpenCompareTab = { navigateToTab(SonusNavTab.COMPARE) }
                            )

                            SonusNavTab.OUTPUT -> OutputTabContent(
                                uiState = uiState,
                                item = activeItem,
                                listState = outputListState,
                                viewModel = viewModel,
                                onGoToEncode = { navigateToTab(SonusNavTab.ENCODE) },
                                onGoToExtract = { navigateToTab(SonusNavTab.EXTRACT) },
                                onReencode = { launchReencodeFormatSettings() },
                                onOpenCompare = { navigateToTab(SonusNavTab.COMPARE) },
                                onOpenSavedFile = { id ->
                                    val intent = viewModel.openSavedFileIntentFor(id)
                                    if (intent != null) {
                                        try {
                                            context.startActivity(Intent.createChooser(intent, "Open Saved Audio"))
                                        } catch (_: Exception) {
                                            viewModel.reportError("No app found on this device to open this audio file.")
                                        }
                                    }
                                },
                                onShare = { id ->
                                    viewModel.shareIntentFor(id)?.let { intent ->
                                        context.startActivity(Intent.createChooser(intent, "Share Audio"))
                                    }
                                }
                            )

                            SonusNavTab.EXTRACT -> ExtractSingleTabContent(
                                uiState = uiState,
                                item = activeItem,
                                listState = extractListState,
                                viewModel = viewModel,
                                onPickVideo = {
                                    singleMediaPicker.launch(arrayOf("video/*", "audio/*", "*/*"))
                                },
                                onExtract = { id ->
                                    ensureNotificationPermission()
                                    viewModel.extractSingle(id)
                                },
                                onReencodeExtracted = { id ->
                                    viewModel.loadExtractedOutputIntoEncoder(id) {
                                        navigateToTab(SonusNavTab.ENCODE)
                                    }
                                },
                                onOpenSavedFile = { id ->
                                    val intent = viewModel.openSavedFileIntentFor(id)
                                    if (intent != null) {
                                        try {
                                            context.startActivity(Intent.createChooser(intent, "Open Saved Audio"))
                                        } catch (_: Exception) {
                                            viewModel.reportError("No app found on this device to open this audio file.")
                                        }
                                    }
                                },
                                onShare = { id ->
                                    viewModel.shareIntentFor(id)?.let { intent ->
                                        context.startActivity(Intent.createChooser(intent, "Share Extracted Audio"))
                                    }
                                }
                            )

                            SonusNavTab.COMPARE -> CompareTabContent(
                                uiState = uiState,
                                item = activeItem,
                                listState = compareListState,
                                viewModel = viewModel,
                                onGoToEncode = { navigateToTab(SonusNavTab.ENCODE) },
                                onOpenOutput = { navigateToTab(SonusNavTab.OUTPUT) },
                                onShare = { id ->
                                    viewModel.shareIntentFor(id)?.let { intent ->
                                        context.startActivity(Intent.createChooser(intent, "Share Audio"))
                                    }
                                }
                            )

                            SonusNavTab.SETTINGS -> SettingsTabContent(
                                uiState = uiState,
                                listState = settingsListState,
                                viewModel = viewModel
                            )
                        }
                    }
                }
            }
        }

        if (isDragHovering) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(colors.primary.copy(alpha = 0.14f))
                    .border(3.dp, colors.primary, RoundedCornerShape(24.dp)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = colors.primaryContainer
                ) {
                    Text(
                        text = "Drop media file to load",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 14.dp)
                    )
                }
            }
        }
    }

    // Metadata Tag Editor ModalBottomSheet
    val editingItem = editingTagsItemId?.let { id -> uiState.queue.firstOrNull { it.id == id } }
    if (editingItem != null) {
        MetadataTagEditorSheet(
            item = editingItem,
            coverArtBytes = viewModel.getCoverArtBytes(editingItem.id),
            onPickCoverArt = {
                pendingCoverArtItemId = editingItem.id
                coverArtPicker.launch(arrayOf("image/*"))
            },
            onDismiss = { editingTagsItemId = null },
            onSave = { updated ->
                viewModel.updateItemTags(editingItem.id, updated)
                editingTagsItemId = null
            }
        )
    }
}

// =============================================================================
// TAB 1: ENCODE (MERGED SINGLE-FILE MEDIA + WORKING INPUT PLAYBACK + FORMAT)
// =============================================================================

@Composable
private fun EncodeMergedTabContent(
    uiState: ConverterUiState,
    item: AudioQueueItem?,
    listState: LazyListState,
    viewModel: ConverterViewModel,
    onPickMedia: () -> Unit,
    onEditTags: (String) -> Unit,
    onStartEncode: (String) -> Unit,
    onOpenOutputTab: () -> Unit,
    onOpenCompareTab: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    val settings = uiState.settings
    val isEncoding = item?.status == JobStatus.PROCESSING && !item.isExtractingTask
    val channelsForRange = settings.channels.count ?: 2
    val effectiveKbps = EncodingCatalog.resolveTargetBitrateKbps(settings, channelsForRange)
    val bitrateRange = EncodingCatalog.bitrateRangeFor(
        settings.format,
        channelsForRange,
        settings.xheAacEngine,
        settings.advanced.heAacProfile
    )
    val presets = EncodingCatalog.presetsFor(settings)
    val allowedRates = EncodingCatalog.sampleRatesFor(settings)
    val allowedChannels = EncodingCatalog.channelsFor(settings)
    val allowedContainers = EncodingCatalog.containersFor(settings.format)

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // ITEM 0: Single-File Media Card + Working Input Playback
            item(key = "encode_media_card") {
                if (item == null) {
                    Surface(
                        shape = RoundedCornerShape(28.dp),
                        color = colors.primaryContainer.copy(alpha = 0.55f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(28.dp))
                            .clickable {
                                SonusHaptics.tick(view)
                                onPickMedia()
                            }
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 28.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = colors.primaryContainer,
                                modifier = Modifier.size(56.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.FolderOpen,
                                        contentDescription = null,
                                        tint = colors.onPrimaryContainer,
                                        modifier = Modifier.size(26.dp)
                                    )
                                }
                            }
                            Text(
                                text = "Select Audio or Video",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = colors.onSurface
                            )
                            Text(
                                text = "Pick one file at a time (FLAC, WAV, MP3, Dolby, DTS, MKV, MP4) for clean, clutter-free encoding.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                            Spacer(Modifier.height(2.dp))
                            Button(
                                onClick = {
                                    SonusHaptics.tick(view)
                                    onPickMedia()
                                },
                                shape = CircleShape,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp)
                            ) {
                                Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Choose File")
                            }
                        }
                    }
                } else {
                    val isPlayingIn = uiState.activePlaybackKey == "${item.id}:input" && !uiState.isPlaybackPaused
                    val inDur = item.inputDurationMs.coerceAtLeast(1L)
                    val inFrac = (item.inputPositionMs.toFloat() / inDur.toFloat()).coerceIn(0f, 1f)
                    val artBytes = remember(item.id, item.coverArtRevision) { viewModel.getCoverArtBytes(item.id) }
                    val artBitmap = remember(artBytes) {
                        artBytes?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }.getOrNull() }
                    }

                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = colors.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = colors.primaryContainer,
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    if (artBitmap != null) {
                                        Image(
                                            bitmap = artBitmap,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    } else {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = if (item.isVideo) Icons.Rounded.VideoFile else Icons.Rounded.AudioFile,
                                                contentDescription = null,
                                                tint = colors.onPrimaryContainer,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }
                                }
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.displayName,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = colors.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = buildString {
                                            append(formatFileSize(item.sizeBytes))
                                            if (item.inputDurationMs > 0L) append(" · ${formatDurationMs(item.inputDurationMs)}")
                                            if (item.audioTracks.size > 1) append(" · ${item.audioTracks.size} tracks")
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        SonusHaptics.tick(view)
                                        viewModel.removeItem(item.id)
                                    },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = "Remove file",
                                        tint = colors.onSurfaceVariant,
                                        modifier = Modifier.size(19.dp)
                                    )
                                }
                            }

                            // Working Input Audio Playback Deck
                            Surface(
                                shape = RoundedCornerShape(18.dp),
                                color = colors.surfaceContainer,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    FilledTonalIconButton(
                                        onClick = {
                                            SonusHaptics.tick(view)
                                            viewModel.togglePlayInput(item.id)
                                        },
                                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                                            containerColor = if (isPlayingIn) colors.primary else colors.primaryContainer,
                                            contentColor = if (isPlayingIn) colors.onPrimary else colors.onPrimaryContainer
                                        ),
                                        modifier = Modifier.size(38.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (isPlayingIn) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                            contentDescription = if (isPlayingIn) "Pause input" else "Play input",
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    ExpressiveWavyScrubber(
                                        progress = inFrac,
                                        isPlaying = isPlayingIn,
                                        accentColor = colors.primary,
                                        trackColor = colors.surfaceContainerHighest,
                                        onSeekFraction = { frac ->
                                            viewModel.seekInput(item.id, (frac * inDur).toLong())
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = formatDurationMs(item.inputPositionMs),
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                        color = colors.onSurfaceVariant
                                    )
                                }
                            }

                            // Multi-track selector if video/container has multiple audio streams
                            if (item.audioTracks.size > 1) {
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
                                            color = if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .clickable {
                                                    SonusHaptics.tick(view)
                                                    viewModel.selectAudioTrack(item.id, track.streamOrder)
                                                }
                                        ) {
                                            Text(
                                                text = track.displayLabel,
                                                style = MaterialTheme.typography.labelSmall.copy(
                                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                                ),
                                                color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            // Clean Inspector & Metadata Action Strip
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CompactActionPill(
                                    icon = Icons.Rounded.Info,
                                    label = "MediaInfo",
                                    onClick = { viewModel.openInputMediaInfo(item.id, InspectorTab.MEDIAINFO) }
                                )
                                if (uiState.atomInspectionEnabled) {
                                    CompactActionPill(
                                        icon = Icons.Rounded.Code,
                                        label = "Atom Inspector",
                                        onClick = { viewModel.openInputMediaInfo(item.id, InspectorTab.ATOMS) }
                                    )
                                }
                                CompactActionPill(
                                    icon = Icons.Rounded.Edit,
                                    label = "Tags",
                                    onClick = { onEditTags(item.id) }
                                )
                                if (item.output != null) {
                                    CompactActionPill(
                                        icon = Icons.Rounded.LibraryMusic,
                                        label = "Output",
                                        highlighted = true,
                                        onClick = onOpenOutputTab
                                    )
                                }
                            }

                            // Active encoding live progress or error inline
                            if (isEncoding) {
                                Surface(
                                    shape = RoundedCornerShape(18.dp),
                                    color = colors.primaryContainer.copy(alpha = 0.55f),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = item.stageLabel,
                                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                                color = colors.onPrimaryContainer,
                                                modifier = Modifier.weight(1f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            TextButton(
                                                onClick = {
                                                    SonusHaptics.tick(view)
                                                    viewModel.cancelActiveConversion()
                                                }
                                            ) {
                                                Text("Cancel", color = colors.error)
                                            }
                                        }
                                        ExpressiveTwoSegmentWavyProgress(
                                            decodePercent = item.decodePercent,
                                            encodePercent = item.encodePercent,
                                            isExtracting = false,
                                            decodeColor = colors.tertiary,
                                            encodeColor = colors.primary,
                                            trackColor = colors.onPrimaryContainer.copy(alpha = 0.16f),
                                            verifyPercent = item.verifyPercent,
                                            showVerifySegment = uiState.atomInspectionEnabled,
                                            verifyColor = colors.secondary
                                        )
                                    }
                                }
                            } else if (item.status == JobStatus.ERROR && !item.errorMessage.isNullOrBlank()) {
                                Surface(
                                    shape = RoundedCornerShape(16.dp),
                                    color = colors.errorContainer,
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
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = item.errorMessage,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = colors.onErrorContainer
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // ITEM 1: Merged Format & Codec Section
            item(key = "format_section_header") {
                Text(
                    text = "Format & Codec",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = colors.primary,
                    modifier = Modifier.padding(start = 4.dp, top = 2.dp)
                )
            }

            item(key = "codec_grid") {
                val allFormats = TargetFormat.entries
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    allFormats.chunked(2).forEach { rowFormats ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowFormats.forEach { fmt ->
                                val selected = settings.format == fmt
                                val bg by animateColorAsState(
                                    targetValue = if (selected) colors.primaryContainer else colors.surfaceContainerLow,
                                    animationSpec = SonusMotion.ColorExpressive,
                                    label = "fmt_bg_${fmt.name}"
                                )
                                Surface(
                                    shape = RoundedCornerShape(20.dp),
                                    color = bg,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(20.dp))
                                        .clickable(enabled = !isEncoding) {
                                            SonusHaptics.tick(view)
                                            viewModel.selectFormat(fmt)
                                        }
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                        verticalArrangement = Arrangement.spacedBy(2.dp)
                                    ) {
                                        Text(
                                            text = fmt.shortLabel,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = if (selected) colors.onPrimaryContainer else colors.onSurface
                                        )
                                        Text(
                                            text = when (fmt) {
                                                TargetFormat.XHE_AAC -> "eSBR · M4A"
                                                TargetFormat.USAC -> "Core · 5.1 OK"
                                                TargetFormat.HE_AAC_V2 -> "SBR+PS · M4A"
                                                TargetFormat.OPUS -> "libopus 1.6.1"
                                                TargetFormat.MP3 -> "LAME 4.0"
                                                TargetFormat.FLAC -> "Bit-Exact Lossless"
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (selected) colors.onPrimaryContainer.copy(alpha = 0.8f) else colors.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (settings.format == TargetFormat.XHE_AAC) {
                item(key = "xhe_engine_picker") {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = colors.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "xHE-AAC Encoder Engine",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.onSurface
                            )
                            ExpressiveConnectedButtonGroup(
                                options = XheAacEngine.entries,
                                selected = settings.xheAacEngine,
                                labelOf = { it.shortLabel },
                                enabled = !isEncoding,
                                onSelect = { engine ->
                                    if (engine == XheAacEngine.ANDROID_MEDIACODEC && !viewModel.androidXheAacCapability.isSupported) {
                                        return@ExpressiveConnectedButtonGroup
                                    }
                                    viewModel.selectXheAacEngine(engine)
                                }
                            )
                        }
                    }
                }
            }

            if (!settings.format.isLossless) {
                item(key = "bitrate_slider_card") {
                    val isMp3Vbr = settings.format == TargetFormat.MP3 &&
                        settings.advanced.mp3RateMode == Mp3RateMode.VBR
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = colors.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isMp3Vbr) {
                                val vbrQ = settings.advanced.mp3VbrQuality
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "VBR Quality Tier",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.onSurface
                                    )
                                    Text(
                                        text = "V$vbrQ",
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = colors.primary
                                    )
                                }
                                Slider(
                                    value = vbrQ.toFloat(),
                                    onValueChange = { raw ->
                                        val q = raw.roundToInt().coerceIn(0, 9)
                                        viewModel.updateAdvancedOptions { it.copy(mp3VbrQuality = q) }
                                    },
                                    valueRange = 0f..9f,
                                    steps = 8,
                                    enabled = !isEncoding,
                                    colors = SliderDefaults.colors(
                                        thumbColor = colors.primary,
                                        activeTrackColor = colors.primary,
                                        inactiveTrackColor = colors.surfaceContainerHighest
                                    )
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    listOf(0, 2, 4, 6, 8).forEach { q ->
                                        val isSelected = vbrQ == q
                                        Surface(
                                            shape = CircleShape,
                                            color = if (isSelected) colors.primary else colors.surfaceContainerHigh,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .clickable(enabled = !isEncoding) {
                                                    SonusHaptics.tick(view)
                                                    viewModel.updateAdvancedOptions { it.copy(mp3VbrQuality = q) }
                                                }
                                        ) {
                                            Text(
                                                text = when (q) {
                                                    0 -> "V0 (~245k)"
                                                    2 -> "V2 (~190k)"
                                                    4 -> "V4 (~165k)"
                                                    6 -> "V6 (~115k)"
                                                    else -> "V8 (~85k)"
                                                },
                                                style = MaterialTheme.typography.labelMedium.copy(
                                                    fontFamily = FontFamily.Monospace,
                                                    fontWeight = FontWeight.SemiBold
                                                ),
                                                color = if (isSelected) colors.onPrimary else colors.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = if (settings.format == TargetFormat.MP3 && settings.advanced.mp3RateMode == Mp3RateMode.ABR) {
                                            "Average Bitrate"
                                        } else {
                                            "Bitrate"
                                        },
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.onSurface
                                    )
                                    Text(
                                        text = "$effectiveKbps kbps",
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = colors.primary
                                    )
                                }

                                Slider(
                                    value = effectiveKbps.toFloat().coerceIn(bitrateRange.first.toFloat(), bitrateRange.last.toFloat()),
                                    onValueChange = { raw ->
                                        viewModel.selectBitrateKbps(raw.roundToInt())
                                    },
                                    valueRange = bitrateRange.first.toFloat()..bitrateRange.last.toFloat().coerceAtLeast(bitrateRange.first + 1f),
                                    enabled = !isEncoding,
                                    colors = SliderDefaults.colors(
                                        thumbColor = colors.primary,
                                        activeTrackColor = colors.primary,
                                        inactiveTrackColor = colors.surfaceContainerHighest
                                    )
                                )

                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    presets.forEach { preset ->
                                        val scaledKbps = EncodingCatalog.effectiveBitrateKbps(
                                            stereoKbps = preset.stereoKbps,
                                            channels = channelsForRange,
                                            format = settings.format,
                                            xheAacEngine = settings.xheAacEngine
                                        )
                                        val isChipSelected = settings.customBitrateKbps == null && settings.presetCode == preset.code
                                        Surface(
                                            shape = CircleShape,
                                            color = if (isChipSelected) colors.primary else colors.surfaceContainerHigh,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .clickable(enabled = !isEncoding) {
                                                    SonusHaptics.tick(view)
                                                    viewModel.selectPresetCode(preset.code)
                                                }
                                        ) {
                                            Text(
                                                text = "${scaledKbps}k",
                                                style = MaterialTheme.typography.labelMedium.copy(
                                                    fontFamily = FontFamily.Monospace,
                                                    fontWeight = FontWeight.SemiBold
                                                ),
                                                color = if (isChipSelected) colors.onPrimary else colors.onSurfaceVariant,
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Grouped Channels, Sample Rate, Container & Metadata (when supported by container)
            item(key = "grouped_stream_settings") {
                val showPreserveMetadata = settings.container.supportsMetadata
                val streamCardCount = if (showPreserveMetadata) 4 else 3
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Surface(
                        shape = expressiveGroupedCardShape(0, streamCardCount),
                        color = colors.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Channels",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.onSurface
                            )
                            ExpressiveConnectedButtonGroup(
                                options = allowedChannels,
                                selected = settings.channels,
                                labelOf = {
                                    when (it) {
                                        ChannelOption.AUTO -> "Auto"
                                        ChannelOption.MONO -> "Mono"
                                        ChannelOption.STEREO -> "Stereo"
                                        ChannelOption.SURROUND_5_1 -> "5.1"
                                    }
                                },
                                enabled = !isEncoding,
                                onSelect = { viewModel.selectChannels(it) }
                            )
                            if (settings.format == TargetFormat.XHE_AAC) {
                                Text(
                                    text = "Exhale v1.2.2 can not encode multiple channel audios with eSBR. Please use USAC for 5.1 Encoding.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant
                                )
                            }
                        }
                    }

                    Surface(
                        shape = expressiveGroupedCardShape(1, streamCardCount),
                        color = colors.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Sample Rate",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.onSurface
                            )
                            ExpressiveConnectedButtonGroup(
                                options = allowedRates,
                                selected = settings.sampleRate,
                                labelOf = { it.label },
                                enabled = !isEncoding,
                                onSelect = { viewModel.selectSampleRate(it) }
                            )
                        }
                    }

                    Surface(
                        shape = expressiveGroupedCardShape(2, streamCardCount),
                        color = colors.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = "Container",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.onSurface
                            )
                            ExpressiveConnectedButtonGroup(
                                options = allowedContainers,
                                selected = settings.container,
                                labelOf = { ".${it.extension}" },
                                enabled = !isEncoding,
                                onSelect = { viewModel.selectContainer(it) }
                            )
                        }
                    }

                    if (showPreserveMetadata) {
                        Surface(
                            shape = expressiveGroupedCardShape(3, streamCardCount),
                            color = colors.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (settings.container.supportsCoverArt) {
                                            "Preserve Metadata & Cover Art"
                                        } else {
                                            "Preserve Metadata Tags"
                                        },
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.onSurface
                                    )
                                    Text(
                                        text = if (settings.container.supportsCoverArt) {
                                            "Keep tags and album artwork in .${settings.container.extension} output"
                                        } else {
                                            "Keep ID3/Vorbis text tags in .${settings.container.extension} output"
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = settings.preserveMetadata,
                                    enabled = !isEncoding,
                                    onCheckedChange = {
                                        SonusHaptics.toggle(view, it)
                                        viewModel.togglePreserveMetadata()
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Collapsible Advanced Codec Options across all 6 codecs
            item(key = "advanced_codec_options") {
                AdvancedCodecOptionsCard(
                    settings = settings,
                    isEncoding = isEncoding,
                    viewModel = viewModel
                )
            }
        }

        // Clean Anchored Encode CTA Bar
        if (item != null) {
            Surface(
                color = colors.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val currentOutput = item.output
                    if (isEncoding) {
                        val phasePct = when (item.phase) {
                            ConversionPhase.DECODING -> item.decodePercent
                            ConversionPhase.INSPECTING -> item.verifyPercent
                            else -> item.encodePercent
                        }.coerceIn(0, 100)
                        val phaseFillAnim = remember(item.phase) { Animatable(phasePct / 100f) }
                        LaunchedEffect(item.phase, phasePct) {
                            phaseFillAnim.animateTo(
                                targetValue = (phasePct / 100f).coerceIn(0f, 1f),
                                animationSpec = tween(durationMillis = 120, easing = FastOutSlowInEasing)
                            )
                        }
                        val bottomProgressLabel = when (item.phase) {
                            ConversionPhase.DECODING -> "Decoding · ${item.decodePercent}%"
                            ConversionPhase.INSPECTING -> "Verifying · ${item.verifyPercent}%"
                            else -> "Encoding · ${item.encodePercent}%"
                        }
                        val activeFillColor = when (item.phase) {
                            ConversionPhase.DECODING -> colors.tertiary.copy(alpha = 0.28f)
                            ConversionPhase.INSPECTING -> colors.secondary.copy(alpha = 0.28f)
                            else -> colors.primary.copy(alpha = 0.28f)
                        }

                        Surface(
                            shape = CircleShape,
                            color = colors.primaryContainer,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Box(modifier = Modifier.fillMaxSize()) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(phaseFillAnim.value.coerceIn(0f, 1f))
                                        .background(activeFillColor)
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = colors.primary
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = bottomProgressLabel,
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.onPrimaryContainer,
                                        maxLines = 1,
                                        softWrap = false,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                        FilledTonalButton(
                            onClick = {
                                SonusHaptics.tick(view)
                                viewModel.cancelActiveConversion()
                            },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = colors.errorContainer,
                                contentColor = colors.onErrorContainer
                            ),
                            modifier = Modifier.height(48.dp)
                        ) {
                            Text("Cancel", maxLines = 1, softWrap = false)
                        }
                    } else {
                        if (currentOutput != null && !currentOutput.isExtractedStream) {
                            FilledTonalButton(
                                onClick = {
                                    SonusHaptics.tick(view)
                                    onOpenCompareTab()
                                },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                modifier = Modifier.height(48.dp)
                            ) {
                                Icon(Icons.Rounded.Headphones, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("A/B", maxLines = 1, softWrap = false)
                            }
                        }
                        Button(
                            onClick = {
                                SonusHaptics.confirm(view)
                                onStartEncode(item.id)
                            },
                            enabled = !uiState.isBatchRunning,
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                        ) {
                            Icon(
                                imageVector = if (item.output != null) Icons.Rounded.Refresh else Icons.Rounded.GraphicEq,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (item.output != null) {
                                    "Re-encode to ${settings.format.shortLabel}"
                                } else {
                                    "Encode to ${settings.format.shortLabel}"
                                },
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                softWrap = false,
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
private fun AdvancedCodecOptionsCard(
    settings: EncodingSettings,
    isEncoding: Boolean,
    viewModel: ConverterViewModel
) {
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    var expanded by rememberSaveable { mutableStateOf(false) }
    val adv = settings.advanced
    val summary = adv.summaryFor(settings.format, settings.xheAacEngine)
    val isDefault = adv.isDefaultFor(settings.format, settings.xheAacEngine)

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = colors.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .clickable {
                        SonusHaptics.tick(view)
                        expanded = !expanded
                    }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.secondaryContainer,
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Advanced ${settings.format.shortLabel} Options",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = summary,
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!isDefault) {
                    TextButton(
                        onClick = {
                            SonusHaptics.tick(view)
                            viewModel.resetAdvancedOptionsForCurrentCodec()
                        },
                        enabled = !isEncoding,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text("Reset", style = MaterialTheme.typography.labelMedium)
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse advanced options" else "Expand advanced options",
                    tint = colors.onSurfaceVariant
                )
            }

            androidx.compose.animation.AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    when {
                        settings.format == TargetFormat.OPUS -> {
                            AdvancedOptionGroupLabel("Bitrate Mode")
                            ExpressiveConnectedButtonGroup(
                                options = OpusRateMode.entries,
                                selected = adv.opusRateMode,
                                labelOf = { it.label },
                                enabled = !isEncoding,
                                onSelect = { mode -> viewModel.updateAdvancedOptions { it.copy(opusRateMode = mode) } }
                            )

                            AdvancedOptionGroupLabel("Application Profile")
                            ExpressiveConnectedButtonGroup(
                                options = OpusApplication.entries,
                                selected = adv.opusApplication,
                                labelOf = { it.label },
                                enabled = !isEncoding,
                                onSelect = { app -> viewModel.updateAdvancedOptions { it.copy(opusApplication = app) } }
                            )

                            AdvancedOptionGroupLabel("Signal Hint")
                            ExpressiveConnectedButtonGroup(
                                options = OpusSignalHint.entries,
                                selected = adv.opusSignalHint,
                                labelOf = { it.label },
                                enabled = !isEncoding,
                                onSelect = { sig -> viewModel.updateAdvancedOptions { it.copy(opusSignalHint = sig) } }
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AdvancedOptionGroupLabel("Encoder Complexity (0–10)")
                                Text(
                                    text = "${adv.opusComplexity}",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = colors.primary
                                )
                            }
                            Slider(
                                value = adv.opusComplexity.toFloat(),
                                onValueChange = { raw ->
                                    val c = raw.roundToInt().coerceIn(0, 10)
                                    viewModel.updateAdvancedOptions { it.copy(opusComplexity = c) }
                                },
                                valueRange = 0f..10f,
                                steps = 9,
                                enabled = !isEncoding,
                                colors = SliderDefaults.colors(
                                    thumbColor = colors.primary,
                                    activeTrackColor = colors.primary,
                                    inactiveTrackColor = colors.surfaceContainerHighest
                                )
                            )

                            AdvancedOptionGroupLabel(
                                if (adv.opusApplication == OpusApplication.LOW_DELAY) {
                                    "Frame Duration (≤20 ms in Low-Delay)"
                                } else {
                                    "Frame Duration"
                                }
                            )
                            val frameOptions = if (adv.opusApplication == OpusApplication.LOW_DELAY) {
                                OpusFrameDuration.entries.filter { it.tenthsMs <= 200 }
                            } else {
                                OpusFrameDuration.entries
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                frameOptions.forEach { dur ->
                                    val selected = adv.opusFrameDuration == dur
                                    Surface(
                                        shape = CircleShape,
                                        color = if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable(enabled = !isEncoding) {
                                                SonusHaptics.tick(view)
                                                viewModel.updateAdvancedOptions { it.copy(opusFrameDuration = dur) }
                                            }
                                    ) {
                                        Text(
                                            text = dur.label,
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                            ),
                                            color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                        )
                                    }
                                }
                            }

                            AdvancedOptionGroupLabel("Max Audio Bandwidth")
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                OpusBandwidth.entries.forEach { bw ->
                                    val selected = adv.opusMaxBandwidth == bw
                                    Surface(
                                        shape = CircleShape,
                                        color = if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .clickable(enabled = !isEncoding) {
                                                SonusHaptics.tick(view)
                                                viewModel.updateAdvancedOptions { it.copy(opusMaxBandwidth = bw) }
                                            }
                                    ) {
                                        Text(
                                            text = bw.shortLabel,
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                            ),
                                            color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                        )
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "DTX (Discontinuous Transmission)",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.onSurface
                                    )
                                    Text(
                                        text = "Saves bitrate during silent pauses in speech/podcasts",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = adv.opusDtxEnabled,
                                    enabled = !isEncoding,
                                    onCheckedChange = { checked ->
                                        SonusHaptics.toggle(view, checked)
                                        viewModel.updateAdvancedOptions { it.copy(opusDtxEnabled = checked) }
                                    }
                                )
                            }
                        }

                        settings.format == TargetFormat.MP3 -> {
                            AdvancedOptionGroupLabel("Rate Control Mode")
                            ExpressiveConnectedButtonGroup(
                                options = Mp3RateMode.entries,
                                selected = adv.mp3RateMode,
                                labelOf = { it.label },
                                enabled = !isEncoding,
                                onSelect = { mode -> viewModel.updateAdvancedOptions { it.copy(mp3RateMode = mode) } }
                            )

                            AdvancedOptionGroupLabel("Stereo Mode")
                            ExpressiveConnectedButtonGroup(
                                options = Mp3StereoMode.entries,
                                selected = adv.mp3StereoMode,
                                labelOf = { it.label },
                                enabled = !isEncoding,
                                onSelect = { mode -> viewModel.updateAdvancedOptions { it.copy(mp3StereoMode = mode) } }
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AdvancedOptionGroupLabel("Algorithm Quality (0 Best – 9 Fast)")
                                Text(
                                    text = "q=${adv.mp3AlgorithmQuality}",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = colors.primary
                                )
                            }
                            Slider(
                                value = adv.mp3AlgorithmQuality.toFloat(),
                                onValueChange = { raw ->
                                    val q = raw.roundToInt().coerceIn(0, 9)
                                    viewModel.updateAdvancedOptions { it.copy(mp3AlgorithmQuality = q) }
                                },
                                valueRange = 0f..9f,
                                steps = 8,
                                enabled = !isEncoding,
                                colors = SliderDefaults.colors(
                                    thumbColor = colors.primary,
                                    activeTrackColor = colors.primary,
                                    inactiveTrackColor = colors.surfaceContainerHighest
                                )
                            )

                            AdvancedOptionGroupLabel("Lowpass Filter Cutoff")
                            ExpressiveConnectedButtonGroup(
                                options = Mp3LowpassOption.entries,
                                selected = adv.mp3Lowpass,
                                labelOf = { it.label },
                                enabled = !isEncoding,
                                onSelect = { lp -> viewModel.updateAdvancedOptions { it.copy(mp3Lowpass = lp) } }
                            )
                        }

                        settings.format == TargetFormat.XHE_AAC &&
                            settings.xheAacEngine == XheAacEngine.ANDROID_MEDIACODEC -> {
                            AdvancedOptionGroupLabel("MediaCodec Bitrate Mode")
                            ExpressiveConnectedButtonGroup(
                                options = MediaCodecBitrateMode.entries,
                                selected = adv.androidXheBitrateMode,
                                labelOf = { it.label },
                                enabled = !isEncoding,
                                onSelect = { mode -> viewModel.updateAdvancedOptions { it.copy(androidXheBitrateMode = mode) } }
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Preserve MPEG-D Loudness Box (ludt)",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.onSurface
                                    )
                                    Text(
                                        text = "Off keeps exact original playback volume; On retains encoder DRC loudness box",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = adv.androidXhePreserveLoudness,
                                    enabled = !isEncoding,
                                    onCheckedChange = { checked ->
                                        SonusHaptics.toggle(view, checked)
                                        viewModel.updateAdvancedOptions { it.copy(androidXhePreserveLoudness = checked) }
                                    }
                                )
                            }
                        }

                        settings.format == TargetFormat.XHE_AAC || settings.format == TargetFormat.USAC -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "USAC Noise Filling",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.onSurface
                                    )
                                    Text(
                                        text = "Synthesizes subtle background ambience for smoother low-bitrate sound",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = adv.exhaleNoiseFilling,
                                    enabled = !isEncoding,
                                    onCheckedChange = { checked ->
                                        SonusHaptics.toggle(view, checked)
                                        viewModel.updateAdvancedOptions { it.copy(exhaleNoiseFilling = checked) }
                                    }
                                )
                            }

                            AdvancedOptionGroupLabel("Independent Sync Frame Interval")
                            ExpressiveConnectedButtonGroup(
                                options = ExhaleIndepPeriod.entries,
                                selected = adv.exhaleIndepPeriod,
                                labelOf = { it.label },
                                enabled = !isEncoding,
                                onSelect = { period -> viewModel.updateAdvancedOptions { it.copy(exhaleIndepPeriod = period) } }
                            )
                        }

                        settings.format == TargetFormat.HE_AAC_V2 -> {
                            AdvancedOptionGroupLabel("AAC Profile")
                            ExpressiveConnectedButtonGroup(
                                options = HeAacProfileOption.entries,
                                selected = adv.heAacProfile,
                                labelOf = { it.label },
                                enabled = !isEncoding,
                                onSelect = { profile -> viewModel.updateAdvancedOptions { it.copy(heAacProfile = profile) } }
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Constant Bitrate (CBR)",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.onSurface
                                    )
                                    Text(
                                        text = "Request strict CBR from device AAC MediaCodec when supported",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = adv.heAacCbrMode,
                                    enabled = !isEncoding,
                                    onCheckedChange = { checked ->
                                        SonusHaptics.toggle(view, checked)
                                        viewModel.updateAdvancedOptions { it.copy(heAacCbrMode = checked) }
                                    }
                                )
                            }
                        }

                        settings.format == TargetFormat.FLAC -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AdvancedOptionGroupLabel("FLAC Compression Level (0 Fast – 8 Smallest)")
                                Text(
                                    text = "L${adv.flacCompressionLevel}",
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = colors.primary
                                )
                            }
                            Slider(
                                value = adv.flacCompressionLevel.toFloat(),
                                onValueChange = { raw ->
                                    val lvl = raw.roundToInt().coerceIn(0, 8)
                                    viewModel.updateAdvancedOptions { it.copy(flacCompressionLevel = lvl) }
                                },
                                valueRange = 0f..8f,
                                steps = 7,
                                enabled = !isEncoding,
                                colors = SliderDefaults.colors(
                                    thumbColor = colors.primary,
                                    activeTrackColor = colors.primary,
                                    inactiveTrackColor = colors.surfaceContainerHighest
                                )
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdvancedOptionGroupLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

// =============================================================================
// TAB 2: OUTPUT (DEDICATED COMPLETED OUTPUT & INSPECTOR PAGE)
// =============================================================================

@Composable
private fun OutputTabContent(
    uiState: ConverterUiState,
    item: AudioQueueItem?,
    listState: LazyListState,
    viewModel: ConverterViewModel,
    onGoToEncode: () -> Unit,
    onGoToExtract: () -> Unit,
    onReencode: () -> Unit,
    onOpenCompare: () -> Unit,
    onOpenSavedFile: (String) -> Unit,
    onShare: (String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    val out = item?.output

    if (item == null || out == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = colors.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(26.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = colors.primaryContainer,
                        modifier = Modifier.size(56.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.LibraryMusic,
                                contentDescription = null,
                                tint = colors.onPrimaryContainer,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                    Text(
                        text = "No Output Yet",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.onSurface
                    )
                    Text(
                        text = "Encode an audio file or extract a lossless track from a video to play, save, share, and inspect its MediaInfo & container atoms here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onGoToEncode,
                            shape = CircleShape,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Encode")
                        }
                        FilledTonalButton(
                            onClick = onGoToExtract,
                            shape = CircleShape,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Extract")
                        }
                    }
                }
            }
        }
        return
    }

    val isPlayingOut = uiState.activePlaybackKey == "${item.id}:output" && !uiState.isPlaybackPaused
    val outDur = (item.outputDurationMs.takeIf { it > 0L } ?: out.durationMs).coerceAtLeast(1L)
    val outFrac = (item.outputPositionMs.toFloat() / outDur.toFloat()).coerceIn(0f, 1f)
    val savingsPct = if (out.inputSizeBytes > 0L) {
        (((out.inputSizeBytes - out.outputSizeBytes).toDouble() / out.inputSizeBytes.toDouble()) * 100.0).roundToInt()
    } else 0
    val isSaving = item.saveProgressPercent != null
    var showRenameDialog by remember(item.id) { mutableStateOf(false) }

    if (showRenameDialog) {
        RenameOutputFilenameDialog(
            currentFilename = out.outputFilename,
            onDismiss = { showRenameDialog = false },
            onConfirm = { newBase ->
                viewModel.renameOutputFilename(item.id, newBase)
                showRenameDialog = false
            }
        )
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Soft Tinted Output Hero Player Card
        item(key = "output_hero") {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = colors.primaryContainer.copy(alpha = 0.68f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = if (out.isExtractedStream) "Lossless Extracted Stream" else "Encoded Output",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.primary
                    )
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = colors.surfaceContainerLowest.copy(alpha = 0.55f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                SonusHaptics.tick(view)
                                showRenameDialog = true
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = out.outputFilename,
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = colors.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Icon(
                                imageVector = Icons.Rounded.Edit,
                                contentDescription = "Rename output file",
                                tint = colors.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    Text(
                        text = buildString {
                            append(out.encoderEngineLabel)
                            out.exhaleStats.averageBitrateKbps?.let { append(" · ${it.roundToInt()} kbps") }
                            append(" · ${out.resolvedSampleRateHz / 1000.0} kHz · ${out.resolvedChannels}ch")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )

                    ExpressiveWavyScrubber(
                        progress = outFrac,
                        isPlaying = isPlayingOut,
                        accentColor = colors.primary,
                        trackColor = colors.surfaceContainerLowest.copy(alpha = 0.85f),
                        onSeekFraction = { frac ->
                            viewModel.seekOutput(item.id, (frac * outDur).toLong())
                        }
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = formatDurationMs(item.outputPositionMs),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = colors.onSurfaceVariant
                        )
                        Text(
                            text = formatDurationMs(outDur),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = colors.onSurfaceVariant
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                SonusHaptics.tick(view)
                                viewModel.togglePlayOutput(item.id)
                            },
                            shape = CircleShape,
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                        ) {
                            Icon(
                                imageVector = if (isPlayingOut) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = if (isPlayingOut) "Pause" else "Play Output",
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (!out.isExtractedStream) {
                            FilledTonalButton(
                                onClick = {
                                    SonusHaptics.tick(view)
                                    onOpenCompare()
                                },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                            ) {
                                Icon(Icons.Rounded.Headphones, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = "Compare A/B",
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // Grouped Spec Cards
        item(key = "output_specs") {
            val savedLoc = item.savedLocation
            val specCardCount = if (savedLoc != null) 4 else 3
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Surface(
                    shape = expressiveGroupedCardShape(0, specCardCount),
                    color = colors.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Size Delta", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                            Text(
                                text = "${formatFileSize(out.inputSizeBytes)} → ${formatFileSize(out.outputSizeBytes)}",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = colors.onSurface
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = if (savingsPct >= 0) "-$savingsPct%" else "+${-savingsPct}%",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            ),
                            color = colors.primary
                        )
                    }
                }
                Surface(
                    shape = expressiveGroupedCardShape(1, specCardCount),
                    color = colors.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Container & Bitstream", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                            Text(
                                text = "${out.inspection.majorBrand} · ${out.inspection.codecString}",
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = colors.onSurface
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        if (out.inspection.isUsacVerified || out.inspection.isOpusVerified) {
                            Text(
                                text = if (out.inspection.isUsacVerified) "AOT 42" else "Opus v1",
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = colors.primary
                            )
                        } else if (out.inspection.atoms.isEmpty()) {
                            Text(
                                text = "Skipped",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }
                }
                Surface(
                    shape = expressiveGroupedCardShape(2, specCardCount),
                    color = colors.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Processing Time", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                        Text(
                            text = String.format(Locale.US, "%.2fs", out.elapsedMs / 1000.0),
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            ),
                            color = colors.onSurface
                        )
                    }
                }
                if (savedLoc != null) {
                    val savedShape = expressiveGroupedCardShape(3, specCardCount)
                    Surface(
                        shape = savedShape,
                        color = colors.surfaceContainerLow,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(savedShape)
                            .clickable {
                                SonusHaptics.tick(view)
                                onOpenSavedFile(item.id)
                            }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Saved Location · Tap to open", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                                Text(
                                    text = savedLoc,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Medium
                                    ),
                                    color = colors.primary,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                contentDescription = "Open saved file",
                                tint = colors.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }

        // Actions: Save, Share, Re-encode, MediaInfo, optional Atom Inspector
        item(key = "output_actions") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = {
                            SonusHaptics.confirm(view)
                            viewModel.saveItemToMusic(item.id)
                        },
                        enabled = !isSaving,
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(1.3f)
                            .height(48.dp)
                    ) {
                        Icon(
                            imageVector = if (item.savedLocation != null) Icons.Rounded.Check else Icons.Rounded.Download,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = when {
                                isSaving -> "Saving ${item.saveProgressPercent}%..."
                                item.savedLocation != null -> "Saved"
                                else -> "Save to Device"
                            },
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    FilledTonalButton(
                        onClick = { onShare(item.id) },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(0.7f)
                            .height(48.dp)
                    ) {
                        Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(5.dp))
                        Text("Share", maxLines = 1, softWrap = false)
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            SonusHaptics.tick(view)
                            onReencode()
                        },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "Re-encode",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    FilledTonalButton(
                        onClick = { viewModel.openOutputMediaInfo(item.id, InspectorTab.MEDIAINFO) },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(46.dp)
                    ) {
                        Icon(Icons.Rounded.Info, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "MediaInfo",
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                if (uiState.atomInspectionEnabled) {
                    FilledTonalButton(
                        onClick = { viewModel.openOutputMediaInfo(item.id, InspectorTab.ATOMS) },
                        shape = CircleShape,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                    ) {
                        Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Atom Inspector", maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
}

// =============================================================================
// TAB 3: EXTRACT (FAST SINGLE-FILE LOSSLESS VIDEO-AUDIO DEMUXER)
// =============================================================================

@Composable
private fun ExtractSingleTabContent(
    uiState: ConverterUiState,
    item: AudioQueueItem?,
    listState: LazyListState,
    viewModel: ConverterViewModel,
    onPickVideo: () -> Unit,
    onExtract: (String) -> Unit,
    onReencodeExtracted: (String) -> Unit,
    onOpenSavedFile: (String) -> Unit,
    onShare: (String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current

    if (item == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = colors.secondaryContainer.copy(alpha = 0.62f),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(28.dp))
                    .clickable {
                        SonusHaptics.tick(view)
                        onPickVideo()
                    }
            ) {
                Column(
                    modifier = Modifier.padding(26.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = colors.secondaryContainer,
                        modifier = Modifier.size(56.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCut,
                                contentDescription = null,
                                tint = colors.onSecondaryContainer,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                    Text(
                        text = "Fast Lossless Extraction",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.onSurface
                    )
                    Text(
                        text = "Copy Dolby AC-3, E-AC-3, Atmos, DTS, AAC, Opus, or FLAC straight out of MKV/MP4 videos at native C++ speed with zero re-encoding.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                    Button(
                        onClick = onPickVideo,
                        shape = CircleShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp)
                    ) {
                        Icon(Icons.Rounded.VideoFile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Pick Video or Container")
                    }
                }
            }
        }
        return
    }

    val isExtracting = item.status == JobStatus.PROCESSING && item.isExtractingTask
    val extractedOut = item.output?.takeIf { it.isExtractedStream }
    val isPlayingOut = uiState.activePlaybackKey == "${item.id}:output" && !uiState.isPlaybackPaused
    val outDur = (item.outputDurationMs.takeIf { it > 0L } ?: extractedOut?.durationMs ?: item.inputDurationMs).coerceAtLeast(1L)
    val outFrac = (item.outputPositionMs.toFloat() / outDur.toFloat()).coerceIn(0f, 1f)

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "extract_source_card") {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = colors.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = colors.secondaryContainer,
                            modifier = Modifier.size(46.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = if (item.isVideo) Icons.Rounded.VideoFile else Icons.Rounded.AudioFile,
                                    contentDescription = null,
                                    tint = colors.onSecondaryContainer,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.displayName,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${formatFileSize(item.sizeBytes)}${if (item.inputDurationMs > 0L) " · ${formatDurationMs(item.inputDurationMs)}" else ""}",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { viewModel.removeItem(item.id) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove", tint = colors.onSurfaceVariant)
                        }
                    }

                    if (item.audioTracks.size > 1) {
                        Text(
                            text = "Select Audio Track",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = colors.onSurface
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
                                    color = if (selected) colors.secondaryContainer else colors.surfaceContainerHigh,
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .clickable(enabled = !isExtracting) {
                                            SonusHaptics.tick(view)
                                            viewModel.selectAudioTrack(item.id, track.streamOrder)
                                        }
                                ) {
                                    Text(
                                        text = track.displayLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (selected) colors.onSecondaryContainer else colors.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }
                    }

                    if (isExtracting) {
                        ExpressiveTwoSegmentWavyProgress(
                            decodePercent = item.decodePercent,
                            encodePercent = item.encodePercent,
                            isExtracting = true,
                            decodeColor = colors.secondary,
                            encodeColor = colors.secondary,
                            trackColor = colors.surfaceContainerHighest,
                            verifyPercent = item.verifyPercent,
                            showVerifySegment = uiState.atomInspectionEnabled,
                            verifyColor = colors.primary
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = item.stageLabel,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                            TextButton(onClick = { viewModel.cancelActiveConversion() }) {
                                Text("Cancel", color = colors.error)
                            }
                        }
                    } else {
                        Button(
                            onClick = {
                                SonusHaptics.confirm(view)
                                onExtract(item.id)
                            },
                            enabled = !uiState.isBatchRunning,
                            shape = CircleShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                        ) {
                            Icon(Icons.Rounded.ContentCut, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (extractedOut != null) "Re-extract Selected Track" else "Extract Audio Losslessly")
                        }
                    }
                }
            }
        }

        if (extractedOut != null) {
            item(key = "extract_result_card") {
                val isSaving = item.saveProgressPercent != null
                var showExtractRenameDialog by remember(item.id) { mutableStateOf(false) }

                if (showExtractRenameDialog) {
                    RenameOutputFilenameDialog(
                        currentFilename = extractedOut.outputFilename,
                        onDismiss = { showExtractRenameDialog = false },
                        onConfirm = { newBase ->
                            viewModel.renameOutputFilename(item.id, newBase)
                            showExtractRenameDialog = false
                        }
                    )
                }

                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = colors.secondaryContainer.copy(alpha = 0.65f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "Extracted Losslessly (${String.format(Locale.US, "%.2fs", extractedOut.elapsedMs / 1000.0)})",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = colors.secondary
                        )
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = colors.surfaceContainerLowest.copy(alpha = 0.55f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    SonusHaptics.tick(view)
                                    showExtractRenameDialog = true
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = extractedOut.outputFilename,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = colors.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                Icon(
                                    imageVector = Icons.Rounded.Edit,
                                    contentDescription = "Rename extracted file",
                                    tint = colors.secondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Text(
                            text = "${formatFileSize(extractedOut.outputSizeBytes)} · ${extractedOut.encoderEngineLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilledTonalIconButton(
                                onClick = {
                                    SonusHaptics.tick(view)
                                    viewModel.togglePlayOutput(item.id)
                                },
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = colors.secondary,
                                    contentColor = colors.onSecondary
                                ),
                                modifier = Modifier.size(40.dp)
                            ) {
                                Icon(
                                    imageVector = if (isPlayingOut) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                            ExpressiveWavyScrubber(
                                progress = outFrac,
                                isPlaying = isPlayingOut,
                                accentColor = colors.secondary,
                                trackColor = colors.surfaceContainerLowest,
                                onSeekFraction = { frac ->
                                    viewModel.seekOutput(item.id, (frac * outDur).toLong())
                                },
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = formatDurationMs(item.outputPositionMs),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = colors.onSurfaceVariant
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = { viewModel.saveItemToMusic(item.id) },
                                enabled = !isSaving,
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                            ) {
                                Icon(
                                    imageVector = if (item.savedLocation != null) Icons.Rounded.Check else Icons.Rounded.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = if (item.savedLocation != null) "Saved" else "Save",
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            FilledTonalButton(
                                onClick = {
                                    SonusHaptics.confirm(view)
                                    onReencodeExtracted(item.id)
                                },
                                shape = CircleShape,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(5.dp))
                                Text(
                                    text = "Re-encode",
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            FilledTonalIconButton(
                                onClick = { onShare(item.id) },
                                modifier = Modifier.size(44.dp)
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = "Share", modifier = Modifier.size(18.dp))
                            }
                        }

                        item.savedLocation?.let { savedPath ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = colors.surfaceContainerLowest.copy(alpha = 0.72f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(16.dp))
                                    .clickable {
                                        SonusHaptics.tick(view)
                                        onOpenSavedFile(item.id)
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = colors.secondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = savedPath,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                        color = colors.onSurface,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.OpenInNew,
                                        contentDescription = "Open saved file",
                                        tint = colors.secondary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CompactActionPill(
                                icon = Icons.Rounded.Info,
                                label = "MediaInfo",
                                onClick = { viewModel.openOutputMediaInfo(item.id, InspectorTab.MEDIAINFO) }
                            )
                            if (uiState.atomInspectionEnabled) {
                                CompactActionPill(
                                    icon = Icons.Rounded.Code,
                                    label = "Atom Inspector",
                                    onClick = { viewModel.openOutputMediaInfo(item.id, InspectorTab.ATOMS) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// =============================================================================
// TAB 4: COMPARE (SEAMLESS ZERO-GAP A/B LISTENING DECK)
// =============================================================================

@Composable
private fun CompareTabContent(
    uiState: ConverterUiState,
    item: AudioQueueItem?,
    listState: LazyListState,
    viewModel: ConverterViewModel,
    onGoToEncode: () -> Unit,
    onOpenOutput: () -> Unit,
    onShare: (String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    val out = item?.output

    if (item == null || out == null || out.isExtractedStream) {
        val isExtracted = out?.isExtractedStream == true
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = colors.primaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(26.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = colors.primaryContainer,
                        modifier = Modifier.size(56.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isExtracted) Icons.Rounded.ContentCut else Icons.Rounded.Headphones,
                                contentDescription = null,
                                tint = colors.onPrimaryContainer,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }
                    Text(
                        text = if (isExtracted) "Bit-Identical Extracted Audio" else "Seamless A/B Listening Deck",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.onSurface
                    )
                    Text(
                        text = if (isExtracted) {
                            "Compare A/B is only for encoded outputs — your extracted stream is already an exact lossless copy of the source audio."
                        } else {
                            "Encode a file first, then switch instantaneously between Original (A) and Output (B) at the exact same millisecond."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                    if (isExtracted) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onOpenOutput,
                                shape = CircleShape,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                            ) {
                                Text("Open Output")
                            }
                            FilledTonalButton(
                                onClick = onGoToEncode,
                                shape = CircleShape,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(46.dp)
                            ) {
                                Text("Encode")
                            }
                        }
                    } else {
                        Button(
                            onClick = onGoToEncode,
                            shape = CircleShape,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                        ) {
                            Text("Go to Encode")
                        }
                    }
                }
            }
        }
        return
    }

    val isInputActive = uiState.activePlaybackKey == "${item.id}:input"
    val isOutputActive = uiState.activePlaybackKey == "${item.id}:output"
    val showingOutput = !isInputActive
    val isPlaying = (isInputActive || isOutputActive) && !uiState.isPlaybackPaused
    val activePos = if (showingOutput) item.outputPositionMs else item.inputPositionMs
    val activeDur = (if (showingOutput) {
        item.outputDurationMs.takeIf { it > 0L } ?: out.durationMs.takeIf { it > 0L } ?: item.inputDurationMs
    } else {
        item.inputDurationMs.takeIf { it > 0L } ?: item.outputDurationMs
    }).coerceAtLeast(1L)
    val frac = (activePos.toFloat() / activeDur.toFloat()).coerceIn(0f, 1f)
    val deckBg by animateColorAsState(
        targetValue = if (showingOutput) colors.primaryContainer.copy(alpha = 0.72f) else colors.secondaryContainer.copy(alpha = 0.72f),
        animationSpec = SonusMotion.ColorExpressive,
        label = "ab_deck_bg"
    )
    val accent by animateColorAsState(
        targetValue = if (showingOutput) colors.primary else colors.secondary,
        animationSpec = SonusMotion.ColorExpressive,
        label = "ab_deck_accent"
    )
    val savingsPct = if (out.inputSizeBytes > 0L) {
        (((out.inputSizeBytes - out.outputSizeBytes).toDouble() / out.inputSizeBytes.toDouble()) * 100.0).roundToInt()
    } else 0

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "compare_hero") {
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = deckBg,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = if (showingOutput) "B · Encoded Output" else "A · Original Source",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = accent
                    )
                    Text(
                        text = if (showingOutput) out.outputFilename else item.displayName,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (showingOutput) {
                            "${out.exhaleStats.averageBitrateKbps?.let { "${it.roundToInt()} kbps · " } ?: ""}${out.encoderEngineLabel} · ${out.resolvedSampleRateHz / 1000.0} kHz"
                        } else {
                            "${formatFileSize(item.sizeBytes)} · Original Input"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )

                    ExpressiveWavyScrubber(
                        progress = frac,
                        isPlaying = isPlaying,
                        accentColor = accent,
                        trackColor = colors.surfaceContainerLowest.copy(alpha = 0.85f),
                        onSeekFraction = { f ->
                            val targetMs = (f * activeDur).toLong()
                            if (showingOutput) viewModel.seekOutput(item.id, targetMs) else viewModel.seekInput(item.id, targetMs)
                        }
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = formatDurationMs(activePos),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = colors.onSurfaceVariant
                        )
                        Text(
                            text = formatDurationMs(activeDur),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            color = colors.onSurfaceVariant
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                SonusHaptics.tick(view)
                                if (showingOutput) viewModel.togglePlayOutput(item.id) else viewModel.togglePlayInput(item.id)
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = accent),
                            shape = CircleShape,
                            modifier = Modifier.height(44.dp)
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(if (isPlaying) "Pause" else "Play")
                        }
                        ExpressiveAbSlidingToggle(
                            showingOutput = showingOutput,
                            outputLabel = if (out.isExtractedStream) "Extracted" else "Output",
                            onToggle = { viewModel.toggleAbCompare(item.id) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }

        item(key = "compare_specs") {
            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Surface(
                    shape = expressiveGroupedCardShape(0, 2),
                    color = colors.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Size Delta", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                            Text(
                                text = "${formatFileSize(out.inputSizeBytes)} → ${formatFileSize(out.outputSizeBytes)}",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = colors.onSurface
                            )
                        }
                        Text(
                            text = if (savingsPct >= 0) "-$savingsPct%" else "+${-savingsPct}%",
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            ),
                            color = colors.primary
                        )
                    }
                }
                Surface(
                    shape = expressiveGroupedCardShape(1, 2),
                    color = colors.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CompactActionPill(
                            icon = Icons.Rounded.Info,
                            label = "MediaInfo",
                            onClick = {
                                if (showingOutput) {
                                    viewModel.openOutputMediaInfo(item.id, InspectorTab.MEDIAINFO)
                                } else {
                                    viewModel.openInputMediaInfo(item.id, InspectorTab.MEDIAINFO)
                                }
                            }
                        )
                        if (uiState.atomInspectionEnabled) {
                            CompactActionPill(
                                icon = Icons.Rounded.Code,
                                label = "Atom Inspector",
                                onClick = {
                                    if (showingOutput) {
                                        viewModel.openOutputMediaInfo(item.id, InspectorTab.ATOMS)
                                    } else {
                                        viewModel.openInputMediaInfo(item.id, InspectorTab.ATOMS)
                                    }
                                }
                            )
                        }
                        CompactActionPill(
                            icon = Icons.Rounded.Share,
                            label = "Share",
                            onClick = { onShare(item.id) }
                        )
                    }
                }
            }
        }
    }
}

// =============================================================================
// TAB 5: SETTINGS (THEMES, CHANGELOG & ABOUT WITH RELEASE DATES)
// =============================================================================

@Composable
private fun SettingsTabContent(
    uiState: ConverterUiState,
    listState: LazyListState,
    viewModel: ConverterViewModel
) {
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    val versions = viewModel.encoderVersions
    var expandedVersion by rememberSaveable { mutableStateOf("v1.6.0") }

    val libraries = remember(versions) {
        listOf(
            LibraryCredit("exhale", "v1.2.2", "May 11, 2024", "ISO/IEC 23003-3 xHE-AAC / USAC C++ NDK"),
            LibraryCredit("libopus", "v1.6.1", "Feb 6, 2026", "RFC 6716 / 7845 Opus Audio Encoder"),
            LibraryCredit("LAME", "v4.0", "Jan 2026", "MPEG-1/2 Layer III MP3 Encoder"),
            LibraryCredit("MediaInfoLib", "v26.10", "Oct 2026", "Native Bitstream & Metadata Inspector"),
            LibraryCredit("AndroidX Media3", "v1.9.0", "Dec 2025", "ExoPlayer, Extractors & FFmpeg Extension"),
            LibraryCredit(
                "Android Native xHE-AAC",
                if (versions.androidXheAacCapability.isSupported) "Available" else "API 35+",
                "Android 15+",
                "Hardware / Platform MediaCodec xHE-AAC"
            )
        )
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        // Appearance
        item(key = "settings_appearance") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsSectionHeader(icon = Icons.Rounded.Palette, title = "Appearance")
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Surface(
                        shape = expressiveGroupedCardShape(0, 3),
                        color = colors.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Theme Mode", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold))
                            ExpressiveConnectedButtonGroup(
                                options = AppThemeMode.entries,
                                selected = uiState.themeMode,
                                labelOf = { it.label },
                                onSelect = { viewModel.selectThemeMode(it) }
                            )
                        }
                    }

                    Surface(
                        shape = expressiveGroupedCardShape(1, 3),
                        color = colors.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Dynamic Color", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold))
                                Text(
                                    "Match Android wallpaper palette (Android 12+)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = uiState.useDynamicColor,
                                onCheckedChange = {
                                    SonusHaptics.toggle(view, it)
                                    viewModel.toggleDynamicColor()
                                }
                            )
                        }
                    }

                    Surface(
                        shape = expressiveGroupedCardShape(2, 3),
                        color = colors.surfaceContainerLow,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("Accent Palette", style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SonusPaletteSeed.entries.forEach { seed ->
                                    val selected = uiState.paletteSeed == seed && !uiState.useDynamicColor
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(RoundedCornerShape(16.dp))
                                            .clickable {
                                                SonusHaptics.tick(view)
                                                if (uiState.useDynamicColor) viewModel.toggleDynamicColor()
                                                viewModel.selectPaletteSeed(seed)
                                            }
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 6.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally,
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(22.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(seed.swatchHex))
                                            )
                                            Text(
                                                text = seed.label.substringBefore(" "),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Inspection & Verification
        item(key = "settings_inspection") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsSectionHeader(icon = Icons.Rounded.Code, title = "Inspection & Verification")
                Surface(
                    shape = expressiveGroupedCardShape(0, 1),
                    color = colors.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Atom Inspector & Bitstream Verification",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.onSurface
                            )
                            Text(
                                text = "Inspect container atoms and verify bitstreams after encoding. Turn off to skip verification for faster completion.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = uiState.atomInspectionEnabled,
                            onCheckedChange = {
                                SonusHaptics.toggle(view, it)
                                viewModel.toggleAtomInspection()
                            }
                        )
                    }
                }
            }
        }

        // About & Libraries with Release Dates
        item(key = "settings_about") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsSectionHeader(icon = Icons.Rounded.Info, title = "About & Codecs")
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Surface(
                        shape = expressiveGroupedCardShape(0, libraries.size + 1),
                        color = colors.primaryContainer.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "Sonus Encoder v1.6.0",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                color = colors.onPrimaryContainer
                            )
                            Text(
                                text = "Offline arm64-v8a audio encoder, lossless extractor, MediaInfo & Atom Inspector",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onPrimaryContainer.copy(alpha = 0.85f)
                            )
                        }
                    }
                    libraries.forEachIndexed { idx, lib ->
                        Surface(
                            shape = expressiveGroupedCardShape(idx + 1, libraries.size + 1),
                            color = colors.surfaceContainerLow,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${lib.name} ${lib.version}",
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                        color = colors.onSurface
                                    )
                                    Text(
                                        text = lib.role,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = lib.releaseDate,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                    color = colors.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // Changelog (last section in Settings)
        item(key = "settings_changelog") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsSectionHeader(icon = Icons.Rounded.History, title = "Changelog")
                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    SONUS_CHANGELOG.forEachIndexed { idx, release ->
                        val isOpen = expandedVersion == release.version
                        val shape = expressiveGroupedCardShape(idx, SONUS_CHANGELOG.size)
                        Surface(
                            shape = shape,
                            color = colors.surfaceContainerLow,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(shape)
                                .clickable {
                                    SonusHaptics.tick(view)
                                    expandedVersion = if (isOpen) "" else release.version
                                }
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "${release.version} · ${release.date}",
                                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                            color = colors.primary
                                        )
                                        Text(
                                            text = release.headline,
                                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                            color = colors.onSurface
                                        )
                                    }
                                    Icon(
                                        imageVector = if (isOpen) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                        contentDescription = null,
                                        tint = colors.onSurfaceVariant
                                    )
                                }
                                AnimatedVisibility(visible = isOpen) {
                                    Column(
                                        modifier = Modifier.padding(top = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        release.highlights.forEach { bullet ->
                                            Text(
                                                text = "• $bullet",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.onSurfaceVariant
                                            )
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
}

// =============================================================================
// SHARED HELPERS & METADATA EDITOR SHEET
// =============================================================================

@Composable
private fun SettingsSectionHeader(icon: ImageVector, title: String) {
    val colors = MaterialTheme.colorScheme
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(start = 4.dp)
    ) {
        Icon(icon, contentDescription = null, tint = colors.primary, modifier = Modifier.size(18.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = colors.primary
        )
    }
}

@Composable
private fun CompactActionPill(
    icon: ImageVector,
    label: String,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current
    Surface(
        shape = CircleShape,
        color = if (highlighted) colors.primaryContainer else colors.surfaceContainerHigh,
        modifier = Modifier
            .clip(CircleShape)
            .clickable {
                SonusHaptics.tick(view)
                onClick()
            }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (highlighted) colors.onPrimaryContainer else colors.onSurfaceVariant,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (highlighted) colors.onPrimaryContainer else colors.onSurface
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MetadataTagEditorSheet(
    item: AudioQueueItem,
    coverArtBytes: ByteArray?,
    onPickCoverArt: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (AudioMetadataTags) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var title by remember(item.id) { mutableStateOf(item.metadataTags.title) }
    var artist by remember(item.id) { mutableStateOf(item.metadataTags.artist) }
    var album by remember(item.id) { mutableStateOf(item.metadataTags.album) }
    var year by remember(item.id) { mutableStateOf(item.metadataTags.year) }
    var genre by remember(item.id) { mutableStateOf(item.metadataTags.genre) }
    val artBitmap = remember(coverArtBytes) {
        coverArtBytes?.let { runCatching { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }.getOrNull() }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = colors.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Metadata & Cover Art",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = colors.onSurface
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.surfaceContainerHigh,
                    modifier = Modifier.size(56.dp)
                ) {
                    if (artBitmap != null) {
                        Image(bitmap = artBitmap, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    } else {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(Icons.Rounded.Album, contentDescription = null, tint = colors.onSurfaceVariant)
                        }
                    }
                }
                FilledTonalButton(onClick = onPickCoverArt, shape = CircleShape) {
                    Text(if (artBitmap != null) "Replace Cover Art" else "Add Cover Art")
                }
            }
            OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = artist, onValueChange = { artist = it }, label = { Text("Artist") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = album, onValueChange = { album = it }, label = { Text("Album") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedTextField(value = year, onValueChange = { year = it }, label = { Text("Year") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = genre, onValueChange = { genre = it }, label = { Text("Genre") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Button(
                onClick = {
                    onSave(
                        AudioMetadataTags(
                            title = title.trim(),
                            artist = artist.trim(),
                            album = album.trim(),
                            year = year.trim(),
                            genre = genre.trim(),
                            hasCoverArt = coverArtBytes != null || item.metadataTags.hasCoverArt
                        )
                    )
                },
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text("Save Tags")
            }
        }
    }
}

@Composable
private fun RenameOutputFilenameDialog(
    currentFilename: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val dotIdx = currentFilename.lastIndexOf('.')
    val initialBase = if (dotIdx > 0 && dotIdx < currentFilename.length - 1) {
        currentFilename.substring(0, dotIdx)
    } else {
        currentFilename
    }
    val ext = if (dotIdx > 0 && dotIdx < currentFilename.length - 1) {
        currentFilename.substring(dotIdx)
    } else {
        ""
    }
    var draftName by remember(currentFilename) { mutableStateOf(initialBase) }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(28.dp),
        title = {
            Text(
                text = "Rename Output File",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = draftName,
                    onValueChange = { draftName = it },
                    label = { Text("Filename") },
                    suffix = if (ext.isNotEmpty()) {
                        { Text(ext, style = MaterialTheme.typography.bodyMedium) }
                    } else {
                        null
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(draftName) },
                enabled = draftName.trim().trim('.').isNotBlank(),
                shape = CircleShape
            ) {
                Text("Rename")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

private fun formatFileSize(bytes: Long): String = when {
    bytes >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    else -> "$bytes B"
}

private fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%d:%02d", mins, secs)
}
