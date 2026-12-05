package com.example.ui.screens

import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Assessment
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.TableRows
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material.icons.filled.ViewAgenda
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.model.Album
import com.example.data.model.AssetItem
import com.example.data.model.ConditionState
import com.example.data.model.INSTRUCTIVO_006_STEPS
import com.example.data.model.SecureWipeMethod
import com.example.data.model.UiState
import com.example.export.ExcelXlsxExporter
import com.example.export.ExistingAlbumImporter
import com.example.export.ExportResult
import com.example.export.ImportedAlbumInspection
import com.example.export.PdfAlbumExporter
import com.example.export.ReportSaveHelper
import com.example.export.WordDocxExporter
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.JetBrainsMono
import com.example.ui.viewmodel.AlbumDetailViewModel
import kotlinx.coroutines.launch
import java.io.File
import java.text.NumberFormat
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumDetailScreen(
    viewModel: AlbumDetailViewModel,
    onBack: () -> Unit,
    onAddItem: (nextOrderIndex: Long, currentCount: Long) -> Unit,
    onEditItem: (AssetItem) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val albumState by viewModel.albumState.collectAsStateWithLifecycle()
    val itemsState by viewModel.itemsState.collectAsStateWithLifecycle()
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()
    val importProgress by viewModel.importProgress.collectAsStateWithLifecycle()

    var showEditHeaderDialog by remember { mutableStateOf(false) }
    var showSummaryCard by remember { mutableStateOf(false) }
    var showChecklistCard by remember { mutableStateOf(false) }
    var isTablePreviewMode by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }
    var exportResult by remember { mutableStateOf<ExportResult?>(null) }
    var itemToDelete by remember { mutableStateOf<AssetItem?>(null) }
    var isInspectingImport by remember { mutableStateOf(false) }
    var pendingImport by remember { mutableStateOf<Pair<Uri, ImportedAlbumInspection>?>(null) }

    val importPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isInspectingImport = true
                try {
                    val inspection = ExistingAlbumImporter.inspectAlbumUri(context, uri)
                    pendingImport = uri to inspection
                } catch (e: Exception) {
                    snackbarHostState.showSnackbar(
                        e.localizedMessage ?: "No se pudo leer el archivo Word o Excel."
                    )
                } finally {
                    isInspectingImport = false
                }
            }
        }
    }

    val launchImportPicker = {
        importPicker.launch(
            arrayOf(
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/octet-stream"
            )
        )
    }

    val currentAlbum = (albumState as? UiState.Success)?.data
    val currentItems = (itemsState as? UiState.Success)?.data.orEmpty()

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Volver"
                        )
                    }
                },
                title = {
                    Column {
                        Text(
                            text = if (!currentAlbum?.actaNumber.isNullOrBlank()) {
                                "Acta No. ${currentAlbum.actaNumber}"
                            } else {
                                "Álbum de Bajas"
                            },
                            style = MaterialTheme.typography.titleLarge,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${currentItems.size} elementos registrados",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                actions = {
                    if (currentAlbum != null) {
                        IconButton(
                            onClick = launchImportPicker,
                            enabled = !isInspectingImport && !isSaving,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("import_into_album_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.UploadFile,
                                contentDescription = "Importar elementos desde Word o Excel"
                            )
                        }
                        IconButton(
                            onClick = { isTablePreviewMode = !isTablePreviewMode },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("preview_table_button")
                        ) {
                            Icon(
                                imageVector = if (isTablePreviewMode) Icons.Filled.ViewAgenda else Icons.Filled.TableRows,
                                contentDescription = "Alternar vista tabla"
                            )
                        }
                        IconButton(
                            onClick = { showEditHeaderDialog = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("edit_album_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Edit,
                                contentDescription = "Editar encabezado del acta"
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        floatingActionButton = {
            if (currentAlbum != null) {
                ExtendedFloatingActionButton(
                    onClick = {
                        val nextOrder = (currentItems.maxOfOrNull { it.orderIndex } ?: 0L) + 1L
                        onAddItem(nextOrder, currentItems.size.toLong())
                    },
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text("Registrar Elemento") },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.testTag("add_item_fab")
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 860.dp)
                    .fillMaxSize()
            ) {
                if (albumState is UiState.Loading || itemsState is UiState.Loading) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else if (currentAlbum == null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("El acta solicitada ya no está disponible.")
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 12.dp,
                            bottom = 100.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Export Action Card
                        item {
                            ExportActionPanel(
                                itemCount = currentItems.size,
                                isExporting = isExporting,
                                onExportWord = {
                                    scope.launch {
                                        isExporting = true
                                        try {
                                            val bytes = WordDocxExporter.generateDocx(context, currentAlbum, currentItems)
                                            val safeActa = currentAlbum.actaNumber.ifBlank { "Acta" }
                                                .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
                                            val res = ReportSaveHelper.saveAndPrepareShare(
                                                context = context,
                                                fileName = "Album_Bajas_${safeActa}.docx",
                                                mimeType = ReportSaveHelper.MIME_DOCX,
                                                bytes = bytes
                                            )
                                            viewModel.markExported()
                                            exportResult = res
                                        } catch (e: Exception) {
                                            snackbarHostState.showSnackbar("Error al generar Word: ${e.localizedMessage}")
                                        } finally {
                                            isExporting = false
                                        }
                                    }
                                },
                                onExportPdf = {
                                    scope.launch {
                                        isExporting = true
                                        try {
                                            val bytes = PdfAlbumExporter.generatePdf(context, currentAlbum, currentItems)
                                            val safeActa = currentAlbum.actaNumber.ifBlank { "Acta" }
                                                .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
                                            val res = ReportSaveHelper.saveAndPrepareShare(
                                                context = context,
                                                fileName = "Album_Bajas_${safeActa}.pdf",
                                                mimeType = ReportSaveHelper.MIME_PDF,
                                                bytes = bytes
                                            )
                                            viewModel.markExported()
                                            exportResult = res
                                        } catch (e: Exception) {
                                            snackbarHostState.showSnackbar("Error al generar PDF: ${e.localizedMessage}")
                                        } finally {
                                            isExporting = false
                                        }
                                    }
                                },
                                onExportExcel = {
                                    scope.launch {
                                        isExporting = true
                                        try {
                                            val bytes = ExcelXlsxExporter.generateXlsx(context, currentAlbum, currentItems)
                                            val safeActa = currentAlbum.actaNumber.ifBlank { "Acta" }
                                                .replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
                                            val res = ReportSaveHelper.saveAndPrepareShare(
                                                context = context,
                                                fileName = "Reporte_Bajas_${safeActa}.xlsx",
                                                mimeType = ReportSaveHelper.MIME_XLSX,
                                                bytes = bytes
                                            )
                                            viewModel.markExported()
                                            exportResult = res
                                        } catch (e: Exception) {
                                            snackbarHostState.showSnackbar("Error al generar Excel: ${e.localizedMessage}")
                                        } finally {
                                            isExporting = false
                                        }
                                    }
                                }
                            )
                        }

                        // Instructivo 006 - Lista de Chequeo 13 Documentos
                        item {
                            InstructivoChecklistCard(
                                completedSteps = currentAlbum.completedStepsSet(),
                                expanded = showChecklistCard,
                                onToggleExpand = { showChecklistCard = !showChecklistCard },
                                onToggleStep = { stepNumber ->
                                    viewModel.toggleChecklistStep(
                                        currentMask = currentAlbum.checklistMask,
                                        stepNumber = stepNumber,
                                        onError = { msg ->
                                            scope.launch { snackbarHostState.showSnackbar(msg) }
                                        }
                                    )
                                }
                            )
                        }

                        // Automated Detailed Technical & Financial Summary Panel
                        if (currentItems.isNotEmpty()) {
                            item {
                                TechnicalSummaryCard(
                                    items = currentItems,
                                    expanded = showSummaryCard,
                                    onToggle = { showSummaryCard = !showSummaryCard }
                                )
                            }
                        }

                        if (currentItems.isEmpty()) {
                            item {
                                EmptyItemsCard(
                                    onAddClick = { onAddItem(1L, 0L) },
                                    onImportClick = launchImportPicker
                                )
                            }
                        } else if (isTablePreviewMode) {
                            item {
                                OfficialTablePreview(
                                    album = currentAlbum,
                                    items = currentItems,
                                    onItemClick = onEditItem
                                )
                            }
                        } else {
                            items(currentItems, key = { it.id }) { item ->
                                AssetItemCard(
                                    item = item,
                                    onEdit = { onEditItem(item) },
                                    onDelete = { itemToDelete = item }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditHeaderDialog && currentAlbum != null) {
        CreateAlbumDialog(
            isBusy = isSaving,
            initialAlbum = currentAlbum,
            onDismiss = { showEditHeaderDialog = false },
            onConfirm = { header, locDate, actaNo, title, unit, officer, resNo, guticChief, warehouseKeeper, envManager, sapDate ->
                viewModel.updateAlbumMetadata(
                    entityHeader = header,
                    locationDate = locDate,
                    actaNumber = actaNo,
                    documentTitle = title,
                    warehouseUnit = unit,
                    responsibleOfficer = officer,
                    resolutionNumber = resNo,
                    guticChief = guticChief,
                    warehouseKeeper = warehouseKeeper,
                    environmentalManager = envManager,
                    sapReportDate = sapDate,
                    status = currentAlbum.statusEnum,
                    onSuccess = {
                        showEditHeaderDialog = false
                        scope.launch { snackbarHostState.showSnackbar("Encabezado actualizado") }
                    },
                    onError = { msg ->
                        scope.launch { snackbarHostState.showSnackbar(msg) }
                    }
                )
            }
        )
    }

    exportResult?.let { result ->
        AlertDialog(
            onDismissRequest = { exportResult = null },
            title = { Text("Reporte Generado") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = result.fileName,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Guardado en: ${result.savedLocationText}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Incluye la tabla fotográfica completa y el reporte técnico detallado.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        ReportSaveHelper.launchShareIntent(context, result)
                    }
                ) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Compartir")
                }
            },
            dismissButton = {
                Row {
                    TextButton(
                        onClick = {
                            ReportSaveHelper.launchViewIntent(context, result)
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Abrir")
                    }
                    TextButton(onClick = { exportResult = null }) {
                        Text("Cerrar")
                    }
                }
            }
        )
    }

    itemToDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { itemToDelete = null },
            title = { Text("Eliminar Elemento #${item.orderIndex}") },
            text = {
                Text("¿Eliminar ${item.assetName} (Serie: ${item.serialNumber})? Los demás elementos se renumerarán automáticamente.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteItem(item.id, currentItems) { msg ->
                            scope.launch { snackbarHostState.showSnackbar(msg) }
                        }
                        itemToDelete = null
                    }
                ) {
                    Text("Eliminar")
                }
            },
            dismissButton = {
                TextButton(onClick = { itemToDelete = null }) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (isInspectingImport) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Analizando documento") },
            text = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                    Text(
                        text = "Leyendo tabla de activos y fotografías del archivo...",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            },
            confirmButton = {}
        )
    }

    pendingImport?.let { (uri, inspection) ->
        val nextOrder = (currentItems.maxOfOrNull { it.orderIndex } ?: 0L) + 1L
        ImportAlbumDialog(
            inspection = inspection,
            isNewAlbum = false,
            startingOrderIndex = nextOrder,
            importProgress = importProgress,
            onDismiss = { pendingImport = null },
            onConfirm = { _, _, _, _, _, _, normalize ->
                viewModel.importIntoExistingAlbum(
                    context = context,
                    uri = uri,
                    inspection = inspection,
                    startingOrderIndex = nextOrder,
                    currentTotalCount = currentItems.size.toLong(),
                    normalizeForInstructivo = normalize,
                    onSuccess = { importedCount ->
                        pendingImport = null
                        val nextAfterImport = nextOrder + importedCount.toLong()
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                "Se agregaron $importedCount elementos. Siguiente disponible: #$nextAfterImport."
                            )
                        }
                    },
                    onError = { msg ->
                        scope.launch { snackbarHostState.showSnackbar(msg) }
                    }
                )
            }
        )
    }
}

@Composable
private fun ExportActionPanel(
    itemCount: Int,
    isExporting: Boolean,
    onExportWord: () -> Unit,
    onExportPdf: () -> Unit,
    onExportExcel: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Expediente RAEE (Instructivo 006 OFTIC)",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = if (itemCount == 0) {
                    "Registra al menos 1 elemento con sus fotografías para generar Word (5 secciones), PDF o Excel (5 hojas)."
                } else {
                    "$itemCount elementos listos: Anexo 1 HD, Num. 4 Consolidada, Num. 6 SAP-SILOG y Num. 12 Entrega RAEE."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onExportWord,
                    enabled = itemCount > 0 && !isExporting,
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("export_word_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFF1D4ED8)
                    )
                ) {
                    if (isExporting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = Color.White,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(Icons.Filled.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Word", maxLines = 1)
                    }
                }

                Button(
                    onClick = onExportPdf,
                    enabled = itemCount > 0 && !isExporting,
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("export_pdf_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFB91C1C)
                    )
                ) {
                    if (isExporting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = Color.White,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(Icons.Filled.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("PDF", maxLines = 1)
                    }
                }

                Button(
                    onClick = onExportExcel,
                    enabled = itemCount > 0 && !isExporting,
                    contentPadding = PaddingValues(horizontal = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("export_excel_button"),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = EmeraldSuccess
                    )
                ) {
                    if (isExporting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            color = Color.White,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(Icons.Filled.TableChart, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(5.dp))
                        Text("Excel", maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun InstructivoChecklistCard(
    completedSteps: Set<Int>,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    onToggleStep: (Int) -> Unit
) {
    val progress = completedSteps.size / 13f
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggleExpand)
            .testTag("instructivo_checklist_card"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Checklist,
                        contentDescription = null,
                        tint = EmeraldSuccess
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(
                            text = "Lista de Chequeo OFTIC (${completedSteps.size}/13)",
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            text = "Anexo 2 Instructivo 006 - Documentos soporte",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(RoundedCornerShape(999.dp)),
                color = EmeraldSuccess
            )

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    INSTRUCTIVO_006_STEPS.forEach { step ->
                        val isChecked = completedSteps.contains(step.number)
                        Surface(
                            color = if (isChecked) {
                                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onToggleStep(step.number) }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = isChecked,
                                    onCheckedChange = { onToggleStep(step.number) }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${step.number}. ${step.title}",
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = "${step.code} • ${step.detail}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TechnicalSummaryCard(
    items: List<AssetItem>,
    expanded: Boolean,
    onToggle: () -> Unit
) {
    val byCondition = remember(items) {
        ConditionState.entries.map { st -> st.label to items.count { it.conditionEnum == st } }
            .filter { it.second > 0 }
    }
    val byAssetName = remember(items) {
        items.groupBy { it.assetName }
            .mapValues { it.value.size }
            .toList()
            .sortedByDescending { it.second }
    }
    val totalAcquisition = remember(items) { items.sumOf { it.acquisitionValue } }
    val totalBook = remember(items) { items.sumOf { it.bookValue } }
    val wipeCount = remember(items) {
        items.count { it.wipeMethodEnum != SecureWipeMethod.NO_APLICA }
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.Assessment,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Resumen Técnico y Contable",
                        style = MaterialTheme.typography.titleSmall
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                    contentDescription = null
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "Total Valor Adquisición", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = formatCurrencyDisplay(totalAcquisition),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "Total Valor Contable", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = formatCurrencyDisplay(totalBook),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(text = "Con Borrado Seguro (1DT-FR-0009)", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = "$wipeCount de ${items.size}",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    HorizontalDivider()
                    Text(
                        text = "Por Denominación:",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    byAssetName.forEach { (name, count) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(text = name, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = "$count uds.",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    HorizontalDivider()
                    Text(
                        text = "Por Estado Técnico:",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    byCondition.forEach { (label, count) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(text = label, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = count.toString(),
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatCurrencyDisplay(amount: Double): String {
    val nf = NumberFormat.getNumberInstance(Locale.forLanguageTag("es-CO")).apply {
        minimumFractionDigits = 2
        maximumFractionDigits = 2
    }
    return "$${nf.format(amount)}"
}

@Composable
private fun AssetItemCard(
    item: AssetItem,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit)
            .testTag("asset_item_card_${item.orderIndex}"),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.5.dp)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        color = MaterialTheme.colorScheme.primary,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = "#${item.orderIndex}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = item.assetName,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = buildString {
                                append("SERIE: ${item.serialNumber}")
                                if (item.fixedAssetCode.isNotBlank()) {
                                    append(" • AF: ${item.fixedAssetCode}")
                                }
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMono),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Row {
                    IconButton(
                        onClick = onEdit,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Edit,
                            contentDescription = "Editar elemento"
                        )
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.minimumInteractiveComponentSize()
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteOutline,
                            contentDescription = "Eliminar elemento",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Dual Photo Thumbnails (Inventory label + Physical Asset)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                PhotoPreviewBox(
                    label = "Foto No. Inventario",
                    localPath = item.inventoryPhotoLocalPath,
                    base64Backup = item.inventoryPhotoBase64,
                    modifier = Modifier.weight(1f)
                )
                PhotoPreviewBox(
                    label = "Foto Activo Fijo",
                    localPath = item.assetPhotoLocalPath,
                    base64Backup = item.assetPhotoBase64,
                    modifier = Modifier.weight(1f)
                )
            }

            val detailsText = listOfNotNull(
                item.brandModel.takeIf { it.isNotBlank() },
                item.conditionEnum.label,
                item.bookValue.takeIf { it > 0.0 }?.let { "Contable: ${formatCurrencyDisplay(it)}" },
                item.wipeMethodEnum.takeIf { it != SecureWipeMethod.NO_APLICA }?.label,
                item.observations.takeIf { it.isNotBlank() }
            ).joinToString(" • ")

            if (detailsText.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = detailsText,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun PhotoPreviewBox(
    label: String,
    localPath: String,
    base64Backup: String,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(4f / 3f)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            AssetPhotoImage(
                localPath = localPath,
                base64Backup = base64Backup,
                contentDescription = label,
                modifier = Modifier.fillMaxSize()
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun AssetPhotoImage(
    localPath: String,
    base64Backup: String,
    contentDescription: String,
    modifier: Modifier = Modifier
) {
    val localFile = remember(localPath) {
        if (localPath.isNotBlank()) File(localPath).takeIf { it.exists() && it.length() > 0L } else null
    }
    if (localFile != null) {
        AsyncImage(
            model = localFile,
            contentDescription = contentDescription,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else if (base64Backup.isNotBlank()) {
        val bitmap = remember(base64Backup) {
            try {
                val bytes = Base64.decode(base64Backup, Base64.DEFAULT)
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            } catch (_: Exception) {
                null
            }
        }
        if (bitmap != null) {
            Image(
                bitmap = bitmap,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = modifier
            )
        } else {
            Icon(
                imageVector = Icons.Filled.PhotoCamera,
                contentDescription = contentDescription,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    } else {
        Icon(
            imageVector = Icons.Filled.PhotoCamera,
            contentDescription = contentDescription,
            tint = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun OfficialTablePreview(
    album: Album,
    items: List<AssetItem>,
    onItemClick: (AssetItem) -> Unit
) {
    val hScroll = rememberScrollState()
    var selectedTableTab by remember { mutableIntStateOf(0) }

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedTableTab == 0,
                    onClick = { selectedTableTab = 0 },
                    label = { Text("Anexo 1: Álbum") }
                )
                FilterChip(
                    selected = selectedTableTab == 1,
                    onClick = { selectedTableTab = 1 },
                    label = { Text("Num. 4: Consolidada") }
                )
                FilterChip(
                    selected = selectedTableTab == 2,
                    onClick = { selectedTableTab = 2 },
                    label = { Text("Num. 6: SAP-SILOG") }
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = album.entityHeader,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF102033)
            )
            if (album.locationDate.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = album.locationDate,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF334155)
                )
            }
            Spacer(modifier = Modifier.height(6.dp))

            val headerSubtitle = when (selectedTableTab) {
                0 -> if (album.actaNumber.isNotBlank() && album.documentTitle.contains("_______")) {
                    album.documentTitle.replace("_______", album.actaNumber)
                } else album.documentTitle
                1 -> "NUMERAL 4 — ACTA ELECTRÓNICA CONSOLIDADA EVALUACIÓN TÉCNICA"
                else -> "NUMERAL 6 (1DS-RS-0001) — REPORTE DE INVENTARIO SAP - SILOG ${album.sapReportDate}"
            }
            Text(
                text = headerSubtitle,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF102033)
            )
            Spacer(modifier = Modifier.height(10.dp))

            Column(modifier = Modifier.horizontalScroll(hScroll)) {
                when (selectedTableTab) {
                    0 -> {
                        Row(
                            modifier = Modifier
                                .background(Color(0xFFD6DCE5))
                                .border(1.dp, Color(0xFF334155))
                        ) {
                            TableHeaderCell("No.", 46.dp)
                            TableHeaderCell("DENOMINACIÓN\nDEL ACTIVO FIJO", 130.dp)
                            TableHeaderCell("NÚMERO DE\nSERIE", 120.dp)
                            TableHeaderCell("FOTO NÚMERO DE\nINVENTARIO", 150.dp)
                            TableHeaderCell("FOTO ACTIVO\nFIJO", 150.dp)
                        }

                        items.forEach { item ->
                            Row(
                                modifier = Modifier
                                    .border(0.5.dp, Color(0xFF475569))
                                    .clickable { onItemClick(item) },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TableBodyCell(item.orderIndex.toString(), 46.dp)
                                TableBodyCell(item.assetName, 130.dp, bold = true)
                                TableBodyCell(item.serialNumber, 120.dp)
                                Box(
                                    modifier = Modifier
                                        .width(150.dp)
                                        .height(108.dp)
                                        .border(0.5.dp, Color(0xFF94A3B8))
                                        .padding(6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AssetPhotoImage(
                                        localPath = item.inventoryPhotoLocalPath,
                                        base64Backup = item.inventoryPhotoBase64,
                                        contentDescription = "Foto Inventario ${item.orderIndex}",
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .width(150.dp)
                                        .height(108.dp)
                                        .border(0.5.dp, Color(0xFF94A3B8))
                                        .padding(6.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    AssetPhotoImage(
                                        localPath = item.assetPhotoLocalPath,
                                        base64Backup = item.assetPhotoBase64,
                                        contentDescription = "Foto Activo ${item.orderIndex}",
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        }
                    }

                    1 -> {
                        Row(
                            modifier = Modifier
                                .background(Color(0xFFD6DCE5))
                                .border(1.dp, Color(0xFF334155))
                        ) {
                            TableHeaderCell("No.", 44.dp)
                            TableHeaderCell("ACTIVO FIJO", 105.dp)
                            TableHeaderCell("DENOMINACIÓN\nACTIVO FIJO", 130.dp)
                            TableHeaderCell("DESCRIPCIÓN\nACCESORIOS", 145.dp)
                            TableHeaderCell("No. SERIE", 110.dp)
                            TableHeaderCell("No. INVENTARIO", 110.dp)
                            TableHeaderCell("VALOR\nCONTABLE", 115.dp)
                        }

                        items.forEach { item ->
                            Row(
                                modifier = Modifier
                                    .border(0.5.dp, Color(0xFF475569))
                                    .clickable { onItemClick(item) },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TableBodyCell(item.orderIndex.toString(), 44.dp, height = 64.dp)
                                TableBodyCell(item.fixedAssetCode.ifBlank { "-" }, 105.dp, height = 64.dp)
                                TableBodyCell(item.assetName, 130.dp, bold = true, height = 64.dp)
                                TableBodyCell(
                                    item.accessoriesDescription.ifBlank { item.brandModel }.ifBlank { "-" },
                                    145.dp,
                                    height = 64.dp
                                )
                                TableBodyCell(item.serialNumber, 110.dp, height = 64.dp)
                                TableBodyCell(item.inventoryPlate.ifBlank { "-" }, 110.dp, height = 64.dp)
                                TableBodyCell(formatCurrencyDisplay(item.bookValue), 115.dp, bold = true, height = 64.dp)
                            }
                        }

                        Row(
                            modifier = Modifier
                                .background(Color(0xFFE2E8F0))
                                .border(0.5.dp, Color(0xFF334155)),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TableBodyCell("", 44.dp, height = 44.dp)
                            TableBodyCell("", 105.dp, height = 44.dp)
                            TableBodyCell("TOTAL", 130.dp, bold = true, height = 44.dp)
                            TableBodyCell("${items.size} elementos", 145.dp, height = 44.dp)
                            TableBodyCell("", 110.dp, height = 44.dp)
                            TableBodyCell("", 110.dp, height = 44.dp)
                            TableBodyCell(
                                formatCurrencyDisplay(items.sumOf { it.bookValue }),
                                115.dp,
                                bold = true,
                                height = 44.dp
                            )
                        }
                    }

                    else -> {
                        Row(
                            modifier = Modifier
                                .background(Color(0xFFD6DCE5))
                                .border(1.dp, Color(0xFF334155))
                        ) {
                            TableHeaderCell("No.", 44.dp)
                            TableHeaderCell("DENOMINACIÓN", 135.dp)
                            TableHeaderCell("NÚMERO DE\nSERIE", 115.dp)
                            TableHeaderCell("NÚMERO DE\nINVENTARIO", 115.dp)
                            TableHeaderCell("VALOR\nADQUISICIÓN", 120.dp)
                            TableHeaderCell("VALOR\nCONTABLE", 120.dp)
                        }

                        items.forEach { item ->
                            Row(
                                modifier = Modifier
                                    .border(0.5.dp, Color(0xFF475569))
                                    .clickable { onItemClick(item) },
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TableBodyCell(item.orderIndex.toString(), 44.dp, height = 64.dp)
                                TableBodyCell(item.assetName, 135.dp, bold = true, height = 64.dp)
                                TableBodyCell(item.serialNumber, 115.dp, height = 64.dp)
                                TableBodyCell(item.inventoryPlate.ifBlank { "-" }, 115.dp, height = 64.dp)
                                TableBodyCell(formatCurrencyDisplay(item.acquisitionValue), 120.dp, height = 64.dp)
                                TableBodyCell(formatCurrencyDisplay(item.bookValue), 120.dp, bold = true, height = 64.dp)
                            }
                        }

                        Row(
                            modifier = Modifier
                                .background(Color(0xFFE2E8F0))
                                .border(0.5.dp, Color(0xFF334155)),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TableBodyCell("", 44.dp, height = 44.dp)
                            TableBodyCell("VALOR TOTAL", 135.dp, bold = true, height = 44.dp)
                            TableBodyCell("", 115.dp, height = 44.dp)
                            TableBodyCell("", 115.dp, height = 44.dp)
                            TableBodyCell(
                                formatCurrencyDisplay(items.sumOf { it.acquisitionValue }),
                                120.dp,
                                bold = true,
                                height = 44.dp
                            )
                            TableBodyCell(
                                formatCurrencyDisplay(items.sumOf { it.bookValue }),
                                120.dp,
                                bold = true,
                                height = 44.dp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TableHeaderCell(text: String, width: androidx.compose.ui.unit.Dp) {
    Box(
        modifier = Modifier
            .width(width)
            .height(48.dp)
            .border(0.5.dp, Color(0xFF334155))
            .padding(4.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF0F172A),
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun TableBodyCell(
    text: String,
    width: androidx.compose.ui.unit.Dp,
    bold: Boolean = false,
    height: androidx.compose.ui.unit.Dp = 108.dp
) {
    Box(
        modifier = Modifier
            .width(width)
            .height(height)
            .border(0.5.dp, Color(0xFF94A3B8))
            .padding(6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            color = Color(0xFF0F172A),
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun EmptyItemsCard(
    onAddClick: () -> Unit,
    onImportClick: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.Filled.PhotoCamera,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(44.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = "Acta lista para registrar elementos",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Toma la foto de la etiqueta de inventario para leer la serie automáticamente con OCR, o importa tu álbum en proceso en Word/Excel.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(16.dp))
            FilledTonalButton(
                onClick = onAddClick,
                modifier = Modifier.fillMaxWidth().height(48.dp)
            ) {
                Icon(Icons.Filled.Add, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Registrar Primer Elemento")
            }
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = onImportClick,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("empty_detail_import_button")
            ) {
                Icon(Icons.Filled.UploadFile, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Importar en proceso (.docx / .xlsx)")
            }
        }
    }
}
