package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
  entities = [
    BusinessConfigEntity::class,
    UserAccountEntity::class,
    ProductEntity::class,
    InventoryMovementEntity::class,
    SaleEntity::class,
    SaleItemEntity::class,
    PurchaseEntity::class,
    PurchaseItemEntity::class,
    ExpenseEntity::class,
    CashMovementEntity::class,
    PaymentAccountEntity::class,
    CashDenominationEntity::class,
    CashAuditEntity::class,
    InventoryAuditEntity::class,
    InventoryAuditItemEntity::class,
    ConsumedLicenseTokenEntity::class,
  WorkShiftEntity::class,
  ],
  version = 7,
  exportSchema = false,
)
@TypeConverters(Converters::class)
abstract class NexoDatabase : RoomDatabase() {
  abstract fun businessConfigDao(): BusinessConfigDao
  abstract fun userAccountDao(): UserAccountDao
  abstract fun productDao(): ProductDao
  abstract fun inventoryMovementDao(): InventoryMovementDao
  abstract fun saleDao(): SaleDao
  abstract fun purchaseDao(): PurchaseDao
  abstract fun expenseDao(): ExpenseDao
  abstract fun cashMovementDao(): CashMovementDao
  abstract fun paymentAccountDao(): PaymentAccountDao
  abstract fun cashDenominationDao(): CashDenominationDao
  abstract fun cashAuditDao(): CashAuditDao
  abstract fun inventoryAuditDao(): InventoryAuditDao
  abstract fun consumedLicenseTokenDao(): ConsumedLicenseTokenDao
  abstract fun workShiftDao(): WorkShiftDao

