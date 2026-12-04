package com.sonususac.app.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.SaveAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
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
import kotlin.math.roundToInt

@Composable
fun ConverterScreen(viewModel: ConverterViewModel) {
    val state by viewModel.uiState.collectAsState()
    val context = LocalContext.current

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

    Scaffold(
        containerColor = SonusColors.Canvas,
        topBar = {
            Surface(color = SonusColors.Surface) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "Sonus USAC",
                                fontSize = 19.sp,
                                fontWeight = FontWeight.Bold,
                                color = SonusColors.Ink
                            )
                            Text(
                                text = "On-Device xHE-AAC · USAC · Opus 1.6.1",
                                fontSize = 12.sp,
                                color = SonusColors.InkMuted
                            )
                        }
                        Button(
                            onClick = openAudioPicker,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = SonusColors.Ink,
                                contentColor = Color.White
                            ),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Add,
                                contentDescription = "Add audio files",
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add Audio", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                    HorizontalDivider(color = SonusColors.Border)
                }
            }
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item { Spacer(modifier = Modifier.height(2.dp)) }

            if (state.statusBanner != null) {
                item {
                    Surface(
                        color = SonusColors.SuccessSoft,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, SonusColors.Success.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = state.statusBanner ?: "",
                            color = SonusColors.Success,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            // Encoding Settings Card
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

            // Queue Header & Convert All CTA
            item {
                val actionableCount = state.queue.count {
                    it.status == JobStatus.READY || it.status == JobStatus.ERROR
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Conversion Queue (${state.queue.size})",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SonusColors.Ink
                    )
                    Button(
                        onClick = viewModel::convertAllReady,
                        enabled = actionableCount > 0 && !state.isBatchRunning,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SonusColors.Accent,
                            contentColor = Color.White,
                            disabledContainerColor = SonusColors.Border,
                            disabledContentColor = SonusColors.InkMuted
                        ),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = if (state.isBatchRunning) "Encoding..." else "Convert Queue",
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }

            if (state.queue.isEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = SonusColors.Surface),
                        border = BorderStroke(1.dp, SonusColors.Border),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = openAudioPicker)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 32.dp, horizontal = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Default.AudioFile,
                                contentDescription = null,
                                tint = SonusColors.Accent,
                                modifier = Modifier.size(34.dp)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Select MP3, FLAC, WAV, OGG, or M4A",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SonusColors.Ink
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Decodes with Android MediaCodec and encodes offline via native exhale v1.2.2 + libopus 1.6.1 C++ NDK.",
                                fontSize = 12.sp,
                                color = SonusColors.InkMuted
                            )
                        }
                    }
                }
            } else {
                items(state.queue, key = { it.id }) { item ->
                    QueueItemCard(
                        item = item,
                        disabled = state.isBatchRunning,
                        onConvert = { viewModel.convertSingle(item.id) },
                        onRemove = { viewModel.removeItem(item.id) },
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

            item { Spacer(modifier = Modifier.height(24.dp)) }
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

    Card(
        colors = CardDefaults.cardColors(containerColor = SonusColors.Surface),
        border = BorderStroke(1.dp, SonusColors.Border),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = null,
                        tint = SonusColors.InkMuted,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Encoding Settings",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = SonusColors.Ink
                    )
                }
                TextButton(onClick = onReset, enabled = !disabled) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "Reset settings",
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Reset", fontSize = 12.sp)
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Target Format Toggle
            Text("Target Format", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = SonusColors.Ink)
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(SonusColors.SurfaceMuted)
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                TargetFormat.entries.forEach { fmt ->
                    val selected = settings.format == fmt
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (selected) SonusColors.Surface else Color.Transparent)
                            .clickable(enabled = !disabled) { onSelectFormat(fmt) }
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = fmt.shortLabel,
                            fontSize = 12.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            color = if (selected) SonusColors.Ink else SonusColors.InkMuted
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = settings.format.description,
                fontSize = 12.sp,
                color = SonusColors.InkMuted
            )

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 14.dp),
                color = SonusColors.Border
            )

            // Target Bitrate (manual input + slider + preset buttons)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Target Bitrate",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SonusColors.Ink
                    )
                    Text(
                        text = if (settings.format == TargetFormat.OPUS) {
                            "libopus 1.6.1 VBR ($minKbps–$maxKbps kbps)"
                        } else {
                            "Preset ${activePreset.code.uppercase(Locale.US)} ($minKbps–$maxKbps kbps)"
                        },
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        color = SonusColors.InkMuted
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = bitrateInputText,
                        onValueChange = onBitrateTextChanged,
                        enabled = !disabled,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.width(88.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "kbps",
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        color = SonusColors.InkMuted
                    )
                }
            }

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
                    thumbColor = SonusColors.Accent,
                    activeTrackColor = SonusColors.Accent,
                    inactiveTrackColor = SonusColors.Border
                )
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                presets.forEach { preset ->
                    val selected = settings.customBitrateKbps == null && preset.code == activePreset.code
                    val eff = EncodingCatalog.effectiveBitrateKbps(preset.stereoKbps, refChannels, settings.format)
                    SelectableOptionTile(
                        label = "${eff}k",
                        selected = selected,
                        enabled = !disabled,
                        onClick = { onSelectPreset(preset.code) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Server-app-style Bitrate Explanation & Expandable Bitrate Guide
            Surface(
                color = SonusColors.Canvas,
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, SonusColors.Border),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(10.dp)) {
                    Text(
                        text = bitrateExplanation,
                        fontSize = 12.sp,
                        color = SonusColors.Ink,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showBitrateGuide = !showBitrateGuide }
                            .padding(vertical = 2.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (showBitrateGuide) {
                                "Hide ${settings.format.shortLabel} Bitrate Guide"
                            } else {
                                "View all ${settings.format.shortLabel} bitrate explanations"
                            },
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = SonusColors.Accent
                        )
                        Icon(
                            imageVector = if (showBitrateGuide) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = null,
                            tint = SonusColors.Accent,
                            modifier = Modifier.size(16.dp)
                        )
                    }

                    if (showBitrateGuide) {
                        Spacer(modifier = Modifier.height(6.dp))
                        HorizontalDivider(color = SonusColors.Border)
                        Spacer(modifier = Modifier.height(6.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            presets.forEach { preset ->
                                val isCurrent = settings.customBitrateKbps == null && preset.code == activePreset.code
                                val eff = EncodingCatalog.effectiveBitrateKbps(preset.stereoKbps, refChannels, settings.format)
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(if (isCurrent) SonusColors.AccentSoft else Color.Transparent)
                                        .clickable(enabled = !disabled) { onSelectPreset(preset.code) }
                                        .padding(horizontal = 6.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.Top
                                ) {
                                    Text(
                                        text = "${eff}k",
                                        fontSize = 11.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (isCurrent) SonusColors.Accent else SonusColors.Ink,
                                        modifier = Modifier.width(42.dp)
                                    )
                                    Text(
                                        text = preset.profileNote,
                                        fontSize = 11.sp,
                                        color = if (isCurrent) SonusColors.Ink else SonusColors.InkMuted,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 14.dp),
                color = SonusColors.Border
            )

            // Sample Rate
            Text("Sample Rate", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = SonusColors.Ink)
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                allowedSampleRates.forEach { opt ->
                    val label = if (opt == SampleRateOption.AUTO && settings.format == TargetFormat.OPUS) {
                        "Auto (48 kHz)"
                    } else if (opt == SampleRateOption.AUTO) {
                        "Auto (Match Source)"
                    } else {
                        opt.label
                    }
                    SelectableOptionTile(
                        label = label,
                        selected = settings.sampleRate == opt,
                        enabled = !disabled,
                        onClick = { onSelectSampleRate(opt) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Channel Configuration
            Text("Channel Configuration", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = SonusColors.Ink)
            Spacer(modifier = Modifier.height(6.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ChannelOption.entries.forEach { opt ->
                    SelectableOptionTile(
                        label = opt.label,
                        selected = settings.channels == opt,
                        enabled = !disabled,
                        onClick = { onSelectChannels(opt) }
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Output Container
            Text("Output Container", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = SonusColors.Ink)
            Spacer(modifier = Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                allowedContainers.forEach { container ->
                    SelectableOptionTile(
                        label = ".${container.extension.uppercase(Locale.US)}",
                        selected = settings.container == container,
                        enabled = !disabled,
                        onClick = { onSelectContainer(container) }
                    )
                }
            }

            HorizontalDivider(
                modifier = Modifier.padding(vertical = 14.dp),
                color = SonusColors.Border
            )

            // Output Specification Readout (matching web app SettingsPanel)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SpecReadoutRow(
                    label = "Codec ID",
                    value = if (settings.format == TargetFormat.OPUS) {
                        "opus (libopus 1.6.1)"
                    } else {
                        "mp4a.40.42 (AOT 42)"
                    }
                )
                SpecReadoutRow(
                    label = "Effective Target",
                    value = if (settings.format == TargetFormat.OPUS) {
                        "$effectiveTargetKbps kbps · VBR C10"
                    } else {
                        "$effectiveTargetKbps kbps · Preset ${activePreset.code.uppercase(Locale.US)}"
                    }
                )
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

@Composable
private fun SpecReadoutRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            fontSize = 11.sp,
            color = SonusColors.InkMuted
        )
        Text(
            text = value,
            fontSize = 11.sp,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Medium,
            color = SonusColors.Ink
        )
    }
}

@Composable
private fun SelectableOptionTile(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) SonusColors.AccentSoft else SonusColors.Surface)
            .border(
                width = 1.dp,
                color = if (selected) SonusColors.Accent else SonusColors.Border,
                shape = RoundedCornerShape(8.dp)
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 7.dp)
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) SonusColors.Accent else SonusColors.Ink
        )
    }
}

@Composable
private fun QueueItemCard(
    item: AudioQueueItem,
    disabled: Boolean,
    onConvert: () -> Unit,
    onRemove: () -> Unit,
    onSave: () -> Unit,
    onShare: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = SonusColors.Surface),
        border = BorderStroke(1.dp, SonusColors.Border),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.displayName,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = SonusColors.Ink,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${formatBytes(item.sizeBytes)} • ${item.stageLabel}",
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        color = SonusColors.InkMuted
                    )
                }
                IconButton(onClick = onRemove, enabled = !disabled) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Remove ${item.displayName}",
                        tint = SonusColors.InkMuted
                    )
                }
            }

            if (item.status == JobStatus.PROCESSING) {
                val formatName = item.activeFormatLabel ?: "Audio"
                val decodeDone = item.decodePercent >= 100 ||
                    item.phase == ConversionPhase.ENCODING ||
                    item.phase == ConversionPhase.INSPECTING
                val encodeDone = item.encodePercent >= 100 ||
                    item.phase == ConversionPhase.INSPECTING

                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = SonusColors.Canvas,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, SonusColors.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        StageProgressRow(
                            label = if (decodeDone) "Decoded PCM" else "Decoding Audio",
                            percent = if (decodeDone) 100 else item.decodePercent.coerceIn(0, 100),
                            isActive = item.phase == ConversionPhase.DECODING,
                            isComplete = decodeDone
                        )
                        StageProgressRow(
                            label = when {
                                item.phase == ConversionPhase.DECODING -> "Encoding $formatName (Waiting...)"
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
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(SonusColors.ErrorSoft)
                        .padding(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.ErrorOutline,
                        contentDescription = null,
                        tint = SonusColors.Error,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = item.errorMessage,
                        fontSize = 12.sp,
                        color = SonusColors.Error
                    )
                }
            }

            if (item.status == JobStatus.READY || item.status == JobStatus.ERROR) {
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = onConvert,
                    enabled = !disabled,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = SonusColors.Accent,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = if (item.status == JobStatus.ERROR) "Retry Conversion" else "Convert",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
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

                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = SonusColors.Canvas,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, SonusColors.Border),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = SonusColors.Success,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "${out.outputFilename} (${formatBytes(out.outputSizeBytes)}, ${if (savingsPct >= 0) "-$savingsPct%" else "+${-savingsPct}%"})",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = SonusColors.Ink
                            )
                        }
                        Text(
                            text = buildString {
                                append("Codec: ${out.inspection.codecString}")
                                if (out.inspection.isUsacVerified) {
                                    append(" (AOT 42 verified)")
                                } else if (out.inspection.isOpusVerified) {
                                    append(" (${out.inspection.opusVendor ?: "libopus 1.6.1"} verified)")
                                }
                                append(" • ${out.resolvedSampleRateHz / 1000.0} kHz • ${out.resolvedChannels}ch")
                            },
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = SonusColors.InkMuted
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
                                text = metrics.joinToString(" • "),
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                color = SonusColors.InkMuted
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = onSave,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = SonusColors.Ink,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.SaveAlt,
                            contentDescription = "Save to Music",
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (item.savedLocation != null) "Saved" else "Save to Music",
                            fontSize = 12.sp
                        )
                    }
                    OutlinedButton(
                        onClick = onShare,
                        border = BorderStroke(1.dp, SonusColors.Border),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Share,
                            contentDescription = "Share file",
                            tint = SonusColors.Ink,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Share", fontSize = 12.sp, color = SonusColors.Ink)
                    }
                }
            }
        }
    }
}

