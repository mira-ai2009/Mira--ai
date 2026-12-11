package com.example.export

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.example.data.model.ChatMessage
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ConversationExporter {

    fun buildExportFilename(title: String, extension: String): String {
        val safeTitle = title
            .lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "-")
            .trim('-')
            .take(32)
            .ifBlank { "mira-chat" }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date())
        return "$safeTitle-$stamp.$extension"
    }

    fun formatAsTxt(title: String, messages: List<ChatMessage>): String {
        val exportedAt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
        return buildString {
            appendLine("==========================================")
            appendLine("MIRA AI — Conversation Transcript")
            appendLine("Title: $title")
            appendLine("Exported: $exportedAt")
            appendLine("Messages: ${messages.size}")
            appendLine("==========================================")
            appendLine()
            messages.forEach { msg ->
                val speaker = if (msg.role == "model") "MIRA AI" else "You"
                val timeStr = msg.createdAt?.toDate()?.let {
                    SimpleDateFormat("MMM d, hh:mm a", Locale.US).format(it)
                } ?: ""
                appendLine("[$speaker${if (timeStr.isNotBlank()) " • $timeStr" else ""}]")
                if (msg.attachmentType != "none" && !msg.attachmentName.isNullOrBlank()) {
                    appendLine("Attachment (${msg.attachmentType}): ${msg.attachmentName}")
                }
                if (msg.toolsUsed.isNotEmpty()) {
                    appendLine("Tools used: ${msg.toolsUsed.joinToString(", ")}")
                }
                appendLine(msg.content)
                appendLine()
                appendLine("------------------------------------------")
                appendLine()
            }
        }
    }

    fun writeAsPdf(outputStream: OutputStream, title: String, messages: List<ChatMessage>) {
        val pageWidth = 595
        val pageHeight = 842
        val margin = 42f
        val contentWidth = (pageWidth - margin * 2).toInt()

        val pdf = PdfDocument()
        var pageNumber = 1
        var page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
        var canvas = page.canvas
        var y = margin

        val headerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0284C7")
            textSize = 18f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val subHeaderPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#475569")
            textSize = 10f
        }
        val speakerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#0F172A")
            textSize = 11.5f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val bodyPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1E293B")
            textSize = 10.5f
        }
        val dividerPaint = Paint().apply {
            color = Color.parseColor("#CBD5E1")
            strokeWidth = 1f
        }

        fun nextPageIfNeeded(neededHeight: Float) {
            if (y + neededHeight > pageHeight - margin) {
                pdf.finishPage(page)
                pageNumber++
                page = pdf.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create())
                canvas = page.canvas
                y = margin
            }
        }

        try {
            canvas.drawText("MIRA AI — $title".take(55), margin, y + 16f, headerPaint)
            y += 24f
            val dateStr = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
            canvas.drawText("Exported $dateStr • ${messages.size} messages", margin, y + 10f, subHeaderPaint)
            y += 22f
            canvas.drawLine(margin, y, pageWidth - margin, y, dividerPaint)
            y += 16f

            for (msg in messages) {
                val speaker = if (msg.role == "model") "MIRA AI" else "You"
                val meta = buildString {
                    if (msg.attachmentType != "none" && !msg.attachmentName.isNullOrBlank()) {
                        append("[${msg.attachmentType}: ${msg.attachmentName}] ")
                    }
                    if (msg.toolsUsed.isNotEmpty()) {
                        append("[Tools: ${msg.toolsUsed.joinToString(", ")}]")
                    }
                }.trim()

                nextPageIfNeeded(40f)
                canvas.drawText(speaker, margin, y + 12f, speakerPaint)
                y += 18f

                if (meta.isNotEmpty()) {
                    val metaLayout = StaticLayout.Builder
                        .obtain(meta, 0, meta.length, subHeaderPaint, contentWidth)
                        .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                        .build()
                    nextPageIfNeeded(metaLayout.height.toFloat() + 6f)
                    canvas.save()
                    canvas.translate(margin, y)
                    metaLayout.draw(canvas)
                    canvas.restore()
                    y += metaLayout.height + 4f
                }

                val safeContent = msg.content.ifBlank { " " }
                val bodyLayout = StaticLayout.Builder
                    .obtain(safeContent, 0, safeContent.length, bodyPaint, contentWidth)
                    .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                    .setLineSpacing(2f, 1.15f)
                    .build()

                if (bodyLayout.height <= (pageHeight - margin * 2)) {
                    nextPageIfNeeded(bodyLayout.height.toFloat() + 14f)
                    canvas.save()
                    canvas.translate(margin, y)
                    bodyLayout.draw(canvas)
                    canvas.restore()
                    y += bodyLayout.height + 12f
                } else {
                    for (lineIdx in 0 until bodyLayout.lineCount) {
                        val lineStart = bodyLayout.getLineStart(lineIdx)
                        val lineEnd = bodyLayout.getLineEnd(lineIdx)
                        val lineText = safeContent.substring(lineStart, lineEnd).trimEnd('\n')
                        nextPageIfNeeded(16f)
                        canvas.drawText(lineText, margin, y + 11f, bodyPaint)
                        y += 14f
                    }
                    y += 10f
                }

                nextPageIfNeeded(12f)
                canvas.drawLine(margin, y, pageWidth - margin, y, dividerPaint)
                y += 14f
            }

            pdf.finishPage(page)
            pdf.writeTo(outputStream)
        } finally {
            runCatching { pdf.close() }
        }
    }
}