  companion object {
    const val DB_NAME = "nexo_contable.db"

    /**
     * Safe non-destructive migration from v1 -> v2 preserving all existing user records.
     */
    val MIGRATION_1_2 = object : Migration(1, 2) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE business_config ADD COLUMN licenseActivatedAt INTEGER")
        db.execSQL("ALTER TABLE products ADD COLUMN imagePath TEXT")
        db.execSQL("ALTER TABLE sales ADD COLUMN customerName TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE sales ADD COLUMN currencyCode TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE sales ADD COLUMN currencySymbol TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE sales ADD COLUMN paymentAccountId INTEGER")
        db.execSQL("ALTER TABLE sales ADD COLUMN paymentAccountLabel TEXT NOT NULL DEFAULT ''")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS payment_accounts (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            holderName TEXT NOT NULL,
            bankName TEXT NOT NULL,
            accountOrCardNumber TEXT NOT NULL,
            lastFourDigits TEXT NOT NULL,
            phoneNumber TEXT NOT NULL DEFAULT '',
            currencyCode TEXT NOT NULL DEFAULT 'CUP',
            qrImagePath TEXT,
            supportsTransfer INTEGER NOT NULL DEFAULT 1,
            supportsTransfermovil INTEGER NOT NULL DEFAULT 1,
            isActive INTEGER NOT NULL DEFAULT 1,
            createdAt INTEGER NOT NULL
          )
          """.trimIndent()
        )

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS cash_denominations (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            currencyCode TEXT NOT NULL,
            valueCents INTEGER NOT NULL,
            label TEXT NOT NULL,
            isCoin INTEGER NOT NULL DEFAULT 0,
            sortOrder INTEGER NOT NULL DEFAULT 0,
            isActive INTEGER NOT NULL DEFAULT 1
          )
          """.trimIndent()
        )
        db.execSQL(
          "CREATE UNIQUE INDEX IF NOT EXISTS index_cash_denominations_currencyCode_valueCents ON cash_denominations (currencyCode, valueCents)"
        )

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS cash_audits (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            auditDate INTEGER NOT NULL,
            openingBalanceCents INTEGER NOT NULL,
            cashSalesCents INTEGER NOT NULL,
            transferSalesCents INTEGER NOT NULL,
            transfermovilSalesCents INTEGER NOT NULL,
            otherPaymentSalesCents INTEGER NOT NULL,
            otherInflowsCents INTEGER NOT NULL,
            expensesCents INTEGER NOT NULL,
            purchasePaymentsCents INTEGER NOT NULL,
            otherOutflowsCents INTEGER NOT NULL,
            expectedCashCents INTEGER NOT NULL,
            countedCashCents INTEGER NOT NULL,
            differenceCents INTEGER NOT NULL,
            denominationBreakdownJson TEXT NOT NULL DEFAULT '[]',
            notes TEXT NOT NULL DEFAULT '',
            performedBy TEXT NOT NULL,
            createdAt INTEGER NOT NULL
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_cash_audits_auditDate ON cash_audits (auditDate)")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS inventory_audits (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            auditDate INTEGER NOT NULL,
            totalProductsCount INTEGER NOT NULL,
            discrepanciesCount INTEGER NOT NULL,
            notes TEXT NOT NULL DEFAULT '',
            performedBy TEXT NOT NULL,
            createdAt INTEGER NOT NULL
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_inventory_audits_auditDate ON inventory_audits (auditDate)")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS inventory_audit_items (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            auditId INTEGER NOT NULL,
            productId INTEGER NOT NULL,
            productCodeSnapshot TEXT NOT NULL,
            productNameSnapshot TEXT NOT NULL,
            initialStock REAL NOT NULL,
            entriesAndPurchases REAL NOT NULL,
            salesAndExits REAL NOT NULL,
            adjustments REAL NOT NULL,
            expectedStock REAL NOT NULL,
            actualStock REAL NOT NULL,
            difference REAL NOT NULL,
            adjustmentApplied INTEGER NOT NULL DEFAULT 0,
            FOREIGN KEY(auditId) REFERENCES inventory_audits(id) ON UPDATE NO ACTION ON DELETE CASCADE
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_inventory_audit_items_auditId ON inventory_audit_items (auditId)")
        db.execSQL("CREATE INDEX IF NOT EXISTS index_inventory_audit_items_productId ON inventory_audit_items (productId)")

        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS consumed_license_tokens (
            tokenHash TEXT NOT NULL PRIMARY KEY,
            licenseId TEXT NOT NULL,
            activatedAt INTEGER NOT NULL
          )
          """.trimIndent()
        )
      }
    }

    /**
     * Safe non-destructive migration from v2 -> v3 preserving all existing records
     * and backfilling paymentChannel for existing cash movements.
     */
    val MIGRATION_2_3 = object : Migration(2, 3) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE business_config ADD COLUMN licenseEffectiveExpiresAt INTEGER")
        db.execSQL("ALTER TABLE business_config ADD COLUMN maxSeenTimestampMs INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE cash_movements ADD COLUMN paymentChannel TEXT NOT NULL DEFAULT 'Efectivo'")
        db.execSQL(
          """
          UPDATE cash_movements
          SET paymentChannel = COALESCE(
            (SELECT paymentMethod FROM sales WHERE sales.id = cash_movements.referenceId LIMIT 1),
            'Efectivo'
          )
          WHERE referenceType = 'SALE' AND referenceId IS NOT NULL
          """.trimIndent()
        )
        db.execSQL(
          """
          UPDATE cash_movements
          SET paymentChannel = COALESCE(
            (SELECT paymentMethod FROM purchases WHERE purchases.id = cash_movements.referenceId LIMIT 1),
            'Efectivo'
          )
          WHERE referenceType = 'PURCHASE' AND referenceId IS NOT NULL
          """.trimIndent()
        )
        db.execSQL(
          """
          UPDATE cash_movements
          SET paymentChannel = COALESCE(
            (SELECT paymentMethod FROM expenses WHERE expenses.id = cash_movements.referenceId LIMIT 1),
            'Efectivo'
          )
          WHERE referenceType = 'EXPENSE' AND referenceId IS NOT NULL
          """.trimIndent()
        )
        db.execSQL("ALTER TABLE inventory_audit_items ADD COLUMN purchasesQty REAL NOT NULL DEFAULT 0.0")
        db.execSQL("ALTER TABLE inventory_audit_items ADD COLUMN returnsInQty REAL NOT NULL DEFAULT 0.0")
        db.execSQL("ALTER TABLE inventory_audit_items ADD COLUMN salesQty REAL NOT NULL DEFAULT 0.0")
        db.execSQL("ALTER TABLE inventory_audit_items ADD COLUMN returnsOutQty REAL NOT NULL DEFAULT 0.0")
      }
    }

    /** v3 -> v4: método de valoración de mercancía (precio de venta por defecto). */
    val MIGRATION_3_4 = object : Migration(3, 4) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE business_config ADD COLUMN inventoryValuationMethod TEXT NOT NULL DEFAULT 'SALE_PRICE'")
      }
    }

    /** v4 -> v5: turnos de caja y association de operaciones al turno. */
    val MIGRATION_4_5 = object : Migration(4, 5) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
          """
          CREATE TABLE IF NOT EXISTS work_shifts (
            id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
            openedAt INTEGER NOT NULL,
            closedAt INTEGER,
            username TEXT NOT NULL,
            openingCashCents INTEGER NOT NULL,
            notes TEXT NOT NULL,
            expectedCashCents INTEGER,
            countedCashCents INTEGER,
            differenceCents INTEGER,
            summaryJson TEXT NOT NULL,
            denominationBreakdownJson TEXT NOT NULL
          )
          """.trimIndent()
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS index_work_shifts_openedAt ON work_shifts (openedAt)")
        db.execSQL("ALTER TABLE sales ADD COLUMN shiftId INTEGER")
        db.execSQL("ALTER TABLE expenses ADD COLUMN shiftId INTEGER")
        db.execSQL("ALTER TABLE cash_movements ADD COLUMN shiftId INTEGER")
      }
    }

    /** v5 -> v6: entradas de mercancía asociadas al turno. */
    val MIGRATION_5_6 = object : Migration(5, 6) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE purchases ADD COLUMN shiftId INTEGER")
      }
    }

    /** v6 -> v7: registro de devoluciones totales o parciales en ventas. */
    val MIGRATION_6_7 = object : Migration(6, 7) {
      override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE sales ADD COLUMN returnedCents INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE sales ADD COLUMN returnedCostCents INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE sales ADD COLUMN returnNotes TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE sale_items ADD COLUMN returnedQuantity REAL NOT NULL DEFAULT 0.0")
      }
    }

    fun build(context: Context): NexoDatabase {
      return Room.databaseBuilder(
        context.applicationContext,
        NexoDatabase::class.java,
        DB_NAME,
      )
        .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
        // Preserve user data across updates: never enable destructive fallback.
        .build()
    }
  }
}
