package com.example.nahwifix.util

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ExportHelper {

    private fun exportsDir(context: Context): File {
        val dir = File(context.cacheDir, "exports")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun contentUri(context: Context, file: File): Uri {
        return FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
    }

    fun sharePlainText(context: Context, text: String, isArabic: Boolean) {
        if (text.isBlank()) return
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, if (isArabic) "نص مدقّق من NahwiFix" else "Corrected text from NahwiFix")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        val chooser = Intent.createChooser(
            sendIntent,
            if (isArabic) "مشاركة النص المصحح" else "Share corrected text"
        )
        chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
    }

    suspend fun exportAndShareTxt(context: Context, text: String, isArabic: Boolean): Result<File> =
        withContext(Dispatchers.IO) {
            try {
                if (text.isBlank()) {
                    return@withContext Result.failure(IllegalArgumentException("Text is empty"))
                }
                val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
                val file = File(exportsDir(context), "NahwiFix_$stamp.txt")
                file.writeText(text, Charsets.UTF_8)
                val uri = contentUri(context, file)
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, "NahwiFix_$stamp.txt")
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = Intent.createChooser(
                    shareIntent,
                    if (isArabic) "حفظ أو مشاركة ملف TXT" else "Save or share TXT file"
                ).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
                Result.success(file)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun exportAndSharePdf(
        context: Context,
        correctedText: String,
        originalText: String,
        issueCount: Int,
        isArabic: Boolean
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            val content = correctedText.ifBlank { originalText }.trim()
            if (content.isEmpty()) {
                return@withContext Result.failure(IllegalArgumentException("Text is empty"))
            }

            val pageWidth = 595 // A4 @ 72dpi
            val pageHeight = 842
            val margin = 48
            val contentWidth = pageWidth - margin * 2

            val pdf = PdfDocument()

            val headerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(15, 76, 92)
                textSize = 20f
                isFakeBoldText = true
            }
            val metaPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(90, 102, 110)
                textSize = 11f
            }
            val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(24, 30, 34)
                textSize = 14f
            }
            val dividerPaint = Paint().apply {
                color = Color.rgb(208, 218, 224)
                strokeWidth = 1f
            }

            val direction = if (containsArabic(content)) {
                TextDirectionHeuristics.RTL
            } else {
                TextDirectionHeuristics.FIRSTSTRONG_LTR
            }
            val alignment = if (containsArabic(content)) {
                Layout.Alignment.ALIGN_OPPOSITE
            } else {
                Layout.Alignment.ALIGN_NORMAL
            }

            val bodyLayout = StaticLayout.Builder
                .obtain(content, 0, content.length, bodyPaint, contentWidth)
                .setAlignment(alignment)
                .setTextDirection(direction)
                .setLineSpacing(6f, 1.35f)
                .setIncludePad(true)
                .build()

            val dateStr = SimpleDateFormat("yyyy/MM/dd  HH:mm", Locale.getDefault()).format(Date())
            val title = if (isArabic) "تقرير التدقيق اللغوي — NahwiFix" else "NahwiFix Grammar Report"
            val meta = if (isArabic) {
                "التاريخ: $dateStr   |   عدد التصحيحات: $issueCount"
            } else {
                "Date: $dateStr   |   Corrections: $issueCount"
            }

            var lineStart = 0
            var pageNumber = 1
            while (lineStart < bodyLayout.lineCount) {
                val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
                val page = pdf.startPage(pageInfo)
                val canvas = page.canvas

                var y = margin.toFloat()
                if (pageNumber == 1) {
                    val titleLayout = StaticLayout.Builder
                        .obtain(title, 0, title.length, headerPaint, contentWidth)
                        .setAlignment(if (isArabic) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL)
                        .setTextDirection(if (isArabic) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR)
                        .build()
                    canvas.save()
                    canvas.translate(margin.toFloat(), y)
                    titleLayout.draw(canvas)
                    canvas.restore()
                    y += titleLayout.height + 6f

                    val metaLayout = StaticLayout.Builder
                        .obtain(meta, 0, meta.length, metaPaint, contentWidth)
                        .setAlignment(if (isArabic) Layout.Alignment.ALIGN_OPPOSITE else Layout.Alignment.ALIGN_NORMAL)
                        .setTextDirection(if (isArabic) TextDirectionHeuristics.RTL else TextDirectionHeuristics.LTR)
                        .build()
                    canvas.save()
                    canvas.translate(margin.toFloat(), y)
                    metaLayout.draw(canvas)
                    canvas.restore()
                    y += metaLayout.height + 12f

                    canvas.drawLine(margin.toFloat(), y, (pageWidth - margin).toFloat(), y, dividerPaint)
                    y += 18f
                }

                val availableHeight = pageHeight - margin - 24 - y
                var lineEnd = lineStart
                val startTop = bodyLayout.getLineTop(lineStart)
                while (lineEnd < bodyLayout.lineCount &&
                    bodyLayout.getLineBottom(lineEnd) - startTop <= availableHeight
                ) {
                    lineEnd++
                }
                if (lineEnd == lineStart) lineEnd = (lineStart + 1).coerceAtMost(bodyLayout.lineCount)

                canvas.save()
                canvas.translate(margin.toFloat(), y - startTop)
                canvas.clipRect(0f, startTop.toFloat(), contentWidth.toFloat(), bodyLayout.getLineBottom(lineEnd - 1).toFloat())
                bodyLayout.draw(canvas)
                canvas.restore()

                val footerText = "$pageNumber"
                val footerWidth = metaPaint.measureText(footerText)
                canvas.drawText(footerText, (pageWidth - footerWidth) / 2f, (pageHeight - 24).toFloat(), metaPaint)

                pdf.finishPage(page)
                lineStart = lineEnd
                pageNumber++
            }

            val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
            val outFile = File(exportsDir(context), "NahwiFix_$stamp.pdf")
            FileOutputStream(outFile).use { pdf.writeTo(it) }
            pdf.close()

            val uri = contentUri(context, outFile)
            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "NahwiFix_$stamp.pdf")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(
                shareIntent,
                if (isArabic) "تصدير ومشاركة PDF" else "Export & share PDF"
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(chooser)

            Result.success(outFile)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun containsArabic(text: String): Boolean {
        return text.any { it in '\u0600'..'\u06FF' }
    }
}
