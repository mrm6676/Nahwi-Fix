package com.example.nahwifix.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.nahwifix.model.AppLanguage
import com.example.nahwifix.model.ConfidenceLevel
import com.example.nahwifix.model.CorrectionCategory
import com.example.nahwifix.model.CorrectionItem
import com.example.nahwifix.ui.AudioTranscriptionState
import com.example.nahwifix.ui.NahwiFixViewModel
import com.example.nahwifix.ui.components.AiWriteSheet
import com.example.nahwifix.ui.components.CheckerHistorySheet
import com.example.nahwifix.ui.components.CheckerToolsSheet
import com.example.nahwifix.ui.components.CorrectionInspectorSheet

@Composable
fun ArabicCorrectionScreen(
    viewModel: NahwiFixViewModel,
    onOpenAccountTab: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    val inputText by viewModel.inputText.collectAsStateWithLifecycle()
    val isAnalyzing by viewModel.isAnalyzing.collectAsStateWithLifecycle()
    val result by viewModel.result.collectAsStateWithLifecycle()
    val language by viewModel.language.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()
    val strictnessMode by viewModel.strictnessMode.collectAsStateWithLifecycle()
    val isFullTashkeelEnabled by viewModel.isFullTashkeelEnabled.collectAsStateWithLifecycle()
    val isDiacritizing by viewModel.isDiacritizing.collectAsStateWithLifecycle()
    val isOcrProcessing by viewModel.isOcrProcessing.collectAsStateWithLifecycle()
    val isExporting by viewModel.isExporting.collectAsStateWithLifecycle()
    val thinkBeforeReply by viewModel.thinkBeforeReply.collectAsStateWithLifecycle()

    val isGeneratingWithAi by viewModel.isGeneratingWithAi.collectAsStateWithLifecycle()
    val aiWritingPrompt by viewModel.aiWritingPrompt.collectAsStateWithLifecycle()
    val aiTone by viewModel.aiTone.collectAsStateWithLifecycle()
    val aiGeneratedText by viewModel.aiGeneratedText.collectAsStateWithLifecycle()

    val isReaderModeActive by viewModel.isReaderModeActive.collectAsStateWithLifecycle()
    val isSpeaking by viewModel.isSpeaking.collectAsStateWithLifecycle()
    val readerFontSize by viewModel.readerFontSize.collectAsStateWithLifecycle()

    val isListeningToVoice by viewModel.isListeningToVoice.collectAsStateWithLifecycle()
    val transcriptionState by viewModel.transcriptionState.collectAsStateWithLifecycle()

    val historyList by viewModel.historyList.collectAsStateWithLifecycle()
    val cloudHistoryState by viewModel.cloudHistoryState.collectAsStateWithLifecycle()
    val currentUser by viewModel.currentUser.collectAsStateWithLifecycle()

    val isAr = language == AppLanguage.ARABIC
    val isSignedIn = currentUser != null && !currentUser?.uid.isNullOrBlank()

    var showToolsSheet by remember { mutableStateOf(false) }
    var showAiWriteSheet by remember { mutableStateOf(false) }
    var showHistorySheet by remember { mutableStateOf(false) }
    var inspectedItem by remember { mutableStateOf<CorrectionItem?>(null) }

    // Zero-permission Android Photo Picker for Arabic OCR
    val ocrPhotoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.extractTextFromImage(context, uri)
        }
    }

    val launchOcrPicker = {
        ocrPhotoPicker.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    // Runtime audio permission launcher for dictation & transcription
    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.toggleDictation()
        }
    }

    val transcribeMicLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.startAudioTranscription()
        }
    }

    val busy = isAnalyzing || isDiacritizing || isOcrProcessing || isExporting

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .testTag("checker_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Spacer(modifier = Modifier.height(4.dp)) }

        // Status / Progress feedback banner
        item {
            AnimatedVisibility(visible = statusMessage != null || busy) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        if (busy) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        if (statusMessage != null) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = statusMessage.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { viewModel.clearStatusMessage() },
                                    modifier = Modifier.testTag("dismiss_status_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = if (isAr) "إغلاق" else "Dismiss",
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Main Editor Card
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    // Header stats + active strictness pill
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer
                            ) {
                                Text(
                                    text = if (isAr) strictnessMode.titleAr else strictnessMode.titleEn,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier
                                        .clickable { showToolsSheet = true }
                                        .padding(horizontal = 8.dp, vertical = 4.dp)
                                )
                            }
                            if (isFullTashkeelEnabled) {
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.tertiaryContainer
                                ) {
                                    Text(
                                        text = if (isAr) "تشكيل كامل" else "Tashkeel",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }

                        Text(
                            text = "${result.stats.wordCount} ${if (isAr) "كلمة" else "words"} • ${result.items.size} ${if (isAr) "ملاحظة" else "issues"}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Input Editor
                    OutlinedTextField(
                        value = inputText,
                        onValueChange = { viewModel.updateInputText(it) },
                        placeholder = {
                            Text(
                                text = if (isAr) "اكتب أو الصق النص العربي هنا لتدقيقه..." else "Type or paste Arabic text to check...",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        },
                        textStyle = MaterialTheme.typography.bodyLarge.copy(
                            fontSize = if (isReaderModeActive) readerFontSize.sp else 17.sp,
                            lineHeight = if (isReaderModeActive) (readerFontSize + 10).sp else 26.sp,
                            textDirection = TextDirection.Rtl,
                            textAlign = TextAlign.Right
                        ),
                        minLines = 4,
                        maxLines = 9,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("arabic_input_field")
                    )

                    // Quick icon bar (all IconButtons reserve default 48.dp touch target)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                                modifier = Modifier.testTag("dictation_btn")
                            ) {
                                Icon(
                                    imageVector = if (isListeningToVoice) Icons.Default.Stop else Icons.Default.Mic,
                                    contentDescription = if (isAr) "إملاء صوتي" else "Voice Dictation",
                                    tint = if (isListeningToVoice) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(
                                onClick = {
                                    if (isSpeaking) viewModel.stopSpeaking() else viewModel.speakText(result.correctedText.ifBlank { inputText })
                                },
                                modifier = Modifier.testTag("speak_text_btn")
                            ) {
                                Icon(
                                    imageVector = if (isSpeaking) Icons.Default.Stop else Icons.Default.VolumeUp,
                                    contentDescription = if (isAr) "قراءة صوتية" else "Read Aloud",
                                    tint = if (isSpeaking) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(
                                onClick = launchOcrPicker,
                                modifier = Modifier.testTag("ocr_photo_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.DocumentScanner,
                                    contentDescription = if (isAr) "استخراج النص من صورة" else "Extract text from photo",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                            IconButton(
                                onClick = { viewModel.clearInput() },
                                enabled = inputText.isNotEmpty(),
                                modifier = Modifier.testTag("clear_input_btn")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = if (isAr) "مسح النص" else "Clear Text",
                                    tint = MaterialTheme.colorScheme.outline
                                )
                            }
                        }

                        if (isSignedIn) {
                            Icon(
                                imageVector = Icons.Default.CloudDone,
                                contentDescription = if (isAr) "المزامنة السحابية مفعّلة" else "Cloud sync active",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    // Primary Actions
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { viewModel.fixAllErrors() },
                            enabled = inputText.isNotBlank() && result.items.isNotEmpty(),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("fix_all_btn"),
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                        ) {
                            Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isAr) "تصحيح الكل" else "Fix All",
                                fontWeight = FontWeight.Bold
                            )
                        }
                        FilledTonalButton(
                            onClick = { viewModel.analyzeText(immediate = true) },
                            enabled = inputText.isNotBlank() && !isAnalyzing,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("check_now_btn"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            if (isAnalyzing) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isAr) "فحص دقيق" else "Deep Check",
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }

        // Secondary Tools Chip Row opening clean ModalBottomSheets
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AssistChip(
                    onClick = { showToolsSheet = true },
                    label = { Text(if (isAr) "الأدوات والتشكيل" else "Tools & Tashkeel") },
                    leadingIcon = { Icon(Icons.Default.Tune, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("open_tools_sheet_chip")
                )
                AssistChip(
                    onClick = { showAiWriteSheet = true },
                    label = { Text(if (isAr) "كتابة بالذكاء" else "AI Write") },
                    leadingIcon = { Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("open_ai_sheet_chip")
                )
                AssistChip(
                    onClick = { showHistorySheet = true },
                    label = { Text(if (isAr) "السجل (${historyList.size})" else "History (${historyList.size})") },
                    leadingIcon = { Icon(Icons.Default.History, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("open_history_sheet_chip")
                )
                AssistChip(
                    onClick = { viewModel.exportAsPdf(context) },
                    enabled = inputText.isNotBlank() && !isExporting,
                    label = { Text(if (isAr) "تصدير PDF" else "Export PDF") },
                    leadingIcon = { Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp)) },
                    modifier = Modifier.testTag("quick_export_pdf_chip")
                )
                AssistChip(
                    onClick = { viewModel.loadSample(0) },
                    label = { Text(if (isAr) "مثال" else "Sample") },
                    modifier = Modifier.testTag("load_sample_chip")
                )
            }
        }

        // Optional Reader Mode Audio Transcribe card (shown only when toggled on)
        if (isReaderModeActive) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = if (isAr) "القارئ الصوتي والتفريغ" else "Audio Reader & Transcription",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        when (val state = transcriptionState) {
                            is AudioTranscriptionState.Recording -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(if (isAr) "جارٍ التسجيل... ${state.elapsedSeconds} ث" else "Recording... ${state.elapsedSeconds}s")
                                    Row {
                                        TextButton(onClick = { viewModel.cancelAudioTranscription() }) {
                                            Text(if (isAr) "إلغاء" else "Cancel")
                                        }
                                        Button(onClick = { viewModel.stopAndTranscribeAudio() }) {
                                            Text(if (isAr) "تفريغ" else "Transcribe")
                                        }
                                    }
                                }
                            }
                            is AudioTranscriptionState.Transcribing -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(if (isAr) "جارٍ تفريغ الصوت..." else "Transcribing audio...")
                                }
                            }
                            else -> {
                                OutlinedButton(
                                    onClick = { transcribeMicLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(Icons.Default.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(if (isAr) "تسجيل صوتي للتفريغ النصي" else "Record Audio to Transcribe")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Corrections Header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (result.items.isEmpty()) {
                        if (isAr) "النص سليم لغوياً" else "Text looks clean"
                    } else {
                        if (isAr) "الاقتراحات والتصحيحات (${result.items.size})" else "Suggestions (${result.items.size})"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        if (result.items.isEmpty() && inputText.isNotBlank()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = if (isAr) "لم تُرصد أخطاء عالية الثقة في هذا النص." else "No high-confidence errors detected in this text.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        } else {
            items(result.items, key = { it.id }) { item ->
                CorrectionItemCard(
                    item = item,
                    isAr = isAr,
                    onClick = { inspectedItem = item },
                    onApply = { viewModel.applySingleCorrection(item) },
                    onSpeak = { viewModel.speakText(it) }
                )
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }

    // Modal Bottom Sheets
    if (showToolsSheet) {
        CheckerToolsSheet(
            isAr = isAr,
            strictnessMode = strictnessMode,
            isFullTashkeelEnabled = isFullTashkeelEnabled,
            isDiacritizing = isDiacritizing,
            isOcrProcessing = isOcrProcessing,
            isExporting = isExporting,
            isReaderModeActive = isReaderModeActive,
            readerFontSize = readerFontSize,
            thinkBeforeReply = thinkBeforeReply,
            hasText = inputText.isNotBlank(),
            onDismiss = { showToolsSheet = false },
            onSelectStrictness = { viewModel.setStrictnessMode(it) },
            onToggleFullTashkeel = { viewModel.setFullTashkeelEnabled(it) },
            onApplyFullTashkeelNow = { viewModel.applyFullTashkeelNow() },
            onStripTashkeelNow = { viewModel.stripTashkeelNow() },
            onLaunchOcrPicker = launchOcrPicker,
            onExportPdf = { viewModel.exportAsPdf(context) },
            onExportTxt = { viewModel.exportAsTxt(context) },
            onShareText = { viewModel.shareCorrectedText(context) },
            onToggleReaderMode = { viewModel.toggleReaderMode() },
            onIncreaseFontSize = { viewModel.increaseReaderFontSize() },
            onDecreaseFontSize = { viewModel.decreaseReaderFontSize() },
            onToggleDeepReasoning = { viewModel.toggleThinkBeforeReply() }
        )
    }

    if (showAiWriteSheet) {
        AiWriteSheet(
            isAr = isAr,
            prompt = aiWritingPrompt,
            selectedTone = aiTone,
            generatedText = aiGeneratedText,
            isGenerating = isGeneratingWithAi,
            onDismiss = { showAiWriteSheet = false },
            onPromptChange = { viewModel.updateAiWritingPrompt(it) },
            onToneSelect = { viewModel.setAiTone(it) },
            onGenerate = { viewModel.generateWithAi() },
            onApply = { viewModel.applyAiGeneratedTextToInput() },
            onAppend = { viewModel.appendAiGeneratedTextToInput() },
            onClearGenerated = { viewModel.clearAiGeneratedText() }
        )
    }

    if (showHistorySheet) {
        CheckerHistorySheet(
            isAr = isAr,
            isSignedIn = isSignedIn,
            cloudHistoryState = cloudHistoryState,
            localHistory = historyList,
            onDismiss = { showHistorySheet = false },
            onOpenAccountTab = onOpenAccountTab,
            onSelectLocal = { viewModel.restoreHistoryToInput(it) },
            onDeleteLocal = { viewModel.deleteHistoryItem(it) },
            onSelectCloud = { viewModel.restoreCloudHistoryToInput(it) },
            onDeleteCloud = { viewModel.deleteCloudHistoryItem(it) },
            onClearAll = { viewModel.clearAllHistory() }
        )
    }

    inspectedItem?.let { item ->
        CorrectionInspectorSheet(
            item = item,
            isAr = isAr,
            onDismiss = { inspectedItem = null },
            onApply = { viewModel.applySingleCorrection(item) },
            onSpeak = { viewModel.speakText(it) }
        )
    }
}

@Composable
fun CorrectionItemCard(
    item: CorrectionItem,
    isAr: Boolean,
    onClick: () -> Unit = {},
    onApply: () -> Unit,
    onSpeak: (String) -> Unit = {}
) {
    val badgeColor = when (item.category) {
        CorrectionCategory.GRAMMAR -> MaterialTheme.colorScheme.primary
        CorrectionCategory.PUNCTUATION -> MaterialTheme.colorScheme.tertiary
        CorrectionCategory.SPELLING_HAMZA,
        CorrectionCategory.SPELLING_GENERAL,
        CorrectionCategory.SHADDA -> MaterialTheme.colorScheme.secondary
        CorrectionCategory.AGREEMENT -> MaterialTheme.colorScheme.error
    }

    val catTitle = if (isAr) item.category.titleAr else item.category.titleEn
    val desc = if (isAr) item.issueDescriptionAr else item.issueDescriptionEn

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onClick() }
            .testTag("correction_item_${item.id}"),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = badgeColor.copy(alpha = 0.15f)
                    ) {
                        Text(
                            text = catTitle,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = badgeColor,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    if (item.confidence == ConfidenceLevel.MEDIUM) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer
                        ) {
                            Text(
                                text = if (isAr) "سياقي" else "Hint",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                            )
                        }
                    }
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            val speechContent = "${if (isAr) "الصواب هو" else "Correction is"}: ${item.suggestedReplacement}. $desc"
                            onSpeak(speechContent)
                        },
                        modifier = Modifier.testTag("speak_item_${item.id}")
                    ) {
                        Icon(
                            imageVector = Icons.Default.VolumeUp,
                            contentDescription = if (isAr) "استماع" else "Speak correction",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    FilledTonalButton(
                        onClick = onApply,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("apply_item_${item.id}")
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (isAr) "تطبيق" else "Apply",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f))
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = item.originalSnippet,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "  ←  ",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = item.suggestedReplacement,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }

            Text(
                text = desc,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
