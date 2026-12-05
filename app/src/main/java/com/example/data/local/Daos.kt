package com.example.data.local

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Relation
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

data class SaleWithItems(
  @Embedded val sale: SaleEntity,
  @Relation(parentColumn = "id", entityColumn = "saleId")
  val items: List<SaleItemEntity>,
)

data class PurchaseWithItems(
  @Embedded val purchase: PurchaseEntity,
  @Relation(parentColumn = "id", entityColumn = "purchaseId")
  val items: List<PurchaseItemEntity>,
)

data class InventoryAuditWithItems(
  @Embedded val audit: InventoryAuditEntity,
  @Relation(parentColumn = "id", entityColumn = "auditId")
  val items: List<InventoryAuditItemEntity>,
)

@Dao
interface BusinessConfigDao {
  @Query("SELECT * FROM business_config WHERE id = 1")
  fun observeConfig(): Flow<BusinessConfigEntity?>

  @Query("SELECT * FROM business_config WHERE id = 1")
  suspend fun getConfig(): BusinessConfigEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun upsertConfig(config: BusinessConfigEntity)

  @Query("DELETE FROM business_config")
  suspend fun deleteAll()
}

@Dao
interface UserAccountDao {
  @Query("SELECT * FROM user_accounts WHERE isActive = 1 ORDER BY id ASC")
  fun observeUsers(): Flow<List<UserAccountEntity>>

  @Query("SELECT * FROM user_accounts ORDER BY id ASC")
  fun observeAllUsers(): Flow<List<UserAccountEntity>>

  @Query("SELECT * FROM user_accounts ORDER BY id ASC")
  suspend fun getAllUsers(): List<UserAccountEntity>

  @Query("SELECT * FROM user_accounts WHERE LOWER(username) = LOWER(:username) AND isActive = 1 LIMIT 1")
  suspend fun findByUsername(username: String): UserAccountEntity?

  @Query("SELECT * FROM user_accounts WHERE LOWER(username) = LOWER(:username) LIMIT 1")
  suspend fun findAnyByUsername(username: String): UserAccountEntity?

  @Query("SELECT * FROM user_accounts WHERE id = :id LIMIT 1")
  suspend fun getById(id: Long): UserAccountEntity?

  @Query("SELECT * FROM user_accounts WHERE role = 'ADMIN' AND isActive = 1 ORDER BY id ASC LIMIT 1")
  suspend fun getPrimaryAdmin(): UserAccountEntity?

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insert(user: UserAccountEntity): Long

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(users: List<UserAccountEntity>)

  @Update
  suspend fun update(user: UserAccountEntity)

  @Query("DELETE FROM user_accounts")
  suspend fun deleteAll()
}

@Dao
interface ProductDao {
  @Query("SELECT * FROM products WHERE isActive = 1 ORDER BY name COLLATE NOCASE ASC")
  fun observeActiveProducts(): Flow<List<ProductEntity>>

  @Query("SELECT * FROM products WHERE isActive = 0 ORDER BY name COLLATE NOCASE ASC")
  fun observeArchivedProducts(): Flow<List<ProductEntity>>

  @Query("SELECT COUNT(*) FROM products WHERE isActive = 1")
  suspend fun countActiveProducts(): Int

  @Query("SELECT * FROM products ORDER BY name COLLATE NOCASE ASC")
  suspend fun getAllProducts(): List<ProductEntity>

  @Query("SELECT * FROM products WHERE id = :id LIMIT 1")
  suspend fun getById(id: Long): ProductEntity?

  @Query("SELECT * FROM products WHERE LOWER(code) = LOWER(:code) LIMIT 1")
  suspend fun getByCode(code: String): ProductEntity?

  @Insert(onConflict = OnConflictStrategy.ABORT)
  suspend fun insert(product: ProductEntity): Long

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(products: List<ProductEntity>)

  @Update
  suspend fun update(product: ProductEntity)

  @Query("UPDATE products SET category = :newCategory, updatedAt = :updatedAt WHERE LOWER(category) = LOWER(:oldCategory)")
  suspend fun renameCategory(oldCategory: String, newCategory: String, updatedAt: Long)

