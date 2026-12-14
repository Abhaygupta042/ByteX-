package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SignalWifiOff
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.example.data.AnalyzedBlock
import com.example.data.FeedbackLanguage
import com.example.data.SampleNotebook
import com.example.data.SampleNotebooksCatalog
import com.example.ui.components.InteractiveNotebookViewer
import com.example.ui.components.MicroCropVerificationSheet
import com.example.ui.theme.ArGreenBorder
import com.example.ui.theme.ArGreenSurface
import com.example.ui.theme.ArGreenText
import com.example.ui.theme.ArRedBorder
import com.example.ui.theme.ArRedSurface
import com.example.ui.theme.ArRedText
import com.example.ui.theme.ArYellowBorder
import com.example.ui.theme.ArYellowSurface
import com.example.ui.theme.ArYellowText
import com.example.ui.theme.InkIndigo
import com.example.ui.theme.SaffronBright
import com.example.viewmodel.AnalysisUiState
import com.example.vision.CropUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private val PRESET_STUDENTS = listOf("Aarav Sharma", "Priya Verma", "Rohan Kumar", "Meera Patel")
private val PRESET_SUBJECTS = listOf("Mathematics", "Science", "Physics", "Hindi")

@Composable
fun ScannerScreen(
    analysisState: AnalysisUiState,
    selectedLanguage: FeedbackLanguage,
    studentName: String,
    subject: String,
    selectedBlockId: String?,
    showCleanedImage: Boolean,
    lowBandwidthMode: Boolean,
    verifyingBlock: AnalyzedBlock?,
    speakingId: String?,
    onSelectLanguage: (FeedbackLanguage) -> Unit,
    onUpdateStudentName: (String) -> Unit,
    onUpdateSubject: (String) -> Unit,
    onAnalyzeBitmap: (Bitmap) -> Unit,
    onAnalyzeSample: (SampleNotebook) -> Unit,
    onRetry: () -> Unit,
    onToggleCleaned: (Boolean) -> Unit,
    onToggleLowBandwidthMode: (Boolean) -> Unit,
    onSelectBlock: (String?) -> Unit,
    onOpenVerify: (AnalyzedBlock) -> Unit,
    onDismissVerify: () -> Unit,
    onConfirmMicroCrop: (AnalyzedBlock, String, String) -> Unit,
    onSpeakFeedback: (String, String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var cameraNotice by remember { mutableStateOf<String?>(null) }

    fun decodeUriAndAnalyze(uri: Uri) {
        scope.launch {
            val bmp = withContext(Dispatchers.IO) {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        val src = ImageDecoder.createSource(context.contentResolver, uri)
                        ImageDecoder.decodeBitmap(src) { decoder, _, _ ->
                            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                            decoder.isMutableRequired = true
                        }
                    } else {
                        @Suppress("DEPRECATION")
                        MediaStore.Images.Media.getBitmap(context.contentResolver, uri)
                    }
                } catch (_: Exception) {
                    context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                }
            }
            if (bmp != null) {
                cameraNotice = null
                onAnalyzeBitmap(bmp)
            } else {
                cameraNotice = "Could not load selected notebook image. Please try another photo."
            }
        }
    }

    // Zero-permission Android Photo Picker (Play Policy compliant)
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) decodeUriAndAnalyze(uri)
    }

    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingCameraUri
        if (success && uri != null) {
            decodeUriAndAnalyze(uri)
        }
    }

    fun startCameraCapture() {
        try {
            val dir = File(context.cacheDir, "notebooks").apply { mkdirs() }
            val photoFile = File(dir, "notebook_${System.currentTimeMillis()}.jpg")
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                photoFile
            )
            pendingCameraUri = uri
            takePictureLauncher.launch(uri)
        } catch (_: Exception) {
            cameraNotice = "Camera unavailable right now. Upload a photo or tap a messy sample notebook below."
        }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startCameraCapture()
        } else {
            cameraNotice = "Camera permission denied. You can still upload a notebook photo via Photo Picker."
        }
    }

    // Micro-Crop Verification Modal Sheet when a Yellow box is selected for verification
    if (verifyingBlock != null && analysisState is AnalysisUiState.Success) {
        MicroCropVerificationSheet(
            block = verifyingBlock,
            sourceBitmap = analysisState.originalBitmap,
            language = selectedLanguage,
            onDismiss = onDismissVerify,
            onConfirm = { label, method -> onConfirmMicroCrop(verifyingBlock, label, method) }
        )
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWideScreen = maxWidth >= 760.dp

        if (isWideScreen && analysisState is AnalysisUiState.Success) {
            // Adaptive Split-Screen layout on tablets & foldables
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                LazyColumn(
                    modifier = Modifier
                        .weight(1.05f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    item {
                        CaptureControlHeader(
                            selectedLanguage = selectedLanguage,
                            studentName = studentName,
                            subject = subject,
                            lowBandwidthMode = lowBandwidthMode,
                            cameraNotice = cameraNotice,
                            onSelectLanguage = onSelectLanguage,
                            onUpdateStudentName = onUpdateStudentName,
                            onUpdateSubject = onUpdateSubject,
                            onToggleLowBandwidthMode = onToggleLowBandwidthMode,
                            onCameraClick = {
                                val hasCam = ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.CAMERA
                                ) == PackageManager.PERMISSION_GRANTED
                                if (hasCam) startCameraCapture()
                                else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                            },
                            onUploadClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            }
                        )
                    }
                    item {
                        InteractiveNotebookViewer(
                            originalBitmap = analysisState.originalBitmap,
                            cleanedBitmap = analysisState.cleanedBitmap,
                            blocks = analysisState.result.blocks,
                            metrics = analysisState.result.cleanupMetrics,
                            selectedBlockId = selectedBlockId,
                            showCleaned = showCleanedImage,
                            onToggleCleaned = onToggleCleaned,
                            onBlockTapped = { block ->
                                onSelectBlock(block.id)
                                if (block.category.isYellowDoubt) onOpenVerify(block)
                            }
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .weight(0.95f)
                        .fillMaxHeight(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    item {
                        AnalysisSummaryCard(
                            state = analysisState,
                            speakingId = speakingId,
                            onSpeak = onSpeakFeedback
                        )
                    }
                    items(
                        items = analysisState.result.blocks.sortedBy {
                            when {
                                it.category.isYellowDoubt -> 0
                                it.category.isRedMistake -> 1
                                else -> 2
                            }
                        },
                        key = { it.id }
                    ) { block ->
                        FeedbackBlockCard(
                            block = block,
                            sourceBitmap = analysisState.originalBitmap,
                            isSelected = block.id == selectedBlockId,
                            isSpeaking = speakingId == block.id,
                            language = analysisState.result.language,
                            onClick = { onSelectBlock(block.id) },
                            onVerifyClick = { onOpenVerify(block) },
                            onSpeakClick = { onSpeakFeedback(block.id, block.vernacularFeedback) }
                        )
                    }
                }
            }
        } else {
            // Mobile-first vertical stack
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    CaptureControlHeader(
                        selectedLanguage = selectedLanguage,
                        studentName = studentName,
                        subject = subject,
                        lowBandwidthMode = lowBandwidthMode,
                        cameraNotice = cameraNotice,
                        onSelectLanguage = onSelectLanguage,
                        onUpdateStudentName = onUpdateStudentName,
                        onUpdateSubject = onUpdateSubject,
                        onToggleLowBandwidthMode = onToggleLowBandwidthMode,
                        onCameraClick = {
                            val hasCam = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.CAMERA
                            ) == PackageManager.PERMISSION_GRANTED
                            if (hasCam) startCameraCapture()
                            else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                        },
                        onUploadClick = {
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    )
                }

                item {
                    QuickSampleNotebooksRow(onAnalyzeSample = onAnalyzeSample)
                }

                when (analysisState) {
                    is AnalysisUiState.Idle -> {
                        item { IdleScannerHeroCard(onTryFirstSample = { onAnalyzeSample(SampleNotebooksCatalog.samples.first()) }) }
                    }

                    is AnalysisUiState.Preprocessing -> {
                        item {
                            PipelineStatusCard(
                                stepTitle = "Step 1/3: Running OpenCV-Style Cleanup...",
                                subtitle = "Normalizing classroom shadow, suppressing ruled notebook lines while preserving Devanagari matras for ${analysisState.studentName}."
                            )
                        }
                    }

                    is AnalysisUiState.Analyzing -> {
                        item {
                            InteractiveNotebookViewer(
                                originalBitmap = analysisState.originalBitmap,
                                cleanedBitmap = analysisState.cleanedBitmap,
                                blocks = emptyList(),
                                metrics = analysisState.metrics,
                                selectedBlockId = null,
                                showCleaned = showCleanedImage,
                                onToggleCleaned = onToggleCleaned,
                                onBlockTapped = {}
                            )
                        }
                        item {
                            PipelineStatusCard(
                                stepTitle = if (lowBandwidthMode) {
                                    "Step 2/3: On-Device Offline OCR + NCERT Guardrails..."
                                } else {
                                    "Step 2/3: Gemini Vision + NCERT Guardrails..."
                                },
                                subtitle = if (lowBandwidthMode) {
                                    "Running bundled ML Kit Latin + Devanagari OCR locally with zero internet bandwidth."
                                } else {
                                    "Extracting [0–1000] bounding boxes, checking math/science steps, and crafting ${selectedLanguage.displayName} feedback."
                                }
                            )
                        }
                    }

                    is AnalysisUiState.Error -> {
                        item {
                            ErrorBannerCard(
                                message = analysisState.message,
                                canRetry = analysisState.originalBitmap != null,
                                onRetry = onRetry
                            )
                        }
                    }

                    is AnalysisUiState.Success -> {
                        item {
                            InteractiveNotebookViewer(
                                originalBitmap = analysisState.originalBitmap,
                                cleanedBitmap = analysisState.cleanedBitmap,
                                blocks = analysisState.result.blocks,
                                metrics = analysisState.result.cleanupMetrics,
                                selectedBlockId = selectedBlockId,
                                showCleaned = showCleanedImage,
                                onToggleCleaned = onToggleCleaned,
                                onBlockTapped = { block ->
                                    onSelectBlock(block.id)
                                    if (block.category.isYellowDoubt) onOpenVerify(block)
                                }
                            )
                        }

                        item {
                            AnalysisSummaryCard(
                                state = analysisState,
                                speakingId = speakingId,
                                onSpeak = onSpeakFeedback
                            )
                        }

                        val orderedBlocks = analysisState.result.blocks.sortedBy {
                            when {
                                it.category.isYellowDoubt -> 0
                                it.category.isRedMistake -> 1
                                else -> 2
                            }
                        }

                        items(items = orderedBlocks, key = { it.id }) { block ->
                            FeedbackBlockCard(
                                block = block,
                                sourceBitmap = analysisState.originalBitmap,
                                isSelected = block.id == selectedBlockId,
                                isSpeaking = speakingId == block.id,
                                language = analysisState.result.language,
                                onClick = { onSelectBlock(block.id) },
                                onVerifyClick = { onOpenVerify(block) },
                                onSpeakClick = { onSpeakFeedback(block.id, block.vernacularFeedback) }
                            )
                        }
                    }
                }

                item { Spacer(modifier = Modifier.height(16.dp)) }
            }
        }
    }
}

