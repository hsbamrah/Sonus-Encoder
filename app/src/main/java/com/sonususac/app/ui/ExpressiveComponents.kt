package com.sonususac.app.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asComposePath
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.graphics.shapes.CornerRounding
import androidx.graphics.shapes.Morph
import androidx.graphics.shapes.RoundedPolygon
import androidx.graphics.shapes.star
import androidx.graphics.shapes.toPath
import kotlin.math.PI
import kotlin.math.sin

/**
 * Variable-corner grouped card shape for clean Material 3 Expressive stacked sections.
 */
fun expressiveGroupedCardShape(index: Int, totalCount: Int): RoundedCornerShape {
    if (totalCount <= 1) return RoundedCornerShape(22.dp)
    return when (index) {
        0 -> RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp, bottomStart = 8.dp, bottomEnd = 8.dp)
        totalCount - 1 -> RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 22.dp, bottomEnd = 22.dp)
        else -> RoundedCornerShape(8.dp)
    }
}

private fun buildNormalizedPolygon(
    vertices: Int,
    innerRadius: Float?,
    rounding: Float
): RoundedPolygon {
    return if (innerRadius != null) {
        RoundedPolygon.star(
            numVerticesPerRadius = vertices,
            radius = 1f,
            innerRadius = innerRadius,
            rounding = CornerRounding(radius = rounding),
            centerX = 0f,
            centerY = 0f
        )
    } else {
        RoundedPolygon(
            numVertices = vertices,
            radius = 1f,
            centerX = 0f,
            centerY = 0f,
            rounding = CornerRounding(radius = rounding)
        )
    }
}

private fun android.graphics.Path.toScaledComposePath(sizePx: Float): Path {
    val matrix = android.graphics.Matrix().apply {
        val half = sizePx * 0.48f
        postScale(half, half)
        postTranslate(sizePx * 0.5f, sizePx * 0.5f)
    }
    val transformed = android.graphics.Path(this)
    transformed.transform(matrix)
    return transformed.asComposePath()
}

/**
 * Material 3 Expressive morphing polygon badge (squircle -> clover/star).
 */
@Composable
fun ExpressiveMorphBadge(
    icon: ImageVector,
    contentDescription: String?,
    isActive: Boolean,
    containerColor: Color,
    contentColor: Color,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    iconSize: Dp = 20.dp
) {
    val morph = remember {
        val rest = buildNormalizedPolygon(vertices = 4, innerRadius = null, rounding = 0.52f)
        val active = buildNormalizedPolygon(vertices = 8, innerRadius = 0.80f, rounding = 0.28f)
        Morph(rest, active)
    }
    val progress by animateFloatAsState(
        targetValue = if (isActive) 1f else 0f,
        animationSpec = SonusMotion.SpatialBouncy,
        label = "morph_badge_progress"
    )
    val animatedBg by animateColorAsState(
        targetValue = containerColor,
        animationSpec = SonusMotion.ColorExpressive,
        label = "morph_badge_bg"
    )
    val animatedFg by animateColorAsState(
        targetValue = contentColor,
        animationSpec = SonusMotion.ColorExpressive,
        label = "morph_badge_fg"
    )

    val spinDeg: Float = if (isActive) {
        val infiniteTransition = rememberInfiniteTransition(label = "morph_badge_spin")
        val animDeg by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 12000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "morph_badge_deg"
        )
        animDeg
    } else {
        45f
    }

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val androidPath = morph.toPath(progress = progress.coerceIn(0f, 1f))
            val composePath = androidPath.toScaledComposePath(this.size.minDimension)
            rotate(degrees = spinDeg) {
                drawPath(path = composePath, color = animatedBg)
            }
        }
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = animatedFg,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Material 3 Expressive continuous polygon-morphing loading indicator.
 */
@Composable
fun ExpressivePolygonLoadingIndicator(
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    containerColor: Color = MaterialTheme.colorScheme.primaryContainer,
    shapeColor: Color = MaterialTheme.colorScheme.primary
) {
    val morph = remember {
        val clover = buildNormalizedPolygon(vertices = 4, innerRadius = 0.65f, rounding = 0.36f)
        val starburst = buildNormalizedPolygon(vertices = 8, innerRadius = 0.78f, rounding = 0.24f)
        Morph(clover, starburst)
    }
    val infinite = rememberInfiniteTransition(label = "expressive_loader")
    val morphPhase by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "loader_morph"
    )
    val rotation by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "loader_rot"
    )

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(containerColor),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(size * 0.16f)) {
            val path = morph.toPath(morphPhase).toScaledComposePath(this.size.minDimension)
            rotate(degrees = rotation) {
                drawPath(path = path, color = shapeColor)
            }
        }
    }
}

