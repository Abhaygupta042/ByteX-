package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoGraph
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.Loop
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Verified
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.BlockCategory
import com.example.data.ErrorEventDoc
import com.example.data.FlywheelSampleDoc
import com.example.data.NotebookScanDoc
import com.example.ui.theme.ArGreenBorder
import com.example.ui.theme.ArGreenSurface
import com.example.ui.theme.ArGreenText
import com.example.ui.theme.ArRedBorder
import com.example.ui.theme.ArRedSurface
import com.example.ui.theme.ArRedText
import com.example.ui.theme.ArYellowBorder
import com.example.ui.theme.ArYellowSurface
import com.example.ui.theme.InkIndigo
import com.example.ui.theme.SaffronBright
import com.example.viewmodel.DataUiState
import com.example.vision.CropUtils

@Composable
fun TeacherAnalyticsScreen(
    scansState: DataUiState<List<NotebookScanDoc>>,
    errorEventsState: DataUiState<List<ErrorEventDoc>>,
    flywheelState: DataUiState<List<FlywheelSampleDoc>>,
    onToggleErrorResolved: (eventId: String, currentlyResolved: Boolean) -> Unit,
    onJumpToScanner: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedSubjectFilter by remember { mutableStateOf("All") }

    val allErrors = (errorEventsState as? DataUiState.Success)?.data.orEmpty()
    val allScans = (scansState as? DataUiState.Success)?.data.orEmpty()
    val allFlywheel = (flywheelState as? DataUiState.Success)?.data.orEmpty()

    val subjects = remember(allErrors, allScans) {
        val dynamicSubjects = (allErrors.map { it.subject } + allScans.map { it.subject })
            .filter { it.isNotBlank() }
            .distinct()
            .sorted()
        listOf("All") + dynamicSubjects
    }

    val filteredErrors = remember(allErrors, selectedSubjectFilter) {
        if (selectedSubjectFilter == "All") allErrors
        else allErrors.filter { it.subject.equals(selectedSubjectFilter, ignoreCase = true) }
    }

    val mathErrorsCount = filteredErrors.count { it.category == BlockCategory.MATH_ERROR.wireValue }
    val conceptualErrorsCount = filteredErrors.count { it.category == BlockCategory.CONCEPTUAL_ERROR.wireValue }
    val spellingErrorsCount = filteredErrors.count { it.category == BlockCategory.SPELLING_ERROR.wireValue }
    val resolvedCount = filteredErrors.count { it.resolved }
    val resolvedPct = if (filteredErrors.isEmpty()) 0 else (resolvedCount * 100) / filteredErrors.size

    val uniqueStudents = remember(allScans, allErrors, allFlywheel) {
        (allScans.map { it.studentName } + allErrors.map { it.studentName } + allFlywheel.map { it.studentName })
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .distinct()
    }

    // Aggregate common recurring Red mistakes across students
    val commonErrorClusters = remember(filteredErrors) {
        filteredErrors
            .groupBy { "${it.category}::${it.rawText.trim().lowercase().take(48)}" }
            .values
            .map { group ->
                val sample = group.first()
                CommonErrorCluster(
                    representative = sample,
                    occurrences = group.size,
                    affectedStudents = group.map { it.studentName }.distinct(),
                    unresolvedCount = group.count { !it.resolved }
                )
            }
            .sortedByDescending { it.occurrences }
    }

    // Per-student Red error summary
    val studentStats = remember(filteredErrors) {
        filteredErrors
            .groupBy { it.studentName.ifBlank { "Student" } }
            .map { (name, errs) ->
                StudentErrorSummary(
                    studentName = name,
                    totalRed = errs.size,
                    unresolvedRed = errs.count { !it.resolved },
                    topCategory = errs.groupingBy { it.category }.eachCount().maxByOrNull { it.value }?.key
                        ?: "math_error",
                    subjects = errs.map { it.subject }.distinct()
                )
            }
            .sortedByDescending { it.totalRed }
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("teacher_analytics_dashboard"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Dashboard Banner
        item {
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = InkIndigo,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.School,
                            contentDescription = null,
                            tint = SaffronBright,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "TEACHER ANALYTICS DASHBOARD",
                            style = MaterialTheme.typography.labelSmall,
                            color = SaffronBright
                        )
                    }
                    Text(
                        text = "Classroom Mistake Intelligence",
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White
                    )
                    Text(
                        text = "Aggregated Red mistake box statistics across students + live Data Flywheel verification feed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.82f)
                    )
                }
            }
        }

        // Loading / Error States
        if (errorEventsState is DataUiState.Loading || flywheelState is DataUiState.Loading) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator()
                }
            }
        }

        if (errorEventsState is DataUiState.Error) {
            item {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = ArRedSurface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = errorEventsState.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = ArRedText,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        }

        // KPI Grid (2x2)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AnalyticsKpiCard(
                        title = "Red Mistake Boxes",
                        value = "${filteredErrors.size}",
                        subtitle = "$resolvedPct% reviewed",
                        icon = Icons.Rounded.ErrorOutline,
                        accent = ArRedBorder,
                        modifier = Modifier.weight(1f)
                    )
                    AnalyticsKpiCard(
                        title = "Students Tracked",
                        value = "${uniqueStudents.size}",
                        subtitle = "${allScans.size} pages scanned",
                        icon = Icons.Rounded.Groups,
                        accent = InkIndigo,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AnalyticsKpiCard(
                        title = "Flywheel Verified",
                        value = "${allFlywheel.size}",
                        subtitle = "Human-labeled crops",
                        icon = Icons.Rounded.Loop,
                        accent = ArGreenBorder,
                        modifier = Modifier.weight(1f)
                    )
                    AnalyticsKpiCard(
                        title = "Top Error Type",
                        value = when {
                            filteredErrors.isEmpty() -> "—"
                            mathErrorsCount >= conceptualErrorsCount && mathErrorsCount >= spellingErrorsCount -> "Math"
                            conceptualErrorsCount >= spellingErrorsCount -> "Concept"
                            else -> "Spelling"
                        },
                        subtitle = "Across $selectedSubjectFilter",
                        icon = Icons.Rounded.AutoGraph,
                        accent = ArYellowBorder,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Subject Filter Chips
        if (subjects.size > 1) {
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    subjects.forEach { subj ->
                        FilterChip(
                            selected = selectedSubjectFilter == subj,
                            onClick = { selectedSubjectFilter = subj },
                            label = { Text(subj) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = InkIndigo,
                                selectedLabelColor = Color.White
                            ),
                            modifier = Modifier.testTag("analytics_subject_$subj")
                        )
                    }
                }
            }
        }

        // Red Mistake Category Distribution Chart (Compose Canvas)
        item {
            RedMistakeDistributionCard(
                mathCount = mathErrorsCount,
                conceptualCount = conceptualErrorsCount,
                spellingCount = spellingErrorsCount
            )
        }

        // Empty State CTA if no scans yet
        if (filteredErrors.isEmpty() && allFlywheel.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "No Student Notebooks Scanned Yet",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Scan any student notebook or tap a preloaded messy sample in the Scan tab to watch cross-student Red mistakes and Flywheel verifications populate live.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = onJumpToScanner,
                            colors = ButtonDefaults.buttonColors(containerColor = InkIndigo),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.testTag("analytics_goto_scanner_btn")
                        ) {
                            Text("Go to Notebook Scanner")
                        }
                    }
                }
            }
        }

        // Per-Student Breakdown
        if (studentStats.isNotEmpty()) {
            item {
                Text(
                    text = "STUDENT BREAKDOWN (${studentStats.size})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    studentStats.forEach { stat ->
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                            modifier = Modifier.width(190.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = stat.studentName,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = stat.subjects.joinToString(" • "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Surface(shape = RoundedCornerShape(8.dp), color = ArRedSurface) {
                                        Text(
                                            text = "${stat.totalRed} Red",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = ArRedText,
                                            fontWeight = FontWeight.Bold,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                        )
                                    }
                                    Text(
                                        text = "${stat.unresolvedRed} open",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Common Handwritten Mistakes Across Students
        if (commonErrorClusters.isNotEmpty()) {
            item {
                Text(
                    text = "COMMON HANDWRITTEN RED MISTAKES",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            items(
                items = filteredErrors.take(15),
                key = { it.id.ifBlank { "${it.scanId}_${it.rawText.hashCode()}" } }
            ) { event ->
                RedErrorAnalyticsRow(
                    event = event,
                    onToggleResolved = { onToggleErrorResolved(event.id, event.resolved) }
                )
            }
        }

        // Live Feed of Recent Data Flywheel Verifications
        item {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "RECENT DATA FLYWHEEL VERIFICATIONS (${allFlywheel.size})",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (allFlywheel.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No verified micro-crops yet. Tap any Yellow box in the Scanner to confirm a smudged word in 2 seconds.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else {
            items(
                items = allFlywheel.take(10),
                key = { it.id.ifBlank { "${it.confirmedLabel}_${it.createdAt}" } }
            ) { sample ->
                FlywheelFeedItemCard(sample = sample)
            }
        }

        item { Spacer(modifier = Modifier.height(20.dp)) }
    }
}

private data class CommonErrorCluster(
    val representative: ErrorEventDoc,
    val occurrences: Int,
    val affectedStudents: List<String>,
    val unresolvedCount: Int
)

private data class StudentErrorSummary(
    val studentName: String,
    val totalRed: Int,
    val unresolvedRed: Int,
    val topCategory: String,
    val subjects: List<String>
)

@Composable
private fun AnalyticsKpiCard(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = modifier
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
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = CircleShape,
                    color = accent.copy(alpha = 0.14f),
                    modifier = Modifier.size(28.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(16.dp))
                    }
                }
            }
            Text(
                text = value,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun RedMistakeDistributionCard(
    mathCount: Int,
    conceptualCount: Int,
    spellingCount: Int
) {
    val total = (mathCount + conceptualCount + spellingCount).coerceAtLeast(1)
    val bars = listOf(
        Triple("Math Step Errors", mathCount, ArRedBorder),
        Triple("Conceptual Errors", conceptualCount, Color(0xFFEA580C)),
        Triple("Spelling Errors", spellingCount, ArYellowBorder)
    )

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
            Text(
                text = "Red Mistake Box Breakdown",
                style = MaterialTheme.typography.titleMedium
            )
            bars.forEach { (label, count, color) ->
                val fraction = (count.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = label, style = MaterialTheme.typography.bodySmall)
                        Text(
                            text = "$count (${(fraction * 100).toInt()}%)",
                            style = MaterialTheme.typography.labelSmall,
                            color = color,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                    ) {
                        drawRoundRect(
                            color = color.copy(alpha = 0.14f),
                            size = Size(size.width, size.height),
                            cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                        )
                        if (fraction > 0f) {
                            drawRoundRect(
                                color = color,
                                topLeft = Offset.Zero,
                                size = Size(size.width * fraction, size.height),
                                cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun RedErrorAnalyticsRow(
    event: ErrorEventDoc,
    onToggleResolved: () -> Unit
) {
    val category = BlockCategory.fromWire(event.category)
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            1.dp,
            if (event.resolved) ArGreenBorder.copy(alpha = 0.45f) else ArRedBorder.copy(alpha = 0.45f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (event.resolved) ArGreenSurface else ArRedSurface
                    ) {
                        Text(
                            text = category.displayLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (event.resolved) ArGreenText else ArRedText,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                    Text(
                        text = "${event.studentName} • ${event.subject}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = "“${event.rawText}”",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = event.vernacularFeedback,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(
                onClick = onToggleResolved,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("resolve_error_btn_${event.id}")
            ) {
                Icon(
                    imageVector = if (event.resolved) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                    contentDescription = if (event.resolved) "Mark as unresolved" else "Mark mistake as reviewed",
                    tint = if (event.resolved) ArGreenBorder else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun FlywheelFeedItemCard(sample: FlywheelSampleDoc) {
    val cropBitmap = remember(sample.cropBase64) {
        CropUtils.decodeBase64ToBitmap(sample.cropBase64)?.asImageBitmap()
    }
    val methodBadge = when (sample.verificationMethod) {
        "voice_confirm" -> "Voice"
        "custom_edit" -> "Custom Edit"
        else -> "1-Tap Chip"
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, ArGreenBorder.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (cropBitmap != null) {
                Image(
                    bitmap = cropBitmap,
                    contentDescription = "Verified handwritten crop for ${sample.confirmedLabel}",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(width = 76.dp, height = 56.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF141D2E))
                )
            } else {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = ArGreenSurface,
                    modifier = Modifier.size(width = 76.dp, height = 56.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.Verified,
                            contentDescription = null,
                            tint = ArGreenBorder,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(shape = RoundedCornerShape(6.dp), color = ArGreenSurface) {
                        Text(
                            text = methodBadge,
                            style = MaterialTheme.typography.labelSmall,
                            color = ArGreenText,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    Surface(shape = RoundedCornerShape(6.dp), color = ArYellowSurface) {
                        Text(
                            text = "${(sample.confidenceBefore * 100).toInt()}% → 100%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
                Text(
                    text = "${sample.originalOcrText}  →  ${sample.confirmedLabel}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${sample.studentName} • ${sample.subject} • ${sample.language}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
