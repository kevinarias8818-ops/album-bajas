package com.example.export

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.example.data.model.Album
import com.example.data.model.ConditionState
import com.example.util.PhotoStorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

data class ParsedRowPreview(
    val orderIndex: Long,
    val fixedAssetCode: String,
    val assetName: String,
    val accessoriesDescription: String,
    val serialNumber: String,
    val inventoryPlate: String,
    val brandModel: String,
    val acquisitionValue: Double,
    val bookValue: Double,
    val costCenter: String,
    val conditionState: ConditionState,
    val observations: String,
    val invMediaEntry: String?,
    val actMediaEntry: String?
)

data class ImportedAlbumInspection(
    val sourceFileName: String,
    val sourceFormat: String,
    val entityHeader: String,
    val locationDate: String,
    val actaNumber: String,
    val documentTitle: String,
    val warehouseUnit: String,
    val rows: List<ParsedRowPreview>,
    val invPhotoCount: Int,
    val actPhotoCount: Int
)

data class ImportedAssetDraft(
    val orderIndex: Long,
    val fixedAssetCode: String,
    val assetName: String,
    val accessoriesDescription: String,
    val serialNumber: String,
    val inventoryPlate: String,
    val brandModel: String,
    val acquisitionValue: Double,
    val bookValue: Double,
    val costCenter: String,
    val conditionState: ConditionState,
    val observations: String,
    val inventoryPhotoLocalPath: String,
    val inventoryPhotoBase64: String,
    val assetPhotoLocalPath: String,
    val assetPhotoBase64: String
)

object ExistingAlbumImporter {

    private enum class ColRole {
        INDEX,
        FIXED_ASSET,
        NAME,
        ACCESSORIES,
        SERIAL,
        PLATE,
        BRAND,
        ACQUISITION_VAL,
        BOOK_VAL,
        COST_CENTER,
        CONDITION,
        OBSERVATIONS,
        PHOTO_INV,
        PHOTO_ACT
    }

    suspend fun inspectAlbumUri(
        context: Context,
        uri: Uri
    ): ImportedAlbumInspection = withContext(Dispatchers.IO) {
        val fileName = resolveDisplayName(context, uri)
        context.contentResolver.openInputStream(uri)?.use { stream ->
            inspectAlbumStream(stream, fileName)
        } ?: throw IllegalArgumentException("No se pudo abrir el archivo seleccionado.")
    }