/**
 * Material 3 Expressive Wavy Playback Scrubber.
 *
 * Uses `rememberUpdatedState` on `onSeekFraction` and local drag-preview state so seeking
 * ALWAYS uses the latest track duration & A/B stream target (fixing stale-closure 0:00 resets).
 */
@Composable
fun ExpressiveWavyScrubber(
    progress: Float,
    isPlaying: Boolean,
    accentColor: Color,
    trackColor: Color,
    onSeekFraction: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val view = LocalView.current
    val latestOnSeek by rememberUpdatedState(onSeekFraction)

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val targetFrac = if (isDragging) dragFraction else progress.coerceIn(0f, 1f)
    val smoothProgress by animateFloatAsState(
        targetValue = targetFrac,
        animationSpec = if (isDragging) SonusMotion.EffectsFast else SonusMotion.ProgressSpring,
        label = "wavy_scrubber_progress"
    )
    val waveAmpFactor by animateFloatAsState(
        targetValue = if (isPlaying && !isDragging) 1f else 0f,
        animationSpec = SonusMotion.EffectsDefault,
        label = "wavy_scrubber_amp"
    )

    val wavePhase: Float = if (isPlaying && !isDragging) {
        val infinite = rememberInfiniteTransition(label = "wavy_scrubber_phase")
        val phaseAnim by infinite.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1250, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "wavy_scrubber_shift"
        )
        phaseAnim
    } else {
        0f
    }
    val wavePath = remember { Path() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(40.dp)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val frac = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    SonusHaptics.tick(view)
                    latestOnSeek(frac)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        isDragging = true
                        dragFraction = (offset.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                        SonusHaptics.tick(view)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        dragFraction = (change.position.x / size.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                    },
                    onDragEnd = {
                        val finalFrac = dragFraction
                        isDragging = false
                        latestOnSeek(finalFrac)
                    },
                    onDragCancel = {
                        isDragging = false
                    }
                )
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val cy = size.height / 2f
            val strokePx = 4.dp.toPx()
            val thumbGapPx = 7.dp.toPx()
            val padX = 6.dp.toPx()
            val usableW = (w - padX * 2f).coerceAtLeast(1f)
            val splitX = padX + usableW * smoothProgress

            // Inactive right track
            val inactiveStart = (splitX + thumbGapPx).coerceAtMost(w - padX)
            if (inactiveStart < w - padX) {
                drawLine(
                    color = trackColor,
                    start = Offset(inactiveStart, cy),
                    end = Offset(w - padX, cy),
                    strokeWidth = strokePx,
                    cap = StrokeCap.Round
                )
            }

            // Active left wavy track
            val activeEnd = (splitX - thumbGapPx).coerceAtLeast(padX)
            if (activeEnd > padX + 1f) {
                val wavelengthPx = 22.dp.toPx()
                val amplitudePx = 3.2.dp.toPx() * waveAmpFactor
                if (amplitudePx < 0.15f) {
                    drawLine(
                        color = accentColor,
                        start = Offset(padX, cy),
                        end = Offset(activeEnd, cy),
                        strokeWidth = strokePx,
                        cap = StrokeCap.Round
                    )
                } else {
                    wavePath.reset()
                    val stepPx = 2.dp.toPx().coerceAtLeast(1.5f)
                    var x = padX
                    var first = true
                    while (x <= activeEnd) {
                        val edgeFade = ((activeEnd - x) / (10.dp.toPx())).coerceIn(0f, 1f)
                        val startFade = ((x - padX) / (8.dp.toPx())).coerceIn(0f, 1f)
                        val theta = (x / wavelengthPx) * (2f * PI.toFloat()) - wavePhase
                        val y = cy + sin(theta.toDouble()).toFloat() * amplitudePx * edgeFade * startFade
                        if (first) {
                            wavePath.moveTo(x, y)
                            first = false
                        } else {
                            wavePath.lineTo(x, y)
                        }
                        x += stepPx
                    }
                    wavePath.lineTo(activeEnd, cy)
                    drawPath(
                        path = wavePath,
                        color = accentColor,
                        style = Stroke(
                            width = strokePx,
                            cap = StrokeCap.Round,
                            join = StrokeJoin.Round
                        )
                    )
                }
            }

            // Expressive vertical capsule thumb
            val thumbHalfH = if (isDragging) 11.dp.toPx() else 9.dp.toPx()
            val thumbStroke = if (isDragging) 5.dp.toPx() else 4.dp.toPx()
            drawLine(
                color = accentColor,
                start = Offset(splitX, cy - thumbHalfH),
                end = Offset(splitX, cy + thumbHalfH),
                strokeWidth = thumbStroke,
                cap = StrokeCap.Round
            )
        }
    }
}

