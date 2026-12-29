// Copyright (c) 2026 Jyothi Raditya C. All rights reserved.
// Unauthorized copying, modification, or distribution is strictly prohibited.
package org.lemonn.android.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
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
                    return false to 1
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
                return true to count
            }
        }
    }

    /** Re-renders every page of a PDF in crisp grayscale. */
    fun toGrayscalePdf(context: Context, inputUri: Uri, outputStream: OutputStream) {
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
                            outPage.canvas.drawBitmap(grayBmp, null, Rect(0, 0, origW, origH), null)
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
    fun textToPdf(context: Context, inputUri: Uri, outputStream: OutputStream) {
        val text = context.contentResolver.openInputStream(inputUri)?.bufferedReader()?.use { it.readText() }
            ?: throw IllegalStateException("Could not read text document.")
        writeTextToPdf(text = text, title = "", outputStream = outputStream)
    }

    /** Renders OCR or plain text into a clean multi-page A4 PDF with real selectable text. */
    fun writeTextToPdf(text: String, title: String, outputStream: OutputStream) {
        val pageW = 595 // A4 points
        val pageH = 842
        val margin = 48f
        val contentW = (pageW - margin * 2).toInt()
        val contentH = (pageH - margin * 2).toInt()
        val fullText = buildString {
            if (title.isNotBlank()) {
                append(title.substringBeforeLast('.').trim())
                append("\n\n")
            }
            append(text.ifEmpty { " " })
        }
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1D1D1F")
            textSize = 11.5f
        }
        val layout = StaticLayout.Builder.obtain(fullText, 0, fullText.length, paint, contentW)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(2f, 1.28f)
            .build()

        val pdf = PdfDocument()
        val footerPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#7A7770")
            textSize = 9.0f
            textAlign = Paint.Align.CENTER
        }
        val pageRanges = mutableListOf<Pair<Int, Int>>()
        var scanIdx = 0
        while (scanIdx < layout.lineCount) {
            val topOffset = layout.getLineTop(scanIdx)
            var endLine = scanIdx
            while (endLine < layout.lineCount && (layout.getLineBottom(endLine) - topOffset) <= (contentH - 22)) {
                endLine++
            }
            if (endLine == scanIdx) endLine++
            pageRanges += scanIdx to endLine
            scanIdx = endLine
        }
        val totalPages = pageRanges.size.coerceAtLeast(1)
        try {
            pageRanges.forEachIndexed { pIdx, (startLine, endLine) ->
                val info = PdfDocument.PageInfo.Builder(pageW, pageH, pIdx + 1).create()
                val page = pdf.startPage(info)
                val canvas = page.canvas
                canvas.drawColor(Color.WHITE)
                val topOffset = layout.getLineTop(startLine)
                canvas.save()
                canvas.translate(margin, margin - topOffset)
                canvas.clipRect(0f, topOffset.toFloat(), contentW.toFloat(), layout.getLineBottom(endLine - 1).toFloat())
                layout.draw(canvas)
                canvas.restore()
                if (totalPages > 1) {
                    canvas.drawText("Page ${pIdx + 1} of $totalPages", pageW / 2f, pageH - 22f, footerPaint)
                }
                pdf.finishPage(page)
            }
            pdf.writeTo(outputStream)
            outputStream.flush()
        } finally {
            pdf.close()
        }
    }

    /** Combines multiple PDF files cleanly in order into one PDF. */
    fun mergePdfs(context: Context, uris: List<Uri>, outputStream: OutputStream) {
        if (uris.isEmpty()) throw IllegalArgumentException("Select at least one PDF to merge.")
        val outPdf = PdfDocument()
        var outPageNum = 1
        try {
            for (uri in uris) {
                val pfd = context.contentResolver.openFileDescriptor(uri, "r")
                    ?: throw IllegalStateException("Could not open a selected PDF.")
                pfd.use {
                    PdfRenderer(it).use { renderer ->
                        for (i in 0 until renderer.pageCount) {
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
                                val info = PdfDocument.PageInfo.Builder(origW, origH, outPageNum++).create()
                                val outPage = outPdf.startPage(info)
                                outPage.canvas.drawBitmap(bmp, null, Rect(0, 0, origW, origH), null)
                                outPdf.finishPage(outPage)
                            } finally {
                                bmp.recycle()
                            }
                        }
                    }
                }
            }
            if (outPageNum == 1) throw IllegalStateException("No readable pages found in selected PDFs.")
            outPdf.writeTo(outputStream)
            outputStream.flush()
        } finally {
            outPdf.close()
        }
    }

    /** Stamps a handwritten signature on [targetPageIndex] and/or a diagonal watermark across all pages. */
    fun signAndWatermarkPdf(
        context: Context,
        inputUri: Uri,
        targetPageIndex: Int,
        signatureBitmap: Bitmap?,
        normX: Float = 0.56f,
        normY: Float = 0.78f,
        normW: Float = 0.34f,
        watermarkText: String = "",
        outputStream: OutputStream,
    ) {
        val pfd = context.contentResolver.openFileDescriptor(inputUri, "r")
            ?: throw IllegalStateException("Could not open PDF.")
        val cleanMark = watermarkText.trim()
        pfd.use {
            PdfRenderer(it).use { renderer ->
                val count = renderer.pageCount
                if (count <= 0) throw IllegalStateException("PDF has 0 pages.")
                val clampedPage = targetPageIndex.coerceIn(0, count - 1)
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
                        try {
                            Canvas(bmp).drawColor(Color.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                            page.close()
                            val info = PdfDocument.PageInfo.Builder(origW, origH, i + 1).create()
                            val outPage = outPdf.startPage(info)
                            val c = outPage.canvas
                            c.drawBitmap(bmp, null, Rect(0, 0, origW, origH), null)

                            if (cleanMark.isNotEmpty()) {
                                val wp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                    color = Color.argb(46, 51, 49, 46)
                                    textSize = (minOf(origW, origH) * 0.085f).coerceIn(24f, 64f)
                                    textAlign = Paint.Align.CENTER
                                    isFakeBoldText = true
                                }
                                c.save()
                                c.translate(origW * 0.5f, origH * 0.5f)
                                c.rotate(-34f)
                                c.drawText(cleanMark, 0f, wp.textSize * 0.35f, wp)
                                c.restore()
                            }

                            if (signatureBitmap != null && i == clampedPage) {
                                val sigW = (origW * normW).coerceIn(48f, origW * 0.9f)
                                val aspect = signatureBitmap.height.toFloat() / signatureBitmap.width.coerceAtLeast(1)
                                val sigH = (sigW * aspect).coerceAtLeast(24f)
                                val left = (origW * normX).coerceIn(0f, (origW - sigW).coerceAtLeast(0f))
                                val top = (origH * normY).coerceIn(0f, (origH - sigH).coerceAtLeast(0f))
                                val dst = RectF(left, top, left + sigW, top + sigH)
                                c.drawBitmap(signatureBitmap, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
                            }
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

    /** Places Front & Back ID card scans cleanly centered on a single printable A4 PDF page. */
    fun createIdCardPdf(
        frontBitmap: Bitmap,
        backBitmap: Bitmap?,
        outputStream: OutputStream,
    ) {
        val pageW = 595 // A4 points
        val pageH = 842
        val pdf = PdfDocument()
        try {
            val info = PdfDocument.PageInfo.Builder(pageW, pageH, 1).create()
            val page = pdf.startPage(info)
            val c = page.canvas
            c.drawColor(Color.WHITE)

            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#C8C8C8")
                style = Paint.Style.STROKE
                strokeWidth = 1.2f
            }
            val labelPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#7A7770")
                textSize = 10f
                textAlign = Paint.Align.CENTER
            }

            fun drawCard(bmp: Bitmap, centerY: Float, label: String) {
                val maxW = 360f
                val maxH = 250f
                val scale = minOf(maxW / bmp.width.coerceAtLeast(1), maxH / bmp.height.coerceAtLeast(1))
                val dw = bmp.width * scale
                val dh = bmp.height * scale
                val left = (pageW - dw) / 2f
                val top = centerY - dh / 2f
                val dst = RectF(left, top, left + dw, top + dh)
                c.drawBitmap(bmp, null, dst, Paint(Paint.FILTER_BITMAP_FLAG))
                c.drawRect(dst, borderPaint)
                c.drawText(label, pageW / 2f, dst.bottom + 16f, labelPaint)
            }

            if (backBitmap == null) {
                drawCard(frontBitmap, pageH * 0.48f, "ID Card — Front")
            } else {
                drawCard(frontBitmap, pageH * 0.30f, "ID Card — Front")
                drawCard(backBitmap, pageH * 0.68f, "ID Card — Back")
            }
            pdf.finishPage(page)
            pdf.writeTo(outputStream)
            outputStream.flush()
        } finally {
            pdf.close()
        }
    }

    /** Packs scanned page bitmaps into a crisp A4-fitted PDF. */
    fun imagesToEnhancedPdf(bitmaps: List<Bitmap>, outputStream: OutputStream) {
        if (bitmaps.isEmpty()) throw IllegalArgumentException("Capture or pick at least one page.")
        val pdf = PdfDocument()
        val pageW = 595
        val pageH = 842
        try {
            bitmaps.forEachIndexed { idx, bmp ->
                val isLandscape = bmp.width > bmp.height
                val w = if (isLandscape) pageH else pageW
                val h = if (isLandscape) pageW else pageH
                val info = PdfDocument.PageInfo.Builder(w, h, idx + 1).create()
                val page = pdf.startPage(info)
                val c = page.canvas
                c.drawColor(Color.WHITE)
                val pad = 20f
                val availW = w - pad * 2
                val availH = h - pad * 2
                val scale = minOf(availW / bmp.width.coerceAtLeast(1), availH / bmp.height.coerceAtLeast(1))
                val drawW = bmp.width * scale
                val drawH = bmp.height * scale
                val left = (w - drawW) / 2f
                val top = (h - drawH) / 2f
                c.drawBitmap(bmp, null, RectF(left, top, left + drawW, top + drawH), Paint(Paint.FILTER_BITMAP_FLAG))
                pdf.finishPage(page)
            }
            pdf.writeTo(outputStream)
            outputStream.flush()
        } finally {
            pdf.close()
        }
    }

    /** Re-renders PDF pages as compact JPEGs inside a smaller PDF for portal/chat uploads. */
    fun compressPdf(context: Context, inputUri: Uri, outputStream: OutputStream) {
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
                            outPage.canvas.drawBitmap(jpegBmp, null, Rect(0, 0, origW, origH), null)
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
    fun rotate90Pdf(context: Context, inputUri: Uri, outputStream: OutputStream) {
        val pfd = context.contentResolver.openFileDescriptor(inputUri, "r")
            ?: throw IllegalStateException("Could not open PDF.")
        val matrix = Matrix().apply { postRotate(90f) }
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
                            outPage.canvas.drawBitmap(rotated, null, Rect(0, 0, origH, origW), null)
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
    fun renderPagesWebp(context: Context, inputUri: Uri, stem: String, outputStream: OutputStream): Pair<Boolean, Int> {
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
    fun renderLongPng(context: Context, inputUri: Uri, outputStream: OutputStream) {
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
    fun toInvertedPdf(context: Context, inputUri: Uri, outputStream: OutputStream) {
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
                            outPage.canvas.drawBitmap(darkBmp, null, Rect(0, 0, origW, origH), null)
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
    fun extractFirstPagePdf(context: Context, inputUri: Uri, outputStream: OutputStream) {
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
                    outPage.canvas.drawBitmap(bmp, null, Rect(0, 0, origW, origH), null)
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
    fun reversePdf(context: Context, inputUri: Uri, outputStream: OutputStream) {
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
                            outPage.canvas.drawBitmap(bmp, null, Rect(0, 0, origW, origH), null)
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

    /** Renders compact thumbnails for the interactive PDF page manager & signature preview (up to 40 pages). */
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
                    val targetW = 360
                    val targetH = ((targetW.toFloat() / page.width.coerceAtLeast(1)) * page.height).toInt().coerceIn(100, 560)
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

    /** Writes a new PDF containing only [pageIndices] in the exact requested order. */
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
                            outPage.canvas.drawBitmap(bmp, null, Rect(0, 0, origW, origH), null)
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
                            outPage.canvas.drawBitmap(bmp, null, Rect(0, 0, origW, origH), null)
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
            1.6f to 84,
            1.45f to 76,
            1.3f to 68,
            1.2f to 60,
            1.1f to 54,
            1.0f to 46,
            0.9f to 38,
            0.8f to 32,
            0.7f to 26,
            0.6f to 22,
            0.5f to 16,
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
                                outPage.canvas.drawBitmap(jpegBmp, null, Rect(0, 0, origW, origH), null)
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