@Composable
private fun CaptureControlHeader(
    selectedLanguage: FeedbackLanguage,
    studentName: String,
    subject: String,
    lowBandwidthMode: Boolean,
    cameraNotice: String?,
    onSelectLanguage: (FeedbackLanguage) -> Unit,
    onUpdateStudentName: (String) -> Unit,
    onUpdateSubject: (String) -> Unit,
    onToggleLowBandwidthMode: (Boolean) -> Unit,
    onCameraClick: () -> Unit,
    onUploadClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 1.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Vernacular Feedback Language Strip
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "VERNACULAR FEEDBACK & VOICE",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FeedbackLanguage.entries.forEach { lang ->
                        FilterChip(
                            selected = lang == selectedLanguage,
                            onClick = { onSelectLanguage(lang) },
                            label = {
                                Text(
                                    text = lang.nativeLabel,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = InkIndigo,
                                selectedLabelColor = Color.White
                            ),
                            modifier = Modifier.testTag("lang_chip_${lang.displayName.lowercase()}")
                        )
                    }
                }
            }

            // Student & Subject Tagging for Cross-Student Teacher Analytics
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = studentName,
                    onValueChange = onUpdateStudentName,
                    label = { Text("Student") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1.1f)
                        .testTag("student_name_input")
                )
                OutlinedTextField(
                    value = subject,
                    onValueChange = onUpdateSubject,
                    label = { Text("Subject") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(0.9f)
                        .testTag("subject_input")
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                PRESET_STUDENTS.forEach { preset ->
                    Surface(
                        shape = CircleShape,
                        color = if (studentName == preset) MaterialTheme.colorScheme.secondaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { onUpdateStudentName(preset) }
                    ) {
                        Text(
                            text = preset.substringBefore(" "),
                            style = MaterialTheme.typography.labelMedium,
                            color = if (studentName == preset) MaterialTheme.colorScheme.onSecondaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
                PRESET_SUBJECTS.forEach { subj ->
                    Surface(
                        shape = CircleShape,
                        color = if (subject == subj) MaterialTheme.colorScheme.tertiaryContainer
                        else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { onUpdateSubject(subj) }
                    ) {
                        Text(
                            text = subj,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (subject == subj) MaterialTheme.colorScheme.onTertiaryContainer
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // Primary Capture Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onCameraClick,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = InkIndigo),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("capture_camera_button")
                ) {
                    Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Scan Notebook", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onUploadClick,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("upload_photo_button")
                ) {
                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Upload Page", fontWeight = FontWeight.SemiBold)
                }
            }

            // Low-Bandwidth / Offline Local OCR Fallback Toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = lowBandwidthMode,
                    onClick = { onToggleLowBandwidthMode(!lowBandwidthMode) },
                    label = {
                        Text(
                            text = if (lowBandwidthMode) {
                                "Offline Local OCR: ON (Zero-Bandwidth)"
                            } else {
                                "Low-Bandwidth Offline OCR Fallback"
                            },
                            style = MaterialTheme.typography.labelMedium
                        )
                    },
                    leadingIcon = {
                        Icon(
                            Icons.Rounded.SignalWifiOff,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = ArYellowSurface,
                        selectedLabelColor = ArYellowText,
                        selectedLeadingIconColor = ArYellowBorder
                    ),
                    modifier = Modifier.testTag("toggle_offline_ocr_mode")
                )
            }

            if (cameraNotice != null) {
                Text(
                    text = cameraNotice,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

@Composable
private fun QuickSampleNotebooksRow(
    onAnalyzeSample: (SampleNotebook) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = "TRY REAL MESSY NOTEBOOK SAMPLES (1-TAP LIVE AI)",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(SampleNotebooksCatalog.samples, key = { it.id }) { sample ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .width(228.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { onAnalyzeSample(sample) }
                        .testTag("sample_card_${sample.id}")
                ) {
                    Row(
                        modifier = Modifier.padding(10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Image(
                            painter = painterResource(id = sample.drawableRes),
                            contentDescription = sample.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(58.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer
                            ) {
                                Text(
                                    text = sample.scriptBadge,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = sample.title,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${sample.studentName} • ${sample.subject}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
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

@Composable
private fun IdleScannerHeroCard(onTryFirstSample: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = InkIndigo,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = SaffronBright,
                    modifier = Modifier.size(22.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Ready for Messy Handwritten Pages",
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White
                )
            }
            Text(
                text = "Snap any Hindi, Hinglish, English, or Math page. LipiGuru removes ruled lines, separates Yellow handwriting doubts from Red student errors, and explains fixes aloud.",
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.84f)
            )
            Button(
                onClick = onTryFirstSample,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = SaffronBright,
                    contentColor = InkIndigo
                ),
                modifier = Modifier
                    .height(48.dp)
                    .testTag("try_demo_sample_button")
            ) {
                Text("Analyze Quadratic Math Sample", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun PipelineStatusCard(stepTitle: String, subtitle: String) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            CircularProgressIndicator(
                modifier = Modifier.size(28.dp),
                strokeWidth = 3.dp,
                color = MaterialTheme.colorScheme.tertiary
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(text = stepTitle, style = MaterialTheme.typography.titleSmall)
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ErrorBannerCard(
    message: String,
    canRetry: Boolean,
    onRetry: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = ArRedSurface,
        border = BorderStroke(1.dp, ArRedBorder.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = ArRedBorder)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Analysis Error",
                    style = MaterialTheme.typography.titleSmall,
                    color = ArRedText
                )
            }
            Text(text = message, style = MaterialTheme.typography.bodyMedium, color = ArRedText)
            if (canRetry) {
                Button(
                    onClick = onRetry,
                    colors = ButtonDefaults.buttonColors(containerColor = ArRedBorder),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.testTag("retry_analysis_button")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Retry Analysis")
                }
            }
        }
    }
}

@Composable
private fun AnalysisSummaryCard(
    state: AnalysisUiState.Success,
    speakingId: String?,
    onSpeak: (String, String) -> Unit
) {
    val result = state.result
    val isSpeakingSummary = speakingId == "summary_${result.scanId}"

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = InkIndigo,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${result.studentName} • ${result.subject}",
                        style = MaterialTheme.typography.labelMedium,
                        color = SaffronBright
                    )
                    Text(
                        text = if (result.processedLocallyOffline) {
                            "Offline Local OCR (${result.language.nativeLabel})"
                        } else {
                            "Tutor Summary (${result.language.nativeLabel})"
                        },
                        style = MaterialTheme.typography.titleMedium,
                        color = Color.White
                    )
                }
                FilledTonalButton(
                    onClick = { onSpeak("summary_${result.scanId}", result.overallSummaryVernacular) },
                    shape = CircleShape,
                    colors = ButtonDefaults.filledTonalButtonColors(
                        containerColor = if (isSpeakingSummary) SaffronBright else Color.White.copy(alpha = 0.16f),
                        contentColor = if (isSpeakingSummary) InkIndigo else Color.White
                    ),
                    modifier = Modifier.testTag("play_summary_audio_button")
                ) {
                    Icon(
                        imageVector = if (isSpeakingSummary) Icons.Rounded.StopCircle else Icons.Rounded.VolumeUp,
                        contentDescription = "Listen to vernacular summary",
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isSpeakingSummary) "Stop" else "Listen")
                }
            }

            Text(
                text = result.overallSummaryVernacular,
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.92f)
            )

            // Tri-color count chips
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CountBadge("${result.yellowCount} Yellow Doubt", ArYellowBorder)
                CountBadge("${result.redCount} Red Mistake", ArRedBorder)
                CountBadge("${result.greenCount} Green Verified", ArGreenBorder)
            }
        }
    }
}

@Composable
private fun CountBadge(text: String, color: Color) {
    Surface(
        shape = CircleShape,
        color = color.copy(alpha = 0.24f),
        border = BorderStroke(1.dp, color.copy(alpha = 0.7f))
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = Color.White,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun FeedbackBlockCard(
    block: AnalyzedBlock,
    sourceBitmap: Bitmap,
    isSelected: Boolean,
    isSpeaking: Boolean,
    language: FeedbackLanguage,
    onClick: () -> Unit,
    onVerifyClick: () -> Unit,
    onSpeakClick: () -> Unit
) {
    val (accentColor, bgColor, textColor, icon) = when {
        block.category.isRedMistake -> Quad(ArRedBorder, ArRedSurface, ArRedText, Icons.Rounded.ErrorOutline)
        block.category.isYellowDoubt -> Quad(ArYellowBorder, ArYellowSurface, ArYellowText, Icons.Rounded.HelpOutline)
        else -> Quad(ArGreenBorder, ArGreenSurface, ArGreenText, Icons.Rounded.CheckCircle)
    }

    val miniCrop = remember(block.id, block.category, sourceBitmap) {
        if (block.category.isYellowDoubt) {
            CropUtils.extractMicroCrop(sourceBitmap, block.bbox).asImageBitmap()
        } else null
    }

    Card(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(
            width = if (isSelected) 2.5.dp else 1.dp,
            color = if (isSelected) accentColor else accentColor.copy(alpha = 0.45f)
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = if (isSelected) 4.dp else 1.dp),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("feedback_card_${block.id}")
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
                Surface(shape = RoundedCornerShape(8.dp), color = bgColor) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(icon, contentDescription = null, tint = accentColor, modifier = Modifier.size(14.dp))
                        Text(
                            text = if (block.verifiedByHuman) "Human Verified" else block.category.displayLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = textColor,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Text(
                    text = "${block.scriptType.uppercase()} • ${(block.confidence * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            // Extracted / Verified handwritten text
            Text(
                text = "“${block.activeText}”",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = FontWeight.Bold
            )

            // Inline Micro-Crop Preview for Yellow Doubt cards
            if (miniCrop != null) {
                Image(
                    bitmap = miniCrop,
                    contentDescription = "Word micro-crop preview",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(68.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFF141D2E))
                        .border(1.5.dp, ArYellowBorder, RoundedCornerShape(10.dp))
                        .padding(4.dp)
                )
            }

            if (block.vernacularFeedback.isNotBlank()) {
                Text(
                    text = block.vernacularFeedback,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (!block.guardrailNote.isNullOrBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = block.guardrailNote,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.tertiary
                    )
                }
            }

            // Action row: 2s Micro-Crop Verify for Yellow, Voice Audio Explanation for Red
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (block.category.isYellowDoubt) {
                    Button(
                        onClick = onVerifyClick,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = ArYellowBorder,
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("verify_microcrop_btn_${block.id}")
                    ) {
                        Icon(Icons.Rounded.ZoomIn, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("2s Micro-Crop Verify", fontWeight = FontWeight.Bold)
                    }
                }

                if (block.vernacularFeedback.isNotBlank()) {
                    FilledTonalButton(
                        onClick = onSpeakClick,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (isSpeaking) InkIndigo else bgColor,
                            contentColor = if (isSpeaking) Color.White else textColor
                        ),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("play_voice_btn_${block.id}")
                    ) {
                        Icon(
                            imageVector = if (isSpeaking) Icons.Rounded.GraphicEq else Icons.Rounded.VolumeUp,
                            contentDescription = "Play voice explanation",
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (isSpeaking) "Playing..." else "Play ${language.nativeLabel}",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                }
            }
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
