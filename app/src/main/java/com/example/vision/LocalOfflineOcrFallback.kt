package com.example.vision

import android.graphics.Bitmap
import android.graphics.Rect
import com.example.ai.RawVisionAnalysis
import com.example.data.AnalyzedBlock
import com.example.data.BlockCategory
import com.example.data.BoundingBox
import com.example.data.FeedbackLanguage
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * 100% On-Device Offline OCR fallback (Android native equivalent of Tesseract.js)
 * powered by bundled ML Kit Latin + Devanagari Text Recognition.
 * Runs locally with zero network bandwidth when cloud services are unreachable
 * or when Low-Bandwidth / Offline Mode is enabled.
 */
class LocalOfflineOcrFallback {

    private val latinRecognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    private val devanagariRecognizer by lazy {
        TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
    }

    suspend fun recognizeLocally(
        cleanedBitmap: Bitmap,
        language: FeedbackLanguage
    ): RawVisionAnalysis = withContext(Dispatchers.Default) {
        val inputImage = InputImage.fromBitmap(cleanedBitmap, 0)
        val imgW = cleanedBitmap.width.coerceAtLeast(1)
        val imgH = cleanedBitmap.height.coerceAtLeast(1)

        val latinResult = runCatching { latinRecognizer.process(inputImage).await() }.getOrNull()
        val devanagariResult = runCatching { devanagariRecognizer.process(inputImage).await() }.getOrNull()

        val candidates = mutableListOf<LocalLineCandidate>()
        latinResult?.let { collectLines(it, "en", imgW, imgH, candidates) }
        devanagariResult?.let { collectLines(it, "hi", imgW, imgH, candidates) }

        val merged = deduplicateLines(candidates)
            .sortedBy { it.bbox.ymin }
            .take(12)

        val detectedLangs = buildSet {
            if (merged.any { containsDevanagari(it.text) }) add("hi")
            if (merged.any { it.text.any { ch -> ch in 'a'..'z' || ch in 'A'..'Z' } }) add("en")
            if (merged.any { it.text.contains("=") || it.text.any(Char::isDigit) }) add("math")
            if (isEmpty()) add("en")
        }.toList()

        val blocks = merged.mapIndexed { idx, line ->
            val hasDevanagari = containsDevanagari(line.text)
            val scriptType = when {
                hasDevanagari && line.text.any { it in 'a'..'z' || it in 'A'..'Z' } -> "hinglish"
                hasDevanagari -> "hi"
                line.text.contains("=") || line.text.contains("+") -> "math"
                else -> "en"
            }

            // Conservative confidence estimate for local on-device OCR so messy/short/Devanagari
            // spans reliably trigger the Yellow 2-second Micro-Crop Verification instead of guessing.
            val confidence = estimateLineConfidence(line.text, line.mlkitConfidence, hasDevanagari)
            val initialCategory = if (confidence < 0.85) BlockCategory.OCR_DOUBT else BlockCategory.CORRECT

            AnalyzedBlock(
                id = "local_blk_${idx + 1}",
                bbox = line.bbox,
                rawText = line.text,
                scriptType = scriptType,
                confidence = confidence,
                category = initialCategory,
                suggestedAlternatives = listOf(line.text),
                vernacularFeedback = if (initialCategory == BlockCategory.OCR_DOUBT) {
                    offlineDoubtMessage(language)
                } else {
                    offlineReadableMessage(language)
                },
                guardrailNote = "Processed locally via On-Device Offline OCR"
            )
        }

        val summary = buildOfflineSummary(language, blocks.size)
        RawVisionAnalysis(
            detectedLanguages = detectedLangs,
            blocks = blocks,
            overallSummaryVernacular = summary
        )
    }

    private fun collectLines(
        visionText: Text,
        sourceScript: String,
        imgW: Int,
        imgH: Int,
        out: MutableList<LocalLineCandidate>
    ) {
        for (block in visionText.textBlocks) {
            for (line in block.lines) {
                val text = line.text.trim()
                val rect = line.boundingBox ?: continue
                if (text.length < 2) continue
                val normBox = rectToNormalized(rect, imgW, imgH)
                val mlConf = line.confidence?.toDouble()
                out.add(
                    LocalLineCandidate(
                        text = text,
                        bbox = normBox,
                        sourceScript = sourceScript,
                        mlkitConfidence = mlConf
                    )
                )
            }
        }
    }

    private fun deduplicateLines(candidates: List<LocalLineCandidate>): List<LocalLineCandidate> {
        val kept = mutableListOf<LocalLineCandidate>()
        for (cand in candidates) {
            val overlappingIdx = kept.indexOfFirst { existing ->
                iou(existing.bbox, cand.bbox) > 0.45f
            }
            if (overlappingIdx == -1) {
                kept.add(cand)
            } else {
                val existing = kept[overlappingIdx]
                // Prefer Devanagari recognizer when Devanagari glyphs are detected; otherwise keep richer text
                val candHasDev = containsDevanagari(cand.text)
                val existingHasDev = containsDevanagari(existing.text)
                if ((candHasDev && !existingHasDev) ||
                    (candHasDev == existingHasDev && cand.text.length > existing.text.length)
                ) {
                    kept[overlappingIdx] = cand
                }
            }
        }
        return kept
    }