  @Query("DELETE FROM products")
  suspend fun deleteAll()
}

@Dao
interface InventoryMovementDao {
  @Query("SELECT * FROM inventory_movements ORDER BY timestamp DESC, id DESC")
  fun observeAll(): Flow<List<InventoryMovementEntity>>

  @Query("SELECT * FROM inventory_movements ORDER BY timestamp DESC, id DESC")
  suspend fun getAll(): List<InventoryMovementEntity>

  @Query("SELECT * FROM inventory_movements WHERE timestamp BETWEEN :from AND :to ORDER BY timestamp DESC, id DESC")
  suspend fun getInRange(from: Long, to: Long): List<InventoryMovementEntity>

  @Insert
  suspend fun insert(movement: InventoryMovementEntity): Long

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(movements: List<InventoryMovementEntity>)

  @Query("DELETE FROM inventory_movements WHERE referenceType = 'CUADRE_TURNO' AND referenceId = :shiftId AND timestamp = :timestamp")
  suspend fun deleteShiftClosingMovements(shiftId: Long, timestamp: Long)

  @Query("DELETE FROM inventory_movements")
  suspend fun deleteAll()
}

@Dao
interface SaleDao {
  @Transaction
  @Query("SELECT * FROM sales ORDER BY timestamp DESC, id DESC")
  fun observeSalesWithItems(): Flow<List<SaleWithItems>>

  @Query("SELECT * FROM sales ORDER BY timestamp DESC, id DESC")
  suspend fun getAllSales(): List<SaleEntity>

  @Query("SELECT * FROM sale_items ORDER BY id ASC")
  suspend fun getAllSaleItems(): List<SaleItemEntity>

  @Transaction
  @Query("SELECT * FROM sales WHERE id = :saleId LIMIT 1")
  suspend fun getSaleWithItems(saleId: Long): SaleWithItems?

  @Query("SELECT * FROM sales WHERE clientOperationId = :opId LIMIT 1")
  suspend fun findByOperationId(opId: String): SaleEntity?

  @Transaction
  @Query("SELECT * FROM sales WHERE timestamp BETWEEN :from AND :to ORDER BY timestamp DESC, id DESC")
  suspend fun getSalesInRange(from: Long, to: Long): List<SaleWithItems>

  @Insert
  suspend fun insertSale(sale: SaleEntity): Long

  @Insert
  suspend fun insertItems(items: List<SaleItemEntity>)

  @Update
  suspend fun updateSale(sale: SaleEntity)

  @Update
  suspend fun updateSaleItems(items: List<SaleItemEntity>)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAllSales(sales: List<SaleEntity>)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAllSaleItems(items: List<SaleItemEntity>)

  @Query("DELETE FROM sale_items")
  suspend fun deleteAllItems()

  @Query("DELETE FROM sales")
  suspend fun deleteAllSales()
}

@Dao
interface PurchaseDao {
  @Transaction
  @Query("SELECT * FROM purchases ORDER BY purchaseDate DESC, id DESC")
  fun observePurchasesWithItems(): Flow<List<PurchaseWithItems>>

  @Query("SELECT * FROM purchases ORDER BY purchaseDate DESC, id DESC")
  suspend fun getAllPurchases(): List<PurchaseEntity>

  @Query("SELECT * FROM purchase_items ORDER BY id ASC")
  suspend fun getAllPurchaseItems(): List<PurchaseItemEntity>

  @Query("SELECT * FROM purchases WHERE clientOperationId = :opId LIMIT 1")
  suspend fun findByOperationId(opId: String): PurchaseEntity?

  @Query("SELECT * FROM purchases WHERE id = :id LIMIT 1")
  suspend fun getById(id: Long): PurchaseEntity?

  @Transaction
  @Query("SELECT * FROM purchases WHERE id = :id LIMIT 1")
  suspend fun getPurchaseWithItems(id: Long): PurchaseWithItems?

  @Transaction
  @Query("SELECT * FROM purchases WHERE purchaseDate BETWEEN :from AND :to ORDER BY purchaseDate DESC, id DESC")
  suspend fun getPurchasesInRange(from: Long, to: Long): List<PurchaseWithItems>

