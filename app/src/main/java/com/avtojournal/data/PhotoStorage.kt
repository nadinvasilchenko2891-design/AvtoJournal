package com.avtojournal.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

/**
 * Хранит фотографии во внутренней папке приложения (files/photos).
 * Снимки уменьшаются до MAX_SIDE пикселей и сохраняются в JPEG,
 * чтобы база не раздувалась до гигабайт.
 */
class PhotoStorage(private val context: Context, dirName: String = "photos") {

    /** dirName можно поменять в тестах, чтобы не пересекаться с фото приложения. */
    val dir: File = File(context.filesDir, dirName).apply { mkdirs() }

    fun file(name: String): File = File(dir, File(name).name)

    /** Временный файл + Uri для камеры. */
    fun newCameraUri(): Uri {
        val camDir = File(context.cacheDir, "camera").apply { mkdirs() }
        val f = File(camDir, "cam_${newId()}.jpg")
        return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", f)
    }

    fun clearCameraCache() {
        File(context.cacheDir, "camera").listFiles()?.forEach { it.delete() }
    }

    /** Когда снято фото (из самого снимка). Мессенджеры дату часто вырезают — тогда null. */
    suspend fun takenAt(uri: Uri): Long? = withContext(Dispatchers.IO) {
        runCatching {
            context.contentResolver.openInputStream(uri)?.use {
                val e = ExifInterface(it)
                PhotoDate.parse(e.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL) ?: e.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED))
            }
        }.getOrNull()
    }

    /** Копирует картинку из Uri (галерея/камера) в хранилище. Возвращает имя файла. */
    suspend fun importFromUri(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null

            var sample = 1
            while (bounds.outWidth / (sample * 2) >= MAX_SIDE || bounds.outHeight / (sample * 2) >= MAX_SIDE) {
                sample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            var bmp = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
                ?: return@runCatching null

            val orientation = resolver.openInputStream(uri)?.use {
                ExifInterface(it).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
            val degrees = when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }

            val maxSide = maxOf(bmp.width, bmp.height)
            if (maxSide > MAX_SIDE || degrees != 0f) {
                val scale = if (maxSide > MAX_SIDE) MAX_SIDE.toFloat() / maxSide else 1f
                val m = Matrix().apply {
                    postScale(scale, scale)
                    postRotate(degrees)
                }
                val transformed = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
                if (transformed != bmp) bmp.recycle()
                bmp = transformed
            }

            val name = "${newId()}.jpg"
            FileOutputStream(file(name)).use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
            bmp.recycle()
            name
        }.getOrNull()
    }

    fun delete(name: String?) {
        if (name.isNullOrBlank()) return
        file(name).delete()
    }

    fun deleteAllFiles() {
        dir.listFiles()?.forEach { it.delete() }
    }

    fun allFileNames(): Set<String> = dir.listFiles()?.map { it.name }?.toSet() ?: emptySet()

    companion object {
        const val MAX_SIDE = 2048
    }
}
