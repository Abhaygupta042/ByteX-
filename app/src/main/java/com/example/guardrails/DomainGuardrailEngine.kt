package com.example.guardrails

import android.content.Context
import com.example.data.AnalyzedBlock
import com.example.data.BlockCategory
import com.example.data.FeedbackLanguage
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private data class FormulaRule(
    val id: String,
    val subject: String,
    val regex: Regex,
    val correctForm: String,
    val category: BlockCategory,
    val feedbackByLang: Map<String, String>
)

/**
 * Deterministic Domain Guardrail Engine backed by local `assets/ncert_kb.json`:
 * 1. Validates arithmetic equations & known NCERT formula traps -> forces RED (`math_error` / `conceptual_error`).
 * 2. Detects known student misspellings -> forces RED (`spelling_error`) with correction.
 * 3. Enforces hard confidence threshold (< 0.85) -> forces YELLOW (`ocr_doubt`) so low-confidence
 *    handwriting never silently hallucinates.
 * 4. Cross-checks ambiguous tokens against NCERT vocabulary via Levenshtein similarity to produce
 *    2-3 smart `suggestedAlternatives` for 2-Second Micro-Crop Verification.
 */
class DomainGuardrailEngine(context: Context) {

    private val allVocab: List<String>
    private val formulaRules: List<FormulaRule>
    private val commonMisspellings: Map<String, String>

    init {
        val rawJson = context.assets.open("ncert_kb.json").bufferedReader().use { it.readText() }
        val root = JSONObject(rawJson)

        val vocabList = mutableListOf<String>()
        val vocabObj = root.optJSONObject("vocabulary")
        if (vocabObj != null) {
            val keys = vocabObj.keys()
            while (keys.hasNext()) {
                val arr = vocabObj.optJSONArray(keys.next()) ?: continue
                for (i in 0 until arr.length()) {
                    val word = arr.optString(i)
                    if (word.isNotBlank()) vocabList.add(word)
                }
            }
        }
        allVocab = vocabList

        val rules = mutableListOf<FormulaRule>()
        val rulesArr = root.optJSONArray("formula_rules")
        if (rulesArr != null) {
            for (i in 0 until rulesArr.length()) {
                val item = rulesArr.getJSONObject(i)
                val fbMap = mutableMapOf<String, String>()
                val fbObj = item.optJSONObject("feedback")
                if (fbObj != null) {
                    val fKeys = fbObj.keys()
                    while (fKeys.hasNext()) {
                        val k = fKeys.next()
                        fbMap[k] = fbObj.optString(k)
                    }
                }
                rules.add(
                    FormulaRule(
                        id = item.optString("id"),
                        subject = item.optString("subject"),
                        regex = Regex(item.optString("wrong_pattern"), RegexOption.IGNORE_CASE),
                        correctForm = item.optString("correct_form"),
                        category = BlockCategory.fromWire(item.optString("category")),
                        feedbackByLang = fbMap
                    )
                )
            }
        }
        formulaRules = rules

        val misspellings = mutableMapOf<String, String>()
        val misObj = root.optJSONObject("common_misspellings")
        if (misObj != null) {
            val mKeys = misObj.keys()
            while (mKeys.hasNext()) {
                val k = mKeys.next()
                misspellings[k.lowercase()] = misObj.optString(k)
            }
        }
        commonMisspellings = misspellings
    }

    fun applyGuardrails(
        blocks: List<AnalyzedBlock>,
        language: FeedbackLanguage
    ): List<AnalyzedBlock> {
        return blocks.map { block -> evaluateBlock(block, language) }
    }

