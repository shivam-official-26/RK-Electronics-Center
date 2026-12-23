package com.example.data.local

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import java.io.File
import java.security.MessageDigest
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class StoredBillFile(
  val localFilePath: String,
  val displayName: String,
  val mimeType: String,
  val isPdf: Boolean,
  val sizeBytes: Long,
  val sha256Checksum: String,
)

/**
 * Stores purchase bill photos (from Camera or Photo Picker) and PDFs (from SAF OpenDocument)
 * in the temporary durable `pending_uploads/` queue with SHA-256 checksums.
 * Once Google Drive upload & verification succeed, DriveUploadQueueManager moves the file
 * into the clearable `drive_cache/` preview directory.
 *
 * Requires zero broad storage permissions.
 */
class PurchaseBillStore(private val context: Context) {
  private val billsDir: File
    get() = File(context.filesDir, "pending_uploads").apply { if (!exists()) mkdirs() }

  private val cameraTempDir: File
    get() = File(context.cacheDir, "camera_tmp").apply { if (!exists()) mkdirs() }

  /**
   * Creates a temporary FileProvider URI for ActivityResultContracts.TakePicture().
   */
  fun createCameraCaptureUri(): Pair<Uri, File> {
    val tempFile = File(cameraTempDir, "bill_${UUID.randomUUID()}.jpg")
    val uri =
      FileProvider.getUriForFile(
        context,
        "${context.packageName}.fileprovider",
        tempFile,
      )
    return uri to tempFile
  }

  suspend fun saveCapturedPhotoFile(tempFile: File): StoredBillFile? =
    withContext(Dispatchers.IO) {
      runCatching {
        if (!tempFile.exists() || tempFile.length() == 0L) return@runCatching null
        val destFile = File(billsDir, "${UUID.randomUUID()}.jpg")
        tempFile.inputStream().use { input ->
          destFile.outputStream().use { output -> input.copyTo(output) }
        }
        tempFile.delete()
        StoredBillFile(
          localFilePath = destFile.absolutePath,
          displayName = "Bill_Photo_${System.currentTimeMillis() % 100_000}.jpg",
          mimeType = "image/jpeg",
          isPdf = false,
          sizeBytes = destFile.length(),
          sha256Checksum = sha256Of(destFile),
        )
      }.getOrNull()
    }

  suspend fun saveBillFromUri(
    sourceUri: Uri,
    forcePdfHint: Boolean = false,
  ): StoredBillFile? =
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
          if (isPdf) "pdf"
          else MimeTypeMap.getSingleton().getExtensionFromMimeType(effectiveMime)
            ?.takeIf { it.isNotBlank() }
            ?: displayName.substringAfterLast('.', "").takeIf { it.length in 2..4 }
            ?: "jpg"
        val safeName =
          displayName.ifBlank {
            if (isPdf) "Supplier_Bill_${UUID.randomUUID().toString().take(6)}.pdf"
            else "Supplier_Bill_${UUID.randomUUID().toString().take(6)}.$extension"
          }
        val destFile = File(billsDir, "${UUID.randomUUID()}.$extension")
        resolver.openInputStream(sourceUri)?.use { input ->
          destFile.outputStream().use { output -> input.copyTo(output) }
        } ?: return@runCatching null

        StoredBillFile(
          localFilePath = destFile.absolutePath,
          displayName = safeName,
          mimeType = effectiveMime,
          isPdf = isPdf,
          sizeBytes = destFile.length(),
          sha256Checksum = sha256Of(destFile),
        )
      }.getOrNull()
    }

  private fun sha256Of(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
      val buffer = ByteArray(8192)
      var read = input.read(buffer)
      while (read > 0) {
        digest.update(buffer, 0, read)
        read = input.read(buffer)
      }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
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
