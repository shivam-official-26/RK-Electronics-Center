package com.example.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.data.drive.DriveConnectionSnapshot
import com.example.data.drive.DriveUploadQueueManager
import com.example.data.drive.GoogleDriveAuthManager
import com.example.data.local.CustomerAttachmentStore
import com.example.data.local.ProductImageStore
import com.example.data.local.PurchaseBillStore
import com.example.data.model.DashboardSummary
import com.example.data.model.ModuleType
import com.example.data.repository.CatalogRepository
import com.example.data.repository.CustomerUdhaarRepository
import com.example.data.repository.InventoryRepository
import com.example.data.export.LocalBackupManager
import com.example.data.repository.PurchaseSupplierRepository
import com.example.data.repository.ReportsRepository
import com.example.data.repository.ShopRepository
import com.example.data.sync.AdminRole
import com.example.data.sync.FirestoreSyncEngine
import com.example.data.sync.SyncStatusSnapshot
import com.example.ui.screens.CategoriesScreen
import com.example.ui.screens.CustomerFormScreen
import com.example.ui.screens.CustomerLedgerScreen
import com.example.ui.screens.CustomersScreen
import com.example.ui.screens.DashboardScreen
import com.example.ui.screens.ModulePlaceholderScreen
import com.example.ui.screens.MoreScreen
import com.example.ui.screens.ProductDetailScreen
import com.example.ui.screens.ProductFormScreen
import com.example.ui.screens.ProductsListScreen
import com.example.ui.screens.PurchaseDetailScreen
import com.example.ui.screens.PurchaseFormScreen
import com.example.ui.screens.PurchasesHubScreen
import com.example.ui.screens.QuickStockOutScreen
import com.example.ui.screens.ReportsScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SharedDocumentsScreen
import com.example.ui.screens.StockScreen
import com.example.ui.screens.SupplierDetailScreen
import com.example.ui.screens.SupplierFormScreen
import com.example.ui.screens.SyncCenterScreen
import com.example.ui.screens.UdhaarOverviewScreen
import com.example.ui.viewmodel.CategoriesViewModel
import com.example.ui.viewmodel.CustomerFormViewModel
import com.example.ui.viewmodel.CustomerLedgerViewModel
import com.example.ui.viewmodel.CustomersViewModel
import com.example.ui.viewmodel.DashboardUiState
import com.example.ui.viewmodel.DashboardViewModel
import com.example.ui.viewmodel.ProductDetailViewModel
import com.example.ui.viewmodel.ProductFormViewModel
import com.example.ui.viewmodel.ProductsListViewModel
import com.example.ui.viewmodel.PurchaseDetailViewModel
import com.example.ui.viewmodel.PurchaseFormViewModel
import com.example.ui.viewmodel.PurchasesHubViewModel
import com.example.ui.viewmodel.QuickStockOutViewModel
import com.example.ui.viewmodel.ReportsViewModel
import com.example.ui.viewmodel.SettingsViewModel
import com.example.ui.viewmodel.SharedDocumentsViewModel
import com.example.ui.viewmodel.StockViewModel
import com.example.ui.viewmodel.SupplierDetailViewModel
import com.example.ui.viewmodel.SupplierFormViewModel
import com.example.ui.viewmodel.SyncCenterViewModel
import com.example.ui.viewmodel.UdhaarOverviewViewModel

