package com.example.data.local

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class StoredAttachmentFile(
  val filePath: String,
  val displayName: String,
  val mimeType: String,
  val isPdf: Boolean,
  val sizeBytes: Long,
)

/**
 * Copies picked handwritten bill photos (via Photo Picker) and PDFs (via SAF OpenDocument)
 * into app-internal storage so they work offline without broad storage permissions.
 */
class CustomerAttachmentStore(private val context: Context) {
  private val attachmentsDir: File
    get() = File(context.filesDir, "customer_attachments").apply { if (!exists()) mkdirs() }

  suspend fun saveAttachmentFromUri(
    sourceUri: Uri,
    forcePdfHint: Boolean = false,
  ): StoredAttachmentFile? =
    withContext(Dispatchers.IO) {
      runCatching {
        val resolver = context.contentResolver
        val rawMime = resolver.getType(sourceUri).orEmpty()
        val displayName = queryDisplayName(sourceUri)
        val isPdf =
          forcePdfHint ||
            rawMime.equals("application/pdf", ignoreCase = true) ||
            displayName.endsWith(".pdf", ignoreCase = true)
        val effectiveMime =
          when {
            isPdf -> "application/pdf"
            rawMime.startsWith("image/") -> rawMime
            else -> "image/jpeg"
          }
        val extension =
          when {
            isPdf -> "pdf"
            else ->
              MimeTypeMap.getSingleton().getExtensionFromMimeType(effectiveMime)
                ?.takeIf { it.isNotBlank() }
                ?: displayName.substringAfterLast('.', "").takeIf { it.length in 2..4 }
                ?: "jpg"
          }
        val safeName =
          displayName.ifBlank {
            if (isPdf) "Bill_${UUID.randomUUID().toString().take(6)}.pdf"
            else "Bill_${UUID.randomUUID().toString().take(6)}.$extension"
          }
        val destFile = File(attachmentsDir, "${UUID.randomUUID()}.$extension")
        resolver.openInputStream(sourceUri)?.use { input ->
          destFile.outputStream().use { output -> input.copyTo(output) }
        } ?: return@runCatching null

        StoredAttachmentFile(
          filePath = destFile.absolutePath,
          displayName = safeName,
          mimeType = effectiveMime,
          isPdf = isPdf,
          sizeBytes = destFile.length(),
        )
      }.getOrNull()
    }

  private fun queryDisplayName(uri: Uri): String {
    return runCatching {
      context.contentResolver
        .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
        ?.use { cursor ->
          if (cursor.moveToFirst()) {
            val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (idx >= 0) cursor.getString(idx).orEmpty() else ""
          } else ""
        }
        .orEmpty()
    }.getOrDefault("")
  }
}
