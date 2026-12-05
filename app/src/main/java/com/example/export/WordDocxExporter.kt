package com.example.export

import android.content.Context
import com.example.data.model.Album
import com.example.data.model.AssetItem
import com.example.data.model.ConditionState
import com.example.data.model.INSTRUCTIVO_006_STEPS
import com.example.data.model.SecureWipeMethod
import com.example.util.PhotoStorageManager
import com.example.util.ResolvedImageData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.text.NumberFormat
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

    private fun formatCurrencyCo(value: Double): String {
        val nf = NumberFormat.getNumberInstance(Locale.forLanguageTag("es-CO")).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
        return "$${nf.format(value)}"
    }

    private fun formatNumberCo(value: Double): String {
        val nf = NumberFormat.getNumberInstance(Locale.forLanguageTag("es-CO")).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
        return nf.format(value)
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

        // =========================================================================
        // SECCIÓN 1: ANEXO 1 ACTA DE EVALUACIÓN TÉCNICA - ÁLBUM FOTOGRÁFICO (Pág. 6)
        // =========================================================================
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

        if (album.locationDate.isNotBlank()) {
            sb.append(buildTextParagraph(album.locationDate, bold = false, fontSizeHalfPts = 20, spacingBefore = 120, spacingAfter = 100))
        }

        val resolvedTitle = if (album.actaNumber.isNotBlank() && album.documentTitle.contains("_______")) {
            album.documentTitle.replace("_______", album.actaNumber)
        } else {
            album.documentTitle
        }
        sb.append(buildTextParagraph(resolvedTitle, bold = true, fontSizeHalfPts = 20, justify = true, spacingAfter = 140))

        // Tabla 5 columnas exactas del Álbum Fotográfico (Anexo 1 pág. 6)
        val colWidths = listOf(600, 2000, 1800, 3200, 3200)
        sb.append(tableStartXml(colWidths))
        sb.append("<w:tr><w:trPr><w:tblHeader/><w:cantSplit/></w:trPr>")
        listOf(
            "No.",
            "DENOMINACIÓN DEL ACTIVO FIJO",
            "NÚMERO DE SERIE",
            "FOTO NÚMERO DE INVENTARIO",
            "FOTO ACTIVO FIJO"
        ).forEachIndexed { colIdx, title ->
            sb.append(buildShadedCell(colWidths[colIdx], title, "D6DCE5", bold = true))
        }
        sb.append("</w:tr>")

        items.forEachIndexed { idx, item ->
            val (invMedia, actMedia) = itemMediaPairs[idx]
            sb.append("<w:tr><w:trPr><w:cantSplit/></w:trPr>")
            sb.append(buildCenteredCell(colWidths[0], item.orderIndex.toString(), bold = false, fontSizeHalfPts = 18))
            sb.append(buildCenteredCell(colWidths[1], item.assetName, bold = true, fontSizeHalfPts = 18))
            sb.append(buildCenteredCell(colWidths[2], item.serialNumber, bold = false, fontSizeHalfPts = 17))
            sb.append(
                """<w:tc><w:tcPr><w:tcW w:w="${colWidths[3]}" w:type="dxa"/><w:vAlign w:val="center"/></w:tcPr>""" +
                    """<w:p><w:pPr><w:jc w:val="center"/><w:spacing w:after="0"/></w:pPr>${buildDrawingRun(invMedia)}</w:p></w:tc>"""
            )
            sb.append(
                """<w:tc><w:tcPr><w:tcW w:w="${colWidths[4]}" w:type="dxa"/><w:vAlign w:val="center"/></w:tcPr>""" +
                    """<w:p><w:pPr><w:jc w:val="center"/><w:spacing w:after="0"/></w:pPr>${buildDrawingRun(actMedia)}</w:p></w:tc>"""
            )
            sb.append("</w:tr>")
        }
        sb.append("</w:tbl>")

        sb.append(
            buildSignatureBlock(
                listOf(
                    (album.guticChief.ifBlank { "___________________________" }) to "Jefe / Responsable GUTIC",
                    (album.warehouseKeeper.ifBlank { "___________________________" }) to "Almacenista GUTIC o de Intendencia",
                    (album.responsibleOfficer.ifBlank { "___________________________" }) to "Técnico / Responsable TIC"
                )
            )
        )

        // =========================================================================
        // SECCIÓN 2: NUMERAL 4 - ACTA ELECTRÓNICA CONSOLIDADA (Pág. 5 Instructivo 006)
        // =========================================================================
        sb.append("""<w:p><w:r><w:br w:type="page"/></w:r></w:p>""")
        sb.append(buildTextParagraph("ACTA ELECTRÓNICA CONSOLIDADA - EVALUACIÓN TÉCNICA (INSTRUCTIVO 006 NUM. 4)", bold = true, fontSizeHalfPts = 22, align = "center", spacingAfter = 100))
        val unitLabel = album.warehouseUnit.ifBlank { "almacén del Grupo de Tecnologías de la Información y las Comunicaciones" }
        sb.append(
            buildTextParagraph(
                "OBJETO: Verificación y evaluación técnica de un material eléctrico y electrónico inservible y obsoleto que se encuentra en $unitLabel.",
                bold = false,
                fontSizeHalfPts = 19,
                justify = true,
                spacingAfter = 120
            )
        )

        val num4Widths = listOf(550, 1400, 1900, 2450, 1550, 1450, 1500)
        sb.append(tableStartXml(num4Widths))
        sb.append("<w:tr><w:trPr><w:tblHeader/><w:cantSplit/></w:trPr>")
        listOf(
            "No.",
            "ACTIVO FIJO",
            "DENOMINACIÓN DEL ACTIVO FIJO",
            "DESCRIPCIÓN ADICIONAL - ACCESORIOS",
            "No. SERIE",
            "No. INVENTARIO",
            "VALOR CONTABLE"
        ).forEachIndexed { idx, title ->
            sb.append(buildShadedCell(num4Widths[idx], title, "D6DCE5", bold = true))
        }
        sb.append("</w:tr>")

        var totalBookValue = 0.0
        var totalAcqValue = 0.0
        items.forEach { item ->
            totalBookValue += item.bookValue
            totalAcqValue += item.acquisitionValue
            val extraDesc = buildString {
                if (item.brandModel.isNotBlank()) append(item.brandModel)
                if (item.accessoriesDescription.isNotBlank()) {
                    if (isNotEmpty()) append(" - ")
                    append(item.accessoriesDescription)
                }
                if (isEmpty()) append("-")
            }
            sb.append("<w:tr><w:trPr><w:cantSplit/></w:trPr>")
            sb.append(buildCenteredCell(num4Widths[0], item.orderIndex.toString(), false, 16))
            sb.append(buildCenteredCell(num4Widths[1], item.fixedAssetCode.ifBlank { "-" }, false, 16))
            sb.append(buildCenteredCell(num4Widths[2], item.assetName, true, 16))
            sb.append(buildCenteredCell(num4Widths[3], extraDesc, false, 15))
            sb.append(buildCenteredCell(num4Widths[4], item.serialNumber, false, 15))
            sb.append(buildCenteredCell(num4Widths[5], item.inventoryPlate.ifBlank { "-" }, false, 15))
            sb.append(buildCenteredCell(num4Widths[6], formatCurrencyCo(item.bookValue), false, 16))
            sb.append("</w:tr>")
        }
        sb.append("<w:tr><w:trPr><w:cantSplit/></w:trPr>")
        sb.append("""<w:tc><w:tcPr><w:tcW w:w="${num4Widths.take(6).sum()}" w:type="dxa"/><w:gridSpan w:val="6"/><w:shd w:val="clear" w:color="auto" w:fill="F1F5F9"/><w:vAlign w:val="center"/></w:tcPr>""" +
            buildTextParagraph("TOTAL", bold = true, fontSizeHalfPts = 17, align = "right", spacingAfter = 0) +
            "</w:tc>")
        sb.append(buildShadedCell(num4Widths[6], formatCurrencyCo(totalBookValue), "F1F5F9", bold = true))
        sb.append("</w:tr></w:tbl>")

        sb.append(
            buildSignatureBlock(
                listOf(
                    (album.guticChief.ifBlank { "___________________________" }) to "Jefe GUTIC",
                    (album.warehouseKeeper.ifBlank { "___________________________" }) to "Almacenista GUTIC o Intendencia",
                    (album.responsibleOfficer.ifBlank { "___________________________" }) to "Técnico o Responsable TIC"
                )
            )
        )

        // =========================================================================
        // SECCIÓN 3: NUMERAL 6 - LISTADO DE BIENES SAP - SILOG (Resolución 1DS-RS-0001)
        // =========================================================================
        sb.append("""<w:p><w:r><w:br w:type="page"/></w:r></w:p>""")
        sb.append(buildTextParagraph("LISTADO DE BIENES - RESOLUCIÓN DE BAJA (FORMATO 1DS-RS-0001 / NUM. 6)", bold = true, fontSizeHalfPts = 22, align = "center", spacingAfter = 80))
        val sapDateLabel = album.sapReportDate.ifBlank { album.locationDate.ifBlank { "día/mes/año" } }

        val num6Widths = listOf(600, 2600, 2000, 1900, 1850, 1850)
        sb.append(tableStartXml(num6Widths))
        sb.append("<w:tr><w:trPr><w:cantSplit/></w:trPr>")
        sb.append(
            """<w:tc><w:tcPr><w:tcW w:w="10800" w:type="dxa"/><w:gridSpan w:val="6"/><w:shd w:val="clear" w:color="auto" w:fill="CBD5E1"/><w:vAlign w:val="center"/></w:tcPr>""" +
                buildTextParagraph("REPORTE DE INVENTARIO DEL SISTEMA SAP - SILOG del $sapDateLabel", bold = true, fontSizeHalfPts = 18, align = "center", spacingAfter = 0) +
                "</w:tc>"
        )
        sb.append("</w:tr>")
        sb.append("<w:tr><w:trPr><w:tblHeader/><w:cantSplit/></w:trPr>")
        listOf(
            "No.",
            "DENOMINACIÓN",
            "NÚMERO DE SERIE",
            "NÚMERO DE INVENTARIO",
            "VALOR ADQUISICIÓN",
            "VALOR CONTABLE"
        ).forEachIndexed { idx, title ->
            sb.append(buildShadedCell(num6Widths[idx], title, "D6DCE5", bold = true))
        }
        sb.append("</w:tr>")
        items.forEach { item ->
            sb.append("<w:tr><w:trPr><w:cantSplit/></w:trPr>")
            sb.append(buildCenteredCell(num6Widths[0], item.orderIndex.toString(), false, 16))
            sb.append(buildCenteredCell(num6Widths[1], item.assetName, true, 16))
            sb.append(buildCenteredCell(num6Widths[2], item.serialNumber, false, 16))
            sb.append(buildCenteredCell(num6Widths[3], item.inventoryPlate.ifBlank { "-" }, false, 16))
            sb.append(buildCenteredCell(num6Widths[4], formatNumberCo(item.acquisitionValue), false, 16))
            sb.append(buildCenteredCell(num6Widths[5], formatNumberCo(item.bookValue), false, 16))
            sb.append("</w:tr>")
        }
        sb.append("<w:tr><w:trPr><w:cantSplit/></w:trPr>")
        sb.append(
            """<w:tc><w:tcPr><w:tcW w:w="${num6Widths.take(4).sum()}" w:type="dxa"/><w:gridSpan w:val="4"/><w:shd w:val="clear" w:color="auto" w:fill="F1F5F9"/><w:vAlign w:val="center"/></w:tcPr>""" +
                buildTextParagraph("VALOR TOTAL", bold = true, fontSizeHalfPts = 17, align = "right", spacingAfter = 0) +
                "</w:tc>"
        )
        sb.append(buildShadedCell(num6Widths[4], formatNumberCo(totalAcqValue), "F1F5F9", bold = true))
        sb.append(buildShadedCell(num6Widths[5], formatNumberCo(totalBookValue), "F1F5F9", bold = true))
        sb.append("</w:tr></w:tbl>")

        // =========================================================================
        // SECCIÓN 4: NUMERAL 12 - ACTA DE ENTREGA DE RAEE A GESTORA AMBIENTAL (Pág. 8-9)
        // =========================================================================
        sb.append("""<w:p><w:r><w:br w:type="page"/></w:r></w:p>""")
        sb.append(buildTextParagraph("ACTA DE ENTREGA DE ELEMENTOS RAEE PARA DISPOSICIÓN FINAL (NUM. 12)", bold = true, fontSizeHalfPts = 22, align = "center", spacingAfter = 100))
        val resText = album.resolutionNumber.ifBlank { "Resolución No. xxxx del día/mes/año" }
        val gestoraText = album.environmentalManager.ifBlank { "(nombre completo de empresa Gestora Ambiental)" }
        sb.append(
            buildTextParagraph(
                "OBJETO: Que trata de la entrega de bienes inservibles para disposición final, autorizados mediante $resText, pertenecientes a los inventarios de la Unidad Policial, con el fin de dar trámite para disposición final a dichos bienes, según acuerdo de cooperación o contrato celebrado entre la Policía Nacional y $gestoraText, teniendo en cuenta la Resolución No. 05884 del 27/12/2019.",
                bold = false,
                fontSizeHalfPts = 18,
                justify = true,
                spacingAfter = 120
            )
        )

        val num12Widths = listOf(650, 3150, 2400, 2300, 2300)
        sb.append(tableStartXml(num12Widths))
        sb.append("<w:tr><w:trPr><w:tblHeader/><w:cantSplit/></w:trPr>")
        listOf("No.", "DENOMINACIÓN", "No. SERIE", "No. INVENTARIO", "VALOR DE ADQUISICIÓN").forEachIndexed { idx, title ->
            sb.append(buildShadedCell(num12Widths[idx], title, "D6DCE5", bold = true))
        }
        sb.append("</w:tr>")
        items.forEach { item ->
            sb.append("<w:tr><w:trPr><w:cantSplit/></w:trPr>")
            sb.append(buildCenteredCell(num12Widths[0], item.orderIndex.toString(), false, 16))
            sb.append(buildCenteredCell(num12Widths[1], item.assetName, true, 16))
            sb.append(buildCenteredCell(num12Widths[2], item.serialNumber, false, 16))
            sb.append(buildCenteredCell(num12Widths[3], item.inventoryPlate.ifBlank { "-" }, false, 16))
            sb.append(buildCenteredCell(num12Widths[4], formatCurrencyCo(item.acquisitionValue), false, 16))
            sb.append("</w:tr>")
        }
        sb.append("<w:tr><w:trPr><w:cantSplit/></w:trPr>")
        sb.append(
            """<w:tc><w:tcPr><w:tcW w:w="${num12Widths.take(4).sum()}" w:type="dxa"/><w:gridSpan w:val="4"/><w:shd w:val="clear" w:color="auto" w:fill="F1F5F9"/><w:vAlign w:val="center"/></w:tcPr>""" +
                buildTextParagraph("TOTAL VALOR ADQUISICIÓN", bold = true, fontSizeHalfPts = 17, align = "right", spacingAfter = 0) +
                "</w:tc>"
        )
        sb.append(buildShadedCell(num12Widths[4], formatCurrencyCo(totalAcqValue), "F1F5F9", bold = true))
        sb.append("</w:tr></w:tbl>")

        sb.append(
            buildSignatureBlock(
                listOf(
                    (album.warehouseKeeper.ifBlank { "___________________________" }) to "Almacenista GUTIC o Intendencia",
                    (album.responsibleOfficer.ifBlank { "___________________________" }) to "Técnico TIC / Gestor Ambiental",
                    gestoraText to "Empresa Gestora Ambiental RAEE"
                )
            )
        )

        // =========================================================================
        // SECCIÓN 5: REPORTE TÉCNICO DETALLADO, BORRADO SEGURO Y CHECKLIST INSTRUCTIVO 006
        // =========================================================================
        sb.append("""<w:p><w:r><w:br w:type="page"/></w:r></w:p>""")
        sb.append(buildTextParagraph("REPORTE TÉCNICO DETALLADO, BORRADO SEGURO Y CUMPLIMIENTO INSTRUCTIVO 006", bold = true, fontSizeHalfPts = 22, align = "center", spacingAfter = 140))

        val generatedDate = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.forLanguageTag("es-CO")).format(Date())
        sb.append(buildTextParagraph("Acta / Referencia: ${album.actaNumber.ifBlank { "Sin número asignado" }}", bold = false, fontSizeHalfPts = 19, spacingAfter = 35))
        sb.append(buildTextParagraph("Resolución de Baja: ${album.resolutionNumber.ifBlank { "Pendiente" }}", bold = false, fontSizeHalfPts = 19, spacingAfter = 35))
        sb.append(buildTextParagraph("Unidad / Bodega: ${album.warehouseUnit.ifBlank { "No especificada" }}", bold = false, fontSizeHalfPts = 19, spacingAfter = 35))
        sb.append(buildTextParagraph("Total de Activos Fijos Registrados: ${items.size} | Valor Contable: ${formatCurrencyCo(totalBookValue)} | Valor Adquisición: ${formatCurrencyCo(totalAcqValue)}", bold = true, fontSizeHalfPts = 19, spacingAfter = 35))
        sb.append(buildTextParagraph("Fecha de generación automática: $generatedDate", bold = false, fontSizeHalfPts = 18, spacingAfter = 140))

        // 5.1 Consolidado por estado técnico
        sb.append(buildTextParagraph("1. Consolidado por Estado Técnico", bold = true, fontSizeHalfPts = 20, spacingAfter = 80))
        val condWidths = listOf(5400, 5400)
        sb.append(tableStartXml(condWidths))
        sb.append("<w:tr>")
        sb.append(buildShadedCell(condWidths[0], "ESTADO TÉCNICO", "D6DCE5", bold = true))
        sb.append(buildShadedCell(condWidths[1], "CANTIDAD", "D6DCE5", bold = true))
        sb.append("</w:tr>")
        ConditionState.entries.forEach { state ->
            val count = items.count { it.conditionEnum == state }
            sb.append("<w:tr>")
            sb.append(buildCenteredCell(condWidths[0], state.label, bold = false, fontSizeHalfPts = 18))
            sb.append(buildCenteredCell(condWidths[1], count.toString(), bold = true, fontSizeHalfPts = 18))
            sb.append("</w:tr>")
        }
        sb.append("</w:tbl>")

        // 5.2 Borrado Seguro (1DT-FR-0008 / 1DT-FR-0009) y Detalle Técnico
        sb.append(buildTextParagraph("2. Detalle Técnico y Borrado Seguro de Información (1DT-FR-0008 / 1DT-FR-0009)", bold = true, fontSizeHalfPts = 20, spacingBefore = 160, spacingAfter = 80))
        val detWidths = listOf(500, 1700, 1600, 1900, 1500, 1400, 2200)
        sb.append(tableStartXml(detWidths))
        sb.append("<w:tr><w:trPr><w:tblHeader/></w:trPr>")
        listOf("No.", "ACTIVO", "SERIE EQUIPO", "BORRADO SEGURO", "SERIAL DISCO", "ESTADO", "OBSERVACIONES").forEachIndexed { i, h ->
            sb.append(buildShadedCell(detWidths[i], h, "D6DCE5", bold = true))
        }
        sb.append("</w:tr>")
        items.forEach { item ->
            sb.append("<w:tr><w:trPr><w:cantSplit/></w:trPr>")
            sb.append(buildCenteredCell(detWidths[0], item.orderIndex.toString(), false, 15))
            sb.append(buildCenteredCell(detWidths[1], item.assetName, true, 15))
            sb.append(buildCenteredCell(detWidths[2], item.serialNumber, false, 15))
            sb.append(buildCenteredCell(detWidths[3], item.wipeMethodEnum.label, false, 15))
            sb.append(buildCenteredCell(detWidths[4], item.storageMediumSerial.ifBlank { "-" }, false, 15))
            sb.append(buildCenteredCell(detWidths[5], item.conditionEnum.label, false, 15))
            sb.append(buildCenteredCell(detWidths[6], item.observations.ifBlank { "Sin observaciones" }, false, 15))
            sb.append("</w:tr>")
        }
        sb.append("</w:tbl>")

        // 5.3 Lista de Chequeo de los 13 Documentos Obligatorios (Anexo 2 Instructivo 006)
        val completedSteps = album.completedStepsSet()
        sb.append(buildTextParagraph("3. Verificación de los 13 Documentos Obligatorios (Instructivo 006 OFTIC - GUSAP - 14.7)", bold = true, fontSizeHalfPts = 20, spacingBefore = 160, spacingAfter = 80))
        val chkWidths = listOf(600, 2300, 6100, 1800)
        sb.append(tableStartXml(chkWidths))
        sb.append("<w:tr><w:trPr><w:tblHeader/></w:trPr>")
        listOf("No.", "FORMATO / SOPORTE", "DESCRIPCIÓN DEL REQUISITO", "ESTADO").forEachIndexed { i, h ->
            sb.append(buildShadedCell(chkWidths[i], h, "D6DCE5", bold = true))
        }
        sb.append("</w:tr>")
        INSTRUCTIVO_006_STEPS.forEach { step ->
            val done = completedSteps.contains(step.number)
            sb.append("<w:tr><w:trPr><w:cantSplit/></w:trPr>")
            sb.append(buildCenteredCell(chkWidths[0], step.number.toString(), false, 15))
            sb.append(buildCenteredCell(chkWidths[1], step.code, true, 15))
            sb.append(buildCenteredCell(chkWidths[2], step.title, false, 15))
            sb.append(buildShadedCell(chkWidths[3], if (done) "COMPLETO" else "PENDIENTE", if (done) "DCFCE7" else "FEF3C7", bold = true))
            sb.append("</w:tr>")
        }
        sb.append("</w:tbl>")

        sb.append(
            """<w:sectPr><w:pgSz w:w="12240" w:h="15840"/>""" +
                """<w:pgMar w:top="720" w:right="720" w:bottom="720" w:left="720" w:header="360" w:footer="360" w:gutter="0"/></w:sectPr>"""
        )
        sb.append("</w:body></w:document>")
        return sb.toString()
    }

    private fun tableStartXml(colWidths: List<Int>): String {
        val sb = StringBuilder()
        sb.append("""<w:tbl><w:tblPr><w:tblW w:w="10800" w:type="dxa"/><w:tblBorders>""")
        sb.append("""<w:top w:val="single" w:sz="6" w:space="0" w:color="1E293B"/>""")
        sb.append("""<w:left w:val="single" w:sz="6" w:space="0" w:color="1E293B"/>""")
        sb.append("""<w:bottom w:val="single" w:sz="6" w:space="0" w:color="1E293B"/>""")
        sb.append("""<w:right w:val="single" w:sz="6" w:space="0" w:color="1E293B"/>""")
        sb.append("""<w:insideH w:val="single" w:sz="6" w:space="0" w:color="1E293B"/>""")
        sb.append("""<w:insideV w:val="single" w:sz="6" w:space="0" w:color="1E293B"/>""")
        sb.append("""</w:tblBorders><w:tblCellMar><w:top w:w="70" w:type="dxa"/><w:left w:w="70" w:type="dxa"/><w:bottom w:w="70" w:type="dxa"/><w:right w:w="70" w:type="dxa"/></w:tblCellMar></w:tblPr>""")
        sb.append("<w:tblGrid>")
        colWidths.forEach { w -> sb.append("""<w:gridCol w:w="$w"/>""") }
        sb.append("</w:tblGrid>")
        return sb.toString()
    }

    private fun buildSignatureBlock(signatories: List<Pair<String, String>>): String {
        val count = signatories.size.coerceAtLeast(1)
        val colW = 10800 / count
        val sb = StringBuilder()
        sb.append(buildTextParagraph(" ", bold = false, fontSizeHalfPts = 14, spacingBefore = 140, spacingAfter = 40))
        sb.append("""<w:tbl><w:tblPr><w:tblW w:w="10800" w:type="dxa"/><w:tblBorders><w:top w:val="none"/><w:left w:val="none"/><w:bottom w:val="none"/><w:right w:val="none"/><w:insideH w:val="none"/><w:insideV w:val="none"/></w:tblBorders></w:tblPr><w:tblGrid>""")
        repeat(count) { sb.append("""<w:gridCol w:w="$colW"/>""") }
        sb.append("</w:tblGrid><w:tr><w:trPr><w:cantSplit/></w:trPr>")
        signatories.forEach { (name, role) ->
            sb.append(
                """<w:tc><w:tcPr><w:tcW w:w="$colW" w:type="dxa"/><w:vAlign w:val="bottom"/></w:tcPr>""" +
                    buildTextParagraph("_________________________", bold = false, fontSizeHalfPts = 17, align = "center", spacingBefore = 180, spacingAfter = 20) +
                    buildTextParagraph(name, bold = true, fontSizeHalfPts = 17, align = "center", spacingAfter = 10) +
                    buildTextParagraph(role, bold = false, fontSizeHalfPts = 15, align = "center", spacingAfter = 0) +
                    "</w:tc>"
            )
        }
        sb.append("</w:tr></w:tbl>")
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
        buildTextParagraph(text, bold = bold, fontSizeHalfPts = 16, align = "center", spacingAfter = 0) +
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