  @Insert
  suspend fun insertPurchase(purchase: PurchaseEntity): Long

  @Insert
  suspend fun insertItems(items: List<PurchaseItemEntity>)

  @Update
  suspend fun updatePurchase(purchase: PurchaseEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAllPurchases(purchases: List<PurchaseEntity>)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAllPurchaseItems(items: List<PurchaseItemEntity>)

  @Query("DELETE FROM purchase_items")
  suspend fun deleteAllItems()

  @Query("DELETE FROM purchases")
  suspend fun deleteAllPurchases()
}

@Dao
interface ExpenseDao {
  @Query("SELECT * FROM expenses ORDER BY expenseDate DESC, id DESC")
  fun observeAll(): Flow<List<ExpenseEntity>>

  @Query("SELECT * FROM expenses ORDER BY expenseDate DESC, id DESC")
  suspend fun getAll(): List<ExpenseEntity>

  @Query("SELECT * FROM expenses WHERE clientOperationId = :opId LIMIT 1")
  suspend fun findByOperationId(opId: String): ExpenseEntity?

  @Query("SELECT * FROM expenses WHERE expenseDate BETWEEN :from AND :to ORDER BY expenseDate DESC, id DESC")
  suspend fun getInRange(from: Long, to: Long): List<ExpenseEntity>

  @Insert
  suspend fun insert(expense: ExpenseEntity): Long

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(expenses: List<ExpenseEntity>)

  @Query("DELETE FROM expenses")
  suspend fun deleteAll()
}

@Dao
interface CashMovementDao {
  @Query("SELECT * FROM cash_movements ORDER BY timestamp DESC, id DESC")
  fun observeAll(): Flow<List<CashMovementEntity>>

  @Query("SELECT * FROM cash_movements ORDER BY timestamp DESC, id DESC")
  suspend fun getAll(): List<CashMovementEntity>

  @Query("SELECT * FROM cash_movements WHERE timestamp BETWEEN :from AND :to ORDER BY timestamp DESC, id DESC")
  suspend fun getInRange(from: Long, to: Long): List<CashMovementEntity>

  @Insert
  suspend fun insert(movement: CashMovementEntity): Long

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(movements: List<CashMovementEntity>)

  @Query("DELETE FROM cash_movements")
  suspend fun deleteAll()
}

@Dao
interface PaymentAccountDao {
  @Query("SELECT * FROM payment_accounts WHERE isActive = 1 ORDER BY id DESC")
  fun observeActiveAccounts(): Flow<List<PaymentAccountEntity>>

  @Query("SELECT * FROM payment_accounts ORDER BY id ASC")
  suspend fun getAll(): List<PaymentAccountEntity>

  @Query("SELECT * FROM payment_accounts WHERE id = :id LIMIT 1")
  suspend fun getById(id: Long): PaymentAccountEntity?

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(account: PaymentAccountEntity): Long

  @Update
  suspend fun update(account: PaymentAccountEntity)

  @Query("DELETE FROM payment_accounts WHERE id = :id")
  suspend fun deleteById(id: Long)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(accounts: List<PaymentAccountEntity>)

  @Query("DELETE FROM payment_accounts")
  suspend fun deleteAll()
}

@Dao
interface CashDenominationDao {
  @Query("SELECT * FROM cash_denominations WHERE isActive = 1 ORDER BY valueCents ASC")
  fun observeActiveDenominations(): Flow<List<CashDenominationEntity>>

  @Query("SELECT * FROM cash_denominations ORDER BY valueCents ASC")
  suspend fun getAll(): List<CashDenominationEntity>

  @Query("SELECT * FROM cash_denominations WHERE currencyCode = :currencyCode AND isActive = 1 ORDER BY valueCents ASC")
  suspend fun getForCurrency(currencyCode: String): List<CashDenominationEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insert(denomination: CashDenominationEntity): Long

  @Update
  suspend fun update(denomination: CashDenominationEntity)

  @Query("DELETE FROM cash_denominations WHERE id = :id")
  suspend fun deleteById(id: Long)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(denominations: List<CashDenominationEntity>)

