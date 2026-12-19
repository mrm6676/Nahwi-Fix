package com.example.nahwifix.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.nahwifix.auth.GoogleAuthHelper
import com.example.nahwifix.data.AppDatabase
import com.example.nahwifix.data.HistoryEntity
import com.example.nahwifix.data.HistoryRepository
import com.example.nahwifix.data.firebase.CloudHistoryItem
import com.example.nahwifix.data.firebase.CloudHistoryRepository
import com.example.nahwifix.data.repository.AllamArabicWritingRepository
import com.example.nahwifix.data.repository.GeminiArabicGrammarRepository
import com.example.nahwifix.engine.ArabicGrammarEngine
import com.example.nahwifix.model.AppLanguage
import com.example.nahwifix.model.CorrectionItem
import com.example.nahwifix.model.CorrectionResult
import com.example.nahwifix.model.StrictnessMode
import com.example.nahwifix.speech.ArabicSpeechDictationManager
import com.example.nahwifix.speech.AudioRecorderManager
import com.example.nahwifix.util.ExportHelper
import com.example.nahwifix.util.ImageOcrHelper
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.Locale

sealed interface AudioTranscriptionState {
    data object Idle : AudioTranscriptionState
    data class Recording(val elapsedSeconds: Int) : AudioTranscriptionState
    data object Transcribing : AudioTranscriptionState
    data class Success(val transcript: String) : AudioTranscriptionState
    data class Error(val message: String) : AudioTranscriptionState
}

sealed interface CloudHistoryUiState {
    data object SignedOut : CloudHistoryUiState
    data object Loading : CloudHistoryUiState
    data class Success(val items: List<CloudHistoryItem>) : CloudHistoryUiState
    data class Error(val message: String) : CloudHistoryUiState
}

class NahwiFixViewModel(application: Application) : AndroidViewModel(application), TextToSpeech.OnInitListener {

    private val historyRepository: HistoryRepository
    private val cloudHistoryRepository: CloudHistoryRepository
    val geminiRepository: GeminiArabicGrammarRepository = GeminiArabicGrammarRepository()
    val allamRepository: AllamArabicWritingRepository = AllamArabicWritingRepository()

    private var authStateListener: FirebaseAuth.AuthStateListener? = null
    private var cloudHistoryJob: Job? = null

    init {
        val db = AppDatabase.getDatabase(application)
        historyRepository = HistoryRepository(db.historyDao())
        cloudHistoryRepository = CloudHistoryRepository(application)
        initTts(application)
    }

