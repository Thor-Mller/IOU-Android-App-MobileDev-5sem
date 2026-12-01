package com.freaky.iou.ui.data.models

import com.google.firebase.Timestamp
import java.util.UUID

data class Transaction(
    val id: UUID = UUID.randomUUID(),
    val user: User = User(),
    val amount: Int = 0,
    val group: Group = Group(),
    val creationTime: Timestamp
)