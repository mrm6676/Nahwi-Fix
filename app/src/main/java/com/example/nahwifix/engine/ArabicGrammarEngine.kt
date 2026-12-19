package com.example.nahwifix.engine

import com.example.nahwifix.model.AnalysisStats
import com.example.nahwifix.model.ConfidenceLevel
import com.example.nahwifix.model.CorrectionCategory
import com.example.nahwifix.model.CorrectionItem
import com.example.nahwifix.model.CorrectionResult
import com.example.nahwifix.model.StrictnessMode
import java.util.UUID

/**
 * On-device comprehensive Arabic linguistic engine.
 * Supports Conservative (high-confidence default), Balanced, and Strict modes,
 * plus diacritic stripping and safe local partial Tashkeel helpers.
 */
object ArabicGrammarEngine {

    private const val SHADDA_CHAR = '\u0651'
    private val DIACRITICS_REGEX = Regex("[\\u064B-\\u065F\\u0670]")
    private val URL_OR_EMAIL_REGEX = Regex("(https?://\\S+|[\\w.+-]+@[\\w-]+\\.[\\w.-]+)")
    private val WORD_TOKEN_REGEX = Regex("[\\u0621-\\u063A\\u0641-\\u065F\\u0670]+")
    private val WHITESPACE_SPLIT_REGEX = Regex("\\s+")
    private val CONJUNCTION_WAW_REGEX = Regex("(?<=^|\\s)و\\s+([\\u0600-\\u06FF]+)")
    private val SPACE_BEFORE_PUNCT_REGEX = Regex("\\s+([،,.!?؟؛])")
    private val LATIN_COMMA_REGEX = Regex("(?<=\\S),(?=\\s|$)")
    private val LATIN_QUESTION_REGEX = Regex("(?<=\\S)\\?(?=\\s|$)")
    private val LATIN_SEMICOLON_REGEX = Regex("(?<=\\S);(?=\\s|$)")
    private val DUPLICATE_WORD_REGEX = Regex("(?<=^|\\s)([\\u0621-\\u065F]{2,})\\s+\\1(?=$|\\s|[,،.!?؟؛])")
    private val EXTRA_SPACES_REGEX = Regex(" {2,}")

    private val PROCLITIC_CHARS = setOf('و', 'ف', 'ب', 'ل')

    fun stripDiacritics(input: String): String = DIACRITICS_REGEX.replace(input, "")

    /**
     * Quick deterministic partial diacritization fallback used when offline or when no API key is configured.
     */
    fun applyLocalPartialTashkeel(input: String): String {
        if (input.isBlank()) return input
        var text = analyzeText(input, StrictnessMode.STRICT).correctedText
        val commonFullHarakat = listOf(
            "ذهب" to "ذَهَبَ",
            "كتب" to "كَتَبَ",
            "قرأ" to "قَرَأَ",
            "شاهد" to "شَاهَدَ",
            "المدرسة" to "الْمَدْرَسَة",
            "العربية" to "الْعَرَبِيَّة",
            "اللغة" to "اللُّغَة",
            "الطالب" to "الطَّالِب",
            "الطلاب" to "الطُّلَّاب",
            "المعلم" to "الْمُعَلِّم",
            "المعلمة" to "الْمُعَلِّمَة",
            "الدرس" to "الدَّرْس",
            "الكتاب" to "الْكِتَاب",
            "العلم" to "الْعِلْم",
            "في" to "فِي",
            "من" to "مِنْ",
            "عن" to "عَنْ",
            "على" to "عَلَى",
            "إلى" to "إِلَى",
            "هو" to "هُوَ",
            "هي" to "هِيَ",
            "هذا" to "هَذَا",
            "هذه" to "هَذِهِ",
            "ذلك" to "ذَلِكَ",
            "تلك" to "تِلْكَ",
            "التي" to "الَّتِي",
            "الذي" to "الَّذِي",
            "كان" to "كَانَ",
            "أصبح" to "أَصْبَحَ"
        )
        for ((plain, vocalized) in commonFullHarakat) {
            text = text.replace(Regex("(?<=^|\\s)$plain(?=$|\\s|[،,.!?؟؛])"), vocalized)
        }
        return text
    }