    private fun evaluateBlock(
        block: AnalyzedBlock,
        language: FeedbackLanguage
    ): AnalyzedBlock {
        val text = block.rawText.trim()
        val lower = text.lowercase()

        // 1. Check NCERT formula / conceptual traps first (high-precision deterministic RED)
        for (rule in formulaRules) {
            if (rule.regex.containsMatchIn(text)) {
                val localizedFb = rule.feedbackByLang[language.displayName]
                    ?: rule.feedbackByLang["Hinglish"]
                    ?: block.vernacularFeedback
                return block.copy(
                    category = rule.category,
                    vernacularFeedback = localizedFb,
                    suggestedAlternatives = (listOf(rule.correctForm) + block.suggestedAlternatives).distinct().take(3),
                    guardrailNote = "NCERT Guardrail verified: ${rule.id.replace('_', ' ')}"
                )
            }
        }

        // 2. Deterministic arithmetic check for simple equations like "10 + 5 = 18" or "12 * 3 = 30"
        val arithmeticError = detectArithmeticMismatch(text, language)
        if (arithmeticError != null) {
            return block.copy(
                category = BlockCategory.MATH_ERROR,
                vernacularFeedback = arithmeticError.first,
                suggestedAlternatives = (listOf(arithmeticError.second) + block.suggestedAlternatives).distinct().take(3),
                guardrailNote = "Deterministic Math Evaluator caught arithmetic slip"
            )
        }

        // 3. Check known common misspellings in student notes
        val misspelledMatch = commonMisspellings.entries.firstOrNull { (wrong, _) ->
            lower.contains(wrong)
        }
        if (misspelledMatch != null && !block.category.isRedMistake && block.confidence >= 0.85) {
            val correctWord = misspelledMatch.value
            val fb = block.vernacularFeedback.ifBlank {
                when (language) {
                    FeedbackLanguage.HINDI -> "यहाँ वर्तनी सुधारें: '${misspelledMatch.key}' के स्थान पर '$correctWord' लिखें।"
                    FeedbackLanguage.MARATHI -> "इथे स्पेलिंग तपासा: '${misspelledMatch.key}' ऐवजी '$correctWord' लिहा."
                    FeedbackLanguage.TAMIL -> "இங்கே எழுத்துப்பிழை உள்ளது: '${misspelledMatch.key}' என்பதற்கு பதில் '$correctWord' என எழுதவும்."
                    FeedbackLanguage.ENGLISH -> "Spelling slip: '${misspelledMatch.key}' should be spelled '$correctWord'."
                    FeedbackLanguage.HINGLISH -> "Yahan spelling thodi slip hui hai: '${misspelledMatch.key}' ki jagah '$correctWord' likhna sahi hoga."
                }
            }
            return block.copy(
                category = BlockCategory.SPELLING_ERROR,
                vernacularFeedback = fb,
                suggestedAlternatives = (listOf(correctWord) + block.suggestedAlternatives).distinct().take(3),
                guardrailNote = "NCERT Dictionary matched misspelling -> $correctWord"
            )
        }

        // 4. Hard Confidence Gate: NEVER silently guess when confidence < 0.85!
        if (block.confidence < 0.85 && !block.category.isRedMistake) {
            val kbSuggestions = findFuzzySuggestions(text, limit = 3)
            val mergedAlts = (block.suggestedAlternatives + kbSuggestions + listOf(text))
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinct()
                .take(3)

            val doubtFb = block.vernacularFeedback.ifBlank {
                when (language) {
                    FeedbackLanguage.HINDI -> "यह शब्द थोड़ा अस्पष्ट है (${(block.confidence * 100).toInt()}% विश्वास) — कृपया 2 सेकंड में सही शब्द चुनें।"
                    FeedbackLanguage.MARATHI -> "हा शब्द थोडा अस्पष्ट आहे (${(block.confidence * 100).toInt()}%) — कृपया योग्य पर्याय निवडा."
                    FeedbackLanguage.TAMIL -> "இந்த சொல் தெளிவாக இல்லை (${(block.confidence * 100).toInt()}%) — சரியான சொல்லைத் தேர்ந்தெடுக்கவும்."
                    FeedbackLanguage.ENGLISH -> "Handwriting looks slightly smudged (${(block.confidence * 100).toInt()}% confidence). Tap to confirm in 2 seconds."
                    FeedbackLanguage.HINGLISH -> "Ye word thoda unclear/smudged hai (${(block.confidence * 100).toInt()}% confidence) — 2 second mein sahi option tap karke confirm karo."
                }
            }

            return block.copy(
                category = BlockCategory.OCR_DOUBT,
                suggestedAlternatives = mergedAlts,
                vernacularFeedback = doubtFb,
                guardrailNote = "Confidence Gate (<85%) triggered HITL Micro-Crop"
            )
        }

        // 5. Enrich YELLOW doubts that model itself flagged with NCERT fuzzy suggestions
        if (block.category == BlockCategory.OCR_DOUBT) {
            val kbSuggestions = findFuzzySuggestions(text, limit = 3)
            val mergedAlts = (block.suggestedAlternatives + kbSuggestions + listOf(text))
                .map { it.trim() }
                .filter { it.isNotBlank() }
                .distinct()
                .take(3)
            return block.copy(
                suggestedAlternatives = mergedAlts,
                guardrailNote = block.guardrailNote ?: "NCERT KB suggested closest domain matches"
            )
        }

        return block
    }

