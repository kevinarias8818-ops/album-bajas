package com.example.data.firebase

import android.content.Context
import com.example.R
import com.example.data.model.Album
import com.example.data.model.AlbumStatus
import com.example.data.model.AssetItem
import com.example.data.model.ConditionState
import com.example.data.model.SecureWipeMethod
import com.example.export.ImportedAssetDraft
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await

class AlbumRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private fun requireUserId(): String {
        return auth.currentUser?.uid
            ?: throw IllegalStateException("Debe iniciar sesión con Google antes de acceder a Firestore.")
    }

    private fun albumsCollection(uid: String) =
        db.collection("users").document(uid).collection("albums")

    private fun itemsCollection(uid: String, albumId: String) =
        albumsCollection(uid).document(albumId).collection("items")

    fun observeAlbums(userId: String): Flow<List<Album>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "La sesión de usuario cambió." }
        val path = "users/$uid/albums"
        emitAll(
            albumsCollection(uid)
                .orderBy("updatedAt", Query.Direction.DESCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        Album::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    fun observeAlbum(userId: String, albumId: String): Flow<Album?> = flow {
        val uid = requireUserId()
        check(uid == userId) { "La sesión de usuario cambió." }
        val path = "users/$uid/albums/$albumId"
        emitAll(
            albumsCollection(uid).document(albumId)
                .snapshots()
                .map { snapshot ->
                    if (snapshot.exists()) {
                        snapshot.toObject(
                            Album::class.java,
                            DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                        )
                    } else null
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.GET, path)
                    }
                    throw error
                }
        )
    }

    fun observeItems(userId: String, albumId: String): Flow<List<AssetItem>> = flow {
        val uid = requireUserId()
        check(uid == userId) { "La sesión de usuario cambió." }
        val path = "users/$uid/albums/$albumId/items"
        emitAll(
            itemsCollection(uid, albumId)
                .orderBy("orderIndex", Query.Direction.ASCENDING)
                .snapshots()
                .map { snapshot ->
                    snapshot.toObjects(
                        AssetItem::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    )
                }
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val exceptionToLog = firestoreError ?: (error as? Exception)
                    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
                        handleFirestoreError(exceptionToLog, OperationType.LIST, path)
                    }
                    throw error
                }
        )
    }

    suspend fun createAlbum(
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
        sapReportDate: String = ""
    ): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/albums"
        return try {
            val uid = requireUserId()
            val cleanHeader = entityHeader.trim().take(600)
            val cleanTitle = documentTitle.trim().take(1200)
            require(cleanHeader.isNotEmpty()) { "El encabezado institucional no puede estar vacío." }
            require(cleanTitle.isNotEmpty()) { "El título del acta no puede estar vacío." }

            val docRef = albumsCollection(uid).document()
            docPath = docRef.path
            val payload = mapOf(
                "userId" to uid,
                "entityHeader" to cleanHeader,
                "locationDate" to locationDate.trim().take(150),
                "actaNumber" to actaNumber.trim().take(80),
                "documentTitle" to cleanTitle,
                "warehouseUnit" to warehouseUnit.trim().take(200),
                "responsibleOfficer" to responsibleOfficer.trim().take(150),
                "resolutionNumber" to resolutionNumber.trim().take(150),
                "guticChief" to guticChief.trim().take(150),
                "warehouseKeeper" to warehouseKeeper.trim().take(150),
                "environmentalManager" to environmentalManager.trim().take(200),
                "sapReportDate" to sapReportDate.trim().take(60),
                "checklistMask" to "",
                "itemCount" to 0L,
                "status" to AlbumStatus.BORRADOR.name,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            docRef.set(payload).await()
            Result.success(docRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateAlbumMetadata(
        albumId: String,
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
        status: AlbumStatus
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/albums/$albumId"
        return try {
            val uid = requireUserId()
            require(albumId.isNotBlank()) { "ID de álbum inválido." }
            val cleanHeader = entityHeader.trim().take(600)
            val cleanTitle = documentTitle.trim().take(1200)
            require(cleanHeader.isNotEmpty()) { "El encabezado institucional no puede estar vacío." }
            require(cleanTitle.isNotEmpty()) { "El título del acta no puede estar vacío." }

            val docRef = albumsCollection(uid).document(albumId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "entityHeader" to cleanHeader,
                    "locationDate" to locationDate.trim().take(150),
                    "actaNumber" to actaNumber.trim().take(80),
                    "documentTitle" to cleanTitle,
                    "warehouseUnit" to warehouseUnit.trim().take(200),
                    "responsibleOfficer" to responsibleOfficer.trim().take(150),
                    "resolutionNumber" to resolutionNumber.trim().take(150),
                    "guticChief" to guticChief.trim().take(150),
                    "warehouseKeeper" to warehouseKeeper.trim().take(150),
                    "environmentalManager" to environmentalManager.trim().take(200),
                    "sapReportDate" to sapReportDate.trim().take(60),
                    "status" to status.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateChecklistMask(albumId: String, checklistMask: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/albums/$albumId"
        return try {
            val uid = requireUserId()
            val docRef = albumsCollection(uid).document(albumId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "checklistMask" to checklistMask.trim().take(80),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun markAlbumExported(albumId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/albums/$albumId"
        return try {
            val uid = requireUserId()
            val docRef = albumsCollection(uid).document(albumId)
            docPath = docRef.path
            docRef.update(
                mapOf(
                    "status" to AlbumStatus.EXPORTADO.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteAlbum(albumId: String): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/albums/$albumId"
        return try {
            val uid = requireUserId()
            require(albumId.isNotBlank()) { "ID de álbum inválido." }
            val albumRef = albumsCollection(uid).document(albumId)
            docPath = albumRef.path
            val itemsSnap = itemsCollection(uid, albumId).get().await()
            val batch = db.batch()
            itemsSnap.documents.forEach { batch.delete(it.reference) }
            batch.delete(albumRef)
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun addItem(
        albumId: String,
        currentItemCount: Long,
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
        assetPhotoBase64: String
    ): Result<String> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/albums/$albumId/items"
        return try {
            val uid = requireUserId()
            require(albumId.isNotBlank()) { "ID de álbum inválido." }
            val cleanName = assetName.trim().uppercase().take(200)
            val cleanSerial = serialNumber.trim().uppercase().take(120)
            require(cleanName.isNotEmpty()) { "La denominación del activo fijo es obligatoria." }
            require(cleanSerial.isNotEmpty()) { "El número de serie es obligatorio." }

            val albumRef = albumsCollection(uid).document(albumId)
            val itemRef = itemsCollection(uid, albumId).document()
            docPath = itemRef.path

            val itemPayload = mapOf(
                "userId" to uid,
                "albumId" to albumId,
                "orderIndex" to orderIndex.coerceIn(1L, 10000L),
                "fixedAssetCode" to fixedAssetCode.trim().uppercase().take(60),
                "assetName" to cleanName,
                "accessoriesDescription" to accessoriesDescription.trim().take(300),
                "serialNumber" to cleanSerial,
                "inventoryPlate" to inventoryPlate.trim().uppercase().take(100),
                "brandModel" to brandModel.trim().take(150),
                "acquisitionValue" to acquisitionValue.coerceIn(0.0, 10_000_000_000.0),
                "bookValue" to bookValue.coerceIn(0.0, 10_000_000_000.0),
                "costCenter" to costCenter.trim().uppercase().take(100),
                "conditionState" to conditionState.name,
                "secureWipeMethod" to secureWipeMethod.name,
                "storageMediumSerial" to storageMediumSerial.trim().uppercase().take(120),
                "observations" to observations.trim().take(600),
                "inventoryPhotoLocalPath" to inventoryPhotoLocalPath.take(500),
                "assetPhotoLocalPath" to assetPhotoLocalPath.take(500),
                "inventoryPhotoBase64" to inventoryPhotoBase64.take(300000),
                "assetPhotoBase64" to assetPhotoBase64.take(300000),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )

            val batch = db.batch()
            batch.set(itemRef, itemPayload)
            batch.update(
                albumRef,
                mapOf(
                    "itemCount" to (currentItemCount + 1L).coerceIn(0L, 10000L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(itemRef.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun updateItem(
        albumId: String,
        itemId: String,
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
        assetPhotoBase64: String
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/albums/$albumId/items/$itemId"
        return try {
            val uid = requireUserId()
            require(albumId.isNotBlank() && itemId.isNotBlank()) { "Identificador inválido." }
            val cleanName = assetName.trim().uppercase().take(200)
            val cleanSerial = serialNumber.trim().uppercase().take(120)
            require(cleanName.isNotEmpty()) { "La denominación del activo fijo es obligatoria." }
            require(cleanSerial.isNotEmpty()) { "El número de serie es obligatorio." }

            val itemRef = itemsCollection(uid, albumId).document(itemId)
            docPath = itemRef.path
            itemRef.update(
                mapOf(
                    "orderIndex" to orderIndex.coerceIn(1L, 10000L),
                    "fixedAssetCode" to fixedAssetCode.trim().uppercase().take(60),
                    "assetName" to cleanName,
                    "accessoriesDescription" to accessoriesDescription.trim().take(300),
                    "serialNumber" to cleanSerial,
                    "inventoryPlate" to inventoryPlate.trim().uppercase().take(100),
                    "brandModel" to brandModel.trim().take(150),
                    "acquisitionValue" to acquisitionValue.coerceIn(0.0, 10_000_000_000.0),
                    "bookValue" to bookValue.coerceIn(0.0, 10_000_000_000.0),
                    "costCenter" to costCenter.trim().uppercase().take(100),
                    "conditionState" to conditionState.name,
                    "secureWipeMethod" to secureWipeMethod.name,
                    "storageMediumSerial" to storageMediumSerial.trim().uppercase().take(120),
                    "observations" to observations.trim().take(600),
                    "inventoryPhotoLocalPath" to inventoryPhotoLocalPath.take(500),
                    "assetPhotoLocalPath" to assetPhotoLocalPath.take(500),
                    "inventoryPhotoBase64" to inventoryPhotoBase64.take(300000),
                    "assetPhotoBase64" to assetPhotoBase64.take(300000),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, docPath)
            Result.failure(e)
        }
    }

    suspend fun deleteItemAndReindex(
        albumId: String,
        itemId: String,
        remainingItems: List<AssetItem>
    ): Result<Unit> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/albums/$albumId/items/$itemId"
        return try {
            val uid = requireUserId()
            val albumRef = albumsCollection(uid).document(albumId)
            val itemRef = itemsCollection(uid, albumId).document(itemId)
            docPath = itemRef.path

            val batch = db.batch()
            batch.delete(itemRef)
            val reordered = remainingItems.filter { it.id != itemId }
            reordered.forEachIndexed { idx, item ->
                val expectedIndex = (idx + 1).toLong()
                if (item.orderIndex != expectedIndex) {
                    batch.update(
                        itemsCollection(uid, albumId).document(item.id),
                        mapOf(
                            "orderIndex" to expectedIndex,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }
            batch.update(
                albumRef,
                mapOf(
                    "itemCount" to reordered.size.toLong().coerceIn(0L, 10000L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, docPath)
            Result.failure(e)
        }
    }

    suspend fun importItemsBatch(
        albumId: String,
        startingOrderIndex: Long,
        currentTotalCount: Long,
        drafts: List<ImportedAssetDraft>,
        onProgress: (uploaded: Int, total: Int) -> Unit = { _, _ -> }
    ): Result<Int> {
        var docPath = "users/${auth.currentUser?.uid ?: "unauthenticated"}/albums/$albumId/items"
        return try {
            val uid = requireUserId()
            require(albumId.isNotBlank()) { "ID de álbum inválido." }
            if (drafts.isEmpty()) return Result.success(0)

            val albumRef = albumsCollection(uid).document(albumId)
            var nextOrder = startingOrderIndex.coerceAtLeast(1L)
            var uploaded = 0

            // Chunk into batches of 15 items to stay comfortably below Firestore's 10MB batch limit
            for (chunk in drafts.chunked(15)) {
                val batch = db.batch()
                for (draft in chunk) {
                    val order = nextOrder.coerceIn(1L, 10000L)
                    nextOrder++
                    val itemRef = itemsCollection(uid, albumId).document()
                    docPath = itemRef.path

                    val cleanName = draft.assetName.trim().uppercase()
                        .ifBlank { "ELEMENTO SIN DENOMINACIÓN" }
                        .take(200)
                    val cleanSerial = draft.serialNumber.trim().uppercase()
                        .ifBlank { "S/N-$order" }
                        .take(120)

                    val payload = mapOf(
                        "userId" to uid,
                        "albumId" to albumId,
                        "orderIndex" to order,
                        "fixedAssetCode" to draft.fixedAssetCode.trim().uppercase().take(60),
                        "assetName" to cleanName,
                        "accessoriesDescription" to draft.accessoriesDescription.trim().take(300),
                        "serialNumber" to cleanSerial,
                        "inventoryPlate" to draft.inventoryPlate.trim().uppercase().take(100),
                        "brandModel" to draft.brandModel.trim().take(150),
                        "acquisitionValue" to draft.acquisitionValue.coerceIn(0.0, 10_000_000_000.0),
                        "bookValue" to draft.bookValue.coerceIn(0.0, 10_000_000_000.0),
                        "costCenter" to draft.costCenter.trim().uppercase().take(100),
                        "conditionState" to draft.conditionState.name,
                        "secureWipeMethod" to SecureWipeMethod.NO_APLICA.name,
                        "storageMediumSerial" to "",
                        "observations" to draft.observations.trim().take(600),
                        "inventoryPhotoLocalPath" to draft.inventoryPhotoLocalPath.take(500),
                        "assetPhotoLocalPath" to draft.assetPhotoLocalPath.take(500),
                        "inventoryPhotoBase64" to draft.inventoryPhotoBase64.take(300000),
                        "assetPhotoBase64" to draft.assetPhotoBase64.take(300000),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                    batch.set(itemRef, payload)
                }
                batch.commit().await()
                uploaded += chunk.size
                onProgress(uploaded, drafts.size)
            }

            docPath = albumRef.path
            albumRef.update(
                mapOf(
                    "itemCount" to (currentTotalCount + uploaded.toLong()).coerceIn(0L, 10000L),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()

            Result.success(uploaded)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, docPath)
            Result.failure(e)
        }
    }
}