    fun analyzeText(
        input: String,
        strictnessMode: StrictnessMode = StrictnessMode.CONSERVATIVE
    ): CorrectionResult {
        val trimmed = input.trim()
        if (trimmed.isEmpty()) {
            return CorrectionResult()
        }

        val words = trimmed.split(WHITESPACE_SPLIT_REGEX).filter { it.isNotBlank() }
        val excludedRanges = URL_OR_EMAIL_REGEX.findAll(trimmed).map { it.range }.toList()
        val candidates = mutableListOf<CorrectionItem>()

        // 1. Single-pass word-level checks (Hamza, Ta Marbuta, Ya/Maqsura, Tanween, Shadda)
        scanWordRules(trimmed, excludedRanges, strictnessMode, candidates)

        // 2. Context-aware phrase & Shadda rules
        scanPhraseRules(trimmed, excludedRanges, strictnessMode, candidates)

        // 3. Conjunction 'و' spacing
        checkConjunctionRules(trimmed, excludedRanges, candidates)

        // 4. Repeated adjacent word & extra spacing checks
        checkFluencyRules(trimmed, excludedRanges, strictnessMode, candidates)

        // 5. Punctuation rules
        checkPunctuationRules(trimmed, excludedRanges, candidates)

        // Resolve overlapping spans: longer/higher-specificity matches win
        val resolvedItems = resolveOverlaps(candidates)

        val sb = StringBuilder(trimmed.length + 16)
        var lastIdx = 0
        for (item in resolvedItems) {
            if (item.startIndex >= lastIdx && item.startIndex <= trimmed.length && item.endIndex <= trimmed.length) {
                sb.append(trimmed, lastIdx, item.startIndex)
                sb.append(item.suggestedReplacement)
                lastIdx = item.endIndex
            }
        }
        if (lastIdx < trimmed.length) {
            sb.append(trimmed, lastIdx, trimmed.length)
        }

        val grammarCount = resolvedItems.count {
            it.category == CorrectionCategory.GRAMMAR || it.category == CorrectionCategory.AGREEMENT
        }
        val punctuationCount = resolvedItems.count { it.category == CorrectionCategory.PUNCTUATION }

        val stats = AnalysisStats(
            wordCount = words.size,
            charCount = trimmed.length,
            issueCount = resolvedItems.size,
            grammarCount = grammarCount,
            punctuationCount = punctuationCount
        )

        return CorrectionResult(
            originalText = trimmed,
            correctedText = sb.toString(),
            items = resolvedItems,
            stats = stats
        )
    }

    private fun isExcluded(start: Int, end: Int, excluded: List<IntRange>): Boolean {
        if (excluded.isEmpty()) return false
        return excluded.any { start <= it.last && end > it.first }
    }

    private fun allowsConfidence(confidence: ConfidenceLevel, mode: StrictnessMode): Boolean {
        return when (mode) {
            StrictnessMode.CONSERVATIVE -> confidence == ConfidenceLevel.HIGH
            StrictnessMode.BALANCED, StrictnessMode.STRICT -> true
        }
    }

