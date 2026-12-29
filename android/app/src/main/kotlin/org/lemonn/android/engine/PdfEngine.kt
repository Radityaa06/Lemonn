// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object PdfEngine {
    /**
     * Renders PDF pages to PNG or JPG. If single-page, writes the image directly;
     * if multi-page, bundles all rendered pages cleanly into a ZIP archive.
     */
    fun renderPages(
        context: Context,
        inputUri: Uri,
        stem: String,
        asJpg: Boolean,
        outputStream: OutputStream,
    ): Pair<Boolean, Int> {
        val ext = if (asJpg) "jpg" else "png"
        val format = if (asJpg) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG
        val quality = if (asJpg) 88 else 100

        val pfd = context.contentResolver.openFileDescriptor(inputUri, "r")
            ?: throw IllegalStateException("Could not open PDF.")
        pfd.use {
            PdfRenderer(it).use { renderer ->
                val count = renderer.pageCount
                if (count <= 0) throw IllegalStateException("PDF has 0 pages.")

                fun renderPage(index: Int): Bitmap {
                    val page = renderer.openPage(index)
                    return try {
                        val scale = 2.0f
                        val w = (page.width * scale).toInt().coerceIn(1, 2400)
                        val h = (page.height * scale).toInt().coerceIn(1, 3400)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        Canvas(bmp).drawColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bmp
                    } finally {
                        page.close()
                    }
                }

                if (count == 1) {
                    val bmp = renderPage(0)
                    try {
                        bmp.compress(format, quality, outputStream)
                        outputStream.flush()
                    } finally {
                        bmp.recycle()
                    }
                    return false to 1 // single image
                }

                ZipOutputStream(outputStream).use { zos ->
                    for (i in 0 until count) {
                        val bmp = renderPage(i)
                        try {
                            zos.putNextEntry(ZipEntry("${stem}_page_${i + 1}.$ext"))
                            bmp.compress(format, quality, zos)
                            zos.closeEntry()
                        } finally {
                            bmp.recycle()
                        }
                    }
                    zos.finish()
                }
                return true to count // zip of images
            }
        }
    }

    /** Re-renders every page of a PDF in crisp grayscale. */
    fun toGrayscalePdf(
        context: Context,
        inputUri: Uri,
        outputStream: OutputStream,
    ) {
        val pfd = context.contentResolver.openFileDescriptor(inputUri, "r")
            ?: throw IllegalStateException("Could not open PDF.")
        val grayPaint = Paint().apply {
            colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
        }
        pfd.use {
            PdfRenderer(it).use { renderer ->
                val count = renderer.pageCount
                if (count <= 0) throw IllegalStateException("PDF has 0 pages.")
                val outPdf = PdfDocument()
                try {
                    for (i in 0 until count) {
                        val page = renderer.openPage(i)
                        val origW = page.width
                        val origH = page.height
                        val scale = 1.6f
                        val w = (origW * scale).toInt().coerceIn(1, 2000)
                        val h = (origH * scale).toInt().coerceIn(1, 2800)
                        val colorBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        val grayBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        try {
                            Canvas(colorBmp).drawColor(Color.WHITE)
                            page.render(colorBmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            page.close()
                            val gc = Canvas(grayBmp)
                            gc.drawColor(Color.WHITE)
                            gc.drawBitmap(colorBmp, 0f, 0f, grayPaint)
                            val info = PdfDocument.PageInfo.Builder(origW, origH, i + 1).create()
                            val outPage = outPdf.startPage(info)
                            val scaled = Bitmap.createScaledBitmap(grayBmp, origW, origH, true)
                            outPage.canvas.drawBitmap(scaled, 0f, 0f, null)
                            if (scaled !== grayBmp) scaled.recycle()
                            outPdf.finishPage(outPage)
                        } finally {
                            colorBmp.recycle()
                            grayBmp.recycle()
                        }
                    }
                    outPdf.writeTo(outputStream)
                    outputStream.flush()
                } finally {
                    outPdf.close()
                }
            }
        }
    }

    /** Renders plain UTF-8 text/markdown files into a clean multi-page PDF. */
    fun textToPdf(
        context: Context,
        inputUri: Uri,
        outputStream: OutputStream,
    ) {
        val text = context.contentResolver.openInputStream(inputUri)?.bufferedReader()?.use { it.readText() }
            ?: throw IllegalStateException("Could not read text document.")
        val pageW = 595 // A4 points
        val pageH = 842
        val margin = 48f
        val contentW = (pageW - margin * 2).toInt()
        val contentH = (pageH - margin * 2).toInt()
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1D1D1F")
            textSize = 11.5f
        }
        val layout = StaticLayout.Builder.obtain(text.ifEmpty { " " }, 0, text.length.coerceAtLeast(1), paint, contentW)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(2f, 1.25f)
            .build()

        val pdf = PdfDocument()
        try {
            var lineIdx = 0
            var pageNum = 1
            while (lineIdx < layout.lineCount) {
                val info = PdfDocument.PageInfo.Builder(pageW, pageH, pageNum++).create()
                val page = pdf.startPage(info)
                val canvas = page.canvas
                canvas.drawColor(Color.WHITE)
                val topOffset = layout.getLineTop(lineIdx)
                var endLine = lineIdx
                while (endLine < layout.lineCount && (layout.getLineBottom(endLine) - topOffset) <= contentH) {
                    endLine++
                }
                if (endLine == lineIdx) endLine++
                canvas.save()
                canvas.translate(margin, margin - topOffset)
                canvas.clipRect(0f, topOffset.toFloat(), contentW.toFloat(), layout.getLineBottom(endLine - 1).toFloat())
                layout.draw(canvas)
                canvas.restore()
                pdf.finishPage(page)
                lineIdx = endLine
            }
            pdf.writeTo(outputStream)
            outputStream.flush()
        } finally {
            pdf.close()
        }
    }

    /** Re-renders PDF pages as compact JPEGs inside a smaller PDF for portal/chat uploads. */
    fun compressPdf(
        context: Context,
        inputUri: Uri,
        outputStream: OutputStream,
    ) {
        val pfd = context.contentResolver.openFileDescriptor(inputUri, "r")
            ?: throw IllegalStateException("Could not open PDF.")
        pfd.use {
            PdfRenderer(it).use { renderer ->
                val count = renderer.pageCount
                if (count <= 0) throw IllegalStateException("PDF has 0 pages.")
                val outPdf = PdfDocument()
                try {
                    for (i in 0 until count) {
                        val page = renderer.openPage(i)
                        val origW = page.width
                        val origH = page.height
                        val scale = 1.25f
                        val w = (origW * scale).toInt().coerceIn(1, 1400)
                        val h = (origH * scale).toInt().coerceIn(1, 1900)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        var jpegBmp: Bitmap? = null
                        try {
                            Canvas(bmp).drawColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            page.close()
                            val baos = java.io.ByteArrayOutputStream()
                            bmp.compress(Bitmap.CompressFormat.JPEG, 58, baos)
                            val compressed = baos.toByteArray()
                            jpegBmp = android.graphics.BitmapFactory.decodeByteArray(compressed, 0, compressed.size) ?: bmp
                            val info = PdfDocument.PageInfo.Builder(origW, origH, i + 1).create()
                            val outPage = outPdf.startPage(info)
                            val dst = android.graphics.Rect(0, 0, origW, origH)
                            outPage.canvas.drawBitmap(jpegBmp, null, dst, null)
                            outPdf.finishPage(outPage)
                        } finally {
                            if (jpegBmp !== null && jpegBmp !== bmp) jpegBmp.recycle()
                            bmp.recycle()
                        }
                    }
                    outPdf.writeTo(outputStream)
                    outputStream.flush()
                } finally {
                    outPdf.close()
                }
            }
        }
    }

    /** Rotates every page of a PDF 90° clockwise into a new PDF. */
    fun rotate90Pdf(
        context: Context,
        inputUri: Uri,
        outputStream: OutputStream,
    ) {
        val pfd = context.contentResolver.openFileDescriptor(inputUri, "r")
            ?: throw IllegalStateException("Could not open PDF.")
        val matrix = android.graphics.Matrix().apply { postRotate(90f) }
        pfd.use {
            PdfRenderer(it).use { renderer ->
                val count = renderer.pageCount
                if (count <= 0) throw IllegalStateException("PDF has 0 pages.")
                val outPdf = PdfDocument()
                try {
                    for (i in 0 until count) {
                        val page = renderer.openPage(i)
                        val origW = page.width
                        val origH = page.height
                        val scale = 1.6f
                        val w = (origW * scale).toInt().coerceIn(1, 2000)
                        val h = (origH * scale).toInt().coerceIn(1, 2800)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        var rotated: Bitmap? = null
                        try {
                            Canvas(bmp).drawColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            page.close()
                            rotated = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, matrix, true)
                            val info = PdfDocument.PageInfo.Builder(origH, origW, i + 1).create()
                            val outPage = outPdf.startPage(info)
                            val dst = android.graphics.Rect(0, 0, origH, origW)
                            outPage.canvas.drawBitmap(rotated, null, dst, null)
                            outPdf.finishPage(outPage)
                        } finally {
                            if (rotated !== null && rotated !== bmp) rotated.recycle()
                            bmp.recycle()
                        }
                    }
                    outPdf.writeTo(outputStream)
                    outputStream.flush()
                } finally {
                    outPdf.close()
                }
            }
        }
    }
}
