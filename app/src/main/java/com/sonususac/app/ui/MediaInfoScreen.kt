package com.sonususac.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val SectionTopShape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
private val SectionFullShape = RoundedCornerShape(24.dp)
private val SectionBottomShape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp)

@Composable
fun MediaInfoScreen(
    pageState: MediaInfoPageState,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val colors = MaterialTheme.colorScheme
    val clipboard = LocalClipboardManager.current
    val listState = rememberLazyListState()
    var showRawText by remember(pageState.title, pageState.sourceKind) { mutableStateOf(false) }
    var copiedLabel by remember(pageState.title, pageState.sourceKind) { mutableStateOf<String?>(null) }

    LaunchedEffect(copiedLabel) {
        if (copiedLabel != null) {
            delay(1800L)
            copiedLabel = null
        }
    }

    val isCopied = copiedLabel != null

    Scaffold(
        containerColor = colors.surface,
        topBar = {
            Surface(
                color = colors.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalIconButton(
                        onClick = onBack,
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = colors.surfaceContainerHighest,
                            contentColor = colors.onSurface
                        ),
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back to Sonus Encoder",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "MediaInfo",
                            style = MaterialTheme.typography.titleLarge,
                            color = colors.onSurface
                        )
                        Text(
                            text = copiedLabel ?: "${pageState.sourceKind} · ${pageState.title}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isCopied) colors.primary else colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    val headerReport = pageState.report
                    if (headerReport != null) {
                        Spacer(modifier = Modifier.width(8.dp))
                        FilledTonalIconButton(
                            onClick = {
                                clipboard.setText(AnnotatedString(headerReport.rawText))
                                copiedLabel = "Copied full MediaInfo report"
                            },
                            colors = IconButtonDefaults.filledTonalIconButtonColors(
                                containerColor = if (isCopied) colors.primaryContainer else colors.surfaceContainerHighest,
                                contentColor = if (isCopied) colors.onPrimaryContainer else colors.onSurface
                            ),
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = if (isCopied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                contentDescription = "Copy full MediaInfo report",
                                modifier = Modifier.size(18.dp)
                            )
                        }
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
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        CircularProgressIndicator(color = colors.primary)
                        Text(
                            text = "Analyzing streams with MediaInfoLib...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant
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
                        shape = SectionFullShape,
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
                                modifier = Modifier.size(22.dp)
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

            pageState.report != null -> {
                val report = pageState.report
                // Flattened LazyColumn: each section header and metadata row is an independent,
                // keyed, contentType-tagged item without SelectionContainer layout overhead.
                // This keeps scrolling locked to 60/120fps even on large multi-stream MKV/MP4 files.
                LazyColumn(
                    state = listState,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = innerPadding.calculateTopPadding())
                        .navigationBarsPadding(),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 6.dp,
                        bottom = 28.dp
                    ),
                    verticalArrangement = Arrangement.Top
                ) {
                    item(key = "header_controls", contentType = "controls") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                color = colors.tertiaryContainer,
                                shape = CircleShape
                            ) {
                                Text(
                                    text = report.libraryVersion,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = colors.onTertiaryContainer,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                                )
                            }

                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                MediaInfoModePill(
                                    label = "Structured",
                                    selected = !showRawText,
                                    onClick = { showRawText = false }
                                )
                                MediaInfoModePill(
                                    label = "Raw Text",
                                    selected = showRawText,
                                    onClick = { showRawText = true }
                                )
                            }
                        }
                    }

                    if (showRawText || report.sections.isEmpty()) {
                        item(key = "raw_text_card", contentType = "raw_text") {
                            Surface(
                                color = colors.surfaceContainerLow,
                                shape = SectionFullShape,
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
                        report.sections.forEachIndexed { sectionIdx, section ->
                            val hasFields = section.fields.isNotEmpty()
                            item(
                                key = "sec_hdr_$sectionIdx",
                                contentType = "section_header"
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(if (hasFields) SectionTopShape else SectionFullShape)
                                        .background(colors.surfaceContainerLow)
                                        .padding(
                                            start = 16.dp,
                                            end = 16.dp,
                                            top = 14.dp,
                                            bottom = if (hasFields) 10.dp else 14.dp
                                        )
                                ) {
                                    Surface(
                                        color = colors.primaryContainer,
                                        shape = CircleShape
                                    ) {
                                        Text(
                                            text = section.title,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = colors.onPrimaryContainer,
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                                        )
                                    }
                                }
                            }

                            itemsIndexed(
                                items = section.fields,
                                key = { fIdx, _ -> "sec_${sectionIdx}_f_$fIdx" },
                                contentType = { _, _ -> "field_row" }
                            ) { fIdx, field ->
                                val isLast = fIdx == section.fields.lastIndex
                                MediaInfoFieldRow(
                                    fieldKey = field.first,
                                    fieldValue = field.second,
                                    showTopDivider = fIdx > 0,
                                    isLastInSection = isLast,
                                    onCopyField = {
                                        clipboard.setText(AnnotatedString("${field.first}: ${field.second}"))
                                        copiedLabel = "Copied ${field.first}"
                                    }
                                )
                            }

                            item(
                                key = "sec_gap_$sectionIdx",
                                contentType = "spacer"
                            ) {
                                Spacer(modifier = Modifier.height(14.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaInfoFieldRow(
    fieldKey: String,
    fieldValue: String,
    showTopDivider: Boolean,
    isLastInSection: Boolean,
    onCopyField: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val rowModifier = if (isLastInSection) {
        Modifier
            .fillMaxWidth()
            .clip(SectionBottomShape)
            .background(colors.surfaceContainerLow)
            .clickable(onClick = onCopyField)
    } else {
        Modifier
            .fillMaxWidth()
            .background(colors.surfaceContainerLow)
            .clickable(onClick = onCopyField)
    }

    Column(modifier = rowModifier) {
        if (showTopDivider) {
            HorizontalDivider(
                color = colors.outlineVariant.copy(alpha = 0.35f),
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    top = 8.dp,
                    bottom = if (isLastInSection) 14.dp else 8.dp
                ),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Text(
                text = fieldKey,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier
                    .weight(0.42f)
                    .padding(end = 8.dp)
            )
            Text(
                text = fieldValue,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface,
                modifier = Modifier.weight(0.58f)
            )
        }
    }
}

@Composable
private fun MediaInfoModePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val bgColor by animateColorAsState(
        targetValue = if (selected) colors.primary else colors.surfaceContainerHighest,
        animationSpec = SonusMotion.ColorExpressive,
        label = "mi_pill_bg_$label"
    )
    val fgColor by animateColorAsState(
        targetValue = if (selected) colors.onPrimary else colors.onSurfaceVariant,
        animationSpec = SonusMotion.ColorExpressive,
        label = "mi_pill_fg_$label"
    )
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(bgColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = fgColor
        )
    }
}
