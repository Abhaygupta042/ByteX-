package com.example.viewmodel

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.NotebookAiAnalyzer
import com.example.audio.VernacularSpeechManager
import com.example.data.AnalyzedBlock
import com.example.data.BlockCategory
import com.example.data.CleanupMetrics
import com.example.data.ErrorEventDoc
import com.example.data.FeedbackLanguage
import com.example.data.FlywheelSampleDoc
import com.example.data.NotebookAnalysisResult
import com.example.data.NotebookScanDoc
import com.example.data.SampleNotebook
import com.example.firebase.LipiGuruRepository
import com.example.guardrails.DomainGuardrailEngine
import com.example.vision.CropUtils
import com.example.vision.LocalOfflineOcrFallback
import com.example.vision.NotebookPreprocessor
import com.google.firebase.firestore.FirebaseFirestoreException
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "LipiGuruVM"

enum class LipiTab(val label: String) {
    SCANNER("Scan"),
    ANALYTICS("Analytics"),
    FLYWHEEL("Flywheel"),
    BENCHMARK("Benchmark")
}

sealed interface DataUiState<out T> {
    data object Loading : DataUiState<Nothing>
    data class Success<T>(val data: T) : DataUiState<T>
    data class Error(val message: String) : DataUiState<Nothing>
}

sealed interface AnalysisUiState {
    data object Idle : AnalysisUiState
    data class Preprocessing(val studentName: String, val subject: String) : AnalysisUiState
    data class Analyzing(
        val originalBitmap: Bitmap,
        val cleanedBitmap: Bitmap,
        val metrics: CleanupMetrics,
        val studentName: String,
        val subject: String
    ) : AnalysisUiState
    data class Success(
        val originalBitmap: Bitmap,
        val cleanedBitmap: Bitmap,
        val result: NotebookAnalysisResult
    ) : AnalysisUiState
    data class Error(
        val message: String,
        val originalBitmap: Bitmap? = null,
        val cleanedBitmap: Bitmap? = null
    ) : AnalysisUiState
}

