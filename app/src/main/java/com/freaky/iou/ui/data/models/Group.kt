package com.freaky.iou.ui.data.models

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.PrimaryKey
import java.util.UUID

@Entity(tableName = "groups")
data class Group(
    @PrimaryKey
    val id: UUID = UUID.randomUUID(),
    val name: String = "",
    @Embedded(prefix = "user_")
    val creator: User = User(),
)