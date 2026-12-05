package com.example.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.Album
import com.example.export.ExistingAlbumImporter
import com.example.export.ImportedAlbumInspection
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.JetBrainsMono
import com.example.ui.viewmodel.ImportProgressState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ImportAlbumDialog(
    inspection: ImportedAlbumInspection,
    isNewAlbum: Boolean,
    startingOrderIndex: Long,
    importProgress: ImportProgressState?,
    onDismiss: () -> Unit,
    onConfirm: (
        entityHeader: String,
        locationDate: String,
        actaNumber: String,
        documentTitle: String,
        warehouseUnit: String,
        responsibleOfficer: String,
        normalizeForInstructivo: Boolean
    ) -> Unit
) {
    val todayFormatted = remember {
        val fmt = SimpleDateFormat("dd 'de' MMMM 'del' yyyy", Locale.forLanguageTag("es-CO"))
        "San Luis Tolima, ${fmt.format(Date())}"
    }

    var actaNumber by remember(inspection) { mutableStateOf(inspection.actaNumber) }
    var locationDate by remember(inspection) {
        mutableStateOf(inspection.locationDate.ifBlank { todayFormatted })
    }
    var warehouseUnit by remember(inspection) { mutableStateOf(inspection.warehouseUnit) }
    var responsibleOfficer by remember(inspection) { mutableStateOf("") }
    var normalizeForInstructivo by remember(inspection) { mutableStateOf(true) }

    val totalItems = inspection.rows.size
    val endingOrder = startingOrderIndex + totalItems - 1L
    val isExcel = inspection.sourceFormat.contains("Excel", ignoreCase = true)
    val isImporting = importProgress != null

    AlertDialog(
        onDismissRequest = {
            if (!isImporting) onDismiss()
        },
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (isExcel) Icons.Filled.TableChart else Icons.Filled.Description,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (isNewAlbum) "Importar Álbum en Proceso" else "Agregar Elementos al Acta",
                    style = MaterialTheme.typography.titleLarge
                )
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Detected summary card
                Card(
                    shape = RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = inspection.sourceFileName,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "Formato detectado: ${inspection.sourceFormat}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ImportStatChip(
                                label = "Elementos",
                                value = totalItems.toString(),
                                modifier = Modifier.weight(1f)
                            )
                            ImportStatChip(
                                label = "Fotos Inv.",
                                value = inspection.invPhotoCount.toString(),
                                modifier = Modifier.weight(1f)
                            )
                            ImportStatChip(
                                label = "Fotos Activo",
                                value = inspection.actPhotoCount.toString(),
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // Instructivo 006 normalization switch
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = Icons.Filled.AutoFixHigh,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Acomodar al Instructivo 006",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (normalizeForInstructivo) {
                                    "Normaliza denominaciones, limpia prefijos de serie y numera del #$startingOrderIndex al #$endingOrder para continuar desde el #${endingOrder + 1}."
                                } else {
                                    "Conserva nombres originales e inicia numeración en #$startingOrderIndex."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = normalizeForInstructivo,
                            enabled = !isImporting,
                            onCheckedChange = { normalizeForInstructivo = it },
                            modifier = Modifier.testTag("normalize_instructivo_switch")
                        )
                    }
                }

                if (isNewAlbum && !isImporting) {
                    OutlinedTextField(
                        value = actaNumber,
                        onValueChange = { actaNumber = it },
                        label = { Text("Número de Acta (ej. 042-2026)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("import_acta_number_input")
                    )
                    OutlinedTextField(
                        value = warehouseUnit,
                        onValueChange = { warehouseUnit = it },
                        label = { Text("Bodega / Dependencia") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = locationDate,
                        onValueChange = { locationDate = it },
                        label = { Text("Ciudad y Fecha") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = responsibleOfficer,
                        onValueChange = { responsibleOfficer = it },
                        label = { Text("Técnico / Responsable TIC (Opc.)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Sample preview of first 4 rows
                if (!isImporting) {
                    HorizontalDivider()
                    Text(
                        text = "Vista previa (primeros ${minOf(4, totalItems)} de $totalItems):",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    inspection.rows.take(4).forEachIndexed { idx, row ->
                        val previewOrder = startingOrderIndex + idx.toLong()
                        val previewName = if (normalizeForInstructivo) {
                            ExistingAlbumImporter.normalizeAssetNameForInstructivo(row.assetName)
                        } else {
                            row.assetName
                        }
                        val previewSerial = ExistingAlbumImporter.cleanSerialValue(row.serialNumber)
                            .ifBlank { "S/N-$previewOrder" }
                        val photoCount = listOfNotNull(row.invMediaEntry, row.actMediaEntry).size

                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 1.dp,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "#$previewOrder • $previewName",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "SERIE: $previewSerial",
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                                        color = MaterialTheme.colorScheme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = if (photoCount > 0) Icons.Filled.CheckCircle else Icons.Filled.PhotoLibrary,
                                        contentDescription = null,
                                        tint = if (photoCount > 0) EmeraldSuccess else MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "$photoCount foto(s)",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    if (totalItems > 4) {
                        Text(
                            text = "... y ${totalItems - 4} elementos adicionales listos para importar.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                // Live progress section
                if (importProgress != null) {
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = importProgress.stage,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold
                            )
                            val fraction = if (importProgress.total > 0) {
                                (importProgress.current.toFloat() / importProgress.total.toFloat()).coerceIn(0f, 1f)
                            } else {
                                0f
                            }
                            LinearProgressIndicator(
                                progress = { fraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(8.dp)
                                    .clip(RoundedCornerShape(999.dp))
                            )
                            Text(
                                text = "${importProgress.current} de ${importProgress.total} procesados",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isImporting && totalItems > 0,
                onClick = {
                    val finalHeader = if (normalizeForInstructivo) {
                        Album.DEFAULT_ENTITY_HEADER
                    } else {
                        inspection.entityHeader.ifBlank { Album.DEFAULT_ENTITY_HEADER }
                    }
                    val finalTitle = if (normalizeForInstructivo) {
                        if (actaNumber.isNotBlank()) {
                            Album.DEFAULT_DOCUMENT_TITLE.replace("_______", actaNumber.trim())
                        } else {
                            Album.DEFAULT_DOCUMENT_TITLE
                        }
                    } else {
                        inspection.documentTitle.ifBlank { Album.DEFAULT_DOCUMENT_TITLE }
                    }
                    onConfirm(
                        finalHeader,
                        locationDate,
                        actaNumber,
                        finalTitle,
                        warehouseUnit,
                        responsibleOfficer,
                        normalizeForInstructivo
                    )
                },
                modifier = Modifier.testTag("import_confirm_button")
            ) {
                if (isImporting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Importando...")
                } else {
                    Text(
                        if (isNewAlbum) {
                            "Importar $totalItems y Continuar"
                        } else {
                            "Agregar $totalItems Elementos"
                        }
                    )
                }
            }
        },
        dismissButton = {
            OutlinedButton(
                enabled = !isImporting,
                onClick = onDismiss,
                modifier = Modifier.testTag("import_cancel_button")
            ) {
                Text("Cancelar")
            }
        }
    )
}

@Composable
private fun ImportStatChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier.padding(vertical = 6.dp, horizontal = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}
