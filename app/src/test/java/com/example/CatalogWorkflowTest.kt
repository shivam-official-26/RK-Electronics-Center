package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.local.ProductImageStore
import com.example.data.local.SyncState
import com.example.data.local.entity.ShopSettingsEntity
import com.example.data.model.CatalogField
import com.example.data.model.CatalogResult
import com.example.data.model.ProductDraft
import com.example.data.model.ProductUnit
import com.example.data.repository.OfflineFirstCatalogRepository
import com.example.ui.util.formatPaiseForInput
import com.example.ui.util.parseRupeesToPaise
import com.example.ui.viewmodel.ProductFormViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CatalogWorkflowTest {
  private val testDispatcher = StandardTestDispatcher()
  private lateinit var context: Context
  private lateinit var db: AppDatabase
  private lateinit var repository: OfflineFirstCatalogRepository

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
    context = ApplicationProvider.getApplicationContext()
    db =
      Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
        .allowMainThreadQueries()
        .setQueryExecutor { it.run() }
        .setTransactionExecutor { it.run() }
        .build()
    repository =
      OfflineFirstCatalogRepository(
        categoryDao = db.categoryDao(),
        productDao = db.productDao(),
        settingsDao = db.shopSettingsDao(),
      )
  }

  @After
  fun tearDown() {
    db.close()
    Dispatchers.resetMain()
  }

  private suspend fun seedDeviceId(deviceId: String = "rk-test-phone1") {
    db.shopSettingsDao().upsertSettings(ShopSettingsEntity(deviceId = deviceId))
  }

  @Test
  fun category_create_rename_archive_restore_and_validation() = runTest {
    seedDeviceId()

    // Blank name rejected
    val blankResult = repository.createCategory("   ")
    assertTrue(blankResult is CatalogResult.ValidationError)
    assertEquals(CatalogField.CATEGORY_NAME, (blankResult as CatalogResult.ValidationError).field)

    // Create succeeds and marks PENDING_UPLOAD
    val created =
      (repository.createCategory("Relays", "Electromagnetic relays") as CatalogResult.Success).data
    assertEquals("Relays", created.name)
    assertEquals(SyncState.PENDING_UPLOAD, created.syncState)
    assertFalse(created.isArchived)

    // Duplicate (case-insensitive) rejected
    val dup = repository.createCategory("  relays ")
    assertTrue(dup is CatalogResult.ValidationError)
    assertEquals(CatalogField.CATEGORY_NAME, (dup as CatalogResult.ValidationError).field)

    // Rename succeeds
    val renamed =
      (repository.updateCategory(created.id, "Power Relays", "Heavy-duty relays")
          as CatalogResult.Success)
        .data
    assertEquals("Power Relays", renamed.name)
    assertEquals("Heavy-duty relays", renamed.description)

    // Archive hides from active list & dashboard count
    assertTrue(repository.setCategoryArchived(created.id, true) is CatalogResult.Success)
    assertEquals(0, repository.activeCategories.first().size)
    assertEquals(0, db.dashboardCountsDao().observeCategoryCount().first())
    assertTrue(repository.allCategories.first().single().isArchived)

    // Restore brings it back
    assertTrue(repository.setCategoryArchived(created.id, false) is CatalogResult.Success)
    assertEquals(1, repository.activeCategories.first().size)
    assertEquals(1, db.dashboardCountsDao().observeCategoryCount().first())
  }

  @Test
  fun product_create_opening_stock_and_custom_units() = runTest {
    seedDeviceId("rk-admin-2")
    val cat = (repository.createCategory("Cables") as CatalogResult.Success).data

    // Required fields only (opening stock omitted -> 0, no stock movement row)
    val minimal =
      (repository.saveProduct(
          ProductDraft(
            name = "2 Core Shielded Wire",
            categoryId = cat.id,
            unit = ProductUnit.METRES.code,
          )
        )
          as CatalogResult.Success)
        .data
    assertEquals(0, minimal.calculatedStock)
    assertEquals(0, minimal.openingStock)
    assertEquals(0, db.productDao().getStockMovementsForProduct(minimal.id).size)

    // Custom unit + optional opening stock creates OPENING_STOCK movement
    val cableRoll =
      (repository.saveProduct(
          ProductDraft(
            name = "Hookup Wire 22AWG",
            categoryId = cat.id,
            openingStock = 12,
            unit = "Roll",
            brand = "Finolex",
            model = "HW-22",
            sku = "FIN-HW22",
            barcode = "8901234567890",
            manufacturerPartNumber = "MPN-22-RED",
            description = "100m copper hookup wire",
            purchasePricePaise = 42000L,
            wholesalePricePaise = 48000L,
            retailPricePaise = 55000L,
            mrpPaise = 60000L,
            supplierName = "National Wires",
            aliases = "jumper roll, single core wire",
            notes = "Keep in rack B",
          )
        )
          as CatalogResult.Success)
        .data

    assertEquals("Roll", cableRoll.unit)
    assertEquals("Roll", ProductUnit.displayLabel(cableRoll.unit))
    assertEquals(12, cableRoll.calculatedStock)
    assertEquals(12, cableRoll.openingStock)

    val entity = db.productDao().getProductById(cableRoll.id)!!
    assertEquals("rk-admin-2", entity.sync.lastModifiedDeviceId)
    assertEquals(SyncState.PENDING_UPLOAD, entity.sync.syncState)

    val movements = db.productDao().getStockMovementsForProduct(cableRoll.id)
    assertEquals(1, movements.size)
    assertEquals("OPENING_STOCK", movements.single().movementType)
    assertEquals(12, movements.single().quantityDelta)

    // Category active count reflects both active products
    assertEquals(2, repository.allCategories.first().single().productCount)
    assertEquals(2, db.dashboardCountsDao().observeProductCount().first())
  }

  @Test
  fun purchase_price_history_is_preserved_across_edits() = runTest {
    seedDeviceId()
    val cat = (repository.createCategory("Semiconductors") as CatalogResult.Success).data

    val created =
      (repository.saveProduct(
          ProductDraft(
            name = "LM7805 Voltage Regulator",
            categoryId = cat.id,
            unit = ProductUnit.PIECES.code,
            purchasePricePaise = 12000L,
            retailPricePaise = 18000L,
            supplierName = "Apex Components",
          )
        )
          as CatalogResult.Success)
        .data

    // Update purchase price -> ₹145.00
    repository.saveProduct(
      ProductDraft(
        existingProductId = created.id,
        name = created.name,
        categoryId = cat.id,
        unit = created.unit,
        purchasePricePaise = 14500L,
        retailPricePaise = 20000L,
        supplierName = "Metro Electronics",
        priceChangeNote = "Batch 2 increase",
      )
    )

    // Edit non-price field -> must NOT add duplicate history entry
    repository.saveProduct(
      ProductDraft(
        existingProductId = created.id,
        name = created.name,
        categoryId = cat.id,
        unit = created.unit,
        purchasePricePaise = 14500L,
        retailPricePaise = 20000L,
        supplierName = "Metro Electronics",
        description = "5V linear regulator TO-220",
      )
    )

    // Update purchase price again -> ₹138.00
    repository.saveProduct(
      ProductDraft(
        existingProductId = created.id,
        name = created.name,
        categoryId = cat.id,
        unit = created.unit,
        purchasePricePaise = 13800L,
        retailPricePaise = 20000L,
        supplierName = "Apex Components",
        priceChangeNote = "Festival discount",
      )
    )

    val history = repository.observePriceHistory(created.id).first()
    assertEquals(3, history.size)
    val prices = history.map { it.pricePaise }.toSet()
    assertEquals(setOf(12000L, 14500L, 13800L), prices)
    assertTrue(history.any { it.note == "Batch 2 increase" && it.supplierName == "Metro Electronics" })
    assertTrue(history.any { it.note == "Festival discount" })
  }

  @Test
  fun product_validation_catches_invalid_inputs_and_duplicates() = runTest {
    seedDeviceId()
    val cat = (repository.createCategory("Tools") as CatalogResult.Success).data

    // Blank name
    val noName = repository.saveProduct(ProductDraft(name = "  ", categoryId = cat.id))
    assertEquals(CatalogField.PRODUCT_NAME, (noName as CatalogResult.ValidationError).field)

    // Missing category
    val noCat = repository.saveProduct(ProductDraft(name = "Soldering Iron", categoryId = ""))
    assertEquals(CatalogField.PRODUCT_CATEGORY, (noCat as CatalogResult.ValidationError).field)

    // Blank custom unit
    val noUnit =
      repository.saveProduct(
        ProductDraft(name = "Soldering Iron", categoryId = cat.id, unit = "   ")
      )
    assertEquals(CatalogField.UNIT, (noUnit as CatalogResult.ValidationError).field)

    // Retail > MRP rejected
    val overMrp =
      repository.saveProduct(
        ProductDraft(
          name = "Soldering Iron",
          categoryId = cat.id,
          retailPricePaise = 60000L,
          mrpPaise = 50000L,
        )
      )
    assertEquals(CatalogField.RETAIL_PRICE, (overMrp as CatalogResult.ValidationError).field)

    // Save valid product with SKU & barcode
    val valid =
      (repository.saveProduct(
          ProductDraft(
            name = "Digital Multimeter",
            categoryId = cat.id,
            sku = "DMM-100",
            barcode = "1122334455",
            retailPricePaise = 85000L,
            mrpPaise = 99900L,
          )
        )
          as CatalogResult.Success)
        .data

    // Duplicate SKU rejected
    val dupSku =
      repository.saveProduct(
        ProductDraft(name = "Other Meter", categoryId = cat.id, sku = "dmm-100")
      )
    assertEquals(CatalogField.SKU, (dupSku as CatalogResult.ValidationError).field)

    // Duplicate barcode rejected
    val dupBarcode =
      repository.saveProduct(
        ProductDraft(name = "Other Meter", categoryId = cat.id, barcode = "1122334455")
      )
    assertEquals(CatalogField.BARCODE, (dupBarcode as CatalogResult.ValidationError).field)

    // Editing same product keeps its own SKU/barcode allowed
    val selfEdit =
      repository.saveProduct(
        ProductDraft(
          existingProductId = valid.id,
          name = "Digital Multimeter Pro",
          categoryId = cat.id,
          sku = "DMM-100",
          barcode = "1122334455",
          retailPricePaise = 85000L,
          mrpPaise = 99900L,
        )
      )
    assertTrue(selfEdit is CatalogResult.Success)
  }

  @Test
  fun product_search_matches_name_sku_barcode_brand_model_and_aliases() = runTest {
    seedDeviceId()
    val cat = (repository.createCategory("Switches") as CatalogResult.Success).data
    val product =
      (repository.saveProduct(
          ProductDraft(
            name = "SPDT Sugar Cube Relay 12V",
            categoryId = cat.id,
            sku = "RLY-12V-7A",
            barcode = "8909988776655",
            brand = "Leone",
            model = "LC12-1C",
            aliases = "pcb relay, mini relay 5 pin",
          )
        )
          as CatalogResult.Success)
        .data

    assertTrue(product.matchesSearchQuery("sugar cube"))
    assertTrue(product.matchesSearchQuery("rly-12v"))
    assertTrue(product.matchesSearchQuery("998877"))
    assertTrue(product.matchesSearchQuery("LEONE"))
    assertTrue(product.matchesSearchQuery("lc12-1c"))
    assertTrue(product.matchesSearchQuery("5 pin"))
    assertFalse(product.matchesSearchQuery("oscilloscope"))
  }

  @Test
  fun product_archive_and_restore_updates_active_counts() = runTest {
    seedDeviceId()
    val cat = (repository.createCategory("LEDs") as CatalogResult.Success).data
    val product =
      (repository.saveProduct(
          ProductDraft(name = "5mm White LED", categoryId = cat.id, purchasePricePaise = 150L)
        )
          as CatalogResult.Success)
        .data

    assertEquals(1, db.dashboardCountsDao().observeProductCount().first())

    repository.setProductArchived(product.id, true)
    assertEquals(0, db.dashboardCountsDao().observeProductCount().first())
    assertTrue(repository.getProductOnce(product.id)!!.isArchived)
    // History remains intact after archiving
    assertEquals(1, repository.observePriceHistory(product.id).first().size)

    repository.setProductArchived(product.id, false)
    assertEquals(1, db.dashboardCountsDao().observeProductCount().first())
    assertFalse(repository.getProductOnce(product.id)!!.isArchived)
  }

  @Test
  fun inline_category_creation_in_product_form_auto_selects_category() = runTest {
    seedDeviceId()
    val imageStore = ProductImageStore(context)
    val vm = ProductFormViewModel(null, repository, imageStore)
    advanceUntilIdle()

    vm.openCreateCategoryDialog()
    vm.onNewCategoryNameChanged("Connectors")
    vm.onNewCategoryDescriptionChanged("JST, Berg, DC jacks")
    vm.createInlineCategory()
    advanceUntilIdle()

    assertFalse(vm.uiState.value.showCreateCategoryDialog)
    assertEquals("Connectors", vm.uiState.value.selectedCategoryName)
    assertTrue(vm.uiState.value.selectedCategoryId.isNotBlank())
    assertNull(vm.uiState.value.errors[CatalogField.PRODUCT_CATEGORY])
  }

  @Test
  fun money_parser_handles_exact_paise_and_rejects_invalid_values() {
    assertEquals(12550L, parseRupeesToPaise("125.50"))
    assertEquals(45000L, parseRupeesToPaise("450"))
    assertEquals(100L, parseRupeesToPaise("1.0"))
    assertNull(parseRupeesToPaise("-5"))
    assertNull(parseRupeesToPaise("12.345"))
    assertNull(parseRupeesToPaise("abc"))
    assertEquals("125.5", formatPaiseForInput(12550L))
    assertEquals("", formatPaiseForInput(0L))
  }
}