    val historyList: StateFlow<List<HistoryEntity>> = historyRepository.allHistory.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = emptyList()
    )

    private val _strictnessMode = MutableStateFlow(StrictnessMode.CONSERVATIVE)
    val strictnessMode: StateFlow<StrictnessMode> = _strictnessMode.asStateFlow()

    private val _isFullTashkeelEnabled = MutableStateFlow(false)
    val isFullTashkeelEnabled: StateFlow<Boolean> = _isFullTashkeelEnabled.asStateFlow()

    private val _isDiacritizing = MutableStateFlow(false)
    val isDiacritizing: StateFlow<Boolean> = _isDiacritizing.asStateFlow()

    private val _isOcrProcessing = MutableStateFlow(false)
    val isOcrProcessing: StateFlow<Boolean> = _isOcrProcessing.asStateFlow()

    private val _isExporting = MutableStateFlow(false)
    val isExporting: StateFlow<Boolean> = _isExporting.asStateFlow()

    // Firebase Auth & Cloud Sync state
    private val _currentUser = MutableStateFlow<FirebaseUser?>(null)
    val currentUser: StateFlow<FirebaseUser?> = _currentUser.asStateFlow()

    private val _isAuthLoading = MutableStateFlow(false)
    val isAuthLoading: StateFlow<Boolean> = _isAuthLoading.asStateFlow()

    private val _authError = MutableStateFlow<String?>(null)
    val authError: StateFlow<String?> = _authError.asStateFlow()

    private val _isSyncingHistory = MutableStateFlow(false)
    val isSyncingHistory: StateFlow<Boolean> = _isSyncingHistory.asStateFlow()

    private val _cloudHistoryState = MutableStateFlow<CloudHistoryUiState>(CloudHistoryUiState.SignedOut)
    val cloudHistoryState: StateFlow<CloudHistoryUiState> = _cloudHistoryState.asStateFlow()

    private val _inputText = MutableStateFlow("ذهب محمد الى المدرسة، و هو يحمل كتبه وشاهد عصفورا جميلا.")
    val inputText: StateFlow<String> = _inputText.asStateFlow()

    private val _result = MutableStateFlow(
        ArabicGrammarEngine.analyzeText(_inputText.value, StrictnessMode.CONSERVATIVE)
    )
    val result: StateFlow<CorrectionResult> = _result.asStateFlow()

    private val _selectedItem = MutableStateFlow<CorrectionItem?>(_result.value.items.firstOrNull())
    val selectedItem: StateFlow<CorrectionItem?> = _selectedItem.asStateFlow()

    private val _language = MutableStateFlow(AppLanguage.ARABIC)
    val language: StateFlow<AppLanguage> = _language.asStateFlow()

    private val _isDarkMode = MutableStateFlow(false)
    val isDarkMode: StateFlow<Boolean> = _isDarkMode.asStateFlow()

    private val _thinkBeforeReply = MutableStateFlow(true)
    val thinkBeforeReply: StateFlow<Boolean> = _thinkBeforeReply.asStateFlow()

    private val _isAnalyzing = MutableStateFlow(false)
    val isAnalyzing: StateFlow<Boolean> = _isAnalyzing.asStateFlow()

    private var analyzeJob: Job? = null

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    // Write with AI state
    private val _isGeneratingWithAi = MutableStateFlow(false)
    val isGeneratingWithAi: StateFlow<Boolean> = _isGeneratingWithAi.asStateFlow()

    private val _aiWritingPrompt = MutableStateFlow("")
    val aiWritingPrompt: StateFlow<String> = _aiWritingPrompt.asStateFlow()

    private val _aiTone = MutableStateFlow("formal") // formal, creative, concise, academic, persuasive
    val aiTone: StateFlow<String> = _aiTone.asStateFlow()

    private val _aiGeneratedText = MutableStateFlow<String?>(null)
    val aiGeneratedText: StateFlow<String?> = _aiGeneratedText.asStateFlow()

    private val _isWriteAiExpanded = MutableStateFlow(false)
    val isWriteAiExpanded: StateFlow<Boolean> = _isWriteAiExpanded.asStateFlow()

    // Reader Mode for people who can't read / Accessibility
    private var textToSpeech: TextToSpeech? = null
    private val _isTtsReady = MutableStateFlow(false)
    val isTtsReady: StateFlow<Boolean> = _isTtsReady.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _isReaderModeActive = MutableStateFlow(false)
    val isReaderModeActive: StateFlow<Boolean> = _isReaderModeActive.asStateFlow()

    private val _readerFontSize = MutableStateFlow(22) // default 22sp for large readable text
    val readerFontSize: StateFlow<Int> = _readerFontSize.asStateFlow()

    private val _isHighContrast = MutableStateFlow(false)
    val isHighContrast: StateFlow<Boolean> = _isHighContrast.asStateFlow()

    // Microphone / Speech Dictation
    private val dictationManager = ArabicSpeechDictationManager(application)
    val isListeningToVoice: StateFlow<Boolean> = dictationManager.isListening

    // Audio Recording & Gemini Transcription (gemini-3.5-transcribe)
    private val audioRecorderManager = AudioRecorderManager(application)
    private val _transcriptionState = MutableStateFlow<AudioTranscriptionState>(AudioTranscriptionState.Idle)
    val transcriptionState: StateFlow<AudioTranscriptionState> = _transcriptionState.asStateFlow()

    init {
        // Collect recognized speech and append/replace into input text
        viewModelScope.launch {
            dictationManager.dictatedText.collect { spokenText ->
                if (spokenText.isNotBlank()) {
                    val current = _inputText.value.trim()
                    val combined = if (current.isEmpty()) {
                        spokenText
                    } else {
                        "$current $spokenText"
                    }
                    _inputText.value = combined
                    analyzeText()
                    _statusMessage.value = if (_language.value == AppLanguage.ARABIC)
                        "تمت إضافة الإملاء الصوتي وتدقيقه لغوياً"
                    else
                        "Voice dictation added & analyzed"
                }
            }
        }

        viewModelScope.launch {
            dictationManager.errorMessage.collect { err ->
                if (err != null) {
                    _statusMessage.value = err
                }
            }
        }

        viewModelScope.launch {
            audioRecorderManager.recordingSeconds.collect { seconds ->
                if (audioRecorderManager.isRecording.value) {
                    _transcriptionState.value = AudioTranscriptionState.Recording(seconds)
                }
            }
        }

        setupFirebaseAuthListener()
    }

    private fun setupFirebaseAuthListener() {
        try {
            val auth = FirebaseAuth.getInstance()
            val listener = FirebaseAuth.AuthStateListener { firebaseAuth ->
                val user = firebaseAuth.currentUser
                _currentUser.value = user
                if (user != null && user.uid.isNotBlank()) {
                    observeCloudHistoryFor(user.uid)
                } else {
                    cloudHistoryJob?.cancel()
                    cloudHistoryJob = null
                    _cloudHistoryState.value = CloudHistoryUiState.SignedOut
                }
            }
            authStateListener = listener
            auth.addAuthStateListener(listener)
        } catch (e: Throwable) {
            Log.w("NahwiFixViewModel", "FirebaseAuth init deferred: ${e.message}")
        }
    }

    private fun observeCloudHistoryFor(uid: String) {
        cloudHistoryJob?.cancel()
        _cloudHistoryState.value = CloudHistoryUiState.Loading
        cloudHistoryJob = viewModelScope.launch {
            cloudHistoryRepository.observeHistory(uid)
                .map<List<CloudHistoryItem>, CloudHistoryUiState> { CloudHistoryUiState.Success(it) }
                .catch { error ->
                    if (error is CancellationException) throw error
                    emit(
                        CloudHistoryUiState.Error(
                            if (_language.value == AppLanguage.ARABIC)
                                "تعذّر مزامنة السجل السحابي: ${error.message ?: "خطأ في الصلاحيات أو الشبكة"}"
                            else
                                "Cloud sync failed: ${error.message ?: "Permission or network error"}"
                        )
                    )
                }
                .collect { state ->
                    _cloudHistoryState.value = state
                }
        }
    }

    fun attemptAutoSignIn(context: Context) {
        viewModelScope.launch {
            val user = GoogleAuthHelper.attemptAutoSignIn(context)
            if (user != null) {
                cloudHistoryRepository.upsertUserProfile(user, _strictnessMode.value)
            }
        }
    }

    fun signInWithGoogle(context: Context) {
        _isAuthLoading.value = true
        _authError.value = null
        viewModelScope.launch {
            val result = GoogleAuthHelper.signInWithGoogle(context)
            _isAuthLoading.value = false
            result.onSuccess { user ->
                _currentUser.value = user
                cloudHistoryRepository.upsertUserProfile(user, _strictnessMode.value)
                _statusMessage.value = if (_language.value == AppLanguage.ARABIC)
                    "تم تسجيل الدخول عبر Google بنجاح"
                else
                    "Signed in with Google successfully"
            }.onFailure { err ->
                val msg = if (_language.value == AppLanguage.ARABIC)
                    "تعذر تسجيل الدخول عبر Google: ${err.message ?: "تم الإلغاء"}"
                else
                    "Google Sign-In failed: ${err.message ?: "Cancelled"}"
                _authError.value = msg
                _statusMessage.value = msg
            }
        }
    }

    fun signOut(context: Context) {
        viewModelScope.launch {
            GoogleAuthHelper.signOut(context)
            _currentUser.value = null
            _authError.value = null
            _cloudHistoryState.value = CloudHistoryUiState.SignedOut
            _statusMessage.value = if (_language.value == AppLanguage.ARABIC)
                "تم تسجيل الخروج بنجاح"
            else
                "Signed out successfully"
        }
    }

    fun syncLocalHistoryToCloud() {
        val user = _currentUser.value ?: return
        if (user.uid.isBlank()) return
        _isSyncingHistory.value = true
        viewModelScope.launch {
            val localItems = historyList.value
            val result = cloudHistoryRepository.syncLocalHistory(localItems, _strictnessMode.value)
            _isSyncingHistory.value = false
            result.onSuccess { count ->
                _statusMessage.value = if (_language.value == AppLanguage.ARABIC)
                    "تمت مزامنة $count سجل مع السحابة بنجاح"
                else
                    "Synced $count records to cloud"
            }.onFailure { err ->
                _statusMessage.value = if (_language.value == AppLanguage.ARABIC)
                    "فشلت المزامنة: ${err.message}"
                else
                    "Sync failed: ${err.message}"
            }
        }
    }

    private fun initTts(context: Application) {
        try {
            textToSpeech = TextToSpeech(context, this)
        } catch (e: Exception) {
            Log.e("NahwiFixViewModel", "TTS Init error", e)
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val tts = textToSpeech ?: return
            var configuredLocale = false
            val arabicLocales = listOf(
                Locale("ar", "SA"),
                Locale.forLanguageTag("ar-SA"),
                Locale("ar", "EG"),
                Locale("ar")
            )
            for (loc in arabicLocales) {
                val avail = tts.isLanguageAvailable(loc)
                if (avail >= TextToSpeech.LANG_AVAILABLE) {
                    tts.setLanguage(loc)
                    configuredLocale = true
                    break
                }
            }
            if (!configuredLocale) {
                tts.setLanguage(Locale("ar", "SA"))
            }
            tts.setSpeechRate(0.92f)
            tts.setPitch(1.0f)
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    _isSpeaking.value = true
                }

                override fun onDone(utteranceId: String?) {
                    _isSpeaking.value = false
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    _isSpeaking.value = false
                }
            })
            _isTtsReady.value = true
            Log.d("NahwiFixViewModel", "Arabic TTS successfully initialized")
        } else {
            _isTtsReady.value = false
            Log.w("NahwiFixViewModel", "TTS onInit failed with status $status")
        }
    }

    fun toggleReaderMode() {
        _isReaderModeActive.value = !_isReaderModeActive.value
        if (_isReaderModeActive.value) {
            _statusMessage.value = if (_language.value == AppLanguage.ARABIC)
                "تم تفعيل وضع القارئ الصوتي الميسر"
            else
                "Reader Mode activated"
        } else {
            stopSpeaking()
            if (audioRecorderManager.isRecording.value) {
                cancelAudioTranscription()
            }
        }
    }

    fun setReaderModeActive(active: Boolean) {
        _isReaderModeActive.value = active
        if (!active) {
            stopSpeaking()
            if (audioRecorderManager.isRecording.value) {
                cancelAudioTranscription()
            }
        }
    }

    fun setReaderFontSize(size: Int) {
        _readerFontSize.value = size.coerceIn(16, 36)
    }

    fun increaseReaderFontSize() {
        setReaderFontSize(_readerFontSize.value + 2)
    }

    fun decreaseReaderFontSize() {
        setReaderFontSize(_readerFontSize.value - 2)
    }

    fun toggleHighContrast() {
        _isHighContrast.value = !_isHighContrast.value
    }

    fun speakText(textToRead: String) {
        val targetText = textToRead.ifBlank { _inputText.value }.ifBlank {
            "ذهب محمدٌ إلى المدرسةِ، وهو يحملُ كتبَه وشاهدَ عصفوراً جميلاً."
        }.trim()

        if (textToSpeech == null) {
            initTts(getApplication())
        }

        val tts = textToSpeech
        if (tts != null) {
            _isSpeaking.value = true
            tts.stop()
            val params = android.os.Bundle()
            params.putString(TextToSpeech.Engine.KEY_PARAM_UTTERANCE_ID, "NAHWI_READER_${System.currentTimeMillis()}")
            val queueResult = tts.speak(targetText, TextToSpeech.QUEUE_FLUSH, params, "NAHWI_READER")
            if (queueResult == TextToSpeech.ERROR) {
                tts.speak(targetText, TextToSpeech.QUEUE_FLUSH, null)
            }
            _statusMessage.value = if (_language.value == AppLanguage.ARABIC)
                "🔊 جارٍ قراءة النص صوتياً..."
            else
                "🔊 Reading text aloud..."
        } else {
            _statusMessage.value = if (_language.value == AppLanguage.ARABIC)
                "خدمة النطق الصوتي غير مفعلة على جهازك"
            else
                "Text-to-speech service not available"
        }
    }

    fun stopSpeaking() {
        textToSpeech?.stop()
        _isSpeaking.value = false
    }

    // Voice Dictation Controls
    fun startDictation() {
        // If TTS is speaking, stop it so it doesn't feed into microphone
        stopSpeaking()
        dictationManager.startListening { spoken ->
            if (spoken.isNotBlank()) {
                val cur = _inputText.value.trim()
                _inputText.value = if (cur.isEmpty()) spoken else "$cur $spoken"
                analyzeText()
            }
        }
        _statusMessage.value = if (_language.value == AppLanguage.ARABIC)
            "تحدث الآن باللغة العربية وسيتم تحويل صوتك لنص..."
        else
            "Speak in Arabic now..."
    }

    fun stopDictation() {
        dictationManager.stopListening()
        _statusMessage.value = if (_language.value == AppLanguage.ARABIC)
            "تم إيقاف الإملاء الصوتي"
        else
            "Voice dictation stopped"
    }

    fun toggleDictation() {
        if (isListeningToVoice.value) {
            stopDictation()
        } else {
            startDictation()
        }
    }

    // Audio Recording & Gemini 3.5 Transcribe Controls (Accessible Reader Mode)
    fun startAudioTranscription() {
        stopSpeaking()
        if (isListeningToVoice.value) {
            stopDictation()
        }

        val startResult = audioRecorderManager.startRecording(
            onMaxSizeReached = { stopAndTranscribeAudio() }
        )

        startResult.onSuccess {
            _transcriptionState.value = AudioTranscriptionState.Recording(0)
            _statusMessage.value = if (_language.value == AppLanguage.ARABIC) {
                "جارٍ تسجيل الصوت للتفريغ عبر gemini-3.5-transcribe..."
            } else {
                "Recording audio for gemini-3.5-transcribe..."
            }
        }.onFailure { err ->
            val msg = if (_language.value == AppLanguage.ARABIC) {
                "تعذر بدء التسجيل الصوتي: ${err.message ?: "المايكروفون غير متاح"}"
            } else {
                "Could not start audio recording: ${err.message ?: "Microphone unavailable"}"
            }
            _transcriptionState.value = AudioTranscriptionState.Error(msg)
            _statusMessage.value = msg
        }
    }

    fun stopAndTranscribeAudio() {
        if (!audioRecorderManager.isRecording.value) return

        val stopResult = audioRecorderManager.stopAndReadBytes()
        stopResult.onFailure { err ->
            val msg = err.message ?: if (_language.value == AppLanguage.ARABIC) {
                "التسجيل قصير جداً أو فارغ"
            } else {
                "Recording was too short or empty"
            }
            _transcriptionState.value = AudioTranscriptionState.Error(msg)
            _statusMessage.value = msg
        }.onSuccess { recorded ->
            _transcriptionState.value = AudioTranscriptionState.Transcribing
            viewModelScope.launch {
                val isArabicUi = _language.value == AppLanguage.ARABIC
                val result = geminiRepository.transcribeAudio(
                    audioBytes = recorded.bytes,
                    mimeType = recorded.mimeType,
                    isArabicUi = isArabicUi
                )
                result.onSuccess { transcript ->
                    _transcriptionState.value = AudioTranscriptionState.Success(transcript)
                    val current = _inputText.value.trim()
                    val combined = if (current.isEmpty()) transcript else "$current $transcript"
                    _inputText.value = combined
                    analyzeText()
                    _statusMessage.value = if (isArabicUi) {
                        "تم تفريغ الصوت بنجاح وإضافته للتدقيق"
                    } else {
                        "Audio transcribed and added to editor"
                    }
                }.onFailure { err ->
                    val errMsg = err.message ?: if (isArabicUi) {
                        "فشل تفريغ الصوت"
                    } else {
                        "Audio transcription failed"
                    }
                    _transcriptionState.value = AudioTranscriptionState.Error(errMsg)
                    _statusMessage.value = errMsg
                }
            }
        }
    }

    fun cancelAudioTranscription() {
        audioRecorderManager.cancelRecording()
        _transcriptionState.value = AudioTranscriptionState.Idle
    }

    fun dismissAudioTranscriptionState() {
        _transcriptionState.value = AudioTranscriptionState.Idle
    }

    fun replaceInputWithTranscription(transcript: String) {
        if (transcript.isBlank()) return
        updateInputText(transcript.trim())
        _statusMessage.value = if (_language.value == AppLanguage.ARABIC) {
            "تم اعتماد النص المفرّغ في المحرر وتدقيقه"
        } else {
            "Replaced editor text with transcription"
        }
    }

    override fun onCleared() {
        super.onCleared()
        authStateListener?.let { listener ->
            try {
                FirebaseAuth.getInstance().removeAuthStateListener(listener)
            } catch (_: Throwable) {}
        }
        cloudHistoryJob?.cancel()
        textToSpeech?.stop()
        textToSpeech?.shutdown()
        dictationManager.destroy()
        audioRecorderManager.release()
    }

    fun updateInputText(newText: String) {
        _inputText.value = newText
        analyzeText(immediate = false)
    }

    fun analyzeText(immediate: Boolean = false) {
        val currentText = _inputText.value.trim()
        analyzeJob?.cancel()

        if (currentText.isEmpty()) {
            _isAnalyzing.value = false
            _result.value = CorrectionResult()
            _selectedItem.value = null
            return
        }

        // Instant zero-latency local pass so highlights and stats update immediately
        val mode = _strictnessMode.value
        val instantLocal = ArabicGrammarEngine.analyzeText(currentText, mode)
        _result.value = instantLocal
        if (_selectedItem.value == null || !instantLocal.items.any { it.id == _selectedItem.value?.id }) {
            _selectedItem.value = instantLocal.items.firstOrNull()
        }

        analyzeJob = viewModelScope.launch {
            if (!immediate) {
                delay(450L)
            }
            if (_inputText.value.trim() != currentText) return@launch

            if (geminiRepository.isGeminiConfigured()) {
                _isAnalyzing.value = true
            }
            try {
                val analysisResult = geminiRepository.analyzeArabicText(
                    text = currentText,
                    deepReasoning = _thinkBeforeReply.value,
                    strictnessMode = mode,
                    autoTashkeel = _isFullTashkeelEnabled.value
                )

                // Guard against stale async completion after newer edits
                if (_inputText.value.trim() != currentText) return@launch

                val analysis = analysisResult.getOrDefault(instantLocal)
                _result.value = analysis

                if (_selectedItem.value == null || !analysis.items.any { it.id == _selectedItem.value?.id }) {
                    _selectedItem.value = analysis.items.firstOrNull()
                }

                if (analysis.items.isNotEmpty()) {
                    historyRepository.saveCheck(
                        original = analysis.originalText,
                        corrected = analysis.correctedText,
                        issueCount = analysis.items.size
                    )
                    if (_currentUser.value != null && !_currentUser.value?.uid.isNullOrBlank()) {
                        cloudHistoryRepository.saveCheck(
                            original = analysis.originalText,
                            corrected = analysis.correctedText,
                            issueCount = analysis.items.size,
                            strictnessMode = mode
                        )
                    }
                }
            } finally {
                _isAnalyzing.value = false
            }
        }
    }

    fun setStrictnessMode(mode: StrictnessMode) {
        if (_strictnessMode.value == mode) return
        _strictnessMode.value = mode
        _currentUser.value?.let { user ->
            viewModelScope.launch {
                cloudHistoryRepository.upsertUserProfile(user, mode)
            }
        }
        analyzeText(immediate = true)
        _statusMessage.value = if (_language.value == AppLanguage.ARABIC)
            "تم تغيير مستوى التدقيق إلى: ${mode.titleAr}"
        else
            "Strictness mode: ${mode.titleEn}"
    }

    fun setFullTashkeelEnabled(enabled: Boolean) {
        _isFullTashkeelEnabled.value = enabled
        analyzeText(immediate = true)
        _statusMessage.value = if (_language.value == AppLanguage.ARABIC) {
            if (enabled) "تم تفعيل التشكيل الكامل التلقائي" else "تم إيقاف التشكيل الكامل التلقائي"
        } else {
            if (enabled) "Full Tashkeel auto-diacritization enabled" else "Full Tashkeel auto-diacritization disabled"
        }
    }

    fun applyFullTashkeelNow() {
        val currentText = _inputText.value.trim()
        if (currentText.isEmpty()) return
        _isDiacritizing.value = true
        viewModelScope.launch {
            val isAr = _language.value == AppLanguage.ARABIC
            val res = geminiRepository.diacritizeArabicText(currentText, isArabicUi = isAr)
            _isDiacritizing.value = false
            res.onSuccess { vocalized ->
                if (vocalized.isNotBlank()) {
                    _inputText.value = vocalized
                    val analyzed = ArabicGrammarEngine.analyzeText(vocalized, _strictnessMode.value)
                    _result.value = analyzed
                    _selectedItem.value = analyzed.items.firstOrNull()
                    _statusMessage.value = if (isAr) "تم ضبط النص بالتشكيل الكامل" else "Full Tashkeel applied"
                }
            }.onFailure { err ->
                _statusMessage.value = if (isAr) "تعذر التشكيل: ${err.message}" else "Diacritization failed: ${err.message}"
            }
        }
    }

    fun stripTashkeelNow() {
        val stripped = ArabicGrammarEngine.stripDiacritics(_inputText.value)
        if (stripped != _inputText.value) {
            _inputText.value = stripped
            analyzeText(immediate = true)
            _statusMessage.value = if (_language.value == AppLanguage.ARABIC)
                "تمت إزالة التشكيل والحركات"
            else
                "Removed all diacritics"
        }
    }

    fun extractTextFromImage(context: Context, uri: Uri) {
        _isOcrProcessing.value = true
        val isAr = _language.value == AppLanguage.ARABIC
        viewModelScope.launch {
            val imgResult = ImageOcrHelper.loadCompressedJpeg(context, uri)
            imgResult.onFailure { err ->
                _isOcrProcessing.value = false
                _statusMessage.value = if (isAr) "تعذر قراءة الصورة: ${err.message}" else "Could not read image: ${err.message}"
            }.onSuccess { bytes ->
                val ocrResult = geminiRepository.extractArabicTextFromImage(bytes, "image/jpeg", isAr)
                _isOcrProcessing.value = false
                ocrResult.onSuccess { extracted ->
                    updateInputText(extracted)
                    _statusMessage.value = if (isAr)
                        "تم استخراج النص من الصورة وتدقيقه"
                    else
                        "Extracted Arabic text from image"
                }.onFailure { err ->
                    _statusMessage.value = err.message ?: if (isAr) "فشل استخراج النص من الصورة" else "OCR failed"
                }
            }
        }
    }

    fun exportAsPdf(context: Context) {
        val original = _inputText.value.trim()
        val corrected = _result.value.correctedText.ifBlank { original }
        if (corrected.isBlank()) return
        _isExporting.value = true
        val isAr = _language.value == AppLanguage.ARABIC
        viewModelScope.launch {
            val res = ExportHelper.exportAndSharePdf(
                context = context,
                correctedText = corrected,
                originalText = original,
                issueCount = _result.value.items.size,
                isArabic = isAr
            )
            _isExporting.value = false
            res.onFailure { err ->
                _statusMessage.value = if (isAr) "تعذر تصدير PDF: ${err.message}" else "PDF export failed: ${err.message}"
            }
        }
    }

    fun exportAsTxt(context: Context) {
        val corrected = _result.value.correctedText.ifBlank { _inputText.value }.trim()
        if (corrected.isBlank()) return
        _isExporting.value = true
        val isAr = _language.value == AppLanguage.ARABIC
        viewModelScope.launch {
            val res = ExportHelper.exportAndShareTxt(context, corrected, isAr)
            _isExporting.value = false
            res.onFailure { err ->
                _statusMessage.value = if (isAr) "تعذر تصدير الملف: ${err.message}" else "TXT export failed: ${err.message}"
            }
        }
    }

    fun shareCorrectedText(context: Context) {
        val corrected = _result.value.correctedText.ifBlank { _inputText.value }.trim()
        if (corrected.isBlank()) return
        ExportHelper.sharePlainText(context, corrected, _language.value == AppLanguage.ARABIC)
    }

    fun selectItem(item: CorrectionItem) {
        _selectedItem.value = item
    }

    fun applySingleCorrection(item: CorrectionItem) {
        val currentText = _inputText.value
        val updated = if (item.startIndex in 0..currentText.length &&
            item.endIndex in item.startIndex..currentText.length &&
            currentText.substring(item.startIndex, item.endIndex) == item.originalSnippet
        ) {
            currentText.substring(0, item.startIndex) +
                    item.suggestedReplacement +
                    currentText.substring(item.endIndex)
        } else {
            currentText.replaceFirst(item.originalSnippet, item.suggestedReplacement)
        }
        _inputText.value = updated
        val newResult = ArabicGrammarEngine.analyzeText(updated, _strictnessMode.value)
        _result.value = newResult
        _selectedItem.value = newResult.items.firstOrNull()
        _statusMessage.value = if (_language.value == AppLanguage.ARABIC)
            "تم تصحيح '${item.originalSnippet}' إلى '${item.suggestedReplacement}'"
        else
            "Fixed '${item.originalSnippet}' to '${item.suggestedReplacement}'"
    }

    fun fixAllErrors() {
        val currentText = _inputText.value.trim()
        if (currentText.isEmpty()) return

        val mode = _strictnessMode.value
        val currentResult = _result.value
        val analysis = if (currentResult.originalText.trim() == currentText && currentResult.correctedText.isNotBlank()) {
            currentResult
        } else {
            ArabicGrammarEngine.analyzeText(currentText, mode)
        }

        if (analysis.correctedText.isNotBlank()) {
            val errorCount = analysis.items.size
            _inputText.value = analysis.correctedText
            val postFixLocal = ArabicGrammarEngine.analyzeText(analysis.correctedText, mode)
            val finalApplied = if (postFixLocal.items.isNotEmpty() && postFixLocal.correctedText.isNotBlank()) {
                _inputText.value = postFixLocal.correctedText
                ArabicGrammarEngine.analyzeText(postFixLocal.correctedText, mode)
            } else {
                postFixLocal
            }
            _result.value = finalApplied
            _selectedItem.value = finalApplied.items.firstOrNull()
            _statusMessage.value = if (_language.value == AppLanguage.ARABIC)
                if (errorCount > 0) "تم تصحيح كافة الأخطاء ($errorCount خطأ) بنجاح!" else "النص سليم وخالٍ من الأخطاء"
            else
                if (errorCount > 0) "Fixed all $errorCount errors successfully!" else "Text is clean and error-free"
        }
    }

    fun applyAllCorrections() {
        fixAllErrors()
    }

    fun loadSample(index: Int) {
        val samples = listOf(
            "ذهب محمد الى المدرسة، و هو يحمل كتبه وشاهد عصفورا جميلا.",
            "إن المعلمة يساعد الطلاب في فهم الدرس.",
            "كان الولد يلعب في الحديقةُ وشاهد عصفوراً جميلاً."
        )
        if (index in samples.indices) {
            updateInputText(samples[index])
        }
    }

    fun clearInput() {
        _inputText.value = ""
        _result.value = CorrectionResult()
        _selectedItem.value = null
    }

    fun toggleDarkMode() {
        _isDarkMode.value = !_isDarkMode.value
    }

    fun toggleLanguage() {
        _language.value = if (_language.value == AppLanguage.ARABIC) AppLanguage.ENGLISH else AppLanguage.ARABIC
    }

    fun toggleThinkBeforeReply() {
        _thinkBeforeReply.value = !_thinkBeforeReply.value
    }

    fun setWriteAiExpanded(expanded: Boolean) {
        _isWriteAiExpanded.value = expanded
    }

    fun toggleWriteAiExpanded() {
        _isWriteAiExpanded.value = !_isWriteAiExpanded.value
    }

    fun updateAiWritingPrompt(prompt: String) {
        _aiWritingPrompt.value = prompt
    }

    fun setAiTone(tone: String) {
        _aiTone.value = tone
    }

    fun generateWithAi(prompt: String = _aiWritingPrompt.value, tone: String = _aiTone.value) {
        val currentPrompt = prompt.trim()
        val currentContent = _inputText.value.trim()
        if (currentPrompt.isEmpty() && currentContent.isEmpty()) return

        _isGeneratingWithAi.value = true
        viewModelScope.launch {
            val result = allamRepository.writeWithAllam(
                prompt = currentPrompt,
                currentText = currentContent,
                tone = tone
            )
            _isGeneratingWithAi.value = false
            result.onSuccess { text ->
                _aiGeneratedText.value = text
                _statusMessage.value = if (_language.value == AppLanguage.ARABIC)
                    "تمت الكتابة بالذكاء الاصطناعي بنجاح!"
                else
                    "Text generated with AI successfully!"
            }.onFailure { err ->
                _statusMessage.value = if (_language.value == AppLanguage.ARABIC)
                    "تعذر توليد النص: ${err.message}"
                else
                    "Failed to generate: ${err.message}"
            }
        }
    }

    fun applyAiGeneratedTextToInput() {
        val generated = _aiGeneratedText.value ?: return
        updateInputText(generated)
        _statusMessage.value = if (_language.value == AppLanguage.ARABIC)
            "تم تطبيق النص المولد في مساحة التدقيق"
        else
            "Applied generated text to checker"
    }

    fun appendAiGeneratedTextToInput() {
        val generated = _aiGeneratedText.value ?: return
        val current = _inputText.value.trim()
        val combined = if (current.isEmpty()) generated else "$current\n\n$generated"
        updateInputText(combined)
        _statusMessage.value = if (_language.value == AppLanguage.ARABIC)
            "تم إلحاق النص المولد بالنص الحالي"
        else
            "Appended generated text"
    }

    fun clearAiGeneratedText() {
        _aiGeneratedText.value = null
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun deleteHistoryItem(item: HistoryEntity) {
        viewModelScope.launch {
            historyRepository.deleteCheck(item)
            if (_currentUser.value != null) {
                cloudHistoryRepository.deleteCheckByOriginalText(item.originalText)
            }
            _statusMessage.value = if (_language.value == AppLanguage.ARABIC)
                "تم حذف السجل المحدد"
            else
                "Deleted history record"
        }
    }

    fun deleteCloudHistoryItem(item: CloudHistoryItem) {
        viewModelScope.launch {
            cloudHistoryRepository.deleteCheck(item.id)
            _statusMessage.value = if (_language.value == AppLanguage.ARABIC)
                "تم حذف السجل السحابي"
            else
                "Deleted cloud record"
        }
    }

    fun clearAllHistory() {
        viewModelScope.launch {
            historyRepository.clearHistory()
            if (_currentUser.value != null) {
                cloudHistoryRepository.clearAllHistory()
            }
            _statusMessage.value = if (_language.value == AppLanguage.ARABIC)
                "تم مسح كافة سجلات التحليل"
            else
                "Cleared all analysis history"
        }
    }

    fun restoreHistoryToInput(item: HistoryEntity) {
        updateInputText(item.originalText)
        _statusMessage.value = if (_language.value == AppLanguage.ARABIC)
            "تمت استعادة النص من السجل"
        else
            "Restored text from history"
    }

    fun restoreCloudHistoryToInput(item: CloudHistoryItem) {
        updateInputText(item.originalText)
        _statusMessage.value = if (_language.value == AppLanguage.ARABIC)
            "تمت استعادة النص من السحابة"
        else
            "Restored text from cloud history"
    }
}
