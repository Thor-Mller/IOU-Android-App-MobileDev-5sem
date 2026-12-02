package com.freaky.iou.ui.offline

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import java.util.UUID

@Entity(tableName = "pending_requests")
data class PendingRequest(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val actionType: String, // e.g., "DELETE_EXPENSE", "ADD_EXPENSE"
    val payload: String,    // expenseId or JSON-serialized body
    val createdAt: Long = System.currentTimeMillis()
)

@Dao
interface PendingRequestDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun enqueue(request: PendingRequest)

    @Query("SELECT * FROM pending_requests ORDER BY createdAt ASC")
    suspend fun getAllPending(): List<PendingRequest>

    @Delete
    suspend fun remove(request: PendingRequest)
}