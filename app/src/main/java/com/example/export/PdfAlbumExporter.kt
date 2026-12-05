package com.example.export

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.example.data.model.Album
import com.example.data.model.AssetItem
import com.example.util.PhotoStorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import androidx.core.graphics.withTranslation

object PdfAlbumExporter {

    private const val PAGE_W = 612
    private const val PAGE_H = 792
    private const val MARGIN = 36f
    private const val CONTENT_W = PAGE_W - MARGIN * 2

    suspend fun generatePdf(
        context: Context,
        album: Album,
        items: List<AssetItem>
    ): ByteArray = withContext(Dispatchers.IO) {
        val sortedItems = items.sortedBy { it.orderIndex }
        val logoData = PhotoStorageManager.getInstitutionLogoBytes(context)
        val logoBitmap = logoData?.let {
            BitmapFactory.decodeByteArray(it.bytes, 0, it.bytes.size)
        }

        val doc = PdfDocument()
        try {
            var pageNum = 1
            var page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create())
            var canvas = page.canvas
            var y = MARGIN

            val boldPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#0F172A")
                textSize = 9.5f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            }
            val normalPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1E293B")
                textSize = 9f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
            }
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#1E293B")
                style = Paint.Style.STROKE
                strokeWidth = 0.8f
            }
            val headerBgPaint = Paint().apply {
                color = Color.parseColor("#D6DCE5")
                style = Paint.Style.FILL
            }

            // Institutional Header
            val headerStartY = y
            var textStartX = MARGIN
            var headerTextW = CONTENT_W
            if (logoBitmap != null) {
                val logoBox = 48f
                val aspect = logoBitmap.width.toFloat() / logoBitmap.height.coerceAtLeast(1).toFloat()
                val drawW = if (aspect >= 1f) logoBox else logoBox * aspect
                val drawH = if (aspect >= 1f) logoBox / aspect else logoBox
                canvas.drawBitmap(
                    logoBitmap,
                    null,
                    RectF(MARGIN, y, MARGIN + drawW, y + drawH),
                    null
                )
                textStartX = MARGIN + logoBox + 10f
                headerTextW = CONTENT_W - logoBox - 10f
            }

            val headerHeight = drawMultiline(
                canvas,
                album.entityHeader,
                boldPaint,
                textStartX,
                y,
                headerTextW,
                Layout.Alignment.ALIGN_NORMAL
            )
            y = maxOf(headerStartY + if (logoBitmap != null) 52f else 0f, headerStartY + headerHeight) + 8f

            if (album.locationDate.isNotBlank()) {
                y += drawMultiline(canvas, album.locationDate, normalPaint, MARGIN, y, CONTENT_W, Layout.Alignment.ALIGN_NORMAL) + 6f
            }

            val resolvedTitle = if (album.actaNumber.isNotBlank() && album.documentTitle.contains("_______")) {
                album.documentTitle.replace("_______", album.actaNumber)
            } else {
                album.documentTitle
            }
            y += drawMultiline(canvas, resolvedTitle, boldPaint, MARGIN, y, CONTENT_W, Layout.Alignment.ALIGN_NORMAL) + 10f

            // Table columns matching Anexo 1 (540pt total width)
            val colW = floatArrayOf(30f, 100f, 92f, 159f, 159f)
            val headers = arrayOf(
                "No.",
                "DENOMINACIÓN DEL ACTIVO FIJO",
                "NÚMERO DE SERIE",
                "FOTO NÚMERO DE INVENTARIO",
                "FOTO ACTIVO FIJO"
            )

            fun drawTableHeader(c: Canvas, topY: Float): Float {
                val h = 28f
                var x = MARGIN
                for (i in headers.indices) {
                    val rect = RectF(x, topY, x + colW[i], topY + h)
                    c.drawRect(rect, headerBgPaint)
                    c.drawRect(rect, borderPaint)
                    val tp = TextPaint(boldPaint).apply { textSize = 7.5f }
                    drawCenteredTextInRect(c, headers[i], tp, rect)
                    x += colW[i]
                }
                return topY + h
            }

            y = drawTableHeader(canvas, y)
            val rowHeight = 112f

            sortedItems.forEach { item ->
                if (y + rowHeight > PAGE_H - MARGIN - 20f) {
                    doc.finishPage(page)
                    pageNum++
                    page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create())
                    canvas = page.canvas
                    y = MARGIN
                    y = drawTableHeader(canvas, y)
                }

                var x = MARGIN
                val cells = arrayOf(
                    item.orderIndex.toString(),
                    item.assetName,
                    item.serialNumber
                )
                for (i in 0..2) {
                    val rect = RectF(x, y, x + colW[i], y + rowHeight)
                    canvas.drawRect(rect, borderPaint)
                    val tp = TextPaint(if (i == 1) boldPaint else normalPaint).apply { textSize = 8f }
                    drawCenteredTextInRect(canvas, cells[i], tp, rect)
                    x += colW[i]
                }

                // Photo 1: Inventory Label
                val invRect = RectF(x, y, x + colW[3], y + rowHeight)
                canvas.drawRect(invRect, borderPaint)
                val invData = PhotoStorageManager.resolveInventoryImage(item)
                drawBytesInsideRect(canvas, invData.bytes, invRect)
                x += colW[3]

                // Photo 2: Physical Asset
                val actRect = RectF(x, y, x + colW[4], y + rowHeight)
                canvas.drawRect(actRect, borderPaint)
                val actData = PhotoStorageManager.resolveAssetImage(item)
                drawBytesInsideRect(canvas, actData.bytes, actRect)

                y += rowHeight
            }

            // Signatures block
            if (y + 70f > PAGE_H - MARGIN) {
                doc.finishPage(page)
                pageNum++
                page = doc.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNum).create())
                canvas = page.canvas
                y = MARGIN
            }
            y += 28f
            val sigW = CONTENT_W / 3f
            val sigs = listOf(
                album.guticChief.ifBlank { "_________________________" } to "Jefe / Responsable GUTIC",
                album.warehouseKeeper.ifBlank { "_________________________" } to "Almacenista GUTIC o Intendencia",
                album.responsibleOfficer.ifBlank { "_________________________" } to "Técnico / Responsable TIC"
            )
            sigs.forEachIndexed { idx, (name, role) ->
                val sx = MARGIN + sigW * idx
                val rect = RectF(sx + 6f, y, sx + sigW - 6f, y + 48f)
                drawCenteredTextInRect(canvas, "_________________________\n$name\n$role", TextPaint(normalPaint).apply { textSize = 7.5f }, rect)
            }

            doc.finishPage(page)
            val out = ByteArrayOutputStream()
            doc.writeTo(out)
            out.toByteArray()
        } finally {
            doc.close()
            logoBitmap?.recycle()
        }
    }

    private fun drawMultiline(
        canvas: Canvas,
        text: String,
        paint: TextPaint,
        x: Float,
        y: Float,
        width: Float,
        align: Layout.Alignment
    ): Float {
        val layout = StaticLayout.Builder
            .obtain(text, 0, text.length, paint, width.toInt().coerceAtLeast(10))
            .setAlignment(align)
            .setLineSpacing(0f, 1.1f)
            .build()
        canvas.withTranslation(x, y) {
            layout.draw(this)
        }
        return layout.height.toFloat()
    }

    private fun drawCenteredTextInRect(
        canvas: Canvas,
        text: String,
        paint: TextPaint,
        rect: RectF
    ) {
        val innerW = (rect.width() - 8f).toInt().coerceAtLeast(10)
        val layout = StaticLayout.Builder
            .obtain(text, 0, text.length, paint, innerW)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(0f, 1.05f)
            .build()
        val startY = rect.top + ((rect.height() - layout.height) / 2f).coerceAtLeast(2f)
        canvas.withTranslation(rect.left + 4f, startY) {
            layout.draw(this)
        }
    }

    private fun drawBytesInsideRect(canvas: Canvas, bytes: ByteArray, rect: RectF) {
        val bmp: Bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return
        try {
            val pad = 5f
            val maxW = (rect.width() - pad * 2).coerceAtLeast(10f)
            val maxH = (rect.height() - pad * 2).coerceAtLeast(10f)
            val scale = minOf(maxW / bmp.width.coerceAtLeast(1), maxH / bmp.height.coerceAtLeast(1))
            val drawW = bmp.width * scale
            val drawH = bmp.height * scale
            val left = rect.left + (rect.width() - drawW) / 2f
            val top = rect.top + (rect.height() - drawH) / 2f
            canvas.drawBitmap(bmp, null, RectF(left, top, left + drawW, top + drawH), null)
        } finally {
            bmp.recycle()
        }
    }
}