    private fun scanWordRules(
        text: String,
        excluded: List<IntRange>,
        strictnessMode: StrictnessMode,
        items: MutableList<CorrectionItem>
    ) {
        for (match in WORD_TOKEN_REGEX.findAll(text)) {
            val token = match.value
            val start = match.range.first
            val end = match.range.last + 1
            if (isExcluded(start, end, excluded)) continue

            val directRule = ArabicLinguisticRules.wordFixes[token]
            if (directRule != null) {
                if (directRule.skipIfHasShadda && token.contains(SHADDA_CHAR)) continue
                if (!allowsConfidence(directRule.confidence, strictnessMode)) continue
                if (directRule.replacement != token) {
                    items.add(
                        CorrectionItem(
                            id = UUID.randomUUID().toString(),
                            originalSnippet = token,
                            suggestedReplacement = directRule.replacement,
                            startIndex = start,
                            endIndex = end,
                            category = directRule.category,
                            issueDescriptionAr = "${directRule.issueAr} في كلمة '$token'",
                            issueDescriptionEn = "${directRule.issueEn} in '$token'",
                            explanationAr = directRule.explanationAr,
                            explanationEn = directRule.explanationEn,
                            ruleReference = directRule.ruleRef,
                            confidence = directRule.confidence
                        )
                    )
                }
                continue
            }

            // Check safe 1-char proclitics (و، ف، ب، ل) for Shadda words if not already marked
            if (token.length >= 3 && !token.contains(SHADDA_CHAR) && token[0] in PROCLITIC_CHARS) {
                val prefix = token[0]
                val stem = token.substring(1)
                val procliticMatch = ArabicLinguisticRules.procliticShaddaStems[stem]
                if (procliticMatch != null && !(prefix == 'ل' && stem.startsWith("ال"))) {
                    val conf = if (stem in ArabicLinguisticRules.ambiguousProcliticStems) {
                        ConfidenceLevel.MEDIUM
                    } else {
                        ConfidenceLevel.HIGH
                    }
                    if (!allowsConfidence(conf, strictnessMode)) continue
                    val suggested = "$prefix${procliticMatch.first}"
                    if (suggested != token) {
                        items.add(
                            CorrectionItem(
                                id = UUID.randomUUID().toString(),
                                originalSnippet = token,
                                suggestedReplacement = suggested,
                                startIndex = start,
                                endIndex = end,
                                category = CorrectionCategory.SHADDA,
                                issueDescriptionAr = "وضع الشدّة (التضعيف) في كلمة '$token'",
                                issueDescriptionEn = "Missing Shadda (gemination) in '$token'",
                                explanationAr = procliticMatch.second,
                                explanationEn = "Arabic orthography places Shadda (ّ) on geminated letters even with attached prefixes.",
                                ruleReference = "وضع الشدّة والتضعيف",
                                confidence = conf
                            )
                        )
                    }
                }
            }
        }
    }

    private fun scanPhraseRules(
        text: String,
        excluded: List<IntRange>,
        strictnessMode: StrictnessMode,
        items: MutableList<CorrectionItem>
    ) {
        for (rule in ArabicLinguisticRules.phraseRules) {
            if (!allowsConfidence(rule.confidence, strictnessMode)) continue
            for (match in rule.regex.findAll(text)) {
                val targetGroup = match.groups[rule.targetGroupIndex] ?: continue
                val start = targetGroup.range.first
                val end = targetGroup.range.last + 1
                if (isExcluded(start, end, excluded)) continue
                val orig = targetGroup.value
                val rep = rule.replacement(match)
                if (orig != rep) {
                    items.add(
                        CorrectionItem(
                            id = UUID.randomUUID().toString(),
                            originalSnippet = orig,
                            suggestedReplacement = rep,
                            startIndex = start,
                            endIndex = end,
                            category = rule.category,
                            issueDescriptionAr = rule.issueAr(orig),
                            issueDescriptionEn = rule.issueEn(orig),
                            explanationAr = rule.explanationAr,
                            explanationEn = rule.explanationEn,
                            ruleReference = rule.ruleRef,
                            confidence = rule.confidence
                        )
                    )
                }
            }
        }
    }