@Composable
fun RKAppShell(
  shopRepository: ShopRepository,
  catalogRepository: CatalogRepository,
  inventoryRepository: InventoryRepository,
  customerUdhaarRepository: CustomerUdhaarRepository,
  purchaseSupplierRepository: PurchaseSupplierRepository,
  reportsRepository: ReportsRepository,
  backupManager: LocalBackupManager,
  imageStore: ProductImageStore,
  attachmentStore: CustomerAttachmentStore,
  billStore: PurchaseBillStore,
  driveAuthManager: GoogleDriveAuthManager,
  driveQueueManager: DriveUploadQueueManager,
  syncEngine: FirestoreSyncEngine,
  adminEmail: String,
  adminRole: AdminRole,
  onSignOut: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val syncSnapshot by syncEngine.syncStatus.collectAsStateWithLifecycle(SyncStatusSnapshot())
  val driveConnection by
    driveQueueManager.connectionSnapshot.collectAsStateWithLifecycle(DriveConnectionSnapshot())
  val navController = rememberNavController()
  val dashboardViewModel: DashboardViewModel =
    viewModel(factory = DashboardViewModel.Factory(shopRepository, reportsRepository))
  val dashboardUiState by dashboardViewModel.uiState.collectAsStateWithLifecycle()
  val currentSummary =
    (dashboardUiState as? DashboardUiState.Ready)?.summary ?: DashboardSummary()

  val navBackStackEntry by navController.currentBackStackEntryAsState()
  val currentRoute = navBackStackEntry?.destination?.route

  val secondaryRoutes =
    setOf(
      ModuleType.CATEGORIES.route,
      ModuleType.CUSTOMERS.route,
      ModuleType.STOCK.route,
      ModuleType.PURCHASES.route,
      ModuleType.REPORTS.route,
    )

  val hideBottomNav =
    currentRoute == AppRoutes.SETTINGS ||
      currentRoute == AppRoutes.SYNC_CENTER ||
      currentRoute == AppRoutes.SHARED_DOCUMENTS ||
      currentRoute == AppRoutes.PRODUCT_DETAIL ||
      currentRoute == AppRoutes.PRODUCT_FORM_EDIT ||
      currentRoute == AppRoutes.PRODUCT_FORM_CREATE ||
      currentRoute == AppRoutes.CUSTOMER_DETAIL ||
      currentRoute == AppRoutes.CUSTOMER_FORM_EDIT ||
      currentRoute == AppRoutes.CUSTOMER_FORM_CREATE ||
      currentRoute == AppRoutes.SUPPLIER_DETAIL ||
      currentRoute == AppRoutes.SUPPLIER_FORM_EDIT ||
      currentRoute == AppRoutes.SUPPLIER_FORM_CREATE ||
      currentRoute == AppRoutes.PURCHASE_DETAIL ||
      currentRoute == AppRoutes.PURCHASE_FORM ||
      currentRoute == AppRoutes.PURCHASE_FORM_CREATE ||
      currentRoute == AppRoutes.QUICK_STOCK_OUT

  fun navigateTopLevel(route: String) {
    navController.navigate(route) {
      popUpTo(navController.graph.findStartDestination().id) { saveState = true }
      launchSingleTop = true
      restoreState = true
    }
  }

  fun navigateToModule(module: ModuleType) {
    val route = AppRoutes.routeFor(module)
    if (module == ModuleType.PRODUCTS || module == ModuleType.SALES || module == ModuleType.UDHAAR) {
      navigateTopLevel(route)
    } else {
      navController.navigate(route) { launchSingleTop = true }
    }
  }

  fun isDestinationSelected(destRoute: String): Boolean =
    when {
      currentRoute == destRoute -> true
      destRoute == AppRoutes.MORE && currentRoute in secondaryRoutes -> true
      else -> false
    }

  BoxWithConstraints(modifier = modifier.fillMaxSize()) {
    val useNavigationRail = maxWidth >= 840.dp

    if (useNavigationRail) {
      Row(modifier = Modifier.fillMaxSize()) {
        if (!hideBottomNav) {
          NavigationRail(
            containerColor = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxHeight().windowInsetsPadding(WindowInsets.navigationBars),
          ) {
            topLevelDestinations.forEach { destination ->
              val selected = isDestinationSelected(destination.route)
              NavigationRailItem(
                selected = selected,
                onClick = { navigateTopLevel(destination.route) },
                icon = {
                  Icon(
                    imageVector =
                      if (selected) destination.selectedIcon else destination.unselectedIcon,
                    contentDescription = stringResource(destination.labelRes),
                  )
                },
                label = {
                  Text(
                    text = stringResource(destination.labelRes),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                },
                colors =
                  NavigationRailItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.primary,
                    selectedTextColor = MaterialTheme.colorScheme.primary,
                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                  ),
                modifier = Modifier.testTag(destination.testTag),
              )
            }
          }
        }
        RKNavHost(
          navController = navController,
          shopRepository = shopRepository,
          catalogRepository = catalogRepository,
          inventoryRepository = inventoryRepository,
          customerUdhaarRepository = customerUdhaarRepository,
          purchaseSupplierRepository = purchaseSupplierRepository,
          reportsRepository = reportsRepository,
          backupManager = backupManager,
          imageStore = imageStore,
          attachmentStore = attachmentStore,
          billStore = billStore,
          driveAuthManager = driveAuthManager,
          driveQueueManager = driveQueueManager,
          driveConnection = driveConnection,
          syncEngine = syncEngine,
          syncSnapshot = syncSnapshot,
          adminEmail = adminEmail,
          adminRole = adminRole,
          onSignOut = onSignOut,
          dashboardUiState = dashboardUiState,
          currentSummary = currentSummary,
          onOpenModule = ::navigateToModule,
          onNavigateDashboard = { navigateTopLevel(AppRoutes.DASHBOARD) },
          modifier = Modifier.weight(1f),
        )
      }
    } else {
      Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
          if (!hideBottomNav) {
            NavigationBar(
              containerColor = MaterialTheme.colorScheme.surface,
              tonalElevation = 0.dp,
            ) {
              topLevelDestinations.forEach { destination ->
                val selected = isDestinationSelected(destination.route)
                NavigationBarItem(
                  selected = selected,
                  onClick = { navigateTopLevel(destination.route) },
                  icon = {
                    Icon(
                      imageVector =
                        if (selected) destination.selectedIcon else destination.unselectedIcon,
                      contentDescription = stringResource(destination.labelRes),
                    )
                  },
                  label = {
                    Text(
                      text = stringResource(destination.labelRes),
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  },
                  colors =
                    NavigationBarItemDefaults.colors(
                      selectedIconColor = MaterialTheme.colorScheme.primary,
                      selectedTextColor = MaterialTheme.colorScheme.primary,
                      indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                    ),
                  modifier = Modifier.testTag(destination.testTag),
                )
              }
            }
          }
        },
      ) { innerPadding ->
        RKNavHost(
          navController = navController,
          shopRepository = shopRepository,
          catalogRepository = catalogRepository,
          inventoryRepository = inventoryRepository,
          customerUdhaarRepository = customerUdhaarRepository,
          purchaseSupplierRepository = purchaseSupplierRepository,
          reportsRepository = reportsRepository,
          backupManager = backupManager,
          imageStore = imageStore,
          attachmentStore = attachmentStore,
          billStore = billStore,
          driveAuthManager = driveAuthManager,
          driveQueueManager = driveQueueManager,
          driveConnection = driveConnection,
          syncEngine = syncEngine,
          syncSnapshot = syncSnapshot,
          adminEmail = adminEmail,
          adminRole = adminRole,
          onSignOut = onSignOut,
          dashboardUiState = dashboardUiState,
          currentSummary = currentSummary,
          onOpenModule = ::navigateToModule,
          onNavigateDashboard = { navigateTopLevel(AppRoutes.DASHBOARD) },
          modifier = Modifier.fillMaxSize().padding(innerPadding),
        )
      }
    }
  }
}

