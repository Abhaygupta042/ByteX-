package com.example.data

import androidx.annotation.DrawableRes
import androidx.annotation.Keep
import com.example.R
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class FeedbackLanguage(
    val displayName: String,
    val nativeLabel: String,
    val localeTag: String
) {
    HINGLISH("Hinglish", "Hinglish", "hi-IN"),
    HINDI("Hindi", "हिन्दी", "hi-IN"),
    MARATHI("Marathi", "मराठी", "mr-IN"),
    TAMIL("Tamil", "தமிழ்", "ta-IN"),
    ENGLISH("English", "English", "en-IN");

    companion object {
        fun fromName(raw: String?): FeedbackLanguage =
            entries.firstOrNull { it.displayName.equals(raw, ignoreCase = true) || it.name.equals(raw, ignoreCase = true) }
                ?: HINGLISH
    }
}

enum class BlockCategory(val wireValue: String, val displayLabel: String) {
    CORRECT("correct", "Verified / Correct"),
    OCR_DOUBT("ocr_doubt", "Handwriting Doubt"),
    CONCEPTUAL_ERROR("conceptual_error", "Conceptual Error"),
    SPELLING_ERROR("spelling_error", "Spelling Error"),
    MATH_ERROR("math_error", "Math Step Error");

    val isRedMistake: Boolean
        get() = this == CONCEPTUAL_ERROR || this == SPELLING_ERROR || this == MATH_ERROR

    val isYellowDoubt: Boolean
        get() = this == OCR_DOUBT

    val isGreenVerified: Boolean
        get() = this == CORRECT

    companion object {
        fun fromWire(raw: String?): BlockCategory =
            entries.firstOrNull { it.wireValue.equals(raw?.trim(), ignoreCase = true) }
                ?: OCR_DOUBT
    }
}

data class BoundingBox(
    val ymin: Int,
    val xmin: Int,
    val ymax: Int,
    val xmax: Int
) {
    fun clamped(): BoundingBox {
        val top = ymin.coerceIn(0, 995)
        val left = xmin.coerceIn(0, 995)
        val bottom = ymax.coerceIn((top + 5).coerceAtMost(1000), 1000)
        val right = xmax.coerceIn((left + 5).coerceAtMost(1000), 1000)
        return BoundingBox(top, left, bottom, right)
    }
}

data class AnalyzedBlock(
    val id: String,
    val bbox: BoundingBox,
    val rawText: String,
    val verifiedText: String? = null,
    val scriptType: String = "en",
    val confidence: Double = 0.9,
    val category: BlockCategory = BlockCategory.CORRECT,
    val suggestedAlternatives: List<String> = emptyList(),
    val vernacularFeedback: String = "",
    val guardrailNote: String? = null,
    val verifiedByHuman: Boolean = false,
    val verificationMethod: String? = null
) {
    val activeText: String
        get() = verifiedText?.takeIf { it.isNotBlank() } ?: rawText
}

data class CleanupMetrics(
    val originalWidth: Int,
    val originalHeight: Int,
    val processedWidth: Int,
    val processedHeight: Int,
    val ruledLinesSuppressed: Int,
    val shadowCorrectionPercent: Int,
    val contrastGainPercent: Int,
    val durationMs: Long
)

data class NotebookAnalysisResult(
    val scanId: String,
    val studentName: String,
    val subject: String,
    val language: FeedbackLanguage,
    val detectedLanguages: List<String>,
    val blocks: List<AnalyzedBlock>,
    val overallSummaryVernacular: String,
    val cleanupMetrics: CleanupMetrics,
    val processedLocallyOffline: Boolean = false
) {
    val redCount: Int get() = blocks.count { it.category.isRedMistake }
    val yellowCount: Int get() = blocks.count { it.category.isYellowDoubt }
    val greenCount: Int get() = blocks.count { it.category.isGreenVerified }
}

// --- Firestore Models (@Keep + @IgnoreExtraProperties + @DocumentId + defaults) ---

@Keep
@IgnoreExtraProperties
data class NotebookScanDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val studentName: String = "",
    val subject: String = "",
    val language: String = "Hinglish",
    val overallSummary: String = "",
    val redCount: Long = 0L,
    val yellowCount: Long = 0L,
    val greenCount: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class ErrorEventDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val scanId: String = "",
    val studentName: String = "",
    val subject: String = "",
    val category: String = "math_error",
    val rawText: String = "",
    val vernacularFeedback: String = "",
    val language: String = "Hinglish",
    val resolved: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class FlywheelSampleDoc(
    @DocumentId val id: String = "",
    val userId: String = "",
    val studentName: String = "",
    val subject: String = "",
    val originalOcrText: String = "",
    val confirmedLabel: String = "",
    val language: String = "Hinglish",
    val verificationMethod: String = "tap_chip",
    val confidenceBefore: Double = 0.0,
    val cropBase64: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null
)

