package com.example.data.local

import androidx.room.TypeConverter

class Converters {
  @TypeConverter
  fun fromMovementType(value: MovementType): String = value.name

  @TypeConverter
  fun toMovementType(value: String): MovementType =
    MovementType.entries.firstOrNull { it.name == value } ?: MovementType.ADJUSTMENT

  @TypeConverter
  fun fromCashMovementType(value: CashMovementType): String = value.name

  @TypeConverter
  fun toCashMovementType(value: String): CashMovementType =
    CashMovementType.entries.firstOrNull { it.name == value } ?: CashMovementType.MANUAL_IN
}
