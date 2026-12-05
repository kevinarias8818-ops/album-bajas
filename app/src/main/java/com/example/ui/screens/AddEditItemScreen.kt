package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.AssetItem
import com.example.data.model.ConditionState
import com.example.data.model.SecureWipeMethod
import com.example.ui.theme.EmeraldSuccessContainer
import com.example.ui.theme.JetBrainsMono
import com.example.ui.theme.OnEmeraldSuccessContainer
import com.example.ui.viewmodel.AlbumDetailViewModel
import com.example.util.PhotoStorageManager
import com.example.util.SerialOcrScanner
import kotlinx.coroutines.launch

private val QUICK_ASSET_NAMES = listOf(
    "COMPUTADOR",
    "MONITOR",
    "IMPRESORA",
    "PORTÁTIL",
    "UPS",
    "SWITCH",
    "RADIO DE COMUNICACIONES",
    "TECLADO Y MOUSE",
    "ESCÁNER"
)

private fun formatEditableAmount(value: Double): String {
    if (value <= 0.0) return ""
    return if (value % 1.0 == 0.0) value.toLong().toString() else value.toString()
}

private fun parseCurrencyInput(raw: String): Double {
    val cleaned = raw.trim().replace("$", "").replace(" ", "")
    if (cleaned.isEmpty()) return 0.0
    val normalized = if (cleaned.contains(",") && !cleaned.contains(".")) {
        cleaned.replace(",", ".")
    } else {
        cleaned.replace(",", "")
    }
    return normalized.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddEditItemScreen(
    viewModel: AlbumDetailViewModel,
    editingItem: AssetItem?,
    initialOrderIndex: Long,
    currentItemsCount: Long,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()

    var orderIndex by remember(editingItem, initialOrderIndex) {
        mutableStateOf(editingItem?.orderIndex ?: initialOrderIndex)
    }
    var fixedAssetCode by remember(editingItem) {
        mutableStateOf(editingItem?.fixedAssetCode ?: "")
    }
    var assetName by remember(editingItem) {
        mutableStateOf(editingItem?.assetName ?: "COMPUTADOR")
    }
    var accessoriesDescription by remember(editingItem) {
        mutableStateOf(editingItem?.accessoriesDescription ?: "")
    }
    var serialNumber by remember(editingItem) {
        mutableStateOf(editingItem?.serialNumber ?: "")
    }
    var inventoryPlate by remember(editingItem) {
        mutableStateOf(editingItem?.inventoryPlate ?: "")
    }
    var brandModel by remember(editingItem) {
        mutableStateOf(editingItem?.brandModel ?: "")
    }
    var acquisitionValueText by remember(editingItem) {
        mutableStateOf(formatEditableAmount(editingItem?.acquisitionValue ?: 0.0))
    }
    var bookValueText by remember(editingItem) {
        mutableStateOf(formatEditableAmount(editingItem?.bookValue ?: 0.0))
    }
    var costCenter by remember(editingItem) {
        mutableStateOf(editingItem?.costCenter ?: "")
    }
    var conditionState by remember(editingItem) {
        mutableStateOf(editingItem?.conditionEnum ?: ConditionState.INSERVIBLE)
    }
    var secureWipeMethod by remember(editingItem) {
        mutableStateOf(editingItem?.wipeMethodEnum ?: SecureWipeMethod.NO_APLICA)
    }
    var storageMediumSerial by remember(editingItem) {
        mutableStateOf(editingItem?.storageMediumSerial ?: "")
    }
    var observations by remember(editingItem) {
        mutableStateOf(editingItem?.observations ?: "")
    }

    var invLocalPath by remember(editingItem) {
        mutableStateOf(editingItem?.inventoryPhotoLocalPath ?: "")
    }
    var invBase64 by remember(editingItem) {
        mutableStateOf(editingItem?.inventoryPhotoBase64 ?: "")
    }
    var invPhotoDims by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    var actLocalPath by remember(editingItem) {
        mutableStateOf(editingItem?.assetPhotoLocalPath ?: "")
    }
    var actBase64 by remember(editingItem) {
        mutableStateOf(editingItem?.assetPhotoBase64 ?: "")
    }
    var actPhotoDims by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    var isScanningOcr by remember { mutableStateOf(false) }
    var ocrCandidates by remember { mutableStateOf<List<String>>(emptyList()) }
    var pendingInvCameraUri by remember { mutableStateOf<Uri?>(null) }
    var pendingActCameraUri by remember { mutableStateOf<Uri?>(null) }

    fun handleInventoryPhotoUri(uri: Uri) {
        scope.launch {
            isScanningOcr = true
            try {
                val processed = PhotoStorageManager.importAndCompressPhoto(context, uri, "inv")
                invLocalPath = processed.localPath
                invBase64 = processed.base64Backup
                invPhotoDims = processed.widthPx to processed.heightPx

                val ocr = SerialOcrScanner.scanLabelPhoto(context, uri)
                ocrCandidates = ocr.candidateSerials
                if (ocr.suggestedSerial.isNotBlank() && (serialNumber.isBlank() || editingItem == null)) {
                    serialNumber = ocr.suggestedSerial
                }
                if (ocr.suggestedInventoryPlate.isNotBlank() && inventoryPlate.isBlank()) {
                    inventoryPlate = ocr.suggestedInventoryPlate
                }
                if (ocr.suggestedFixedAssetCode.isNotBlank() && (fixedAssetCode.isBlank() || editingItem == null)) {
                    fixedAssetCode = ocr.suggestedFixedAssetCode
                }
                if (ocr.suggestedBrandModel.isNotBlank() && brandModel.isBlank()) {
                    brandModel = ocr.suggestedBrandModel
                }
                if (ocr.suggestedAssetName.isNotBlank() && editingItem == null) {
                    assetName = ocr.suggestedAssetName
                }
                if (ocr.candidateSerials.isNotEmpty()) {
                    snackbarHostState.showSnackbar("Serie detectada automáticamente: ${ocr.suggestedSerial}")
                }
            } catch (e: Exception) {
                snackbarHostState.showSnackbar(e.localizedMessage ?: "Error al procesar la foto")
            } finally {
                isScanningOcr = false
            }
        }
    }

    fun handleAssetPhotoUri(uri: Uri) {
        scope.launch {
            try {
                val processed = PhotoStorageManager.importAndCompressPhoto(context, uri, "act")
                actLocalPath = processed.localPath
                actBase64 = processed.base64Backup
                actPhotoDims = processed.widthPx to processed.heightPx
            } catch (e: Exception) {
                snackbarHostState.showSnackbar(e.localizedMessage ?: "Error al procesar la foto del activo")
            }
        }
    }

    val invCameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingInvCameraUri
        if (success && uri != null) handleInventoryPhotoUri(uri)
    }

    val invGalleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) handleInventoryPhotoUri(uri)
    }

    val actCameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        val uri = pendingActCameraUri
        if (success && uri != null) handleAssetPhotoUri(uri)
    }

    val actGalleryLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) handleAssetPhotoUri(uri)
    }

    fun submitItem(saveAndAddAnother: Boolean) {
        if (assetName.isBlank() || serialNumber.isBlank()) {
            scope.launch {
                snackbarHostState.showSnackbar("Ingresa la denominación y el número de serie.")
            }
            return
        }
        val parsedAcquisition = parseCurrencyInput(acquisitionValueText)
        val parsedBook = parseCurrencyInput(bookValueText)

        viewModel.saveItem(
            editingItemId = editingItem?.id,
            currentItemsCount = currentItemsCount,
            orderIndex = orderIndex,
            fixedAssetCode = fixedAssetCode,
            assetName = assetName,
            accessoriesDescription = accessoriesDescription,
            serialNumber = serialNumber,
            inventoryPlate = inventoryPlate,
            brandModel = brandModel,
            acquisitionValue = parsedAcquisition,
            bookValue = parsedBook,
            costCenter = costCenter,
            conditionState = conditionState,
            secureWipeMethod = secureWipeMethod,
            storageMediumSerial = if (secureWipeMethod == SecureWipeMethod.NO_APLICA) "" else storageMediumSerial,
            observations = observations,
            inventoryPhotoLocalPath = invLocalPath,
            assetPhotoLocalPath = actLocalPath,
            inventoryPhotoBase64 = invBase64,
            assetPhotoBase64 = actBase64,
            onSuccess = {
                if (saveAndAddAnother && editingItem == null) {
                    orderIndex += 1L
                    fixedAssetCode = ""
                    accessoriesDescription = ""
                    serialNumber = ""
                    inventoryPlate = ""
                    acquisitionValueText = ""
                    bookValueText = ""
                    storageMediumSerial = ""
                    observations = ""
                    invLocalPath = ""
                    invBase64 = ""
                    invPhotoDims = null
                    actLocalPath = ""
                    actBase64 = ""
                    actPhotoDims = null
                    ocrCandidates = emptyList()
                    scope.launch {
                        snackbarHostState.showSnackbar("Elemento guardado. Listo para el #${orderIndex}")
                    }
                } else {
                    onBack()
                }
            },
            onError = { msg ->
                scope.launch { snackbarHostState.showSnackbar(msg) }
            }
        )
    }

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
                    Text(
                        text = if (editingItem == null) "Registrar Elemento #$orderIndex" else "Editar Elemento #$orderIndex",
                        style = MaterialTheme.typography.titleLarge
                    )
                }
            )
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
                    .widthIn(max = 720.dp)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // 1. Foto Número de Inventario + OCR
                PhotoCaptureCard(
                    title = "1. Foto Número de Inventario / Etiqueta",
                    subtitle = "El escáner OCR leerá automáticamente el número de serie y Activo Fijo.",
                    localPath = invLocalPath,
                    base64Backup = invBase64,
                    photoDims = invPhotoDims,
                    isProcessing = isScanningOcr,
                    onCameraClick = {
                        val (uri, _) = PhotoStorageManager.createCameraTempUri(context)
                        pendingInvCameraUri = uri
                        invCameraLauncher.launch(uri)
                    },
                    onGalleryClick = {
                        invGalleryLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    cameraTestTag = "inv_camera_button",
                    galleryTestTag = "inv_gallery_button"
                )

                if (ocrCandidates.isNotEmpty()) {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.QrCodeScanner,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Series / Códigos detectados (toca para usar):",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ocrCandidates.forEach { candidate ->
                                AssistChip(
                                    onClick = { serialNumber = candidate },
                                    label = {
                                        Text(
                                            text = candidate,
                                            fontFamily = JetBrainsMono
                                        )
                                    },
                                    leadingIcon = {
                                        if (serialNumber == candidate) {
                                            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                        }
                                    }
                                )
                            }
                        }
                    }
                }

                // 2. Foto Activo Fijo
                PhotoCaptureCard(
                    title = "2. Foto Activo Fijo (Equipo completo)",
                    subtitle = "Formato HD 1280×720 a color requerido por Anexo 1 Instructivo 006.",
                    localPath = actLocalPath,
                    base64Backup = actBase64,
                    photoDims = actPhotoDims,
                    isProcessing = false,
                    onCameraClick = {
                        val (uri, _) = PhotoStorageManager.createCameraTempUri(context)
                        pendingActCameraUri = uri
                        actCameraLauncher.launch(uri)
                    },
                    onGalleryClick = {
                        actGalleryLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    },
                    cameraTestTag = "asset_camera_button",
                    galleryTestTag = "asset_gallery_button"
                )

                // 3. Asset Details Form
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "3. Datos del Activo Fijo (Instructivo 006)",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )

                        // Quick asset name chips
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            QUICK_ASSET_NAMES.forEach { preset ->
                                FilterChip(
                                    selected = assetName.equals(preset, ignoreCase = true),
                                    onClick = { assetName = preset },
                                    label = { Text(preset) }
                                )
                            }
                        }

                        OutlinedTextField(
                            value = assetName,
                            onValueChange = { assetName = it.uppercase() },
                            label = { Text("Denominación del Activo Fijo *") },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("asset_name_input")
                        )

                        OutlinedTextField(
                            value = serialNumber,
                            onValueChange = { serialNumber = it.uppercase() },
                            label = { Text("Número de Serie *") },
                            textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = JetBrainsMono),
                            trailingIcon = {
                                if (isScanningOcr) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Filled.AutoAwesome, contentDescription = "OCR")
                                }
                            },
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("serial_number_input")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = fixedAssetCode,
                                onValueChange = { fixedAssetCode = it.uppercase() },
                                label = { Text("Activo Fijo SAP") },
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("fixed_asset_code_input")
                            )
                            OutlinedTextField(
                                value = inventoryPlate,
                                onValueChange = { inventoryPlate = it.uppercase() },
                                label = { Text("No. Inventario") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = brandModel,
                                onValueChange = { brandModel = it },
                                label = { Text("Marca / Modelo") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedTextField(
                                value = costCenter,
                                onValueChange = { costCenter = it.uppercase() },
                                label = { Text("Centro de Costo") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        OutlinedTextField(
                            value = accessoriesDescription,
                            onValueChange = { accessoriesDescription = it },
                            label = { Text("Descripción Adicional / Accesorios (Num. 4)") },
                            placeholder = { Text("Ej. Incluye teclado, mouse y cable de poder") },
                            minLines = 2,
                            maxLines = 3,
                            modifier = Modifier.fillMaxWidth()
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedTextField(
                                value = acquisitionValueText,
                                onValueChange = { acquisitionValueText = it },
                                label = { Text("Valor Adquisición $") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("acquisition_value_input")
                            )
                            OutlinedTextField(
                                value = bookValueText,
                                onValueChange = { bookValueText = it },
                                label = { Text("Valor Contable $") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                singleLine = true,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("book_value_input")
                            )
                        }

                        Text(
                            text = "Estado Técnico",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ConditionState.entries.forEach { state ->
                                FilterChip(
                                    selected = conditionState == state,
                                    onClick = { conditionState = state },
                                    label = { Text(state.label) }
                                )
                            }
                        }

                        HorizontalDivider()

                        Text(
                            text = "Borrado Seguro de Información (1DT-FR-0008 / 0009)",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SecureWipeMethod.entries.forEach { method ->
                                FilterChip(
                                    selected = secureWipeMethod == method,
                                    onClick = { secureWipeMethod = method },
                                    label = { Text(method.label) }
                                )
                            }
                        }

                        if (secureWipeMethod != SecureWipeMethod.NO_APLICA) {
                            OutlinedTextField(
                                value = storageMediumSerial,
                                onValueChange = { storageMediumSerial = it.uppercase() },
                                label = { Text("Serial Disco Duro / SSD (1DT-FR-0009)") },
                                textStyle = MaterialTheme.typography.bodyLarge.copy(fontFamily = JetBrainsMono),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        OutlinedTextField(
                            value = observations,
                            onValueChange = { observations = it },
                            label = { Text("Observaciones técnicas / Concepto 1LF-FR-0090") },
                            minLines = 2,
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                // Action Buttons
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = { submitItem(saveAndAddAnother = false) },
                        enabled = !isSaving && assetName.isNotBlank() && serialNumber.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("save_item_button"),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        if (isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text(if (editingItem == null) "Guardar Elemento" else "Actualizar Elemento")
                        }
                    }

                    if (editingItem == null) {
                        OutlinedButton(
                            onClick = { submitItem(saveAndAddAnother = true) },
                            enabled = !isSaving && assetName.isNotBlank() && serialNumber.isNotBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("save_and_next_button"),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("Guardar y Registrar Siguiente (#${orderIndex + 1})")
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun PhotoCaptureCard(
    title: String,
    subtitle: String,
    localPath: String,
    base64Backup: String,
    photoDims: Pair<Int, Int>?,
    isProcessing: Boolean,
    onCameraClick: () -> Unit,
    onGalleryClick: () -> Unit,
    cameraTestTag: String,
    galleryTestTag: String
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (photoDims != null) {
                    val (w, h) = photoDims
                    val isHd = maxOf(w, h) >= 1280 && minOf(w, h) >= 720
                    Surface(
                        color = if (isHd) EmeraldSuccessContainer else MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(999.dp)
                    ) {
                        Text(
                            text = if (isHd) "HD ${w}×${h} ✓" else "${w}×${h} px",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isHd) OnEmeraldSuccessContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))

            if (localPath.isNotBlank() || base64Backup.isNotBlank()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 10f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    AssetPhotoImage(
                        localPath = localPath,
                        base64Backup = base64Backup,
                        contentDescription = title,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (isProcessing) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.88f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Escaneando serie OCR...", style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onCameraClick,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag(cameraTestTag),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Filled.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Cámara")
                }

                OutlinedButton(
                    onClick = onGalleryClick,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag(galleryTestTag),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Filled.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Galería")
                }
            }
        }
    }
}
