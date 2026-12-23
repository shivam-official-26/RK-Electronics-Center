package com.example.data.sync

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import com.example.R
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.Companion.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
import com.google.firebase.Firebase
import com.google.firebase.auth.GoogleAuthProvider
import com.google.firebase.auth.auth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

const val PRIMARY_OWNER_EMAIL = "rkelectronicscenter.work@gmail.com"

enum class AdminRole(val label: String) {
  OWNER("Shop Owner"),
  CO_ADMIN("Co-Admin (Father)"),
  UNAUTHORIZED("Unauthorized"),
}

private tailrec fun Context?.findActivity(): Activity? =
  when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
  }

fun resolveAdminRole(email: String?, coAdminEmail: String?): AdminRole {
  val normalized = email?.trim()?.lowercase().orEmpty()
  if (normalized.isEmpty()) return AdminRole.UNAUTHORIZED
  if (normalized == PRIMARY_OWNER_EMAIL) return AdminRole.OWNER
  val coNormalized = coAdminEmail?.trim()?.lowercase().orEmpty()
  if (coNormalized.isNotEmpty() && normalized == coNormalized) return AdminRole.CO_ADMIN
  return AdminRole.UNAUTHORIZED
}

/**
 * Silent Credential Manager auto sign-in for startup. Uses a single GetGoogleIdOption per request
 * so Android API 36 bottom sheets remain responsive.
 */
fun attemptAutoSignIn(
  context: Context,
  credentialManager: CredentialManager,
  scope: CoroutineScope,
  onAuthSuccess: () -> Unit,
  onUnauthenticated: () -> Unit,
) {
  if (Firebase.auth.currentUser != null) {
    onAuthSuccess()
    return
  }
  val activity = context.findActivity() ?: run {
    onUnauthenticated()
    return
  }
  val clientId =
    try {
      context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
      onUnauthenticated()
      return
    }
  val googleIdOption =
    GetGoogleIdOption.Builder()
      .setFilterByAuthorizedAccounts(true)
      .setServerClientId(clientId)
      .setAutoSelectEnabled(true)
      .build()
  val request = GetCredentialRequest.Builder().addCredentialOption(googleIdOption).build()
  scope.launch {
    try {
      val cred = credentialManager.getCredential(activity, request).credential
      if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
        Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
        onAuthSuccess()
      } else {
        onUnauthenticated()
      }
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      onUnauthenticated()
    }
  }
}

/**
 * Interactive Google Sign-In using a single GetSignInWithGoogleOption per request.
 */
fun onGoogleSignInClicked(
  context: Context,
  credentialManager: CredentialManager,
  scope: CoroutineScope,
  onAuthSuccess: () -> Unit,
  onAuthError: (String) -> Unit,
  onAuthCancelled: () -> Unit = {},
) {
  val activity =
    context.findActivity()
      ?: run {
        onAuthError("Unable to open Google Sign-In without an Activity context")
        return
      }
  val clientId =
    try {
      context.getString(R.string.default_web_client_id)
    } catch (_: Exception) {
      onAuthError("Google Sign-In configuration missing (default_web_client_id)")
      return
    }
  val signInOption = GetSignInWithGoogleOption.Builder(serverClientId = clientId).build()
  val request = GetCredentialRequest.Builder().addCredentialOption(signInOption).build()
  scope.launch {
    try {
      val cred = credentialManager.getCredential(activity, request).credential
      if (cred is CustomCredential && cred.type == TYPE_GOOGLE_ID_TOKEN_CREDENTIAL) {
        val token = GoogleIdTokenCredential.createFrom(cred.data).idToken
        Firebase.auth.signInWithCredential(GoogleAuthProvider.getCredential(token, null)).await()
        onAuthSuccess()
      } else {
        onAuthError("Unexpected credential type returned by Google")
      }
    } catch (e: GetCredentialCancellationException) {
      Log.w("Auth", "Google Sign-In flow cancelled or dismissed: ${e.message}", e)
      onAuthCancelled()
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      Log.e("Auth", "Google Sign-In failed", e)
      onAuthError(e.localizedMessage ?: "Google Sign-In failed")
    }
  }
}

/**
 * Manual logout that safely detaches sync listeners and clears Credential Manager state
 * inside NonCancellable without discarding any pending local Room transactions.
 */
fun signOutAdmin(
  credentialManager: CredentialManager,
  scope: CoroutineScope,
  beforeSignOut: () -> Unit,
  onComplete: () -> Unit = {},
) {
  scope.launch {
    withContext(NonCancellable) {
      try {
        beforeSignOut()
        credentialManager.clearCredentialState(ClearCredentialStateRequest())
      } catch (e: Exception) {
        Log.w("Auth", "Failed to clear credential state: ${e.message}")
      } finally {
        Firebase.auth.signOut()
        onComplete()
      }
    }
  }
}
