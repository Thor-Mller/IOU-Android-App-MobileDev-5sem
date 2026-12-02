package com.freaky.iou.ui.data.models

import androidx.room.Entity
import androidx.room.PrimaryKey


@Entity(tableName = "users")
data class User(
    @PrimaryKey
    val id: String = "",
    val username: String = "",
    val email: String = "",
    val phone: String? = null,
    val password: String = "",
    val totalMissing: Int = 0,
    val totalDebt: Int = 0,
)