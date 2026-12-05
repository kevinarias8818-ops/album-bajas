package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.firebase.AlbumRepository
import com.example.data.model.Album
import com.example.data.model.AlbumStatus
import com.example.data.model.AssetItem
import com.example.data.model.ConditionState
import com.example.data.model.SecureWipeMethod
import com.example.data.model.UiState
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class AlbumsListViewModel(
    private val repository: AlbumRepository,
    private val currentUserId: String
) : ViewModel() {

    val albumsState: StateFlow<UiState<List<Album>>> = repository.observeAlbums(currentUserId)
        .map<List<Album>, UiState<List<Album>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing albums", rootError)
            emit(UiState.Error(rootError.localizedMessage ?: "No se pudieron cargar las actas"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    fun createAlbum(
        entityHeader: String,
        locationDate: String,
        actaNumber: String,
        documentTitle: String,
        warehouseUnit: String,
        responsibleOfficer: String,
        resolutionNumber: String = "",
        guticChief: String = "",
        warehouseKeeper: String = "",
        environmentalManager: String = "",
        sapReportDate: String = "",
        onSuccess: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.createAlbum(
                entityHeader = entityHeader,
                locationDate = locationDate,
                actaNumber = actaNumber,
                documentTitle = documentTitle,
                warehouseUnit = warehouseUnit,
                responsibleOfficer = responsibleOfficer,
                resolutionNumber = resolutionNumber,
                guticChief = guticChief,
                warehouseKeeper = warehouseKeeper,
                environmentalManager = environmentalManager,
                sapReportDate = sapReportDate
            )
            _isBusy.value = false
            result.onSuccess { albumId -> onSuccess(albumId) }
                .onFailure { e -> onError(e.localizedMessage ?: "Error al crear el álbum") }
        }
    }

    fun deleteAlbum(albumId: String, onError: (String) -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.deleteAlbum(albumId)
            _isBusy.value = false
            result.onFailure { e -> onError(e.localizedMessage ?: "No se pudo eliminar el álbum") }
        }
    }

    private companion object {
        const val TAG = "AlbumsListVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}

class AlbumDetailViewModel(
    private val repository: AlbumRepository,
    private val currentUserId: String,
    private val albumId: String
) : ViewModel() {

    val albumState: StateFlow<UiState<Album?>> = repository.observeAlbum(currentUserId, albumId)
        .map<Album?, UiState<Album?>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing album $albumId", rootError)
            emit(UiState.Error(rootError.localizedMessage ?: "Error al cargar el acta"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    val itemsState: StateFlow<UiState<List<AssetItem>>> = repository.observeItems(currentUserId, albumId)
        .map<List<AssetItem>, UiState<List<AssetItem>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing items for $albumId", rootError)
            emit(UiState.Error(rootError.localizedMessage ?: "Error al cargar los elementos"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
            initialValue = UiState.Loading
        )

    private val _isSaving = MutableStateFlow(false)
    val isSaving: StateFlow<Boolean> = _isSaving.asStateFlow()

    fun updateAlbumMetadata(
        entityHeader: String,
        locationDate: String,
        actaNumber: String,
        documentTitle: String,
        warehouseUnit: String,
        responsibleOfficer: String,
        resolutionNumber: String,
        guticChief: String,
        warehouseKeeper: String,
        environmentalManager: String,
        sapReportDate: String,
        status: AlbumStatus,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.updateAlbumMetadata(
                albumId = albumId,
                entityHeader = entityHeader,
                locationDate = locationDate,
                actaNumber = actaNumber,
                documentTitle = documentTitle,
                warehouseUnit = warehouseUnit,
                responsibleOfficer = responsibleOfficer,
                resolutionNumber = resolutionNumber,
                guticChief = guticChief,
                warehouseKeeper = warehouseKeeper,
                environmentalManager = environmentalManager,
                sapReportDate = sapReportDate,
                status = status
            )
            _isSaving.value = false
            result.onSuccess { onSuccess() }
                .onFailure { e -> onError(e.localizedMessage ?: "No se pudo actualizar el acta") }
        }
    }

    fun toggleChecklistStep(currentMask: String, stepNumber: Int, onError: (String) -> Unit = {}) {
        val current = currentMask.split(",")
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 1..13 }
            .toMutableSet()
        if (!current.add(stepNumber)) {
            current.remove(stepNumber)
        }
        val nextMask = current.sorted().joinToString(",")
        viewModelScope.launch {
            val result = repository.updateChecklistMask(albumId, nextMask)
            result.onFailure { e -> onError(e.localizedMessage ?: "No se pudo actualizar la lista") }
        }
    }

    fun markExported() {
        viewModelScope.launch {
            repository.markAlbumExported(albumId)
        }
    }

    fun saveItem(
        editingItemId: String?,
        currentItemsCount: Long,
        orderIndex: Long,
        fixedAssetCode: String,
        assetName: String,
        accessoriesDescription: String,
        serialNumber: String,
        inventoryPlate: String,
        brandModel: String,
        acquisitionValue: Double,
        bookValue: Double,
        costCenter: String,
        conditionState: ConditionState,
        secureWipeMethod: SecureWipeMethod,
        storageMediumSerial: String,
        observations: String,
        inventoryPhotoLocalPath: String,
        assetPhotoLocalPath: String,
        inventoryPhotoBase64: String,
        assetPhotoBase64: String,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = if (editingItemId.isNullOrBlank()) {
                repository.addItem(
                    albumId = albumId,
                    currentItemCount = currentItemsCount,
                    orderIndex = orderIndex,
                    fixedAssetCode = fixedAssetCode,
                    assetName = assetName,
                    accessoriesDescription = accessoriesDescription,
                    serialNumber = serialNumber,
                    inventoryPlate = inventoryPlate,
                    brandModel = brandModel,
                    acquisitionValue = acquisitionValue,
                    bookValue = bookValue,
                    costCenter = costCenter,
                    conditionState = conditionState,
                    secureWipeMethod = secureWipeMethod,
                    storageMediumSerial = storageMediumSerial,
                    observations = observations,
                    inventoryPhotoLocalPath = inventoryPhotoLocalPath,
                    assetPhotoLocalPath = assetPhotoLocalPath,
                    inventoryPhotoBase64 = inventoryPhotoBase64,
                    assetPhotoBase64 = assetPhotoBase64
                ).map { }
            } else {
                repository.updateItem(
                    albumId = albumId,
                    itemId = editingItemId,
                    orderIndex = orderIndex,
                    fixedAssetCode = fixedAssetCode,
                    assetName = assetName,
                    accessoriesDescription = accessoriesDescription,
                    serialNumber = serialNumber,
                    inventoryPlate = inventoryPlate,
                    brandModel = brandModel,
                    acquisitionValue = acquisitionValue,
                    bookValue = bookValue,
                    costCenter = costCenter,
                    conditionState = conditionState,
                    secureWipeMethod = secureWipeMethod,
                    storageMediumSerial = storageMediumSerial,
                    observations = observations,
                    inventoryPhotoLocalPath = inventoryPhotoLocalPath,
                    assetPhotoLocalPath = assetPhotoLocalPath,
                    inventoryPhotoBase64 = inventoryPhotoBase64,
                    assetPhotoBase64 = assetPhotoBase64
                )
            }
            _isSaving.value = false
            result.onSuccess { onSuccess() }
                .onFailure { e -> onError(e.localizedMessage ?: "Error al guardar el elemento") }
        }
    }

    fun deleteItem(
        itemId: String,
        currentItems: List<AssetItem>,
        onError: (String) -> Unit
    ) {
        viewModelScope.launch {
            _isSaving.value = true
            val result = repository.deleteItemAndReindex(albumId, itemId, currentItems)
            _isSaving.value = false
            result.onFailure { e -> onError(e.localizedMessage ?: "Error al eliminar el elemento") }
        }
    }

    private companion object {
        const val TAG = "AlbumDetailVM"
        const val STOP_TIMEOUT_MILLIS = 5000L
    }
}