    suspend fun prepareDraftsFromUri(
        context: Context,
        uri: Uri,
        inspection: ImportedAlbumInspection,
        normalizeForInstructivo: Boolean,
        startingOrderIndex: Long,
        onProgress: (processed: Int, total: Int) -> Unit
    ): List<ImportedAssetDraft> = withContext(Dispatchers.IO) {
        val neededEntries = buildSet {
            inspection.rows.forEach { row ->
                row.invMediaEntry?.let { add(it) }
                row.actMediaEntry?.let { add(it) }
            }
        }

        val tempDir = File(context.cacheDir, "import_tmp_${UUID.randomUUID().toString().take(8)}").apply {
            mkdirs()
        }

        try {
            val extractedFiles = HashMap<String, File>()
            if (neededEntries.isNotEmpty()) {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    ZipInputStream(input).use { zis ->
                        val buffer = ByteArray(16 * 1024)
                        var entry = zis.nextEntry
                        while (entry != null) {
                            val normalizedName = entry.name.trimStart('/')
                            if (!entry.isDirectory && normalizedName in neededEntries) {
                                val outFile = File(tempDir, normalizedName.replace('/', '_'))
                                FileOutputStream(outFile).use { fos ->
                                    var read = zis.read(buffer)
                                    while (read != -1) {
                                        fos.write(buffer, 0, read)
                                        read = zis.read(buffer)
                                    }
                                }
                                extractedFiles[normalizedName] = outFile
                            }
                            zis.closeEntry()
                            entry = zis.nextEntry
                        }
                    }
                }
            }

            val total = inspection.rows.size
            val results = ArrayList<ImportedAssetDraft>(total)
            inspection.rows.forEachIndexed { idx, row ->
                val order = if (normalizeForInstructivo) {
                    startingOrderIndex + idx.toLong()
                } else {
                    row.orderIndex.coerceAtLeast(1L)
                }

                val invProcessed = row.invMediaEntry?.let { entryName ->
                    extractedFiles[entryName]?.let { file ->
                        PhotoStorageManager.importAndCompressFromFile(context, file, "inv")
                    }
                }
                val actProcessed = row.actMediaEntry?.let { entryName ->
                    extractedFiles[entryName]?.let { file ->
                        PhotoStorageManager.importAndCompressFromFile(context, file, "act")
                    }
                }

                val normalizedName = if (normalizeForInstructivo) {
                    normalizeAssetNameForInstructivo(row.assetName)
                } else {
                    row.assetName.trim().uppercase().ifBlank { "ELEMENTO SIN DENOMINACIÓN" }
                }
                val normalizedSerial = cleanSerialValue(row.serialNumber)
                    .ifBlank { "S/N-$order" }

                results.add(
                    ImportedAssetDraft(
                        orderIndex = order,
                        fixedAssetCode = row.fixedAssetCode.trim().uppercase(),
                        assetName = normalizedName,
                        accessoriesDescription = row.accessoriesDescription.trim(),
                        serialNumber = normalizedSerial,
                        inventoryPlate = row.inventoryPlate.trim().uppercase(),
                        brandModel = row.brandModel.trim(),
                        acquisitionValue = row.acquisitionValue,
                        bookValue = row.bookValue,
                        costCenter = row.costCenter.trim().uppercase(),
                        conditionState = row.conditionState,
                        observations = row.observations.trim(),
                        inventoryPhotoLocalPath = invProcessed?.localPath.orEmpty(),
                        inventoryPhotoBase64 = invProcessed?.base64Backup.orEmpty(),
                        assetPhotoLocalPath = actProcessed?.localPath.orEmpty(),
                        assetPhotoBase64 = actProcessed?.base64Backup.orEmpty()
                    )
                )
                onProgress(idx + 1, total)
            }
            results
        } finally {
            tempDir.deleteRecursively()
        }
    }

    internal fun inspectAlbumStream(
        inputStream: InputStream,
        fileName: String
    ): ImportedAlbumInspection {
        val xmlEntries = linkedMapOf<String, ByteArray>()
        val mediaSizes = hashSetOf<String>()

        ZipInputStream(inputStream).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val name = entry.name.trimStart('/')
                if (!entry.isDirectory) {
                    when {
                        name.endsWith(".xml", ignoreCase = true) ||
                            name.endsWith(".rels", ignoreCase = true) -> {
                            xmlEntries[name] = zis.readBytes()
                        }
                        name.startsWith("word/media/", ignoreCase = true) ||
                            name.startsWith("xl/media/", ignoreCase = true) -> {
                            mediaSizes.add(name)
                        }
                    }
                }
                zis.closeEntry()
                entry = zis.nextEntry
            }
        }

        return when {
            xmlEntries.containsKey("word/document.xml") -> parseDocxEntries(fileName, xmlEntries, mediaSizes)
            xmlEntries.keys.any { it.startsWith("xl/worksheets/sheet", ignoreCase = true) } ->
                parseXlsxEntries(fileName, xmlEntries, mediaSizes)
            else -> throw IllegalArgumentException(
                "Formato no compatible. Selecciona un archivo Word (.docx) o Excel (.xlsx)."
            )
        }
    }

    private fun parseDocxEntries(
        fileName: String,
        xmlEntries: Map<String, ByteArray>,
        availableMedia: Set<String>
    ): ImportedAlbumInspection {
        val docRels = xmlEntries["word/_rels/document.xml.rels"]?.let { parseRelationships(it, "word") }.orEmpty()
        val docXml = xmlEntries["word/document.xml"]
            ?: throw IllegalArgumentException("El documento Word no contiene word/document.xml.")
        val doc = parseDom(docXml)
        val body = doc.getElementsByTagName("*").asList().firstOrNull { localTag(it) == "body" }
            ?: throw IllegalArgumentException("No se encontró el cuerpo del documento Word.")

        val topParagraphs = mutableListOf<String>()
        val tableGroups = mutableListOf<Pair<Map<Int, ColRole>, List<ParsedRowPreview>>>()
        var lastPhotoColMap: Map<Int, ColRole>? = null

        val children = body.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            if (node.nodeType != Node.ELEMENT_NODE) continue
            val elem = node as Element
            when (localTag(elem)) {
                "p" -> {
                    val txt = extractWordText(elem).trim()
                    if (txt.isNotEmpty() && tableGroups.isEmpty()) {
                        topParagraphs.add(txt)
                    }
                }
                "tbl" -> {
                    val parsed = parseWordTable(elem, docRels, availableMedia, lastPhotoColMap)
                    if (parsed.second.isNotEmpty()) {
                        tableGroups.add(parsed)
                        if (parsed.first.values.any { it == ColRole.PHOTO_INV || it == ColRole.PHOTO_ACT }) {
                            lastPhotoColMap = parsed.first
                        }
                    } else {
                        // Could be a top institutional header layout table (1 row with text)
                        if (tableGroups.isEmpty()) {
                            val headerText = extractWordText(elem).trim()
                            if (headerText.contains("POLIC", ignoreCase = true) ||
                                headerText.contains("MINISTERIO", ignoreCase = true)
                            ) {
                                topParagraphs.addAll(headerText.lines().map { it.trim() }.filter { it.isNotEmpty() })
                            }
                        }
                    }
                }
            }
        }

        val combinedRows = selectBestDocxRows(tableGroups)
        if (combinedRows.isEmpty()) {
            throw IllegalArgumentException(
                "No se encontraron filas de activos en el documento Word. Verifica que tenga una tabla con los elementos."
            )
        }

        val meta = extractMetadataFromParagraphs(topParagraphs)
        return ImportedAlbumInspection(
            sourceFileName = fileName,
            sourceFormat = "Word (.docx)",
            entityHeader = meta.entityHeader,
            locationDate = meta.locationDate,
            actaNumber = meta.actaNumber,
            documentTitle = meta.documentTitle,
            warehouseUnit = meta.warehouseUnit,
            rows = combinedRows,
            invPhotoCount = combinedRows.count { !it.invMediaEntry.isNullOrBlank() },
            actPhotoCount = combinedRows.count { !it.actMediaEntry.isNullOrBlank() }
        )
    }

    private fun parseWordTable(
        tblElement: Element,
        docRels: Map<String, String>,
        availableMedia: Set<String>,
        inheritedColMap: Map<Int, ColRole>?
    ): Pair<Map<Int, ColRole>, List<ParsedRowPreview>> {
        val trElements = directChildElements(tblElement, "tr")
        if (trElements.isEmpty()) return emptyMap<Int, ColRole>() to emptyList()

        data class RawRow(val cellsText: List<String>, val cellsImages: List<List<String>>)

        val rawRows = trElements.map { tr ->
            val tcs = directChildElements(tr, "tc")
            val texts = mutableListOf<String>()
            val imgs = mutableListOf<List<String>>()
            tcs.forEach { tc ->
                texts.add(extractWordText(tc).trim())
                imgs.add(extractWordCellImageEntries(tc, docRels, availableMedia))
            }
            RawRow(texts, imgs)
        }

        var headerRowIdx = -1
        var colMap = emptyMap<Int, ColRole>()
        for ((idx, row) in rawRows.take(4).withIndex()) {
            val detected = detectHeaderMapping(row.cellsText)
            if (detected.size >= 2 &&
                (detected.containsValue(ColRole.NAME) ||
                    detected.containsValue(ColRole.SERIAL) ||
                    detected.containsValue(ColRole.PHOTO_INV) ||
                    detected.containsValue(ColRole.PHOTO_ACT))
            ) {
                headerRowIdx = idx
                colMap = detected
                break
            }
        }

        // Skip secondary technical summary/checklist tables (e.g. ESTADO TÉCNICO | CANTIDAD)
        if (headerRowIdx >= 0 && rawRows[headerRowIdx].cellsText.size <= 2) {
            return emptyMap<Int, ColRole>() to emptyList()
        }
        if (headerRowIdx >= 0) {
            val joinedHeader = rawRows[headerRowIdx].cellsText.joinToString(" ").uppercase()
            if (joinedHeader.contains("FORMATO / SOPORTE") ||
                joinedHeader.contains("REQUISITO INSTRUCTIVO") ||
                joinedHeader.contains("BORRADO SEGURO") ||
                joinedHeader.contains("ESTADO TÉCNICO") && !joinedHeader.contains("SERIE")
            ) {
                return emptyMap<Int, ColRole>() to emptyList()
            }
        }

        if (colMap.isEmpty()) {
            val sampleColCount = rawRows.maxOfOrNull { it.cellsText.size } ?: 0
            if (sampleColCount < 3) return emptyMap<Int, ColRole>() to emptyList()
            val hasAnyPhotoOrRowNumbers = rawRows.any { r ->
                r.cellsImages.any { it.isNotEmpty() } ||
                    r.cellsText.firstOrNull()?.trim()?.toLongOrNull() != null
            }
            if (!hasAnyPhotoOrRowNumbers) return emptyMap<Int, ColRole>() to emptyList()
            colMap = inheritedColMap ?: inferFallbackColumnMap(sampleColCount)
        }

        val rowsOut = mutableListOf<ParsedRowPreview>()
        for ((rIdx, row) in rawRows.withIndex()) {
            if (rIdx <= headerRowIdx) continue
            val allRowImages = row.cellsImages.flatten()
            val joinedUpper = row.cellsText.joinToString(" ").trim().uppercase()

            // Skip empty, total, signature, or repeated header rows
            if (joinedUpper.isBlank() && allRowImages.isEmpty()) continue
            if (allRowImages.isEmpty() && isTotalOrSignatureRow(joinedUpper, row.cellsText)) continue
            if (detectHeaderMapping(row.cellsText).size >= 3) continue

            val parsed = buildParsedRowFromCells(
                fallbackOrder = (rowsOut.size + 1).toLong(),
                cellsText = row.cellsText,
                cellsImages = row.cellsImages,
                colMap = colMap
            )
            if (parsed != null) rowsOut.add(parsed)
        }

        return colMap to rowsOut
    }

    private fun selectBestDocxRows(
        tableGroups: List<Pair<Map<Int, ColRole>, List<ParsedRowPreview>>>
    ): List<ParsedRowPreview> {
        if (tableGroups.isEmpty()) return emptyList()

        // Separate photo-album tables from supplementary tabular annexes (e.g., Num 4 / Num 6)
        val photoGroups = tableGroups.filter { (colMap, rows) ->
            colMap.containsValue(ColRole.PHOTO_INV) ||
                colMap.containsValue(ColRole.PHOTO_ACT) ||
                rows.any { !it.invMediaEntry.isNullOrBlank() || !it.actMediaEntry.isNullOrBlank() }
        }

        val primaryRows = if (photoGroups.isNotEmpty()) {
            photoGroups.flatMap { it.second }
        } else {
            // Pick the largest single-schema group so we don't duplicate across Num 4 + Num 6 + Num 12
            val largest = tableGroups.maxByOrNull { it.second.size }
            largest?.second.orEmpty()
        }

        // Enrich primary rows with values from any secondary table (e.g. Acta Consolidada / SAP-SILOG)
        val secondaryRows = tableGroups
            .filter { !photoGroups.contains(it) }
            .flatMap { it.second }

        return enrichPrimaryWithSecondary(primaryRows, secondaryRows)
    }

    private fun enrichPrimaryWithSecondary(
        primaryRows: List<ParsedRowPreview>,
        secondaryRows: List<ParsedRowPreview>
    ): List<ParsedRowPreview> {
        if (secondaryRows.isEmpty()) return primaryRows

        val bySerial = secondaryRows
            .filter { it.serialNumber.isNotBlank() }
            .groupBy { cleanSerialValue(it.serialNumber) }
        val byOrder = secondaryRows.groupBy { it.orderIndex }

        return primaryRows.map { row ->
            val matches = buildList {
                val serialKey = cleanSerialValue(row.serialNumber)
                if (serialKey.isNotBlank()) addAll(bySerial[serialKey].orEmpty())
                addAll(byOrder[row.orderIndex].orEmpty())
            }
            if (matches.isEmpty()) {
                row
            } else {
                row.copy(
                    fixedAssetCode = row.fixedAssetCode.ifBlank {
                        matches.firstNotNullOfOrNull { it.fixedAssetCode.takeIf(String::isNotBlank) }.orEmpty()
                    },
                    accessoriesDescription = row.accessoriesDescription.ifBlank {
                        matches.firstNotNullOfOrNull { it.accessoriesDescription.takeIf(String::isNotBlank) }.orEmpty()
                    },
                    inventoryPlate = row.inventoryPlate.ifBlank {
                        matches.firstNotNullOfOrNull { it.inventoryPlate.takeIf(String::isNotBlank) }.orEmpty()
                    },
                    brandModel = row.brandModel.ifBlank {
                        matches.firstNotNullOfOrNull { it.brandModel.takeIf(String::isNotBlank) }.orEmpty()
                    },
                    acquisitionValue = if (row.acquisitionValue > 0.0) {
                        row.acquisitionValue
                    } else {
                        matches.firstOrNull { it.acquisitionValue > 0.0 }?.acquisitionValue ?: 0.0
                    },
                    bookValue = if (row.bookValue > 0.0) {
                        row.bookValue
                    } else {
                        matches.firstOrNull { it.bookValue > 0.0 }?.bookValue ?: 0.0
                    },
                    costCenter = row.costCenter.ifBlank {
                        matches.firstNotNullOfOrNull { it.costCenter.takeIf(String::isNotBlank) }.orEmpty()
                    },
                    observations = row.observations.ifBlank {
                        matches.firstNotNullOfOrNull { it.observations.takeIf(String::isNotBlank) }.orEmpty()
                    }
                )
            }
        }
    }

    private fun parseXlsxEntries(
        fileName: String,
        xmlEntries: Map<String, ByteArray>,
        availableMedia: Set<String>
    ): ImportedAlbumInspection {
        val sharedStrings = xmlEntries["xl/sharedStrings.xml"]?.let { parseXlsxSharedStrings(it) }.orEmpty()

        val sheetKeys = xmlEntries.keys
            .filter { it.matches(Regex("^xl/worksheets/sheet\\d+\\.xml$", RegexOption.IGNORE_CASE)) }
            .sortedBy { it.filter(Char::isDigit).toIntOrNull() ?: 999 }

        val sheetDataList = mutableListOf<Pair<List<String>, List<ParsedRowPreview>>>()
        var bestIdx = -1
        var bestScore = -1

        for (sheetPath in sheetKeys) {
            val sheetName = sheetPath.substringAfterLast('/')
            val sheetRelsPath = "xl/worksheets/_rels/$sheetName.rels"
            val sheetRels = xmlEntries[sheetRelsPath]?.let { parseRelationships(it, "xl/worksheets") }.orEmpty()

            // Find drawing XML linked from this sheet
            val drawingTarget = sheetRels.values.firstOrNull { it.contains("drawing", ignoreCase = true) }
            val anchorMap = if (drawingTarget != null && xmlEntries.containsKey(drawingTarget)) {
                val drawFile = drawingTarget.substringAfterLast('/')
                val drawDir = drawingTarget.substringBeforeLast('/', "xl/drawings")
                val drawRelsPath = "$drawDir/_rels/$drawFile.rels"
                val drawRels = xmlEntries[drawRelsPath]?.let { parseRelationships(it, drawDir) }.orEmpty()
                parseXlsxDrawingAnchors(xmlEntries.getValue(drawingTarget), drawRels, availableMedia)
            } else {
                emptyMap()
            }

            val parsedSheet = parseXlsxWorksheet(xmlEntries.getValue(sheetPath), sharedStrings, anchorMap)
            sheetDataList.add(parsedSheet)
            val parsedCountWithPhotos = parsedSheet.second.count {
                !it.invMediaEntry.isNullOrBlank() || !it.actMediaEntry.isNullOrBlank()
            }
            val score = parsedCountWithPhotos * 10000 + parsedSheet.second.size
            if (parsedSheet.second.isNotEmpty() && score > bestScore) {
                bestScore = score
                bestIdx = sheetDataList.lastIndex
            }
        }

        if (bestIdx < 0) {
            throw IllegalArgumentException(
                "No se encontraron filas de elementos en el archivo Excel."
            )
        }

        val bestMetaParagraphs = sheetDataList[bestIdx].first
        val primaryRows = sheetDataList[bestIdx].second
        val secondaryRows = sheetDataList.filterIndexed { index, _ -> index != bestIdx }
            .flatMap { it.second }
        val bestRows = enrichPrimaryWithSecondary(primaryRows, secondaryRows)

        val meta = extractMetadataFromParagraphs(bestMetaParagraphs)
        return ImportedAlbumInspection(
            sourceFileName = fileName,
            sourceFormat = "Excel (.xlsx)",
            entityHeader = meta.entityHeader,
            locationDate = meta.locationDate,
            actaNumber = meta.actaNumber,
            documentTitle = meta.documentTitle,
            warehouseUnit = meta.warehouseUnit,
            rows = bestRows,
            invPhotoCount = bestRows.count { !it.invMediaEntry.isNullOrBlank() },
            actPhotoCount = bestRows.count { !it.actMediaEntry.isNullOrBlank() }
        )
    }

    private fun parseXlsxWorksheet(
        sheetBytes: ByteArray,
        sharedStrings: List<String>,
        anchorMap: Map<Pair<Int, Int>, String>
    ): Pair<List<String>, List<ParsedRowPreview>> {
        val doc = parseDom(sheetBytes)
        val rowElements = doc.getElementsByTagName("*").asList().filter { localTag(it) == "row" }

        data class SheetRowData(
            val zeroRow: Int,
            val cells: Map<Int, String>,
            val maxCol: Int
        )

        val rowsData = mutableListOf<SheetRowData>()
        for (rowElem in rowElements) {
            val rAttr = rowElem.getAttribute("r").toIntOrNull()
            val zeroRow = if (rAttr != null) (rAttr - 1).coerceAtLeast(0) else rowsData.size
            val cellsMap = sortedMapOf<Int, String>()
            var fallbackCol = 0

            val cNodes = directChildElements(rowElem, "c")
            for (c in cNodes) {
                val ref = c.getAttribute("r")
                val colIdx = if (ref.isNotBlank()) colLettersToZeroIndex(ref) else fallbackCol
                fallbackCol = colIdx + 1
                val value = extractXlsxCellValue(c, sharedStrings).trim()
                if (value.isNotEmpty()) {
                    cellsMap[colIdx] = value
                }
            }
            val rowAnchorMaxCol = anchorMap.keys.filter { it.first == zeroRow }.maxOfOrNull { it.second } ?: -1
            val maxCol = maxOf(cellsMap.keys.maxOrNull() ?: -1, rowAnchorMaxCol)
            if (maxCol >= 0) {
                rowsData.add(SheetRowData(zeroRow, cellsMap, maxCol))
            }
        }

        if (rowsData.isEmpty()) return emptyList<String>() to emptyList()

        val metaLines = mutableListOf<String>()
        var headerIdx = -1
        var colMap = emptyMap<Int, ColRole>()
        val globalMaxCol = rowsData.maxOf { it.maxCol }.coerceAtLeast(4)

        for ((idx, rData) in rowsData.take(12).withIndex()) {
            val rowList = (0..globalMaxCol).map { c -> rData.cells[c].orEmpty() }
            val detected = detectHeaderMapping(rowList)
            if (detected.size >= 2 &&
                (detected.containsValue(ColRole.NAME) || detected.containsValue(ColRole.SERIAL))
            ) {
                headerIdx = idx
                colMap = detected
                break
            } else {
                val line = rowList.filter { it.isNotBlank() }.joinToString(" ")
                if (line.isNotBlank()) metaLines.add(line)
            }
        }

        if (colMap.isEmpty()) {
            colMap = inferFallbackColumnMap(globalMaxCol + 1)
        }

        val parsedRows = mutableListOf<ParsedRowPreview>()
        for ((idx, rData) in rowsData.withIndex()) {
            if (idx <= headerIdx) continue
            val textCells = (0..globalMaxCol).map { c -> rData.cells[c].orEmpty() }
            val imageCells = (0..globalMaxCol).map { c ->
                listOfNotNull(anchorMap[rData.zeroRow to c])
            }
            val joinedUpper = textCells.joinToString(" ").trim().uppercase()
            val hasImages = imageCells.any { it.isNotEmpty() }
            if (joinedUpper.isBlank() && !hasImages) continue
            if (!hasImages && isTotalOrSignatureRow(joinedUpper, textCells)) continue

            val parsed = buildParsedRowFromCells(
                fallbackOrder = (parsedRows.size + 1).toLong(),
                cellsText = textCells,
                cellsImages = imageCells,
                colMap = colMap
            )
            if (parsed != null) parsedRows.add(parsed)
        }

        return metaLines to parsedRows
    }

    private fun buildParsedRowFromCells(
        fallbackOrder: Long,
        cellsText: List<String>,
        cellsImages: List<List<String>>,
        colMap: Map<Int, ColRole>
    ): ParsedRowPreview? {
        fun textFor(role: ColRole): String {
            val col = colMap.entries.firstOrNull { it.value == role }?.key ?: return ""
            return cellsText.getOrNull(col).orEmpty().trim()
        }

        fun imageFor(role: ColRole): String? {
            val col = colMap.entries.firstOrNull { it.value == role }?.key ?: return null
            return cellsImages.getOrNull(col)?.firstOrNull()
        }

        val allRowImages = cellsImages.flatten()
        val invImg = imageFor(ColRole.PHOTO_INV) ?: allRowImages.getOrNull(0)
        val actImg = imageFor(ColRole.PHOTO_ACT) ?: allRowImages.getOrNull(1)

        val rawOrder = textFor(ColRole.INDEX).filter { it.isDigit() }.toLongOrNull() ?: fallbackOrder
        val fixedCode = textFor(ColRole.FIXED_ASSET)
        val rawName = textFor(ColRole.NAME)
        val accessories = textFor(ColRole.ACCESSORIES)
        val rawSerial = textFor(ColRole.SERIAL)
        val plate = textFor(ColRole.PLATE)
        val brand = textFor(ColRole.BRAND)
        val acqVal = parseFlexibleCurrency(textFor(ColRole.ACQUISITION_VAL))
        val bookVal = parseFlexibleCurrency(textFor(ColRole.BOOK_VAL))
        val costCenter = textFor(ColRole.COST_CENTER)
        val cond = parseCondition(textFor(ColRole.CONDITION))
        val obs = textFor(ColRole.OBSERVATIONS)

        // Require either a photo or meaningful asset/serial text
        if (rawName.isBlank() && rawSerial.isBlank() && invImg == null && actImg == null) {
            return null
        }

        return ParsedRowPreview(
            orderIndex = rawOrder.coerceAtLeast(1L),
            fixedAssetCode = fixedCode,
            assetName = rawName.ifBlank { "ELEMENTO #$rawOrder" },
            accessoriesDescription = accessories,
            serialNumber = rawSerial,
            inventoryPlate = plate,
            brandModel = brand,
            acquisitionValue = acqVal,
            bookValue = bookVal,
            costCenter = costCenter,
            conditionState = cond,
            observations = obs,
            invMediaEntry = invImg,
            actMediaEntry = actImg
        )
    }

    private fun detectHeaderMapping(cellsText: List<String>): Map<Int, ColRole> {
        val map = linkedMapOf<Int, ColRole>()
        var genericPhotoCount = 0

        cellsText.forEachIndexed { idx, raw ->
            val h = raw.uppercase()
                .replace('\n', ' ')
                .replace(Regex("\\s+"), " ")
                .trim()
            if (h.isEmpty()) return@forEachIndexed

            val role: ColRole? = when {
                h == "NO." || h == "NO" || h == "N°" || h == "NRO" || h == "ITEM" || h == "#" ->
                    ColRole.INDEX
                (h.contains("FOTO") || h.contains("IMAGEN") || h.contains("EVIDENCIA")) &&
                    (h.contains("INVENTARIO") || h.contains("PLACA") || h.contains("ETIQUETA") || h.contains("SERIE")) ->
                    ColRole.PHOTO_INV
                (h.contains("FOTO") || h.contains("IMAGEN") || h.contains("EVIDENCIA")) &&
                    (h.contains("ACTIVO") || h.contains("ELEMENTO") || h.contains("EQUIPO") || h.contains("BIEN")) ->
                    ColRole.PHOTO_ACT
                h.contains("FOTO") || h.contains("IMAGEN") || h.contains("EVIDENCIA") -> {
                    genericPhotoCount++
                    if (genericPhotoCount == 1) ColRole.PHOTO_INV else ColRole.PHOTO_ACT
                }
                h.contains("ACTIVO FIJO") && !h.contains("DENOMINACI") && !h.contains("NOMBRE") ->
                    ColRole.FIXED_ASSET
                h.contains("DENOMINACI") || h.contains("NOMBRE DEL") || h == "ACTIVO" || h == "BIEN" || h == "ELEMENTO" || h == "EQUIPO" ->
                    ColRole.NAME
                h.contains("ACCESORIO") || h.contains("ADICIONAL") ->
                    ColRole.ACCESSORIES
                h.contains("DESCRIPCI") ->
                    if (!map.containsValue(ColRole.NAME)) ColRole.NAME else ColRole.ACCESSORIES
                h.contains("SERIE") || h.contains("SERIAL") || h == "S/N" || h.contains("SERVICE TAG") ->
                    ColRole.SERIAL
                h.contains("INVENTARIO") || h.contains("PLACA") ->
                    ColRole.PLATE
                h.contains("MARCA") || h.contains("MODELO") ->
                    ColRole.BRAND
                h.contains("ADQUISICI") ->
                    ColRole.ACQUISITION_VAL
                h.contains("CONTABLE") || h.contains("VALOR") ->
                    ColRole.BOOK_VAL
                h.contains("CENTRO") ->
                    ColRole.COST_CENTER
                h.contains("ESTADO") || h.contains("CONDICI") ->
                    ColRole.CONDITION
                h.contains("OBSERVA") ->
                    ColRole.OBSERVATIONS
                else -> null
            }

            if (role != null && !map.containsValue(role)) {
                map[idx] = role
            }
        }
        return map
    }

    private fun inferFallbackColumnMap(colCount: Int): Map<Int, ColRole> = when {
        colCount >= 9 -> mapOf(
            0 to ColRole.INDEX,
            1 to ColRole.FIXED_ASSET,
            2 to ColRole.NAME,
            3 to ColRole.SERIAL,
            4 to ColRole.PLATE,
            5 to ColRole.BRAND,
            6 to ColRole.CONDITION,
            7 to ColRole.PHOTO_INV,
            8 to ColRole.PHOTO_ACT
        )
        colCount == 7 -> mapOf(
            0 to ColRole.INDEX,
            1 to ColRole.FIXED_ASSET,
            2 to ColRole.NAME,
            3 to ColRole.ACCESSORIES,
            4 to ColRole.SERIAL,
            5 to ColRole.PLATE,
            6 to ColRole.BOOK_VAL
        )
        colCount == 6 -> mapOf(
            0 to ColRole.INDEX,
            1 to ColRole.NAME,
            2 to ColRole.SERIAL,
            3 to ColRole.PLATE,
            4 to ColRole.PHOTO_INV,
            5 to ColRole.PHOTO_ACT
        )
        colCount == 5 -> mapOf(
            0 to ColRole.INDEX,
            1 to ColRole.NAME,
            2 to ColRole.SERIAL,
            3 to ColRole.PHOTO_INV,
            4 to ColRole.PHOTO_ACT
        )
        colCount == 4 -> mapOf(
            0 to ColRole.INDEX,
            1 to ColRole.NAME,
            2 to ColRole.PHOTO_INV,
            3 to ColRole.PHOTO_ACT
        )
        else -> mapOf(
            0 to ColRole.INDEX,
            1 to ColRole.NAME,
            2 to ColRole.SERIAL
        )
    }

    private fun isTotalOrSignatureRow(joinedUpper: String, cellsText: List<String>): Boolean {
        val nonBlank = cellsText.filter { it.isNotBlank() }
        if (joinedUpper.contains("_____") ||
            joinedUpper.contains("JEFE") && joinedUpper.contains("GUTIC") ||
            joinedUpper.contains("ALMACENISTA") ||
            joinedUpper.contains("GESTOR AMBIENTAL")
        ) return true
        if (nonBlank.any { it.trim().equals("TOTAL", ignoreCase = true) || it.trim().equals("VALOR TOTAL", ignoreCase = true) }) {
            return true
        }
        return false
    }

    private data class ExtractedMeta(
        val entityHeader: String,
        val locationDate: String,
        val actaNumber: String,
        val documentTitle: String,
        val warehouseUnit: String
    )

    private fun extractMetadataFromParagraphs(paragraphs: List<String>): ExtractedMeta {
        val clean = paragraphs.map { it.trim() }.filter { it.isNotEmpty() }
        val fullText = clean.joinToString("\n")

        val actaMatch = Regex("(?i)ACTA\\s*(?:No\\.?|NRO\\.?|N°|#)?\\s*([A-Z0-9\\-]{2,25})")
            .find(fullText)?.groupValues?.getOrNull(1)?.takeIf { !it.contains("_") }.orEmpty()

        val headerLines = clean.filter { line ->
            val u = line.uppercase()
            u.contains("MINISTERIO") || u.contains("POLIC") || u.contains("ESCUELA") ||
                u.contains("DIRECCI") || u.contains("DEPARTAMENTO") || u.contains("METROPOLITANA") ||
                u.contains("CENOP")
        }.take(5)

        val locationLine = clean.firstOrNull { line ->
            val l = line.lowercase()
            (l.contains(" de ") && l.contains(" del ") && line.length < 100) ||
                Regex("\\b\\d{1,2}/\\d{1,2}/\\d{2,4}\\b").containsMatchIn(l) && line.length < 100
        }.orEmpty()

        val titleLine = clean.firstOrNull { line ->
            val u = line.uppercase()
            (u.contains("ANEXO") || u.contains("QUE TRATA DE")) && line.length > 35
        }.orEmpty()

        val resolvedTitle = when {
            titleLine.isNotBlank() -> titleLine
            actaMatch.isNotBlank() -> Album.DEFAULT_DOCUMENT_TITLE.replace("_______", actaMatch)
            else -> Album.DEFAULT_DOCUMENT_TITLE
        }

        val unitHint = clean.firstOrNull {
            it.contains("BODEGA", ignoreCase = true) || it.contains("ALMACÉN", ignoreCase = true)
        }?.take(120).orEmpty().ifBlank { "Bodega Grupo TIC" }

        return ExtractedMeta(
            entityHeader = if (headerLines.isNotEmpty()) headerLines.joinToString("\n") else Album.DEFAULT_ENTITY_HEADER,
            locationDate = locationLine,
            actaNumber = actaMatch,
            documentTitle = resolvedTitle,
            warehouseUnit = unitHint
        )
    }

    internal fun normalizeAssetNameForInstructivo(raw: String): String {
        val cleaned = raw.trim().replace(Regex("\\s+"), " ")
        if (cleaned.isBlank()) return "ELEMENTO SIN DENOMINACIÓN"
        val u = cleaned.uppercase()
        return when {
            u == "PC" || u == "CPU" || u == "TORRE" || u.startsWith("COMPUTADOR DE") -> "COMPUTADOR"
            u.contains("PORTATIL") || u.contains("PORTÁTIL") || u.contains("LAPTOP") -> "PORTÁTIL"
            u.contains("MONITOR") || u.contains("PANTALLA") -> "MONITOR"
            u.contains("IMPRESORA") || u.contains("MULTIFUNCIONAL") -> "IMPRESORA"
            u.contains("ESCANER") || u.contains("ESCÁNER") -> "ESCÁNER"
            u.contains("RADIO") && u.contains("COMUNICACION") -> "RADIO DE COMUNICACIONES"
            u.contains("TECLADO") && u.contains("MOUSE") -> "TECLADO Y MOUSE"
            else -> u
        }
    }

    internal fun cleanSerialValue(raw: String): String {
        return raw.trim()
            .replace(Regex("(?i)^(?:NO\\.?\\s*SERIE|SERIE|SERIAL|S/N|SN)\\s*[:#\\-]?\\s*"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
            .uppercase()
    }

    private fun parseFlexibleCurrency(raw: String): Double {
        val cleaned = raw.trim()
            .replace("$", "")
            .replace("COP", "", ignoreCase = true)
            .replace(" ", "")
        if (cleaned.isEmpty()) return 0.0
        val dots = cleaned.count { it == '.' }
        val commas = cleaned.count { it == ',' }
        val normalized = when {
            dots > 1 && commas <= 1 -> cleaned.replace(".", "").replace(",", ".")
            commas > 1 && dots <= 1 -> cleaned.replace(",", "")
            dots == 1 && commas == 1 -> {
                if (cleaned.lastIndexOf(',') > cleaned.lastIndexOf('.')) {
                    cleaned.replace(".", "").replace(",", ".")
                } else {
                    cleaned.replace(",", "")
                }
            }
            commas == 1 -> {
                val after = cleaned.substringAfter(',')
                if (after.length == 3) cleaned.replace(",", "") else cleaned.replace(",", ".")
            }
            dots == 1 -> {
                val after = cleaned.substringAfter('.')
                if (after.length == 3) cleaned.replace(".", "") else cleaned
            }
            else -> cleaned
        }
        return normalized.toDoubleOrNull()?.coerceIn(0.0, 10_000_000_000.0) ?: 0.0
    }

    private fun parseCondition(raw: String): ConditionState {
        val u = raw.uppercase()
        return when {
            u.contains("OBSOLET") -> ConditionState.OBSOLETO
            u.contains("AVERIA") || u.contains("DAÑ") -> ConditionState.AVERIADO
            u.contains("DESUSO") -> ConditionState.DESUSO
            else -> ConditionState.INSERVIBLE
        }
    }

    private fun parseRelationships(relsBytes: ByteArray, baseFolder: String): Map<String, String> {
        val doc = parseDom(relsBytes)
        val relNodes = doc.getElementsByTagName("*").asList().filter { localTag(it) == "Relationship" }
        val result = linkedMapOf<String, String>()
        for (rel in relNodes) {
            val id = rel.getAttribute("Id")
            val target = rel.getAttribute("Target")
            if (id.isBlank() || target.isBlank()) continue
            result[id] = resolveZipTarget(baseFolder, target)
        }
        return result
    }

    private fun resolveZipTarget(baseFolder: String, target: String): String {
        val clean = target.trim()
        if (clean.startsWith("/")) return clean.trimStart('/')
        val parts = (baseFolder.split("/") + clean.split("/")).filter { it.isNotEmpty() }
        val resolved = ArrayList<String>()
        for (part in parts) {
            when (part) {
                "." -> Unit
                ".." -> if (resolved.isNotEmpty()) resolved.removeAt(resolved.lastIndex)
                else -> resolved.add(part)
            }
        }
        return resolved.joinToString("/")
    }

    private fun extractWordText(root: Element): String {
        val paragraphs = root.getElementsByTagName("*").asList().filter { localTag(it) == "p" }
        if (paragraphs.isEmpty()) {
            return root.getElementsByTagName("*").asList()
                .filter { localTag(it) == "t" }
                .joinToString("") { it.textContent.orEmpty() }
        }
        return paragraphs.mapNotNull { p ->
            val line = p.getElementsByTagName("*").asList()
                .filter { localTag(it) == "t" || localTag(it) == "tab" }
                .joinToString("") { node ->
                    if (localTag(node) == "tab") " " else node.textContent.orEmpty()
                }
                .trim()
            line.takeIf { it.isNotEmpty() }
        }.joinToString("\n")
    }

    private fun extractWordCellImageEntries(
        tcElement: Element,
        docRels: Map<String, String>,
        availableMedia: Set<String>
    ): List<String> {
        val found = mutableListOf<String>()
        val descendants = tcElement.getElementsByTagName("*")
        for (i in 0 until descendants.length) {
            val node = descendants.item(i) as? Element ?: continue
            val tag = localTag(node)
            val rId = when (tag) {
                "blip" -> findAttrEndingWith(node, "embed") ?: findAttrEndingWith(node, "link")
                "imagedata" -> findAttrEndingWith(node, "id")
                else -> null
            }
            if (!rId.isNullOrBlank()) {
                val target = docRels[rId]
                if (target != null && target in availableMedia) {
                    found.add(target)
                }
            }
        }
        return found.distinct()
    }

    private fun parseXlsxSharedStrings(bytes: ByteArray): List<String> {
        val doc = parseDom(bytes)
        val siNodes = doc.getElementsByTagName("*").asList().filter { localTag(it) == "si" }
        return siNodes.map { si ->
            si.getElementsByTagName("*").asList()
                .filter { localTag(it) == "t" }
                .joinToString("") { it.textContent.orEmpty() }
        }
    }

    private fun parseXlsxDrawingAnchors(
        drawingBytes: ByteArray,
        drawRels: Map<String, String>,
        availableMedia: Set<String>
    ): Map<Pair<Int, Int>, String> {
        val doc = parseDom(drawingBytes)
        val anchors = doc.getElementsByTagName("*").asList().filter {
            val t = localTag(it)
            t == "twoCellAnchor" || t == "oneCellAnchor"
        }
        val map = linkedMapOf<Pair<Int, Int>, String>()
        for (anchor in anchors) {
            val fromElem = anchor.getElementsByTagName("*").asList().firstOrNull { localTag(it) == "from" } ?: continue
            val col = fromElem.getElementsByTagName("*").asList()
                .firstOrNull { localTag(it) == "col" }?.textContent?.trim()?.toIntOrNull() ?: continue
            val row = fromElem.getElementsByTagName("*").asList()
                .firstOrNull { localTag(it) == "row" }?.textContent?.trim()?.toIntOrNull() ?: continue

            val blip = anchor.getElementsByTagName("*").asList().firstOrNull { localTag(it) == "blip" } ?: continue
            val rId = findAttrEndingWith(blip, "embed") ?: continue
            val target = drawRels[rId] ?: continue
            if (target in availableMedia) {
                map[row to col] = target
            }
        }
        return map
    }

    private fun extractXlsxCellValue(cellElem: Element, sharedStrings: List<String>): String {
        val type = cellElem.getAttribute("t")
        return when (type) {
            "s" -> {
                val idx = directChildElements(cellElem, "v").firstOrNull()?.textContent?.trim()?.toIntOrNull()
                if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else ""
            }
            "inlineStr" -> {
                cellElem.getElementsByTagName("*").asList()
                    .filter { localTag(it) == "t" }
                    .joinToString("") { it.textContent.orEmpty() }
            }
            "str" -> directChildElements(cellElem, "v").firstOrNull()?.textContent.orEmpty()
            else -> directChildElements(cellElem, "v").firstOrNull()?.textContent.orEmpty()
        }
    }

    private fun colLettersToZeroIndex(cellRef: String): Int {
        var result = 0
        for (ch in cellRef) {
            if (!ch.isLetter()) break
            result = result * 26 + (ch.uppercaseChar() - 'A' + 1)
        }
        return (result - 1).coerceAtLeast(0)
    }

    private fun parseDom(bytes: ByteArray) = DocumentBuilderFactory.newInstance().apply {
        isNamespaceAware = true
        runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
    }.newDocumentBuilder().parse(ByteArrayInputStream(bytes))

    private fun localTag(node: Node): String =
        (node.localName ?: node.nodeName).substringAfter(':')

    private fun findAttrEndingWith(elem: Element, suffix: String): String? {
        val attrs = elem.attributes
        for (i in 0 until attrs.length) {
            val attr = attrs.item(i)
            val name = (attr.localName ?: attr.nodeName).substringAfter(':')
            if (name == suffix && attr.nodeValue.isNotBlank()) return attr.nodeValue
        }
        return null
    }

    private fun directChildElements(parent: Element, localName: String): List<Element> {
        val list = mutableListOf<Element>()
        val children = parent.childNodes
        for (i in 0 until children.length) {
            val n = children.item(i)
            if (n.nodeType == Node.ELEMENT_NODE && localTag(n) == localName) {
                list.add(n as Element)
            }
        }
        return list
    }

    private fun org.w3c.dom.NodeList.asList(): List<Element> {
        val out = ArrayList<Element>(length)
        for (i in 0 until length) {
            val n = item(i)
            if (n.nodeType == Node.ELEMENT_NODE) out.add(n as Element)
        }
        return out
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    val name = cursor.getString(idx)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "album_en_proceso"
    }
}
