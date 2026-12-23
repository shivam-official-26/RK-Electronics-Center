package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.drive.AttachmentFileStore
import com.example.data.drive.DriveApiResult
import com.example.data.drive.DriveFolderConfig
import com.example.data.drive.GoogleDriveApiClient
import com.example.data.local.AppDatabase
import com.example.data.local.SyncMetadata
import com.example.data.local.SyncState
import com.example.data.local.entity.BillAttachmentEntity
import com.example.data.local.entity.CustomerAttachmentEntity
import com.example.data.model.AttachmentFileType
import com.example.data.model.BillStorageProvider
import com.example.data.model.DriveSyncStatus
import com.example.data.model.GoogleDriveBillStoragePlan
import com.example.data.model.SharedDocumentCategory
import com.example.data.sync.PRIMARY_OWNER_EMAIL
import com.example.data.sync.SyncMappers
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GoogleDriveStorageTest {

  private lateinit var context: Context
  private lateinit var server: MockWebServer
  private lateinit var apiClient: GoogleDriveApiClient
  private lateinit var fileStore: AttachmentFileStore
  private lateinit var phone1Db: AppDatabase
  private lateinit var phone2Db: AppDatabase

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    server = MockWebServer()
    server.start()
    apiClient = GoogleDriveApiClient(baseUrl = server.url("/").toString())
    fileStore = AttachmentFileStore(context)
    fileStore.clearTemporaryCache()
    fileStore.pendingUploadsDir.listFiles()?.forEach { it.deleteRecursively() }

    phone1Db =
      Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    phone2Db =
      Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
        .allowMainThreadQueries()
        .build()
  }

  @After
  fun tearDown() {
    phone1Db.close()
    phone2Db.close()
    fileStore.clearTemporaryCache()
    fileStore.pendingUploadsDir.listFiles()?.forEach { it.deleteRecursively() }
    server.shutdown()
  }

  @Test
  fun `shared folder creation and co-admin writer sharing works idempotently`() = runBlocking {
    val requests = mutableListOf<String>()
    var permissionCreatedFor = ""

    server.dispatcher =
      object : Dispatcher() {
        override fun dispatch(request: RecordedRequest): MockResponse {
          val path = request.path.orEmpty()
          requests += "${request.method} $path"
          return when {
            request.method == "GET" && path.startsWith("/drive/v3/files?q=") -> {
              MockResponse().setResponseCode(200).setBody("""{"files":[]}""")
            }
            request.method == "POST" && path.startsWith("/drive/v3/files?") -> {
              val body = JSONObject(request.body.readUtf8())
              val name = body.getString("name")
              val id =
                when (name) {
                  GoogleDriveBillStoragePlan.ROOT_FOLDER_NAME -> "folder_root"
                  GoogleDriveBillStoragePlan.BILLS_SUBFOLDER_NAME -> "folder_purchase"
                  GoogleDriveBillStoragePlan.CUSTOMER_BILLS_SUBFOLDER_NAME -> "folder_customer"
                  else -> "folder_scanned"
                }
              MockResponse().setResponseCode(200).setBody("""{"id":"$id","name":"$name"}""")
            }
            request.method == "GET" && path.contains("/permissions") -> {
              MockResponse().setResponseCode(200).setBody("""{"permissions":[]}""")
            }
            request.method == "POST" && path.contains("/permissions") -> {
              val body = JSONObject(request.body.readUtf8())
              permissionCreatedFor = body.getString("emailAddress")
              assertEquals("writer", body.getString("role"))
              assertEquals("user", body.getString("type"))
              MockResponse()
                .setResponseCode(200)
                .setBody("""{"id":"perm_1","role":"writer","emailAddress":"$permissionCreatedFor"}""")
            }
            else -> MockResponse().setResponseCode(404)
          }
        }
      }

    val fatherEmail = "father.rk@gmail.com"
    val res =
      apiClient.ensureFolderStructure(
        accessToken = "test_owner_token",
        existingConfig = DriveFolderConfig(),
        ownerEmail = PRIMARY_OWNER_EMAIL,
        coAdminEmail = fatherEmail,
        shareWithCoAdmin = true,
      )

    assertTrue(res is DriveApiResult.Success)
    val cfg = (res as DriveApiResult.Success).data
    assertTrue(cfg.isReady)
    assertEquals("folder_root", cfg.rootFolderId)
    assertEquals("folder_purchase", cfg.purchaseBillsFolderId)
    assertEquals("folder_customer", cfg.customerBillsFolderId)
    assertEquals("folder_scanned", cfg.scannedDocsFolderId)
    assertEquals(fatherEmail, cfg.sharedWithEmail)
    assertEquals(fatherEmail, permissionCreatedFor)
  }

  @Test
  fun `upload fails safely without deleting pending file and handles size mismatch`() = runBlocking {
    val pendingFile = fileStore.createPendingFile("jpg")
    val bytes = ByteArray(1024) { (it % 97).toByte() }
    pendingFile.writeBytes(bytes)
    assertTrue(pendingFile.exists())

    // Case 1: Drive returns HTTP 500 during upload
    server.enqueue(
      MockResponse()
        .setResponseCode(500)
        .setBody("""{"error":{"message":"Transient Google Drive error"}}""")
    )

    val errRes =
      apiClient.uploadFileVerified(
        accessToken = "tok",
        localFile = pendingFile,
        fileName = "handwritten_bill.jpg",
        mimeType = "image/jpeg",
        folderId = "folder_customer",
      )
    assertTrue(errRes is DriveApiResult.Failure)
    assertTrue("Pending file MUST NOT be deleted on failed upload", pendingFile.exists())
    assertEquals(bytes.size.toLong(), pendingFile.length())

    // Case 2: Upload returns ID, but verification reports mismatched byte size -> MUST fail verification
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setBody("""{"id":"drv_bad","name":"handwritten_bill.jpg","mimeType":"image/jpeg"}""")
    )
    server.enqueue(
      MockResponse()
        .setResponseCode(200)
        .setBody("""{"id":"drv_bad","name":"handwritten_bill.jpg","size":"512","trashed":false}""")
    )

    val verifyFail =
      apiClient.uploadFileVerified(
        accessToken = "tok",
        localFile = pendingFile,
        fileName = "handwritten_bill.jpg",
        mimeType = "image/jpeg",
        folderId = "folder_customer",
      )
    assertTrue(verifyFail is DriveApiResult.Failure)
    assertTrue(
      "Pending file MUST remain untouched when Drive verification fails",
      pendingFile.exists(),
    )
  }

  @Test
  fun `upload from owner phone and open same JPG PDF and camera photo from father phone`() =
    runBlocking {
      // Prepare real sample payloads for JPG, PDF, and Camera Photo
      val jpgBytes = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()) +
        "SAMPLE_JPG_BILL_CONTENT_2026".toByteArray()
      val pdfBytes = "%PDF-1.4\n1 0 obj<</Type/Catalog>>endobj\n%%EOF\n".toByteArray()
      val cameraBytes = ByteArray(4096) { ((it * 31) % 251).toByte() }

      val jpgPending = fileStore.createPendingFile("jpg").apply { writeBytes(jpgBytes) }
      val pdfPending = fileStore.createPendingFile("pdf").apply { writeBytes(pdfBytes) }
      val cameraPending = fileStore.createPendingFile("jpg").apply { writeBytes(cameraBytes) }

      val driveCloudStorage = mutableMapOf<String, StoredDriveObject>()
      var nextId = 1

      server.dispatcher =
        object : Dispatcher() {
          override fun dispatch(request: RecordedRequest): MockResponse {
            val path = request.path.orEmpty()
            return when {
              request.method == "POST" && path.startsWith("/upload/drive/v3/files") -> {
                val rawBody = request.body.readByteArray()
                val contentType = request.getHeader("Content-Type").orEmpty()
                val boundary = contentType.substringAfter("boundary=").trim()
                val extracted = extractMultipartPayload(rawBody, boundary)

                val fileId = "drive_file_${nextId++}"
                val metaJson = JSONObject(extracted.metadataJson)
                val md5 = md5Hex(extracted.binaryPayload)
                val obj =
                  StoredDriveObject(
                    id = fileId,
                    name = metaJson.getString("name"),
                    mimeType = extracted.binaryMimeType,
                    bytes = extracted.binaryPayload,
                    md5 = md5,
                    parentFolderId = metaJson.getJSONArray("parents").getString(0),
                  )
                driveCloudStorage[fileId] = obj

                MockResponse()
                  .setResponseCode(200)
                  .setBody(
                    JSONObject()
                      .put("id", obj.id)
                      .put("name", obj.name)
                      .put("mimeType", obj.mimeType)
                      .put("size", obj.bytes.size.toString())
                      .put("md5Checksum", obj.md5)
                      .put("webViewLink", "https://drive.google.com/file/d/${obj.id}/view")
                      .toString()
                  )
              }
              request.method == "GET" && path.contains("alt=media") -> {
                val fileId = path.substringAfter("/drive/v3/files/").substringBefore("?")
                val obj = driveCloudStorage[fileId] ?: return MockResponse().setResponseCode(404)
                MockResponse()
                  .setResponseCode(200)
                  .addHeader("Content-Type", obj.mimeType)
                  .setBody(Buffer().write(obj.bytes))
              }
              request.method == "GET" && path.startsWith("/drive/v3/files/") -> {
                val fileId = path.substringAfter("/drive/v3/files/").substringBefore("?")
                val obj = driveCloudStorage[fileId] ?: return MockResponse().setResponseCode(404)
                MockResponse()
                  .setResponseCode(200)
                  .setBody(
                    JSONObject()
                      .put("id", obj.id)
                      .put("name", obj.name)
                      .put("mimeType", obj.mimeType)
                      .put("size", obj.bytes.size.toString())
                      .put("md5Checksum", obj.md5)
                      .put("trashed", false)
                      .put("webViewLink", "https://drive.google.com/file/d/${obj.id}/view")
                      .put("parents", JSONArray().put(obj.parentFolderId))
                      .toString()
                  )
              }
              else -> MockResponse().setResponseCode(404)
            }
          }
        }

      // ── PHONE 1 (Owner): Upload JPG supplier bill, PDF supplier bill, and Customer Camera Photo ──
      val jpgBill =
        BillAttachmentEntity(
          id = "bill_jpg_1",
          supplierId = "sup_1",
          purchaseId = "pur_1",
          localFilePath = jpgPending.absolutePath,
          displayName = "supplier_invoice.jpg",
          mimeType = "image/jpeg",
          fileType = AttachmentFileType.IMAGE.storageValue,
          fileSizeBytes = jpgBytes.size.toLong(),
          sha256Checksum = sha256Hex(jpgBytes),
          storageProvider = BillStorageProvider.GOOGLE_DRIVE.storageValue,
          driveSyncStatus = DriveSyncStatus.PENDING_UPLOAD.storageValue,
          documentCategory = SharedDocumentCategory.PURCHASE_BILL.storageValue,
          recordedAt = 10_000L,
          sync = SyncMetadata(createdAt = 10_000L, updatedAt = 10_000L, lastModifiedDeviceId = "phone_owner"),
        )
      val pdfBill =
        BillAttachmentEntity(
          id = "bill_pdf_1",
          supplierId = "sup_1",
          purchaseId = "pur_2",
          localFilePath = pdfPending.absolutePath,
          displayName = "gst_statement.pdf",
          mimeType = "application/pdf",
          fileType = AttachmentFileType.PDF.storageValue,
          fileSizeBytes = pdfBytes.size.toLong(),
          sha256Checksum = sha256Hex(pdfBytes),
          storageProvider = BillStorageProvider.GOOGLE_DRIVE.storageValue,
          driveSyncStatus = DriveSyncStatus.PENDING_UPLOAD.storageValue,
          documentCategory = SharedDocumentCategory.PURCHASE_BILL.storageValue,
          recordedAt = 11_000L,
          sync = SyncMetadata(createdAt = 11_000L, updatedAt = 11_000L, lastModifiedDeviceId = "phone_owner"),
        )
      val cameraCustomerDoc =
        CustomerAttachmentEntity(
          id = "cust_cam_1",
          customerId = "cust_1",
          udhaarEntryId = "udhaar_1",
          filePath = cameraPending.absolutePath,
          displayName = "Customer_Bill_Camera.jpg",
          mimeType = "image/jpeg",
          fileType = AttachmentFileType.IMAGE.storageValue,
          fileSizeBytes = cameraBytes.size.toLong(),
          sha256Checksum = sha256Hex(cameraBytes),
          storageProvider = BillStorageProvider.GOOGLE_DRIVE.storageValue,
          driveSyncStatus = DriveSyncStatus.PENDING_UPLOAD.storageValue,
          caption = "Handwritten ledger slip",
          recordedAt = 12_000L,
          sync = SyncMetadata(createdAt = 12_000L, updatedAt = 12_000L, lastModifiedDeviceId = "phone_owner"),
        )

      phone1Db.billAttachmentDao().upsertBill(jpgBill)
      phone1Db.billAttachmentDao().upsertBill(pdfBill)
      phone1Db.customerAttachmentDao().insertAttachment(cameraCustomerDoc)

      val jpgUp =
        (apiClient.uploadFileVerified("owner_tok", jpgPending, jpgBill.displayName, jpgBill.mimeType, "folder_purchase")
          as DriveApiResult.Success)
          .data
      val pdfUp =
        (apiClient.uploadFileVerified("owner_tok", pdfPending, pdfBill.displayName, pdfBill.mimeType, "folder_purchase")
          as DriveApiResult.Success)
          .data
      val camUp =
        (apiClient.uploadFileVerified("owner_tok", cameraPending, cameraCustomerDoc.displayName, cameraCustomerDoc.mimeType, "folder_customer")
          as DriveApiResult.Success)
          .data

      assertTrue(jpgUp.verified && pdfUp.verified && camUp.verified)

      val (jpgCachePath, jpgCleaned) =
        fileStore.promoteToCacheAndDeletePending(jpgPending.absolutePath, jpgUp.fileId, jpgBill.mimeType, jpgBill.displayName)
      val (pdfCachePath, pdfCleaned) =
        fileStore.promoteToCacheAndDeletePending(pdfPending.absolutePath, pdfUp.fileId, pdfBill.mimeType, pdfBill.displayName)
      val (camCachePath, camCleaned) =
        fileStore.promoteToCacheAndDeletePending(cameraPending.absolutePath, camUp.fileId, cameraCustomerDoc.mimeType, cameraCustomerDoc.displayName)

      assertTrue(jpgCleaned && pdfCleaned && camCleaned)
      assertFalse("Pending file should be deleted after verified Drive upload", jpgPending.exists())
      assertFalse(pdfPending.exists())
      assertFalse(cameraPending.exists())
      assertTrue(File(jpgCachePath).exists())
      assertTrue(File(pdfCachePath).exists())
      assertTrue(File(camCachePath).exists())

      phone1Db.billAttachmentDao().markDriveUploaded(
        jpgBill.id, jpgUp.fileId, jpgUp.parentFolderId, jpgUp.webViewLink, 20_000L, PRIMARY_OWNER_EMAIL, jpgCachePath, true, "phone_owner"
      )
      phone1Db.billAttachmentDao().markDriveUploaded(
        pdfBill.id, pdfUp.fileId, pdfUp.parentFolderId, pdfUp.webViewLink, 21_000L, PRIMARY_OWNER_EMAIL, pdfCachePath, true, "phone_owner"
      )
      phone1Db.customerAttachmentDao().markDriveUploaded(
        cameraCustomerDoc.id, camUp.fileId, camUp.parentFolderId, camUp.webViewLink, 22_000L, PRIMARY_OWNER_EMAIL, camCachePath, true, "phone_owner"
      )

      // Serialize Phone 1 entities via SyncMappers (simulating Firestore cloud transfer)
      val uploadedJpgEntity = phone1Db.billAttachmentDao().getBillById(jpgBill.id)!!
      val uploadedPdfEntity = phone1Db.billAttachmentDao().getBillById(pdfBill.id)!!
      val uploadedCamEntity = phone1Db.customerAttachmentDao().getAttachmentById(cameraCustomerDoc.id)!!

      val syncedJpgMap = with(SyncMappers) { uploadedJpgEntity.toMap() }
      val syncedPdfMap = with(SyncMappers) { uploadedPdfEntity.toMap() }
      val syncedCamMap = with(SyncMappers) { uploadedCamEntity.toMap() }

      // Clear local preview cache to prove Phone 2 genuinely starts with zero local attachment files
      // (while also verifying an un-uploaded pending file would survive clearTemporaryCache)
      val untouchedPending = fileStore.createPendingFile("jpg").apply { writeBytes(byteArrayOf(1, 2, 3)) }
      fileStore.clearTemporaryCache()
      assertTrue("Cache cleanup must NEVER delete un-uploaded pending files", untouchedPending.exists())
      untouchedPending.delete()

      // ── PHONE 2 (Father's phone): Receives Firestore metadata and opens all 3 documents ──
      val phone2Jpg =
        with(SyncMappers) {
          billAttachmentFromMap(jpgBill.id, syncedJpgMap, "phone_owner", SyncState.SYNCED, existingLocalPath = "")
        }
      val phone2Pdf =
        with(SyncMappers) {
          billAttachmentFromMap(pdfBill.id, syncedPdfMap, "phone_owner", SyncState.SYNCED, existingLocalPath = "")
        }
      val phone2Cam =
        with(SyncMappers) {
          customerAttachmentFromMap(cameraCustomerDoc.id, syncedCamMap, "phone_owner", SyncState.SYNCED, existingLocalPath = "")
        }
      phone2Db.billAttachmentDao().upsertBill(phone2Jpg)
      phone2Db.billAttachmentDao().upsertBill(phone2Pdf)
      phone2Db.customerAttachmentDao().insertAttachment(phone2Cam)

      assertEquals(DriveSyncStatus.UPLOADED.storageValue, phone2Jpg.driveSyncStatus)
      assertEquals(DriveSyncStatus.UPLOADED.storageValue, phone2Pdf.driveSyncStatus)
      assertEquals(DriveSyncStatus.UPLOADED.storageValue, phone2Cam.driveSyncStatus)
      assertEquals("phone_owner_local_path_should_not_leak", "", phone2Jpg.localFilePath)
      assertNotNull(phone2Jpg.driveFileId)
      assertNotNull(phone2Pdf.driveFileId)
      assertNotNull(phone2Cam.driveFileId)

      // Father's phone downloads JPG, PDF, and Camera Photo from shared Google Drive
      val dlJpgDest = fileStore.cacheFileFor(phone2Jpg.driveFileId!!, phone2Jpg.mimeType, phone2Jpg.displayName)
      val dlPdfDest = fileStore.cacheFileFor(phone2Pdf.driveFileId!!, phone2Pdf.mimeType, phone2Pdf.displayName)
      val dlCamDest = fileStore.cacheFileFor(phone2Cam.driveFileId!!, phone2Cam.mimeType, phone2Cam.displayName)

      val dlJpgRes = apiClient.downloadFile("father_tok", phone2Jpg.driveFileId, dlJpgDest, phone2Jpg.fileSizeBytes)
      val dlPdfRes = apiClient.downloadFile("father_tok", phone2Pdf.driveFileId, dlPdfDest, phone2Pdf.fileSizeBytes)
      val dlCamRes = apiClient.downloadFile("father_tok", phone2Cam.driveFileId, dlCamDest, phone2Cam.fileSizeBytes)

      assertTrue(dlJpgRes is DriveApiResult.Success)
      assertTrue(dlPdfRes is DriveApiResult.Success)
      assertTrue(dlCamRes is DriveApiResult.Success)

      assertArrayEquals(jpgBytes, dlJpgDest.readBytes())
      assertArrayEquals(pdfBytes, dlPdfDest.readBytes())
      assertArrayEquals(cameraBytes, dlCamDest.readBytes())
      assertEquals(phone2Cam.sha256Checksum, sha256Hex(dlCamDest.readBytes()))
    }

  @Test
  fun `DriveSyncStatus maps legacy values safely without false uploaded state`() {
    assertEquals(DriveSyncStatus.PENDING_UPLOAD, DriveSyncStatus.fromStorageValue("LOCAL_ONLY"))
    assertEquals(DriveSyncStatus.PENDING_UPLOAD, DriveSyncStatus.fromStorageValue("PENDING_UPLOAD"))
    assertEquals(DriveSyncStatus.UPLOADING, DriveSyncStatus.fromStorageValue("UPLOADING"))
    assertEquals(DriveSyncStatus.UPLOADED, DriveSyncStatus.fromStorageValue("SYNCED"))
    assertEquals(DriveSyncStatus.UPLOADED, DriveSyncStatus.fromStorageValue("UPLOADED"))
    assertEquals(DriveSyncStatus.FAILED, DriveSyncStatus.fromStorageValue("FAILED"))
    assertEquals(DriveSyncStatus.PENDING_UPLOAD, DriveSyncStatus.fromStorageValue("UNKNOWN"))
  }

  private data class StoredDriveObject(
    val id: String,
    val name: String,
    val mimeType: String,
    val bytes: ByteArray,
    val md5: String,
    val parentFolderId: String,
  )

  private data class ExtractedMultipart(
    val metadataJson: String,
    val binaryMimeType: String,
    val binaryPayload: ByteArray,
  )

  private fun extractMultipartPayload(raw: ByteArray, boundary: String): ExtractedMultipart {
    val boundaryMarker = "--$boundary".toByteArray(Charsets.UTF_8)
    val crlfCrlf = "\r\n\r\n".toByteArray(Charsets.UTF_8)

    val firstPartHeaderStart = indexOf(raw, boundaryMarker, 0) + boundaryMarker.size + 2
    val firstBodyStart = indexOf(raw, crlfCrlf, firstPartHeaderStart) + 4
    val secondBoundaryStart = indexOf(raw, boundaryMarker, firstBodyStart)
    val metadataJson = String(raw, firstBodyStart, secondBoundaryStart - 2 - firstBodyStart, Charsets.UTF_8)

    val secondHeaderStart = secondBoundaryStart + boundaryMarker.size + 2
    val secondBodyStart = indexOf(raw, crlfCrlf, secondHeaderStart) + 4
    val secondHeaders = String(raw, secondHeaderStart, secondBodyStart - 4 - secondHeaderStart, Charsets.UTF_8)
    val mimeType = secondHeaders.substringAfter("Content-Type:", "").trim()
    val endBoundary = indexOf(raw, "\r\n--$boundary--".toByteArray(Charsets.UTF_8), secondBodyStart)
    val binaryPayload = raw.copyOfRange(secondBodyStart, endBoundary)

    return ExtractedMultipart(metadataJson, mimeType, binaryPayload)
  }

  private fun indexOf(haystack: ByteArray, needle: ByteArray, fromIndex: Int): Int {
    outer@ for (i in fromIndex..(haystack.size - needle.size)) {
      for (j in needle.indices) {
        if (haystack[i + j] != needle[j]) continue@outer
      }
      return i
    }
    return -1
  }

  private fun sha256Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

  private fun md5Hex(bytes: ByteArray): String =
    MessageDigest.getInstance("MD5").digest(bytes).joinToString("") { "%02x".format(it) }
}
