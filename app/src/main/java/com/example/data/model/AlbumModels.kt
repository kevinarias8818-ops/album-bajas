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

enum class SecureWipeMethod(val label: String) {
    NO_APLICA("No aplica / Sin almacenamiento"),
    DESMAGNETIZACION("Desmagnetización (HDD)"),
    DESTRUCCION_FISICA("Destrucción física (HDD/SSD)"),
    BORRADO_LOGICO("Borrado lógico seguro");

    companion object {
        fun fromRaw(raw: String): SecureWipeMethod =
            entries.firstOrNull { it.name == raw } ?: NO_APLICA
    }
}

data class InstructivoStep(
    val number: Int,
    val code: String,
    val title: String,
    val detail: String
)

val INSTRUCTIVO_006_STEPS = listOf(
    InstructivoStep(1, "1LF-FR-0090 / 1DT-FR-0003", "Concepto técnico baja de bienes", "Concepto técnico firmado; adjuntar 3 cotizaciones si es antieconómico."),
    InstructivoStep(2, "1DT-FR-0008", "Solicitud Borrado Seguro", "Solicitud firmada con número de incidente o ticket."),
    InstructivoStep(3, "1DT-FR-0009", "Constancia Borrado Seguro", "Desmagnetización o destrucción física (HDD/SSD) con fotos antes, durante y después."),
    InstructivoStep(4, "Acta Electrónica + Anexo 1", "Acta Consolidada y Álbum Fotográfico", "Evaluación técnica y álbum HD (1280x720) firmado por Jefe GUTIC y Almacenista."),
    InstructivoStep(5, "Comunicación Oficial", "Solicitud al Ordenador del Gasto", "Envío de proyecto resolución, acta, álbum, SINVE y conceptos técnicos."),
    InstructivoStep(6, "1DS-RS-0001", "Resolución de baja de bienes", "Resolución con matriz SAP - SILOG (denominación, serie, inventario y valores)."),
    InstructivoStep(7, "SAP - SILOG", "Reclasificación cuentas 1637 → 8315", "Soporte de traslado a cuenta 8315 firmado."),
    InstructivoStep(8, "Comunicación a OFTIC", "Solicitud disposición final RAEE", "Envío a OFTIC de resolución firmada y acta consolidada con sus anexos."),
    InstructivoStep(9, "SAP - SILOG", "Reporte inventario SAP - SILOG", "PDF firmado por contador y almacenista con todas las columnas."),
    InstructivoStep(10, "Acta Revisión y Verificación", "Verificación entrega elementos RAEE", "Acta firmada verificando embalaje por orden numérico e identidad del activo."),
    InstructivoStep(11, "Comunicación Externa", "Oficio a empresa gestora ambiental", "Comunicación radicada con consolidado general por ítem y cantidad."),
    InstructivoStep(12, "Acta Entrega RAEE", "Acta de entrega a Gestora Ambiental", "Relación de elementos entregados según resolución y contrato ambiental."),
    InstructivoStep(13, "SAP - SILOG", "Salida definitiva de bienes", "Soporte de salida definitiva en cuenta 8315 firmado por el almacenista.")
)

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
    val resolutionNumber: String = "",
    val guticChief: String = "",
    val warehouseKeeper: String = "",
    val environmentalManager: String = "",
    val sapReportDate: String = "",
    val checklistMask: String = "",
    val itemCount: Long = 0L,
    val status: String = AlbumStatus.BORRADOR.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val statusEnum: AlbumStatus
        get() = AlbumStatus.fromRaw(status)

    fun completedStepsSet(): Set<Int> =
        checklistMask.split(",")
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it in 1..13 }
            .toSet()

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
    val fixedAssetCode: String = "",
    val assetName: String = "",
    val accessoriesDescription: String = "",
    val serialNumber: String = "",
    val inventoryPlate: String = "",
    val brandModel: String = "",
    val acquisitionValue: Double = 0.0,
    val bookValue: Double = 0.0,
    val costCenter: String = "",
    val conditionState: String = ConditionState.INSERVIBLE.name,
    val secureWipeMethod: String = SecureWipeMethod.NO_APLICA.name,
    val storageMediumSerial: String = "",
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

    val wipeMethodEnum: SecureWipeMethod
        get() = SecureWipeMethod.fromRaw(secureWipeMethod)
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}
