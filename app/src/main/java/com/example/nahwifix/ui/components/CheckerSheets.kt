package com.example.nahwifix.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.nahwifix.data.HistoryEntity
import com.example.nahwifix.data.firebase.CloudHistoryItem
import com.example.nahwifix.model.ConfidenceLevel
import com.example.nahwifix.model.CorrectionItem
import com.example.nahwifix.model.StrictnessMode
import com.example.nahwifix.ui.CloudHistoryUiState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CheckerToolsSheet(
    isAr: Boolean,
    strictnessMode: StrictnessMode,
    isFullTashkeelEnabled: Boolean,
    isDiacritizing: Boolean,
    isOcrProcessing: Boolean,
    isExporting: Boolean,
    isReaderModeActive: Boolean,
    readerFontSize: Int,
    thinkBeforeReply: Boolean,
    hasText: Boolean,
    onDismiss: () -> Unit,
    onSelectStrictness: (StrictnessMode) -> Unit,
    onToggleFullTashkeel: (Boolean) -> Unit,
    onApplyFullTashkeelNow: () -> Unit,
    onStripTashkeelNow: () -> Unit,
    onLaunchOcrPicker: () -> Unit,
    onExportPdf: () -> Unit,
    onExportTxt: () -> Unit,
    onShareText: () -> Unit,
    onToggleReaderMode: () -> Unit,
    onIncreaseFontSize: () -> Unit,
    onDecreaseFontSize: () -> Unit,
    onToggleDeepReasoning: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = if (isAr) "أدوات وإعدادات التدقيق" else "Tools & Checker Settings",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )

            // 1. Strictness Mode
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (isAr) "مستوى دقة التدقيق والشدّة" else "Grammar & Shadda Strictness",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    StrictnessMode.entries.forEach { mode ->
                        FilterChip(
                            selected = strictnessMode == mode,
                            onClick = { onSelectStrictness(mode) },
                            label = { Text(if (isAr) mode.titleAr else mode.titleEn) },
                            leadingIcon = if (strictnessMode == mode) {
                                { Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null,
                            modifier = Modifier.testTag("strictness_${mode.name.lowercase()}")
                        )
                    }
                }
                Text(
                    text = if (isAr) strictnessMode.descAr else strictnessMode.descEn,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            HorizontalDivider()

            // 2. Full Tashkeel & Harakat
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isAr) "التشكيل الكامل التلقائي (الحركات)" else "Auto Full Tashkeel & Harakat",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = if (isAr) "إضافة الفتحة والضمة والكسرة والشدّة أثناء التدقيق" else "Add full Arabic diacritics automatically during checks",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = isFullTashkeelEnabled,
                        onCheckedChange = onToggleFullTashkeel,
                        modifier = Modifier.testTag("toggle_full_tashkeel_switch")
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = onApplyFullTashkeelNow,
                        enabled = hasText && !isDiacritizing,
                        modifier = Modifier.weight(1f).testTag("apply_full_tashkeel_btn")
                    ) {
                        if (isDiacritizing) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isAr) "تشكيل الآن" else "Diacritize")
                    }
                    OutlinedButton(
                        onClick = onStripTashkeelNow,
                        enabled = hasText,
                        modifier = Modifier.weight(1f).testTag("strip_tashkeel_btn")
                    ) {
                        Icon(Icons.Default.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (isAr) "إزالة الحركات" else "Strip")
                    }
                }
            }

            HorizontalDivider()

            // 3. Extract from Photo (OCR)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (isAr) "استخراج النص من صورة (OCR)" else "Extract Arabic Text from Photo",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                FilledTonalButton(
                    onClick = {
                        onDismiss()
                        onLaunchOcrPicker()
                    },
                    enabled = !isOcrProcessing,
                    modifier = Modifier.fillMaxWidth().height(48.dp).testTag("sheet_ocr_btn")
                ) {
                    if (isOcrProcessing) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Default.DocumentScanner, contentDescription = null, modifier = Modifier.size(18.dp))
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isAr) "اختيار صورة لاستخراج النص العربي" else "Pick Photo for Arabic OCR")
                }
            }

            HorizontalDivider()

            // 4. Export & Share
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (isAr) "تصدير ومشاركة النص المصحح" else "Export & Share Corrected Text",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onExportPdf,
                        enabled = hasText && !isExporting,
                        modifier = Modifier.weight(1f).testTag("export_pdf_btn")
                    ) {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("PDF", maxLines = 1)
                    }
                    FilledTonalButton(
                        onClick = onExportTxt,
                        enabled = hasText && !isExporting,
                        modifier = Modifier.weight(1f).testTag("export_txt_btn")
                    ) {
                        Icon(Icons.Default.Description, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("TXT", maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onShareText,
                        enabled = hasText,
                        modifier = Modifier.weight(1f).testTag("share_text_btn")
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (isAr) "مشاركة" else "Share", maxLines = 1)
                    }
                }
            }

            HorizontalDivider()

            // 5. Deep Reasoning & Reader Mode
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isAr) "التحليل النحوي العميق" else "Deep Grammar Reasoning",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = if (isAr) "تحليل أعمق للسياق عند توفر الاتصال" else "Deeper contextual checks when online",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = thinkBeforeReply,
                    onCheckedChange = { onToggleDeepReasoning() },
                    modifier = Modifier.testTag("toggle_deep_reasoning_switch")
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Default.RecordVoiceOver, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isAr) "وضع القارئ الصوتي الميسّر" else "Accessible Reader Mode",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Switch(
                    checked = isReaderModeActive,
                    onCheckedChange = { onToggleReaderMode() },
                    modifier = Modifier.testTag("sheet_reader_mode_switch")
                )
            }

            if (isReaderModeActive) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (isAr) "حجم الخط: ${readerFontSize}sp" else "Font size: ${readerFontSize}sp",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onDecreaseFontSize) {
                            Icon(Icons.Default.Remove, contentDescription = if (isAr) "تصغير الخط" else "Decrease font size")
                        }
                        IconButton(onClick = onIncreaseFontSize) {
                            Icon(Icons.Default.Add, contentDescription = if (isAr) "تكبير الخط" else "Increase font size")
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AiWriteSheet(
    isAr: Boolean,
    prompt: String,
    selectedTone: String,
    generatedText: String?,
    isGenerating: Boolean,
    onDismiss: () -> Unit,
    onPromptChange: (String) -> Unit,
    onToneSelect: (String) -> Unit,
    onGenerate: () -> Unit,
    onApply: () -> Unit,
    onAppend: () -> Unit,
    onClearGenerated: () -> Unit
) {
    val tones = listOf(
        "formal" to if (isAr) "رسمي" else "Formal",
        "academic" to if (isAr) "أكاديمي" else "Academic",
        "concise" to if (isAr) "موجز" else "Concise",
        "creative" to if (isAr) "إبداعي" else "Creative",
        "persuasive" to if (isAr) "إقناعي" else "Persuasive"
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isAr) "مساعد الكتابة بالذكاء الاصطناعي" else "AI Arabic Writer",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            }

            OutlinedTextField(
                value = prompt,
                onValueChange = onPromptChange,
                label = { Text(if (isAr) "ما الذي تريد كتابته أو إعادة صياغته؟" else "What would you like to write or refine?") },
                minLines = 3,
                maxLines = 5,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth().testTag("ai_prompt_input")
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                tones.forEach { (key, label) ->
                    FilterChip(
                        selected = selectedTone == key,
                        onClick = { onToneSelect(key) },
                        label = { Text(label) }
                    )
                }
            }

            Button(
                onClick = onGenerate,
                enabled = !isGenerating,
                modifier = Modifier.fillMaxWidth().height(48.dp).testTag("ai_generate_btn")
            ) {
                if (isGenerating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                } else {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(if (isAr) "توليد النص العربي" else "Generate Arabic Text")
            }

            if (!generatedText.isNullOrBlank()) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f))
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = generatedText,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                textDirection = TextDirection.Rtl,
                                textAlign = TextAlign.Right
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            Button(
                                onClick = {
                                    onApply()
                                    onDismiss()
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(if (isAr) "استبدال" else "Replace")
                            }
                            FilledTonalButton(
                                onClick = {
                                    onAppend()
                                    onDismiss()
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(if (isAr) "إضافة" else "Append")
                            }
                            TextButton(onClick = onClearGenerated) {
                                Text(if (isAr) "مسح" else "Clear")
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CheckerHistorySheet(
    isAr: Boolean,
    isSignedIn: Boolean,
    cloudHistoryState: CloudHistoryUiState,
    localHistory: List<HistoryEntity>,
    onDismiss: () -> Unit,
    onOpenAccountTab: () -> Unit,
    onSelectLocal: (HistoryEntity) -> Unit,
    onDeleteLocal: (HistoryEntity) -> Unit,
    onSelectCloud: (CloudHistoryItem) -> Unit,
    onDeleteCloud: (CloudHistoryItem) -> Unit,
    onClearAll: () -> Unit
) {
    val cloudItems = (cloudHistoryState as? CloudHistoryUiState.Success)?.items.orEmpty()
    val showCloudList = isSignedIn && cloudItems.isNotEmpty()
    val dateFormat = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.getDefault())

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .padding(horizontal = 20.dp, vertical = 8.dp)
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isAr) "سجل التدقيق" else "Analysis History",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (localHistory.isNotEmpty() || cloudItems.isNotEmpty()) {
                    TextButton(onClick = onClearAll, modifier = Modifier.testTag("sheet_clear_history_btn")) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (isAr) "مسح الكل" else "Clear All")
                    }
                }
            }

            // Sync status banner
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = if (isSignedIn) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = if (isSignedIn) Icons.Default.CloudDone else Icons.Default.CloudOff,
                            contentDescription = null,
                            tint = if (isSignedIn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = if (isSignedIn) {
                                if (isAr) "متزامن مع سحابة Google (${cloudItems.size})" else "Synced to Google Cloud (${cloudItems.size})"
                            } else {
                                if (isAr) "محفوظ محلياً فقط" else "Stored locally on device"
                            },
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                    if (!isSignedIn) {
                        TextButton(onClick = {
                            onDismiss()
                            onOpenAccountTab()
                        }) {
                            Text(if (isAr) "دخول" else "Sign In")
                        }
                    }
                }
            }

            if (showCloudList) {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(cloudItems, key = { it.id }) { item ->
                        HistoryRowCard(
                            originalText = item.originalText,
                            correctedText = item.correctedText,
                            issueCount = item.issueCount.toInt(),
                            dateLabel = item.createdAt?.toDate()?.let { dateFormat.format(it) } ?: "",
                            isAr = isAr,
                            onRestore = {
                                onSelectCloud(item)
                                onDismiss()
                            },
                            onDelete = { onDeleteCloud(item) }
                        )
                    }
                }
            } else if (localHistory.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 32.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isAr) "لا توجد سجلات سابقة بعد" else "No saved checks yet",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            } else {
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(localHistory, key = { it.id }) { item ->
                        HistoryRowCard(
                            originalText = item.originalText,
                            correctedText = item.correctedText,
                            issueCount = item.issueCount,
                            dateLabel = dateFormat.format(Date(item.timestamp)),
                            isAr = isAr,
                            onRestore = {
                                onSelectLocal(item)
                                onDismiss()
                            },
                            onDelete = { onDeleteLocal(item) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryRowCard(
    originalText: String,
    correctedText: String,
    issueCount: Int,
    dateLabel: String,
    isAr: Boolean,
    onRestore: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onRestore() },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.14f))
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = if (issueCount > 0) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Text(
                            text = if (issueCount > 0) "$issueCount ${if (isAr) "تصحيحات" else "fixes"}" else if (isAr) "سليم" else "Clean",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    if (dateLabel.isNotBlank()) {
                        Text(
                            text = dateLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onRestore) {
                        Icon(Icons.Default.Replay, contentDescription = if (isAr) "استعادة" else "Restore", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    }
                    IconButton(onClick = onDelete) {
                        Icon(Icons.Default.Delete, contentDescription = if (isAr) "حذف" else "Delete", tint = MaterialTheme.colorScheme.outline, modifier = Modifier.size(18.dp))
                    }
                }
            }
            Text(
                text = originalText,
                style = MaterialTheme.typography.bodyMedium.copy(
                    textDirection = TextDirection.Rtl,
                    textAlign = TextAlign.Right
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.fillMaxWidth()
            )
            if (correctedText.isNotBlank() && correctedText != originalText) {
                Text(
                    text = correctedText,
                    style = MaterialTheme.typography.bodySmall.copy(
                        textDirection = TextDirection.Rtl,
                        textAlign = TextAlign.Right
                    ),
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CorrectionInspectorSheet(
    item: CorrectionItem,
    isAr: Boolean,
    onDismiss: () -> Unit,
    onApply: () -> Unit,
    onSpeak: (String) -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isAr) item.category.titleAr else item.category.titleEn,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (item.confidence == ConfidenceLevel.HIGH) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.secondaryContainer
                    }
                ) {
                    Text(
                        text = if (item.confidence == ConfidenceLevel.HIGH) {
                            if (isAr) "ثقة عالية" else "High confidence"
                        } else {
                            if (isAr) "اقتراح سياقي" else "Contextual"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = item.originalSnippet,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.error
                )
                Text(text = "←", color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    text = item.suggestedReplacement,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Text(
                text = if (isAr) item.issueDescriptionAr else item.issueDescriptionEn,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )

            Text(
                text = if (isAr) item.explanationAr else item.explanationEn,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 22.sp
            )

            if (item.ruleReference.isNotBlank()) {
                Text(
                    text = "${if (isAr) "القاعدة: " else "Rule: "}${item.ruleReference}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = {
                        onApply()
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f).height(48.dp)
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isAr) "تطبيق التصحيح" else "Apply Fix")
                }
                OutlinedButton(
                    onClick = {
                        val speech = "${if (isAr) "الصواب هو" else "Correction is"}: ${item.suggestedReplacement}"
                        onSpeak(speech)
                    },
                    modifier = Modifier.height(48.dp)
                ) {
                    Icon(Icons.Default.VolumeUp, contentDescription = if (isAr) "استماع" else "Listen")
                }
            }
        }
    }
}
