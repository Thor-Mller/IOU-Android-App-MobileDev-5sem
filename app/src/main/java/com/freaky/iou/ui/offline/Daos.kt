package com.freaky.iou.ui.offline

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import com.freaky.iou.ui.data.models.Expense
import com.freaky.iou.ui.data.models.Group
import com.freaky.iou.ui.data.models.Transaction
import com.freaky.iou.ui.data.models.User
import kotlinx.coroutines.flow.Flow
import java.util.UUID

@Entity(tableName = "pending_requests")
data class PendingRequest(
    @PrimaryKey val id: String = UUID.randomUUID().toString(),
    val actionType: String, // e.g., "DELETE_EXPENSE", "ADD_EXPENSE"
    val payload: String,    // expenseId or JSON-serialized body
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "group_users",
    primaryKeys = ["groupId", "userId"]
)
data class GroupUser(
    val groupId: UUID,
    val userId: String
)

@Entity(
    tableName = "expense_providers",
    primaryKeys = ["expenseId", "userId"]
)
data class ExpenseProvider(
    val expenseId: UUID,
    val userId: String,
    val shareAmount: Long = 0L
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

@Dao
interface ExpenseDao {
    @Query("SELECT * FROM expenses WHERE group_id = :groupId")
    fun observeExpenses(groupId: UUID): Flow<List<Expense>>

    @Upsert
    suspend fun saveAll(expenses: List<Expense>)

    @Query("DELETE FROM expenses WHERE id = :expenseId")
    suspend fun deleteById(expenseId: UUID)
}

@Dao
interface UserDao {
    @Query("SELECT * FROM users WHERE id = :userId")
    fun observeUser(userId: String): Flow<User?>

    @Query("SELECT * FROM users WHERE id = :userId")
    suspend fun getUserById(userId: String): User?

    @Query("SELECT * FROM users")
    fun observeAllUsers(): Flow<List<User>>

    @Upsert
    suspend fun upsert(user: User)

    @Upsert
    suspend fun upsertAll(users: List<User>)

    @Query("DELETE FROM users WHERE id = :userId")
    suspend fun deleteById(userId: String)
}

@Dao
interface GroupDao {
    @Query("SELECT * FROM `groups`")
    fun observeAllGroups(): Flow<List<Group>>

    @Query("SELECT * FROM `groups` WHERE id = :groupId")
    fun observeGroup(groupId: UUID): Flow<Group?>

    @Upsert
    suspend fun upsert(group: Group)

    @Upsert
    suspend fun upsertAll(groups: List<Group>)

    @Query("DELETE FROM `groups` WHERE id = :groupId")
    suspend fun deleteById(groupId: UUID)

    @Upsert
    suspend fun upsertGroupUsers(groupUsers: List<GroupUser>)

    @Query(
        """
    SELECT users.* FROM users
    INNER JOIN group_users ON users.id = group_users.userId
    WHERE group_users.groupId = :groupId
"""
    )
    fun observeUsersInGroup(groupId: UUID): Flow<List<User>>

    @Query(
        """
    SELECT `groups`.* FROM `groups`
    INNER JOIN group_users ON `groups`.id = group_users.groupId
    WHERE group_users.userId = :userId
"""
    )
    fun observeGroupsForUser(userId: String): Flow<List<Group>>

    @Query("DELETE FROM group_users WHERE groupId = :groupId AND userId = :userId")
    suspend fun removeUserFromGroup(groupId: UUID, userId: String)
}

@Dao
interface TransactionDao {
    @Query("SELECT * FROM transactions WHERE group_id = :groupId ORDER BY creationTime DESC")
    fun observeTransactionsInGroup(groupId: UUID): Flow<List<Transaction>>

    @Query("SELECT * FROM transactions WHERE user_id = :userId ORDER BY creationTime DESC")
    fun observeTransactionsByUser(userId: String): Flow<List<Transaction>>

    @Upsert
    suspend fun upsert(transaction: Transaction)

    @Upsert
    suspend fun upsertAll(transactions: List<Transaction>)

    @Query("DELETE FROM transactions WHERE id = :transactionId")
    suspend fun deleteById(transactionId: UUID)
}

@Dao
interface ExpenseProviderDao {
    @Upsert
    suspend fun upsert(provider: ExpenseProvider)

    @Upsert
    suspend fun upsertAll(providers: List<ExpenseProvider>)

    @Query("SELECT * FROM expense_providers WHERE expenseId = :expenseId")
    fun observeProvidersForExpense(expenseId: UUID): Flow<List<ExpenseProvider>>
    @Query(
        """
        SELECT expense_providers.* FROM expense_providers
        INNER JOIN expenses ON expenses.id = expense_providers.expenseId
        WHERE expenses.group_id = :groupId AND expense_providers.userId = :userId
    """
    )
    fun observeUserSharesInGroup(groupId: UUID, userId: String): Flow<List<ExpenseProvider>>

    @Query("DELETE FROM expense_providers WHERE expenseId = :expenseId")
    suspend fun deleteByExpenseId(expenseId: UUID)
}

@Dao
interface GroupUserDao {
    @Upsert
    suspend fun upsert(user: GroupUser)

    @Upsert
    suspend fun upsertAll(users: List<GroupUser>)

    @Query("SELECT * FROM group_users WHERE groupId = :groupId")
    fun observeUsersInGroup(groupId: UUID): Flow<List<GroupUser>>

    @Query("DELETE FROM group_users WHERE userId = :userId")
    suspend fun deleteByUserId(userId: String)
}

