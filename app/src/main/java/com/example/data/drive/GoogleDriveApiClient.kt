package com.example.data.drive

import com.example.data.model.GoogleDriveBillStoragePlan
import java.io.File
import java.io.IOException
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import okio.source
import org.json.JSONArray
import org.json.JSONObject

/**
 * Pure OkHttp Google Drive v3 REST API client.
 * - Uses injectable baseUrl so all flows (folder creation, permission sharing, multipart upload,
 *   post-upload verification, and streaming download) are unit-tested with MockWebServer.
 * - Never marks an upload successful until Drive confirms the file ID and passes read-back
 *   verification (non-trashed + byte size / MD5 match when returned).
 */
class GoogleDriveApiClient(
  private val baseUrl: String = "https://www.googleapis.com",
  private val client: OkHttpClient =
    OkHttpClient.Builder()
      .connectTimeout(25, TimeUnit.SECONDS)
      .readTimeout(60, TimeUnit.SECONDS)
      .writeTimeout(120, TimeUnit.SECONDS)
      .build(),
) {
  private val jsonMediaType = "application/json; charset=UTF-8".toMediaType()
  private val trimmedBase: String = baseUrl.trimEnd('/')

  suspend fun ensureFolderStructure(
    accessToken: String,
    existingConfig: DriveFolderConfig,
    ownerEmail: String,
    coAdminEmail: String,
    shareWithCoAdmin: Boolean,
  ): DriveApiResult<DriveFolderConfig> =
    withContext(Dispatchers.IO) {
      val rootId =
        existingConfig.rootFolderId.takeIf { it.isNotBlank() && isFolderAccessible(accessToken, it) }
          ?: when (
            val r = findOrCreateFolder(accessToken, GoogleDriveBillStoragePlan.ROOT_FOLDER_NAME, null)
          ) {
            is DriveApiResult.Success -> r.data
            is DriveApiResult.Failure -> return@withContext r
          }

      val purchaseId =
        existingConfig.purchaseBillsFolderId.takeIf { it.isNotBlank() && isFolderAccessible(accessToken, it) }
          ?: when (
            val r = findOrCreateFolder(accessToken, GoogleDriveBillStoragePlan.BILLS_SUBFOLDER_NAME, rootId)
          ) {
            is DriveApiResult.Success -> r.data
            is DriveApiResult.Failure -> return@withContext r
          }

      val customerId =
        existingConfig.customerBillsFolderId.takeIf { it.isNotBlank() && isFolderAccessible(accessToken, it) }
          ?: when (
            val r = findOrCreateFolder(accessToken, GoogleDriveBillStoragePlan.CUSTOMER_BILLS_SUBFOLDER_NAME, rootId)
          ) {
            is DriveApiResult.Success -> r.data
            is DriveApiResult.Failure -> return@withContext r
          }

      val scannedId =
        existingConfig.scannedDocsFolderId.takeIf { it.isNotBlank() && isFolderAccessible(accessToken, it) }
          ?: when (
            val r = findOrCreateFolder(accessToken, GoogleDriveBillStoragePlan.SCANNED_DOCS_SUBFOLDER_NAME, rootId)
          ) {
            is DriveApiResult.Success -> r.data
            is DriveApiResult.Failure -> return@withContext r
          }

      var sharedEmail = existingConfig.sharedWithEmail
      val normalizedCoAdmin = coAdminEmail.trim().lowercase()
      if (shareWithCoAdmin && normalizedCoAdmin.isNotBlank()) {
        val shareResult = ensureWriterPermission(accessToken, rootId, normalizedCoAdmin)
        if (shareResult is DriveApiResult.Success) {
          sharedEmail = normalizedCoAdmin
        } else if (shareResult is DriveApiResult.Failure && shareResult.isAuthError) {
          return@withContext shareResult
        }
      }

      DriveApiResult.Success(
        DriveFolderConfig(
          rootFolderId = rootId,
          purchaseBillsFolderId = purchaseId,
          customerBillsFolderId = customerId,
          scannedDocsFolderId = scannedId,
          ownerEmail = ownerEmail.trim().lowercase(),
          sharedWithEmail = sharedEmail,
        )
      )
    }

  suspend fun ensureWriterPermission(
    accessToken: String,
    folderId: String,
    emailAddress: String,
  ): DriveApiResult<Unit> =
    withContext(Dispatchers.IO) {
      val normalized = emailAddress.trim().lowercase()
      if (normalized.isBlank()) return@withContext DriveApiResult.Success(Unit)

      // Check existing permissions first so we don't re-create or re-email unnecessarily.
      val listReq =
        Request.Builder()
          .url(
            "$trimmedBase/drive/v3/files/${encodePath(folderId)}/permissions" +
              "?fields=permissions(id,emailAddress,role)&supportsAllDrives=true"
          )
          .addHeader("Authorization", "Bearer $accessToken")
          .get()
          .build()

      try {
        client.newCall(listReq).execute().use { resp ->
          if (resp.isSuccessful) {
            val perms = JSONObject(resp.body?.string().orEmpty()).optJSONArray("permissions") ?: JSONArray()
            for (i in 0 until perms.length()) {
              val p = perms.optJSONObject(i) ?: continue
              val addr = p.optString("emailAddress").trim().lowercase()
              val role = p.optString("role")
              if (addr == normalized && role in setOf("writer", "organizer", "fileOrganizer", "owner")) {
                return@withContext DriveApiResult.Success(Unit)
              }
            }
          } else if (resp.code == 401) {
            return@withContext parseHttpFailure(resp.code, resp.body?.string().orEmpty(), "Check Drive folder sharing")
          }
        }

        val bodyJson =
          JSONObject()
            .put("type", "user")
            .put("role", "writer")
            .put("emailAddress", normalized)
            .toString()
        val createReq =
          Request.Builder()
            .url(
              "$trimmedBase/drive/v3/files/${encodePath(folderId)}/permissions" +
                "?sendNotificationEmail=true&supportsAllDrives=true&fields=id,role,emailAddress"
            )
            .addHeader("Authorization", "Bearer $accessToken")
            .post(bodyJson.toRequestBody(jsonMediaType))
            .build()
        client.newCall(createReq).execute().use { resp ->
          val text = resp.body?.string().orEmpty()
          if (resp.isSuccessful) {
            DriveApiResult.Success(Unit)
          } else {
            parseHttpFailure(resp.code, text, "Share Drive folder with $normalized")
          }
        }
      } catch (e: IOException) {
        DriveApiResult.Failure("Network error while sharing folder: ${e.localizedMessage}", isRetryable = true)
      }
    }

  suspend fun findOrCreateFolder(
    accessToken: String,
    folderName: String,
    parentId: String?,
  ): DriveApiResult<String> =
    withContext(Dispatchers.IO) {
      val safeName = folderName.replace("'", "\\'")
      val query =
        buildString {
          append("name = '$safeName' and mimeType = 'application/vnd.google-apps.folder' and trashed = false")
          if (!parentId.isNullOrBlank()) {
            append(" and '$parentId' in parents")
          } else {
            append(" and 'root' in parents")
          }
        }
      val searchUrl =
        "$trimmedBase/drive/v3/files?q=${encodeQuery(query)}" +
          "&spaces=drive&pageSize=5&fields=files(id,name)&supportsAllDrives=true&includeItemsFromAllDrives=true"
      val searchReq =
        Request.Builder()
          .url(searchUrl)
          .addHeader("Authorization", "Bearer $accessToken")
          .get()
          .build()

      try {
        client.newCall(searchReq).execute().use { resp ->
          val body = resp.body?.string().orEmpty()
          if (!resp.isSuccessful) {
            return@withContext parseHttpFailure(resp.code, body, "Find Drive folder '$folderName'")
          }
          val files = JSONObject(body).optJSONArray("files") ?: JSONArray()
          if (files.length() > 0) {
            val foundId = files.optJSONObject(0)?.optString("id").orEmpty()
            if (foundId.isNotBlank()) return@withContext DriveApiResult.Success(foundId)
          }
        }

        val metadata =
          JSONObject()
            .put("name", folderName)
            .put("mimeType", "application/vnd.google-apps.folder")
        if (!parentId.isNullOrBlank()) {
          metadata.put("parents", JSONArray().put(parentId))
        }
        val createReq =
          Request.Builder()
            .url("$trimmedBase/drive/v3/files?fields=id,name&supportsAllDrives=true")
            .addHeader("Authorization", "Bearer $accessToken")
            .post(metadata.toString().toRequestBody(jsonMediaType))
            .build()
        client.newCall(createReq).execute().use { resp ->
          val body = resp.body?.string().orEmpty()
          if (!resp.isSuccessful) {
            return@withContext parseHttpFailure(resp.code, body, "Create Drive folder '$folderName'")
          }
          val createdId = JSONObject(body).optString("id")
          if (createdId.isBlank()) {
            return@withContext DriveApiResult.Failure("Google Drive did not return a folder ID")
          }
          DriveApiResult.Success(createdId)
        }
      } catch (e: IOException) {
        DriveApiResult.Failure("Network error accessing Drive folder: ${e.localizedMessage}", isRetryable = true)
      }
    }

  private fun isFolderAccessible(accessToken: String, folderId: String): Boolean {
    val req =
      Request.Builder()
        .url("$trimmedBase/drive/v3/files/${encodePath(folderId)}?fields=id,trashed&supportsAllDrives=true")
        .addHeader("Authorization", "Bearer $accessToken")
        .get()
        .build()
    return runCatching {
      client.newCall(req).execute().use { resp ->
        if (!resp.isSuccessful) return@use false
        val json = JSONObject(resp.body?.string().orEmpty())
        json.optString("id").isNotBlank() && !json.optBoolean("trashed", false)
      }
    }.getOrDefault(false)
  }

  /**
   * Uploads a file using Drive v3 multipart/related upload and immediately verifies the uploaded
   * object via GET /drive/v3/files/{id} before returning Success.
   */
  suspend fun uploadFileVerified(
    accessToken: String,
    localFile: File,
    fileName: String,
    mimeType: String,
    folderId: String,
    appProperties: Map<String, String> = emptyMap(),
  ): DriveApiResult<DriveUploadedFile> =
    withContext(Dispatchers.IO) {
      if (!localFile.exists() || localFile.length() == 0L) {
        return@withContext DriveApiResult.Failure(
          message = "Local attachment file is missing or empty",
          isRetryable = false,
        )
      }
      val expectedSize = localFile.length()
      val expectedMd5 = runCatching { md5Hex(localFile) }.getOrDefault("")
      val effectiveMime = mimeType.ifBlank { "application/octet-stream" }

      val metadataJson =
        JSONObject()
          .put("name", fileName.ifBlank { localFile.name })
          .put("parents", JSONArray().put(folderId))
          .apply {
            if (appProperties.isNotEmpty()) {
              val props = JSONObject()
              appProperties.forEach { (k, v) -> props.put(k.take(64), v.take(120)) }
              put("appProperties", props)
            }
          }
          .toString()

      val boundary = "rk_drive_${UUID.randomUUID()}"
      val headerBytes =
        buildString {
          append("--$boundary\r\n")
          append("Content-Type: application/json; charset=UTF-8\r\n\r\n")
          append(metadataJson)
          append("\r\n--$boundary\r\n")
          append("Content-Type: $effectiveMime\r\n\r\n")
        }.toByteArray(Charsets.UTF_8)
      val footerBytes = "\r\n--$boundary--".toByteArray(Charsets.UTF_8)
      val contentMediaType = "multipart/related; boundary=$boundary".toMediaType()

      val multipartBody =
        object : RequestBody() {
          override fun contentType() = contentMediaType

          override fun contentLength(): Long = headerBytes.size + expectedSize + footerBytes.size

          override fun writeTo(sink: BufferedSink) {
            sink.write(headerBytes)
            localFile.source().use { source -> sink.writeAll(source) }
            sink.write(footerBytes)
          }
        }

      val uploadUrl =
        "$trimmedBase/upload/drive/v3/files?uploadType=multipart&supportsAllDrives=true" +
          "&fields=id,name,mimeType,size,md5Checksum,webViewLink,parents"

      val uploadReq =
        Request.Builder()
          .url(uploadUrl)
          .addHeader("Authorization", "Bearer $accessToken")
          .post(multipartBody)
          .build()

      try {
        val uploadedId: String
        val uploadedName: String
        val uploadedMime: String
        val uploadedLink: String?
        client.newCall(uploadReq).execute().use { resp ->
          val body = resp.body?.string().orEmpty()
          if (!resp.isSuccessful) {
            return@withContext parseHttpFailure(resp.code, body, "Upload bill to Google Drive")
          }
          val json = JSONObject(body)
          uploadedId = json.optString("id")
          if (uploadedId.isBlank()) {
            return@withContext DriveApiResult.Failure("Drive upload did not return a confirmed file ID")
          }
          uploadedName = json.optString("name", fileName)
          uploadedMime = json.optString("mimeType", effectiveMime)
          uploadedLink = json.optString("webViewLink").takeIf { it.startsWith("https://") }
        }

        // Mandatory cloud verification step before marking UPLOADED or deleting local pending file.
        val verifyReq =
          Request.Builder()
            .url(
              "$trimmedBase/drive/v3/files/${encodePath(uploadedId)}" +
                "?fields=id,name,mimeType,size,md5Checksum,webViewLink,trashed,parents&supportsAllDrives=true"
            )
            .addHeader("Authorization", "Bearer $accessToken")
            .get()
            .build()

        client.newCall(verifyReq).execute().use { resp ->
          val body = resp.body?.string().orEmpty()
          if (!resp.isSuccessful) {
            return@withContext parseHttpFailure(resp.code, body, "Verify uploaded file on Drive")
          }
          val json = JSONObject(body)
          val remoteId = json.optString("id")
          val trashed = json.optBoolean("trashed", false)
          val remoteSize = json.optString("size").toLongOrNull() ?: -1L
          val remoteMd5 = json.optString("md5Checksum").lowercase()
          val remoteLink = json.optString("webViewLink").takeIf { it.startsWith("https://") } ?: uploadedLink

          if (remoteId != uploadedId || trashed) {
            return@withContext DriveApiResult.Failure("Drive verification failed: file missing or trashed")
          }
          if (remoteSize >= 0L && remoteSize != expectedSize) {
            return@withContext DriveApiResult.Failure(
              "Drive size mismatch (expected $expectedSize bytes, Drive reported $remoteSize bytes)"
            )
          }
          if (expectedMd5.isNotBlank() && remoteMd5.isNotBlank() && remoteMd5 != expectedMd5) {
            return@withContext DriveApiResult.Failure(
              "Drive checksum mismatch — keeping local copy safely for retry"
            )
          }

          DriveApiResult.Success(
            DriveUploadedFile(
              fileId = remoteId,
              name = json.optString("name", uploadedName),
              mimeType = json.optString("mimeType", uploadedMime),
              sizeBytes = if (remoteSize >= 0L) remoteSize else expectedSize,
              md5Checksum = remoteMd5.ifBlank { expectedMd5 },
              webViewLink = remoteLink ?: "https://drive.google.com/file/d/$remoteId/view",
              parentFolderId = folderId,
              verified = true,
            )
          )
        }
      } catch (e: IOException) {
        DriveApiResult.Failure("Network error during Drive upload: ${e.localizedMessage}", isRetryable = true)
      }
    }

  /**
   * Streams a shared document from Google Drive into a temp file, verifies non-empty size,
   * and atomically renames it to destinationFile.
   */
  suspend fun downloadFile(
    accessToken: String,
    driveFileId: String,
    destinationFile: File,
    expectedSizeBytes: Long = 0L,
  ): DriveApiResult<File> =
    withContext(Dispatchers.IO) {
      val req =
        Request.Builder()
          .url("$trimmedBase/drive/v3/files/${encodePath(driveFileId)}?alt=media&supportsAllDrives=true")
          .addHeader("Authorization", "Bearer $accessToken")
          .get()
          .build()

      val tempFile = File(destinationFile.parentFile ?: destinationFile.absoluteFile.parentFile, "${destinationFile.name}.part")
      try {
        destinationFile.parentFile?.mkdirs()
        client.newCall(req).execute().use { resp ->
          if (!resp.isSuccessful) {
            val errBody = resp.body?.string().orEmpty()
            return@withContext parseHttpFailure(resp.code, errBody, "Download document from Google Drive")
          }
          val body = resp.body ?: return@withContext DriveApiResult.Failure("Empty response from Google Drive")
          body.byteStream().use { input ->
            tempFile.outputStream().use { output -> input.copyTo(output) }
          }
        }
        val actualSize = tempFile.length()
        if (actualSize == 0L) {
          tempFile.delete()
          return@withContext DriveApiResult.Failure("Downloaded file was empty")
        }
        if (expectedSizeBytes > 0L && actualSize != expectedSizeBytes) {
          tempFile.delete()
          return@withContext DriveApiResult.Failure(
            "Incomplete download (expected $expectedSizeBytes bytes, got $actualSize bytes)"
          )
        }
        if (destinationFile.exists()) destinationFile.delete()
        if (!tempFile.renameTo(destinationFile)) {
          tempFile.copyTo(destinationFile, overwrite = true)
          tempFile.delete()
        }
        DriveApiResult.Success(destinationFile)
      } catch (e: IOException) {
        tempFile.delete()
        DriveApiResult.Failure("Network error downloading document: ${e.localizedMessage}", isRetryable = true)
      }
    }

  private fun parseHttpFailure(code: Int, rawBody: String, action: String): DriveApiResult.Failure {
    val apiMessage =
      runCatching {
        JSONObject(rawBody).optJSONObject("error")?.optString("message").orEmpty()
      }.getOrDefault("")
    val isAuth = code == 401
    val retryable = code in setOf(408, 429, 500, 502, 503, 504) || isAuth
    val humanMsg =
      when (code) {
        401 -> "Google Drive sign-in expired — tap Authorize Drive to reconnect"
        403 ->
          if (apiMessage.contains("not been used", ignoreCase = true) || apiMessage.contains("disabled", ignoreCase = true)) {
            "Enable Google Drive API (free) in Google Cloud Console for this project"
          } else {
            apiMessage.ifBlank { "Access denied on shared Google Drive folder — ask the Shop Owner to share the folder" }
          }
        404 -> "File or shared folder not found on Google Drive (verify folder sharing permissions)"
        429 -> "Google Drive rate limit reached — retrying automatically shortly"
        else -> apiMessage.ifBlank { "$action failed (HTTP $code)" }
      }
    return DriveApiResult.Failure(
      message = humanMsg,
      httpCode = code,
      isAuthError = isAuth,
      isRetryable = retryable,
    )
  }

  private fun encodeQuery(q: String): String = URLEncoder.encode(q, "UTF-8")

  private fun encodePath(segment: String): String = URLEncoder.encode(segment, "UTF-8").replace("+", "%20")

  private fun md5Hex(file: File): String {
    val digest = MessageDigest.getInstance("MD5")
    file.inputStream().use { input ->
      val buf = ByteArray(8192)
      var read = input.read(buf)
      while (read > 0) {
        digest.update(buf, 0, read)
        read = input.read(buf)
      }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
  }
}
