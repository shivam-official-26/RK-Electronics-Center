package com.example.data.drive

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.RKElectronicsApp

/**
 * WorkManager background worker that automatically drains pending & failed Google Drive
 * attachment uploads when network connectivity returns, even after app restart.
 */
class DriveUploadWorker(
  appContext: Context,
  params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

  override suspend fun doWork(): Result {
    val app = applicationContext as? RKElectronicsApp ?: return Result.failure()
    val outcome = app.appContainer.driveUploadQueueManager.processQueueNow()
    return if (outcome.shouldRetry && runAttemptCount < MAX_ATTEMPTS) {
      Result.retry()
    } else {
      Result.success()
    }
  }

  companion object {
    const val UNIQUE_WORK_NAME = "rk_drive_upload_queue"
    private const val MAX_ATTEMPTS = 5
  }
}
