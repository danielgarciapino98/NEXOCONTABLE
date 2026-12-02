package com.example.data.local

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

enum class MovementType(val label: String, val isIncoming: Boolean?) {
  ENTRY("Entrada de mercancía", true),
  EXIT("Salida", false),
  SALE("Venta", false),
  PURCHASE("Compra", true),
  RETURN_IN("Devolución (Entrada)", true),
  RETURN_OUT("Devolución (Salida)", false),
  LOSS("Pérdida", false),
  DAMAGED("Producto dañado", false),
  ADJUSTMENT("Ajuste de inventario", null),
}

enum class CashMovementType(val label: String, val isIncome: Boolean) {
  OPENING("Saldo inicial", true),
  SALE_INCOME("Venta cobrada", true),
  MANUAL_IN("Entrada de dinero", true),
  PURCHASE_PAYMENT("Pago de compra", false),
  EXPENSE("Gasto", false),
  MANUAL_OUT("Salida de dinero", false),
  SALE_RETURN("Devolución de venta", false),
}

enum class ExpenseCategory(val label: String) {
  ELECTRICITY("Electricidad"),
  TRANSPORT("Transporte"),
  RENT("Alquiler"),
  SALARIES("Salarios"),
  REPAIRS("Reparaciones"),
  SERVICES("Servicios"),
  OTHER("Otros gastos"),
}

enum class PaymentMethod(val label: String) {
  CASH("Efectivo"),
  TRANSFER("Transferencia"),
  TRANSFERMOVIL("Transfermóvil"),
  CARD("Tarjeta"),
  CREDIT("Crédito / Por pagar"),
  OWNER("Aporte del dueño"),
}

@Entity(tableName = "business_config")
data class BusinessConfigEntity(
  @PrimaryKey val id: Int = 1,
  val businessName: String,
  val ownerName: String,
  val currencyCode: String = "CUP",
  val currencySymbol: String = "CUP ",
  val dateFormatPattern: String = "dd/MM/yyyy",
  val reportHeaderInfo: String = "",
  val reportFooterNote: String = "Gracias por su preferencia",
  val initialCashBalanceCents: Long = 0L,
  val installationId: String,
  val trialStartedAt: Long,
  val activeLicenseToken: String? = null,
  val licenseActivatedAt: Long? = null,
  val licenseEffectiveExpiresAt: Long? = null,
  val maxSeenTimestampMs: Long = 0L,
  val inventoryValuationMethod: String = "SALE_PRICE",
  val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "user_accounts",
  indices = [Index(value = ["username"], unique = true)],
)
data class UserAccountEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val username: String,
  val displayName: String,
  val role: String = "ADMIN",
  val passwordHash: String,
  val passwordSalt: String,
  val isActive: Boolean = true,
  val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "products",
  indices = [Index(value = ["code"], unique = true), Index(value = ["category"])],
)
data class ProductEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val code: String,
  val name: String,
  val description: String = "",
  val category: String = "General",
  val costPriceCents: Long,
  val salePriceCents: Long,
  val stock: Double,
  val minStock: Double,
  val imagePath: String? = null,
  val isActive: Boolean = true,
  val createdAt: Long = System.currentTimeMillis(),
  val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "inventory_movements",
  indices = [Index(value = ["productId"]), Index(value = ["timestamp"])],
)
data class InventoryMovementEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val productId: Long,
  val productCodeSnapshot: String,
  val productNameSnapshot: String,
  val type: MovementType,
  val quantityDelta: Double,
  val previousStock: Double,
  val newStock: Double,
  val unitCostCents: Long,
  val reason: String,
  val referenceType: String? = null,
  val referenceId: Long? = null,
  val performedBy: String,
  val timestamp: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "sales",
  indices = [Index(value = ["clientOperationId"], unique = true), Index(value = ["timestamp"])],
)
data class SaleEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val receiptNumber: String,
  val clientOperationId: String,
  val customerName: String = "",
  val currencyCode: String = "",
  val currencySymbol: String = "",
  val subtotalCents: Long,
  val discountCents: Long,
  val totalCents: Long,
  val totalCostCents: Long,
  val grossProfitCents: Long,
  val paymentMethod: String,
  val paymentAccountId: Long? = null,
  val paymentAccountLabel: String = "",
  val amountPaidCents: Long,
  val changeCents: Long,
  val notes: String = "",
  val performedBy: String,
  val timestamp: Long = System.currentTimeMillis(),
  val shiftId: Long? = null,
  val returnedCents: Long = 0L,
  val returnedCostCents: Long = 0L,
  val returnNotes: String = "",
) {
  val netTotalCents: Long get() = (totalCents - returnedCents).coerceAtLeast(0L)
  val netCostCents: Long get() = (totalCostCents - returnedCostCents).coerceAtLeast(0L)
  val netGrossProfitCents: Long get() = netTotalCents - netCostCents
  val hasReturns: Boolean get() = returnedCents > 0L || returnNotes.isNotBlank()
  val isFullyReturned: Boolean get() = totalCents > 0L && returnedCents >= totalCents
}

@Entity(
  tableName = "sale_items",
  foreignKeys = [
    ForeignKey(
      entity = SaleEntity::class,
      parentColumns = ["id"],
      childColumns = ["saleId"],
      onDelete = ForeignKey.CASCADE,
    )
  ],
  indices = [Index(value = ["saleId"]), Index(value = ["productId"])],
)
data class SaleItemEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val saleId: Long,
  val productId: Long,
  val productCodeSnapshot: String,
  val productNameSnapshot: String,
  val quantity: Double,
  val unitPriceCents: Long,
  val unitCostCents: Long,
  val lineTotalCents: Long,
  val lineCostCents: Long,
  val returnedQuantity: Double = 0.0,
) {
  val remainingReturnableQuantity: Double get() = (quantity - returnedQuantity).coerceAtLeast(0.0)
}

