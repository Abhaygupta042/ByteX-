package com.example.ai

import android.graphics.Bitmap
import android.util.Log
import com.example.data.AnalyzedBlock
import com.example.data.BlockCategory
import com.example.data.BoundingBox
import com.example.data.FeedbackLanguage
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.util.UUID

private const val TAG = "NotebookAiAnalyzer"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

data class RawVisionAnalysis(
    val detectedLanguages: List<String>,
    val blocks: List<AnalyzedBlock>,
    val overallSummaryVernacular: String
)

/**
 * Multimodal Vision-Language analyzer powered by Firebase AI Logic (`Firebase.ai`):
 * - Primary: `gemini-4-hydrogen` with `ThinkingLevel.LOW`
 * - Automatic transient failover: `gemini-3.5-flash-lite` with `ThinkingLevel.MINIMAL`
 * - Enforces strict Structured JSON via `Schema.obj(...)` and streams chunks into StringBuilder.
 */
class NotebookAiAnalyzer {

    private val blockSchema = Schema.obj(
        properties = mapOf(
            "id" to Schema.string(description = "Unique short identifier like blk_1"),
            "bbox" to Schema.array(
                items = Schema.integer(),
                description = "Tight bounding box [ymin, xmin, ymax, xmax] normalized 0 to 1000"
            ),
            "raw_text" to Schema.string(description = "Exact handwritten text transcribed from this box"),
            "script_type" to Schema.string(description = "One of: hi, en, hinglish, math, science"),
            "confidence" to Schema.double(description = "OCR confidence from 0.0 to 1.0. Use < 0.85 whenever handwriting is smudged, crossed-out, scrawled, or matra-ambiguous."),
            "category" to Schema.enumeration(
                values = listOf("correct", "ocr_doubt", "conceptual_error", "spelling_error", "math_error"),
                description = "Distinguish handwriting/OCR ambiguity (ocr_doubt) from genuine student mistakes (math_error, conceptual_error, spelling_error) and correct spans (correct)."
            ),
            "suggested_alternatives" to Schema.array(
                items = Schema.string(),
                description = "2 to 3 plausible corrected words or steps for quick tap verification"
            ),
            "vernacular_feedback" to Schema.string(description = "Warm, natural, conversational Indian tutor explanation in the requested language (NOT robotic translation)")
        )
    )

