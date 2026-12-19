package com.example.nahwifix.data.repository

import android.util.Base64
import android.util.Log
import com.example.nahwifix.BuildConfig
import com.example.nahwifix.data.gemini.ArabicGrammarGeminiOutput
import com.example.nahwifix.data.gemini.Content
import com.example.nahwifix.data.gemini.GeminiApiService
import com.example.nahwifix.data.gemini.GeminiRetrofitClient
import com.example.nahwifix.data.gemini.GenerateContentRequest
import com.example.nahwifix.data.gemini.GenerationConfig
import com.example.nahwifix.data.gemini.InlineData
import com.example.nahwifix.data.gemini.Part
import com.example.nahwifix.engine.ArabicGrammarEngine
import com.example.nahwifix.model.AnalysisStats
import com.example.nahwifix.model.ConfidenceLevel
import com.example.nahwifix.model.CorrectionCategory
import com.example.nahwifix.model.CorrectionItem
import com.example.nahwifix.model.CorrectionResult
import com.example.nahwifix.model.StrictnessMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import retrofit2.HttpException
import java.util.UUID

class GeminiArabicGrammarRepository(
    private val apiService: GeminiApiService = GeminiRetrofitClient.service,
    private val json: Json = Json { ignoreUnknownKeys = true; isLenient = true }
) {
    companion object {
        private const val TAG = "GeminiArabicGrammar"
        const val MODEL_FLASH = "gemini-3.5-flash"
        const val MODEL_PRO = "gemini-3.1-pro-preview"
        const val MODEL_TRANSCRIBE = "gemini-3.5-transcribe"
        private const val MAX_INLINE_AUDIO_BYTES = 20 * 1024 * 1024
    }

    /**
     * Checks if a valid non-placeholder Gemini API key is configured.
     * Google AI Studio API keys strictly start with 'AIzaSy'.
     */
    fun isGeminiConfigured(): Boolean {
        val key = try {
            BuildConfig.GEMINI_API_KEY
        } catch (e: Throwable) {
            ""
        }
        return key.isNotBlank() &&
                key != "YOUR_GEMINI_API_KEY" &&
                !key.startsWith("YOUR_") &&
                key.startsWith("AIzaSy")
    }

    /**
     * Transcribes recorded microphone audio bytes using the dedicated Gemini transcription model (gemini-3.5-transcribe).
     */
    suspend fun transcribeAudio(
        audioBytes: ByteArray,
        mimeType: String = "audio/mp4",
        isArabicUi: Boolean = true
    ): Result<String> = withContext(Dispatchers.IO) {
        if (audioBytes.isEmpty()) {
            return@withContext Result.failure(
                IllegalArgumentException(
                    if (isArabicUi) "التسجيل الصوتي فارغ، يرجى المحاولة مجدداً."
                    else "Audio recording is empty. Please try again."
                )
            )
        }

        if (audioBytes.size > MAX_INLINE_AUDIO_BYTES) {
            return@withContext Result.failure(
                IllegalArgumentException(
                    if (isArabicUi) "حجم المقطع الصوتي يتجاوز الحد المسموح به (20 ميجابايت)."
                    else "Audio recording exceeds the 20 MB inline limit."
                )
            )
        }

        val apiKey = try {
            BuildConfig.GEMINI_API_KEY
        } catch (e: Throwable) {
            ""
        }

        if (!isGeminiConfigured()) {
            return@withContext Result.failure(
                IllegalStateException(
                    if (isArabicUi) "مفتاح GEMINI_API_KEY غير مضبوط. يرجى إضافته في لوحة الأسرار (Secrets) لتفعيل التفريغ الصوتي."
                    else "GEMINI_API_KEY is not configured. Please set it in the Secrets panel to enable audio transcription."
                )
            )
        }

        try {
            val base64Audio = Base64.encodeToString(audioBytes, Base64.NO_WRAP)

            val systemPrompt = """
                You are an accurate speech-to-text transcription engine.
                Transcribe spoken audio faithfully in the language spoken (primarily Arabic or English) with natural punctuation.
                Return ONLY the transcribed text without explanations, labels, timestamps, or markdown formatting.
            """.trimIndent()

            val userPrompt = if (isArabicUi) {
                "فرّغ الكلام المسموع في هذا التسجيل الصوتي إلى نص مكتوب بدقة، مع علامات الترقيم المناسبة. أرجع النص المفرّغ فقط."
            } else {
                "Transcribe all spoken words in this audio recording accurately with proper punctuation. Return only the transcription."
            }

            val request = GenerateContentRequest(
                contents = listOf(
                    Content(
                        parts = listOf(
                            Part(inlineData = InlineData(mimeType = mimeType, data = base64Audio)),
                            Part(text = userPrompt)
                        )
                    )
                ),
                generationConfig = GenerationConfig(
                    temperature = 0.0f
                ),
                systemInstruction = Content(parts = listOf(Part(text = systemPrompt)))
            )

            val response = withTimeout(60_000L) {
                apiService.generateContent(
                    model = MODEL_TRANSCRIBE,
                    apiKey = apiKey,
                    request = request
                )
            }

            val transcribedText = response.candidates
                .firstOrNull()
                ?.content
                ?.parts
                ?.mapNotNull { it.text }
                ?.joinToString("")
                ?.trim()

            if (transcribedText.isNullOrBlank()) {
                Result.failure(
                    IllegalStateException(
                        if (isArabicUi) "لم يتم العثور على كلام واضح في التسجيل الصوتي."
                        else "No clear speech was detected in the audio recording."
                    )
                )
            } else {
                Result.success(transcribedText)
            }
        } catch (e: HttpException) {
            Log.e(TAG, "Gemini audio transcription HTTP error ${e.code()}", e)
            val errMsg = if (isArabicUi) {
                "تعذر تفريغ الصوت من الخادم (رمز ${e.code()}). تحقق من مفتاح Gemini والاتصال."
            } else {
                "Audio transcription failed (HTTP ${e.code()}). Check your Gemini API key and network."
            }
            Result.failure(Exception(errMsg, e))
        } catch (e: Exception) {
            Log.e(TAG, "Gemini audio transcription failed", e)
            val errMsg = if (isArabicUi) {
                "حدث خطأ أثناء تفريغ الصوت: ${e.message ?: "خطأ في الاتصال"}"
            } else {
                "Audio transcription failed: ${e.message ?: "Connection error"}"
            }
            Result.failure(Exception(errMsg, e))
        }
    }

    /**
     * Composes, refines, expands, or enhances Arabic text according to a tone and prompt using Gemini AI.
     */
    suspend fun writeWithAi(
        prompt: String,
        currentText: String = "",
        tone: String = "formal", // formal, creative, concise, academic, persuasive
        length: String = "medium" // short, medium, detailed
    ): Result<String> = withContext(Dispatchers.IO) {
        val trimmedPrompt = prompt.trim()
        if (trimmedPrompt.isEmpty() && currentText.trim().isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Prompt or text is required"))
        }

        val apiKey = try {
            BuildConfig.GEMINI_API_KEY
        } catch (e: Throwable) {
            ""
        }

        val toneInstruction = when (tone) {
            "creative" -> "بأسلوب إبداعي وبلاغي ممتع وغني بالمحسنات البديعية المناسبة"
            "concise" -> "بأسلوب موجز، مباشر وواضح يركز على الفكرة الأساسية"
            "academic" -> "بأسلوب أكاديمي محكم ورصين مع استخدام مصطلحات دقيقة وموضوعية"
            "persuasive" -> "بأسلوب إقناعي قوي وتأثيري يخاطب العقل والعاطفة"
            else -> "بأسلوب عربي فصيح ورسمي رصين ومناسب للأعمال والخطابات"
        }

        val lengthInstruction = when (length) {
            "short" -> "في فقرة موجزة من سطرين إلى أربعة أسطر"
            "detailed" -> "بشكل مفصل ومستفيض يغطي الفكرة من عدة زوايا"
            else -> "في فقرة أو فقرتين بحدود 60-120 كلمة"
        }

        if (!isGeminiConfigured()) {
            // Intelligent local generative template synthesizer fallback when offline / no API key
            val synthesized = buildLocalSynthesizedArabicText(trimmedPrompt, currentText, tone)
            return@withContext Result.success(synthesized)
        }

        try {
            val systemPrompt = """
                أنت كاتب ومحرر لغوي وأدبي عربي محترف فائق البراغة والفصاحة (Arabic Master Wordsmith & AI Writing Assistant).
                مهمتك كتابة أو إعادة صياغة أو توسيع النص العربي المطلوب بأعلى درجات الفصاحة، مع مراعاة القواعد النحوية الصارمة، ورسم الهمزات بدقة متناهية، والتنوين، واستخدام علامات الترقيم العربية (، ؟ . « ») بشكل سليم وأصيل.
                الأسلوب المطلوب: $toneInstruction.
                الطول المطلوب: $lengthInstruction.
                أرجع النص العربي النهائي فقط دون مقدمات أو شروحات إضافية.
            """.trimIndent()

            val userInstruction = buildString {
                if (trimmedPrompt.isNotBlank()) {
                    append("الموضوع / التوجيه: ").append(trimmedPrompt).append("\n")
                }
                if (currentText.isNotBlank()) {
                    append("النص الأولي للمراجعة أو التوسيع أو إعادة الصياغة:\n\"").append(currentText.trim()).append("\"\n")
                }
                append("\nاكتب النص العربي المتكامل:")
            }

            val request = GenerateContentRequest(
                contents = listOf(
                    Content(parts = listOf(Part(text = userInstruction)))
                ),
                generationConfig = GenerationConfig(
                    temperature = if (tone == "creative") 0.7f else 0.3f,
                    topP = 0.95f
                ),
                systemInstruction = Content(parts = listOf(Part(text = systemPrompt)))
            )

            val response = apiService.generateContent(
                model = MODEL_FLASH,
                apiKey = apiKey,
                request = request
            )

            val generatedText = response.candidates
                .firstOrNull()
                ?.content
                ?.parts
                ?.firstOrNull()
                ?.text
                ?.trim()

            if (!generatedText.isNullOrBlank()) {
                Result.success(generatedText)
            } else {
                val fallback = buildLocalSynthesizedArabicText(trimmedPrompt, currentText, tone)
                Result.success(fallback)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Gemini AI generation fallback due to: ${e.message}")
            val fallback = buildLocalSynthesizedArabicText(trimmedPrompt, currentText, tone)
            Result.success(fallback)
        }
    }

    private fun buildLocalSynthesizedArabicText(prompt: String, currentText: String, tone: String): String {
        val analyzedCurrent = if (currentText.isNotBlank()) ArabicGrammarEngine.analyzeText(currentText).correctedText else ""
        return when {
            analyzedCurrent.isNotBlank() && (prompt.contains("إعادة صياغة", ignoreCase = true) || prompt.contains("صياغة", ignoreCase = true)) -> {
                "نودّ الإحاطة بأنّ $analyzedCurrent؛ وذلك ترسيخاً لأعلى معايير الجودة والدقة اللغوية المنشودة."
            }
            prompt.contains("رسالة", ignoreCase = true) || prompt.contains("شكر", ignoreCase = true) -> {
                "السلام عليكم ورحمة الله وبركاته،\nيطيب لي أن أتقدّم إليكم بخالص الشكر والتقدير على جهودكم القيّمة ودعمكم المتواصل. نتطلّع دائماً إلى تعزيز أواصر التعاون والارتقاء بأعمالنا نحو آفاق أرحب."
            }
            prompt.contains("طلب", ignoreCase = true) || prompt.contains("إجازة", ignoreCase = true) -> {
                "تحية طيبة وبعد،\nأرجو التكرم بالموافقة على طلبي المقدّم إليكم، شاكراً لكم حسن تعاونكم ومقدّراً جهودكم الحثيثة."
            }
            prompt.contains("مقال", ignoreCase = true) || prompt.contains("مقدمة", ignoreCase = true) -> {
                "تُعدّ اللغة العربية من أثرى اللغات الإنسانية بياناً وبلاغة، حيث تختزل في تراكيبها النحوية والصرفية معاني سامية تتطلب دقة متناهية في الصياغة والتعبير، مما يجعل العناية بسلامة اللسان واليراع واجباً حضارياً أصيلاً."
            }
            prompt.isNotBlank() -> {
                "في إطار العناية بـ ($prompt)، نؤكد على الأهمية البالغة لصياغة الأفكار بوضوح وجزالة، مستندين إلى الرصانة اللغوية والدقة التعبيرية؛ بما يضمن إيصال الرسالة بأبهى حُلّة وأبلغ بيان."
            }
            else -> {
                "يسرنا تقديم هذا النص المصاغ بعناية فائقة وفق أحدث معايير الفصاحة العربية والضبط النحوي السليم."
            }
        }
    }
    suspend fun diacritizeArabicText(
        text: String,
        isArabicUi: Boolean = true
    ): Result<String> = withContext(Dispatchers.IO) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return@withContext Result.success("")

        val apiKey = try {
            BuildConfig.GEMINI_API_KEY
        } catch (e: Throwable) {
            ""
        }

        if (!isGeminiConfigured()) {
            return@withContext Result.success(ArabicGrammarEngine.applyLocalPartialTashkeel(trimmed))
        }

        try {
            val systemPrompt = """
                أنت خبير ضبط وتشكيل النصوص العربية الكامل (Full Arabic Diacritization / Tashkeel).
                مهمتك ضبط النص العربي بالتشكيل الكامل الصحيح نحوياً وصرفياً (الفتحة، الضمة، الكسرة، السكون، التنوين، والشدّة ّ على كل حرف مشدّد) وفق الإعراب السليم في السياق.
                لا تغيّر معنى الكلمات ولا تحذف شيئاً ولا تضف أي شرح أو علامات تنصيص. أرجع النص المشكول فقط.
            """.trimIndent()

            val request = GenerateContentRequest(
                contents = listOf(
                    Content(parts = listOf(Part(text = "شكّل النص العربي التالي تشكيلاً كاملاً دقيقاً:\n\n$trimmed")))
                ),
                generationConfig = GenerationConfig(temperature = 0.05f),
                systemInstruction = Content(parts = listOf(Part(text = systemPrompt)))
            )

            val response = withTimeout(35_000L) {
                apiService.generateContent(
                    model = MODEL_FLASH,
                    apiKey = apiKey,
                    request = request
                )
            }

            val output = response.candidates
                .firstOrNull()
                ?.content
                ?.parts
                ?.mapNotNull { it.text }
                ?.joinToString("")
                ?.trim()

            if (output.isNullOrBlank()) {
                Result.success(ArabicGrammarEngine.applyLocalPartialTashkeel(trimmed))
            } else {
                Result.success(output)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Full Tashkeel fallback due to: ${e.message}")
            Result.success(ArabicGrammarEngine.applyLocalPartialTashkeel(trimmed))
        }
    }

    suspend fun extractArabicTextFromImage(
        imageBytes: ByteArray,
        mimeType: String = "image/jpeg",
        isArabicUi: Boolean = true
    ): Result<String> = withContext(Dispatchers.IO) {
        if (imageBytes.isEmpty()) {
            return@withContext Result.failure(
                IllegalArgumentException(
                    if (isArabicUi) "الصورة المحددة فارغة." else "Selected image is empty."
                )
            )
        }

        val apiKey = try {
            BuildConfig.GEMINI_API_KEY
        } catch (e: Throwable) {
            ""
        }

        if (!isGeminiConfigured()) {
            return@withContext Result.failure(
                IllegalStateException(
                    if (isArabicUi) "مفتاح GEMINI_API_KEY غير مضبوط. يرجى إضافته في لوحة الأسرار (Secrets) لتفعيل استخراج النص من الصور."
                    else "GEMINI_API_KEY is not configured. Set it in the Secrets panel to enable Arabic OCR."
                )
            )
        }

        try {
            val base64Image = Base64.encodeToString(imageBytes, Base64.NO_WRAP)
            val systemPrompt = """
                You are a high-accuracy Arabic and multilingual OCR engine.
                Extract all visible text from the image faithfully, preserving paragraph breaks, punctuation, and Arabic diacritics if clearly printed.
                Return ONLY the extracted text without markdown fences, commentary, or labels.
            """.trimIndent()

            val userPrompt = if (isArabicUi) {
                "استخرج النص العربي (وأي نص مرئي) من هذه الصورة بدقة كاملة مع علامات الترقيم وتقسيم الفقرات. أرجع النص المستخرج فقط."
            } else {
                "Extract all visible Arabic (and other) text from this image accurately, preserving paragraphs and punctuation. Return only the text."
            }

            val request = GenerateContentRequest(
                contents = listOf(
                    Content(
                        parts = listOf(
                            Part(inlineData = InlineData(mimeType = mimeType, data = base64Image)),
                            Part(text = userPrompt)
                        )
                    )
                ),
                generationConfig = GenerationConfig(temperature = 0.0f),
                systemInstruction = Content(parts = listOf(Part(text = systemPrompt)))
            )

            val response = withTimeout(45_000L) {
                apiService.generateContent(
                    model = MODEL_FLASH,
                    apiKey = apiKey,
                    request = request
                )
            }

            val extracted = response.candidates
                .firstOrNull()
                ?.content
                ?.parts
                ?.mapNotNull { it.text }
                ?.joinToString("")
                ?.trim()

            if (extracted.isNullOrBlank()) {
                Result.failure(
                    IllegalStateException(
                        if (isArabicUi) "لم يُعثر على نص واضح في الصورة."
                        else "No clear text was detected in the image."
                    )
                )
            } else {
                Result.success(extracted)
            }
        } catch (e: HttpException) {
            Log.e(TAG, "Gemini OCR HTTP error ${e.code()}", e)
            val msg = if (isArabicUi) {
                "تعذر استخراج النص من الصورة (رمز ${e.code()})."
            } else {
                "Image OCR failed (HTTP ${e.code()})."
            }
            Result.failure(Exception(msg, e))
        } catch (e: Exception) {
            Log.e(TAG, "Gemini OCR failed", e)
            val msg = if (isArabicUi) {
                "فشل استخراج النص من الصورة: ${e.message ?: "خطأ غير متوقع"}"
            } else {
                "Image OCR failed: ${e.message ?: "Unexpected error"}"
            }
            Result.failure(Exception(msg, e))
        }
    }

    suspend fun analyzeArabicText(
        text: String,
        deepReasoning: Boolean = true,
        strictnessMode: StrictnessMode = StrictnessMode.CONSERVATIVE,
        autoTashkeel: Boolean = false
    ): Result<CorrectionResult> = withContext(Dispatchers.IO) {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) {
            return@withContext Result.success(CorrectionResult())
        }

        val apiKey = try {
            BuildConfig.GEMINI_API_KEY
        } catch (e: Throwable) {
            ""
        }

        // Graceful fallback to deterministic local grammar engine if no API key
        if (!isGeminiConfigured()) {
            Log.d(TAG, "Gemini API key not configured or placeholder detected. Using ArabicGrammarEngine.")
            val localResult = ArabicGrammarEngine.analyzeText(trimmed, strictnessMode)
            val finalResult = if (autoTashkeel) {
                localResult.copy(correctedText = ArabicGrammarEngine.applyLocalPartialTashkeel(localResult.correctedText))
            } else {
                localResult
            }
            return@withContext Result.success(finalResult)
        }

        try {
            val request = buildAnalysisRequest(trimmed, deepReasoning, strictnessMode, autoTashkeel)
            val primaryModel = if (deepReasoning) MODEL_PRO else MODEL_FLASH

            val response = try {
                withTimeout(30_000L) {
                    apiService.generateContent(
                        model = primaryModel,
                        apiKey = apiKey,
                        request = request
                    )
                }
            } catch (e: Exception) {
                if (primaryModel != MODEL_FLASH) {
                    Log.w(TAG, "Primary model $primaryModel failed (${e.message}), retrying with $MODEL_FLASH")
                    withTimeout(25_000L) {
                        apiService.generateContent(
                            model = MODEL_FLASH,
                            apiKey = apiKey,
                            request = request
                        )
                    }
                } else {
                    throw e
                }
            }

            val rawJson = response.candidates
                .firstOrNull()
                ?.content
                ?.parts
                ?.firstOrNull()
                ?.text

            if (rawJson.isNullOrBlank()) {
                Log.w(TAG, "Empty response from Gemini API, falling back to local engine")
                return@withContext Result.success(ArabicGrammarEngine.analyzeText(trimmed, strictnessMode))
            }

            val parsedOutput = parseGeminiOutput(rawJson)
            val mappedResult = mapToCorrectionResult(trimmed, parsedOutput, strictnessMode)

            Result.success(mappedResult)
        } catch (e: Exception) {
            Log.w(TAG, "Gemini API query completed with fallback (${e.message}). Using local linguistic engine.")
            val fallback = ArabicGrammarEngine.analyzeText(trimmed, strictnessMode)
            Result.success(fallback)
        }
    }

    private fun buildAnalysisRequest(
        inputText: String,
        deepReasoning: Boolean,
        strictnessMode: StrictnessMode,
        autoTashkeel: Boolean
    ): GenerateContentRequest {
        val strictnessPrompt = when (strictnessMode) {
            StrictnessMode.CONSERVATIVE ->
                "وضع التدقيق: محافظ (HIGH-CONFIDENCE ONLY). اذكر الأخطاء النحوية والإملائية والشدّات الواجبة المؤكّدة فقط (مثل: إنّ، أنّ، لكنّ، لأنّ، ممّا، عمّا، ألّا، جدّاً، أوّلاً، حقّاً، همزات القطع والوصل، التاء المربوطة، علامات الترقيم). تجنّب اقتراح تعديلات أسلوبية أو شدّات محتملة اللبس."
            StrictnessMode.BALANCED ->
                "وضع التدقيق: متوازن. اذكر الأخطاء المؤكّدة والشدّات السياقية التي ترفع وضوح المعنى."
            StrictnessMode.STRICT ->
                "وضع التدقيق: شامل ودقيق. اذكر جميع الملاحظات النحوية والإملائية والشدّات الاختيارية وعلامات الترقيم وتحسينات الأسلوب."
        }
        val tashkeelPrompt = if (autoTashkeel) {
            "7. التشكيل الكامل (Full Tashkeel): اضبط حقل fullyCorrectedText بالتشكيل الكامل الصحيح نحوياً وصرفياً (الحركات والشدّات والتنوين)."
        } else {
            "7. حافظ على النص دون تشكيل كامل غير مطلوب، وضع الشدّة (ّ) فقط حيث تلزم لمنع اللبس أو في الحروف والكلمات المشدّدة الواجبة."
        }
        val systemPrompt = """
            أنت مدقق لغوي ونحوي عربي فائق الدقة وخبير في الصرف والنحو والإملاء وعلامات الترقيم (Linguistics & Arabic Grammar Expert).
            $strictnessPrompt
            مهمتك تدقيق النص العربي المُدخل باحترافية وأعلى درجات الدقة وفق المعايير التالية:
            1. النحو والإعراب: توافق الفعل والفاعل، المبتدأ والخبر، اسم وخبر إنّ وأخواتها، كان وأخواتها، الأسماء المجرورة، جزم الأفعال الخمسة والمعتلة الآخر، والمفاعيل.
            2. الهمزات: همزتا الوصل والقطع، والهمزة المتوسطة والمتطرفة.
            3. الإملاء والتنوين: التاء المربوطة والهاء، الياء والألف المقصورة، وتنوين الفتح والألف الزائدة.
            4. وضع الشدّة (التضعيف ّ) عند الحاجة:
               - شدّد الحروف الناسخة والأدوات المركّبة بدقة: (إنّ، أنّ، كأنّ، لكنّ، لعلّ، لأنّ، ألّا [أنْ+لا]، لئلّا، إمّا، عمّا، ممّا، ثمّ، ربّما، كلّما، هنّ، أنتنّ، إيّاك).
               - شدّد الحروف المضعّفة في الكلمات والظروف التي يختل ضبطها أو يلتبس معناها دون شدّة: (جدّاً، حقّاً، أوّلاً، كلّ، أيّ، جيّد، سيّئ، خاصّة، عامّة، مادّة، شدّة، مدّة، عدّة، قوّة، مهمّ، محدّد، متطوّر، منظّم، مؤكّد، مستمرّ، معلّم، صلّى، سلّم).
               - شدّد الأفعال المضعّفة بحسب السياق (مثل: علّم المعلمُ الطلابَ، قدّم، أكّد، طوّر، حقّق، تحدّث، تعلّم، اهتمّ، استمرّ، أعدّ) دون وضع تشكيل كامل غير ضروري على بقية الأحرف إلا للضرورة الإعرابية أو منع اللبس.
            5. علامات الترقيم العربية: استخدام الفاصلة العربية "،"، علامة الاستفهام "؟"، الفاصلة المنقوطة "؛"، النقطة "." عند تمام الجملة، والتصاق علامات الترقيم بالكلمة السابقة دون مسافة.
            6. اتصال حروف العطف: كتابة واو العطف متصلة بالكلمة التالية دون مسافة ("وهو" وليس "و هو").
            $tashkeelPrompt

            ملاحظات صارمة للمخرجات:
            - أعد فقط الأخطاء الحقيقية التي تحتاج إلى تعديل، ولا تُدرج أي عنصر تكون فيه القيمة الأصلية مطابقة للبديل المقترح.
            - صنّف كل خطأ بحقل confidence بقيمة HIGH للأخطاء المؤكّدة أو MEDIUM للملاحظات السياقية الاختيارية.
            - تأكد أن originalSnippet مطابق تماماً للنص الأصلي حرفياً، وأن fullyCorrectedText يعكس جميع التصحيحات بدقة متناهية.
        """.trimIndent()

        val jsonSchema = buildJsonObject {
            put("type", "OBJECT")
            putJsonObject("properties") {
                putJsonObject("fullyCorrectedText") {
                    put("type", "STRING")
                    put("description", "النص الكامل بعد تصحيح جميع الأخطاء النحوية والإملائية ووضع الشدّة عند الحاجة وعلامات الترقيم")
                }
                putJsonObject("generalNotes") {
                    put("type", "STRING")
                    put("description", "ملاحظات عامة حول جودة وسلامة أسلوب النص")
                }
                putJsonObject("errors") {
                    put("type", "ARRAY")
                    putJsonObject("items") {
                        put("type", "OBJECT")
                        putJsonObject("properties") {
                            putJsonObject("originalSnippet") {
                                put("type", "STRING")
                                put("description", "الكلمة أو العبارة كما وردت حرفياً في النص الأصلي")
                            }
                            putJsonObject("suggestedReplacement") {
                                put("type", "STRING")
                                put("description", "البديل الصحيح لغوياً ونحوياً مع الشدّة والهمزة المناسبة")
                            }
                            putJsonObject("category") {
                                put("type", "STRING")
                                put("description", "نوع الخطأ: GRAMMAR أو PUNCTUATION أو SPELLING_HAMZA أو SPELLING_GENERAL أو SHADDA أو AGREEMENT")
                            }
                            putJsonObject("issueDescriptionAr") {
                                put("type", "STRING")
                                put("description", "وصف موجز للمشكلة باللغة العربية")
                            }
                            putJsonObject("issueDescriptionEn") {
                                put("type", "STRING")
                                put("description", "Brief description of the issue in English")
                            }
                            putJsonObject("explanationAr") {
                                put("type", "STRING")
                                put("description", "التفسير النحوي الدقيق والقاعدة المعربة")
                            }
                            putJsonObject("explanationEn") {
                                put("type", "STRING")
                                put("description", "Grammatical explanation in English")
                            }
                            putJsonObject("ruleReference") {
                                put("type", "STRING")
                                put("description", "اسم الباب أو القاعدة النحوية المرجعية")
                            }
                            putJsonObject("confidence") {
                                put("type", "STRING")
                                put("description", "درجة الثقة: HIGH أو MEDIUM")
                            }
                        }
                    }
                }
            }
        }

        val prompt = "قم بتدقيق النص العربي التالي تدقيقاً نحوياً وإملائياً وترقيمياً شاملاً مع وضع الشدّة (ّ) عند الحاجة:\n\n\"$inputText\""

        return GenerateContentRequest(
            contents = listOf(
                Content(parts = listOf(Part(text = prompt)))
            ),
            generationConfig = GenerationConfig(
                responseMimeType = "application/json",
                responseSchema = jsonSchema,
                temperature = if (deepReasoning) 0.05f else 0.1f,
                topP = 0.95f
            ),
            systemInstruction = Content(parts = listOf(Part(text = systemPrompt)))
        )
    }

    private fun parseGeminiOutput(rawJson: String): ArabicGrammarGeminiOutput {
        return try {
            json.decodeFromString<ArabicGrammarGeminiOutput>(rawJson)
        } catch (e: Exception) {
            val cleaned = rawJson
                .substringAfter("```json")
                .substringAfter("```")
                .substringBeforeLast("```")
                .trim()
            try {
                json.decodeFromString<ArabicGrammarGeminiOutput>(cleaned)
            } catch (e2: Exception) {
                Log.w(TAG, "Failed to parse Gemini structured output: ${e2.message}")
                ArabicGrammarGeminiOutput()
            }
        }
    }

    private fun mapToCorrectionResult(
        originalText: String,
        geminiOutput: ArabicGrammarGeminiOutput,
        strictnessMode: StrictnessMode
    ): CorrectionResult {
        val words = originalText.split(Regex("\\s+")).filter { it.isNotBlank() }

        var searchCursor = 0
        val items = geminiOutput.errors.mapNotNull { dto ->
            val orig = dto.originalSnippet
            val sugg = dto.suggestedReplacement
            if (orig.isBlank() || orig.trim() == sugg.trim()) {
                return@mapNotNull null
            }

            val conf = if (dto.confidence.equals("MEDIUM", ignoreCase = true)) {
                ConfidenceLevel.MEDIUM
            } else {
                ConfidenceLevel.HIGH
            }
            if (strictnessMode == StrictnessMode.CONSERVATIVE && conf != ConfidenceLevel.HIGH) {
                return@mapNotNull null
            }

            var foundIdx = originalText.indexOf(orig, startIndex = searchCursor)
            if (foundIdx < 0) {
                foundIdx = originalText.indexOf(orig)
            }
            val startIdx = if (foundIdx >= 0) foundIdx else 0
            val endIdx = if (foundIdx >= 0) {
                foundIdx + orig.length
            } else {
                0
            }
            if (foundIdx >= 0) {
                searchCursor = (foundIdx + orig.length).coerceAtMost(originalText.length)
            }

            val cat = when (dto.category.uppercase()) {
                "PUNCTUATION" -> CorrectionCategory.PUNCTUATION
                "SPELLING_HAMZA", "HAMZA" -> CorrectionCategory.SPELLING_HAMZA
                "SPELLING_GENERAL", "SPELLING" -> CorrectionCategory.SPELLING_GENERAL
                "SHADDA", "DIACRITICS_SHADDA", "SHADDA_GEMINATION" -> CorrectionCategory.SHADDA
                "AGREEMENT" -> CorrectionCategory.AGREEMENT
                else -> CorrectionCategory.GRAMMAR
            }

            CorrectionItem(
                id = UUID.randomUUID().toString(),
                originalSnippet = orig,
                suggestedReplacement = sugg,
                startIndex = startIdx,
                endIndex = endIdx,
                category = cat,
                issueDescriptionAr = dto.issueDescriptionAr,
                issueDescriptionEn = dto.issueDescriptionEn,
                explanationAr = dto.explanationAr,
                explanationEn = dto.explanationEn,
                ruleReference = dto.ruleReference,
                confidence = conf
            )
        }

        val corrected = if (geminiOutput.fullyCorrectedText.isNotBlank()) {
            geminiOutput.fullyCorrectedText.trim()
        } else {
            var text = originalText
            items.forEach { item ->
                if (item.originalSnippet.isNotEmpty()) {
                    text = text.replaceFirst(item.originalSnippet, item.suggestedReplacement)
                }
            }
            text
        }

        val grammarCount = items.count { it.category == CorrectionCategory.GRAMMAR || it.category == CorrectionCategory.AGREEMENT }
        val punctCount = items.count { it.category == CorrectionCategory.PUNCTUATION }

        val stats = AnalysisStats(
            wordCount = words.size,
            charCount = originalText.length,
            issueCount = items.size,
            grammarCount = grammarCount,
            punctuationCount = punctCount
        )

        return CorrectionResult(
            originalText = originalText,
            correctedText = corrected,
            items = items,
            stats = stats
        )
    }
}
