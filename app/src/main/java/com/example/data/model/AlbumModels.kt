package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class AlbumStatus(val label: String) {
    BORRADOR("Borrador"),
    COMPLETADO("Completado"),
    EXPORTADO("Exportado");

    companion object {
        fun fromRaw(raw: String): AlbumStatus =
            entries.firstOrNull { it.name == raw } ?: BORRADOR
    }
}

enum class ConditionState(val label: String) {
    INSERVIBLE("Inservible"),
    OBSOLETO("Obsoleto"),
    AVERIADO("Averiado"),
    DESUSO("En desuso");

    companion object {
        fun fromRaw(raw: String): ConditionState =
            entries.firstOrNull { it.name == raw } ?: INSERVIBLE
    }
}

@Keep
@IgnoreExtraProperties
data class Album(
    @DocumentId val id: String = "",
    val userId: String = "",
    val entityHeader: String = "",
    val locationDate: String = "",
    val actaNumber: String = "",
    val documentTitle: String = "",
    val warehouseUnit: String = "",
    val responsibleOfficer: String = "",
    val itemCount: Long = 0L,
    val status: String = AlbumStatus.BORRADOR.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val statusEnum: AlbumStatus
        get() = AlbumStatus.fromRaw(status)

    companion object {
        const val DEFAULT_ENTITY_HEADER =
            "MINISTERIO DE DEFENSA NACIONAL\n" +
                "POLICÍA NACIONAL\n" +
                "ESCUELA INTERNACIONAL DE ENTRENAMIENTO DE LA POLICÍA DE COLOMBIA\n" +
                "BG. JAIME RAMÍREZ GÓMEZ (CENOP)"

        const val DEFAULT_DOCUMENT_TITLE =
            "ANEXO 1 ACTA No. _______ - GUDES-GUTIC - 2.13 QUE TRATA DE VERIFICACIÓN Y " +
                "EVALUACIÓN TÉCNICA DE UN MATERIAL ELÉCTRICO Y ELECTRÓNICO INSERVIBLE Y " +
                "OBSOLETO QUE SE ENCUENTRA EN LA BODEGA DEL GRUPO DE TECNOLOGÍAS DE LA " +
                "INFORMACIÓN Y LAS COMUNICACIONES CENOP."
    }
}

@Keep
@IgnoreExtraProperties
data class AssetItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val albumId: String = "",
    val orderIndex: Long = 1L,
    val assetName: String = "",
    val serialNumber: String = "",
    val inventoryPlate: String = "",
    val brandModel: String = "",
    val conditionState: String = ConditionState.INSERVIBLE.name,
    val observations: String = "",
    val inventoryPhotoLocalPath: String = "",
    val assetPhotoLocalPath: String = "",
    val inventoryPhotoBase64: String = "",
    val assetPhotoBase64: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val conditionEnum: ConditionState
        get() = ConditionState.fromRaw(conditionState)
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