    private fun detectArithmeticMismatch(
        text: String,
        language: FeedbackLanguage
    ): Pair<String, String>? {
        val pattern = Regex("""(?<!\w)(-?\d+(?:\.\d+)?)\s*([+\-*×x/])\s*(-?\d+(?:\.\d+)?)\s*=\s*(-?\d+(?:\.\d+)?)(?!\w)""")
        val match = pattern.find(text) ?: return null
        val a = match.groupValues[1].toDoubleOrNull() ?: return null
        val op = match.groupValues[2]
        val b = match.groupValues[3].toDoubleOrNull() ?: return null
        val claimed = match.groupValues[4].toDoubleOrNull() ?: return null

        val expected = when (op) {
            "+" -> a + b
            "-" -> a - b
            "*", "×", "x" -> a * b
            "/" -> if (b != 0.0) a / b else return null
            else -> return null
        }

        if (abs(expected - claimed) > 0.01) {
            val fmtExpected = if (expected % 1.0 == 0.0) expected.toInt().toString() else String.format("%.2f", expected)
            val fmtClaimed = if (claimed % 1.0 == 0.0) claimed.toInt().toString() else claimed.toString()
            val correctedExpr = "${match.groupValues[1]} $op ${match.groupValues[3]} = $fmtExpected"
            val fb = when (language) {
                FeedbackLanguage.HINDI -> "गणना में गलती है: ${match.groupValues[1]} $op ${match.groupValues[3]} का मान $fmtExpected होता है, $fmtClaimed नहीं।"
                FeedbackLanguage.MARATHI -> "गणनेत चूक आहे: ${match.groupValues[1]} $op ${match.groupValues[3]} चे उत्तर $fmtExpected येते, $fmtClaimed नाही."
                FeedbackLanguage.TAMIL -> "கணக்கீட்டுப் பிழை: ${match.groupValues[1]} $op ${match.groupValues[3]} = $fmtExpected, ஆனால் $fmtClaimed என எழுதியுள்ளீர்கள்."
                FeedbackLanguage.ENGLISH -> "Calculation check: ${match.groupValues[1]} $op ${match.groupValues[3]} equals $fmtExpected, not $fmtClaimed."
                FeedbackLanguage.HINGLISH -> "Calculation ek baar check karo: ${match.groupValues[1]} $op ${match.groupValues[3]} ka answer $fmtExpected hota hai, $fmtClaimed nahi!"
            }
            return fb to correctedExpr
        }
        return null
    }

    private fun findFuzzySuggestions(query: String, limit: Int): List<String> {
        val cleanQuery = query.trim().lowercase()
        if (cleanQuery.length < 2) return emptyList()

        val tokens = cleanQuery.split(Regex("""[\s,.;:()]+""")).filter { it.length >= 3 }
        val candidates = mutableListOf<Pair<String, Double>>()

        for (term in allVocab) {
            val termLower = term.lowercase()
            var bestScore = similarityRatio(cleanQuery, termLower)
            for (tok in tokens) {
                val s = similarityRatio(tok, termLower)
                if (s > bestScore) bestScore = s
            }
            if (bestScore >= 0.48) {
                candidates.add(term to bestScore)
            }
        }

        return candidates
            .sortedByDescending { it.second }
            .map { it.first }
            .distinct()
            .take(limit)
    }

    private fun similarityRatio(a: String, b: String): Double {
        if (a == b) return 1.0
        val maxLen = max(a.length, b.length)
        if (maxLen == 0) return 1.0
        val dist = levenshtein(a, b)
        return 1.0 - (dist.toDouble() / maxLen.toDouble())
    }

    private fun levenshtein(a: String, b: String): Int {
        val m = a.length
        val n = b.length
        val prev = IntArray(n + 1) { it }
        val curr = IntArray(n + 1)
        for (i in 1..m) {
            curr[0] = i
            for (j in 1..n) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = min(min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost)
            }
            System.arraycopy(curr, 0, prev, 0, n + 1)
        }
        return prev[n]
    }
}
