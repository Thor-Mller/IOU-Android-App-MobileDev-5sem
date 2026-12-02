package com.freaky.iou.ui.data.models

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.google.firebase.Timestamp
import java.util.UUID

@Entity(tableName = "transactions")
data class Transaction(
    @PrimaryKey
    val id: UUID = UUID.randomUUID(),
    @Embedded(prefix = "user_")
    val user: User = User(),
    val amount: Int = 0,
    @Embedded(prefix = "group_")
    val group: Group = Group(),
    val creationTime: Timestamp
)