@Composable
private fun StageProgressRow(
    label: String,
    percent: Int,
    isActive: Boolean,
    isComplete: Boolean
) {
    val clamped = percent.coerceIn(0, 100)
    val animatedProgress by animateFloatAsState(
        targetValue = clamped / 100f,
        animationSpec = tween(durationMillis = 120),
        label = "stage_progress_$label"
    )
    val barColor = when {
        isComplete -> SonusColors.Success
        isActive -> SonusColors.Accent
        else -> SonusColors.Border
    }

    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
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
                        imageVector = Icons.Default.CheckCircle,
                        contentDescription = null,
                        tint = SonusColors.Success,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                }
                Text(
                    text = label,
                    fontSize = 11.sp,
                    fontWeight = if (isActive || isComplete) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (isActive || isComplete) SonusColors.Ink else SonusColors.InkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = "$clamped%",
                fontSize = 11.sp,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                color = when {
                    isComplete -> SonusColors.Success
                    isActive -> SonusColors.Accent
                    else -> SonusColors.InkMuted
                }
            )
        }
        LinearProgressIndicator(
            progress = { animatedProgress },
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp)),
            color = barColor,
            trackColor = SonusColors.SurfaceMuted
        )
    }
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024) return String.format(Locale.US, "%.1f KB", kb)
    return String.format(Locale.US, "%.2f MB", kb / 1024.0)
}
