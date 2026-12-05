package com.example

import com.example.data.model.Album
import com.example.data.model.AssetItem
import com.example.export.ExcelXlsxExporter
import com.example.export.ExistingAlbumImporter
import com.example.export.WordDocxExporter
import com.example.util.ResolvedImageData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ImporterUnitTest {

    private val sampleAlbum = Album(
        id = "album_1",
        userId = "user_1",
        entityHeader = Album.DEFAULT_ENTITY_HEADER,
        locationDate = "San Luis Tolima, 19 de agosto del 2026",
        actaNumber = "042-2026",
        documentTitle = Album.DEFAULT_DOCUMENT_TITLE,
        warehouseUnit = "Bodega Grupo TIC CENOP",
        responsibleOfficer = "IT. Arias"
    )

    private val dummyImage = ResolvedImageData(
        bytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xD9.toByte()),
        widthPx = 1280,
        heightPx = 720
    )

    @Test
    fun roundTripWordDocx130ItemsDoesNotDuplicateAndExtractsPhotos() {
        val items = (1..130).map { idx ->
            AssetItem(
                id = "item_$idx",
                userId = "user_1",
                albumId = "album_1",
                orderIndex = idx.toLong(),
                fixedAssetCode = "1000${1000 + idx}",
                assetName = if (idx % 2 == 0) "MONITOR" else "COMPUTADOR",
                accessoriesDescription = "Cables de poder",
                serialNumber = "SN-2026-$idx",
                inventoryPlate = "PLACA-$idx",
                brandModel = "HP",
                acquisitionValue = 2500000.0,
                bookValue = 1.0
            )
        }
        val pairs = items.map { dummyImage to dummyImage }

        val docxBytes = WordDocxExporter.generateDocxFromResolved(
            album = sampleAlbum,
            sortedItems = items,
            logoData = null,
            resolvedPairs = pairs
        )

        val inspection = ExistingAlbumImporter.inspectAlbumStream(
            inputStream = ByteArrayInputStream(docxBytes),
            fileName = "Album_En_Proceso_130.docx"
        )

        assertEquals("Word (.docx)", inspection.sourceFormat)
        assertEquals(130, inspection.rows.size)
        assertEquals(130, inspection.invPhotoCount)
        assertEquals(130, inspection.actPhotoCount)
        assertEquals("042-2026", inspection.actaNumber)
        assertEquals(1L, inspection.rows.first().orderIndex)
        assertEquals("SN-2026-1", inspection.rows.first().serialNumber)
        assertEquals("10001001", inspection.rows.first().fixedAssetCode)
        assertEquals(130L, inspection.rows.last().orderIndex)
        assertEquals("SN-2026-130", inspection.rows.last().serialNumber)
    }

    @Test
    fun roundTripExcelXlsxExtractsItemsAndDrawings() {
        val items = (1..3).map { idx ->
            AssetItem(
                id = "item_$idx",
                userId = "user_1",
                albumId = "album_1",
                orderIndex = idx.toLong(),
                fixedAssetCode = "2000$idx",
                assetName = "PORTÁTIL",
                serialNumber = "LPT-$idx",
                inventoryPlate = "INV-$idx",
                acquisitionValue = 4100000.0,
                bookValue = 500.0
            )
        }
        val xlsxBytes = ExcelXlsxExporter.generateXlsxFromResolved(
            album = sampleAlbum,
            sortedItems = items,
            resolvedPairs = items.map { dummyImage to dummyImage }
        )

        val inspection = ExistingAlbumImporter.inspectAlbumStream(
            inputStream = ByteArrayInputStream(xlsxBytes),
            fileName = "Reporte_Bajas.xlsx"
        )

        assertEquals("Excel (.xlsx)", inspection.sourceFormat)
        assertEquals(3, inspection.rows.size)
        assertEquals(3, inspection.invPhotoCount)
        assertEquals(3, inspection.actPhotoCount)
        assertEquals("20001", inspection.rows.first().fixedAssetCode)
        assertEquals(4100000.0, inspection.rows.first().acquisitionValue, 0.01)
    }

    @Test
    fun messyInProgressDocxNormalizesForInstructivoAndFiltersTotals() {
        val docXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"
                        xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main"
                        xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
              <w:body>
                <w:p><w:r><w:t>ACTA No. 088-2026</w:t></w:r></w:p>
                <w:tbl>
                  <w:tr>
                    <w:tc><w:p><w:r><w:t>No.</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>DESCRIPCIÓN DEL ELEMENTO</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>S/N</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>VALOR</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>FOTO INVENTARIO</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>IMAGEN DEL EQUIPO</w:t></w:r></w:p></w:tc>
                  </w:tr>
                  <w:tr>
                    <w:tc><w:p><w:r><w:t>130</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>pc</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>SERIE: abc-99</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>$ 1.250.000,00</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><a:blip r:embed="rId1"/></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><a:blip r:embed="rId2"/></w:r></w:p></w:tc>
                  </w:tr>
                  <w:tr>
                    <w:tc><w:p><w:r><w:t></w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>TOTAL</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t></w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>$ 1.250.000,00</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p></w:p></w:tc>
                    <w:tc><w:p></w:p></w:tc>
                  </w:tr>
                  <w:tr>
                    <w:tc><w:p><w:r><w:t>_________</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>JEFE GUTIC</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p><w:r><w:t>ALMACENISTA</w:t></w:r></w:p></w:tc>
                    <w:tc><w:p></w:p></w:tc>
                    <w:tc><w:p></w:p></w:tc>
                    <w:tc><w:p></w:p></w:tc>
                  </w:tr>
                </w:tbl>
              </w:body>
            </w:document>
        """.trimIndent()

        val relsXml = """
            <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
            <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
              <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="media/photo1.jpg"/>
              <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="media/photo2.jpg"/>
            </Relationships>
        """.trimIndent()

        val baos = ByteArrayOutputStream()
        ZipOutputStream(baos).use { zos ->
            zos.putNextEntry(ZipEntry("word/document.xml"))
            zos.write(docXml.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("word/_rels/document.xml.rels"))
            zos.write(relsXml.toByteArray(Charsets.UTF_8))
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("word/media/photo1.jpg"))
            zos.write(dummyImage.bytes)
            zos.closeEntry()

            zos.putNextEntry(ZipEntry("word/media/photo2.jpg"))
            zos.write(dummyImage.bytes)
            zos.closeEntry()
        }

        val inspection = ExistingAlbumImporter.inspectAlbumStream(
            inputStream = ByteArrayInputStream(baos.toByteArray()),
            fileName = "Borrador_Bajas.docx"
        )

        assertEquals(1, inspection.rows.size)
        val row = inspection.rows.single()
        assertEquals(130L, row.orderIndex)
        assertEquals("COMPUTADOR", ExistingAlbumImporter.normalizeAssetNameForInstructivo(row.assetName))
        assertEquals("ABC-99", ExistingAlbumImporter.cleanSerialValue(row.serialNumber))
        assertEquals(1250000.0, row.bookValue, 0.01)
        assertEquals(1, inspection.invPhotoCount)
        assertEquals(1, inspection.actPhotoCount)
        assertTrue(row.invMediaEntry == "word/media/photo1.jpg")
        assertTrue(row.actMediaEntry == "word/media/photo2.jpg")
    }
}