    private val analysisSchema = Schema.obj(
        properties = mapOf(
            "detected_languages" to Schema.array(
                items = Schema.string(),
                description = "List of detected scripts/domains such as hi, en, hinglish, math"
            ),
            "overall_summary_vernacular" to Schema.string(
                description = "2-sentence encouraging, conversational tutor summary in the requested vernacular language"
            ),
            "blocks" to Schema.array(
                items = blockSchema,
                description = "5 to 10 key coordinate-grounded handwritten spans/steps on the page, including mistakes, ambiguous/smudged words, and key correct steps"
            )
        )
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = analysisSchema
        maxOutputTokens = 8192
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW)
        )
    }

    private val fallbackModel: GenerativeModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL)
        )
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun analyzeNotebookPage(
        cleanedBitmap: Bitmap,
        subject: String,
        language: FeedbackLanguage
    ): RawVisionAnalysis {
        val languageGuidance = when (language) {
            FeedbackLanguage.HINGLISH -> "Conversational Indian Hinglish (natural Roman Hindi + English like a friendly Indian tutor, e.g., 'Step 3 mein +1 ki jagah -1 aayega, chalo check karte hain!')."
            FeedbackLanguage.HINDI -> "Natural, warm spoken Hindi in Devanagari script (not stiff textbook translation)."
            FeedbackLanguage.MARATHI -> "Natural, warm conversational Marathi in Devanagari script like an encouraging teacher."
            FeedbackLanguage.TAMIL -> "Natural, warm conversational Tamil script like a supportive tutor."
            FeedbackLanguage.ENGLISH -> "Warm, encouraging Indian classroom English, concise and clear."
        }

        val promptText = """
            You are LipiGuru, an expert Indian school teacher and multimodal handwriting analyst for NCERT students (Classes 6-12).
            Analyze this cleaned handwritten notebook page (Subject: $subject).
            
            STRICT INSTRUCTIONS:
            1. Extract 5 to 9 important handwritten blocks (headings, math/science steps, formulas, smudged/unclear words, and student errors) with accurate, tight bounding boxes [ymin, xmin, ymax, xmax] normalized strictly from 0 to 1000.
            2. Ignore scribbled/crossed-out strike-through mistakes when evaluating final answers unless highlighting them explicitly, and NEVER silently guess smudged or ambiguous words:
               - If a word has messy handwriting, smudged ink, broken Devanagari matra, or scrawled letters, set `confidence` between 0.50 and 0.80, set `category` to "ocr_doubt", and provide 2-3 smart `suggested_alternatives`.
               - If a student made a genuine math step error (sign error, wrong factorization, arithmetic slip), set `category` to "math_error" with `confidence >= 0.88`.
               - If a student wrote a wrong science/physics concept or unbalanced chemical equation (e.g., Force = mass x velocity or missing coefficient), set `category` to "conceptual_error" with `confidence >= 0.88`.
               - If a student clearly misspelled a domain word (e.g., "Accleration"), set `category` to "spelling_error".
               - If a step or note is written clearly and accurately, set `category` to "correct" with `confidence >= 0.90`.
            3. Write ALL `vernacular_feedback` and `overall_summary_vernacular` in: $languageGuidance
            4. Keep each `vernacular_feedback` concise (1-2 friendly sentences) so it sounds natural when spoken aloud via TTS.
        """.trimIndent()

        val multimodalPrompt = content {
            image(cleanedBitmap)
            text(promptText)
        }

        val jsonString = runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(multimodalPrompt).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                }
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("Gemini Vision returned an empty analysis response.")
        }

        return parseStructuredJson(jsonString)
    }

    private fun parseStructuredJson(jsonString: String): RawVisionAnalysis {
        val root = JSONObject(jsonString)

        val detectedLangs = mutableListOf<String>()
        val langsArr = root.optJSONArray("detected_languages")
        if (langsArr != null) {
            for (i in 0 until langsArr.length()) {
                val lang = langsArr.optString(i).trim()
                if (lang.isNotBlank()) detectedLangs.add(lang)
            }
        }

        val summary = root.optString("overall_summary_vernacular")
            .ifBlank { "Notebook analysis complete. Tap any highlighted box to verify or listen to feedback." }

        val blocks = mutableListOf<AnalyzedBlock>()
        val blocksArr = root.optJSONArray("blocks")
        if (blocksArr != null) {
            for (i in 0 until blocksArr.length()) {
                val obj = blocksArr.optJSONObject(i) ?: continue
                val bboxArr = obj.optJSONArray("bbox")
                val box = if (bboxArr != null && bboxArr.length() >= 4) {
                    BoundingBox(
                        ymin = bboxArr.optInt(0, 100),
                        xmin = bboxArr.optInt(1, 100),
                        ymax = bboxArr.optInt(2, 200),
                        xmax = bboxArr.optInt(3, 500)
                    ).clamped()
                } else {
                    BoundingBox(100 + i * 90, 100, 175 + i * 90, 850).clamped()
                }

                val alts = mutableListOf<String>()
                val altsArr = obj.optJSONArray("suggested_alternatives")
                if (altsArr != null) {
                    for (j in 0 until altsArr.length()) {
                        val alt = altsArr.optString(j).trim()
                        if (alt.isNotBlank()) alts.add(alt)
                    }
                }

                val rawText = obj.optString("raw_text").trim().ifBlank { "Handwritten span ${i + 1}" }
                val id = obj.optString("id").trim().ifBlank { "blk_${UUID.randomUUID().toString().take(6)}" }
                val scriptType = obj.optString("script_type").trim().ifBlank { "hinglish" }
                val confidence = obj.optDouble("confidence", 0.85).coerceIn(0.0, 1.0)
                val category = BlockCategory.fromWire(obj.optString("category"))
                val feedback = obj.optString("vernacular_feedback").trim()

                blocks.add(
                    AnalyzedBlock(
                        id = id,
                        bbox = box,
                        rawText = rawText,
                        scriptType = scriptType,
                        confidence = confidence,
                        category = category,
                        suggestedAlternatives = alts.distinct().take(3),
                        vernacularFeedback = feedback
                    )
                )
            }
        }

        return RawVisionAnalysis(
            detectedLanguages = detectedLangs.ifEmpty { listOf("hi", "en") },
            blocks = blocks,
            overallSummaryVernacular = summary
        )
    }
}
