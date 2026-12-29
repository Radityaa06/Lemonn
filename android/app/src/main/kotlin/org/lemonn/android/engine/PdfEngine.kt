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

    /** Renders PDF pages to WebP (single image or ZIP for multi-page PDFs). */
    @Suppress("DEPRECATION")
    fun renderPagesWebp(
        context: Context,
        inputUri: Uri,
        stem: String,
        outputStream: OutputStream,
    ): Pair<Boolean, Int> {
        val format = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
            Bitmap.CompressFormat.WEBP_LOSSY
        } else {
            Bitmap.CompressFormat.WEBP
        }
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
                        bmp.compress(format, 85, outputStream)
                        outputStream.flush()
                    } finally {
                        bmp.recycle()
                    }
                    return false to 1
                }
                ZipOutputStream(outputStream).use { zos ->
                    for (i in 0 until count) {
                        val bmp = renderPage(i)
                        try {
                            zos.putNextEntry(ZipEntry("${stem}_page_${i + 1}.webp"))
                            bmp.compress(format, 85, zos)
                            zos.closeEntry()
                        } finally {
                            bmp.recycle()
                        }
                    }
                    zos.finish()
                }
                return true to count
            }
        }
    }

    /** Stitches up to 8 PDF pages vertically into a single scrollable PNG image. */
    fun renderLongPng(
        context: Context,
        inputUri: Uri,
        outputStream: OutputStream,
    ) {
        val pfd = context.contentResolver.openFileDescriptor(inputUri, "r")
            ?: throw IllegalStateException("Could not open PDF.")
        pfd.use {
            PdfRenderer(it).use { renderer ->
                val count = renderer.pageCount.coerceAtMost(8)
                if (count <= 0) throw IllegalStateException("PDF has 0 pages.")
                val targetW = 1080
                val bitmaps = mutableListOf<Bitmap>()
                var totalH = 0
                val gap = 16
                try {
                    for (i in 0 until count) {
                        val page = renderer.openPage(i)
                        val h = ((targetW.toFloat() / page.width.coerceAtLeast(1)) * page.height).toInt().coerceIn(1, 2400)
                        val bmp = Bitmap.createBitmap(targetW, h, Bitmap.Config.ARGB_8888)
                        Canvas(bmp).drawColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        page.close()
                        bitmaps += bmp
                        totalH += h + if (i > 0) gap else 0
                    }
                    val stitched = Bitmap.createBitmap(targetW, totalH.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                    try {
                        val c = Canvas(stitched)
                        c.drawColor(Color.parseColor("#ECECEC"))
                        var y = 0f
                        bitmaps.forEachIndexed { idx, bmp ->
                            if (idx > 0) y += gap
                            c.drawBitmap(bmp, 0f, y, null)
                            y += bmp.height
                        }
                        stitched.compress(Bitmap.CompressFormat.PNG, 100, outputStream)
                        outputStream.flush()
                    } finally {
                        stitched.recycle()
                    }
                } finally {
                    bitmaps.forEach { it.recycle() }
                }
            }
        }
    }

    /** Creates a dark-mode inverted PDF (white-on-dark pages for comfortable night reading). */
    fun toInvertedPdf(
        context: Context,
        inputUri: Uri,
        outputStream: OutputStream,
    ) {
        val pfd = context.contentResolver.openFileDescriptor(inputUri, "r")
            ?: throw IllegalStateException("Could not open PDF.")
        val invertMatrix = ColorMatrix(
            floatArrayOf(
                -1f, 0f, 0f, 0f, 255f,
                0f, -1f, 0f, 0f, 255f,
                0f, 0f, -1f, 0f, 255f,
                0f, 0f, 0f, 1f, 0f,
            ),
        )
        val invertPaint = Paint().apply {
            colorFilter = ColorMatrixColorFilter(invertMatrix)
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
                        val darkBmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        try {
                            Canvas(colorBmp).drawColor(Color.WHITE)
                            page.render(colorBmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            page.close()
                            val dc = Canvas(darkBmp)
                            dc.drawColor(Color.BLACK)
                            dc.drawBitmap(colorBmp, 0f, 0f, invertPaint)
                            val info = PdfDocument.PageInfo.Builder(origW, origH, i + 1).create()
                            val outPage = outPdf.startPage(info)
                            outPage.canvas.drawBitmap(darkBmp, null, android.graphics.Rect(0, 0, origW, origH), null)
                            outPdf.finishPage(outPage)
                        } finally {
                            colorBmp.recycle()
                            darkBmp.recycle()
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

    /** Extracts page 1 cleanly into a standalone single-page PDF. */
    fun extractFirstPagePdf(
        context: Context,
        inputUri: Uri,
        outputStream: OutputStream,
    ) {
        val pfd = context.contentResolver.openFileDescriptor(inputUri, "r")
            ?: throw IllegalStateException("Could not open PDF.")
        pfd.use {
            PdfRenderer(it).use { renderer ->
                if (renderer.pageCount <= 0) throw IllegalStateException("PDF has 0 pages.")
                val outPdf = PdfDocument()
                val page = renderer.openPage(0)
                val origW = page.width
                val origH = page.height
                val scale = 2.0f
                val w = (origW * scale).toInt().coerceIn(1, 2200)
                val h = (origH * scale).toInt().coerceIn(1, 3000)
                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                try {
                    Canvas(bmp).drawColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    page.close()
                    val info = PdfDocument.PageInfo.Builder(origW, origH, 1).create()
                    val outPage = outPdf.startPage(info)
                    outPage.canvas.drawBitmap(bmp, null, android.graphics.Rect(0, 0, origW, origH), null)
                    outPdf.finishPage(outPage)
                    outPdf.writeTo(outputStream)
                    outputStream.flush()
                } finally {
                    bmp.recycle()
                    outPdf.close()
                }
            }
        }
    }

    /** Reverses page order of a PDF (last page becomes page 1). */
    fun reversePdf(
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
                    var outIdx = 1
                    for (i in count - 1 downTo 0) {
                        val page = renderer.openPage(i)
                        val origW = page.width
                        val origH = page.height
                        val scale = 1.6f
                        val w = (origW * scale).toInt().coerceIn(1, 2000)
                        val h = (origH * scale).toInt().coerceIn(1, 2800)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        try {
                            Canvas(bmp).drawColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            page.close()
                            val info = PdfDocument.PageInfo.Builder(origW, origH, outIdx++).create()
                            val outPage = outPdf.startPage(info)
                            outPage.canvas.drawBitmap(bmp, null, android.graphics.Rect(0, 0, origW, origH), null)
                            outPdf.finishPage(outPage)
                        } finally {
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

    /** Runs bundled offline ML Kit OCR across up to 10 pages of a PDF. */
    fun ocrPdfText(context: Context, inputUri: Uri): String {
        val pfd = context.contentResolver.openFileDescriptor(inputUri, "r")
            ?: throw IllegalStateException("Could not open PDF.")
        pfd.use {
            PdfRenderer(it).use { renderer ->
                val total = renderer.pageCount
                if (total <= 0) throw IllegalStateException("PDF has 0 pages.")
                val pagesToRead = total.coerceAtMost(10)
                val sb = StringBuilder()
                for (i in 0 until pagesToRead) {
                    val page = renderer.openPage(i)
                    val scale = 2.0f
                    val w = (page.width * scale).toInt().coerceIn(1, 2200)
                    val h = (page.height * scale).toInt().coerceIn(1, 3000)
                    val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                    try {
                        Canvas(bmp).drawColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        page.close()
                        val text = VisionEngine.recognizeTextFromBitmap(bmp)
                        if (text.isNotBlank()) {
                            if (sb.isNotEmpty()) sb.append("\n\n")
                            if (pagesToRead > 1) sb.append("--- Page ${i + 1} ---\n")
                            sb.append(text)
                        }
                    } finally {
                        bmp.recycle()
                    }
                }
                if (total > pagesToRead && sb.isNotEmpty()) {
                    sb.append("\n\n(Read first $pagesToRead of $total pages)")
                }
                return sb.toString().trim()
            }
        }
    }

    /** Renders compact thumbnails for the interactive PDF page manager (up to 40 pages). */
    fun renderThumbnails(context: Context, inputUri: Uri, maxPages: Int = 40): Pair<Int, List<Bitmap>> {
        val pfd = context.contentResolver.openFileDescriptor(inputUri, "r")
            ?: throw IllegalStateException("Could not open PDF.")
        pfd.use {
            PdfRenderer(it).use { renderer ->
                val total = renderer.pageCount
                val take = total.coerceAtMost(maxPages)
                val thumbs = ArrayList<Bitmap>(take)
                for (i in 0 until take) {
                    val page = renderer.openPage(i)
                    val targetW = 240
                    val targetH = ((targetW.toFloat() / page.width.coerceAtLeast(1)) * page.height).toInt().coerceIn(80, 380)
                    val bmp = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                    Canvas(bmp).drawColor(Color.WHITE)
                    page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    page.close()
                    thumbs += bmp
                }
                return total to thumbs
            }
        }
    }

    /** Writes a new PDF containing only [pageIndices] in the exact requested order (reorder/delete/extract). */
    fun writeSelectedPagesPdf(
        context: Context,
        inputUri: Uri,
        pageIndices: List<Int>,
        outputStream: OutputStream,
    ) {
        if (pageIndices.isEmpty()) throw IllegalArgumentException("Select at least one page.")
        val pfd = context.contentResolver.openFileDescriptor(inputUri, "r")
            ?: throw IllegalStateException("Could not open PDF.")
        pfd.use {
            PdfRenderer(it).use { renderer ->
                val total = renderer.pageCount
                val valid = pageIndices.filter { it in 0 until total }
                if (valid.isEmpty()) throw IllegalStateException("No valid pages selected.")
                val outPdf = PdfDocument()
                try {
                    valid.forEachIndexed { idx, pageIndex ->
                        val page = renderer.openPage(pageIndex)
                        val origW = page.width
                        val origH = page.height
                        val scale = 1.6f
                        val w = (origW * scale).toInt().coerceIn(1, 2000)
                        val h = (origH * scale).toInt().coerceIn(1, 2800)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        try {
                            Canvas(bmp).drawColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            page.close()
                            val info = PdfDocument.PageInfo.Builder(origW, origH, idx + 1).create()
                            val outPage = outPdf.startPage(info)
                            outPage.canvas.drawBitmap(bmp, null, android.graphics.Rect(0, 0, origW, origH), null)
                            outPdf.finishPage(outPage)
                        } finally {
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

    /** Splits every page of a PDF into its own single-page PDF bundled inside a ZIP. */
    fun splitAllPagesToZip(
        context: Context,
        inputUri: Uri,
        stem: String,
        outputStream: OutputStream,
    ): Int {
        val pfd = context.contentResolver.openFileDescriptor(inputUri, "r")
            ?: throw IllegalStateException("Could not open PDF.")
        pfd.use {
            PdfRenderer(it).use { renderer ->
                val count = renderer.pageCount
                if (count <= 0) throw IllegalStateException("PDF has 0 pages.")
                ZipOutputStream(outputStream).use { zos ->
                    for (i in 0 until count) {
                        val page = renderer.openPage(i)
                        val origW = page.width
                        val origH = page.height
                        val scale = 1.6f
                        val w = (origW * scale).toInt().coerceIn(1, 2000)
                        val h = (origH * scale).toInt().coerceIn(1, 2800)
                        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                        val singlePdf = PdfDocument()
                        try {
                            Canvas(bmp).drawColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            page.close()
                            val info = PdfDocument.PageInfo.Builder(origW, origH, 1).create()
                            val outPage = singlePdf.startPage(info)
                            outPage.canvas.drawBitmap(bmp, null, android.graphics.Rect(0, 0, origW, origH), null)
                            singlePdf.finishPage(outPage)
                            zos.putNextEntry(ZipEntry("${stem}_page_${i + 1}.pdf"))
                            singlePdf.writeTo(zos)
                            zos.closeEntry()
                        } finally {
                            singlePdf.close()
                            bmp.recycle()
                        }
                    }
                    zos.finish()
                }
                return count
            }
        }
    }

    /** Compresses a PDF iteratively to fit under [targetBytes] (any KB/MB value). */
    fun compressToMaxBytes(
        context: Context,
        inputUri: Uri,
        targetBytes: Long,
        outputStream: OutputStream,
    ) {
        val pfd = context.contentResolver.openFileDescriptor(inputUri, "r")
            ?: throw IllegalStateException("Could not open PDF.")
        val profiles = listOf(
            1.4f to 75,
            1.2f to 60,
            1.0f to 48,
            0.85f to 36,
            0.7f to 26,
            0.55f to 20,
        )
        pfd.use {
            PdfRenderer(it).use { renderer ->
                val count = renderer.pageCount
                if (count <= 0) throw IllegalStateException("PDF has 0 pages.")
                var best: ByteArray? = null
                for ((scale, quality) in profiles) {
                    val outPdf = PdfDocument()
                    val candidateBytes = java.io.ByteArrayOutputStream()
                    try {
                        for (i in 0 until count) {
                            val page = renderer.openPage(i)
                            val origW = page.width
                            val origH = page.height
                            val w = (origW * scale).toInt().coerceIn(1, 1600)
                            val h = (origH * scale).toInt().coerceIn(1, 2200)
                            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                            var jpegBmp: Bitmap? = null
                            try {
                                Canvas(bmp).drawColor(Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                page.close()
                                val baos = java.io.ByteArrayOutputStream()
                                bmp.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                                val data = baos.toByteArray()
                                jpegBmp = android.graphics.BitmapFactory.decodeByteArray(data, 0, data.size) ?: bmp
                                val info = PdfDocument.PageInfo.Builder(origW, origH, i + 1).create()
                                val outPage = outPdf.startPage(info)
                                outPage.canvas.drawBitmap(jpegBmp, null, android.graphics.Rect(0, 0, origW, origH), null)
                                outPdf.finishPage(outPage)
                            } finally {
                                if (jpegBmp !== null && jpegBmp !== bmp) jpegBmp.recycle()
                                bmp.recycle()
                            }
                        }
                        outPdf.writeTo(candidateBytes)
                    } finally {
                        outPdf.close()
                    }
                    val bytes = candidateBytes.toByteArray()
                    if (best == null || bytes.size < best.size) best = bytes
                    if (bytes.size <= targetBytes) {
                        outputStream.write(bytes)
                        outputStream.flush()
                        return
                    }
                }
                outputStream.write(best ?: throw IllegalStateException("PDF compression failed."))
                outputStream.flush()
            }
        }
    }
}
