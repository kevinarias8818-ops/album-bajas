package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Badge
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.data.firebase.signOut
import com.example.data.model.Album
import com.example.data.model.AlbumStatus
import com.example.data.model.UiState
import com.example.export.ExistingAlbumImporter
import com.example.export.ImportedAlbumInspection
import com.example.ui.theme.AmberTertiary
import com.example.ui.theme.AmberTertiaryContainer
import com.example.ui.theme.EmeraldSuccess
import com.example.ui.theme.EmeraldSuccessContainer
import com.example.ui.theme.OnAmberTertiaryContainer
import com.example.ui.theme.OnEmeraldSuccessContainer
import com.example.ui.viewmodel.AlbumsListViewModel
import com.example.util.PhotoStorageManager
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumsListScreen(
    viewModel: AlbumsListViewModel,
    userEmail: String?,
    onOpenAlbum: (String) -> Unit,
    onSignedOut: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }
    val snackbarHostState = remember { SnackbarHostState() }

    val albumsState by viewModel.albumsState.collectAsStateWithLifecycle()
    val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
    val importProgress by viewModel.importProgress.collectAsStateWithLifecycle()

    var searchQuery by remember { mutableStateOf("") }
    var showCreateDialog by remember { mutableStateOf(false) }
    var showLogoDialog by remember { mutableStateOf(false) }
    var albumToDelete by remember { mutableStateOf<Album?>(null) }
    var logoVersion by remember { mutableStateOf(0) }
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

    val logoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    PhotoStorageManager.saveInstitutionLogo(context, uri)
                    logoVersion++
                    snackbarHostState.showSnackbar("Escudo institucional guardado para los reportes Word")
                } catch (e: Exception) {
                    snackbarHostState.showSnackbar(e.localizedMessage ?: "No se pudo guardar el logo")
                }
            }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Álbumes de Baja",
                            style = MaterialTheme.typography.titleLarge
                        )
                        if (!userEmail.isNullOrBlank()) {
                            Text(
                                text = userEmail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                actions = {
                    IconButton(
                        onClick = launchImportPicker,
                        enabled = !isInspectingImport && !isBusy,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("import_album_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.UploadFile,
                            contentDescription = "Importar álbum en proceso (.docx o .xlsx)"
                        )
                    }
                    IconButton(
                        onClick = { showLogoDialog = true },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("institution_logo_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Badge,
                            contentDescription = "Configurar escudo institucional"
                        )
                    }
                    IconButton(
                        onClick = {
                            signOut(credentialManager, scope) {
                                onSignedOut()
                            }
                        },
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("sign_out_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Logout,
                            contentDescription = "Cerrar sesión"
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface
                )
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { showCreateDialog = true },
                icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                text = { Text("Nueva Acta") },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("create_album_fab")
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
                    .widthIn(max = 760.dp)
                    .fillMaxSize()
            ) {
                when (val state = albumsState) {
                    is UiState.Loading -> {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator()
                        }
                    }

                    is UiState.Error -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.errorContainer
                                )
                            ) {
                                Text(
                                    text = state.message,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(18.dp)
                                )
                            }
                        }
                    }

                    is UiState.Success -> {
                        val allAlbums = state.data
                        val filtered = remember(allAlbums, searchQuery) {
                            val q = searchQuery.trim()
                            if (q.isEmpty()) allAlbums
                            else allAlbums.filter { album ->
                                album.actaNumber.contains(q, ignoreCase = true) ||
                                    album.documentTitle.contains(q, ignoreCase = true) ||
                                    album.warehouseUnit.contains(q, ignoreCase = true) ||
                                    album.locationDate.contains(q, ignoreCase = true)
                            }
                        }

                        if (allAlbums.isEmpty()) {
                            EmptyAlbumsView(
                                onCreateClick = { showCreateDialog = true },
                                onImportClick = launchImportPicker
                            )
                        } else {
                            val totalItems = allAlbums.sumOf { it.itemCount }
                            val exportedCount = allAlbums.count { it.statusEnum == AlbumStatus.EXPORTADO }

                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 12.dp,
                                    bottom = 96.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                item {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        StatPill(
                                            label = "Actas",
                                            value = allAlbums.size.toString(),
                                            modifier = Modifier.weight(1f)
                                        )
                                        StatPill(
                                            label = "Elementos",
                                            value = totalItems.toString(),
                                            modifier = Modifier.weight(1f)
                                        )
                                        StatPill(
                                            label = "Exportadas",
                                            value = exportedCount.toString(),
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }

                                item {
                                    FilledTonalButton(
                                        onClick = launchImportPicker,
                                        enabled = !isInspectingImport && !isBusy,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp)
                                            .testTag("import_album_banner_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Filled.UploadFile,
                                            contentDescription = null,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text("Importar álbum en proceso (.docx / .xlsx)")
                                    }
                                }

                                item {
                                    OutlinedTextField(
                                        value = searchQuery,
                                        onValueChange = { searchQuery = it },
                                        placeholder = { Text("Buscar por acta, bodega o fecha...") },
                                        leadingIcon = {
                                            Icon(Icons.Filled.Search, contentDescription = null)
                                        },
                                        singleLine = true,
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("search_albums_input")
                                    )
                                }

                                items(filtered, key = { it.id }) { album ->
                                    AlbumSummaryCard(
                                        album = album,
                                        onClick = { onOpenAlbum(album.id) },
                                        onDelete = { albumToDelete = album }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateAlbumDialog(
            isBusy = isBusy,
            onDismiss = { showCreateDialog = false },
            onConfirm = { header, locDate, actaNo, title, unit, officer, resNo, guticChief, warehouseKeeper, envManager, sapDate ->
                viewModel.createAlbum(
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
                    onSuccess = { newId ->
                        showCreateDialog = false
                        onOpenAlbum(newId)
                    },
                    onError = { msg ->
                        scope.launch { snackbarHostState.showSnackbar(msg) }
                    }
                )
            }
        )
    }

    if (showLogoDialog) {
        val currentLogo = remember(logoVersion) {
            PhotoStorageManager.getInstitutionLogoFile(context)
        }
        AlertDialog(
            onDismissRequest = { showLogoDialog = false },
            title = { Text("Escudo Institucional") },
            text = {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Este escudo aparecerá automáticamente en la esquina superior izquierda de todos los reportes Word (.docx).",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (currentLogo != null) {
                        AsyncImage(
                            model = currentLogo,
                            contentDescription = "Escudo institucional actual",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .size(96.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                    } else {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.size(96.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Filled.Badge,
                                    contentDescription = null,
                                    modifier = Modifier.size(40.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        logoPicker.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                    }
                ) {
                    Text(if (currentLogo == null) "Seleccionar Imagen" else "Cambiar Imagen")
                }
            },
            dismissButton = {
                Row {
                    if (currentLogo != null) {
                        TextButton(
                            onClick = {
                                PhotoStorageManager.clearInstitutionLogo(context)
                                logoVersion++
                            }
                        ) {
                            Text("Quitar")
                        }
                    }
                    TextButton(onClick = { showLogoDialog = false }) {
                        Text("Cerrar")
                    }
                }
            }
        )
    }

    albumToDelete?.let { album ->
        AlertDialog(
            onDismissRequest = { albumToDelete = null },
            title = { Text("Eliminar Acta de Baja") },
            text = {
                Text(
                    "¿Seguro que deseas eliminar el acta ${album.actaNumber.ifBlank { "sin número" }} y todos sus ${album.itemCount} elementos registrados?"
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        viewModel.deleteAlbum(album.id) { msg ->
                            scope.launch { snackbarHostState.showSnackbar(msg) }
                        }
                        albumToDelete = null
                    }
                ) {
                    Text("Eliminar")
                }
            },
            dismissButton = {
                TextButton(onClick = { albumToDelete = null }) {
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
        ImportAlbumDialog(
            inspection = inspection,
            isNewAlbum = true,
            startingOrderIndex = 1L,
            importProgress = importProgress,
            onDismiss = { pendingImport = null },
            onConfirm = { header, locDate, actaNo, title, unit, officer, normalize ->
                viewModel.importNewAlbum(
                    context = context,
                    uri = uri,
                    inspection = inspection,
                    entityHeader = header,
                    locationDate = locDate,
                    actaNumber = actaNo,
                    documentTitle = title,
                    warehouseUnit = unit,
                    responsibleOfficer = officer,
                    normalizeForInstructivo = normalize,
                    onSuccess = { newId, count ->
                        pendingImport = null
                        scope.launch {
                            snackbarHostState.showSnackbar(
                                "Se importaron $count elementos. Ya puedes continuar con el #${count + 1}."
                            )
                        }
                        onOpenAlbum(newId)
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
private fun StatPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AlbumSummaryCard(
    album: Album,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val (badgeBg, badgeText) = when (album.statusEnum) {
        AlbumStatus.EXPORTADO -> EmeraldSuccessContainer to OnEmeraldSuccessContainer
        AlbumStatus.COMPLETADO -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        AlbumStatus.BORRADOR -> AmberTertiaryContainer to OnAmberTertiaryContainer
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("album_card_${album.id}"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Description,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(
                            text = if (album.actaNumber.isNotBlank()) "ACTA No. ${album.actaNumber}" else "ACTA DE BAJA",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        if (album.locationDate.isNotBlank()) {
                            Text(
                                text = album.locationDate,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Surface(
                    color = badgeBg,
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = album.statusEnum.label,
                        style = MaterialTheme.typography.labelMedium,
                        color = badgeText,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = album.documentTitle,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(12.dp))

            val completedSteps = album.completedStepsSet().size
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
                        imageVector = Icons.Filled.Inventory2,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "${album.itemCount} elementos",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    if (completedSteps > 0) {
                        Spacer(modifier = Modifier.width(10.dp))
                        Icon(
                            imageVector = Icons.Filled.Checklist,
                            contentDescription = null,
                            tint = EmeraldSuccess,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "$completedSteps/13 doc.",
                            style = MaterialTheme.typography.labelMedium,
                            color = EmeraldSuccess
                        )
                    }
                    if (album.warehouseUnit.isNotBlank()) {
                        Text(
                            text = "  •  ${album.warehouseUnit}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteOutline,
                        contentDescription = "Eliminar acta",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyAlbumsView(
    onCreateClick: () -> Unit,
    onImportClick: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(28.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Filled.FolderOpen,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.size(44.dp)
            )
        }
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = "Sin álbumes fotográficos todavía",
            style = MaterialTheme.typography.titleLarge
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Crea tu primera acta de baja con el formato institucional o importa un álbum en proceso en Word (.docx) o Excel (.xlsx) para continuar desde el último elemento.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(22.dp))
        Button(
            onClick = onCreateClick,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(Icons.Filled.Add, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Crear Primera Acta de Baja")
        }
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedButton(
            onClick = onImportClick,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .testTag("empty_import_album_button"),
            shape = RoundedCornerShape(14.dp)
        ) {
            Icon(Icons.Filled.UploadFile, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Importar en proceso (.docx / .xlsx)")
        }
    }
}

@Composable
fun CreateAlbumDialog(
    isBusy: Boolean,
    initialAlbum: Album? = null,
    onDismiss: () -> Unit,
    onConfirm: (
        header: String,
        locDate: String,
        actaNo: String,
        title: String,
        unit: String,
        officer: String,
        resolutionNumber: String,
        guticChief: String,
        warehouseKeeper: String,
        environmentalManager: String,
        sapReportDate: String
    ) -> Unit
) {
    val todayFormatted = remember {
        val fmt = SimpleDateFormat("dd 'de' MMMM 'del' yyyy", Locale.forLanguageTag("es-CO"))
        "San Luis Tolima, ${fmt.format(Date())}"
    }
    val todayShort = remember {
        SimpleDateFormat("dd/MM/yyyy", Locale.forLanguageTag("es-CO")).format(Date())
    }
    var entityHeader by remember {
        mutableStateOf(initialAlbum?.entityHeader ?: Album.DEFAULT_ENTITY_HEADER)
    }
    var locationDate by remember {
        mutableStateOf(initialAlbum?.locationDate ?: todayFormatted)
    }
    var actaNumber by remember {
        mutableStateOf(initialAlbum?.actaNumber ?: "")
    }
    var documentTitle by remember {
        mutableStateOf(initialAlbum?.documentTitle ?: Album.DEFAULT_DOCUMENT_TITLE)
    }
    var warehouseUnit by remember {
        mutableStateOf(initialAlbum?.warehouseUnit ?: "Bodega Grupo TIC CENOP")
    }
    var responsibleOfficer by remember {
        mutableStateOf(initialAlbum?.responsibleOfficer ?: "")
    }
    var resolutionNumber by remember {
        mutableStateOf(initialAlbum?.resolutionNumber ?: "")
    }
    var sapReportDate by remember {
        mutableStateOf(initialAlbum?.sapReportDate?.ifBlank { todayShort } ?: todayShort)
    }
    var guticChief by remember {
        mutableStateOf(initialAlbum?.guticChief ?: "")
    }
    var warehouseKeeper by remember {
        mutableStateOf(initialAlbum?.warehouseKeeper ?: "")
    }
    var environmentalManager by remember {
        mutableStateOf(initialAlbum?.environmentalManager ?: "")
    }
    var showInstructivoFields by remember {
        mutableStateOf(
            initialAlbum != null && (
                initialAlbum.resolutionNumber.isNotBlank() ||
                    initialAlbum.guticChief.isNotBlank() ||
                    initialAlbum.warehouseKeeper.isNotBlank() ||
                    initialAlbum.environmentalManager.isNotBlank()
                )
        )
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (initialAlbum == null) "Nueva Acta / Álbum de Baja" else "Editar Encabezado del Acta")
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = actaNumber,
                    onValueChange = { actaNumber = it },
                    label = { Text("Número de Acta (ej. 042-2026)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("acta_number_input")
                )
                OutlinedTextField(
                    value = locationDate,
                    onValueChange = { locationDate = it },
                    label = { Text("Ciudad y Fecha") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = warehouseUnit,
                    onValueChange = { warehouseUnit = it },
                    label = { Text("Bodega / Dependencia") },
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

                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { showInstructivoFields = !showInstructivoFields }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Resolución SAP y Firmantes (Instructivo 006)",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Icon(
                            imageVector = if (showInstructivoFields) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                if (showInstructivoFields) {
                    OutlinedTextField(
                        value = resolutionNumber,
                        onValueChange = { resolutionNumber = it },
                        label = { Text("No. Resolución de Baja (1DS-RS-0001)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = sapReportDate,
                        onValueChange = { sapReportDate = it },
                        label = { Text("Fecha Reporte SAP - SILOG (dd/mm/aaaa)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = guticChief,
                        onValueChange = { guticChief = it },
                        label = { Text("Jefe / Responsable GUTIC (Firma)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = warehouseKeeper,
                        onValueChange = { warehouseKeeper = it },
                        label = { Text("Almacenista GUTIC / Intendencia (Firma)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = environmentalManager,
                        onValueChange = { environmentalManager = it },
                        label = { Text("Empresa Gestora Ambiental (Num. 12)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    HorizontalDivider()
                }

                OutlinedTextField(
                    value = entityHeader,
                    onValueChange = { entityHeader = it },
                    label = { Text("Encabezado Institucional (Word / PDF)") },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = documentTitle,
                    onValueChange = { documentTitle = it },
                    label = { Text("Título del Anexo / Objeto del Acta") },
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                enabled = !isBusy && entityHeader.isNotBlank() && documentTitle.isNotBlank(),
                onClick = {
                    onConfirm(
                        entityHeader,
                        locationDate,
                        actaNumber,
                        documentTitle,
                        warehouseUnit,
                        responsibleOfficer,
                        resolutionNumber,
                        guticChief,
                        warehouseKeeper,
                        environmentalManager,
                        sapReportDate
                    )
                },
                modifier = Modifier.testTag("confirm_album_button")
            ) {
                if (isBusy) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text(if (initialAlbum == null) "Crear Acta" else "Guardar")
                }
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    )
}
