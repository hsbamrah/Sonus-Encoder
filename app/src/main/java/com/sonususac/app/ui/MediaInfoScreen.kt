package com.sonususac.app.ui

import androidx.activity.BackEventCompat
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sonususac.app.audio.AtomInspectionReport
import com.sonususac.app.audio.MediaInfoReport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import java.util.Locale

private data class QuickSpecTile(
    val label: String,
    val value: String,
    val sub: String
)

private enum class MediaInfoViewMode(val label: String) {
    STRUCTURED("Structured"),
    RAW("Raw Text")
}

@Composable
fun MediaInfoScreen(
    pageState: MediaInfoPageState,
    onBack: () -> Unit,
    isEmbeddedPane: Boolean = false,
    atomInspectionEnabled: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    val clipboard = LocalClipboardManager.current
    val view = LocalView.current
    val listState = rememberLazyListState()

    var activeInspectorTab by remember(pageState.title, pageState.sourceKind, pageState.initialTab, atomInspectionEnabled) {
        mutableStateOf(
            if (atomInspectionEnabled) pageState.initialTab else InspectorTab.MEDIAINFO
        )
    }
    var viewMode by remember(pageState.title, pageState.sourceKind) { mutableStateOf(MediaInfoViewMode.STRUCTURED) }
    var selectedFilter by remember(pageState.title, pageState.sourceKind) { mutableStateOf("All") }
    var copiedLabel by remember(pageState.title, pageState.sourceKind) { mutableStateOf<String?>(null) }
    var lastCopiedRowKey by remember(pageState.title, pageState.sourceKind) { mutableStateOf<String?>(null) }

    // Android 15–17 Predictive Back Gesture live animation state
    var backProgress by remember { mutableFloatStateOf(0f) }
    var backSwipeEdge by remember { mutableIntStateOf(BackEventCompat.EDGE_LEFT) }

    PredictiveBackHandler(enabled = !isEmbeddedPane) { progress: Flow<BackEventCompat> ->
        try {
            progress.collect { event ->
                backProgress = event.progress.coerceIn(0f, 1f)
                backSwipeEdge = event.swipeEdge
            }
            SonusHaptics.tick(view)
            backProgress = 0f
            onBack()
        } catch (_: CancellationException) {
            backProgress = 0f
        }
    }

    val animatedBackProgress by animateFloatAsState(
        targetValue = backProgress,
        animationSpec = SonusMotion.EffectsFast,
        label = "mi_predictive_back"
    )
    val predictiveScale = 1f - (animatedBackProgress * 0.11f)
    val predictiveCorner by animateDpAsState(
        targetValue = (animatedBackProgress * 30f).dp,
        animationSpec = SonusMotion.SpatialFast,
        label = "mi_predictive_corner"
    )

    LaunchedEffect(copiedLabel) {
        if (copiedLabel != null) {
            delay(1800L)
            copiedLabel = null
            lastCopiedRowKey = null
        }
    }

    val isCopied = copiedLabel != null

    val predictiveModifier = if (!isEmbeddedPane && animatedBackProgress > 0.001f) {
        Modifier
            .graphicsLayer {
                scaleX = predictiveScale
                scaleY = predictiveScale
                val dir = if (backSwipeEdge == BackEventCompat.EDGE_LEFT) 1f else -1f
                translationX = dir * animatedBackProgress * 44.dp.toPx()
            }
            .clip(RoundedCornerShape(predictiveCorner))
    } else {
        Modifier
    }

    Scaffold(
        containerColor = colors.surface,
        modifier = Modifier
            .fillMaxSize()
            .then(predictiveModifier),
        topBar = {
            Surface(
                color = colors.surfaceContainerLow.copy(alpha = 0.96f),
                tonalElevation = 1.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (isEmbeddedPane) Modifier else Modifier.statusBarsPadding())
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledTonalIconButton(
                            onClick = {
                                SonusHaptics.tick(view)
                                onBack()
                            },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = colors.surfaceContainerHighest,
                                contentColor = colors.onSurface
                            ),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = if (isEmbeddedPane) Icons.Rounded.Close else Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Back",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (activeInspectorTab == InspectorTab.ATOMS) "Atom Inspector" else "MediaInfo",
                                style = MaterialTheme.typography.titleLarge,
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = copiedLabel ?: "${pageState.sourceKind} · ${pageState.title}",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isCopied) colors.primary else colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        val copyPayload = when (activeInspectorTab) {
                            InspectorTab.MEDIAINFO -> pageState.report?.rawText
                            InspectorTab.ATOMS -> pageState.atomReport?.let { buildAtomSummaryText(it) }
                        }
                        if (copyPayload != null) {
                            Spacer(modifier = Modifier.width(8.dp))
                            FilledTonalIconButton(
                                onClick = {
                                    SonusHaptics.confirm(view)
                                    clipboard.setText(AnnotatedString(copyPayload))
                                    copiedLabel = if (activeInspectorTab == InspectorTab.ATOMS) {
                                        "Copied Atom tree"
                                    } else {
                                        "Copied MediaInfo report"
                                    }
                                },
                                colors = IconButtonDefaults.filledTonalIconButtonColors(
                                    containerColor = if (isCopied) colors.primaryContainer else colors.surfaceContainerHighest,
                                    contentColor = if (isCopied) colors.onPrimaryContainer else colors.onSurface
                                ),
                                modifier = Modifier.size(40.dp)
                            ) {
                                AnimatedContent(targetState = isCopied, label = "mi_copy_icon") { copied ->
                                    Icon(
                                        imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                        contentDescription = "Copy report",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }

                    // Primary Switcher: MediaInfo | Atom Inspector (only when Atom Inspection is enabled)
                    if (atomInspectionEnabled) {
                        ExpressiveConnectedButtonGroup(
                            options = InspectorTab.entries,
                            selected = activeInspectorTab,
                            labelOf = { it.label },
                            onSelect = { activeInspectorTab = it }
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        when {
            pageState.isLoading -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        ExpressivePolygonLoadingIndicator(size = 56.dp)
                        Text(
                            text = if (atomInspectionEnabled) {
                                "Analyzing MediaInfo & container atoms..."
                            } else {
                                "Analyzing MediaInfo..."
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.onSurface
                        )
                        Text(
                            text = pageState.title,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            pageState.errorMessage != null -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .padding(20.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        color = colors.errorContainer,
                        shape = RoundedCornerShape(24.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = colors.onErrorContainer,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(
                                text = pageState.errorMessage,
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onErrorContainer
                            )
                        }
                    }
                }
            }

            activeInspectorTab == InspectorTab.ATOMS -> {
                val atomReport = pageState.atomReport
                if (atomReport == null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding)
                            .padding(20.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No container atoms detected for this stream.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant
                        )
                    }
                } else {
                    AtomInspectorBody(
                        report = atomReport,
                        topPadding = innerPadding.calculateTopPadding(),
                        isEmbeddedPane = isEmbeddedPane,
                        lastCopiedRowKey = lastCopiedRowKey,
                        onCopyLine = { key, label, text ->
                            SonusHaptics.tick(view)
                            clipboard.setText(AnnotatedString(text))
                            copiedLabel = "Copied $label"
                            lastCopiedRowKey = key
                        }
                    )
                }
            }

            pageState.report != null -> {
                val report = pageState.report
                val quickTiles = remember(report) { extractQuickSpecTiles(report) }
                val filterOptions = remember(report) {
                    val cats = linkedSetOf("All")
                    report.sections.forEach { sec ->
                        val base = sec.title.substringBefore(" #").trim()
                        if (base.isNotBlank()) cats.add(base)
                    }
                    cats.toList()
                }
                val filteredSections = remember(report, selectedFilter) {
                    report.sections.filter { sec ->
                        val base = sec.title.substringBefore(" #").trim()
                        selectedFilter == "All" || base.equals(selectedFilter, ignoreCase = true)
                    }
                }

                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = innerPadding.calculateTopPadding())
                        .then(if (isEmbeddedPane) Modifier else Modifier.navigationBarsPadding()),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 12.dp,
                        bottom = 28.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (quickTiles.isNotEmpty()) {
                        item(key = "quick_spec_strip", contentType = "quick_spec") {
                            QuickSpecSummaryGrid(tiles = quickTiles)
                        }
                    }

                    item(key = "mode_controls", contentType = "controls") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = report.libraryVersion,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.primary
                                )
                            }

                            ExpressiveConnectedButtonGroup(
                                options = MediaInfoViewMode.entries,
                                selected = viewMode,
                                labelOf = { it.label },
                                onSelect = { viewMode = it }
                            )
                        }
                    }

                    if (viewMode == MediaInfoViewMode.RAW || report.sections.isEmpty()) {
                        item(key = "raw_text_card", contentType = "raw_text") {
                            Surface(
                                color = colors.surfaceContainerLow,
                                shape = RoundedCornerShape(24.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                SelectionContainer {
                                    Text(
                                        text = report.rawText,
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.5.sp,
                                            lineHeight = 17.sp
                                        ),
                                        color = colors.onSurface,
                                        modifier = Modifier.padding(16.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        if (filterOptions.size > 2) {
                            item(key = "category_filter_bar", contentType = "filter_bar") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    filterOptions.forEach { cat ->
                                        val isSelected = selectedFilter == cat
                                        val chipBg by animateColorAsState(
                                            targetValue = if (isSelected) colors.primary else colors.surfaceContainerHigh,
                                            animationSpec = SonusMotion.ColorExpressive,
                                            label = "mi_cat_bg_$cat"
                                        )
                                        val chipFg by animateColorAsState(
                                            targetValue = if (isSelected) colors.onPrimary else colors.onSurfaceVariant,
                                            animationSpec = SonusMotion.ColorExpressive,
                                            label = "mi_cat_fg_$cat"
                                        )
                                        Surface(
                                            shape = CircleShape,
                                            color = chipBg,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .clickable {
                                                    SonusHaptics.tick(view)
                                                    selectedFilter = cat
                                                }
                                        ) {
                                            Text(
                                                text = cat,
                                                style = MaterialTheme.typography.labelMedium.copy(
                                                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                                ),
                                                color = chipFg,
                                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (filteredSections.isNotEmpty()) {
                            filteredSections.forEachIndexed { sectionIdx, section ->
                                item(
                                    key = "sec_hdr_${section.title}_$sectionIdx",
                                    contentType = "section_header"
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(top = if (sectionIdx == 0) 2.dp else 8.dp, start = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Text(
                                            text = section.title,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = colors.primary
                                        )
                                        Text(
                                            text = "· ${section.fields.size} fields",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.onSurfaceVariant
                                        )
                                    }
                                }

                                itemsIndexed(
                                    items = section.fields,
                                    key = { fIdx, field -> "sec_${section.title}_${sectionIdx}_${field.first}_$fIdx" },
                                    contentType = { _, _ -> "field_row" }
                                ) { fIdx, field ->
                                    val rowKey = "mi_${sectionIdx}_$fIdx"
                                    val rowCopied = lastCopiedRowKey == rowKey
                                    val shape = expressiveGroupedCardShape(fIdx, section.fields.size)
                                    val rowBg by animateColorAsState(
                                        targetValue = if (rowCopied) colors.primaryContainer.copy(alpha = 0.65f) else colors.surfaceContainerLow,
                                        animationSpec = SonusMotion.ColorExpressive,
                                        label = "mi_row_bg"
                                    )

                                    Surface(
                                        shape = shape,
                                        color = rowBg,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(shape)
                                            .clickable {
                                                SonusHaptics.tick(view)
                                                clipboard.setText(AnnotatedString("${field.first}: ${field.second}"))
                                                copiedLabel = "Copied ${field.first}"
                                                lastCopiedRowKey = rowKey
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 11.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = field.first,
                                                style = MaterialTheme.typography.bodySmall,
                                                color = colors.onSurfaceVariant,
                                                modifier = Modifier
                                                    .weight(0.40f)
                                                    .padding(end = 8.dp)
                                            )
                                            Row(
                                                modifier = Modifier.weight(0.60f),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.End
                                            ) {
                                                Text(
                                                    text = field.second,
                                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                                    color = colors.onSurface,
                                                    modifier = Modifier.weight(1f)
                                                )
                                                if (rowCopied) {
                                                    Spacer(Modifier.width(6.dp))
                                                    Icon(
                                                        imageVector = Icons.Rounded.Check,
                                                        contentDescription = "Copied",
                                                        tint = colors.primary,
                                                        modifier = Modifier.size(15.dp)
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
    }
}

@Composable
private fun AtomInspectorBody(
    report: AtomInspectionReport,
    topPadding: androidx.compose.ui.unit.Dp,
    isEmbeddedPane: Boolean,
    lastCopiedRowKey: String?,
    onCopyLine: (key: String, label: String, text: String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val isOpus = report.containerKind == "ogg-opus"
    val isVerified = report.isVerifiedUsac || report.isVerifiedOpus

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = topPadding)
            .then(if (isEmbeddedPane) Modifier else Modifier.navigationBarsPadding()),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 1. Soft Tinted Bitstream Verification Hero Card
        item(key = "atom_hero") {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = if (isVerified) colors.primaryContainer.copy(alpha = 0.72f) else colors.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (isVerified) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = colors.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        Text(
                            text = when {
                                report.isVerifiedUsac -> "Verified USAC / xHE-AAC (AOT 42)"
                                report.isVerifiedOpus -> "Verified Ogg Opus v${report.opusVersion ?: 1}"
                                else -> report.audioObjectTypeName
                            },
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = colors.onSurface
                        )
                    }
                    Text(
                        text = buildString {
                            append("Codec: ${report.codecString}")
                            append(" · Brand: ${report.majorBrand}")
                            if (report.compatibleBrands.isNotEmpty()) {
                                append(" (${report.compatibleBrands.take(4).joinToString(", ")})")
                            }
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                        color = colors.onSurfaceVariant
                    )
                }
            }
        }

        // 2. Quick Atom Spec Grid
        item(key = "atom_specs") {
            val tiles = buildList {
                add(
                    QuickSpecTile(
                        label = if (isOpus) "Opus Bitstream" else "Audio Object Type",
                        value = when {
                            isOpus -> "Opus v${report.opusVersion ?: 1}"
                            report.audioObjectType != null -> "AOT ${report.audioObjectType}"
                            else -> report.majorBrand
                        },
                        sub = report.opusVendor ?: report.codecString
                    )
                )
                add(
                    QuickSpecTile(
                        label = "Audio Stream",
                        value = report.sampleRateHz?.let { "${it / 1000.0} kHz" } ?: "Container",
                        sub = report.channelCount?.let { "$it ch" } ?: report.containerKind.uppercase()
                    )
                )
                add(
                    QuickSpecTile(
                        label = if (isOpus) "Pre-Skip" else "DRC Loudness",
                        value = if (isOpus) {
                            "${report.opusPreSkip ?: 312} smp"
                        } else if (report.hasLoudnessMetadata) {
                            "Present (ludt)"
                        } else {
                            "Not embedded"
                        },
                        sub = if (isOpus) "Family ${report.opusMappingFamily ?: 0}" else "ISO/IEC 23003-4"
                    )
                )
                add(
                    QuickSpecTile(
                        label = "Structure",
                        value = "${report.boxes.size} ${if (isOpus) "pages" else "atoms"}",
                        sub = formatAtomSize(report.fileSizeBytes)
                    )
                )
            }
            QuickSpecSummaryGrid(tiles = tiles)
        }

        // 3. Section Header
        item(key = "atom_tree_hdr") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp, start = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isOpus) "Ogg Opus Page Structure" else "Container Atom Hierarchy",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = colors.primary
                )
            }
        }

        // 4. Indented Box Hierarchy Cards (exact port of first web build BitstreamInspector table)
        if (report.boxes.isEmpty()) {
            item(key = "atom_empty") {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = colors.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No box/atom hierarchy detected in this file.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(18.dp)
                    )
                }
            }
        } else {
            itemsIndexed(
                items = report.boxes,
                key = { idx, node -> "atom_${node.type}_${node.offset}_$idx" }
            ) { idx, node ->
                val rowKey = "atom_$idx"
                val isKeyAtom = node.type in setOf("esds", "mp4a", "ludt", "OpusHead", "OpusTags", "dOps", "STREAMINFO", "E-AC-3", "AC-3")
                val rowCopied = lastCopiedRowKey == rowKey
                val shape = expressiveGroupedCardShape(idx, report.boxes.size)
                val bg by animateColorAsState(
                    targetValue = when {
                        rowCopied -> colors.primaryContainer.copy(alpha = 0.72f)
                        isKeyAtom -> colors.primaryContainer.copy(alpha = 0.32f)
                        else -> colors.surfaceContainerLow
                    },
                    animationSpec = SonusMotion.ColorExpressive,
                    label = "atom_row_bg"
                )
                val offsetHex = "0x" + node.offset.toString(16).padStart(6, '0')
                val sizeLabel = formatAtomSize(node.size)

                Surface(
                    shape = shape,
                    color = bg,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .clickable {
                            onCopyLine(
                                rowKey,
                                node.type,
                                "${node.type} | offset=$offsetHex | size=$sizeLabel | ${node.description}${if (node.detail.isNotBlank()) " (${node.detail})" else ""}"
                            )
                        }
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = (node.depth.coerceAtMost(5) * 12).dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = if (node.depth > 0) "└ ${node.type}" else node.type,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = if (isKeyAtom) colors.primary else colors.onSurface
                                )
                                if (node.detail.isNotBlank()) {
                                    Text(
                                        text = node.detail,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                        color = colors.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Text(
                                text = node.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = sizeLabel,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = colors.onSurface
                            )
                            Text(
                                text = offsetHex,
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = colors.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatAtomSize(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
    else -> "$bytes B"
}

private fun buildAtomSummaryText(report: AtomInspectionReport): String = buildString {
    appendLine("Sonus Atom Inspector — ${report.title}")
    appendLine("Container: ${report.majorBrand} (${report.compatibleBrands.joinToString(", ")})")
    appendLine("Codec: ${report.codecString} · ${report.audioObjectTypeName}")
    appendLine("Size: ${formatAtomSize(report.fileSizeBytes)} (${report.boxes.size} boxes)")
    appendLine()
    report.boxes.forEach { box ->
        val indent = "  ".repeat(box.depth)
        val hex = "0x" + box.offset.toString(16).padStart(6, '0')
        appendLine("$indent${box.type}  [$hex · ${formatAtomSize(box.size)}]  ${box.description}${if (box.detail.isNotBlank()) " — ${box.detail}" else ""}")
    }
}

@Composable
private fun QuickSpecSummaryGrid(tiles: List<QuickSpecTile>) {
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.chunked(2).forEach { rowTiles ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowTiles.forEach { tile ->
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = colors.surfaceContainerLow,
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = tile.label.uppercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.primary,
                                maxLines = 1
                            )
                            Text(
                                text = tile.value,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = colors.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (tile.sub.isNotBlank()) {
                                Text(
                                    text = tile.sub,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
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
}

private fun extractQuickSpecTiles(report: MediaInfoReport): List<QuickSpecTile> {
    val general = report.sections.firstOrNull { it.title.startsWith("General", ignoreCase = true) }
    val audio = report.sections.firstOrNull { it.title.startsWith("Audio", ignoreCase = true) }
    val video = report.sections.firstOrNull { it.title.startsWith("Video", ignoreCase = true) }

    fun findField(section: com.sonususac.app.audio.MediaInfoSection?, vararg keys: String): String? {
        if (section == null) return null
        for (k in keys) {
            val found = section.fields.firstOrNull { it.first.equals(k, ignoreCase = true) }?.second
            if (!found.isNullOrBlank()) return found
        }
        return null
    }

    val codecVal = findField(audio, "Format", "Commercial name", "Codec ID")
        ?: findField(general, "Format")
        ?: "Media"
    val containerSub = findField(general, "Format") ?: findField(video, "Format") ?: ""

    val bitrateVal = findField(audio, "Bit rate", "Nominal bit rate")
        ?: findField(general, "Overall bit rate")
        ?: "—"
    val bitrateMode = findField(audio, "Bit rate mode") ?: ""

    val rateVal = findField(audio, "Sampling rate") ?: "—"
    val chSub = findField(audio, "Channel(s)", "Channel layout") ?: ""

    val durationVal = findField(general, "Duration") ?: findField(audio, "Duration") ?: "—"
    val sizeSub = findField(general, "File size") ?: ""

    return listOf(
        QuickSpecTile("Codec", codecVal, containerSub),
        QuickSpecTile("Bitrate", bitrateVal, bitrateMode),
        QuickSpecTile("Audio Spec", rateVal, chSub),
        QuickSpecTile("Length & Size", durationVal, sizeSub)
    )
}