// --- Preloaded Messy Notebook Samples & Benchmark Cases ---

data class SampleNotebook(
    val id: String,
    val title: String,
    val studentName: String,
    val subject: String,
    val scriptBadge: String,
    val challengeSummary: String,
    @DrawableRes val drawableRes: Int,
    val baselineOcrOutput: String,
    val baselineFailureReason: String,
    val lipiGuruHighlight: String,
    val baselineAccuracyPct: Int,
    val lipiGuruAccuracyPct: Int
)

object SampleNotebooksCatalog {
    val samples: List<SampleNotebook> = listOf(
        SampleNotebook(
            id = "sample_math_quadratic",
            title = "Quadratic Steps + Strike-through",
            studentName = "Aarav Sharma",
            subject = "Mathematics",
            scriptBadge = "Hinglish + Math",
            challengeSummary = "Ruled lines, heavy pen strike-through, scrawled 'Factorise karo', and +1/-1 sign error in Step 3.",
            drawableRes = R.drawable.img_sample_math_hinglish_1797266041454,
            baselineOcrOutput = "Step 1: 2x2-5x+2=0\nStep 2: Factonse lcaro (slight scrawl)\n2x(x-2)+1(x-2)=0 [marked OK]\n2x#4x-x+2=0 [strike-through hallucinated]",
            baselineFailureReason = "Plain OCR reads crossed-out scribble as active math, mangles Hinglish 'Factorise karo', and misses the Step 3 sign flip (+1 instead of -1).",
            lipiGuruHighlight = "Ruled-line cleanup isolates strokes, Deterministic Math Guardrail flags Step 3 as RED sign error, and Micro-Crop verifies 'Factorise karo' in 2 seconds.",
            baselineAccuracyPct = 54,
            lipiGuruAccuracyPct = 96
        ),
        SampleNotebook(
            id = "sample_hindi_science",
            title = "Hindi-English Photosynthesis Notes",
            studentName = "Priya Verma",
            subject = "Science",
            scriptBadge = "Devanagari + EN",
            challengeSummary = "Code-mixed Hindi matras & shirorekha, smudged chemical equation missing '6' before O2, and unclear word 'अशोंषित'.",
            drawableRes = R.drawable.img_sample_hindi_science_1797266042798,
            baselineOcrOutput = "प्रकाश सश्लेषण ... 6CO2 + 6H2O -> C6H1206 + O2\nक्लोरोप्लास्ट (Oxygdens) की ऊशोंषित में तोन्वी है।",
            baselineFailureReason = "Plain OCR drops anusvara matras across ruled lines, silently hallucinates 'Oxygdens', and fails to catch the unbalanced O2 coefficient.",
            lipiGuruHighlight = "Matra-safe line suppression preserves Devanagari top bars, NCERT Science Guardrail flags unbalanced O2 as RED, and low-confidence matras trigger YELLOW Micro-Crop.",
            baselineAccuracyPct = 48,
            lipiGuruAccuracyPct = 95
        ),
        SampleNotebook(
            id = "sample_physics_newton",
            title = "Newton's Law + Shadow Crease",
            studentName = "Rohan Kumar",
            subject = "Physics",
            scriptBadge = "English + Formula",
            challengeSummary = "Desk lamp shadow gradient, conceptual formula swap ('Force = mass x velocity'), misspelled 'Accleration', and crossed-out calculation.",
            drawableRes = R.drawable.img_sample_hinglish_physics_1797266043737,
            baselineOcrOutput = "Force = mass x velocity [no error flagged]\n'a' is the Accleration m/s2\nF = 10 + 5 = 15N [crossed-out line merged]",
            baselineFailureReason = "Plain OCR cannot tell a spelling slip ('Accleration') from a conceptual error ('mass x velocity' = Momentum, not Force) and merges crossed-out work.",
            lipiGuruHighlight = "Illumination normalization lifts corner shadows, Physics Guardrail marks 'Force = mass × velocity' RED with Hinglish audio coach, and flags 'Accleration' for quick fix.",
            baselineAccuracyPct = 61,
            lipiGuruAccuracyPct = 97
        )
    )
}
