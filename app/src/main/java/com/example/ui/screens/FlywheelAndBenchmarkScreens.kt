package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Dataset
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.FlywheelSampleDoc
import com.example.data.SampleNotebook
import com.example.data.SampleNotebooksCatalog
import com.example.ui.theme.ArGreenBorder
import com.example.ui.theme.ArGreenSurface
import com.example.ui.theme.ArGreenText
import com.example.ui.theme.ArRedBorder
import com.example.ui.theme.ArRedSurface
import com.example.ui.theme.ArRedText
import com.example.ui.theme.InkIndigo
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.SaffronBright
import com.example.viewmodel.DataUiState

@Composable
fun FlywheelExplorerScreen(
    flywheelState: DataUiState<List<FlywheelSampleDoc>>,
    onJumpToScanner: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedMethod by remember { mutableStateOf("all") }
    val samples = (flywheelState as? DataUiState.Success)?.data.orEmpty()
    val filtered = remember(samples, selectedMethod) {
        if (selectedMethod == "all") samples
        else samples.filter { it.verificationMethod == selectedMethod }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("flywheel_explorer_screen"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = InkIndigo,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Dataset,
                            contentDescription = null,
                            tint = SaffronBright,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "SELF-IMPROVING DATASET MOAT",
                            style = MaterialTheme.typography.labelSmall,
                            color = SaffronBright
                        )
                    }
                    Text(
                        text = "${samples.size} Verified Handwriting Crops",
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White
                    )
                    Text(
                        text = "Every 2-second Yellow Micro-Crop verification pairs a real messy Indian handwriting crop with human ground truth — turning uncertainty into a proprietary regional OCR dataset.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    "all" to "All (${samples.size})",
                    "tap_chip" to "1-Tap Chip",
                    "voice_confirm" to "Voice Confirm",
                    "custom_edit" to "Custom Edit"
                ).forEach { (key, label) ->
                    FilterChip(
                        selected = selectedMethod == key,
                        onClick = { selectedMethod = key },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = InkIndigo,
                            selectedLabelColor = Color.White
                        ),
                        modifier = Modifier.testTag("flywheel_filter_$key")
                    )
                }
            }
        }

        when (flywheelState) {
            is DataUiState.Loading -> {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(32.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
            }

            is DataUiState.Error -> {
                item {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ArRedSurface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = flywheelState.message,
                            color = ArRedText,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }

            is DataUiState.Success -> {
                if (filtered.isEmpty()) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(20.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "Start Building Your Flywheel",
                                    style = MaterialTheme.typography.titleMedium
                                )
                                Text(
                                    text = "Scan a handwritten page and tap any Yellow OCR doubt box to confirm the exact word via tap or voice. Verified micro-crops appear here immediately.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Button(
                                    onClick = onJumpToScanner,
                                    colors = ButtonDefaults.buttonColors(containerColor = InkIndigo),
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Text("Scan & Verify a Word")
                                }
                            }
                        }
                    }
                } else {
                    items(
                        items = filtered,
                        key = { it.id.ifBlank { "${it.confirmedLabel}_${it.createdAt}" } }
                    ) { sample ->
                        FlywheelFeedItemCard(sample = sample)
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
fun BenchmarkScreen(
    onRunLiveSample: (SampleNotebook) -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("benchmark_screen"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = InkIndigo,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Science,
                            contentDescription = null,
                            tint = SaffronBright,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "WHY NOT PLAIN OCR?",
                            style = MaterialTheme.typography.labelSmall,
                            color = SaffronBright
                        )
                    }
                    Text(
                        text = "Plain OCR vs LipiGuru Pipeline",
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White
                    )
                    Text(
                        text = "Generic OCR hallucinates on ruled Indian notebooks, breaks Devanagari matras, and confuses messy writing with student mistakes. Compare side-by-side and run any page live.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.85f)
                    )
                }
            }
        }

        items(SampleNotebooksCatalog.samples, key = { it.id }) { sample ->
            BenchmarkSampleCard(
                sample = sample,
                onRunLive = { onRunLiveSample(sample) }
            )
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }
}

@Composable
private fun BenchmarkSampleCard(
    sample: SampleNotebook,
    onRunLive: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Image(
                    painter = painterResource(id = sample.drawableRes),
                    contentDescription = sample.title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(width = 78.dp, height = 96.dp)
                        .clip(RoundedCornerShape(14.dp))
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            text = "${sample.scriptBadge} • ${sample.subject}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Text(
                        text = sample.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = sample.challengeSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Accuracy Bar Comparison
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                AccuracyBarRow(
                    label = "Baseline Plain OCR",
                    percent = sample.baselineAccuracyPct,
                    color = ArRedBorder
                )
                AccuracyBarRow(
                    label = "LipiGuru (Cleanup + Guardrails + HITL)",
                    percent = sample.lipiGuruAccuracyPct,
                    color = ArGreenBorder
                )
            }

            // Baseline Raw OCR Failure Box
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ArRedSurface,
                border = BorderStroke(1.dp, ArRedBorder.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Cancel,
                            contentDescription = null,
                            tint = ArRedBorder,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Baseline Raw OCR (Garbled / Missed Errors)",
                            style = MaterialTheme.typography.labelLarge,
                            color = ArRedText
                        )
                    }
                    Text(
                        text = sample.baselineOcrOutput,
                        fontFamily = MonoFontFamily,
                        style = MaterialTheme.typography.bodySmall,
                        color = ArRedText.copy(alpha = 0.9f)
                    )
                    Text(
                        text = sample.baselineFailureReason,
                        style = MaterialTheme.typography.bodySmall,
                        color = ArRedText
                    )
                }
            }

            // LipiGuru Pipeline Success Box
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ArGreenSurface,
                border = BorderStroke(1.dp, ArGreenBorder.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = ArGreenBorder,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "LipiGuru Pipeline Advantage",
                            style = MaterialTheme.typography.labelLarge,
                            color = ArGreenText
                        )
                    }
                    Text(
                        text = sample.lipiGuruHighlight,
                        style = MaterialTheme.typography.bodySmall,
                        color = ArGreenText
                    )
                }
            }

            Button(
                onClick = onRunLive,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = InkIndigo),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("benchmark_run_${sample.id}")
            ) {
                Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Run Live in AR Scanner", fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.width(4.dp))
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun AccuracyBarRow(label: String, percent: Int, color: Color) {
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = label, style = MaterialTheme.typography.labelMedium)
            Text(
                text = "$percent%",
                style = MaterialTheme.typography.labelSmall,
                color = color,
                fontWeight = FontWeight.Bold
            )
        }
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
        ) {
            drawRoundRect(
                color = color.copy(alpha = 0.16f),
                size = Size(size.width, size.height),
                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
            )
            drawRoundRect(
                color = color,
                size = Size(size.width * (percent / 100f).coerceIn(0f, 1f), size.height),
                cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
            )
        }
    }
}