/**
 * Material 3 Expressive segmented wavy progress bar (Decode + Encode + optional Verify,
 * or Extract + optional Verify).
 */
@Composable
fun ExpressiveTwoSegmentWavyProgress(
    decodePercent: Int,
    encodePercent: Int,
    isExtracting: Boolean,
    decodeColor: Color,
    encodeColor: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
    verifyPercent: Int = 0,
    showVerifySegment: Boolean = false,
    verifyColor: Color = encodeColor
) {
    val decFrac by animateFloatAsState(
        targetValue = (decodePercent.coerceIn(0, 100)) / 100f,
        animationSpec = SonusMotion.ProgressSpring,
        label = "seg_dec"
    )
    val encFrac by animateFloatAsState(
        targetValue = (encodePercent.coerceIn(0, 100)) / 100f,
        animationSpec = SonusMotion.ProgressSpring,
        label = "seg_enc"
    )
    val verFrac by animateFloatAsState(
        targetValue = (verifyPercent.coerceIn(0, 100)) / 100f,
        animationSpec = SonusMotion.ProgressSpring,
        label = "seg_ver"
    )

    val anyWaveActive = if (isExtracting) {
        (decFrac in 0.02f..0.99f) || (showVerifySegment && decFrac >= 1f && verFrac in 0.02f..0.99f)
    } else {
        (decFrac in 0.02f..0.99f) ||
            (decFrac >= 1f && encFrac in 0.02f..0.99f) ||
            (showVerifySegment && encFrac >= 1f && verFrac in 0.02f..0.99f)
    }
    val phase: Float = if (anyWaveActive) {
        val infinite = rememberInfiniteTransition(label = "wavy_progress")
        val phaseAnim by infinite.animateFloat(
            initialValue = 0f,
            targetValue = (2f * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "wavy_phase"
        )
        phaseAnim
    } else {
        0f
    }
    val segPath = remember { Path() }

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(14.dp)
    ) {
        val w = size.width
        val cy = size.height / 2f
        val stroke = 4.dp.toPx()
        val gap = 6.dp.toPx()
        val pad = 2.dp.toPx()
        val usableW = (w - pad * 2f).coerceAtLeast(1f)
        val wavelength = 20.dp.toPx()

        fun drawSegment(startX: Float, endX: Float, fillFrac: Float, color: Color, animateWave: Boolean) {
            if (endX <= startX) return
            val clamped = fillFrac.coerceIn(0f, 1f)
            val fillEnd = startX + (endX - startX) * clamped

            // Draw inactive track ONLY beyond the active wave so no straight line bleeds behind the wave
            val inactiveStart = if (clamped <= 0.005f) {
                startX
            } else {
                (fillEnd + stroke * 1.35f).coerceAtMost(endX)
            }
            if (inactiveStart < endX - 0.5f) {
                drawLine(
                    color = trackColor,
                    start = Offset(inactiveStart, cy),
                    end = Offset(endX, cy),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
            }

            if (fillEnd <= startX + 1f) return
            val amp = if (animateWave && clamped in 0.02f..0.99f) 2.5.dp.toPx() else 0f
            if (amp <= 0.1f) {
                drawLine(
                    color = color,
                    start = Offset(startX, cy),
                    end = Offset(fillEnd, cy),
                    strokeWidth = stroke,
                    cap = StrokeCap.Round
                )
            } else {
                segPath.reset()
                var x = startX
                val step = 2.dp.toPx()
                var first = true
                while (x <= fillEnd) {
                    val edge = ((fillEnd - x) / (8.dp.toPx())).coerceIn(0f, 1f)
                    val startFade = ((x - startX) / (6.dp.toPx())).coerceIn(0f, 1f)
                    val theta = (x / wavelength) * (2f * PI.toFloat()) - phase
                    val y = cy + sin(theta.toDouble()).toFloat() * amp * edge * startFade
                    if (first) {
                        segPath.moveTo(x, y)
                        first = false
                    } else {
                        segPath.lineTo(x, y)
                    }
                    x += step
                }
                segPath.lineTo(fillEnd, cy)
                drawPath(
                    path = segPath,
                    color = color,
                    style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
                )
            }
        }

        if (isExtracting) {
            if (showVerifySegment) {
                val extEnd = pad + (usableW - gap) * 0.80f
                drawSegment(pad, extEnd, decFrac, encodeColor, animateWave = decFrac < 1f)
                drawSegment(extEnd + gap, w - pad, verFrac, verifyColor, animateWave = decFrac >= 1f && verFrac < 1f)
            } else {
                drawSegment(pad, w - pad, decFrac, encodeColor, animateWave = decFrac < 1f)
            }
        } else {
            if (showVerifySegment) {
                val segAvail = (usableW - gap * 2f).coerceAtLeast(3f)
                val decEnd = pad + segAvail * 0.42f
                val encStart = decEnd + gap
                val encEnd = encStart + segAvail * 0.42f
                val verStart = encEnd + gap
                drawSegment(pad, decEnd, decFrac, decodeColor, animateWave = decFrac < 1f)
                drawSegment(encStart, encEnd, encFrac, encodeColor, animateWave = decFrac >= 1f && encFrac < 1f)
                drawSegment(verStart, w - pad, verFrac, verifyColor, animateWave = encFrac >= 1f && verFrac < 1f)
            } else {
                val mid = w / 2f
                drawSegment(pad, mid - gap / 2f, decFrac, decodeColor, animateWave = decFrac < 1f)
                drawSegment(mid + gap / 2f, w - pad, encFrac, encodeColor, animateWave = decFrac >= 1f && encFrac < 1f)
            }
        }
    }
}

/**
 * Material 3 Expressive Connected Button Group with morphing corners on selection.
 */
@Composable
fun <T> ExpressiveConnectedButtonGroup(
    options: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        options.forEachIndexed { idx, option ->
            val isSelected = option == selected
            val isFirst = idx == 0
            val isLast = idx == options.lastIndex

            val outerCorner by animateDpAsState(
                targetValue = if (isSelected) 20.dp else 18.dp,
                animationSpec = SonusMotion.SpatialExpressive,
                label = "conn_outer_$idx"
            )
            val innerCorner by animateDpAsState(
                targetValue = if (isSelected) 18.dp else 6.dp,
                animationSpec = SonusMotion.SpatialExpressive,
                label = "conn_inner_$idx"
            )

            val shape = RoundedCornerShape(
                topStart = if (isFirst) outerCorner else innerCorner,
                bottomStart = if (isFirst) outerCorner else innerCorner,
                topEnd = if (isLast) outerCorner else innerCorner,
                bottomEnd = if (isLast) outerCorner else innerCorner
            )

            val bg by animateColorAsState(
                targetValue = if (isSelected) colors.primaryContainer else colors.surfaceContainerHigh,
                animationSpec = SonusMotion.ColorExpressive,
                label = "conn_bg_$idx"
            )
            val fg by animateColorAsState(
                targetValue = if (isSelected) colors.onPrimaryContainer else colors.onSurfaceVariant,
                animationSpec = SonusMotion.ColorExpressive,
                label = "conn_fg_$idx"
            )

            Surface(
                shape = shape,
                color = bg,
                modifier = Modifier
                    .weight(1f)
                    .height(42.dp)
                    .clip(shape)
                    .clickable(enabled = enabled) {
                        SonusHaptics.tick(view)
                        onSelect(option)
                    }
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 8.dp)
                ) {
                    Text(
                        text = labelOf(option),
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = fg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * Seamless A/B Input vs Output sliding toggle with spring indicator.
 */
@Composable
fun ExpressiveAbSlidingToggle(
    showingOutput: Boolean,
    outputLabel: String,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val view = LocalView.current

    Surface(
        shape = CircleShape,
        color = colors.surfaceContainerHighest,
        modifier = modifier
            .height(38.dp)
            .clip(CircleShape)
            .clickable {
                SonusHaptics.toggle(view, !showingOutput)
                onToggle()
            }
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(3.dp)
        ) {
            val halfWidth = maxWidth / 2
            val thumbOffset by animateDpAsState(
                targetValue = if (showingOutput) halfWidth else 0.dp,
                animationSpec = SonusMotion.SpatialExpressive,
                label = "ab_thumb_offset"
            )
            val thumbColor by animateColorAsState(
                targetValue = if (showingOutput) colors.primary else colors.secondaryContainer,
                animationSpec = SonusMotion.ColorExpressive,
                label = "ab_thumb_color"
            )

            Box(
                modifier = Modifier
                    .offset(x = thumbOffset)
                    .width(halfWidth)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(thumbColor)
            )

            Row(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "A · Input",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (!showingOutput) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (!showingOutput) colors.onSecondaryContainer else colors.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "B · $outputLabel",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = if (showingOutput) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (showingOutput) colors.onPrimary else colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 4.dp)
                    )
                }
            }
        }
    }
}