@Entity(
  tableName = "purchases",
  indices = [Index(value = ["clientOperationId"], unique = true), Index(value = ["purchaseDate"])],
)
data class PurchaseEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val invoiceNumber: String,
  val clientOperationId: String,
  val supplierName: String,
  val totalCents: Long,
  val paymentMethod: String,
  val isPaid: Boolean,
  val notes: String = "",
  val performedBy: String,
  val purchaseDate: Long,
  val createdAt: Long = System.currentTimeMillis(),
  val shiftId: Long? = null,
)

@Entity(
  tableName = "purchase_items",
  foreignKeys = [
    ForeignKey(
      entity = PurchaseEntity::class,
      parentColumns = ["id"],
      childColumns = ["purchaseId"],
      onDelete = ForeignKey.CASCADE,
    )
  ],
  indices = [Index(value = ["purchaseId"]), Index(value = ["productId"])],
)
data class PurchaseItemEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val purchaseId: Long,
  val productId: Long,
  val productCodeSnapshot: String,
  val productNameSnapshot: String,
  val quantity: Double,
  val unitCostCents: Long,
  val lineTotalCents: Long,
)

@Entity(
  tableName = "expenses",
  indices = [Index(value = ["clientOperationId"], unique = true), Index(value = ["expenseDate"])],
)
data class ExpenseEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val clientOperationId: String,
  val category: String,
  val concept: String,
  val amountCents: Long,
  val paymentMethod: String,
  val notes: String = "",
  val performedBy: String,
  val expenseDate: Long,
  val createdAt: Long = System.currentTimeMillis(),
  val shiftId: Long? = null,
)

@Entity(
  tableName = "cash_movements",
  indices = [Index(value = ["timestamp"]), Index(value = ["type"])],
)
data class CashMovementEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val type: CashMovementType,
  val amountCents: Long,
  val isIncome: Boolean,
  val paymentChannel: String = PaymentMethod.CASH.label,
  val description: String,
  val referenceType: String? = null,
  val referenceId: Long? = null,
  val performedBy: String,
  val timestamp: Long = System.currentTimeMillis(),
  val shiftId: Long? = null,
)

@Entity(tableName = "work_shifts", indices = [Index(value = ["openedAt"])])
data class WorkShiftEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val openedAt: Long,
  val closedAt: Long? = null,
  val username: String,
  val openingCashCents: Long = 0L,
  val notes: String = "",
  val expectedCashCents: Long? = null,
  val countedCashCents: Long? = null,
  val differenceCents: Long? = null,
  val summaryJson: String = "{}",
  val denominationBreakdownJson: String = "[]",
)

@Entity(tableName = "payment_accounts")
data class PaymentAccountEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val holderName: String,
  val bankName: String,
  val accountOrCardNumber: String,
  val lastFourDigits: String,
  val phoneNumber: String = "",
  val currencyCode: String = "CUP",
  val qrImagePath: String? = null,
  val supportsTransfer: Boolean = true,
  val supportsTransfermovil: Boolean = true,
  val isActive: Boolean = true,
  val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "cash_denominations",
  indices = [Index(value = ["currencyCode", "valueCents"], unique = true)],
)
data class CashDenominationEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val currencyCode: String,
  val valueCents: Long,
  val label: String,
  val isCoin: Boolean = false,
  val sortOrder: Int = 0,
  val isActive: Boolean = true,
)

@Entity(
  tableName = "cash_audits",
  indices = [Index(value = ["auditDate"])],
)
data class CashAuditEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val auditDate: Long,
  val openingBalanceCents: Long,
  val cashSalesCents: Long,
  val transferSalesCents: Long,
  val transfermovilSalesCents: Long,
  val otherPaymentSalesCents: Long,
  val otherInflowsCents: Long,
  val expensesCents: Long,
  val purchasePaymentsCents: Long,
  val otherOutflowsCents: Long,
  val expectedCashCents: Long,
  val countedCashCents: Long,
  val differenceCents: Long,
  val denominationBreakdownJson: String = "[]",
  val notes: String = "",
  val performedBy: String,
  val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "inventory_audits",
  indices = [Index(value = ["auditDate"])],
)
data class InventoryAuditEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val auditDate: Long,
  val totalProductsCount: Int,
  val discrepanciesCount: Int,
  val notes: String = "",
  val performedBy: String,
  val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
  tableName = "inventory_audit_items",
  foreignKeys = [
    ForeignKey(
      entity = InventoryAuditEntity::class,
      parentColumns = ["id"],
      childColumns = ["auditId"],
      onDelete = ForeignKey.CASCADE,
    )
  ],
  indices = [Index(value = ["auditId"]), Index(value = ["productId"])],
)
data class InventoryAuditItemEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val auditId: Long,
  val productId: Long,
  val productCodeSnapshot: String,
  val productNameSnapshot: String,
  val initialStock: Double,
  val purchasesQty: Double = 0.0,
  val returnsInQty: Double = 0.0,
  val entriesAndPurchases: Double,
  val salesQty: Double = 0.0,
  val returnsOutQty: Double = 0.0,
  val salesAndExits: Double,
  val adjustments: Double,
  val expectedStock: Double,
  val actualStock: Double,
  val difference: Double,
  val adjustmentApplied: Boolean = false,
)

@Entity(tableName = "consumed_license_tokens")
data class ConsumedLicenseTokenEntity(
  @PrimaryKey val tokenHash: String,
  val licenseId: String,
  val activatedAt: Long,
)
