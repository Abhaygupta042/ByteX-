package com.example.ui.components

import android.graphics.Bitmap
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.AnalyzedBlock
import com.example.data.CleanupMetrics
import com.example.ui.theme.ArGreenBorder
import com.example.ui.theme.ArGreenFill
import com.example.ui.theme.ArRedBorder
import com.example.ui.theme.ArRedFill
import com.example.ui.theme.ArYellowBorder
import com.example.ui.theme.ArYellowFill
import com.example.ui.theme.InkIndigo
import com.example.ui.theme.SaffronBright

@Composable
fun InteractiveNotebookViewer(
    originalBitmap: Bitmap,
    cleanedBitmap: Bitmap,
    blocks: List<AnalyzedBlock>,
    metrics: CleanupMetrics,
    selectedBlockId: String?,
    showCleaned: Boolean,
    onToggleCleaned: (Boolean) -> Unit,
    onBlockTapped: (AnalyzedBlock) -> Unit,
    modifier: Modifier = Modifier
) {
    var compareSliderMode by remember { mutableStateOf(false) }
    var splitFraction by remember { mutableFloatStateOf(0.55f) }

    val origImage = remember(originalBitmap) { originalBitmap.asImageBitmap() }
    val cleanImage = remember(cleanedBitmap) { cleanedBitmap.asImageBitmap() }
    val aspectRatio = remember(originalBitmap) {
        (originalBitmap.width.toFloat() / originalBitmap.height.coerceAtLeast(1).toFloat())
            .coerceIn(0.55f, 1.6f)
    }

    val pulseTransition = rememberInfiniteTransition(label = "boxPulse")
    val pulseAlpha by pulseTransition.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(700, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulseAlpha"
    )

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 2.dp,
        modifier = modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f), RoundedCornerShape(22.dp))
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            // Top Controls: Original vs Cleaned vs Split Slider
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = !compareSliderMode && !showCleaned,
                    onClick = {
                        compareSliderMode = false
                        onToggleCleaned(false)
                    },
                    label = { Text("Original", style = MaterialTheme.typography.labelLarge) },
                    leadingIcon = {
                        Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = InkIndigo,
                        selectedLabelColor = Color.White,
                        selectedLeadingIconColor = Color.White
                    ),
                    modifier = Modifier.testTag("toggle_original_photo")
                )
                FilterChip(
                    selected = !compareSliderMode && showCleaned,
                    onClick = {
                        compareSliderMode = false
                        onToggleCleaned(true)
                    },
                    label = { Text("Cleaned", style = MaterialTheme.typography.labelLarge) },
                    leadingIcon = {
                        Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.tertiary,
                        selectedLabelColor = Color.White,
                        selectedLeadingIconColor = Color.White
                    ),
                    modifier = Modifier.testTag("toggle_cleaned_photo")
                )
                FilterChip(
                    selected = compareSliderMode,
                    onClick = { compareSliderMode = !compareSliderMode },
                    label = { Text("Wipe", style = MaterialTheme.typography.labelLarge) },
                    leadingIcon = {
                        Icon(Icons.Rounded.Compare, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = SaffronBright,
                        selectedLabelColor = InkIndigo,
                        selectedLeadingIconColor = InkIndigo
                    ),
                    modifier = Modifier.testTag("toggle_split_slider")
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // AR Notebook Photo + Normalized [0-1000] Bounding Box Canvas
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(aspectRatio)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF101828))
            ) {
                if (compareSliderMode) {
                    // Original underneath, Cleaned clipped on left of wipe divider
                    Image(
                        bitmap = origImage,
                        contentDescription = "Original handwritten notebook page",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize()
                    )
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val splitX = size.width * splitFraction
                        clipRect(left = 0f, top = 0f, right = splitX, bottom = size.height) {
                            drawImage(
                                image = cleanImage,
                                dstSize = androidx.compose.ui.unit.IntSize(
                                    size.width.toInt().coerceAtLeast(1),
                                    size.height.toInt().coerceAtLeast(1)
                                )
                            )
                        }
                        // Crisp divider line
                        drawLine(
                            color = SaffronBright,
                            start = Offset(splitX, 0f),
                            end = Offset(splitX, size.height),
                            strokeWidth = 4.dp.toPx()
                        )
                        drawCircle(
                            color = SaffronBright,
                            radius = 10.dp.toPx(),
                            center = Offset(splitX, size.height * 0.5f)
                        )
                    }
                } else {
                    Image(
                        bitmap = if (showCleaned) cleanImage else origImage,
                        contentDescription = if (showCleaned) "Cleaned handwritten notebook page" else "Original handwritten notebook page",
                        contentScale = ContentScale.FillBounds,
                        modifier = Modifier.fillMaxSize()
                    )
                }

                // Bounding Boxes Overlay (exact [0-1000] normalized mapping)
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(blocks) {
                            detectTapGestures { offset ->
                                val w = size.width.toFloat().coerceAtLeast(1f)
                                val h = size.height.toFloat().coerceAtLeast(1f)
                                val normX = (offset.x / w) * 1000f
                                val normY = (offset.y / h) * 1000f
                                // Find smallest bounding box containing the tap point
                                val hit = blocks
                                    .filter { b ->
                                        val box = b.bbox.clamped()
                                        normX >= box.xmin - 14 && normX <= box.xmax + 14 &&
                                            normY >= box.ymin - 14 && normY <= box.ymax + 14
                                    }
                                    .minByOrNull { b ->
                                        val box = b.bbox.clamped()
                                        (box.xmax - box.xmin) * (box.ymax - box.ymin)
                                    }
                                if (hit != null) {
                                    onBlockTapped(hit)
                                }
                            }
                        }
                        .testTag("ar_notebook_canvas")
                ) {
                    val canvasW = size.width
                    val canvasH = size.height

                    for (block in blocks) {
                        val box = block.bbox.clamped()
                        val left = (box.xmin / 1000f) * canvasW
                        val top = (box.ymin / 1000f) * canvasH
                        val right = (box.xmax / 1000f) * canvasW
                        val bottom = (box.ymax / 1000f) * canvasH
                        val rect = Rect(left, top, right, bottom)
                        val isSelected = block.id == selectedBlockId

                        val (borderColor, fillColor) = when {
                            block.category.isRedMistake -> ArRedBorder to ArRedFill
                            block.category.isYellowDoubt -> ArYellowBorder to ArYellowFill
                            else -> ArGreenBorder to ArGreenFill
                        }

                        // Soft tinted fill
                        drawRoundRect(
                            color = if (isSelected) fillColor.copy(alpha = 0.45f * pulseAlpha) else fillColor,
                            topLeft = rect.topLeft,
                            size = Size(rect.width, rect.height),
                            cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                        )

                        // Outer pulsing halo when selected (Click-to-Verify Visual Grounding)
                        if (isSelected) {
                            val pad = 4.dp.toPx()
                            drawRoundRect(
                                color = borderColor.copy(alpha = 0.65f * pulseAlpha),
                                topLeft = Offset(rect.left - pad, rect.top - pad),
                                size = Size(rect.width + pad * 2, rect.height + pad * 2),
                                cornerRadius = CornerRadius(11.dp.toPx(), 11.dp.toPx()),
                                style = Stroke(width = 3.dp.toPx())
                            )
                        }

                        // Primary bounding box stroke
                        drawRoundRect(
                            color = borderColor,
                            topLeft = rect.topLeft,
                            size = Size(rect.width, rect.height),
                            cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
                            style = Stroke(width = if (isSelected) 3.dp.toPx() else 2.dp.toPx())
                        )

                        // Corner indicator dot at top-left of box
                        drawCircle(
                            color = borderColor,
                            radius = if (isSelected) 5.5.dp.toPx() else 4.dp.toPx(),
                            center = Offset(rect.left + 2.dp.toPx(), rect.top + 2.dp.toPx())
                        )
                    }
                }

                // Floating legend pills on top corner of image
                if (compareSliderMode) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .padding(8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        OverlayBadge(text = "CLEANED", color = MaterialTheme.colorScheme.tertiary)
                        OverlayBadge(text = "ORIGINAL", color = InkIndigo)
                    }
                }
            }

            if (compareSliderMode) {
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Cleanup Wipe",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Slider(
                        value = splitFraction,
                        onValueChange = { splitFraction = it },
                        valueRange = 0.05f..0.95f,
                        colors = SliderDefaults.colors(
                            thumbColor = SaffronBright,
                            activeTrackColor = MaterialTheme.colorScheme.tertiary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("cleanup_wipe_slider")
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Legend + Real Preprocessing Telemetry Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    LegendDot("Doubt", ArYellowBorder)
                    LegendDot("Mistake", ArRedBorder)
                    LegendDot("Verified", ArGreenBorder)
                }
                Text(
                    text = "${metrics.ruledLinesSuppressed} lines cleaned • +${metrics.contrastGainPercent}% contrast • ${metrics.durationMs}ms",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun OverlayBadge(text: String, color: Color) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.9f)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
