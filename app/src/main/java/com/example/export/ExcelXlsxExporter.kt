package com.example.export

import android.content.Context
import com.example.data.model.Album
import com.example.data.model.AssetItem
import com.example.data.model.ConditionState
import com.example.data.model.INSTRUCTIVO_006_STEPS
import com.example.util.PhotoStorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object ExcelXlsxExporter {

    private data class DrawingImage(
        val relId: String,
        val mediaName: String,
        val bytes: ByteArray,
        val colIndexZeroBased: Int,
        val rowIndexZeroBased: Int,
        val drawingId: Int
    )

    private class SharedStringPool {
        private val indexMap = LinkedHashMap<String, Int>()
        val strings = mutableListOf<String>()

        fun intern(value: String): Int {
            return indexMap.getOrPut(value) {
                val idx = strings.size
                strings.add(value)
                idx
            }
        }
    }

    suspend fun generateXlsx(
        context: Context,
        album: Album,
        items: List<AssetItem>
    ): ByteArray = withContext(Dispatchers.IO) {
        val sortedItems = items.sortedBy { it.orderIndex }
        val resolvedPairs = sortedItems.map { item ->
            PhotoStorageManager.resolveInventoryImage(item) to PhotoStorageManager.resolveAssetImage(item)
        }
        generateXlsxFromResolved(album, sortedItems, resolvedPairs)
    }

    internal fun generateXlsxFromResolved(
        album: Album,
        sortedItems: List<AssetItem>,
        resolvedPairs: List<Pair<com.example.util.ResolvedImageData, com.example.util.ResolvedImageData>>
    ): ByteArray {
        val pool = SharedStringPool()
        val images = mutableListOf<DrawingImage>()
        var nextDrawingId = 1

        val sheet1Xml = buildSheet1AlbumXml(album, sortedItems, resolvedPairs, pool, images) {
            nextDrawingId++
        }
        val sheet2Xml = buildSheet2ConsolidatedNum4Xml(album, sortedItems, pool)
        val sheet3Xml = buildSheet3SapSilogNum6Xml(album, sortedItems, pool)
        val sheet4Xml = buildSheet4DeliveryNum12Xml(album, sortedItems, pool)
        val sheet5Xml = buildSheet5SummaryXml(album, sortedItems, pool)
        val hasDrawing = images.isNotEmpty()

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            writeZipEntry(zip, "[Content_Types].xml", buildContentTypesXml(hasDrawing))
            writeZipEntry(zip, "_rels/.rels", buildRootRelsXml())
            writeZipEntry(zip, "xl/workbook.xml", buildWorkbookXml())
            writeZipEntry(zip, "xl/_rels/workbook.xml.rels", buildWorkbookRelsXml())
            writeZipEntry(zip, "xl/styles.xml", buildStylesXml())
            writeZipEntry(zip, "xl/sharedStrings.xml", buildSharedStringsXml(pool))
            writeZipEntry(zip, "xl/worksheets/sheet1.xml", sheet1Xml)
            writeZipEntry(zip, "xl/worksheets/sheet2.xml", sheet2Xml)
            writeZipEntry(zip, "xl/worksheets/sheet3.xml", sheet3Xml)
            writeZipEntry(zip, "xl/worksheets/sheet4.xml", sheet4Xml)
            writeZipEntry(zip, "xl/worksheets/sheet5.xml", sheet5Xml)

            if (hasDrawing) {
                writeZipEntry(zip, "xl/worksheets/_rels/sheet1.xml.rels", buildSheet1RelsXml())
                writeZipEntry(zip, "xl/drawings/drawing1.xml", buildDrawingXml(images))
                writeZipEntry(zip, "xl/drawings/_rels/drawing1.xml.rels", buildDrawingRelsXml(images))
                images.forEach { img ->
                    zip.putNextEntry(ZipEntry("xl/${img.mediaName}"))
                    zip.write(img.bytes)
                    zip.closeEntry()
                }
            }
        }
        return baos.toByteArray()
    }

    private fun buildSheet1AlbumXml(
        album: Album,
        items: List<AssetItem>,
        resolvedPairs: List<Pair<com.example.util.ResolvedImageData, com.example.util.ResolvedImageData>>,
        pool: SharedStringPool,
        images: MutableList<DrawingImage>,
        nextId: () -> Int
    ): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
        sb.append("""<sheetViews><sheetView tabSelected="1" workbookViewId="0"/></sheetViews>""")
        sb.append("""<sheetFormatPr defaultRowHeight="20"/>""")

        sb.append("<cols>")
        sb.append("""<col min="1" max="1" width="7" customWidth="1"/>""")   // A: No.
        sb.append("""<col min="2" max="2" width="16" customWidth="1"/>""")  // B: Activo Fijo
        sb.append("""<col min="3" max="3" width="24" customWidth="1"/>""")  // C: Denominación
        sb.append("""<col min="4" max="4" width="20" customWidth="1"/>""")  // D: Número de Serie
        sb.append("""<col min="5" max="5" width="16" customWidth="1"/>""")  // E: No. Inventario
        sb.append("""<col min="6" max="6" width="18" customWidth="1"/>""")  // F: Marca / Modelo
        sb.append("""<col min="7" max="7" width="15" customWidth="1"/>""")  // G: Estado Técnico
        sb.append("""<col min="8" max="8" width="26" customWidth="1"/>""")  // H: Foto Inventario
        sb.append("""<col min="9" max="9" width="26" customWidth="1"/>""")  // I: Foto Activo Fijo
        sb.append("</cols>")

        sb.append("<sheetData>")

        val firstHeaderLine = album.entityHeader.lines().firstOrNull { it.isNotBlank() } ?: "ÁLBUM FOTOGRÁFICO DE BAJAS"
        sb.append("""<row r="1" ht="28" customHeight="1">""")
        sb.append(stringCell("A1", firstHeaderLine, styleIdx = 1, pool = pool))
        for (col in 'B'..'I') sb.append("""<c r="${col}1" s="1"/>""")
        sb.append("</row>")

        val resolvedTitle = if (album.actaNumber.isNotBlank() && album.documentTitle.contains("_______")) {
            album.documentTitle.replace("_______", album.actaNumber)
        } else {
            album.documentTitle
        }
        sb.append("""<row r="2" ht="42" customHeight="1">""")
        sb.append(stringCell("A2", resolvedTitle, styleIdx = 2, pool = pool))
        for (col in 'B'..'I') sb.append("""<c r="${col}2" s="2"/>""")
        sb.append("</row>")

        val metaLine = "Fecha: ${album.locationDate.ifBlank { "N/A" }}   |   Unidad: ${album.warehouseUnit.ifBlank { "N/A" }}   |   Resolución: ${album.resolutionNumber.ifBlank { "Pendiente" }}"
        sb.append("""<row r="3" ht="22" customHeight="1">""")
        sb.append(stringCell("A3", metaLine, styleIdx = 3, pool = pool))
        for (col in 'B'..'I') sb.append("""<c r="${col}3" s="3"/>""")
        sb.append("</row>")

        sb.append("""<row r="4" ht="10" customHeight="1"/>""")

        val headers = listOf(
            "No.",
            "ACTIVO FIJO",
            "DENOMINACIÓN DEL ACTIVO FIJO",
            "NÚMERO DE SERIE",
            "No. INVENTARIO",
            "MARCA / MODELO",
            "ESTADO TÉCNICO",
            "FOTO NÚMERO DE INVENTARIO",
            "FOTO ACTIVO FIJO"
        )
        sb.append("""<row r="5" ht="30" customHeight="1">""")
        headers.forEachIndexed { colIdx, title ->
            val colChar = ('A' + colIdx)
            sb.append(stringCell("${colChar}5", title, styleIdx = 4, pool = pool))
        }
        sb.append("</row>")

        items.forEachIndexed { idx, item ->
            val rowNum = 6 + idx
            val zeroBasedRow = rowNum - 1
            sb.append("""<row r="$rowNum" ht="120" customHeight="1">""")
            sb.append(numberCell("A$rowNum", item.orderIndex, styleIdx = 5))
            sb.append(stringCell("B$rowNum", item.fixedAssetCode.ifBlank { "-" }, styleIdx = 5, pool = pool))
            sb.append(stringCell("C$rowNum", item.assetName, styleIdx = 5, pool = pool))
            sb.append(stringCell("D$rowNum", item.serialNumber, styleIdx = 5, pool = pool))
            sb.append(stringCell("E$rowNum", item.inventoryPlate.ifBlank { "-" }, styleIdx = 5, pool = pool))
            sb.append(stringCell("F$rowNum", item.brandModel.ifBlank { "-" }, styleIdx = 5, pool = pool))
            sb.append(stringCell("G$rowNum", item.conditionEnum.label.uppercase(), styleIdx = 5, pool = pool))
            sb.append("""<c r="H$rowNum" s="5"/>""")
            sb.append("""<c r="I$rowNum" s="5"/>""")
            sb.append("</row>")

            val (invImg, actImg) = resolvedPairs[idx]
            val id1 = nextId()
            images.add(
                DrawingImage(
                    relId = "rId$id1",
                    mediaName = "media/inv_$id1.jpg",
                    bytes = invImg.bytes,
                    colIndexZeroBased = 7,
                    rowIndexZeroBased = zeroBasedRow,
                    drawingId = id1
                )
            )
            val id2 = nextId()
            images.add(
                DrawingImage(
                    relId = "rId$id2",
                    mediaName = "media/act_$id2.jpg",
                    bytes = actImg.bytes,
                    colIndexZeroBased = 8,
                    rowIndexZeroBased = zeroBasedRow,
                    drawingId = id2
                )
            )
        }

        sb.append("</sheetData>")
        sb.append("""<mergeCells count="3"><mergeCell ref="A1:I1"/><mergeCell ref="A2:I2"/><mergeCell ref="A3:I3"/></mergeCells>""")
        if (images.isNotEmpty()) {
            sb.append("""<drawing r:id="rIdDrawing1"/>""")
        }
        sb.append("</worksheet>")
        return sb.toString()
    }

    // Hoja 2: Numeral 4 - Acta Electrónica Consolidada (Pág. 5 Instructivo 006)
    private fun buildSheet2ConsolidatedNum4Xml(
        album: Album,
        items: List<AssetItem>,
        pool: SharedStringPool
    ): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        sb.append("<cols>")
        sb.append("""<col min="1" max="1" width="7" customWidth="1"/>""")
        sb.append("""<col min="2" max="2" width="16" customWidth="1"/>""")
        sb.append("""<col min="3" max="3" width="26" customWidth="1"/>""")
        sb.append("""<col min="4" max="4" width="32" customWidth="1"/>""")
        sb.append("""<col min="5" max="5" width="20" customWidth="1"/>""")
        sb.append("""<col min="6" max="6" width="18" customWidth="1"/>""")
        sb.append("""<col min="7" max="7" width="18" customWidth="1"/>""")
        sb.append("</cols><sheetData>")

        sb.append("""<row r="1" ht="28" customHeight="1">""")
        sb.append(stringCell("A1", "ACTA ELECTRÓNICA CONSOLIDADA - EVALUACIÓN TÉCNICA (INSTRUCTIVO 006 NUM. 4)", 1, pool))
        for (col in 'B'..'G') sb.append("""<c r="${col}1" s="1"/>""")
        sb.append("</row>")

        val objText = "Verificación y evaluación técnica de material eléctrico y electrónico inservible/obsoleto en ${album.warehouseUnit.ifBlank { "Almacén TIC" }}."
        sb.append("""<row r="2" ht="28" customHeight="1">""")
        sb.append(stringCell("A2", objText, 2, pool))
        for (col in 'B'..'G') sb.append("""<c r="${col}2" s="2"/>""")
        sb.append("</row>")

        val headers = listOf("No.", "ACTIVO FIJO", "DENOMINACIÓN DEL ACTIVO FIJO", "DESCRIPCIÓN ADICIONAL - ACCESORIOS", "No. SERIE", "No. INVENTARIO", "VALOR CONTABLE")
        sb.append("""<row r="4" ht="28" customHeight="1">""")
        headers.forEachIndexed { idx, h -> sb.append(stringCell("${'A' + idx}4", h, 4, pool)) }
        sb.append("</row>")

        var totalBook = 0.0
        val startRow = 5
        items.forEachIndexed { idx, item ->
            val r = startRow + idx
            totalBook += item.bookValue
            val extra = listOf(item.brandModel, item.accessoriesDescription).filter { it.isNotBlank() }.joinToString(" - ").ifBlank { "-" }
            sb.append("""<row r="$r" ht="24" customHeight="1">""")
            sb.append(numberCell("A$r", item.orderIndex, 5))
            sb.append(stringCell("B$r", item.fixedAssetCode.ifBlank { "-" }, 5, pool))
            sb.append(stringCell("C$r", item.assetName, 5, pool))
            sb.append(stringCell("D$r", extra, 6, pool))
            sb.append(stringCell("E$r", item.serialNumber, 5, pool))
            sb.append(stringCell("F$r", item.inventoryPlate.ifBlank { "-" }, 5, pool))
            sb.append(decimalCell("G$r", item.bookValue, 5))
            sb.append("</row>")
        }
        val endRow = (startRow + items.size - 1).coerceAtLeast(startRow)
        val totalRow = startRow + items.size
        sb.append("""<row r="$totalRow" ht="24" customHeight="1">""")
        sb.append(stringCell("F$totalRow", "TOTAL", 4, pool))
        if (items.isNotEmpty()) {
            sb.append("""<c r="G$totalRow" s="4"><f>SUM(G$startRow:G$endRow)</f><v>$totalBook</v></c>""")
        } else {
            sb.append(decimalCell("G$totalRow", 0.0, 4))
        }
        sb.append("</row>")

        sb.append("</sheetData><mergeCells count=\"2\"><mergeCell ref=\"A1:G1\"/><mergeCell ref=\"A2:G2\"/></mergeCells></worksheet>")
        return sb.toString()
    }

    // Hoja 3: Numeral 6 - Reporte de Inventario SAP - SILOG (1DS-RS-0001 Pág. 6)
    private fun buildSheet3SapSilogNum6Xml(
        album: Album,
        items: List<AssetItem>,
        pool: SharedStringPool
    ): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        sb.append("<cols>")
        sb.append("""<col min="1" max="1" width="7" customWidth="1"/>""")
        sb.append("""<col min="2" max="2" width="26" customWidth="1"/>""")
        sb.append("""<col min="3" max="3" width="20" customWidth="1"/>""")
        sb.append("""<col min="4" max="4" width="20" customWidth="1"/>""")
        sb.append("""<col min="5" max="5" width="18" customWidth="1"/>""")
        sb.append("""<col min="6" max="6" width="18" customWidth="1"/>""")
        sb.append("""<col min="7" max="7" width="18" customWidth="1"/>""")
        sb.append("</cols><sheetData>")

        val sapDate = album.sapReportDate.ifBlank { album.locationDate.ifBlank { "día/mes/año" } }
        sb.append("""<row r="1" ht="28" customHeight="1">""")
        sb.append(stringCell("A1", "REPORTE DE INVENTARIO DEL SISTEMA SAP - SILOG DEL $sapDate", 1, pool))
        for (col in 'B'..'G') sb.append("""<c r="${col}1" s="1"/>""")
        sb.append("</row>")

        val headers = listOf("No.", "DENOMINACIÓN", "NÚMERO DE SERIE", "NÚMERO DE INVENTARIO", "VALOR ADQUISICIÓN", "VALOR CONTABLE", "CENTRO DE COSTO")
        sb.append("""<row r="3" ht="28" customHeight="1">""")
        headers.forEachIndexed { idx, h -> sb.append(stringCell("${'A' + idx}3", h, 4, pool)) }
        sb.append("</row>")

        var totalAcq = 0.0
        var totalBook = 0.0
        val startRow = 4
        items.forEachIndexed { idx, item ->
            val r = startRow + idx
            totalAcq += item.acquisitionValue
            totalBook += item.bookValue
            sb.append("""<row r="$r" ht="22" customHeight="1">""")
            sb.append(numberCell("A$r", item.orderIndex, 5))
            sb.append(stringCell("B$r", item.assetName, 5, pool))
            sb.append(stringCell("C$r", item.serialNumber, 5, pool))
            sb.append(stringCell("D$r", item.inventoryPlate.ifBlank { "-" }, 5, pool))
            sb.append(decimalCell("E$r", item.acquisitionValue, 5))
            sb.append(decimalCell("F$r", item.bookValue, 5))
            sb.append(stringCell("G$r", item.costCenter.ifBlank { "-" }, 5, pool))
            sb.append("</row>")
        }
        val endRow = (startRow + items.size - 1).coerceAtLeast(startRow)
        val totalRow = startRow + items.size
        sb.append("""<row r="$totalRow" ht="24" customHeight="1">""")
        sb.append(stringCell("D$totalRow", "VALOR TOTAL", 4, pool))
        if (items.isNotEmpty()) {
            sb.append("""<c r="E$totalRow" s="4"><f>SUM(E$startRow:E$endRow)</f><v>$totalAcq</v></c>""")
            sb.append("""<c r="F$totalRow" s="4"><f>SUM(F$startRow:F$endRow)</f><v>$totalBook</v></c>""")
        } else {
            sb.append(decimalCell("E$totalRow", 0.0, 4))
            sb.append(decimalCell("F$totalRow", 0.0, 4))
        }
        sb.append("</row>")

        sb.append("</sheetData><mergeCells count=\"1\"><mergeCell ref=\"A1:G1\"/></mergeCells></worksheet>")
        return sb.toString()
    }

    // Hoja 4: Numeral 12 - Acta de Entrega de RAEE a Gestora Ambiental (Pág. 9)
    private fun buildSheet4DeliveryNum12Xml(
        album: Album,
        items: List<AssetItem>,
        pool: SharedStringPool
    ): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        sb.append("<cols>")
        sb.append("""<col min="1" max="1" width="7" customWidth="1"/>""")
        sb.append("""<col min="2" max="2" width="28" customWidth="1"/>""")
        sb.append("""<col min="3" max="3" width="22" customWidth="1"/>""")
        sb.append("""<col min="4" max="4" width="20" customWidth="1"/>""")
        sb.append("""<col min="5" max="5" width="22" customWidth="1"/>""")
        sb.append("</cols><sheetData>")

        sb.append("""<row r="1" ht="28" customHeight="1">""")
        sb.append(stringCell("A1", "ACTA DE ENTREGA DE ELEMENTOS RAEE A EMPRESA GESTORA AMBIENTAL (NUM. 12)", 1, pool))
        for (col in 'B'..'E') sb.append("""<c r="${col}1" s="1"/>""")
        sb.append("</row>")

        val sub = "Resolución: ${album.resolutionNumber.ifBlank { "Pendiente" }}  |  Gestora Ambiental: ${album.environmentalManager.ifBlank { "Por definir" }}"
        sb.append("""<row r="2" ht="24" customHeight="1">""")
        sb.append(stringCell("A2", sub, 2, pool))
        for (col in 'B'..'E') sb.append("""<c r="${col}2" s="2"/>""")
        sb.append("</row>")

        val headers = listOf("No.", "DENOMINACIÓN", "No. SERIE", "No. INVENTARIO", "VALOR DE ADQUISICIÓN")
        sb.append("""<row r="4" ht="28" customHeight="1">""")
        headers.forEachIndexed { idx, h -> sb.append(stringCell("${'A' + idx}4", h, 4, pool)) }
        sb.append("</row>")

        var totalAcq = 0.0
        val startRow = 5
        items.forEachIndexed { idx, item ->
            val r = startRow + idx
            totalAcq += item.acquisitionValue
            sb.append("""<row r="$r" ht="22" customHeight="1">""")
            sb.append(numberCell("A$r", item.orderIndex, 5))
            sb.append(stringCell("B$r", item.assetName, 5, pool))
            sb.append(stringCell("C$r", item.serialNumber, 5, pool))
            sb.append(stringCell("D$r", item.inventoryPlate.ifBlank { "-" }, 5, pool))
            sb.append(decimalCell("E$r", item.acquisitionValue, 5))
            sb.append("</row>")
        }
        val endRow = (startRow + items.size - 1).coerceAtLeast(startRow)
        val totalRow = startRow + items.size
        sb.append("""<row r="$totalRow" ht="24" customHeight="1">""")
        sb.append(stringCell("D$totalRow", "TOTAL", 4, pool))
        if (items.isNotEmpty()) {
            sb.append("""<c r="E$totalRow" s="4"><f>SUM(E$startRow:E$endRow)</f><v>$totalAcq</v></c>""")
        } else {
            sb.append(decimalCell("E$totalRow", 0.0, 4))
        }
        sb.append("</row>")

        sb.append("</sheetData><mergeCells count=\"2\"><mergeCell ref=\"A1:E1\"/><mergeCell ref=\"A2:E2\"/></mergeCells></worksheet>")
        return sb.toString()
    }

    // Hoja 5: Resumen Técnico, Borrado Seguro y Checklist 13 Documentos
    private fun buildSheet5SummaryXml(
        album: Album,
        items: List<AssetItem>,
        pool: SharedStringPool
    ): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
        sb.append("""<cols><col min="1" max="1" width="12" customWidth="1"/><col min="2" max="2" width="32" customWidth="1"/><col min="3" max="3" width="38" customWidth="1"/><col min="4" max="4" width="18" customWidth="1"/></cols>""")
        sb.append("<sheetData>")

        sb.append("""<row r="1" ht="28" customHeight="1">""")
        sb.append(stringCell("A1", "RESUMEN DETALLADO, BORRADO SEGURO Y CUMPLIMIENTO INSTRUCTIVO 006", 1, pool))
        sb.append("""<c r="B1" s="1"/><c r="C1" s="1"/><c r="D1" s="1"/></row>""")

        val generatedDate = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.forLanguageTag("es-CO")).format(Date())
        val metaRows = listOf(
            "Acta No." to album.actaNumber.ifBlank { "Sin número" },
            "Resolución de Baja" to album.resolutionNumber.ifBlank { "Pendiente" },
            "Unidad / Almacén" to album.warehouseUnit.ifBlank { "No especificada" },
            "Fecha de generación" to generatedDate,
            "Total elementos" to items.size.toString()
        )
        var r = 3
        metaRows.forEach { (k, v) ->
            sb.append("""<row r="$r" ht="20" customHeight="1">""")
            sb.append(stringCell("A$r", k, 4, pool))
            sb.append(stringCell("B$r", v, 5, pool))
            sb.append("</row>")
            r++
        }

        r += 1
        sb.append("""<row r="$r" ht="24" customHeight="1">""")
        sb.append(stringCell("A$r", "ESTADO TÉCNICO", 4, pool))
        sb.append(stringCell("B$r", "CANTIDAD", 4, pool))
        sb.append("</row>")
        r++
        val condStartRow = r
        ConditionState.entries.forEach { state ->
            val count = items.count { it.conditionEnum == state }
            sb.append("""<row r="$r" ht="20" customHeight="1">""")
            sb.append(stringCell("A$r", state.label.uppercase(), 5, pool))
            sb.append(numberCell("B$r", count.toLong(), 5))
            sb.append("</row>")
            r++
        }
        val condEndRow = r - 1
        sb.append("""<row r="$r" ht="22" customHeight="1">""")
        sb.append(stringCell("A$r", "TOTAL GENERAL", 4, pool))
        sb.append("""<c r="B$r" s="4"><f>SUM(B$condStartRow:B$condEndRow)</f><v>${items.size}</v></c>""")
        sb.append("</row>")

        // Borrado Seguro 1DT-FR-0008 / 1DT-FR-0009
        r += 2
        sb.append("""<row r="$r" ht="24" customHeight="1">""")
        sb.append(stringCell("A$r", "No.", 4, pool))
        sb.append(stringCell("B$r", "EQUIPO / SERIE", 4, pool))
        sb.append(stringCell("C$r", "MÉTODO BORRADO SEGURO", 4, pool))
        sb.append(stringCell("D$r", "SERIAL DISCO", 4, pool))
        sb.append("</row>")
        r++
        items.forEach { item ->
            sb.append("""<row r="$r" ht="20" customHeight="1">""")
            sb.append(numberCell("A$r", item.orderIndex, 5))
            sb.append(stringCell("B$r", "${item.assetName} (${item.serialNumber})", 6, pool))
            sb.append(stringCell("C$r", item.wipeMethodEnum.label, 6, pool))
            sb.append(stringCell("D$r", item.storageMediumSerial.ifBlank { "-" }, 5, pool))
            sb.append("</row>")
            r++
        }

        // Checklist 13 Documentos Instructivo 006
        r += 2
        sb.append("""<row r="$r" ht="24" customHeight="1">""")
        sb.append(stringCell("A$r", "No.", 4, pool))
        sb.append(stringCell("B$r", "DOCUMENTO / FORMATO", 4, pool))
        sb.append(stringCell("C$r", "REQUISITO INSTRUCTIVO 006", 4, pool))
        sb.append(stringCell("D$r", "ESTADO", 4, pool))
        sb.append("</row>")
        r++
        val doneSteps = album.completedStepsSet()
        INSTRUCTIVO_006_STEPS.forEach { step ->
            val isDone = doneSteps.contains(step.number)
            sb.append("""<row r="$r" ht="22" customHeight="1">""")
            sb.append(numberCell("A$r", step.number.toLong(), 5))
            sb.append(stringCell("B$r", "${step.code} - ${step.title}", 6, pool))
            sb.append(stringCell("C$r", step.detail, 6, pool))
            sb.append(stringCell("D$r", if (isDone) "COMPLETO" else "PENDIENTE", 5, pool))
            sb.append("</row>")
            r++
        }

        sb.append("</sheetData>")
        sb.append("""<mergeCells count="1"><mergeCell ref="A1:D1"/></mergeCells>""")
        sb.append("</worksheet>")
        return sb.toString()
    }

    private fun stringCell(ref: String, value: String, styleIdx: Int, pool: SharedStringPool): String {
        val idx = pool.intern(value)
        return """<c r="$ref" s="$styleIdx" t="s"><v>$idx</v></c>"""
    }

    private fun numberCell(ref: String, value: Long, styleIdx: Int): String =
        """<c r="$ref" s="$styleIdx"><v>$value</v></c>"""

    private fun decimalCell(ref: String, value: Double, styleIdx: Int): String =
        """<c r="$ref" s="$styleIdx"><v>$value</v></c>"""

    private fun buildContentTypesXml(hasDrawing: Boolean): String {
        val drawingOverride = if (hasDrawing) {
            """<Override PartName="/xl/drawings/drawing1.xml" ContentType="application/vnd.openxmlformats-officedocument.drawing+xml"/>"""
        } else ""
        return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-officedocument.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Default Extension="jpg" ContentType="image/jpeg"/>
  <Default Extension="jpeg" ContentType="image/jpeg"/>
  <Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>
  <Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/worksheets/sheet2.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/worksheets/sheet3.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/worksheets/sheet4.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/worksheets/sheet5.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>
  <Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>
  <Override PartName="/xl/sharedStrings.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sharedStrings+xml"/>
  $drawingOverride
</Types>"""
    }

    private fun buildRootRelsXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>
</Relationships>"""

    private fun buildWorkbookXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
  <sheets>
    <sheet name="Álbum Fotográfico" sheetId="1" r:id="rId1"/>
    <sheet name="Acta Consolidada Num4" sheetId="2" r:id="rId2"/>
    <sheet name="SAP-SILOG Resolución" sheetId="3" r:id="rId3"/>
    <sheet name="Entrega RAEE Num12" sheetId="4" r:id="rId4"/>
    <sheet name="Resumen Técnico RAEE" sheetId="5" r:id="rId5"/>
  </sheets>
</workbook>"""

    private fun buildWorkbookRelsXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
  <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>
  <Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet3.xml"/>
  <Relationship Id="rId4" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet4.xml"/>
  <Relationship Id="rId5" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet5.xml"/>
  <Relationship Id="rId6" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>
  <Relationship Id="rId7" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/sharedStrings" Target="sharedStrings.xml"/>
</Relationships>"""

    private fun buildSheet1RelsXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rIdDrawing1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/drawing" Target="../drawings/drawing1.xml"/>
</Relationships>"""

    private fun buildDrawingRelsXml(images: List<DrawingImage>): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        images.forEach { img ->
            sb.append("""<Relationship Id="${img.relId}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="../${img.mediaName}"/>""")
        }
        sb.append("</Relationships>")
        return sb.toString()
    }

    private fun buildDrawingXml(images: List<DrawingImage>): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append(
            """<xdr:wsDr xmlns:xdr="http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing" """ +
                """xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" """ +
                """xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">"""
        )
        images.forEach { img ->
            sb.append("<xdr:twoCellAnchor editAs=\"oneCell\">")
            sb.append("<xdr:from><xdr:col>${img.colIndexZeroBased}</xdr:col><xdr:colOff>45720</xdr:colOff><xdr:row>${img.rowIndexZeroBased}</xdr:row><xdr:rowOff>45720</xdr:rowOff></xdr:from>")
            sb.append("<xdr:to><xdr:col>${img.colIndexZeroBased + 1}</xdr:col><xdr:colOff>-45720</xdr:colOff><xdr:row>${img.rowIndexZeroBased + 1}</xdr:row><xdr:rowOff>-45720</xdr:rowOff></xdr:to>")
            sb.append("<xdr:pic><xdr:nvPicPr><xdr:cNvPr id=\"${img.drawingId}\" name=\"Foto_${img.drawingId}\"/><xdr:cNvPicPr><a:picLocks noChangeAspect=\"1\"/></xdr:cNvPicPr></xdr:nvPicPr>")
            sb.append("<xdr:blipFill><a:blip r:embed=\"${img.relId}\"/><a:stretch><a:fillRect/></a:stretch></xdr:blipFill>")
            sb.append("<xdr:spPr><a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom></xdr:spPr></xdr:pic>")
            sb.append("<xdr:clientData/>")
            sb.append("</xdr:twoCellAnchor>")
        }
        sb.append("</xdr:wsDr>")
        return sb.toString()
    }

    private fun buildSharedStringsXml(pool: SharedStringPool): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" count="${pool.strings.size}" uniqueCount="${pool.strings.size}">""")
        pool.strings.forEach { str ->
            sb.append("<si><t xml:space=\"preserve\">${escapeXml(str)}</t></si>")
        }
        sb.append("</sst>")
        return sb.toString()
    }

    private fun buildStylesXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
  <fonts count="4">
    <font><sz val="10"/><name val="Arial"/></font>
    <font><b/><sz val="12"/><color rgb="FFFFFFFF"/><name val="Arial"/></font>
    <font><b/><sz val="10"/><color rgb="FF0F2744"/><name val="Arial"/></font>
    <font><b/><sz val="10"/><color rgb="FF102033"/><name val="Arial"/></font>
  </fonts>
  <fills count="5">
    <fill><patternFill patternType="none"/></fill>
    <fill><patternFill patternType="gray125"/></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FF0F2744"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFE6ECF5"/></patternFill></fill>
    <fill><patternFill patternType="solid"><fgColor rgb="FFD6DCE5"/></patternFill></fill>
  </fills>
  <borders count="2">
    <border><left/><right/><top/><bottom/><diagonal/></border>
    <border>
      <left style="thin"><color rgb="FF334155"/></left>
      <right style="thin"><color rgb="FF334155"/></right>
      <top style="thin"><color rgb="FF334155"/></top>
      <bottom style="thin"><color rgb="FF334155"/></bottom>
      <diagonal/>
    </border>
  </borders>
  <cellStyleXfs count="1">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0"/>
  </cellStyleXfs>
  <cellXfs count="7">
    <xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>
    <xf numFmtId="0" fontId="1" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>
    <xf numFmtId="0" fontId="2" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>
    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>
    <xf numFmtId="0" fontId="3" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>
    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>
    <xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>
  </cellXfs>
</styleSheet>"""

    private fun writeZipEntry(zip: ZipOutputStream, name: String, content: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(content.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun escapeXml(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                '\t', '\n', '\r' -> sb.append(ch)
                else -> if (ch.code >= 0x20) sb.append(ch)
            }
        }
        return sb.toString()
    }
}
