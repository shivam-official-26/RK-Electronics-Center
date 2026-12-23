package com.example.data.drive

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.util.Log
import androidx.activity.result.IntentSenderRequest
import com.example.data.model.GoogleDriveBillStoragePlan
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

private tailrec fun Context?.findActivity(): Activity? =
  when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
  }

/**
 * Handles zero-secret OAuth2 authorization for Google Drive using Google Identity Services
 * AuthorizationClient. Uses the https://www.googleapis.com/auth/drive scope so both approved
 * administrator Google accounts can read, open, download, and upload inside the same shared
 * folder without per-user drive.file 404 visibility errors.
 */
class GoogleDriveAuthManager(private val appContext: Context) {

  private fun buildRequest(): AuthorizationRequest =
    AuthorizationRequest.Builder()
      .setRequestedScopes(listOf(Scope(GoogleDriveBillStoragePlan.OAUTH_SCOPE)))
      .build()

  /**
   * Attempts silent token retrieval without displaying any UI.
   * Safe to invoke from WorkManager background retries or ConnectivityMonitor listeners.
   */
  suspend fun fetchAccessTokenSilently(): DriveTokenResult {
    return try {
      val result = Identity.getAuthorizationClient(appContext).authorize(buildRequest()).await()
      when {
        result.hasResolution() -> DriveTokenResult.NeedsConsent
        !result.accessToken.isNullOrBlank() -> DriveTokenResult.Success(result.accessToken!!)
        else -> DriveTokenResult.NeedsConsent
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.w("DriveAuth", "Silent Drive authorization failed: ${e.message}")
      DriveTokenResult.Error(friendlyDriveAuthError(e.localizedMessage))
    }
  }

  /**
   * Interactive Drive authorization from Compose UI.
   * Returns either an immediate token or an IntentSenderRequest to launch the Google consent sheet.
   */
  suspend fun startInteractiveAuthorization(context: Context): InteractiveAuthOutcome {
    val activity =
      context.findActivity()
        ?: return InteractiveAuthOutcome.Error("Unable to open Google Drive consent without an Activity")
    return try {
      val result = Identity.getAuthorizationClient(activity).authorize(buildRequest()).await()
      val pending = result.pendingIntent
      when {
        result.hasResolution() && pending != null ->
          InteractiveAuthOutcome.LaunchConsent(IntentSenderRequest.Builder(pending).build())
        !result.accessToken.isNullOrBlank() ->
          InteractiveAuthOutcome.Authorized(result.accessToken!!)
        else -> InteractiveAuthOutcome.Error("Google did not return a Drive access token")
      }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.e("DriveAuth", "Interactive Drive authorization failed", e)
      InteractiveAuthOutcome.Error(friendlyDriveAuthError(e.localizedMessage))
    }
  }

  /**
   * Parses the ActivityResult returned by the Google Drive consent sheet.
   */
  fun parseAuthorizationIntent(context: Context, data: Intent?): DriveTokenResult {
    val activity = context.findActivity() ?: return DriveTokenResult.Error("Missing Activity context")
    return try {
      val result = Identity.getAuthorizationClient(activity).getAuthorizationResultFromIntent(data)
      val token = result.accessToken
      if (!token.isNullOrBlank()) {
        DriveTokenResult.Success(token)
      } else {
        DriveTokenResult.Error("Google Drive permission was not granted")
      }
    } catch (e: Exception) {
      Log.w("DriveAuth", "Failed to parse Drive authorization intent: ${e.message}")
      DriveTokenResult.Error(friendlyDriveAuthError(e.localizedMessage))
    }
  }

  private fun friendlyDriveAuthError(raw: String?): String {
    val msg = raw.orEmpty()
    return when {
      msg.contains("10:", ignoreCase = false) || msg.contains("DEVELOPER_ERROR", ignoreCase = true) ->
        "Google Cloud OAuth client needs this app's package name & SHA-1 registered (and Drive API enabled)"
      msg.contains("12501") || msg.contains("cancel", ignoreCase = true) ->
        "Google Drive authorization was cancelled"
      msg.contains("access_denied", ignoreCase = true) ->
        "Add both admin Gmail accounts as Test Users on the Google Cloud OAuth consent screen"
      msg.isBlank() -> "Google Drive authorization unavailable"
      else -> msg
    }
  }
}

sealed interface InteractiveAuthOutcome {
  data class Authorized(val accessToken: String) : InteractiveAuthOutcome

  data class LaunchConsent(val request: IntentSenderRequest) : InteractiveAuthOutcome

  data class Error(val message: String) : InteractiveAuthOutcome
}
