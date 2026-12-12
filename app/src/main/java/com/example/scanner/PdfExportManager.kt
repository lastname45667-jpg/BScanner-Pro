package com.example.scanner

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.data.model.ScannedPage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.math.min
import kotlin.math.roundToInt

object PdfExportManager {

    data class PdfExportResult(
        val pdfFile: File,
        val thumbnailFile: File,
        val fileSizeBytes: Long
    )

    suspend fun exportPagesToPdf(
        context: Context,
        pages: List<ScannedPage>,
        title: String,
        highQuality: Boolean
    ): PdfExportResult? = withContext(Dispatchers.IO) {
        if (pages.isEmpty()) return@withContext null

        val pdfDir = File(context.filesDir, "pdfs").apply { mkdirs() }
        val safeName = title.replace(Regex("[^a-zA-Z0-9._-]"), "_").ifBlank { "BScanner_Doc" }
        val pdfFile = File(pdfDir, "${safeName}_${System.currentTimeMillis()}.pdf")

        val pdfDocument = PdfDocument()
        val targetLongEdge = if (highQuality) 1754 else 1240
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

        try {
            pages.forEachIndexed { index, page ->
                val bmp = DocumentProcessor.decodeSampledBitmapFromFile(
                    page.enhancedPath,
                    maxDim = if (highQuality) 2200 else 1500
                ) ?: return@forEachIndexed

                val isLandscape = bmp.width > bmp.height
                val pageW = if (isLandscape) targetLongEdge else (targetLongEdge * 0.707f).roundToInt()
                val pageH = if (isLandscape) (targetLongEdge * 0.707f).roundToInt() else targetLongEdge

                val pageInfo = PdfDocument.PageInfo.Builder(pageW, pageH, index + 1).create()
                val pdfPage = pdfDocument.startPage(pageInfo)
                val canvas = pdfPage.canvas
                canvas.drawColor(Color.WHITE)

                val margin = 24
                val availW = pageW - margin * 2
                val availH = pageH - margin * 2
                val scale = min(availW.toFloat() / bmp.width, availH.toFloat() / bmp.height)
                val drawW = (bmp.width * scale).roundToInt()
                val drawH = (bmp.height * scale).roundToInt()
                val left = (pageW - drawW) / 2
                val top = (pageH - drawH) / 2

                canvas.drawBitmap(
                    bmp,
                    null,
                    Rect(left, top, left + drawW, top + drawH),
                    paint
                )
                pdfDocument.finishPage(pdfPage)
                bmp.recycle()
            }

            FileOutputStream(pdfFile).use { out ->
                pdfDocument.writeTo(out)
            }
        } finally {
            pdfDocument.close()
        }

        val thumbDir = File(context.filesDir, "thumbs").apply { mkdirs() }
        val thumbFile = File(thumbDir, "${safeName}_${System.currentTimeMillis()}_thumb.jpg")
        val firstThumbSrc = File(pages.first().previewThumbPath)
        if (firstThumbSrc.exists()) {
            firstThumbSrc.copyTo(thumbFile, overwrite = true)
        }

        PdfExportResult(
            pdfFile = pdfFile,
            thumbnailFile = thumbFile,
            fileSizeBytes = pdfFile.length()
        )
    }

    suspend fun savePdfToDownloads(context: Context, pdfFile: File, displayTitle: String): Boolean =
        withContext(Dispatchers.IO) {
            if (!pdfFile.exists()) return@withContext false
            val fileName = if (displayTitle.endsWith(".pdf", ignoreCase = true)) {
                displayTitle
            } else {
                "$displayTitle.pdf"
            }

            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                        put(MediaStore.MediaColumns.MIME_TYPE, "application/pdf")
                        put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/BScanner")
                    }
                    val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: return@withContext false
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        FileInputStream(pdfFile).use { input ->
                            input.copyTo(out)
                        }
                    }
                    true
                } else {
                    val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                    downloadsDir.mkdirs()
                    val dest = File(downloadsDir, fileName)
                    pdfFile.copyTo(dest, overwrite = true)
                    true
                }
            }.getOrDefault(false)
        }

    fun sharePdf(context: Context, pdfFile: File, title: String) {
        if (!pdfFile.exists()) return
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            pdfFile
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "application/pdf"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, title)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share $title"))
    }

    suspend fun renderPdfPages(pdfPath: String): List<Bitmap> = withContext(Dispatchers.IO) {
        val file = File(pdfPath)
        if (!file.exists()) return@withContext emptyList()
        val result = mutableListOf<Bitmap>()
        var pfd: ParcelFileDescriptor? = null
        var renderer: PdfRenderer? = null
        try {
            pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            renderer = PdfRenderer(pfd)
            for (i in 0 until renderer.pageCount) {
                val page = renderer.openPage(i)
                val maxWidth = 1240
                val scale = maxWidth.toFloat() / page.width.coerceAtLeast(1)
                val w = (page.width * scale).roundToInt().coerceAtLeast(1)
                val h = (page.height * scale).roundToInt().coerceAtLeast(1)
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                Canvas(bmp).drawColor(Color.WHITE)
                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                page.close()
                result.add(bmp)
            }
        } catch (_: Throwable) {
            // Return rendered pages so far
        } finally {
            renderer?.close()
            pfd?.close()
        }
        result
    }
}
