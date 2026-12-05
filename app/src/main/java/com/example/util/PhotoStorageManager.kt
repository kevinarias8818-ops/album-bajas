package com.example.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.net.Uri
import android.util.Base64
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import com.example.data.model.AssetItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class ProcessedPhoto(
    val localPath: String,
    val base64Backup: String,
    val widthPx: Int = 0,
    val heightPx: Int = 0
)

data class ResolvedImageData(
    val bytes: ByteArray,
    val widthPx: Int,
    val heightPx: Int
)

object PhotoStorageManager {
    private const val PHOTOS_DIR = "photos"
    private const val CAMERA_TEMP_DIR = "camera"
    private const val LOGOS_DIR = "logos"
    private const val INSTITUTION_LOGO_FILE = "institution_logo.png"

    fun createCameraTempUri(context: Context): Pair<Uri, File> {
        val dir = File(context.cacheDir, CAMERA_TEMP_DIR).apply { mkdirs() }
        val file = File(dir, "capture_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg")
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        return uri to file
    }

    suspend fun importAndCompressPhoto(
        context: Context,
        sourceUri: Uri,
        prefix: String
    ): ProcessedPhoto = withContext(Dispatchers.IO) {
        val rawBitmap = decodeOrientedBitmap(context, sourceUri, maxDimension = 1280)
            ?: throw IllegalArgumentException("No se pudo decodificar la imagen seleccionada.")
        persistProcessedBitmap(context, rawBitmap, prefix, maxThumbDim = 420, maxBase64Bytes = 130_000)
    }

