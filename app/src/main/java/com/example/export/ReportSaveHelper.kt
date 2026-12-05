package com.example.export

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

data class ExportResult(
    val fileName: String,
    val mimeType: String,
    val shareUri: Uri,
    val savedLocationText: String
)

object ReportSaveHelper {
    const val MIME_DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    const val MIME_XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
    const val MIME_PDF = "application/pdf"

    suspend fun saveAndPrepareShare(
        context: Context,
        fileName: String,
        mimeType: String,
        bytes: ByteArray
    ): ExportResult = withContext(Dispatchers.IO) {
        // 1. Always write to cache/exports/ for instant FileProvider sharing
        val exportDir = File(context.cacheDir, "exports").apply { mkdirs() }
        val cacheFile = File(exportDir, fileName)
        FileOutputStream(cacheFile).use { it.write(bytes) }

        val shareUri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            cacheFile
        )

        // 2. Also save to public Downloads/AlbumBajas/ via MediaStore on API 29+ (zero permissions required)
        val savedLocation = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            try {
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, fileName)
                    put(MediaStore.Downloads.MIME_TYPE, mimeType)
                    put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/AlbumBajas")
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = context.contentResolver
                val downloadUri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                if (downloadUri != null) {
                    resolver.openOutputStream(downloadUri)?.use { out ->
                        out.write(bytes)
                    }
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(downloadUri, values, null, null)
                    "Descargas/AlbumBajas/$fileName"
                } else {
                    "Archivo listo para compartir: $fileName"
                }
            } catch (_: Exception) {
                "Archivo listo para compartir: $fileName"
            }
        } else {
            val appExtDir = File(context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS), "AlbumBajas").apply { mkdirs() }
            val extFile = File(appExtDir, fileName)
            FileOutputStream(extFile).use { it.write(bytes) }
            "Documentos/AlbumBajas/$fileName"
        }

        ExportResult(
            fileName = fileName,
            mimeType = mimeType,
            shareUri = shareUri,
            savedLocationText = savedLocation
        )
    }

    fun launchShareIntent(context: Context, result: ExportResult) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = result.mimeType
            putExtra(Intent.EXTRA_STREAM, result.shareUri)
            putExtra(Intent.EXTRA_SUBJECT, result.fileName)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Compartir o abrir ${result.fileName}"))
    }

    fun launchViewIntent(context: Context, result: ExportResult) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(result.shareUri, result.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            launchShareIntent(context, result)
        }
    }
}