@Composable
private fun RKNavHost(
  navController: NavHostController,
  shopRepository: ShopRepository,
  catalogRepository: CatalogRepository,
  inventoryRepository: InventoryRepository,
  customerUdhaarRepository: CustomerUdhaarRepository,
  purchaseSupplierRepository: PurchaseSupplierRepository,
  reportsRepository: ReportsRepository,
  backupManager: LocalBackupManager,
  imageStore: ProductImageStore,
  attachmentStore: CustomerAttachmentStore,
  billStore: PurchaseBillStore,
  driveAuthManager: GoogleDriveAuthManager,
  driveQueueManager: DriveUploadQueueManager,
  driveConnection: DriveConnectionSnapshot,
  syncEngine: FirestoreSyncEngine,
  syncSnapshot: SyncStatusSnapshot,
  adminEmail: String,
  adminRole: AdminRole,
  onSignOut: () -> Unit,
  dashboardUiState: DashboardUiState,
  currentSummary: DashboardSummary,
  onOpenModule: (ModuleType) -> Unit,
  onNavigateDashboard: () -> Unit,
  modifier: Modifier = Modifier,
) {
  NavHost(
    navController = navController,
    startDestination = AppRoutes.DASHBOARD,
    enterTransition = { fadeIn(animationSpec = tween(180)) },
    exitTransition = { fadeOut(animationSpec = tween(120)) },
    popEnterTransition = { EnterTransition.None },
    popExitTransition = { ExitTransition.None },
    modifier = modifier,
  ) {
    composable(AppRoutes.DASHBOARD) {
      DashboardScreen(
        uiState = dashboardUiState,
        syncSnapshot = syncSnapshot,
        onOpenModule = onOpenModule,
        onOpenQuickStockOut = {
          navController.navigate(AppRoutes.QUICK_STOCK_OUT) { launchSingleTop = true }
        },
        onOpenSettings = { navController.navigate(AppRoutes.SETTINGS) { launchSingleTop = true } },
        onOpenSyncCenter = {
          navController.navigate(AppRoutes.SYNC_CENTER) { launchSingleTop = true }
        },
        onOpenProductDetail = { id ->
          navController.navigate(AppRoutes.productDetail(id)) { launchSingleTop = true }
        },
        onOpenCustomerDetail = { id ->
          navController.navigate(AppRoutes.customerDetail(id)) { launchSingleTop = true }
        },
        onOpenSupplierDetail = { id ->
          navController.navigate(AppRoutes.supplierDetail(id)) { launchSingleTop = true }
        },
        onOpenPurchaseDetail = { id ->
          navController.navigate(AppRoutes.purchaseDetail(id)) { launchSingleTop = true }
        },
      )
    }

    composable(AppRoutes.MORE) {
      MoreScreen(
        summary = currentSummary,
        sharedDocsAttentionCount = driveConnection.queue.needsAttentionCount,
        onOpenModule = onOpenModule,
        onOpenQuickStockOut = {
          navController.navigate(AppRoutes.QUICK_STOCK_OUT) { launchSingleTop = true }
        },
        onOpenSharedDocuments = {
          navController.navigate(AppRoutes.SHARED_DOCUMENTS) { launchSingleTop = true }
        },
        onOpenSettings = { navController.navigate(AppRoutes.SETTINGS) { launchSingleTop = true } },
      )
    }

    // Complete Products Module
    composable(ModuleType.PRODUCTS.route) {
      val productsViewModel: ProductsListViewModel =
        viewModel(factory = ProductsListViewModel.Factory(catalogRepository))
      val productsState by productsViewModel.uiState.collectAsStateWithLifecycle()

      ProductsListScreen(
        state = productsState,
        onSearchQueryChanged = productsViewModel::onSearchQueryChanged,
        onCategorySelected = productsViewModel::onCategorySelected,
        onShowArchivedChanged = productsViewModel::onShowArchivedChanged,
        onAddProduct = {
          navController.navigate(AppRoutes.PRODUCT_FORM_CREATE) { launchSingleTop = true }
        },
        onOpenProduct = { productId ->
          navController.navigate(AppRoutes.productDetail(productId)) { launchSingleTop = true }
        },
        onOpenCategories = {
          navController.navigate(ModuleType.CATEGORIES.route) { launchSingleTop = true }
        },
      )
    }

    composable(
      route = AppRoutes.PRODUCT_DETAIL,
      arguments = listOf(navArgument("productId") { type = NavType.StringType }),
    ) { backStackEntry ->
      val productId = backStackEntry.arguments?.getString("productId").orEmpty()
      val detailViewModel: ProductDetailViewModel =
        viewModel(
          factory = ProductDetailViewModel.Factory(productId, catalogRepository, inventoryRepository)
        )
      val detailState by detailViewModel.uiState.collectAsStateWithLifecycle()

      ProductDetailScreen(
        uiState = detailState,
        events = detailViewModel.events,
        onEdit = { id ->
          navController.navigate(AppRoutes.productFormEdit(id)) { launchSingleTop = true }
        },
        onOpenStock = {
          navController.navigate(ModuleType.STOCK.route) { launchSingleTop = true }
        },
        onRequestArchiveToggle = detailViewModel::requestArchiveToggle,
        onConfirmArchiveToggle = detailViewModel::confirmArchiveToggle,
        onDismissArchiveDialog = detailViewModel::dismissArchiveDialog,
        onBack = { navController.popBackStack() },
      )
    }

    composable(
      route = AppRoutes.PRODUCT_FORM_EDIT,
      arguments =
        listOf(
          navArgument("productId") {
            type = NavType.StringType
            nullable = true
            defaultValue = null
          }
        ),
    ) { backStackEntry ->
      val productId = backStackEntry.arguments?.getString("productId")
      val formViewModel: ProductFormViewModel =
        viewModel(
          factory = ProductFormViewModel.Factory(productId, catalogRepository, imageStore)
        )
      val formState by formViewModel.uiState.collectAsStateWithLifecycle()

      ProductFormScreen(
        state = formState,
        viewModel = formViewModel,
        onSaved = { savedId, isEdit ->
          if (isEdit) {
            navController.popBackStack()
          } else {
            navController.popBackStack()
            navController.navigate(AppRoutes.productDetail(savedId)) { launchSingleTop = true }
          }
        },
        onBack = { navController.popBackStack() },
      )
    }

    // Complete Categories Module
    composable(ModuleType.CATEGORIES.route) {
      val categoriesViewModel: CategoriesViewModel =
        viewModel(factory = CategoriesViewModel.Factory(catalogRepository))
      val categoriesState by categoriesViewModel.uiState.collectAsStateWithLifecycle()

      CategoriesScreen(
        state = categoriesState,
        events = categoriesViewModel.events,
        onSearchQueryChanged = categoriesViewModel::onSearchQueryChanged,
        onShowArchivedChanged = categoriesViewModel::onShowArchivedChanged,
        onOpenCreate = categoriesViewModel::openCreateDialog,
        onOpenEdit = categoriesViewModel::openEditDialog,
        onDialogNameChanged = categoriesViewModel::onNameInputChanged,
        onDialogDescriptionChanged = categoriesViewModel::onDescriptionInputChanged,
        onDialogSave = categoriesViewModel::saveCategory,
        onDialogDismiss = categoriesViewModel::dismissDialog,
        onRequestArchiveToggle = categoriesViewModel::requestArchive,
        onConfirmArchiveToggle = categoriesViewModel::confirmArchiveToggle,
        onDismissArchiveDialog = categoriesViewModel::dismissArchiveDialog,
        onBack = { navController.popBackStack() },
      )
    }

    // Complete Stock Tracking Module
    composable(ModuleType.STOCK.route) {
      val stockViewModel: StockViewModel =
        viewModel(factory = StockViewModel.Factory(catalogRepository, inventoryRepository))
      val stockState by stockViewModel.uiState.collectAsStateWithLifecycle()

      StockScreen(
        state = stockState,
        viewModel = stockViewModel,
        onOpenQuickStockOut = {
          navController.navigate(AppRoutes.QUICK_STOCK_OUT) { launchSingleTop = true }
        },
        onOpenProductDetail = { id ->
          navController.navigate(AppRoutes.productDetail(id)) { launchSingleTop = true }
        },
        onBack = { navController.popBackStack() },
      )
    }

    // Separate Quick Stock Out / No-Bill Sale Screen
    composable(AppRoutes.QUICK_STOCK_OUT) {
      val quickOutViewModel: QuickStockOutViewModel =
        viewModel(
          factory = QuickStockOutViewModel.Factory(catalogRepository, inventoryRepository)
        )
      val quickOutState by quickOutViewModel.uiState.collectAsStateWithLifecycle()

      QuickStockOutScreen(
        state = quickOutState,
        viewModel = quickOutViewModel,
        onBack = { navController.popBackStack() },
      )
    }

    // Complete Customers Module
    composable(ModuleType.CUSTOMERS.route) {
      val customersViewModel: CustomersViewModel =
        viewModel(factory = CustomersViewModel.Factory(customerUdhaarRepository))
      val customersState by customersViewModel.uiState.collectAsStateWithLifecycle()

      CustomersScreen(
        state = customersState,
        onSearchQueryChanged = customersViewModel::onSearchQueryChanged,
        onFilterSelected = customersViewModel::onFilterSelected,
        onAddCustomer = {
          navController.navigate(AppRoutes.CUSTOMER_FORM_CREATE) { launchSingleTop = true }
        },
        onOpenCustomer = { customerId ->
          navController.navigate(AppRoutes.customerDetail(customerId)) { launchSingleTop = true }
        },
        onBack = { navController.popBackStack() },
      )
    }

    composable(
      route = AppRoutes.CUSTOMER_DETAIL,
      arguments = listOf(navArgument("customerId") { type = NavType.StringType }),
    ) { backStackEntry ->
      val customerId = backStackEntry.arguments?.getString("customerId").orEmpty()
      val ledgerViewModel: CustomerLedgerViewModel =
        viewModel(
          factory =
            CustomerLedgerViewModel.Factory(
              customerId = customerId,
              repository = customerUdhaarRepository,
              catalogRepository = catalogRepository,
              attachmentStore = attachmentStore,
            )
        )
      val ledgerState by ledgerViewModel.uiState.collectAsStateWithLifecycle()

      CustomerLedgerScreen(
        state = ledgerState,
        viewModel = ledgerViewModel,
        attachmentStore = attachmentStore,
        driveQueueManager = driveQueueManager,
        onEditCustomer = { id ->
          navController.navigate(AppRoutes.customerFormEdit(id)) { launchSingleTop = true }
        },
        onBack = { navController.popBackStack() },
      )
    }

    composable(
      route = AppRoutes.CUSTOMER_FORM_EDIT,
      arguments =
        listOf(
          navArgument("customerId") {
            type = NavType.StringType
            nullable = true
            defaultValue = null
          }
        ),
    ) { backStackEntry ->
      val customerId = backStackEntry.arguments?.getString("customerId")
      val formViewModel: CustomerFormViewModel =
        viewModel(
          factory = CustomerFormViewModel.Factory(customerId, customerUdhaarRepository)
        )
      val formState by formViewModel.uiState.collectAsStateWithLifecycle()

      CustomerFormScreen(
        state = formState,
        viewModel = formViewModel,
        onSaved = { savedId, isEdit ->
          if (isEdit) {
            navController.popBackStack()
          } else {
            navController.popBackStack()
            navController.navigate(AppRoutes.customerDetail(savedId)) { launchSingleTop = true }
          }
        },
        onBack = { navController.popBackStack() },
      )
    }

    // Complete Udhaar Ledger Overview Module
    composable(ModuleType.UDHAAR.route) {
      val udhaarViewModel: UdhaarOverviewViewModel =
        viewModel(factory = UdhaarOverviewViewModel.Factory(customerUdhaarRepository))
      val udhaarState by udhaarViewModel.uiState.collectAsStateWithLifecycle()

      UdhaarOverviewScreen(
        state = udhaarState,
        onSearchQueryChanged = udhaarViewModel::onSearchQueryChanged,
        onFilterSelected = udhaarViewModel::onFilterSelected,
        onOpenCustomerLedger = { customerId ->
          navController.navigate(AppRoutes.customerDetail(customerId)) { launchSingleTop = true }
        },
        onAddCustomer = {
          navController.navigate(AppRoutes.CUSTOMER_FORM_CREATE) { launchSingleTop = true }
        },
        onOpenCustomersList = {
          navController.navigate(ModuleType.CUSTOMERS.route) { launchSingleTop = true }
        },
      )
    }

    // Complete Suppliers, Purchases, Payments & Bill Attachments Module
    composable(ModuleType.PURCHASES.route) {
      val hubViewModel: PurchasesHubViewModel =
        viewModel(factory = PurchasesHubViewModel.Factory(purchaseSupplierRepository))
      val hubState by hubViewModel.uiState.collectAsStateWithLifecycle()

      PurchasesHubScreen(
        state = hubState,
        viewModel = hubViewModel,
        billStore = billStore,
        driveQueueManager = driveQueueManager,
        onOpenSharedDocuments = {
          navController.navigate(AppRoutes.SHARED_DOCUMENTS) { launchSingleTop = true }
        },
        onCreatePurchase = { supplierId, billId ->
          navController.navigate(
            AppRoutes.purchaseForm(supplierId = supplierId, billId = billId)
          ) {
            launchSingleTop = true
          }
        },
        onOpenPurchase = { purchaseId ->
          navController.navigate(AppRoutes.purchaseDetail(purchaseId)) { launchSingleTop = true }
        },
        onCreateSupplier = {
          navController.navigate(AppRoutes.SUPPLIER_FORM_CREATE) { launchSingleTop = true }
        },
        onOpenSupplier = { supplierId ->
          navController.navigate(AppRoutes.supplierDetail(supplierId)) { launchSingleTop = true }
        },
        onBack = { navController.popBackStack() },
      )
    }

    composable(
      route = AppRoutes.SUPPLIER_DETAIL,
      arguments = listOf(navArgument("supplierId") { type = NavType.StringType }),
    ) { backStackEntry ->
      val supplierId = backStackEntry.arguments?.getString("supplierId").orEmpty()
      val supplierDetailVm: SupplierDetailViewModel =
        viewModel(
          factory = SupplierDetailViewModel.Factory(supplierId, purchaseSupplierRepository)
        )
      val detailState by supplierDetailVm.uiState.collectAsStateWithLifecycle()

      SupplierDetailScreen(
        state = detailState,
        viewModel = supplierDetailVm,
        billStore = billStore,
        driveQueueManager = driveQueueManager,
        onEditSupplier = { id ->
          navController.navigate(AppRoutes.supplierFormEdit(id)) { launchSingleTop = true }
        },
        onCreatePurchase = { id ->
          navController.navigate(AppRoutes.purchaseForm(supplierId = id)) { launchSingleTop = true }
        },
        onOpenPurchase = { purchaseId ->
          navController.navigate(AppRoutes.purchaseDetail(purchaseId)) { launchSingleTop = true }
        },
        onBack = { navController.popBackStack() },
      )
    }

    composable(
      route = AppRoutes.SUPPLIER_FORM_EDIT,
      arguments =
        listOf(
          navArgument("supplierId") {
            type = NavType.StringType
            nullable = true
            defaultValue = null
          }
        ),
    ) { backStackEntry ->
      val supplierId = backStackEntry.arguments?.getString("supplierId")
      val formViewModel: SupplierFormViewModel =
        viewModel(
          factory = SupplierFormViewModel.Factory(supplierId, purchaseSupplierRepository)
        )
      val formState by formViewModel.uiState.collectAsStateWithLifecycle()

      SupplierFormScreen(
        state = formState,
        viewModel = formViewModel,
        onSaved = { savedId, isEdit ->
          if (isEdit) {
            navController.popBackStack()
          } else {
            navController.popBackStack()
            navController.navigate(AppRoutes.supplierDetail(savedId)) { launchSingleTop = true }
          }
        },
        onBack = { navController.popBackStack() },
      )
    }

    composable(
      route = AppRoutes.PURCHASE_DETAIL,
      arguments = listOf(navArgument("purchaseId") { type = NavType.StringType }),
    ) { backStackEntry ->
      val purchaseId = backStackEntry.arguments?.getString("purchaseId").orEmpty()
      val detailVm: PurchaseDetailViewModel =
        viewModel(
          factory = PurchaseDetailViewModel.Factory(purchaseId, purchaseSupplierRepository)
        )
      val detailState by detailVm.uiState.collectAsStateWithLifecycle()

      PurchaseDetailScreen(
        state = detailState,
        viewModel = detailVm,
        billStore = billStore,
        driveQueueManager = driveQueueManager,
        onEditDraft = { id ->
          navController.navigate(AppRoutes.purchaseForm(purchaseId = id)) { launchSingleTop = true }
        },
        onBack = { navController.popBackStack() },
      )
    }

    composable(
      route = AppRoutes.PURCHASE_FORM,
      arguments =
        listOf(
          navArgument("purchaseId") {
            type = NavType.StringType
            nullable = true
            defaultValue = null
          },
          navArgument("supplierId") {
            type = NavType.StringType
            nullable = true
            defaultValue = null
          },
          navArgument("billId") {
            type = NavType.StringType
            nullable = true
            defaultValue = null
          },
        ),
    ) { backStackEntry ->
      val purchaseId = backStackEntry.arguments?.getString("purchaseId")
      val supplierId = backStackEntry.arguments?.getString("supplierId")
      val billId = backStackEntry.arguments?.getString("billId")
      val formVm: PurchaseFormViewModel =
        viewModel(
          factory =
            PurchaseFormViewModel.Factory(
              existingPurchaseId = purchaseId,
              initialSupplierId = supplierId,
              initialBillId = billId,
              repository = purchaseSupplierRepository,
              catalogRepository = catalogRepository,
            )
        )
      val formState by formVm.uiState.collectAsStateWithLifecycle()

      PurchaseFormScreen(
        state = formState,
        viewModel = formVm,
        billStore = billStore,
        onCreateSupplier = {
          navController.navigate(AppRoutes.SUPPLIER_FORM_CREATE) { launchSingleTop = true }
        },
        onSaved = { savedId ->
          navController.popBackStack()
          navController.navigate(AppRoutes.purchaseDetail(savedId)) { launchSingleTop = true }
        },
        onBack = { navController.popBackStack() },
      )
    }

    // Complete Reports & Backup/Restore Module
    composable(ModuleType.REPORTS.route) {
      val reportsVm: ReportsViewModel =
        viewModel(
          factory =
            ReportsViewModel.Factory(
              reportsRepository = reportsRepository,
              shopRepository = shopRepository,
              backupManager = backupManager,
            )
        )
      val period by reportsVm.selectedPeriod.collectAsStateWithLifecycle()
      val snapshot by reportsVm.reportSnapshot.collectAsStateWithLifecycle()
      val isWorking by reportsVm.isWorking.collectAsStateWithLifecycle()
      val backupPreview by reportsVm.backupPreview.collectAsStateWithLifecycle()

      ReportsScreen(
        selectedPeriod = period,
        snapshot = snapshot,
        isWorking = isWorking,
        backupPreview = backupPreview,
        messages = reportsVm.messages,
        onSelectPeriod = reportsVm::selectPeriod,
        onExportPdf = reportsVm::exportPdfToUri,
        onExportCsv = reportsVm::exportCsvToUri,
        onExportBackup = reportsVm::exportBackupToUri,
        onPickRestoreFile = reportsVm::loadBackupPreviewFromUri,
        onConfirmRestore = reportsVm::confirmRestoreBackup,
        onDismissRestore = reportsVm::dismissBackupPreview,
        onOpenCustomerDetail = { id ->
          navController.navigate(AppRoutes.customerDetail(id)) { launchSingleTop = true }
        },
        onOpenSupplierDetail = { id ->
          navController.navigate(AppRoutes.supplierDetail(id)) { launchSingleTop = true }
        },
        onBack = { navController.popBackStack() },
      )
    }

    // Remaining Stage 1 Placeholder Modules (Sales Invoice module)
    ModuleType.entries
      .filter {
        it != ModuleType.PRODUCTS &&
          it != ModuleType.CATEGORIES &&
          it != ModuleType.STOCK &&
          it != ModuleType.CUSTOMERS &&
          it != ModuleType.UDHAAR &&
          it != ModuleType.PURCHASES &&
          it != ModuleType.REPORTS
      }
      .forEach { module ->
        val isTopLevelModule = module == ModuleType.SALES
        composable(module.route) {
          ModulePlaceholderScreen(
            module = module,
            recordCount = currentSummary.recordCountFor(module),
            showBackButton = !isTopLevelModule,
            onBack = { navController.popBackStack() },
            onReturnDashboard = onNavigateDashboard,
          )
        }
      }

    composable(AppRoutes.SETTINGS) {
      val settingsViewModel: SettingsViewModel =
        viewModel(factory = SettingsViewModel.Factory(shopRepository))
      val formState by settingsViewModel.uiState.collectAsStateWithLifecycle()

      SettingsScreen(
        state = formState,
        events = settingsViewModel.events,
        adminEmail = adminEmail,
        adminRole = adminRole,
        syncSnapshot = syncSnapshot,
        onOpenSyncCenter = {
          navController.navigate(AppRoutes.SYNC_CENTER) { launchSingleTop = true }
        },
        onSignOut = onSignOut,
        onShopNameChanged = settingsViewModel::onShopNameChanged,
        onOwnerNameChanged = settingsViewModel::onOwnerNameChanged,
        onPhoneChanged = settingsViewModel::onPhoneChanged,
        onGstinChanged = settingsViewModel::onGstinChanged,
        onStreetAddressChanged = settingsViewModel::onStreetAddressChanged,
        onCityStateChanged = settingsViewModel::onCityStateChanged,
        onLowStockThresholdChanged = settingsViewModel::onLowStockThresholdChanged,
        onDeviceLabelChanged = settingsViewModel::onDeviceLabelChanged,
        onThemeModeSelected = settingsViewModel::onThemeModeSelected,
        onSave = settingsViewModel::saveSettings,
        onDiscard = settingsViewModel::discardChanges,
        onBack = { navController.popBackStack() },
      )
    }

    composable(AppRoutes.SYNC_CENTER) {
      val syncVm: SyncCenterViewModel =
        viewModel(factory = SyncCenterViewModel.Factory(syncEngine))
      val snapshot by syncVm.snapshot.collectAsStateWithLifecycle()
      val isBusy by syncVm.isBusy.collectAsStateWithLifecycle()

      SyncCenterScreen(
        snapshot = snapshot,
        driveConnection = driveConnection,
        adminEmail = adminEmail,
        adminRole = adminRole,
        isBusy = isBusy,
        messages = syncVm.messages,
        onSyncNow = syncVm::syncNow,
        onOpenSharedDocuments = {
          navController.navigate(AppRoutes.SHARED_DOCUMENTS) { launchSingleTop = true }
        },
        onResolveConflict = syncVm::resolveConflict,
        onUpdateCoAdmin = syncVm::updateCoAdmin,
        onBack = { navController.popBackStack() },
      )
    }

    composable(AppRoutes.SHARED_DOCUMENTS) {
      val sharedDocsVm: SharedDocumentsViewModel =
        viewModel(
          factory =
            SharedDocumentsViewModel.Factory(
              driveQueueManager = driveQueueManager,
              purchaseSupplierRepository = purchaseSupplierRepository,
            )
        )
      val sharedDocsState by sharedDocsVm.uiState.collectAsStateWithLifecycle()

      SharedDocumentsScreen(
        state = sharedDocsState,
        viewModel = sharedDocsVm,
        driveAuthManager = driveAuthManager,
        billStore = billStore,
        onBack = { navController.popBackStack() },
      )
    }
  }
}
