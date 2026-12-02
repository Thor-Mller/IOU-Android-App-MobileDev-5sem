package com.freaky.iou.ui.data.models

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(tableName = "expenses")
data class Expense(
    @PrimaryKey
    val id: UUID = UUID.randomUUID(),
    @Embedded(prefix = "user_")
    val user: User = User(),
    val name: String = "",
    val amount: Int = 0,
    val payed: Int = 0,
    @Embedded(prefix = "group_")
    val group: Group = Group(),
)