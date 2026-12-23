package com.example.data.drive

import android.content.Context
import android.webkit.MimeTypeMap
import com.example.data.model.GoogleDriveBillStoragePlan
import java.io.File
import java.util.UUID

/**
 * Separates temporary upload-queue copies from evictable Drive preview cache:
 * - `filesDir/pending_uploads/`: holds files ONLY until Google Drive confirms upload & verification.
 * - `cacheDir/drive_cache/`: temporary preview cache for downloaded/uploaded Drive files (capped LRU).
 *
 * Clearing cache NEVER deletes pending un-uploaded files.
 */
class AttachmentFileStore(private val context: Context) {

  val pendingUploadsDir: File
    get() = File(context.filesDir, "pending_uploads").apply { if (!exists()) mkdirs() }

  val driveCacheDir: File
    get() = File(context.cacheDir, "drive_cache").apply { if (!exists()) mkdirs() }

  fun createPendingFile(extension: String): File =
    File(pendingUploadsDir, "${UUID.randomUUID()}.${extension.lowercase().ifBlank { "bin" }}")

  fun cacheFileFor(driveFileId: String, mimeType: String, displayName: String): File {
    val ext = resolveExtension(mimeType, displayName)
    val safeId = driveFileId.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
    return File(driveCacheDir, "$safeId.$ext")
  }

  /**
   * Moves a verified uploaded file from durable pending storage into the evictable preview cache,
   * deleting the pending copy ONLY after verification succeeded.
   * Returns the new cache file path (or original path if move failed).
   */
  fun promoteToCacheAndDeletePending(
    pendingPath: String,
    driveFileId: String,
    mimeType: String,
    displayName: String,
  ): Pair<String, Boolean> {
    val source = File(pendingPath)
    val dest = cacheFileFor(driveFileId, mimeType, displayName)
    if (!source.exists()) {
      return if (dest.exists()) dest.absolutePath to true else "" to true
    }
    return runCatching {
      dest.parentFile?.mkdirs()
      if (!dest.exists() || dest.length() != source.length()) {
        source.copyTo(dest, overwrite = true)
      }
      // Safe to remove permanent local copy ONLY because caller already verified Drive upload & Firestore write.
      val isUnderPendingOrLegacy = isManagedLocalAttachment(source)
      if (isUnderPendingOrLegacy && dest.exists() && dest.length() == source.length()) {
        source.delete()
      }
      trimCacheIfNeeded()
      dest.absolutePath to true
    }.getOrElse {
      pendingPath to false
    }
  }

  fun resolveReadableFile(
    localPath: String,
    driveFileId: String?,
    mimeType: String,
    displayName: String,
  ): File? {
    if (localPath.isNotBlank()) {
      val f = File(localPath)
      if (f.exists() && f.length() > 0L) return f
    }
    if (!driveFileId.isNullOrBlank()) {
      val cached = cacheFileFor(driveFileId, mimeType, displayName)
      if (cached.exists() && cached.length() > 0L) {
        cached.setLastModified(System.currentTimeMillis())
        return cached
      }
    }
    return null
  }

  fun getPendingQueueBytes(): Long = dirSizeBytes(pendingUploadsDir)

  fun getTemporaryCacheBytes(): Long = dirSizeBytes(driveCacheDir)

  /**
   * Deletes ONLY temporary Drive preview cache files; pending un-uploaded files are untouched.
   */
  fun clearTemporaryCache(): Long {
    val freed = getTemporaryCacheBytes()
    driveCacheDir.listFiles()?.forEach { file ->
      runCatching { file.deleteRecursively() }
    }
    return freed
  }

  fun trimCacheIfNeeded(maxBytes: Long = GoogleDriveBillStoragePlan.MAX_LOCAL_CACHE_BYTES) {
    val files = driveCacheDir.listFiles()?.filter { it.isFile }?.sortedBy { it.lastModified() } ?: return
    var total = files.sumOf { it.length() }
    for (file in files) {
      if (total <= maxBytes) break
      val len = file.length()
      if (runCatching { file.delete() }.getOrDefault(false)) {
        total -= len
      }
    }
  }

  private fun isManagedLocalAttachment(file: File): Boolean {
    val canonical = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
    val allowedRoots =
      listOf(
        File(context.filesDir, "pending_uploads"),
        File(context.filesDir, "purchase_bills"),
        File(context.filesDir, "customer_attachments"),
      ).map { runCatching { it.canonicalPath }.getOrDefault(it.absolutePath) }
    return allowedRoots.any { root -> canonical.startsWith(root + File.separator) }
  }

  private fun dirSizeBytes(dir: File): Long {
    if (!dir.exists()) return 0L
    return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
  }

  private fun resolveExtension(mimeType: String, displayName: String): String {
    if (mimeType.equals("application/pdf", ignoreCase = true) || displayName.endsWith(".pdf", ignoreCase = true)) {
      return "pdf"
    }
    val fromMime = MimeTypeMap.getSingleton().getExtensionFromMimeType(mimeType)
    if (!fromMime.isNullOrBlank()) return fromMime
    val fromName = displayName.substringAfterLast('.', "").lowercase()
    return if (fromName.length in 2..4) fromName else "jpg"
  }
}
