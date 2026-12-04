package com.example.export

import android.content.Context
import com.example.data.model.Album
import com.example.data.model.AssetItem
import com.example.data.model.ConditionState
import com.example.util.PhotoStorageManager
import com.example.util.ResolvedImageData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object WordDocxExporter {

    private data class EmbeddedMedia(
        val relId: String,
        val fileName: String,
        val contentType: String,
        val bytes: ByteArray,
        val widthEmu: Long,
        val heightEmu: Long,
        val docPrId: Int
    )

    suspend fun generateDocx(
        context: Context,
        album: Album,
        items: List<AssetItem>
    ): ByteArray = withContext(Dispatchers.IO) {
        val sortedItems = items.sortedBy { it.orderIndex }
        val logoData = PhotoStorageManager.getInstitutionLogoBytes(context)
        val resolvedPairs = sortedItems.map { item ->
            PhotoStorageManager.resolveInventoryImage(item) to PhotoStorageManager.resolveAssetImage(item)
        }
        generateDocxFromResolved(album, sortedItems, logoData, resolvedPairs)
    }

    internal fun generateDocxFromResolved(
        album: Album,
        sortedItems: List<AssetItem>,
        logoData: ResolvedImageData?,
        resolvedPairs: List<Pair<ResolvedImageData, ResolvedImageData>>
    ): ByteArray {
        val mediaList = mutableListOf<EmbeddedMedia>()
        var nextRelNum = 10
        var nextDocPrId = 1

        val logoMedia = logoData?.let { img ->
            val (wEmu, hEmu) = fitInsideEmu(img.widthPx, img.heightPx, maxWInches = 0.88, maxHInches = 0.88)
            EmbeddedMedia(
                relId = "rId${nextRelNum++}",
                fileName = "word/media/logo.png",
                contentType = "image/png",
                bytes = img.bytes,
                widthEmu = wEmu,
                heightEmu = hEmu,
                docPrId = nextDocPrId++
            ).also { mediaList.add(it) }
        }

        val itemMediaPairs = resolvedPairs.mapIndexed { idx, (invImg, actImg) ->
            val (invW, invH) = fitInsideEmu(invImg.widthPx, invImg.heightPx, maxWInches = 1.92, maxHInches = 1.42)
            val invMedia = EmbeddedMedia(
                relId = "rId${nextRelNum++}",
                fileName = "word/media/inv_${idx + 1}.jpg",
                contentType = "image/jpeg",
                bytes = invImg.bytes,
                widthEmu = invW,
                heightEmu = invH,
                docPrId = nextDocPrId++
            ).also { mediaList.add(it) }

            val (actW, actH) = fitInsideEmu(actImg.widthPx, actImg.heightPx, maxWInches = 1.92, maxHInches = 1.42)
            val actMedia = EmbeddedMedia(
                relId = "rId${nextRelNum++}",
                fileName = "word/media/act_${idx + 1}.jpg",
                contentType = "image/jpeg",
                bytes = actImg.bytes,
                widthEmu = actW,
                heightEmu = actH,
                docPrId = nextDocPrId++
            ).also { mediaList.add(it) }

            invMedia to actMedia
        }

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zip ->
            writeZipEntry(zip, "[Content_Types].xml", buildContentTypesXml())
            writeZipEntry(zip, "_rels/.rels", buildRootRelsXml())
            writeZipEntry(zip, "word/_rels/document.xml.rels", buildDocumentRelsXml(mediaList))
            writeZipEntry(zip, "word/styles.xml", buildStylesXml())
            writeZipEntry(
                zip,
                "word/document.xml",
                buildDocumentXml(album, sortedItems, logoMedia, itemMediaPairs)
            )
            mediaList.forEach { media ->
                zip.putNextEntry(ZipEntry(media.fileName))
                zip.write(media.bytes)
                zip.closeEntry()
            }
        }
        return baos.toByteArray()
    }

    private fun fitInsideEmu(
        pxW: Int,
        pxH: Int,
        maxWInches: Double,
        maxHInches: Double
    ): Pair<Long, Long> {
        val safeW = pxW.coerceAtLeast(1).toDouble()
        val safeH = pxH.coerceAtLeast(1).toDouble()
        val scale = minOf(maxWInches / safeW, maxHInches / safeH)
        val emuPerInch = 914400.0
        val wEmu = (safeW * scale * emuPerInch).toLong().coerceAtLeast(91440L)
        val hEmu = (safeH * scale * emuPerInch).toLong().coerceAtLeast(91440L)
        return wEmu to hEmu
    }

    private fun buildContentTypesXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">
  <Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>
  <Default Extension="xml" ContentType="application/xml"/>
  <Default Extension="jpg" ContentType="image/jpeg"/>
  <Default Extension="jpeg" ContentType="image/jpeg"/>
  <Default Extension="png" ContentType="image/png"/>
  <Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/>
  <Override PartName="/word/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml"/>
