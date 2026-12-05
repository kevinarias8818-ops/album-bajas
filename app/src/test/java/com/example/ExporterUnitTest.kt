package com.example

import com.example.data.model.Album
import com.example.data.model.AssetItem
import com.example.export.ExcelXlsxExporter
import com.example.export.WordDocxExporter
import com.example.util.ResolvedImageData
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

class ExporterUnitTest {

    private val sampleAlbum = Album(
        id = "album_1",
        userId = "user_1",
        entityHeader = Album.DEFAULT_ENTITY_HEADER,
        locationDate = "San Luis Tolima, 19 de agosto del 2026",
        actaNumber = "001-2026",
        documentTitle = Album.DEFAULT_DOCUMENT_TITLE,
        warehouseUnit = "Bodega Grupo TIC CENOP",
        responsibleOfficer = "IT. Arias",
        resolutionNumber = "Resolución No. 0123 del 20/08/2026",
        guticChief = "MY. Pérez",
        warehouseKeeper = "PT. Gómez",
        environmentalManager = "ECOAMBIENTAL S.A.S.",
        sapReportDate = "19/08/2026",
        checklistMask = "1,4"
    )

    private val sampleItems = listOf(
        AssetItem(
            id = "item_1",
            userId = "user_1",
            albumId = "album_1",
            orderIndex = 1L,
            fixedAssetCode = "1000123456",
            assetName = "COMPUTADOR",
            accessoriesDescription = "Teclado, mouse y cable de poder",
            serialNumber = "V801267676",
            inventoryPlate = "INV-2026-01",
            brandModel = "Lenovo",
            acquisitionValue = 3500000.0,
            bookValue = 1.0,
            costCenter = "CENOP-TIC",
            conditionState = "INSERVIBLE",
            secureWipeMethod = "DESTRUCCION_FISICA",
            storageMediumSerial = "HDD-WDC-9988",
            observations = "Equipo & pantalla <dañados>"
        )
    )

    private val dummyImage = ResolvedImageData(
        bytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte()),
        widthPx = 1280,
        heightPx = 720
    )

    @Test
    fun wordDocxExportProducesValidZipAndWellFormedXml() {
        val bytes = WordDocxExporter.generateDocxFromResolved(
            album = sampleAlbum,
            sortedItems = sampleItems,
            logoData = null,
            resolvedPairs = listOf(dummyImage to dummyImage)
        )
        assertTrue(bytes.isNotEmpty())

        val entries = unzipAndValidateXml(bytes)
        assertTrue(entries.containsKey("[Content_Types].xml"))
        assertTrue(entries.containsKey("word/document.xml"))
        assertTrue(entries.containsKey("word/media/inv_1.jpg"))
        assertTrue(entries.containsKey("word/media/act_1.jpg"))
        val docXml = String(entries.getValue("word/document.xml"), Charsets.UTF_8)
        assertTrue(docXml.contains("V801267676"))
        assertTrue(docXml.contains("COMPUTADOR"))
        assertTrue(docXml.contains("DENOMINACIÓN DEL ACTIVO FIJO"))
        assertTrue(docXml.contains("ACTA ELECTRÓNICA CONSOLIDADA"))
        assertTrue(docXml.contains("1000123456"))
        assertTrue(docXml.contains("REPORTE DE INVENTARIO DEL SISTEMA SAP - SILOG"))
        assertTrue(docXml.contains("ACTA DE ENTREGA DE ELEMENTOS RAEE"))
        assertTrue(docXml.contains("HDD-WDC-9988"))
        assertTrue(docXml.contains("ECOAMBIENTAL S.A.S."))
        assertTrue(docXml.contains("COMPLETO"))
    }

    @Test
    fun excelXlsxExportProducesValidZipAndWellFormedXml() {
        val bytes = ExcelXlsxExporter.generateXlsxFromResolved(
            album = sampleAlbum,
            sortedItems = sampleItems,
            resolvedPairs = listOf(dummyImage to dummyImage)
        )
        assertTrue(bytes.isNotEmpty())

        val entries = unzipAndValidateXml(bytes)
        assertTrue(entries.containsKey("[Content_Types].xml"))
        assertTrue(entries.containsKey("xl/workbook.xml"))
        assertTrue(entries.containsKey("xl/worksheets/sheet1.xml"))
        assertTrue(entries.containsKey("xl/worksheets/sheet2.xml"))
        assertTrue(entries.containsKey("xl/worksheets/sheet3.xml"))
        assertTrue(entries.containsKey("xl/worksheets/sheet4.xml"))
        assertTrue(entries.containsKey("xl/worksheets/sheet5.xml"))
        assertTrue(entries.containsKey("xl/drawings/drawing1.xml"))
        val sharedStrings = String(entries.getValue("xl/sharedStrings.xml"), Charsets.UTF_8)
        assertTrue(sharedStrings.contains("V801267676"))
        assertTrue(sharedStrings.contains("COMPUTADOR"))
        assertTrue(sharedStrings.contains("1000123456"))
        assertTrue(sharedStrings.contains("HDD-WDC-9988"))
        assertTrue(sharedStrings.contains("ECOAMBIENTAL S.A.S."))
        val sheet3 = String(entries.getValue("xl/worksheets/sheet3.xml"), Charsets.UTF_8)
        assertTrue(sheet3.contains("SUM(E4:E4)"))
    }

    private fun unzipAndValidateXml(zipBytes: ByteArray): Map<String, ByteArray> {
        val entries = linkedMapOf<String, ByteArray>()
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
        }
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                val data = zis.readBytes()
                entries[entry.name] = data
                if (entry.name.endsWith(".xml") || entry.name.endsWith(".rels")) {
                    factory.newDocumentBuilder().parse(ByteArrayInputStream(data))
                }
                entry = zis.nextEntry
            }
        }
        return entries
    }
}