class LipiGuruViewModel(
    private val application: Application,
    private val repository: LipiGuruRepository,
    private val currentUserId: String,
    private val guardrailEngine: DomainGuardrailEngine = DomainGuardrailEngine(application),
    private val aiAnalyzer: NotebookAiAnalyzer = NotebookAiAnalyzer(),
    private val localOfflineOcr: LocalOfflineOcrFallback = LocalOfflineOcrFallback(),
    private val speechManager: VernacularSpeechManager = VernacularSpeechManager(application)
) : ViewModel() {

    private val _selectedTab = MutableStateFlow(LipiTab.SCANNER)
    val selectedTab: StateFlow<LipiTab> = _selectedTab.asStateFlow()

    private val _selectedLanguage = MutableStateFlow(FeedbackLanguage.HINGLISH)
    val selectedLanguage: StateFlow<FeedbackLanguage> = _selectedLanguage.asStateFlow()

    private val _studentName = MutableStateFlow("Aarav Sharma")
    val studentName: StateFlow<String> = _studentName.asStateFlow()

    private val _subject = MutableStateFlow("Mathematics")
    val subject: StateFlow<String> = _subject.asStateFlow()

    private val _analysisState = MutableStateFlow<AnalysisUiState>(AnalysisUiState.Idle)
    val analysisState: StateFlow<AnalysisUiState> = _analysisState.asStateFlow()

    private val _selectedBlockId = MutableStateFlow<String?>(null)
    val selectedBlockId: StateFlow<String?> = _selectedBlockId.asStateFlow()

    private val _showCleanedImage = MutableStateFlow(true)
    val showCleanedImage: StateFlow<Boolean> = _showCleanedImage.asStateFlow()

    private val _lowBandwidthMode = MutableStateFlow(false)
    val lowBandwidthMode: StateFlow<Boolean> = _lowBandwidthMode.asStateFlow()

    private val _verifyingBlock = MutableStateFlow<AnalyzedBlock?>(null)
    val verifyingBlock: StateFlow<AnalyzedBlock?> = _verifyingBlock.asStateFlow()

    private val _snackbarMessage = MutableStateFlow<String?>(null)
    val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

    val speakingId: StateFlow<String?> = speechManager.speakingId

    val scansState: StateFlow<DataUiState<List<NotebookScanDoc>>> = repository.observeScans(currentUserId)
        .map<List<NotebookScanDoc>, DataUiState<List<NotebookScanDoc>>> { DataUiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing scans", rootError)
            emit(DataUiState.Error(rootError.localizedMessage ?: "Failed to load scan history."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = DataUiState.Loading
        )

    val errorEventsState: StateFlow<DataUiState<List<ErrorEventDoc>>> = repository.observeErrorEvents(currentUserId)
        .map<List<ErrorEventDoc>, DataUiState<List<ErrorEventDoc>>> { DataUiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing error events", rootError)
            emit(DataUiState.Error(rootError.localizedMessage ?: "Failed to load teacher analytics."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = DataUiState.Loading
        )

    val flywheelState: StateFlow<DataUiState<List<FlywheelSampleDoc>>> = repository.observeFlywheelSamples(currentUserId)
        .map<List<FlywheelSampleDoc>, DataUiState<List<FlywheelSampleDoc>>> { DataUiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing flywheel samples", rootError)
            emit(DataUiState.Error(rootError.localizedMessage ?: "Failed to load flywheel dataset."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = DataUiState.Loading
        )

    fun selectTab(tab: LipiTab) {
        _selectedTab.value = tab
    }

    fun selectLanguage(lang: FeedbackLanguage) {
        _selectedLanguage.value = lang
    }

    fun updateStudentName(name: String) {
        _studentName.value = name.take(80)
    }

    fun updateSubject(subject: String) {
        _subject.value = subject.take(50)
    }

    fun toggleImageCleanupView(showCleaned: Boolean) {
        _showCleanedImage.value = showCleaned
    }

    fun toggleLowBandwidthMode(enabled: Boolean) {
        _lowBandwidthMode.value = enabled
    }

    fun selectBlock(blockId: String?) {
        _selectedBlockId.value = blockId
    }

    fun openMicroCropVerification(block: AnalyzedBlock) {
        _selectedBlockId.value = block.id
        _verifyingBlock.value = block
    }

    fun dismissMicroCropVerification() {
        _verifyingBlock.value = null
    }

    fun clearSnackbar() {
        _snackbarMessage.value = null
    }

    fun speakFeedback(id: String, text: String) {
        speechManager.speakOrStop(id, text, _selectedLanguage.value)
    }

    fun stopSpeaking() {
        speechManager.stop()
    }

    fun analyzeSampleNotebook(sample: SampleNotebook) {
        _selectedTab.value = LipiTab.SCANNER
        _studentName.value = sample.studentName
        _subject.value = sample.subject
        viewModelScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                BitmapFactory.decodeResource(application.resources, sample.drawableRes)
            }
            if (bitmap == null) {
                _analysisState.value = AnalysisUiState.Error("Could not decode sample notebook image.")
                return@launch
            }
            runAnalysisPipeline(bitmap, sample.studentName, sample.subject)
        }
    }

    fun analyzeCapturedBitmap(bitmap: Bitmap) {
        val student = _studentName.value.trim().ifBlank { "Student" }
        val subj = _subject.value.trim().ifBlank { "General" }
        viewModelScope.launch {
            runAnalysisPipeline(bitmap, student, subj)
        }
    }

    fun retryLastAnalysis() {
        val current = _analysisState.value
        val bitmap = when (current) {
            is AnalysisUiState.Error -> current.originalBitmap
            is AnalysisUiState.Success -> current.originalBitmap
            else -> null
        } ?: return
        analyzeCapturedBitmap(bitmap)
    }

    private suspend fun runAnalysisPipeline(
        sourceBitmap: Bitmap,
        student: String,
        subj: String
    ) {
        speechManager.stop()
        _selectedBlockId.value = null
        _verifyingBlock.value = null
        _analysisState.value = AnalysisUiState.Preprocessing(student, subj)

        var originalBmp: Bitmap? = null
        var cleanedBmp: Bitmap? = null
        try {
            val preprocessed = NotebookPreprocessor.preprocess(sourceBitmap)
            originalBmp = preprocessed.originalBitmap
            cleanedBmp = preprocessed.cleanedBitmap

            _analysisState.value = AnalysisUiState.Analyzing(
                originalBitmap = originalBmp,
                cleanedBitmap = cleanedBmp,
                metrics = preprocessed.metrics,
                studentName = student,
                subject = subj
            )

            val lang = _selectedLanguage.value
            var usedOfflineFallback = _lowBandwidthMode.value
            val rawVision = if (_lowBandwidthMode.value) {
                localOfflineOcr.recognizeLocally(cleanedBmp, lang)
            } else {
                try {
                    aiAnalyzer.analyzeNotebookPage(
                        cleanedBitmap = cleanedBmp,
                        subject = subj,
                        language = lang
                    )
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    if (isNetworkUnreachableError(e)) {
                        Log.w(TAG, "Cloud AI unreachable (offline/low-bandwidth); switching to on-device ML Kit OCR fallback", e)
                        usedOfflineFallback = true
                        _snackbarMessage.value = "Offline / low-bandwidth detected — switched to local on-device OCR."
                        localOfflineOcr.recognizeLocally(cleanedBmp, lang)
                    } else {
                        throw e
                    }
                }
            }

            val guardedBlocks = guardrailEngine.applyGuardrails(rawVision.blocks, lang)
            val draftResult = NotebookAnalysisResult(
                scanId = "",
                studentName = student,
                subject = subj,
                language = lang,
                detectedLanguages = rawVision.detectedLanguages,
                blocks = guardedBlocks,
                overallSummaryVernacular = rawVision.overallSummaryVernacular,
                cleanupMetrics = preprocessed.metrics,
                processedLocallyOffline = usedOfflineFallback
            )

            val savedScanId = if (usedOfflineFallback) {
                // Avoid blocking offline users on Firestore commit; still attempt non-fatal sync if queued
                repository.saveScanWithErrors(currentUserId, draftResult).getOrElse { "" }
            } else {
                repository.saveScanWithErrors(currentUserId, draftResult).getOrElse { err ->
                    Log.w(TAG, "Scan saved locally in UI but Firestore sync failed", err)
                    _snackbarMessage.value = "Analysis ready (cloud sync warning: ${err.localizedMessage ?: "retry shortly"})"
                    ""
                }
            }

            val finalResult = draftResult.copy(scanId = savedScanId)
            _analysisState.value = AnalysisUiState.Success(
                originalBitmap = originalBmp,
                cleanedBitmap = cleanedBmp,
                result = finalResult
            )

            // Auto-focus first Yellow doubt or first Red mistake for visual grounding
            val focusBlock = guardedBlocks.firstOrNull { it.category.isYellowDoubt }
                ?: guardedBlocks.firstOrNull { it.category.isRedMistake }
            _selectedBlockId.value = focusBlock?.id
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Notebook analysis timed out after failover", e)
            _analysisState.value = AnalysisUiState.Error(
                message = "Analysis timed out. You can retry or enable Low-Bandwidth Offline OCR above.",
                originalBitmap = originalBmp,
                cleanedBitmap = cleanedBmp
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Notebook analysis failed", e)
            _analysisState.value = AnalysisUiState.Error(
                message = e.localizedMessage ?: "Failed to analyze notebook page.",
                originalBitmap = originalBmp,
                cleanedBitmap = cleanedBmp
            )
        }
    }

    private fun isNetworkUnreachableError(error: Throwable): Boolean {
        val causes = generateSequence(error) { it.cause }.toList()
        val combinedMsg = causes.joinToString(" ") { it.message.orEmpty().lowercase() }
        // Never hide App Check (403) or invalid request (400) errors behind offline fallback
        if ("403" in combinedMsg || "400" in combinedMsg || "app check" in combinedMsg) {
            return false
        }
        return causes.any {
            it is UnknownHostException ||
                it is ConnectException ||
                it is NoRouteToHostException ||
                (it is IOException && ("unable to resolve host" in combinedMsg || "network is unreachable" in combinedMsg || "failed to connect" in combinedMsg))
        } || "unable to resolve host" in combinedMsg || "network is unreachable" in combinedMsg
    }

    fun confirmMicroCrop(
        block: AnalyzedBlock,
        confirmedLabel: String,
        method: String
    ) {
        val cleanLabel = confirmedLabel.trim()
        if (cleanLabel.isBlank()) return
        val currentState = _analysisState.value as? AnalysisUiState.Success ?: return

        val updatedBlocks = currentState.result.blocks.map { item ->
            if (item.id == block.id) {
                item.copy(
                    verifiedText = cleanLabel,
                    category = BlockCategory.CORRECT,
                    confidence = 1.0,
                    verifiedByHuman = true,
                    verificationMethod = method,
                    vernacularFeedback = "Verified as \"$cleanLabel\" and added to Data Flywheel."
                )
            } else {
                item
            }
        }

        val updatedResult = currentState.result.copy(blocks = updatedBlocks)
        _analysisState.value = currentState.copy(result = updatedResult)
        _verifyingBlock.value = null
        _selectedBlockId.value = block.id

        viewModelScope.launch {
            val cropBase64 = withContext(Dispatchers.Default) {
                val cropBmp = CropUtils.extractMicroCrop(currentState.originalBitmap, block.bbox)
                CropUtils.encodeCropToBase64(cropBmp)
            }

            val fwResult = repository.saveFlywheelSample(
                userId = currentUserId,
                studentName = updatedResult.studentName,
                subject = updatedResult.subject,
                block = block,
                confirmedLabel = cleanLabel,
                language = updatedResult.language.displayName,
                verificationMethod = method,
                cropBase64 = cropBase64
            )

            if (updatedResult.scanId.isNotBlank()) {
                repository.updateScanCounts(
                    userId = currentUserId,
                    scanId = updatedResult.scanId,
                    redCount = updatedResult.redCount,
                    yellowCount = updatedResult.yellowCount,
                    greenCount = updatedResult.greenCount
                )
            }

            fwResult.onSuccess {
                _snackbarMessage.value = "Verified \"$cleanLabel\" — added to Data Flywheel!"
            }.onFailure { err ->
                _snackbarMessage.value = "Verified locally; cloud save failed: ${err.localizedMessage ?: "error"}"
            }
        }
    }

    fun toggleErrorResolved(eventId: String, currentlyResolved: Boolean) {
        viewModelScope.launch {
            val res = repository.toggleErrorResolved(currentUserId, eventId, !currentlyResolved)
            res.onFailure { err ->
                _snackbarMessage.value = "Could not update error status: ${err.localizedMessage ?: "error"}"
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        localOfflineOcr.close()
        speechManager.shutdown()
    }
}
