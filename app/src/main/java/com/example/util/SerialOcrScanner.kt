package com.example.util

import android.content.Context
import android.net.Uri
import android.util.Log
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

data class OcrScanResult(
    val suggestedSerial: String = "",
    val candidateSerials: List<String> = emptyList(),
    val suggestedInventoryPlate: String = "",
    val suggestedFixedAssetCode: String = "",
    val suggestedBrandModel: String = "",
    val suggestedAssetName: String = "",
    val rawText: String = ""
)

object SerialOcrScanner {
    private val KNOWN_BRANDS = listOf(
        "LENOVO", "HP", "HEWLETT", "DELL", "EPSON", "SAMSUNG", "ACER",
        "ASUS", "LG", "CISCO", "APC", "LEXMARK", "CANON", "BROTHER",
        "TOSHIBA", "APPLE", "MICROSOFT", "PANASONIC", "SONY", "LOGITECH",
        "RICOH", "XEROX", "KYOCERA", "HONEYWELL", "ZEBRA", "HIKVISION", "MOTOROLA"
    )

    private val ASSET_KEYWORDS = listOf(
        "COMPUTADOR" to listOf("DESKTOP", "ALL-IN-ONE", "PC", "THINKCENTRE", "OPTIPLEX", "PRODESK", "COMPUTADOR", "WORKSTATION"),
        "PORTÁTIL" to listOf("LAPTOP", "NOTEBOOK", "THINKPAD", "LATITUDE", "ELITEBOOK", "PORTATIL"),
        "MONITOR" to listOf("MONITOR", "DISPLAY", "PANTALLA", "LCD", "LED MONITOR"),
        "IMPRESORA" to listOf("PRINTER", "LASERJET", "DESKJET", "ECOTANK", "IMPRESORA", "MULTIFUNCIONAL"),
        "UPS" to listOf("UPS", "APC", "BACK-UPS", "SMART-UPS", "REGULADOR"),
        "SWITCH" to listOf("SWITCH", "CATALYST", "ROUTER", "ACCESS POINT"),
        "RADIO DE COMUNICACIONES" to listOf("MOTOROLA", "XTS", "APX", "DGP", "RADIO", "TRANSCEIVER"),
        "ESCÁNER" to listOf("SCANNER", "ESCANER", "SCANJET"),
        "PROYECTOR" to listOf("PROJECTOR", "PROYECTOR", "VIDEOBEAM")
    )

    suspend fun scanLabelPhoto(context: Context, imageUri: Uri): OcrScanResult =
        withContext(Dispatchers.IO) {
            try {
                val inputImage = InputImage.fromFilePath(context, imageUri)
                val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
                val barcodeScanner = BarcodeScanning.getClient()

                val textResult = recognizer.process(inputImage).await()
                val barcodeResult = barcodeScanner.process(inputImage).await()

                val rawText = textResult.text.orEmpty()
                val barcodeValues = barcodeResult
                    .mapNotNull { it.rawValue?.trim() }
                    .filter { it.length in 4..40 }
                    .distinct()

                val candidates = linkedSetOf<String>()

                // 1. Add barcode/QR candidates first (often exact inventory or serial)
                barcodeValues.forEach { code ->
                    val cleaned = code.uppercase().replace(" ", "")
                    if (cleaned.any { it.isDigit() } && cleaned.length >= 5) {
                        candidates.add(cleaned)
                    }
                }

                // 2. Look for explicit Serial / Service Tag labels in OCR lines
                val serialRegex = Regex(
                    "(?i)(?:SERVICE\\s*TAG|S/T|S/N|SN|SERIAL(?:\\s*NO\\.?)?|NRO\\.?\\s*SERIE|NO\\.?\\s*SERIE|SERIE)\\s*[:#\\-]?\\s*([A-Z0-9\\-]{5,24})"
                )
                serialRegex.findAll(rawText).forEach { match ->
                    val token = match.groupValues.getOrNull(1)?.trim()?.uppercase()
                    if (!token.isNullOrBlank() && token.any { it.isDigit() }) {
                        candidates.add(token)
                    }
                }

                // 3. Look for plate/inventory labels and Policía Nacional 1000... SAP numbers
                val plateRegex = Regex(
                    "(?i)(?:INVENTARIO|NO\\.?\\s*INV|PLACA|INV)\\s*[:#\\-]?\\s*([A-Z0-9\\-]{4,20})"
                )
                val plateMatch = plateRegex.find(rawText)?.groupValues?.getOrNull(1)?.trim()?.uppercase().orEmpty()

                val fixedAssetRegex = Regex(
                    "(?i)(?:ACTIVO\\s*FIJO|SAP|COD\\.?\\s*ACTIVO)\\s*[:#\\-]?\\s*([0-9]{6,14})"
                )
                val sapLongDigitRegex = Regex("\\b(?:1000|2000)[0-9]{5,11}\\b")
                val fixedAssetMatch = fixedAssetRegex.find(rawText)?.groupValues?.getOrNull(1)?.trim()
                    ?: sapLongDigitRegex.find(rawText)?.value
                    ?: barcodeValues.firstOrNull { it.matches(Regex("^(?:1000|2000)[0-9]{5,11}$")) }.orEmpty()

                // 4. Fallback alphanumeric tokens containing both letters and digits
                val alphaNumTokenRegex = Regex("\\b(?=[A-Z0-9]*[A-Z])(?=[A-Z0-9]*[0-9])[A-Z0-9]{7,18}\\b")
                alphaNumTokenRegex.findAll(rawText.uppercase()).forEach { match ->
                    val value = match.value
                    if (!value.startsWith("202") && !value.endsWith("HZ") && !value.endsWith("VAC")) {
                        candidates.add(value)
                    }
                }

                val upperText = rawText.uppercase()
                val detectedBrand = KNOWN_BRANDS.firstOrNull { upperText.contains(it) }
                    ?.let { if (it == "HEWLETT") "HP" else it.lowercase().replaceFirstChar { c -> c.uppercase() } }
                    .orEmpty()

                val detectedAsset = ASSET_KEYWORDS.firstOrNull { (_, keywords) ->
                    keywords.any { kw -> upperText.contains(kw) }
                }?.first.orEmpty()

                val candidateList = candidates.take(6)
                OcrScanResult(
                    suggestedSerial = candidateList.firstOrNull().orEmpty(),
                    candidateSerials = candidateList,
                    suggestedInventoryPlate = plateMatch.ifBlank { fixedAssetMatch },
                    suggestedFixedAssetCode = fixedAssetMatch,
                    suggestedBrandModel = detectedBrand,
                    suggestedAssetName = detectedAsset,
                    rawText = rawText
                )
            } catch (e: Exception) {
                Log.w("SerialOcrScanner", "OCR scan failed: ${e.message}", e)
                OcrScanResult()
            }
        }
}
