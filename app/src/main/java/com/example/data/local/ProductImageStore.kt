package com.example.data.local

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Copies picked product images into app-internal storage so they remain
 * available offline across restarts without broad storage permissions.
 */
class ProductImageStore(private val context: Context) {
  private val imagesDir: File
    get() = File(context.filesDir, "product_images").apply { if (!exists()) mkdirs() }

  suspend fun saveImageFromUri(sourceUri: Uri): String? =
    withContext(Dispatchers.IO) {
      runCatching {
        val resolver = context.contentResolver
        val mimeType = resolver.getType(sourceUri)
        val extension =
          mimeType?.let { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) } ?: "jpg"
        val destFile = File(imagesDir, "${UUID.randomUUID()}.$extension")
        resolver.openInputStream(sourceUri)?.use { input ->
          destFile.outputStream().use { output -> input.copyTo(output) }
        } ?: return@runCatching null
        destFile.absolutePath
      }.getOrNull()
    }
}