    private fun checkConjunctionRules(
        text: String,
        excluded: List<IntRange>,
        items: MutableList<CorrectionItem>
    ) {
        for (m in CONJUNCTION_WAW_REGEX.findAll(text)) {
            if (isExcluded(m.range.first, m.range.last + 1, excluded)) continue
            val word = m.groupValues[1]
            items.add(
                CorrectionItem(
                    id = UUID.randomUUID().toString(),
                    originalSnippet = m.value,
                    suggestedReplacement = "و$word",
                    startIndex = m.range.first,
                    endIndex = m.range.last + 1,
                    category = CorrectionCategory.PUNCTUATION,
                    issueDescriptionAr = "فصل واو العطف بمسافة عن المعطوف",
                    issueDescriptionEn = "Unwanted space separating conjunction 'waw'",
                    explanationAr = "واو العطف في اللغة العربية حرف أحادي يتصل بالكلمة التي تليه رسماً بلا مسافة.",
                    explanationEn = "The Arabic conjunction 'Waw' is written attached to the subsequent word without space.",
                    ruleReference = "حروف العطف",
                    confidence = ConfidenceLevel.HIGH
                )
            )
        }
    }

    private fun checkFluencyRules(
        text: String,
        excluded: List<IntRange>,
        strictnessMode: StrictnessMode,
        items: MutableList<CorrectionItem>
    ) {
        for (m in DUPLICATE_WORD_REGEX.findAll(text)) {
            if (isExcluded(m.range.first, m.range.last + 1, excluded)) continue
            val word = m.groupValues[1]
            items.add(
                CorrectionItem(
                    id = UUID.randomUUID().toString(),
                    originalSnippet = m.value,
                    suggestedReplacement = word,
                    startIndex = m.range.first,
                    endIndex = m.range.last + 1,
                    category = CorrectionCategory.GRAMMAR,
                    issueDescriptionAr = "تكرار غير مقصود لكلمة '$word'",
                    issueDescriptionEn = "Accidental repeated word '$word'",
                    explanationAr = "تكررت الكلمة نفسها مرتين متتاليتين في الجملة؛ يُكتفى بذكرها مرة واحدة.",
                    explanationEn = "Duplicate consecutive word detected; keep a single occurrence.",
                    ruleReference = "سلامة الأسلوب",
                    confidence = ConfidenceLevel.HIGH
                )
            )
        }

        if (strictnessMode != StrictnessMode.CONSERVATIVE) {
            for (m in EXTRA_SPACES_REGEX.findAll(text)) {
                if (isExcluded(m.range.first, m.range.last + 1, excluded)) continue
                items.add(
                    CorrectionItem(
                        id = UUID.randomUUID().toString(),
                        originalSnippet = m.value,
                        suggestedReplacement = " ",
                        startIndex = m.range.first,
                        endIndex = m.range.last + 1,
                        category = CorrectionCategory.PUNCTUATION,
                        issueDescriptionAr = "مسافات زائدة بين الكلمات",
                        issueDescriptionEn = "Extra spaces between words",
                        explanationAr = "يُفصل بين الكلمات بمسافة واحدة فقط لتحسين تنسيق النص.",
                        explanationEn = "Use a single space between words.",
                        ruleReference = "أصول ضبط الترقيم",
                        confidence = ConfidenceLevel.MEDIUM
                    )
                )
            }
        }
    }

