package com.example.domain

import android.content.ContentValues
import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import com.example.model.ExerciseCompletionRecord
import com.example.model.HistoryRecord
import com.example.model.RsiScreeningResult
import com.example.model.UserProfile
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Generates real multi-section Posture & RSI Analytics PDF reports using Android's PdfDocument API.
 */
object PdfReportExporter {

    fun exportReport(
        context: Context,
        user: UserProfile,
        sessions: List<HistoryRecord>,
        exercises: List<ExerciseCompletionRecord>,
        latestScreening: RsiScreeningResult?
    ): Result<String> = runCatching {
        val pdf = PdfDocument()
        val pageInfo = PdfDocument.PageInfo.Builder(595, 842, 1).create()
        val page = pdf.startPage(pageInfo)
        val canvas = page.canvas

        val headerPaint = Paint().apply {
            color = Color.parseColor("#312E81")
            textSize = 22f
            isFakeBoldText = true
            isAntiAlias = true
        }
        val subHeaderPaint = Paint().apply {
            color = Color.parseColor("#8B5CF6")
            textSize = 14f
            isFakeBoldText = true
            isAntiAlias = true
        }
        val bodyPaint = Paint().apply {
            color = Color.parseColor("#1E1B4B")
            textSize = 11f
            isAntiAlias = true
        }
        val mutedPaint = Paint().apply {
            color = Color.parseColor("#64748B")
            textSize = 10f
            isAntiAlias = true
        }
        val dividerPaint = Paint().apply {
            color = Color.parseColor("#EDE9FE")
            strokeWidth = 2f
        }

        var y = 52f
        canvas.drawText("PostureGuard AI — Posture & RSI Health Report", 40f, y, headerPaint)
        y += 22f
        val nowStr = SimpleDateFormat("MMMM dd, yyyy 'at' hh:mm a", Locale.US).format(Date())
        canvas.drawText("Generated on $nowStr", 40f, y, mutedPaint)
        y += 16f
        canvas.drawText("User: ${user.fullName.ifBlank { "Member" }} (${user.email.ifBlank { "Local Profile" }})", 40f, y, bodyPaint)
        y += 14f
        canvas.drawLine(40f, y, 555f, y, dividerPaint)

        // Summary KPIs
        y += 28f
        canvas.drawText("1. Executive Ergonomic Summary", 40f, y, subHeaderPaint)
        y += 20f
        val avgCompliance = if (sessions.isNotEmpty()) sessions.map { it.complianceScore }.average().toInt() else 0
        val avgRsi = if (sessions.isNotEmpty()) sessions.map { it.avgRsiScore.toDouble() }.average().toInt() else 0
        canvas.drawText("• Total Recorded Sessions: ${sessions.size}", 48f, y, bodyPaint); y += 16f
        canvas.drawText("• Average Posture Score: ${if (sessions.isNotEmpty()) "$avgCompliance / 100" else "No sessions logged yet"}", 48f, y, bodyPaint); y += 16f
        canvas.drawText("• Average Live RSI Strain: ${if (sessions.isNotEmpty()) "$avgRsi / 100" else "No sessions logged yet"}", 48f, y, bodyPaint); y += 16f
        canvas.drawText("• Completed Recovery Exercises: ${exercises.size}", 48f, y, bodyPaint); y += 22f

        // RSI Screening Section
        canvas.drawText("2. Latest RSI Screening Assessment", 40f, y, subHeaderPaint)
        y += 18f
        if (latestScreening != null) {
            canvas.drawText("• Risk Category: ${latestScreening.category} (Score: ${latestScreening.score}/100)", 48f, y, bodyPaint); y += 16f
            latestScreening.contributingFactors.take(3).forEach { factor ->
                canvas.drawText("  - ${factor.take(86)}", 48f, y, mutedPaint)
                y += 14f
            }
        } else {
            canvas.drawText("• No RSI screening questionnaire completed yet.", 48f, y, mutedPaint); y += 16f
        }

        // Recent Sessions
        y += 16f
        canvas.drawText("3. Recent Monitoring Sessions", 40f, y, subHeaderPaint)
        y += 18f
        if (sessions.isEmpty()) {
            canvas.drawText("• No monitoring sessions recorded yet.", 48f, y, mutedPaint); y += 16f
        } else {
            sessions.take(8).forEach { s ->
                val line = "${s.timestamp} | ${s.state} | Score ${s.complianceScore}% | RSI ${s.avgRsiScore.toInt()} | ${s.durationFormatted}"
                canvas.drawText("• ${line.take(88)}", 48f, y, bodyPaint)
                y += 16f
            }
        }

        // Completed Exercises
        y += 16f
        canvas.drawText("4. Recent Exercise Completions", 40f, y, subHeaderPaint)
        y += 18f
        if (exercises.isEmpty()) {
            canvas.drawText("• No guided exercises completed yet.", 48f, y, mutedPaint); y += 16f
        } else {
            exercises.take(6).forEach { ex ->
                canvas.drawText("• ${ex.exerciseTitle} (${ex.durationSeconds}s) — ${ex.completedAtLabel}", 48f, y, bodyPaint)
                y += 16f
            }
        }

        y = 795f
        canvas.drawLine(40f, y - 12f, 555f, y - 12f, dividerPaint)
        canvas.drawText("Disclaimer: PostureGuard AI is an ergonomic wellness screening tool and not a medical diagnosis.", 40f, y, mutedPaint)

        pdf.finishPage(page)

        val fileName = "PostureGuard_Report_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.pdf"
        val savedLocation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                put(MediaStore.Downloads.MIME_TYPE, "application/pdf")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
            }
            val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            if (uri != null) {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    pdf.writeTo(out)
                }
                "Downloads/$fileName"
            } else {
                writeToAppExternal(context, pdf, fileName)
            }
        } else {
            writeToAppExternal(context, pdf, fileName)
        }

        pdf.close()
        savedLocation
    }

    private fun writeToAppExternal(context: Context, pdf: PdfDocument, fileName: String): String {
        val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir
        val outFile = File(dir, fileName)
        FileOutputStream(outFile).use { pdf.writeTo(it) }
        return outFile.absolutePath
    }
}
