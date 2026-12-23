package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.data.sync.AdminRole
import com.example.data.sync.SyncStatusSnapshot
import com.example.data.sync.attemptAutoSignIn
import com.example.data.sync.onGoogleSignInClicked
import com.example.data.sync.resolveAdminRole
import com.example.data.sync.signOutAdmin
import com.example.ui.navigation.RKAppShell
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.UnauthorizedAdminScreen
import com.example.ui.theme.RKElectronicsTheme
import com.example.ui.viewmodel.MainViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()
    val container = (application as RKElectronicsApp).appContainer

    setContent {
      val mainViewModel: MainViewModel =
        viewModel(factory = MainViewModel.Factory(container.shopRepository))
      val themeMode by mainViewModel.themeMode.collectAsStateWithLifecycle()

      val credentialManager = remember { CredentialManager.create(this@MainActivity) }
      val scope = rememberCoroutineScope()

      var currentUser by remember { mutableStateOf<FirebaseUser?>(Firebase.auth.currentUser) }
      var isCheckingSession by remember { mutableStateOf(Firebase.auth.currentUser == null) }
      var isSigningIn by remember { mutableStateOf(false) }
      var authError by remember { mutableStateOf<String?>(null) }

      DisposableEffect(Unit) {
        val listener =
          FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
          }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
      }

      // Check silent Credential Manager session only if Firebase doesn't already hold a persisted user.
      LaunchedEffect(Unit) {
        if (currentUser != null) {
          isCheckingSession = false
        } else {
          attemptAutoSignIn(
            context = this@MainActivity,
            credentialManager = credentialManager,
            scope = scope,
            onAuthSuccess = { isCheckingSession = false },
            onUnauthenticated = { isCheckingSession = false },
          )
        }
      }

      val syncEngine = container.syncEngine
      val syncSnapshot by syncEngine.syncStatus.collectAsStateWithLifecycle(SyncStatusSnapshot())

      // Refresh co-admin allowlist once signed in (gracefully falls back to cached Room allowlist offline)
      var allowlistResolved by remember(currentUser?.uid) { mutableStateOf(false) }
      LaunchedEffect(currentUser?.uid) {
        val user = currentUser
        if (user != null) {
          syncEngine.fetchAdminAllowlistOnce()
          allowlistResolved = true
        } else {
          allowlistResolved = false
          syncEngine.stopListeners()
        }
      }

      val adminEmail = currentUser?.email?.trim()?.lowercase().orEmpty()
      val adminRole = resolveAdminRole(adminEmail, syncSnapshot.coAdminEmail)

      LaunchedEffect(currentUser?.uid, adminRole) {
        if (currentUser != null && adminRole != AdminRole.UNAUTHORIZED) {
          syncEngine.attachAdminConfigListener()
          syncEngine.startAutoSync()
          container.driveUploadQueueManager.startAutoMonitoring()
        }
      }

      fun performSignOut() {
        signOutAdmin(
          credentialManager = credentialManager,
          scope = scope,
          beforeSignOut = { syncEngine.stopListeners() },
          onComplete = {
            currentUser = null
            authError = null
          },
        )
      }

      RKElectronicsTheme(themeMode = themeMode) {
        val user = currentUser
        when {
          user == null -> {
            AuthScreen(
              isCheckingSession = isCheckingSession,
              isSigningIn = isSigningIn,
              errorMessage = authError,
              onSignInClick = {
                authError = null
                isSigningIn = true
                onGoogleSignInClicked(
                  context = this@MainActivity,
                  credentialManager = credentialManager,
                  scope = scope,
                  onAuthSuccess = {
                    isSigningIn = false
                    authError = null
                    currentUser = Firebase.auth.currentUser
                  },
                  onAuthError = { msg ->
                    isSigningIn = false
                    authError = msg
                  },
                  onAuthCancelled = {
                    isSigningIn = false
                  },
                )
              },
            )
          }
          !allowlistResolved && adminRole == AdminRole.UNAUTHORIZED -> {
            AuthScreen(
              isCheckingSession = true,
              isSigningIn = false,
              errorMessage = null,
              onSignInClick = {},
            )
          }
          adminRole == AdminRole.UNAUTHORIZED -> {
            UnauthorizedAdminScreen(
              signedInEmail = adminEmail,
              onSignOutClick = ::performSignOut,
            )
          }
          else -> {
            key(user.uid) {
              RKAppShell(
                shopRepository = container.shopRepository,
                catalogRepository = container.catalogRepository,
                inventoryRepository = container.inventoryRepository,
                customerUdhaarRepository = container.customerUdhaarRepository,
                purchaseSupplierRepository = container.purchaseSupplierRepository,
                reportsRepository = container.reportsRepository,
                backupManager = container.backupManager,
                imageStore = container.productImageStore,
                attachmentStore = container.customerAttachmentStore,
                billStore = container.purchaseBillStore,
                driveAuthManager = container.driveAuthManager,
                driveQueueManager = container.driveUploadQueueManager,
                syncEngine = syncEngine,
                adminEmail = adminEmail,
                adminRole = adminRole,
                onSignOut = ::performSignOut,
              )
            }
          }
        }
      }
    }
  }
}