    private fun checkPunctuationRules(
        text: String,
        excluded: List<IntRange>,
        items: MutableList<CorrectionItem>
    ) {
        for (m in SPACE_BEFORE_PUNCT_REGEX.findAll(text)) {
            if (isExcluded(m.range.first, m.range.last + 1, excluded)) continue
            val rawPunct = m.groupValues[1]
            val arabicPunct = when (rawPunct) {
                "," -> "،"
                "?" -> "؟"
                ";" -> "؛"
                else -> rawPunct
            }
            items.add(
                CorrectionItem(
                    id = UUID.randomUUID().toString(),
                    originalSnippet = m.value,
                    suggestedReplacement = arabicPunct,
                    startIndex = m.range.first,
                    endIndex = m.range.last + 1,
                    category = CorrectionCategory.PUNCTUATION,
                    issueDescriptionAr = "فراغ غير صحيح قبل علامة الترقيم",
                    issueDescriptionEn = "Erroneous space before punctuation mark",
                    explanationAr = "علامات الترقيم العربية تلتصق بالكلمة التي قبلها مباشرة ولا يفصل بينهما بمسافة.",
                    explanationEn = "Punctuation marks must cling to the preceding word without whitespace.",
                    ruleReference = "أصول ضبط الترقيم",
                    confidence = ConfidenceLevel.HIGH
                )
            )
        }

        for (m in LATIN_COMMA_REGEX.findAll(text)) {
            if (isExcluded(m.range.first, m.range.last + 1, excluded)) continue
            items.add(
                CorrectionItem(
                    id = UUID.randomUUID().toString(),
                    originalSnippet = ",",
                    suggestedReplacement = "،",
                    startIndex = m.range.first,
                    endIndex = m.range.last + 1,
                    category = CorrectionCategory.PUNCTUATION,
                    issueDescriptionAr = "استخدام الفاصلة اللاتينية بدلاً من الفاصلة العربية (،)",
                    issueDescriptionEn = "Use Arabic comma (،) instead of Latin comma (,)",
                    explanationAr = "في النصوص العربية يجب استخدام الفاصلة العربية (،) للحفاظ على التناسق.",
                    explanationEn = "Standard Arabic typography requires the Arabic comma.",
                    ruleReference = "علامات الترقيم العربية",
                    confidence = ConfidenceLevel.HIGH
                )
            )
        }

        for (m in LATIN_QUESTION_REGEX.findAll(text)) {
            if (isExcluded(m.range.first, m.range.last + 1, excluded)) continue
            items.add(
                CorrectionItem(
                    id = UUID.randomUUID().toString(),
                    originalSnippet = "?",
                    suggestedReplacement = "؟",
                    startIndex = m.range.first,
                    endIndex = m.range.last + 1,
                    category = CorrectionCategory.PUNCTUATION,
                    issueDescriptionAr = "استخدام علامة الاستفهام اللاتينية (?) بدلاً من العربية (؟)",
                    issueDescriptionEn = "Use Arabic question mark (؟)",
                    explanationAr = "علامة الاستفهام العربية تتجه يمنةً لتلائم اتجاه الكتابة من اليمين لليسار.",
                    explanationEn = "Arabic is RTL, requiring the mirrored question mark.",
                    ruleReference = "علامات الترقيم العربية",
                    confidence = ConfidenceLevel.HIGH
                )
            )
        }

        for (m in LATIN_SEMICOLON_REGEX.findAll(text)) {
            if (isExcluded(m.range.first, m.range.last + 1, excluded)) continue
            items.add(
                CorrectionItem(
                    id = UUID.randomUUID().toString(),
                    originalSnippet = ";",
                    suggestedReplacement = "؛",
                    startIndex = m.range.first,
                    endIndex = m.range.last + 1,
                    category = CorrectionCategory.PUNCTUATION,
                    issueDescriptionAr = "استخدام الفاصلة المنقوطة اللاتينية (;) بدلاً من العربية (؛)",
                    issueDescriptionEn = "Use Arabic semicolon (؛)",
                    explanationAr = "الفاصلة المنقوطة العربية تُستخدم بين جملتين إحداهما سبب للأخرى.",
                    explanationEn = "Arabic semicolon is used between causal clauses.",
                    ruleReference = "علامات الترقيم العربية",
                    confidence = ConfidenceLevel.HIGH
                )
            )
        }
    }

    private fun resolveOverlaps(candidates: List<CorrectionItem>): List<CorrectionItem> {
        if (candidates.isEmpty()) return emptyList()
        val prioritized = candidates.sortedWith(
            compareByDescending<CorrectionItem> { it.endIndex - it.startIndex }
                .thenByDescending { if (it.confidence == ConfidenceLevel.HIGH) 1 else 0 }
                .thenBy { it.startIndex }
        )

        val accepted = mutableListOf<CorrectionItem>()
        for (item in prioritized) {
            val overlaps = accepted.any { existing ->
                item.startIndex < existing.endIndex && item.endIndex > existing.startIndex
            }
            if (!overlaps) {
                accepted.add(item)
            }
        }
        return accepted.sortedBy { it.startIndex }
    }
}