  @Query("DELETE FROM cash_denominations")
  suspend fun deleteAll()
}

@Dao
interface CashAuditDao {
  @Query("SELECT * FROM cash_audits ORDER BY auditDate DESC, id DESC")
  fun observeAll(): Flow<List<CashAuditEntity>>

  @Query("SELECT * FROM cash_audits ORDER BY auditDate DESC, id DESC")
  suspend fun getAll(): List<CashAuditEntity>

  @Insert
  suspend fun insert(audit: CashAuditEntity): Long

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(audits: List<CashAuditEntity>)

  @Query("DELETE FROM cash_audits WHERE auditDate = :timestamp AND createdAt = :timestamp")
  suspend fun deleteByTimestamp(timestamp: Long)

  @Query("DELETE FROM cash_audits")
  suspend fun deleteAll()
}

@Dao
interface InventoryAuditDao {
  @Transaction
  @Query("SELECT * FROM inventory_audits ORDER BY auditDate DESC, id DESC")
  fun observeAllWithItems(): Flow<List<InventoryAuditWithItems>>

  @Query("SELECT * FROM inventory_audits ORDER BY auditDate DESC, id DESC")
  suspend fun getAllAudits(): List<InventoryAuditEntity>

  @Query("SELECT * FROM inventory_audit_items ORDER BY id ASC")
  suspend fun getAllAuditItems(): List<InventoryAuditItemEntity>

  @Insert
  suspend fun insertAudit(audit: InventoryAuditEntity): Long

  @Insert
  suspend fun insertItems(items: List<InventoryAuditItemEntity>)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAllAudits(audits: List<InventoryAuditEntity>)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAllAuditItems(items: List<InventoryAuditItemEntity>)

  @Query("DELETE FROM inventory_audit_items")
  suspend fun deleteAllItems()

  @Query("DELETE FROM inventory_audits")
  suspend fun deleteAllAudits()
}

@Dao
interface WorkShiftDao {
  @Query("SELECT * FROM work_shifts WHERE closedAt IS NULL ORDER BY openedAt DESC LIMIT 1")
  fun observeActive(): Flow<WorkShiftEntity?>

  @Query("SELECT * FROM work_shifts WHERE closedAt IS NULL ORDER BY openedAt DESC LIMIT 1")
  suspend fun getActive(): WorkShiftEntity?

  @Query("SELECT * FROM work_shifts ORDER BY openedAt DESC")
  fun observeAll(): Flow<List<WorkShiftEntity>>

  @Query("SELECT COUNT(*) FROM work_shifts")
  suspend fun countAll(): Int

  @Query("SELECT * FROM work_shifts WHERE closedAt IS NOT NULL ORDER BY closedAt DESC, id DESC LIMIT 1")
  suspend fun getLatestClosed(): WorkShiftEntity?

  @Query("SELECT * FROM work_shifts WHERE id = :id LIMIT 1")
  suspend fun getById(id: Long): WorkShiftEntity?

  @Insert
  suspend fun insert(shift: WorkShiftEntity): Long

  @Update
  suspend fun update(shift: WorkShiftEntity)

  @Query("DELETE FROM work_shifts")
  suspend fun deleteAll()

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(shifts: List<WorkShiftEntity>)
}

@Dao
interface ConsumedLicenseTokenDao {
  @Query("SELECT * FROM consumed_license_tokens")
  suspend fun getAll(): List<ConsumedLicenseTokenEntity>

  @Query("SELECT * FROM consumed_license_tokens WHERE tokenHash = :hash LIMIT 1")
  suspend fun findByHash(hash: String): ConsumedLicenseTokenEntity?

  @Query("SELECT * FROM consumed_license_tokens WHERE licenseId = :licenseId LIMIT 1")
  suspend fun findByLicenseId(licenseId: String): ConsumedLicenseTokenEntity?

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insert(token: ConsumedLicenseTokenEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertAll(tokens: List<ConsumedLicenseTokenEntity>)

  @Insert(onConflict = OnConflictStrategy.IGNORE)
  suspend fun insertAllIgnore(tokens: List<ConsumedLicenseTokenEntity>)

  @Query("DELETE FROM consumed_license_tokens")
  suspend fun deleteAll()
}