    suspend fun importAndCompressFromFile(
        context: Context,
        sourceFile: File,
        prefix: String
    ): ProcessedPhoto? = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || sourceFile.length() == 0L) return@withContext null
        val rawBitmap = decodeBitmapFromFile(sourceFile, maxDimension = 1280) ?: return@withContext null
        persistProcessedBitmap(context, rawBitmap, prefix, maxThumbDim = 360, maxBase64Bytes = 90_000)
    }

    private fun persistProcessedBitmap(
        context: Context,
        rawBitmap: Bitmap,
        prefix: String,
        maxThumbDim: Int,
        maxBase64Bytes: Int
    ): ProcessedPhoto {
        val widthPx = rawBitmap.width
        val heightPx = rawBitmap.height

        val photosDir = File(context.filesDir, PHOTOS_DIR).apply { mkdirs() }
        val fileName = "${prefix}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}.jpg"
        val destFile = File(photosDir, fileName)

        FileOutputStream(destFile).use { out ->
            rawBitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
        }

        // Create compressed backup for Firestore durability across devices
        val thumbBitmap = scaleBitmap(rawBitmap, maxDimension = maxThumbDim)
        val baos = ByteArrayOutputStream()
        var quality = 65
        thumbBitmap.compress(Bitmap.CompressFormat.JPEG, quality, baos)
        while (baos.size() > maxBase64Bytes && quality > 30) {
            baos.reset()
            quality -= 10
            thumbBitmap.compress(Bitmap.CompressFormat.JPEG, quality, baos)
        }
        val base64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        if (thumbBitmap !== rawBitmap) thumbBitmap.recycle()
        rawBitmap.recycle()

        return ProcessedPhoto(
            localPath = destFile.absolutePath,
            base64Backup = base64,
            widthPx = widthPx,
            heightPx = heightPx
        )
    }

    private fun decodeBitmapFromFile(file: File, maxDimension: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, boundsOpts)
        val srcW = boundsOpts.outWidth
        val srcH = boundsOpts.outHeight
        if (srcW <= 0 || srcH <= 0) return null

        var sampleSize = 1
        while (srcW / sampleSize > maxDimension * 2 || srcH / sampleSize > maxDimension * 2) {
            sampleSize *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = BitmapFactory.decodeFile(file.absolutePath, decodeOpts) ?: return null

        val rotationDegrees = try {
            val exif = ExifInterface(file.absolutePath)
            when (exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } catch (_: Exception) {
            0f
        }

        val rotated = if (rotationDegrees != 0f) {
            val matrix = Matrix().apply { postRotate(rotationDegrees) }
            val result = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            if (result !== decoded) decoded.recycle()
            result
        } else {
            decoded
        }

        val scaled = scaleBitmap(rotated, maxDimension)
        if (scaled !== rotated) rotated.recycle()
        return scaled
    }

    suspend fun saveInstitutionLogo(context: Context, sourceUri: Uri): String = withContext(Dispatchers.IO) {
        val rawBitmap = decodeOrientedBitmap(context, sourceUri, maxDimension = 512)
            ?: throw IllegalArgumentException("No se pudo leer el logotipo seleccionado.")
        val logoDir = File(context.filesDir, LOGOS_DIR).apply { mkdirs() }
        val dest = File(logoDir, INSTITUTION_LOGO_FILE)
        FileOutputStream(dest).use { out ->
            rawBitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        rawBitmap.recycle()
        dest.absolutePath
    }

    fun getInstitutionLogoFile(context: Context): File? {
        val file = File(File(context.filesDir, LOGOS_DIR), INSTITUTION_LOGO_FILE)
        return if (file.exists() && file.length() > 0L) file else null
    }

    fun clearInstitutionLogo(context: Context) {
        val file = File(File(context.filesDir, LOGOS_DIR), INSTITUTION_LOGO_FILE)
        if (file.exists()) file.delete()
    }

    fun getInstitutionLogoBytes(context: Context): ResolvedImageData? {
        val file = getInstitutionLogoFile(context) ?: return null
        val bytes = file.readBytes()
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        if (opts.outWidth <= 0 || opts.outHeight <= 0) return null
        return ResolvedImageData(bytes, opts.outWidth, opts.outHeight)
    }

    fun resolveImageData(localPath: String, base64Backup: String): ResolvedImageData {
        if (localPath.isNotBlank()) {
            val file = File(localPath)
            if (file.exists() && file.length() > 0L) {
                val bytes = file.readBytes()
                val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                if (opts.outWidth > 0 && opts.outHeight > 0) {
                    return ResolvedImageData(bytes, opts.outWidth, opts.outHeight)
                }
            }
        }
        if (base64Backup.isNotBlank()) {
            val decoded = Base64.decode(base64Backup, Base64.DEFAULT)
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(decoded, 0, decoded.size, opts)
            if (opts.outWidth > 0 && opts.outHeight > 0) {
                return ResolvedImageData(decoded, opts.outWidth, opts.outHeight)
            }
        }
        return createPlaceholderImageBytes("SIN FOTO")
    }

    fun resolveInventoryImage(item: AssetItem): ResolvedImageData =
        resolveImageData(item.inventoryPhotoLocalPath, item.inventoryPhotoBase64)

    fun resolveAssetImage(item: AssetItem): ResolvedImageData =
        resolveImageData(item.assetPhotoLocalPath, item.assetPhotoBase64)

    private fun createPlaceholderImageBytes(label: String): ResolvedImageData {
        val w = 320
        val h = 240
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        canvas.drawColor(Color.parseColor("#EEF2F6"))
        val borderPaint = Paint().apply {
            color = Color.parseColor("#94A3B8")
            style = Paint.Style.STROKE
            strokeWidth = 4f
        }
        canvas.drawRect(8f, 8f, w - 8f, h - 8f, borderPaint)
        val textPaint = Paint().apply {
            color = Color.parseColor("#475569")
            textSize = 26f
            textAlign = Paint.Align.CENTER
            isAntiAlias = true
        }
        canvas.drawText(label, w / 2f, h / 2f + 10f, textPaint)
        val baos = ByteArrayOutputStream()
        bmp.compress(Bitmap.CompressFormat.JPEG, 80, baos)
        bmp.recycle()
        return ResolvedImageData(baos.toByteArray(), w, h)
    }

    private fun decodeOrientedBitmap(
        context: Context,
        uri: Uri,
        maxDimension: Int
    ): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val srcW = boundsOpts.outWidth
        val srcH = boundsOpts.outHeight
        if (srcW <= 0 || srcH <= 0) return null

        var sampleSize = 1
        while (srcW / sampleSize > maxDimension * 2 || srcH / sampleSize > maxDimension * 2) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        } ?: return null

        val rotationDegrees = context.contentResolver.openInputStream(uri)?.use { stream ->
            val exif = ExifInterface(stream)
            when (exif.getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL
            )) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } ?: 0f

        val rotated = if (rotationDegrees != 0f) {
            val matrix = Matrix().apply { postRotate(rotationDegrees) }
            val result = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            if (result !== decoded) decoded.recycle()
            result
        } else {
            decoded
        }

        val scaled = scaleBitmap(rotated, maxDimension)
        if (scaled !== rotated) rotated.recycle()
        return scaled
    }

    private fun scaleBitmap(source: Bitmap, maxDimension: Int): Bitmap {
        val w = source.width
        val h = source.height
        if (w <= maxDimension && h <= maxDimension) return source
        val ratio = maxDimension.toFloat() / maxOf(w, h).toFloat()
        val targetW = (w * ratio).toInt().coerceAtLeast(1)
        val targetH = (h * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(source, targetW, targetH, true)
    }
}