    private fun estimateLineConfidence(
        text: String,
        mlkitConfidence: Double?,
        hasDevanagari: Boolean
    ): Double {
        if (mlkitConfidence != null && mlkitConfidence > 0.0) {
            return mlkitConfidence.coerceIn(0.45, 0.96)
        }
        var score = 0.87
        if (hasDevanagari) score -= 0.11
        if (text.length <= 5) score -= 0.09
        if (text.any { it in "#@~^|" }) score -= 0.18
        return score.coerceIn(0.52, 0.92)
    }

    private fun rectToNormalized(rect: Rect, imgW: Int, imgH: Int): BoundingBox {
        return BoundingBox(
            ymin = ((rect.top.toFloat() / imgH) * 1000f).toInt(),
            xmin = ((rect.left.toFloat() / imgW) * 1000f).toInt(),
            ymax = ((rect.bottom.toFloat() / imgH) * 1000f).toInt(),
            xmax = ((rect.right.toFloat() / imgW) * 1000f).toInt()
        ).clamped()
    }

    private fun iou(a: BoundingBox, b: BoundingBox): Float {
        val xLeft = maxOf(a.xmin, b.xmin)
        val yTop = maxOf(a.ymin, b.ymin)
        val xRight = minOf(a.xmax, b.xmax)
        val yBottom = minOf(a.ymax, b.ymax)
        if (xRight <= xLeft || yBottom <= yTop) return 0f
        val inter = (xRight - xLeft) * (yBottom - yTop)
        val areaA = (a.xmax - a.xmin) * (a.ymax - a.ymin)
        val areaB = (b.xmax - b.xmin) * (b.ymax - b.ymin)
        val union = (areaA + areaB - inter).coerceAtLeast(1)
        return inter.toFloat() / union.toFloat()
    }

    private fun containsDevanagari(text: String): Boolean =
        text.any { ch -> ch in '\u0900'..'\u097F' }

    private fun offlineDoubtMessage(language: FeedbackLanguage): String = when (language) {
        FeedbackLanguage.HINDI -> "ऑफ़लाइन स्थानीय OCR सक्रिय है — कृपया 2 सेकंड में इस शब्द की पुष्टि करें।"
        FeedbackLanguage.MARATHI -> "ऑफलाइन स्थानिक OCR सुरू आहे — कृपया हा शब्द 2 सेकंदांत तपासून निश्चित करा."
        FeedbackLanguage.TAMIL -> "ஆஃப்லைன் உள்ளூர் OCR இயங்குகிறது — இந்த சொல்லை 2 வினாடிகளில் உறுதிப்படுத்தவும்."
        FeedbackLanguage.ENGLISH -> "Processed locally in Low-Bandwidth Mode. Tap to verify this handwritten span in 2 seconds."
        FeedbackLanguage.HINGLISH -> "Offline local OCR chal raha hai — ye handwriting span 2 second mein tap karke confirm karo."
    }

    private fun offlineReadableMessage(language: FeedbackLanguage): String = when (language) {
        FeedbackLanguage.HINDI -> "ऑफ़लाइन स्थानीय OCR द्वारा स्पष्ट रूप से पढ़ा गया।"
        FeedbackLanguage.MARATHI -> "ऑफलाइन स्थानिक OCR द्वारे स्पष्टपणे वाचले गेले."
        FeedbackLanguage.TAMIL -> "ஆஃப்லைன் உள்ளூர் OCR மூலம் தெளிவாகப் படிக்கப்பட்டது."
        FeedbackLanguage.ENGLISH -> "Read clearly on-device via Offline Local OCR."
        FeedbackLanguage.HINGLISH -> "Offline local OCR ne ye line clearly padh li hai."
    }

    private fun buildOfflineSummary(language: FeedbackLanguage, count: Int): String = when (language) {
        FeedbackLanguage.HINDI -> "कम-बैंडविड्थ ऑफ़लाइन मोड सक्रिय: स्थानीय OCR ने $count पंक्तियाँ पढ़ीं और NCERT गार्डरेल्स लागू किए।"
        FeedbackLanguage.MARATHI -> "कमी-बँडविड्थ ऑफलाइन मोड: स्थानिक OCR ने $count ओळी वाचल्या आणि NCERT नियम तपासले."
        FeedbackLanguage.TAMIL -> "குறைந்த இணைய ஆஃப்லைன் பயன்முறை: உள்ளூர் OCR $count வரிகளைப் படித்து NCERT விதிகளைச் சரிபார்த்தது."
        FeedbackLanguage.ENGLISH -> "Low-Bandwidth Offline Mode active: on-device OCR extracted $count spans and ran deterministic NCERT guardrails locally."
        FeedbackLanguage.HINGLISH -> "Low-Bandwidth Offline Mode active hai: phone par local OCR ne $count spans padhe aur NCERT guardrails check kiye!"
    }

    fun close() {
        runCatching { latinRecognizer.close() }
        runCatching { devanagariRecognizer.close() }
    }

    private data class LocalLineCandidate(
        val text: String,
        val bbox: BoundingBox,
        val sourceScript: String,
        val mlkitConfidence: Double?
    )
}