</Types>"""

    private fun buildRootRelsXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
  <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/>
</Relationships>"""

    private fun buildDocumentRelsXml(mediaList: List<EmbeddedMedia>): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
        sb.append("""<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
        mediaList.forEach { media ->
            val target = media.fileName.removePrefix("word/")
            sb.append("""<Relationship Id="${media.relId}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="$target"/>""")
        }
        sb.append("</Relationships>")
        return sb.toString()
    }

    private fun buildStylesXml(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<w:styles xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">
  <w:docDefaults>
    <w:rPrDefault>
      <w:rPr>
        <w:rFonts w:ascii="Arial" w:hAnsi="Arial" w:cs="Arial"/>
        <w:sz w:val="20"/>
        <w:szCs w:val="20"/>
      </w:rPr>
    </w:rPrDefault>
  </w:docDefaults>
  <w:style w:type="paragraph" w:default="1" w:styleId="Normal">
    <w:name w:val="Normal"/>
    <w:pPr><w:spacing w:after="60" w:line="240" w:lineRule="auto"/></w:pPr>
  </w:style>
</w:styles>"""

    private fun buildDocumentXml(
        album: Album,
        items: List<AssetItem>,
        logoMedia: EmbeddedMedia?,
        itemMediaPairs: List<Pair<EmbeddedMedia, EmbeddedMedia>>
    ): String {
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append(
            """<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main" """ +
                """xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships" """ +
                """xmlns:wp="http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing" """ +
                """xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" """ +
                """xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">"""
        )
        sb.append("<w:body>")

        // 1. Institutional Header Block (Borderless 2-col layout if logo exists, else clean text lines)
        val headerLines = album.entityHeader.lines().map { it.trim() }.filter { it.isNotEmpty() }
        if (logoMedia != null) {
            sb.append("""<w:tbl><w:tblPr><w:tblW w:w="10800" w:type="dxa"/><w:tblBorders><w:top w:val="none"/><w:left w:val="none"/><w:bottom w:val="none"/><w:right w:val="none"/><w:insideH w:val="none"/><w:insideV w:val="none"/></w:tblBorders></w:tblPr><w:tblGrid><w:gridCol w:w="1500"/><w:gridCol w:w="9300"/></w:tblGrid><w:tr>""")
            sb.append("""<w:tc><w:tcPr><w:tcW w:w="1500" w:type="dxa"/><w:vAlign w:val="center"/></w:tcPr><w:p><w:jc w:val="center"/>${buildDrawingRun(logoMedia)}</w:p></w:tc>""")
            sb.append("""<w:tc><w:tcPr><w:tcW w:w="9300" w:type="dxa"/><w:vAlign w:val="center"/></w:tcPr>""")
            headerLines.forEach { line ->
                sb.append(buildTextParagraph(line, bold = true, fontSizeHalfPts = 20, spacingAfter = 20))
            }
            sb.append("</w:tc></w:tr></w:tbl>")
        } else {
            headerLines.forEach { line ->
                sb.append(buildTextParagraph(line, bold = true, fontSizeHalfPts = 20, spacingAfter = 20))
            }
        }

        // 2. Date & Location
        if (album.locationDate.isNotBlank()) {
            sb.append(buildTextParagraph(album.locationDate, bold = false, fontSizeHalfPts = 20, spacingBefore = 120, spacingAfter = 100))
        }

        // 3. Document Title (ANEXO 1 ACTA...)
        val resolvedTitle = if (album.actaNumber.isNotBlank() && album.documentTitle.contains("_______")) {
            album.documentTitle.replace("_______", album.actaNumber)
        } else {
            album.documentTitle
        }
        sb.append(buildTextParagraph(resolvedTitle, bold = true, fontSizeHalfPts = 20, justify = true, spacingAfter = 140))

        // 4. Main Photographic Album Table (matching exact columns in user's reference)
        // Total content width = 10800 dxa (Letter 12240 - 2*720 margins)
        val colWidths = listOf(600, 2000, 1800, 3200, 3200)
        sb.append("""<w:tbl><w:tblPr><w:tblW w:w="10800" w:type="dxa"/><w:tblBorders>""")
        sb.append("""<w:top w:val="single" w:sz="6" w:space="0" w:color="1E293B"/>""")
        sb.append("""<w:left w:val="single" w:sz="6" w:space="0" w:color="1E293B"/>""")
        sb.append("""<w:bottom w:val="single" w:sz="6" w:space="0" w:color="1E293B"/>""")
        sb.append("""<w:right w:val="single" w:sz="6" w:space="0" w:color="1E293B"/>""")
        sb.append("""<w:insideH w:val="single" w:sz="6" w:space="0" w:color="1E293B"/>""")
        sb.append("""<w:insideV w:val="single" w:sz="6" w:space="0" w:color="1E293B"/>""")
        sb.append("""</w:tblBorders><w:tblCellMar><w:top w:w="80" w:type="dxa"/><w:left w:w="80" w:type="dxa"/><w:bottom w:w="80" w:type="dxa"/><w:right w:w="80" w:type="dxa"/></w:tblCellMar></w:tblPr>""")
        sb.append("<w:tblGrid>")
        colWidths.forEach { w -> sb.append("""<w:gridCol w:w="$w"/>""") }
        sb.append("</w:tblGrid>")

        // Repeating Header Row (<w:tblHeader/>)
        val headers = listOf(
            "No.",
            "DENOMINACIÓN DEL ACTIVO FIJO",
            "NÚMERO DE SERIE",
            "FOTO NÚMERO DE INVENTARIO",
            "FOTO ACTIVO FIJO"
        )
        sb.append("<w:tr><w:trPr><w:tblHeader/><w:cantSplit/></w:trPr>")
        headers.forEachIndexed { colIdx, title ->
            sb.append(
                """<w:tc><w:tcPr><w:tcW w:w="${colWidths[colIdx]}" w:type="dxa"/>""" +
                    """<w:shd w:val="clear" w:color="auto" w:fill="D6DCE5"/>""" +
                    """<w:vAlign w:val="center"/></w:tcPr>""" +
                    buildTextParagraph(title, bold = true, fontSizeHalfPts = 18, align = "center", spacingAfter = 0) +
                    "</w:tc>"
            )
        }
        sb.append("</w:tr>")

        // Item rows
        items.forEachIndexed { idx, item ->
            val (invMedia, actMedia) = itemMediaPairs[idx]
            sb.append("<w:tr><w:trPr><w:cantSplit/></w:trPr>")

            // Col 1: No.
            sb.append(buildCenteredCell(colWidths[0], item.orderIndex.toString(), bold = false, fontSizeHalfPts = 18))
            // Col 2: DENOMINACIÓN DEL ACTIVO FIJO
            sb.append(buildCenteredCell(colWidths[1], item.assetName, bold = true, fontSizeHalfPts = 18))
            // Col 3: NÚMERO DE SERIE
            sb.append(buildCenteredCell(colWidths[2], item.serialNumber, bold = false, fontSizeHalfPts = 17))
            // Col 4: FOTO NÚMERO DE INVENTARIO
            sb.append(
                """<w:tc><w:tcPr><w:tcW w:w="${colWidths[3]}" w:type="dxa"/><w:vAlign w:val="center"/></w:tcPr>""" +
                    """<w:p><w:pPr><w:jc w:val="center"/><w:spacing w:after="0"/></w:pPr>${buildDrawingRun(invMedia)}</w:p></w:tc>"""
            )
            // Col 5: FOTO ACTIVO FIJO
            sb.append(
                """<w:tc><w:tcPr><w:tcW w:w="${colWidths[4]}" w:type="dxa"/><w:vAlign w:val="center"/></w:tcPr>""" +
                    """<w:p><w:pPr><w:jc w:val="center"/><w:spacing w:after="0"/></w:pPr>${buildDrawingRun(actMedia)}</w:p></w:tc>"""
            )

            sb.append("</w:tr>")
        }
        sb.append("</w:tbl>")

        // 5. Automated Detailed Technical Summary Section (on a new page)
        sb.append("""<w:p><w:r><w:br w:type="page"/></w:r></w:p>""")
        sb.append(buildTextParagraph("REPORTE TÉCNICO DETALLADO DE ELEMENTOS DE BAJA", bold = true, fontSizeHalfPts = 24, align = "center", spacingAfter = 140))

        val generatedDate = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.forLanguageTag("es-CO")).format(Date())
        sb.append(buildTextParagraph("Acta / Referencia: ${album.actaNumber.ifBlank { "Sin número asignado" }}", bold = false, fontSizeHalfPts = 20, spacingAfter = 40))
        sb.append(buildTextParagraph("Unidad / Bodega: ${album.warehouseUnit.ifBlank { "No especificada" }}", bold = false, fontSizeHalfPts = 20, spacingAfter = 40))
        sb.append(buildTextParagraph("Responsable: ${album.responsibleOfficer.ifBlank { "No especificado" }}", bold = false, fontSizeHalfPts = 20, spacingAfter = 40))
        sb.append(buildTextParagraph("Total de Activos Fijos Registrados: ${items.size}", bold = true, fontSizeHalfPts = 20, spacingAfter = 40))
        sb.append(buildTextParagraph("Fecha de generación automática: $generatedDate", bold = false, fontSizeHalfPts = 18, spacingAfter = 160))

        // Summary by Denominación and Condition State
        sb.append(buildTextParagraph("1. Consolidado por Denominación y Estado Técnico", bold = true, fontSizeHalfPts = 20, spacingAfter = 80))
        val byCondition = ConditionState.entries.map { state ->
            state.label to items.count { it.conditionEnum == state }
        }
        val condWidths = listOf(5400, 5400)
        sb.append("""<w:tbl><w:tblPr><w:tblW w:w="10800" w:type="dxa"/><w:tblBorders><w:top w:val="single" w:sz="4" w:color="334155"/><w:left w:val="single" w:sz="4" w:color="334155"/><w:bottom w:val="single" w:sz="4" w:color="334155"/><w:right w:val="single" w:sz="4" w:color="334155"/><w:insideH w:val="single" w:sz="4" w:color="334155"/><w:insideV w:val="single" w:sz="4" w:color="334155"/></w:tblBorders></w:tblPr><w:tblGrid><w:gridCol w:w="5400"/><w:gridCol w:w="5400"/></w:tblGrid>""")
        sb.append("<w:tr>")
        sb.append(buildShadedCell(condWidths[0], "ESTADO TÉCNICO", "D6DCE5", bold = true))
        sb.append(buildShadedCell(condWidths[1], "CANTIDAD", "D6DCE5", bold = true))
        sb.append("</w:tr>")
        byCondition.forEach { (label, count) ->
            sb.append("<w:tr>")
            sb.append(buildCenteredCell(condWidths[0], label, bold = false, fontSizeHalfPts = 18))
            sb.append(buildCenteredCell(condWidths[1], count.toString(), bold = true, fontSizeHalfPts = 18))
            sb.append("</w:tr>")
        }
        sb.append("</w:tbl>")

        // Detailed technical inventory list
        sb.append(buildTextParagraph("2. Detalle Técnico Individual", bold = true, fontSizeHalfPts = 20, spacingBefore = 180, spacingAfter = 80))
        val detWidths = listOf(600, 1800, 1800, 1600, 1500, 3500)
        sb.append("""<w:tbl><w:tblPr><w:tblW w:w="10800" w:type="dxa"/><w:tblBorders><w:top w:val="single" w:sz="4" w:color="334155"/><w:left w:val="single" w:sz="4" w:color="334155"/><w:bottom w:val="single" w:sz="4" w:color="334155"/><w:right w:val="single" w:sz="4" w:color="334155"/><w:insideH w:val="single" w:sz="4" w:color="334155"/><w:insideV w:val="single" w:sz="4" w:color="334155"/></w:tblBorders></w:tblPr><w:tblGrid>""")
        detWidths.forEach { sb.append("""<w:gridCol w:w="$it"/>""") }
        sb.append("</w:tblGrid><w:tr><w:trPr><w:tblHeader/></w:trPr>")
        listOf("No.", "ACTIVO", "SERIE", "MARCA / MOD.", "ESTADO", "OBSERVACIONES").forEachIndexed { i, h ->
            sb.append(buildShadedCell(detWidths[i], h, "D6DCE5", bold = true))
        }
        sb.append("</w:tr>")
        items.forEach { item ->
            sb.append("<w:tr><w:trPr><w:cantSplit/></w:trPr>")
            sb.append(buildCenteredCell(detWidths[0], item.orderIndex.toString(), false, 16))
            sb.append(buildCenteredCell(detWidths[1], item.assetName, true, 16))
            sb.append(buildCenteredCell(detWidths[2], item.serialNumber, false, 16))
            sb.append(buildCenteredCell(detWidths[3], item.brandModel.ifBlank { "N/A" }, false, 16))
            sb.append(buildCenteredCell(detWidths[4], item.conditionEnum.label, false, 16))
            sb.append(buildCenteredCell(detWidths[5], item.observations.ifBlank { "Sin observaciones adicionales" }, false, 16))
            sb.append("</w:tr>")
        }
        sb.append("</w:tbl>")

        // Page setup (Letter size with 0.5" margins)
        sb.append(
            """<w:sectPr><w:pgSz w:w="12240" w:h="15840"/>""" +
                """<w:pgMar w:top="720" w:right="720" w:bottom="720" w:left="720" w:header="360" w:footer="360" w:gutter="0"/></w:sectPr>"""
        )
        sb.append("</w:body></w:document>")
        return sb.toString()
    }

    private fun buildTextParagraph(
        text: String,
        bold: Boolean,
        fontSizeHalfPts: Int,
        align: String = "left",
        justify: Boolean = false,
        spacingBefore: Int = 0,
        spacingAfter: Int = 40
    ): String {
        val jcVal = if (justify) "both" else align
        val boldTag = if (bold) "<w:b/><w:bCs/>" else ""
        return """<w:p><w:pPr><w:jc w:val="$jcVal"/><w:spacing w:before="$spacingBefore" w:after="$spacingAfter"/></w:pPr>""" +
            """<w:r><w:rPr>$boldTag<w:sz w:val="$fontSizeHalfPts"/><w:szCs w:val="$fontSizeHalfPts"/></w:rPr>""" +
            """<w:t xml:space="preserve">${escapeXml(text)}</w:t></w:r></w:p>"""
    }

    private fun buildCenteredCell(
        widthDxa: Int,
        text: String,
        bold: Boolean,
        fontSizeHalfPts: Int
    ): String = """<w:tc><w:tcPr><w:tcW w:w="$widthDxa" w:type="dxa"/><w:vAlign w:val="center"/></w:tcPr>""" +
        buildTextParagraph(text, bold = bold, fontSizeHalfPts = fontSizeHalfPts, align = "center", spacingAfter = 0) +
        "</w:tc>"

    private fun buildShadedCell(
        widthDxa: Int,
        text: String,
        fillHex: String,
        bold: Boolean
    ): String = """<w:tc><w:tcPr><w:tcW w:w="$widthDxa" w:type="dxa"/><w:shd w:val="clear" w:color="auto" w:fill="$fillHex"/><w:vAlign w:val="center"/></w:tcPr>""" +
        buildTextParagraph(text, bold = bold, fontSizeHalfPts = 17, align = "center", spacingAfter = 0) +
        "</w:tc>"

    private fun buildDrawingRun(media: EmbeddedMedia): String =
        """<w:r><w:drawing><wp:inline distT="0" distB="0" distL="0" distR="0">""" +
            """<wp:extent cx="${media.widthEmu}" cy="${media.heightEmu}"/>""" +
            """<wp:effectExtent l="0" t="0" r="0" b="0"/>""" +
            """<wp:docPr id="${media.docPrId}" name="img_${media.docPrId}"/>""" +
            """<wp:cNvGraphicFramePr><a:graphicFrameLocks xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" noChangeAspect="1"/></wp:cNvGraphicFramePr>""" +
            """<a:graphic xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main">""" +
            """<a:graphicData uri="http://schemas.openxmlformats.org/drawingml/2006/picture">""" +
            """<pic:pic xmlns:pic="http://schemas.openxmlformats.org/drawingml/2006/picture">""" +
            """<pic:nvPicPr><pic:cNvPr id="${media.docPrId}" name="pic_${media.docPrId}"/><pic:cNvPicPr/></pic:nvPicPr>""" +
            """<pic:blipFill><a:blip r:embed="${media.relId}"/><a:stretch><a:fillRect/></a:stretch></pic:blipFill>""" +
            """<pic:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="${media.widthEmu}" cy="${media.heightEmu}"/></a:xfrm>""" +
            """<a:prstGeom prst="rect"><a:avLst/></a:prstGeom></pic:spPr>""" +
            """</pic:pic></a:graphicData></a:graphic></wp:inline></w:drawing></w:r>"""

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
